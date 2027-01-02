package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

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
        draw(graphics, style, x, y, percent, good ? StyleColor.BADGE_GOOD : StyleColor.BADGE_BAD, good ? StyleColor.BADGE_GOOD_TEXT : StyleColor.BADGE_BAD_TEXT);
    }

    /** In gold: a sale, or what the merchant looks for today. */
    static void drawSale(GuiGraphics graphics, Style style, int x, int y, int percent) {
        draw(graphics, style, x, y, percent, StyleColor.BADGE_SALE, StyleColor.BADGE_SALE_TEXT);
    }

    private static void draw(GuiGraphics graphics, Style style, int x, int y, int percent, StyleColor color, StyleColor text) {
        Bundle.areas(graphics, () -> {
            ground(graphics, style, x, y, width(percent), color);
            TinyFont.draw(graphics, text(percent), x + 2, y + 1, style.color(text));
        });
    }

    private static void ground(GuiGraphics graphics, Style style, int x, int y, int width, StyleColor color) {
        graphics.fill(x, y - 1, x + width, y + 8, style.color(StyleColor.BADGE_BORDER));
        graphics.fill(x + 1, y, x + width - 1, y + 7, style.color(color));
    }

    /** A sign with a word. In other alphabets it needs the font of the game. */
    static int width(Font font, Component word) {
        return (TinyFont.canWrite(word.getString()) ? TinyFont.width(word.getString()) : font.width(word)) + 4;
    }

    static void draw(GuiGraphics graphics, Font font, Style style, int x, int y, Component word, StyleColor color, StyleColor text) {
        Bundle.areas(graphics, () -> {
            if (style.color(color) >>> 24 != 0) ground(graphics, style, x, y, width(font, word), color);
            if (TinyFont.canWrite(word.getString())) TinyFont.draw(graphics, word.getString(), x + 2, y + 1, style.color(text));
            else graphics.drawString(font, word, x + 2, y, style.color(text), false);
        });
    }
}
