package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.TradeTable.Attempt;
import com.drehverschluss.tradescope.client.TradeTable.Entry;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.network.FoundValues;
import com.drehverschluss.tradescope.network.MysteryShelf;
import com.drehverschluss.tradescope.network.WantedItems;
import com.drehverschluss.tradescope.sale.SaleInfo;
import com.drehverschluss.tradescope.sale.SaleState;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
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
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * The small texts at the mouse. They only appear where no item is: item tooltips stay exactly as the game and other mods
 * make them.
 */
final class Hints {
    private static final int WRAP = 240, MAX_LINES = 12;

    private Hints() {}

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("tradescope." + key, args);
    }

    static MutableComponent bad(Component text) {
        return text.copy().withStyle(ChatFormatting.RED);
    }

    static MutableComponent good(Component text) {
        return text.copy().withStyle(ChatFormatting.GREEN);
    }

    static MutableComponent muted(Component text) {
        return text.copy().withStyle(ChatFormatting.GRAY);
    }

    /** Breaks long sentences into lines that fit beside the mouse. If they were any longer, the game would break every line a second time and leave single words behind. */
    /** That an item can be dragged over from the list of another mod, with its name. Nothing if there is no such mod. */
    static List<Component> fromList() {
        String mod = ItemLists.name();
        return mod == null ? List.of() : List.of(muted(text("editor.hint.from_list", mod)));
    }

    /** More about mystery goods in a list than their name: what can be inside and who sells them. */
    static List<Component> mystery(MysteryShelf.Entry entry) {
        List<Component> lines = new ArrayList<>();
        if (!entry.examples().isEmpty()) lines.add(text("editor.hint.mystery_examples", listed(entry.examples())));
        lines.add(muted(entry.sellers().isEmpty() ? text("mystery.window.sold_by_nobody") : text("editor.hint.mystery_sold_by", listed(entry.sellers()))));
        if (Minecraft.getInstance().options.advancedItemTooltips) lines.add(Component.literal(entry.item().goods()).withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static Component listed(List<Component> names) {
        return ComponentUtils.formatList(names, Component.literal(", "));
    }

    static List<Component> wrap(List<Component> sentences, int mouseX, int screenWidth) {
        int width = Math.clamp(Math.max(screenWidth - mouseX - 16, mouseX - 20), 60, WRAP);
        List<Component> lines = new ArrayList<>();
        for (Component sentence : sentences) {
            Minecraft.getInstance().font.getSplitter().splitLines(sentence, width, Style.EMPTY).forEach(line -> {
                MutableComponent text = Component.empty();
                line.visit((style, part) -> {
                    text.append(Component.literal(part).withStyle(style));
                    return Optional.empty();
                }, Style.EMPTY);
                lines.add(text);
            });
        }
        return lines;
    }

    /** "1 emerald", "4 emeralds" */
    static MutableComponent emeralds(Fraction amount) {
        return text(amount.equals(Fraction.of(1)) ? "money.one" : "money.many", amount.toString());
    }

    /** An amount in the money the player has: "4 emeralds" or "3 Gold 2 Silver 4 Bronze". */
    static MutableComponent amount(TradeTable table, Fraction emeralds) {
        return table.currency().hasPurse() ? Coins.text(table.currency(), emeralds) : emeralds(emeralds);
    }

    /** The same without a word for emeralds, for sentences that are about money anyway. */
    private static Object worth(TradeTable table, Fraction emeralds) {
        return table.currency().hasPurse() ? Coins.text(table.currency(), emeralds) : worth(emeralds);
    }

    /** At most one decimal place. */
    private static Component decimal(Fraction amount) {
        long tenths = amount.times(10).rounded();
        return tenths % 10 == 0 ? Component.literal("" + tenths / 10) : text("money.decimal", tenths / 10, tenths % 10);
    }

    /** What a found item is worth: one decimal place, more only for less than an emerald. Never more than it really is. */
    static String worth(Fraction amount) {
        int places = amount.compareTo(Fraction.of(1)) >= 0 ? 10 : amount.times(100).floor() > 0 ? 100 : 1000;
        long whole = amount.floor(), rest = amount.minus(Fraction.of(whole)).times(places).floor();
        if (rest == 0) return "" + whole;
        String digits = String.format(Locale.ROOT, "%0" + (Integer.toString(places).length() - 1) + "d", rest).replaceAll("0+$", "");
        return text("money.decimal", whole, digits).getString();
    }

    /** "0.9 emeralds", or "9 Bronze" */
    static MutableComponent worthEmeralds(Fraction amount) {
        Currency coins = Currency.current();
        if (coins.hasPurse()) return Coins.text(coins, amount);
        String worth = worth(amount);
        return text(worth.equals("1") ? "money.one" : "money.many", worth);
    }

    /** Found items on the table with gems in them. */
    static List<Component> gems(TradeTable table) {
        return named("hint.gems", table.chosenWith(FoundValues.Worth::gems, WantedItems.Fitting::gems));
    }

    /**
     * At the button, if a click trades.
     *
     * @param asked between the first and the second click
     */
    static List<Component> trade(TradeTable table, boolean asked) {
        List<Component> lines = new ArrayList<>();
        TradePlan plan = table.plan();
        if (plan.isShort()) {
            lines.add(text("funds.short", worth(table, plan.balance()), worth(table, plan.worth())).withStyle(ChatFormatting.GOLD));
            lines.add(text("funds.short.ask", worth(table, plan.balance())));
            lines.addAll(neverEnough(table));
            lines.add(muted(text("funds.short.else")));
        }
        if (asked) lines.addAll(named("hint.ask_again", table.chosenWith(FoundValues.Worth::special, WantedItems.Fitting::special)));
        lines.addAll(gems(table));
        if (table.funds() != null && table.funds().town() == Funds.Town.LAST_UNUSED && plan.balance().signum() > 0) lines.add(lastTown(table));
        return lines;
    }

    // ---------------------------------------------------------------- the money of the merchant

    /** In the middle of a sentence: "Farmers", or in German "Bauern" with the ending that fits. Null if there is no word for this kind. */
    @Nullable
    private static Component kind(TradeTable table, String form) {
        ResourceLocation trader = ResourceLocation.tryParse(table.trader());
        String key = trader == null ? "" : "tradescope.plural." + form + trader.toLanguageKey();
        return I18n.exists(key) ? Component.translatable(key) : null;
    }

    private static MutableComponent about(TradeTable table, String key, String form, Object... more) {
        Component kind = kind(table, form);
        if (kind == null) return text(key + ".kind", more);
        List<Object> all = new ArrayList<>(List.of(more));
        all.add(kind);
        return text(key, all.toArray());
    }

    private static Component lastTown(TradeTable table) {
        int towns = table.funds().towns();
        String word = "tradescope.funds.ordinal." + towns;
        Component number = I18n.exists(word) ? Component.translatable(word) : text("funds.ordinal", towns);
        Component kind = kind(table, "with."), some = kind(table, "some.");
        return (kind == null || some == null ? text("funds.last.kind", number) : text("funds.last", number, kind, some)).withStyle(ChatFormatting.GOLD);
    }

    /** Is something on the table worth more than this merchant ever has? */
    private static List<Component> neverEnough(TradeTable table) {
        Funds funds = table.funds();
        if (funds == null || funds.isNone() || !table.hasFoundAbove(funds.full())) return List.of();
        return List.of(funds.grows() ? text("funds.never_enough").append(" ").append(text("funds.never_enough.grows")) : text("funds.never_enough"));
    }

    /** Nothing left, and what helps. */
    private static List<Component> noMoney(TradeTable table) {
        Funds funds = table.funds();
        if (funds.isNone()) return List.of(bad(text("funds.none")), muted(text("funds.none.goods")));
        if (funds.town() == Funds.Town.CLOSED) return List.of(bad(about(table, funds.towns() == 1 ? "funds.closed.one" : "funds.closed", "some.", funds.towns())), muted(text("funds.closed.goods").append(" ").append(again(funds))));
        return List.of(bad(text("funds.empty")), muted(text("funds.empty.goods").append(" ").append(funds.refill().full())));
    }

    private static Component again(Funds funds) {
        return text("funds.again." + funds.refill().kind().name().toLowerCase(Locale.ROOT), funds.refill().minutes());
    }

    /** At the own money: that of the player and that of the merchant. */
    static List<Component> money(TradeTable table) {
        List<Component> lines = new ArrayList<>(List.of(amount(table, table.money())));
        if (table.currency().hasPurse()) lines.addAll(purse(table));
        else lines.add(muted(text(table.isStall() ? "shop.hint.money" : "hint.money")));
        Funds funds = table.funds();
        if (funds == null) return lines;
        if (funds.isEmpty()) {
            lines.addAll(noMoney(table));
        } else {
            boolean visitor = funds.refill().kind() == Refill.Kind.NEVER;
            MutableComponent left = text(visitor ? "funds.visit" : "funds.day", worth(table, funds.money()), worth(table, funds.full()));
            lines.add(visitor ? left : left.append(" ").append(everybody(table)));
        }
        if (funds.grows() && funds.town() != Funds.Town.CLOSED) lines.add(muted(text("funds.grows")));
        if (!funds.isNone() && (funds.town() == Funds.Town.LAST || funds.town() == Funds.Town.LAST_UNUSED)) lines.add(lastTown(table));
        return lines;
    }

    /** Where the money is. If all of it is in the purse, the line above has said it already. */
    private static List<Component> purse(TradeTable table) {
        if (table.coins().signum() <= 0) return List.of();
        return List.of(muted(text("purse.in_purse", Coins.text(table.currency(), table.wallet().money()))), muted(text("purse.in_inventory", amount(table, table.coins()))));
    }

    /** At the purse itself. */
    static List<Component> bag() {
        return List.of(text("purse"), muted(text("purse.open")));
    }

    /** "Counts for all Farmers in this village." */
    private static MutableComponent everybody(TradeTable table) {
        ResourceLocation trader = ResourceLocation.tryParse(table.trader());
        // An own trader of a pack: neither a profession nor a kind of creature
        if (trader != null && !trader.getPath().isEmpty() && !BuiltInRegistries.VILLAGER_PROFESSION.containsKey(trader) && (trader.equals(Gambler.ID) || !BuiltInRegistries.ENTITY_TYPE.containsKey(trader))) return text("limit.everywhere");
        return about(table, "limit.everybody", "");
    }

    private static List<Component> named(String key, List<ItemStack> items) {
        if (items.isEmpty()) return List.of();
        List<Component> lines = new ArrayList<>(List.of(text(key).withStyle(ChatFormatting.YELLOW)));
        items.stream().limit(MAX_LINES).forEach(stack -> lines.add(Component.literal("- ").append(Component.empty().append(stack.getHoverName()).withStyle(stack.getRarity().color()))));
        if (items.size() > MAX_LINES) lines.add(text("hint.and_more", items.size() - MAX_LINES).withStyle(ChatFormatting.GRAY));
        return lines;
    }

    /** Everything about an offer for items with certain properties. The picture in the row is only an example, this is what counts. */
    static List<Component> wanted(WantedInfo wanted, int count) {
        List<Component> lines = new ArrayList<>(List.of(text("hint.wanted", TagNames.of(wanted.group()))));
        lines.addAll(conditions(wanted.conditions()));
        if (count > 1) lines.add(text("hint.wanted.count", count));
        return lines;
    }

    static List<Component> conditions(List<WantedInfo.Line> conditions) {
        List<Component> lines = new ArrayList<>();
        for (WantedInfo.Line line : conditions) {
            lines.add(Component.empty().append(line.name()).append(": ").append(Rarities.withoutBrackets(line.value())).withStyle(ChatFormatting.YELLOW));
            line.more().stream().limit(MAX_LINES).forEach(more -> lines.add(muted(more)));
        }
        return lines;
    }

    /** Why the price differs and what a click does, or why it does nothing. The price itself stands in the row. */
    static List<Component> offer(TradeTable table, Attempt attempt, Set<PriceReason> reasons) {
        MerchantOffer offer = table.offers().get(attempt.offer());
        OfferTerms terms = table.terms(attempt.offer());
        PriceComparison price = PriceComparison.of(offer);
        List<Component> lines = new ArrayList<>(sale(table, attempt.offer(), price));
        if (OfferRow.money(table, offer) > 0) lines.add(text(terms.kind() == OfferTerms.Kind.SELL ? "shop.hint.pays" : "shop.hint.costs", Coins.text(table.currency(), OfferRow.money(table, offer))));
        if (terms.kind() == OfferTerms.Kind.SELL && terms.itemsA() > 0 && price.now() != price.base()) lines.add(text("hint.pieces", price.now(), price.base()));
        lines.addAll(reasons(reasons, withoutSale(table, attempt.offer())));
        if (table.info(attempt.offer()).stopped() > 0) lines.add(stopped(table.info(attempt.offer()).stopped()));
        if (price.usual() > price.base()) lines.add(bad(text("price.demand")));
        lines.addAll(single(table, attempt.offer(), price));
        lines.add(attempt.reason().ok() ? muted(text("hint.click")) : bad(refused(table, attempt)));
        if (attempt.reason().ok() && terms.single() && terms.bundle() > 1) lines.add(muted(text("hint.click_piece")));
        if (!table.info(attempt.offer()).isLocked()) lines.addAll(limit(table, attempt.offer()));
        return lines;
    }

    /** With coins: the usual price if there was no room for it in the row, and what a single piece costs. */
    private static List<Component> single(TradeTable table, int offer, PriceComparison price) {
        OfferTerms terms = table.terms(offer);
        Currency currency = table.currency();
        List<Component> lines = new ArrayList<>();
        if (!currency.hasPurse()) return lines;
        if (terms.balance().signum() < 0 && terms.itemsA() == 0 && !price.isNormal() && table.info(offer).sale().isEmpty()) {
            lines.add(text("hint.usual_price", price(table, terms.balance().negate()), price(table, OfferRow.normal(currency, terms, price))));
        }
        if (!terms.single() || terms.bundle() == 1) return lines;
        Fraction each = terms.balanceFor(1);
        if (each.signum() < 0) lines.add(text("hint.piece_costs", amount(table, currency.roundedUp(each.negate()))));
        else {
            long pieces = currency.inEmeralds(currency.step()).dividedBy(each).ceil(); // one alone may not even bring the smallest coin
            if (pieces < terms.bundle()) lines.add(text("hint.pieces_bring", pieces, amount(table, each.times(pieces))));
        }
        return lines;
    }

    // ---------------------------------------------------------------- sales

    /** How far everything but a sale moves the first price. */
    private static int withoutSale(TradeTable table, int offer) {
        MerchantOffer one = table.offers().get(offer);
        return table.info(offer).sale().map(sale -> sale.without() - one.getItemCostA().count()).orElse(one.getSpecialPriceDiff());
    }

    private static List<Component> sale(TradeTable table, int offer, PriceComparison price) {
        SaleInfo sale = table.info(offer).sale().orElse(null);
        if (sale == null) return List.of();
        MerchantOffer one = table.offers().get(offer);
        int more = one.getCostB().is(one.getCostA().getItem()) ? one.getCostB().getCount() : 0; // 70 emeralds are 64 and 6
        List<Component> lines = new ArrayList<>(List.of(text(sale.regular() ? "sale.own" : "sale", sale.percent()).withStyle(ChatFormatting.GOLD)));
        boolean visitor = table.sales() != null && table.sales().until().kind() == Refill.Kind.NEVER;
        lines.add(text(visitor ? "sale.prices.now" : "sale.prices", price.exact() != null ? price(table, price.exact().base()) : worth(table, price.base() + more), price.exact() != null ? price(table, price.exact().now()) : worth(table, price.now() + more)));
        if (table.sales() != null) lines.add(until(table.sales().until()));
        return lines;
    }

    /** What the player pays, rounded like at the end of a trade. */
    private static Component price(TradeTable table, Fraction emeralds) {
        return amount(table, table.currency().roundedUp(emeralds));
    }

    private static Object worth(TradeTable table, int emeralds) {
        return table.currency().hasPurse() ? Coins.text(table.currency(), Fraction.of(emeralds)) : emeralds;
    }

    private static Component until(Refill refill) {
        return muted(text("sale.until." + refill.kind().name().toLowerCase(Locale.ROOT), refill.minutes()));
    }

    /** At the dots behind the experience. */
    static List<Component> regular(SaleState.Regular regular) {
        List<Component> lines = new ArrayList<>(List.of(text("sale.regular", regular.days(), regular.needed()).withStyle(ChatFormatting.GOLD)));
        int open = regular.needed() - regular.days();
        lines.add(muted(switch (regular.phase()) {
            case COUNTING -> open == 1 ? text("sale.regular.open.one") : text("sale.regular.open", open);
            case TOMORROW -> text("sale.regular.tomorrow");
            case SALE -> text("sale.regular.now");
            case ELSEWHERE -> text("sale.regular.elsewhere");
        }));
        if (regular.phase() == SaleState.Phase.COUNTING && regular.today()) lines.add(muted(text("sale.regular.today")));
        return lines;
    }

    /** At the row of all found items, on a day on which the merchant looks for something. */
    static List<Component> wantedToday(@Nullable FoundValues.Wanted wanted) {
        if (wanted == null) return List.of();
        String key = wanted.kind().toLanguageKey("tag.item").replace('/', '.'), plain = wanted.kind().getPath().substring(wanted.kind().getPath().lastIndexOf('/') + 1).replace('_', ' ');
        Component kind = TagNames.of(Component.translatableWithFallback(key, plain));
        boolean visitor = wanted.until().kind() == Refill.Kind.NEVER;
        return List.of(text(visitor ? "found.wanted.now" : "found.wanted", kind).withStyle(ChatFormatting.GOLD), text("found.wanted.more", wanted.percent()), until(wanted.until()));
    }

    private static Component stopped(int percent) {
        return muted(text("price.stopped", percent));
    }

    /** How much of it there is for this player, and why another merchant has nothing left either. */
    static List<Component> limit(TradeTable table, int offer) {
        Limit limit = table.info(offer).limit().orElse(null);
        Refill refill = table.refill();
        if (limit == null || refill == null) return List.of();
        if (refill.kind() == Refill.Kind.NEVER) return List.of(muted(text("limit.visit", limit.most(), limit.left())));
        return List.of(muted(text("limit.day", limit.most(), limit.left()).append(" ").append(everybody(table))));
    }

    /** Reasons for a lower (negative difference) or higher price. */
    private static List<Component> reasons(Set<PriceReason> reasons, int difference) {
        List<Component> lines = new ArrayList<>();
        if (difference < 0) {
            if (reasons.contains(PriceReason.HERO_OF_THE_VILLAGE)) lines.add(text("price.hero"));
            if (reasons.contains(PriceReason.GOOD_REPUTATION)) lines.add(text("price.good_reputation"));
            if (reasons.contains(PriceReason.OTHER)) lines.add(text("price.other_bonus"));
        } else if (difference > 0) {
            if (reasons.contains(PriceReason.BAD_REPUTATION)) lines.add(text("price.bad_reputation"));
            if (reasons.contains(PriceReason.OTHER)) lines.add(text("price.other_malus"));
        }
        lines.replaceAll(line -> line.copy().withStyle(difference < 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
        return lines;
    }

    /** At the stall of a player some reasons have another text. */
    static Component message(TradeTable table, TradeReason reason) {
        if (table.refill() != null && reason == TradeReason.SOLD_OUT) return table.refill().message();
        if (table.refill() != null && reason == TradeReason.NOT_ENOUGH_STOCK) return text("limit.fewer");
        return table.isStall() ? reason.stallMessage() : reason.message();
    }

    /** Why a click puts nothing on the table. */
    static Component refused(TradeTable table, Attempt attempt) {
        if (attempt.reason() == TradeReason.LOCKED && table.info(attempt.offer()).isLocked()) return table.info(attempt.offer()).lock().get();
        TradeTable.Need need = attempt.reason() == TradeReason.ITEMS_MISSING ? table.need(attempt.offer(), attempt.clicked()) : null;
        if (need != null) return text("hint.missing_items", need.needed() - need.left(), need.item().getHoverName());
        if (attempt.reason() == TradeReason.FUNDS_EMPTY) return text("funds.no_more");
        if (attempt.reason() == TradeReason.CLICK_IN_HOTBAR && !Styles.showsHotbar()) return TradeReason.ONLY_IN_HOTBAR.message();
        return attempt.reason() == TradeReason.NOT_ENOUGH_STOCK ? text(table.isStall() ? "shop.hint.no_more" : table.refill() != null ? "limit.no_more" : "hint.no_more") : message(table, attempt.reason());
    }

    /** Why the table cannot be settled. */
    static List<Component> blocked(TradeTable table) {
        TradePlan plan = table.plan();
        if (plan.reason() == TradeReason.NOTHING_ON_TABLE) return List.of(muted(plan.reason().message()));
        List<Component> lines = new ArrayList<>();
        if (plan.missing().signum() > 0) lines.add(bad(text("hint.missing_money", amount(table, plan.missing()))));
        if (plan.reason() == TradeReason.FUNDS_EMPTY && table.funds() != null) {
            lines.addAll(noMoney(table));
            lines.addAll(neverEnough(table));
            return lines;
        }
        if (plan.reason() == TradeReason.FUNDS_TOO_MUCH) {
            table.given().stream().filter(entry -> entry.line() == plan.culprit()).findFirst().ifPresent(entry -> lines.add(bad(text("funds.too_much")).append(" ")
                .append(text("funds.too_much.back", spare(table, entry), worth(table, plan.balance())).withStyle(ChatFormatting.WHITE))));
            return lines;
        }
        if (plan.reason() == TradeReason.FOUND_TOO_LITTLE) {
            lines.add(bad(text("hint.found_too_little", worthEmeralds(plan.sold()))));
            return lines;
        }
        if (plan.culprit() >= table.lines().size()) {
            table.given().stream().filter(entry -> entry.line() == plan.culprit()).findFirst().ifPresent(entry -> lines.add(entry.stack().getHoverName()));
            lines.add(bad(message(table, plan.reason())));
            return lines;
        }
        if (plan.culprit() >= 0) {
            OfferTerms terms = table.terms(table.lines().get(plan.culprit()).offer());
            WantedInfo wanted = table.info(table.lines().get(plan.culprit()).offer()).wanted().orElse(null);
            lines.add(wanted != null ? TagNames.of(wanted.group()) : (terms.kind() != OfferTerms.Kind.SELL ? terms.offer().getResult() : terms.itemsA() > 0 ? terms.offer().getCostA() : terms.offer().getCostB()).getHoverName());
        }
        if (plan.reason() == TradeReason.WHOLE_BUNDLES && plan.culprit() >= 0 && table.missingPieces(table.lines().get(plan.culprit()).offer()) > 0) {
            lines.add(bad(text("hint.missing_pieces", table.missingPieces(table.lines().get(plan.culprit()).offer()))));
            return lines;
        }
        lines.add(bad(plan.reason() == TradeReason.LOCKED ? table.info(table.lines().get(plan.culprit()).offer()).lock().orElse(message(table, plan.reason())) : message(table, plan.reason())));
        return lines;
    }

    /** What to take back, in pieces and not in bundles. Of an offer with two costs the first one is enough. */
    private static Component spare(TradeTable table, Entry entry) {
        long bundles = table.plan().spare();
        if (entry.offer() == TradeTable.FOUND) return bundles == 1 ? entry.stack().getHoverName() : text("funds.too_much.pieces", bundles, entry.stack().getHoverName());
        OfferTerms terms = table.terms(entry.offer());
        WantedInfo wanted = table.info(entry.offer()).wanted().orElse(null);
        boolean mixed = wanted != null && table.given().stream().filter(other -> other.line() == entry.line()).count() > 1; // "2x Iron Sword" would be wrong for two kinds of swords
        return text("funds.too_much.pieces", terms.single() ? table.plan().spare() : bundles * (terms.itemsA() > 0 ? terms.itemsA() : terms.itemsB()), mixed ? TagNames.of(wanted.group()) : entry.stack().getHoverName());
    }

    /** How far the special prices change one side of the settlement, null if they do not. */
    @Nullable
    static List<Component> change(TradeTable table, boolean buying, Set<PriceReason> reasons) {
        TradePlan plan = table.plan();
        int percent = buying ? table.usual().boughtPercent(plan) : table.usual().soldPercent(plan);
        if (percent == 0) return null;
        List<Component> lines = new ArrayList<>();
        Component change = Component.literal(Badge.text(percent)).withStyle(percent < 0 != buying ? ChatFormatting.RED : buying && table.hasSale() ? ChatFormatting.GOLD : ChatFormatting.GREEN);
        Fraction now = buying ? plan.bought() : plan.sold(), usual = buying ? table.usual().bought() : table.usual().sold();
        if (table.currency().hasPurse()) lines.add(text("hint.change", change, amount(table, now), amount(table, usual)));
        else lines.add(text("hint.change", change, decimal(now), text("money.many", decimal(usual))));
        boolean cheaper = false, dearer = false;
        int stopped = 0;
        for (TradeLine line : table.lines()) {
            OfferTerms terms = table.terms(line.offer());
            int difference = withoutSale(table, line.offer());
            if (terms.offer().getSpecialPriceDiff() == 0 || terms.balance().signum() == 0 || terms.balance().signum() < 0 != buying) continue;
            stopped = Math.max(stopped, table.info(line.offer()).stopped());
            cheaper |= difference < 0;
            dearer |= difference > 0;
            PriceComparison price = PriceComparison.of(terms.offer());
            if (!buying && terms.itemsA() > 0 && price.now() != price.usual() && lines.size() < MAX_LINES) {
                lines.add(muted(text("hint.pieces_of", terms.offer().getCostA().getHoverName(), price.now(), price.usual())));
            }
        }
        if (buying && table.hasSale()) lines.add(text("sale.included").withStyle(ChatFormatting.GOLD));
        if (cheaper) lines.addAll(reasons(reasons, -1));
        if (stopped > 0) lines.add(stopped(stopped));
        if (dearer) lines.addAll(reasons(reasons, 1));
        return lines;
    }

    /** The items that do not fit on the table. */
    static List<Component> more(List<Entry> hidden) {
        List<Component> lines = new ArrayList<>();
        for (Entry entry : hidden.subList(0, Math.min(MAX_LINES, hidden.size()))) {
            ItemStack stack = entry.stack();
            lines.add(text("hint.amount", entry.count(), stack.getHoverName()));
        }
        lines.add(muted(text("hint.more")));
        return lines;
    }
}
