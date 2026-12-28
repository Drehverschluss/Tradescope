package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.mystery.Mystery;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The item on the left keeps its mark by itself. Repaired with one of the same kind out of mystery goods it gets one: otherwise something worn would become something new that can be sold. A book gives none. */
@Mixin(AnvilMenu.class)
abstract class AnvilMenuMixin extends ItemCombinerMenu {
    private AnvilMenuMixin(MenuType<?> type, int id, Inventory inventory, ContainerLevelAccess access) {
        super(type, id, inventory, access);
    }

    @Inject(method = "createResult", at = @At("RETURN"))
    private void tradescope$keepLucky(CallbackInfo info) {
        ItemStack result = resultSlots.getItem(0), left = inputSlots.getItem(0), right = inputSlots.getItem(1);
        if (!result.isEmpty() && result.isDamageableItem() && right.is(result.getItem()) && right.has(Mystery.LUCKY) && !result.has(Mystery.LUCKY)) resultSlots.setItem(0, Mystery.marked(result.copy(), left, right));
    }
}
