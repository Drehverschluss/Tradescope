package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.mystery.Pot.Choice;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Fraction;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * A kind of mystery goods: what can come out of it, how likely that is, and what it looks like while it is closed. Read from a template or from the entry of a trader file. Server only,
 * clients never hear of it unless they edit a trader.
 *
 * @param content what can come out of it
 * @param layers  what was added and left out, first by the template and then by whoever uses it
 * @param odds    how likely everything is
 * @param name    text or translation key, null for the usual name
 * @param picture null: one of the ordinary items in it
 * @param text    own lines of the tooltip
 * @param price   emeralds, null if a trader file has to say it
 * @param limit   trades until the stock is used up
 */
public record MysteryGoods(Content content, List<Layer> layers, Odds odds, @Nullable String name, @Nullable Thing picture, List<String> text, @Nullable Integer price, int limit) {
    public static final int USUAL_LIMIT = 3;
    /** In a template: item tags, there has to be something in at least one of them. And where it stands in lists, those without a place come last. */
    static final String ONLY_WITH = "only_with", PLACE = "place";
    /** Everything about the content, see docs/trader-files.md. */
    private static final Set<String> CONTENT_KEYS = Set.of("template", "kind", "enchantments", "loot_table", "filter", "add", "remove"), TEMPLATE_KEYS = Set.of("name", "icon", "tooltip", "price", "limit", "requires", ONLY_WITH, PLACE);
    private static final int MOST_PRICE = 128, MOST_LIMIT = 1_000_000;
    /** A wider filter was made by mistake. */
    public static final int MOST_HITS = 200;

    /**
     * What a smart filter of FTB Filter System has found when somebody has put it in. From then on the list counts, also without that mod.
     *
     * @param text what stands in the filter
     */
    public record Filtered(String text, List<Item> items) {}

    public sealed interface Content {
        /** Items, and maybe enchantments on them. */
        record Items(@Nullable ResourceLocation kind, @Nullable Filtered filter, Pot pot) implements Content {}
        /** An enchanted book with one of these, sometimes two or three. */
        record Book(ResourceLocation tag, List<Holder<Enchantment>> enchantments) implements Content {}
        /** Whatever a loot table gives, as long as it is one item. */
        record Table(ResourceKey<LootTable> table) implements Content {}
    }

    /** Things that are left out and then things that are put in. The names are those of items or, for books, of enchantments. */
    public record Layer(List<Choice> add, Set<ResourceLocation> addNames, Set<ResourceLocation> remove) {}

    /** Is there nothing that could come out of it? Nobody sells it then. */
    public boolean isEmpty() {
        return switch (content) {
            case Content.Items items -> items.pot.isEmpty();
            case Content.Book book -> book.enchantments.isEmpty();
            case Content.Table table -> !MysteryFiles.isUsable(table.table);
        };
    }

    public Component shownName() {
        return Component.translatable(name == null ? "tradescope.mystery.find" : name); // a text that is no key stays as it is
    }

    /** The highest tier whose items are ordinary enough to be seen before. */
    private static final int ORDINARY = 3, MOST_PICTURES = 8;

    /** One or, if nobody has chosen one, some ordinary items one after the other: so a picture never promises something else than what comes out. The best ones stay a secret. */
    private List<Thing> pictures() {
        if (picture != null) return List.of(picture);
        return switch (content) {
            case Content.Items items when items.pot.isEmpty() -> List.of();
            case Content.Items items -> {
                int tier = items.pot.tiers().keySet().stream().filter(one -> one <= ORDINARY).max(Integer::compare).orElse(items.pot.tiers().keySet().iterator().next());
                yield items.pot.tiers().get(tier).stream().map(Choice::thing).limit(MOST_PICTURES).toList();
            }
            case Content.Book book -> List.of(Thing.of(new ItemStack(net.minecraft.world.item.Items.ENCHANTED_BOOK)));
            case Content.Table table -> List.of(Thing.of(new ItemStack(net.minecraft.world.item.Items.CHEST)));
        };
    }

    private static final int EXAMPLES = 3;

    /** The names of a few things that can be inside, for whoever may edit them: what comes most often first, and rather different ones. Empty if nobody knows, like with a loot table that only works for a player. */
    public List<Component> examples() {
        return switch (content) {
            case Content.Items items -> {
                List<ItemStack> all = new ArrayList<>();
                // What comes most often first. The great finds only if there is nothing else.
                Map<Integer, Fraction> shares = items.pot.isEmpty() ? Map.of() : items.pot.shares(odds);
                int best = MysteryFiles.mods().rarest();
                shares.keySet().stream().sorted(java.util.Comparator.<Integer, Boolean>comparing(tier -> tier >= best).thenComparing(shares::get, java.util.Comparator.reverseOrder())).forEach(tier -> items.pot.tiers().get(tier).forEach(choice -> all.add(choice.thing().stack())));
                yield different(all);
            }
            case Content.Book book -> {
                List<Holder<Enchantment>> all = book.enchantments.stream().filter(one -> !one.is(EnchantmentTags.CURSE)).toList();
                if (all.isEmpty()) all = book.enchantments;
                List<Component> names = new ArrayList<>();
                int count = Math.min(EXAMPLES, all.size());
                for (int i = 0; i < count; i++) names.add(all.get((2 * i + 1) * all.size() / (2 * count)).value().description()); // sorted by name, so these are far apart
                yield names;
            }
            case Content.Table table -> different(MysteryFiles.found(table.table));
        };
    }

    /** "Iron Claymore, Iron Great Hammer, Iron Double Axe" and not three claymores: the end of the name in the registry says what kind of thing it is. */
    private static List<Component> different(List<ItemStack> all) {
        List<Component> names = new ArrayList<>();
        Set<String> kinds = new HashSet<>(), known = new HashSet<>();
        for (boolean any : new boolean[] {false, true}) for (ItemStack stack : all) {
            if (names.size() == EXAMPLES) return names;
            String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), kind = path.substring(path.lastIndexOf('_') + 1);
            if (!any && kinds.contains(kind) || known.contains(stack.getHoverName().getString())) continue;
            kinds.add(kind);
            known.add(stack.getHoverName().getString());
            names.add(stack.getHoverName());
        }
        return names;
    }

    /** The closed item. @param paid what somebody has given for it */
    public ItemStack closed(String id, List<Thing> paid) {
        ItemStack stack = new ItemStack(Mystery.item);
        stack.set(Mystery.DATA, new MysteryData(id, shownName(), pictures(), text.stream().<Component>map(Component::translatable).toList(), paid));
        return stack;
    }

    /** The same goods with what a trader file says about how they look. */
    public MysteryGoods shownAs(@Nullable String ownName, @Nullable Thing ownPicture, List<String> ownText) {
        return new MysteryGoods(content, layers, odds, ownName == null ? name : ownName, ownPicture == null ? picture : ownPicture, ownText.isEmpty() ? text : ownText, price, limit);
    }

    // ---------------------------------------------------------------- reading

    /** What is wrong with a file, or a mod that is not there. */
    public static final class Refused extends Exception {
        /** The mod that is missing, null if it is something else. */
        @Nullable
        public final String mod;

        Refused(String message, @Nullable String mod) {
            super(message, null, false, false);
            this.mod = mod;
        }
    }

    /**
     * @param source    templates, tags and the odds for everybody
     * @param problems  place and what was expected, for what is only left out
     * @param template  it is one itself: it also says what it is called and what it costs
     */
    public static MysteryGoods read(JsonObject json, HolderLookup.Provider registries, MysterySource source, boolean template, BiConsumer<String, String> problems) throws Refused {
        for (String key : json.keySet()) if (!CONTENT_KEYS.contains(key) && !Odds.KEYS.contains(key) && !(template && TEMPLATE_KEYS.contains(key))) problems.accept(key, "unknown setting, not used");
        List<String> ways = List.of("template", "kind", "enchantments", "loot_table", "filter").stream().filter(json::has).toList();
        if (ways.size() > 1 || ways.isEmpty() && !json.has("add")) throw new Refused("expected exactly one of \"template\", \"kind\", \"enchantments\", \"loot_table\" or \"filter\"", null);
        Odds usual = source.odds();
        MysteryGoods base = null;
        if (json.has("template")) {
            ResourceLocation name = id(json.get("template"), "template", "tradescope:weapon");
            base = source.template(name);
            if (base == null) throw new Refused("there is no template " + name, isMissing(name) ? name.getNamespace() : source.missing(name));
            usual = base.odds;
        }
        if (json.has("loot_table")) usual = usual.forTables();
        Odds odds = Odds.read(json, usual, problems);
        List<Layer> layers = new ArrayList<>(base == null ? List.of() : base.layers);
        boolean book = json.has("enchantments") || base != null && base.content instanceof Content.Book;
        if (json.has("add") || json.has("remove")) layers.add(new Layer(json.has("add") && !book ? choices(json.get("add"), registries, source, problems) : List.of(), json.has("add") && book ? names(json.get("add"), "add", source, registries, problems) : Set.of(),
            !json.has("remove") ? Set.of() : names(json.get("remove"), "remove", source, book ? registries : null, problems)));
        Content content;
        if (book) {
            ResourceLocation tag = json.has("enchantments") ? id(json.get("enchantments"), "enchantments", "#tradescope:random/book") : ((Content.Book) base.content).tag;
            content = new Content.Book(tag, enchantments(tag, layers, source, registries));
        } else if (json.has("loot_table")) {
            content = new Content.Table(ResourceKey.create(Registries.LOOT_TABLE, id(json.get("loot_table"), "loot_table", "minecraft:gameplay/fishing/treasure")));
        } else if (base != null && !(base.content instanceof Content.Items)) {
            content = base.content;
        } else {
            ResourceLocation kind = json.has("kind") ? id(json.get("kind"), "kind", "#tradescope:random/weapon") : base != null ? ((Content.Items) base.content).kind : null;
            Filtered filter = json.has("filter") ? filter(json.get("filter")) : base != null && !json.has("kind") ? ((Content.Items) base.content).filter : null;
            content = new Content.Items(kind, filter, Pot.of(choices(kind, filter, layers, source, false), source.mods().rarity()));
        }
        if (!(content instanceof Content.Items)) for (String key : book ? List.of("chances", "enchanted", "affixes", "enchanting_levels", Power.KEY) : List.of("add", "remove", "chances")) if (json.has(key)) problems.accept(key, "has no effect here, only a kind of items has tiers and a list");
        if (!template) return new MysteryGoods(content, layers, odds, base == null ? null : base.name, base == null ? null : base.picture, base == null ? List.of() : base.text, base == null ? null : base.price, base == null ? USUAL_LIMIT : base.limit);
        List<String> text = new ArrayList<>();
        if (json.has("tooltip")) for (JsonElement line : json.get("tooltip") instanceof JsonArray several ? several.asList() : List.of(json.get("tooltip"))) text.add(text(line, "tooltip"));
        return new MysteryGoods(content, layers, odds, json.has("name") ? text(json.get("name"), "name") : base == null ? null : base.name, json.has("icon") ? icon(json.get("icon"), registries) : base == null ? null : base.picture,
            List.copyOf(text), whole(json, "price", MOST_PRICE), Optional.ofNullable(whole(json, "limit", MOST_LIMIT)).orElse(USUAL_LIMIT));
    }

    /** @param withRemoved also everything that was left out, for whoever wants to put it in again */
    static List<Choice> choices(@Nullable ResourceLocation kind, @Nullable Filtered filter, List<Layer> layers, MysterySource source, boolean withRemoved) {
        Map<Object, Choice> all = new LinkedHashMap<>();
        // By itself only what everybody knows the tier of: an unknown item of another mod could be far too good. What a pack has put in itself always counts.
        if (kind != null) for (Item item : source.items(kind)) {
            int tier = source.tier(kind, item);
            if (tier > 0) all.put(item, new Choice(Thing.of(new ItemStack(item)), tier, false));
        }
        // Whoever has made a filter knows what is in it. Nothing that stacks: it would be a single one of something nobody buys alone.
        if (filter != null) for (Item item : filter.items) if (item.getDefaultMaxStackSize() == 1) all.put(item, new Choice(Thing.of(new ItemStack(item)), source.guessTier(new ItemStack(item)), false));
        for (Layer layer : layers) {
            if (!withRemoved) all.values().removeIf(choice -> layer.remove.contains(BuiltInRegistries.ITEM.getKey(choice.thing().item().value())));
            for (Choice choice : layer.add) all.put(choice.exact() ? choice.thing() : choice.thing().item().value(), choice);
        }
        return all.values().stream().filter(choice -> !source.isNever(choice.thing().stack())).toList();
    }

    /** Everything there could be in it, also what was left out. Only for a kind of items. */
    public List<Choice> everything(MysterySource source) {
        return content instanceof Content.Items items ? choices(items.kind, items.filter, layers, source, true) : List.of();
    }

    private static List<Holder<Enchantment>> enchantments(ResourceLocation tag, List<Layer> layers, MysterySource source, HolderLookup.Provider registries) {
        Map<String, Holder<Enchantment>> all = new TreeMap<>();
        for (Holder<Enchantment> one : source.enchantments(tag, registries)) all.put(one.getRegisteredName(), one);
        var registry = registries.lookupOrThrow(Registries.ENCHANTMENT);
        for (Layer layer : layers) {
            layer.remove.forEach(name -> all.remove(name.toString()));
            layer.addNames.forEach(name -> registry.get(ResourceKey.create(Registries.ENCHANTMENT, name)).ifPresent(one -> all.put(name.toString(), one)));
        }
        return List.copyOf(all.values());
    }

    private static List<JsonElement> several(JsonElement json) {
        return json instanceof JsonArray list ? list.asList() : List.of(json);
    }

    /** "minecraft:trident", "#some:tag" or { "item": ..., "components": ..., "tier": 5 } */
    private static List<Choice> choices(JsonElement json, HolderLookup.Provider registries, MysterySource source, BiConsumer<String, String> problems) {
        List<Choice> choices = new ArrayList<>();
        for (JsonElement one : several(json)) {
            try {
                Integer tier = one instanceof JsonObject object ? whole(object, "tier", Odds.MOST_TIERS) : null;
                if (one instanceof JsonPrimitive text && text.isString() && text.getAsString().startsWith("#")) {
                    for (Item item : source.items(id(text, "add", "#minecraft:swords"))) choices.add(new Choice(Thing.of(new ItemStack(item)), source.guessTier(new ItemStack(item)), false));
                    continue;
                }
                Thing thing = picture(one, registries);
                choices.add(new Choice(thing, tier == null || source.mods().rarity() ? source.guessTier(thing.stack()) : tier, !thing.data().isEmpty()));
            } catch (Refused e) {
                if (e.mod == null) problems.accept("add", e.getMessage());
            }
        }
        return choices;
    }

    /** @param registries for names of enchantments, null for names of items */
    private static Set<ResourceLocation> names(JsonElement json, String key, MysterySource source, @Nullable HolderLookup.Provider registries, BiConsumer<String, String> problems) {
        Set<ResourceLocation> names = new HashSet<>();
        for (JsonElement one : several(json)) {
            try {
                ResourceLocation id = id(one, key, registries == null ? "minecraft:golden_sword" : "minecraft:mending");
                if (one.getAsString().startsWith("#")) {
                    if (registries == null) source.items(id).forEach(item -> names.add(BuiltInRegistries.ITEM.getKey(item)));
                    else source.enchantments(id, registries).forEach(each -> names.add(ResourceLocation.parse(each.getRegisteredName())));
                    continue;
                }
                if (registries == null) item(id);
                else if (registries.lookupOrThrow(Registries.ENCHANTMENT).get(ResourceKey.create(Registries.ENCHANTMENT, id)).isEmpty()) throw new Refused("there is no enchantment " + id, isMissing(id) ? id.getNamespace() : null);
                names.add(id);
            } catch (Refused e) {
                if (e.mod == null) problems.accept(key, e.getMessage());
            }
        }
        return names;
    }

    /** Of several the first one that is there: a template for many mods does not know which of them somebody has. Null if there is none, then ordinary items take turns. */
    @Nullable
    private static Thing icon(JsonElement json, HolderLookup.Provider registries) throws Refused {
        if (!(json instanceof JsonArray several)) return picture(json, registries);
        for (JsonElement one : several) {
            try {
                return picture(one, registries);
            } catch (Refused e) {
                if (e.mod == null) throw e;
            }
        }
        return null;
    }

    /** One item with or without data. */
    static Thing picture(JsonElement json, HolderLookup.Provider registries) throws Refused {
        if (!(json instanceof JsonObject object)) return Thing.of(new ItemStack(item(id(json, "item", "minecraft:iron_sword"))));
        Holder<Item> item = item(id(object.get("item"), "item", "minecraft:iron_sword"));
        if (!object.has("components")) return Thing.of(new ItemStack(item));
        var data = DataComponentPatch.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE), object.get("components"));
        if (data.isError()) throw new Refused("\"components\": " + data.error().orElseThrow().message(), null);
        return new Thing(item, 1, data.getOrThrow());
    }

    private static Holder<Item> item(ResourceLocation name) throws Refused {
        Optional<Holder.Reference<Item>> item = BuiltInRegistries.ITEM.getHolder(name).filter(one -> one.value() != net.minecraft.world.item.Items.AIR);
        if (item.isEmpty()) throw new Refused("there is no item " + name, isMissing(name) ? name.getNamespace() : null);
        return item.get();
    }

    /** Items of a mod that is gone are left out and stay in the file. */
    private static Filtered filter(JsonElement json) throws Refused {
        if (!(json instanceof JsonObject object) || !(object.get("items") instanceof JsonArray names)) throw new Refused("\"filter\": expected { \"text\": ..., \"items\": [ ... ] }, the window of these goods writes it", null);
        if (names.size() > MOST_HITS) throw new Refused("\"filter\": fits to more than " + MOST_HITS + " items, make it narrower", null);
        List<Item> items = new ArrayList<>();
        for (JsonElement name : names) BuiltInRegistries.ITEM.getOptional(id(name, "filter", "minecraft:iron_sword")).filter(item -> item != net.minecraft.world.item.Items.AIR).ifPresent(items::add);
        return new Filtered(object.has("text") ? text(object.get("text"), "filter") : "", List.copyOf(items));
    }

    /** The mod a template has nothing to offer without: none of the tags it names has anything in it. Null if it can be used. */
    @Nullable
    static String missingFor(JsonObject template) {
        if (!template.has(ONLY_WITH)) return null;
        String mod = null;
        for (JsonElement one : several(template.get(ONLY_WITH))) {
            ResourceLocation tag = one instanceof JsonPrimitive text && text.isString() ? ResourceLocation.tryParse(text.getAsString().replaceFirst("^#", "")) : null;
            if (tag == null) continue;
            if (BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(Registries.ITEM, tag)).filter(all -> all.size() > 0).isPresent()) return null;
            if (mod == null) mod = tag.getNamespace();
        }
        return mod;
    }

    private static boolean isMissing(ResourceLocation name) {
        return !name.getNamespace().equals("minecraft") && !name.getNamespace().equals(Constants.MOD_ID) && !name.getNamespace().equals(MysteryFiles.OWN) && !Services.PLATFORM.isModLoaded(name.getNamespace());
    }

    /** With or without a # in front of it. */
    private static ResourceLocation id(@Nullable JsonElement json, String key, String example) throws Refused {
        ResourceLocation id = json instanceof JsonPrimitive text && text.isString() ? ResourceLocation.tryParse(text.getAsString().replaceFirst("^#", "")) : null;
        if (id == null) throw new Refused("\"" + key + "\": expected a name like \"" + example + "\", found " + json, null);
        return id;
    }

    private static String text(JsonElement json, String key) throws Refused {
        if (json instanceof JsonPrimitive text && text.isString()) return text.getAsString();
        throw new Refused("\"" + key + "\": expected text in quotes, found " + json, null);
    }

    @Nullable
    private static Integer whole(JsonObject json, String key, int most) throws Refused {
        if (!json.has(key)) return null;
        if (json.get(key) instanceof JsonPrimitive number && number.isNumber() && number.getAsDouble() == Math.rint(number.getAsDouble()) && number.getAsDouble() >= 1 && number.getAsDouble() <= most) return number.getAsInt();
        throw new Refused("\"" + key + "\": expected a whole number from 1 to " + most + ", found " + json.get(key), null);
    }
}
