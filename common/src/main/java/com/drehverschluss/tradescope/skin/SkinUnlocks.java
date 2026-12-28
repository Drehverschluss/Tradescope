package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.Unlock.Way;
import com.drehverschluss.tradescope.network.stall.SkinList;
import com.drehverschluss.tradescope.network.stall.SkinProgress;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Which skins every player has, saved with the world, so it works for somebody who is offline too. What somebody has got stays, also if the file says something else later or
 * the skin is missing for a while. Every way goes through {@link #unlock}, and only {@link #lock} takes one away.
 */
public final class SkinUnlocks extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_looks";
    /** Players whose advancements have changed during this tick, and those who have to hear about their skins. */
    private static final int EVERY = 60;
    private static final Set<UUID> CHANGED = new HashSet<>(), NEWS = new HashSet<>();

    /** @param open false: taken away by an operator. An advancement does not bring it back then. @param told the player has read about it, that happens only once */
    private record Entry(Way way, boolean open, boolean told) {}

    private final Map<UUID, Map<ResourceLocation, Entry>> players = new HashMap<>();
    /** How often somebody has only helped to defeat a creature, by its kind. The statistics of the game do not know that. */
    private final Map<UUID, Map<ResourceLocation, Integer>> helped = new HashMap<>();

    private SkinUnlocks() {}

    private static SkinUnlocks of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(SkinUnlocks::new, SkinUnlocks::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    private static boolean isForEverybody(ResourceLocation skin) {
        Unlock unlock = Skins.unlock(skin);
        return unlock != null && unlock.ways().contains(Way.ALWAYS);
    }

    // ---------------------------------------------------------------- who has what

    public static boolean has(MinecraftServer server, UUID player, ResourceLocation skin) {
        if (isForEverybody(skin)) return true;
        Entry entry = of(server).players.getOrDefault(player, Map.of()).get(skin);
        return entry != null && entry.open;
    }

    /** How this player got it, null for a skin everybody has or this player has not. */
    @javax.annotation.Nullable
    public static Way way(MinecraftServer server, UUID player, ResourceLocation skin) {
        Entry entry = of(server).players.getOrDefault(player, Map.of()).get(skin);
        return entry != null && entry.open && !isForEverybody(skin) ? entry.way : null;
    }

    /** The one place where somebody gets a skin, by whatever way. The player may be offline. False if nothing has changed. */
    public static boolean unlock(MinecraftServer server, UUID player, ResourceLocation skin, Way way) {
        if (isForEverybody(skin)) return false;
        SkinUnlocks all = of(server);
        Entry entry = all.players.getOrDefault(player, Map.of()).get(skin);
        if (entry != null && (entry.open || way.isEarned())) return false;
        all.players.computeIfAbsent(player, id -> new HashMap<>()).put(skin, new Entry(way, true, entry != null && entry.told));
        all.setDirty();
        NEWS.add(player);
        return true;
    }

    /** Only operators. The stalls of this player show the market stall again. */
    public static boolean lock(MinecraftServer server, UUID player, ResourceLocation skin) {
        SkinUnlocks all = of(server);
        Map<ResourceLocation, Entry> own = all.players.getOrDefault(player, Map.of());
        if (isForEverybody(skin) || !own.containsKey(skin) || !own.get(skin).open) return false;
        own.put(skin, new Entry(Way.COMMAND, false, own.get(skin).told));
        all.setDirty();
        NEWS.add(player);
        StallList.of(server).forEachLoaded(server, player, stall -> stall.checkSkin());
        return true;
    }

    // ---------------------------------------------------------------- creatures several players have defeated

    static void help(ServerPlayer player, EntityType<?> type, int times) {
        SkinUnlocks all = of(player.server);
        all.helped.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).merge(BuiltInRegistries.ENTITY_TYPE.getKey(type), times, (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
        all.setDirty();
        changed(player);
    }

    static long helped(ServerPlayer player, List<Stat<?>> killed) {
        Map<ResourceLocation, Integer> own = of(player.server).helped.get(player.getUUID());
        if (own == null) return 0;
        long sum = 0;
        for (Stat<?> stat : killed) if (stat.getValue() instanceof EntityType<?> type) sum += own.getOrDefault(BuiltInRegistries.ENTITY_TYPE.getKey(type), 0);
        return sum;
    }

    // ---------------------------------------------------------------- what players have done

    /** Something it takes for a skin may be done. That can happen in the middle of anything, so it is only noted here. */
    static void changed(ServerPlayer player) {
        CHANGED.add(player.getUUID());
    }

    /** One has made progress. That can happen in the middle of anything, so it is only noted here. */
    public static void advancementChanged(ServerPlayer player) {
        if (!Services.PLATFORM.isMachine(player)) CHANGED.add(player.getUUID());
    }

    private static void check(ServerPlayer player) {
        Map<ResourceLocation, Entry> own = of(player.server).players.getOrDefault(player.getUUID(), Map.of());
        for (Skin skin : Skins.all()) {
            if (own.containsKey(skin.id())) continue; // has it already, or an operator has taken it away
            Unlock unlock = Skins.unlock(skin.id());
            if (unlock == null) continue;
            if (unlock.needs().stream().anyMatch(need -> need.isMet(id -> isDone(player, id)))) unlock(player.server, player.getUUID(), skin.id(), Way.ADVANCEMENT);
            else if (unlock.counted().stream().anyMatch(group -> group.isMet(player))) unlock(player.server, player.getUUID(), skin.id(), Way.STATISTIC);
        }
    }

    private static boolean isDone(ServerPlayer player, ResourceLocation id) {
        AdvancementHolder advancement = player.server.getAdvancements().get(id);
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    /** Whoever has old advancements reads one line about everything at once. */
    public static void joined(ServerPlayer player) {
        if (Services.PLATFORM.isMachine(player)) return;
        check(player);
        NEWS.remove(player.getUUID());
        send(player);
        tell(player);
    }

    /** After the files were read: conditions may be others now, and every client needs the new list. */
    public static void applied(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) joined(player);
    }

    /** At the end of every tick. */
    public static void tick(MinecraftServer server) {
        Helpers.tick(server);
        // The game says nothing when a statistic changes, and some do in every tick
        if (Skins.count()) for (ServerPlayer player : server.getPlayerList().getPlayers()) if ((server.getTickCount() + player.getId()) % EVERY == 0 && !Services.PLATFORM.isMachine(player)) CHANGED.add(player.getUUID());
        if (!CHANGED.isEmpty()) {
            for (UUID id : CHANGED) if (server.getPlayerList().getPlayer(id) instanceof ServerPlayer player) check(player);
            CHANGED.clear();
        }
        if (NEWS.isEmpty()) return;
        for (UUID id : List.copyOf(NEWS)) if (server.getPlayerList().getPlayer(id) instanceof ServerPlayer player) {
            send(player);
            tell(player);
        }
        NEWS.clear(); // whoever is offline reads it when joining
    }

    public static void clear() {
        CHANGED.clear();
        NEWS.clear();
        Helpers.clear();
    }

    private static void send(ServerPlayer player) {
        Set<ResourceLocation> open = Skins.known().stream().map(Skin::id).filter(skin -> has(player.server, player.getUUID(), skin)).collect(Collectors.toSet());
        Services.NETWORK.sendToPlayer(player, new SkinList(Skins.known(), open));
    }

    /** Whoever opens the window of the own stall sees how much is still missing. Counted only then: everywhere else it is enough to know that something is. */
    public static void showProgress(ServerPlayer player) {
        List<SkinProgress.One> all = new ArrayList<>();
        for (Skin skin : Skins.all()) {
            Unlock unlock = Skins.unlock(skin.id());
            if (unlock == null || has(player.server, player.getUUID(), skin.id())) continue;
            Goal.Progress best = null;
            for (Unlock.Need need : unlock.needs()) {
                if (need.any() || need.advancements().size() < 2) continue;
                Goal.Progress one = new Goal.Progress(need.advancements().stream().filter(id -> isDone(player, id)).count(), need.advancements().size(), Amount.NUMBER);
                if (best == null || Goal.Progress.ORDER.compare(one, best) > 0) best = one;
            }
            for (Goal.Group group : unlock.counted()) {
                if (group.goals().stream().allMatch(goal -> goal.stats().isEmpty())) continue; // its mod is missing
                Goal.Progress one = group.progress(player);
                if (one.all() > 1 && (best == null || Goal.Progress.ORDER.compare(one, best) > 0)) best = one;
            }
            if (best != null) all.add(new SkinProgress.One(skin.id(), best.text()));
        }
        Services.NETWORK.sendToPlayer(player, new SkinProgress(all));
    }

    /** One line in the chat, never above the hotbar. */
    private static void tell(ServerPlayer player) {
        SkinUnlocks all = of(player.server);
        Map<ResourceLocation, Entry> own = all.players.get(player.getUUID());
        if (own == null) return;
        List<Component> names = new ArrayList<>();
        for (Skin skin : Skins.all()) {
            Entry entry = own.get(skin.id());
            if (entry == null || !entry.open || entry.told || isForEverybody(skin.id())) continue;
            own.put(skin.id(), new Entry(entry.way, true, true));
            all.setDirty();
            names.add(skin.name().copy().withStyle(ChatFormatting.WHITE));
        }
        if (names.isEmpty() || !Services.CONFIG.tellsAboutSkins()) return;
        player.sendSystemMessage(Component.translatable(names.size() == 1 ? "tradescope.skin.new" : "tradescope.skin.new.many", ComponentUtils.formatList(names, Component.literal(", "), name -> name)).withStyle(ChatFormatting.GREEN));
    }

    // ---------------------------------------------------------------- saving

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        players.forEach((player, skins) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("player", player);
            ListTag own = new ListTag();
            skins.forEach((skin, entry) -> {
                CompoundTag saved = new CompoundTag();
                saved.putString("look", skin.toString());
                saved.putString("way", entry.way.key());
                saved.putBoolean("open", entry.open);
                saved.putBoolean("told", entry.told);
                own.add(saved);
            });
            one.put("looks", own);
            list.add(one);
        });
        tag.put("players", list);
        CompoundTag helpers = new CompoundTag();
        helped.forEach((player, own) -> {
            CompoundTag one = new CompoundTag();
            own.forEach((type, times) -> one.putInt(type.toString(), times));
            helpers.put(player.toString(), one);
        });
        tag.put("helped", helpers);
        return tag;
    }

    private static SkinUnlocks load(CompoundTag tag, HolderLookup.Provider registries) {
        SkinUnlocks all = new SkinUnlocks();
        for (Tag player : tag.getList("players", Tag.TAG_COMPOUND)) {
            Map<ResourceLocation, Entry> own = new HashMap<>();
            for (Tag saved : ((CompoundTag) player).getList("looks", Tag.TAG_COMPOUND)) {
                CompoundTag one = (CompoundTag) saved;
                ResourceLocation skin = ResourceLocation.tryParse(one.getString("look"));
                Way way = Way.COMMAND;
                for (Way known : Way.values()) if (known.key().equals(one.getString("way"))) way = known;
                if (skin != null) own.put(skin, new Entry(way, one.getBoolean("open"), one.getBoolean("told")));
            }
            all.players.put(((CompoundTag) player).getUUID("player"), own);
        }
        CompoundTag helpers = tag.getCompound("helped");
        for (String player : helpers.getAllKeys()) {
            Map<ResourceLocation, Integer> own = new HashMap<>();
            CompoundTag saved = helpers.getCompound(player);
            for (String type : saved.getAllKeys()) if (ResourceLocation.tryParse(type) instanceof ResourceLocation id) own.put(id, saved.getInt(type));
            all.helped.put(UUID.fromString(player), own);
        }
        return all;
    }
}
