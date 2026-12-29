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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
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
    /** So often a loot table is tried out before anybody can buy from it, and something in it is rare if it comes at most this often. */
    private static final int TRIES = 2000, RARE = TRIES / 100;

    private static volatile Map<ResourceLocation, MysteryGoods> templates = Map.of();
    /** What trader files have changed about them, by {@link #idOf}. */
    private static volatile Map<String, MysteryGoods> entries = Map.of();
    private static volatile MysteryMods mods = MysteryMods.NONE;
    private static volatile Odds odds = Odds.USUAL;
    private static volatile Map<ResourceKey<LootTable>, String> badTables = Map.of();
    /** What came out of the loot tables when they were tried out. */
    private static volatile Map<ResourceKey<LootTable>, Map<Item, Integer>> tried = Map.of();
    /** What packs have put into the tag of a kind themselves. */
    private static volatile Map<ResourceLocation, java.util.Set<Item>> chosen = Map.of();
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

        @Override
        public String missing(ResourceLocation id) {
            return MysteryFiles.missing(written.get(id));
        }
    };
    /** In a template: instead of "chances" if RarityCore is there. */
    private static final String RARITY_CHANCES = "rarity_chances";
    private static boolean triedOut;
    /** Everything RarityCore has given a level, the levels it says now, and how many ticks nothing has changed any more. */
    private static List<Pot.Choice> watched = List.of();
    private static int[] levels = {};
    private static int watchedAt, quiet;
    private static boolean outdated, atOnce;
    private static final int LOOKS = 25, CALM = 40;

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

    /** Other mods that have a say on this server. */
    public static MysteryMods mods() {
        return mods;
    }

    /** The mod a template needs to have something in it, null if it needs none or if there is no such file. */
    @Nullable
    private static String missing(@Nullable JsonObject json) {
        return json == null ? null : MysteryGoods.missingFor(json);
    }

    /** Kinds that only belong to templates that are not there: they would have nothing but a few items of the game in them. */
    static java.util.Set<ResourceLocation> hiddenKinds() {
        java.util.Set<ResourceLocation> hidden = new java.util.HashSet<>(), used = new java.util.HashSet<>();
        for (JsonObject one : shipped.values()) {
            ResourceLocation kind = one.get("kind") instanceof com.google.gson.JsonPrimitive name ? ResourceLocation.tryParse(name.getAsString().replaceFirst("^#", "")) : null;
            if (kind != null) (missing(one) == null ? used : hidden).add(kind);
        }
        hidden.removeAll(used);
        return hidden;
    }

    /** All templates as lists show them: those with a place first. */
    static List<ResourceLocation> inOrder() {
        return templates.keySet().stream().sorted(java.util.Comparator.<ResourceLocation>comparingInt(id -> written.containsKey(id) && written.get(id).get(MysteryGoods.PLACE) instanceof com.google.gson.JsonPrimitive place && place.isNumber() ? place.getAsInt() : Integer.MAX_VALUE)
            .thenComparing(java.util.Comparator.naturalOrder())).toList();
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
        mods = MysteryMods.NONE;
        odds = Odds.USUAL;
        watch();
        badTables = Map.of();
        tried = Map.of();
        chosen = Map.of();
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
        watch();
        version++;
    }

    // ---------------------------------------------------------------- RarityCore can change its mind

    private static void watch() {
        watched = !mods.rarity() ? List.of() : Stream.concat(templates.values().stream(), entries.values().stream()).filter(goods -> goods.content() instanceof MysteryGoods.Content.Items)
            .flatMap(goods -> ((MysteryGoods.Content.Items) goods.content()).pot().tiers().values().stream()).flatMap(List::stream).distinct().toList();
        levels = watched.stream().mapToInt(Pot.Choice::tier).toArray();
        watchedAt = quiet = 0;
        outdated = atOnce = false;
    }

    /** Still exactly the levels RarityCore says? It works some of them out after the start, and a pack can change them at any time. */
    static boolean isCurrent(MysteryGoods goods) {
        return !mods.rarity() || !(goods.content() instanceof MysteryGoods.Content.Items items) || items.pot().tiers().values().stream().flatMap(List::stream).allMatch(MysteryFiles::isCurrent);
    }

    static boolean isCurrent(Pot.Choice choice) {
        return SERVER.guessTier(choice.thing().stack()) == choice.tier();
    }

    /** Somebody has noticed another level: everything is read again in the next tick. */
    static void noticed() {
        atOnce = true;
    }

    /** A few items in every tick. True: there are other levels, and they have not changed again for a while. */
    private static boolean isOutdatedNow() {
        if (watched.isEmpty() || atOnce) return atOnce;
        for (int i = 0; i < Math.min(LOOKS, watched.size()); i++) {
            int level = SERVER.guessTier(watched.get(watchedAt).thing().stack());
            if (level != levels[watchedAt]) {
                levels[watchedAt] = level;
                outdated = true;
                quiet = 0;
            }
            watchedAt = (watchedAt + 1) % watched.size();
        }
        return outdated && ++quiet > CALM + watched.size() / LOOKS;
    }

    // ---------------------------------------------------------------- what packs put into the tags of kinds

    /** Has a pack put this item into the tag of this kind, and not only another mod into one of the tags Tradescope looks into? */
    static boolean isChosen(ResourceLocation kind, Item item) {
        return chosen.getOrDefault(kind, java.util.Set.of()).contains(item);
    }

    /** Everything that is not just there because of the tags Tradescope names itself. Scripts put things in without any file, so it is what is left over as well. */
    private static Map<ResourceLocation, java.util.Set<Item>> chosen(MinecraftServer server) {
        Map<ResourceLocation, java.util.Set<Item>> all = new HashMap<>();
        Map<ResourceLocation, List<ResourceLocation>> made = new HashMap<>();
        BuiltInRegistries.ITEM.getTagNames().map(net.minecraft.tags.TagKey::location).filter(MysterySource::isKind).toList().forEach(kind -> {
            String path = "tags/item/" + kind.getPath() + ".json";
            JsonElement own = null;
            try (var stream = MysteryFiles.class.getResourceAsStream("/data/" + kind.getNamespace() + "/" + path)) {
                if (stream != null) own = JsonParser.parseReader(new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8));
            } catch (IOException | JsonParseException e) {
                Constants.LOG.warn("The tag {} of Tradescope cannot be read: {}", kind, e.toString());
            }
            java.util.Set<Item> items = new java.util.HashSet<>(SERVER.items(kind)), named = new java.util.HashSet<>();
            items.removeAll(own == null ? java.util.Set.of() : named(own));
            for (var resource : server.getResourceManager().getResourceStack(ResourceLocation.fromNamespaceAndPath(kind.getNamespace(), path))) {
                JsonElement json = json(path, resource::openAsReader, new ArrayList<>());
                if (json != null && !json.equals(own)) named.addAll(named(json));
            }
            named.retainAll(SERVER.items(kind));
            items.addAll(named);
            if (own instanceof JsonObject file && file.get("values") instanceof com.google.gson.JsonArray values) for (JsonElement value : values)
                if (value.isJsonPrimitive() && value.getAsString().startsWith("#") && ResourceLocation.tryParse(value.getAsString().substring(1)) instanceof ResourceLocation other && MysterySource.isKind(other)) made.computeIfAbsent(kind, one -> new ArrayList<>()).add(other);
            if (!items.isEmpty()) all.put(kind, items);
        });
        // A kind made of others: what a pack has put into one of them counts here as well
        made.forEach((kind, others) -> others.forEach(other -> {
            if (all.containsKey(other)) all.computeIfAbsent(kind, one -> new java.util.HashSet<>()).addAll(all.get(other));
        }));
        return Map.copyOf(all);
    }

    /** The items a tag file names, by themselves or with another tag. */
    private static java.util.Set<Item> named(JsonElement json) {
        java.util.Set<Item> items = new java.util.HashSet<>();
        net.minecraft.tags.TagFile.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).result().ifPresent(file -> file.entries().forEach(entry -> entry.build(new net.minecraft.tags.TagEntry.Lookup<Item>() {
            @Override
            public Item element(ResourceLocation id) {
                return BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            }

            @Override
            public java.util.Collection<Item> tag(ResourceLocation id) {
                return SERVER.items(id);
            }
        }, items::add)));
        return items;
    }

    // ---------------------------------------------------------------- reading

    /** At the start of the server and after /reload, before the trader files. Returns what is wrong, that is in the log as well. */
    public static List<String> apply(MinecraftServer server) {
        List<String> problems = new ArrayList<>();
        tables = table -> server.reloadableRegistries().getLootTable(table) != LootTable.EMPTY;
        badTables = Map.of();
        triedOut = false;
        mods = MysteryMods.here();
        chosen = chosen(server);
        odds = mods.usual();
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
            // With the seven levels of RarityCore other chances are fair. From here on there is only the one that counts.
            if (object.has(RARITY_CHANCES)) {
                object = object.deepCopy();
                JsonElement better = object.remove(RARITY_CHANCES);
                if (mods.rarity()) object.add("chances", better);
            }
            written.put(id, object);
            names.put(id, name);
        } else if (json != null) problems.add(name + ": expected { ... } around everything");
    }

    /** Templates can use each other, so the ones that are needed come first. */
    @Nullable
    private static MysteryGoods read(MinecraftServer server, ResourceLocation id, Map<ResourceLocation, JsonObject> written, Map<ResourceLocation, String> names, Map<ResourceLocation, MysteryGoods> all, List<ResourceLocation> open, List<String> problems) {
        JsonObject json = written.get(id);
        if (json == null || all.containsKey(id) || open.contains(id) || !com.drehverschluss.tradescope.skin.Requires.areThere(json) || missing(json) != null) return all.get(id);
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

                @Override
                public String missing(ResourceLocation other) {
                    return MysteryFiles.missing(written.get(other));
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
        if (isOutdatedNow()) {
            Constants.LOG.info("RarityCore says something else about items in mystery goods now, they are read again");
            MysteryEditing.renew(server);
        }
        if (triedOut) return false;
        triedOut = true;
        Map<ResourceKey<LootTable>, String> bad = new HashMap<>();
        Map<ResourceKey<LootTable>, Map<Item, Integer>> found = new HashMap<>();
        Stream.concat(templates.values().stream(), entries.values().stream()).forEach(goods -> {
            if (goods.content() instanceof MysteryGoods.Content.Table table && isUsable(table.table()) && !bad.containsKey(table.table()) && !found.containsKey(table.table())) {
                Map<Item, Integer> items = new HashMap<>();
                String why = tryOut(server, table.table(), items);
                if (why != null) bad.put(table.table(), why);
                else found.put(table.table(), Map.copyOf(items));
            }
        });
        boolean other = !tried.equals(found);
        tried = Map.copyOf(found);
        if (other) version++; // the editor names a few things out of them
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
        return server.reloadableRegistries().getLootTable(table) == LootTable.EMPTY ? "there is no loot table " + table.location() : tryOut(server, table, new HashMap<>());
    }

    /** What came out of this table when it was tried out, the most frequent things first. Empty if nobody has tried it out. */
    static List<ItemStack> found(ResourceKey<LootTable> table) {
        return tried.getOrDefault(table, Map.of()).entrySet().stream().sorted(Map.Entry.<Item, Integer>comparingByValue().reversed().thenComparing(one -> BuiltInRegistries.ITEM.getKey(one.getKey()))).map(one -> new ItemStack(one.getKey())).toList();
    }

    /**
     * Does this table seldom give something this good? Then everybody hears about it, like with the best tiers of other goods. If all of it is that good nobody wants to read about each of them. False as long as
     * nobody has tried it out: some tables only work for a player.
     */
    static boolean isRare(ResourceKey<LootTable> table, int tier) {
        Map<Item, Integer> items = tried.get(table);
        if (items == null || items.isEmpty() || tier < mods.rarest()) return false;
        int times = 0;
        for (Map.Entry<Item, Integer> one : items.entrySet()) if (SERVER.guessTier(new ItemStack(one.getKey())) >= tier) times += one.getValue();
        return times <= RARE;
    }

    /** @param items how often each item came */
    @Nullable
    private static String tryOut(MinecraftServer server, ResourceKey<LootTable> table, Map<Item, Integer> items) {
        for (int i = 1; i <= TRIES; i++) {
            try {
                List<ItemStack> all = MysteryDice.loot(server.overworld(), null, table, i);
                if (all.size() != 1) return "it has to give exactly one item every time, but gave " + (all.isEmpty() ? "nothing" : all.size() + " of them: " + all);
                items.merge(all.getFirst().getItem(), 1, Integer::sum);
            } catch (RuntimeException | LinkageError e) { // of another mod, and maybe it only works for a player
                Constants.LOG.info("The loot table {} could not be tried out without a player: {}", table.location(), e.toString());
                items.clear();
                return null;
            }
        }
        return null;
    }
}
