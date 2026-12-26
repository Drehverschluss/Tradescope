package com.drehverschluss.tradescope.trade;

import java.util.List;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * What the table would cost and pay without special prices (discounts and surcharges for this player). Demand stays in, it
 * is the same for everybody. Only for showing the difference, a trade is always settled with the real prices.
 *
 * @param bought emeralds for everything the player buys
 * @param sold   emeralds for the same number of sold pieces, exact: 46 pieces at 32 for one emerald are 23/16
 */
public record UsualAmounts(Fraction bought, Fraction sold) {
    /** The usual amounts for the same table; those of the plan itself if they cannot be calculated exactly. */
    public static UsualAmounts of(Currency currency, MerchantOffers offers, List<TradeLine> lines, List<TradePlan.Found> found, TradePlan plan) {
        Fraction bought = Fraction.ZERO, sold = Fraction.ZERO;
        try {
            for (TradePlan.Found one : found) sold = sold.plus(one.value().times(one.use().count())); // always the same
            for (TradeLine line : lines) {
                MerchantOffer offer = offers.get(line.offer()), usual = offer.copy();
                usual.resetSpecialPriceDiff();
                Fraction amount = OfferTerms.of(currency, usual).balanceFor(line.pieces());
                if (OfferTerms.of(currency, offer).balance().signum() < 0) bought = bought.minus(amount);
                else sold = sold.plus(amount);
            }
            return new UsualAmounts(bought, sold);
        } catch (ArithmeticException e) { // very many different bundle sizes: rather no comparison than a refused table
            return new UsualAmounts(plan.bought(), plan.sold());
        }
    }

    /** How much more (positive) or less the goods cost than usual, in whole percent. */
    public int boughtPercent(TradePlan plan) {
        return percent(plan.bought(), bought);
    }

    /** How much more (positive) or less the player gets than usual, in whole percent. */
    public int soldPercent(TradePlan plan) {
        return percent(plan.sold(), sold);
    }

    /**
     * How far the special price changes one offer: less to pay is negative, more for the same items is positive. Without any
     * money it counts the items the merchant asks for.
     */
    public static int offerPercent(Currency currency, MerchantOffer offer) {
        MerchantOffer usual = offer.copy();
        usual.resetSpecialPriceDiff();
        OfferTerms now = OfferTerms.of(currency, offer), before = OfferTerms.of(currency, usual);
        if (now.kind() == OfferTerms.Kind.SELL) return percent(now.balanceFor(1), before.balanceFor(1));
        return now.itemsA() == 0 ? percent(now.balance().negate(), before.balance().negate())
            : percent(Fraction.of(offer.getCostA().getCount()), Fraction.of(usual.getCostA().getCount()));
    }

    private static int percent(Fraction now, Fraction usual) {
        try {
            return usual.signum() <= 0 ? 0 : Math.toIntExact(now.minus(usual).times(100).dividedBy(usual).rounded());
        } catch (ArithmeticException e) {
            return 0;
        }
    }
}
