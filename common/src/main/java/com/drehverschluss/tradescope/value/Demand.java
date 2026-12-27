package com.drehverschluss.tradescope.value;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

/**
 * What a merchant looks for today among found items.
 *
 * @param kind    an item tag
 * @param percent so much more for the rarity, never for the material
 */
public record Demand(ResourceLocation kind, int percent) {
    boolean isAbout(ItemStack stack) {
        return stack.is(TagKey.create(Registries.ITEM, kind));
    }
}
