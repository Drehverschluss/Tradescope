package com.drehverschluss.tradescope.limit;

import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.sale.OfferSale;
import com.drehverschluss.tradescope.trade.Currency;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * How far prices can move away from the normal ones, in the one place where the game works out the first price of an offer. So everything is in it already, whoever has given the
 * discount, and it counts for both trade windows. Also asked by other threads.
 *
 * @param steady   demand never makes anything more expensive
 * @param discount how much less players pay at most, in percent; 100 for no limit
 * @param bonus    how much more money players get at most for the same things, in percent; below 0 for no limit
 */
public record PriceRules(boolean steady, int discount, int bonus) {
    /** Null: exactly as in the game. */
    @Nullable
    private static volatile PriceRules current;

    @Nullable
    public static PriceRules current() {
        return current;
    }

    /** Whenever the settings may have changed. */
    public static void update() {
        boolean steady = Services.CONFIG.steadyPrices(), limited = Services.CONFIG.limitsDiscounts();
        if (!steady && !limited) current = null;
        else {
            PriceRules now = new PriceRules(steady, limited ? Services.CONFIG.mostDiscount() : 100, limited ? Services.CONFIG.mostBonus() : -1);
            if (!now.equals(current)) current = now;
        }
    }

    public static void stopped() {
        current = null;
    }

    /**
     * The first price of an offer, with everything that counts.
     *
     * @param normal what the game and other mods have worked out
     */
    public static int count(MerchantOffer offer, ItemCost cost, int normal) {
        PriceRules rules = current;
        OfferSale sale = OfferSale.of(offer);
        int without = rules == null ? normal : rules.limited(offer, cost, normal);
        return sale == null ? without : Math.toIntExact(withSale(rules, offer, cost, normal, without, sale).ceil());
    }

    /** A sale and other discounts add up, but never below the limit for all of them together. And a sale alone never makes the goods cheaper than what somebody else pays for them. */
    private static Fraction withSale(@Nullable PriceRules rules, MerchantOffer offer, ItemCost cost, int normal, int without, OfferSale sale) {
        boolean coins = Currency.current().hasPurse();
        Fraction least = rules == null ? Fraction.of(coins ? 0 : 1) : coins ? rules.leastExact(offer, cost) : Fraction.of(rules.least(offer, cost));
        Fraction with = Fraction.of(rules == null ? normal : rules.free(offer, cost, normal)).minus(sale.less()).max(least);
        return with.max(sale.floor()).min(Fraction.of(without));
    }

    // ---------------------------------------------------------------- with coins

    /** Pieces of the first price, also parts of them. Only a sale makes any, every other discount is about whole ones like in the game. */
    public static Fraction exact(MerchantOffer offer) {
        PriceRules rules = current;
        OfferSale sale = OfferSale.of(offer);
        ItemCost cost = offer.getItemCostA();
        int normal = ((ExactPrice.Holder) offer).tradescope$normal(), without = rules == null ? normal : rules.limited(offer, cost, normal);
        return sale == null ? Fraction.of(without) : withSale(rules, offer, cost, normal, without, sale);
    }

    /** Pieces of the first price with the demand, but without anything special for this player. */
    public static int withoutSpecial(MerchantOffer offer) {
        ItemCost cost = offer.getItemCostA();
        return Mth.clamp(cost.count() + (current != null && current.steady ? 0 : demand(offer, cost)), 1, cost.itemStack().getMaxStackSize());
    }

    /** The limit for all discounts together, for a price that is not whole. */
    public static Fraction atLeast(Fraction price, Fraction usual) {
        PriceRules rules = current;
        return rules == null ? price : price.max(usual.times(100 - rules.discount).dividedBy(100));
    }

    private Fraction leastExact(MerchantOffer offer, ItemCost cost) {
        long usual = Mth.clamp(cost.count() + (steady ? 0 : demand(offer, cost)), 1, cost.itemStack().getMaxStackSize());
        return Fraction.of(usual * (100 - discount)).dividedBy(100);
    }

    /** What it would be without the sale. Only for showing it, changes another mod makes to the result do not count. */
    public static int withoutSale(MerchantOffer offer) {
        PriceRules rules = current;
        ItemCost cost = offer.getItemCostA();
        int normal = Mth.clamp(cost.count() + demand(offer, cost) + offer.getSpecialPriceDiff(), 1, cost.itemStack().getMaxStackSize());
        return rules == null ? normal : rules.limited(offer, cost, normal);
    }

    /** The lowest price all discounts together may ever lead to, as long as nobody has bought any of it. */
    public static Fraction leastWithoutDemand(MerchantOffer offer) {
        PriceRules rules = current;
        if (Currency.current().hasPurse()) return rules == null ? Fraction.ZERO : Fraction.of((long) offer.getItemCostA().count() * (100 - rules.discount)).dividedBy(100);
        return Fraction.of(rules == null ? 1 : Math.max(1, Mth.positiveCeilDiv(offer.getItemCostA().count() * (100 - rules.discount), 100)));
    }

    /** Without a sale. */
    private int limited(MerchantOffer offer, ItemCost cost, int normal) {
        return Math.max(free(offer, cost, normal), least(offer, cost));
    }

    /** Without the limit for discounts. */
    private int free(MerchantOffer offer, ItemCost cost, int normal) {
        int demand = demand(offer, cost), largest = cost.itemStack().getMaxStackSize();
        if (!steady || demand == 0) return normal;
        // Another mod may have changed the result on its way out of the method.
        int other = normal - Mth.clamp(cost.count() + demand + offer.getSpecialPriceDiff(), 1, largest);
        return Mth.clamp(cost.count() + offer.getSpecialPriceDiff() + other, 1, largest);
    }

    /** Like the game does it. */
    private static int demand(MerchantOffer offer, ItemCost cost) {
        return Math.max(0, Mth.floor((float) (cost.count() * offer.getDemand()) * offer.getPriceMultiplier()));
    }

    /** The price can never be lower than this. Rounded up, for the merchant. */
    private int least(MerchantOffer offer, ItemCost cost) {
        long usual = Mth.clamp(cost.count() + (steady ? 0 : demand(offer, cost)), 1, cost.itemStack().getMaxStackSize());
        if (isPayout(offer)) return bonus < 0 ? 1 : (int) Mth.positiveCeilDiv(Math.toIntExact(usual * 100), 100 + bonus);
        return Math.max(1, Mth.positiveCeilDiv(Math.toIntExact(usual * (100 - discount)), 100));
    }

    /** Does the merchant pay with money? Then the first price are the pieces it wants. */
    private static boolean isPayout(MerchantOffer offer) {
        Currency currency = Currency.current();
        return currency.isMoney(offer.getResult()) && !currency.isMoney(offer.getBaseCostA());
    }

    /** The limit in percent that keeps this price from being even better, 0 if none does. */
    public int stoppedAt(MerchantOffer offer) {
        if (Mystery.isSoldBy(offer)) return 0; // no discount ever counts there
        ItemCost cost = offer.getItemCostA();
        OfferSale sale = OfferSale.of(offer);
        boolean exact = sale != null && Currency.current().hasPurse();
        int normal = cost.count() + (steady ? 0 : demand(offer, cost)) + offer.getSpecialPriceDiff(), largest = cost.itemStack().getMaxStackSize();
        Fraction wanted = Fraction.of(sale == null ? Mth.clamp(normal, 1, largest) : normal).minus(sale == null ? Fraction.ZERO : sale.less()).max(Fraction.of(exact ? 0 : 1)).min(Fraction.of(largest));
        return wanted.compareTo(exact ? leastExact(offer, cost) : Fraction.of(least(offer, cost))) >= 0 ? 0 : isPayout(offer) ? bonus : discount;
    }
}
