package com.hezhuji.shop;

import com.hezhuji.shop.config.ShopConfigManager;
import com.hezhuji.shop.market.MarketService;
import com.hezhuji.shop.network.ShopPackets;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.Set;

public final class ShopService {
    public static final int PAGE_SIZE = 20;

    private ShopService() {
    }

    public static void open(ServerPlayer player) {
        OptionalInt opened = player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> new ShopMenu(id, inventory), Component.translatable("menu.hezhuji_shop.shop")));
        if (opened.isPresent()) {
            PointsService.sync(player);
            syncCatalog(player, 0, 0, "", "");
        }
    }

    public static void result(ServerPlayer player, boolean success, String message) {
        PacketDistributor.sendToPlayer(player, new ShopPackets.OperationResult(success, message));
        if (success) {
            player.displayClientMessage(Component.literal(message), false);
        }
    }

    public static void sell(ServerPlayer player, int menuSlot, ShopClickType click) {
        Inventory inventory = player.getInventory();
        int inventorySlot = ShopMenu.toInventorySlot(menuSlot);
        if (!InventoryUtil.validSlot(inventorySlot)) {
            result(player, false, "出售失败：无效的背包槽位");
            return;
        }
        ItemStack stack = inventory.getItem(inventorySlot);
        if (stack.isEmpty()) {
            result(player, false, "出售失败：该槽位为空");
            return;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        PriceEntry price = ShopConfigManager.tradeable(id);
        if (price == null) {
            result(player, false, "该物品未上架或已下架，不能出售：" + id);
            return;
        }
        int amount = click.requestedAmount(stack.getCount(), stack.getMaxStackSize());
        if (amount <= 0 || amount > stack.getCount()) {
            result(player, false, "出售失败：物品数量不足");
            return;
        }
        ItemStack soldStack = stack.copyWithCount(amount);
        long gain = saleSubtotal(amount, price.sellPrice());
        if (PointsService.get(player) + gain > Integer.MAX_VALUE) {
            result(player, false, "出售失败：点数余额已达到上限");
            return;
        }
        ItemStack[] backup = InventoryUtil.snapshot(inventory);
        int oldBalance = PointsService.get(player);
        try {
            stack.shrink(amount);
            inventory.setItem(inventorySlot, stack);
            inventory.setChanged();
            if (!PointsService.add(player, gain)) {
                InventoryUtil.restore(inventory, backup);
                result(player, false, "出售失败：点数结算失败，物品已恢复");
                return;
            }
            syncSlots(player);
            result(player, true, "已出售 " + amount + " 个「" + displayName(soldStack) + "」，获得 " + gain + " 点");
        } catch (RuntimeException e) {
            InventoryUtil.restore(inventory, backup);
            PointsService.set(player, oldBalance);
            syncSlots(player);
            HezhujiShop.LOGGER.error("[hezhuji_shop] Sell transaction failed and was rolled back", e);
            result(player, false, "出售事务失败，已回滚");
        }
    }

    public record SaleLine(int inventorySlot, ItemStack displayStack, int amount, int unitPrice) {
        public SaleLine {
            displayStack = displayStack.copyWithCount(amount);
        }

        public long subtotal() {
            return saleSubtotal(amount, unitPrice);
        }
    }

    public static long saleSubtotal(int amount, int unitPrice) {
        return Math.max(0, amount) * (long) Math.max(0, unitPrice);
    }

    /** Sells the complete current stack of every selected menu slot, with an all-or-nothing transaction. */
    public static void batchSell(ServerPlayer player, List<Integer> menuSlots) {
        if (menuSlots == null || menuSlots.isEmpty() || menuSlots.size() > 36) {
            result(player, false, "批量出售失败：请选择 1–36 个背包槽位");
            return;
        }
        Inventory inventory = player.getInventory();
        List<SaleLine> lines = new ArrayList<>();
        Set<Integer> uniqueSlots = new LinkedHashSet<>();
        long totalGain = 0;
        long totalItems = 0;
        for (int menuSlot : menuSlots) {
            int inventorySlot = ShopMenu.toInventorySlot(menuSlot);
            if (!InventoryUtil.validSlot(inventorySlot) || !uniqueSlots.add(inventorySlot)) {
                result(player, false, "批量出售失败：槽位无效或重复，未出售任何物品");
                return;
            }
            ItemStack stack = inventory.getItem(inventorySlot);
            if (stack.isEmpty()) {
                result(player, false, "批量出售失败：选中的槽位已经为空，未出售任何物品");
                return;
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            PriceEntry price = ShopConfigManager.tradeable(id);
            if (price == null) {
                result(player, false, "批量出售失败：" + id + " 未上架或已下架，整批未结算");
                return;
            }
            SaleLine line = new SaleLine(inventorySlot, stack, stack.getCount(), price.sellPrice());
            lines.add(line);
            totalGain += line.subtotal();
            totalItems += line.amount();
            if (totalGain > Integer.MAX_VALUE || PointsService.get(player) + totalGain > Integer.MAX_VALUE) {
                result(player, false, "批量出售失败：点数余额将达到上限，整批未结算");
                return;
            }
        }
        String successMessage = batchSummary(lines, totalItems, totalGain);
        ItemStack[] backup = InventoryUtil.snapshot(inventory);
        int oldBalance = PointsService.get(player);
        try {
            for (SaleLine line : lines) {
                ItemStack current = inventory.getItem(line.inventorySlot());
                if (current.getCount() != line.amount()
                        || !ItemStack.isSameItemSameComponents(current, line.displayStack())) {
                    throw new IllegalStateException("Selected sale slot changed before settlement");
                }
                current.shrink(line.amount());
                inventory.setItem(line.inventorySlot(), current);
            }
            inventory.setChanged();
            if (!PointsService.add(player, totalGain)) {
                InventoryUtil.restore(inventory, backup);
                syncSlots(player);
                result(player, false, "批量出售失败：点数结算失败，物品已恢复");
                return;
            }
            syncSlots(player);
            result(player, true, successMessage);
        } catch (RuntimeException e) {
            InventoryUtil.restore(inventory, backup);
            PointsService.set(player, oldBalance);
            syncSlots(player);
            HezhujiShop.LOGGER.error("[hezhuji_shop] Batch sell transaction failed and was rolled back", e);
            result(player, false, "批量出售事务失败，点数与物品已回滚");
        }
    }

    private static String batchSummary(List<SaleLine> lines, long totalItems, long totalGain) {
        StringBuilder details = new StringBuilder();
        int included = 0;
        for (SaleLine line : lines) {
            String part = displayName(line.displayStack()) + "×" + line.amount() + "×" + line.unitPrice()
                    + "=" + line.subtotal();
            if (details.length() + part.length() > 300) break;
            if (!details.isEmpty()) details.append("；");
            details.append(part);
            included++;
        }
        if (included < lines.size()) details.append(" 等 ").append(lines.size() - included).append(" 种");
        return "批量出售 " + lines.size() + " 种/" + totalItems + " 个，获得 " + totalGain + " 点：" + details;
    }

    private static String displayName(ItemStack stack) {
        try {
            return stack.getHoverName().getString();
        } catch (RuntimeException e) {
            return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        }
    }

    public static void buy(ServerPlayer player, String itemId, String variantKey, ShopClickType click) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null) {
            result(player, false, "购买失败：物品 ID 无效");
            return;
        }
        PriceEntry price = ShopConfigManager.tradeable(id);
        Item item = ShopConfigManager.item(id).orElse(null);
        if (price == null || item == null) {
            result(player, false, "该商品未上架、已下架或已失效：" + itemId);
            return;
        }
        ItemVariants.Variant variant = ItemVariants.find(player, item, variantKey);
        if (variant == null) {
            result(player, false, "购买失败：物品变体已变化，请刷新目录后重试");
            return;
        }
        ItemStack template = variant.stack().copy();
        int amount = click.requestedAmount(template.getMaxStackSize(), template.getMaxStackSize());
        template.setCount(amount);
        long cost = (long) amount * price.buyPrice();
        if (cost > Integer.MAX_VALUE || !PointsService.canAfford(player, cost)) {
            result(player, false, "购买失败：点数不足，需要 " + cost + " 点");
            return;
        }
        Inventory inventory = player.getInventory();
        if (!InventoryUtil.canFit(inventory, template)) {
            result(player, false, "购买失败：背包空间不足，未扣除点数");
            return;
        }
        ItemStack[] backup = InventoryUtil.snapshot(inventory);
        int oldBalance = PointsService.get(player);
        try {
            if (!PointsService.deduct(player, cost)) {
                result(player, false, "购买失败：点数余额已变化");
                return;
            }
            if (!InventoryUtil.insert(inventory, template)) {
                PointsService.set(player, oldBalance);
                InventoryUtil.restore(inventory, backup);
                result(player, false, "发货失败，点数与背包已回滚");
                return;
            }
            syncSlots(player);
            result(player, true, "已购买 " + amount + " 个「" + template.getHoverName().getString() + "」，花费 " + cost + " 点");
        } catch (RuntimeException e) {
            PointsService.set(player, oldBalance);
            InventoryUtil.restore(inventory, backup);
            syncSlots(player);
            HezhujiShop.LOGGER.error("[hezhuji_shop] Buy transaction failed and was rolled back", e);
            result(player, false, "购买事务失败，已回滚");
        }
    }

    public static void syncCatalog(ServerPlayer player, int requestedView, int requestedPage, String filter, String category) {
        if (!(player.containerMenu instanceof ShopMenu menu)) return;
        int view = requestedView;
        if (view >= 3 && !player.hasPermissions(3)) {
            HezhujiShop.LOGGER.warn("[hezhuji_shop] Rejected admin catalog request from {}", player.getGameProfile().getName());
            view = 0;
        }
        if (view < 0 || view > 5) view = 0;
        String safeFilter = filter == null ? "" : filter.toLowerCase(Locale.ROOT).trim();
        String safeCategory = category == null ? "" : category.trim();
        CreativeCategories.Content categoryContent = CreativeCategories.serverContent(player, safeCategory);
        Set<Item> categoryItems = safeCategory.isEmpty() ? null : categoryContent.items();
        List<ShopPackets.CatalogEntry> matches = new ArrayList<>();
        for (String id : ShopConfigManager.catalog(view)) {
            PriceEntry price = ShopConfigManager.price(id);
            ResourceLocation location = ResourceLocation.tryParse(id);
            Item item = location == null ? null : ShopConfigManager.item(location).orElse(null);
            String status;
            if (location == null || !ShopConfigManager.isRecognized(location)) status = "invalid";
            else if (price == null) status = "unlisted";
            else status = price.enabled() ? "listed" : "disabled";
            int buy = price == null ? 0 : price.buyPrice();
            int sell = price == null ? 0 : price.sellPrice();
            boolean enabled = price != null && price.enabled();
            if (item == null) {
                if (categoryItems == null && matchesVariant(id, ItemStack.EMPTY, safeFilter)) {
                    matches.add(new ShopPackets.CatalogEntry(id, "", ItemStack.EMPTY, buy, sell, enabled, status));
                }
                continue;
            }
            if (!matchesCategory(id, categoryItems)) continue;
            for (ItemVariants.Variant variant : ItemVariants.of(player, categoryContent, item)) {
                if (!matchesVariant(id, variant.stack(), safeFilter)) continue;
                matches.add(new ShopPackets.CatalogEntry(id, variant.key(), variant.stack(), buy, sell, enabled, status));
            }
        }
        int totalPages = Math.max(1, (matches.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));
        int from = page * PAGE_SIZE;
        int to = Math.min(matches.size(), from + PAGE_SIZE);
        List<ShopPackets.CatalogEntry> entries = new ArrayList<>(matches.subList(from, to));
        menu.catalogState(view, page, safeFilter, safeCategory);
        PacketDistributor.sendToPlayer(player, new ShopPackets.CatalogSync(view, page, totalPages, entries));
    }

    private static boolean matchesCategory(String id, Set<Item> categoryItems) {
        if (categoryItems == null) return true;
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) return false;
        Item item = ShopConfigManager.item(location).orElse(null);
        return item != null && categoryItems.contains(item);
    }

    private static boolean matchesVariant(String id, ItemStack stack, String filter) {
        if (filter.isEmpty() || id.toLowerCase(Locale.ROOT).contains(filter)) return true;
        if (stack.isEmpty()) return false;
        try {
            return stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(filter);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static void adminList(ServerPlayer player, String id, int buy, int sell) {
        if (!validPrices(player, buy, sell)) return;
        boolean ok = ShopConfigManager.listItem(id, buy, sell);
        result(player, ok, ok ? "已上架并写入当前最高优先级配置：" + id : "上架失败：物品未识别、ID 无效或文件写入失败");
        if (ok) syncOpenMenus(player);
    }

    public static void adminSetPrice(ServerPlayer player, String id, int buy, int sell) {
        if (!validPrices(player, buy, sell)) return;
        boolean ok = ShopConfigManager.setPrice(id, buy, sell);
        result(player, ok, ok ? "价格已写入当前最高优先级配置：" + id : "价格写入失败：ID 无效或文件不可写");
        if (ok) syncOpenMenus(player);
    }

    public static void adminUnlist(ServerPlayer player, String id) {
        boolean ok = ShopConfigManager.unlist(id);
        result(player, ok, ok ? "已下架但保留价格条目：" + id : "下架失败：价格条目不存在");
        if (ok) syncOpenMenus(player);
    }

    public static void adminReload(ServerPlayer player) {
        boolean ok = ShopConfigManager.reload(player.server.getResourceManager());
        result(player, ok, ok ? "商店配置与识别全集已完整重建" : "重载失败，已保留上一份有效配置；请查看日志");
        if (ok) syncOpenMenus(player);
    }

    private static boolean validPrices(ServerPlayer player, int buy, int sell) {
        if (buy < 0 || sell < 0) {
            result(player, false, "买卖价格必须是非负整数");
            return false;
        }
        return true;
    }

    public static void syncOpenMenus(ServerPlayer actor) {
        syncOpenMenus(actor.server);
    }

    public static void syncOpenMenus(net.minecraft.server.MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.containerMenu instanceof ShopMenu menu) {
                if (menu.view() == 2) MarketService.sync(player, menu.marketPage(), menu.marketFilter());
                else syncCatalog(player, menu.view(), menu.page(), menu.filter(), menu.category());
            }
        }
    }

    private static void syncSlots(ServerPlayer player) {
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        player.inventoryMenu.broadcastChanges();
    }
}
