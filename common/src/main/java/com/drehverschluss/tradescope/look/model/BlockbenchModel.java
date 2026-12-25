package com.drehverschluss.tradescope.look.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    /** Where the pictures of the game and of mods lie, in the path of a file. */
    private static final Pattern IN_GAME = Pattern.compile("(?:^|[\\\\/])([a-z0-9_.-]+)[\\\\/]textures[\\\\/](.+)\\.png$");

    /** A turn around one axis: 0 to 2 for x, y and z. */
    record Turn(int axis, double angle, double[] origin) {}

    /** @param rotation of the picture, in degrees */
    record Face(double[] uv, int texture, int rotation) {}

    /**
     * @param number its place in the file, @param group the uppermost group it is in, empty for none
     * @param turn   null if it is not turned, or in a way the game does not have
     */
    record Cube(int number, String name, String type, String group, double[] from, double[] to, double[] rotation, double[] origin, @Nullable Turn turn, Map<String, Face> faces, boolean scaled, boolean shines) {}

    /** @param inner a group in another one, @param cubes also of its inner groups */
    record Group(String name, boolean inner, double[] rotation, List<Cube> cubes) {}

    /**
     * @param game  the picture of the game or of a mod this is, null for an own one
     * @param image null if the file does not have it, or if it cannot be read
     */
    record Picture(String name, @Nullable ResourceLocation game, @Nullable BufferedImage image, double uvWidth, double uvHeight) {}

    final String version;
    /** The uppermost ones in their order. The last one has no name and takes what is in no group. */
    final List<Group> groups = new ArrayList<>();
    /** Also those in other groups. */
    final List<Group> everyGroup = new ArrayList<>();
    final List<Picture> pictures = new ArrayList<>();
    final List<String> animations = new ArrayList<>();
    private final Map<String, JsonObject> elements = new LinkedHashMap<>(), listed = new HashMap<>();

    /** Throws if this is no such file. @param own namespace of the new look: pictures of it are own ones */
    BlockbenchModel(JsonObject file, String own) {
        version = GsonHelper.getAsString(GsonHelper.getAsJsonObject(file, "meta"), "format_version", "?");
        for (JsonElement one : GsonHelper.getAsJsonArray(file, "elements")) elements.put(GsonHelper.getAsString(one.getAsJsonObject(), "uuid"), one.getAsJsonObject());
        for (JsonElement one : GsonHelper.getAsJsonArray(file, "groups", new JsonArray())) if (one.isJsonObject() && one.getAsJsonObject().has("uuid")) listed.put(GsonHelper.getAsString(one.getAsJsonObject(), "uuid"), one.getAsJsonObject());
        for (JsonElement one : GsonHelper.getAsJsonArray(file, "textures", new JsonArray())) pictures.add(picture(one.getAsJsonObject(), own));
        for (JsonElement one : GsonHelper.getAsJsonArray(file, "animations", new JsonArray())) animations.add(GsonHelper.getAsString(one.getAsJsonObject(), "name", "?"));
        List<Cube> free = new ArrayList<>();
        for (JsonElement node : GsonHelper.getAsJsonArray(file, "outliner")) {
            if (node.isJsonObject()) groups.add(group(node.getAsJsonObject(), null));
            else add(free, node.getAsString(), "");
        }
        if (!free.isEmpty()) groups.add(new Group("", false, new double[3], free));
    }

    private Group group(JsonObject node, @Nullable String top) {
        JsonObject known = listed.getOrDefault(GsonHelper.getAsString(node, "uuid", ""), new JsonObject());
        JsonElement named = node.has("name") ? node.get("name") : known.get("name");
        if (named == null || !node.has("children")) throw new JsonSyntaxException("the groups are built in a way that is not known, format " + version);
        String name = named.getAsString(), uppermost = top == null ? name : top;
        List<Cube> cubes = new ArrayList<>();
        Group group = new Group(name, top != null, numbers(node.has("rotation") ? node : known, "rotation"), cubes);
        everyGroup.add(group);
        for (JsonElement child : GsonHelper.getAsJsonArray(node, "children")) {
            if (child.isJsonObject()) cubes.addAll(group(child.getAsJsonObject(), uppermost).cubes);
            else add(cubes, child.getAsString(), uppermost);
        }
        return group;
    }

    /** Whoever turns off "Export" for a part in Blockbench does not want it. */
    private void add(List<Cube> cubes, String id, String group) {
        JsonObject json = elements.get(id);
        if (json == null) throw new JsonSyntaxException("there is a part in the groups that does not exist, format " + version);
        if (GsonHelper.getAsBoolean(json, "export", true)) cubes.add(cube(json, group, List.copyOf(elements.keySet()).indexOf(id)));
    }

    private static Cube cube(JsonObject json, String group, int number) {
        String type = GsonHelper.getAsString(json, "type", "cube"), name = GsonHelper.getAsString(json, "name", "?");
        double[] rotation = numbers(json, "rotation"), origin = numbers(json, "origin");
        if (!type.equals("cube")) return new Cube(number, name, type, group, new double[3], new double[3], rotation, origin, null, Map.of(), false, false);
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
        return new Cube(number, name, type, group, from, to, rotation, origin, turn(rotation, origin), faces, scaled, GsonHelper.getAsInt(json, "light_emission", 0) > 0);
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
        if (json.has(name) && json.get(name).isJsonArray()) for (int i = 0; i < count; i++) numbers[i] = json.getAsJsonArray(name).get(i).getAsDouble();
        return numbers;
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
        return new Picture(name, game, image, GsonHelper.getAsDouble(json, "uv_width", 16), GsonHelper.getAsDouble(json, "uv_height", 16));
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

    List<Cube> cubes() {
        return groups.stream().flatMap(group -> group.cubes.stream()).toList();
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
