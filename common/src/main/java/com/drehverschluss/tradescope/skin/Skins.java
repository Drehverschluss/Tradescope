package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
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
import net.minecraft.stats.Stat;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;

/**
 * All skins for the stalls of players, out of the data packs. The server reads them at its start and after /reload and tells every client, so both sides show the same. In
 * singleplayer both use this one list, it has the same content for them.
 */
public final class Skins {
    private static final FileToIdConverter FILES = FileToIdConverter.json("tradescope/stall_skins");
    /** What the folder was called while Tradescope was not released yet. Nothing is read from there. */
    public static final FileToIdConverter OLD_FILES = FileToIdConverter.json("tradescope/stall_looks");
    private static final Comparator<Skin> ORDER = Comparator.comparingInt(Skin::order).thenComparing(Skin::id);
    /** Without its file, or if that is wrong: everybody always has the market stall. */
    private static final Skin MARKET = new Skin(StallData.MARKET, Component.translatable("tradescope.skin.market"), Component.translatable("tradescope.skin.hint.always"), Component.translatable("tradescope.skin.hint.always"), 0, false, true);
    /** Never changed, only replaced: threads that build chunks read it. */
    private static volatile Map<ResourceLocation, Skin> skins = Map.of(StallData.MARKET, MARKET);
    /** Server only. */
    private static volatile Map<ResourceLocation, Unlock> unlocks = Map.of(StallData.MARKET, Unlock.ALWAYS);
    /** Server only: a mod they need is missing. Nobody can do anything with them until it is back. */
    private static volatile Set<ResourceLocation> withoutMod = Set.of();
    /** Server only: the part of a stall that moves when something is sold there. */
    private static volatile Map<ResourceLocation, String> sales = Map.of();
    /** Server only: what the server config has turned off, as it was when the files were read. Null before that. */
    @Nullable
    private static volatile List<String> disabled;
    /** Server only: goals some skin needs right now. */
    private static volatile boolean counts;
    /** Counts how often the server has read the files, so stalls know when to look again. */
    private static volatile int version = 1;

    private Skins() {}

    /** Null if there is no file for it. */
    @Nullable
    public static Skin get(ResourceLocation skin) {
        return skins.get(skin);
    }

    /** Can stalls show it right now? */
    public static boolean isThere(ResourceLocation id) {
        Skin skin = skins.get(id);
        return skin != null && skin.there();
    }

    /** Those that are there, in their order. */
    public static List<Skin> all() {
        return skins.values().stream().filter(Skin::there).sorted(ORDER).toList();
    }

    static List<Skin> known() {
        return skins.values().stream().sorted(ORDER).toList();
    }

    /** Server only: those an operator can hear of. */
    static List<Skin> listed() {
        return known().stream().filter(skin -> !missesMod(skin.id())).toList();
    }

    static boolean missesMod(ResourceLocation skin) {
        return withoutMod.contains(skin);
    }

    /** Server only: by the name in a command or a setting. "end" is enough for one of Tradescope. Null if there is none. */
    @Nullable
    static Skin find(ResourceLocation name) {
        Skin skin = skins.get(name);
        return skin == null && name.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? skins.get(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, name.getPath())) : skin;
    }

    /** Server only: does any skin depend on the statistics of the game? */
    static boolean count() {
        return counts;
    }

    /** Server only: at the end of every tick. Whoever saves the config sees it at once. */
    public static void tick(MinecraftServer server) {
        if (disabled == null || disabled.equals(Services.CONFIG.disabledSkins())) return;
        apply(server);
        SkinUnlocks.applied(server);
    }

    public static void stopped() {
        disabled = null;
        Helpers.watch(Set.of());
    }

    public static int version() {
        return version;
    }

    /** Server only. */
    @Nullable
    static Unlock unlock(ResourceLocation skin) {
        return unlocks.get(skin);
    }

    /** Server only: the part that moves with every trade, null if there is none. */
    @Nullable
    public static String sale(ResourceLocation skin) {
        return sales.get(skin);
    }

    /** Client only: what the server has. */
    public static void receive(List<Skin> known) {
        Map<ResourceLocation, Skin> next = new HashMap<>();
        for (Skin skin : known) next.put(skin.id(), skin);
        next.putIfAbsent(StallData.MARKET, MARKET);
        skins = Map.copyOf(next);
    }

    /** Server only. Whatever is wrong with a file: this skin is missing, the log says why, and stalls that have it look like market stalls until it is back. */
    public static void apply(MinecraftServer server) {
        Map<ResourceLocation, Skin> next = new HashMap<>(Map.of(StallData.MARKET, MARKET));
        Map<ResourceLocation, Unlock> ways = new HashMap<>(Map.of(StallData.MARKET, Unlock.ALWAYS));
        Set<ResourceLocation> missing = new HashSet<>();
        Map<ResourceLocation, String> parts = new HashMap<>();
        Map<ResourceLocation, Unlock> rules = SkinRules.all();
        List<String> off = List.copyOf(Services.CONFIG.disabledSkins());
        if (!OLD_FILES.listMatchingResources(server.getResourceManager()).isEmpty()) Constants.LOG.warn("There are files in data/.../tradescope/stall_looks. This folder is called stall_skins now, nothing is read from the old one");
        for (Map.Entry<ResourceLocation, Resource> found : FILES.listMatchingResources(server.getResourceManager()).entrySet()) {
            ResourceLocation id = FILES.fileToId(found.getKey());
            try (Reader reader = found.getValue().openAsReader()) {
                JsonObject json = GsonHelper.parse(reader);
                SkinFile file = SkinFile.read(id, json, id.equals(StallData.MARKET) ? null : rules.get(id), advancement -> SkinFile.title(server, advancement), (namespace, hidden) -> SkinFile.every(server, namespace, hidden));
                if (id.equals(StallData.MARKET) && (!file.skin().there() || !file.unlock().ways().contains(Unlock.Way.ALWAYS))) {
                    Constants.LOG.warn("The skin {} is what every stall starts with, it cannot be turned off or locked", id);
                    continue;
                }
                next.put(id, file.skin());
                ways.put(id, file.unlock());
                if (file.missesMod()) missing.add(id);
                if (file.sale() != null) parts.put(id, file.sale());
            } catch (Exception e) { // a word is enough for a mistake in the file, the rest is for something nobody has thought of
                Constants.LOG.error("The skin {} from {} is left out: {}", id, found.getValue().sourcePackId(), e.getMessage() == null ? e.toString() : e.getMessage());
            }
        }
        for (ResourceLocation rule : rules.keySet()) if (!next.containsKey(rule) || rule.equals(StallData.MARKET)) Constants.LOG.warn("skins.json: {}", next.containsKey(rule) ? "everybody always has the market stall" : "there is no skin " + rule);
        turnOff(off, next);
        skins = Map.copyOf(next);
        unlocks = Map.copyOf(ways);
        withoutMod = Set.copyOf(missing);
        sales = Map.copyOf(parts);
        disabled = off;
        Set<EntityType<?>> watched = new HashSet<>();
        boolean any = false;
        for (Map.Entry<ResourceLocation, Unlock> one : ways.entrySet()) if (next.get(one.getKey()).there()) for (Goal.Group group : one.getValue().counted()) for (Goal goal : group.goals()) {
            any = true;
            if (goal.kind().equals(Goal.KILLED)) for (Stat<?> stat : goal.stats()) if (stat.getValue() instanceof EntityType<?> type) watched.add(type);
        }
        counts = any;
        Helpers.watch(watched);
        version++;
    }

    /** Like "enabled": false in its file: whoever has unlocked it keeps that, and stalls with it get it back. */
    private static void turnOff(List<String> names, Map<ResourceLocation, Skin> all) {
        for (String name : names) {
            ResourceLocation id = ResourceLocation.tryParse(name);
            if (id != null && !all.containsKey(id) && id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) id = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, id.getPath());
            Skin skin = id == null ? null : all.get(id);
            if (skin == null) Constants.LOG.warn("disabledSkins: there is no skin \"{}\"", name);
            else if (skin.id().equals(StallData.MARKET)) Constants.LOG.warn("disabledSkins: the market stall is what every stall starts with, it stays");
            else all.put(id, new Skin(skin.id(), skin.name(), skin.hint(), skin.done(), skin.order(), skin.hidden(), false));
        }
    }
}
