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
    /** What somebody asks for, below the price of an offer for everything with certain properties. */
    CONDITION(0xFF7A4E00),
    /** Behind the offers that take the item under the mouse. */
    ROW_POINTED(0xFFE2D696),
    /** Around an item the merchant buys as a found item, behind the number with its value, and the number. */
    VALUE_FRAME(0xFFFFE15A),
    VALUE_BACK(0xC8142814),
    VALUE_TEXT(0xFF80FF20),
    /** The recessed fields: settlement and money. */
    FIELD_TEXT(0xFFFFFFFF),
    /** Less important text in a field, and behind a row of a list in it that the mouse is on. */
    FIELD_MUTED(0xFFD0D0D0),
    FIELD_ROW(0x40FFFFFF),
    /** Behind the picture that was clicked. */
    FIELD_CHOSEN(0xFF6E6E6E),
    FIELD_COST(0xFFFF8080),
    FIELD_GAIN(0xFF80FF80),
    FIELD_PAYOUT(0xFF80FF20),
    FIELD_PROBLEM(0xFFFF4040),
    /** What the player gets if the merchant cannot pay everything. */
    FIELD_SHORT(0xFFFFAA00),
    /** The money of the merchant: usually, too little for the table, and nothing left. The last two on a sign; without a color of its own (alpha 0) the text stands there alone. */
    FUNDS_TEXT(0xFFE1E1E1),
    FUNDS_LOW(0xFFFFAA00),
    FUNDS_LOW_TEXT(0xFF231008),
    FUNDS_EMPTY(0xFFE6463C),
    FUNDS_EMPTY_TEXT(0xFF231008),
    /** The small sign with a discount or surcharge: good or bad for the player. */
    BADGE_BORDER(0xFF373737),
    BADGE_GOOD(0xFF78DC6E),
    BADGE_GOOD_TEXT(0xFF144614),
    BADGE_BAD(0xFFF0786E),
    BADGE_BAD_TEXT(0xFF5A0A0A),
    /** The sign of a player who is still choosing. */
    BADGE_OPEN(0xFFF4C448),
    BADGE_OPEN_TEXT(0xFF4A2C04),
    /** The sign of goods on sale, also what the merchant pays more for today. */
    BADGE_SALE(0xFFFFC428),
    BADGE_SALE_TEXT(0xFF3C2208),
    /** The days of a regular customer: those that are there, and those that are missing. */
    REGULAR(0xFFFFC428),
    REGULAR_EDGE(0xFF3A280E),
    REGULAR_OPEN(0xFF969696),
    REGULAR_OPEN_EDGE(0xFF464646),
    /** Trading with another player: what is said, who says it, and what was put down or taken away. */
    CHAT_TEXT(0xFFF0F0F0),
    CHAT_YOU(0xFF96E278),
    CHAT_OTHER(0xFF78C8FF),
    MORE(0xFFFFCE5A),
    LESS(0xFFFF6054),
    /** Around the offer of a player who has agreed. */
    READY(0xFF70C858),
    /** The button that finishes a trade at once, because the other player has agreed already: laid over the usual button, and its text. */
    BUTTON_GO(0x783CBE3C),
    BUTTON_GO_TEXT(0xFFBEFFA0),
    /** The small window of the purse: its frame, lit from the upper left, the fields with the numbers, the arrows beside them, and around what the mouse is on. */
    PURSE_BORDER(0xFF000000),
    PURSE_LIGHT(0xFFFFFFFF),
    PURSE_DARK(0xFF555555),
    PURSE_FILL(0xFFC6C6C6),
    PURSE_BRIGHT(0xFFFFFFFF),
    PURSE_FIELD(0xFF8B8B8B),
    PURSE_FIELD_DARK(0xFF373737),
    PURSE_FIELD_LIGHT(0xFFFFFFFF),
    PURSE_ARROW_EDGE(0xFF373737),
    PURSE_ARROW_BOX(0xFF8B8B8B),
    PURSE_ARROW(0xFF404040),
    PURSE_ARROW_DISABLED(0xFF6E6E6E),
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
