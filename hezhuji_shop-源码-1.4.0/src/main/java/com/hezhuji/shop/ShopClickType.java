package com.hezhuji.shop;

public enum ShopClickType {
    LEFT,
    RIGHT,
    SHIFT;

    public static ShopClickType fromId(int id) {
        return switch (id) {
            case 1 -> RIGHT;
            case 2 -> SHIFT;
            default -> LEFT;
        };
    }

    public int id() {
        return ordinal();
    }

    public int requestedAmount(int available, int maxStackSize) {
        return switch (this) {
            case LEFT -> Math.min(1, available);
            case RIGHT -> Math.min(16, available);
            case SHIFT -> Math.min(Math.max(1, maxStackSize), available);
        };
    }
}
