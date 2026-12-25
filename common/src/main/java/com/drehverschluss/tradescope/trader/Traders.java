package com.drehverschluss.tradescope.trader;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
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

    /** Are the normal offers of this trader known? */
    static boolean isKnown(ResourceLocation trader) {
        if (isProfession(trader)) return hasOffers(BuiltInRegistries.VILLAGER_PROFESSION.get(trader));
        return trader.equals(WANDERING_TRADER) || !GoblinTraders.pools(trader).isEmpty();
    }

    private static boolean hasOffers(VillagerProfession profession) {
        var levels = VillagerTrades.TRADES.get(profession);
        return levels != null && levels.values().stream().anyMatch(listings -> listings.length > 0);
    }

    /** All professions that trade. */
    public static List<VillagerProfession> professions() {
        return BuiltInRegistries.VILLAGER_PROFESSION.stream().filter(Traders::hasOffers).toList();
    }

    /** Every trader whose normal offers are known. */
    public static List<ResourceLocation> known() {
        List<ResourceLocation> known = new ArrayList<>();
        BuiltInRegistries.VILLAGER_PROFESSION.forEach(profession -> { if (hasOffers(profession)) known.add(BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession)); });
        known.add(WANDERING_TRADER);
        known.addAll(GoblinTraders.types());
        return known;
    }
}
