package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.trade.Fraction;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * One file with values, see docs/values.md. The same format for the list Tradescope writes, the one of a pack and those in data packs.
 *
 * @param name       where it is, for messages
 * @param items      values of single items
 * @param tags       values of everything in a tag, the first one counts
 * @param surcharges what a data component of an item is worth on top, by component and value
 * @param marks      data components that say an item came from a merchant: no surcharge then
 * @param buyers     which kinds of found items a merchant buys
 * @param levels     what gear without any other value is worth at least, by its level of RarityCore
 * @param crafted    the same for gear with a recipe, only where it differs
 * @param special    data components of gear that players are asked about before they sell it, like the parts of a set
 * @param asked      single values of data components players are asked about as well, like the highest rarity of a mod
 * @param gems       data components with gems in them, which go away with the item
 * @param offered    goods seen at merchants whose offers cannot be read in advance and the least they can cost, only in the generated file
 */
record ValueFile(String name, Map<Item, Entry> items, Map<TagKey<Item>, Entry> tags, Map<ResourceLocation, Map<String, Fraction>> surcharges, List<ResourceLocation> marks,
                 Map<ResourceLocation, List<TagKey<Item>>> buyers, Map<Integer, Fraction> levels, Map<Integer, Fraction> crafted, List<ResourceLocation> special,
                 Map<ResourceLocation, List<String>> asked, List<ResourceLocation> gems, Map<Goods, Fraction> offered) {
    /** Highest value anybody can write, so no sum ever gets too large. */
    private static final BigDecimal MOST = BigDecimal.valueOf(1_000_000);

    /**
     * @param value  emeralds for one piece, 0: merchants never buy it as a found item
     * @param source where the value comes from
     * @param from   more about it: the merchant, the recipe, the damage
     * @param check  only a guess, somebody should look at it
     */
    record Entry(Fraction value, String source, String from, boolean check) {
        /** Merchants only sell it. The value is written down, but nobody buys it because of that. */
        static final String SOLD = "merchant sells";

        boolean isBought() {
            return value.signum() > 0 && !source.equals(SOLD);
        }
    }

    /** Goods of a merchant: an item, and what its rarity would be worth on top. */
    record Goods(Item item, Fraction surcharge) {}

    ValueFile(String name) {
        this(name, new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), new ArrayList<>(), new LinkedHashMap<>(), new TreeMap<>(), new TreeMap<>(), new ArrayList<>(),
            new LinkedHashMap<>(), new ArrayList<>(), new LinkedHashMap<>());
    }

    /**
     * Reads what can be read, everything else is reported with its place and left out.
     *
     * @param isMissing is this the name of a mod that is not there? Its items are left out without a message
     */
    static ValueFile read(String name, JsonElement json, Predicate<String> isMissing, BiConsumer<String, String> problems) {
        ValueFile file = new ValueFile(name);
        if (!(json instanceof JsonObject root)) {
            problems.accept("", "expected an object { ... }");
            return file;
        }
        section(root, "values", problems).forEach((key, value) -> {
            String place = "values, " + key;
            Entry entry = entry(name, place, value, problems);
            if (entry == null) return;
            ResourceLocation id = ResourceLocation.tryParse(key.startsWith("#") ? key.substring(1) : key);
            if (id == null) problems.accept(place, "is no valid name");
            else if (key.startsWith("#")) file.tags.put(TagKey.create(Registries.ITEM, id), entry);
            else if (BuiltInRegistries.ITEM.containsKey(id)) file.items.put(BuiltInRegistries.ITEM.get(id), entry);
            else if (!isMissing.test(id.getNamespace())) problems.accept(place, "there is no such item");
        });
        section(root, "surcharges", problems).forEach((key, values) -> {
            String place = "surcharges, " + key;
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id == null || !(values instanceof JsonObject all)) {
                problems.accept(place, "expected the name of a data component and { \"value\": emeralds }");
                return;
            }
            Map<String, Fraction> read = new LinkedHashMap<>();
            all.asMap().forEach((value, worth) -> {
                Fraction amount = amount(place + ", " + value, worth, problems);
                if (amount != null) read.put(value, amount);
            });
            file.surcharges.put(id, read);
        });
        components(root, "from_merchants", file.marks, problems);
        components(root, "ask_first", file.special, problems);
        section(root, "ask_first_values", problems).forEach((key, values) -> {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null && values instanceof JsonArray array && isTexts(array)) file.asked.put(id, texts(array));
            else problems.accept("ask_first_values, " + key, "expected the name of a data component and a list of its values like [\"apotheosis:mythic\"]");
        });
        components(root, "gems", file.gems, problems);
        levels(root, "raritycore_levels", file.levels, problems);
        levels(root, "raritycore_levels_with_recipe", file.crafted, problems);
        section(root, "buyers", problems).forEach((key, value) -> {
            ResourceLocation id = ResourceLocation.tryParse(key);
            List<TagKey<Item>> tags = new ArrayList<>();
            boolean fine = id != null && value instanceof JsonArray;
            if (fine) for (JsonElement one : (JsonArray) value) {
                ResourceLocation tag = one instanceof JsonPrimitive text && text.isString() && text.getAsString().startsWith("#") ? ResourceLocation.tryParse(text.getAsString().substring(1)) : null;
                if (tag == null) fine = false;
                else tags.add(TagKey.create(Registries.ITEM, tag));
            }
            if (fine) file.buyers.put(id, tags);
            else problems.accept("buyers, " + key, "expected the name of a merchant and a list of item tags like [\"#tradescope:found/weapons\"]");
        });
        section(root, "offered", problems).forEach((key, value) -> {
            String[] parts = key.split(" \\+", 2);
            ResourceLocation id = ResourceLocation.tryParse(parts[0]);
            Fraction surcharge = parts.length == 1 ? Fraction.ZERO : amount("offered, " + key, new JsonPrimitive(parts[1]), problems);
            Fraction cost = amount("offered, " + key, value, problems);
            if (id != null && surcharge != null && cost != null && BuiltInRegistries.ITEM.containsKey(id)) file.offered.put(new Goods(BuiltInRegistries.ITEM.get(id), surcharge), cost);
        });
        return file;
    }

    private static void components(JsonObject root, String key, List<ResourceLocation> to, BiConsumer<String, String> problems) {
        list(root, key, problems).forEach(value -> {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id == null) problems.accept(key + ", " + value, "is no valid name of a data component");
            else to.add(id);
        });
    }

    private static void levels(JsonObject root, String key, Map<Integer, Fraction> to, BiConsumer<String, String> problems) {
        section(root, key, problems).forEach((level, value) -> {
            if (!level.matches("[1-9]")) {
                problems.accept(key + ", " + level, "expected a level of RarityCore, a number from 1 to 9");
                return;
            }
            Fraction amount = amount(key + ", " + level, value, problems);
            if (amount != null) to.put(Integer.parseInt(level), amount);
        });
    }

    private static Map<String, JsonElement> section(JsonObject root, String key, BiConsumer<String, String> problems) {
        JsonElement found = root.get(key);
        if (found instanceof JsonObject object) return object.asMap();
        if (found != null) problems.accept(key, "expected an object { ... }");
        return Map.of();
    }

    private static List<String> list(JsonObject root, String key, BiConsumer<String, String> problems) {
        JsonElement found = root.get(key);
        if (found == null) return List.of();
        if (found instanceof JsonArray array && isTexts(array)) return texts(array);
        problems.accept(key, "expected a list of texts");
        return List.of();
    }

    private static boolean isTexts(JsonArray array) {
        return array.asList().stream().allMatch(value -> value instanceof JsonPrimitive text && text.isString());
    }

    private static List<String> texts(JsonArray array) {
        return array.asList().stream().map(JsonElement::getAsString).toList();
    }

    @Nullable
    private static Entry entry(String name, String place, JsonElement value, BiConsumer<String, String> problems) {
        if (value instanceof JsonObject object) {
            Fraction amount = amount(place, object.get("value"), problems);
            return amount == null ? null : new Entry(amount, text(object, "source", name), text(object, "from", ""), object.get("check") instanceof JsonPrimitive check && check.getAsBoolean());
        }
        Fraction amount = amount(place, value, problems);
        return amount == null ? null : new Entry(amount, name, "", false);
    }

    private static String text(JsonObject object, String key, String other) {
        return object.get(key) instanceof JsonPrimitive text && text.isString() ? text.getAsString() : other;
    }

    /** Emeralds with at most three decimals, more are cut off. Null and a message if it is something else. */
    @Nullable
    private static Fraction amount(String place, @Nullable JsonElement json, BiConsumer<String, String> problems) {
        if (json instanceof JsonPrimitive number && (number.isNumber() || place.startsWith("offered"))) {
            try {
                BigDecimal value = new BigDecimal(number.getAsString());
                if (value.signum() >= 0 && value.compareTo(MOST) <= 0) return new Fraction(value.setScale(3, RoundingMode.DOWN).unscaledValue().longValueExact(), 1000);
            } catch (ArithmeticException | NumberFormatException e) { // the message below
            }
        }
        problems.accept(place, "expected emeralds for one piece, a number from 0 to " + MOST);
        return null;
    }

    /** What stands in another file as well comes from there. */
    void add(ValueFile other) {
        items.putAll(other.items);
        Map<TagKey<Item>, Entry> before = new LinkedHashMap<>(tags);
        tags.clear();
        tags.putAll(other.tags);
        before.forEach(tags::putIfAbsent);
        surcharges.putAll(other.surcharges);
        marks.addAll(other.marks);
        buyers.putAll(other.buyers);
        levels.putAll(other.levels);
        crafted.putAll(other.crafted);
        special.addAll(other.special);
        asked.putAll(other.asked);
        gems.addAll(other.gems);
    }

    /** Null if nothing is said about this item. */
    @Nullable
    Entry entry(Item item) {
        Entry entry = items.get(item);
        if (entry != null) return entry;
        for (Map.Entry<TagKey<Item>, Entry> tag : tags.entrySet()) if (new ItemStack(item).is(tag.getKey())) return tag.getValue();
        return null;
    }

    /** At most three decimals. Values are never finer than that. */
    static String text(Fraction value) {
        return new BigDecimal(value.numerator()).divide(new BigDecimal(value.denominator()), 3, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
    }

    /** One line for each entry, sorted by name. */
    String write() {
        StringBuilder out = new StringBuilder("{\n  \"note\": \"Written by Tradescope. Do not change this file, put your own values into custom.json.\",\n  \"offered\": {");
        lines(out, offered.entrySet().stream().map(entry -> quoted(id(entry.getKey().item()) + (entry.getKey().surcharge().signum() > 0 ? " +" + text(entry.getKey().surcharge()) : "")) + ": " + text(entry.getValue())).sorted().toList());
        out.append("},\n  \"values\": {");
        lines(out, items.entrySet().stream().map(entry -> quoted(id(entry.getKey())) + ": { \"value\": " + text(entry.getValue().value()) + ", \"source\": " + quoted(entry.getValue().source())
            + (entry.getValue().from().isEmpty() ? "" : ", \"from\": " + quoted(entry.getValue().from())) + (entry.getValue().check() ? ", \"check\": true" : "") + " }").sorted().toList());
        return out.append("}\n}\n").toString();
    }

    private static void lines(StringBuilder out, List<String> lines) {
        if (!lines.isEmpty()) out.append("\n    ").append(String.join(",\n    ", lines)).append("\n  ");
    }

    private static String quoted(String text) {
        return new JsonPrimitive(text).toString();
    }

    static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }
}
