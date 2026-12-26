package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.look.Requires;
import com.drehverschluss.tradescope.platform.Services;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;

/**
 * Reads what items can be asked about out of {@code data/<namespace>/tradescope/properties}. A file only says where something stands and what it is called: a new mod never
 * needs a new version of Tradescope. Changed on the server thread only.
 */
public final class PropertyFiles {
    private static final String FOLDER = "tradescope/properties";
    private static final Set<String> KEYS = Set.of("component", "built_in", "path", "list", "text", "names", "numbers", "several", "name", "hint", "for", "order", "stall_level", Requires.WORD);
    /** Levels of a market stall. */
    private static final int MOST_LEVELS = 5;
    private static final int PROBLEMS_IN_CHAT = 3;

    @Nullable
    private static volatile PropertySet current;
    private static volatile int version;

    private PropertyFiles() {}

    /** Those of the server that is running; none before it has read them. */
    public static PropertySet current() {
        PropertySet set = current;
        return set == null ? PropertySet.NOTHING : set;
    }

    /** Another number: everything that was read with the old ones has to be read again. */
    public static int version() {
        return version;
    }

    public static void clear() {
        current = null;
        version++;
    }

    /** At the start of the server and after /reload, before anything that asks about items. Returns what is wrong, that is in the log as well. */
    public static List<String> apply(MinecraftServer server) {
        List<String> problems = new ArrayList<>();
        Map<String, Property> all = new HashMap<>();
        Map<String, String> missing = new HashMap<>();
        FileToIdConverter files = FileToIdConverter.json(FOLDER);
        // What comes with Tradescope is first, so everybody else can replace it by the same name.
        files.listMatchingResources(server.getResourceManager()).entrySet().stream()
            .sorted(Map.Entry.comparingByKey(Comparator.<ResourceLocation, Boolean>comparing(id -> !id.getNamespace().equals(Constants.MOD_ID)).thenComparing(Comparator.naturalOrder()))).forEach(file -> {
                String name = "data/" + file.getKey().getNamespace() + "/" + file.getKey().getPath(), key = files.fileToId(file.getKey()).getPath();
                try (Reader reader = file.getValue().openAsReader()) {
                    if (!(JsonParser.parseReader(reader) instanceof JsonObject json)) throw new JsonParseException("expected { ... }");
                    String mod = missingMod(json);
                    Property property = mod != null ? null : read(server, key, json, (place, problem) -> problems.add(name + ", " + place + ": " + problem));
                    if (mod != null) missing.put(key, mod);
                    if (property == null) return;
                    missing.remove(key);
                    all.put(key, property);
                } catch (IOException | JsonParseException | IllegalStateException | UnsupportedOperationException e) {
                    problems.add(name + ": cannot be read, the file is left out: " + (e.getCause() == null ? e : e.getCause()).getMessage());
                }
            });
        all.keySet().forEach(missing::remove);
        current = PropertySet.of(all, missing, ListFiles.read(all.values(), problems), server.registryAccess());
        version++;
        problems.forEach(problem -> Constants.LOG.warn("Property {}", problem));
        Constants.LOG.debug("Properties: {}, not there: {}", new TreeSet<>(all.keySet()), missing);
        return problems;
    }

    /** For everyone who may change something about it. */
    public static void tell(MinecraftServer server, List<String> problems) {
        if (problems.isEmpty()) return;
        List<Component> lines = new ArrayList<>(List.of(Component.translatableWithFallback("tradescope.properties.problems", "Tradescope: %s problems in the properties of items.", problems.size()).withStyle(ChatFormatting.YELLOW)));
        problems.stream().limit(PROBLEMS_IN_CHAT).forEach(problem -> lines.add(Component.literal("- " + problem).withStyle(ChatFormatting.GRAY)));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (player.hasPermissions(2)) lines.forEach(player::sendSystemMessage);
    }

    /** The mod a file is for, if it is not there. Null: it can be used. */
    @Nullable
    private static String missingMod(JsonObject json) {
        if (!Requires.areThere(json)) return texts(json.get(Requires.WORD)).stream().filter(mod -> !Services.PLATFORM.isModLoaded(mod)).findFirst().orElseThrow();
        if (json.get("built_in") instanceof JsonPrimitive word && word.getAsString().equals("rarity") && !Rarities.isThere()) return "raritycore";
        List<String> components = texts(json.get("component"));
        if (components.isEmpty()) return null;
        // One of several is enough.
        List<ResourceLocation> ids = components.stream().map(ResourceLocation::tryParse).toList();
        if (ids.stream().anyMatch(id -> id == null || BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(id))) return null;
        return ids.stream().map(ResourceLocation::getNamespace).filter(mod -> !mod.equals("minecraft") && !Services.PLATFORM.isModLoaded(mod)).findFirst().orElse(null);
    }

    @Nullable
    private static Property read(MinecraftServer server, String key, JsonObject json, BiConsumer<String, String> problems) {
        for (String word : json.keySet()) if (!KEYS.contains(word)) problems.accept(word, "unknown setting, not used");
        Property.BuiltIn builtIn = null;
        List<ResourceLocation> components = new ArrayList<>();
        if (json.get("built_in") instanceof JsonPrimitive word) {
            builtIn = switch (word.getAsString()) {
                case "durability" -> Property.BuiltIn.DURABILITY;
                case "rarity" -> Property.BuiltIn.RARITY;
                case "attributes" -> Property.BuiltIn.ATTRIBUTES;
                case "ftb_filter" -> Property.BuiltIn.FTB_FILTER;
                default -> null;
            };
            if (builtIn == null) {
                problems.accept("built_in", "expected \"durability\", \"rarity\", \"attributes\" or \"ftb_filter\", the file is left out");
                return null;
            }
        } else {
            for (String name : texts(json.get("component"))) {
                ResourceLocation id = ResourceLocation.tryParse(name);
                if (id != null && BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(id)) components.add(id);
                else if (id == null || id.getNamespace().equals("minecraft") || Services.PLATFORM.isModLoaded(id.getNamespace())) problems.accept("component", "there is no data component " + name);
            }
            if (components.isEmpty()) {
                problems.accept("component", "expected the name of a data component like \"minecraft:custom_data\" or a list of them, the file is left out");
                return null;
            }
        }
        List<String> known = builtIn == Property.BuiltIn.RARITY ? Rarities.known() : List.of();
        String list = builtIn == Property.BuiltIn.ATTRIBUTES ? "minecraft:attribute" : text(json, "list");
        if (list != null) known = known(server, list, problems);
        Map<String, String> names = new LinkedHashMap<>();
        if (json.get("names") instanceof JsonObject own) own.asMap().forEach((name, shown) -> names.put(name, shown.getAsString()));
        else if (json.has("names")) problems.accept("names", "expected { \"entry\": \"its name\" }");
        int level = 1;
        if (json.has("stall_level")) {
            if (json.get("stall_level") instanceof JsonPrimitive number && number.isNumber() && number.getAsString().matches("[1-" + MOST_LEVELS + "]")) level = number.getAsInt();
            else problems.accept("stall_level", "expected a number from 1 to " + MOST_LEVELS);
        }
        return new Property(key, List.copyOf(components), List.copyOf(texts(json.get("path"))), builtIn, known, text(json, "text"), Map.copyOf(names), flag(json, "numbers", true), flag(json, "several", builtIn == Property.BuiltIn.ATTRIBUTES), list != null && list.indexOf(':') < 0,
            text(json, "name"), text(json, "hint"), List.copyOf(texts(json.get("for"))),
            json.get("order") instanceof JsonPrimitive number && number.isNumber() ? Math.max(0, number.getAsInt()) : Property.USUAL_ORDER, level);
    }

    /** All entries of a registry of the game ("minecraft:enchantment"), or all files of a folder in the data packs ("affixes"). */
    private static List<String> known(MinecraftServer server, @Nullable String list, BiConsumer<String, String> problems) {
        TreeSet<String> names = new TreeSet<>();
        ResourceLocation id = list == null ? null : ResourceLocation.tryParse(list);
        if (id == null) problems.accept("list", "expected a registry like \"minecraft:enchantment\" or a folder in data packs like \"affixes\"");
        else if (list.indexOf(':') >= 0) {
            ResourceKey<? extends Registry<Object>> registry = ResourceKey.createRegistryKey(id);
            server.registryAccess().registry(registry).ifPresentOrElse(all -> all.keySet().forEach(name -> names.add(name.toString())), () -> problems.accept("list", "there is no registry " + list));
        } else {
            FileToIdConverter folder = FileToIdConverter.json(list);
            // Files for mods that are not there are in the packs as well, but the game does not load them: nobody will ever find such an entry on an item.
            folder.listMatchingResources(server.getResourceManager()).forEach((file, resource) -> { if (isLoaded(server, resource)) names.add(folder.fileToId(file).toString()); });
            if (names.isEmpty()) problems.accept("list", "there is nothing in the folder " + list + " of any data pack");
        }
        return List.copyOf(names);
    }

    private static boolean isLoaded(MinecraftServer server, Resource resource) {
        try (Reader reader = resource.openAsReader()) {
            return JsonParser.parseReader(reader) instanceof JsonObject json && Services.PLATFORM.isLoaded(server, json);
        } catch (IOException | JsonParseException e) {
            return false;
        }
    }

    private static boolean flag(JsonObject json, String key, boolean usual) {
        return json.get(key) instanceof JsonPrimitive written && written.isBoolean() ? written.getAsBoolean() : usual;
    }

    @Nullable
    private static String text(JsonObject json, String key) {
        return json.has(key) ? json.get(key).getAsString() : null;
    }

    /** One text or a list of them. */
    private static List<String> texts(@Nullable JsonElement json) {
        if (json == null) return List.of();
        return json instanceof JsonArray list ? list.asList().stream().map(JsonElement::getAsString).toList() : List.of(json.getAsString());
    }
}
