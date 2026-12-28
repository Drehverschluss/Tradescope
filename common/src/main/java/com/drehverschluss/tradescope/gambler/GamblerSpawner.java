package com.drehverschluss.tradescope.gambler;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.OwnTrader.Appears;
import com.drehverschluss.tradescope.server.FtbChunks;
import com.drehverschluss.tradescope.stall.StallList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Now and then the gambler turns up near a player in the overworld, and every other own trader whose file says so. The ticks in which somebody is there are counted and not the days, so it does not matter how long a day is or whether
 * somebody sleeps. Each time he does not come, he gets more likely for the next time. Server thread only.
 */
public final class GamblerSpawner extends SavedData {
    /** Ticks between two attempts, without the pause before the first one. */
    public static final int EVERY = 24_000;
    private static final String FILE = Constants.MOD_ID + "_gambler";
    /** Blocks around the player. */
    private static final int AROUND = 48;
    /** Places that are looked at in one attempt. */
    private static final int PLACES = 20;

    /** For each kind on its own. */
    private static final class State {
        /** Ticks since the last attempt. */
        private int waited;
        /** Attempts since he came the last time. */
        private int failures;
        /** The world is new or one has just come, so this time it takes longer. */
        private boolean resting = true;

        private int until(Appears appears) {
            return resting && appears.pause() > 0 ? appears.pause() * 1200 : EVERY;
        }
    }

    private record Seen(ResourceLocation kind, BlockPos place) {}

    private final Map<ResourceLocation, State> states = new HashMap<>();
    /** Everybody who walks around in the overworld, also where nobody is right now, and where that was. */
    private final Map<UUID, Seen> places = new HashMap<>();

    private GamblerSpawner() {}

    public static GamblerSpawner of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(GamblerSpawner::new, GamblerSpawner::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    // ---------------------------------------------------------------- when

    private State state(ResourceLocation kind) {
        return states.computeIfAbsent(kind, one -> new State());
    }

    public int failures(ResourceLocation kind) {
        return states.containsKey(kind) ? states.get(kind).failures : 0;
    }

    public int ticksToNext(ResourceLocation kind, Appears appears) {
        State state = states.getOrDefault(kind, new State());
        return Math.max(1, state.until(appears) - state.waited);
    }

    /** At the end of every tick. As long as nobody comes by himself nothing is counted, drawn or written. */
    public static void tick(MinecraftServer server) {
        List<OwnTrader> coming = OwnTraders.all().values().stream().filter(trader -> trader.appearsNow() != null).toList();
        if (coming.isEmpty()) return;
        ServerLevel level = server.overworld();
        if (!server.areNpcsEnabled() || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING) || !level.tickRateManager().runsNormally()) return;
        List<ServerPlayer> players = level.getPlayers(player -> player.isAlive() && !player.isSpectator());
        if (!players.isEmpty()) for (OwnTrader trader : coming) of(server).count(level, players, trader);
    }

    private void count(ServerLevel level, List<ServerPlayer> players, OwnTrader trader) {
        Appears appears = trader.appearsNow();
        if (!isDue(trader.look().kind(), appears)) return;
        // Where one is already nobody waits for another one: such an attempt does not count at all, or he would be there at once as soon as somebody travels.
        List<ServerPlayer> without = players.stream().filter(player -> !isAnotherNear(level, player.blockPosition(), appears.distance(), trader.look().kind())).toList();
        if (without.isEmpty()) return;
        RandomSource random = level.getRandom();
        attempt(trader, random, () -> comesTo(level, without.get(random.nextInt(without.size())), trader) != null);
    }

    /** One more tick with somebody there. True if it is time for an attempt. */
    boolean isDue(ResourceLocation kind, Appears appears) {
        State state = state(kind);
        setDirty();
        if (++state.waited < state.until(appears)) return false;
        state.waited = 0;
        state.resting = false;
        return true;
    }

    /** @param comes looks for a place and lets him come, false if there is none. Returns whether he is there. */
    boolean attempt(OwnTrader trader, RandomSource random, java.util.function.BooleanSupplier comes) {
        State state = state(trader.look().kind());
        boolean there = random.nextInt(100) < trader.appearsNow().after(state.failures) && comes.getAsBoolean();
        state.failures = there ? 0 : state.failures + 1;
        state.resting = there;
        setDirty();
        return there;
    }

    // ---------------------------------------------------------------- where

    /** Null if there is no place near this player, or another one is around everywhere. */
    @Nullable
    private static Gambler comesTo(ServerLevel level, ServerPlayer player, OwnTrader trader) {
        RandomSource random = level.getRandom();
        for (int i = 0; i < PLACES; i++) {
            BlockPos column = player.blockPosition().offset(random.nextInt(2 * AROUND + 1) - AROUND, 0, random.nextInt(2 * AROUND + 1) - AROUND);
            if (!level.hasChunkAt(column)) continue;
            BlockPos place = ground(level, column);
            if (!level.isPositionEntityTicking(place)) continue; // farther away he would only stand there like a picture
            if (!isGood(level, place) || level.getBiome(place).is(BiomeTags.WITHOUT_WANDERING_TRADER_SPAWNS) || isClaimedByOthers(player, level, place) || trader.appearsNow() instanceof Appears appears && isAnotherNear(level, place, appears.distance(), trader.look().kind())) continue;
            Gambler gambler = come(level, place, MobSpawnType.EVENT, trader);
            if (gambler != null) gambler.restrictTo(player.blockPosition(), 16); // he walks there, so somebody notices him
            return gambler;
        }
        return null;
    }

    /** For operators: as near to this place as possible, whatever the settings say. Null if there is no room. */
    @Nullable
    static Gambler comeNear(ServerLevel level, BlockPos here, OwnTrader trader) {
        for (int away = 0; away <= 8; away++) for (BlockPos pos : BlockPos.betweenClosed(here.offset(-away, -2, -away), here.offset(away, 2, away))) {
            if (level.isLoaded(pos) && isGood(level, pos)) return come(level, pos.immutable(), MobSpawnType.COMMAND, trader);
        }
        return null;
    }

    @Nullable
    private static Gambler come(ServerLevel level, BlockPos place, MobSpawnType why, OwnTrader trader) {
        Gambler gambler = Gambler.type.create(level, one -> one.become(trader), place, why, false, false);
        if (gambler == null || !level.addFreshEntity(gambler)) return null;
        seen(gambler);
        return gambler;
    }

    /** Where somebody would stand. The wandering trader asks for the surface, there grass and flowers are the ground: on a meadow he hardly finds a place. */
    static BlockPos ground(ServerLevel level, BlockPos column) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
    }

    /** On firm ground with room for him, never in water. */
    static boolean isGood(ServerLevel level, BlockPos place) {
        return level.getWorldBorder().isWithinBounds(place) && SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, place, Gambler.type)
            && level.noCollision(Gambler.type.getSpawnAABB(place.getX() + 0.5, place.getY(), place.getZ() + 0.5));
    }

    private static boolean isClaimedByOthers(ServerPlayer player, ServerLevel level, BlockPos place) {
        return FtbChunks.isUsed() && FtbChunks.claim(player.getUUID(), level.dimension(), new ChunkPos(place)) == FtbChunks.Claim.OTHERS;
    }

    /** In a shop or on his way, also where nothing is loaded. */
    static boolean isAnotherNear(ServerLevel level, BlockPos here, int distance, ResourceLocation kind) {
        if (distance <= 0) return false;
        GamblerSpawner spawner = of(level.getServer());
        // Whoever is not where he should be was never saved before a crash. Only where the game knows about everybody.
        if (spawner.places.entrySet().removeIf(one -> level.areEntitiesLoaded(ChunkPos.asLong(one.getValue().place)) && !(level.getEntity(one.getKey()) instanceof LivingEntity living && living.isAlive()))) spawner.setDirty();
        return spawner.places.values().stream().anyMatch(one -> one.kind.equals(kind) && StallList.isNear(one.place, here, distance)) || StallList.of(level.getServer()).isOwnNear(level, here, distance, kind);
    }

    // ---------------------------------------------------------------- who is around

    static void seen(Gambler gambler) {
        if (!(gambler.level() instanceof ServerLevel level)) return;
        GamblerSpawner spawner = of(level.getServer());
        Seen now = level.dimension() == Level.OVERWORLD ? new Seen(gambler.kind(), gambler.blockPosition()) : null;
        if (now == null ? spawner.places.remove(gambler.getUUID()) != null : !now.equals(spawner.places.put(gambler.getUUID(), now))) spawner.setDirty();
    }

    /** Dead, moved on, in a shop or in another dimension. Not if only his chunk is unloaded. */
    static void gone(MinecraftServer server, UUID gambler) {
        GamblerSpawner spawner = of(server);
        if (spawner.places.remove(gambler) != null) spawner.setDirty();
    }

    // ---------------------------------------------------------------- saving

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag kinds = new CompoundTag();
        states.forEach((kind, state) -> {
            CompoundTag one = new CompoundTag();
            one.putInt("waited", state.waited);
            one.putInt("failures", state.failures);
            one.putBoolean("resting", state.resting);
            kinds.put(kind.toString(), one);
        });
        tag.put("kinds", kinds);
        ListTag list = new ListTag();
        places.forEach((id, seen) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("id", id);
            one.putString("kind", seen.kind.toString());
            one.putLong("place", seen.place.asLong());
            list.add(one);
        });
        tag.put("places", list);
        return tag;
    }

    private static GamblerSpawner load(CompoundTag tag, HolderLookup.Provider registries) {
        GamblerSpawner spawner = new GamblerSpawner();
        CompoundTag kinds = tag.getCompound("kinds");
        for (String name : kinds.getAllKeys()) {
            ResourceLocation kind = ResourceLocation.tryParse(name);
            if (kind == null) continue;
            State state = spawner.state(kind);
            state.waited = Math.max(0, kinds.getCompound(name).getInt("waited"));
            state.resting = kinds.getCompound(name).getBoolean("resting");
            state.failures = Math.max(0, kinds.getCompound(name).getInt("failures"));
        }
        for (Tag one : tag.getList("places", Tag.TAG_COMPOUND)) if (one instanceof CompoundTag place && place.hasUUID("id") && ResourceLocation.tryParse(place.getString("kind")) instanceof ResourceLocation kind) spawner.places.put(place.getUUID("id"), new Seen(kind, BlockPos.of(place.getLong("place"))));
        return spawner;
    }
}
