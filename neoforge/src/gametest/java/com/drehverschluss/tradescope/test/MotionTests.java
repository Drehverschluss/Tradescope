package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ImportTests.array;
import static com.drehverschluss.tradescope.test.ImportTests.clean;
import static com.drehverschluss.tradescope.test.ImportTests.json;
import static com.drehverschluss.tradescope.test.ImportTests.keys;
import static com.drehverschluss.tradescope.test.ImportTests.run;
import static com.drehverschluss.tradescope.test.ImportTests.same;
import static com.drehverschluss.tradescope.test.Scene.check;

import com.drehverschluss.tradescope.skin.model.SkinImport;
import com.drehverschluss.tradescope.skin.motion.Motion;
import com.drehverschluss.tradescope.skin.motion.MotionClock;
import com.drehverschluss.tradescope.skin.motion.Pose;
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
import net.minecraft.resources.ResourceLocation;

/** L as well: parts that move. They are where Blockbench shows them, whatever it cannot be is said in words, and nothing that is broken ever stops the game. */
final class MotionTests {
    private static final String MODEL = "com.drehverschluss.tradescope.skin.model.";

    private MotionTests() {}

    static void register() {
        TestList.add("l7_same_places_as_in_blockbench", scene -> values());
        TestList.add("l7_many_parts_and_all_curves", scene -> many());
        TestList.add("l9_eye_and_normals", scene -> eye());
        TestList.add("l11_speed_after_clicks", scene -> tempo());
        TestList.add("l11_the_same_with_few_and_many_pictures", scene -> pictures());
        TestList.add("l11_nobody_waits_for_sometimes", scene -> fades());
        TestList.add("l11_a_gust_slows_down_too", scene -> gust());
        TestList.add("l11_whoever_comes_later", scene -> later());
        TestList.add("l8_a_model_that_moves", clean(scene -> moves()));
        TestList.add("l8_parts_to_click", clean(scene -> clicks()));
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
        return motion(resource(SkinImport.class, "/assets/tradescope/tradescope/stalls/" + name + ".json"));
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

    /** 27 groups, every kind of curve and sizes of 0, and what somebody can click: several animations at once, each at a second of its own. */
    private static void many() {
        JsonObject values = resource(MotionTests.class, "/motion_values.json"), all = values.getAsJsonObject("clicked");
        double worst = 0;
        int count = 0;
        for (String name : all.keySet()) {
            Motion motion = stall(name);
            for (JsonElement one : all.getAsJsonArray(name)) {
                Pose pose = new Pose(motion).rest();
                one.getAsJsonObject().getAsJsonObject("moment").entrySet().forEach(moment -> {
                    check(motion.animation(moment.getKey()) != null, name + " has no " + moment.getKey());
                    pose.add(motion.animation(moment.getKey()), moment.getValue().getAsDouble());
                });
                pose.finish();
                JsonObject wanted = one.getAsJsonObject().getAsJsonObject("places");
                for (String group : wanted.keySet()) {
                    worst = Math.max(worst, far(motion, pose, group, values.getAsJsonArray("point"), wanted.getAsJsonArray(group)));
                    count++;
                }
            }
        }
        check(count > 150, "only " + count + " places");
        TestMod.LOG.info("[INFO] {} places of parts to click, at most {} pixels away", count, worst);
    }

    // ---------------------------------------------------------------- parts somebody can click

    private static final MotionClock.Pause NEVER = new MotionClock.Pause(3600, 3600), AT_ONCE = new MotionClock.Pause(0, 0);

    private static String control(Motion motion) {
        same("parts to click", 1, motion.controls().size());
        return motion.controls().keySet().iterator().next();
    }

    /** With 60 pictures a second. The numbers come from the workshop of the models. */
    private static void tempo() {
        JsonObject all = resource(MotionTests.class, "/motion_values.json").getAsJsonObject("tempo");
        double worst = 0;
        for (String name : all.keySet()) {
            Motion motion = stall(name);
            String control = control(motion);
            MotionClock clock = new MotionClock(motion, NEVER, 0, new SplittableRandom(1));
            JsonArray clicks = all.getAsJsonObject(name).getAsJsonArray("clicks"), run = all.getAsJsonObject(name).getAsJsonArray("run");
            boolean on = motion.controls().get(control).isSwitch();
            int next = 0;
            for (int i = 0; i <= 60 * 12; i++) {
                clock.tick(i / 60.0, true);
                if (next < clicks.size() && i >= clicks.get(next).getAsDouble() * 60) {
                    clock.click(control, !(on && motion.controls().get(control).isSwitch()), 0);
                    on = !on;
                    next++;
                }
                if (i % 60 != 0) continue;
                double far = Math.abs(clock.run(control) - run.get(i / 60).getAsDouble());
                worst = Math.max(worst, far);
                check(far <= 0.03, name + ": after " + i / 60 + " seconds it is at " + clock.run(control) + " instead of " + run.get(i / 60));
            }
        }
        TestMod.LOG.info("[INFO] clocks after clicks, at most {} seconds off", worst);
    }

    private static void pictures() {
        Motion motion = stall("create_3");
        List<Double> ends = new ArrayList<>();
        for (int pictures : new int[] {1, 7, 20, 60, 500}) {
            MotionClock clock = new MotionClock(motion, NEVER, 0, new SplittableRandom(1));
            for (int second = 0; second <= 10; second++) for (int i = 0; i < pictures; i++) {
                clock.tick(second + i / (double) pictures, true);
                if (i == 0 && (second == 1 || second == 5)) clock.click("schieber", second == 5, 0);
            }
            clock.tick(11, true);
            ends.add(clock.run("schieber"));
        }
        for (double end : ends) check(Math.abs(end - ends.getFirst()) < 1e-6, "it depends on the pictures: " + ends);
        // Clicked in the middle of slowing down: it goes on from there, and never jumps
        MotionClock clock = new MotionClock(motion, NEVER, 0, new SplittableRandom(1));
        double before = 0, tempo = 1;
        for (int i = 0; i < 1200; i++) {
            clock.tick(i / 100.0, true);
            if (i == 100 || i == 270 || i == 300) clock.click("schieber", i == 270, 0);
            check(clock.run("schieber") >= before && clock.run("schieber") - before <= 0.0101, "it jumps from " + before + " to " + clock.run("schieber"));
            check(Math.abs(clock.tempo("schieber") - tempo) < 0.02, "the speed jumps from " + tempo + " to " + clock.tempo("schieber"));
            before = clock.run("schieber");
            tempo = clock.tempo("schieber");
        }
        same("it stands", 0.0, tempo);
    }

    private static double[] places(Motion motion, MotionClock clock) {
        Pose pose = new Pose(motion);
        clock.pose(pose);
        return pose.places.clone();
    }

    /** How far a point beside a group moves from one picture to the next, at most. */
    private static double step(Motion motion, double[] a, double[] b, String group) {
        int part = 0;
        while (!motion.parts.get(part).name().equals(group)) part++;
        double far = 0;
        double[] pivot = new Pose(motion).pivot(part);
        for (double[] point : new double[][] {{pivot[0] + 2, pivot[1], pivot[2]}, {pivot[0], pivot[1] + 2, pivot[2]}}) {
            double[] one = com.drehverschluss.tradescope.skin.motion.Places.of(a, part * 12, point[0], point[1], point[2]), other = com.drehverschluss.tradescope.skin.motion.Places.of(b, part * 12, point[0], point[1], point[2]);
            for (int axis = 0; axis < 3; axis++) far = Math.max(far, Math.abs(one[axis] - other[axis]));
        }
        return far;
    }

    /** The whistle of the largest stall blows by itself now and then. A click in the middle of that begins at once, and nothing jumps. */
    private static void fades() {
        Motion motion = stall("create_5");
        MotionClock clock = new MotionClock(motion, new MotionClock.Pause(1, 1), 0, new SplittableRandom(1));
        double now = 0;
        while (clock.sometimes() < 1.25) clock.tick(now += 0.01, true); // the hand of the gauge is in the red
        double[] before = places(motion, clock);
        clock.click("pfeife", true, 0);
        check(step(motion, before, places(motion, clock), "bewegt_zeiger") < 1e-6, "the click itself changes nothing");
        for (int i = 0; i < 30; i++) {
            clock.tick(now += 0.01, true);
            double[] next = places(motion, clock);
            double far = step(motion, before, next, "bewegt_zeiger");
            check(far < 0.35, "the hand jumps by " + far);
            before = next;
        }
        check(clock.sometimes() < 0, "it has made room after a quarter of a second");
        Pose only = new Pose(motion).rest().add(motion.animation(Motion.IDLE), clock.idle()).add(motion.animation("pfeife_on"), 0.3).finish();
        check(step(motion, before, only.places, "bewegt_zeiger") < 0.02, "it runs as if it had begun with the click");
        // It takes 3.4 seconds, and by itself nothing comes in between
        for (int i = 30; i < 340; i++) {
            clock.tick(now += 0.01, true);
            check(clock.sometimes() < 0, "it blows twice at the same time");
        }
        for (int i = 0; i < 150; i++) clock.tick(now += 0.01, true);
        check(clock.sometimes() >= 0, "then it blows by itself again");
    }

    /** Three times around in four seconds: with the brake it slows down together with the sails, and never turns back. */
    private static void gust() {
        Motion motion = stall("create_2");
        MotionClock clock = new MotionClock(motion, AT_ONCE, 0, new SplittableRandom(1));
        double now = 0;
        for (int i = 0; i < 200; i++) clock.tick(now += 0.01, true);
        double[] before = places(motion, clock);
        clock.click("bremse", false, 0);
        double last = 99;
        for (int i = 0; i < 300; i++) {
            clock.tick(now += 0.01, true);
            double[] next = places(motion, clock);
            last = step(motion, before, next, "bewegt_windrad");
            check(last < 0.35, "the sails jump by " + last);
            before = next;
        }
        same("the sails stand", 0.0, last);
        clock.click("bremse", true, 0);
        for (int i = 0; i < 300; i++) clock.tick(now += 0.01, true);
        check(step(motion, before, places(motion, clock), "bewegt_windrad") > 0.01, "they turn again");
    }

    /** Nobody who joins sees or hears how something was switched off before. */
    private static void later() {
        Motion motion = stall("create_3");
        MotionClock off = new MotionClock(motion, NEVER, 0.3, new SplittableRandom(1), name -> false), seen = new MotionClock(motion, NEVER, 0.3, new SplittableRandom(1));
        same("it stands", 0.0, off.tempo("schieber"));
        Pose still = new Pose(motion), end = new Pose(motion).rest().add(motion.animation("schieber_off"), 99).finish();
        off.still(still);
        for (int i = 0; i < still.places.length; i++) check(Math.abs(still.places[i] - end.places[i]) < 1e-9, "without any movement it is off as well");
        double run = off.run("schieber");
        for (int i = 0; i < 100; i++) off.tick(i / 10.0, true);
        same("it stays there", run, off.run("schieber"));
        seen.tick(0, true);
        seen.click("schieber", false, 0);
        for (int i = 0; i < 100; i++) seen.tick(i / 10.0, true);
        check(step(motion, places(motion, off), places(motion, seen), "bewegt_schieber") < 1e-6, "whoever has seen it sees the same in the end");
        // Far away it is just as it is, and somebody who comes in the middle sees the rest
        seen.jump("schieber", true);
        same("at once", 1.0, seen.tempo("schieber"));
        MotionClock middle = new MotionClock(motion, NEVER, 0, new SplittableRandom(1)), whole = new MotionClock(motion, NEVER, 0, new SplittableRandom(1));
        whole.click("schieber", false, 0);
        whole.tick(0, false);
        whole.tick(1.4, false);
        middle.click("schieber", false, 1.4);
        check(step(motion, places(motion, whole), places(motion, middle), "bewegt_schieber") < 1e-9 && Math.abs(whole.tempo("schieber") - middle.tempo("schieber")) < 1e-9, "in the middle of it");
        same("the crank stands at first", 0.0, new MotionClock(stall("create_1"), NEVER, 0.7, new SplittableRandom(1)).tempo("kurbel"));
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
        if (change == null) return model;
        model.tree();
        change.accept(model.file);
        return model;
    }

    private static void moves() {
        SkinImport.pictures = picture -> true;
        crystal(null).save("crystal");
        SkinImport.Result result = run("crystal", false);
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
        SkinImport.Result second = SkinImport.run("still", net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("my_pack", "still"), false);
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

    private static JsonObject effect(String channel, double time, String... said) {
        JsonObject key = new JsonObject();
        JsonArray points = new JsonArray();
        for (String one : said) {
            JsonObject point = new JsonObject();
            point.addProperty(channel.equals("timeline") ? "script" : "effect", one);
            points.add(point);
        }
        key.addProperty("channel", channel);
        key.add("data_points", points);
        key.addProperty("time", time);
        key.addProperty("interpolation", "linear");
        return key;
    }

    private static JsonObject withEffects(JsonObject animation, JsonObject... keys) {
        JsonObject effects = new JsonObject();
        JsonArray frames = new JsonArray();
        for (JsonObject key : keys) frames.add(key);
        effects.addProperty("name", "Effects");
        effects.addProperty("type", "effect");
        effects.add("keyframes", frames);
        animation.getAsJsonObject("animators").add("effects", effects);
        return animation;
    }

    private static JsonObject group(JsonObject file, String name) {
        for (JsonElement node : file.getAsJsonArray("outliner")) if (node.getAsJsonObject().get("name").getAsString().equals(name)) return node.getAsJsonObject();
        throw new IllegalStateException("no group " + name);
    }

    private static List<JsonObject> turn(double to) {
        return List.of(key("rotation", 0, "linear", 0, to == 0 ? 90 : 0, 0), key("rotation", 1.5, "linear", 0, to, 0));
    }

    /** The crystal is a switch: it turns until somebody clicks it. English and German names may stand beside each other. */
    private static void clickable(JsonObject file, double... box) {
        JsonObject cube = file.getAsJsonArray("elements").get(0).getAsJsonObject().deepCopy(), node = new JsonObject();
        JsonArray children = new JsonArray(), animations = file.getAsJsonArray("animations");
        cube.addProperty("uuid", "place");
        cube.add("from", array(box[0], box[1], box[2]));
        cube.add("to", array(box[3], box[4], box[5]));
        cube.remove("rotation");
        cube.remove("origin");
        cube.getAsJsonObject("faces").entrySet().forEach(face -> face.getValue().getAsJsonObject().add("texture", JsonNull.INSTANCE));
        file.getAsJsonArray("elements").add(cube);
        children.add("place");
        node.addProperty("name", "click_crystal");
        node.addProperty("uuid", "group-click");
        node.add("children", children);
        file.getAsJsonArray("outliner").add(node);
        first(file).addProperty("name", "crystal_run");
        animations.add(withEffects(animation("crystal_an", 1.5, Map.of("group-animated_crystal", turn(0))), effect("timeline", 0.5, "v.dauer=2 ;\nv.tempo = 1"), effect("sound", 1, "minecraft:block.lever.click"), effect("sound", 1, "create:whistle_train", "block.bell.use")));
        animations.add(withEffects(animation("crystal_off", 1.5, Map.of("group-animated_crystal", turn(90))), effect("timeline", 0, "v.tempo = 0; v.dauer = .5;")));
    }

    private static void clickable(Map<String, Consumer<JsonObject>> wrong) {
        Consumer<JsonObject> fine = file -> clickable(file, -4, 38, -4, 4, 46, 4);
        wrong.put("click_alone", file -> { fine.accept(file); while (file.getAsJsonArray("animations").size() > 0) file.getAsJsonArray("animations").remove(0); });
        wrong.put("click_missing", file -> { fine.accept(file); file.getAsJsonArray("outliner").remove(file.getAsJsonArray("outliner").size() - 1); });
        wrong.put("off_without_on", file -> { fine.accept(file); file.getAsJsonArray("animations").remove(1); });
        wrong.put("click_name", file -> { fine.accept(file); JsonObject second = group(file, "click_crystal").deepCopy(); second.addProperty("name", "klick_"); file.getAsJsonArray("outliner").add(second); });
        wrong.put("click_empty", file -> { fine.accept(file); group(file, "click_crystal").add("children", new JsonArray()); });
        wrong.put("group_turned", file -> { fine.accept(file); group(file, "click_crystal").add("rotation", array(0, 45, 0)); });
        wrong.put("click_turned", file -> { fine.accept(file); file.getAsJsonArray("elements").get(3).getAsJsonObject().add("rotation", array(0, 45, 0)); });
        wrong.put("click_beyond", file -> clickable(file, -4, 38, -4, 24.5, 46, 4));
        wrong.put("click_beyond 2", file -> clickable(file, -4, 38, -16.01, 4, 46, 4));
        wrong.put("click_moves", file -> { fine.accept(file); JsonObject inner = group(file, "click_crystal"); file.getAsJsonArray("outliner").remove(inner); group(file, "animated_crystal").getAsJsonArray("children").add(inner); });
        int number = 0;
        for (String command : new String[] {"", "v.tempo = 1;", "v.tempo = 1; v.dauer = -1;", "v.tempo = math.sin(3); v.dauer = 1;", "v.tempo = 1; v.dauer = 1; v.other = 2;", "v.tempo = 1; v.tempo = 2; v.dauer = 1;", "query.anim_time", "v.tempo = 1; v.dauer = 99999;"})
            wrong.put("effect_command " + number++, file -> { fine.accept(file); withEffects(file.getAsJsonArray("animations").get(1).getAsJsonObject(), effect("timeline", 1, command)); });
        for (String sound : new String[] {"", "Lever Click", "a:b:c", "minecraft:"}) wrong.put("effect_sound " + number++, file -> { fine.accept(file); withEffects(file.getAsJsonArray("animations").get(1).getAsJsonObject(), effect("sound", 1, sound)); });
        wrong.put("effect_other", file -> { fine.accept(file); withEffects(file.getAsJsonArray("animations").get(1).getAsJsonObject(), effect("particle", 1, "minecraft:flame")); });
        wrong.put("animation_effects 2", file -> { fine.accept(file); withEffects(first(file), effect("sound", 1, "minecraft:block.lever.click")); });
        wrong.put("animation_twice 2", file -> { fine.accept(file); JsonObject again = file.getAsJsonArray("animations").get(1).getAsJsonObject().deepCopy(); again.addProperty("name", "crystal_on"); file.getAsJsonArray("animations").add(again); });
    }

    /** As the guide says it: what comes out is what the game needs, and it can be played. */
    private static void clicks() {
        SkinImport.pictures = picture -> true;
        crystal(file -> {
            clickable(file, -4, 38, -4, 4, 46, 4);
            for (JsonObject texture : List.of(new ImportTests.Model().picture("pond", "", 10, 40), new ImportTests.Model().picture("fall", "", 32, 64))) { // four frames of 10 x 10 and two of 32 x 32
                if (texture.get("name").getAsString().startsWith("pond")) texture.addProperty("frame_time", 3);
                file.getAsJsonArray("textures").add(texture);
            }
            file.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces").getAsJsonObject("up").addProperty("texture", 2);
            file.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces").getAsJsonObject("north").addProperty("texture", 3);
        }).save("clicks");
        SkinImport.Result result = run("clicks", false);
        same("problems", List.of(), keys(result.problems()));
        same("notes", List.of(), keys(result.notes()));
        JsonObject look = json(result.pack().resolve("assets/my_pack/tradescope/stalls/look_1.json")), form = json(result.pack().resolve("data/my_pack/tradescope/stall_form/look.json"));
        same("only the counter is in the chunk", 1, look.getAsJsonArray("elements").size());
        same("no mod is needed", false, look.has("requires") || form.has("requires"));
        same("what the server knows", JsonParser.parseString("{\"crystal\":{\"boxes\":[[-4,38,-4,4,46,4]],\"on\":1.5,\"off\":1.5,\"moves\":true}}"), form.getAsJsonArray("tiers").get(0).getAsJsonObject().get("controls"));
        for (JsonElement box : form.getAsJsonArray("tiers").get(0).getAsJsonObject().getAsJsonArray("boxes")) check(box.getAsJsonArray().get(4).getAsDouble() <= 14, "somebody bumps into it: " + box);
        Motion.Control control = motion(look).controls().get("crystal");
        check(control.isSwitch() && control.run().loop() && !control.off().loop(), "a switch");
        same("the speed", List.of(new Motion.Tempo(0.5, 1, 2)), control.on().tempo());
        same("two sounds in the same second", List.of("minecraft:block.lever.click", "create:whistle_train", "minecraft:block.bell.use"), control.on().sounds().stream().map(sound -> sound.sound().toString()).toList());
        for (String[] picture : new String[][] {{"pond", "3", "16", "64"}, {"fall", "1", "32", "64"}}) {
            Path file = result.pack().resolve("assets/my_pack/textures/block/stall/look/" + picture[0] + ".png");
            same(picture[0], Integer.parseInt(picture[1]), json(Path.of(file + ".mcmeta")).getAsJsonObject("animation").get("frametime").getAsInt());
            try {
                var image = javax.imageio.ImageIO.read(file.toFile());
                same(picture[0], picture[2] + " x " + picture[3], image.getWidth() + " x " + image.getHeight());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        // A picture of a mod: the skin needs it
        SkinImport.mods = mod -> mod.equals("gears");
        crystal(file -> file.getAsJsonArray("textures").add(new ImportTests.Model().picture("cog", "C:/x/assets/gears/textures/block/cog.png", 16, 16))).save("mod");
        ImportTests.Model model = crystal(null);
        model.picture("cog", "C:/x/assets/gears/textures/block/cog.png", 16, 16);
        model.cube("roof", "cog", 2, -4, 60, -4, 4, 62, 4);
        model.save("mod");
        SkinImport.Result mod = SkinImport.run("mod", net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("my_pack", "mod"), false);
        same("problems", List.of(), keys(mod.problems()));
        for (String path : new String[] {"assets/my_pack/tradescope/stalls/mod_1.json", "data/my_pack/tradescope/stall_form/mod.json", "data/my_pack/tradescope/stall_skins/mod.json"}) same(path, "[\"gears\"]", "" + json(mod.pack().resolve(path)).get("requires"));
        check(!Files.exists(mod.pack().resolve("assets/my_pack/textures/block/stall/mod/cog.png")), "the picture of the mod is in the pack");
    }

    /** One mistake each, and only this one is named. */
    private static void messages() {
        SkinImport.pictures = picture -> true;
        Map<String, Consumer<JsonObject>> wrong = new java.util.LinkedHashMap<>();
        wrong.put("old_format", file -> file.getAsJsonObject("meta").addProperty("format_version", "4.10"));
        wrong.put("animation_name", file -> first(file).addProperty("name", "spin"));
        for (String nothing : new String[] {"klick_rad", "click_wheel", "_an", "_off"}) wrong.put("animation_name " + nothing, file -> first(file).addProperty("name", nothing));
        for (String part : new String[] {"rad_lauf", "rad_an", "rad_zwischendurch", "wheel_run", "wheel_on", "wheel_sometimes"}) wrong.put("click_missing " + part, file -> first(file).addProperty("name", part));
        clickable(wrong);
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
            SkinImport.Result result = run("wrong", false);
            same(name, List.of(name.split(" ")[0]), keys(result.problems()).stream().distinct().toList());
            said.add(name.split(" ")[0]);
            String text = result.problems().getFirst().getString();
            check(!text.contains("tradescope.skin") && !text.contains("%"), "there is no text for " + name + ": " + text);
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
        SkinImport.Result all = run("wrong", false);
        same("all at once", List.of("animation_override", "animation_part", "key_formula"), keys(all.problems()));
        check(all.problems().stream().map(Component::getString).anyMatch(text -> text.contains("\"idle\"") && text.contains("\"animated_crystal\"") && text.contains("second 4") && text.contains("math.sin(90)")), "the names are in it");
        check(!Files.exists(SkinImport.packs()), "nothing is written");
        // An animation of a group that was deleted does no harm
        crystal(file -> first(file).getAsJsonObject("animators").add("gone", track(file).deepCopy())).save("fine");
        same("a group that is gone", List.of(), keys(run("fine", false).problems()));
        for (String key : said) check(Language.getInstance().has("tradescope.skin.import." + key), "a text for " + key);
    }

    private static void reach() {
        SkinImport.pictures = picture -> true;
        // 27 pixels to the left at second 2, while its corners turn around it
        crystal(file -> track(file).getAsJsonArray("keyframes").set(3, key("position", 2, "catmullrom", 27, 0, 0))).save("far");
        SkinImport.Result far = run("far", false);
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
        SkinImport.Result jumps = SkinImport.run("jumps", net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("my_pack", "jumps"), false);
        same("jumps", List.of(), keys(jumps.problems()));
        same("jumps", List.of("jumps_loop"), keys(jumps.notes()));
        crystal(file -> {
            first(file).addProperty("name", "sometimes");
            track(file).getAsJsonArray("keyframes").set(4, key("position", 4, "catmullrom", 0, 1, 0));
        }).save("once");
        same("jumps", List.of("jumps_once"), keys(SkinImport.run("once", net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("my_pack", "once"), false).notes()));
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

    /** With everything somebody can click. */
    private static ImportTests.Model broken() {
        ImportTests.Model model = crystal(null);
        model.cube("click_crystal", "place", 0, -4, 38, -4, 4, 46, 4);
        JsonArray animations = model.file.getAsJsonArray("animations");
        first(model.file).addProperty("name", "crystal_run");
        animations.add(withEffects(animation("crystal_on", 1.5, Map.of("group-animated_crystal", turn(0))), effect("timeline", 0.5, "v.tempo = 1; v.dauer = 2;"), effect("sound", 1, "minecraft:block.lever.click")));
        animations.add(withEffects(animation("crystal_off", 1.5, Map.of("group-animated_crystal", turn(90))), effect("timeline", 0, "v.tempo = 0; v.dauer = .5;")));
        return model;
    }

    private static void brokenModels() {
        SkinImport.pictures = picture -> true;
        SplittableRandom random = new SplittableRandom(Long.getLong("tradescope.seed", System.nanoTime()));
        int fine = 0, refused = 0;
        for (int i = 0; i < 600; i++) {
            ImportTests.Model model = random.nextInt(3) == 0 ? broken() : crystal(null);
            for (int times = random.nextInt(1, 4); times > 0; times--) damage(random.nextInt(4) == 0 ? model.file.getAsJsonArray("groups") : model.file.getAsJsonArray("animations"), random);
            String text = model.file.toString();
            model.save("broken");
            SkinImport.Result result;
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
        JsonObject[] files = {resource(SkinImport.class, "/assets/tradescope/tradescope/stalls/end_5.json"), resource(SkinImport.class, "/assets/tradescope/tradescope/stalls/create_3.json")};
        int fine = 0;
        for (int i = 0; i < 2000; i++) {
            JsonObject file = files[i % 2];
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
            for (String control : motion.controls().keySet()) { // and clicked again and again
                MotionClock clock = new MotionClock(motion, AT_ONCE, 0.5, random, name -> random.nextBoolean());
                Pose pose = new Pose(motion);
                for (int k = 0; k < 60; k++) {
                    clock.tick(k * 0.3, k % 7 != 0);
                    if (k % 5 == 0) clock.click(control, random.nextBoolean(), random.nextDouble());
                    clock.pose(pose);
                    for (double number : pose.places) if (!Double.isFinite(number)) check(false, "nowhere after a click: " + animations);
                }
            }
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
            JsonObject file = resource(SkinImport.class, "/assets/tradescope/tradescope/stalls/end_5.json");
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

    /** What decides which faces nobody can see: the eye seen from inside of a part, and where its faces look, also turned, stretched and mirrored. */
    private static void eye() {
        SplittableRandom random = new SplittableRandom(3);
        for (int i = 0; i < 500; i++) {
            double[] m = new double[12], eye = new double[3], normals = new double[9];
            for (int k = 0; k < 12; k++) m[k] = random.nextDouble(-2, 2) * (k % 4 == 3 ? 10 : 1);
            double volume = com.drehverschluss.tradescope.skin.motion.Places.volume(m, 0);
            if (Math.abs(volume) < 0.05) continue;
            double size = com.drehverschluss.tradescope.skin.motion.Places.origin(m, 0, eye);
            check(Math.abs(size - Math.cbrt(Math.abs(volume))) < 1e-9, "how large it is");
            for (double at : com.drehverschluss.tradescope.skin.motion.Places.of(m, 0, eye[0], eye[1], eye[2])) check(Math.abs(at) < 1e-6, "the eye is at " + at);
            com.drehverschluss.tradescope.skin.motion.Places.normals(m, 0, normals);
            for (int axis = 0; axis < 3; axis++) for (int other = 0; other < 3; other++) {
                double along = 0;
                for (int row = 0; row < 3; row++) along += normals[row * 3 + axis] * m[row * 4 + other];
                check(Math.abs(along - (axis == other ? volume : 0)) < 1e-9, "a face looks to its side");
            }
        }
    }

    private static void nothing() {
        JsonObject file = JsonParser.parseString("{\"moving\":[{\"name\":\"a\",\"pivot\":[0,8,0],\"rotation\":[0,0,0],\"parts\":[{\"name\":\"b\",\"pivot\":[0,9,0],\"rotation\":[0,0,0]}]}],"
            + "\"animations\":[{\"name\":\"idle\",\"loop\":true,\"length\":2,\"parts\":{\"a\":{\"scale\":[{\"time\":0,\"value\":[1,1,1],\"curve\":\"step\"},{\"time\":1,\"value\":[0,0,0],\"curve\":\"step\"}]}}}]}").getAsJsonObject();
        Motion motion = motion(file);
        for (int part = 0; part < 2; part++) {
            check(Math.abs(com.drehverschluss.tradescope.skin.motion.Places.volume(new Pose(motion).rest().add(motion.animation(Motion.IDLE), 0.5).finish().places, part * 12) - 1) < 1e-9, "there at first");
            same("then as large as nothing, also what is in it", 0.0, Math.abs(com.drehverschluss.tradescope.skin.motion.Places.volume(new Pose(motion).rest().add(motion.animation(Motion.IDLE), 1.5).finish().places, part * 12)));
        }
        finite(motion, "nothing");
    }

    /** All other stalls have no such words in their files, so nothing about them has changed. */
    private static void onlyThere() {
        Map<String, Integer> found = new HashMap<>();
        for (String form : List.of("market", "gambler", "fisher", "farmer", "librarian", "butcher", "leatherworker", "cartographer", "cleric", "mason", "fletcher", "armorer", "shepherd", "weaponsmith", "toolsmith", "end", "nether", "wither")) for (int tier = 1; tier <= 5; tier++) {
            JsonObject file = resource(SkinImport.class, "/assets/tradescope/tradescope/stalls/" + form + "_" + tier + ".json");
            if (file.has("moving") || file.has("animations")) found.put(form + "_" + tier, motion(file).animations().size());
        }
        for (ResourceLocation profession : ProfessionTests.LIGHTS.keySet()) for (int tier = 1; tier <= 5; tier++) {
            JsonObject file = resource(SkinImport.class, "/assets/" + profession.getNamespace() + "/tradescope/stalls/" + profession.getPath() + "_" + tier + ".json");
            if (file.has("moving") || file.has("animations")) found.put(profession + "_" + tier, 1);
        }
        same("stalls that move", new java.util.TreeMap<>(Map.of("end_3", 1, "end_4", 1, "end_5", 2, "nether_3", 2, "nether_4", 2, "nether_5", 2, "wither_5", 2)), new java.util.TreeMap<>(found));
        for (int tier = 1; tier <= 5; tier++) same("animations of create_" + tier, new int[] {3, 4, 3, 3, 3}[tier - 1], stall("create_" + tier).animations().size());
    }
}
