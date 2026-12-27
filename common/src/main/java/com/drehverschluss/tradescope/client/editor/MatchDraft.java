package com.drehverschluss.tradescope.client.editor;

import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.stall.Wish;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.WantedIcon;
import com.drehverschluss.tradescope.trader.DraftReader;
import com.drehverschluss.tradescope.trader.TraderEntry;
import com.drehverschluss.tradescope.trader.TraderFileReader;
import com.drehverschluss.tradescope.wanted.ClientProperties;
import com.drehverschluss.tradescope.wanted.FtbFilter;
import com.drehverschluss.tradescope.wanted.ItemReading;
import com.drehverschluss.tradescope.wanted.Property;
import com.drehverschluss.tradescope.wanted.PropertySet;
import com.drehverschluss.tradescope.wanted.Rarities;
import com.drehverschluss.tradescope.wanted.StallFilters;
import com.drehverschluss.tradescope.wanted.StallLevel;
import com.drehverschluss.tradescope.wanted.Value;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * "What does it have to have?" for one kind of items: "match", "with" and "icon" while somebody is changing them. It reads an example item and makes a row out of everything
 * it finds there, with the values of the item already filled in and nothing ticked. A condition nobody touches is written exactly as it was.
 */
public final class MatchDraft {
    private static final String NONE = "none";
    /** In place of a group: only the very same item, with everything that is on it. There is no such thing in a trader file. */
    private static final String EXACTLY = "=";
    /** They change the tooltip because they are texts of it, nobody asks a merchant for them. */
    private static final Set<String> TEXTS = Set.of("minecraft:item_name", "minecraft:custom_name", "minecraft:lore", "minecraft:hide_additional_tooltip", "minecraft:hide_tooltip");
    /** More entries than this make a list nobody can use, like all items there are. */
    private static final int MOST_ENTRIES = 1500;

    /** For an example item. Null without a client, then nothing is known about what a player sees. */
    @Nullable
    public static Function<ItemStack, ValueEyes> eyes;

    // ---------------------------------------------------------------- rows

    /** What is asked about one property. The kind of its value decides which one it is. */
    public abstract static sealed class Asked {
        abstract JsonElement write();
    }

    /** From, to. */
    public static final class Numbers extends Asked {
        public double from;
        /** Null: no end. */
        @Nullable
        public Double to;

        Numbers(double from, @Nullable Double to) {
            this.from = from;
            this.to = to;
        }

        @Override
        JsonElement write() {
            if (to != null && to == from) return from == Math.rint(from) ? new JsonPrimitive((long) from) : new JsonPrimitive(from);
            return new JsonPrimitive(to == null ? text(from) + "+" : text(from) + "-" + text(to));
        }

        /** Whole numbers go up by one, others by a tenth. */
        public double step() {
            return from != Math.rint(from) || to != null && to != Math.rint(to) ? 0.1 : 1;
        }
    }

    /** One or several names. */
    public static final class Names extends Asked {
        /** An item can have more than one of them. */
        public final boolean several;
        /** With a number behind every name. */
        public final boolean numbers;
        /** The item must not have any. */
        public boolean none;
        /** By name, with the number as it is written, null if there is none. Empty: any of them. */
        public final Map<String, JsonElement> chosen = new LinkedHashMap<>();
        public int min = 1;

        Names(boolean several, boolean numbers) {
            this.several = several;
            this.numbers = numbers;
        }

        @Override
        JsonElement write() {
            if (none) return new JsonPrimitive(NONE);
            JsonObject out = new JsonObject();
            if (chosen.isEmpty()) {
                out.addProperty("min", Math.max(1, min));
                return out;
            }
            JsonArray all = new JsonArray();
            chosen.forEach((name, number) -> all.add(element(name, number)));
            if (all.size() == 1) return all.get(0);
            if (!several || min == 1) out.add("any", all);
            else if (min >= all.size()) out.add("all", all);
            else {
                out.addProperty("min", min);
                out.add("of", all);
            }
            return out;
        }

        private static JsonElement element(String name, @Nullable JsonElement number) {
            if (number == null) return new JsonPrimitive(name);
            JsonObject one = new JsonObject();
            one.add(name, number);
            return one;
        }

        /** Ticks or unticks a name. Afterwards all of the ticked ones are asked for, as long as nobody has chosen another number. */
        public void toggle(String name, @Nullable Double number) {
            none = false;
            boolean every = min >= chosen.size();
            if (chosen.containsKey(name)) chosen.remove(name);
            else chosen.put(name, numbers && number != null ? new JsonPrimitive(text(number) + "+") : null);
            min = every ? Math.max(1, chosen.size()) : Math.clamp(min, 1, Math.max(1, chosen.size()));
        }

        /** The least number behind a name, null if there is none or something else is written there. */
        @Nullable
        public Double number(String name) {
            return chosen.get(name) instanceof JsonPrimitive written && written.getAsString().matches("-?[\\d.]+\\+?") ? (Double) Double.parseDouble(written.getAsString().replace("+", "")) : null;
        }

        public void setNumber(String name, double number) {
            chosen.put(name, new JsonPrimitive(text(number) + "+"));
        }

        public int mostMin() {
            return chosen.isEmpty() ? 9 : chosen.size();
        }
    }

    /** It is there, or it is not. */
    public static final class Mark extends Asked {
        public boolean there;

        Mark(boolean there) {
            this.there = there;
        }

        @Override
        JsonElement write() {
            return new JsonPrimitive(there);
        }
    }

    /** A smart filter of FTB Filter System. */
    public static final class Filter extends Asked {
        /** Empty: nobody has put one in yet. */
        public String text = "";
        @Nullable
        public String name;

        @Override
        JsonElement write() {
            if (name == null) return new JsonPrimitive(text);
            JsonObject out = new JsonObject();
            out.addProperty("filter", text);
            out.addProperty("name", name);
            return out;
        }
    }

    /** Written by somebody in a way this window cannot show. It stays as it is. */
    public static final class Other extends Asked {
        public final JsonElement json;

        Other(JsonElement json) {
            this.json = json;
        }

        @Override
        JsonElement write() {
            return json;
        }
    }

    /**
     * One property.
     *
     * @see #path
     */
    public static final class Row {
        public Property property;
        /** Where the value stands inside of a component nobody has a file for. */
        final List<String> path;
        public Asked asked;
        private boolean on;
        /** As it stood in the file, null for something new or changed. */
        @Nullable
        private JsonElement written;
        /** Only without a file: does a player ever see the value, and what stands beside it in the tooltip? */
        private boolean seen;
        @Nullable
        private String label;

        private Row(Property property, List<String> path, Asked asked) {
            this.property = property;
            this.path = path;
            this.asked = asked;
        }

        public boolean isOn() {
            return on;
        }

        /** Nobody has written a file for it. */
        public boolean isRaw() {
            return property.isRaw();
        }

        /** Nobody has written a file for it, and no player ever sees it. */
        public boolean isAside() {
            return isRaw() && !seen;
        }

        /** Its property is not there at the moment, only its name is known. */
        public boolean isLost() {
            return asked instanceof Other && property.components().isEmpty() && property.builtIn() == null;
        }

        public Component title() {
            return isRaw() ? Component.literal(label != null ? label : Property.shortName(path.isEmpty() ? property.key() : path.getLast())) : property.title();
        }

        /** Where the value stands inside of its component. */
        public List<String> place() {
            return isRaw() ? path : property.path();
        }

        /** The whole name, for the hint. */
        public String where() {
            return property.key() + (path.isEmpty() ? "" : " > " + String.join(" > ", path));
        }

        private JsonElement write() {
            return written != null ? written : asked.write();
        }
    }

    // ---------------------------------------------------------------- the draft

    private final HolderLookup.Provider registries;
    /** What can be asked for at the stall of a player. Null in the editor: everything, and in every way a file can say it. */
    @Nullable
    private final Supplier<StallFilters> stall;
    /** At a stall: only the very same item, no conditions. */
    private boolean exact;
    private int version;
    private PropertySet properties = ClientProperties.current();
    /** The item the rows come from. Empty if there is none: then only what is written has a row. */
    private ItemStack sample;
    private JsonElement match;
    /** There was a filter already when the page was opened. */
    private final boolean filterFirst;
    private List<Row> rows = new ArrayList<>();
    /** Properties somebody has added although the example does not have them. */
    private final Set<String> added = new HashSet<>();
    @Nullable
    private WantedIcon.Style style;
    /** What is shown instead of the items that fit, empty if nobody has chosen anything. */
    private ItemStack picture;
    private JsonObject json;
    @Nullable
    private Wanted wanted;
    @Nullable
    private Component problem;
    /** The last filter whose text was asked for. */
    @Nullable
    private String readFilter;
    @Nullable
    private Wanted filter;

    /**
     * @param entry   with "match" and maybe "with" and "icon", or something else: then it begins with this one item and no conditions
     * @param sample  empty if nobody knows
     * @param picture the item in "icon"
     */
    public MatchDraft(HolderLookup.Provider registries, JsonObject entry, ItemStack sample, ItemStack picture, @Nullable WantedIcon.Style style) {
        this(registries, entry, sample, picture, style, null);
    }

    /** For the stall of a player. @param wish see {@link Wish}, null for exactly this item */
    public static MatchDraft atStall(HolderLookup.Provider registries, @Nullable String wish, ItemStack sample, Supplier<StallFilters> stall) {
        JsonObject entry = wish == null ? new JsonObject() : JsonParser.parseString(wish).getAsJsonObject();
        TraderEntry.Icon icon = TraderFileReader.icon(entry.get("icon"), registries, ClientProperties.current());
        return new MatchDraft(registries, entry, sample, icon.item(), icon.style(), stall);
    }

    private MatchDraft(HolderLookup.Provider registries, JsonObject entry, ItemStack sample, ItemStack picture, @Nullable WantedIcon.Style style, @Nullable Supplier<StallFilters> stall) {
        this.stall = stall;
        this.registries = registries;
        this.sample = sample.isEmpty() ? ItemStack.EMPTY : sample.copyWithCount(1);
        this.picture = picture.copy();
        this.style = style;
        boolean known = entry.has("match");
        exact = stall != null && !known;
        match = known ? entry.get("match").deepCopy() : new JsonPrimitive(name(sample));
        filterFirst = known && entry.get("with") instanceof JsonObject written && written.has("ftb_filter");
        read(known && entry.get("with") instanceof JsonObject with ? with : new JsonObject());
        update();
    }

    private static String name(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** Without needless zeros. */
    public static String text(double number) {
        return number == Math.rint(number) ? Long.toString((long) number) : java.math.BigDecimal.valueOf(number).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** Works out everything that depends on what is chosen. */
    private void update() {
        JsonObject out = new JsonObject(), with = new JsonObject();
        out.add("match", match);
        for (Row row : rows) if (row.on) put(with, row);
        if (!with.isEmpty()) out.add("with", with);
        json = out;
        wanted = null;
        problem = null;
        version++;
        if (exact) return;
        if (rows.stream().anyMatch(row -> row.on && row.asked instanceof Filter filter && filter.text.isEmpty())) {
            problem = Component.translatable("tradescope.editor.match.no_filter");
            return;
        }
        try {
            wanted = Wanted.read(out, properties);
            if (stall != null) problem = notHere(wanted);
        } catch (WantedException e) {
            problem = stall != null && !e.key().equals("match_everything") ? Wish.why(e) : e.key().equals("match_everything") ? Component.translatable("tradescope.editor.match.everything") : Component.translatableWithFallback("tradescope.file." + e.key(), e.english(), Arrays.stream(e.args()).map(String::valueOf).toArray());
        }
    }

    /** The server would not take it, or not let anybody sell something for it. */
    @Nullable
    private Component notHere(Wanted wanted) {
        Component high = stall.get().tooHigh(wanted);
        return high != null ? high : StallFilters.hidden(wanted, properties);
    }

    private static void put(JsonObject with, Row row) {
        if (row.path.isEmpty()) {
            with.add(row.property.key(), row.write());
            return;
        }
        JsonObject into = with;
        List<String> way = Stream.concat(Stream.of(row.property.key()), row.path.stream()).toList();
        for (String step : way.subList(0, way.size() - 1)) {
            if (!(into.get(step) instanceof JsonObject)) into.add(step, new JsonObject());
            into = into.getAsJsonObject(step);
        }
        into.add(way.getLast(), row.write());
    }

    /** The rows for what is written and for what the example has. */
    private void read(JsonObject with) {
        List<Row> all = new ArrayList<>();
        with.asMap().forEach((key, written) -> {
            Property property = properties.find(key);
            if (property != null) readWritten(all, property, List.of(), written);
            else if (stall != null) { // never left out without a word, the stall would buy everything then
                Row row = new Row(new Property(key, List.of(), List.of(), null, List.of(), null, Map.of(), false, false, false, key, null, List.of(), 0, new StallLevel(1, 1, 1)), List.of(), new Other(written));
                row.on = true;
                row.written = written;
                all.add(row);
            }
        });
        for (Property property : properties.sorted()) {
            if (all.stream().anyMatch(row -> row.property.key().equals(property.key()))) continue;
            if (stall != null && !StallFilters.isForPlayers(property)) continue;
            Value value = value(property);
            if (value == null && !property.isFilter() && !added.contains(property.key()) && !isOffered(property)) continue;
            all.add(new Row(property, List.of(), fresh(property, value)));
        }
        for (Row row : raw()) if (all.stream().noneMatch(other -> other.where().equals(row.where()))) all.add(row);
        if (eyes != null) lookAt(all, eyes.apply(sample));
        all.sort(order());
        rows = all;
    }

    /** At a stall everything that makes sense for the example is there from the beginning. What stacks is neither worn nor enchanted. */
    private boolean isOffered(Property property) {
        if (stall == null || sample.isEmpty()) return false;
        return property.isDurability() ? sample.isDamageableItem() : property.kinds().isEmpty() ? sample.getMaxStackSize() == 1 : isKind(property, sample);
    }

    /** An empty place for a filter is only in the way, so it comes last. Where it stands is decided once: no row ever moves while somebody has the mouse on it. */
    private Comparator<Row> order() {
        return Comparator.comparing(Row::isAside).thenComparing(Row::isRaw).thenComparing(row -> row.property.isFilter() && !filterFirst).thenComparing(row -> row.property.order()).thenComparing(row -> row.isRaw() ? row.where() : row.property.key());
    }

    /** Only changes what is shown: the names of the entries, the name of the row, and whether it stands with the others. */
    private void lookAt(List<Row> all, ValueEyes eyes) {
        for (Row row : all) {
            Property property = row.property;
            if (property.builtIn() != null || property.components().isEmpty()) continue;
            String meaning = null;
            if (property.known().isEmpty() && property.names().isEmpty() && row.asked instanceof Names names && !names.numbers && !names.chosen.isEmpty()) {
                LanguageNames.Found found = eyes.names(property.components().getFirst(), row.place(), names.chosen.keySet().iterator().next());
                if (found != null) row.property = property.withNames(found.entries().size() > MOST_ENTRIES ? List.of() : found.entries(), property.text() != null ? property.text() : found.text(), found.names());
                if (found != null && names.chosen.size() == 1) meaning = row.property.nameOf(names.chosen.keySet().iterator().next()).getString();
            }
            if (!row.isRaw() || sample.isEmpty() || TEXTS.contains(property.key())) continue;
            TooltipProbe.Look look = eyes.look(BuiltInRegistries.DATA_COMPONENT_TYPE.get(property.components().getFirst()), row.path, meaning);
            row.seen = look.seen();
            row.label = look.name();
        }
    }

    private void readWritten(List<Row> all, Property property, List<String> path, JsonElement written) {
        if (property.isRaw() && written instanceof JsonObject parts && Stream.of("any", "all", "min", "of").noneMatch(parts::has)) {
            parts.asMap().forEach((name, part) -> readWritten(all, property, Stream.concat(path.stream(), Stream.of(name)).toList(), part));
            return;
        }
        Row row = new Row(property, path, understood(property, path, written));
        row.on = true;
        row.written = written;
        all.add(row);
    }

    /** What the example says about a property, null if nothing worth a row. */
    @Nullable
    private Value value(Property property) {
        if (sample.isEmpty() || property.isDurability() && !sample.isDamageableItem()) return null;
        Value value = property.read(sample, properties);
        return Value.isNothing(value) ? null : value;
    }

    /** With the values of the example. */
    private Asked fresh(Property property, @Nullable Value value) {
        if (property.isFilter()) return new Filter();
        if (property.isDurability()) return new Numbers(value instanceof Value.Num left && stall == null ? left.number() : 100, null); // nobody wants to get a sword that is almost broken
        if (!property.known().isEmpty()) {
            Names names = new Names(property.several(), property.numbers() && property.several());
            onItem(property).forEach((name, number) -> names.chosen.put(name, names.numbers && number != null ? new JsonPrimitive(text(number) + "+") : null));
            if (stall != null) names.chosen.keySet().removeIf(name -> isHidden(property, name));
            // Only what can be used here is filled in.
            if (stall != null && lockedAt(names.chosen.size() > 1 ? property.stallLevel().several() : names.chosen.size() == 1 ? property.stallLevel().one() : 0) > 0) names.chosen.clear();
            names.min = Math.max(1, names.chosen.size());
            return names;
        }
        return value == null ? new Numbers(1, null) : fresh(value);
    }

    private static Asked fresh(Value value) {
        return switch (value) {
            case Value.Num number -> new Numbers(number.number(), number.number());
            case Value.Mark mark -> new Mark(true);
            case Value.Names all -> {
                Names names = new Names(all.all().size() != 1 || all.all().getFirst().number() != null, all.all().stream().anyMatch(one -> one.number() != null));
                all.all().forEach(one -> names.chosen.put(one.text(), one.number() == null ? null : new JsonPrimitive(text(one.number()) + "+")));
                names.min = Math.max(1, names.chosen.size());
                yield names;
            }
            case Value.Group group -> new Mark(true);
        };
    }

    /** What the example has of a property with a list, by the names in the list, with the number behind it if that means anything. */
    public Map<String, Double> onItem(Property property) {
        Map<String, Double> there = new LinkedHashMap<>();
        if (value(property) instanceof Value.Names names) for (Value.Name one : names.all()) there.putIfAbsent(property.shortNames() ? Property.shortName(one.text()) : one.text(), one.number());
        return there;
    }

    /** What the chosen items can have of a property, and what of it together. */
    public Possible possible(Property property) {
        if (exact && !sample.isEmpty()) return Possible.of(properties, property, null, () -> List.of(sample), registries);
        return Possible.of(properties, property, matchText(), this::chosenItems, registries);
    }

    /** One of each item in the chosen group, empty for all items. Also while something else on this page is not finished. */
    private List<ItemStack> chosenItems() {
        if (matchText().equals(Wanted.EVERYTHING)) return List.of();
        List<JsonElement> all = match instanceof JsonArray several ? several.asList() : List.of(match);
        return all.stream().filter(JsonElement::isJsonPrimitive).map(JsonElement::getAsString).flatMap(one -> {
            ResourceLocation id = ResourceLocation.tryParse(one.startsWith("#") ? one.substring(1) : one);
            return id == null ? Stream.<Item>empty() : one.startsWith("#") ? items(TagKey.create(Registries.ITEM, id)).stream() : BuiltInRegistries.ITEM.getOptional(id).stream();
        }).distinct().map(ItemStack::new).toList();
    }

    /** Ticks a name in a list or removes the tick. Something that can never be together with the others only makes sense as "one of them". */
    public void tick(Row row, String name, @Nullable Double number) {
        Names names = (Names) row.asked;
        Possible possible = possible(row.property);
        boolean against = names.several && !names.none && !names.chosen.containsKey(name) && possible.against(names.chosen.keySet(), name) != null;
        names.toggle(name, number);
        if (names.several && !names.chosen.isEmpty()) names.min = against ? 1 : Math.min(names.min, possible.most(names.chosen.keySet()));
    }

    /** The highest "at least" that some item can fulfill. */
    public int mostTogether(Row row) {
        Names names = (Names) row.asked;
        Possible possible = possible(row.property);
        return Math.max(1, Math.min(names.mostMin(), names.chosen.isEmpty() ? possible.most() : possible.most(names.chosen.keySet())));
    }

    /** Somebody has written it like this: no item can have so many of them at once. */
    public boolean isImpossible(Row row) {
        return row.on && row.asked instanceof Names names && names.several && !names.none && names.min > 1 && names.min > mostTogether(row);
    }

    /** Everything on this very item that no file knows, one row for every single value. */
    private List<Row> raw() {
        List<Row> all = new ArrayList<>();
        if (sample.isEmpty() || stall != null) return all;
        sample.getComponentsPatch().entrySet().forEach(entry -> {
            ResourceLocation id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(entry.getKey());
            if (id == null || entry.getValue().isEmpty() || entry.getKey() == net.minecraft.core.component.DataComponents.DAMAGE) return;
            Property property = properties.find(id.toString());
            if (property == null || !property.isRaw()) return;
            Value value = property.read(sample, properties);
            if (value != null) leaves(all, property, List.of(), value);
        });
        return all;
    }

    private void leaves(List<Row> all, Property property, List<String> path, Value value) {
        if (properties.all().values().stream().anyMatch(known -> known.components().contains(property.components().getFirst()) && (path.equals(known.path()) || known.path().isEmpty()))) return; // a file knows it better
        boolean isMap = value instanceof Value.Names names && !names.all().isEmpty() && names.all().stream().allMatch(one -> one.number() != null);
        if (value instanceof Value.Group group) group.parts().forEach((name, part) -> leaves(all, property, Stream.concat(path.stream(), Stream.of(name)).toList(), part));
        else if (isMap && property.key().equals("minecraft:custom_data")) ((Value.Names) value).all().forEach(one -> leaves(all, property, Stream.concat(path.stream(), Stream.of(one.text())).toList(), new Value.Num(one.number())));
        else if (!Value.isNothing(value)) all.add(new Row(property, path, fresh(value)));
    }

    /** What is written, as this window can show it. */
    private Asked understood(Property property, List<String> path, JsonElement written) {
        if (property.isFilter()) {
            Filter filter = new Filter();
            filter.text = written instanceof JsonObject object && object.has("filter") ? object.get("filter").getAsString() : written.isJsonPrimitive() ? written.getAsString() : "";
            filter.name = written instanceof JsonObject object && object.has("name") ? object.get("name").getAsString() : null;
            return filter;
        }
        boolean list = !property.known().isEmpty();
        if (written instanceof JsonPrimitive one) {
            if (one.isBoolean()) return new Mark(one.getAsBoolean());
            String text = one.getAsString();
            java.util.regex.Matcher range = java.util.regex.Pattern.compile("\\s*(\\d+(?:\\.\\d+)?)\\s*(?:(\\+)|-\\s*(\\d+(?:\\.\\d+)?))?\\s*").matcher(text);
            if (!list && range.matches()) {
                double from = Double.parseDouble(range.group(1));
                return new Numbers(from, range.group(2) != null ? null : range.group(3) == null ? (Double) from : (Double) Double.parseDouble(range.group(3)));
            }
        }
        Names names = new Names(property.several() || written instanceof JsonObject object && !object.has("any"), property.numbers() && property.several() || !list && written instanceof JsonObject);
        if (written instanceof JsonPrimitive one) {
            if (one.getAsString().equals(NONE)) names.none = true;
            else names.chosen.put(listed(property, one.getAsString()), null);
            return names;
        }
        if (!(written instanceof JsonObject object)) return new Other(written);
        JsonElement of = object.has("any") ? object.get("any") : object.has("all") ? object.get("all") : object.get("of");
        if (of instanceof JsonArray array) {
            for (JsonElement one : array) {
                if (one instanceof JsonPrimitive name) names.chosen.put(listed(property, name.getAsString()), null);
                else if (one instanceof JsonObject numbered && numbered.size() == 1) numbered.asMap().forEach((name, number) -> names.chosen.put(listed(property, name), number));
                else return new Other(written);
            }
            names.min = object.has("any") ? 1 : object.has("all") ? names.chosen.size() : object.get("min").getAsInt();
        } else if (object.has("min")) names.min = object.get("min").getAsInt();
        else {
            for (Map.Entry<String, JsonElement> one : object.entrySet()) {
                if (!one.getValue().isJsonPrimitive()) return new Other(written);
                names.chosen.put(listed(property, one.getKey()), one.getValue());
            }
            names.min = Math.max(1, names.chosen.size());
        }
        return names;
    }

    /** The name in the list for one that is written: another way of writing means the same. */
    private static String listed(Property property, String written) {
        Map<String, List<String>> entries = property.entries();
        if (entries.isEmpty() || entries.containsKey(written)) return written;
        if (entries.containsKey("minecraft:" + written)) return "minecraft:" + written;
        List<String> meant = entries.get(Property.shortName(written));
        return meant != null && meant.equals(List.of(written)) ? Property.shortName(written) : written;
    }

    // ---------------------------------------------------------------- reading

    public ItemStack sample() {
        return sample;
    }

    public List<Row> rows() {
        return rows;
    }

    public PropertySet properties() {
        return properties;
    }

    /** Null as long as something is missing. */
    @Nullable
    public Component problem() {
        return problem;
    }

    /** Every item without a condition: nothing is wrong, only something missing. */
    public boolean isUnfinished() {
        return problem != null && matchText().equals(Wanted.EVERYTHING) && rows.stream().noneMatch(Row::isOn);
    }

    @Nullable
    public Wanted wanted() {
        return wanted;
    }

    public boolean fits(ItemStack stack) {
        if (exact) return !stack.isEmpty() && ExactOffer.fits(stack, sample);
        return wanted != null && !stack.isEmpty() && wanted.isBought(new ItemReading(stack));
    }

    /** Is there anything an item can fit? */
    public boolean canFit() {
        return exact || wanted != null;
    }

    /** Changes with everything that changes what fits. */
    public int version() {
        return version;
    }

    // ---------------------------------------------------------------- at the stall of a player

    public boolean isAtStall() {
        return stall != null;
    }

    /** Only the very same item, without any conditions. */
    public boolean isExact() {
        return exact;
    }

    /** What stands in {@link Wish}, null for exactly the example. */
    @Nullable
    public String wish() {
        if (exact) return null;
        JsonObject entry = new JsonObject();
        write(entry);
        return Wish.write(entry);
    }

    /** The level that is needed, 0 if it can be used. */
    public int lockedAt(int needed) {
        return stall == null || stall.get().isOpen(needed) ? 0 : needed;
    }

    /** The same for everything about a property. */
    public int locked(Row row) {
        StallLevel level = row.property.stallLevel();
        return row.isLost() ? 0 : lockedAt(row.asked instanceof Names || row.asked instanceof Mark ? level.first() : level.one());
    }

    public int locked(Group group) {
        return stall == null || group.match.equals(EXACTLY) ? 0 : lockedAt(stall.get().needed(group.match));
    }

    /** Taken out of the lists of this server. Only players at a stall cannot use it any more. */
    public boolean isHidden(Property property, String name) {
        return stall != null && properties.hidden().getOrDefault(property.key(), Set.of()).contains(name);
    }

    /** The level of the stall is another one now. */
    public void levelChanged() {
        update();
    }

    /** From now on conditions count. The first one is that nothing is worn, or somebody would get an almost broken sword for the full price. */
    private void leaveExact() {
        exact = false;
        match = new JsonPrimitive(name(sample));
        for (Row row : rows) if (row.property.isDurability() && locked(row) == 0) {
            row.asked = new Numbers(100, null);
            row.written = null;
            row.on = true;
        }
    }

    /** The files somebody could still ask about. */
    public List<Property> addable() {
        if (stall != null) return List.of();
        return properties.sorted().stream().filter(property -> rows.stream().noneMatch(row -> row.property.key().equals(property.key()))).filter(property -> sample.isEmpty() || isKind(property, sample)).toList();
    }

    private static boolean isKind(Property property, ItemStack stack) {
        return property.kinds().isEmpty() || property.kinds().stream().anyMatch(kind -> {
            ResourceLocation id = ResourceLocation.tryParse(kind.startsWith("#") ? kind.substring(1) : kind);
            return id != null && (kind.startsWith("#") ? stack.is(TagKey.create(Registries.ITEM, id)) : BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id));
        });
    }

    // ---------------------------------------------------------------- groups

    /**
     * What the conditions can be for.
     *
     * @param match as it is written, @param size how many items there are, 0 for all
     */
    public record Group(String match, Component name, int size) {}

    private static Group group(TagKey<Item> tag) {
        return new Group("#" + tag.location(), TagNames.of(Wanted.name(tag)), items(tag).size());
    }

    private static Set<Item> items(TagKey<Item> tag) {
        return BuiltInRegistries.ITEM.getTag(tag).stream().flatMap(HolderSet::stream).map(net.minecraft.core.Holder::value).collect(Collectors.toSet());
    }

    private static boolean isGroup(TagKey<Item> tag) {
        return StallFilters.isGroup(tag.location());
    }

    private Group exactly() {
        return new Group(EXACTLY, Component.translatable("tradescope.stall.match.exactly"), 1);
    }

    /** From only this item to all items. Of two groups with the same items there is only the first. */
    public List<Group> groups() {
        List<Group> all = new ArrayList<>();
        if (stall != null) all.add(exactly());
        if (!sample.isEmpty()) {
            all.add(new Group(name(sample), Component.translatable("tradescope.editor.match.only", sample.getItem().getDescription()), 1));
            Set<Set<Item>> seen = new HashSet<>(Set.of(Set.of(sample.getItem())));
            sample.getTags().filter(MatchDraft::isGroup).sorted(Comparator.<TagKey<Item>>comparingInt(tag -> items(tag).size()).thenComparing(tag -> tag.location().toString())).forEach(tag -> { if (seen.add(items(tag))) all.add(group(tag)); });
        }
        all.add(new Group(Wanted.EVERYTHING, Component.translatable("tradescope.wanted.everything"), 0));
        if (!exact && all.stream().noneMatch(one -> one.match.equals(matchText()))) all.addFirst(chosen());
        return all;
    }

    /** All tags of the example. */
    public List<Group> tags() {
        if (stall != null) return List.of();
        return sample.getTags().map(tag -> new Group("#" + tag.location(), Component.literal("#" + tag.location()), items(tag).size())).sorted(Comparator.comparing(Group::match)).toList();
    }

    private String matchText() {
        return match instanceof JsonPrimitive one ? one.getAsString() : match.toString();
    }

    /** What is chosen right now. */
    public Group chosen() {
        if (exact) return exactly();
        String text = matchText();
        if (text.equals(Wanted.EVERYTHING)) return new Group(text, Component.translatable("tradescope.wanted.everything"), 0);
        ResourceLocation id = match.isJsonPrimitive() ? ResourceLocation.tryParse(text.startsWith("#") ? text.substring(1) : text) : null;
        if (id != null && text.startsWith("#")) return group(TagKey.create(Registries.ITEM, id));
        if (id != null) return new Group(text, Component.translatable("tradescope.editor.match.only", BuiltInRegistries.ITEM.get(id).getDescription()), 1);
        return new Group(text, wanted == null ? Component.literal(text) : TagNames.of(wanted.group()), 1);
    }

    public void choose(Group group) {
        if (group.match.equals(EXACTLY)) {
            for (Row row : rows) row.on = false;
            exact = true;
        } else {
            if (exact) leaveExact();
            match = new JsonPrimitive(group.match);
        }
        update();
    }

    // ---------------------------------------------------------------- changing

    /** Call after every change of {@link Row#asked}. Whatever somebody changes, they want to use. */
    public void changed(Row row) {
        if (exact) {
            Asked asked = row.asked;
            leaveExact();
            row.asked = asked;
        }
        row.written = null;
        row.on = true;
        update();
    }

    public void toggle(Row row) {
        if (exact) {
            leaveExact();
            row.on = true;
        } else row.on = !row.on;
        update();
    }

    public void add(Property property) {
        added.add(property.key());
        Row row = new Row(property, List.of(), fresh(property, null));
        if (row.asked instanceof Names names) names.min = 1; // any of them to begin with
        rows.add(row);
        rows.sort(order());
        changed(row);
    }

    /** Another example. What is ticked stays, the rest is read from the new one. A filter goes where filters go. */
    public void setSample(ItemStack stack) {
        if (stall == null && FtbFilter.isFilter(stack) && setFilter(stack)) {
            if (match instanceof JsonPrimitive one && one.getAsString().equals(name(sample.isEmpty() ? stack : sample))) match = new JsonPrimitive(Wanted.EVERYTHING);
            sample = ItemStack.EMPTY;
            readAgain();
            return;
        }
        boolean single = match instanceof JsonPrimitive one && !one.getAsString().startsWith("#") && !one.getAsString().equals(Wanted.EVERYTHING);
        sample = stack.copyWithCount(1);
        if (single || wanted != null && !wanted.isEverything() && wanted.items().noneMatch(stack::is)) match = new JsonPrimitive(name(stack));
        readAgain();
    }

    /** What is ticked stays, everything else comes from the example. */
    private void readAgain() {
        read(ticked());
        update();
    }

    /** Everything that is ticked, as it is written in a file. */
    public JsonObject with() {
        JsonObject with = new JsonObject();
        for (Row row : rows) if (row.on && !row.isLost()) put(with, row);
        return with;
    }

    /** Also what is not there at the moment. */
    private JsonObject ticked() {
        JsonObject with = new JsonObject();
        for (Row row : rows) if (row.on) put(with, row);
        return with;
    }

    /** The server knows other properties now, somebody has given one a name: what was ticked under the name of the component goes on under the new one. */
    public void propertiesChanged() {
        properties = ClientProperties.current();
        List<Row> all = new ArrayList<>();
        for (Row row : rows) {
            Property named = !row.isRaw() ? null : properties.sorted().stream().filter(property -> property.components().equals(row.property.components()) && property.path().equals(row.path)).findFirst().orElse(null);
            if (named == null) all.add(row);
            else {
                Row now = new Row(named, List.of(), row.asked);
                now.on = row.on;
                now.written = row.written;
                all.add(now);
            }
        }
        rows = all;
        readAgain();
    }

    // ---------------------------------------------------------------- templates

    /** @param left what could not be used, with the reason */
    public record Taken(int all, int taken, List<Component> left) {}

    /** Can what is ticked be kept for another merchant? */
    public boolean canKeep() {
        return rows.stream().anyMatch(row -> row.on && !row.isLost()) && rows.stream().noneMatch(row -> row.on && row.asked instanceof Filter filter && filter.text.isEmpty());
    }

    /** Ticks what a template says and nothing else. It is only copied. What these items can never have is left out. */
    public Taken use(JsonObject template) {
        JsonObject kept = new JsonObject();
        int all = 0, taken = 0;
        List<Component> left = new ArrayList<>();
        for (Map.Entry<String, JsonElement> one : template.entrySet()) {
            Property property = properties.find(one.getKey());
            List<Row> here = new ArrayList<>();
            if (property != null) readWritten(here, property, List.of(), one.getValue());
            int count = Math.max(1, here.size());
            all += count;
            Component line = line(one.getKey(), one.getValue(), properties);
            Component notHere = property == null || stall == null || !canBeUsed(one.getKey(), one.getValue()) ? null : notHere(property, one.getKey(), one.getValue());
            if (notHere != null) left.add(notHere);
            else if (property != null && canBeUsed(one.getKey(), one.getValue()) && fitsItems(property)) {
                kept.add(one.getKey(), one.getValue().deepCopy());
                taken += count;
            } else left.add(property == null || !canBeUsed(one.getKey(), one.getValue()) ? line : Component.translatable("tradescope.editor.match.template.not_here", line));
        }
        if (exact && !kept.isEmpty()) leaveExact(); // only what the template says counts, also about the durability
        read(kept);
        update();
        return new Taken(all, taken, left);
    }

    /** This stall is not far enough for it, or the server does not want it. */
    @Nullable
    private Component notHere(Property property, String key, JsonElement value) {
        int needed = lockedAt(StallFilters.needed(key, value, properties));
        if (needed > 0) return Component.translatable("tradescope.stall.match.template.level", line(key, value, properties), needed);
        return StallFilters.hidden(key, value, properties);
    }

    private boolean canBeUsed(String key, JsonElement value) {
        try {
            Wanted.check(key, value, properties);
            return true;
        } catch (WantedException e) {
            return false;
        }
    }

    /** Can any of the chosen items have it at all? Bread has no affixes. */
    private boolean fitsItems(Property property) {
        if (exact) return isOffered(property);
        if (property.kinds().isEmpty() && !property.isDurability()) return true;
        JsonObject json = new JsonObject();
        json.add("match", match);
        try {
            return Wanted.read(json, properties).items().map(ItemStack::new).anyMatch(stack -> property.isDurability() ? stack.isDamageableItem() : isKind(property, stack));
        } catch (WantedException e) {
            return true; // all items
        }
    }

    /** What a template says, one line for each condition. */
    public static List<Component> lines(JsonObject with, PropertySet properties) {
        return with.entrySet().stream().map(one -> line(one.getKey(), one.getValue(), properties)).toList();
    }

    private static Component line(String key, JsonElement value, PropertySet properties) {
        try {
            return Rarities.withoutBrackets(Wanted.line(key, value, properties));
        } catch (WantedException e) {
            return e.missing() != null ? Component.translatable("tradescope.editor.match.template.missing", key, e.missing()) : Component.translatable("tradescope.editor.match.template.broken", key);
        }
    }

    /** False if it is empty or broken: it would fit everything, or nothing. */
    public boolean setFilter(ItemStack filter) {
        Row row = rows.stream().filter(one -> one.asked instanceof Filter).findFirst().orElse(null);
        String text = FtbFilter.textOf(filter);
        if (row == null || !FtbFilter.isFilter(filter) || filterProblem(text) != null) return false;
        Filter now = new Filter();
        now.text = text;
        now.name = FtbFilter.nameOf(filter) == null ? null : FtbFilter.nameOf(filter).getString();
        row.asked = now;
        changed(row);
        return true;
    }

    /** Its text is thrown away, somebody can put another one in. */
    public void clearFilter(Row row) {
        row.asked = new Filter();
        row.written = null;
        row.on = false;
        update();
    }

    /** What stands for the filter in its place. Only its text is known, so it is an empty one with its name. */
    public ItemStack filterItem() {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(FtbFilter.MOD, "smart_filter")));
    }

    /** What a filter says, one line for each of its parts. */
    public List<Component> filterLines(String text) {
        if (filterWanted(text) instanceof Wanted read) return read.conditions().getFirst().more();
        return List.of();
    }

    @Nullable
    private Wanted filterWanted(String text) {
        JsonObject one = new JsonObject(), with = new JsonObject();
        one.addProperty("match", Wanted.EVERYTHING);
        with.addProperty("ftb_filter", text);
        one.add("with", with);
        if (!text.equals(readFilter)) try {
            readFilter = text;
            filter = Wanted.read(one, properties);
        } catch (WantedException e) {
            filter = null;
        }
        return filter;
    }

    @Nullable
    public Component filterProblem(String text) {
        JsonObject one = new JsonObject(), with = new JsonObject();
        one.addProperty("match", Wanted.EVERYTHING);
        with.addProperty("ftb_filter", text);
        one.add("with", with);
        try {
            Wanted.read(one, properties);
            return null;
        } catch (WantedException e) {
            return Component.translatable("tradescope.editor.match." + (e.key().equals("with_filter_empty") ? "filter_empty" : "filter_broken"));
        }
    }

    // ---------------------------------------------------------------- the picture

    /** Has somebody chosen an item for it, or is there an example? */
    public boolean hasPicture() {
        return !picture.isEmpty() || !sample.isEmpty();
    }

    public WantedIcon.Style style() {
        return style != null ? style : wanted == null ? WantedIcon.Style.FIXED : wanted.usualStyle();
    }

    /** Null: the usual one. */
    public void setStyle(@Nullable WantedIcon.Style style) {
        this.style = style;
        if (picture.isEmpty() && style != null && style != WantedIcon.Style.CYCLING) picture = sample.copy();
    }

    /** Only what is seen, never what is asked for. */
    public void setPicture(ItemStack stack) {
        picture = stack.copyWithCount(1);
        if (style() == WantedIcon.Style.CYCLING) style = WantedIcon.Style.FIXED;
    }

    public WantedIcon icon(WantedIcon.Style style) {
        ItemStack item = picture.isEmpty() ? sample : picture;
        return wanted != null ? wanted.icon(item, style) : new WantedIcon(style, item.isEmpty() ? List.of() : List.of(item));
    }

    // ---------------------------------------------------------------- writing

    /** Puts everything into an entry of a trader file, in the place of a single item. */
    public void write(JsonObject entry) {
        for (String key : List.of("item", "components", "tag", "match", "with", "icon")) entry.remove(key);
        json.deepCopy().asMap().forEach(entry::add);
        JsonObject icon = new JsonObject();
        // A stall knows the example. Then the picture is only written down if it is another one.
        ItemStack shown = stall != null ? ItemStack.isSameItemSameComponents(picture, sample) ? ItemStack.EMPTY : picture : !picture.isEmpty() ? picture : style() == WantedIcon.Style.VEILED ? sample : ItemStack.EMPTY; // the server does not know the example
        if (!shown.isEmpty()) DraftReader.writeItem(registries, shown, icon);
        if (style != null) icon.addProperty("style", style.key());
        if (!icon.isEmpty()) entry.add("icon", icon);
    }
}
