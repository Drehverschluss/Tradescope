package com.drehverschluss.tradescope.value;

import java.util.Set;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trader.AllOffers;
import com.drehverschluss.tradescope.trader.AllOffers.Known;
import com.drehverschluss.tradescope.value.Materials.Way;
import com.drehverschluss.tradescope.value.ValueFile.Entry;
import com.drehverschluss.tradescope.value.ValueFile.Goods;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * What items are worth, only while merchants buy found items. There are three lists, the first one that knows an item counts: custom.json of the pack, data packs, and
 * generated.json, which Tradescope writes itself. Server thread only, and clients never get any of it.
 */
public final class Values {
    private static final String FOLDER = "tradescope/values";
    private static final int PROBLEMS_IN_CHAT = 3;

    /**
     * @param cheapest  the least anybody can ever pay for an item, with the largest discount, bartering and crafting
     * @param surcharged the same for goods with a rarity a merchant sells without a mark on them
     * @param pictures   see {@link FoundItems#picture}, by merchant
     */
    private record State(ValueFile generated, Materials cheapest, Map<Goods, Fraction> surcharged, Map<ResourceLocation, ItemStack> pictures) {}

    /** What the files of the pack say, without the list Tradescope writes. */
    private record Rules(MinecraftServer server, ValueFile custom, ValueFile packs, AskRules ask) {}

    /** Null as long as nobody buys found items. */
    @Nullable
    private static State state;
    /** Null as long as nobody buys anything that needs them. */
    @Nullable
    private static Rules rules;
    private static int version;
    /** What decides about the lowest prices there can be. */
    private static String lowest = "";

    /** Only with coins: what is worth less than the file says. */
    private static final Map<Item, Entry> lower = new HashMap<>();

    private Values() {}

    private static String lowest() {
        boolean sales = Services.CONFIG.hasSales() || Services.CONFIG.hasRegularSales();
        return !sales ? "" : Services.CONFIG.limitsDiscounts() ? "sales and up to " + Services.CONFIG.mostDiscount() : "sales";
    }

    public static Path folder() {
        return Services.PLATFORM.configFolder().resolve(FOLDER);
    }

    /** Every tick: the setting can change at any time. Not earlier, because some mods add their offers late. */
    public static void tick(MinecraftServer server) {
        if (Services.CONFIG.buysFoundItems() == (state != null)) {
            // Sales can make things cheaper than they ever were before.
            if (state != null && !lowest().equals(lowest)) tell(server, apply(server, false));
            return;
        }
        if (state != null) clear();
        else tell(server, apply(server, false));
    }

    public static void clear() {
        lower.clear();
        state = null;
        rules = null;
        version++;
    }

    /** What players are asked about counts for everything a merchant buys because of its properties as well, also if nobody buys found items. Reads the files if nobody has done so. */
    public static void prepare(MinecraftServer server) {
        if (rules != null) return;
        List<String> problems = new ArrayList<>();
        rules = rules(server, problems);
        version++;
        problems.forEach(problem -> Constants.LOG.warn("Values: {}", problem));
    }

    private static Rules rules(MinecraftServer server, List<String> problems) {
        ValueFile custom = new ValueFile("custom.json"), packs = new ValueFile("data pack"), all = new ValueFile("all");
        Path own = folder().resolve("custom.json");
        if (Files.exists(own)) custom = read(shown(own), () -> Files.newBufferedReader(own), problems);
        List<Map.Entry<ResourceLocation, net.minecraft.server.packs.resources.Resource>> found = new ArrayList<>(FileToIdConverter.json(FOLDER).listMatchingResources(server.getResourceManager()).entrySet());
        // What comes with Tradescope is first, so everybody else can replace it.
        found.sort(Map.Entry.comparingByKey(java.util.Comparator.<ResourceLocation, Boolean>comparing(id -> !id.getNamespace().equals(Constants.MOD_ID)).thenComparing(java.util.Comparator.naturalOrder())));
        for (var pack : found) packs.add(read("data/" + pack.getKey().getNamespace() + "/" + pack.getKey().getPath(), pack.getValue()::openAsReader, problems));
        all.add(packs);
        all.add(custom);
        return new Rules(server, custom, packs, all.ask());
    }

    public static boolean isReady() {
        return state != null;
    }

    /** Another number: items can be worth something else now. */
    public static int version() {
        return version;
    }

    /** After /reload. */
    public static void reload(MinecraftServer server) {
        if (Services.CONFIG.buysFoundItems()) tell(server, apply(server, false));
        else clear();
    }

    /** @param anew work out every value again, also those that are in the file already */
    public static List<String> apply(MinecraftServer server, boolean anew) {
        long start = System.nanoTime();
        lowest = lowest();
        List<String> problems = new ArrayList<>();
        Rules now = rules(server, problems);
        ValueFile custom = now.custom, packs = now.packs, generated = new ValueFile("generated.json");
        Path made = folder().resolve("generated.json");
        boolean broken = false;
        if (Files.exists(made)) {
            List<String> wrong = new ArrayList<>();
            generated = read(shown(made), () -> Files.newBufferedReader(made), wrong);
            broken = !wrong.isEmpty(); // nobody should have changed it: it is made again
            wrong.forEach(problem -> Constants.LOG.warn("Values: {}, the list is made again", problem));
        }
        ValueFile both = new ValueFile("all");
        both.add(packs);
        both.add(custom);

        List<Known> offers = AllOffers.collect(server);
        long read = System.nanoTime();
        List<Way> recipes = Materials.recipes(server);
        Predicate<Item> wanted = item -> FoundItems.isWanted(both, new ItemStack(item));
        ValueList list = ValueList.create(offers, recipes, both, false, wanted);
        if (anew || broken) generated.items().clear();
        int before = generated.items().size();
        list.entries().forEach(generated.items()::putIfAbsent); // what is there stays, new mods are added
        lower.clear();
        if (Currency.current().hasPurse()) { // emeralds are worth less then, and so is what is made of them. The file stays as it is, somebody may go back
            list = ValueList.create(offers, recipes, both, true, wanted);
            for (Map.Entry<Item, Entry> one : list.entries().entrySet()) {
                Entry written = generated.items().get(one.getKey());
                if (written != null && Set.of("recipe", "money").contains(one.getValue().source()) && written.value().compareTo(one.getValue().value()) > 0) lower.put(one.getKey(), one.getValue());
            }
        }
        boolean write = anew || broken || generated.items().size() > before;

        Materials cheapest = new Materials();
        ValueList.fixMoney(cheapest);
        for (Item item : list.materials().known()) if (Currency.current().hasPurse() || !isMoney(item)) cheapest.begin(item, list.materials().cost(item));
        List<Way> ways = new ArrayList<>(recipes);
        for (Known known : offers) {
            // Found gear always brings less than an emerald if any merchant sells it. For material it is enough to know the largest discount.
            Way way = wanted.test(known.offer().getResult().getItem()) ? ValueList.way(known.trader().toString(), known.offer(), Known.least(known.offer(), 1)) : ValueList.way(known, true);
            if (way != null) ways.add(way);
        }
        cheapest.settle(ways);
        generated.offered().forEach((goods, cost) -> { if (goods.surcharge().signum() == 0) cheapest.offer(goods.item(), Materials.of(cost)); });
        cheapest.settle(ways); // and what is made of it
        rules = now;
        state = new State(generated, cheapest, new HashMap<>(), new HashMap<>());
        version++;
        for (Known known : offers) note(known.offer(), false);
        generated.offered().forEach((goods, cost) -> { if (goods.surcharge().signum() > 0) state.surcharged.merge(goods, cost, Values::less); });
        if (write && !save()) problems.add(shown(made) + ": cannot be written, see the log");
        long end = System.nanoTime();
        problems.forEach(problem -> Constants.LOG.warn("Values: {}", problem));
        Constants.LOG.info("Values: {} items ({} own, {} from data packs), {} offers in {} ms, {} recipes and the rest in {} ms{}", generated.items().size(), custom.items().size() + custom.tags().size(),
            packs.items().size() + packs.tags().size(), offers.size(), (read - start) / 1_000_000, recipes.size(), (end - read) / 1_000_000, write ? ", " + shown(made) + " is written" : "");
        return problems;
    }

    private static boolean isMoney(Item item) {
        return Currency.current().isMoney(new ItemStack(item));
    }

    static Fraction less(Fraction a, Fraction b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    // ---------------------------------------------------------------- files

    private static String shown(Path path) {
        return "config/" + FOLDER + "/" + path.getFileName();
    }

    private interface Opener {
        Reader open() throws IOException;
    }

    private static ValueFile read(String name, Opener opener, List<String> problems) {
        try (Reader reader = opener.open()) {
            reader.mark(1);
            if (reader.read() != '\uFEFF') reader.reset(); // some editors put an invisible sign at the start
            JsonElement json = JsonParser.parseReader(reader);
            return ValueFile.read(name, json, mod -> !Services.PLATFORM.isModLoaded(mod), (place, problem) -> problems.add(name + (place.isEmpty() ? "" : ", " + place) + ": " + problem));
        } catch (IOException | JsonParseException | IllegalStateException e) {
            problems.add(name + ": is no valid JSON, the whole file is left out: " + (e.getCause() == null ? e : e.getCause()).getMessage());
            return new ValueFile(name);
        }
    }

    private static boolean save() {
        return write("generated.json", state.generated.write());
    }

    static boolean write(String name, String text) {
        Path file = folder().resolve(name), unfinished = folder().resolve(name + ".tmp"); // so nobody ever reads half a file
        try {
            Files.createDirectories(folder());
            Files.writeString(unfinished, text);
            Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            Constants.LOG.error("{} cannot be written", file, e);
            return false;
        }
    }

    private static void tell(MinecraftServer server, List<String> problems) {
        if (problems.isEmpty()) return;
        List<Component> lines = new ArrayList<>(List.of(Component.translatableWithFallback("tradescope.values.problems", "Tradescope: %s problems in the values of items.", problems.size()).withStyle(ChatFormatting.YELLOW)));
        problems.stream().limit(PROBLEMS_IN_CHAT).forEach(problem -> lines.add(Component.literal("- " + problem).withStyle(ChatFormatting.GRAY)));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (player.hasPermissions(2)) lines.forEach(player::sendSystemMessage);
    }

    // ---------------------------------------------------------------- questions

    static int size() {
        return state.generated.items().size();
    }

    /** The entry that counts for an item, null if there is none. */
    @Nullable
    static Entry entry(Item item) {
        for (ValueFile file : List.of(rules.custom, rules.packs, state.generated)) {
            Entry entry = file == state.generated && lower.containsKey(item) ? lower.get(item) : file.entry(item);
            if (entry != null) return entry;
        }
        return null;
    }

    /** What the rarity of an item is worth on top. Several components do not add up, the best one counts. */
    static Fraction surcharge(ItemStack stack) {
        Fraction best = Fraction.ZERO;
        if (stack.getComponentsPatch().isEmpty()) return best;
        for (ValueFile file : List.of(rules.custom, rules.packs)) {
            for (Map.Entry<ResourceLocation, Map<String, Fraction>> rule : file.surcharges().entrySet()) {
                if (file != rules.custom && rules.custom.surcharges().containsKey(rule.getKey())) continue;
                String value = component(stack, rule.getKey());
                Fraction worth = value == null ? null : rule.getValue().get(value);
                if (worth != null && worth.compareTo(best) > 0) best = worth;
            }
        }
        return best;
    }

    /** Is there anything in the game that gives an item a rarity merchants pay for? */
    static boolean knowsRarities() {
        return Stream.of(rules.custom, rules.packs).flatMap(file -> file.surcharges().entrySet().stream())
            .anyMatch(rule -> BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(rule.getKey()) && rule.getValue().values().stream().anyMatch(worth -> worth.signum() > 0));
    }

    static ItemStack picture(ResourceLocation trader, Supplier<ItemStack> find) {
        ItemStack known = state.pictures.get(trader);
        if (known == null) state.pictures.put(trader, known = find.get());
        return known;
    }

    static boolean asksAbout(ItemStack stack) {
        return rules != null && rules.ask.asksAbout(stack);
    }

    /** Are there gems in it that the player loses with the item? */
    public static boolean hasGems(ItemStack stack) {
        return rules != null && components(ValueFile::gems).anyMatch(id -> {
            DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(id);
            return isThere(type, stack) && !List.of("", "[]", "{}").contains(text(stack, type));
        });
    }

    /** Also what every item of this kind has. */
    static boolean isThere(@Nullable DataComponentType<?> type, ItemStack stack) {
        return type != null && stack.has(type);
    }

    private static Stream<ResourceLocation> components(Function<ValueFile, List<ResourceLocation>> which) {
        return Stream.concat(which.apply(rules.custom).stream(), which.apply(rules.packs).stream());
    }

    static boolean isFromMerchant(ItemStack stack) {
        return components(ValueFile::marks).anyMatch(id -> {
            String value = component(stack, id);
            return value != null && !value.equals("false");
        });
    }

    /** The value of a data component as it would be written, without knowing the mod. Null if the item does not have it. */
    @Nullable
    static String component(ItemStack stack, ResourceLocation id) {
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(id);
        var value = type == null ? null : stack.getComponentsPatch().get(type); // only what is on this very item
        return value == null || value.isEmpty() ? null : text(stack, type);
    }

    private static <T> String text(ItemStack stack, DataComponentType<T> type) {
        if (type.codec() == null) return "";
        return type.codec().encodeStart(rules.server.registryAccess().createSerializationContext(JsonOps.INSTANCE), stack.get(type)).result()
            .map(json -> json.isJsonPrimitive() ? json.getAsString() : json.toString()).orElse("");
    }

    static List<TagKey<Item>> kinds(ResourceLocation trader) {
        List<TagKey<Item>> own = rules.custom.buyers().get(trader);
        return own != null ? own : rules.packs.buyers().getOrDefault(trader, List.of());
    }

    /** Everybody who buys anything. */
    static List<ResourceLocation> buyers() {
        TreeSet<ResourceLocation> buyers = new TreeSet<>(rules.packs.buyers().keySet());
        buyers.addAll(rules.custom.buyers().keySet());
        return List.copyOf(buyers);
    }

    /**
     * The least an item like this can cost, whoever sells it and however large the discount is. Null if it cannot be bought and not be made of what can be bought.
     *
     * @param surcharge what its rarity is worth
     */
    @Nullable
    static Fraction cheapest(Item item, Fraction surcharge) {
        if (surcharge.signum() > 0) return state.surcharged.get(new Goods(item, surcharge));
        Long cost = state.cheapest.bought(item);
        return cost == null ? null : new Fraction(cost, Materials.EMERALD);
    }

    /** How to get it that cheaply, for messages. */
    static String cheapestWay(Item item) {
        Way way = state.cheapest.boughtWay(item);
        return way == null ? "" : way.name();
    }

    // ---------------------------------------------------------------- merchants nobody knows

    /**
     * Not every mod shows in advance what its merchants sell. So everything that lies in an open window is looked at, and what is new there is remembered for good:
     * nobody may buy it there and sell it for more as a found item.
     */
    public static void noticed(Merchant merchant) {
        if (state == null) return;
        boolean changed = false;
        for (MerchantOffer offer : merchant.getOffers()) changed |= note(offer, true);
        if (changed) save();
    }

    /** @param remember write down what was not known yet */
    private static boolean note(MerchantOffer offer, boolean remember) {
        ItemStack goods = offer.getResult();
        if (goods.isEmpty() || Currency.current().isMoney(goods) || !FoundItems.isWanted(goods)) return false;
        Way way = ValueList.way("a trader", offer, Known.least(offer, 1));
        long cost = way == null ? -1 : state.cheapest.cost(way);
        if (cost < 0) return false; // it wants something nobody sells
        Fraction surcharge = isFromMerchant(goods) ? Fraction.ZERO : surcharge(goods), price = new Fraction(cost / goods.getCount() * 1000 / Materials.EMERALD, 1000);
        Fraction known = cheapest(goods.getItem(), surcharge);
        if (known != null && known.compareTo(price) <= 0) return false;
        Goods seen = new Goods(goods.getItem(), surcharge);
        version++;
        if (surcharge.signum() > 0) state.surcharged.put(seen, price);
        else if (remember) state.cheapest.offer(seen.item(), Materials.of(price));
        if (remember) state.generated.offered().merge(seen, price, Values::less);
        return remember;
    }
}
