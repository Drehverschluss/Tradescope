package com.drehverschluss.tradescope.client.editor;

import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.wanted.Property;
import com.drehverschluss.tradescope.wanted.PropertySet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What some items can have at all of a property with a list, and what of it can be together on one of them, so that nobody asks for something no item will ever have. The game and the
 * mods say it themselves, there is no list of it here. Only a help for choosing: loot and commands can do more, and no server refuses it.
 */
public final class Possible {
    /** Steps after which the counting ends. Then nothing is forbidden. */
    private static final int PATIENCE = 20_000;
    private static final Map<String, Possible> KNOWN = new HashMap<>();
    @Nullable
    private static PropertySet from;
    private static ItemStack lastSample = ItemStack.EMPTY;

    private final Map<String, List<String>> entries;
    /** What each kind of item can have, only the different ones. Null: nobody can say it, or everything is meant. */
    @Nullable
    private final Set<Set<String>> kinds;
    private final Set<String> all;
    @Nullable
    private final BiPredicate<String, String> together;

    private Possible(Property property, List<ItemStack> items, HolderLookup.Provider registries) {
        entries = property.entries();
        kinds = kinds(property, items, registries);
        all = kinds == null ? Set.of() : kinds.stream().flatMap(Collection::stream).collect(Collectors.toUnmodifiableSet());
        together = property.components().stream().map(component -> Services.PLATFORM.together(component, registries)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /**
     * @param group what the items are called together, null if it is only about this one item
     * @param items empty for every item there is
     */
    static Possible of(PropertySet properties, Property property, @Nullable String group, Supplier<List<ItemStack>> items, HolderLookup.Provider registries) {
        if (from != properties) { // a new list comes from the server after every /reload
            KNOWN.clear();
            from = properties;
        }
        if (group == null) {
            ItemStack sample = items.get().getFirst();
            if (!ItemStack.matches(sample, lastSample)) KNOWN.keySet().removeIf(key -> key.endsWith(" sample"));
            lastSample = sample.copy();
        }
        String key = property.key() + (group == null ? " sample" : " " + group + " group");
        Possible known = KNOWN.get(key);
        if (known == null) KNOWN.put(key, known = new Possible(property, items.get(), registries));
        return known;
    }

    @Nullable
    private static Set<Set<String>> kinds(Property property, List<ItemStack> items, HolderLookup.Provider registries) {
        if (property.known().isEmpty() || items.isEmpty() || items.stream().anyMatch(item -> item.is(Items.BOOK) || item.is(Items.ENCHANTED_BOOK))) return null; // everything goes into a book
        for (ResourceLocation component : property.components()) {
            Set<Set<String>> kinds = new HashSet<>();
            for (ItemStack item : items) {
                Set<String> some = Services.PLATFORM.possible(component, item, registries);
                if (some == null) break;
                kinds.add(some);
            }
            kinds.remove(Set.of());
            Set<String> known = new HashSet<>(property.known());
            // Some items say yes to nearly everything, like the Resonarium armor of Deeper and Darker. Four of them in a group of hundreds would make the list useless.
            Set<Set<String>> usual = kinds.stream().filter(kind -> kind.size() * 2 <= known.size()).collect(Collectors.toSet());
            if (!usual.isEmpty()) kinds = usual;
            Set<Set<String>> found = kinds;
            if (found.stream().anyMatch(kind -> kind.stream().anyMatch(known::contains))) return found; // never an empty list
        }
        return null;
    }

    private List<String> meant(String name) {
        return entries.getOrDefault(name, List.of(name));
    }

    /** Can at least one of the items have it? Of several with the same short name one is enough. */
    public boolean canHave(String name) {
        return kinds == null || meant(name).stream().anyMatch(all::contains);
    }

    /** Is there anything these items cannot have? */
    public boolean leavesOutAnything() {
        return kinds != null && entries.keySet().stream().anyMatch(name -> !canHave(name));
    }

    /** The first of these that can never be on the same item, null if there is none. */
    @Nullable
    public String against(Collection<String> chosen, String name) {
        return chosen.stream().filter(one -> !one.equals(name) && most(List.of(one, name)) < 2).findFirst().orElse(null);
    }

    /** How many of these can be on one item at once. */
    public int most(Collection<String> names) {
        if (names.size() < 2 || kinds == null && together == null) return names.size();
        int best = 1;
        int[] patience = {PATIENCE};
        for (Set<String> kind : kinds == null ? Set.of(Set.<String>of()) : kinds) {
            // What none of the items can have in the normal way somebody has chosen on purpose: then only the others matter.
            List<List<String>> there = names.stream().map(name -> kinds == null || !canHave(name) ? meant(name) : meant(name).stream().filter(kind::contains).toList()).filter(ids -> !ids.isEmpty()).toList();
            int all = 0;
            for (List<List<String>> some : apart(there)) all += most(some, 0, new java.util.ArrayDeque<>(), 0, patience);
            best = Math.max(best, all);
            if (patience[0] <= 0) return names.size();
        }
        return best;
    }

    /** Most of them get along with everything. Only what is connected by "not both" has to be tried out together: that is quick, also with hundreds of them. */
    private List<List<List<String>>> apart(List<List<String>> names) {
        List<List<List<String>>> all = new ArrayList<>();
        for (List<String> name : names) {
            List<List<List<String>>> touched = all.stream().filter(some -> some.stream().anyMatch(other -> isAgainst(name, other))).toList();
            List<List<String>> one = new ArrayList<>(List.of(name));
            touched.forEach(one::addAll);
            all.removeAll(touched);
            all.add(one);
        }
        return all;
    }

    private boolean isAgainst(List<String> name, List<String> other) {
        return together != null && name.stream().anyMatch(one -> other.stream().anyMatch(two -> !together.test(one, two)));
    }

    private int most(List<List<String>> names, int at, java.util.Deque<String> picked, int best, int[] patience) {
        best = Math.max(best, picked.size());
        if (at == names.size() || picked.size() + names.size() - at <= best || patience[0]-- <= 0) return best;
        for (String id : names.get(at)) {
            if (together != null && !picked.stream().allMatch(other -> together.test(other, id))) continue;
            picked.push(id);
            best = most(names, at + 1, picked, best, patience);
            picked.pop();
        }
        return most(names, at + 1, picked, best, patience);
    }

    /** The same for everything they can have. */
    public int most() {
        return kinds == null ? Integer.MAX_VALUE : most(entries.keySet().stream().filter(this::canHave).toList());
    }
}
