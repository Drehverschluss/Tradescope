package com.drehverschluss.tradescope.limit;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.sale.Sales;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The day all merchants count with. A new one begins at sunrise if the sun has moved far enough since the last one while nobody skipped the time, so it fits every length of a day,
 * and sleeping again and again brings nothing. Everything that is new every day only has to remember the number of the day. Server thread only, except {@link #current}.
 */
public final class TradeDay extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_day";
    /** From sunrise to sunrise in ticks of the sun, and how long a day is if the sun stands still. */
    public static final int DAY = 24_000;
    /** From here on players can go to bed. */
    private static final int BEDTIME = 12_542;

    /** The number of the day, 0 as long as nobody counts days. Also for other threads. */
    private static volatile int current;

    private int number = 1;
    /** How far the sun has moved since the day began, without anything that was skipped. */
    private double awake;
    /** Ticks without the sun moving since the day began. */
    private int still;
    /** Goes up when an operator gives everybody everything back; the same for single players. */
    private int resets;
    private final Map<UUID, Integer> resetsOf = new HashMap<>();

    /** The last tick this was called in, and the time of day then. */
    private int lastTick = -1;
    private long lastTime;
    /** How far the sun may have moved. At a fifth of the usual speed it only moves in every fifth tick. */
    private double allowed;

    private TradeDay() {}

    public static TradeDay of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(TradeDay::new, TradeDay::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    /** 0 if nobody counts days. */
    public static int current() {
        return current;
    }

    public static void stopped() {
        current = 0;
    }

    /** At the end of every tick. Without limits there are no days, and nothing is written into the world. */
    public static void tick(MinecraftServer server) {
        if (!Limits.countsDays()) {
            current = 0;
            return;
        }
        TradeDay day = of(server);
        current = day.number;
        if (server.tickRateManager().runsNormally()) day.pass(server);
    }

    private void pass(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long now = level.getDayTime();
        int tick = server.getTickCount();
        boolean known = lastTick == tick - 1;
        lastTick = tick;
        long moved = known ? now - lastTime : 0;
        long before = known ? lastTime : now;
        lastTime = now;
        setDirty();
        if (standsStill(level)) {
            if (++still >= DAY) begin(server);
            return;
        }
        double usual = Services.PLATFORM.dayTimePerTick(level);
        allowed = Math.min(allowed + usual, 1 + usual);
        double counted = Mth.clamp(moved, 0, allowed); // a night in bed, a jump and /time do not count
        allowed -= counted;
        awake += counted;
        if (Math.floorDiv(now, (long) DAY) > Math.floorDiv(before, (long) DAY) && awake >= Services.CONFIG.awakeTicks()) begin(server);
    }

    private static boolean standsStill(ServerLevel level) {
        return !level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
    }

    private void begin(MinecraftServer server) {
        number++;
        awake = 0;
        still = 0;
        current = number;
        setDirty();
        Sales.changed();
        Limits.refresh(server);
    }

    public int number() {
        return number;
    }

    /** How far the sun has moved since the day began, only what counts. */
    public double awake() {
        return awake;
    }

    /** When everything is new again, if everybody plays through the day and goes to bed in the evening. */
    public Refill next(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (standsStill(level)) return new Refill(Refill.Kind.MINUTES, Math.max(1, Mth.positiveCeilDiv(DAY - still, 1200)));
        double evening = awake + Math.max(0, BEDTIME - Math.floorMod(level.getDayTime(), (long) DAY));
        return new Refill(evening >= Services.CONFIG.awakeTicks() ? Refill.Kind.SUNRISE : Refill.Kind.SECOND_SUNRISE, 0);
    }

    // ---------------------------------------------------------------- operators

    /** Whoever has another number than this has bought nothing yet. */
    int resets(UUID player) {
        return resets * 1000 + resetsOf.getOrDefault(player, 0);
    }

    public void reset(UUID player) {
        resetsOf.merge(player, 1, Integer::sum);
        setDirty();
    }

    public void resetAll() {
        resets++;
        resetsOf.clear();
        setDirty();
    }

    // ---------------------------------------------------------------- saving

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("day", number);
        tag.putDouble("awake", awake);
        tag.putInt("still", still);
        tag.putInt("resets", resets);
        CompoundTag players = new CompoundTag();
        resetsOf.forEach((player, times) -> players.putInt(player.toString(), times));
        if (!players.isEmpty()) tag.put("resets_of", players);
        return tag;
    }

    private static TradeDay load(CompoundTag tag, HolderLookup.Provider registries) {
        TradeDay day = new TradeDay();
        day.number = Math.max(1, tag.getInt("day"));
        day.awake = tag.getDouble("awake");
        day.still = tag.getInt("still");
        day.resets = tag.getInt("resets");
        CompoundTag players = tag.getCompound("resets_of");
        for (String player : players.getAllKeys()) day.resetsOf.put(UUID.fromString(player), players.getInt(player));
        return day;
    }
}
