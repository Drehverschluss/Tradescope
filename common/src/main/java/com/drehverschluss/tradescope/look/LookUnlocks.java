package com.drehverschluss.tradescope.look;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.look.Unlock.Way;
import com.drehverschluss.tradescope.network.stall.LookList;
import com.drehverschluss.tradescope.network.stall.LookProgress;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Which looks every player has, saved with the world, so it works for somebody who is offline too. What somebody has got stays, also if the file says something else later or
 * the look is missing for a while. Every way goes through {@link #unlock}, and only {@link #lock} takes one away.
 */
public final class LookUnlocks extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_looks";
    /** Players whose advancements have changed during this tick, and those who have to hear about their looks. */
    private static final Set<UUID> CHANGED = new HashSet<>(), NEWS = new HashSet<>();

    /** @param open false: taken away by an operator. An advancement does not bring it back then. @param told the player has read about it, that happens only once */
    private record Entry(Way way, boolean open, boolean told) {}

    private final Map<UUID, Map<ResourceLocation, Entry>> players = new HashMap<>();

    private LookUnlocks() {}

    private static LookUnlocks of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(LookUnlocks::new, LookUnlocks::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    private static boolean isForEverybody(ResourceLocation look) {
        Unlock unlock = Looks.unlock(look);
        return unlock != null && unlock.ways().contains(Way.ALWAYS);
    }

    // ---------------------------------------------------------------- who has what

    public static boolean has(MinecraftServer server, UUID player, ResourceLocation look) {
        if (isForEverybody(look)) return true;
        Entry entry = of(server).players.getOrDefault(player, Map.of()).get(look);
        return entry != null && entry.open;
    }

    /** How this player got it, null for a look everybody has or this player has not. */
    @javax.annotation.Nullable
    public static Way way(MinecraftServer server, UUID player, ResourceLocation look) {
        Entry entry = of(server).players.getOrDefault(player, Map.of()).get(look);
        return entry != null && entry.open && !isForEverybody(look) ? entry.way : null;
    }

    /** The one place where somebody gets a look, by whatever way. The player may be offline. False if nothing has changed. */
    public static boolean unlock(MinecraftServer server, UUID player, ResourceLocation look, Way way) {
        if (isForEverybody(look)) return false;
        LookUnlocks all = of(server);
        Entry entry = all.players.getOrDefault(player, Map.of()).get(look);
        if (entry != null && (entry.open || way == Way.ADVANCEMENT)) return false;
        all.players.computeIfAbsent(player, id -> new HashMap<>()).put(look, new Entry(way, true, entry != null && entry.told));
        all.setDirty();
        NEWS.add(player);
        return true;
    }

    /** Only operators. The stalls of this player show the market stall again. */
    public static boolean lock(MinecraftServer server, UUID player, ResourceLocation look) {
        LookUnlocks all = of(server);
        Map<ResourceLocation, Entry> own = all.players.getOrDefault(player, Map.of());
        if (isForEverybody(look) || !own.containsKey(look) || !own.get(look).open) return false;
        own.put(look, new Entry(Way.COMMAND, false, own.get(look).told));
        all.setDirty();
        NEWS.add(player);
        StallList.of(server).forEachLoaded(server, player, stall -> stall.checkLook());
        return true;
    }

    // ---------------------------------------------------------------- advancements

    /** One has made progress. That can happen in the middle of anything, so it is only noted here. */
    public static void advancementChanged(ServerPlayer player) {
        if (!Services.PLATFORM.isMachine(player)) CHANGED.add(player.getUUID());
    }

    private static void check(ServerPlayer player) {
        Map<ResourceLocation, Entry> own = of(player.server).players.getOrDefault(player.getUUID(), Map.of());
        for (Look look : Looks.all()) {
            if (own.containsKey(look.id())) continue; // has it already, or an operator has taken it away
            Unlock unlock = Looks.unlock(look.id());
            if (unlock != null && unlock.needs().stream().anyMatch(need -> need.isMet(id -> isDone(player, id)))) unlock(player.server, player.getUUID(), look.id(), Way.ADVANCEMENT);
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
    }

    private static void send(ServerPlayer player) {
        Set<ResourceLocation> open = Looks.known().stream().map(Look::id).filter(look -> has(player.server, player.getUUID(), look)).collect(Collectors.toSet());
        Services.NETWORK.sendToPlayer(player, new LookList(Looks.known(), open));
    }

    /** Whoever opens the window of the own stall sees how much is still missing. Counted only then: everywhere else it is enough to know that something is. */
    public static void showProgress(ServerPlayer player) {
        List<LookProgress.One> all = new ArrayList<>();
        for (Look look : Looks.all()) {
            Unlock unlock = Looks.unlock(look.id());
            if (unlock == null || has(player.server, player.getUUID(), look.id())) continue;
            LookProgress.One best = null;
            for (Unlock.Need need : unlock.needs()) {
                if (need.any() || need.advancements().size() < 2) continue;
                LookProgress.One one = new LookProgress.One(look.id(), (int) need.advancements().stream().filter(id -> isDone(player, id)).count(), need.advancements().size());
                if (best == null || (long) one.done() * best.all() > (long) best.done() * one.all()) best = one;
            }
            if (best != null) all.add(best);
        }
        Services.NETWORK.sendToPlayer(player, new LookProgress(all));
    }

    /** One line in the chat, never above the hotbar. */
    private static void tell(ServerPlayer player) {
        LookUnlocks all = of(player.server);
        Map<ResourceLocation, Entry> own = all.players.get(player.getUUID());
        if (own == null) return;
        List<Component> names = new ArrayList<>();
        for (Look look : Looks.all()) {
            Entry entry = own.get(look.id());
            if (entry == null || !entry.open || entry.told || isForEverybody(look.id())) continue;
            own.put(look.id(), new Entry(entry.way, true, true));
            all.setDirty();
            names.add(look.name().copy().withStyle(ChatFormatting.WHITE));
        }
        if (names.isEmpty() || !Services.CONFIG.tellsAboutLooks()) return;
        player.sendSystemMessage(Component.translatable(names.size() == 1 ? "tradescope.look.new" : "tradescope.look.new.many", ComponentUtils.formatList(names, Component.literal(", "), name -> name)).withStyle(ChatFormatting.GREEN));
    }

    // ---------------------------------------------------------------- saving

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        players.forEach((player, looks) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("player", player);
            ListTag own = new ListTag();
            looks.forEach((look, entry) -> {
                CompoundTag saved = new CompoundTag();
                saved.putString("look", look.toString());
                saved.putString("way", entry.way.key());
                saved.putBoolean("open", entry.open);
                saved.putBoolean("told", entry.told);
                own.add(saved);
            });
            one.put("looks", own);
            list.add(one);
        });
        tag.put("players", list);
        return tag;
    }

    private static LookUnlocks load(CompoundTag tag, HolderLookup.Provider registries) {
        LookUnlocks all = new LookUnlocks();
        for (Tag player : tag.getList("players", Tag.TAG_COMPOUND)) {
            Map<ResourceLocation, Entry> own = new HashMap<>();
            for (Tag saved : ((CompoundTag) player).getList("looks", Tag.TAG_COMPOUND)) {
                CompoundTag one = (CompoundTag) saved;
                ResourceLocation look = ResourceLocation.tryParse(one.getString("look"));
                Way way = Way.COMMAND;
                for (Way known : Way.values()) if (known.key().equals(one.getString("way"))) way = known;
                if (look != null) own.put(look, new Entry(way, one.getBoolean("open"), one.getBoolean("told")));
            }
            all.players.put(((CompoundTag) player).getUUID("player"), own);
        }
        return all;
    }
}
