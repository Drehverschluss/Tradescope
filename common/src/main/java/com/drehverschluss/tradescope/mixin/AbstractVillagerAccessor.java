package com.drehverschluss.tradescope.mixin;

import javax.annotation.Nullable;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** For rolling the offers of a merchant again. */
@Mixin(AbstractVillager.class)
public interface AbstractVillagerAccessor {
    /** Null as long as nobody has asked for them. */
    @Nullable
    @Accessor("offers")
    MerchantOffers tradescope$offers();

    @Accessor("offers")
    void tradescope$offers(MerchantOffers offers);

    @Invoker("updateTrades")
    void tradescope$updateTrades();
}
