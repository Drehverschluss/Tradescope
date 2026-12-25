package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.trader.TraderFile.Pick;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctions;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.NumberProvider;
import net.minecraft.world.level.storage.loot.providers.number.NumberProviders;

/**
 * The offers the game and other mods make without a file. The game has no names for them, so each one gets a key from what it
 * is: its class, the first item it is about, and a check sum if that is not enough. The key does not depend on the order, so
 * another mod that adds offers does not turn it into something else.
 */
public final class OriginalOffers {
    private static final int MAX_DEPTH = 5;
    /** Loot functions that always do the same, unless there is a condition or a random number in them. */
    private static final Pattern SETTING = Pattern.compile("\"function\":\"minecraft:set_(count|components|custom_data|name|lore|potion|book_cover|item)\""),
        CHANGING = Pattern.compile("\"conditions\":\\[\\{|\"minecraft:(uniform|binomial|score|storage|enchantment_level)\"");

    /** Makes a new offer, or null if there is none at the moment. */
    interface Maker {
        @Nullable
        MerchantOffer create(Merchant merchant, RandomSource random);
    }

    /**
     * @param key level or group, class and item, for example "1/EnchantBookForEmeralds"
     * @param map a treasure map: it searches the world for a structure, that takes long
     * @param depends on where the merchant is, on the time or on rare luck: trying it out does not show everything it can be
     */
    public record Original(String key, boolean map, boolean depends, Maker maker) {
        @Nullable
        MerchantOffer create(Merchant merchant, RandomSource random) {
            return maker.create(merchant, random);
        }
    }

    /** How an entry is drawn, if it is not like all the others. */
    record Terms(int weight, VillagerKinds kinds) {
        static final Terms USUAL = new Terms(TraderFileReader.CHANCES.get("normal"), VillagerKinds.ALL);
    }

    /**
     * The normal entries of one level or group and how they are drawn.
     *
     * @param terms  one for each entry, empty if all are the usual ones
     * @param groups more groups of the same level
     * @param most   more offers than this are left out again, null for no limit
     */
    public record OriginalPool(List<Original> entries, Pick pick, double chance, List<Terms> terms, Map<String, OriginalPool> groups, @Nullable Integer most) {
        OriginalPool(List<Original> entries, Pick pick, double chance) {
            this(entries, pick, chance, List.of(), Map.of(), null);
        }

        Terms terms(int index) {
            return terms.isEmpty() ? Terms.USUAL : terms.get(index);
        }

        Stream<Original> all() {
            return Stream.concat(entries.stream(), groups.values().stream().flatMap(OriginalPool::all));
        }
    }

    /** Names are only worked out once for each list. */
    private static final Map<Object, List<Original>> NAMED = Collections.synchronizedMap(new IdentityHashMap<>());

    private OriginalOffers() {}

    static void forget() {
        NAMED.clear();
    }

    /** The normal entries of a trader by level or group; empty if they are not known. */
    static Map<String, OriginalPool> pools(ResourceLocation trader, FeatureFlagSet features) {
        Map<String, OriginalPool> pools = new LinkedHashMap<>();
        if (Traders.isProfession(trader)) {
            VillagerProfession profession = BuiltInRegistries.VILLAGER_PROFESSION.get(trader);
            Int2ObjectMap<VillagerTrades.ItemListing[]> levels = features.contains(FeatureFlags.TRADE_REBALANCE) ? VillagerTrades.EXPERIMENTAL_TRADES.get(profession) : null;
            if (levels == null) levels = VillagerTrades.TRADES.get(profession);
            if (levels == null) return pools;
            for (int level = 1; level <= 5; level++) {
                VillagerTrades.ItemListing[] listings = levels.get(level);
                VillagerApi.Level plan = VillagerApi.level(trader, level);
                if (plan != null) {
                    OriginalPool pool = planned("" + level, plan, listings == null ? new VillagerTrades.ItemListing[0] : listings);
                    if (pool != null) pools.put("" + level, pool);
                } else if (listings != null && listings.length > 0) pools.put("" + level, new OriginalPool(named("" + level, listings), new Pick(2, 2), 1));
            }
        } else if (trader.equals(Traders.WANDERING_TRADER)) {
            if (features.contains(FeatureFlags.TRADE_REBALANCE)) {
                int number = 0;
                for (var pool : VillagerTrades.EXPERIMENTAL_WANDERING_TRADER_TRADES) {
                    String name = "" + ++number;
                    pools.put(name, new OriginalPool(named(name, pool.getLeft()), new Pick(pool.getRight(), pool.getRight()), 1));
                }
                return pools;
            }
            VillagerTrades.ItemListing[] common = VillagerTrades.WANDERING_TRADER_TRADES.get(1), rare = VillagerTrades.WANDERING_TRADER_TRADES.get(2);
            if (common != null) pools.put("common", new OriginalPool(named("common", common), new Pick(5, 5), 1));
            if (rare != null) pools.put("rare", new OriginalPool(named("rare", rare), new Pick(1, 1), 1));
        } else {
            GoblinTraders.pools(trader).forEach(pools::put);
        }
        return pools;
    }

    /**
     * The same as {@code VillagerPackTradeSelector.addOffers}: two of the offers of the game, then the groups of the packs one after the other, and at the end the limit. The
     * first of them stands right in the level. Null if there is nothing.
     */
    @Nullable
    private static OriginalPool planned(String level, VillagerApi.Level plan, VillagerTrades.ItemListing[] table) {
        VillagerKinds others = plan.excluded().isEmpty() ? VillagerKinds.ALL : new VillagerKinds(Set.of(), plan.excluded());
        List<VillagerApi.Group> groups = new ArrayList<>();
        List<VillagerApi.Listing> normal = plan.normal() ? Stream.of(table).filter(listing -> !VillagerApi.isPublished(listing)).map(listing -> new VillagerApi.Listing(listing, 1, null)).toList() : List.of();
        if (!normal.isEmpty()) groups.add(new VillagerApi.Group(normal, 2));
        plan.groups().stream().filter(group -> !group.listings().isEmpty()).forEach(groups::add);
        if (groups.isEmpty()) return null;
        List<VillagerTrades.ItemListing> listings = groups.stream().flatMap(group -> group.listings().stream()).map(VillagerApi.Listing::listing).toList();
        List<Original> named = named(level, plan.plan(), listings, listing -> (merchant, random) -> listing.getOffer((Entity) merchant, random));
        List<OriginalPool> pools = new ArrayList<>();
        int from = 0;
        for (VillagerApi.Group group : groups) {
            int size = group.listings().size(), amount = group.amount() == null ? size : Math.min(size, group.amount());
            // Weights only count within their group, unless some of all offers are left out at the end.
            int part = common((plan.most() == null ? List.of(group) : groups).stream().flatMap(one -> one.listings().stream()));
            List<Terms> terms = group.listings().stream().map(listing -> new Terms(weight(listing.weight() / part), listing.types() == null ? others : new VillagerKinds(listing.types(), Set.of()))).toList();
            pools.add(new OriginalPool(named.subList(from, from + size), new Pick(amount, amount), 1, terms, Map.of(), null));
            from += size;
        }
        Map<String, OriginalPool> more = new LinkedHashMap<>();
        for (int i = 1; i < pools.size(); i++) more.put("villagerpack_" + i, pools.get(i));
        OriginalPool first = pools.getFirst();
        return new OriginalPool(first.entries(), first.pick(), 1, first.terms(), more, plan.most());
    }

    /** The largest number all weights can be divided by. */
    private static int common(Stream<VillagerApi.Listing> listings) {
        return listings.mapToInt(VillagerApi.Listing::weight).reduce(0, (a, b) -> {
            while (b != 0) {
                int rest = a % b;
                a = b;
                b = rest;
            }
            return a;
        });
    }

    /** The usual weight there is 1, in trader files it is "normal". */
    private static int weight(int weight) {
        return (int) Math.min(TraderFileReader.MAX_CHANCE, (long) weight * Terms.USUAL.weight());
    }

    static Optional<Original> find(ResourceLocation trader, Merchant merchant, String key) {
        return merchant instanceof Entity entity ? find(trader, entity.level().enabledFeatures(), key) : Optional.empty();
    }

    static Optional<Original> find(ResourceLocation trader, FeatureFlagSet features, String key) {
        return pools(trader, features).values().stream().flatMap(OriginalPool::all).filter(original -> original.key().equals(key)).findFirst();
    }

    private static List<Original> named(String pool, VillagerTrades.ItemListing[] listings) {
        return named(pool, listings, List.of(listings), listing -> (merchant, random) -> listing.getOffer((Entity) merchant, random));
    }

    /**
     * Gives every entry of a pool its key.
     *
     * @param table the object the mod keeps the entries in; a new one after a reload is worked out again
     */
    static <T> List<Original> named(String pool, Object table, List<T> entries, Function<T, Maker> maker) {
        return NAMED.computeIfAbsent(table, t -> name(pool, entries, maker));
    }

    private static <T> List<Original> name(String pool, List<T> entries, Function<T, Maker> maker) {
        List<Description> descriptions = entries.stream().map(Description::new).toList();
        Map<String, Integer> names = new TreeMap<>(), exact = new TreeMap<>();
        descriptions.forEach(description -> names.merge(description.name(), 1, Integer::sum));
        List<Original> named = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Description description = descriptions.get(i);
            String key = pool + "/" + description.name();
            if (names.get(description.name()) > 1) key += "~" + TraderFileReader.sum(description.text.toString());
            int same = exact.merge(key, 1, Integer::sum); // twice the very same entry
            named.add(new Original(same == 1 ? key : key + "#" + same, description.map, description.depends, maker.apply(entries.get(i))));
        }
        return named;
    }

    /** What an entry consists of, read from its fields. */
    private static final class Description {
        private final StringBuilder text = new StringBuilder();
        private String type;
        private String item = "";
        private boolean map, depends;

        Description(Object listing) {
            Object inner = listing;
            for (int i = 0; i < MAX_DEPTH; i++) { // an entry that only wraps another one
                List<Object> values = fields(inner).values().stream().toList();
                if (values.size() != 1 || !(values.getFirst() instanceof VillagerTrades.ItemListing wrapped)) break;
                inner = wrapped;
            }
            type = typeName(inner.getClass());
            map = type.contains("TreasureMap");
            describe(inner, 0);
        }

        String name() {
            return item.isEmpty() ? type : type + "/" + item;
        }

        private static String typeName(Class<?> type) {
            String name = type.getName().replaceFirst("\\$\\$Lambda.*|(\\$\\d+)+$", ""); // without a name of its own: the class around it
            return name.substring(Math.max(name.lastIndexOf('.'), name.lastIndexOf('$')) + 1);
        }

        private static Map<String, Object> fields(Object object) {
            Map<String, Object> values = new TreeMap<>();
            for (Class<?> type = object.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    try {
                        field.setAccessible(true);
                        Object value = field.get(object);
                        if (value != null) values.putIfAbsent(field.getName(), value);
                    } catch (IllegalAccessException | RuntimeException e) {
                        values.putIfAbsent(field.getName(), "?");
                    }
                }
            }
            return values;
        }

        private void found(ResourceLocation id) {
            if (item.isEmpty() && !id.equals(BuiltInRegistries.ITEM.getKey(Items.EMERALD)) && !id.getPath().equals("air")) item = id.getPath();
        }

        private void describe(Object value, int depth) {
            switch (value) {
                case String s -> text.append(s);
                case Number n -> text.append(n);
                case Boolean b -> text.append(b);
                case Enum<?> e -> text.append(e.name());
                case ResourceLocation id when BuiltInRegistries.ITEM.containsKey(id) -> item(id, 1);
                case ResourceLocation id -> text.append(id);
                case JsonElement json -> text.append(json);
                case ResourceKey<?> key -> text.append(key.location());
                case TagKey<?> tag -> {
                    text.append('#').append(tag.location());
                    map |= tag.registry().equals(Registries.STRUCTURE);
                }
                case Item one -> item(BuiltInRegistries.ITEM.getKey(one), 1);
                case ItemStack stack -> {
                    item(BuiltInRegistries.ITEM.getKey(stack.getItem()), stack.getCount());
                    text.append(stack.getComponentsPatch().entrySet().stream().map(entry -> "" + BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(entry.getKey())).sorted().collect(Collectors.joining(",")));
                }
                case ItemCost cost -> item(BuiltInRegistries.ITEM.getKey(cost.item().value()), cost.count());
                case Holder<?> holder -> {
                    if (holder.isBound() && holder.value() instanceof Item one) item(BuiltInRegistries.ITEM.getKey(one), 1);
                    else text.append(holder.unwrapKey().map(key -> "" + key.location()).orElse("?"));
                    map |= holder.isBound() && holder.value() instanceof MapDecorationType;
                }
                case NumberProvider number when !(number instanceof ConstantValue) -> {
                    depends = true;
                    text.append(NumberProviders.CODEC.encodeStart(JsonOps.INSTANCE, number).result().map(Object::toString).orElseGet(() -> typeName(number.getClass())));
                }
                case LootItemCondition condition -> {
                    depends = true;
                    text.append(LootItemCondition.DIRECT_CODEC.encodeStart(JsonOps.INSTANCE, condition).result().map(Object::toString).orElseGet(() -> typeName(condition.getClass())));
                }
                case LootItemFunction function -> {
                    String written = LootItemFunctions.ROOT_CODEC.encodeStart(JsonOps.INSTANCE, function).result().map(Object::toString).orElse("");
                    depends |= !SETTING.matcher(written).find() || CHANGING.matcher(written).find();
                    text.append(written.isEmpty() ? typeName(function.getClass()) : written);
                }
                case VillagerType type -> text.append(BuiltInRegistries.VILLAGER_TYPE.getKey(type));
                case Optional<?> optional -> optional.ifPresent(inner -> describe(inner, depth));
                case Object[] array -> all(Stream.of(array), depth);
                case Map<?, ?> entries -> all(entries.entrySet().stream().sorted(Comparator.comparing(entry -> keyText(entry.getKey()))).flatMap(entry -> Stream.of(keyText(entry.getKey()), entry.getValue())), depth);
                case Collection<?> values -> all(values.stream(), depth);
                default -> {
                    text.append(typeName(value.getClass()));
                    if (depth >= MAX_DEPTH || !isOpen(value)) return;
                    text.append('{');
                    fields(value).forEach((name, inner) -> {
                        text.append(name).append('=');
                        describe(inner, depth + 1);
                        text.append(';');
                        map |= Boolean.TRUE.equals(inner) && name.toLowerCase(Locale.ROOT).contains("map");
                    });
                    text.append('}');
                }
            }
        }

        /** Large things of the game (registries, levels) would never end and are different every time. */
        private static boolean isOpen(Object value) {
            if (value instanceof VillagerTrades.ItemListing) return true;
            return !(value instanceof HolderLookup.Provider) && (value instanceof Record || Stream.of("java.", "net.minecraft.", "net.neoforged.", "com.mojang.").noneMatch(value.getClass().getName()::startsWith));
        }

        private static String keyText(Object key) {
            return key instanceof VillagerType type ? "" + BuiltInRegistries.VILLAGER_TYPE.getKey(type) : "" + key;
        }

        private void item(ResourceLocation id, int count) {
            found(id);
            text.append(count).append('x').append(id);
        }

        private void all(Stream<?> values, int depth) {
            text.append('[');
            if (depth < MAX_DEPTH) values.forEach(value -> {
                if (value != null) describe(value, depth + 1);
                text.append(',');
            });
            text.append(']');
        }
    }
}
