package com.drehverschluss.tradescope.trade;

import javax.annotation.Nullable;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * The first price of an offer compared with its normal price. Only the first price ever changes; for an offer that buys
 * from the player it is the number of items the merchant asks for.
 *
 * @param base  without demand and special price
 * @param usual with demand, without special price
 * @param now   what the player pays
 * @param exact the price with coins if it is something between whole emeralds
 */
public record PriceComparison(int base, int usual, int now, @Nullable ExactPrice exact) {
    public static PriceComparison of(MerchantOffer offer) {
        MerchantOffer usual = ExactPrice.usual(offer);
        return new PriceComparison(offer.getBaseCostA().getCount(), usual.getCostA().getCount(), offer.getCostA().getCount(), ExactPrice.of(offer));
    }

    /** Nothing changes the price. */
    public boolean isNormal() {
        return difference() == 0;
    }

    /** A price in parts of an emerald says it better than the whole ones of the offer. */
    private int difference() {
        return exact != null && !exact.now().equals(exact.base()) ? exact.now().compareTo(exact.base()) : Integer.compare(now, base);
    }

    public boolean cheaper() {
        return difference() < 0;
    }

    public boolean dearer() {
        return difference() > 0;
    }
}
