package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.mystery.Mystery;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Two items become one. If any of them came out of mystery goods, the new one has the mark as well, whichever was on top. */
@Mixin(GrindstoneMenu.class)
abstract class GrindstoneMenuMixin {
    @ModifyReturnValue(method = "computeResult", at = @At("RETURN"))
    private ItemStack tradescope$keepLucky(ItemStack result, ItemStack top, ItemStack bottom) {
        return Mystery.marked(result, top, bottom);
    }
}
