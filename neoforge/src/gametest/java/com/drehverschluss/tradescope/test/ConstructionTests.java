package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ImportTests.same;
import static com.drehverschluss.tradescope.test.Scene.check;

import com.drehverschluss.tradescope.skin.rebuild.Construction;
import com.drehverschluss.tradescope.skin.rebuild.Construction.Kind;
import com.drehverschluss.tradescope.skin.rebuild.Construction.Thing;
import com.drehverschluss.tradescope.stall.StallData;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/** L as well: how a stall turns from one model into the next one. It begins as exactly the old one and ends as exactly the new one, whatever the two are. */
final class ConstructionTests {
    private ConstructionTests() {}

    static void register() {
        TestList.add("l10_from_every_model_to_its_neighbors", scene -> neighbors());
        TestList.add("l10_the_same_model_builds_nothing", scene -> nothing());
        TestList.add("l10_from_the_bottom_to_the_top", scene -> order());
        TestList.add("l10_out_of_nothing_and_into_nothing", scene -> alone());
        TestList.add("l10_flames_and_figures", scene -> special());
    }

    /** Every model of Tradescope, by its name. */
    private static Map<String, List<Thing>> models() {
        Map<String, List<Thing>> models = new TreeMap<>();
        Set<String> mods = new TreeSet<>(ProfessionTests.mods());
        mods.add("tradescope");
        for (String mod : mods) {
            Path folder = net.neoforged.fml.ModList.get().getModFileById("tradescope").getFile().findResource("assets", mod, "tradescope", "stalls");
            try (Stream<Path> files = Files.list(folder)) {
                for (Path file : files.toList()) {
                    JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                    Map<String, String> pictures = new HashMap<>();
                    for (Map.Entry<String, JsonElement> one : json.getAsJsonObject("textures").entrySet()) pictures.put(one.getKey(), one.getValue().getAsString());
                    List<Thing> things = new ArrayList<>(Construction.things(json.getAsJsonArray("elements"), pictures));
                    if (json.has("moving")) for (int i = 0; i < json.getAsJsonArray("moving").size(); i++) things.add(new Thing(i, 60, Kind.GROUP));
                    models.put((mod.equals("tradescope") ? "" : mod + "_") + file.getFileName().toString().replace(".json", ""), things);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        same("models", 180, models.size());
        return models;
    }

    private static void neighbors() {
        Map<String, List<Thing>> models = models();
        int ways = 0;
        for (String name : models.keySet()) {
            int tier = name.charAt(name.length() - 1) - '0';
            for (int next : new int[] {tier - 1, tier + 1}) {
                if (next < 1 || next > StallData.TIERS) continue;
                way(name + " to " + next, models.get(name), models.get(name.substring(0, name.length() - 1) + next), true);
                ways++;
            }
        }
        same("ways", 288, ways);
        way("market to end", models.get("market_5"), models.get("end_5"), true);
        way("turned", models.get("nether_5"), models.get("nether_5"), false);
    }

    /** Whole at both ends and nothing else there, and on the way every size is sensible and comes to its end by itself. */
    private static void way(String name, List<Thing> old, List<Thing> now, boolean samePlace) {
        Construction plan = new Construction(old, now, samePlace, name.hashCode());
        check(!plan.changesNothing(), name + ": something is different");
        for (double time : new double[] {-1, 0}) is(name + " before", plan, old, now, time, 1, 0);
        for (double time : new double[] {Construction.LENGTH, 5}) is(name + " after", plan, old, now, time, 0, 1);
        for (int i = 0; i < old.size(); i++) if (plan.stays(false, i)) {
            long key = old.get(i).key();
            check(now.stream().anyMatch(thing -> thing.key() == key), name + ": what stays is in both");
        }
        for (double time = 0.001; time < Construction.LENGTH; time += 0.02) {
            for (int i = 0; i < old.size(); i++) {
                double size = plan.size(false, i, time);
                check(size >= 0 && size <= 1, name + ": an old thing has size " + size);
                if (plan.stays(false, i)) check(size == 0, name + ": what stays is drawn once, as a new thing");
            }
            for (int i = 0; i < now.size(); i++) {
                double size = plan.size(true, i, time);
                check(size >= 0 && size <= 1.2, name + ": a new thing has size " + size);
                if (plan.stays(true, i)) check(size == 1 && plan.lift(true, i, time) == 0, name + ": what stays does not move");
            }
        }
        // Nothing jumps with the last picture
        double end = Math.nextDown(Construction.LENGTH);
        for (int i = 0; i < now.size(); i++) check(Math.abs(plan.size(true, i, end) - 1) < 1e-6 && Math.abs(plan.lift(true, i, end)) < 1e-6, name + ": the last picture is " + plan.size(true, i, end));
        for (int i = 0; i < old.size(); i++) check(plan.size(false, i, end) == 0, name + ": something old is left");
    }

    private static void is(String name, Construction plan, List<Thing> old, List<Thing> now, double time, double oldSize, double newSize) {
        for (int i = 0; i < old.size(); i++) check(plan.size(false, i, time) == oldSize && plan.lift(false, i, time) == 0, name + ": old thing " + i);
        for (int i = 0; i < now.size(); i++) check(plan.size(true, i, time) == newSize && plan.lift(true, i, time) == 0, name + ": new thing " + i);
    }

    private static void nothing() {
        models().forEach((name, things) -> {
            check(new Construction(things, List.copyOf(things), true, 1).changesNothing(), name + " to itself changes nothing");
            check(!new Construction(things, things, false, 1).changesNothing(), name + " at another place is another stall");
        });
    }

    private static void order() {
        List<Thing> old = List.of(new Thing(1, 0, Kind.THING), new Thing(2, 40, Kind.THING), new Thing(3, 80, Kind.THING)), now = List.of(new Thing(4, 0, Kind.THING), new Thing(5, 40, Kind.THING), new Thing(6, 80, Kind.THING));
        for (int seed = 0; seed < 50; seed++) {
            Construction plan = new Construction(old, now, true, seed);
            check(plan.size(false, 0, 0.25) == 0 && plan.size(true, 0, 0.36) == 1, "the lowest things are done after a third");
            check(plan.size(false, 2, 0.6) == 1 && plan.size(true, 2, 0.7) == 0, "the highest ones have not begun by then");
            double most = 0;
            for (double time = 0; time < Construction.LENGTH; time += 0.005) most = Math.max(most, plan.size(true, 1, time));
            check(most > 1.05 && most < 1.2, "it gets a little too large: " + most);
        }
    }

    private static void alone() {
        List<Thing> market = models().get("market_3");
        way("out of nothing", List.of(), market, false);
        way("into nothing", market, List.of(), false);
    }

    private static void special() {
        List<Thing> old = List.of(new Thing(1, 70, Kind.FLAME), new Thing(2, 20, Kind.FIGURE)), now = List.of(new Thing(3, 5, Kind.FLAME), new Thing(4, 24, Kind.FIGURE), new Thing(5, 70, Kind.THING));
        Construction plan = new Construction(old, now, true, 1);
        check(plan.size(false, 0, 0.13) == 0, "old flames go out first");
        check(plan.size(true, 0, 0.8) == 0, "new flames come last");
        check(plan.size(false, 1, 0.001) == 0 && plan.size(true, 1, 0.001) == 1, "there always is exactly one figure");
        check(Construction.glide(0) == 0 && Construction.glide(0.5) == 1, "it comes to the new floor");
    }
}
