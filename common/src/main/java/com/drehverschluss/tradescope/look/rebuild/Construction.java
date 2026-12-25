package com.drehverschluss.tradescope.look.rebuild;

import com.google.common.hash.Hasher;
import com.google.common.hash.Hashing;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import net.minecraft.core.Direction;
import net.minecraft.util.GsonHelper;
import org.joml.Vector3f;

/**
 * How a stall turns from one model into another one: from the bottom to the top the old things shrink away and the new ones grow in their place, a little too large at first.
 * What is the same in both stays as it is. Before the start there is exactly the old model, at the end exactly the new one. Only numbers, nothing is drawn here.
 */
public final class Construction {
    public enum Kind {
        /** Cubes and lamps. */
        THING,
        /** Goes first and comes last. */
        FLAME,
        /** Belongs to whoever stands behind the counter: never grows, it is just there. */
        FIGURE,
        /** A group that moves, as one. Always grows anew. */
        GROUP
    }

    /** @param key the same for things that look the same at the same place, @param height of its middle in pixels */
    public record Thing(long key, float height, Kind kind) {}

    /** In seconds. A thing begins by its height, with a little chance in it. */
    private static final double FIRST = 0.06, RISE = 0.7, SCATTER = 0.05, GROW = 0.24, SHRINK = 0.16, EARLIER = 0.04, GLIDE_FROM = 0.05, GLIDE = 0.35;
    /** How much larger than the end it gets on the way. */
    private static final double SWING = 1.9;
    /** Pixels something new comes from above, and something old sinks. */
    private static final double DROP = 3, SINK = 1.5;
    /** Smaller than this is not there. */
    public static final double NOTHING = 0.02;
    public static final double LENGTH = FIRST + RISE + SCATTER + GROW;
    private final List<Thing> old, now;
    private final boolean[] oldStays, nowStays;
    private final double[] oldBegin, nowBegin;
    private final double top;
    private final boolean nothing;

    /** @param samePlace otherwise nothing can stay, however much it looks alike */
    public Construction(List<Thing> old, List<Thing> now, boolean samePlace, long seed) {
        this.old = old;
        this.now = now;
        nothing = samePlace && old.equals(now);
        double highest = 1;
        for (List<Thing> side : List.of(old, now)) for (Thing thing : side) highest = Math.max(highest, thing.height);
        top = highest;
        oldStays = stays(old, now, samePlace);
        nowStays = stays(now, old, samePlace);
        SplittableRandom random = new SplittableRandom(seed);
        oldBegin = begins(old, random, 0);
        nowBegin = begins(now, random, LENGTH - GROW);
    }

    private static boolean[] stays(List<Thing> side, List<Thing> other, boolean samePlace) {
        boolean[] stays = new boolean[side.size()];
        if (!samePlace) return stays;
        Set<Long> there = new HashSet<>();
        for (Thing thing : other) if (canStay(thing)) there.add(thing.key);
        for (int i = 0; i < stays.length; i++) stays[i] = canStay(side.get(i)) && there.contains(side.get(i).key);
        return stays;
    }

    private static boolean canStay(Thing thing) {
        return thing.kind == Kind.THING || thing.kind == Kind.FLAME;
    }

    private double[] begins(List<Thing> side, SplittableRandom random, double flames) {
        double[] begins = new double[side.size()];
        for (int i = 0; i < begins.length; i++) begins[i] = side.get(i).kind == Kind.FLAME ? flames : FIRST + RISE * Math.max(0, side.get(i).height) / top + random.nextDouble(-SCATTER, SCATTER);
        return begins;
    }

    /** Both are the same, there is nothing to build. */
    public boolean changesNothing() {
        return nothing;
    }

    /** The highest middle of both models in pixels. */
    public double top() {
        return top;
    }

    /** Is it drawn as a part of the new model from the beginning? The old one of the same is left out then. */
    public boolean stays(boolean isNew, int thing) {
        return (isNew ? nowStays : oldStays)[thing];
    }

    /** 1: as large as in the model, 0: not there. What stays belongs to the old model until the start and to the new one from then on. @param time seconds since the start */
    public double size(boolean isNew, int thing, double time) {
        if (time <= 0) return isNew ? 0 : 1;
        if (time >= LENGTH) return isNew ? 1 : 0;
        if (stays(isNew, thing) || (isNew ? now : old).get(thing).kind == Kind.FIGURE) return isNew ? 1 : 0;
        double size = isNew ? swing((time - nowBegin[thing]) / GROW) : 1 - square(Math.clamp((time - oldBegin[thing] + EARLIER) / SHRINK, 0, 1));
        return size <= NOTHING ? 0 : size;
    }

    /** Pixels it is higher than in the model. */
    public double lift(boolean isNew, int thing, double time) {
        if (time <= 0 || time >= LENGTH || stays(isNew, thing) || (isNew ? now : old).get(thing).kind == Kind.FIGURE) return 0;
        return (1 - size(isNew, thing, time)) * (isNew ? DROP : -SINK);
    }

    /** Whoever stands behind the counter comes to the new floor. 0: still on the old one, 1: on the new one. */
    public static double glide(double time) {
        double way = Math.clamp((time - GLIDE_FROM) / GLIDE, 0, 1);
        return way * way * (3 - 2 * way);
    }

    /** From 0 to 1: how high the building has come. */
    public static double risen(double time) {
        return (time - FIRST) / (RISE + SCATTER);
    }

    /** From 0 to 1, a little further on the way. */
    private static double swing(double way) {
        double left = Math.clamp(way, 0, 1) - 1;
        return 1 + (SWING + 1) * left * left * left + SWING * left * left;
    }

    private static double square(double value) {
        return value * value;
    }

    // ---------------------------------------------------------------- out of the files

    /** All elements of a model, in their order. @param textures the real names of the pictures */
    public static List<Thing> things(JsonArray elements, Map<String, String> textures) {
        List<Thing> things = new ArrayList<>(elements.size());
        for (JsonElement element : elements) {
            JsonObject json = element.getAsJsonObject();
            Kind kind = GsonHelper.getAsBoolean(json, "figure", false) ? Kind.FIGURE : GsonHelper.getAsBoolean(json, "flame", false) ? Kind.FLAME : Kind.THING;
            things.add(new Thing(key(json, textures), middle(json).y, kind));
        }
        return things;
    }

    /** Everything that can be seen of it: where it is, how it is turned, its pictures and how they lie on it. */
    private static long key(JsonObject json, Map<String, String> textures) {
        Hasher all = Hashing.murmur3_128().newHasher();
        put(all, json, "from");
        put(all, json, "to");
        if (json.has("rotation")) {
            JsonObject turn = GsonHelper.getAsJsonObject(json, "rotation");
            put(all, turn, "origin");
            all.putString(GsonHelper.getAsString(turn, "axis"), StandardCharsets.UTF_8).putFloat(GsonHelper.getAsFloat(turn, "angle"));
        }
        for (Map.Entry<String, JsonElement> face : new TreeMap<>(GsonHelper.getAsJsonObject(json, "faces").asMap()).entrySet()) {
            JsonObject shown = face.getValue().getAsJsonObject();
            String texture = GsonHelper.getAsString(shown, "texture");
            all.putString(face.getKey() + " " + textures.getOrDefault(texture, texture), StandardCharsets.UTF_8).putInt(GsonHelper.getAsInt(shown, "rotation", 0));
            put(all, shown, "uv");
        }
        for (String flag : new String[] {"cutout", "glow", "night", "flame"}) all.putBoolean(GsonHelper.getAsBoolean(json, flag, false));
        return all.hash().asLong();
    }

    private static void put(Hasher all, JsonObject json, String name) {
        for (JsonElement number : GsonHelper.getAsJsonArray(json, name)) all.putFloat(number.getAsFloat());
    }

    /** Where the middle of an element is after it was turned, in pixels. */
    public static Vector3f middle(JsonObject json) {
        Vector3f middle = vector(json, "from").add(vector(json, "to")).mul(0.5F);
        if (!json.has("rotation")) return middle;
        JsonObject turn = GsonHelper.getAsJsonObject(json, "rotation");
        Vector3f origin = vector(turn, "origin");
        Direction.Axis axis = Direction.Axis.byName(GsonHelper.getAsString(turn, "axis"));
        if (axis == null) throw new IllegalArgumentException("unknown axis");
        float radians = (float) Math.toRadians(GsonHelper.getAsFloat(turn, "angle"));
        middle.sub(origin);
        switch (axis) {
            case X -> middle.rotateX(radians);
            case Y -> middle.rotateY(radians);
            case Z -> middle.rotateZ(radians);
        }
        return middle.add(origin);
    }

    private static Vector3f vector(JsonObject json, String name) {
        JsonArray values = GsonHelper.getAsJsonArray(json, name);
        return new Vector3f(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
    }
}
