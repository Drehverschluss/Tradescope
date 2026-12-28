package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * All mystery goods there are: templates out of {@code data/<namespace>/tradescope/mystery} and {@code config/tradescope/mystery}, what trader files make out of them, and the one place with the chances for
 * everybody, {@code config/tradescope/mystery.json}. Deliberately no setting of the server: those are sent to every client, and nobody shall find out how likely anything is. Changed on the server thread only,
 * read from others too: villagers of new villages roll their offers there.
 */
public final class MysteryFiles {
    /** Templates right in the config folder are called config:name. */
    public static final String OWN = "config";
    private static final String FOLDER = "tradescope/mystery", ODDS = "tradescope/mystery.json";
    private static final int PROBLEMS_IN_CHAT = 3;
    /** So often a loot table is tried out before anybody can buy from it. */
    private static final int TRIES = 200;

    private static volatile Map<ResourceLocation, MysteryGoods> templates = Map.of();
    /** What trader files have changed about them, by {@link #idOf}. */
    private static volatile Map<String, MysteryGoods> entries = Map.of();
    private static volatile Odds odds = Odds.USUAL;
    private static volatile Map<ResourceKey<LootTable>, String> badTables = Map.of();
    /** Null: no server is running, so nobody knows. */
    @Nullable
    private static volatile java.util.function.Predicate<ResourceKey<LootTable>> tables;
    private static volatile int version;
    /** What stands in the files, by the name of the goods. Only those that could be read as JSON. */
    private static Map<ResourceLocation, JsonObject> written = Map.of();
    /** The same for what a mod or a data pack brings along, also if a file of this server replaces it. */
    private static Map<ResourceLocation, JsonObject> shipped = Map.of();
    private static JsonObject writtenOdds = new JsonObject(), shippedOdds = new JsonObject();
    /** What the folder looked like when it was read. */
    private static String seen = "";

    /** What the server knows: its tags, its templates and its odds. */
    public static final MysterySource SERVER = new MysterySource() {
        @Override
        public MysteryGoods template(ResourceLocation id) {
            return templates.get(id);
        }

        @Override
        public Odds odds() {
            return odds;
        }
    };
    private static boolean triedOut;

    private MysteryFiles() {}

    /** Goes up whenever anything may have another content. */
    public static int version() {
        return version;
    }

    public static Map<ResourceLocation, MysteryGoods> templates() {
        return templates;
    }

    public static Odds odds() {
        return odds;
    }

    /** The content of an entry in a trader file. */
    public static MysteryGoods read(JsonObject json, net.minecraft.core.HolderLookup.Provider registries, java.util.function.BiConsumer<String, String> problems) throws MysteryGoods.Refused {
        return MysteryGoods.read(json, registries, SERVER, false, problems);
    }

    /** Is a server running that knows the templates? Clients of other servers do not. */
    public static boolean isKnown() {
        return tables != null;
    }

    public static void clear() {
        templates = Map.of();
        entries = Map.of();
        odds = Odds.USUAL;
        badTables = Map.of();
        tables = null;
        written = shipped = Map.of();
        writtenOdds = new JsonObject();
        version++;
    }

    /** What the item of a trader file is called if it is not just a template. */
    public static String idOf(ResourceLocation trader, String entry) {
        return trader + " " + entry;
    }

    /** The goods a closed item belongs to, null if they are gone. */
    @Nullable
    public static MysteryGoods find(String id) {
        MysteryGoods goods = entries.get(id);
        ResourceLocation template = goods != null || id.indexOf(' ') >= 0 ? null : ResourceLocation.tryParse(id);
        return goods != null ? goods : template == null ? null : templates.get(template);
    }

    /** Can anything still come out of this item? */
    public static boolean isEmpty(ItemStack stack) {
        MysteryData data = stack.get(Mystery.DATA);
        MysteryGoods goods = data == null ? null : find(data.goods());
        return goods == null || goods.isEmpty();
    }

    /** Called with everything trader files say, whenever they are read. */
    public static void setEntries(Map<String, MysteryGoods> own) {
        entries = Map.copyOf(own);
        triedOut = false;
        version++;
    }

    // ---------------------------------------------------------------- reading

    /** At the start of the server and after /reload, before the trader files. Returns what is wrong, that is in the log as well. */
    public static List<String> apply(MinecraftServer server) {
        List<String> problems = new ArrayList<>();
        tables = table -> server.reloadableRegistries().getLootTable(table) != LootTable.EMPTY;
        badTables = Map.of();
        triedOut = false;
        odds = Odds.USUAL;
        seen = look();
        writtenOdds = new JsonObject();
        // A data pack of the server is the safe place for them: a file in the config folder of a pack also lies on the computers of the players.
        server.getResourceManager().getResource(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, ODDS)).ifPresent(resource -> odds("data/" + Constants.MOD_ID + "/" + ODDS, json(ODDS, resource::openAsReader, problems), problems));
        shippedOdds = writtenOdds.deepCopy();
        Path file = Services.PLATFORM.configFolder().resolve(ODDS);
        if (Files.exists(file)) odds(shown(file), json(shown(file), () -> Files.newBufferedReader(file), problems), problems);
        Map<ResourceLocation, JsonObject> written = new LinkedHashMap<>();
        Map<ResourceLocation, String> names = new HashMap<>();
        FileToIdConverter files = FileToIdConverter.json(FOLDER);
        files.listMatchingResources(server.getResourceManager()).forEach((path, resource) -> put(files.fileToId(path), "data/" + path.getNamespace() + "/" + path.getPath(), json(path.toString(), resource::openAsReader, problems), written, names, problems));
        shipped = Map.copyOf(written);
        // Whoever runs this server has the last word.
        for (Path own : own(problems)) {
            Path relative = folder().relativize(own);
            String name = relative.toString().replace('\\', '/').replaceFirst("\\.json$", "");
            ResourceLocation id = relative.getNameCount() < 2 ? ResourceLocation.tryBuild(OWN, name) : ResourceLocation.tryBuild(name.substring(0, name.indexOf('/')), name.substring(name.indexOf('/') + 1));
            if (id == null) problems.add(shown(own) + ": only a-z, 0-9, _ and - are possible in the name of a template");
            else put(id, shown(own), json(shown(own), () -> Files.newBufferedReader(own), problems), written, names, problems);
        }
        Map<ResourceLocation, MysteryGoods> all = new TreeMap<>();
        for (ResourceLocation id : written.keySet()) read(server, id, written, names, all, new ArrayList<>(), problems);
        templates = java.util.Collections.unmodifiableMap(all);
        MysteryFiles.written = Map.copyOf(written);
        version++;
        problems.forEach(problem -> Constants.LOG.warn("Mystery goods {}", problem));
        return problems;
    }

    private static void odds(String name, @Nullable JsonElement json, List<String> problems) {
        if (!(json instanceof JsonObject object)) return;
        for (String key : object.keySet()) if (!Odds.KEYS.contains(key)) problems.add(name + ", " + key + ": unknown setting, not used");
        odds = Odds.read(object, odds, (place, problem) -> problems.add(name + ", " + place + ": " + problem));
        object.entrySet().forEach(one -> writtenOdds.add(one.getKey(), one.getValue()));
    }

    private static void put(ResourceLocation id, String name, @Nullable JsonElement json, Map<ResourceLocation, JsonObject> written, Map<ResourceLocation, String> names, List<String> problems) {
        if (json instanceof JsonObject object) {
            written.put(id, object);
            names.put(id, name);
        } else if (json != null) problems.add(name + ": expected { ... } around everything");
    }

    /** Templates can use each other, so the ones that are needed come first. */
    @Nullable
    private static MysteryGoods read(MinecraftServer server, ResourceLocation id, Map<ResourceLocation, JsonObject> written, Map<ResourceLocation, String> names, Map<ResourceLocation, MysteryGoods> all, List<ResourceLocation> open, List<String> problems) {
        JsonObject json = written.get(id);
        if (json == null || all.containsKey(id) || open.contains(id) || !com.drehverschluss.tradescope.skin.Requires.areThere(json)) return all.get(id);
        open.add(id);
        try {
            all.put(id, MysteryGoods.read(json, server.registryAccess(), new MysterySource() {
                @Override
                public MysteryGoods template(ResourceLocation other) {
                    return read(server, other, written, names, all, open, problems);
                }

                @Override
                public Odds odds() {
                    return odds;
                }
            }, true, (place, problem) -> problems.add(names.get(id) + ", " + place + ": " + problem)));
        } catch (MysteryGoods.Refused e) {
            if (e.mod == null) problems.add(names.get(id) + ": " + e.getMessage());
        } catch (RuntimeException e) { // nothing known does this, but a file must never stop the server
            Constants.LOG.error("Cannot read {}", names.get(id), e);
            problems.add(names.get(id) + ": cannot be read: " + e);
        }
        open.remove(id);
        return all.get(id);
    }

    private static Path folder() {
        return Services.PLATFORM.configFolder().resolve(FOLDER);
    }

    private static String shown(Path file) {
        return "config/" + Services.PLATFORM.configFolder().relativize(file).toString().replace('\\', '/');
    }

    private static List<Path> own(List<String> problems) {
        if (!Files.isDirectory(folder())) return List.of();
        try (Stream<Path> files = Files.walk(folder())) {
            return files.filter(file -> file.toString().endsWith(".json")).sorted().toList();
        } catch (IOException e) {
            problems.add("config/" + FOLDER + ": cannot be read: " + e);
            return List.of();
        }
    }

    private interface Opener {
        Reader open() throws IOException;
    }

    /** Null if it cannot be read. */
    @Nullable
    private static JsonElement json(String name, Opener opener, List<String> problems) {
        try (Reader reader = opener.open()) {
            reader.mark(1);
            if (reader.read() != '\uFEFF') reader.reset(); // some editors put an invisible sign at the start
            return JsonParser.parseReader(reader);
        } catch (IOException | JsonParseException e) {
            problems.add(name + ": is no valid JSON, the whole file is left out: " + (e.getCause() == null ? e : e.getCause()).getMessage());
            return null;
        }
    }

    /** For everyone who may change something about it. */
    public static void tell(MinecraftServer server, List<String> problems) {
        if (problems.isEmpty()) return;
        List<Component> lines = new ArrayList<>(List.of(Component.translatableWithFallback("tradescope.mystery.problems", "Tradescope: %s problems in the mystery goods.", problems.size()).withStyle(ChatFormatting.YELLOW)));
        problems.stream().limit(PROBLEMS_IN_CHAT).forEach(problem -> lines.add(Component.literal("- " + problem).withStyle(ChatFormatting.GRAY)));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (player.hasPermissions(2)) lines.forEach(player::sendSystemMessage);
    }

    // ---------------------------------------------------------------- for whoever changes them in the game

    /** What stands in the file of these goods, null if there is none. */
    @Nullable
    public static JsonObject written(ResourceLocation id) {
        return written.get(id);
    }

    /** What a mod or a data pack says about them, null for own ones. */
    @Nullable
    public static JsonObject shipped(ResourceLocation id) {
        return shipped.get(id);
    }

    static Map<ResourceLocation, JsonObject> shipped() {
        return shipped;
    }

    /** The odds for everybody as they are written down, empty if nobody has. */
    public static JsonObject writtenOdds() {
        return writtenOdds;
    }

    /** The same without the file of this server. */
    static JsonObject shippedOdds() {
        return shippedOdds;
    }

    /** Where the file of these goods is, or would be. Never outside of the folder: a name has no dots in a row as a folder. */
    @Nullable
    static Path file(ResourceLocation id) {
        String path = id.getPath();
        if (path.isEmpty() || path.startsWith("/") || path.endsWith("/") || path.contains("//") || path.contains("..") || path.contains("./") || path.contains("/.") || path.startsWith(".")) return null;
        Path file = (id.getNamespace().equals(OWN) ? folder() : folder().resolve(id.getNamespace())).resolve(path + ".json").normalize();
        return file.startsWith(folder()) ? file : null;
    }

    static Path oddsFile() {
        return Services.PLATFORM.configFolder().resolve(ODDS);
    }

    /** Names, sizes and times of all files: enough to notice that somebody has changed one with a text editor. */
    private static String look() {
        StringBuilder all = new StringBuilder();
        List<Path> files = new ArrayList<>(own(new ArrayList<>()));
        files.add(oddsFile());
        for (Path file : files) {
            try {
                if (Files.exists(file)) all.append(file).append(' ').append(Files.size(file)).append(' ').append(Files.getLastModifiedTime(file).toMillis()).append('\n');
            } catch (IOException e) {
                all.append(file).append(" ?\n");
            }
        }
        return all.toString();
    }

    /** Has somebody changed a file since they were read? */
    static boolean isOutdated() {
        return !look().equals(seen);
    }

    // ---------------------------------------------------------------- loot tables

    static boolean isUsable(ResourceKey<LootTable> table) {
        var there = tables;
        return there == null || there.test(table) && !badTables.containsKey(table);
    }

    /** Why nothing comes out of a table, null if something does. */
    @Nullable
    public static String whyNot(ResourceKey<LootTable> table) {
        var there = tables;
        return there != null && !there.test(table) ? "there is no loot table " + table.location() : badTables.get(table);
    }

    /** Every tick. A loot table needs a world, so it is only tried out as soon as there is one. Returns true if something has turned out to be of no use. */
    public static boolean tick(MinecraftServer server) {
        if (triedOut) return false;
        triedOut = true;
        Map<ResourceKey<LootTable>, String> bad = new HashMap<>();
        Stream.concat(templates.values().stream(), entries.values().stream()).forEach(goods -> {
            if (goods.content() instanceof MysteryGoods.Content.Table table && isUsable(table.table()) && !bad.containsKey(table.table())) {
                String why = tryOut(server, table.table());
                if (why != null) bad.put(table.table(), why);
            }
        });
        if (bad.isEmpty()) return false;
        bad.forEach((table, why) -> Constants.LOG.warn("Mystery goods: the loot table {} cannot be used: {}. Nobody sells these goods", table.location(), why));
        Map<ResourceKey<LootTable>, String> all = new HashMap<>(badTables);
        all.putAll(bad);
        badTables = Map.copyOf(all);
        version++;
        return true;
    }

    /** Tries a table out right now, for somebody who wants to use it. Null if it can be used. */
    @Nullable
    static String check(MinecraftServer server, ResourceKey<LootTable> table) {
        return server.reloadableRegistries().getLootTable(table) == LootTable.EMPTY ? "there is no loot table " + table.location() : tryOut(server, table);
    }

    @Nullable
    private static String tryOut(MinecraftServer server, ResourceKey<LootTable> table) {
        for (int i = 1; i <= TRIES; i++) {
            try {
                List<ItemStack> all = MysteryDice.loot(server.overworld(), null, table, i);
                if (all.size() != 1) return "it has to give exactly one item every time, but gave " + (all.isEmpty() ? "nothing" : all.size() + " of them: " + all);
            } catch (RuntimeException | LinkageError e) { // of another mod, and maybe it only works for a player
                Constants.LOG.info("The loot table {} could not be tried out without a player: {}", table.location(), e.toString());
                return null;
            }
        }
        return null;
    }
}
