package com.drehverschluss.tradescope.mixin.compat;

import com.drehverschluss.tradescope.trade.CoinOffer;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Supplementaries: its Red Merchant has a menu of his own. A click on an offer there looks for coins in the inventory as well. */
@Pseudo
@Mixin(targets = "net.mehvahdjukaar.supplementaries.common.inventories.RedMerchantMenu", remap = false)
abstract class RedMerchantMixin {
    @Dynamic
    @ModifyReturnValue(method = "getOffers", at = @At("RETURN"))
    private MerchantOffers tradescope$inCoins(MerchantOffers offers) {
        return offers == null ? null : CoinOffer.all(offers);
    }
}
