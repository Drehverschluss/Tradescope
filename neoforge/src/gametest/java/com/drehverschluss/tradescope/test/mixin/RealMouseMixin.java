package com.drehverschluss.tradescope.test.mixin;

import com.drehverschluss.tradescope.test.ClientInput;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The real mouse and the test leave each other alone: no movement, no click, no wheel, and the game never catches the pointer. */
@Mixin(MouseHandler.class)
public abstract class RealMouseMixin {
    @Inject(method = {"onMove(JDD)V", "onScroll(JDD)V", "onPress(JIII)V"}, at = @At("HEAD"), cancellable = true)
    private void tradescope_tests$ignoreRealMouse(CallbackInfo callback) {
        if (ClientInput.ignoresReal()) callback.cancel();
    }

    @Inject(method = "grabMouse()V", at = @At("HEAD"), cancellable = true)
    private void tradescope_tests$leaveRealMouse(CallbackInfo callback) {
        if (ClientInput.active) callback.cancel();
    }
}
