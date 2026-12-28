package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.limit.Limit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * A whole trade, checked and calculated but not carried out: buying, selling and bartering settled in one amount. Nothing
 * outside is changed. The server carries out exactly this plan, the client can use the same calculation as a preview.
 *
 * @param reason   {@link TradeReason#OK} if everything fits
 * @param culprit  position of the refused line, -1 if the reason is not a single line
 * @param bought   emeralds for everything the player buys
 * @param sold     emeralds for everything the player sells
 * @param balance  emeralds the player pays (negative) or gets (positive), already rounded
 * @param worth    the same if the merchant had as much money as it takes. More than the balance: its funds are short, so the player has to agree
 * @param missing  emeralds the player is short of
 * @param spare    how many trades of the culprit (or pieces, of a found item and with coins) the player can take back and still gets the same money
 * @param slots    the inventory after the trade; only complete if the reason is OK
 * @param wallet   the purse after the trade, the same as before if there is none or if the plan was refused
 * @param bookings the offers to book, empty if the plan was refused
 */
public record TradePlan(TradeReason reason, int culprit, Fraction bought, Fraction sold, Fraction balance, Fraction worth, Fraction missing, long spare,
                        InventoryDraft slots, Wallet wallet, List<Booking> bookings) {
    /**
     * One offer to book; the stacks are examples of what was handed over (empty: paid with money).
     *
     * @param bundles whole trades that are finished now, with coins maybe none yet
     * @param unpaid  so many of the bundles bring the player nothing at all. Always 0 in a plan that is not refused, but nobody may learn anything from such a trade
     * @param pieces  what changes hands now
     * @param trades  the same as a part of a trade or several of them
     * @param started what is open of the next trade afterwards, null if this offer is only traded in whole ones
     */
    public record Booking(MerchantOffer offer, int bundles, ItemStack paidA, ItemStack paidB, int unpaid, int pieces, Fraction trades, @Nullable Fraction started) {
        /** Only whole trades. */
        public Booking(MerchantOffer offer, int bundles, ItemStack paidA, ItemStack paidB, int unpaid) {
            this(offer, bundles, paidA, paidB, unpaid, bundles, Fraction.of(bundles), null);
        }
    }

    /**
     * Found items a merchant buys without an offer.
     *
     * @param value emeralds for one piece
     */
    public record Found(SlotUse use, Fraction value) {}

    /** Does the player get less than everything is worth? */
    public boolean isShort() {
        return balance.compareTo(worth) < 0;
    }

    public static TradePlan create(Currency currency, MerchantOffers offers, Set<Integer> locked, List<ItemStack> inventory, List<TradeLine> lines) {
        return create(currency, offers, locked, Map.of(), null, inventory, lines, List.of());
    }

    /** Without a purse. */
    public static TradePlan create(Currency currency, MerchantOffers offers, Set<Integer> locked, Map<Integer, Limit> limits, @Nullable Fraction funds, List<ItemStack> inventory, List<TradeLine> lines, List<Found> found) {
        return create(currency, offers, locked, limits, funds, inventory, Wallet.NONE, lines, found);
    }

    /**
     * @param offers    the offers of the merchant as they are now
     * @param locked    positions of offers this player cannot trade yet
     * @param limits    how much this player can still trade, by position; offers about the same goods share it. Those without one only have their stock
     * @param funds      emeralds the merchant can pay out, null if there is no end to them
     * @param inventory the 36 slots the player trades with
     * @param wallet    the purse of the player
     * @param found     they are taken last. A refused one counts behind the lines as the culprit
     */
    public static TradePlan create(Currency currency, MerchantOffers offers, Set<Integer> locked, Map<Integer, Limit> limits, @Nullable Fraction funds, List<ItemStack> inventory, Wallet wallet, List<TradeLine> lines, List<Found> found) {
        InventoryDraft slots = new InventoryDraft(inventory, Inventory.getSelectionSize()); // the hotbar stays as it is as long as there is room elsewhere
        try {
            return calculate(currency, offers, locked, limits, funds, slots, wallet, lines, found);
        } catch (ArithmeticException e) {
            return refused(TradeReason.AMOUNT_TOO_LARGE, -1, slots, wallet);
        }
    }

    private static TradePlan refused(TradeReason reason, int line, InventoryDraft slots, Wallet wallet) {
        return new Amounts(Fraction.ZERO, Fraction.ZERO, Fraction.ZERO, Fraction.ZERO).refused(reason, line, slots, wallet);
    }

    /** What is known about the money before anything else is checked, so a preview has it even if something is refused. */
    private record Amounts(Fraction bought, Fraction sold, Fraction balance, Fraction worth) {
        private TradePlan refused(TradeReason reason, int line, InventoryDraft slots, Wallet wallet) {
            return refused(reason, line, Fraction.ZERO, 0, slots, wallet);
        }

        private TradePlan refused(TradeReason reason, int line, Fraction missing, long spare, InventoryDraft slots, Wallet wallet) {
            return new TradePlan(reason, line, bought, sold, balance, worth, missing, spare, slots, wallet, List.of());
        }
    }

    private static TradePlan calculate(Currency currency, MerchantOffers offers, Set<Integer> locked, Map<Integer, Limit> limits, @Nullable Fraction funds, InventoryDraft slots, Wallet before, List<TradeLine> lines,
                                       List<Found> found) {
        if (lines.isEmpty() && found.isEmpty()) return refused(TradeReason.NOTHING_ON_TABLE, -1, slots, before);
        // First what everything costs, so a preview has the amounts even if a line is refused below.
        Fraction bought = Fraction.ZERO, sold = Fraction.ZERO;
        List<OfferTerms> allTerms = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            TradeLine line = lines.get(i);
            if (line.offer() < 0 || line.offer() >= offers.size() || !seen.add(line.offer())) return refused(TradeReason.INVALID_REQUEST, i, slots, before);
            OfferTerms terms = OfferTerms.of(currency, offers.get(line.offer()));
            if (line.pieces() < 1) return refused(TradeReason.BAD_AMOUNT, i, slots, before);
            if (!terms.single() && line.pieces() % terms.bundle() != 0) return refused(TradeReason.WHOLE_BUNDLES, i, slots, before);
            Fraction amount = terms.balanceFor(line.pieces());
            if (amount.signum() < 0) bought = bought.minus(amount);
            else sold = sold.plus(amount);
            allTerms.add(terms);
        }
        for (int i = 0; i < found.size(); i++) {
            if (found.get(i).use().count() < 1) return refused(TradeReason.BAD_AMOUNT, lines.size() + i, slots, before);
            sold = sold.plus(found.get(i).value().times(found.get(i).use().count()));
        }
        // Rounded once, here, in favor of the merchant.
        Fraction sum = sold.minus(bought);
        Fraction worth = sum.signum() < 0 ? currency.roundedUp(sum.negate()).negate() : currency.roundedDown(sum), till = funds == null ? null : currency.roundedDown(funds);
        Fraction balance = till != null && worth.compareTo(till) > 0 ? till : worth;
        Amounts amounts = new Amounts(bought, sold, balance, worth);

        // Nobody gives anything away for nothing. Together with goods it still counts.
        if (worth.signum() == 0 && sum.signum() > 0 && bought.signum() == 0) return amounts.refused(currency.hasPurse() ? TradeReason.TOO_LITTLE : TradeReason.FOUND_TOO_LITTLE, -1, slots, before);

        Map<Integer, Fraction> together = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            Limit limit = limits.get(lines.get(i).offer());
            if (limit != null) together.merge(limit.pool(), Fraction.of(lines.get(i).pieces()).times(limit.bundle()).dividedBy(allTerms.get(i).bundle()), Fraction::plus);
        }
        List<Booking> bookings = new ArrayList<>();
        Map<Item, Long> promised = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            TradeLine line = lines.get(i);
            OfferTerms terms = allTerms.get(i);
            ItemStack[] paid = {ItemStack.EMPTY, ItemStack.EMPTY};
            Limit limit = limits.get(line.offer());
            long left = terms.pieces(limit);
            boolean tooMuch = line.pieces() > left || limit != null && together.get(limit.pool()).compareTo(limit.exact()) > 0;
            TradeReason reason = locked.contains(line.offer()) ? TradeReason.LOCKED : left <= 0 ? TradeReason.SOLD_OUT : tooMuch ? TradeReason.NOT_ENOUGH_STOCK
                : takeItems(currency, terms, line.pieces(), slots, line.slots(), paid);
            if (!reason.ok()) return amounts.refused(reason, i, slots, before);

            Fraction trades = new Fraction(line.pieces(), terms.bundle()), started = terms.single() ? Started.plus(Started.of(terms.offer()), trades) : trades;
            int bundles = Math.toIntExact(started.floor());
            bookings.add(new Booking(terms.offer(), bundles, paid[0], paid[1], 0, line.pieces(), trades, terms.single() ? started.minus(Fraction.of(bundles)) : null));
            ItemStack result = terms.offer().getResult();
            if (terms.goods().isEmpty()) promised.merge(result.getItem(), Math.multiplyExact((long) result.getCount(), bundles), Math::addExact);
        }

        for (int i = 0; i < found.size(); i++) {
            SlotUse use = found.get(i).use();
            TradeReason reason = use.slot() < 0 || use.slot() >= slots.size() ? TradeReason.INVALID_REQUEST : slots.take(use.slot(), use.count()) ? TradeReason.OK : TradeReason.ITEMS_MISSING;
            if (!reason.ok()) return amounts.refused(reason, lines.size() + i, slots, before);
        }

        Wallet wallet = before; // null as soon as something does not fit into the slots
        if (balance.signum() < 0) {
            Fraction missing = balance.negate().minus(currency.owned(slots, before));
            if (missing.signum() > 0) return amounts.refused(TradeReason.NOT_ENOUGH_MONEY, -1, missing, 0, slots, before);
            wallet = currency.pay(slots, before, balance.negate());
        }
        boolean fits = wallet != null;
        for (int i = 0; i < bookings.size(); i++) fits = fits && allTerms.get(i).handOut(slots, bookings.get(i).pieces());
        if (fits && balance.signum() > 0) {
            wallet = currency.give(slots, wallet, balance, promised);
            fits = wallet != null;
        }
        if (!fits) return amounts.refused(TradeReason.INVENTORY_FULL, -1, slots, before);
        if (before.overflowsWith(wallet)) return amounts.refused(TradeReason.PURSE_FULL, -1, slots, before);
        if (balance.compareTo(worth) < 0) {
            if (balance.signum() == 0) return amounts.refused(TradeReason.FUNDS_EMPTY, -1, slots, before);
            Spare spare = spare(sum.minus(balance), lines, allTerms, found);
            if (spare != null) return amounts.refused(TradeReason.FUNDS_TOO_MUCH, spare.line, Fraction.ZERO, spare.count, slots, before);
            withoutPay(bookings, allTerms, worth.minus(balance));
        }
        return new TradePlan(TradeReason.OK, -1, bought, sold, balance, worth, Fraction.ZERO, 0, slots, wallet, List.copyOf(bookings));
    }

    private record Spare(int line, long count, Fraction value) {}

    /**
     * The funds are short. Nobody should give anything away for nothing: is there something the player can take back without getting less?
     *
     * @param open what the things are worth beyond the money there is
     * @return what saves the most, null if every single thing is needed
     */
    @Nullable
    private static Spare spare(Fraction open, List<TradeLine> lines, List<OfferTerms> terms, List<Found> found) {
        Spare best = null;
        for (int i = 0; i < lines.size() + found.size(); i++) {
            boolean offer = i < lines.size();
            boolean single = offer && terms.get(i).single();
            Fraction one = single ? terms.get(i).balanceFor(1) : offer ? terms.get(i).balance() : found.get(i - lines.size()).value();
            long count = single ? lines.get(i).pieces() : offer ? lines.get(i).pieces() / terms.get(i).bundle() : found.get(i - lines.size()).use().count();
            if (one.signum() <= 0) continue;
            count = Math.min(count, open.dividedBy(one).floor());
            Fraction value = one.times(count);
            if (count > 0 && (best == null || value.compareTo(best.value) > 0)) best = new Spare(i, count, value);
        }
        return best;
    }

    /** Marks what the player gets nothing for. With {@link #spare} there is nothing like that; should it ever fail, no merchant learns anything from it. */
    static void withoutPay(List<Booking> bookings, List<OfferTerms> terms, Fraction open) {
        for (int i = bookings.size() - 1; i >= 0; i--) {
            Fraction one = terms.get(i).balance();
            if (one.signum() <= 0) continue;
            Booking booking = bookings.get(i);
            int unpaid = (int) Math.min(booking.bundles(), open.dividedBy(one).floor());
            if (unpaid <= 0) continue;
            bookings.set(i, new Booking(booking.offer(), booking.bundles(), booking.paidA(), booking.paidB(), unpaid, booking.pieces(), booking.trades(), booking.started()));
            open = open.minus(one.times(unpaid));
        }
    }

    /** Takes the named items out of the slots: exactly what the first cost needs, then exactly what the second one needs. */
    private static TradeReason takeItems(Currency currency, OfferTerms terms, int pieces, InventoryDraft slots, List<SlotUse> uses, ItemStack[] paid) {
        long[] needed = {(long) terms.itemsA() * pieces / terms.bundle(), (long) terms.itemsB() * pieces / terms.bundle()};
        for (SlotUse use : uses) {
            int cost = needed[0] > 0 ? 0 : 1;
            if (use.slot() < 0 || use.slot() >= slots.size() || use.count() < 1 || use.count() > needed[cost]) return TradeReason.INVALID_REQUEST;
            ItemStack stack = slots.get(use.slot());
            if (stack.getCount() < use.count()) return TradeReason.ITEMS_MISSING;
            if (!terms.accepts(cost == 0, stack)) return terms.isRefused(stack) ? TradeReason.LUCKY_ITEM : TradeReason.WRONG_ITEM;
            if (paid[cost].isEmpty()) paid[cost] = stack.copyWithCount(1);
            slots.take(use.slot(), use.count());
            needed[cost] -= use.count();
        }
        return needed[0] == 0 && needed[1] == 0 ? TradeReason.OK : TradeReason.ITEMS_MISSING;
    }
}
