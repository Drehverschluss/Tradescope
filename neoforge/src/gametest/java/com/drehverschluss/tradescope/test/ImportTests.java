package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;

import com.drehverschluss.tradescope.skin.model.SkinImport;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.imageio.ImageIO;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

/** L: models from Blockbench. What comes out is the same as in the mod itself, and whatever is wrong is said at once and in words. */
final class ImportTests {
    private static final String MODEL = "com.drehverschluss.tradescope.skin.model.";

    private ImportTests() {}

    /** Null if the models are not there: they are not in the repository. */
    @Nullable
    static Path models() {
        Path originals = originals();
        return originals == null ? null : originals.getParent();
    }

    static void register() {
        Path originals = originals();
        // The models themselves are not in the repository: they contain pictures of the game.
        if (originals == null) TestMod.LOG.warn("[SKIPPED] l1_same_as_in_the_mod: the models are not there");
        else for (String name : List.of("market", "butcher", "end", "nether", "create", "mv_woodworker", "mv_engineer", "rpg_jeweler")) for (boolean five : new boolean[] {false, true}) TestList.add("l1_same_as_in_the_mod_" + name + (five ? "_format_5" : ""), clean(scene -> sameAsInTheMod(originals, name, five)));
        TestList.add("l2_everything_wrong_at_once", clean(scene -> wrong()));
        TestList.add("l2_no_model_at_all", clean(scene -> broken()));
        TestList.add("l3_never_out_of_the_folder", clean(scene -> outside()));
        TestList.add("l3_never_replaced_without_asking", clean(scene -> replaced()));
        TestList.add("l4_only_own_pictures_in_the_pack", clean(scene -> pictures()));
        TestList.add("l6_two_skins_in_one_folder", clean(scene -> together()));
        TestList.add("l4_missing_levels", clean(scene -> levels()));
        TestList.add("l5_lamps_glow_and_english_names", clean(scene -> english()));
        TestList.add("l5_only_at_night_and_another_picture", clean(scene -> evening()));
    }

    static void same(String what, Object expected, Object found) {
        check(expected.equals(found), what + ": " + found + " instead of " + expected);
    }

    @Nullable
    private static Path originals() {
        for (Path path = Path.of("").toAbsolutePath(); path != null; path = path.getParent()) if (Files.isDirectory(path.resolve("Konzept/Modelle/Original"))) return path.resolve("Konzept/Modelle/Original");
        return null;
    }

    static Consumer<Scene> clean(Consumer<Scene> test) {
        return scene -> {
            var before = SkinImport.pictures;
            var original = SkinImport.original;
            var mods = SkinImport.mods;
            try {
                delete(SkinImport.folder());
                delete(SkinImport.packs());
                Files.createDirectories(SkinImport.folder());
                test.accept(scene);
                delete(SkinImport.folder());
                delete(SkinImport.packs());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } finally {
                SkinImport.pictures = before;
                SkinImport.original = original;
                SkinImport.mods = mods;
            }
        };
    }

    private static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) return;
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }

    // ---------------------------------------------------------------- the same as in the mod

    static JsonObject json(Path path) {
        try {
            return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void sameAsInTheMod(Path originals, String name, boolean five) {
        Path folder = originals.resolve(switch (name) {
            case "butcher" -> "Fleischer";
            case "end" -> "Ende";
            case "nether" -> "Nether";
            case "create" -> "Create";
            case "mv_woodworker" -> "MoreVillagers/Foerster";
            case "mv_engineer" -> "MoreVillagers/Ingenieur";
            case "rpg_jeweler" -> "RPG-Series/Juwelier";
            default -> ".";
        });
        Map<Integer, Object> models = new LinkedHashMap<>();
        BufferedImage cloth = null;
        for (int level = 1; level <= 5; level++) {
            String model = "stall_" + name + "_" + level + ".bbmodel";
            JsonObject file = json(Files.exists(folder.resolve("Bewegt").resolve(model)) ? folder.resolve("Bewegt").resolve(model) : folder.resolve(model));
            for (JsonElement texture : file.getAsJsonArray("textures")) if (texture.getAsJsonObject().get("name").getAsString().equals("red_wool.png")) cloth = image(texture.getAsJsonObject().get("source").getAsString());
            if (name.equals("mv_woodworker")) windows(file);
            if (name.equals("rpg_jeweler")) gem(file);
            models.put(level, Mods.create(MODEL + "BlockbenchModel", five && !file.has("groups") ? formatFive(file) : file, "tradescope"));
        }
        List<Object> who = new ArrayList<>();
        Object[] somebody = Mods.type(MODEL + "Shapes3d$Somebody").getEnumConstants();
        boolean profession = name.startsWith("mv_") || name.startsWith("rpg_"), merchant = profession || name.equals("butcher");
        if (!merchant) who.add(somebody[0]);
        if (merchant || name.equals("market")) who.add(somebody[1]);
        Map<String, Object> cloths = name.equals("market") ? Map.of("emblem_market", Map.entry("red_wool", cloth)) : Map.of();
        String path = name.replaceFirst("mv_|rpg_", ""), there = name.startsWith("mv_") ? "morevillagers" : profession ? "jewelry" : "tradescope";
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("tradescope", path);
        SkinImport.mods = mod -> mod.equals("create"); // whether it is there or not
        Object contents = Mods.call(SkinImport.class, "contents", id, models, List.of(1, 2, 3, 4, 5), who, "block/stall/", cloths);
        @SuppressWarnings("unchecked") Map<String, String> files = (Map<String, String>) Mods.call(contents, "files");
        @SuppressWarnings("unchecked") Map<String, BufferedImage> pictures = (Map<String, BufferedImage>) Mods.call(contents, "pictures");
        for (int level = 1; level <= 5; level++) sameFile(files, "assets/tradescope/tradescope/stalls/" + path + "_" + level + ".json", "assets/" + there + "/tradescope/stalls/" + path + "_" + level + ".json");
        sameFile(files, "data/tradescope/tradescope/stall_form/" + path + ".json", "data/" + there + "/tradescope/stall_form/" + path + ".json");
        List<String> moving = files.keySet().stream().filter(one -> one.endsWith(".mcmeta")).toList();
        same("own pictures that move", name.equals("create") ? 2 : 0, moving.size());
        for (String one : moving) sameFile(files, one, one);
        if (name.equals("create")) same("only own pictures", java.util.Set.of("brass_plain", "create_cloth", "emblem_create", "dial", "steam", "smoke", "water_fall", "water_pool", "water_foam", "parts"),
            pictures.keySet().stream().map(one -> one.substring(one.lastIndexOf('/') + 1).replace(".png", "")).collect(java.util.stream.Collectors.toSet()));
        check(!pictures.isEmpty(), "own pictures");
        pictures.forEach((file, image) -> {
            BufferedImage mine = image(resource(file));
            same(file + " width", mine.getWidth(), image.getWidth());
            for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < image.getHeight(); y++) if ((mine.getRGB(x, y) >>> 24 | image.getRGB(x, y) >>> 24) != 0) same(file + " at " + x + ", " + y, mine.getRGB(x, y), image.getRGB(x, y));
        });
    }

    /** The windows of the tree house say by the names of their parts what the script for the mod knows by their picture. Names are in no file that comes out. */
    private static void windows(JsonObject model) {
        for (int i = 0; i < model.getAsJsonArray("textures").size(); i++) {
            if (!model.getAsJsonArray("textures").get(i).getAsJsonObject().get("name").getAsString().equals("cabin_window.png")) continue;
            for (JsonElement one : model.getAsJsonArray("elements")) for (Map.Entry<String, JsonElement> face : one.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
                JsonElement number = face.getValue().getAsJsonObject().get("texture");
                if (number == null || number.isJsonNull() || number.getAsInt() != i) continue;
                one.getAsJsonObject().addProperty("name", "window_night_12");
                break;
            }
        }
    }

    /** The same for the large gem of the ring. Small ones on the counter have the same pictures and do not shine. */
    private static void gem(JsonObject model) {
        java.util.Set<String> inside = new java.util.HashSet<>();
        for (JsonElement group : model.getAsJsonArray("outliner")) if (group.getAsJsonObject().get("name").getAsString().equals("edelstein")) group.getAsJsonObject().getAsJsonArray("children").forEach(cube -> inside.add(cube.getAsString()));
        for (JsonElement one : model.getAsJsonArray("elements")) {
            JsonObject cube = one.getAsJsonObject();
            String name = cube.get("name").getAsString();
            if (inside.contains(cube.get("uuid").getAsString()) && (name.equals("edelstein") || name.equals("tafel"))) cube.addProperty("name", name + "_night_6");
        }
    }

    /** @param inMod where it is there. A stall for the profession of another mod says that it needs this mod, whoever reads in a model has it */
    private static void sameFile(Map<String, String> files, String path, String inMod) {
        check(files.containsKey(path), path + " is missing");
        JsonElement mine = JsonParser.parseString(files.get(path)), there = JsonParser.parseString(new String(resource(inMod), StandardCharsets.UTF_8));
        if (!path.equals(inMod)) same(inMod + " requires", "[\"" + inMod.split("/")[1] + "\"]", there.getAsJsonObject().remove("requires").toString());
        String difference = difference(there, mine, "");
        check(difference == null, path + ": " + difference);
    }

    /** Where they differ first. */
    @Nullable
    private static String difference(JsonElement a, JsonElement b, String at) {
        if (a.isJsonObject() && b.isJsonObject()) {
            if (!a.getAsJsonObject().keySet().equals(b.getAsJsonObject().keySet())) return at + " has " + a.getAsJsonObject().keySet() + " instead of " + b.getAsJsonObject().keySet();
            for (String key : a.getAsJsonObject().keySet()) {
                String found = difference(a.getAsJsonObject().get(key), b.getAsJsonObject().get(key), at + "/" + key);
                if (found != null) return found;
            }
            return null;
        }
        if (a.isJsonArray() && b.isJsonArray()) {
            if (a.getAsJsonArray().size() != b.getAsJsonArray().size()) return at + " has " + a.getAsJsonArray().size() + " in the mod, " + b.getAsJsonArray().size() + " here";
            for (int i = 0; i < a.getAsJsonArray().size(); i++) {
                String found = difference(a.getAsJsonArray().get(i), b.getAsJsonArray().get(i), at + "/" + i);
                if (found != null) return found;
            }
            return null;
        }
        boolean same = a.isJsonPrimitive() && b.isJsonPrimitive() && a.getAsJsonPrimitive().isNumber() && b.getAsJsonPrimitive().isNumber() ? a.getAsDouble() == b.getAsDouble() : a.equals(b);
        return same ? null : at + " is " + a + " in the mod, " + b + " here";
    }

    private static byte[] resource(String path) {
        try (InputStream in = SkinImport.class.getResourceAsStream("/" + path)) {
            check(in != null, path + " is not in the mod");
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BufferedImage image(byte[] bytes) {
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BufferedImage image(String source) {
        BufferedImage read = image(Base64.getDecoder().decode(source.substring(source.indexOf(',') + 1))), plain = new BufferedImage(read.getWidth(), read.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < read.getWidth(); x++) for (int y = 0; y < read.getHeight(); y++) plain.setRGB(x, y, read.getRGB(x, y));
        return plain;
    }

    /** As Blockbench 5 saves it: the groups in a list, and the second half of each in a group of its own. */
    private static JsonObject formatFive(JsonObject file) {
        JsonArray groups = new JsonArray(), tree = new JsonArray();
        for (JsonElement node : file.getAsJsonArray("outliner")) {
            if (!node.isJsonObject()) {
                tree.add(node);
                continue;
            }
            JsonObject known = node.getAsJsonObject().deepCopy(), inner = known.deepCopy(), here = new JsonObject(), there = new JsonObject();
            JsonArray children = known.getAsJsonArray("children"), first = new JsonArray(), second = new JsonArray();
            for (int i = 0; i < children.size(); i++) (i < children.size() / 2 ? first : second).add(children.get(i));
            String id = known.get("uuid").getAsString();
            known.remove("children");
            inner.remove("children");
            inner.addProperty("name", "inner");
            inner.addProperty("uuid", id + "-inner");
            groups.add(known);
            groups.add(inner);
            there.addProperty("uuid", id + "-inner");
            there.add("children", second);
            first.add(there);
            here.addProperty("uuid", id);
            here.add("children", first);
            tree.add(here);
        }
        file.getAsJsonObject("meta").addProperty("format_version", "5.0");
        file.add("groups", groups);
        file.add("outliner", tree);
        return file;
    }

    // ---------------------------------------------------------------- small models made here

    /** A counter, somebody behind it, and what a test adds. */
    static final class Model {
        final JsonObject file = new JsonObject();
        final Map<String, JsonArray> groups = new LinkedHashMap<>();
        final JsonArray elements = new JsonArray(), textures = new JsonArray();

        Model() {
            JsonObject meta = new JsonObject();
            meta.addProperty("format_version", "4.10");
            file.add("meta", meta);
            file.add("elements", elements);
            file.add("textures", textures);
            picture("my wood", "", 16, 16); // 0
            picture("oak_planks", "C:\\pack\\assets\\minecraft\\textures\\block\\oak_planks.png", 16, 16); // 1
            cube("counter", "front", 0, -20, 0, -12, 20, 14, -4);
            cube("figure", "body", 1, -4, 0, 4, 4, 12, 8);
        }

        JsonObject picture(String name, String path, int width, int height) {
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            for (int x = 0; x < width; x++) for (int y = 0; y < height; y++) image.setRGB(x, y, 0xFF000000 | name.hashCode() & 0xFFFFFF);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try {
                ImageIO.write(image, "png", bytes);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            JsonObject texture = new JsonObject();
            texture.addProperty("name", name + ".png");
            texture.addProperty("path", path);
            texture.addProperty("uv_width", 16);
            texture.addProperty("uv_height", 16);
            texture.addProperty("source", "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray()));
            textures.add(texture);
            return texture;
        }

        JsonObject cube(String group, String name, int picture, double... box) {
            JsonObject cube = new JsonObject(), faces = new JsonObject();
            JsonArray from = new JsonArray(), to = new JsonArray();
            for (int i = 0; i < 3; i++) {
                from.add(box[i]);
                to.add(box[i + 3]);
            }
            cube.addProperty("name", name);
            cube.addProperty("type", "cube");
            cube.addProperty("uuid", "part-" + elements.size());
            cube.add("from", from);
            cube.add("to", to);
            for (String side : List.of("north", "east", "south", "west", "up", "down")) {
                JsonObject face = new JsonObject();
                JsonArray uv = new JsonArray();
                for (int one : new int[] {0, 0, 16, 16}) uv.add(one);
                face.add("uv", uv);
                face.addProperty("texture", picture);
                faces.add(side, face);
            }
            cube.add("faces", faces);
            elements.add(cube);
            groups.computeIfAbsent(group, key -> new JsonArray()).add(cube.get("uuid"));
            return cube;
        }

        /** So a test can change the groups as well. No part can be added after that. */
        void tree() {
            JsonArray tree = new JsonArray();
            groups.forEach((group, children) -> {
                JsonObject node = new JsonObject();
                node.addProperty("name", group);
                node.addProperty("uuid", "group-" + group);
                node.add("children", children);
                if (group.equals("turned")) node.add("rotation", array(0, 45, 0));
                tree.add(node);
            });
            file.add("outliner", tree);
        }

        void save(String name) {
            if (!file.has("outliner")) tree();
            write(name, file.toString());
        }
    }

    static JsonArray array(double... values) {
        JsonArray array = new JsonArray();
        for (double value : values) array.add(value);
        return array;
    }

    private static void write(String name, String text) {
        try {
            Path path = SkinImport.folder().resolve(name + ".bbmodel");
            Files.createDirectories(path.getParent());
            Files.writeString(path, text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static SkinImport.Result run(String name, boolean replace) {
        return SkinImport.run(name, ResourceLocation.fromNamespaceAndPath("my_pack", "look"), replace);
    }

    /** The keys of the messages, without the name of the file around them. */
    static List<String> keys(List<Component> messages) {
        return messages.stream().map(message -> {
            TranslatableContents text = (TranslatableContents) message.getContents();
            if (text.getKey().endsWith(".in_file")) text = (TranslatableContents) ((Component) text.getArgs()[1]).getContents();
            return text.getKey().substring("tradescope.skin.import.".length());
        }).sorted().toList();
    }

    // ---------------------------------------------------------------- what is wrong

    private static void wrong() {
        SkinImport.pictures = picture -> picture.getPath().equals("block/oak_planks");
        Model model = new Model();
        model.cube("roof", "beam", 0, 10, 60, -8, 29, 62, 8); // 5 too far to the left, seen from the front
        model.cube("roof", "beam", 0, -29, 60, -8, -10, 62, 8);
        model.cube("roof", "top", 0, -4, 78, -4, 4, 83.5, 4);
        model.cube("roof", "foot", 0, -4, -3, -14, 4, 2, -12);
        model.cube("roof", "edge", 0, -4, 60, -20, 4, 62, -10);
        model.cube("roof", "edge", 0, -4, 60, 10, 4, 62, 20);
        model.cube("roof", "bent", 0, -4, 50, -4, 4, 52, 4).add("rotation", array(0, 30, 0));
        model.cube("roof", "twisted", 0, -4, 50, -4, 4, 52, 4).add("rotation", array(22.5, 45, 0));
        model.cube("roof", "large", 0, -4, 50, -4, 4, 52, 4).addProperty("rescale", true);
        model.cube("roof", "net", 0, -4, 50, -4, 4, 52, 4).addProperty("type", "mesh");
        model.cube("turned", "sign", 0, -4, 50, -4, 4, 52, 4);
        model.cube("animated_wheel", "wheel", 0, -4, 50, -4, 4, 52, 4);
        model.cube("click_bell", "bell", 0, -4, 50, -4, 4, 52, 4);
        model.cube("lanterns", "stone", 0, -4, 50, -4, 4, 52, 4);
        model.picture("nothing", "C:/x/assets/minecraft/textures/block/nothing.png", 16, 16);
        model.cube("roof", "strange", 2, -4, 50, -4, 4, 52, 4);
        model.picture("film", "", 16, 60);
        model.cube("roof", "film", 3, -4, 50, -4, 4, 52, 4);
        model.picture("lost", "", 16, 16).remove("source");
        model.cube("roof", "lost", 4, -4, 50, -4, 4, 52, 4);
        model.cube("roof", "none", 9, -4, 50, -4, 4, 52, 4);
        JsonObject animation = new JsonObject();
        animation.addProperty("name", "spin");
        JsonArray animations = new JsonArray();
        animations.add(animation);
        model.file.add("animations", animations);
        model.save("wrong");
        SkinImport.Result result = run("wrong", false);
        same("problems", List.of("angle", "animation_name", "beyond.above", "beyond.back", "beyond.below", "beyond.front", "beyond.left", "beyond.right", "click_alone", "group_turned", "mesh", "moving_picture", "no_lamp", "no_picture", "not_embedded", "old_format", "scaled", "two_axes",
            "unknown_picture"), keys(result.problems()));
        String all = String.join("\n", result.problems().stream().map(Component::getString).toList());
        for (String part : List.of("Part \"beam\" (at 19.5, 61, 0 in the group \"roof\") is 5 pixels too far to the left (seen from the front, +X)", "is turned by 30 degrees", "minecraft:block/nothing", "\"click_bell\"")) check(all.contains(part), "\"" + part + "\" is not in\n" + all);
        check(!Files.exists(SkinImport.packs()), "nothing is written if something is wrong");

        Model nobody = new Model();
        nobody.groups.remove("figure");
        nobody.save("nobody");
        same("nobody", List.of("no_figure"), keys(run("nobody", false).problems()));
        Model full = new Model();
        full.cube("boxes", "box", 0, -24, 0, -4, 24, 40, 16);
        full.save("full");
        same("full", List.of("no_room_for_figure"), keys(run("full", false).problems()));
        // A server without pictures of the game says so, and goes on
        SkinImport.pictures = picture -> null;
        Model fine = new Model();
        fine.cube("roof", "planks", 1, -20, 60, -10, 20, 62, 10);
        fine.save("fine");
        SkinImport.Result unknown = run("fine", false);
        same("fine", List.of(), keys(unknown.problems()));
        same("fine", List.of("not_checked"), keys(unknown.notes()));
    }

    private static void broken() {
        for (String text : List.of("", "no json", "[]", "{}", "{\"meta\":{},\"elements\":[],\"outliner\":[\"nobody\"]}", "{\"meta\":{\"format_version\":\"6.0\"},\"elements\":[],\"outliner\":[{\"uuid\":\"a\",\"children\":[]}]}", "{\"meta\":3,\"elements\":7}")) {
            write("broken", text);
            SkinImport.Result result = run("broken", false);
            same(text, List.of("no_model"), keys(result.problems()));
        }
        check(!Files.exists(SkinImport.packs()), "nothing is written");
    }

    // ---------------------------------------------------------------- files

    private static void outside() {
        new Model().save("../outside");
        for (String name : List.of("../outside", "..\\outside", "..", ".", "", "/", "C:", SkinImport.folder().resolve("../outside").toString())) same(name, List.of("no_file"), keys(run(name, false).problems()));
        new Model().save("inside");
        for (String id : List.of("my_pack:../look", "my_pack:a/b", "..:look", "my_pack:.look", "my_pack:look.")) same(id, List.of("bad_name"), keys(SkinImport.run("inside", ResourceLocation.parse(id), false).problems()));
        check(!Files.exists(SkinImport.packs()), "nothing is written");
        try {
            Files.delete(SkinImport.folder().resolve("../outside.bbmodel"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        same("sources", List.of("inside"), SkinImport.sources());
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void replaced() {
        new Model().save("stall");
        SkinImport.Result first = run("stall", false);
        same("problems", List.of(), keys(first.problems()));
        check(!first.exists(), "it is new");
        Path look = first.pack().resolve("data/my_pack/tradescope/stall_skins/look.json"), form = first.pack().resolve("data/my_pack/tradescope/stall_form/look.json");
        String before = read(form);
        try {
            Files.writeString(look, "{\"name\":\"Mine\"}");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Model larger = new Model();
        larger.cube("posts", "post", 0, -22, 0, -12, -20, 60, -10);
        larger.save("stall");
        SkinImport.Result second = run("stall", false);
        check(second.exists(), "it asks first");
        same("form", before, read(form));
        SkinImport.Result third = run("stall", true);
        check(!third.exists() && third.problems().isEmpty(), "replaced");
        check(!before.equals(read(form)), "the new model is there");
        same("written by hand", "{\"name\":\"Mine\"}", read(look));
    }

    private static List<String> files(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).map(path -> folder.relativize(path).toString().replace('\\', '/')).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void pictures() {
        SkinImport.pictures = picture -> true;
        Model model = new Model();
        model.cube("roof", "planks", 1, -20, 60, -10, 20, 62, 10);
        model.picture("pig", "D:/game/assets/minecraft/textures/entity/pig/pig.png", 64, 64);
        model.cube("counter", "sign", 2, -4, 14, -10, 4, 20, -9);
        JsonObject create = model.picture("casing", "", 16, 16);
        create.addProperty("namespace", "create");
        create.addProperty("folder", "block");
        model.cube("counter", "casing", 3, 6, 14, -10, 10, 18, -6);
        SkinImport.original = (picture, image) -> picture.toString().equals("minecraft:block/stone");
        model.picture("stone", "C:/Users/me/Desktop/stone.png", 16, 16); // copied out of the game first
        model.cube("counter", "stone", 4, 6, 18, -10, 10, 20, -6);
        model.save("pictures");
        SkinImport.Result result = run("pictures", false);
        same("problems", List.of(), keys(result.problems()));
        same("pictures", List.of("assets/my_pack/textures/block/stall/look/my_wood.png"), files(result.pack()).stream().filter(path -> path.endsWith(".png")).toList());
        JsonObject textures = json(result.pack().resolve("assets/my_pack/tradescope/stalls/look_1.json")).getAsJsonObject("textures");
        same("planks", "minecraft:block/oak_planks", textures.get("oak_planks").getAsString());
        same("mod", "create:block/casing", textures.get("casing").getAsString());
        same("own", "my_pack:block/stall/look/my_wood", textures.get("my_wood").getAsString());
        same("a copy", "minecraft:block/stone", textures.get("stone").getAsString());
        same("pig", "tradescope:stall/entity/pig/pig", textures.get("pig").getAsString());
        JsonArray sources = json(result.pack().resolve("assets/my_pack/tradescope/stall_pictures/look.json")).getAsJsonArray("sources");
        check(files(result.pack()).stream().noneMatch(path -> path.startsWith("assets/minecraft/")), "nothing under the name of the game");
        same("atlas", 1, sources.size());
        same("atlas", "tradescope:from_game", sources.get(0).getAsJsonObject().get("type").getAsString());
        same("names in the pack", List.of(), files(result.pack()).stream().filter(path -> !path.equals(path.toLowerCase(java.util.Locale.ROOT)) || path.contains(" ")).toList());
    }

    /** KubeJS has one folder "assets" for everything. Two looks out of the same template have pictures with the same names, and both need one the atlas for blocks does not have. */
    private static void together() {
        SkinImport.pictures = picture -> true;
        Path all = SkinImport.packs().resolve("kubejs");
        Map<String, Integer> colors = new LinkedHashMap<>();
        String mine = "{\"sources\": []}"; // somebody has a file of their own there already
        try {
            Files.createDirectories(all.resolve("assets/minecraft/atlases"));
            Files.writeString(all.resolve("assets/minecraft/atlases/blocks.json"), mine);
            for (String name : List.of("red", "blue")) {
                Model model = new Model();
                JsonObject cloth = model.picture(name, "", 16, 16); // painted differently ...
                cloth.addProperty("name", "cloth.png"); // ... under the same name
                model.cube("roof", "cloth", 2, -20, 60, -10, 20, 62, 10);
                model.picture(name.equals("red") ? "dragon" : "wither", "D:/game/assets/minecraft/textures/entity/" + (name.equals("red") ? "enderdragon/dragon" : "wither/wither") + ".png", 64, 64);
                model.cube("roof", "head", 3, -4, 62, -4, 4, 70, 4);
                model.save(name);
                SkinImport.Result result = SkinImport.run(name, ResourceLocation.fromNamespaceAndPath("my_pack", name), false);
                same("problems", List.of(), keys(result.problems()));
                colors.put(name, 0xFF000000 | name.hashCode() & 0xFFFFFF);
                for (String file : files(result.pack())) {
                    Path to = all.resolve(file);
                    Files.createDirectories(to.getParent());
                    Files.copy(result.pack().resolve(file), to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
            same("the file of somebody else", mine, read(all.resolve("assets/minecraft/atlases/blocks.json")));
            List<String> sprites = new ArrayList<>();
            for (String file : files(all)) if (file.contains("/stall_pictures/")) for (JsonElement source : json(all.resolve(file)).getAsJsonArray("sources")) sprites.add(source.getAsJsonObject().get("sprite").getAsString());
            for (String name : colors.keySet()) {
                JsonObject textures = json(all.resolve("assets/my_pack/tradescope/stalls/" + name + "_1.json")).getAsJsonObject("textures");
                ResourceLocation cloth = ResourceLocation.parse(textures.get("cloth").getAsString());
                BufferedImage image = image(Files.readAllBytes(all.resolve("assets/" + cloth.getNamespace() + "/textures/" + cloth.getPath() + ".png")));
                same("the cloth of " + name, colors.get(name), image.getRGB(3, 3));
                String head = textures.get(name.equals("red") ? "dragon" : "wither").getAsString();
                check(sprites.contains(head), "nobody brings " + head + " into the atlas, only " + sprites);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void levels() {
        Model low = new Model(), high = new Model();
        high.cube("posts", "post", 0, -22, 0, -12, -20, 60, -10);
        low.save("tower/tower_2");
        high.save("tower/tower_4");
        SkinImport.Result result = run("tower", false);
        same("problems", List.of(), keys(result.problems()));
        same("levels", List.of(2, 2, 2, 4, 4), result.levels());
        JsonArray tiers = json(result.pack().resolve("data/my_pack/tradescope/stall_form/look.json")).getAsJsonArray("tiers");
        for (int i = 0; i < 5; i++) same("level " + (i + 1), tiers.get(i < 3 ? 0 : 3), tiers.get(i));
        check(!tiers.get(0).equals(tiers.get(3)), "two models");
        new Model().save("alone");
        same("a single file", List.of(1, 1, 1, 1, 1), SkinImport.run("alone", ResourceLocation.fromNamespaceAndPath("my_pack", "alone"), false).levels());
        same("sources", List.of("alone", "tower"), SkinImport.sources());
    }

    /** _glow and _night with and without a number, and what is shown while it does not shine. */
    private static void evening() {
        SkinImport.pictures = picture -> true;
        Model model = new Model();
        model.picture("window", "", 16, 16); // 2
        model.picture("window_off", "", 16, 16); // 3
        model.picture("redstone_lamp_on", "x/assets/minecraft/textures/block/redstone_lamp_on.png", 16, 16); // 4
        model.cube("deco", "left_night_12", 2, -20, 20, 0, -16, 24, 4);
        model.cube("deco", "right_night", 0, 10, 20, 0, 14, 24, 4);
        model.cube("deco", "star_glow_9", 0, -20, 40, 0, -16, 44, 4);
        model.cube("deco", "bulb", 4, 10, 60, 0, 14, 64, 4);
        model.cube("deco", "plain", 2, 0, 60, 0, 4, 64, 4);
        model.save("evening");
        SkinImport.Result result = run("evening", false);
        same("problems", List.of(), keys(result.problems()));
        JsonObject look = json(result.pack().resolve("assets/my_pack/tradescope/stalls/look_1.json"));
        same("other pictures", "{\"redstone_lamp_on\":\"redstone_lamp\",\"window\":\"window_off\"}", look.get("dark").toString());
        same("lamp", "minecraft:block/redstone_lamp", look.getAsJsonObject("textures").get("redstone_lamp").getAsString());
        List<String> shining = new ArrayList<>();
        for (JsonElement one : look.getAsJsonArray("elements")) shining.add((one.getAsJsonObject().has("glow") ? "glow" : "") + (one.getAsJsonObject().has("night") ? " night" : ""));
        same("what shines", List.of("", "glow night", "glow night", "glow", "glow", ""), shining);
        same("light", "[{\"at\":[-18,22,2],\"level\":12,\"night\":true},{\"at\":[-18,42,2],\"level\":9},{\"at\":[12,62,2],\"level\":15}]",
            json(result.pack().resolve("data/my_pack/tradescope/stall_form/look.json")).getAsJsonArray("tiers").get(0).getAsJsonObject().get("lights").toString());
        Model wrong = new Model();
        wrong.picture("window", "", 16, 16);
        wrong.picture("window_off", "", 32, 32);
        wrong.cube("deco", "left_night", 2, -20, 20, 0, -16, 24, 4);
        wrong.save("wrong");
        same("two sizes", List.of("dark_picture"), keys(run("wrong", true).problems()));
    }

    private static void english() {
        SkinImport.pictures = picture -> true;
        Model model = new Model();
        model.picture("lantern", "x/assets/minecraft/textures/block/lantern.png", 16, 16); // 2
        model.picture("red_candle_lit", "x/assets/minecraft/textures/block/red_candle_lit.png", 16, 16); // 3
        model.picture("fire_0", "x/assets/minecraft/textures/block/fire_0.png", 16, 16); // 4
        model.cube("lanterns", "glass", 2, 7, 41, 5, 13, 48, 11);
        model.cube("lanterns", "chain", 2, 9, 50, 7, 11, 56, 9);
        model.cube("lanterns", "glass", 2, -13, 14, -11, -7, 21, -5);
        model.cube("candles", "wax", 3, 5, 14, -9, 7, 19, -7); // two candles
        model.cube("candles", "wax", 3, 9, 14, -10, 11, 20, -8);
        model.cube("counter", "gem_glow", 0, 0, 14, -9, 2, 16, -7);
        model.cube("smoke", "smoke", 0, 14, 40, 8, 16, 60, 10);
        model.cube("fire", "fire", 4, -20, 0, 6, -12, 10, 14);
        model.save("lamps");
        SkinImport.Result result = run("lamps", false);
        same("problems", List.of(), keys(result.problems()));
        JsonObject form = json(result.pack().resolve("data/my_pack/tradescope/stall_form/look.json")).getAsJsonArray("tiers").get(0).getAsJsonObject();
        JsonArray lamps = form.getAsJsonArray("lamps");
        same("lamps", 3, lamps.size());
        same("hanging", "true", lamps.get(0).getAsJsonObject().getAsJsonObject("block").getAsJsonObject("Properties").get("hanging").getAsString());
        same("hanging", array(2, 40, 0), lamps.get(0).getAsJsonObject().getAsJsonArray("at"));
        same("standing", "false", lamps.get(1).getAsJsonObject().getAsJsonObject("block").getAsJsonObject("Properties").get("hanging").getAsString());
        same("standing", array(-18, 14, -16), lamps.get(1).getAsJsonObject().getAsJsonArray("at"));
        same("candles", "2", lamps.get(2).getAsJsonObject().getAsJsonObject("block").getAsJsonObject("Properties").get("candles").getAsString());
        same("candles", "minecraft:red_candle", lamps.get(2).getAsJsonObject().getAsJsonObject("block").get("Name").getAsString());
        same("candles", array(0, 14, -16), lamps.get(2).getAsJsonObject().getAsJsonArray("at"));
        same("smoke", array(15, 40, 9), form.getAsJsonArray("smoke"));
        same("fire", 15, form.getAsJsonArray("lights").get(0).getAsJsonObject().get("level").getAsInt());
        same("fire", "flame", form.getAsJsonArray("sparks").get(0).getAsJsonObject().get("kind").getAsString());
        JsonArray elements = json(result.pack().resolve("assets/my_pack/tradescope/stalls/look_1.json")).getAsJsonArray("elements");
        same("elements", 3, elements.size()); // the counter, the gem and the fire: lamps, figure and smoke come from the game
        check(!elements.get(0).getAsJsonObject().has("glow"), "the counter does not shine");
        check(elements.get(1).getAsJsonObject().has("glow"), "a name that ends with _glow shines");
        check(elements.get(2).getAsJsonObject().has("flame"), "fire");
        for (JsonElement box : form.getAsJsonArray("boxes")) check(box.getAsJsonArray().get(2).getAsDouble() < 0, "nobody bumps into fire: " + box);
    }
}
