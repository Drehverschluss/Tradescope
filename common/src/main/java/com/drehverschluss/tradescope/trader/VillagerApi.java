package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trader.TraderFile.Pick;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.VillagerTrades;

/**
 * Villager API draws the offers of its professions (More Villagers) itself. Only read, and only by reflection: how many offers a
 * level gets. If that fails, the number of the game is used.
 */
final class VillagerApi {
    private static boolean broken;

    private VillagerApi() {}

    /**
     * Empty if Villager API has nothing to say about this level.
     *
     * @param listings all entries of the level, those of Villager API are in there as well
     */
    static Optional<Pick> pick(ResourceLocation profession, int level, VillagerTrades.ItemListing[] listings) {
        if (broken || !Services.PLATFORM.isModLoaded("villagerapi")) return Optional.empty();
        try {
            Object plan = Class.forName("com.frikinjay.villagerapi.villagerpack.VillagerPackTrades").getMethod("getPlan", ResourceLocation.class, int.class).invoke(null, profession, level);
            if (plan == null) return Optional.empty();
            long others = Stream.of(listings).filter(listing -> !listing.getClass().getSimpleName().equals("VillagerPackPublishedTrade")).count();
            int count = (boolean) get(plan, "includeOriginal") ? (int) Math.min(2, others) : 0;
            for (Object group : (List<?>) get(plan, "groups")) {
                int size = ((List<?>) get(group, "listings")).size();
                Object amount = get(group, "amount");
                count += amount == null ? size : Math.min(size, (int) amount);
            }
            Object most = get(plan, "maxTrades");
            if (most != null) count = Math.min(count, (int) most);
            return Optional.of(new Pick(count, count));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            broken = true;
            Constants.LOG.warn("Cannot read from Villager API how many offers a level has, using 2: {}", e.toString());
            return Optional.empty();
        }
    }

    private static Object get(Object record, String part) throws ReflectiveOperationException {
        Method method = record.getClass().getMethod(part);
        return method.invoke(record);
    }
}
