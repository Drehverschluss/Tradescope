package com.drehverschluss.tradescope.client.editor;

import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryGoods;
import com.drehverschluss.tradescope.mystery.MysteryGoods.Content;
import com.drehverschluss.tradescope.mystery.MysteryMods;
import com.drehverschluss.tradescope.mystery.MysterySource;
import com.drehverschluss.tradescope.mystery.MysteryView;
import com.drehverschluss.tradescope.mystery.MysteryView.Origin;
import com.drehverschluss.tradescope.mystery.Odds;
import com.drehverschluss.tradescope.mystery.Pot;
import com.drehverschluss.tradescope.mystery.Thing;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trader.DraftReader;
import com.drehverschluss.tradescope.wanted.FtbFilter;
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
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.apache.commons.lang3.StringUtils;

/**
 * Mystery goods as they are in the window, only a note until the server has saved them. It is the JSON of the file: every change changes just that one value, and what the window does not show stays as it is.
 * What comes out of it is worked out in the same way as on the server.
 */
public final class MysteryDraft {
    /** What the goods are made of. */
    public enum Way { NOTHING, KIND, /** Only what somebody has put in. */ LIST, /** What a smart filter of FTB Filter System has found. */ FILTER, BOOK, TABLE }

    /**
     * Something to choose for the content.
     *
     * @param id null for the own list and for a filter
     */
    public record Kind(@Nullable ResourceLocation id, boolean book, boolean filter, Component name) {
        public static final Kind OWN = new Kind(null, false, false, Component.translatable("tradescope.mystery.kind.own")), FILTER = new Kind(null, false, true, Component.translatable("tradescope.mystery.kind.filter"));
    }

    /** @param on it can come out */
    public record Item(Pot.Choice choice, boolean on) {}

    public record Spell(Holder<Enchantment> enchantment, boolean on) {}

    private static final List<String> CONTENT = List.of("template", "kind", "enchantments", "loot_table", "filter", "add", "remove"),
        USUAL_ORDER = List.of("one_handed", "two_handed", "staff", "shield", "magic_armor", "melee_armor", "archery_armor", "jewelry", "weapon", "ranged", "armor", "tool"),
        ITEM_ODDS = List.of("chances", "enchanted", "affixes", "enchanting_levels", "power_level"), BOOK_ODDS = List.of("two_enchantments", "three_enchantments");

    public final MysteryView view;
    /** What this draft replaces, see {@link MysteryView#base}. */
    private String base;
    private final HolderLookup.Provider registries;
    private final MysterySource source;
    private final JsonObject saved, savedOdds;
    private JsonObject json;
    /** The file with the odds for everybody. */
    private JsonObject forAll;
    private Odds odds;
    /** Null as long as nothing can come out of it. */
    @Nullable
    private MysteryGoods goods;
    @Nullable
    private String problem;
    private List<Item> items = List.of();
    private List<Spell> spells = List.of();
    /** Odds of its own that were just switched off. */
    @Nullable
    private JsonObject ownOdds;
    /** The player has decided about the content, so a new picture does not change it any more. */
    private boolean decided;

    public MysteryDraft(MysteryView view, HolderLookup.Provider registries) {
        this.view = view;
        base = view.base();
        this.registries = registries;
        saved = JsonParser.parseString(view.json()).getAsJsonObject();
        savedOdds = JsonParser.parseString(view.odds()).getAsJsonObject();
        json = saved.deepCopy();
        forAll = savedOdds.deepCopy();
        source = view.tables().source(registries, () -> odds);
        decided = !isNew();
        refresh();
    }

    private void refresh() {
        odds = Odds.read(forAll, mods().usual(), (place, problem) -> {});
        problem = null;
        try {
            goods = json.keySet().stream().noneMatch(CONTENT::contains) ? null : MysteryGoods.read(json, registries, source, true, (place, problem) -> {});
        } catch (MysteryGoods.Refused e) {
            goods = null;
            problem = e.getMessage();
        }
        items = List.of();
        spells = List.of();
        if (goods != null && goods.content() instanceof Content.Items content) {
            Set<Pot.Choice> on = new HashSet<>();
            content.pot().tiers().values().forEach(on::addAll);
            items = goods.everything(source).stream().map(choice -> new Item(choice, on.contains(choice))).sorted(Comparator.comparingInt(item -> item.choice.tier())).toList();
        } else if (goods != null && goods.content() instanceof Content.Book book) {
            TreeMap<String, Spell> all = new TreeMap<>();
            for (Holder<Enchantment> one : source.enchantments(book.tag(), registries)) all.put(one.getRegisteredName(), new Spell(one, false));
            for (Holder<Enchantment> one : book.enchantments()) all.put(one.getRegisteredName(), new Spell(one, true));
            spells = all.values().stream().sorted(Comparator.comparing(one -> one.enchantment.value().description().getString())).toList();
        }
    }

    /** Null as long as nothing can come out of it. */
    @Nullable
    public MysteryGoods goods() {
        return goods;
    }

    /** Other mods that have a say on this server. */
    public MysteryMods mods() {
        return view.tables().mods();
    }

    public boolean isNew() {
        return view.origin() == Origin.NEW;
    }

    public String base() {
        return base;
    }

    /** From now on it replaces what somebody else has saved in the meantime. */
    public void replaces(String base) {
        this.base = base;
    }

    public JsonObject json() {
        return json;
    }

    /** Empty if nothing has changed there. */
    public String oddsText() {
        return isForAllChanged() ? forAll.toString() : "";
    }

    private boolean isForAllChanged() {
        return !Odds.read(savedOdds, mods().usual(), (place, problem) -> {}).equals(odds);
    }

    public boolean isChanged() {
        return isGoodsChanged() || isForAllChanged();
    }

    public boolean isGoodsChanged() {
        return !plain(json).equals(plain(saved));
    }

    /** The order of things in a list means nothing. */
    private static JsonObject plain(JsonObject json) {
        JsonObject plain = json.deepCopy();
        for (String key : List.of("add", "remove")) if (plain.get(key) instanceof JsonArray list) {
            JsonArray sorted = new JsonArray();
            list.asList().stream().sorted(Comparator.comparing(JsonElement::toString)).forEach(sorted::add);
            plain.add(key, sorted);
        }
        return plain;
    }

    /** Why it cannot be saved, null if it can. */
    @Nullable
    public Component problem() {
        if (problem != null) return Component.translatable("tradescope.editor.answer.invalid", problem);
        return goods == null || !(goods.content() instanceof Content.Table) && goods.isEmpty() ? Component.translatable("tradescope.mystery.window.nothing") : null;
    }

    // ---------------------------------------------------------------- what it looks like

    /** The closed item as it will be. */
    public ItemStack closed() {
        if (goods != null) return goods.closed(view.id(), List.of());
        ItemStack stack = new ItemStack(Mystery.item);
        Thing icon = icon();
        if (icon != null) stack.set(Mystery.DATA, new com.drehverschluss.tradescope.mystery.MysteryData(view.id(), name(), List.of(icon), List.of(), List.of()));
        return stack;
    }

    public Component name() {
        return goods != null ? goods.shownName() : Component.translatable(text("name", "tradescope.mystery.find"));
    }

    private String text(String key, String otherwise) {
        return json.get(key) instanceof JsonPrimitive text && text.isString() ? text.getAsString() : otherwise;
    }

    /** Does the file say how it is called? */
    public boolean hasName() {
        return json.has("name");
    }

    /** The name that is shown stays the way it is written, that can be a key of a language file. */
    public void setName(String name) {
        if (name.isBlank()) json.remove("name");
        else if (saved.has("name") && Component.translatable(saved.get("name").getAsString()).getString().equals(name)) json.add("name", saved.get("name").deepCopy());
        else if (!name.equals(name().getString()) || json.has("name")) json.addProperty("name", name);
        refresh();
    }

    @Nullable
    private Thing icon() {
        return !json.has("icon") ? null : iconOf(json);
    }

    @Nullable
    private Thing iconOf(JsonObject json) {
        try {
            JsonObject only = new JsonObject();
            only.add("icon", json.get("icon"));
            only.add("add", new JsonArray());
            return MysteryGoods.read(only, registries, source, true, (place, problem) -> {}).picture();
        } catch (MysteryGoods.Refused e) {
            return null;
        }
    }

    public boolean hasPicture() {
        return json.has("icon");
    }

    /** Puts a picture in. As long as nobody has decided about the content it follows: a sword means weapons. */
    public void setPicture(ItemStack stack) {
        ItemStack picture = plain(stack);
        picture.remove(Mystery.LUCKY);
        JsonObject written = new JsonObject();
        boolean data = DraftReader.writeItem(registries, picture, written) && written.has("components");
        String name = BuiltInRegistries.ITEM.getKey(picture.getItem()).toString();
        json.add("icon", data ? written : new JsonPrimitive(name));
        if (saved.has("icon") && java.util.Objects.equals(iconOf(saved), icon())) json.add("icon", saved.get("icon").deepCopy());
        refresh();
        if (decided || goods != null && has(picture)) return;
        Kind found = kinds().stream().filter(kind -> kind.id != null && (kind.book ? picture.is(Items.ENCHANTED_BOOK) || picture.is(Items.BOOK) : source.items(kind.id).contains(picture.getItem()))).findFirst().orElse(null);
        if (found == null) return;
        choose(found);
        decided = false;
    }

    /** From now on it shows some of the ordinary items one after the other. */
    public void removePicture() {
        json.remove("icon");
        refresh();
    }

    /** Lines are divided by a bar, that is no letter anybody needs. */
    public String tooltip() {
        JsonElement written = json.get("tooltip");
        List<JsonElement> lines = written instanceof JsonArray list ? list.asList() : written == null ? List.of() : List.of(written);
        return String.join(" | ", lines.stream().map(line -> line instanceof JsonPrimitive text ? text.getAsString() : "").toList());
    }

    public void setTooltip(String typed) {
        if (typed.equals(tooltip())) return;
        List<String> lines = Arrays.stream(typed.split("\\|")).map(String::strip).filter(line -> !line.isEmpty()).toList();
        json.remove("tooltip");
        if (lines.size() == 1) json.addProperty("tooltip", lines.getFirst());
        else if (!lines.isEmpty()) {
            JsonArray all = new JsonArray();
            lines.forEach(all::add);
            json.add("tooltip", all);
        }
        refresh();
    }

    // ---------------------------------------------------------------- what is in it

    public Way way() {
        return goods == null ? Way.NOTHING : switch (goods.content()) {
            case Content.Items items -> items.kind() != null ? Way.KIND : items.filter() != null ? Way.FILTER : Way.LIST;
            case Content.Book book -> Way.BOOK;
            case Content.Table table -> Way.TABLE;
        };
    }

    public boolean isBook() {
        return way() == Way.BOOK;
    }

    public String table() {
        return goods != null && goods.content() instanceof Content.Table table ? table.table().location().toString() : "";
    }

    public List<Item> items() {
        return items;
    }

    public List<Spell> spells() {
        return spells;
    }

    /** All kinds the server knows, books after items and an own list at the end. */
    public List<Kind> kinds() {
        List<Kind> kinds = new ArrayList<>();
        view.tables().kinds().keySet().stream().sorted(Comparator.<ResourceLocation>comparingInt(id -> order(id)).thenComparing(Comparator.naturalOrder())).forEach(id -> kinds.add(new Kind(id, false, false, name(id))));
        view.tables().books().keySet().stream().sorted().forEach(id -> kinds.add(new Kind(id, true, false, name(id))));
        if (FtbFilter.isThere() || way() == Way.FILTER) kinds.add(Kind.FILTER);
        kinds.add(Kind.OWN);
        return kinds;
    }

    private static int order(ResourceLocation id) {
        String name = id.getPath().substring(MysterySource.KINDS.length());
        if (name.equals("treasure")) return Integer.MAX_VALUE; // everything is in there, so all others say more
        int place = USUAL_ORDER.indexOf(name);
        return place < 0 ? USUAL_ORDER.size() : place;
    }

    /** "Weapons", or the name of the tag in letters anybody can read. */
    private static Component name(ResourceLocation id) {
        String path = id.getPath().startsWith(MysterySource.KINDS) ? id.getPath().substring(MysterySource.KINDS.length()) : id.getPath();
        return Component.translatableWithFallback("tradescope.mystery.kind." + path.replace('/', '.'), StringUtils.capitalize(path.replace('/', ' ').replace('_', ' ')));
    }

    @Nullable
    private ResourceLocation kind() {
        return goods == null ? null : switch (goods.content()) {
            case Content.Items items -> items.kind();
            case Content.Book book -> book.tag();
            case Content.Table table -> null;
        };
    }

    public boolean isChosen(Kind kind) {
        return goods != null && !(goods.content() instanceof Content.Table) && isBook() == kind.book && way() == Way.FILTER == kind.filter && java.util.Objects.equals(kind(), kind.id);
    }

    public Component kindName() {
        return switch (way()) {
            case NOTHING -> Component.translatable("tradescope.mystery.window.choose");
            case LIST -> Kind.OWN.name;
            case FILTER -> Kind.FILTER.name;
            case TABLE -> Component.translatable("tradescope.mystery.window.table");
            case KIND, BOOK -> name(kind());
        };
    }

    public void choose(Kind kind) {
        if (isChosen(kind)) return;
        clearContent();
        JsonObject start = kind.id == null || !view.tables().starts().containsKey(kind.id) ? new JsonObject() : JsonParser.parseString(view.tables().starts().get(kind.id)).getAsJsonObject();
        if (kind.filter) start.add("filter", filter("", List.of()));
        else if (kind.id == null) start.add("add", new JsonArray());
        else if (start.isEmpty()) start.addProperty(kind.book ? "enchantments" : "kind", "#" + kind.id);
        // Back to what the file says, exactly as it is written there.
        if (saved.keySet().stream().anyMatch(CONTENT::contains) && sameContent(start)) start = saved;
        for (String key : CONTENT) if (start.has(key)) json.add(key, start.get(key).deepCopy());
        dropOdds(kind.book ? ITEM_ODDS : BOOK_ODDS);
        if (start == saved) for (String key : kind.book ? BOOK_ODDS : ITEM_ODDS) if (saved.has(key) && !json.has(key)) json.add(key, saved.get(key).deepCopy());
        decided = true;
        refresh();
        Thing icon = icon();
        // A sword is no picture for armor. What fits to no kind at all was chosen on purpose.
        if (icon != null && !kind.filter && !has(icon.stack()) && isOfAnyKind(icon.stack())) removePicture();
    }

    private boolean sameContent(JsonObject start) {
        JsonObject before = new JsonObject();
        for (String key : CONTENT) if (saved.has(key)) before.add(key, saved.get(key));
        if (start.has("filter") || before.has("filter")) return start.has("filter") && before.has("filter");
        for (String key : List.of("kind", "enchantments")) if (start.has(key) && before.has(key)) return start.get(key).equals(before.get(key));
        return start.has("add") && !start.has("kind") && !start.has("enchantments") && before.has("add") && before.size() == 1;
    }

    /** Books have other odds than items, and a loot table has none. */
    private void dropOdds(List<String> keys) {
        keys.forEach(json::remove);
        ownOdds = null;
    }

    private void clearContent() {
        if (goods != null && json.has("template")) { // name and picture may come from there
            if (!json.has("name") && goods.name() != null) json.addProperty("name", goods.name());
            if (!json.has("icon") && goods.picture() != null) {
                Thing picture = goods.picture();
                json.addProperty("icon", BuiltInRegistries.ITEM.getKey(picture.item().value()).toString());
            }
        }
        CONTENT.forEach(json::remove);
    }

    public void setTable(String name) {
        if (name.equals(table())) return;
        ResourceLocation id = ResourceLocation.tryParse(name.strip());
        if (name.isBlank() || id == null) {
            if (way() == Way.TABLE && name.isBlank()) {
                CONTENT.forEach(json::remove);
                refresh();
            }
            return;
        }
        clearContent();
        json.addProperty("loot_table", id.toString());
        dropOdds(List.copyOf(Odds.KEYS));
        decided = true;
        refresh();
    }

    /** Can this come out of it, or could it if somebody switched it on? */
    private boolean has(ItemStack stack) {
        return isBook() ? stack.is(Items.ENCHANTED_BOOK) || stack.is(Items.BOOK) : items.stream().anyMatch(item -> item.choice.thing().item().value() == stack.getItem());
    }

    private boolean isOfAnyKind(ItemStack stack) {
        return stack.is(Items.ENCHANTED_BOOK) || view.tables().kinds().values().stream().anyMatch(all -> all.contains(stack.getItem()));
    }

    /** The own list with this name, made if there is none. */
    private JsonArray list(String key) {
        if (!(json.get(key) instanceof JsonArray)) {
            JsonArray list = new JsonArray();
            if (json.has(key)) list.add(json.get(key));
            json.add(key, list);
        }
        return json.getAsJsonArray(key);
    }

    /** After every change of the two lists. An own list stays, even if there is nothing in it. */
    private void tidy() {
        if (json.get("remove") instanceof JsonArray list && list.isEmpty()) json.remove("remove");
        boolean own = json.keySet().stream().noneMatch(List.of("template", "kind", "enchantments", "loot_table", "filter")::contains);
        if (!own && json.get("add") instanceof JsonArray list && list.isEmpty()) json.remove("add");
        decided = true;
        refresh();
    }

    /** Is this entry of a list about this thing? */
    private boolean isAbout(JsonElement written, Pot.Choice choice) {
        Thing thing = choice.thing();
        String id = BuiltInRegistries.ITEM.getKey(thing.item().value()).toString();
        if (written instanceof JsonPrimitive text) return !choice.exact() && ResourceLocation.tryParse(text.getAsString()) instanceof ResourceLocation name && name.toString().equals(id);
        if (!(written instanceof JsonObject object)) return false;
        JsonObject only = new JsonObject();
        JsonArray add = new JsonArray();
        add.add(object);
        only.add("add", add);
        try {
            MysteryGoods read = MysteryGoods.read(only, registries, source, true, (place, problem) -> {});
            return read.everything(source).stream().anyMatch(one -> one.exact() == choice.exact() && (choice.exact() ? one.thing().equals(thing) : one.thing().item().equals(thing.item())));
        } catch (MysteryGoods.Refused e) {
            return false;
        }
    }

    private void takeOut(Pot.Choice choice) {
        if (!json.has("add")) return;
        JsonArray list = list("add");
        for (int i = list.size() - 1; i >= 0; i--) if (isAbout(list.get(i), choice)) list.remove(i);
    }

    /** Switches one item off, or on again. */
    public void toggle(Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item.choice.thing().item().value()).toString();
        if (item.on) {
            takeOut(item.choice);
            tidy();
            if (isOn(item.choice)) list("remove").add(id);
        } else {
            if (json.has("remove")) removeName(list("remove"), id);
            tidy();
            if (!isOn(item.choice)) list("add").add(id);
        }
        tidy();
    }

    private static void removeName(JsonArray list, String id) {
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i) instanceof JsonPrimitive text && ResourceLocation.tryParse(text.getAsString()) instanceof ResourceLocation name && name.toString().equals(id)) list.remove(i);
    }

    private boolean isOn(Pot.Choice choice) {
        return items.stream().anyMatch(item -> item.on && item.choice.exact() == choice.exact() && (choice.exact() ? item.choice.thing().equals(choice.thing()) : item.choice.thing().item().equals(choice.thing().item())));
    }

    /** Another tier for this item, only in these goods. */
    public void setTier(Item item, int tier) {
        tier = Math.clamp(tier, 1, Odds.MOST_TIERS);
        if (!item.on || tier == item.choice.tier()) return;
        takeOut(item.choice);
        JsonObject written = new JsonObject();
        if (!DraftReader.writeItem(registries, item.choice.thing().stack(), written)) return;
        tidy();
        Item plain = items.stream().filter(one -> one.on && !one.choice.exact() && !item.choice.exact() && one.choice.thing().item().equals(item.choice.thing().item())).findFirst().orElse(null);
        if (plain == null || plain.choice.tier() != tier) {
            if (!written.has("components") && plain == null && source.guessTier(item.choice.thing().stack()) == tier) list("add").add(written.get("item"));
            else {
                written.addProperty("tier", tier);
                list("add").add(written);
            }
        }
        tidy();
    }

    private static JsonObject filter(String text, List<net.minecraft.world.item.Item> items) {
        JsonObject filter = new JsonObject();
        JsonArray names = new JsonArray();
        items.forEach(item -> names.add(BuiltInRegistries.ITEM.getKey(item).toString()));
        filter.addProperty("text", text);
        filter.add("items", names);
        return filter;
    }

    /** How many items fit to the filter that was just put in but stack, so they are left out. */
    private int stacking;

    public int stacking() {
        return stacking;
    }

    /** Every item there is, asked once: what fits is the list from now on. Null if it is in now, otherwise why it cannot be. */
    @Nullable
    private Component setFilter(ItemStack filter) {
        if (way() != Way.FILTER && way() != Way.NOTHING) return Component.translatable("tradescope.mystery.window.refuse.filter");
        List<net.minecraft.world.item.Item> fitting;
        try {
            fitting = FtbFilter.itemsOf(FtbFilter.textOf(filter), registries).stream().filter(item -> !source.isNever(new ItemStack(item))).toList();
        } catch (WantedException e) {
            return Component.translatable("tradescope.editor.match." + (e.key().equals("with_filter_empty") ? "filter_empty" : "filter_broken"));
        }
        List<net.minecraft.world.item.Item> hits = fitting.stream().filter(item -> item.getDefaultMaxStackSize() == 1).toList();
        stacking = fitting.size() - hits.size();
        if (hits.isEmpty()) return Component.translatable("tradescope.mystery.window.refuse.filter_none");
        if (hits.size() > MysteryGoods.MOST_HITS) return Component.translatable("tradescope.mystery.window.refuse.filter_wide", hits.size(), MysteryGoods.MOST_HITS);
        if (way() == Way.NOTHING) choose(Kind.FILTER);
        CONTENT.forEach(json::remove); // what was switched off belonged to the filter before
        json.add("filter", filter(FtbFilter.textOf(filter), hits));
        decided = true;
        refresh();
        return null;
    }

    /** One of it. Some mods write into every item somebody carries: that is still an ordinary one, and it gets enchantments or affixes like all others. */
    private static ItemStack plain(ItemStack stack) {
        ItemStack fresh = new ItemStack(stack.getItem());
        return com.drehverschluss.tradescope.trade.UsualData.isSame(stack, fresh) ? fresh : stack.copyWithCount(1);
    }

    /** Puts something in. Null if it is in now, otherwise why it cannot be. */
    @Nullable
    public Component add(ItemStack stack) {
        ItemStack one = plain(stack);
        one.remove(Mystery.LUCKY);
        if (way() == Way.TABLE) return Component.translatable("tradescope.mystery.window.refuse.table");
        if (Mystery.isMystery(one)) return Component.translatable("tradescope.mystery.window.refuse.mystery");
        if (FtbFilter.isFilter(one)) return setFilter(one);
        if (isBook()) {
            ItemEnchantments enchantments = one.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
            if (enchantments.isEmpty()) return Component.translatable("tradescope.mystery.window.refuse.book");
            enchantments.keySet().forEach(this::add);
            return null;
        }
        if (source.isNever(one)) return Component.translatable("tradescope.mystery.window.refuse.never", one.getHoverName());
        Item there = items.stream().filter(item -> one.getComponentsPatch().isEmpty() ? !item.choice.exact() && item.choice.thing().item().value() == one.getItem() : item.choice.thing().equals(Thing.of(one))).findFirst().orElse(null);
        if (there != null) {
            if (there.on) return Component.translatable("tradescope.mystery.window.refuse.there", one.getHoverName());
            toggle(there);
            return null;
        }
        if (way() == Way.KIND && isWrong(one)) return Component.translatable("tradescope.mystery.window.refuse.kind", one.getHoverName(), kindName());
        JsonObject written = new JsonObject();
        if (!DraftReader.writeItem(registries, one, written) || written.get("item").getAsString().indexOf('[') >= 0) return Component.translatable("tradescope.editor.notice.item");
        list("add").add(written.has("components") ? written : written.get("item"));
        tidy();
        return null;
    }

    private static boolean isWorn(ItemStack stack) {
        return Equipable.get(stack) instanceof Equipable worn && worn.getEquipmentSlot().isArmor();
    }

    /** Armor belongs to armor and things for the hand to each other, and nothing that stacks belongs to gear. */
    private boolean isWrong(ItemStack stack) {
        if (has(stack)) return false; // the same with data of its own
        if (!items.isEmpty() && items.stream().noneMatch(item -> isWorn(item.choice.thing().stack()) == isWorn(stack))) return true; // a helmet is no weapon, but a trident may be one
        return items.stream().noneMatch(item -> item.choice.thing().stack().getMaxStackSize() > 1) && stack.getMaxStackSize() > 1;
    }

    // ---------------------------------------------------------------- books

    /** All enchantments that are not in it yet. */
    public List<Holder<Enchantment>> otherSpells() {
        Set<String> there = new HashSet<>();
        spells.forEach(one -> there.add(one.enchantment.getRegisteredName()));
        return registries.lookupOrThrow(Registries.ENCHANTMENT).listElements().filter(one -> !there.contains(one.getRegisteredName())).<Holder<Enchantment>>map(one -> one).sorted(Comparator.comparing(one -> one.value().description().getString())).toList();
    }

    public void toggle(Spell spell) {
        String id = spell.enchantment.getRegisteredName();
        if (!spell.on) {
            add(spell.enchantment);
            return;
        }
        if (json.has("add")) removeName(list("add"), id);
        tidy();
        if (hasSpell(id)) list("remove").add(id);
        tidy();
    }

    public void add(Holder<Enchantment> enchantment) {
        String id = enchantment.getRegisteredName();
        if (json.has("remove")) removeName(list("remove"), id);
        tidy();
        if (!hasSpell(id)) list("add").add(id);
        tidy();
    }

    private boolean hasSpell(String id) {
        return spells.stream().anyMatch(one -> one.on && one.enchantment.getRegisteredName().equals(id));
    }

    // ---------------------------------------------------------------- odds

    /** Those that count for these goods. */
    public Odds odds() {
        return goods == null ? odds : goods.odds();
    }

    /** Only for these goods, or the same for all of them? */
    public boolean hasOwnOdds() {
        return !odds().equals(way() == Way.TABLE ? odds.forTables() : odds) || Odds.KEYS.stream().anyMatch(json::has);
    }

    private Odds.About about() {
        return switch (way()) {
            case BOOK -> Odds.About.BOOK;
            case TABLE -> Odds.About.TABLE;
            default -> Odds.About.ITEMS;
        };
    }

    /** Enchantments on what comes out of a loot table: only these goods can say that, the setting for everybody is for kinds of items. */
    public boolean isOnlyOwn() {
        return way() == Way.TABLE && !mods().affixes();
    }

    public void setOwnOdds(boolean own) {
        if (own == hasOwnOdds()) return;
        if (own) {
            if (ownOdds != null) ownOdds.entrySet().forEach(one -> json.add(one.getKey(), one.getValue()));
            else odds().write(json, about(), mods());
        } else {
            ownOdds = new JsonObject();
            for (String key : Odds.KEYS) if (json.has(key)) ownOdds.add(key, json.remove(key));
        }
        refresh();
    }

    /** Are the odds for everybody still as they came with Tradescope or a data pack? */
    public boolean isUsualOdds() {
        return odds.equals(Odds.read(JsonParser.parseString(view.usual()).getAsJsonObject(), mods().usual(), (place, problem) -> {}));
    }

    /** Takes them back to that, for all goods. */
    public void resetOdds() {
        Odds.KEYS.forEach(forAll::remove);
        JsonParser.parseString(view.usual()).getAsJsonObject().entrySet().forEach(one -> forAll.add(one.getKey(), one.getValue()));
        refresh();
        if (!isForAllChanged()) forAll = savedOdds.deepCopy();
    }

    public void change(UnaryOperator<Odds> change) {
        Odds now = change.apply(odds());
        if (now.equals(odds())) return;
        if (isOnlyOwn() && !now.enchanted().equals(odds().enchanted())) setOwnOdds(true);
        if (!hasOwnOdds()) {
            now.write(forAll, about(), mods());
            if (Odds.read(savedOdds, mods().usual(), (place, problem) -> {}).equals(Odds.read(forAll, mods().usual(), (place, problem) -> {}))) forAll = savedOdds.deepCopy();
        } else {
            now.write(json, about(), mods());
            if (Odds.read(saved, way() == Way.TABLE ? odds.forTables() : odds, (place, problem) -> {}).equals(now)) for (String key : Odds.KEYS) { // exactly as before
                json.remove(key);
                if (saved.has(key)) json.add(key, saved.get(key).deepCopy());
            }
        }
        refresh();
    }

    /** The tiers to show, the best one first and the one with the rest at the end. */
    public List<Integer> tiers() {
        if (mods().rarity()) return List.of(7, 6, 5, 4, 3, 2, 1); // everybody knows this order, so nothing changes its place
        Set<Integer> there = new HashSet<>();
        items.forEach(item -> { if (item.on) there.add(item.choice.tier()); });
        Odds odds = odds();
        List<Integer> tiers = new ArrayList<>();
        for (int tier = Odds.MOST_TIERS; tier > 0; tier--) if (tier != odds.rest() && (there.contains(tier) || odds.share(tier).signum() > 0)) tiers.add(tier);
        tiers.add(odds.rest());
        return tiers;
    }

    /** How likely this tier really is: if there is nothing in it, another one gets its share. Zero if there is nothing in it. */
    public Fraction share(int tier) {
        return goods != null && goods.content() instanceof Content.Items items && !items.pot().isEmpty() ? items.pot().shares(goods.odds()).getOrDefault(tier, Fraction.ZERO) : odds().share(tier);
    }

    public boolean isEmpty(int tier) {
        return items.stream().noneMatch(item -> item.on && item.choice.tier() == tier);
    }
}
