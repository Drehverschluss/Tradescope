package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ImportTests.array;
import static com.drehverschluss.tradescope.test.ImportTests.clean;
import static com.drehverschluss.tradescope.test.ImportTests.json;
import static com.drehverschluss.tradescope.test.ImportTests.keys;
import static com.drehverschluss.tradescope.test.ImportTests.run;
import static com.drehverschluss.tradescope.test.ImportTests.same;
import static com.drehverschluss.tradescope.test.Scene.check;

import com.drehverschluss.tradescope.look.model.LookImport;
import com.drehverschluss.tradescope.look.motion.Motion;
import com.drehverschluss.tradescope.look.motion.MotionClock;
import com.drehverschluss.tradescope.look.motion.Pose;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/** L as well: parts that move. They are where Blockbench shows them, whatever it cannot be is said in words, and nothing that is broken ever stops the game. */
final class MotionTests {
    private static final String MODEL = "com.drehverschluss.tradescope.look.model.";

    private MotionTests() {}

    static void register() {
        TestList.add("l7_same_places_as_in_blockbench", scene -> values());
        Path models = ImportTests.models();
        if (models == null || !Files.isDirectory(models.resolve("Create"))) TestMod.LOG.warn("[SKIPPED] l7_many_parts_and_all_curves: the models are not there");
        else TestList.add("l7_many_parts_and_all_curves", scene -> many(models));
        TestList.add("l8_a_model_that_moves", clean(scene -> moves()));
        TestList.add("l8_every_message", clean(scene -> messages()));
        TestList.add("l8_sticking_out_and_jumping", clean(scene -> reach()));
        TestList.add("l8_broken_animations_in_a_model", clean(scene -> brokenModels()));
        TestList.add("l8_broken_animations_in_a_file", scene -> brokenFiles());
        TestList.add("l9_clock_of_a_stall", scene -> clock());
        TestList.add("l9_as_large_as_nothing", scene -> nothing());
        TestList.add("l9_only_where_something_moves", scene -> onlyThere());
    }

    // ---------------------------------------------------------------- the same as in Blockbench

    private static JsonObject resource(Class<?> from, String path) {
        try (Reader reader = new InputStreamReader(from.getResourceAsStream(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Motion motion(JsonObject file) {
        return Motion.parts(file.getAsJsonArray("moving")).with(file.has("animations") ? file.getAsJsonArray("animations") : new JsonArray());
    }

    private static Motion stall(String name) {
        return motion(resource(LookImport.class, "/assets/tradescope/tradescope/stalls/" + name + ".json"));
    }

    /** How far away the point beside the pivot is from where it should be, at most. */
    private static double far(Motion motion, Pose pose, String group, JsonArray point, JsonArray wanted) {
        int part = 0;
        while (!motion.parts.get(part).name().equals(group)) part++;
        double[] pivot = pose.pivot(part), at = pose.of(part, pivot[0] + point.get(0).getAsDouble(), pivot[1] + point.get(1).getAsDouble(), pivot[2] + point.get(2).getAsDouble());
        double far = 0;
        for (int axis = 0; axis < 3; axis++) far = Math.max(far, Math.abs(at[axis] - wanted.get(axis).getAsDouble()));
        check(far <= 0.01, group + " is " + far + " pixels away from its place");
        return far;
    }

    private static void values() {
        JsonObject values = resource(MotionTests.class, "/motion_values.json");
        double worst = 0;
        int count = 0;
        for (String name : values.getAsJsonObject("stalls").keySet()) {
            Motion motion = stall(name);
            JsonObject groups = values.getAsJsonObject("stalls").getAsJsonObject(name);
            same("groups of " + name, groups.size(), motion.parts.size());
            for (int i = 0; i < values.getAsJsonArray("moments").size(); i++) {
                JsonArray moment = values.getAsJsonArray("moments").get(i).getAsJsonArray();
                Pose pose = new Pose(motion).rest().add(motion.animation(Motion.IDLE), moment.get(0).getAsDouble());
                if (!moment.get(1).isJsonNull()) pose.add(motion.animation(Motion.SOMETIMES), moment.get(1).getAsDouble());
                pose.finish();
                for (String group : groups.keySet()) {
                    worst = Math.max(worst, far(motion, pose, group, values.getAsJsonArray("point"), groups.getAsJsonArray(group).get(i).getAsJsonArray()));
                    count++;
                }
            }
        }
        same("places", 65, count);
        TestMod.LOG.info("[INFO] {} places, at most {} pixels away", count, worst);
    }

    /** 27 groups, every kind of curve and sizes of 0, out of models that are only here. Their animations have names of a later version, so each is read under a name that is known. */
    private static void many(Path models) {
        JsonObject values = json(models.getParent().resolve("Tradescope-Animationen-Pruefwerte.json")), all = values.getAsJsonObject("anklicken").getAsJsonObject("modelle");
        double worst = 0;
        int count = 0;
        for (String name : all.keySet()) {
            JsonObject file = json(models.resolve("Create/" + name + ".bbmodel"));
            JsonArray animations = file.getAsJsonArray("animations"), made = new JsonArray();
            JsonArray groups = null;
            for (JsonElement one : animations) {
                JsonObject single = file.deepCopy(), animation = one.getAsJsonObject().deepCopy();
                String real = animation.get("name").getAsString();
                animation.addProperty("name", animation.get("loop").getAsString().equals("loop") ? "idle" : "sometimes");
                JsonArray only = new JsonArray();
                only.add(animation);
                single.add("animations", only);
                Object model = Mods.create(MODEL + "BlockbenchModel", single, "tradescope");
                for (JsonElement curves : (JsonArray) Mods.call(Mods.type(MODEL + "MotionFile"), "animations", model)) {
                    curves.getAsJsonObject().addProperty("name", real);
                    made.add(curves);
                }
                if (groups != null) continue;
                groups = new JsonArray();
                for (Object group : (List<?>) Mods.get(model, "moving")) groups.add((JsonObject) Mods.call(Mods.type(MODEL + "MotionFile"), "whole", group));
            }
            Motion motion = Motion.parts(groups).with(made);
            for (JsonElement one : all.getAsJsonArray(name)) {
                Pose pose = new Pose(motion).rest();
                one.getAsJsonObject().getAsJsonObject("haltung").entrySet().forEach(moment -> { if (motion.animation(moment.getKey()) != null) pose.add(motion.animation(moment.getKey()), moment.getValue().getAsDouble()); });
                pose.finish();
                JsonObject wanted = one.getAsJsonObject().getAsJsonObject("werte");
                for (String group : wanted.keySet()) {
                    worst = Math.max(worst, far(motion, pose, group, array(5, 3, 7), wanted.getAsJsonArray(group)));
                    count++;
                }
            }
        }
        check(count > 50, "only " + count + " places");
        TestMod.LOG.info("[INFO] {} places of larger models, at most {} pixels away", count, worst);
    }

    // ---------------------------------------------------------------- models made here

    private static JsonObject key(String channel, double time, String curve, double... value) {
        JsonObject key = new JsonObject(), point = new JsonObject();
        for (int i = 0; i < 3; i++) point.addProperty("xyz".substring(i, i + 1), "" + value[i]); // Blockbench writes numbers as texts
        JsonArray points = new JsonArray();
        points.add(point);
        key.addProperty("channel", channel);
        key.add("data_points", points);
        key.addProperty("time", time);
        key.addProperty("interpolation", curve);
        return key;
    }

    /** @param tracks a group or part by its number in the file, and its points */
    private static JsonObject animation(String name, double length, Map<String, List<JsonObject>> tracks) {
        JsonObject animation = new JsonObject(), animators = new JsonObject();
        animation.addProperty("name", name);
        animation.addProperty("loop", "loop");
        animation.addProperty("override", false);
        animation.addProperty("length", length);
        tracks.forEach((group, keys) -> {
            JsonObject track = new JsonObject();
            track.addProperty("name", group);
            track.addProperty("type", "bone");
            JsonArray frames = new JsonArray();
            keys.forEach(frames::add);
            track.add("keyframes", frames);
            animators.add(group, track);
        });
        animation.add("animators", animators);
        return animation;
    }

    /** A counter and a crystal that turns and floats, as the guide says it. */
    private static ImportTests.Model crystal(@Nullable Consumer<JsonObject> change) {
        ImportTests.Model model = new ImportTests.Model();
        model.file.getAsJsonObject("meta").addProperty("format_version", "5.0");
        model.cube("animated_crystal", "crystal_glow", 0, -2, 40, -2, 2, 44, 2).add("rotation", array(10, 33, 5));
        JsonArray groups = new JsonArray();
        JsonObject group = new JsonObject();
        group.addProperty("name", "animated_crystal");
        group.addProperty("uuid", "group-animated_crystal");
        group.add("origin", array(0, 42, 0));
        group.add("rotation", array(0, 15, 0));
        groups.add(group);
        model.file.add("groups", groups);
        JsonArray animations = new JsonArray();
        animations.add(animation("idle", 4, Map.of("group-animated_crystal", new ArrayList<>(List.of(key("rotation", 0, "linear", 0, 0, 0), key("rotation", 4, "linear", 0, 360, 0), key("position", 0, "catmullrom", 0, 0, 0), key("position", 2, "catmullrom", 0, 2, 0), key("position", 4, "catmullrom", 0, 0, 0))))));
        model.file.add("animations", animations);
        if (change != null) change.accept(model.file);
        return model;
    }

    private static void moves() {
        LookImport.pictures = picture -> true;
        crystal(null).save("crystal");
        LookImport.Result result = run("crystal", false);
        same("problems", List.of(), keys(result.problems()));
        same("notes", List.of(), keys(result.notes()));
        JsonObject look = json(result.pack().resolve("assets/my_pack/tradescope/stalls/look_1.json")), form = json(result.pack().resolve("data/my_pack/tradescope/stall_form/look.json")).getAsJsonArray("tiers").get(0).getAsJsonObject();
        same("only the counter is in the chunk", 1, look.getAsJsonArray("elements").size());
        JsonObject group = look.getAsJsonArray("moving").get(0).getAsJsonObject();
        same("the group", "animated_crystal", group.get("name").getAsString());
        same("turned in every way", array(10, 33, 5).toString(), group.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("rotation").getAsJsonArray("angles").toString().replaceAll("(\\d)(?=[,\\]])", "$1.0"));
        check(group.getAsJsonArray("elements").get(0).getAsJsonObject().has("glow"), "it shines");
        for (JsonElement box : form.getAsJsonArray("boxes")) check(box.getAsJsonArray().get(4).getAsDouble() <= 14, "nobody bumps into it: " + box);
        same("loose", 0, form.getAsJsonArray("loose_boxes").size());
        Motion motion = motion(look);
        double[] at = new Pose(motion).rest().add(motion.animation(Motion.IDLE), 2).finish().of(0, 0, 42, 0);
        check(Math.abs(at[1] - 44) < 1e-4, "it floats: " + at[1]);
        // A group in another one, and without any animation: it stands there, and nothing is missing
        ImportTests.Model still = crystal(file -> file.remove("animations"));
        still.save("still");
        LookImport.Result second = LookImport.run("still", net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("my_pack", "still"), false);
        same("problems", List.of(), keys(second.problems()));
        JsonObject file = json(second.pack().resolve("assets/my_pack/tradescope/stalls/still_1.json"));
        check(file.has("moving") && !file.has("animations"), "stands still in its own group");
    }

    private static JsonObject first(JsonObject file) {
        return file.getAsJsonArray("animations").get(0).getAsJsonObject();
    }

    private static JsonObject track(JsonObject file) {
        return first(file).getAsJsonObject("animators").getAsJsonObject("group-animated_crystal");
    }

    /** One mistake each, and only this one is named. */
    private static void messages() {
        LookImport.pictures = picture -> true;
        Map<String, Consumer<JsonObject>> wrong = new java.util.LinkedHashMap<>();
        wrong.put("old_format", file -> file.getAsJsonObject("meta").addProperty("format_version", "4.10"));
        wrong.put("animation_name", file -> first(file).addProperty("name", "spin"));
        for (String later : new String[] {"klick_rad", "click_wheel", "rad_lauf", "rad_an", "rad_aus", "rad_zwischendurch", "wheel_run", "wheel_on", "wheel_off", "wheel_sometimes"}) wrong.put("animation_later " + later, file -> first(file).addProperty("name", later));
        wrong.put("animation_twice", file -> {
            JsonObject again = first(file).deepCopy();
            again.addProperty("name", "ruhe");
            file.getAsJsonArray("animations").add(again);
        });
        wrong.put("animation_override", file -> first(file).addProperty("override", true));
        for (String field : new String[] {"anim_time_update", "blend_weight", "start_delay", "loop_delay"}) wrong.put("animation_formula " + field, file -> first(file).addProperty(field, "query.anim_time * 2"));
        wrong.put("animation_length", file -> first(file).addProperty("length", 0));
        wrong.put("animation_effects", file -> {
            JsonObject effects = new JsonObject(), key = new JsonObject();
            effects.addProperty("name", "Effects");
            effects.addProperty("type", "effect");
            key.addProperty("channel", "sound");
            key.addProperty("time", 1);
            JsonArray keys = new JsonArray();
            keys.add(key);
            effects.add("keyframes", keys);
            first(file).getAsJsonObject("animators").add("effects", effects);
        });
        wrong.put("animation_ik", file -> {
            JsonObject target = file.getAsJsonArray("elements").get(0).getAsJsonObject().deepCopy();
            target.addProperty("uuid", "target");
            target.addProperty("type", "null_object");
            file.getAsJsonArray("elements").add(target);
            first(file).getAsJsonObject("animators").add("target", track(file).deepCopy());
        });
        wrong.put("animation_part", file -> first(file).getAsJsonObject("animators").add("part-0", track(file).deepCopy()));
        wrong.put("animation_group", file -> first(file).getAsJsonObject("animators").add("group-counter", track(file).deepCopy()));
        wrong.put("animation_free", file -> track(file).addProperty("rotation_global", true));
        wrong.put("animation_free 2", file -> track(file).addProperty("quaternion_interpolation", true));
        wrong.put("key_formula", file -> track(file).getAsJsonArray("keyframes").get(1).getAsJsonObject().getAsJsonArray("data_points").get(0).getAsJsonObject().addProperty("y", "math.sin(90)"));
        wrong.put("key_points", file -> {
            JsonArray points = track(file).getAsJsonArray("keyframes").get(1).getAsJsonObject().getAsJsonArray("data_points");
            points.add(points.get(0).deepCopy());
        });
        wrong.put("key_unknown", file -> track(file).getAsJsonArray("keyframes").get(1).getAsJsonObject().addProperty("interpolation", "elastic"));
        wrong.put("key_unknown 2", file -> track(file).getAsJsonArray("keyframes").get(1).getAsJsonObject().addProperty("channel", "color"));
        wrong.put("motion", file -> track(file).getAsJsonArray("keyframes").get(1).getAsJsonObject().getAsJsonArray("data_points").get(0).getAsJsonObject().addProperty("y", "1e300"));
        Set<String> said = new HashSet<>();
        wrong.forEach((name, change) -> {
            crystal(change).save("wrong");
            LookImport.Result result = run("wrong", false);
            same(name, List.of(name.split(" ")[0]), keys(result.problems()));
            said.add(name.split(" ")[0]);
            String text = result.problems().getFirst().getString();
            check(!text.contains("tradescope.look") && !text.contains("%"), "there is no text for " + name + ": " + text);
        });
        // In a group where everything comes from the game
        ImportTests.Model inside = crystal(null);
        inside.cube("lanterns", "x", 0, 0, 0, 0, 1, 1, 1);
        JsonObject inner = new JsonObject();
        inner.addProperty("name", "animated_lantern");
        inner.addProperty("uuid", "inner");
        inner.add("children", new JsonArray());
        inside.groups.get("lanterns").add(inner);
        inside.save("wrong");
        check(keys(run("wrong", false).problems()).contains("moving_inside"), "nothing moves among the lanterns");
        // Everything at once, with the names of the group and the animation
        crystal(file -> {
            wrong.get("key_formula").accept(file);
            wrong.get("animation_override").accept(file);
            wrong.get("animation_part").accept(file);
        }).save("wrong");
        LookImport.Result all = run("wrong", false);
        same("all at once", List.of("animation_override", "animation_part", "key_formula"), keys(all.problems()));
        check(all.problems().stream().map(Component::getString).anyMatch(text -> text.contains("\"idle\"") && text.contains("\"animated_crystal\"") && text.contains("second 4") && text.contains("math.sin(90)")), "the names are in it");
        check(!Files.exists(LookImport.packs()), "nothing is written");
        // An animation of a group that was deleted does no harm
        crystal(file -> first(file).getAsJsonObject("animators").add("gone", track(file).deepCopy())).save("fine");
        same("a group that is gone", List.of(), keys(run("fine", false).problems()));
        for (String key : said) check(Language.getInstance().has("tradescope.look.import." + key), "a text for " + key);
    }

    private static void reach() {
        LookImport.pictures = picture -> true;
        // 27 pixels to the left at second 2, while its corners turn around it
        crystal(file -> track(file).getAsJsonArray("keyframes").set(3, key("position", 2, "catmullrom", 27, 0, 0))).save("far");
        LookImport.Result far = run("far", false);
        same("too far", List.of("moves_beyond"), keys(far.problems()));
        String text = far.problems().getFirst().getString();
        check(text.contains("\"animated_crystal\"") && text.contains("+X") && text.matches(".*sticks out \\d(\\.\\d)? pixels .* at second [12](\\.\\d+)? of .*") && text.contains("\"idle\""), text);
        crystal(file -> track(file).getAsJsonArray("keyframes").set(3, key("position", 2, "catmullrom", 22, 0, 0))).save("near");
        same("a little is possible", List.of(), keys(run("near", false).problems()));
        // At rest already: said once, not again for the animation
        ImportTests.Model rest = crystal(null);
        rest.cube("animated_crystal", "arm", 0, 0, 40, 0, 40, 42, 2);
        rest.save("rest");
        check(keys(run("rest", false).problems()).contains("beyond.left"), "too far at rest");
        // Only notes: it still works
        crystal(file -> track(file).getAsJsonArray("keyframes").set(1, key("rotation", 4, "linear", 0, 350, 0))).save("jumps");
        LookImport.Result jumps = LookImport.run("jumps", net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("my_pack", "jumps"), false);
        same("jumps", List.of(), keys(jumps.problems()));
        same("jumps", List.of("jumps_loop"), keys(jumps.notes()));
        crystal(file -> {
            first(file).addProperty("name", "sometimes");
            track(file).getAsJsonArray("keyframes").set(4, key("position", 4, "catmullrom", 0, 1, 0));
        }).save("once");
        same("jumps", List.of("jumps_once"), keys(LookImport.run("once", net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("my_pack", "once"), false).notes()));
    }

    // ---------------------------------------------------------------- broken ones

    private static final List<JsonElement> STRANGE = List.of(JsonNull.INSTANCE, new JsonPrimitive("x"), new JsonPrimitive(""), new JsonPrimitive(-1), new JsonPrimitive(1e30), new JsonPrimitive(Double.MAX_VALUE), new JsonPrimitive(true), new JsonArray(), new JsonObject(),
        new JsonPrimitive("NaN"), new JsonPrimitive("Infinity"), new JsonPrimitive(0));

    /** Something else somewhere in it, or something is gone. */
    private static void damage(JsonElement json, SplittableRandom random) {
        while (true) {
            if (json.isJsonObject() && json.getAsJsonObject().size() > 0) {
                JsonObject object = json.getAsJsonObject();
                String name = List.copyOf(object.keySet()).get(random.nextInt(object.size()));
                JsonElement inner = object.get(name);
                if (inner.isJsonPrimitive() || inner.isJsonNull() || random.nextInt(8) == 0) {
                    if (random.nextInt(4) == 0) object.remove(name);
                    else object.add(name, STRANGE.get(random.nextInt(STRANGE.size())).deepCopy());
                    return;
                }
                json = inner;
            } else if (json.isJsonArray() && !json.getAsJsonArray().isEmpty()) {
                JsonArray array = json.getAsJsonArray();
                int at = random.nextInt(array.size());
                JsonElement inner = array.get(at);
                if (inner.isJsonPrimitive() || inner.isJsonNull() || random.nextInt(8) == 0) {
                    int what = random.nextInt(4);
                    if (what == 0) array.remove(at);
                    else if (what == 1) array.add(inner.deepCopy());
                    else array.set(at, STRANGE.get(random.nextInt(STRANGE.size())).deepCopy());
                    return;
                }
                json = inner;
            } else return;
        }
    }

    private static void finite(Motion motion, String what) {
        Pose pose = new Pose(motion);
        for (Motion.Animation animation : motion.animations().values()) for (double second : new double[] {-5, 0, 0.001, 0.7, 1.3, 2, 3.999, 4, 77.7, 1e9}) {
            pose.rest().add(animation, second).finish();
            for (double number : pose.places) check(Double.isFinite(number), what + " is nowhere at second " + second);
        }
    }

    private static void brokenModels() {
        LookImport.pictures = picture -> true;
        SplittableRandom random = new SplittableRandom(Long.getLong("tradescope.seed", System.nanoTime()));
        int fine = 0, refused = 0;
        for (int i = 0; i < 600; i++) {
            ImportTests.Model model = crystal(null);
            for (int times = random.nextInt(1, 4); times > 0; times--) damage(random.nextInt(4) == 0 ? model.file.getAsJsonArray("groups") : model.file.getAsJsonArray("animations"), random);
            String text = model.file.toString();
            model.save("broken");
            LookImport.Result result;
            try {
                result = run("broken", true);
            } catch (RuntimeException e) {
                throw new IllegalStateException("not a word but a crash: " + text, e);
            }
            if (!result.problems().isEmpty()) {
                refused++;
                continue;
            }
            fine++;
            JsonObject look = json(result.pack().resolve("assets/my_pack/tradescope/stalls/look_1.json"));
            if (look.has("moving")) finite(motion(look), text);
        }
        check(fine > 20 && refused > 100, fine + " were fine and " + refused + " were not");
        TestMod.LOG.info("[INFO] {} damaged models: {} still work, {} are refused with a word", fine + refused, fine, refused);
    }

    private static void brokenFiles() {
        SplittableRandom random = new SplittableRandom(Long.getLong("tradescope.seed", System.nanoTime()));
        JsonObject file = resource(LookImport.class, "/assets/tradescope/tradescope/stalls/end_5.json");
        int fine = 0;
        for (int i = 0; i < 2000; i++) {
            JsonArray animations = file.getAsJsonArray("animations").deepCopy();
            for (int times = random.nextInt(1, 4); times > 0; times--) damage(animations, random);
            Motion motion = Motion.parts(file.getAsJsonArray("moving"));
            try {
                motion = motion.with(animations);
                fine++;
            } catch (RuntimeException e) { // this is what the stall in the game expects: it stands still then
                continue;
            }
            finite(motion, animations.toString());
        }
        TestMod.LOG.info("[INFO] 2000 damaged files, {} still work", fine);
    }

    // ---------------------------------------------------------------- the clock

    private static void clock() {
        Motion dragon = stall("end_5");
        double idleLength = dragon.animation(Motion.IDLE).length(), length = dragon.animation(Motion.SOMETIMES).length();
        // Near: "sometimes" comes after 8 to 20 seconds, again and again, and "idle" never stops
        List<Double> pauses = new ArrayList<>();
        MotionClock clock = new MotionClock(dragon, MotionClock.Pause.USUAL, 0.5, new SplittableRandom(5));
        check(Math.abs(clock.idle() - idleLength / 2) < 1e-9, "it begins in the middle");
        double pause = 0, running = 0;
        for (int i = 0; i < 60 * 600; i++) {
            clock.tick(i / 60.0, true);
            if (clock.sometimes() >= 0) {
                if (running == 0 && i > 0) pauses.add(pause);
                running += 1 / 60.0;
                pause = 0;
            } else {
                if (running > 0) check(Math.abs(running - length) < 0.05, "it takes " + running + " seconds");
                running = 0;
                pause += 1 / 60.0;
            }
        }
        check(pauses.size() > 25, pauses.size() + " times in 10 minutes");
        for (double one : pauses) check(one > 7.9 && one < 20.1, "a pause of " + one);
        check(pauses.stream().mapToLong(Math::round).distinct().count() > 6, "they are all different: " + pauses);
        double wanted = (idleLength / 2 + (60 * 600 - 1) / 60.0) % idleLength;
        check(Math.abs(clock.idle() - wanted) < 0.01, "idle is at " + clock.idle() + " instead of " + wanted);

        // Far away: idle stops at once, a beat that has begun goes on to its end, and nothing new begins
        MotionClock far = new MotionClock(dragon, new MotionClock.Pause(1, 1), 0, new SplittableRandom(5));
        double now = 0;
        while (far.sometimes() < 0.5) far.tick(now += 0.05, true);
        double idle = far.idle();
        for (int i = 0; i < 200; i++) far.tick(now += 0.05, false);
        check(far.idle() == idle, "idle stands");
        check(far.sometimes() < 0, "the beat is over");
        for (int i = 0; i < 400; i++) far.tick(now += 0.05, false);
        check(far.sometimes() < 0, "nothing new far away");
        // Nobody has looked for an hour: it goes on where it was
        far.tick(now += 3600, true);
        check(far.idle() - idle <= 0.1 + 1e-9, "no jump");
        // The clock of the game stands or goes back a little: so does the stall
        idle = far.idle();
        far.tick(now, true);
        far.tick(now - 0.04, true);
        check(far.idle() == idle, "it never goes back");

        // Three beside each other, and many on a market: nothing in step
        Set<Long> starts = new HashSet<>();
        for (int x = 0; x < 20; x++) starts.add(Math.round(new SplittableRandom(new net.minecraft.core.BlockPos(x * 3, 64, 0).asLong()).nextDouble() * 50));
        check(starts.size() > 12, "too many begin at the same place: " + starts);
        for (double[] bad : new double[][] {{-1, 3}, {5, 3}, {0, 99999}, {Double.NaN, 3}}) {
            boolean refused = false;
            try {
                new MotionClock.Pause(bad[0], bad[1]);
            } catch (IllegalArgumentException e) {
                refused = true;
            }
            check(refused, "a pause of " + bad[0] + " to " + bad[1]);
        }
        // Without one of the two, and without both
        for (String gone : new String[] {Motion.IDLE, Motion.SOMETIMES, ""}) {
            JsonObject file = resource(LookImport.class, "/assets/tradescope/tradescope/stalls/end_5.json");
            JsonArray left = new JsonArray();
            for (JsonElement one : file.getAsJsonArray("animations")) if (!gone.isEmpty() && !one.getAsJsonObject().get("name").getAsString().equals(gone)) left.add(one);
            Motion motion = Motion.parts(file.getAsJsonArray("moving")).with(left);
            MotionClock single = new MotionClock(motion, new MotionClock.Pause(0, 0), 0.3, new SplittableRandom(1));
            for (int i = 0; i < 300; i++) {
                single.tick(i / 20.0, i % 100 < 50);
                single.pose(new Pose(motion));
            }
        }
    }

    private static void nothing() {
        JsonObject file = JsonParser.parseString("{\"moving\":[{\"name\":\"a\",\"pivot\":[0,8,0],\"rotation\":[0,0,0],\"parts\":[{\"name\":\"b\",\"pivot\":[0,9,0],\"rotation\":[0,0,0]}]}],"
            + "\"animations\":[{\"name\":\"idle\",\"loop\":true,\"length\":2,\"parts\":{\"a\":{\"scale\":[{\"time\":0,\"value\":[1,1,1],\"curve\":\"step\"},{\"time\":1,\"value\":[0,0,0],\"curve\":\"step\"}]}}}]}").getAsJsonObject();
        Motion motion = motion(file);
        for (int part = 0; part < 2; part++) {
            check(Math.abs(com.drehverschluss.tradescope.look.motion.Places.volume(new Pose(motion).rest().add(motion.animation(Motion.IDLE), 0.5).finish().places, part * 12) - 1) < 1e-9, "there at first");
            same("then as large as nothing, also what is in it", 0.0, Math.abs(com.drehverschluss.tradescope.look.motion.Places.volume(new Pose(motion).rest().add(motion.animation(Motion.IDLE), 1.5).finish().places, part * 12)));
        }
        finite(motion, "nothing");
    }

    /** All other stalls have no such words in their files, so nothing about them has changed. */
    private static void onlyThere() {
        Map<String, Integer> found = new HashMap<>();
        for (String form : List.of("market", "gambler", "fisher", "farmer", "librarian", "butcher", "leatherworker", "cartographer", "cleric", "mason", "fletcher", "armorer", "shepherd", "weaponsmith", "toolsmith", "end", "nether", "wither")) for (int tier = 1; tier <= 5; tier++) {
            JsonObject file = resource(LookImport.class, "/assets/tradescope/tradescope/stalls/" + form + "_" + tier + ".json");
            if (file.has("moving") || file.has("animations")) found.put(form + "_" + tier, motion(file).animations().size());
        }
        same("stalls that move", Map.of("end_3", 1, "end_4", 1, "end_5", 2, "nether_3", 2, "nether_4", 2, "nether_5", 2, "wither_5", 2), found);
    }
}
