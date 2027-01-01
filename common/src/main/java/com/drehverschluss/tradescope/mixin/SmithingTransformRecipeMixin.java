package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.mystery.Mystery;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** An upgrade keeps the data of the item, but a recipe that gives custom_data of its own replaces all of it. The mark of mystery goods stays. */
@Mixin(SmithingTransformRecipe.class)
abstract class SmithingTransformRecipeMixin {
    @ModifyReturnValue(method = "assemble(Lnet/minecraft/world/item/crafting/SmithingRecipeInput;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;", at = @At("RETURN"))
    private ItemStack tradescope$keepLucky(ItemStack result, SmithingRecipeInput input, HolderLookup.Provider registries) {
        return Mystery.marked(result, input.base());
    }
}
