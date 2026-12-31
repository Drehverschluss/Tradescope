package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.TradeTable.Attempt;
import com.drehverschluss.tradescope.client.screen.PriceTag.Amount;
import com.drehverschluss.tradescope.client.screen.PriceTag.Arrow;
import com.drehverschluss.tradescope.client.screen.PriceTag.Part;
import com.drehverschluss.tradescope.client.screen.PriceTag.Picture;
import com.drehverschluss.tradescope.client.screen.PriceTag.Piece;
import com.drehverschluss.tradescope.client.screen.PriceTag.Sign;
import com.drehverschluss.tradescope.client.screen.PriceTag.Words;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trade.PriceComparison;
import com.drehverschluss.tradescope.trade.PriceReason;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trade.WantedInfo;
import com.drehverschluss.tradescope.wanted.Rarities;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/** What stands on the {@link PriceTag} of an offer, the same for traders and for the shops of players: every line only if there is something to say. */
final class OfferTag {
    /** More conditions than these are only counted. */
    private static final int MOST_CONDITIONS = 5;

    private OfferTag() {}

    // ---------------------------------------------------------------- names

    /** In its own color, just as the tooltip of the item has it: other mods have their own names and colors for rarities. */
    static Component name(ItemStack stack) {
        MutableComponent usual = Component.empty().append(stack.getHoverName()).withStyle(stack.getRarity().color());
        if (stack.has(DataComponents.CUSTOM_NAME)) usual.withStyle(ChatFormatting.ITALIC);
        try {
            List<Component> lines = Screen.getTooltipFromItem(Minecraft.getInstance(), stack);
            return !lines.isEmpty() && lines.getFirst().getString().contains(stack.getHoverName().getString()) ? lines.getFirst() : usual;
        } catch (RuntimeException e) { // somebody else's tooltip
            return usual;
        }
    }

    /** "Wants: " in gray, what it is about keeps its color. */
    static Component wants(Component name) {
        return muted(text("hint.wanted", Component.empty().withStyle(ChatFormatting.WHITE).append(name)));
    }

    /** What each piece has to have, as a short list. */
    static List<Component> conditions(List<WantedInfo.Line> conditions) {
        List<Component> lines = new ArrayList<>();
        for (WantedInfo.Line line : conditions) {
            boolean number = line.brief().getString().matches("[\\d.%/+-]+") && line.value().getString().matches(".*\\d.*"); // "Durability 50% or more", but "Enchanted: Yes"
            lines.add(point(Component.empty().append(line.name()).append(number ? " " : ": ").append(Rarities.withoutBrackets(line.value()))));
            line.more().forEach(more -> lines.add(point(more)));
        }
        if (lines.size() <= MOST_CONDITIONS) return lines;
        List<Component> first = new ArrayList<>(lines.subList(0, MOST_CONDITIONS));
        first.add(muted(text("hint.and_more", lines.size() - MOST_CONDITIONS)));
        return first;
    }

    private static Component point(Component text) {
        return muted(Component.literal("· ").append(text));
    }

    // ---------------------------------------------------------------- prices

    /** An item of a price: a small picture behind the number if it is money, otherwise the item itself with the number behind it. */
    private static List<Part> things(Currency currency, ItemStack stack) {
        if (currency.hasPurse() && currency.isMoney(stack)) return List.of(Amount.of(coins(currency, currency.worth(stack), false)));
        return currency.isMoney(stack) ? List.of(money(stack.getCount(), stack)) : List.of(Picture.of(stack), Amount.of(stack.getCount()));
    }

    /** Without coins: "4" and an emerald, or a block of them. */
    private static Amount money(long count, ItemStack stack) {
        return new Amount(List.of(new Piece("" + count, null, stack.copyWithCount(1))), false);
    }

    private static List<Money.Part> coins(Currency currency, Fraction emeralds, boolean paidOut) {
        return Money.parts(currency, currency.units(paidOut ? currency.roundedDown(emeralds) : currency.roundedUp(emeralds)));
    }

    /** Two amounts of the same money are one: 70 emeralds are 64 and 6. */
    private static boolean isSameMoney(Currency currency, ItemStack a, ItemStack b) {
        return currency.isMoney(a) && ItemStack.isSameItemSameComponents(a, b);
    }

    /** The line with the price. What has no room beside it stands in a line of its own, only then. */
    private static void price(PriceTag tag, List<Part> parts, List<List<Part>> more, @Nullable Sign sign) {
        List<Part> line = new ArrayList<>(parts);
        List<List<Part>> below = new ArrayList<>();
        for (List<Part> one : more) {
            List<Part> added = new ArrayList<>(List.of(new Words(muted(Component.literal("+")))));
            added.addAll(one);
            List<Part> both = new ArrayList<>(line);
            both.addAll(added);
            if (below.isEmpty() && tag.fits(both, sign)) line = both;
            else below.add(added);
        }
        tag.price(line, sign);
        below.forEach(one -> tag.price(one, null));
    }

    private static Words word(String key) {
        return new Words(muted(text(key)));
    }

    /** Picture, number and what it costs or brings. */
    private static void price(PriceTag tag, TradeTable table, int index, PriceComparison price) {
        MerchantOffer offer = table.offers().get(index);
        OfferTerms terms = table.terms(index);
        Currency currency = table.currency();
        WantedInfo wanted = table.info(index).wanted().filter(one -> !one.plain()).orElse(null);
        long coins = OfferRow.money(table, offer);
        ItemStack costA = offer.getCostA(), costB = offer.getCostB();
        List<Part> parts = new ArrayList<>();
        List<List<Part>> more = new ArrayList<>();
        Sign sign = sign(table, index, price);
        if (terms.kind() == OfferTerms.Kind.SELL) {
            boolean first = wanted != null || terms.itemsA() > 0;
            ItemStack asked = first ? costA : costB, other = first ? costB : costA;
            parts.add(wanted != null ? new Picture(wanted.icon()) : Picture.of(asked));
            parts.add(Amount.of(wanted != null ? terms.itemsA() : asked.getCount()));
            if (first && price.now() != price.base()) parts.add(Amount.of(price.base()).crossedOut());
            if (!other.isEmpty()) {
                parts.add(new Words(muted(Component.literal("+"))));
                parts.addAll(things(currency, other));
            }
            parts.add(new Arrow());
            if (coins > 0) parts.add(Amount.of(Money.parts(currency, coins)));
            boolean told = coins > 0;
            for (ItemStack pay : ExactOffer.resultsOf(offer)) {
                List<Part> one = currency.hasPurse() && currency.isMoney(pay) && terms.balance().signum() > 0 ? List.of(Amount.of(coins(currency, terms.balance(), true))) : things(currency, pay);
                if (told) more.add(one);
                else parts.addAll(one);
                told = true;
            }
            price(tag, parts, more, sign);
            return;
        }
        ItemStack goods = offer.getResult();
        parts.add(Picture.of(goods));
        parts.add(Amount.of(goods.getCount()));
        parts.add(word("hint.for"));
        boolean changed = price.now() != price.base(), told = true, asksA = false, asksB = false;
        if (coins > 0) parts.add(Amount.of(Money.parts(currency, coins)));
        else if (currency.hasPurse() && terms.balance().signum() < 0) {
            parts.add(Amount.of(coins(currency, terms.balance().negate(), false)));
            if (terms.itemsA() == 0 && !price.isNormal()) parts.add(Amount.of(coins(currency, OfferRow.normal(currency, terms, price), false)).crossedOut());
            asksA = terms.itemsA() > 0;
            asksB = terms.itemsB() > 0;
        } else if (terms.itemsA() == 0 && currency.isMoney(costA)) {
            int second = isSameMoney(currency, costA, costB) ? costB.getCount() : 0;
            parts.add(money(costA.getCount() + second, costA));
            if (changed) parts.add(money(price.base() + second, costA).crossedOut());
            asksB = second == 0 && !costB.isEmpty();
        } else if (terms.itemsB() == 0 && currency.isMoney(costB)) {
            parts.add(money(costB.getCount(), costB));
            asksA = true;
        } else {
            told = false;
            asksA = !costA.isEmpty();
            asksB = !costB.isEmpty();
        }
        for (boolean first : new boolean[] {true, false}) {
            if (first ? !asksA : !asksB) continue;
            List<Part> one = new ArrayList<>(things(currency, first ? costA : costB));
            if (first && changed) one.add(Amount.of(price.base()).crossedOut());
            if (told) more.add(one);
            else parts.addAll(one);
            told = true;
        }
        price(tag, parts, more, sign);
        if (terms.kind() == OfferTerms.Kind.BARTER) tag.shortLine(muted(text("hint.costs", costB.isEmpty() ? pieces(costA) : text("hint.and", pieces(costA), pieces(costB)))));
    }

    /** "3 × Golden Apple" */
    private static Component pieces(ItemStack stack) {
        return text("hint.amount", stack.getCount(), stack.getHoverName());
    }

    /**
     * The same sign as in the list. That one is only about what is special for this player, so there is none for high demand; beside a price that is crossed out it says how far both are apart.
     */
    @Nullable
    private static Sign sign(TradeTable table, int index, PriceComparison price) {
        OfferRow row = OfferRow.of(table, index);
        if (row.percent() != 0) return new Sign(row.percent(), row.good(), row.sale());
        if (price.isNormal()) return null;
        OfferTerms terms = table.terms(index);
        boolean buys = terms.kind() == OfferTerms.Kind.SELL;
        Fraction now = Fraction.of(price.now()), usual = Fraction.of(price.base());
        if (!buys && terms.itemsA() == 0) {
            now = terms.balance().negate();
            usual = OfferRow.normal(table.currency(), terms, price);
        }
        int percent = buys ? percent(usual, now) : percent(now, usual); // fewer pieces for the same money are more money for each of them
        return percent == 0 ? null : new Sign(percent, percent < 0 != buys, false);
    }

    private static int percent(Fraction now, Fraction usual) {
        try {
            return usual.signum() <= 0 ? 0 : (int) now.minus(usual).times(100).dividedBy(usual).rounded();
        } catch (ArithmeticException e) { // rather no sign than a wrong one
            return 0;
        }
    }

    // ---------------------------------------------------------------- an offer

    /**
     * @param attempt what a click would do, null if it only shows which items fit
     * @param pinned  they are shown already
     */
    static PriceTag of(ItemWindow<?> window, TradeTable table, int index, @Nullable Attempt attempt, Set<PriceReason> reasons, boolean pinned) {
        MerchantOffer offer = table.offers().get(index);
        OfferTerms terms = table.terms(index);
        OfferInfo info = table.info(index);
        PriceComparison price = PriceComparison.of(offer);
        WantedInfo wanted = info.wanted().filter(one -> !one.plain()).orElse(null);
        boolean buys = terms.kind() == OfferTerms.Kind.SELL;
        PriceTag tag = new PriceTag(window);
        if (wanted != null) tag.name(wants(TagNames.of(wanted.group()))).lines(conditions(wanted.conditions()));
        else tag.name(buys ? wants(name(terms.itemsA() > 0 ? offer.getCostA() : offer.getCostB())) : name(offer.getResult()));
        price(tag, table, index, price);
        if (wanted != null) {
            if (terms.itemsA() > 1) tag.line(muted(text("hint.wanted.count", terms.itemsA())));
            tag.lines(info.lines());
        }
        if (info.isLocked()) return tag.section().line(bad(info.lock().get()));
        tag.lines(Hints.why(table, index, price, reasons));

        long left = table.available(index);
        tag.section();
        if (left > 0) single(tag, table, terms);
        stock(tag, table, index, left, buys, wanted != null);
        tag.section();
        if (attempt != null ? !attempt.reason().ok() : left <= 0) return tag.line(bad(refused(table, attempt)));
        if (attempt == null) return tag.line(muted(text(pinned ? "hint.wanted.hide" : "hint.wanted.show")));
        tag.line(muted(text("hint.click")));
        if (terms.single() && terms.bundle() > 1) tag.line(muted(text("hint.click_piece")));
        return tag;
    }

    /** With coins: what single pieces cost, or how many of them bring at least the smallest coin. */
    private static void single(PriceTag tag, TradeTable table, OfferTerms terms) {
        Currency currency = table.currency();
        if (!currency.hasPurse() || !terms.single() || terms.bundle() == 1) return;
        Fraction each = terms.balanceFor(1);
        long pieces = each.signum() < 0 ? 1 : currency.inEmeralds(currency.step()).dividedBy(each).ceil();
        if (pieces >= terms.bundle()) return;
        Fraction amount = each.times(pieces);
        tag.pair(text("hint.single"), List.of(new Words(text("hint.single.for", pieces)), Amount.of(coins(currency, each.signum() < 0 ? amount.negate() : amount, each.signum() > 0))));
    }

    /** How much of it there still is for this player. A limit counts trades like the row does, what lies in a shop counts in pieces. */
    private static void stock(PriceTag tag, TradeTable table, int index, long pieces, boolean buys, boolean conditions) {
        Limit limit = table.info(index).limit().orElse(null);
        OfferTerms terms = table.terms(index);
        if (limit != null && table.refill() != null) {
            boolean visitor = table.refill().kind() == Refill.Kind.NEVER, few = pieces > 0 && pieces < terms.bundle();
            Component left = few ? text(pieces == 1 ? "hint.left.piece" : "hint.left.pieces", pieces) : text("hint.left.of", limit.left(), limit.most());
            tag.pair(text(visitor ? "hint.left" : "hint.left.today"), pieces <= 0 ? bad(left) : left);
            if (!visitor && limit.exact().compareTo(Fraction.of((long) limit.most() * limit.bundle())) < 0) tag.line(muted(Hints.shared(table)));
        } else if (table.isStall() || conditions) { // the row has no room for it if there are conditions
            Component left = Component.literal("" + pieces);
            tag.pair(text(buys ? "hint.still_wanted" : "hint.in_stock"), pieces <= 0 ? bad(left) : left);
        }
    }

    /** As short as possible: that nothing is left can be seen above. */
    private static Component refused(TradeTable table, @Nullable Attempt attempt) {
        TradeReason reason = attempt == null ? TradeReason.SOLD_OUT : attempt.reason();
        if (reason != TradeReason.SOLD_OUT || table.refill() == null) return attempt == null ? Hints.message(table, reason) : Hints.refused(table, attempt);
        return text("hint.more." + table.refill().kind().name().toLowerCase(Locale.ROOT), table.refill().minutes());
    }

    // ---------------------------------------------------------------- the settlement

    /** How far the special prices change one side of the settlement, null if they do not. */
    @Nullable
    static PriceTag change(ItemWindow<?> window, TradeTable table, boolean buying, Set<PriceReason> reasons) {
        TradePlan plan = table.plan();
        int percent = buying ? table.usual().boughtPercent(plan) : table.usual().soldPercent(plan);
        if (percent == 0) return null;
        PriceTag tag = new PriceTag(window).name(text(buying ? "screen.bought" : "screen.sold"));
        Fraction now = buying ? plan.bought() : plan.sold(), usual = buying ? table.usual().bought() : table.usual().sold();
        Currency currency = table.currency();
        Amount before = currency.hasPurse() ? Amount.of(coins(currency, usual, !buying)) : emeralds(usual);
        boolean good = percent < 0 == buying;
        tag.price(List.of(currency.hasPurse() ? Amount.of(coins(currency, now, !buying)) : emeralds(now), before.crossedOut()), new Sign(percent, good, good && buying && table.hasSale()));
        for (TradeLine line : table.lines()) {
            OfferTerms terms = table.terms(line.offer());
            if (buying || terms.offer().getSpecialPriceDiff() == 0 || terms.balance().signum() <= 0 || terms.itemsA() == 0) continue;
            PriceComparison price = PriceComparison.of(terms.offer());
            if (price.now() != price.usual()) tag.pair(terms.offer().getCostA().getHoverName(), List.of(Amount.of(price.now()), Amount.of(price.usual()).crossedOut()));
        }
        return tag.lines(Hints.changes(table, buying, reasons));
    }

    private static Amount emeralds(Fraction amount) {
        return new Amount(List.of(new Piece(Hints.decimal(amount).getString(), null, MerchantWindow.EMERALD)), false);
    }

    // ---------------------------------------------------------------- the own shop

    /**
     * What customers will see of a row, for the owner.
     *
     * @param wanted null for a row about exactly one item
     * @param coins  the price in the smallest coin, 0 for items
     * @param pieces that are there or can still be paid, 0 if that is said somewhere else
     */
    static PriceTag own(ItemWindow<?> window, Component name, @Nullable WantedInfo wanted, ItemStack item, int count, boolean buys, long coins, List<ItemStack> price, long pieces) {
        PriceTag tag = new PriceTag(window).name(buys ? wants(name) : name);
        if (wanted != null) tag.lines(conditions(wanted.conditions()));
        Currency currency = Currency.atStall();
        if (coins > 0 || !price.isEmpty()) {
            List<Part> parts = new ArrayList<>(List.of(wanted != null ? new Picture(wanted.icon()) : Picture.of(item), Amount.of(count), buys ? new Arrow() : word("hint.for")));
            if (coins > 0) parts.add(Amount.of(Money.parts(Currency.current(), coins)));
            else parts.addAll(things(currency, price.getFirst()));
            price(tag, parts, price.stream().skip(1).map(stack -> things(currency, stack)).toList(), null);
            if (!buys && coins <= 0 && price.stream().noneMatch(currency::isMoney)) tag.shortLine(muted(text("hint.costs", price.size() == 1 ? pieces(price.getFirst()) : text("hint.and", pieces(price.getFirst()), pieces(price.get(1))))));
        }
        if (wanted != null && count > 1) tag.line(muted(text("hint.wanted.count", count)));
        if (pieces > 0) tag.section().pair(text(buys ? "hint.still_wanted" : "hint.in_stock"), Component.literal("" + pieces));
        return tag.section();
    }
}
