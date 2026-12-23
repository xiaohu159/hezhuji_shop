package com.hezhuji.shop.client;

import com.hezhuji.shop.CreativeCategories;
import com.hezhuji.shop.HezhujiShop;
import com.hezhuji.shop.ModRegistries;
import com.hezhuji.shop.ShopClickType;
import com.hezhuji.shop.ShopMenu;
import com.hezhuji.shop.network.ShopPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class ShopScreen extends Screen implements MenuAccess<ShopMenu> {
    private final ShopMenu menu;
    private int imageWidth;
    private int imageHeight;
    private int leftPos;
    private int topPos;
    private int tab;
    private int scroll;
    private boolean marketCreate;
    private boolean closeRequested;
    private int selectedSlot = -1;
    private final Set<Integer> batchSelectedSlots = new LinkedHashSet<>();
    private String searchText = "";
    private String localNotice = "";
    private EditBox searchBox;
    private EditBox buyPriceBox;
    private EditBox sellPriceBox;
    private EditBox unitPriceBox;
    private final List<Hit> hits = new ArrayList<>();
    private final List<CreativeCategories.Category> categories = new ArrayList<>();
    private final Set<String> renderWarnings = new HashSet<>();
    private String selectedCategoryId = "";
    private int categoryScroll;
    private boolean categoryDragging;
    private ItemStack hoveredStack = ItemStack.EMPTY;
    private String hoveredText;

    public ShopScreen(ShopMenu menu, Inventory inventory, Component title) {
        super(title);
        this.menu = menu;
    }

    @Override
    public ShopMenu getMenu() {
        return menu;
    }

    @Override
    protected void init() {
        imageWidth = Math.max(GuiStyle.PANEL_MIN_WIDTH,
                Math.min(GuiStyle.PANEL_MAX_WIDTH, width - GuiStyle.SCREEN_MARGIN));
        imageHeight = Math.max(GuiStyle.PANEL_MIN_HEIGHT,
                Math.min(GuiStyle.PANEL_MAX_HEIGHT, height - GuiStyle.SCREEN_MARGIN));
        leftPos = (width - imageWidth) / 2;
        topPos = (height - imageHeight) / 2;
        rebuildCategories();
        rebuildShopWidgets();
        requestCurrent();
    }

    private int contentX() { return leftPos + GuiStyle.NAV_WIDTH + GuiStyle.CONTENT_PADDING; }
    private int contentWidth() {
        return imageWidth - GuiStyle.NAV_WIDTH - GuiStyle.CONTENT_PADDING * 2
                - (usesCategories() ? GuiStyle.CATEGORY_RAIL_RESERVE : 0);
    }

    private void rebuildShopWidgets() {
        clearWidgets();
        ShopButton buy = new ShopButton(leftPos + 4, topPos + GuiStyle.NAV_TOP, 40, GuiStyle.NAV_BUTTON_HEIGHT,
                Component.literal("购买"), () -> switchTab(0));
        ShopButton sell = new ShopButton(leftPos + 4, topPos + GuiStyle.NAV_TOP + 22, 40, GuiStyle.NAV_BUTTON_HEIGHT,
                Component.literal("出售"), () -> switchTab(1));
        ShopButton market = new ShopButton(leftPos + 4, topPos + GuiStyle.NAV_TOP + 44, 40, GuiStyle.NAV_BUTTON_HEIGHT,
                Component.literal("市场"), () -> switchTab(2));
        buy.selected(tab == 0);
        sell.selected(tab == 1);
        market.selected(tab == 2);
        addRenderableWidget(buy);
        addRenderableWidget(sell);
        addRenderableWidget(market);

        int adminY = topPos + imageHeight - GuiStyle.ADMIN_BOTTOM - GuiStyle.ADMIN_BUTTON_HEIGHT * 4 - GuiStyle.ADMIN_GAP * 3;
        if (isAdmin()) {
            ShopButton create = new ShopButton(leftPos + 4, adminY, 40, GuiStyle.ADMIN_BUTTON_HEIGHT,
                    Component.literal("上架"), () -> switchTab(3));
            ShopButton setPrice = new ShopButton(leftPos + 4, adminY + 20, 40, GuiStyle.ADMIN_BUTTON_HEIGHT,
                    Component.literal("改价"), () -> switchTab(4));
            ShopButton unlist = new ShopButton(leftPos + 4, adminY + 40, 40, GuiStyle.ADMIN_BUTTON_HEIGHT,
                    Component.literal("下架"), () -> switchTab(5));
            ShopButton reload = new ShopButton(leftPos + 4, adminY + 60, 40, GuiStyle.ADMIN_BUTTON_HEIGHT,
                    Component.literal("重载"), () -> PacketDistributor.sendToServer(new ShopPackets.AdminReload()));
            create.selected(tab == 3);
            setPrice.selected(tab == 4);
            unlist.selected(tab == 5);
            addRenderableWidget(create);
            addRenderableWidget(setPrice);
            addRenderableWidget(unlist);
            addRenderableWidget(reload);
        }

        addRenderableWidget(new ShopButton(leftPos + imageWidth - GuiStyle.CLOSE_SIZE - GuiStyle.CLOSE_MARGIN,
                topPos + GuiStyle.CLOSE_MARGIN, GuiStyle.CLOSE_SIZE, GuiStyle.CLOSE_SIZE,
                Component.literal("X"), this::requestClose));

        if (usesSearch()) {
            int y = topPos + (tab == 2 ? 47 : tab >= 3 ? 47 : 25);
            searchBox = new EditBox(font, contentX(), y, contentWidth(), 16, Component.literal("搜索"));
            searchBox.setMaxLength(64);
            searchBox.setValue(searchText);
            searchBox.setHint(Component.literal("按物品 ID、名称或卖家搜索"));
            searchBox.setTextColor(GuiStyle.TEXT_PRIMARY);
            searchBox.setTextColorUneditable(GuiStyle.TEXT_MUTED);
            searchBox.setResponder(value -> {
                searchText = value;
                requestCurrent();
            });
            addRenderableWidget(searchBox);
        }
        if (tab == 3 || tab == 4) {
            buyPriceBox = numberBox(contentX(), topPos + 25, Math.min(90, contentWidth() / 2 - 3), "购买价格");
            sellPriceBox = numberBox(contentX() + Math.min(90, contentWidth() / 2 - 3) + 6, topPos + 25,
                    Math.min(90, contentWidth() / 2 - 3), "出售价格");
            addRenderableWidget(buyPriceBox);
            addRenderableWidget(sellPriceBox);
        }
        if (tab == 2 && marketCreate) {
            unitPriceBox = numberBox(contentX(), topPos + 47, Math.min(110, contentWidth()), "每个物品的托管单价");
            addRenderableWidget(unitPriceBox);
        }
    }

    private EditBox numberBox(int x, int y, int width, String hint) {
        EditBox box = new EditBox(font, x, y, Math.max(40, width), 16, Component.literal(hint));
        box.setMaxLength(10);
        box.setFilter(value -> value.isEmpty() || value.chars().allMatch(Character::isDigit));
        box.setHint(Component.literal(hint));
        box.setTextColor(GuiStyle.TEXT_PRIMARY);
        return box;
    }

    private boolean usesSearch() {
        return tab == 0 || tab >= 3 || (tab == 2 && !marketCreate);
    }

    private boolean usesCategories() {
        return tab == 0 || tab == 1 || tab >= 3 || (tab == 2 && marketCreate);
    }

    private void rebuildCategories() {
        categories.clear();
        categories.add(new CreativeCategories.Category("", Component.literal("全部物品"),
                new ItemStack(Items.COMPASS), Set.of()));
        categories.addAll(CreativeCategories.clientCategories());
        if (categories.stream().noneMatch(category -> category.id().equals(selectedCategoryId))) {
            selectedCategoryId = "";
        }
        categoryScroll = Math.max(0, Math.min(categoryScroll, maxCategoryScroll()));
    }

    private CreativeCategories.Category selectedCategory() {
        for (CreativeCategories.Category category : categories) {
            if (category.id().equals(selectedCategoryId)) return category;
        }
        return null;
    }

    private boolean matchesSelectedCategory(ItemStack stack) {
        if (selectedCategoryId.isEmpty()) return true;
        CreativeCategories.Category category = selectedCategory();
        return !stack.isEmpty() && category != null && category.items().contains(stack.getItem());
    }

    private boolean hasVisibleInventoryItems() {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (!stack.isEmpty() && matchesSelectedCategory(stack)) return true;
        }
        return false;
    }

    private void clearSelection() {
        selectedSlot = -1;
        batchSelectedSlots.clear();
    }

    private void selectCategory(String id) {
        if (selectedCategoryId.equals(id)) return;
        selectedCategoryId = id;
        clearSelection();
        scroll = 0;
        localNotice = "";
        requestCurrent();
    }

    private int categoryRailX() { return leftPos + imageWidth - 30; }
    private int categoryRailY() { return topPos + 47; }
    private int categoryRailBottom() { return topPos + imageHeight - 28; }
    private int categoryVisibleCount() {
        return Math.max(1, (categoryRailBottom() - categoryRailY()) / GuiStyle.CATEGORY_ROW_HEIGHT);
    }
    private int maxCategoryScroll() {
        return Math.max(0, categories.size() - categoryVisibleCount());
    }

    private void renderCategoryRail(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = categoryRailX();
        int y = categoryRailY();
        int bottom = categoryRailBottom();
        int height = bottom - y;
        categoryScroll = Math.max(0, Math.min(categoryScroll, maxCategoryScroll()));
        graphics.drawCenteredString(font, "分类", x + 11, topPos + 32, GuiStyle.TEXT_SECONDARY);
        int end = Math.min(categories.size(), categoryScroll + categoryVisibleCount());
        for (int i = categoryScroll; i < end; i++) {
            CreativeCategories.Category category = categories.get(i);
            int rowY = y + (i - categoryScroll) * GuiStyle.CATEGORY_ROW_HEIGHT;
            boolean selected = category.id().equals(selectedCategoryId);
            graphics.blitSprite(selected ? GuiStyle.CARD_ACTIVE : GuiStyle.SLOT, x, rowY, 22, 22);
            renderStackSafe(graphics, category.icon(), x + 3, rowY + 3, false);
            if (selected) graphics.renderOutline(x - 1, rowY - 1, 24, 24, GuiStyle.GOLD);
            if (contains(x, rowY, 22, 22, mouseX, mouseY)) hoveredText = category.name().getString();
            hits.add(new Hit(x, rowY, 22, 22, () -> selectCategory(category.id())));
        }
        int scrollX = x + 25;
        graphics.fill(scrollX, y, scrollX + 4, bottom, 0x66000000);
        int thumbHeight = categories.size() <= categoryVisibleCount() ? height
                : Math.max(16, height * categoryVisibleCount() / categories.size());
        int travel = Math.max(0, height - thumbHeight);
        int thumbY = y + (maxCategoryScroll() == 0 ? 0 : categoryScroll * travel / maxCategoryScroll());
        graphics.fill(scrollX, thumbY, scrollX + 4, thumbY + thumbHeight,
                maxCategoryScroll() == 0 ? GuiStyle.TEXT_MUTED : GuiStyle.GOLD);
    }

    private boolean isAdmin() {
        return minecraft.player != null && minecraft.player.hasPermissions(3);
    }

    private void switchTab(int next) {
        if ((next >= 3) && !isAdmin()) return;
        tab = next;
        scroll = 0;
        clearSelection();
        localNotice = "";
        rebuildShopWidgets();
        requestCurrent();
    }

    private void requestCurrent() {
        if (minecraft.getConnection() == null) return;
        if (tab == 2) {
            if (!marketCreate) PacketDistributor.sendToServer(new ShopPackets.MarketRequest(0, searchText));
            return;
        }
        int view = switch (tab) { case 0 -> 0; case 1 -> 1; case 3 -> 3; case 4 -> 4; case 5 -> 5; default -> 0; };
        PacketDistributor.sendToServer(new ShopPackets.CatalogRequest(view, 0, searchText, selectedCategoryId));
    }

    private void renderStackSafe(GuiGraphics graphics, ItemStack stack, int x, int y, boolean decorations) {
        try {
            graphics.renderItem(stack, x, y);
            if (decorations) graphics.renderItemDecorations(font, stack, x, y);
        } catch (RuntimeException e) {
            warnItemRender("icon", stack, e);
            // A broken third-party renderer must not prevent this row's buttons from being created.
            graphics.renderItem(new ItemStack(Items.PAPER), x, y);
        }
    }

    private String safeStackName(ItemStack stack, String fallback) {
        try {
            return stack.isEmpty() ? fallback : stack.getHoverName().getString();
        } catch (RuntimeException e) {
            warnItemRender("name", stack, e);
            return fallback;
        }
    }

    private void warnItemRender(String stage, ItemStack stack, RuntimeException error) {
        String id = stack.isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if (renderWarnings.add(stage + ":" + id)) {
            HezhujiShop.LOGGER.warn("[hezhuji_shop] Item {} failed at {}; using a safe shop fallback", id, stage, error);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        hoveredStack = ItemStack.EMPTY;
        hoveredText = null;
        super.render(graphics, mouseX, mouseY, partialTick);
        if (!hoveredStack.isEmpty()) {
            try {
                graphics.renderTooltip(font, hoveredStack, mouseX, mouseY);
            } catch (RuntimeException e) {
                warnItemRender("tooltip", hoveredStack, e);
                graphics.renderTooltip(font, Component.literal(safeStackName(hoveredStack, "物品")), mouseX, mouseY);
            }
        }
        else if (hoveredText != null && !hoveredText.isBlank()) {
            graphics.renderTooltip(font, Component.literal(hoveredText), mouseX, mouseY);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Screen.render() calls this method before rendering widgets. Never call the vanilla blurred background here.
        renderTransparentBackground(graphics);
        renderShop(graphics, partialTick, mouseX, mouseY);
    }

    private void renderShop(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        hits.clear();
        graphics.blitSprite(GuiStyle.PANEL, leftPos, topPos, imageWidth, imageHeight);
        ItemStack coin = new ItemStack(ModRegistries.MARIO_COIN.get());
        graphics.renderItem(coin, leftPos + 7, topPos + 3);
        graphics.drawString(font, "禾筑商店", leftPos + 28, topPos + 8, GuiStyle.TEXT_PRIMARY, false);
        String balance = "点数 " + ShopClientState.balance();
        graphics.drawString(font, balance, leftPos + imageWidth - GuiStyle.CLOSE_SIZE - GuiStyle.CLOSE_MARGIN - 6 - font.width(balance),
                topPos + 10, GuiStyle.GOLD, false);

        switch (tab) {
            case 0 -> renderCatalog(graphics, ShopClientState.catalog(), 0, topPos + 45, "购买");
            case 1 -> {
                graphics.drawString(font, font.plainSubstrByWidth("点击单选；Shift+左键多选，再选择出售数量或全部出售", contentWidth(), false), contentX(), topPos + 28,
                        GuiStyle.TEXT_SECONDARY, false);
                drawInventory(graphics, contentX(), topPos + ShopMenu.SLOT_Y, mouseX, mouseY);
                drawSelectionActions(graphics, topPos + 132, false);
            }
            case 2 -> renderMarket(graphics, mouseX, mouseY);
            case 3, 4, 5 -> {
                String title = tab == 3 ? "待上架（未配置价格）" : tab == 4 ? "全部价格条目（含已下架与失效）" : "可下架物品";
                graphics.drawString(font, font.plainSubstrByWidth(title, contentWidth(), false), contentX(), topPos + 12,
                        GuiStyle.TEXT_SECONDARY, false);
                int view = tab == 3 ? 3 : tab == 4 ? 4 : 5;
                renderCatalog(graphics, ShopClientState.catalog(), view, topPos + 68, "管理");
            }
            default -> { }
        }
        if (!localNotice.isEmpty()) {
            graphics.drawString(font, font.plainSubstrByWidth(localNotice, contentWidth(), false), contentX(),
                    topPos + imageHeight - 14, GuiStyle.TEXT_ERROR, false);
        } else if (System.currentTimeMillis() - ShopClientState.resultTime() < 5000 && !ShopClientState.lastMessage().isEmpty()) {
            graphics.drawString(font, font.plainSubstrByWidth(ShopClientState.lastMessage(), contentWidth(), false), contentX(),
                    topPos + imageHeight - 14, ShopClientState.lastSuccess() ? GuiStyle.TEXT_SUCCESS : GuiStyle.TEXT_ERROR, false);
        }
        if (usesCategories()) renderCategoryRail(graphics, lastMouseX, lastMouseY);
    }

    private void renderCatalog(GuiGraphics graphics, List<ShopPackets.CatalogEntry> entries, int expectedView, int listY, String mode) {
        if (ShopClientState.catalogView() != expectedView) {
            graphics.drawString(font, "正在请求服务端目录…", contentX(), listY + 8, GuiStyle.TEXT_MUTED, false);
            return;
        }
        int bottom = topPos + imageHeight - 28;
        int visible = Math.max(1, (bottom - listY) / GuiStyle.ROW_HEIGHT);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, entries.size() - visible)));
        graphics.enableScissor(contentX(), listY, contentX() + contentWidth(), bottom);
        if (entries.isEmpty()) graphics.drawString(font, "暂无符合条件的条目", contentX() + 8, listY + 10, GuiStyle.TEXT_MUTED, false);
        for (int i = scroll; i < entries.size() && i < scroll + visible; i++) {
            ShopPackets.CatalogEntry entry = entries.get(i);
            int y = listY + (i - scroll) * GuiStyle.ROW_HEIGHT;
            int x = contentX();
            int w = contentWidth();
            graphics.blitSprite(GuiStyle.CARD, x, y, w, GuiStyle.ROW_HEIGHT - 2);
            ItemStack stack = entry.displayStack().copy();
            if (!stack.isEmpty()) {
                renderStackSafe(graphics, stack, x + 4, y + 5, false);
                if (contains(x + 3, y + 3, 20, 20, lastMouseX, lastMouseY)) hoveredStack = stack;
            }
            String name = safeStackName(stack, entry.itemId());
            int nameWidth = Math.max(40, w - (mode.equals("购买") ? 122 : 126));
            graphics.drawString(font, font.plainSubstrByWidth(name, nameWidth, false), x + 25, y + 4,
                    !entry.status().equals("invalid") ? GuiStyle.TEXT_PRIMARY : GuiStyle.TEXT_ERROR, false);
            graphics.drawString(font, font.plainSubstrByWidth(entry.itemId(), nameWidth, false), x + 25, y + 15,
                    GuiStyle.TEXT_MUTED, false);
            if (mode.equals("购买")) {
                graphics.drawString(font, entry.buyPrice() + " 点", x + w - 118, y + 18, GuiStyle.GOLD, false);
                drawAction(graphics, x + w - 78, y + 4, 22, "1", () -> buy(entry, ShopClickType.LEFT));
                drawAction(graphics, x + w - 53, y + 4, 22, "16", () -> buy(entry, ShopClickType.RIGHT));
                drawAction(graphics, x + w - 28, y + 4, 24, "组", () -> buy(entry, ShopClickType.SHIFT));
            } else {
                String price = "买 " + entry.buyPrice() + " / 卖 " + entry.sellPrice() + (entry.enabled() ? "" : " · 已下架");
                graphics.drawString(font, font.plainSubstrByWidth(price, Math.max(30, w - 92)), x + 25, y + 20,
                        GuiStyle.GOLD, false);
                String action = expectedView == 5 ? "下架" : expectedView == 3 ? "上架"
                        : !entry.enabled() && entry.status().equals("disabled") ? "重新上架" : "改价";
                drawAction(graphics, x + w - 56, y + 4, 52, action, () -> administer(entry, expectedView));
            }
        }
        graphics.disableScissor();
        drawPagination(graphics, ShopClientState.catalogPage(), ShopClientState.catalogTotalPages(), bottom + 3, page -> {
            if (minecraft.getConnection() != null) PacketDistributor.sendToServer(new ShopPackets.CatalogRequest(expectedView, page, searchText, selectedCategoryId));
        });
    }

    private void buy(ShopPackets.CatalogEntry entry, ShopClickType type) {
        if (minecraft.getConnection() != null) PacketDistributor.sendToServer(new ShopPackets.BuyItem(entry.itemId(), entry.variantKey(), type.id()));
    }

    private void administer(ShopPackets.CatalogEntry entry, int view) {
        if (minecraft.getConnection() == null) return;
        if (view == 5) {
            PacketDistributor.sendToServer(new ShopPackets.AdminUnlist(entry.itemId()));
            return;
        }
        int buy = parseNumber(buyPriceBox);
        int sell = parseNumber(sellPriceBox);
        if (buy < 0 || sell < 0) {
            localNotice = "价格必须是非负整数";
            return;
        }
        localNotice = "";
        if (view == 3 || (view == 4 && !entry.enabled() && entry.status().equals("disabled"))) {
            PacketDistributor.sendToServer(new ShopPackets.AdminList(entry.itemId(), buy, sell));
        } else {
            PacketDistributor.sendToServer(new ShopPackets.AdminSetPrice(entry.itemId(), buy, sell));
        }
    }

    private void renderMarket(GuiGraphics graphics, int mouseX, int mouseY) {
        drawAction(graphics, contentX(), topPos + 25, 66, "浏览挂单", () -> {
            marketCreate = false;
            clearSelection();
            rebuildShopWidgets();
            requestCurrent();
        });
        drawAction(graphics, contentX() + 72, topPos + 25, 66, "上架物品", () -> {
            marketCreate = true;
            clearSelection();
            scroll = 0;
            rebuildShopWidgets();
        });
        if (marketCreate) {
            drawSelectionActions(graphics, topPos + 66, true);
            drawInventory(graphics, contentX(), topPos + 88, mouseX, mouseY);
            return;
        }
        List<ShopPackets.MarketEntry> entries = ShopClientState.market();
        int listY = topPos + 68;
        int bottom = topPos + imageHeight - 28;
        int visible = Math.max(1, (bottom - listY) / GuiStyle.ROW_HEIGHT);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, entries.size() - visible)));
        graphics.enableScissor(contentX(), listY, contentX() + contentWidth(), bottom);
        if (entries.isEmpty()) graphics.drawString(font, "暂无挂单，可切换到“上架物品”创建", contentX() + 8, listY + 10,
                GuiStyle.TEXT_MUTED, false);
        for (int i = scroll; i < entries.size() && i < scroll + visible; i++) {
            ShopPackets.MarketEntry entry = entries.get(i);
            int y = listY + (i - scroll) * GuiStyle.ROW_HEIGHT;
            int x = contentX();
            int w = contentWidth();
            graphics.blitSprite(GuiStyle.CARD, x, y, w, GuiStyle.ROW_HEIGHT - 2);
            renderStackSafe(graphics, entry.stack(), x + 4, y + 5, true);
            if (contains(x + 3, y + 3, 20, 20, mouseX, mouseY)) hoveredStack = entry.stack();
            String name = safeStackName(entry.stack(), BuiltInRegistries.ITEM.getKey(entry.stack().getItem()).toString())
                    + " ×" + entry.remainingCount();
            graphics.drawString(font, font.plainSubstrByWidth(name, Math.max(40, w - 130), false), x + 25, y + 4,
                    GuiStyle.TEXT_PRIMARY, false);
            graphics.drawString(font, font.plainSubstrByWidth("卖家：" + entry.sellerName(), Math.max(40, w - 130), false),
                    x + 25, y + 15, GuiStyle.TEXT_MUTED, false);
            graphics.drawString(font, entry.unitPrice() + " 点/个", x + w - 118, y + 18, GuiStyle.GOLD, false);
            boolean own = minecraft.player != null && entry.sellerUuid().equals(minecraft.player.getUUID());
            if (own) {
                drawAction(graphics, x + w - 56, y + 4, 52, "撤单", () -> PacketDistributor.sendToServer(new ShopPackets.MarketCancel(entry.listingId())));
            } else {
                drawAction(graphics, x + w - 78, y + 4, 22, "1", () -> marketBuy(entry, 1));
                drawAction(graphics, x + w - 53, y + 4, 22, "16", () -> marketBuy(entry, 16));
                drawAction(graphics, x + w - 28, y + 4, 24, "组", () -> marketBuy(entry, 64));
            }
        }
        graphics.disableScissor();
        drawPagination(graphics, ShopClientState.marketPage(), ShopClientState.marketTotalPages(), bottom + 3, page -> {
            if (minecraft.getConnection() != null) PacketDistributor.sendToServer(new ShopPackets.MarketRequest(page, searchText));
        });
    }

    private void drawSelectionActions(GuiGraphics graphics, int y, boolean market) {
        if (!market && !batchSelectedSlots.isEmpty()) {
            pruneBatchSelection();
            if (!batchSelectedSlots.isEmpty()) {
                int cancelWidth = 38;
                int sellWidth = 64;
                int actionsWidth = cancelWidth + sellWidth + 4;
                String selected = "已选 " + batchSelectedSlots.size() + " 种（整槽）";
                graphics.drawString(font, font.plainSubstrByWidth(selected, contentWidth() - actionsWidth - 4, false),
                        contentX(), y + 5, GuiStyle.TEXT_PRIMARY, false);
                drawAction(graphics, contentX() + contentWidth() - actionsWidth, y, sellWidth, "出售全部", this::confirmBatchSell);
                drawAction(graphics, contentX() + contentWidth() - cancelWidth, y, cancelWidth, "取消", () -> batchSelectedSlots.clear());
                return;
            }
        }
        if (selectedSlot < 0 || selectedSlot >= 36 || menu.getSlot(selectedSlot).getItem().isEmpty()) {
            selectedSlot = -1;
            String hint = market ? "输入单价，点选物品后再点上架数量" : "普通点击单选；Shift+左键多选；红框为已选物品";
            if (!selectedCategoryId.isEmpty() && !hasVisibleInventoryItems()) hint = "此分类下背包暂无匹配物品";
            graphics.drawString(font, font.plainSubstrByWidth(hint, contentWidth(), false), contentX(), y + 5,
                    GuiStyle.TEXT_MUTED, false);
            return;
        }
        String verb = market ? "上架" : "出售";
        int gap = 4;
        int cancelWidth = 38;
        int width = Math.max(42, Math.min(64, (contentWidth() - cancelWidth - gap * 3) / 3));
        drawAction(graphics, contentX(), y, width, verb + "1", () -> confirmSelected(ShopClickType.LEFT));
        drawAction(graphics, contentX() + width + gap, y, width, verb + "16", () -> confirmSelected(ShopClickType.RIGHT));
        drawAction(graphics, contentX() + (width + gap) * 2, y, width, verb + "组", () -> confirmSelected(ShopClickType.SHIFT));
        drawAction(graphics, contentX() + (width + gap) * 3, y, cancelWidth, "取消", () -> selectedSlot = -1);
    }

    private void confirmSelected(ShopClickType type) {
        if (selectedSlot < 0 || selectedSlot >= 36 || minecraft.getConnection() == null) return;
        ItemStack stack = menu.getSlot(selectedSlot).getItem();
        if (stack.isEmpty()) {
            selectedSlot = -1;
            return;
        }
        if (tab == 1) {
            PacketDistributor.sendToServer(new ShopPackets.SellItem(selectedSlot, type.id()));
            return;
        }
        if (tab != 2 || !marketCreate) return;
        int unitPrice = parseNumber(unitPriceBox);
        if (unitPrice <= 0) {
            localNotice = "请先输入大于 0 的托管单价";
            return;
        }
        int count = Math.min(type.requestedAmount(stack.getCount(), stack.getMaxStackSize()), stack.getCount());
        localNotice = "";
        PacketDistributor.sendToServer(new ShopPackets.MarketCreate(selectedSlot, unitPrice, count));
    }

    private void marketBuy(ShopPackets.MarketEntry entry, int requested) {
        int count = Math.min(requested, entry.remainingCount());
        if (minecraft.getConnection() != null) PacketDistributor.sendToServer(new ShopPackets.MarketBuy(entry.listingId(), count));
    }

    private void drawInventory(GuiGraphics graphics, int originX, int originY, int mouseX, int mouseY) {
        for (int i = 0; i < 36; i++) {
            Rect rect = slotRect(i, originX, originY);
            graphics.blitSprite(GuiStyle.SLOT, rect.x(), rect.y(), 18, 18);
            ItemStack stack = menu.getSlot(i).getItem();
            if (!stack.isEmpty() && matchesSelectedCategory(stack)) {
                renderStackSafe(graphics, stack, rect.x() + 1, rect.y() + 1, true);
                if (i == selectedSlot || (tab == 1 && batchSelectedSlots.contains(i))) {
                    graphics.renderOutline(rect.x() - 2, rect.y() - 2, 22, 22, GuiStyle.SELECTION_RED);
                    graphics.renderOutline(rect.x() - 1, rect.y() - 1, 20, 20, GuiStyle.SELECTION_RED);
                }
                if (contains(rect.x(), rect.y(), 18, 18, mouseX, mouseY)) hoveredStack = stack;
            }
        }
    }

    private void confirmBatchSell() {
        pruneBatchSelection();
        if (batchSelectedSlots.isEmpty() || minecraft.getConnection() == null) return;
        PacketDistributor.sendToServer(new ShopPackets.BatchSellItem(List.copyOf(batchSelectedSlots)));
    }

    private void pruneBatchSelection() {
        batchSelectedSlots.removeIf(slot -> slot < 0 || slot >= 36
                || menu.getSlot(slot).getItem().isEmpty()
                || !matchesSelectedCategory(menu.getSlot(slot).getItem()));
    }

    private Rect slotRect(int index, int originX, int originY) {
        int col = index < 27 ? index % 9 : index - 27;
        int row = index < 27 ? index / 9 : 3;
        return new Rect(originX + col * 18, originY + row * 18 + (index >= 27 ? 4 : 0), 18, 18);
    }

    private void drawAction(GuiGraphics graphics, int x, int y, int width, String label, Runnable action) {
        graphics.blitSprite(GuiStyle.BUTTON, x, y, width, 18);
        graphics.drawCenteredString(font, font.plainSubstrByWidth(label, width - 4, false), x + width / 2, y + 5,
                GuiStyle.TEXT_PRIMARY);
        hits.add(new Hit(x, y, width, 18, action));
    }

    private void drawPagination(GuiGraphics graphics, int page, int total, int y, java.util.function.IntConsumer request) {
        String text = "第 " + (page + 1) + " / " + Math.max(1, total) + " 页";
        int center = contentX() + contentWidth() / 2;
        graphics.drawCenteredString(font, text, center, y + 5, GuiStyle.TEXT_SECONDARY);
        if (page > 0) drawAction(graphics, contentX(), y, 48, "上一页", () -> request.accept(page - 1));
        if (page + 1 < total) drawAction(graphics, contentX() + contentWidth() - 48, y, 48, "下一页", () -> request.accept(page + 1));
    }

    private int parseNumber(EditBox box) {
        if (box == null) return -1;
        try {
            long value = Long.parseLong(box.getValue());
            return value > Integer.MAX_VALUE ? -1 : (int) value;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private int lastMouseX;
    private int lastMouseY;

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        lastMouseX = (int) mouseX;
        lastMouseY = (int) mouseY;
        if (usesCategories() && maxCategoryScroll() > 0 && isCategoryScrollbar(mouseX, mouseY)) {
            categoryDragging = true;
            updateCategoryScroll(mouseY);
            return true;
        }
        for (Hit hit : List.copyOf(hits)) {
            if (contains(hit.x(), hit.y(), hit.width(), hit.height(), (int) mouseX, (int) mouseY)) {
                hit.action().run();
                return true;
            }
        }
        if (tab == 1 || (tab == 2 && marketCreate)) {
            int originY = topPos + (tab == 1 ? ShopMenu.SLOT_Y : 88);
            for (int i = 0; i < 36; i++) {
                Rect rect = slotRect(i, contentX(), originY);
                if (contains(rect.x(), rect.y(), 18, 18, (int) mouseX, (int) mouseY)) {
                    ItemStack stack = menu.getSlot(i).getItem();
                    if (stack.isEmpty() || !matchesSelectedCategory(stack)) return true;
                    if (tab == 1 && button == 0 && hasShiftDown()) {
                        if (batchSelectedSlots.isEmpty() && selectedSlot >= 0) {
                            batchSelectedSlots.add(selectedSlot);
                            selectedSlot = -1;
                        }
                        if (!batchSelectedSlots.add(i)) batchSelectedSlots.remove(i);
                    } else {
                        batchSelectedSlots.clear();
                        selectedSlot = selectedSlot == i ? -1 : i;
                    }
                    localNotice = "";
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean isCategoryScrollbar(double mouseX, double mouseY) {
        int scrollX = categoryRailX() + 23;
        return mouseX >= scrollX && mouseX <= scrollX + 8
                && mouseY >= categoryRailY() && mouseY <= categoryRailBottom();
    }

    private void updateCategoryScroll(double mouseY) {
        int height = categoryRailBottom() - categoryRailY();
        int thumbHeight = categories.size() <= categoryVisibleCount() ? height
                : Math.max(16, height * categoryVisibleCount() / categories.size());
        int travel = Math.max(1, height - thumbHeight);
        double ratio = (mouseY - categoryRailY() - thumbHeight / 2.0) / travel;
        categoryScroll = (int) Math.round(ratio * maxCategoryScroll());
        categoryScroll = Math.max(0, Math.min(categoryScroll, maxCategoryScroll()));
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (categoryDragging && button == 0) {
            updateCategoryScroll(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (categoryDragging && button == 0) {
            categoryDragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (usesCategories() && mouseX >= categoryRailX() - 2 && mouseX <= leftPos + imageWidth
                && mouseY >= categoryRailY() && mouseY <= categoryRailBottom()) {
            categoryScroll = Math.max(0, Math.min(maxCategoryScroll(), categoryScroll - (int) Math.signum(vertical)));
            return true;
        }
        if (mouseX >= contentX() && mouseX <= contentX() + contentWidth() && tab != 1 && !(tab == 2 && marketCreate)) {
            scroll = Math.max(0, scroll - (int) Math.signum(vertical));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            requestClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void requestClose() {
        if (closeRequested) return;
        closeRequested = true;
        if (minecraft.getConnection() != null) PacketDistributor.sendToServer(new ShopPackets.CloseShop());
    }

    @Override
    public void onClose() {
        requestClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static boolean contains(int x, int y, int width, int height, int mouseX, int mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private record Hit(int x, int y, int width, int height, Runnable action) { }
    private record Rect(int x, int y, int width, int height) { }
}
