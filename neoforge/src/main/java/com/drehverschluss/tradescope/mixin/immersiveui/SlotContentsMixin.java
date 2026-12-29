package com.drehverschluss.tradescope.mixin.immersiveui;

import com.drehverschluss.tradescope.client.screen.ItemWindow;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Immersive UI draws the item under the mouse larger than its slot. In the windows of Tradescope the light place under the mouse then lies behind the item, or it would be a smaller square in the
 * middle of it. At the end of this method everything is still as large as the item. Only applied with Immersive UI.
 */
@Mixin(AbstractContainerScreen.class)
abstract class SlotContentsMixin {
    @Inject(method = "renderSlotContents", at = @At("TAIL"))
    private void tradescope$behindItem(GuiGraphics graphics, ItemStack stack, Slot slot, String count, CallbackInfo info) {
        if ((Object) this instanceof ItemWindow<?> window) window.behindItem(graphics, slot);
    }
}
