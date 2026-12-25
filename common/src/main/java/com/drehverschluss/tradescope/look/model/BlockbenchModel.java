package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.look.motion.Places;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

/**
 * What a .bbmodel file says, in both formats of Blockbench. Up to 4.x the groups stand in the tree with everything about them, since 5.0 in a list of their own, and the tree
 * only has their numbers. Nothing is judged here, that is up to {@link ModelChecks}.
 */
public final class BlockbenchModel {
    static final String[] SIDES = {"north", "east", "south", "west", "up", "down"};
    private static final Pattern NUMBER = Pattern.compile("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?");
    /** Where the pictures of the game and of mods lie, in the path of a file. */
    private static final Pattern IN_GAME = Pattern.compile("(?:^|[\\\\/])([a-z0-9_.-]+)[\\\\/]textures[\\\\/](.+)\\.png$");

    /** A turn around one axis: 0 to 2 for x, y and z. */
    record Turn(int axis, double angle, double[] origin) {}

    /** @param rotation of the picture, in degrees */
    record Face(double[] uv, int texture, int rotation) {}

    /**
     * @param number its place in the file, @param group the uppermost group it is in, empty for none
     * @param turn   null if it is not turned, or in a way the game does not have
     * @param place  only in a group that moves: where it is as long as nothing moves, see {@link Places}
     */
    record Cube(int number, String name, String type, String group, double[] from, double[] to, double[] rotation, double[] origin, @Nullable Turn turn, Map<String, Face> faces, boolean scaled, boolean shines, @Nullable double[] place) {
        boolean moves() {
            return place != null;
        }
    }

    /** @param inner a group in another one, @param cubes also of its inner groups, but not of those that move */
    record Group(String name, boolean inner, double[] rotation, List<Cube> cubes) {}

    /** @param name no two of them have the same, @param top the uppermost group it lies in, itself for most of them, @param cubes only its own */
    record Moving(String name, String top, double[] pivot, double[] rotation, List<Cube> cubes, List<Moving> inner) {
        /** This one and all in it, the outer ones first. */
        List<Moving> all() {
            List<Moving> all = new ArrayList<>(List.of(this));
            for (Moving one : inner) all.addAll(one.all());
            return all;
        }
    }

    /** The place where a part can be clicked. @param part its name, @param inMoving it lies in a group that moves */
    record Click(String name, String part, double[] rotation, boolean inMoving, List<Cube> cubes) {}

    /** One point of a curve. @param points how many values it has, more than one is a jump, @param text what stands there instead of numbers, null if all is right, @param handles time and value to both sides, @param said the commands or names in the row "Effects" */
    record Key(String channel, double time, String curve, int points, double[] value, @Nullable String text, double[][] handles, List<String> said) {}

    /** What an animation does to one thing. @param target the group, or whatever else it is by its number in the file, @param free it turns in the world and not in its group, or not axis by axis */
    record Track(String target, String name, String type, boolean free, List<Key> keys) {}

    /** @param formula the name of a setting with a formula in it, null if there is none */
    record Animated(String name, boolean override, double length, @Nullable String formula, List<Track> tracks) {}

    /**
     * @param game  the picture of the game or of a mod this is, null for an own one
     * @param image null if the file does not have it, or if it cannot be read
     * @param frameTime ticks every frame is shown, @param order in which the frames come, empty for one after the other
     */
    record Picture(String name, @Nullable ResourceLocation game, @Nullable BufferedImage image, double uvWidth, double uvHeight, int frameTime, String order) {
        Picture with(ResourceLocation game) {
            return new Picture(name, game, image, uvWidth, uvHeight, frameTime, order);
        }

        /** Pixels one frame is high: less than the whole picture if there are several below each other. */
        double frameHeight() {
            return image.getHeight() > image.getWidth() && uvHeight <= uvWidth ? image.getWidth() * uvHeight / uvWidth : image.getHeight();
        }

        boolean hasFrames() {
            return image != null && frameHeight() != image.getHeight();
        }
    }

    final String version;
    /** The uppermost ones in their order. The last one has no name and takes what is in no group. */
    final List<Group> groups = new ArrayList<>();
    /** Also those in other groups. */
    final List<Group> everyGroup = new ArrayList<>();
    /** Groups that move, wherever they lie. What is in them is in no other group here. */
    final List<Moving> moving = new ArrayList<>();
    /** In no other group either. */
    final List<Click> clicks = new ArrayList<>();
    final List<Picture> pictures = new ArrayList<>();
    final List<Animated> animations = new ArrayList<>();
    /** The groups that move by their number in the file, and the names of all others. */
    final Map<String, Moving> movingById = new HashMap<>();
    final Map<String, String> otherGroups = new HashMap<>();
    /** Name and type of all parts by their number in the file. */
    final Map<String, Map.Entry<String, String>> partsById = new HashMap<>();
    private final Map<String, JsonObject> elements = new LinkedHashMap<>(), listed = new HashMap<>();
    private final Set<String> movingNames = new HashSet<>();

    /** Throws if this is no such file. @param own namespace of the new look: pictures of it are own ones */
    BlockbenchModel(JsonObject file, String own) {
        version = GsonHelper.getAsString(GsonHelper.getAsJsonObject(file, "meta"), "format_version", "?");
        for (JsonElement one : GsonHelper.getAsJsonArray(file, "elements")) elements.put(GsonHelper.getAsString(one.getAsJsonObject(), "uuid"), one.getAsJsonObject());
        for (JsonElement one : GsonHelper.getAsJsonArray(file, "groups", new JsonArray())) if (one.isJsonObject() && one.getAsJsonObject().has("uuid")) listed.put(GsonHelper.getAsString(one.getAsJsonObject(), "uuid"), one.getAsJsonObject());
        for (JsonElement one : GsonHelper.getAsJsonArray(file, "textures", new JsonArray())) pictures.add(picture(one.getAsJsonObject(), own));
        for (JsonElement one : GsonHelper.getAsJsonArray(file, "animations", new JsonArray())) animations.add(animated(one.getAsJsonObject()));
        elements.forEach((id, part) -> partsById.put(id, Map.entry(GsonHelper.getAsString(part, "name", "?"), GsonHelper.getAsString(part, "type", "cube"))));
        List<Cube> free = new ArrayList<>();
        for (JsonElement node : GsonHelper.getAsJsonArray(file, "outliner")) {
            if (node.isJsonObject() && Groups.isMoving(name(node.getAsJsonObject()))) moving.add(moving(node.getAsJsonObject(), name(node.getAsJsonObject()), Places.NOWHERE_ELSE, 0));
            else if (node.isJsonObject() && Groups.isClick(name(node.getAsJsonObject()))) click(node.getAsJsonObject(), false);
            else if (node.isJsonObject()) groups.add(group(node.getAsJsonObject(), null));
            else add(free, node.getAsString(), "", null);
        }
        if (!free.isEmpty()) groups.add(new Group("", false, new double[3], free));
    }

    /** What the file says about a group, wherever it stands. */
    private JsonObject known(JsonObject node) {
        return listed.getOrDefault(GsonHelper.getAsString(node, "uuid", ""), new JsonObject());
    }

    private String name(JsonObject node) {
        JsonElement named = node.has("name") ? node.get("name") : known(node).get("name");
        if (named == null || !node.has("children")) throw new JsonSyntaxException("the groups are built in a way that is not known, format " + version);
        return named.getAsString();
    }

    private Moving moving(JsonObject node, String top, double[] outer, int deep) {
        if (deep > 32) throw new JsonSyntaxException("more than 32 groups in each other");
        JsonObject known = known(node);
        String wanted = name(node), name = wanted;
        for (int i = 2; !movingNames.add(name); i++) name = wanted + "_" + i; // Blockbench allows the same name twice
        double[] pivot = numbers(node.has("origin") ? node : known, "origin"), rotation = numbers(node.has("rotation") ? node : known, "rotation"), place = Places.turned(outer, pivot, rotation);
        List<Cube> cubes = new ArrayList<>();
        List<Moving> inner = new ArrayList<>();
        Moving group = new Moving(name, top, pivot, rotation, cubes, inner);
        movingById.put(GsonHelper.getAsString(node, "uuid", ""), group);
        for (JsonElement child : GsonHelper.getAsJsonArray(node, "children")) {
            if (child.isJsonObject() && Groups.isClick(name(child.getAsJsonObject()))) click(child.getAsJsonObject(), true);
            else if (child.isJsonObject()) inner.add(moving(child.getAsJsonObject(), top, place, deep + 1));
            else add(cubes, child.getAsString(), top, place);
        }
        return group;
    }

    private void click(JsonObject node, boolean inMoving) {
        String name = name(node);
        List<Cube> cubes = new ArrayList<>();
        cubes(node, name, cubes, 0);
        clicks.add(new Click(name, name.substring(name.indexOf('_') + 1), numbers(node.has("rotation") ? node : known(node), "rotation"), inMoving, cubes));
    }

    private void cubes(JsonObject node, String top, List<Cube> cubes, int deep) {
        if (deep > 32) throw new JsonSyntaxException("more than 32 groups in each other");
        otherGroups.put(GsonHelper.getAsString(node, "uuid", ""), name(node));
        for (JsonElement child : GsonHelper.getAsJsonArray(node, "children")) {
            if (child.isJsonObject()) cubes(child.getAsJsonObject(), top, cubes, deep + 1);
            else add(cubes, child.getAsString(), top, null);
        }
    }

    private Group group(JsonObject node, @Nullable String top) {
        JsonObject known = known(node);
        String name = name(node), uppermost = top == null ? name : top;
        otherGroups.put(GsonHelper.getAsString(node, "uuid", ""), name);
        List<Cube> cubes = new ArrayList<>();
        Group group = new Group(name, top != null, numbers(node.has("rotation") ? node : known, "rotation"), cubes);
        everyGroup.add(group);
        for (JsonElement child : GsonHelper.getAsJsonArray(node, "children")) {
            if (child.isJsonObject() && Groups.isMoving(name(child.getAsJsonObject()))) moving.add(moving(child.getAsJsonObject(), uppermost, Places.NOWHERE_ELSE, 0));
            else if (child.isJsonObject() && Groups.isClick(name(child.getAsJsonObject()))) click(child.getAsJsonObject(), false);
            else if (child.isJsonObject()) cubes.addAll(group(child.getAsJsonObject(), uppermost).cubes);
            else add(cubes, child.getAsString(), uppermost, null);
        }
        return group;
    }

    /** Whoever turns off "Export" for a part in Blockbench does not want it. */
    private void add(List<Cube> cubes, String id, String group, @Nullable double[] place) {
        JsonObject json = elements.get(id);
        if (json == null) throw new JsonSyntaxException("there is a part in the groups that does not exist, format " + version);
        if (GsonHelper.getAsBoolean(json, "export", true)) cubes.add(cube(json, group, List.copyOf(elements.keySet()).indexOf(id), place));
    }

    private static Cube cube(JsonObject json, String group, int number, @Nullable double[] place) {
        String type = GsonHelper.getAsString(json, "type", "cube"), name = GsonHelper.getAsString(json, "name", "?");
        double[] rotation = numbers(json, "rotation"), origin = numbers(json, "origin");
        if (!type.equals("cube")) return new Cube(number, name, type, group, new double[3], new double[3], rotation, origin, null, Map.of(), false, false, place);
        double[] from = numbers(json, "from"), to = numbers(json, "to");
        double inflate = GsonHelper.getAsDouble(json, "inflate", 0);
        if (inflate != 0) for (int i = 0; i < 3; i++) {
            from[i] -= inflate;
            to[i] += inflate;
        }
        Map<String, Face> faces = new LinkedHashMap<>();
        JsonObject sides = GsonHelper.getAsJsonObject(json, "faces");
        for (String side : SIDES) {
            if (!sides.has(side)) continue;
            JsonObject face = sides.getAsJsonObject(side);
            JsonElement texture = face.get("texture");
            if (texture != null && texture.isJsonPrimitive() && texture.getAsJsonPrimitive().isNumber()) faces.put(side, new Face(numbers(face, "uv", 4), texture.getAsInt(), GsonHelper.getAsInt(face, "rotation", 0)));
        }
        boolean scaled = GsonHelper.getAsBoolean(json, "rescale", false) || json.has("stretch");
        return new Cube(number, name, type, group, from, to, rotation, origin, place == null ? turn(rotation, origin) : null, faces, scaled, GsonHelper.getAsInt(json, "light_emission", 0) > 0, place == null ? null : Places.turned(place, origin, rotation));
    }

    @Nullable
    private static Turn turn(double[] rotation, double[] origin) {
        for (int axis = 0; axis < 3; axis++) if (rotation[axis] != 0) return new Turn(axis, rotation[axis], origin);
        return null;
    }

    private static double[] numbers(JsonObject json, String name) {
        return numbers(json, name, 3);
    }

    private static double[] numbers(JsonObject json, String name, int count) {
        double[] numbers = new double[count];
        if (json.has(name) && json.get(name).isJsonArray()) for (int i = 0; i < count; i++) numbers[i] = finite(json.getAsJsonArray(name).get(i).getAsDouble());
        return numbers;
    }

    /** Larger ones would end up nowhere as soon as somebody calculates with them. */
    private static double finite(double number) {
        if (!(Math.abs(number) < 1e6)) throw new JsonSyntaxException(number + " is no number for a stall");
        return number;
    }

    // ---------------------------------------------------------------- animations

    private static Animated animated(JsonObject json) {
        String formula = null;
        for (String[] field : new String[][] {{"anim_time_update", ""}, {"blend_weight", "1"}, {"start_delay", "0"}, {"loop_delay", "0"}}) {
            String text = text(json, field[0]).trim();
            if (!text.isEmpty() && !text.equals(field[1])) formula = field[0];
        }
        List<Track> tracks = new ArrayList<>();
        for (Map.Entry<String, JsonElement> one : GsonHelper.getAsJsonObject(json, "animators", new JsonObject()).entrySet()) {
            JsonObject track = one.getValue().getAsJsonObject();
            List<Key> keys = new ArrayList<>();
            for (JsonElement key : GsonHelper.getAsJsonArray(track, "keyframes", new JsonArray())) keys.add(key(key.getAsJsonObject()));
            keys.sort(Comparator.comparingDouble(Key::time));
            if (!keys.isEmpty()) tracks.add(new Track(one.getKey(), GsonHelper.getAsString(track, "name", "?"), GsonHelper.getAsString(track, "type", "bone"),
                GsonHelper.getAsBoolean(track, "rotation_global", false) || GsonHelper.getAsBoolean(track, "quaternion_interpolation", false), keys));
        }
        return new Animated(GsonHelper.getAsString(json, "name", "?"), GsonHelper.getAsBoolean(json, "override", false), GsonHelper.getAsDouble(json, "length", 0), formula, tracks);
    }

    private static Key key(JsonObject json) {
        String channel = GsonHelper.getAsString(json, "channel", "?");
        JsonArray points = GsonHelper.getAsJsonArray(json, "data_points", new JsonArray());
        JsonObject point = points.isEmpty() ? new JsonObject() : points.get(0).getAsJsonObject();
        double[] value = new double[3];
        String wrong = null;
        for (int axis = 0; axis < 3; axis++) {
            String text = text(point, "xyz".substring(axis, axis + 1)).trim();
            if (text.isEmpty() && !point.has("xyz".substring(axis, axis + 1))) text = GsonHelper.getAsBoolean(json, "uniform", false) ? text(point, "x").trim() : channel.equals("scale") ? "1" : "0";
            if (text.isEmpty()) continue; // an empty field is a 0
            if (NUMBER.matcher(text).matches()) value[axis] = Double.parseDouble(text);
            else wrong = text;
        }
        double[][] handles = new double[4][];
        String[] names = {"bezier_left_time", "bezier_left_value", "bezier_right_time", "bezier_right_value"};
        for (int i = 0; i < 4; i++) handles[i] = json.has(names[i]) ? numbers(json, names[i]) : i == 0 ? new double[] {-0.1, -0.1, -0.1} : i == 2 ? new double[] {0.1, 0.1, 0.1} : new double[3];
        List<String> said = new ArrayList<>();
        for (JsonElement one : points) if (one.isJsonObject()) said.add(text(one.getAsJsonObject(), channel.equals("timeline") ? "script" : "effect").trim());
        return new Key(channel, finite(GsonHelper.getAsDouble(json, "time", 0)), GsonHelper.getAsString(json, "interpolation", "linear"), points.size(), value, wrong, handles, said);
    }

    /** Before that the signs of some numbers have another meaning. */
    boolean isOldFormat() {
        Matcher matcher = Pattern.compile("(\\d{1,6})(?:\\..*)?").matcher(version);
        return !matcher.matches() || Integer.parseInt(matcher.group(1)) < 5;
    }

    // ---------------------------------------------------------------- pictures

    private static Picture picture(JsonObject json, String own) {
        String name = GsonHelper.getAsString(json, "name", "?");
        if (name.toLowerCase(Locale.ROOT).endsWith(".png")) name = name.substring(0, name.length() - 4);
        ResourceLocation game = game(json, name);
        if (game != null && game.getNamespace().equals(own)) game = null;
        BufferedImage image = null;
        String source = json.has("source") && json.get("source").isJsonPrimitive() ? json.get("source").getAsString() : "";
        if (source.startsWith("data:") && source.contains(",")) try {
            BufferedImage read = ImageIO.read(new ByteArrayInputStream(Base64.getMimeDecoder().decode(source.substring(source.indexOf(',') + 1))));
            if (read != null) {
                image = new BufferedImage(read.getWidth(), read.getHeight(), BufferedImage.TYPE_INT_ARGB);
                for (int x = 0; x < read.getWidth(); x++) for (int y = 0; y < read.getHeight(); y++) image.setRGB(x, y, read.getRGB(x, y));
            }
        } catch (IOException | IllegalArgumentException e) { // not a picture: it is missing
            image = null;
        }
        return new Picture(name, game, image, GsonHelper.getAsDouble(json, "uv_width", 16), GsonHelper.getAsDouble(json, "uv_height", 16),
            json.has("frame_time") && json.get("frame_time").isJsonPrimitive() ? Math.max(1, GsonHelper.getAsInt(json, "frame_time")) : 1, text(json, "frame_order_type").equals("loop") ? "" : text(json, "frame_order_type"));
    }

    /** Models for blocks say where a picture belongs. In all others only the path of the file tells it. */
    @Nullable
    private static ResourceLocation game(JsonObject json, String name) {
        String namespace = text(json, "namespace"), folder = text(json, "folder");
        if (!namespace.isEmpty() && !folder.isEmpty()) return ResourceLocation.tryBuild(namespace, folder + "/" + name);
        for (String path : new String[] {text(json, "path"), text(json, "relative_path")}) {
            Matcher matcher = IN_GAME.matcher(path);
            if (matcher.find()) return ResourceLocation.tryBuild(matcher.group(1), matcher.group(2).replace('\\', '/'));
        }
        return null;
    }

    private static String text(JsonObject json, String name) {
        return json.has(name) && json.get(name).isJsonPrimitive() ? json.get(name).getAsString() : "";
    }

    // ---------------------------------------------------------------- looking for something

    /** Everything that stands still, then everything that moves. */
    List<Cube> cubes() {
        List<Cube> cubes = new ArrayList<>();
        for (Group group : groups) cubes.addAll(group.cubes);
        for (Moving group : allMoving()) cubes.addAll(group.cubes);
        return cubes;
    }

    List<Moving> allMoving() {
        return moving.stream().flatMap(group -> group.all().stream()).toList();
    }

    /** All pictures on a part. */
    List<Integer> picturesOf(Cube cube) {
        return cube.faces.values().stream().map(Face::texture).distinct().toList();
    }

    /** The picture of the game that covers the whole part, for example block/lava_still. Null for own ones, those of mods, and if there are several. */
    @Nullable
    String gamePicture(Cube cube) {
        List<Integer> used = picturesOf(cube);
        if (used.size() != 1 || used.getFirst() < 0 || used.getFirst() >= pictures.size()) return null;
        ResourceLocation game = pictures.get(used.getFirst()).game;
        return game != null && game.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? game.getPath() : null;
    }
}
