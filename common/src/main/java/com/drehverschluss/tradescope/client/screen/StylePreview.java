package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import net.minecraft.client.gui.GuiGraphics;

/** The empty trade window of a style as a small picture. */
public final class StylePreview {
    private StylePreview() {}

    public static int height(Style style, int width) {
        int frame = 2 * style.background().margin();
        return Math.round(width * (TradeScreen.HEIGHT + frame) / (float) (TradeScreen.WIDTH + frame));
    }

    public static void draw(GuiGraphics graphics, Style style, int x, int y, int width) {
        int margin = style.background().margin();
        float scale = width / (float) (TradeScreen.WIDTH + 2 * margin);
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.pose().translate(margin, margin, 0);
        TradeScreen.background(graphics, style, style.background().texture(), TradeScreen.HEIGHT, true); // the trade window sets its own filter again
        TradeScreen.slots(graphics, style, StyleSprite.SLOT_LIST, OfferList.ROW_X, OfferList.Y + 1, 1, OfferList.HEIGHT / OfferRow.HEIGHT);
        TradeScreen.slots(graphics, style, StyleSprite.SLOT, TradeScreen.GIVE_X, TradeScreen.TABLE_Y, TradeScreen.TABLE_COLUMNS, 2);
        TradeScreen.slots(graphics, style, StyleSprite.SLOT, TradeScreen.GET_X, TradeScreen.TABLE_Y, TradeScreen.TABLE_COLUMNS, 2);
        TradeScreen.slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, 9, 3);
        part(graphics, style, StyleSprite.SEARCH, TradeScreen.SEARCH_X, TradeScreen.SEARCH_Y + style.offsets().search(), TradeScreen.SEARCH_WIDTH, TradeScreen.SEARCH_HEIGHT);
        part(graphics, style, StyleSprite.SCROLLER, TradeScreen.SCROLLER_X, TradeScreen.SCROLLER_Y, TradeScreen.SCROLLER_WIDTH, TradeScreen.SCROLLER_HEIGHT);
        part(graphics, style, StyleSprite.BUTTON, TradeScreen.TRADE_X, TradeScreen.BUTTON_Y, TradeScreen.TRADE_WIDTH, TradeScreen.BUTTON_HEIGHT);
        part(graphics, style, StyleSprite.BUTTON, TradeScreen.CLEAR_X, TradeScreen.BUTTON_Y, TradeScreen.CLEAR_WIDTH, TradeScreen.BUTTON_HEIGHT);
        graphics.pose().popPose();
    }

    private static void part(GuiGraphics graphics, Style style, StyleSprite part, int x, int y, int width, int height) {
        graphics.blitSprite(style.sprite(part), x, y, width, height);
    }
}
