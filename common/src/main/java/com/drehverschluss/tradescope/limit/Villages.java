package com.drehverschluss.tradescope.limit;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.limit.Settled.Home;
import com.drehverschluss.tradescope.platform.Services;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * All villages somebody has traded in. They need no bell and no structure, so they also work for trading posts of players and villagers in blocks of other mods.
 * Only with limits, without them nobody asks. Server thread only.
 */
public final class Villages extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_villages";

    private final Map<Integer, Village> all = new LinkedHashMap<>();
    private int last;

    private Villages() {}

    public static Villages of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Villages::new, Villages::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    public Collection<Village> all() {
        return Collections.unmodifiableCollection(all.values());
    }

    @Nullable
    public Village get(int id) {
        return all.get(id);
    }

    /** The one a place belongs to, null if there is none. */
    @Nullable
    public Village at(ServerLevel level, BlockPos pos) {
        int radius = Services.CONFIG.villageRadius();
        return all.values().stream().filter(village -> village.covers(level, pos, radius)).min(Comparator.comparingDouble((Village village) -> village.distance(pos)).thenComparingInt(Village::id)).orElse(null);
    }

    private Village found(ServerLevel level, BlockPos pos) {
        Village village = new Village(++last, level.dimension(), pos.immutable(), TradeDay.of(level.getServer()).number());
        all.put(village.id(), village);
        setDirty();
        return village;
    }

    /**
     * The village a villager counts for, 0 if there is none yet. It remembers it from its first trade on. Whoever carries it away takes its village along until the next day.
     *
     * @param trading somebody trades with it right now, otherwise somebody only looks and nothing new is written down
     */
    public static int of(Villager villager, boolean trading) {
        if (!(villager.level() instanceof ServerLevel level)) return 0;
        Villages villages = of(level.getServer());
        Settled settled = (Settled) villager;
        Home home = settled.tradescope$home();
        BlockPos pos = villager.blockPosition();
        int today = TradeDay.of(level.getServer()).number();
        Village village = home == null ? null : villages.get(home.village());
        if (village != null && (isToday(home.day(), today) || village.covers(level, pos, Services.CONFIG.villageRadius()))) {
            if (!isToday(home.day(), today)) settled.tradescope$home(new Home(village.id(), today));
            return village.id();
        }
        Village here = villages.at(level, pos);
        if (here == null && trading) here = villages.found(level, pos);
        if (home != null || trading) settled.tradescope$home(here == null ? null : new Home(here.id(), today));
        return here == null ? 0 : here.id();
    }

    /** After a crash one of two files can be a day ahead of the other. */
    public static boolean isToday(int day, int today) {
        return day == today || day == today + 1;
    }

    /** Every tick for every villager: right after the day has changed it is written down where it is now. */
    public static void look(Villager villager) {
        Home home = ((Settled) villager).tradescope$home();
        int today = TradeDay.current();
        if (home != null && today > 0 && !isToday(home.day(), today)) of(villager, false);
    }

    /** A villager has become a zombie or is healed. */
    public static void converted(Entity from, Entity to) {
        Home home = from instanceof Settled one ? one.tradescope$home() : Home.load(Services.PLATFORM.persistentData(from));
        if (home == null) return;
        if (to instanceof Settled one) one.tradescope$home(home);
        else Home.save(home, Services.PLATFORM.persistentData(to));
    }

    // ---------------------------------------------------------------- saving

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Village village : all.values()) {
            CompoundTag one = new CompoundTag();
            one.putInt("id", village.id());
            one.putString("dimension", village.dimension().location().toString());
            one.put("middle", NbtUtils.writeBlockPos(village.middle()));
            one.putInt("since", village.since());
            list.add(one);
        }
        tag.put("villages", list);
        tag.putInt("last", last);
        return tag;
    }

    private static Villages load(CompoundTag tag, HolderLookup.Provider registries) {
        Villages villages = new Villages();
        villages.last = tag.getInt("last");
        ListTag list = tag.getList("villages", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            ResourceLocation dimension = ResourceLocation.tryParse(one.getString("dimension"));
            BlockPos middle = NbtUtils.readBlockPos(one, "middle").orElse(null);
            if (dimension == null || middle == null) continue;
            Village village = new Village(one.getInt("id"), ResourceKey.create(Registries.DIMENSION, dimension), middle, one.getInt("since"));
            villages.all.put(village.id(), village);
            villages.last = Math.max(villages.last, village.id());
        }
        return villages;
    }
}
