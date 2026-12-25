package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.VillagerTrades;

/**
 * Villager API draws the offers of its professions (More Villagers) itself, and packs for it can change those of every villager. Without a trader file it goes on doing so, nothing
 * in here is asked then. For start files and the editor its plan is read: only read, and only by reflection. If that fails, there is a warning before somebody saves.
 */
final class VillagerApi {
    private static final String ROOT = "com.frikinjay.villagerapi.";
    private static boolean broken;

    private VillagerApi() {}

    /** @param types villagers that offer it, null for all who are not {@link Level#excluded} */
    record Listing(VillagerTrades.ItemListing listing, int weight, @Nullable Set<ResourceLocation> types) {}

    /** What one pack brings. @param amount how many are drawn, null for everything */
    record Group(List<Listing> listings, @Nullable Integer amount) {}

    /**
     * @param plan     the object this was read from
     * @param normal   two of the offers there are without Villager API belong to it
     * @param excluded types of villagers that only get what is meant for them
     * @param most     more offers than this are left out again
     */
    record Level(Object plan, boolean normal, Set<ResourceLocation> excluded, List<Group> groups, @Nullable Integer most) {}

    private static boolean isThere() {
        return Services.PLATFORM.isModLoaded("villagerapi");
    }

    /** At the start of a world its packs are only read after the trader files. */
    static void prepare(HolderLookup.Provider registries) {
        if (broken || !isThere()) return;
        try {
            Class.forName(ROOT + "villagerpack.VillagerPackTrades").getMethod("ensureBuilt", HolderLookup.Provider.class).invoke(null, registries);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            failed(e);
        }
    }

    /** Null if Villager API has nothing to say about this level. */
    @Nullable
    static Level level(ResourceLocation profession, int level) {
        if (broken || !isThere()) return null;
        try {
            Object plan = Class.forName(ROOT + "villagerpack.VillagerPackTrades").getMethod("getPlan", ResourceLocation.class, int.class).invoke(null, profession, level);
            if (plan == null) return null;
            List<Group> groups = new ArrayList<>();
            for (Object group : (List<?>) get(plan, "groups")) {
                List<Listing> listings = new ArrayList<>();
                for (Object one : (List<?>) get(group, "listings")) listings.add(new Listing((VillagerTrades.ItemListing) get(one, "listing"), Math.max(1, (int) get(one, "weight")), types(get(one, "variants"))));
                groups.add(new Group(listings, (Integer) get(group, "amount")));
            }
            Set<ResourceLocation> excluded = types(get(plan, "excludedVariants"));
            return new Level(plan, (boolean) get(plan, "includeOriginal"), excluded == null ? Set.of() : excluded, groups, (Integer) get(plan, "maxTrades"));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            failed(e);
            return null;
        }
    }

    /** Offers of Villager API stand in the table of the game as well, for mods that show them. */
    static boolean isPublished(VillagerTrades.ItemListing listing) {
        return listing.getClass().getSimpleName().equals("VillagerPackPublishedTrade");
    }

    /** What a file made from the normal offers of this trader would not have, null if nothing is missing. */
    @Nullable
    static Message warning(ResourceLocation trader) {
        if (!isThere()) return null;
        if (Traders.isProfession(trader)) {
            level(trader, 1); // maybe nobody has asked yet
            return broken ? new Message("villager_api_unknown", "This version of Villager API is not known, so what its packs change cannot be read. A file for this trader only has the offers that are shown, and replaces those of the packs.") : null;
        }
        return trader.equals(Traders.WANDERING_TRADER) && hasWanderingTrades()
            ? new Message("villager_api_wandering", "A pack of Villager API changes the offers of this trader. They cannot be read, so they are not shown. A file for this trader replaces them.") : null;
    }

    /** What packs do with the wandering trader is known to Villager API alone, only whether there is something for him can be seen. */
    private static boolean hasWanderingTrades() {
        List<?> packs = List.of();
        try {
            Path game = (Path) Class.forName(ROOT + "platform.CommonPlatformHelper").getMethod("getGameDirectory").invoke(null);
            packs = (List<?>) Class.forName(ROOT + "villagerpack.VillagerPackLoader").getMethod("discoverAll", Path.class).invoke(null, game.resolve("villagerpacks"));
            for (Object pack : packs) {
                Path folder = ((Path) get(pack, "getRootPath")).resolve("villagers/wandering_trader");
                if (!Files.isDirectory(folder)) continue;
                try (Stream<Path> files = Files.walk(folder)) {
                    if (files.anyMatch(file -> file.toString().endsWith(".json"))) return true;
                }
            }
            return false;
        } catch (ReflectiveOperationException | java.io.IOException | RuntimeException | LinkageError e) {
            Constants.LOG.warn("Cannot see whether packs of Villager API change the wandering trader: {}", e.toString());
            return true; // one warning too many does no harm
        } finally {
            for (Object pack : packs) {
                try {
                    ((AutoCloseable) pack).close();
                } catch (Exception e) {
                    Constants.LOG.debug("A pack of Villager API could not be closed", e);
                }
            }
        }
    }

    private static void failed(Throwable e) {
        broken = true;
        Constants.LOG.warn("Cannot read from Villager API what its packs change: {}", e.toString());
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private static Set<ResourceLocation> types(@Nullable Object types) {
        return types == null ? null : Set.copyOf((Set<ResourceLocation>) types);
    }

    private static Object get(Object record, String part) throws ReflectiveOperationException {
        Method method = record.getClass().getMethod(part);
        return method.invoke(record);
    }
}
