package com.drehverschluss.tradescope.limit;

import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.trade.Started;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/** An offer with what is left of it for one player. Only made for one look at the offers, the merchant itself has {@link #source}. */
public final class LimitedOffer extends MerchantOffer {
    private final MerchantOffer source;

    LimitedOffer(MerchantOffer source, int left) {
        super(source.getItemCostA(), source.getItemCostB(), source.getResult(), 0, left, source.getXp(), source.getPriceMultiplier());
        this.source = source;
        Started.copy(source, this);
        ExactPrice.copy(source, this);
    }

    /** The one the merchant has. */
    public MerchantOffer source() {
        return source;
    }

    @Override
    public ItemStack getCostA() {
        return source.getCostA();
    }

    @Override
    public ItemStack getCostB() {
        return source.getCostB();
    }

    /** Some mods have their own rules. */
    @Override
    public boolean satisfiedBy(ItemStack a, ItemStack b) {
        return source.satisfiedBy(a, b);
    }

    @Override
    public ItemStack assemble() {
        return source.assemble();
    }

    /** Nothing ever goes through the menu of the game. */
    @Override
    public boolean take(ItemStack a, ItemStack b) {
        return false;
    }

    @Override
    public MerchantOffer copy() {
        return new LimitedOffer(source, getMaxUses());
    }
}
