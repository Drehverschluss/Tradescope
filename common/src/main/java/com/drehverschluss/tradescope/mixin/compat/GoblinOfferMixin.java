package com.drehverschluss.tradescope.mixin.compat;

import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.trader.OfferMark;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Goblin Traders turns every saved offer into one of its own when it loads a goblin, value by value. */
@Pseudo
@Mixin(targets = "com.mrcrayfish.goblintraders.trades.GoblinMerchantOffer", remap = false)
abstract class GoblinOfferMixin {
    /** It has its own rules for what it takes. */
    @Dynamic
    @Inject(method = "satisfiedBy", at = @At("HEAD"), cancellable = true)
    private void tradescope$refuse(ItemStack a, ItemStack b, CallbackInfoReturnable<Boolean> info) {
        if (Mystery.isRefused(a) || Mystery.isRefused(b)) info.setReturnValue(false);
    }

    @Dynamic
    @Inject(method = "<init>(Lnet/minecraft/world/item/trading/MerchantOffer;)V", at = @At("RETURN"))
    private void tradescope$keepMark(MerchantOffer loaded, CallbackInfo info) {
        ((OfferMark.Holder) this).tradescope$mark(OfferMark.of(loaded));
    }
}
