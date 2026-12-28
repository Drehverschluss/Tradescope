package com.drehverschluss.tradescope.limit;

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
        if (sale == null) return without;
        // A sale and other discounts add up, but never below the limit for all of them together. And a sale alone never makes the goods cheaper than what somebody else pays for them.
        int with = Math.max(rules == null ? normal - sale.less() : rules.free(offer, cost, normal) - sale.less(), rules == null ? 1 : rules.least(offer, cost));
        return Math.min(without, Math.max(with, sale.floor()));
    }

    /** What it would be without the sale. Only for showing it, changes another mod makes to the result do not count. */
    public static int withoutSale(MerchantOffer offer) {
        PriceRules rules = current;
        ItemCost cost = offer.getItemCostA();
        int normal = Mth.clamp(cost.count() + demand(offer, cost) + offer.getSpecialPriceDiff(), 1, cost.itemStack().getMaxStackSize());
        return rules == null ? normal : rules.limited(offer, cost, normal);
    }

    /** The lowest price all discounts together may ever lead to, as long as nobody has bought any of it. */
    public static int leastWithoutDemand(MerchantOffer offer) {
        PriceRules rules = current;
        return rules == null ? 1 : Math.max(1, Mth.positiveCeilDiv(offer.getItemCostA().count() * (100 - rules.discount), 100));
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
        int wanted = Mth.clamp(cost.count() + (steady ? 0 : demand(offer, cost)) + offer.getSpecialPriceDiff() - (sale == null ? 0 : sale.less()), 1, cost.itemStack().getMaxStackSize());
        return wanted >= least(offer, cost) ? 0 : isPayout(offer) ? bonus : discount;
    }
}
