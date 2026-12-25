package com.drehverschluss.tradescope.trader;

import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.trading.Merchant;

/**
 * Which villagers offer an entry: a villager has the type of the biome it comes from, like desert or taiga.
 *
 * @param only   nobody else, empty for all of them
 * @param except none of these
 */
public record VillagerKinds(Set<ResourceLocation> only, Set<ResourceLocation> except) {
    static final VillagerKinds ALL = new VillagerKinds(Set.of(), Set.of());

    boolean fits(Merchant merchant) {
        if (this == ALL || !(merchant instanceof Villager villager)) return true;
        ResourceLocation type = BuiltInRegistries.VILLAGER_TYPE.getKey(villager.getVillagerData().getType());
        return (only.isEmpty() || only.contains(type)) && !except.contains(type);
    }
}
