package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.gambler.OwnTrader;
import com.drehverschluss.tradescope.gambler.OwnTraders;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.trading.Merchant;
import org.apache.commons.lang3.StringUtils;

/** The names of traders in files: the profession of a villager or the type of another merchant. */
public final class Traders {
    public static final ResourceLocation WANDERING_TRADER = BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.WANDERING_TRADER);

    private Traders() {}

    /** Null if a merchant has no name, for example because it is no entity. */
    @Nullable
    public static ResourceLocation idOf(Merchant merchant) {
        if (merchant instanceof Villager villager) return BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().getProfession());
        if (merchant instanceof Gambler gambler) return gambler.kind();
        return merchant instanceof Entity entity ? BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) : null;
    }

    /** "Cleric", the way the game names them. Server only, clients do not know the own traders of a pack. */
    public static Component nameOf(ResourceLocation trader) {
        if (OwnTraders.get(trader) instanceof OwnTrader own) return own.look().title();
        if (!isProfession(trader)) return BuiltInRegistries.ENTITY_TYPE.containsKey(trader) ? BuiltInRegistries.ENTITY_TYPE.get(trader).getDescription() : Component.literal(trader.toString());
        String type = trader.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? trader.getPath() : trader.getNamespace() + "." + trader.getPath();
        return Component.translatableWithFallback(EntityType.VILLAGER.getDescriptionId() + "." + type, StringUtils.capitalize(trader.getPath().replace('_', ' ')));
    }

    static boolean isProfession(ResourceLocation trader) {
        return BuiltInRegistries.VILLAGER_PROFESSION.containsKey(trader);
    }

    /** Does the file of this trader have "levels" and not "groups"? Professions and all own traders. Clients only know the names of those, so this has to be enough. */
    static boolean hasLevels(ResourceLocation trader) {
        return isProfession(trader) || trader.equals(Gambler.ID) || !BuiltInRegistries.ENTITY_TYPE.containsKey(trader);
    }

    /** The gambler, or somebody a pack has made up. Server only. */
    static boolean isOwn(ResourceLocation trader) {
        return OwnTraders.get(trader) != null;
    }

    static boolean exists(ResourceLocation trader) {
        return isProfession(trader) || BuiltInRegistries.ENTITY_TYPE.containsKey(trader) || isOwn(trader);
    }

    /** Are the normal offers of this trader known? */
    static boolean isKnown(ResourceLocation trader) {
        if (isProfession(trader)) return hasOffers(BuiltInRegistries.VILLAGER_PROFESSION.get(trader));
        return trader.equals(WANDERING_TRADER) || isOwn(trader) || !GoblinTraders.pools(trader).isEmpty();
    }

    private static boolean hasOffers(VillagerProfession profession) {
        var levels = VillagerTrades.TRADES.get(profession);
        return levels != null && levels.values().stream().anyMatch(listings -> listings.length > 0);
    }

    /** 0 if it has none. */
    public static int levelOf(Merchant merchant) {
        return merchant instanceof Villager villager ? villager.getVillagerData().getLevel() : merchant instanceof Leveled other ? other.traderLevel() : 0;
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
        OwnTraders.all().keySet().stream().sorted().forEach(known::add);
        return known;
    }
}
