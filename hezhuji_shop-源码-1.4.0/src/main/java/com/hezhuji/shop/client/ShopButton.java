package com.hezhuji.shop.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

public final class ShopButton extends AbstractWidget {
    private final Runnable action;
    private boolean selected;

    public ShopButton(int x, int y, int width, int height, Component label, Runnable action) {
        super(x, y, width, height, label);
        this.action = action;
    }

    public void selected(boolean value) {
        selected = value;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        playDownSound(Minecraft.getInstance().getSoundManager());
        action.run();
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.blitSprite(selected || isHoveredOrFocused() ? GuiStyle.BUTTON_ACTIVE : GuiStyle.BUTTON,
                getX(), getY(), getWidth(), getHeight());
        int color = active ? GuiStyle.TEXT_PRIMARY : GuiStyle.TEXT_MUTED;
        String text = Minecraft.getInstance().font.plainSubstrByWidth(getMessage().getString(), getWidth() - 6, false);
        graphics.drawCenteredString(Minecraft.getInstance().font, text, getX() + getWidth() / 2,
                getY() + (getHeight() - 8) / 2, color);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
