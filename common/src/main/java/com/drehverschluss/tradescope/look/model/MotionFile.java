package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.look.model.BlockbenchModel.Animated;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Key;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Moving;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Track;
import com.drehverschluss.tradescope.look.motion.Motion;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/** How groups that move and their animations stand in a file of tradescope/stalls. {@link Motion} reads it again. */
final class MotionFile {
    /** What an animation can be called in Blockbench, and its name in the file. */
    private static final Map<String, String> NAMES = Map.of("ruhe", Motion.IDLE, "idle", Motion.IDLE, "zwischendurch", Motion.SOMETIMES, "sometimes", Motion.SOMETIMES);
    /** What stands behind the name of a part somebody can click. */
    private static final Map<String, String> CONTROLS = Map.of("_lauf", Motion.RUN, "_run", Motion.RUN, "_an", Motion.ON, "_on", Motion.ON, "_aus", Motion.OFF, "_off", Motion.OFF, "_zwischendurch", Motion.RARE, "_sometimes", Motion.RARE);
    static final List<String> CURVES = List.of("linear", "step", "catmullrom", "bezier");
    /** The three things that can change, with their names in Blockbench and in the file. */
    static final List<String> CHANNELS = List.of("rotation", "position", "scale");

    /** @param real as it is called in the file, @param part somebody can click, null if it is for the whole stall, @param what one of {@link Motion#RUN}, ON, OFF and RARE */
    record Name(String real, @Nullable String part, String what) {
        /** Only there sounds and a change of the speed make sense. */
        boolean isClick() {
            return part != null && (what.equals(Motion.ON) || what.equals(Motion.OFF));
        }
    }

    private MotionFile() {}

    /** What the name of an animation in Blockbench means, null for nothing. */
    @Nullable
    static Name name(String name) {
        if (NAMES.containsKey(name)) return new Name(NAMES.get(name), null, "");
        for (Map.Entry<String, String> end : CONTROLS.entrySet()) if (name.endsWith(end.getKey()) && name.length() > end.getKey().length()) {
            String part = name.substring(0, name.length() - end.getKey().length());
            return new Name(part + end.getValue(), part, end.getValue());
        }
        return null;
    }

    /** Without its faces and inner groups. */
    static JsonObject group(Moving group) {
        JsonObject json = new JsonObject();
        json.addProperty("name", group.name());
        json.add("pivot", ModelConverter.numbers(group.pivot()));
        json.add("rotation", ModelConverter.numbers(group.rotation()));
        return json;
    }

    private static JsonObject whole(Moving group) {
        JsonObject json = group(group);
        JsonArray inner = new JsonArray();
        for (Moving one : group.inner()) inner.add(whole(one));
        json.add("parts", inner);
        return json;
    }

    /** Only how everything moves, to look at it before there is a file. In the order of {@link BlockbenchModel#allMoving}. */
    static Motion motion(BlockbenchModel model) {
        JsonArray groups = new JsonArray();
        for (Moving group : model.moving) groups.add(whole(group));
        return Motion.parts(groups).with(animations(model));
    }

    /** Those that move something. Everything the file cannot say was found by the checks before. */
    static JsonArray animations(BlockbenchModel model) {
        JsonArray animations = new JsonArray();
        for (Animated animation : model.animations) {
            JsonObject json = new JsonObject(), parts = new JsonObject();
            Name name = name(animation.name());
            if (name == null) continue;
            for (Moving group : model.allMoving()) for (Track track : animation.tracks()) if (model.movingById.get(track.target()) == group) {
                JsonObject curves = new JsonObject();
                for (String channel : CHANNELS) {
                    JsonArray keys = new JsonArray();
                    for (Key key : track.keys()) if (key.channel().equals(channel)) keys.add(key(key));
                    if (!keys.isEmpty()) curves.add(channel, keys);
                }
                if (curves.size() > 0) parts.add(group.name(), curves);
            }
            if (parts.size() == 0 && !name.isClick()) continue; // a crank may only change the speed
            json.addProperty("name", name.real());
            json.addProperty("loop", name.real().equals(Motion.IDLE) || name.what().equals(Motion.RUN));
            json.add("length", ModelConverter.number(animation.length()));
            if (name.isClick()) Effects.write(animation, json);
            json.add("parts", parts);
            animations.add(json);
        }
        return animations;
    }

    private static JsonObject key(Key key) {
        JsonObject json = new JsonObject();
        json.add("time", ModelConverter.number(key.time()));
        json.add("value", ModelConverter.numbers(key.value()));
        json.addProperty("curve", key.curve());
        if (!key.curve().equals("bezier")) return json;
        for (int side = 0; side < 2; side++) {
            JsonArray handle = new JsonArray();
            handle.add(ModelConverter.numbers(key.handles()[side * 2]));
            handle.add(ModelConverter.numbers(key.handles()[side * 2 + 1]));
            json.add(side == 0 ? "before" : "after", handle);
        }
        return json;
    }
}
