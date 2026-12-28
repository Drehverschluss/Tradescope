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
 * @param spare    how many trades of the culprit (or pieces of a found item) the player can take back and still gets the same money
 * @param slots    the inventory after the trade; only complete if the reason is OK
 * @param bookings the offers to book, empty if the plan was refused
 */
public record TradePlan(TradeReason reason, int culprit, Fraction bought, Fraction sold, Fraction balance, Fraction worth, Fraction missing, long spare,
                        InventoryDraft slots, List<Booking> bookings) {
    /**
     * One offer to book; the stacks are examples of what was handed over (empty: paid with money).
     *
     * @param unpaid so many of the bundles bring the player nothing at all. Always 0 in a plan that is not refused, but nobody may learn anything from such a trade
     */
    public record Booking(MerchantOffer offer, int bundles, ItemStack paidA, ItemStack paidB, int unpaid) {}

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

    /**
     * @param offers    the offers of the merchant as they are now
     * @param locked    positions of offers this player cannot trade yet
     * @param limits    how much this player can still trade, by position; offers about the same goods share it. Those without one only have their stock
     * @param funds      emeralds the merchant can pay out, null if there is no end to them
     * @param inventory the 36 slots the player trades with
     * @param found     they are taken last. A refused one counts behind the lines as the culprit
     */
    public static TradePlan create(Currency currency, MerchantOffers offers, Set<Integer> locked, Map<Integer, Limit> limits, @Nullable Fraction funds, List<ItemStack> inventory, List<TradeLine> lines, List<Found> found) {
        InventoryDraft slots = new InventoryDraft(inventory, Inventory.getSelectionSize()); // the hotbar stays as it is as long as there is room elsewhere
        try {
            return calculate(currency, offers, locked, limits, funds, slots, lines, found);
        } catch (ArithmeticException e) {
            return refused(TradeReason.AMOUNT_TOO_LARGE, -1, slots);
        }
    }

    private static TradePlan refused(TradeReason reason, int line, InventoryDraft slots) {
        return new TradePlan(reason, line, Fraction.ZERO, Fraction.ZERO, Fraction.ZERO, Fraction.ZERO, Fraction.ZERO, 0, slots, List.of());
    }

    private static TradePlan calculate(Currency currency, MerchantOffers offers, Set<Integer> locked, Map<Integer, Limit> limits, @Nullable Fraction funds, InventoryDraft slots, List<TradeLine> lines,
                                       List<Found> found) {
        if (lines.isEmpty() && found.isEmpty()) return refused(TradeReason.NOTHING_ON_TABLE, -1, slots);
        // First what everything costs, so a preview has the amounts even if a line is refused below.
        Fraction bought = Fraction.ZERO, sold = Fraction.ZERO;
        List<OfferTerms> allTerms = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            TradeLine line = lines.get(i);
            if (line.offer() < 0 || line.offer() >= offers.size() || !seen.add(line.offer())) return refused(TradeReason.INVALID_REQUEST, i, slots);
            OfferTerms terms = OfferTerms.of(currency, offers.get(line.offer()));
            if (line.pieces() < 1) return refused(TradeReason.BAD_AMOUNT, i, slots);
            if (line.pieces() % terms.bundle() != 0) return refused(TradeReason.WHOLE_BUNDLES, i, slots);
            Fraction amount = terms.balanceFor(line.pieces());
            if (amount.signum() < 0) bought = bought.minus(amount);
            else sold = sold.plus(amount);
            allTerms.add(terms);
        }
        for (int i = 0; i < found.size(); i++) {
            if (found.get(i).use().count() < 1) return refused(TradeReason.BAD_AMOUNT, lines.size() + i, slots);
            sold = sold.plus(found.get(i).value().times(found.get(i).use().count()));
        }
        // Rounded once, here, in favor of the merchant.
        Fraction sum = sold.minus(bought);
        Fraction worth = sum.signum() < 0 ? currency.roundedUp(sum.negate()).negate() : currency.roundedDown(sum), purse = funds == null ? null : currency.roundedDown(funds);
        Fraction balance = purse != null && worth.compareTo(purse) > 0 ? purse : worth;

        if (!found.isEmpty() && worth.signum() == 0 && sum.signum() > 0 && bought.signum() == 0) return new TradePlan(TradeReason.FOUND_TOO_LITTLE, -1, bought, sold, balance, worth, Fraction.ZERO, 0, slots, List.of());

        Map<Integer, Long> together = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            Limit limit = limits.get(lines.get(i).offer());
            if (limit != null) together.merge(limit.pool(), Math.multiplyExact((long) lines.get(i).pieces() / allTerms.get(i).bundle(), limit.bundle()), Math::addExact);
        }
        List<Booking> bookings = new ArrayList<>();
        Map<Item, Long> promised = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            TradeLine line = lines.get(i);
            OfferTerms terms = allTerms.get(i);
            int bundles = line.pieces() / terms.bundle();
            ItemStack[] paid = {ItemStack.EMPTY, ItemStack.EMPTY};
            Limit limit = limits.get(line.offer());
            boolean tooMuch = bundles > terms.stock() || limit != null && together.get(limit.pool()) > limit.pieces();
            TradeReason reason = locked.contains(line.offer()) ? TradeReason.LOCKED : terms.stock() <= 0 ? TradeReason.SOLD_OUT : tooMuch ? TradeReason.NOT_ENOUGH_STOCK
                : takeItems(currency, terms, bundles, slots, line.slots(), paid);
            if (!reason.ok()) return new TradePlan(reason, i, bought, sold, balance, worth, Fraction.ZERO, 0, slots, List.of());

            Booking booking = new Booking(terms.offer(), bundles, paid[0], paid[1], 0);
            bookings.add(booking);
            ItemStack result = terms.offer().getResult();
            if (terms.goods().isEmpty()) promised.merge(result.getItem(), Math.multiplyExact((long) result.getCount(), bundles), Math::addExact);
        }

        for (int i = 0; i < found.size(); i++) {
            SlotUse use = found.get(i).use();
            TradeReason reason = use.slot() < 0 || use.slot() >= slots.size() ? TradeReason.INVALID_REQUEST : slots.take(use.slot(), use.count()) ? TradeReason.OK : TradeReason.ITEMS_MISSING;
            if (!reason.ok()) return new TradePlan(reason, lines.size() + i, bought, sold, balance, worth, Fraction.ZERO, 0, slots, List.of());
        }

        boolean fits = true;
        if (balance.signum() < 0) {
            Fraction missing = balance.negate().minus(currency.owned(slots));
            if (missing.signum() > 0) return new TradePlan(TradeReason.NOT_ENOUGH_MONEY, -1, bought, sold, balance, worth, missing, 0, slots, List.of());
            fits = currency.pay(slots, balance.negate());
        }
        for (int i = 0; i < bookings.size(); i++) fits = fits && allTerms.get(i).handOut(slots, bookings.get(i).bundles());
        if (balance.signum() > 0) fits = fits && currency.give(slots, balance, promised);
        if (!fits) return new TradePlan(TradeReason.INVENTORY_FULL, -1, bought, sold, balance, worth, Fraction.ZERO, 0, slots, List.of());
        if (balance.compareTo(worth) < 0) {
            if (balance.signum() == 0) return new TradePlan(TradeReason.FUNDS_EMPTY, -1, bought, sold, balance, worth, Fraction.ZERO, 0, slots, List.of());
            Spare spare = spare(sum.minus(balance), lines, allTerms, found);
            if (spare != null) return new TradePlan(TradeReason.FUNDS_TOO_MUCH, spare.line, bought, sold, balance, worth, Fraction.ZERO, spare.count, slots, List.of());
            withoutPay(bookings, allTerms, worth.minus(balance));
        }
        return new TradePlan(TradeReason.OK, -1, bought, sold, balance, worth, Fraction.ZERO, 0, slots, List.copyOf(bookings));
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
            Fraction one = offer ? terms.get(i).balance() : found.get(i - lines.size()).value();
            long count = offer ? lines.get(i).pieces() / terms.get(i).bundle() : found.get(i - lines.size()).use().count();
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
            bookings.set(i, new Booking(booking.offer(), booking.bundles(), booking.paidA(), booking.paidB(), unpaid));
            open = open.minus(one.times(unpaid));
        }
    }

    /** Takes the named items out of the slots: exactly what the first cost needs, then exactly what the second one needs. */
    private static TradeReason takeItems(Currency currency, OfferTerms terms, int bundles, InventoryDraft slots, List<SlotUse> uses, ItemStack[] paid) {
        long[] needed = {(long) terms.itemsA() * bundles, (long) terms.itemsB() * bundles};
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
