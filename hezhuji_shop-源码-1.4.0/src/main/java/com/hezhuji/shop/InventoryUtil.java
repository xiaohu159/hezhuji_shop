package com.hezhuji.shop;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class InventoryUtil {
    public static final int PLAYER_SLOTS = 36;

    private InventoryUtil() {
    }

    public static boolean validSlot(int slot) {
        return slot >= 0 && slot < PLAYER_SLOTS;
    }

    public static boolean canFit(Inventory inventory, ItemStack delivered) {
        if (delivered.isEmpty()) return true;
        int remaining = delivered.getCount();
        int max = delivered.getMaxStackSize();
        for (int i = 0; i < PLAYER_SLOTS; i++) {
            ItemStack slot = inventory.getItem(i);
            if (slot.isEmpty()) {
                remaining -= max;
            } else if (ItemStack.isSameItemSameComponents(slot, delivered) && slot.getCount() < slot.getMaxStackSize()) {
                remaining -= slot.getMaxStackSize() - slot.getCount();
            }
            if (remaining <= 0) return true;
        }
        return false;
    }

    public static boolean insert(Inventory inventory, ItemStack delivered) {
        if (delivered.isEmpty()) return true;
        ItemStack remaining = delivered.copy();
        for (int i = 0; i < PLAYER_SLOTS && !remaining.isEmpty(); i++) {
            ItemStack slot = inventory.getItem(i);
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, remaining) && slot.getCount() < slot.getMaxStackSize()) {
                int move = Math.min(remaining.getCount(), slot.getMaxStackSize() - slot.getCount());
                slot.grow(move);
                remaining.shrink(move);
                inventory.setItem(i, slot);
            }
        }
        for (int i = 0; i < PLAYER_SLOTS && !remaining.isEmpty(); i++) {
            if (inventory.getItem(i).isEmpty()) {
                int move = Math.min(remaining.getCount(), remaining.getMaxStackSize());
                ItemStack placed = remaining.copy();
                placed.setCount(move);
                inventory.setItem(i, placed);
                remaining.shrink(move);
            }
        }
        inventory.setChanged();
        return remaining.isEmpty();
    }

    public static ItemStack[] snapshot(Inventory inventory) {
        ItemStack[] result = new ItemStack[PLAYER_SLOTS];
        for (int i = 0; i < PLAYER_SLOTS; i++) result[i] = inventory.getItem(i).copy();
        return result;
    }

    public static void restore(Inventory inventory, ItemStack[] snapshot) {
        for (int i = 0; i < PLAYER_SLOTS; i++) inventory.setItem(i, snapshot[i].copy());
        inventory.setChanged();
    }
}
