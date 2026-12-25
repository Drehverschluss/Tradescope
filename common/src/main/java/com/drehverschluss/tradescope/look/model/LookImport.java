package com.drehverschluss.tradescope.look.model;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.look.Requires;
import com.drehverschluss.tradescope.look.model.ModelCheck.Findings;
import com.drehverschluss.tradescope.look.model.Shapes3d.Somebody;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallData;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.imageio.ImageIO;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

/**
 * Makes a pack out of models from Blockbench: a folder with data and assets that works as a data pack and as a resource pack, also inside of kubejs. It reads only from
 * {@code config/tradescope/looks} and writes only to {@code config/tradescope/look_packs}, and it never replaces something without being told to.
 */
public final class LookImport {
    /** For somebody who does not say what the new look is called. */
    private static final String USUAL_NAMESPACE = "my_looks", END = ".bbmodel";
    private static final Pattern FILE = Pattern.compile("(.*?)(?:_?([1-5]))?\\.bbmodel"), NAME = Pattern.compile("[a-z0-9_-][a-z0-9_-]*(\\.[a-z0-9_-]+)*");
    private static final long LARGEST = 32_000_000;
    private static final Gson LINES = new GsonBuilder().disableHtmlEscaping().create(), PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    /** Set by the client: does the game or a mod have this picture? A dedicated server has no pictures of the game, there nobody can tell (null). */
    public static Function<ResourceLocation, Boolean> pictures = picture -> null;

    /** Is there a mod with this name? Pictures nearly always lie under the name of their mod. A look with some of them needs it. */
    public static Predicate<String> mods = name -> !name.equals(ResourceLocation.DEFAULT_NAMESPACE) && !name.equals(Constants.MOD_ID) && Services.PLATFORM.isModLoaded(name);

    /** Set by the client: is this exactly the picture of the game with this name? */
    public static BiPredicate<ResourceLocation, BufferedImage> original = (picture, image) -> false;

    /**
     * @param problems why nothing was written, empty if the pack is there or if it only needs a yes
     * @param exists   there is such a pack already, and nobody has said that it can be replaced
     * @param levels   for each of the five levels the one whose model it uses
     */
    public record Result(ResourceLocation id, List<Component> problems, List<Component> notes, Path pack, boolean exists, List<Integer> levels, boolean forProfession) {}

    private LookImport() {}

    public static Path folder() {
        return Services.PLATFORM.configFolder().resolve("tradescope/looks");
    }

    public static Path packs() {
        return Services.PLATFORM.configFolder().resolve("tradescope/look_packs");
    }

    /** As somebody finds it in the folder of the game: config/tradescope/looks. */
    public static String shown(Path path) {
        return ("config/" + Services.PLATFORM.configFolder().relativize(path)).replace('\\', '/');
    }

    // ---------------------------------------------------------------- what there is to read

    /** Folders with models, and models beside each other: "dragon" for dragon.bbmodel, dragon_1.bbmodel and so on. */
    public static List<String> sources() {
        TreeSet<String> names = new TreeSet<>();
        for (Path path : list(folder())) {
            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                if (list(path).stream().anyMatch(LookImport::isModel)) names.add(path.getFileName().toString());
            } else if (isModel(path)) names.add(base(path));
        }
        return List.copyOf(names);
    }

    private static List<Path> list(Path folder) {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.sorted().toList();
        } catch (IOException e) {
            Constants.LOG.warn("{} cannot be read", folder, e);
            return List.of();
        }
    }

    private static boolean isModel(Path path) {
        return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && path.getFileName().toString().endsWith(END);
    }

    private static String base(Path path) {
        Matcher matcher = FILE.matcher(path.getFileName().toString());
        return matcher.matches() && !matcher.group(1).isEmpty() ? matcher.group(1) : path.getFileName().toString().replace(END, "");
    }

    /** By level. The name is only compared with what really lies there, so it can never lead out of the folder. A file without a number is for the first level. */
    private static TreeMap<Integer, Path> files(String source) {
        List<Path> found = new ArrayList<>();
        for (Path path : list(folder())) {
            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && path.getFileName().toString().equals(source)) list(path).stream().filter(LookImport::isModel).forEach(found::add);
            else if (isModel(path) && base(path).equals(source)) found.add(path);
        }
        TreeMap<Integer, Path> levels = new TreeMap<>();
        for (Path path : found) {
            Matcher matcher = FILE.matcher(path.getFileName().toString());
            levels.putIfAbsent(matcher.matches() && matcher.group(2) != null ? Integer.parseInt(matcher.group(2)) : 1, path);
        }
        return levels;
    }

    /** What the look is called if nobody says it, or only half of it. */
    public static ResourceLocation id(String source, @Nullable ResourceLocation wanted) {
        if (wanted != null && (!wanted.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) || BuiltInRegistries.VILLAGER_PROFESSION.containsKey(wanted))) return wanted;
        String name = (wanted != null ? wanted.getPath() : source).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_");
        return ResourceLocation.fromNamespaceAndPath(USUAL_NAMESPACE, name);
    }

    // ---------------------------------------------------------------- the whole way

    /** Takes a moment, so not on the server thread. It only looks at files and at what never changes while the game runs. */
    public static Result run(String source, ResourceLocation id, boolean replace) {
        List<Component> problems = new ArrayList<>(), notes = new ArrayList<>();
        boolean profession = BuiltInRegistries.VILLAGER_PROFESSION.containsKey(id);
        Path pack = packs().resolve(id.getNamespace() + "-" + id.getPath());
        if (!NAME.matcher(id.getNamespace()).matches() || !NAME.matcher(id.getPath()).matches()) return new Result(id, List.of(text("bad_name", id.toString())), notes, packs(), false, List.of(), profession);
        TreeMap<Integer, Path> files = files(source);
        if (files.isEmpty()) return new Result(id, List.of(text("no_file", source, shown(folder()))), notes, pack, false, List.of(), profession);
        List<Somebody> who = profession ? List.of(Somebody.VILLAGER) : List.of(Somebody.OWNER);
        Map<Integer, BlockbenchModel> models = new LinkedHashMap<>();
        files.forEach((level, path) -> {
            BlockbenchModel model = read(path, id, problems);
            if (model == null) return;
            Findings findings = new Findings();
            for (ModelCheck check : ModelChecks.ALL) check.look(new ModelCheck.Subject(model, who, pictures), findings);
            findings.problems.forEach(one -> problems.add(files.size() == 1 ? one : text("in_file", path.getFileName().toString(), one)));
            findings.notes.forEach(one -> notes.add(files.size() == 1 ? one : text("in_file", path.getFileName().toString(), one)));
            models.put(level, model);
        });
        List<Integer> levels = new ArrayList<>();
        for (int level = 1; level <= StallData.TIERS; level++) levels.add(files.floorKey(level) != null ? files.floorKey(level) : files.firstKey());
        if (!problems.isEmpty()) return new Result(id, problems, notes, pack, false, levels, profession);
        if (Files.exists(pack, LinkOption.NOFOLLOW_LINKS) && !replace) return new Result(id, problems, notes, pack, true, levels, profession);
        try {
            write(pack, id, contents(id, models, levels, who, "block/stall/" + id.getPath() + "/", Map.of()), profession);
        } catch (IOException e) {
            Constants.LOG.error("The pack {} cannot be written", pack, e);
            problems.add(text("not_written", shown(pack)));
        }
        return new Result(id, problems, notes, pack, false, levels, profession);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("tradescope.look.import." + key, args);
    }

    @Nullable
    private static BlockbenchModel read(Path path, ResourceLocation id, List<Component> problems) {
        try {
            if (Files.size(path) > LARGEST) throw new IOException("larger than " + LARGEST / 1_000_000 + " MB");
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                BlockbenchModel model = new BlockbenchModel(GsonHelper.parse(reader), id.getNamespace());
                model.pictures.replaceAll(LookImport::fromGame);
                return model;
            }
        } catch (IOException | RuntimeException e) { // whatever is wrong with the file: somebody has to read it, and the game goes on
            Constants.LOG.warn("{} is no model of Blockbench that can be read", path, e);
            problems.add(text("in_file", path.getFileName().toString(), text("no_model", String.valueOf(e.getMessage()))));
            return null;
        }
    }

    /** Somebody copied a picture of the game to another folder first. It must not get into the pack, so it is taken from the game like all others. */
    private static BlockbenchModel.Picture fromGame(BlockbenchModel.Picture picture) {
        if (picture.game() == null && picture.image() != null) for (String folder : new String[] {"block/", "item/"}) {
            ResourceLocation game = ResourceLocation.tryBuild(ResourceLocation.DEFAULT_NAMESPACE, folder + picture.name());
            if (game != null && original.test(game, picture.image())) return picture.with(game);
        }
        return picture;
    }

    // ---------------------------------------------------------------- the pack

    /** Everything that is in the pack of a look, by its place in it. Pictures and files. */
    record Contents(Map<String, String> files, Map<String, BufferedImage> pictures, Set<String> mods) {}

    /**
     * @param folder of the own pictures. Every look has its own one: several of them can lie in one pack, and those out of the same template have pictures with the same names
     */
    static Contents contents(ResourceLocation id, Map<Integer, BlockbenchModel> models, List<Integer> levels, List<Somebody> who, String folder, Map<String, Map.Entry<String, BufferedImage>> cloths) {
        ModelConverter.Shared shared = new ModelConverter.Shared(id, folder, new TreeMap<>(), new TreeMap<>(), new TreeMap<>(), new TreeSet<>(), cloths);
        Map<Integer, ModelConverter.Level> made = new LinkedHashMap<>();
        models.forEach((level, model) -> made.put(level, ModelConverter.convert(model, shared, who)));
        Map<String, String> files = new LinkedHashMap<>();
        JsonArray tiers = new JsonArray();
        for (int level = 1; level <= StallData.TIERS; level++) {
            ModelConverter.Level one = made.get(levels.get(level - 1));
            files.put("assets/" + id.getNamespace() + "/tradescope/stalls/" + id.getPath() + "_" + level + ".json", lines(one.look()));
            tiers.add(one.form());
        }
        files.put("data/" + id.getNamespace() + "/tradescope/stall_form/" + id.getPath() + ".json", form(tiers, shared.mods()));
        if (!shared.atlas().isEmpty()) {
            JsonObject atlas = new JsonObject();
            if (!shared.mods().isEmpty()) atlas.add(Requires.WORD, ModelConverter.words(shared.mods()));
            JsonArray sources = new JsonArray();
            shared.atlas().values().forEach(sources::add);
            atlas.add("sources", sources);
            files.put("assets/" + id.getNamespace() + "/tradescope/stall_pictures/" + id.getPath() + ".json", PRETTY.toJson(atlas) + "\n");
        }
        Map<String, BufferedImage> pictures = new LinkedHashMap<>();
        shared.pictures().forEach((name, image) -> pictures.put("assets/" + id.getNamespace() + "/textures/" + folder + name + ".png", image));
        shared.frames().forEach((name, time) -> files.put("assets/" + id.getNamespace() + "/textures/" + folder + name + ".png.mcmeta", "{\"animation\": {\"frametime\": " + time + "}}\n"));
        return new Contents(files, pictures, shared.mods());
    }

    /** One part of the model in every line, so somebody can read it and change a word. */
    private static String lines(JsonObject look) {
        StringBuilder text = new StringBuilder("{\n");
        if (look.has(Requires.WORD)) text.append("  \"requires\": ").append(LINES.toJson(look.get(Requires.WORD))).append(",\n");
        text.append("  \"textures\": ").append(LINES.toJson(look.get("textures")));
        if (look.has("dark")) text.append(",\n  \"dark\": ").append(LINES.toJson(look.get("dark")));
        rows(text, "elements", "  ", look.getAsJsonArray("elements"), LINES::toJson);
        if (look.has("moving")) rows(text, "moving", "  ", look.getAsJsonArray("moving"), one -> group(one.getAsJsonObject(), "    "));
        if (look.has("animations")) rows(text, "animations", "  ", look.getAsJsonArray("animations"), one -> animation(one.getAsJsonObject()));
        return text.append("\n}\n").toString();
    }

    private static void rows(StringBuilder text, String name, String deep, JsonArray rows, Function<JsonElement, String> row) {
        text.append(",\n").append(deep).append('"').append(name).append("\": [\n");
        for (int i = 0; i < rows.size(); i++) text.append(deep).append("  ").append(row.apply(rows.get(i))).append(i + 1 < rows.size() ? ",\n" : "\n");
        text.append(deep).append(']');
    }

    /** A group that moves, with its inner groups below it. */
    private static String group(JsonObject group, String deep) {
        StringBuilder text = new StringBuilder("{\n").append(deep).append("  ").append(fields(group, "name", "pivot", "rotation"));
        if (group.has("elements")) rows(text, "elements", deep + "  ", group.getAsJsonArray("elements"), LINES::toJson);
        if (group.has("parts")) rows(text, "parts", deep + "  ", group.getAsJsonArray("parts"), one -> group(one.getAsJsonObject(), deep + "    "));
        return text.append('\n').append(deep).append('}').toString();
    }

    /** One line for every curve. */
    private static String animation(JsonObject animation) {
        List<String> groups = animation.getAsJsonObject("parts").entrySet().stream().map(group -> "      " + LINES.toJson(group.getKey()) + ": {\n"
            + String.join(",\n", group.getValue().getAsJsonObject().entrySet().stream().map(curve -> "        " + LINES.toJson(curve.getKey()) + ": " + LINES.toJson(curve.getValue())).toList()) + "\n      }").toList();
        List<String> fields = Stream.of("name", "loop", "length", "tempo", "sounds").filter(animation::has).toList();
        return "{" + fields(animation, fields.toArray(String[]::new)) + ", \"parts\": {" + (groups.isEmpty() ? "" : "\n" + String.join(",\n", groups) + "\n    ") + "}}";
    }

    private static String fields(JsonObject json, String... names) {
        return String.join(", ", Stream.of(names).map(name -> "\"" + name + "\": " + LINES.toJson(json.get(name))).toList());
    }

    private static String form(JsonArray tiers, Set<String> mods) {
        StringBuilder text = new StringBuilder("{\n").append(mods.isEmpty() ? "" : "  \"requires\": " + LINES.toJson(ModelConverter.words(mods)) + ",\n").append("  \"tiers\": [\n");
        for (int i = 0; i < tiers.size(); i++) {
            List<String> lines = tiers.get(i).getAsJsonObject().entrySet().stream().map(one -> "      \"" + one.getKey() + "\": " + LINES.toJson(one.getValue())).toList();
            text.append("    {\n").append(String.join(",\n", lines)).append(i + 1 < tiers.size() ? "\n    },\n" : "\n    }\n");
        }
        return text.append("  ]\n}\n").toString();
    }

    private static void write(Path pack, ResourceLocation id, Contents contents, boolean profession) throws IOException {
        for (Map.Entry<String, String> file : contents.files.entrySet()) write(pack.resolve(file.getKey()), file.getValue());
        for (Map.Entry<String, BufferedImage> picture : contents.pictures.entrySet()) {
            Path path = pack.resolve(picture.getKey());
            Files.createDirectories(path.getParent());
            if (!ImageIO.write(picture.getValue(), "png", path.toFile())) throw new IOException("no way to write pictures");
        }
        write(pack.resolve("pack.mcmeta"), "{\n  \"pack\": {\n    \"description\": \"Market stall: " + id.getPath() + "\",\n    \"pack_format\": 34,\n    \"supported_formats\": [34, 48]\n  }\n}\n");
        // Name, hint and how to unlock it are written by hand, so they are never replaced. The stall of a profession needs no such file.
        Path look = pack.resolve("data/" + id.getNamespace() + "/tradescope/stall_looks/" + id.getPath() + ".json");
        if (profession || Files.exists(look)) return;
        JsonObject json = new JsonObject();
        String name = id.getPath().replace('_', ' ');
        json.addProperty("name", name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1));
        json.addProperty("hint", "There from the beginning");
        json.addProperty("order", 100);
        json.addProperty("unlock", "always");
        if (!contents.mods.isEmpty()) json.add(Requires.WORD, ModelConverter.words(contents.mods));
        write(look, PRETTY.toJson(json) + "\n");
    }

    private static void write(Path path, String text) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, text, StandardCharsets.UTF_8);
    }
}
