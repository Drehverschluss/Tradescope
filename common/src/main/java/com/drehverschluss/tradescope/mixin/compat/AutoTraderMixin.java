package com.drehverschluss.tradescope.mixin.compat;

import com.drehverschluss.tradescope.trade.CoinOffer;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Easy Villagers: its auto trader works without a player, so it would sell goods nobody has unlocked. With coins it trades with those. */
@Pseudo
@Mixin(targets = "de.maxhenkel.easyvillagers.blocks.tileentity.AutoTraderTileentity", remap = false)
abstract class AutoTraderMixin {
    @Dynamic
    @ModifyReturnValue(method = "getOffer", at = @At("RETURN"))
    private MerchantOffer tradescope$onlyOpen(MerchantOffer offer) {
        return offer == null || OfferLocks.needsPlayer(offer) ? null : CoinOffer.of(offer);
    }
}
