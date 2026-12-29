package com.drehverschluss.tradescope.mixin.quark;

import com.drehverschluss.tradescope.mystery.MysteryEditing;
import com.drehverschluss.tradescope.swap.Swaps;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * With Quark a right click opens a shulker box, but only in the inventory and not in a chest. Two players trade with the menu of the inventory, and another window would end the trade. The
 * window for mystery goods can have the same menu, and what is not saved there would be gone. So it is like in a chest there: the click takes the box. Only applied with Quark.
 */
@Mixin(targets = "org.violetmoon.quark.content.management.module.ExpandedItemInteractionsModule", remap = false)
abstract class ShulkerBoxMixin {
    @Inject(method = "canOpenShulkerBox", at = @At("HEAD"), cancellable = true)
    private static void tradescope$notWhileTrading(ItemStack stack, ItemStack incoming, Slot slot, Player player, CallbackInfoReturnable<Boolean> result) {
        if (Swaps.isInWindow(player) || MysteryEditing.isInWindow(player)) result.setReturnValue(false);
    }
}
