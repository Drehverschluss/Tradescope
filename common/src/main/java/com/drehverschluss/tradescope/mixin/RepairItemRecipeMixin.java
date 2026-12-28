package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.mystery.Mystery;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Two worn items become a new one in the crafting grid, without any data of the old ones. The mark of mystery goods stays. */
@Mixin(RepairItemRecipe.class)
abstract class RepairItemRecipeMixin {
    @ModifyReturnValue(method = "assemble(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;", at = @At("RETURN"))
    private ItemStack tradescope$keepLucky(ItemStack result, CraftingInput input, HolderLookup.Provider registries) {
        return Mystery.marked(result, input.items().toArray(ItemStack[]::new));
    }
}
