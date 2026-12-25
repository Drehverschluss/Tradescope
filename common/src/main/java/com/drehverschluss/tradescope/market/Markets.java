package com.drehverschluss.tradescope.market;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls.Spot;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The marketplaces of a world, saved with it, so a finished world brings them along. Also which stalls stand there, in places that are not loaded too, and when their owners
 * were here the last time. Like {@link com.drehverschluss.tradescope.stall.StallList} every stall enters itself again and again.
 */
public final class Markets extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_markets";
    public static final int LONGEST_NAME = 40;
    /** For the tests: the day of the calendar. */
    public static LongSupplier today = () -> LocalDate.now().toEpochDay();

    private record Stand(GlobalPos main, Direction facing, UUID owner) {
        static final Codec<Stand> CODEC = RecordCodecBuilder.create(stand -> stand.group(GlobalPos.CODEC.fieldOf("main").forGetter(Stand::main), Direction.CODEC.fieldOf("facing").forGetter(Stand::facing),
            UUIDUtil.CODEC.fieldOf("owner").forGetter(Stand::owner)).apply(stand, Stand::new));

        Spot spot() {
            return new Spot(main.pos(), facing);
        }
    }

    private static final Codec<Map<String, List<Area>>> MARKETS = Codec.unboundedMap(Codec.STRING, Area.CODEC.listOf());
    private static final Codec<Map<UUID, Integer>> SEEN = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT);

    private final Map<String, List<Area>> markets = new LinkedHashMap<>();
    private final Map<GlobalPos, Stand> stands = new HashMap<>();
    /** Day of the server on which an owner was online the last time. */
    private final Map<UUID, Integer> seen = new HashMap<>();
    /** Days on which the server was running. A server that is off for a month, or a wrong clock, never makes anybody look absent. */
    private int day;
    private long date = Long.MIN_VALUE;
    /** Areas by dimension, made when somebody asks. */
    private final Map<ResourceKey<Level>, List<Area>> byDimension = new HashMap<>();

    private Markets() {}

    public static Markets of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Markets::new, Markets::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    // ---------------------------------------------------------------- the areas

    public List<Area> areas(ResourceKey<Level> dimension) {
        if (markets.isEmpty()) return List.of();
        return byDimension.computeIfAbsent(dimension, key -> markets.values().stream().flatMap(List::stream).filter(area -> area.dimension().equals(key)).toList());
    }

    /** Never changed by the caller. */
    public Map<String, List<Area>> all() {
        return markets;
    }

    /** The name as it was written the first time, whatever case somebody uses. */
    @Nullable
    public String find(String name) {
        return markets.keySet().stream().filter(known -> known.equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    /** The marketplace with this area. */
    @Nullable
    public String nameOf(@Nullable Area area) {
        for (Map.Entry<String, List<Area>> market : markets.entrySet()) if (area != null && market.getValue().contains(area)) return market.getKey();
        return null;
    }

    /** Where this stall stands with all of it. */
    @Nullable
    public String at(ResourceKey<Level> dimension, Spot spot) {
        return nameOf(MarketRules.areaOf(areas(dimension), spot));
    }

    public void create(String name) {
        markets.putIfAbsent(name, List.of());
        changed();
    }

    /** The stalls stay where they are. */
    public void remove(String name) {
        markets.remove(name);
        changed();
    }

    public void add(String name, Area area) {
        List<Area> areas = new ArrayList<>(markets.getOrDefault(name, List.of()));
        areas.add(area);
        markets.put(name, List.copyOf(areas));
        changed();
    }

    public void remove(String name, Area area) {
        markets.computeIfPresent(name, (key, areas) -> areas.stream().filter(one -> !one.equals(area)).toList());
        changed();
    }

    private void changed() {
        byDimension.clear();
        setDirty();
    }

    // ---------------------------------------------------------------- the stalls in them

    /** The stall says where it stands and whose it is. */
    public static void note(StallEntity stall) {
        if (!(stall.getLevel() instanceof ServerLevel level)) return;
        Markets list = of(level.getServer());
        GlobalPos place = GlobalPos.of(level.dimension(), stall.getBlockPos());
        UUID owner = stall.owner();
        Stand now = owner == null || list.at(level.dimension(), stall.spot()) == null ? null : new Stand(place, stall.facing(), owner);
        if (now == null ? list.stands.remove(place) == null : now.equals(list.stands.put(place, now))) return;
        if (now != null) list.seen.putIfAbsent(owner, list.day);
        list.setDirty();
    }

    public static void forget(StallEntity stall) {
        if (!(stall.getLevel() instanceof ServerLevel level)) return;
        Markets list = of(level.getServer());
        if (list.stands.remove(GlobalPos.of(level.dimension(), stall.getBlockPos())) != null) list.setDirty();
    }

    /** How many stalls this player has on this marketplace. @param besides one that does not count */
    public int count(MinecraftServer server, String market, UUID owner, @Nullable StallEntity besides) {
        if (stands.values().removeIf(stand -> isGone(server, stand))) setDirty();
        return (int) stands.values().stream().filter(stand -> stand.owner.equals(owner) && market.equals(at(stand.main.dimension(), stand.spot()))
            && (besides == null || !stand.main.pos().equals(besides.getBlockPos()) || !stand.main.dimension().equals(besides.getLevel().dimension()))).count();
    }

    /** Only says yes if it can look there without loading anything. */
    private static boolean isGone(MinecraftServer server, Stand stand) {
        ServerLevel level = server.getLevel(stand.main.dimension());
        return level == null || level.isLoaded(stand.main.pos()) && !(level.getBlockEntity(stand.main.pos()) instanceof StallEntity stall && stand.owner.equals(stall.owner()) && stall.facing() == stand.facing);
    }

    // ---------------------------------------------------------------- who is still around

    /** Full days without the owner, only those on which the server was running. */
    public int daysAway(UUID owner) {
        return Math.max(0, day - seen.getOrDefault(owner, day) - 1);
    }

    /** Now and then, and when somebody comes or goes. */
    public void look(MinecraftServer server) {
        long now = today.getAsLong();
        if (now != date) {
            if (date != Long.MIN_VALUE) day++;
            date = now;
            setDirty();
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) saw(player.getUUID());
        if (seen.keySet().removeIf(owner -> stands.values().stream().noneMatch(stand -> stand.owner.equals(owner)))) setDirty();
    }

    public void saw(UUID player) {
        if (seen.replace(player, day) instanceof Integer before && before != day) setDirty();
    }

    // ---------------------------------------------------------------- saving

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        write(tag, "markets", MARKETS, markets);
        write(tag, "stands", Stand.CODEC.listOf(), List.copyOf(stands.values()));
        write(tag, "seen", SEEN, seen);
        tag.putInt("day", day);
        tag.putLong("date", date);
        return tag;
    }

    private static <T> void write(CompoundTag tag, String key, Codec<T> codec, T value) {
        codec.encodeStart(NbtOps.INSTANCE, value).resultOrPartial(Constants.LOG::error).ifPresent(saved -> tag.put(key, saved));
    }

    private static Markets load(CompoundTag tag, HolderLookup.Provider registries) {
        Markets list = new Markets();
        MARKETS.parse(NbtOps.INSTANCE, tag.get("markets")).resultOrPartial(Constants.LOG::error).ifPresent(list.markets::putAll);
        Stand.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("stands")).resultOrPartial(Constants.LOG::error).ifPresent(stands -> stands.forEach(stand -> list.stands.put(stand.main, stand)));
        SEEN.parse(NbtOps.INSTANCE, tag.get("seen")).resultOrPartial(Constants.LOG::error).ifPresent(list.seen::putAll);
        list.day = tag.getInt("day");
        list.date = tag.contains("date") ? tag.getLong("date") : Long.MIN_VALUE;
        return list;
    }
}
