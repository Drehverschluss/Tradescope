package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.WantedIcon;
import com.drehverschluss.tradescope.trade.WantedInfo;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Which items somebody means: a group of them ("match") and what each one has to have ("with"). Everything has to fit. Written the same way in trader files and wherever
 * else items are described.
 */
public final class Wanted {
    /** Stands for every item there is. */
    public static final String EVERYTHING = "*";
    private static final int MOST_PICTURES = 16;
    private static final List<Item> PICTURES = List.of(Items.IRON_SWORD, Items.IRON_CHESTPLATE, Items.BOW, Items.IRON_PICKAXE, Items.ENCHANTED_BOOK);

    /** Items, or a tag. */
    private record Group(@Nullable Item item, @Nullable TagKey<Item> tag) {
        boolean has(ItemStack stack) {
            return item != null ? stack.is(item) : stack.is(tag);
        }

        Stream<Item> items() {
            return item != null ? Stream.of(item) : BuiltInRegistries.ITEM.getOrCreateTag(tag).stream().map(Holder::value);
        }
    }

    record Asked(Property property, Condition condition) {}

    private final JsonObject json;
    private final PropertySet set;
    /** Empty: every item. */
    private final List<Group> groups;
    private final List<Asked> asked;

    private Wanted(JsonObject json, PropertySet set, List<Group> groups, List<Asked> asked) {
        this.json = json;
        this.set = set;
        this.groups = groups;
        this.asked = asked;
    }

    // ---------------------------------------------------------------- reading

    /** @param json has "match" and maybe "with", anything else in it is not looked at */
    public static Wanted read(JsonObject json, PropertySet set) throws WantedException {
        JsonObject own = new JsonObject();
        for (String key : List.of("match", "with")) if (json.has(key)) own.add(key, sorted(json.get(key)));
        List<Group> groups = groups(json.get("match"));
        List<Asked> asked = new ArrayList<>();
        if (json.has("with")) {
            if (!(json.get("with") instanceof JsonObject with)) throw WantedException.wrong("with", "\"with\": expected { \"property\": value }, found %s", json.get("with"));
            for (Map.Entry<String, JsonElement> one : with.entrySet()) {
                Property property = property(one.getKey(), set);
                asked.add(new Asked(property, Condition.read(one.getValue(), one.getKey(), property, set)));
            }
        }
        if (groups.isEmpty() && asked.stream().noneMatch(Wanted::leavesOutAnything)) throw WantedException.wrong("match_everything", "\"match\": every item without any condition would be everything there is, write at least one into \"with\"");
        asked.sort(java.util.Comparator.comparingInt(one -> one.property.order()));
        return new Wanted(own, set, groups, List.copyOf(asked));
    }

    /** Can a single condition be used? */
    public static void check(String key, JsonElement value, PropertySet set) throws WantedException {
        Condition.read(value, key, property(key, set), set);
    }

    /** "Rarity Epic" for a single condition. */
    public static Component line(String key, JsonElement value, PropertySet set) throws WantedException {
        Property property = property(key, set);
        return Component.empty().append(property.title()).append(" ").append(WantedText.of(Condition.read(value, key, property, set), property));
    }

    private static boolean leavesOutAnything(Asked one) {
        return !(one.property.isDurability() && one.condition instanceof Condition.Exactly exactly && exactly.range().min() <= 0 && (exactly.range().max() == null || exactly.range().max() >= 100));
    }

    private static Property property(String key, PropertySet set) throws WantedException {
        Property property = set.find(key);
        if (property != null) return property;
        if (set.missing().containsKey(key)) throw WantedException.missing(set.missing().get(key));
        ResourceLocation id = key.contains(":") ? ResourceLocation.tryParse(key) : null;
        if (id != null && isMissing(id)) throw WantedException.missing(id.getNamespace());
        throw WantedException.wrong("with_unknown", "\"with\": property or data component \"%s\" doesn't exist, properties are %s", key, String.join(", ", new TreeSet<>(set.keys())));
    }

    private static List<Group> groups(@Nullable JsonElement match) throws WantedException {
        if (match instanceof JsonPrimitive text && text.isString() && text.getAsString().equals(EVERYTHING)) return List.of();
        List<Group> groups = new ArrayList<>();
        String missing = null, nothing = null;
        List<JsonElement> written = match instanceof JsonArray list ? list.asList() : match == null ? List.of() : List.of(match);
        for (JsonElement one : written) {
            String text = one instanceof JsonPrimitive name && name.isString() ? name.getAsString() : "";
            ResourceLocation id = text.isEmpty() ? null : ResourceLocation.tryParse(text.startsWith("#") ? text.substring(1) : text);
            if (id == null) throw WantedException.wrong("match", "\"match\": expected an item like \"minecraft:bow\", a tag like \"#minecraft:swords\", a list of them or \"*\" for every item, found %s", match);
            boolean tag = text.startsWith("#"), empty = tag && BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, id)).map(items -> items.size() == 0).orElse(false),
                there = tag ? !empty && BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, id)).isPresent() : BuiltInRegistries.ITEM.containsKey(id);
            if (there) groups.add(tag ? new Group(null, TagKey.create(Registries.ITEM, id)) : new Group(BuiltInRegistries.ITEM.get(id), null));
            else if (empty) nothing = "#" + id;
            else if (isMissing(id) && !(tag && id.getNamespace().equals("c"))) missing = id.getNamespace();
            else throw tag ? WantedException.wrong("match_no_tag", "\"match\": item tag %s doesn't exist", id) : WantedException.wrong("match_no_item", "\"match\": item %s doesn't exist", id);
        }
        // Whatever is there of a list still counts.
        if (groups.isEmpty() && nothing != null) throw WantedException.empty(nothing);
        if (groups.isEmpty()) throw missing != null ? WantedException.missing(missing) : WantedException.wrong("match", "\"match\": expected an item like \"minecraft:bow\", a tag like \"#minecraft:swords\", a list of them or \"*\" for every item, found %s", match);
        return List.copyOf(groups);
    }

    private static boolean isMissing(ResourceLocation id) {
        return !id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) && !Services.PLATFORM.isModLoaded(id.getNamespace());
    }

    /** The same content always gives the same text, no matter in which order it was written. */
    public static JsonElement sorted(JsonElement json) {
        if (json instanceof JsonArray array) {
            JsonArray sorted = new JsonArray();
            array.forEach(value -> sorted.add(sorted(value)));
            return sorted;
        }
        if (!(json instanceof JsonObject object)) return json;
        JsonObject sorted = new JsonObject();
        for (String key : new TreeSet<>(object.keySet())) sorted.add(key, sorted(object.get(key)));
        return sorted;
    }

    // ---------------------------------------------------------------- asking

    /** Is it one of these items, and does it have everything it should have? */
    public boolean matches(ItemReading item) {
        if (item.stack.isEmpty() || !groups.isEmpty() && groups.stream().noneMatch(group -> group.has(item.stack))) return false;
        for (Asked one : asked) if (one.condition instanceof Condition.Filter filter ? !filter.filter().test().test(item.stack) : !one.condition.test(item.value(one.property, set))) return false;
        return true;
    }

    /**
     * Does a merchant take this item for it? Never money. Something that is completely broken only counts if the durability is mentioned, "0+" means really everything. A box
     * with something in it can match, but nobody may hand it over, see {@link Boxes#isLocked}.
     */
    public boolean isBought(ItemReading item) {
        return matches(item) && !isMoney(item.stack) && (asksForDurability() || Property.durability(item.stack) > 0);
    }

    /** With coins an emerald is no money, but only somebody who asks for just that gets it. */
    private boolean isMoney(ItemStack stack) {
        return Currency.current().isMoney(stack) && (Currency.current().pays(stack) || !isOneItem() || !asked.isEmpty());
    }

    public boolean isBought(ItemStack stack) {
        return isBought(new ItemReading(stack));
    }

    private boolean asksForDurability() {
        return asked.stream().anyMatch(one -> one.property.isDurability());
    }

    /** Every item that can be meant, without looking at the conditions. */
    public Stream<Item> items() {
        return groups.isEmpty() ? BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR) : groups.stream().flatMap(Group::items).distinct();
    }

    // ---------------------------------------------------------------- texts

    /** "Swords", also without a text for it. */
    public static Component name(TagKey<Item> tag) {
        return Component.translatableWithFallback("tag.item." + tag.location().getNamespace() + "." + tag.location().getPath().replace('/', '.'), Property.readable(tag.location().getPath()));
    }

    /** What these items are called together. */
    public Component group() {
        if (groups.isEmpty()) return Component.translatable("tradescope.wanted.everything");
        Component name = null;
        for (Group group : groups) {
            Component one = group.item != null ? group.item.getDescription() : name(group.tag);
            name = name == null ? one : Component.translatable("tradescope.wanted.list", name, one);
        }
        return name;
    }

    /** Every property that is asked for, and what about it, the most important one first. */
    public List<WantedInfo.Line> conditions() {
        return asked.stream().map(one -> new WantedInfo.Line(one.property.title(), WantedText.of(one.condition, one.property), WantedText.brief(one.condition, one.property), one.condition instanceof Condition.Filter filter ? filter.filter().lines() : List.of())).toList();
    }

    /** A filter can mean anything, nobody sees from the outside what fits. */
    public boolean hasFilter() {
        return asked.stream().anyMatch(one -> one.condition instanceof Condition.Filter);
    }

    public boolean isEverything() {
        return groups.isEmpty();
    }

    /** Is only a single item meant? */
    public boolean isOneItem() {
        return groups.size() == 1 && groups.getFirst().item != null;
    }

    /** How it is shown if nobody has chosen anything else. */
    public WantedIcon.Style usualStyle() {
        return hasFilter() ? WantedIcon.Style.VEILED : isOneItem() ? WantedIcon.Style.FIXED : WantedIcon.Style.CYCLING;
    }

    /** @param item what stands in the file, empty for nothing, @param style null for the usual one */
    public WantedIcon icon(ItemStack item, @Nullable WantedIcon.Style style) {
        WantedIcon.Style used = style == null ? usualStyle() : style;
        return new WantedIcon(used, used == WantedIcon.Style.CYCLING ? pictures() : item.isEmpty() ? pictures().stream().limit(1).toList() : List.of(item.copyWithCount(1)));
    }

    /** Some of the items, to look at. */
    private List<ItemStack> pictures() {
        return (groups.isEmpty() ? PICTURES.stream() : items().limit(MOST_PICTURES)).map(ItemStack::new).toList();
    }

    // ---------------------------------------------------------------- writing

    /** What stands behind "match": an item, a tag, or {@link #EVERYTHING}. A list as JSON. */
    String match() {
        JsonElement match = json.get("match");
        return match instanceof JsonPrimitive one ? one.getAsString() : match.toString();
    }

    List<Asked> asked() {
        return asked;
    }

    /** "match" and "with" as they were written, in a lasting order. */
    public String text() {
        return json.toString();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Wanted wanted && wanted.json.equals(json);
    }

    @Override
    public int hashCode() {
        return json.hashCode();
    }

    @Override
    public String toString() {
        return text();
    }
}
