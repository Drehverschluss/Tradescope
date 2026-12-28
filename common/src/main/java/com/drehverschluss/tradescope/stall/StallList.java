package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.OwnTrader;
import com.drehverschluss.tradescope.market.Markets;
import com.drehverschluss.tradescope.platform.Services;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Where everybody sells and where villagers stand behind the counter, saved with the world, so stalls in places that are not loaded count as well. Every stall enters itself again and again, and whatever is
 * loaded is looked at before it counts: the list is right again by itself, however a stall came or went.
 */
public final class StallList extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_stalls";
    public static final int MOST_EXTRA = 10_000;
    private final Map<UUID, Set<GlobalPos>> selling = new HashMap<>();
    /** Stalls with a villager, whoever they belong to. */
    private final Set<GlobalPos> staffed = new LinkedHashSet<>();
    /** Those of them where an own trader works, and who it is: nobody else of his kind turns up near one, also while nobody has loaded it. */
    private final Map<GlobalPos, ResourceLocation> own = new HashMap<>();
    /** Stalls somebody may have on top of the permission or the setting, for example as a reward. */
    private final Map<UUID, Integer> extra = new HashMap<>();

    private StallList() {}

    public static StallList of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(StallList::new, StallList::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    private static GlobalPos place(StallEntity stall) {
        return GlobalPos.of(stall.getLevel().dimension(), stall.getBlockPos());
    }

    /** The stall says what it is now. */
    static void note(StallEntity stall) {
        Markets.note(stall);
        if (!(stall.getLevel() instanceof ServerLevel level)) return;
        StallList list = of(level.getServer());
        GlobalPos place = place(stall);
        UUID seller = stall.seller();
        boolean[] news = new boolean[1];
        list.selling.forEach((owner, places) -> { if (!owner.equals(seller)) news[0] |= places.remove(place); });
        if (seller != null) news[0] |= list.selling.computeIfAbsent(seller, id -> new LinkedHashSet<>()).add(place);
        news[0] |= stall.worker() != null ? list.staffed.add(place) : list.staffed.remove(place);
        ResourceLocation kind = stall.look().worker().flatMap(StallWorker.Shown::own).map(OwnTrader.Look::kind).filter(one -> stall.worker() != null).orElse(null);
        news[0] |= kind != null ? !kind.equals(list.own.put(place, kind)) : list.own.remove(place) != null;
        if (news[0]) list.setDirty();
    }

    /** Right now and not with the world: a stall that is written at once has to be in here as well. */
    static void save(MinecraftServer server) {
        of(server).save(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE + ".dat").toFile(), server.registryAccess());
    }

    static void forget(StallEntity stall) {
        Markets.forget(stall);
        if (!(stall.getLevel() instanceof ServerLevel level)) return;
        StallList list = of(level.getServer());
        GlobalPos place = place(stall);
        list.gone(place);
    }

    /** No stall stands there. */
    void gone(GlobalPos place) {
        for (Set<GlobalPos> places : selling.values()) if (places.remove(place)) setDirty();
        if (staffed.remove(place)) setDirty();
        if (own.remove(place) != null) setDirty();
    }

    /** Does one of this kind work near this place? The height does not matter. Whatever is loaded is looked at, everything else counts as it was saved. */
    public boolean isOwnNear(ServerLevel level, BlockPos here, int distance, ResourceLocation kind) {
        if (own.keySet().removeIf(place -> place.dimension().equals(level.dimension()) && level.isLoaded(place.pos()) && !(level.getBlockEntity(place.pos()) instanceof StallEntity stall && stall.worker() != null))) setDirty();
        return own.entrySet().stream().anyMatch(one -> one.getValue().equals(kind) && one.getKey().dimension().equals(level.dimension()) && isNear(one.getKey().pos(), here, distance));
    }

    public static boolean isNear(BlockPos one, BlockPos other, int distance) {
        long x = one.getX() - other.getX(), z = one.getZ() - other.getZ();
        return x * x + z * z < (long) distance * distance;
    }

    /** Every stall with a villager. */
    Set<GlobalPos> staffed(MinecraftServer server) {
        if (staffed.removeIf(place -> {
            ServerLevel level = server.getLevel(place.dimension());
            return level != null && level.isLoaded(place.pos()) && !(level.getBlockEntity(place.pos()) instanceof StallEntity stall && stall.worker() != null);
        })) setDirty();
        return Set.copyOf(staffed);
    }

    /** Every stall somebody sells at. */
    Set<GlobalPos> selling() {
        Set<GlobalPos> all = new LinkedHashSet<>();
        selling.values().forEach(all::addAll);
        return all;
    }

    /** At how many stalls this player sells. */
    public int count(MinecraftServer server, UUID owner) {
        Set<GlobalPos> places = selling.get(owner);
        if (places == null) return 0;
        if (places.removeIf(place -> isGone(server, owner, place))) setDirty();
        return places.size();
    }

    /** Only those this player sells at. */
    public void forEachLoaded(MinecraftServer server, UUID owner, Consumer<StallEntity> what) {
        for (GlobalPos place : Set.copyOf(selling.getOrDefault(owner, Set.of()))) {
            ServerLevel level = server.getLevel(place.dimension());
            if (level != null && level.isLoaded(place.pos()) && level.getBlockEntity(place.pos()) instanceof StallEntity stall) what.accept(stall);
        }
    }

    /** At how many stalls this player can sell, below 0 without a limit. Whoever has more already goes on selling at all of them. */
    public static int most(MinecraftServer server, UUID owner) {
        int most = Services.PLATFORM.mostStalls(server, owner);
        return most < 0 ? -1 : (int) Math.min(Integer.MAX_VALUE, (long) most + of(server).extra(owner));
    }

    public int extra(UUID owner) {
        return extra.getOrDefault(owner, 0);
    }

    public void setExtra(UUID owner, int number) {
        if (number <= 0) extra.remove(owner);
        else extra.put(owner, Math.min(number, MOST_EXTRA));
        setDirty();
    }

    /** Only says yes if it can look there without loading anything. */
    private static boolean isGone(MinecraftServer server, UUID owner, GlobalPos place) {
        ServerLevel level = server.getLevel(place.dimension());
        return level == null || level.isLoaded(place.pos()) && !(level.getBlockEntity(place.pos()) instanceof StallEntity stall && owner.equals(stall.seller()));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag owners = new ListTag();
        selling.forEach((owner, places) -> {
            if (places.isEmpty()) return;
            CompoundTag one = new CompoundTag();
            one.putUUID("owner", owner);
            GlobalPos.CODEC.listOf().encodeStart(NbtOps.INSTANCE, places.stream().toList()).resultOrPartial(Constants.LOG::error).ifPresent(list -> one.put("places", list));
            owners.add(one);
        });
        tag.put("selling", owners);
        GlobalPos.CODEC.listOf().encodeStart(NbtOps.INSTANCE, staffed.stream().toList()).resultOrPartial(Constants.LOG::error).ifPresent(places -> tag.put("staffed", places));
        CompoundTag traders = new CompoundTag();
        own.values().stream().distinct().forEach(kind -> GlobalPos.CODEC.listOf().encodeStart(NbtOps.INSTANCE, own.entrySet().stream().filter(one -> one.getValue().equals(kind)).map(Map.Entry::getKey).toList())
            .resultOrPartial(Constants.LOG::error).ifPresent(places -> traders.put(kind.toString(), places)));
        if (!traders.isEmpty()) tag.put("own_traders", traders);
        ListTag more = new ListTag();
        extra.forEach((owner, number) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("owner", owner);
            one.putInt("extra", number);
            more.add(one);
        });
        tag.put("extra", more);
        return tag;
    }

    private static StallList load(CompoundTag tag, HolderLookup.Provider registries) {
        StallList list = new StallList();
        for (Tag entry : tag.getList("selling", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) entry;
            GlobalPos.CODEC.listOf().parse(NbtOps.INSTANCE, one.get("places")).resultOrPartial(Constants.LOG::error).ifPresent(places -> list.selling.put(one.getUUID("owner"), new LinkedHashSet<>(places)));
        }
        if (tag.contains("staffed")) GlobalPos.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("staffed")).resultOrPartial(Constants.LOG::error).ifPresent(list.staffed::addAll);
        CompoundTag traders = tag.getCompound("own_traders");
        for (String name : traders.getAllKeys()) {
            ResourceLocation kind = ResourceLocation.tryParse(name);
            if (kind != null) GlobalPos.CODEC.listOf().parse(NbtOps.INSTANCE, traders.get(name)).resultOrPartial(Constants.LOG::error).ifPresent(places -> places.forEach(place -> list.own.put(place, kind)));
        }
        for (Tag entry : tag.getList("extra", Tag.TAG_COMPOUND)) list.extra.put(((CompoundTag) entry).getUUID("owner"), ((CompoundTag) entry).getInt("extra"));
        return list;
    }
}
