package com.drehverschluss.tradescope.test.mixin;

import com.drehverschluss.tradescope.test.Booked;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts every trade of an offer, also if its stock is full again at once. */
@Mixin(MerchantOffer.class)
abstract class BookedMixin implements Booked {
    @Unique
    private int tests$booked;

    @Inject(method = "increaseUses", at = @At("HEAD"))
    private void tests$count(CallbackInfo info) {
        tests$booked++;
    }

    @Override
    public int tests$booked() {
        return tests$booked;
    }
}
