package com.drehverschluss.tradescope.trade;

import net.minecraft.world.item.trading.MerchantOffer;

/**
 * The first price of an offer compared with its normal price. Only the first price ever changes; for an offer that buys
 * from the player it is the number of items the merchant asks for.
 *
 * @param base  without demand and special price
 * @param usual with demand, without special price
 * @param now   what the player pays
 */
public record PriceComparison(int base, int usual, int now) {
    public static PriceComparison of(MerchantOffer offer) {
        MerchantOffer usual = offer.copy();
        usual.resetSpecialPriceDiff();
        return new PriceComparison(offer.getBaseCostA().getCount(), usual.getCostA().getCount(), offer.getCostA().getCount());
    }

    public boolean cheaper() {
        return now < base;
    }

    public boolean dearer() {
        return now > base;
    }
}
