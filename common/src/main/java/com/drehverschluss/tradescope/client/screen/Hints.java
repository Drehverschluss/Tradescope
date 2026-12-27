package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.TradeTable.Attempt;
import com.drehverschluss.tradescope.client.TradeTable.Entry;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.network.FoundValues;
import com.drehverschluss.tradescope.network.WantedItems;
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
import net.minecraft.network.chat.Component;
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

    static MutableComponent muted(Component text) {
        return text.copy().withStyle(ChatFormatting.GRAY);
    }

    /** Breaks long sentences into lines that fit beside the mouse. If they were any longer, the game would break every line a second time and leave single words behind. */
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

    /** "0.9 emeralds" */
    static MutableComponent worthEmeralds(Fraction amount) {
        String worth = worth(amount);
        return text(worth.equals("1") ? "money.one" : "money.many", worth);
    }

    /** Found items on the table with gems in them. */
    static List<Component> gems(TradeTable table) {
        return named("hint.gems", table.chosenWith(FoundValues.Worth::gems, WantedItems.Fitting::gems));
    }

    /** Between the first and the second click on the button. */
    static List<Component> askAgain(TradeTable table) {
        List<Component> lines = new ArrayList<>(named("hint.ask_again", table.chosenWith(FoundValues.Worth::special, WantedItems.Fitting::special)));
        lines.addAll(gems(table));
        return lines;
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
        List<Component> lines = new ArrayList<>();
        if (terms.kind() == OfferTerms.Kind.SELL && terms.itemsA() > 0 && price.now() != price.base()) lines.add(text("hint.pieces", price.now(), price.base()));
        lines.addAll(reasons(reasons, offer.getSpecialPriceDiff()));
        if (table.info(attempt.offer()).stopped() > 0) lines.add(stopped(table.info(attempt.offer()).stopped()));
        if (price.usual() > price.base()) lines.add(bad(text("price.demand")));
        lines.add(attempt.reason().ok() ? muted(text("hint.click")) : bad(refused(table, attempt)));
        if (!table.info(attempt.offer()).isLocked()) lines.addAll(limit(table, attempt.offer()));
        return lines;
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
        ResourceLocation trader = ResourceLocation.tryParse(table.trader());
        String plural = trader == null ? "" : "tradescope.plural." + trader.toLanguageKey();
        return List.of(muted(text("limit.day", limit.most(), limit.left()).append(" ").append(I18n.exists(plural) ? text("limit.everybody", Component.translatable(plural)) : text("limit.everybody.kind"))));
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
        if (attempt.reason() == TradeReason.CLICK_IN_HOTBAR && !Styles.showsHotbar()) return TradeReason.ONLY_IN_HOTBAR.message();
        return attempt.reason() == TradeReason.NOT_ENOUGH_STOCK ? text(table.isStall() ? "stall.hint.no_more" : table.refill() != null ? "limit.no_more" : "hint.no_more") : message(table, attempt.reason());
    }

    /** Why the table cannot be settled. */
    static List<Component> blocked(TradeTable table) {
        TradePlan plan = table.plan();
        if (plan.reason() == TradeReason.NOTHING_ON_TABLE) return List.of(muted(plan.reason().message()));
        List<Component> lines = new ArrayList<>();
        if (plan.missing().signum() > 0) lines.add(bad(text("hint.missing_money", emeralds(plan.missing()))));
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

    /** How far the special prices change one side of the settlement, null if they do not. */
    @Nullable
    static List<Component> change(TradeTable table, boolean buying, Set<PriceReason> reasons) {
        TradePlan plan = table.plan();
        int percent = buying ? table.usual().boughtPercent(plan) : table.usual().soldPercent(plan);
        if (percent == 0) return null;
        List<Component> lines = new ArrayList<>();
        Component change = Component.literal(Badge.text(percent)).withStyle(percent < 0 == buying ? ChatFormatting.GREEN : ChatFormatting.RED);
        lines.add(text("hint.change", change, decimal(buying ? plan.bought() : plan.sold()), text("money.many", decimal(buying ? table.usual().bought() : table.usual().sold()))));
        boolean cheaper = false, dearer = false;
        int stopped = 0;
        for (TradeLine line : table.lines()) {
            OfferTerms terms = table.terms(line.offer());
            int difference = terms.offer().getSpecialPriceDiff();
            if (difference == 0 || terms.balance().signum() == 0 || terms.balance().signum() < 0 != buying) continue;
            stopped = Math.max(stopped, table.info(line.offer()).stopped());
            cheaper |= difference < 0;
            dearer |= difference > 0;
            PriceComparison price = PriceComparison.of(terms.offer());
            if (!buying && terms.itemsA() > 0 && price.now() != price.usual() && lines.size() < MAX_LINES) {
                lines.add(muted(text("hint.pieces_of", terms.offer().getCostA().getHoverName(), price.now(), price.usual())));
            }
        }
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
