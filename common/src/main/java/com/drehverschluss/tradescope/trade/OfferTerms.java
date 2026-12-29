package com.drehverschluss.tradescope.trade;

import javax.annotation.Nullable;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.mystery.Mystery;
import java.util.List;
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
 * @param goods   items the player gets for one bundle, empty if it is only money
 * @param single  every number of pieces can be traded and not only whole bundles: goods for money, with coins that are small enough
 */
public record OfferTerms(MerchantOffer offer, Kind kind, int bundle, int itemsA, int itemsB, Fraction balance, List<ItemStack> goods, boolean single) {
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
        if (offer instanceof ExactOffer exact) return of(currency, exact);
        ItemStack costA = offer.getCostA(), costB = offer.getCostB(), result = offer.getResult();
        // What is asked for because of its properties is never the price, not even an emerald.
        boolean moneyA = !(offer instanceof WantedOffer) && currency.isMoney(costA), moneyB = currency.isMoney(costB), pays = currency.isMoney(result);
        if (pays && moneyA && (moneyB || costB.isEmpty())) moneyA = moneyB = pays = false;

        int itemsA = moneyA ? 0 : costA.getCount(), itemsB = moneyB ? 0 : costB.getCount();
        Fraction balance = Fraction.ZERO;
        if (moneyA) balance = balance.minus(currency.worth(costA));
        if (moneyB) balance = balance.minus(currency.worth(costB));
        if (pays) balance = balance.plus(currency.worth(result));
        ExactPrice exact = currency.hasPurse() && balance.signum() != 0 ? ExactPrice.of(offer) : null;
        if (exact != null) balance = pays ? exact.now() : exact.now().negate();

        Kind kind = pays ? Kind.SELL : !moneyA && !moneyB ? Kind.BARTER : itemsA + itemsB > 0 ? Kind.BUY_WITH_ITEM : Kind.BUY;
        int bundle = !pays ? result.getCount() : itemsA > 0 ? itemsA : itemsB;
        boolean single = currency.hasPurse() && (kind == Kind.BUY || kind == Kind.SELL && (itemsA == 0 || itemsB == 0));
        return new OfferTerms(offer, kind, Math.max(1, bundle), itemsA, itemsB, balance, pays ? List.of() : List.of(result), single);
    }

    /** At the stall of a player it is clear which side is which: what the stall wants never counts as money, and it may pay with two things. */
    private static OfferTerms of(Currency currency, ExactOffer offer) {
        Fraction balance = currency.hasPurse() ? currency.inEmeralds(offer.money()) : Fraction.ZERO;
        if (offer.isWanted()) {
            for (ItemStack pay : offer.results()) balance = balance.plus(currency.worth(pay));
            int items = offer.getCostA().getCount();
            return new OfferTerms(offer, Kind.SELL, Math.max(1, items), items, 0, balance, offer.results().stream().filter(pay -> !currency.isMoney(pay)).toList(), false);
        }
        ItemStack costA = offer.getCostA(), costB = offer.getCostB();
        int itemsA = currency.isMoney(costA) ? 0 : costA.getCount(), itemsB = currency.isMoney(costB) ? 0 : costB.getCount();
        balance = balance.negate().minus(currency.worth(costA)).minus(currency.worth(costB));
        Kind kind = balance.signum() == 0 ? Kind.BARTER : itemsA + itemsB > 0 ? Kind.BUY_WITH_ITEM : Kind.BUY;
        return new OfferTerms(offer, kind, Math.max(1, offer.getResult().getCount()), itemsA, itemsB, balance, offer.results(), false);
    }

    /** Puts the goods in as they are handed out. False if not everything fits. */
    boolean handOut(InventoryDraft slots, int pieces) {
        boolean fits = true;
        if (offer instanceof ExactOffer exact && exact.handed() != null) {
            for (ItemStack real : exact.handed()) fits = fits && slots.insert(real, real.getCount());
            return fits;
        }
        for (ItemStack one : goods.isEmpty() || offer instanceof ExactOffer ? goods : List.of(offer.assemble())) fits = fits && slots.insert(one, (long) one.getCount() * pieces / bundle);
        return fits;
    }

    /** Only the very same item with the same data will do, see {@link ExactOffer#fits}. */
    boolean isExact() {
        return offer instanceof ExactOffer;
    }

    /** Does the offer take this item for its first (or second) cost? The offer decides itself, some mods have their own rules. */
    public boolean accepts(boolean first, ItemStack stack) {
        return !isRefused(stack) && wouldAccept(first, stack);
    }

    /** What came out of mystery goods is never sold to a trader, and neither is what is still closed. Players buy it from each other. */
    public boolean isRefused(ItemStack stack) {
        return !(offer instanceof ExactOffer) && Mystery.isRefused(stack);
    }

    /** The same without that rule, so the window can say what is wrong with the item. */
    boolean wouldAccept(boolean first, ItemStack given) {
        ItemStack stack = isRefused(given) ? Mystery.unmarked(given) : given;
        if (offer instanceof WantedOffer wanted) return first ? wanted.fits(stack) : wanted.getItemCostB().filter(cost -> cost.test(stack)).isPresent();
        ItemStack costA = offer.getCostA(), costB = offer.getCostB().copy();
        return first ? offer.satisfiedBy(stack.copyWithCount(costA.getCount()), costB) : offer.satisfiedBy(costA, stack.copyWithCount(costB.getCount()));
    }

    /** Emeralds for a number of pieces, exact. Negative if the player pays. */
    public Fraction balanceFor(int pieces) {
        return balance.times(pieces).dividedBy(bundle);
    }

    /** Bundles left in stock, a started one counts. */
    public long stock() {
        return offer.isOutOfStock() ? 0 : (long) offer.getMaxUses() - offer.getUses();
    }

    /** Pieces left in stock, without those that are gone from a started bundle. */
    public long pieces() {
        return single ? Math.max(0, Fraction.of(stock()).minus(Started.of(offer)).times(bundle).floor()) : stock() * bundle;
    }

    /** The same for one player. The limit counts every single piece, so nothing of a started bundle has to be taken off again. */
    public long pieces(@Nullable Limit limit) {
        return !single || limit == null ? pieces() : limit.exact().times(bundle).dividedBy(limit.bundle()).floor();
    }
}
