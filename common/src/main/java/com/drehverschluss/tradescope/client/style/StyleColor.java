package com.drehverschluss.tradescope.client.style;

import java.util.Locale;

/** Every color the trade window draws itself, with the value of the vanilla style. */
public enum StyleColor {
    /** Headings and the name of the merchant. */
    TEXT(0xFF404040),
    PRICE(0xFF404040),
    PRICE_BETTER(0xFF007A00),
    /** Also the line through the old price and the stock of used up offers. */
    PRICE_WORSE(0xFFB01010),
    PRICE_OLD(0xFF787878),
    STOCK(0xFF6E6E6E),
    /** Behind the offers that take the item under the mouse. */
    ROW_POINTED(0xFFE2D696),
    /** The recessed fields: settlement and money. */
    FIELD_TEXT(0xFFFFFFFF),
    FIELD_COST(0xFFFF8080),
    FIELD_GAIN(0xFF80FF80),
    FIELD_PAYOUT(0xFF80FF20),
    FIELD_PROBLEM(0xFFFF4040),
    /** The small sign with a discount or surcharge: good or bad for the player. */
    BADGE_BORDER(0xFF373737),
    BADGE_GOOD(0xFF78DC6E),
    BADGE_GOOD_TEXT(0xFF144614),
    BADGE_BAD(0xFFF0786E),
    BADGE_BAD_TEXT(0xFF5A0A0A),
    BUTTON_TEXT(0xFFFFFFFF),
    BUTTON_TEXT_DISABLED(0xFFA0A0A0),
    ICON(0xFFFFFFFF),
    ICON_DISABLED(0xFFA0A0A0),
    SEARCH_TEXT(0xFFE0E0E0),
    SEARCH_HINT(0xFF707070),
    SEARCH_PROBLEM(0xFFFF5555),
    /** The line between "Buy" and "Wants". */
    LINE_DARK(0xFF555555),
    LINE_LIGHT(0xFFFFFFFF),
    /** Lies over items the merchant does not take and over used up offers. */
    DIM(0xA58B8B8B);

    private final int vanilla;

    StyleColor(int vanilla) {
        this.vanilla = vanilla;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    int vanilla() {
        return vanilla;
    }
}
