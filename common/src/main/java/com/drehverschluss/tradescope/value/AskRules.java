package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.wanted.ItemReading;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Which found items the window asks about before they are sold. Parts of a set always, then "never" wins, then everything else. The rules of several files add up. */
final class AskRules {
    private static final TagKey<Item> FIRST = tag("ask_first"), NEVER = tag("ask_never");
    private static final Set<String> KEYS = Set.of("match", "with");
    /** Highest level of RarityCore. */
    private static final int MOST = 9;

    /** Data components that are enough by themselves, like the one of the parts of a set. */
    private final List<ResourceLocation> components = new ArrayList<>();
    /** Single values of data components, like the highest rarity of a mod. */
    private final Map<ResourceLocation, List<String>> values = new LinkedHashMap<>();
    private final List<Wanted> first = new ArrayList<>(), never = new ArrayList<>();
    /** From this level of RarityCore on, 0: the level does not matter. Null if the file says nothing about it. */
    @Nullable
    private Integer level;

    private static TagKey<Item> tag(String name) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "found/" + name));
    }

    void read(JsonObject root, BiConsumer<String, String> problems) {
        ValueFile.components(root, "ask_first", components, problems);
        ValueFile.section(root, "ask_first_values", problems).forEach((key, list) -> {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null && list instanceof JsonArray array && ValueFile.isTexts(array)) values.put(id, ValueFile.texts(array));
            else problems.accept("ask_first_values, " + key, "expected the name of a data component and a list of its values like [\"apotheosis:mythic\"]");
        });
        conditions(root, "ask_first_items", first, problems);
        conditions(root, "ask_never_items", never, problems);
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
        ItemReading reading = new ItemReading(stack);
        if (stack.is(NEVER) || never.stream().anyMatch(wanted -> wanted.matches(reading))) return false;
        return stack.is(FIRST) || first.stream().anyMatch(wanted -> wanted.matches(reading)) || hasValue(stack) || level != null && level > 0 && Rarity.highest(stack) >= level;
    }

    private boolean hasValue(ItemStack stack) {
        return values.entrySet().stream().anyMatch(rule -> {
            String value = Values.component(stack, rule.getKey());
            return value != null && rule.getValue().contains(value);
        });
    }

    /** The same way of writing as in trader files. Whatever belongs to a mod that is not there is left out without a message. */
    private static void conditions(JsonObject root, String key, List<Wanted> to, BiConsumer<String, String> problems) {
        JsonElement found = root.get(key);
        if (found == null) return;
        if (!(found instanceof JsonArray list)) {
            problems.accept(key, "expected a list like [{ \"match\": \"minecraft:bow\" }]");
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            String place = key + ", entry " + (i + 1);
            if (!(list.get(i) instanceof JsonObject entry)) {
                problems.accept(place, "expected something like { \"match\": \"minecraft:bow\" }");
                continue;
            }
            String unknown = entry.keySet().stream().filter(word -> !KEYS.contains(word)).findFirst().orElse(null);
            if (unknown != null) {
                problems.accept(place, "unknown word \"" + unknown + "\", only \"match\" and \"with\" are possible");
                continue;
            }
            try {
                to.add(Wanted.read(entry, PropertyFiles.current()));
            } catch (WantedException e) {
                if (e.missing() == null) problems.accept(place, e.getMessage());
            }
        }
    }
}
