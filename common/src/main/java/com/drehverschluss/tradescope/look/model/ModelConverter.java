package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.look.Requires;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Click;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Cube;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Face;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Group;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Moving;
import com.drehverschluss.tradescope.look.model.BlockbenchModel.Picture;
import com.drehverschluss.tradescope.look.motion.Motion;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/** Makes the files of a stall out of a model that has passed all checks: the faces for the client, and what both sides have to know. */
final class ModelConverter {
    /** Pictures of the game that shine at night, and how bright they make their surroundings in the game. */
    static final Map<String, Integer> GLOW = Map.ofEntries(Map.entry("block/fire_0", 15), Map.entry("block/fire_1", 15), Map.entry("block/soul_fire_0", 10), Map.entry("block/soul_fire_1", 10), Map.entry("block/lava_still", 15),
        Map.entry("block/lava_flow", 15), Map.entry("block/magma", 3), Map.entry("block/nether_portal", 11), Map.entry("block/end_rod", 14), Map.entry("block/redstone_lamp_on", 15), Map.entry("block/shroomlight", 15),
        Map.entry("block/sea_lantern", 15), Map.entry("entity/enderman/enderman_eyes", 0), Map.entry("entity/slime/magmacube", 0));
    /** Of these only a part shines, so its name decides. The nether star does not light up its surroundings. */
    private static final Map<String, String> GLOW_NAMES = Map.of("entity/end_crystal/end_crystal", "kern", "block/beacon", "leuchtkern", "item/nether_star", "netherstern", "block/redstone_block", "fackelkopf");
    private static final Map<String, Integer> GLOW_NAMED = Map.of("entity/end_crystal/end_crystal", 12, "block/beacon", 15, "item/nether_star", 0, "block/redstone_block", 7);
    /** What every maker of a look can write behind the name of a part: _glow always shines, _night only while candles burn. A number behind it is the light it gives. */
    private static final Pattern GLOWS = Pattern.compile(".*_(glow|night)(?:_(\\d{1,2}))?");
    /** What a picture of the game shows while it does not shine. Of an own picture it is the one with this ending, if the model has it. */
    private static final Map<String, String> DARK = Map.of("block/redstone_lamp_on", "block/redstone_lamp");
    static final String DARK_END = "_off";
    private static final Set<String> FLAMES = Set.of("block/fire_0", "block/fire_1", "block/soul_fire_0", "block/soul_fire_1");
    private static final Map<String, String> SPARKS = new LinkedHashMap<>();

    static {
        SPARKS.put("block/fire_0", "flame");
        SPARKS.put("block/soul_fire_0", "soul_flame");
        SPARKS.put("block/end_rod", "end_rod");
        SPARKS.put("block/lava_flow", "lava");
    }

    /**
     * What several levels have in common.
     *
     * @param folder of the own pictures, @param pictures by their name in it, @param atlas pictures that are not in the atlas for blocks by themselves
     * @param frames how many ticks a frame is shown, for own pictures with several of them, @param mods those the pictures of others come from
     * @param cloths   drawings on a cloth of the game: by the name of the picture the cloth and how it looks. Only the drawing is taken along then
     */
    record Shared(ResourceLocation id, String folder, Map<String, BufferedImage> pictures, Map<ResourceLocation, JsonObject> atlas, Map<String, Integer> frames, Set<String> mods, Map<String, Map.Entry<String, BufferedImage>> cloths) {}

    /** @param look a file in tradescope/stalls, @param form one level of a file in tradescope/stall_form */
    record Level(JsonObject look, JsonObject form) {}

    private record Used(String key, double width, double height) {}

    /** @param level how bright it makes its surroundings, 0 for only itself, @param night only while candles burn */
    record Glow(int level, boolean night) {}

    private final BlockbenchModel model;
    private final Shared shared;
    private final List<Shapes3d.Somebody> who;
    private final Map<Integer, Used> known = new HashMap<>();
    private final TreeMap<String, String> textures = new TreeMap<>();
    private final Set<String> clear = new HashSet<>();
    /** By the names in the file: what shines shows the second picture while it does not. */
    private final TreeMap<String, String> dark = new TreeMap<>();
    private final TreeSet<String> mods = new TreeSet<>();

    private ModelConverter(BlockbenchModel model, Shared shared, List<Shapes3d.Somebody> who) {
        this.model = model;
        this.shared = shared;
        this.who = who;
    }

    static Level convert(BlockbenchModel model, Shared shared, List<Shapes3d.Somebody> who) {
        return new ModelConverter(model, shared, who).convert();
    }

    // ---------------------------------------------------------------- numbers

    static JsonPrimitive number(double value) {
        double rounded = new BigDecimal(value).setScale(5, RoundingMode.HALF_EVEN).doubleValue();
        return rounded == Math.rint(rounded) ? new JsonPrimitive((long) rounded) : new JsonPrimitive(rounded);
    }

    static JsonArray numbers(double... values) {
        JsonArray array = new JsonArray();
        for (double value : values) array.add(number(value));
        return array;
    }

    private static JsonArray boxes(List<double[]> boxes) {
        JsonArray array = new JsonArray();
        for (double[] box : boxes) array.add(numbers(box));
        return array;
    }

    private static double twoPlaces(double value) {
        return new BigDecimal(value).setScale(2, RoundingMode.HALF_EVEN).doubleValue();
    }

    // ---------------------------------------------------------------- what the parts are

    /** Where the figure stands: the middle of its body, and its feet. Null if there is none. */
    @Nullable
    static double[] keeper(BlockbenchModel model) {
        double[] place = null;
        for (Group group : model.groups) {
            String meaning = Groups.meaning(group.name());
            if (!meaning.equals(Groups.FIGURE) && !meaning.equals(Groups.OWN_FIGURE) || group.cubes().isEmpty()) continue;
            Cube body = group.cubes().stream().filter(cube -> cube.name().equals("koerper") || cube.name().equals("body")).findFirst().orElse(group.cubes().getFirst());
            place = new double[] {(body.from()[0] + body.to()[0]) / 2, group.cubes().stream().mapToDouble(cube -> cube.from()[1]).min().orElseThrow(), (body.from()[2] + body.to()[2]) / 2};
        }
        return place;
    }

    /** Everything nobody can stand in: also lamps, but no fire. */
    static List<Cube> hard(BlockbenchModel model) {
        List<Cube> hard = new ArrayList<>();
        for (Group group : model.groups) if (Groups.isDrawn(group.name()) && !isOwnFigure(group.name())) for (Cube cube : group.cubes()) if (cube.type().equals("cube") && !isFlame(model, cube)) hard.add(cube);
        for (Group group : model.groups) if (Groups.isLamp(group.name())) hard.addAll(group.cubes());
        return hard;
    }

    private static boolean isOwnFigure(String group) {
        return Groups.meaning(group).equals(Groups.OWN_FIGURE);
    }

    private static boolean isFlame(BlockbenchModel model, Cube cube) {
        String picture = model.gamePicture(cube);
        return Groups.meaning(cube.group()).equals(Groups.FIRE) || picture != null && FLAMES.contains(picture);
    }

    /** Null if it does not shine. */
    @Nullable
    static Glow glow(BlockbenchModel model, Cube cube) {
        String picture = model.gamePicture(cube);
        if (picture != null && GLOW_NAMES.containsKey(picture) && cube.name().equals(GLOW_NAMES.get(picture))) return new Glow(GLOW_NAMED.get(picture), false);
        if (picture != null && GLOW.containsKey(picture)) return new Glow(GLOW.get(picture), false);
        Matcher name = GLOWS.matcher(cube.name());
        if (name.matches()) return new Glow(name.group(2) == null ? 0 : Math.min(Integer.parseInt(name.group(2)), 15), name.group(1).equals("night"));
        return cube.shines() || Groups.meaning(cube.group()).equals(Groups.FIRE) ? new Glow(0, false) : null;
    }

    /** The own picture that is shown instead of this one while it does not shine, null if there is none. */
    @Nullable
    static Integer darkOf(BlockbenchModel model, Picture picture) {
        if (picture.game() != null) return null;
        for (int i = 0; i < model.pictures.size(); i++) if (model.pictures.get(i).game() == null && model.pictures.get(i).name().equals(picture.name() + DARK_END)) return i;
        return null;
    }

    private void shine(List<JsonObject> made, Cube cube, Glow glow) {
        for (JsonObject element : made) {
            element.addProperty("glow", true);
            if (glow.night) element.addProperty("night", true);
        }
        for (Face face : cube.faces().values()) {
            Picture picture = model.pictures.get(face.texture());
            Integer other = darkOf(model, picture);
            if (other != null) dark.put(texture(face.texture()).key, texture(other).key);
            else if (picture.game() != null && picture.game().getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) && DARK.containsKey(picture.game().getPath())) {
                String path = DARK.get(picture.game().getPath());
                dark.put(texture(face.texture()).key, key(path.substring(path.lastIndexOf('/') + 1), ResourceLocation.DEFAULT_NAMESPACE + ":" + path));
            }
        }
    }

    // ---------------------------------------------------------------- one level

    private Level convert() {
        List<Cube> drawn = new ArrayList<>(), solid = new ArrayList<>(), light = new ArrayList<>(), figure = new ArrayList<>(), shining = new ArrayList<>(), counter = new ArrayList<>(), posts = new ArrayList<>();
        double[] smoke = null;
        for (Group group : model.groups) {
            String meaning = Groups.meaning(group.name());
            if (meaning.equals(Groups.SMOKE) && !group.cubes().isEmpty()) {
                Cube lowest = group.cubes().stream().min(Comparator.comparingDouble(cube -> cube.from()[1])).orElseThrow();
                smoke = new double[] {(lowest.from()[0] + lowest.to()[0]) / 2, lowest.from()[1], (lowest.from()[2] + lowest.to()[2]) / 2};
            }
            if (!Groups.isDrawn(group.name())) continue;
            List<Cube> cubes = group.cubes().stream().filter(cube -> cube.type().equals("cube")).toList();
            drawn.addAll(cubes);
            if (meaning.equals(Groups.COUNTER)) counter.addAll(cubes);
            if (meaning.equals(Groups.POSTS)) posts.addAll(cubes);
            if (isOwnFigure(group.name())) {
                figure.addAll(cubes);
                continue;
            }
            List<Cube> there = cubes.stream().filter(cube -> !isFlame(model, cube)).toList();
            solid.addAll(there);
            if (Groups.isLoose(group.name())) light.addAll(Shapes3d.loose(there));
        }
        Set<Integer> open = Shapes3d.open(drawn);
        JsonArray elements = new JsonArray();
        for (Cube cube : drawn) {
            List<JsonObject> made = elements(cube);
            if (made.isEmpty()) continue;
            if (open.contains(cube.number())) made.addAll(insides(made.getFirst()));
            Glow glow = glow(model, cube);
            if (glow != null) shine(made, cube, glow);
            for (JsonObject element : made) {
                if (isOwnFigure(cube.group())) element.addProperty("figure", true);
                if (glow != null && isFlame(model, cube)) element.addProperty("flame", true);
                elements.add(element);
            }
            if (glow != null) shining.add(cube);
        }
        int standing = elements.size();
        JsonArray moving = new JsonArray();
        for (Moving group : model.moving) moving.add(moving(group, shining, elements));
        for (int i = 0; i < elements.size(); i++) {
            JsonObject element = elements.get(i).getAsJsonObject();
            if (element.getAsJsonObject("faces").entrySet().stream().map(face -> face.getValue().getAsJsonObject().get("texture").getAsString()).anyMatch(name -> clear.contains(name) || element.has("glow") && dark.containsKey(name) && clear.contains(dark.get(name)))) element.addProperty("cutout", true);
        }
        JsonObject look = new JsonObject(), names = new JsonObject();
        if (!mods.isEmpty()) look.add(Requires.WORD, words(mods));
        textures.forEach(names::addProperty);
        look.add("textures", names);
        if (!dark.isEmpty()) {
            JsonObject others = new JsonObject();
            dark.forEach(others::addProperty);
            look.add("dark", others);
        }
        JsonArray still = new JsonArray();
        for (int i = 0; i < standing; i++) still.add(elements.get(i));
        look.add("elements", still);
        if (!moving.isEmpty()) look.add("moving", moving);
        JsonArray animations = MotionFile.animations(model);
        if (!animations.isEmpty()) look.add("animations", animations);

        Set<Cube> loose = new HashSet<>(light);
        JsonObject form = new JsonObject();
        double[] keeper = keeper(model), place = keeper == null || !figure.isEmpty() ? keeper : Shapes3d.place(keeper, hard(model), who);
        if (place != null) form.add("keeper", numbers(place));
        if (smoke != null) form.add("smoke", numbers(smoke));
        JsonArray lights = lights(shining), sparks = sparks(shining), lamps = new JsonArray();
        if (!lights.isEmpty()) form.add("lights", lights);
        if (!sparks.isEmpty()) form.add("sparks", sparks);
        Lamps.find(model, picture -> null, new ModelCheck.Findings()).forEach(lamps::add);
        form.add("lamps", lamps);
        form.add("boxes", boxes(Shapes3d.collision(solid.stream().filter(cube -> !loose.contains(cube)).toList())));
        form.add("loose_boxes", boxes(Shapes3d.collision(light)));
        form.add("outline", boxes(Shapes3d.outline(counter, posts)));
        if (!figure.isEmpty()) form.add("figure_boxes", boxes(Shapes3d.collision(figure)));
        JsonObject controls = controls(animations);
        if (controls.size() > 0) form.add("controls", controls);
        return new Level(look, form);
    }

    static JsonArray words(Collection<String> words) {
        JsonArray array = new JsonArray();
        words.forEach(array::add);
        return array;
    }

    /** What both sides know about the parts somebody can click. */
    private JsonObject controls(JsonArray animations) {
        JsonObject controls = new JsonObject();
        for (Click click : model.clicks) {
            JsonObject control = controls.has(click.part()) ? controls.getAsJsonObject(click.part()) : new JsonObject();
            JsonArray boxes = control.has("boxes") ? control.getAsJsonArray("boxes") : new JsonArray();
            for (Cube cube : click.cubes()) if (cube.type().equals("cube")) boxes.add(numbers(cube.from()[0], cube.from()[1], cube.from()[2], cube.to()[0], cube.to()[1], cube.to()[2]));
            control.add("boxes", boxes);
            for (JsonElement one : animations) {
                JsonObject animation = one.getAsJsonObject();
                String name = animation.get("name").getAsString();
                if (name.equals(click.part() + Motion.ON)) {
                    control.add("on", animation.get("length"));
                    control.addProperty("moves", animation.getAsJsonObject("parts").size() > 0);
                } else if (name.equals(click.part() + Motion.OFF)) control.add("off", animation.get("length"));
            }
            controls.add(click.part(), control);
        }
        return controls;
    }

    /** A group that moves, with everything in it. @param all gets its faces too, to look at their pictures later */
    private JsonObject moving(Moving group, List<Cube> shining, JsonArray all) {
        JsonObject json = MotionFile.group(group);
        JsonArray elements = new JsonArray(), inner = new JsonArray();
        for (Cube cube : group.cubes()) {
            if (!cube.type().equals("cube") || !Groups.isDrawn(cube.group())) continue;
            List<JsonObject> made = elements(cube);
            if (made.isEmpty()) continue;
            boolean solid = true;
            for (int i = 0; i < 3; i++) solid &= cube.to()[i] - cube.from()[i] >= 0.1;
            if (solid && cube.faces().size() >= 3 && cube.faces().size() < 6) made.addAll(insides(made.getFirst())); // seen from everywhere, so also from inside
            Glow glow = glow(model, cube);
            if (glow != null) shine(made, cube, glow);
            for (JsonObject element : made) {
                if (isOwnFigure(cube.group())) element.addProperty("figure", true);
                if (glow != null && isFlame(model, cube)) element.addProperty("flame", true);
                elements.add(element);
                all.add(element);
            }
            if (glow != null) shining.add(cube);
        }
        if (!elements.isEmpty()) json.add("elements", elements);
        for (Moving one : group.inner()) inner.add(moving(one, shining, all));
        if (!inner.isEmpty()) json.add("parts", inner);
        return json;
    }

    /** The brightest part in every block of the stall, by itself what only shines in the evening. */
    private JsonArray lights(List<Cube> shining) {
        Map<Integer, Map.Entry<Integer, double[]>> best = new TreeMap<>();
        for (Cube cube : shining) {
            Glow glow = glow(model, cube);
            int level = glow.level;
            if (level == 0) continue;
            double[] middle = Shapes3d.middle(cube);
            int block = 0;
            for (int i = 0; i < 3; i++) {
                int[] room = Shapes3d.ROOM[i];
                block = block * 8 + Math.clamp((int) Math.floor((middle[i] - room[0]) / 16), 0, (room[1] - room[0]) / 16 - 1);
            }
            block = block * 2 + (glow.night ? 1 : 0);
            if (!best.containsKey(block) || best.get(block).getKey() < level) best.put(block, Map.entry(level, middle));
        }
        JsonArray lights = new JsonArray();
        best.forEach((block, one) -> {
            JsonObject light = new JsonObject();
            light.add("at", numbers(twoPlaces(one.getValue()[0]), twoPlaces(one.getValue()[1]), twoPlaces(one.getValue()[2])));
            light.addProperty("level", one.getKey());
            if (block % 2 == 1) light.addProperty("night", true);
            lights.add(light);
        });
        return lights;
    }

    /** Where flames, sparks and drops come from. What touches belongs together: two crossed faces are one fire. */
    private JsonArray sparks(List<Cube> shining) {
        JsonArray sparks = new JsonArray();
        SPARKS.forEach((picture, kind) -> {
            List<double[][]> piles = new ArrayList<>();
            for (Cube cube : shining) if (picture.equals(model.gamePicture(cube))) piles.add(Shapes3d.bounds(cube, 0));
            while (joinTwo(piles)) {}
            for (double[][] pile : piles) {
                double low = pile[0][1], high = pile[1][1];
                double y = switch (kind) {
                    case "end_rod" -> (low + high) / 2;
                    case "lava" -> high;
                    default -> low + (high - low) * 0.45;
                };
                JsonObject spark = new JsonObject();
                spark.addProperty("kind", kind);
                spark.add("at", numbers(twoPlaces((pile[0][0] + pile[1][0]) / 2), twoPlaces(y), twoPlaces((pile[0][2] + pile[1][2]) / 2)));
                sparks.add(spark);
            }
        });
        return sparks;
    }

    private static boolean joinTwo(List<double[][]> piles) {
        for (int i = 0; i < piles.size(); i++) for (int j = 0; j < i; j++) {
            double[][] a = piles.get(i), b = piles.get(j);
            boolean touch = true;
            for (int axis = 0; axis < 3; axis++) touch &= a[0][axis] < b[1][axis] + 0.3 && b[0][axis] < a[1][axis] + 0.3;
            if (!touch) continue;
            piles.remove(i);
            for (int axis = 0; axis < 3; axis++) {
                b[0][axis] = Math.min(a[0][axis], b[0][axis]);
                b[1][axis] = Math.max(a[1][axis], b[1][axis]);
            }
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- faces

    private List<JsonObject> elements(Cube cube) {
        List<JsonObject> made = new ArrayList<>();
        if (cube.faces().isEmpty()) return made;
        for (Face face : cube.faces().values()) if (shared.cloths.containsKey(model.pictures.get(face.texture()).name())) return onCloth(cube, model.pictures.get(face.texture()));
        JsonObject element = new JsonObject(), faces = new JsonObject();
        element.add("from", numbers(cube.from()));
        element.add("to", numbers(cube.to()));
        if (cube.turn() != null) {
            JsonObject turn = new JsonObject();
            turn.add("origin", numbers(cube.turn().origin()));
            turn.addProperty("axis", "xyz".substring(cube.turn().axis(), cube.turn().axis() + 1));
            turn.addProperty("angle", cube.turn().angle());
            element.add("rotation", turn);
        }
        if (cube.moves() && (cube.rotation()[0] != 0 || cube.rotation()[1] != 0 || cube.rotation()[2] != 0)) {
            JsonObject turn = new JsonObject();
            turn.add("origin", numbers(cube.origin()));
            turn.add("angles", numbers(cube.rotation()));
            element.add("rotation", turn);
        }
        cube.faces().forEach((side, face) -> {
            Used texture = texture(face.texture());
            JsonObject shown = new JsonObject();
            shown.add("uv", numbers(face.uv()[0] * 16 / texture.width, face.uv()[1] * 16 / texture.height, face.uv()[2] * 16 / texture.width, face.uv()[3] * 16 / texture.height));
            shown.addProperty("texture", texture.key);
            if (face.rotation() != 0) shown.addProperty("rotation", Math.floorMod(face.rotation(), 360));
            faces.add(side, shown);
        });
        element.add("faces", faces);
        made.add(element);
        return made;
    }

    /** Every face once more from behind, for boards one can look into. */
    private static List<JsonObject> insides(JsonObject element) {
        List<JsonObject> insides = new ArrayList<>();
        element.getAsJsonObject("faces").entrySet().forEach(entry -> {
            int axis = Shapes3d.SIDE.get(entry.getKey())[0], way = Shapes3d.SIDE.get(entry.getKey())[1];
            JsonObject back = new JsonObject(), faces = new JsonObject(), face = entry.getValue().getAsJsonObject(), shown = new JsonObject();
            JsonArray from = element.getAsJsonArray("from").deepCopy(), to = element.getAsJsonArray("to").deepCopy(), uv = face.getAsJsonArray("uv"), mirrored = new JsonArray();
            JsonPrimitive at = (way > 0 ? to : from).get(axis).getAsJsonPrimitive();
            from.set(axis, at);
            to.set(axis, at);
            back.add("from", from);
            back.add("to", to);
            if (element.has("rotation")) back.add("rotation", element.get("rotation"));
            for (int i : axis == 1 ? new int[] {0, 3, 2, 1} : new int[] {2, 1, 0, 3}) mirrored.add(uv.get(i));
            shown.add("uv", mirrored);
            shown.add("texture", face.get("texture"));
            if (face.has("rotation")) shown.add("rotation", face.get("rotation"));
            faces.add(Shapes3d.OPPOSITE.get(entry.getKey()), shown);
            back.add("faces", faces);
            insides.add(back);
        });
        return insides;
    }

    /** The cloth of the game, cut like the picture, and above it only what is drawn on it: so the cloth follows the resource pack. */
    private List<JsonObject> onCloth(Cube cube, Picture picture) {
        String name = picture.name(), cloth = shared.cloths.get(name).getKey();
        int size = picture.image().getWidth();
        boolean[][] solid = new boolean[size][size];
        for (int x = 0; x < size; x++) for (int y = 0; y < size; y++) solid[x][y] = picture.image().getRGB(x, y) >>> 24 != 0;
        Set<Integer> columns = new LinkedHashSet<>(List.of(0)), rows = new LinkedHashSet<>(List.of(0));
        for (int i = 1; i < size; i++) {
            boolean row = false;
            for (int x = 0; x < size; x++) row |= solid[x][i] != solid[x][i - 1];
            if (!java.util.Arrays.equals(solid[i], solid[i - 1])) columns.add(i);
            if (row) rows.add(i);
        }
        columns.add(size);
        rows.add(size);
        List<Integer> across = List.copyOf(columns), down = List.copyOf(rows);
        textures.put(cloth, "minecraft:block/" + cloth);
        cube.faces().values().forEach(face -> texture(face.texture()));
        double x0 = cube.from()[0], x1 = cube.to()[0], y0 = cube.from()[1], y1 = cube.to()[1];
        List<JsonObject> made = new ArrayList<>();
        for (String side : cube.faces().keySet()) for (String layer : new String[] {cloth, name}) for (int i = 0; i + 1 < across.size(); i++) for (int k = 0; k + 1 < down.size(); k++) {
            int a = across.get(i), b = across.get(i + 1), c = down.get(k), d = down.get(k + 1);
            if (!solid[a][c]) continue;
            boolean north = side.equals("north");
            double left = north ? x1 - (x1 - x0) * b / size : x0 + (x1 - x0) * a / size, right = north ? x1 - (x1 - x0) * a / size : x0 + (x1 - x0) * b / size;
            JsonObject element = new JsonObject(), faces = new JsonObject(), face = new JsonObject();
            element.add("from", numbers(left, y1 - (y1 - y0) * d / size, cube.from()[2]));
            element.add("to", numbers(right, y1 - (y1 - y0) * c / size, cube.to()[2]));
            element.addProperty("cutout", true);
            face.add("uv", numbers(a * 16.0 / size, c * 16.0 / size, b * 16.0 / size, d * 16.0 / size));
            face.addProperty("texture", layer);
            faces.add(side, face);
            element.add("faces", faces);
            made.add(element);
        }
        return made;
    }

    // ---------------------------------------------------------------- pictures

    private Used texture(int number) {
        return known.computeIfAbsent(number, one -> use(model.pictures.get(one)));
    }

    private Used use(Picture picture) {
        BufferedImage image = picture.image();
        if (picture.game() != null) {
            ResourceLocation game = picture.game();
            String id = game.toString();
            if (LookImport.mods.test(game.getNamespace())) {
                mods.add(game.getNamespace());
                shared.mods.add(game.getNamespace());
            }
            // Everything else lies outside of the atlas for blocks. It comes in under a name of its own, from the game itself and never from a resource pack.
            if (!game.getPath().startsWith("block/") && !game.getPath().startsWith("item/")) {
                boolean vanilla = game.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
                ResourceLocation sprite = ResourceLocation.fromNamespaceAndPath(vanilla ? Constants.MOD_ID : game.getNamespace(), "stall/" + game.getPath());
                JsonObject source = new JsonObject();
                source.addProperty("type", vanilla ? "tradescope:from_game" : "minecraft:single");
                source.addProperty("resource", id);
                source.addProperty("sprite", sprite.toString());
                if (vanilla) {
                    source.addProperty("width", image.getWidth());
                    source.addProperty("height", image.getHeight());
                }
                shared.atlas.put(sprite, source);
                id = sprite.toString();
            }
            String key = key(game.getPath().substring(game.getPath().lastIndexOf('/') + 1), id);
            if (hasClearPixels(image)) clear.add(key);
            return new Used(key, picture.uvWidth(), picture.uvHeight());
        }
        if (shared.cloths.containsKey(picture.name())) image = withoutCloth(image, shared.cloths.get(picture.name()).getValue());
        // Into the next square, otherwise the game warns about it at every start. Of a picture that moves every frame by itself
        int size = 16, high = (int) picture.frameHeight(), count = image.getHeight() / high;
        while (size < Math.max(image.getWidth(), high)) size *= 2;
        BufferedImage boxed = new BufferedImage(size, size * count, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < image.getHeight(); y++) boxed.setRGB(x, y / high * size + y % high, image.getRGB(x, y));
        String name = own(picture.name(), boxed, count > 1 ? picture.frameTime() : 0);
        String key = key(name, shared.id.getNamespace() + ":" + shared.folder + name);
        if (hasClearPixels(boxed)) clear.add(key);
        return new Used(key, picture.uvWidth() * size / image.getWidth(), picture.uvHeight() * size / high);
    }

    /** The same picture under the same name for all levels, another one with this name gets another. Names of files only have small letters. */
    private String own(String wanted, BufferedImage image, int frameTime) {
        String plain = wanted.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]+", "_");
        for (int i = 1; ; i++) {
            String name = i == 1 ? plain : plain + "_" + i;
            BufferedImage there = shared.pictures.putIfAbsent(name, image);
            if (there == null && frameTime > 0) shared.frames.put(name, frameTime);
            if (there == null || same(there, image) && shared.frames.getOrDefault(name, 0) == frameTime) return name;
        }
    }

    private String key(String wanted, String id) {
        for (int i = 1; ; i++) {
            String key = i == 1 ? wanted : wanted + "_" + i;
            String there = textures.putIfAbsent(key, id);
            if (there == null || there.equals(id)) return key;
        }
    }

    private static boolean same(BufferedImage a, BufferedImage b) {
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return false;
        for (int x = 0; x < a.getWidth(); x++) for (int y = 0; y < a.getHeight(); y++) if (a.getRGB(x, y) != b.getRGB(x, y)) return false;
        return true;
    }

    private static boolean hasClearPixels(BufferedImage image) {
        for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < image.getHeight(); y++) if (image.getRGB(x, y) >>> 24 < 255) return true;
        return false;
    }

    private static BufferedImage withoutCloth(BufferedImage image, BufferedImage cloth) {
        BufferedImage own = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < image.getHeight(); y++) if (image.getRGB(x, y) >>> 24 != 0 && image.getRGB(x, y) != cloth.getRGB(x, y)) own.setRGB(x, y, image.getRGB(x, y));
        return own;
    }
}
