package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/**
 * What every owner has sold at all stalls together, also while nobody was there. The statistics of a player can only be changed while the player is online, so they are brought up to
 * this number then. They never get more than what it says, so it does not matter how often that happens or what a crash has lost: nothing is missing and nothing counts twice.
 */
public final class StallTotals extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_stall_statistics";
    /** A stall with new sales was written to the disk, so this has to follow. */
    private static volatile boolean urgent;

    /** By the number of the tally. They stay when the stall is gone. */
    private final Map<UUID, StallTally> tallies = new HashMap<>();

    private StallTotals() {}

    static StallTotals of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(StallTotals::new, StallTotals::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    /** The stall itself always knows better: after a crash its goods and its tally are from the same moment. */
    void note(MinecraftServer server, StallEntity stall) {
        StallTally tally = stall.tally();
        if (tally == null || tally.equals(tallies.get(tally.id()))) return;
        tallies.put(tally.id(), tally);
        setDirty();
        if (server.getPlayerList().getPlayer(tally.owner()) instanceof ServerPlayer owner) catchUp(owner);
    }

    /** When somebody joins, and with every sale while the owner is there. */
    public static void joined(ServerPlayer player) {
        if (!Services.PLATFORM.isMachine(player)) of(player.server).catchUp(player);
    }

    private void catchUp(ServerPlayer owner) {
        long sales = 0, emeralds = 0, coins = 0;
        for (StallTally tally : tallies.values()) if (tally.owner().equals(owner.getUUID())) {
            sales += tally.sales();
            emeralds += tally.emeralds();
            coins += tally.coins();
        }
        raise(owner, StallStatistics.SALES, sales);
        // One number for both: what the coins are worth in emeralds. So what somebody has to earn for a skin stays the same.
        raise(owner, StallStatistics.EMERALDS, emeralds + (Currency.current().hasPurse() ? coins / Currency.current().emeraldValue() : 0));
    }

    private static void raise(ServerPlayer player, ResourceLocation what, long to) {
        Stat<?> stat = Stats.CUSTOM.get(what);
        long missing = Math.min(to, Integer.MAX_VALUE) - player.getStats().getValue(stat);
        if (missing > 0) player.awardStat(stat, (int) missing);
    }

    /** The chunk of a stall is being saved. */
    static void stallSaved() {
        urgent = true;
    }

    /** At the end of every tick. */
    public static void tick(MinecraftServer server) {
        if (!urgent) return;
        urgent = false;
        StallTotals all = of(server);
        if (all.isDirty()) all.save(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE + ".dat").toFile(), server.registryAccess());
    }

    public static void stopped() {
        urgent = false;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (StallTally tally : tallies.values()) StallTally.CODEC.encodeStart(NbtOps.INSTANCE, tally).resultOrPartial(Constants.LOG::error).ifPresent(list::add);
        tag.put("tallies", list);
        return tag;
    }

    private static StallTotals load(CompoundTag tag, HolderLookup.Provider registries) {
        StallTotals all = new StallTotals();
        for (Tag saved : tag.getList("tallies", Tag.TAG_COMPOUND)) StallTally.CODEC.parse(NbtOps.INSTANCE, saved).resultOrPartial(Constants.LOG::error).ifPresent(tally -> all.tallies.put(tally.id(), tally));
        return all;
    }
}
