package com.drehverschluss.tradescope.test.mixin;

import com.drehverschluss.tradescope.test.StylePackTests;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Windows without items and texts: those may look different with a resource pack, everything else may not. */
@Mixin(GuiGraphics.class)
abstract class BareGraphicsMixin {
    @Inject(method = "drawString*", at = @At("HEAD"), cancellable = true)
    private void noText(CallbackInfoReturnable<Integer> result) {
        if (StylePackTests.bare) result.setReturnValue(0);
    }

    /** How large every part of a style is drawn. */
    @Inject(method = "blitSprite(Lnet/minecraft/resources/ResourceLocation;IIIII)V", at = @At("HEAD"))
    private void size(ResourceLocation sprite, int x, int y, int offset, int width, int height, CallbackInfo info) {
        if (StylePackTests.bare) StylePackTests.drawn(sprite, height);
    }

    @Inject(method = "renderTooltipInternal", at = @At("HEAD"), cancellable = true)
    private void noTooltip(CallbackInfo info) {
        if (StylePackTests.bare) info.cancel();
    }

    @Inject(method = {"renderItem*", "renderItemDecorations*"}, at = @At("HEAD"), cancellable = true)
    private void noItem(CallbackInfo info) {
        if (StylePackTests.bare) info.cancel();
    }
}
