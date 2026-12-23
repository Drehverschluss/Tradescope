package com.drehverschluss.tradescope.test.mixin;

import com.drehverschluss.tradescope.test.ClientInput;
import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shift, Ctrl and Alt are held when the test says so, whatever the real keyboard does. */
@Mixin(InputConstants.class)
public abstract class HeldKeysMixin {
    @Inject(method = "isKeyDown", at = @At("HEAD"), cancellable = true)
    private static void tradescope_tests$held(long window, int key, CallbackInfoReturnable<Boolean> callback) {
        if (ClientInput.active && key >= 340 && key <= 347) callback.setReturnValue(ClientInput.HELD.contains(key));
    }
}
