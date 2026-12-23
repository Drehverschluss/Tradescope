package com.drehverschluss.tradescope.trade;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * How Tradescope reads one offer: which side it belongs to, what is money and what has to come out of the inventory.
 * The offer itself stays as it is. Prices include discounts and demand.
 *
 * @param bundle  pieces per trade: goods when buying, handed over items when selling
 * @param itemsA  items of the first cost per bundle that come from chosen slots, 0 if it is paid with money
 * @param itemsB  the same for the second cost
 * @param balance emeralds per bundle, negative if the player pays
 */
public record OfferTerms(MerchantOffer offer, Kind kind, int bundle, int itemsA, int itemsB, Fraction balance) {
    public enum Kind {
        /** Money for goods. */
        BUY,
        /** Money and an item for goods. */
        BUY_WITH_ITEM,
        /** Items for goods, no money. Also money for money (emeralds for a block): there the player wants exactly that item. */
        BARTER,
        /** Items for money. */
        SELL
    }

    public static OfferTerms of(Currency currency, MerchantOffer offer) {
        ItemStack costA = offer.getCostA(), costB = offer.getCostB(), result = offer.getResult();
        boolean moneyA = currency.isMoney(costA), moneyB = currency.isMoney(costB), pays = currency.isMoney(result);
        if (pays && moneyA && (moneyB || costB.isEmpty())) moneyA = moneyB = pays = false;

        int itemsA = moneyA ? 0 : costA.getCount(), itemsB = moneyB ? 0 : costB.getCount();
        Fraction balance = Fraction.ZERO;
        if (moneyA) balance = balance.minus(currency.worth(costA));
        if (moneyB) balance = balance.minus(currency.worth(costB));
        if (pays) balance = balance.plus(currency.worth(result));

        Kind kind = pays ? Kind.SELL : !moneyA && !moneyB ? Kind.BARTER : itemsA + itemsB > 0 ? Kind.BUY_WITH_ITEM : Kind.BUY;
        int bundle = !pays ? result.getCount() : itemsA > 0 ? itemsA : itemsB;
        return new OfferTerms(offer, kind, Math.max(1, bundle), itemsA, itemsB, balance);
    }

    /** Does the offer take this item for its first (or second) cost? The offer decides itself, some mods have their own rules. */
    public boolean accepts(boolean first, ItemStack stack) {
        ItemStack costA = offer.getCostA(), costB = offer.getCostB().copy();
        return first ? offer.satisfiedBy(stack.copyWithCount(costA.getCount()), costB) : offer.satisfiedBy(costA, stack.copyWithCount(costB.getCount()));
    }

    /** Emeralds for a number of pieces, exact. Negative if the player pays. */
    public Fraction balanceFor(int pieces) {
        return balance.times(pieces).dividedBy(bundle);
    }

    /** Bundles left in stock. */
    public long stock() {
        return offer.isOutOfStock() ? 0 : (long) offer.getMaxUses() - offer.getUses();
    }
}
