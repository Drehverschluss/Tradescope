package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.network.FoundValues;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trade.PriceComparison;
import com.drehverschluss.tradescope.trade.UsualAmounts;
import com.drehverschluss.tradescope.trade.WantedInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * One offer in the list on the left: the item, its price, the stock below and a sign with the discount.
 *
 * @param countColor green or red if the merchant asks for fewer or more of the item than usual
 * @param prices  what stands in the upper line
 * @param stock   what stands in the lower line
 * @param percent discount or surcharge, 0 for no sign; only if the price is also below or above the normal one
 * @param sale    the goods are on sale, the sign is golden then
 * @param low     the sign stands in the lower line because the prices need the whole upper one
 * @param locked  the player cannot trade it yet, the lower line says so instead of the stock
 * @param over    the player has had enough of it for now, the lower line says when there is more
 * @param none    nothing is left of it
 * @param wanted  the offer is for everything with certain properties: the lower line has the first one of them
 */
record OfferRow(MerchantOffer offer, ItemStack item, @Nullable ChatFormatting countColor, List<Price> prices, String stock, int percent, boolean good, boolean sale, boolean low, boolean locked, boolean over, boolean none, @Nullable WantedInfo wanted) {
    static final int WIDTH = 86, HEIGHT = 18;
    /** Text starts here, right of the slot. */
    private static final int TEXT_X = 21, BADGE_END = WIDTH - 1, GAP = 4;

    /** @param old the usual amount that is crossed out, or empty */
    private record Price(String old, String prefix, ItemStack icon, String amount, StyleColor color, List<Money.Part> coins, List<Money.Part> oldCoins, @Nullable Money.Written whole) {
        private Price(String old, String prefix, ItemStack icon, String amount, StyleColor color) {
            this(old, prefix, icon, amount, color, List.of(), List.of());
        }

        private Price(String old, String prefix, ItemStack icon, String amount, StyleColor color, List<Money.Part> coins, List<Money.Part> oldCoins) {
            this(old, prefix, icon, amount, color, coins, oldCoins, null);
        }

        /** The price at the stall of a player, which can be much higher than those of merchants. It has the whole row for itself. */
        private static Price written(Currency currency, long units) {
            return new Price("", "", ItemStack.EMPTY, "", StyleColor.PRICE, List.of(), List.of(), Money.written(Minecraft.getInstance().font, currency, units, WIDTH - TEXT_X));
        }

        private int width(Font font) {
            if (whole != null) return whole.width();
            int before = prefix.isEmpty() ? 0 : font.width(prefix) + 1;
            if (!coins.isEmpty()) return (oldCoins.isEmpty() ? 0 : Money.leftWidth(font, oldCoins) + GAP) + before + Money.leftWidth(font, coins);
            return (old.isEmpty() ? 0 : font.width(old) + GAP - 1) + before + 9 + font.width(amount) - 1;
        }

        private Price withoutOld() {
            return new Price("", prefix, icon, amount, color, coins, List.of(), whole);
        }
    }

    /** Is the price of this offer an amount with a row of its own? Then the hint says it in words as well. */
    static long money(TradeTable table, MerchantOffer offer) {
        return offer instanceof ExactOffer exact && table.currency().hasPurse() ? exact.money() : 0;
    }

    static OfferRow of(TradeTable table, int index) {
        MerchantOffer offer = table.offers().get(index);
        OfferTerms terms = table.terms(index);
        PriceComparison price = PriceComparison.of(offer);
        List<Price> prices = new ArrayList<>();
        ItemStack item;
        ChatFormatting countColor = null;
        WantedInfo wanted = table.info(index).wanted().filter(one -> !one.plain()).orElse(null);
        if (wanted != null) {
            item = wanted.icon().now().copyWithCount(terms.itemsA());
            if (!offer.getCostB().isEmpty()) prices.add(price(table, "", "+", offer.getCostB(), StyleColor.PRICE));
            if (money(table, offer) > 0) prices.add(Price.written(table.currency(), money(table, offer)));
            for (ItemStack pay : ExactOffer.resultsOf(offer)) prices.add(paid(table, terms, offer.getCostB().isEmpty() ? "" : "=", pay)); // a stall can pay with two things
        } else if (terms.kind() == OfferTerms.Kind.SELL) {
            boolean first = terms.itemsA() > 0;
            item = first ? offer.getCostA() : offer.getCostB();
            ItemStack other = first ? offer.getCostB() : offer.getCostA();
            if (first && price.now() != price.base()) countColor = price.cheaper() ? ChatFormatting.GREEN : ChatFormatting.RED;
            // Two things are asked for: the one in the slot plus the other one make the payout.
            if (!other.isEmpty()) prices.add(price(table, "", "+", other, StyleColor.PRICE));
            if (money(table, offer) > 0) prices.add(Price.written(table.currency(), money(table, offer)));
            for (ItemStack pay : ExactOffer.resultsOf(offer)) prices.add(paid(table, terms, other.isEmpty() ? "" : "=", pay)); // a stall can pay with two things
        } else {
            item = offer.getResult();
            StyleColor color = price.cheaper() ? StyleColor.PRICE_BETTER : price.dearer() ? StyleColor.PRICE_WORSE : StyleColor.PRICE;
            Currency currency = table.currency();
            if (money(table, offer) > 0) prices.add(Price.written(currency, money(table, offer)));
            else if (currency.hasPurse() && terms.balance().signum() < 0 && terms.itemsA() == 0) { // 70 emeralds are 64 and 6, with coins it is one amount
                prices.add(new Price("", "", ItemStack.EMPTY, "", color, coins(currency, terms.balance().negate()), price.isNormal() ? List.of() : coins(currency, normal(currency, terms, price))));
                if (terms.itemsB() > 0) prices.add(price(table, "", "", offer.getCostB(), StyleColor.PRICE));
            } else {
                prices.add(price(table, price.now() == price.base() ? "" : TradeScreen.number(price.base()), "", offer.getCostA(), color));
                if (!offer.getCostB().isEmpty()) prices.add(price(table, "", "", offer.getCostB(), StyleColor.PRICE));
            }
        }

        int percent = UsualAmounts.offerPercent(table.currency(), offer);
        boolean good = percent < 0 == (terms.kind() != OfferTerms.Kind.SELL);
        // With high demand a price can be above the normal one in spite of a discount: no sign that contradicts its color.
        if (good ? !price.cheaper() : !price.dearer()) percent = 0;
        int room = WIDTH - TEXT_X, besideBadge = percent == 0 ? room : BADGE_END - Badge.width(percent) - 1 - TEXT_X;
        if (width(prices) > room) prices.replaceAll(Price::withoutOld); // two high prices, the color still tells the difference
        boolean low = width(prices) > besideBadge;

        // With coins the last trade may be left only in part, then its pieces are counted.
        long pieces = table.available(index);
        boolean fewer = terms.single() && pieces > 0 && pieces < terms.bundle();
        String left = TradeScreen.number(fewer ? pieces : pieces / terms.bundle()), stock = Hints.text(fewer ? "screen.stock.pieces" : "screen.stock", left).getString();
        boolean locked = table.info(index).isLocked(), over = !locked && (terms.single() ? table.info(index).limit().isPresent() && pieces <= 0 : table.info(index).isUsedUp()) && table.refill() != null;
        if (over) stock = Hints.text("limit.row." + table.refill().kind().name().toLowerCase(Locale.ROOT)).getString();
        if (locked) stock = Hints.text("screen.locked").getString();
        String asked = wanted == null || locked || pieces <= 0 ? "" : brief(wanted.conditions(), room);
        if (!asked.isEmpty()) stock = asked;
        if (!TinyFont.canWrite(stock) || TinyFont.width(stock) > (low ? besideBadge : room)) stock = left;
        return new OfferRow(offer, item, countColor, prices, stock, percent, good, good && table.info(index).sale().isPresent(), low, locked, over, terms.single() ? pieces <= 0 : offer.isOutOfStock(), wanted);
    }

    /** "POWER LEVEL 4-7" or as much of it as there is room for. Empty if nothing is asked for or nothing of it can be written that small. */
    static String brief(List<WantedInfo.Line> conditions, int room) {
        for (WantedInfo.Line line : conditions) {
            String name = line.name().getString(), value = line.brief().getString(), first = name.contains(" ") ? name.substring(0, name.indexOf(' ')) : name;
            boolean isNumber = value.matches("[\\d.%/+-]+");
            for (String text : isNumber ? List.of(name + " " + value, first + " " + value) : List.of(value)) {
                String plain = text.replace("[", "").replace("]", "");
                if (TinyFont.canWrite(plain) && TinyFont.width(plain) <= room) return plain;
            }
        }
        // "ENCHANTMENTS" says at least that not every one will do.
        for (WantedInfo.Line line : conditions) {
            String name = line.name().getString();
            if (TinyFont.canWrite(name) && TinyFont.width(name) <= room) return name;
        }
        return "";
    }

    private static List<Money.Part> coins(Currency currency, Fraction emeralds) {
        return Money.parts(currency, currency.units(currency.roundedUp(emeralds)));
    }

    /** What it costs without anything special, for the row and for the hint. */
    static Fraction normal(Currency currency, OfferTerms terms, PriceComparison price) {
        if (price.exact() != null) return price.exact().base();
        return terms.balance().negate().plus(currency.worth(terms.offer().getCostA().copyWithCount(price.base()))).minus(currency.worth(terms.offer().getCostA()));
    }

    /** What the merchant pays, with coins the exact amount. Never more than it is. */
    private static Price paid(TradeTable table, OfferTerms terms, String prefix, ItemStack pay) {
        Currency currency = table.currency();
        if (!currency.hasPurse() || !currency.isMoney(pay) || terms.balance().signum() <= 0) return price(table, "", prefix, pay, StyleColor.PRICE);
        return new Price("", prefix, ItemStack.EMPTY, "", StyleColor.PRICE, Money.parts(currency, currency.units(currency.roundedDown(terms.balance()))), List.of());
    }

    private static Price price(TradeTable table, String old, String prefix, ItemStack stack, StyleColor color) {
        if (table.currency().hasPurse() && table.currency().isMoney(stack)) return new Price("", prefix, ItemStack.EMPTY, "", color, coins(table.currency(), table.currency().worth(stack)), List.of());
        return new Price(old, prefix, stack, TradeScreen.number(stack.getCount()), color);
    }

    private static int width(List<Price> prices) {
        Font font = Minecraft.getInstance().font;
        return prices.stream().mapToInt(price -> price.width(font)).sum() + GAP * (prices.size() - 1);
    }

    /** The row of all found items: a picture instead of an offer, and no price, because every piece has its own. */
    static void drawFound(MerchantWindow window, GuiGraphics graphics, Bundle bundle, Style style, ItemStack picture, @Nullable FoundValues.Wanted wanted, int x, int y, boolean hovered) {
        window.item(graphics, picture, 1, null, x + 1, y + 1);
        if (hovered) TradeScreen.highlight(graphics, x + 1, y + 1);
        bundle.text(() -> window.label(graphics, style, Hints.text("screen.found"), x + TEXT_X, y + 2, WIDTH - TEXT_X));
        String each = Hints.text(wanted == null ? "screen.found.each" : "screen.found.wanted").getString();
        int badge = wanted == null ? WIDTH : BADGE_END - Badge.width(wanted.percent());
        if (TinyFont.canWrite(each) && TinyFont.width(each) <= badge - TEXT_X) bundle.area(() -> TinyFont.draw(graphics, each, x + TEXT_X, y + 12, style.color(wanted == null ? StyleColor.STOCK : StyleColor.CONDITION)));
        if (wanted != null) bundle.area(() -> Badge.drawSale(graphics, style, x + badge, y + 10, wanted.percent()));
    }

    /** End of the prices and start of the sign, relative to the row; for checking that they do not touch. */
    int priceEnd() {
        return TEXT_X + width(prices);
    }

    int badgeStart() {
        return percent == 0 ? WIDTH : BADGE_END - Badge.width(percent);
    }

    /** Behind a row: the mouse is on an item of the inventory this offer takes. */
    static void mark(GuiGraphics graphics, Style style, int x, int y) {
        graphics.fill(x, y, x + WIDTH, y + HEIGHT, style.color(StyleColor.ROW_POINTED));
    }

    /**
     * The place of the item is there already, and everything in the bundle comes after the items of all rows.
     *
     * @param window  draws the item
     * @param hovered the mouse is on this row
     */
    void draw(MerchantWindow window, GuiGraphics graphics, Bundle bundle, Style style, int x, int y, boolean hovered) {
        Font font = Minecraft.getInstance().font;
        if (wanted != null) window.icon(graphics, wanted.icon(), item.getCount(), x + 1, y + 1);
        else window.item(graphics, item, item.getCount(), countColor, x + 1, y + 1);
        if (locked || none) TradeScreen.dim(graphics, style, x + 1, y + 1);
        if (hovered) TradeScreen.highlight(graphics, x + 1, y + 1);
        if (locked) TradeScreen.lock(graphics, style, x + 1, y + 1);

        int left = x + TEXT_X, top = low ? y + 1 : y + 2; // one pixel of air above a sign in the lower line
        for (Price price : prices) {
            if (!price.oldCoins().isEmpty()) {
                int start = left, end = Money.left(graphics, bundle, font, price.oldCoins(), left, top, style.color(StyleColor.PRICE_OLD), style.textShadow());
                bundle.area(() -> graphics.fill(start - 1, top + 3, end + 1, top + 4, style.color(StyleColor.PRICE_WORSE)));
                left = end + GAP;
            }
            if (!price.old().isEmpty()) {
                int start = left;
                bundle.text(graphics, font, price.old(), left, top, style.color(StyleColor.PRICE_OLD), style.textShadow());
                bundle.area(() -> graphics.fill(start - 1, top + 3, start + font.width(price.old()), top + 4, style.color(StyleColor.PRICE_WORSE)));
                left += font.width(price.old()) + GAP - 1;
            }
            if (!price.prefix().isEmpty()) {
                bundle.text(graphics, font, price.prefix(), left, top, style.color(over ? StyleColor.PRICE_OLD : StyleColor.PRICE), style.textShadow());
                left += font.width(price.prefix()) + 1;
            }
            if (price.whole() != null) {
                left = Money.left(graphics, bundle, font, price.whole(), left, top, style.color(price.color()), style.textShadow()) + GAP;
                continue;
            }
            if (!price.coins().isEmpty()) {
                left = Money.left(graphics, bundle, font, price.coins(), left, top, style.color(over ? StyleColor.PRICE_OLD : price.color()), style.textShadow()) + GAP;
                continue;
            }
            TradeScreen.smallItem(graphics, price.icon(), left, top - 1);
            bundle.text(graphics, font, price.amount(), left + 9, top, style.color(over ? StyleColor.PRICE_OLD : price.color()), style.textShadow());
            left += 9 + font.width(price.amount()) - 1 + GAP;
        }
        if (wanted != null) {
            int start = left, room = x + WIDTH - left;
            if (room > 12) bundle.text(() -> window.label(graphics, style, TagNames.of(wanted.group()), start, top, room));
        }
        bundle.area(() -> TinyFont.draw(graphics, stock, x + TEXT_X, y + 12, style.color(over ? StyleColor.STOCK : locked || none ? StyleColor.PRICE_WORSE : wanted != null ? StyleColor.CONDITION : StyleColor.STOCK)));
        if (percent != 0 && sale) bundle.area(() -> Badge.drawSale(graphics, style, x + badgeStart(), y + (low ? 10 : 5), percent));
        else if (percent != 0) bundle.area(() -> Badge.draw(graphics, style, x + badgeStart(), y + (low ? 10 : 5), percent, good));
    }
}
