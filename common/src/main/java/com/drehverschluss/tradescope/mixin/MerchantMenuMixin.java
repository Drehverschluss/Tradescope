package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.trade.CoinOffer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A click on an offer in the window of the game gets the coins out of the inventory instead of emeralds. */
@Mixin(MerchantMenu.class)
abstract class MerchantMenuMixin {
    @WrapOperation(method = "tryMoveItems", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/trading/MerchantOffers;get(I)Ljava/lang/Object;"))
    private Object tradescope$inCoins(MerchantOffers offers, int index, Operation<Object> get) {
        return CoinOffer.of((MerchantOffer) get.call(offers, index));
    }
}
