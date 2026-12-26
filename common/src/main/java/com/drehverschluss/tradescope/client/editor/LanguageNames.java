package com.drehverschluss.tradescope.client.editor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;

/**
 * Finds names for the values of mods nobody has written a file for: {@code apotheosis:armor/attribute/ironforged} stands in the language file as
 * {@code affix.apotheosis:armor/attribute/ironforged}, and so does everything else of its kind. That gives a name and a list to choose from. Rather no name than a wrong one: if
 * it is not clear which text is meant, there is none. What is found is only for showing.
 */
public final class LanguageNames {
    private static final int LONGEST = 80;
    /** Words that say nothing about a value. */
    private static final Set<String> ANYTHING = Set.of("id", "type", "name", "key", "value", "data", "item", "block", "properties", "property", "custom_data", "time", "mode", "level", "state");
    private static final List<String> ENDS = List.of("", ".name");

    /**
     * @param text    pattern for the translation key, like in a property file; null if every entry has one of its own in "names"
     * @param entries everything of the same kind, sorted
     * @param names   translation keys by entry
     */
    public record Found(@Nullable String text, List<String> entries, Map<String, String> names) {}

    /** Where a value was found: everything before and after it, and whether it is written with dots only. */
    private record Place(String start, String end, boolean dots) {}

    private final Map<String, String> texts;
    @Nullable
    private final HolderLookup.Provider registries;
    private final Map<Place, Found> known = new HashMap<>();

    public LanguageNames(Map<String, String> texts, @Nullable HolderLookup.Provider registries) {
        this.texts = texts;
        this.registries = registries;
    }

    /**
     * @param component where the value stands, @param path and where in it
     * @param value     one of the values on the item
     */
    @Nullable
    public Found find(ResourceLocation component, List<String> path, String value) {
        if (value.isEmpty() || value.length() > LONGEST) return null;
        ResourceLocation id = value.indexOf(':') > 0 ? ResourceLocation.tryParse(value) : null;
        Set<String> words = words(component, path);
        if (id != null) {
            // In "entity_data > variant" the last word counts, an "id" is one of whatever stands before it.
            boolean lastOnly = !path.isEmpty() && !Set.of("id", "type", "name", "key", "value").contains(path.getLast());
            Found registry = registry(id, lastOnly ? words(component.withPath("custom_data"), List.of(path.getLast())) : words);
            if (registry != null) return registry;
            return only(places(id), place -> Arrays.stream(place.start.split("[._]")).map(LanguageNames::stem).anyMatch(words::contains));
        }
        // "rare" is in many texts: only one that has the whole name of the component between two dots can be meant.
        Set<String> whole = new HashSet<>(words);
        whole.addAll(Arrays.asList(component.getPath().split("/")));
        whole.addAll(path);
        whole.removeAll(ANYTHING);
        return value.matches("[a-z0-9_]+") && value.matches(".*[a-z]{2}.*") ? only(ending(value), place -> Arrays.stream(place.start.split("[.]")).anyMatch(part -> whole.contains(part) || whole.contains(stem(part)))) : null;
    }

    // ---------------------------------------------------------------- in the language file

    /** The only place that says what the component is about. One that does not is something else with the same name: an ingredient, an armor trim, a kind of enemy. */
    @Nullable
    private Found only(Set<Place> places, Predicate<Place> fits) {
        List<Place> fitting = places.stream().filter(fits).toList();
        Place place = fitting.size() == 1 ? fitting.getFirst() : null;
        return place == null ? null : known.computeIfAbsent(place, one -> one.dots || !one.start.isEmpty() && middles(one).anyMatch(middle -> middle.indexOf(':') > 0) ? entries(one) : shortEntries(one));
    }

    private Set<Place> places(ResourceLocation id) {
        Set<Place> places = new LinkedHashSet<>();
        String whole = id.toString(), dots = id.getNamespace() + "." + id.getPath().replace('/', '.');
        for (String key : texts.keySet()) for (String end : ENDS) {
            if (key.endsWith("." + whole + end)) places.add(new Place(key.substring(0, key.length() - whole.length() - end.length()), end, false));
            else if (key.endsWith("." + dots + end)) places.add(new Place(key.substring(0, key.length() - dots.length() - end.length()), end, true));
        }
        return places;
    }

    private Set<Place> ending(String value) {
        Set<Place> places = new LinkedHashSet<>();
        for (String key : texts.keySet()) for (String end : ENDS) if (key.endsWith("." + value + end)) places.add(new Place(key.substring(0, key.length() - value.length() - end.length()), end, false));
        return places;
    }

    /** What stands at this place for all other values. */
    private Stream<String> middles(Place place) {
        return texts.keySet().stream().filter(key -> key.length() > place.start.length() + place.end.length() && key.startsWith(place.start) && key.endsWith(place.end)).map(key -> key.substring(place.start.length(), key.length() - place.end.length()));
    }

    private Found entries(Place place) {
        Set<String> all = middles(place).collect(Collectors.toCollection(HashSet::new));
        List<String> ids = new ArrayList<>();
        for (String one : all) {
            int dot = one.lastIndexOf('.');
            if (dot > 0 && all.contains(one.substring(0, dot))) continue; // "....suffix" and "....desc" belong to an entry
            if (!place.dots) {
                if (one.indexOf(':') > 0 && ResourceLocation.tryParse(one) != null) ids.add(one);
                continue;
            }
            int first = one.indexOf('.');
            ResourceLocation id = first < 1 ? null : ResourceLocation.tryBuild(one.substring(0, first), one.substring(first + 1).replace('.', '/'));
            if (id != null) ids.add(id.toString());
        }
        return new Found(place.start + (place.dots ? "%n.%p" : "%s") + place.end, ids.stream().distinct().sorted().toList(), Map.of());
    }

    private Found shortEntries(Place place) {
        return new Found(place.start + "%s" + place.end, middles(place).filter(one -> one.matches("[a-z0-9_]+")).sorted().toList(), Map.of());
    }

    // ---------------------------------------------------------------- in a registry of the game

    @Nullable
    private Found registry(ResourceLocation id, Set<String> words) {
        List<Found> named = new ArrayList<>();
        add(named, words, id, "item", BuiltInRegistries.ITEM, net.minecraft.world.item.Item::getDescriptionId);
        add(named, words, id, "block", BuiltInRegistries.BLOCK, net.minecraft.world.level.block.Block::getDescriptionId);
        add(named, words, id, "effect", BuiltInRegistries.MOB_EFFECT, net.minecraft.world.effect.MobEffect::getDescriptionId);
        add(named, words, id, "attribute", BuiltInRegistries.ATTRIBUTE, net.minecraft.world.entity.ai.attributes.Attribute::getDescriptionId);
        add(named, words, id, "entity", BuiltInRegistries.ENTITY_TYPE, net.minecraft.world.entity.EntityType::getDescriptionId);
        if (registries != null && words.contains("enchantment")) registries.lookup(Registries.ENCHANTMENT).filter(all -> all.listElementIds().anyMatch(key -> key.location().equals(id)))
            .ifPresent(all -> named.add(new Found("enchantment.%n.%p", all.listElementIds().map(key -> key.location().toString()).sorted().toList(), Map.of())));
        return named.size() == 1 ? named.getFirst() : null;
    }

    private static <T> void add(List<Found> named, Set<String> words, ResourceLocation id, String word, Registry<T> registry, Function<T, String> name) {
        if (!words.contains(word) || !registry.containsKey(id)) return;
        Map<String, String> names = new LinkedHashMap<>();
        registry.keySet().stream().sorted().forEach(one -> names.put(one.toString(), Objects.requireNonNullElse(name.apply(registry.get(one)), one.toString())));
        named.add(new Found(null, List.copyOf(names.keySet()), names));
    }

    // ---------------------------------------------------------------- words

    /** "affix" for apotheosis:affixes, everything that says what a component is about. */
    private static Set<String> words(ResourceLocation component, List<String> path) {
        Stream<String> all = component.getPath().equals("custom_data") ? path.stream() : Stream.concat(Stream.of(component.getPath()), path.stream());
        return all.flatMap(one -> Arrays.stream(one.toLowerCase(java.util.Locale.ROOT).split("[^a-z]+"))).map(LanguageNames::stem).filter(one -> one.length() > 2).collect(Collectors.toSet());
    }

    static String stem(String word) {
        if (word.endsWith("ies") && word.length() > 4) return word.substring(0, word.length() - 3) + "y";
        if (word.endsWith("xes") || word.endsWith("sses") || word.endsWith("ches")) return word.substring(0, word.length() - 2);
        return word.endsWith("s") && !word.endsWith("ss") && word.length() > 3 ? word.substring(0, word.length() - 1) : word;
    }
}
