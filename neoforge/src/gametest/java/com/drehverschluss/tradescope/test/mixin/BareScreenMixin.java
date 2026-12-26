package com.drehverschluss.tradescope.test.mixin;

import com.drehverschluss.tradescope.test.StylePackTests;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** One color behind the window, the world looks different with every resource pack. */
@Mixin(Screen.class)
abstract class BareScreenMixin {
    @Inject(method = "renderTransparentBackground", at = @At("HEAD"), cancellable = true)
    private void oneColor(GuiGraphics graphics, CallbackInfo info) {
        if (!StylePackTests.bare) return;
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0xFF203040);
        info.cancel();
    }
}
