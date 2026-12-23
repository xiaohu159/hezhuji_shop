package com.hezhuji.shop.client;

import com.hezhuji.shop.HezhujiShop;
import net.minecraft.resources.ResourceLocation;

public final class GuiStyle {
    public static final int NAV_WIDTH = 48;
    public static final int PANEL_MAX_WIDTH = 460;
    public static final int PANEL_MAX_HEIGHT = 260;
    public static final int PANEL_MIN_WIDTH = 280;
    public static final int CATEGORY_RAIL_RESERVE = 36;
    public static final int CATEGORY_BUTTON_SIZE = 22;
    public static final int CATEGORY_ROW_HEIGHT = 24;
    public static final int PANEL_MIN_HEIGHT = 190;
    public static final int SCREEN_MARGIN = 8;
    public static final int TITLE_HEIGHT = 20;
    public static final int CONTENT_PADDING = 8;
    public static final int NAV_TOP = 24;
    public static final int NAV_BUTTON_HEIGHT = 20;
    public static final int NAV_GAP = 2;
    public static final int ADMIN_BUTTON_HEIGHT = 18;
    public static final int ADMIN_GAP = 2;
    public static final int ADMIN_BOTTOM = 8;
    public static final int CLOSE_SIZE = 20;
    public static final int CLOSE_MARGIN = 6;
    public static final int SLOT_SIZE = 18;
    public static final int ROW_HEIGHT = 30;
    public static final int PAGE_SIZE = 20;

    public static final int TEXT_PRIMARY = 0xFFF3E9CF;
    public static final int TEXT_SECONDARY = 0xFFCFC3A7;
    public static final int TEXT_MUTED = 0xFFA99F88;
    public static final int TEXT_DARK = 0xFF302F27;
    public static final int TEXT_SUCCESS = 0xFFD6D78B;
    public static final int TEXT_ERROR = 0xFFE5A18B;
    public static final int GOLD = 0xFFD6B65B;
    public static final int SELECTION_RED = 0xFFFF3B30;
    public static final int HOVER = 0x55E7C76E;
    public static final int SHADOW = 0x66000000;
    public static final int EDIT_BACKGROUND = 0xFF373B31;
    public static final int EDIT_BORDER = 0xFF8B805F;

    public static final ResourceLocation PANEL = sprite("panel");
    public static final ResourceLocation BUTTON = sprite("button");
    public static final ResourceLocation BUTTON_ACTIVE = sprite("button_active");
    public static final ResourceLocation SLOT = sprite("slot");
    public static final ResourceLocation CARD = sprite("card");
    public static final ResourceLocation CARD_ACTIVE = sprite("card_active");

    private GuiStyle() {
    }

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(HezhujiShop.MODID, name);
    }
}
