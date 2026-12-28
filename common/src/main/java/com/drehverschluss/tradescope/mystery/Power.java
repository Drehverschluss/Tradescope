package com.drehverschluss.tradescope.mystery;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.drehverschluss.tradescope.trade.Fraction;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.RandomSource;

/**
 * Which power level of Dungeon Difficulty a find gets. Every higher level is half as likely as the one before it.
 *
 * @param from the lowest level, or what is added to the world tier at least
 * @param to   and at most
 */
public record Power(Mode mode, int from, int to) {
    public enum Mode { /** The item stays as it is. */ OFF, FIXED, /** The world tier of the player in Apotheosis, 1 to 5, and something on top. */ WORLD_TIER }

    /** The highest level Dungeon Difficulty Addition knows itself, Dungeon Difficulty alone has no end. */
    public static final int MOST = 100_000;
    /** So many levels in a row are drawn exactly. The next one would be one of more than a trillion trillion. */
    private static final int MOST_STEPS = 62;
    public static final Power OFF = new Power(Mode.OFF, 0, 0), LIKE_THE_WORLD = new Power(Mode.WORLD_TIER, 0, 0);
    static final String KEY = "power_level", WORLD = "world_tier";
    static final String EXPECTED = "expected \"off\", a level like 3, two like [1, 5] or { \"world_tier\": [0, 2] }, levels go from 1 to " + MOST;

    public Power {
        if (mode == Mode.OFF) from = to = 0;
        int least = mode == Mode.FIXED ? 1 : 0;
        from = Math.clamp(from, least, MOST);
        to = Math.clamp(to, from, MOST);
    }

    /** What really counts: nobody has a world tier without Apotheosis. */
    public Power with(MysteryMods mods) {
        return !mods.power() || mode == Mode.WORLD_TIER && !mods.affixes() ? OFF : this;
    }

    /** The lowest level that can come out. */
    public int least(int worldTier) {
        return Math.min(MOST, mode == Mode.WORLD_TIER ? worldTier + from : from);
    }

    private int steps() {
        return Math.min(to - from + 1, MOST_STEPS);
    }

    /** 0: none. @param worldTier of the player, from 1 on */
    int draw(RandomSource random, int worldTier) {
        if (mode == Mode.OFF) return 0;
        int steps = steps();
        long all = (1L << steps) - 1, left = all - Odds.below(random, all); // from 1 on, and half of it, a quarter of it and so on
        return Math.min(MOST, least(worldTier) + steps - (Long.SIZE - Long.numberOfLeadingZeros(left)));
    }

    /** How likely the n-th level is, the lowest one is 0. */
    public Fraction share(int n) {
        int steps = steps();
        return mode == Mode.OFF || n < 0 || n >= steps ? Fraction.ZERO : new Fraction(1L << steps - 1 - n, (1L << steps) - 1);
    }

    // ---------------------------------------------------------------- files

    JsonElement json() {
        if (mode == Mode.OFF) return new JsonPrimitive("off");
        if (mode == Mode.FIXED && from == to) return new JsonPrimitive(from);
        JsonArray range = new JsonArray();
        range.add(from);
        range.add(to);
        if (mode == Mode.FIXED) return range;
        JsonObject world = new JsonObject();
        world.add(WORLD, range);
        return world;
    }

    /** Null if it means nothing. */
    @Nullable
    static Power read(JsonElement json) {
        if (json instanceof JsonPrimitive word && word.isString()) return word.getAsString().equals("off") ? OFF : null;
        if (json instanceof JsonObject object) return object.size() == 1 && object.has(WORLD) ? range(object.get(WORLD), Mode.WORLD_TIER, 0) : null;
        return range(json, Mode.FIXED, 1);
    }

    @Nullable
    private static Power range(JsonElement json, Mode mode, int least) {
        List<JsonElement> ends = json instanceof JsonArray two ? two.asList() : List.of(json, json);
        if (ends.size() != 2) return null;
        int[] level = new int[2];
        for (int i = 0; i < 2; i++) {
            if (!(ends.get(i) instanceof JsonPrimitive number) || !number.isNumber()) return null;
            double value = number.getAsDouble();
            if (value != Math.rint(value) || value < least || value > MOST) return null;
            level[i] = (int) value;
        }
        return new Power(mode, Math.min(level[0], level[1]), Math.max(level[0], level[1]));
    }
}
