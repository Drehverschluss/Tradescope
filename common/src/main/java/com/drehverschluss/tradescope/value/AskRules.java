package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.Constants;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Which found items the window asks about before they are sold. Parts of a set always, then "never" wins, then everything else. The rules of several files add up. */
final class AskRules {
    private static final TagKey<Item> FIRST = tag("ask_first"), NEVER = tag("ask_never");
    private static final Set<String> KEYS = Set.of("items", "count", "components", "predicates");
    /** Highest level of RarityCore. */
    private static final int MOST = 9;

    /** Data components that are enough by themselves, like the one of the parts of a set. */
    private final List<ResourceLocation> components = new ArrayList<>();
    /** Single values of data components, like the highest rarity of a mod. */
    private final Map<ResourceLocation, List<String>> values = new LinkedHashMap<>();
    private final List<Predicate<ItemStack>> first = new ArrayList<>(), never = new ArrayList<>();
    /** From this level of RarityCore on, 0: the level does not matter. Null if the file says nothing about it. */
    @Nullable
    private Integer level;

    private static TagKey<Item> tag(String name) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "found/" + name));
    }

    void read(JsonObject root, DynamicOps<JsonElement> ops, Predicate<String> isMissing, BiConsumer<String, String> problems) {
        ValueFile.components(root, "ask_first", components, problems);
        ValueFile.section(root, "ask_first_values", problems).forEach((key, list) -> {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null && list instanceof JsonArray array && ValueFile.isTexts(array)) values.put(id, ValueFile.texts(array));
            else problems.accept("ask_first_values, " + key, "expected the name of a data component and a list of its values like [\"apotheosis:mythic\"]");
        });
        conditions(root, "ask_first_items", first, ops, isMissing, problems);
        conditions(root, "ask_never_items", never, ops, isMissing, problems);
        JsonElement from = root.get("ask_first_level");
        if (from instanceof JsonPrimitive number && number.isNumber() && number.getAsString().matches("[0-" + MOST + "]")) level = number.getAsInt();
        else if (from != null) problems.accept("ask_first_level", "expected a level of RarityCore, a number from 1 to " + MOST + ", or 0 to turn it off");
    }

    /** What stands in the other file as well comes from there. */
    void add(AskRules other) {
        components.addAll(other.components);
        values.putAll(other.values);
        first.addAll(other.first);
        never.addAll(other.never);
        if (other.level != null) level = other.level;
    }

    boolean asksAbout(ItemStack stack) {
        if (components.stream().anyMatch(id -> Values.isThere(BuiltInRegistries.DATA_COMPONENT_TYPE.get(id), stack))) return true;
        if (stack.is(NEVER) || never.stream().anyMatch(condition -> condition.test(stack))) return false;
        return stack.is(FIRST) || first.stream().anyMatch(condition -> condition.test(stack)) || hasValue(stack) || level != null && level > 0 && Rarity.highest(stack) >= level;
    }

    private boolean hasValue(ItemStack stack) {
        return values.entrySet().stream().anyMatch(rule -> {
            String value = Values.component(stack, rule.getKey());
            return value != null && rule.getValue().contains(value);
        });
    }

    // ---------------------------------------------------------------- conditions in the format of the game

    private static void conditions(JsonObject root, String key, List<Predicate<ItemStack>> to, DynamicOps<JsonElement> ops, Predicate<String> isMissing, BiConsumer<String, String> problems) {
        JsonElement found = root.get(key);
        if (found == null) return;
        if (!(found instanceof JsonArray list)) {
            problems.accept(key, "expected a list of conditions for items like [{ \"items\": \"minecraft:bow\" }]");
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            String place = key + ", entry " + (i + 1);
            // The game ignores words it does not know, and a condition without anything fits every item.
            if (!(list.get(i) instanceof JsonObject entry) || entry.isEmpty()) {
                problems.accept(place, "expected a condition for items like { \"items\": \"minecraft:bow\" }");
                continue;
            }
            String unknown = entry.keySet().stream().filter(word -> !KEYS.contains(word)).findFirst().orElse(null);
            if (unknown != null) {
                problems.accept(place, "unknown word \"" + unknown + "\", only \"items\", \"count\", \"components\" and \"predicates\" are possible");
                continue;
            }
            DataResult<ItemPredicate> read = parse(entry, ops);
            if (read.result().isPresent()) to.add(withWholeNumbers(entry, read.result().get(), ops));
            else if (!namesMissing(entry, isMissing)) problems.accept(place, "the game cannot read this condition: " + shortened(read.error().map(DataResult.Error::message).orElse("")));
        }
    }

    /** The game lists everything it has tried, the last one says what is wrong. */
    private static String shortened(String message) {
        int last = message.lastIndexOf("Second: ");
        return last < 0 ? message : message.substring(last + "Second: ".length());
    }

    private static DataResult<ItemPredicate> parse(JsonObject entry, DynamicOps<JsonElement> ops) {
        try {
            return ItemPredicate.CODEC.parse(ops, entry);
        } catch (RuntimeException e) { // the data of other mods is read by their own code
            return DataResult.error(() -> String.valueOf(e.getMessage()));
        }
    }

    /**
     * The game turns a 5 in custom_data into the smallest kind of number, a byte. Mods write an int, and to the game that is something else, so the condition would never
     * fit. Written as text, a 5 is an int: both count here.
     */
    private static Predicate<ItemStack> withWholeNumbers(JsonObject entry, ItemPredicate usual, DynamicOps<JsonElement> ops) {
        JsonObject other = entry.deepCopy();
        boolean changed = false;
        for (String part : List.of("components", "predicates")) {
            if (!(other.get(part) instanceof JsonObject object)) continue;
            for (String name : List.of("minecraft:custom_data", "custom_data")) {
                if (!(object.get(name) instanceof JsonObject data)) continue;
                object.addProperty(name, data.toString());
                changed = true;
            }
        }
        ItemPredicate second = changed ? parse(other, ops).result().orElse(null) : null;
        return second == null ? usual : stack -> usual.test(stack) || second.test(stack);
    }

    /** Is anything in it from a mod that is not there? */
    private static boolean namesMissing(JsonElement json, Predicate<String> isMissing) {
        if (json instanceof JsonObject object) return object.asMap().entrySet().stream().anyMatch(entry -> isMissing(entry.getKey(), isMissing) || namesMissing(entry.getValue(), isMissing));
        if (json instanceof JsonArray array) return array.asList().stream().anyMatch(one -> namesMissing(one, isMissing));
        return json instanceof JsonPrimitive text && text.isString() && isMissing(text.getAsString(), isMissing);
    }

    private static boolean isMissing(String name, Predicate<String> isMissing) {
        ResourceLocation id = name.contains(":") ? ResourceLocation.tryParse(name.startsWith("#") ? name.substring(1) : name) : null;
        return id != null && isMissing.test(id.getNamespace());
    }
}
