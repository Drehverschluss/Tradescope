package com.drehverschluss.tradescope.look.motion;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.util.GsonHelper;

/**
 * The parts of a stall that move and everything they can do, out of "moving" and "animations" in a file of tradescope/stalls. Which animations there are and how they look comes
 * from the model alone. Never changed after it was read.
 */
public final class Motion {
    /** Runs all the time. */
    public static final String IDLE = "idle";
    /** Runs once, after a pause again, together with the other one. */
    public static final String SOMETIMES = "sometimes";
    private static final double LONGEST = 3600;

    /** One group: the number of the group it lies in, -1 for none, and its own faces as they stand in the file. The outer group always comes first. */
    public record Part(String name, int outer, JsonArray elements) {}

    /** @param curves for every part its turning, its way and its size, null for what stays as it is */
    public record Animation(String name, boolean loop, double length, Curve[][] curves) {
        /** Does it move this part by itself? The group around it may move too. */
        public boolean moves(int part) {
            return curves[part] != null;
        }
    }

    public final List<Part> parts;
    final double[] pivots, turns;
    private final Map<String, Animation> animations;

    private Motion(List<Part> parts, double[] pivots, double[] turns, Map<String, Animation> animations) {
        this.parts = List.copyOf(parts);
        this.pivots = pivots;
        this.turns = turns;
        this.animations = animations;
    }

    /** Null: the model does not have it. */
    @Nullable
    public Animation animation(String name) {
        return animations.get(name);
    }

    /** By their names. */
    public Map<String, Animation> animations() {
        return animations;
    }

    /** The same parts, but nothing moves. */
    public Motion still() {
        return new Motion(parts, pivots, turns, Map.of());
    }

    /** Throws if something is wrong with the groups. */
    public static Motion parts(JsonArray moving) {
        List<Part> parts = new ArrayList<>();
        List<JsonObject> found = new ArrayList<>();
        collect(moving, -1, parts, found, 0);
        double[] pivots = new double[parts.size() * 3], turns = new double[parts.size() * 3];
        for (int i = 0; i < parts.size(); i++) {
            Curve.three(GsonHelper.getAsJsonArray(found.get(i), "pivot"), pivots, i * 3);
            Curve.three(GsonHelper.getAsJsonArray(found.get(i), "rotation"), turns, i * 3);
        }
        return new Motion(parts, pivots, turns, Map.of());
    }

    private static void collect(JsonArray groups, int outer, List<Part> parts, List<JsonObject> found, int deep) {
        if (deep > 32) throw new JsonSyntaxException("more than 32 groups in each other");
        for (JsonElement one : groups) {
            JsonObject group = GsonHelper.convertToJsonObject(one, "moving");
            int number = parts.size();
            parts.add(new Part(GsonHelper.getAsString(group, "name"), outer, GsonHelper.getAsJsonArray(group, "elements", new JsonArray())));
            found.add(group);
            collect(GsonHelper.getAsJsonArray(group, "parts", new JsonArray()), number, parts, found, deep + 1);
        }
    }

    /** With these animations. Throws if something is wrong with them. */
    public Motion with(JsonArray all) {
        Map<String, Integer> numbers = new HashMap<>();
        for (int i = 0; i < parts.size(); i++) if (numbers.put(parts.get(i).name, i) != null) throw new JsonSyntaxException("two groups are called " + parts.get(i).name);
        Map<String, Animation> made = new LinkedHashMap<>();
        for (JsonElement one : all) {
            JsonObject json = GsonHelper.convertToJsonObject(one, "animation");
            String name = GsonHelper.getAsString(json, "name");
            boolean loop = GsonHelper.getAsBoolean(json, "loop", false);
            double length = GsonHelper.getAsDouble(json, "length");
            if (!(length > 0 && length <= LONGEST)) throw new JsonSyntaxException("the animation " + name + " takes " + length + " seconds");
            Curve[][] curves = new Curve[parts.size()][];
            for (Map.Entry<String, JsonElement> part : GsonHelper.getAsJsonObject(json, "parts").entrySet()) {
                Integer number = numbers.get(part.getKey());
                if (number == null) throw new JsonSyntaxException("the animation " + name + " moves " + part.getKey() + ", but there is no such group");
                JsonObject tracks = GsonHelper.convertToJsonObject(part.getValue(), part.getKey());
                curves[number] = new Curve[] {curve(tracks, "rotation", loop), curve(tracks, "position", loop), curve(tracks, "scale", loop)};
            }
            if (made.put(name, new Animation(name, loop, length, curves)) != null) throw new JsonSyntaxException("two animations are called " + name);
        }
        return new Motion(parts, pivots, turns, made);
    }

    @Nullable
    private static Curve curve(JsonObject tracks, String name, boolean loop) {
        return tracks.has(name) ? Curve.read(GsonHelper.getAsJsonArray(tracks, name), loop) : null;
    }
}
