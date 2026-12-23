package com.drehverschluss.tradescope.test.mixin;

import com.drehverschluss.tradescope.test.ClientInput;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Whoever types while the window is in front must not disturb the test. */
@Mixin(KeyboardHandler.class)
public abstract class RealKeyboardMixin {
    @Inject(method = {"keyPress(JIIII)V", "charTyped(JII)V"}, at = @At("HEAD"), cancellable = true)
    private void tradescope_tests$ignoreRealKeys(CallbackInfo callback) {
        if (ClientInput.ignoresReal()) callback.cancel();
    }
}
