package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.trader.TraderFile.Pick;
import com.google.gson.JsonElement;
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
import java.util.TreeMap;
import java.util.function.Function;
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

/**
 * The offers the game and other mods make without a file. The game has no names for them, so each one gets a key from what it
 * is: its class, the first item it is about, and a check sum if that is not enough. The key does not depend on the order, so
 * another mod that adds offers does not turn it into something else.
 */
public final class OriginalOffers {
    private static final int MAX_DEPTH = 5;

    /** Makes a new offer, or null if there is none at the moment. */
    interface Maker {
        @Nullable
        MerchantOffer create(Merchant merchant, RandomSource random);
    }

    /**
     * @param key level or group, class and item, for example "1/EnchantBookForEmeralds"
     * @param map a treasure map: it searches the world for a structure, that takes long
     */
    public record Original(String key, boolean map, Maker maker) {
        @Nullable
        MerchantOffer create(Merchant merchant, RandomSource random) {
            return maker.create(merchant, random);
        }
    }

    /** The normal entries of one level or group and how they are drawn. */
    public record OriginalPool(List<Original> entries, Pick pick, double chance) {}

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
                if (listings == null || listings.length == 0) continue;
                Pick pick = VillagerApi.pick(trader, level, listings).orElse(new Pick(2, 2));
                pools.put("" + level, new OriginalPool(named("" + level, listings), pick, 1));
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

    static Optional<Original> find(ResourceLocation trader, Merchant merchant, String key) {
        return merchant instanceof Entity entity ? find(trader, entity.level().enabledFeatures(), key) : Optional.empty();
    }

    static Optional<Original> find(ResourceLocation trader, FeatureFlagSet features, String key) {
        return pools(trader, features).values().stream().flatMap(pool -> pool.entries().stream()).filter(original -> original.key().equals(key)).findFirst();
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
            named.add(new Original(same == 1 ? key : key + "#" + same, description.map, maker.apply(entries.get(i))));
        }
        return named;
    }

    /** What an entry consists of, read from its fields. */
    private static final class Description {
        private final StringBuilder text = new StringBuilder();
        private String type;
        private String item = "";
        private boolean map;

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
