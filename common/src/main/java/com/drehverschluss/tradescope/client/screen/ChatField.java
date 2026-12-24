package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.network.swap.SwapSay;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Where a player writes to the other one. The dark strip behind it belongs to the picture of the style. */
final class ChatField extends EditBox {
    private static final int PADDING_X = 3, PADDING_Y = 2, TEXT = 0xFFEBEBEB, HINT = 0xFF8C8C8C;

    private final Font font;

    ChatField(Font font, int x, int y, int width, int height, Component hint, ChatField before) {
        super(font, x, y, width, height, hint);
        this.font = font;
        setBordered(false);
        setMaxLength(SwapSay.MAX_LENGTH);
        setTextColor(TEXT);
        if (before != null) setValue(before.getValue());
    }

    @Override
    public int getInnerWidth() {
        return width - 2 * PADDING_X;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        super.onClick(mouseX - PADDING_X, mouseY);
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.pose().pushPose();
        graphics.pose().translate(PADDING_X, PADDING_Y, 0);
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        if (getValue().isEmpty() && !isFocused()) graphics.drawString(font, font.plainSubstrByWidth(getMessage().getString(), getInnerWidth()), getX(), getY(), HINT);
        graphics.pose().popPose();
    }
}
