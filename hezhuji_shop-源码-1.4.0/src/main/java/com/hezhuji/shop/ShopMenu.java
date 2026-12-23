package com.hezhuji.shop;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public class ShopMenu extends AbstractContainerMenu {
    public static final int SLOT_X = 58;
    public static final int SLOT_Y = 46;

    private int view;
    private int page;
    private int marketPage;
    private String filter = "";
    private String category = "";
    private String marketFilter = "";

    public ShopMenu(int containerId, Inventory inventory) {
        super(ModRegistries.SHOP_MENU.get(), containerId);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int inventoryIndex = 9 + row * 9 + col;
                addSlot(new Slot(inventory, inventoryIndex, SLOT_X + col * 18, SLOT_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, SLOT_X + col * 18, SLOT_Y + 58 + col * 0));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        // Inventory rearrangement is disabled inside this custom shop menu. Selling has its own server-only payload.
    }

    /**
     * Converts the wire/menu slot used by the shop UI to the real Player Inventory index.
     * Vanilla player-container order is main inventory (9..35), then hotbar (0..8).
     */
    public static int toInventorySlot(int menuSlot) {
        if (menuSlot >= 0 && menuSlot < 27) return menuSlot + 9;
        if (menuSlot >= 27 && menuSlot < 36) return menuSlot - 27;
        return -1;
    }

    @Override
    public boolean stillValid(Player player) {
        return !player.isSpectator();
    }

    public int view() { return view; }
    public int page() { return page; }
    public int marketPage() { return marketPage; }
    public String filter() { return filter; }
    public String category() { return category; }
    public String marketFilter() { return marketFilter; }

    public void catalogState(int view, int page, String filter, String category) {
        this.view = view;
        this.page = page;
        this.filter = filter;
        this.category = category;
    }

    public void marketState(int page, String filter) {
        this.view = 2;
        this.marketPage = page;
        this.marketFilter = filter;
    }
}
