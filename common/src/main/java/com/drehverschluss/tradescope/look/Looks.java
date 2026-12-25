package com.drehverschluss.tradescope.look;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.stall.StallData;
import com.google.gson.JsonObject;
import java.io.Reader;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.GsonHelper;

/**
 * All looks for the stalls of players, out of the data packs. The server reads them at its start and after /reload and tells every client, so both sides show the same. In
 * singleplayer both use this one list, it has the same content for them.
 */
public final class Looks {
    private static final FileToIdConverter FILES = FileToIdConverter.json("tradescope/stall_looks");
    private static final Comparator<Look> ORDER = Comparator.comparingInt(Look::order).thenComparing(Look::id);
    /** Without its file, or if that is wrong: everybody always has the market stall. */
    private static final Look MARKET = new Look(StallData.MARKET, Component.translatable("tradescope.look.market"), Component.translatable("tradescope.look.hint.always"), Component.translatable("tradescope.look.hint.always"), 0, false, true);
    /** Never changed, only replaced: threads that build chunks read it. */
    private static volatile Map<ResourceLocation, Look> looks = Map.of(StallData.MARKET, MARKET);
    /** Server only. */
    private static volatile Map<ResourceLocation, Unlock> unlocks = Map.of(StallData.MARKET, Unlock.ALWAYS);
    /** Server only: a mod they need is missing. Nobody can do anything with them until it is back. */
    private static volatile Set<ResourceLocation> withoutMod = Set.of();
    /** Server only: the part of a stall that moves when something is sold there. */
    private static volatile Map<ResourceLocation, String> sales = Map.of();
    /** Counts how often the server has read the files, so stalls know when to look again. */
    private static volatile int version = 1;

    private Looks() {}

    /** Null if there is no file for it. */
    @Nullable
    public static Look get(ResourceLocation look) {
        return looks.get(look);
    }

    /** Can stalls show it right now? */
    public static boolean isThere(ResourceLocation id) {
        Look look = looks.get(id);
        return look != null && look.there();
    }

    /** Those that are there, in their order. */
    public static List<Look> all() {
        return looks.values().stream().filter(Look::there).sorted(ORDER).toList();
    }

    static List<Look> known() {
        return looks.values().stream().sorted(ORDER).toList();
    }

    /** Server only: those an operator can hear of. */
    static List<Look> listed() {
        return known().stream().filter(look -> !missesMod(look.id())).toList();
    }

    static boolean missesMod(ResourceLocation look) {
        return withoutMod.contains(look);
    }

    public static int version() {
        return version;
    }

    /** Server only. */
    @Nullable
    static Unlock unlock(ResourceLocation look) {
        return unlocks.get(look);
    }

    /** Server only: the part that moves with every trade, null if there is none. */
    @Nullable
    public static String sale(ResourceLocation look) {
        return sales.get(look);
    }

    /** Client only: what the server has. */
    public static void receive(List<Look> known) {
        Map<ResourceLocation, Look> next = new HashMap<>();
        for (Look look : known) next.put(look.id(), look);
        next.putIfAbsent(StallData.MARKET, MARKET);
        looks = Map.copyOf(next);
    }

    /** Server only. Whatever is wrong with a file: this look is missing, the log says why, and stalls that have it look like market stalls until it is back. */
    public static void apply(MinecraftServer server) {
        Map<ResourceLocation, Look> next = new HashMap<>(Map.of(StallData.MARKET, MARKET));
        Map<ResourceLocation, Unlock> ways = new HashMap<>(Map.of(StallData.MARKET, Unlock.ALWAYS));
        Set<ResourceLocation> missing = new HashSet<>();
        Map<ResourceLocation, String> parts = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> found : FILES.listMatchingResources(server.getResourceManager()).entrySet()) {
            ResourceLocation id = FILES.fileToId(found.getKey());
            try (Reader reader = found.getValue().openAsReader()) {
                JsonObject json = GsonHelper.parse(reader);
                LookFile file = LookFile.read(id, json, advancement -> LookFile.title(server, advancement), (namespace, hidden) -> LookFile.every(server, namespace, hidden));
                if (id.equals(StallData.MARKET) && (!file.look().there() || !file.unlock().ways().contains(Unlock.Way.ALWAYS))) {
                    Constants.LOG.warn("The look {} is what every stall starts with, it cannot be turned off or locked", id);
                    continue;
                }
                next.put(id, file.look());
                ways.put(id, file.unlock());
                if (file.missesMod()) missing.add(id);
                if (file.sale() != null) parts.put(id, file.sale());
            } catch (Exception e) { // a word is enough for a mistake in the file, the rest is for something nobody has thought of
                Constants.LOG.error("The look {} from {} is left out: {}", id, found.getValue().sourcePackId(), e.getMessage() == null ? e.toString() : e.getMessage());
            }
        }
        looks = Map.copyOf(next);
        unlocks = Map.copyOf(ways);
        withoutMod = Set.copyOf(missing);
        sales = Map.copyOf(parts);
        version++;
    }
}
