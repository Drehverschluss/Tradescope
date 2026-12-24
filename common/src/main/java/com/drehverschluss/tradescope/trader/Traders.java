package com.drehverschluss.tradescope.trader;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.trading.Merchant;

/** The names of traders in files: the profession of a villager or the type of another merchant. */
public final class Traders {
    public static final ResourceLocation WANDERING_TRADER = BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.WANDERING_TRADER);

    private Traders() {}

    /** Null if a merchant has no name, for example because it is no entity. */
    @Nullable
    public static ResourceLocation idOf(Merchant merchant) {
        if (merchant instanceof Villager villager) return BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().getProfession());
        return merchant instanceof Entity entity ? BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) : null;
    }

    static boolean isProfession(ResourceLocation trader) {
        return BuiltInRegistries.VILLAGER_PROFESSION.containsKey(trader);
    }

    static boolean exists(ResourceLocation trader) {
        return isProfession(trader) || BuiltInRegistries.ENTITY_TYPE.containsKey(trader);
    }

    /** Every trader whose normal offers are known. */
    public static List<ResourceLocation> known() {
        List<ResourceLocation> known = new ArrayList<>();
        BuiltInRegistries.VILLAGER_PROFESSION.forEach(profession -> {
            var levels = VillagerTrades.TRADES.get(profession);
            if (levels != null && levels.values().stream().anyMatch(listings -> listings.length > 0)) known.add(BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession));
        });
        known.add(WANDERING_TRADER);
        known.addAll(GoblinTraders.types());
        return known;
    }
}
