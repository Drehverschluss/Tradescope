package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** A text field with the frame of the active style. */
final class SearchBox extends EditBox {
    private static final int PADDING_X = 3, PADDING_Y = 2;

    private final Font font;
    private boolean nothingFound;
    /** A list that has just been opened can be typed in at once: then the hint stands behind the cursor. */
    boolean hintWhileFocused;
    private static final int CURSOR_WIDTH = 7;
    Supplier<Style> style = Styles::active;

    SearchBox(Font font, int x, int y, int width, int height, SearchBox before) {
        super(font, x, y, width, height, Component.translatable("tradescope.screen.search"));
        this.font = font;
        setBordered(false);
        if (before != null) setValue(before.getValue());
    }

    void setNothingFound(boolean nothing) {
        nothingFound = nothing;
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
        Style style = this.style.get();
        graphics.blitSprite(style.sprite(isFocused() ? StyleSprite.SEARCH_FOCUSED : StyleSprite.SEARCH), getX(), getY(), width, height);
        setTextColor(style.color(nothingFound ? StyleColor.SEARCH_PROBLEM : StyleColor.SEARCH_TEXT));
        graphics.pose().pushPose();
        graphics.pose().translate(PADDING_X, PADDING_Y, 0);
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        if (getValue().isEmpty() && (!isFocused() || hintWhileFocused)) {
            graphics.drawString(font, font.plainSubstrByWidth(getMessage().getString(), getInnerWidth() - CURSOR_WIDTH), getX() + (isFocused() ? CURSOR_WIDTH : 0), getY(), style.color(StyleColor.SEARCH_HINT), false);
        }
        graphics.pose().popPose();
    }
}
