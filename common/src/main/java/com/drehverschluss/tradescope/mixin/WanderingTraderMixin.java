package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.trader.TraderOffers;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.npc.WanderingTrader;
import org.spongepowered.asm.mixin.Mixin;

/** Around the whole method and not at its start: Villager API cancels it there for the merchants it has offers for. */
@Mixin(WanderingTrader.class)
abstract class WanderingTraderMixin {
    @WrapMethod(method = "updateTrades")
    private void tradescope$useFiles(Operation<Void> normal) {
        TraderOffers.roll((WanderingTrader) (Object) this, normal::call);
    }
}
