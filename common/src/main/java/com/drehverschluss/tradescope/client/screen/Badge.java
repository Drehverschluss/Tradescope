package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import net.minecraft.client.gui.GuiGraphics;

/** A small sign with a discount or surcharge. */
final class Badge {
    private Badge() {}

    static String text(int percent) {
        return (percent > 0 ? "+" : "") + percent + "%";
    }

    static int width(int percent) {
        return TinyFont.width(text(percent)) + 4;
    }

    /** @param y one below the upper edge, the sign is 9 high */
    static void draw(GuiGraphics graphics, Style style, int x, int y, int percent, boolean good) {
        int width = width(percent);
        graphics.fill(x, y - 1, x + width, y + 8, style.color(StyleColor.BADGE_BORDER));
        graphics.fill(x + 1, y, x + width - 1, y + 7, style.color(good ? StyleColor.BADGE_GOOD : StyleColor.BADGE_BAD));
        TinyFont.draw(graphics, text(percent), x + 2, y + 1, style.color(good ? StyleColor.BADGE_GOOD_TEXT : StyleColor.BADGE_BAD_TEXT));
    }
}
