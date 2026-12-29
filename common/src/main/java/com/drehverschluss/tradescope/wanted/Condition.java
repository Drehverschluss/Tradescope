package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.wanted.Value.Mark;
import com.drehverschluss.tradescope.wanted.Value.Names;
import com.drehverschluss.tradescope.wanted.Value.Num;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/** What is asked about one property. The way of writing is the same everywhere, see docs/properties.md. */
public sealed interface Condition {
    boolean test(@Nullable Value value);

    /** "none": there is nothing of it on the item. */
    record None() implements Condition {
        @Override
        public boolean test(@Nullable Value value) {
            return Value.isNothing(value);
        }
    }

    /** true or false: it is there, or it is not. */
    record Is(boolean on) implements Condition {
        @Override
        public boolean test(@Nullable Value value) {
            return on == (value instanceof Num number ? number.number() != 0 : !Value.isNothing(value));
        }
    }

    /**
     * Exactly this name, or a number within a range. What it means depends on what the item has there.
     *
     * @param names one, or several if somebody has only written how they end: "vampiric" is there for swords and for rings, and every one of them is meant
     * @param range null if the text is no number
     */
    record Exactly(List<String> names, @Nullable Range range) implements Condition {
        @Override
        public boolean test(@Nullable Value value) {
            return switch (value) {
                case Num number -> range != null && range.contains(number.number());
                case Names there -> there.all().stream().anyMatch(name -> names.stream().anyMatch(one -> Value.isSame(one, name.text())));
                case null, default -> false;
            };
        }
    }

    /**
     * At least so many of these.
     *
     * @param of empty: any of them, whatever they are
     */
    record AtLeast(int min, List<Condition> of) implements Condition {
        @Override
        public boolean test(@Nullable Value value) {
            if (of.isEmpty()) return (value instanceof Names names ? names.all().size() : value == null ? 0 : 1) >= min;
            return of.stream().filter(one -> one.test(value)).count() >= min;
        }
    }

    /** Names with a number behind them, or values with a name of their own. All of them have to fit. */
    record Parts(Map<String, Condition> all) implements Condition {
        @Override
        public boolean test(@Nullable Value value) {
            return all.entrySet().stream().allMatch(part -> part.getValue().test(value == null ? null : value.part(part.getKey())));
        }
    }

    /**
     * A smart filter of FTB Filter System. It is asked about the whole item, see {@link Wanted#matches}.
     *
     * @param name what somebody has called it, null if nobody has
     */
    record Filter(String text, @Nullable String name, FtbFilter.Read filter) implements Condition {
        @Override
        public boolean test(@Nullable Value value) {
            return false;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Filter one && one.text.equals(text);
        }

        @Override
        public int hashCode() {
            return text.hashCode();
        }
    }

    /** @param max null: no end */
    record Range(double min, @Nullable Double max) {
        private static final Pattern WRITTEN = Pattern.compile("\\s*(-?\\d+(?:\\.\\d+)?)\\s*(?:(\\+)|-\\s*(-?\\d+(?:\\.\\d+)?))?\\s*");

        boolean contains(double number) {
            return number >= min && (max == null || number <= max);
        }

        /** "4", "4+" or "4-7", null if it is no number. */
        @Nullable
        static Range of(String text) {
            Matcher matcher = WRITTEN.matcher(text);
            if (!matcher.matches()) return null;
            double min = Double.parseDouble(matcher.group(1));
            return new Range(min, matcher.group(2) != null ? null : matcher.group(3) == null ? (Double) min : (Double) Double.parseDouble(matcher.group(3)));
        }
    }

    // ---------------------------------------------------------------- reading

    int MOST = 1_000_000;
    Set<String> WORDS = Set.of("any", "all", "min", "of");

    /** @param property null inside of something else: only what stands there counts */
    static Condition read(JsonElement json, String key, @Nullable Property property, PropertySet set) throws WantedException {
        if (property != null && property.isFilter()) return filter(json, key, set);
        return read(json, key, property);
    }

    /** The text of the filter, or { "filter": its text, "name": what to call it }. */
    private static Condition filter(JsonElement json, String key, PropertySet set) throws WantedException {
        JsonElement text = json instanceof JsonObject object && Set.of("filter", "name").containsAll(object.keySet()) ? object.get("filter") : json;
        JsonElement name = json instanceof JsonObject object ? object.get("name") : null;
        if (!(text instanceof JsonPrimitive written) || !written.isString() || name != null && !(name instanceof JsonPrimitive called && called.isString())) {
            throw WantedException.wrong("with_filter_text", "\"%s\": expected the text of a filter or { \"filter\": \"...\", \"name\": \"...\" }, found %s", key, json);
        }
        return new Filter(written.getAsString(), name == null ? null : name.getAsString(), FtbFilter.read(written.getAsString(), key, set.registries()));
    }

    static Condition read(JsonElement json, String key, @Nullable Property property) throws WantedException {
        if (json instanceof JsonPrimitive value) {
            if (value.isBoolean()) return new Is(value.getAsBoolean());
            String text = value.isNumber() ? Value.text(value.getAsDouble()) : value.getAsString();
            return text.equals("none") ? new None() : exactly(text, key, property);
        }
        if (!(json instanceof JsonObject object) || object.isEmpty()) throw expected(key, json);
        if (object.keySet().stream().noneMatch(WORDS::contains)) {
            Map<String, Condition> parts = new LinkedHashMap<>();
            for (String name : object.keySet()) {
                List<String> meant = property == null ? List.of(name) : entries(name, property);
                if (meant.size() > 1) throw WantedException.wrong("with_several", "\"%s\": \"%s\" can mean several things, write one of them: %s", key, name, String.join(", ", meant));
                parts.put(meant.getFirst(), read(object.get(name), key + "." + name, null));
            }
            return new Parts(parts);
        }
        if (property != null && property.isDurability()) throw number(key, json);
        Set<String> words = object.keySet();
        if (words.equals(Set.of("any"))) return new AtLeast(1, list(object.get("any"), key, property));
        if (words.equals(Set.of("all"))) {
            List<Condition> all = list(object.get("all"), key, property);
            return new AtLeast(all.size(), all);
        }
        if (words.equals(Set.of("min"))) return new AtLeast(min(object, key, MOST), List.of());
        if (words.equals(Set.of("min", "of"))) {
            List<Condition> of = list(object.get("of"), key, property);
            return new AtLeast(min(object, key, of.size()), of);
        }
        throw WantedException.wrong("with_words", "\"%s\": expected only one of { \"any\": [...] }, { \"all\": [...] }, { \"min\": 2, \"of\": [...] } or { \"min\": 2 }, found %s", key, json);
    }

    private static int min(JsonObject object, String key, int most) throws WantedException {
        if (object.get("min") instanceof JsonPrimitive number && number.isNumber()) {
            double exact = number.getAsDouble();
            if (exact == Math.rint(exact) && exact >= 1 && exact <= most) return (int) exact;
        }
        throw WantedException.wrong("with_min", "\"%s\": \"min\" has to be a whole number from 1 to %s, found %s", key, most, object.get("min"));
    }

    private static List<Condition> list(JsonElement json, String key, @Nullable Property property) throws WantedException {
        if (!(json instanceof JsonArray array) || array.isEmpty()) throw WantedException.wrong("with_list", "\"%s\": expected a list with something in it like [\"epic\", \"legendary\"], found %s", key, json);
        List<Condition> all = new ArrayList<>();
        for (JsonElement one : array) {
            boolean simple = one instanceof JsonPrimitive value && !value.isBoolean() && !value.getAsString().equals("none") || one instanceof JsonObject object && object.keySet().stream().noneMatch(WORDS::contains);
            if (!simple) throw WantedException.wrong("with_list_entry", "\"%s\": a list can only have names, numbers and { \"name\": \"4+\" } in it, found %s", key, one);
            Condition condition = read(one, key, property);
            if (all.contains(condition)) throw WantedException.wrong("with_twice", "\"%s\": %s is in the list twice", key, one); // it would count twice
            all.add(condition);
        }
        return List.copyOf(all);
    }

    private static Condition exactly(String text, String key, @Nullable Property property) throws WantedException {
        Range range = Range.of(text);
        if (range != null && range.max() != null && range.max() < range.min()) throw WantedException.wrong("with_range", "\"%s\": the first number of a range has to be the smaller one, found %s", key, text);
        if (property != null && property.isDurability() && range == null) throw number(key, new JsonPrimitive(text));
        return new Exactly(property == null ? List.of(text) : entries(text, property), range);
    }

    private static WantedException number(String key, JsonElement found) {
        return WantedException.wrong("with_percent", "\"%s\": expected percent like \"50+\", \"20-80\" or \"0+\", found %s", key, found);
    }

    private static WantedException expected(String key, JsonElement found) {
        return WantedException.wrong("with_value", "\"%s\": expected a value like \"4-7\", \"4+\", \"epic\", \"none\" or { \"any\": [...] }, found %s", key, found);
    }

    /** The whole name of an entry. If all names are known, the last part is enough: it stands for every one that ends like that. So a file keeps working if another mod adds one more. */
    private static List<String> entries(String name, Property property) throws WantedException {
        if (property.builtIn() == Property.BuiltIn.ATTRIBUTES && AttributeValues.isPercent(name)) return entries(AttributeValues.attribute(name), property).stream().map(AttributeValues::percent).toList();
        boolean rarity = property.builtIn() == Property.BuiltIn.RARITY;
        if (rarity) name = Rarities.normal(name);
        List<String> known = property.known();
        if (known.isEmpty() || known.contains(name)) return List.of(name);
        if (name.indexOf(':') < 0) {
            if (known.contains("minecraft:" + name)) return List.of("minecraft:" + name);
            String end = name;
            List<String> fitting = known.stream().filter(one -> one.endsWith(":" + end) || one.endsWith("/" + end)).toList();
            if (!fitting.isEmpty()) return fitting;
            if (rarity && !Rarities.hasRarityCore() && Rarities.isInRarityCore(name)) throw WantedException.missing("raritycore");
        } else {
            String mod = name.substring(0, name.indexOf(':'));
            if (!mod.equals("minecraft") && !Services.PLATFORM.isModLoaded(mod) && known.stream().noneMatch(one -> one.startsWith(mod + ":"))) throw WantedException.missing(mod);
        }
        throw WantedException.wrong("with_name", "\"%s\": \"%s\" doesn't exist, try %s, for example", property.key(), name, known.stream().limit(4).collect(Collectors.joining(", ")));
    }
}
