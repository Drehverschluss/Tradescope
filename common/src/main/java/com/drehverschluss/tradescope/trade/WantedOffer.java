package com.drehverschluss.tradescope.trade;

import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * An offer for everything with certain properties, as Tradescope trades with it. Only made for one look at the offers: the merchant itself has {@link #source}, which nobody
 * else can use. The price is always the same, no discount and no demand changes it.
 */
public final class WantedOffer extends MerchantOffer {
    private final MerchantOffer source;
    private final Predicate<ItemStack> fits;

    /** @param left trades that are possible until it restocks */
    public WantedOffer(MerchantOffer source, int left, Predicate<ItemStack> fits) {
        super(source.getItemCostA(), source.getItemCostB(), source.getResult(), 0, left, source.getXp(), 0);
        this.source = source;
        this.fits = fits;
    }

    /** The one the merchant has. */
    public MerchantOffer source() {
        return source;
    }

    /** The same with another number of trades that are possible. */
    public WantedOffer withStock(int left) {
        return new WantedOffer(source, left, fits);
    }

    /** Is a single piece something the merchant wants here? */
    public boolean fits(ItemStack stack) {
        return fits.test(stack);
    }

    /** Never less because of a discount. What stands here is only a sign for all the items that fit, with the right count. */
    @Override
    public ItemStack getCostA() {
        return getBaseCostA();
    }

    @Override
    public boolean satisfiedBy(ItemStack a, ItemStack b) {
        if (a.getCount() < getBaseCostA().getCount() || !fits.test(a)) return false;
        return getItemCostB().map(cost -> cost.test(b) && b.getCount() >= cost.count()).orElse(b.isEmpty());
    }

    /** Nothing ever goes through the menu of the game. */
    @Override
    public boolean take(ItemStack a, ItemStack b) {
        return false;
    }

    @Override
    public MerchantOffer copy() {
        return new WantedOffer(source, getMaxUses(), fits);
    }
}
