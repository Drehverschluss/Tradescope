package com.drehverschluss.tradescope.mixin.client;

import com.drehverschluss.tradescope.client.screen.InventoryPurse;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Everybody who wants to know which slot the mouse is on asks this method, also mods that sort or drag items. */
@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin {
    @Inject(method = "isHovering(IIIIDD)Z", at = @At("HEAD"), cancellable = true)
    private void tradescope$belowPurse(int x, int y, int width, int height, double mouseX, double mouseY, CallbackInfoReturnable<Boolean> info) {
        if (InventoryPurse.covers((Screen) (Object) this, mouseX, mouseY)) info.setReturnValue(false);
    }
}
