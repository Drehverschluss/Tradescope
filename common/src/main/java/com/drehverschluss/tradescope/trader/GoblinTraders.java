package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trader.OriginalOffers.OriginalPool;
import com.drehverschluss.tradescope.trader.TraderFile.Pick;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Goblin Traders keeps its offers in a table of its own, by rarity instead of level. Only by reflection, so it stays optional;
 * if something does not fit, only this part is off. The mixins that go with it are in {@code mixin.compat}.
 */
final class GoblinTraders {
    private static final String ID = "goblintraders", ROOT = "com.mrcrayfish.goblintraders.";
    private static boolean broken;

    private GoblinTraders() {}

    static boolean isGoblin(ResourceLocation trader) {
        return !broken && trader.getNamespace().equals(ID) && Services.PLATFORM.isModLoaded(ID) && BuiltInRegistries.ENTITY_TYPE.containsKey(trader);
    }

    static List<ResourceLocation> types() {
        return BuiltInRegistries.ENTITY_TYPE.keySet().stream().filter(id -> isGoblin(id) && !pools(id).isEmpty()).toList();
    }

    /** By rarity, from "common" to "legendary". */
    static Map<String, OriginalPool> pools(ResourceLocation trader) {
        if (!isGoblin(trader)) return Map.of();
        try {
            Object manager = Class.forName(ROOT + "trades.TradeManager").getMethod("instance").invoke(null);
            Object trades = manager.getClass().getMethod("getTrades", EntityType.class).invoke(manager, BuiltInRegistries.ENTITY_TYPE.get(trader));
            if (trades == null) return Map.of();
            Class<?> goblin = Class.forName(ROOT + "entity.AbstractGoblinEntity");
            Method create = Class.forName(ROOT + "trades.type.BaseTrade").getMethod("createVanillaOffer", goblin, RandomSource.class);
            Map<?, ?> byRarity = (Map<?, ?>) call(trades, "map");
            Map<String, OriginalPool> pools = new LinkedHashMap<>();
            for (Object rarity : Class.forName(ROOT + "trades.TradeRarity").getEnumConstants()) {
                List<?> entries = (List<?>) byRarity.get(rarity);
                if (entries == null || entries.isEmpty()) continue;
                String name = (String) call(rarity, "getKey");
                Object settings = settings(trader, rarity);
                int min = (int) call(settings, "getMinValue"), max = (int) call(settings, "getMaxValue");
                pools.put(name, new OriginalPool(OriginalOffers.named(name, entries, entries, entry -> (merchant, random) -> create(create, entry, merchant, random)),
                    new Pick(Math.min(min, max), Math.max(min, max)), (double) call(settings, "includeChance")));
            }
            return pools;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            broken = true;
            Constants.LOG.warn("This version of Goblin Traders is not known, trader files cannot use its normal offers: {}", e.toString());
            return Map.of();
        }
    }

    private static MerchantOffer create(Method create, Object entry, Merchant merchant, RandomSource random) {
        try {
            return (MerchantOffer) create.invoke(entry, merchant, random);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** How many offers of a rarity a goblin has, from the config of the mod. */
    private static Object settings(ResourceLocation trader, Object rarity) throws ReflectiveOperationException {
        Object entities = Class.forName(ROOT + "Config").getField("ENTITIES").get(null);
        Object goblin = entities.getClass().getField(trader.getPath().startsWith("vein") ? "veinGoblinTrader" : "goblinTrader").get(entities);
        Object trades = goblin.getClass().getField("trades").get(goblin);
        return trades.getClass().getMethod("getSettings", rarity.getClass()).invoke(trades, rarity);
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        Method method = target.getClass().getMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }
}
