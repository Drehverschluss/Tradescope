package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.stall.StallSign;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.stall.StallText;
import com.drehverschluss.tradescope.stall.StallText.Line;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** One line above the stall, shown as it will look. It takes exactly as much as a sign of the game does. */
final class StallTextField extends EditBox {
    private static final int PADDING_X = 4, PADDING_Y = 4;
    private static final String DOTS = "...";

    private final Font font;
    private final Supplier<Line> line;
    private final Supplier<Style> style;
    /** Pale, as long as nothing is written anywhere. */
    @Nullable
    Component hint;

    StallTextField(Font font, int x, int y, int width, int height, Supplier<Line> line, Supplier<Style> style) {
        super(font, x, y, width, height, Component.translatable("tradescope.stall.window.text"));
        this.font = font;
        this.line = line;
        this.style = style;
        setBordered(false);
        setMaxLength(StallText.MAX_LENGTH);
        setFilter(typed -> StallSign.fits(line.get().withText(typed)));
        setFormatter((part, from) -> line.get().withText(part).component().getVisualOrderText());
    }

    /** The preview below shows all of it. */
    private String shortened(String text) {
        return font.width(text) <= getInnerWidth() ? text : font.plainSubstrByWidth(text, getInnerWidth() - font.width(DOTS)) + DOTS;
    }

    @Override
    public int getInnerWidth() {
        return width - 2 * PADDING_X + 1;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        super.onClick(mouseX - PADDING_X, mouseY);
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.blitSprite(style.get().sprite(isFocused() ? StyleSprite.TEXT_FIELD_FOCUSED : StyleSprite.TEXT_FIELD), getX(), getY(), width, height);
        graphics.pose().pushPose();
        graphics.pose().translate(PADDING_X, PADDING_Y, 0);
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        if (getValue().isEmpty() && !isFocused() && hint != null) graphics.drawString(font, shortened(hint.getString()), getX(), getY(), style.get().color(StyleColor.SEARCH_HINT), false);
        graphics.pose().popPose();
    }
}
