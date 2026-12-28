package com.drehverschluss.tradescope.trader;

import java.math.BigInteger;
import java.math.BigDecimal;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.MysteryGoods;
import com.drehverschluss.tradescope.mystery.Thing;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trader.TraderEntry.Goods;
import com.drehverschluss.tradescope.trader.TraderFile.Pick;
import com.drehverschluss.tradescope.trader.TraderFile.Pool;
import com.drehverschluss.tradescope.trade.WantedIcon;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.PropertySet;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;

/**
 * Reads one trader file. Whatever is wrong is reported with its place and what was expected, the entry is left out and the rest
 * counts. Nothing in here ever fails.
 */
public final class TraderFileReader {
    static final int MAX_PRICE = 64;
    private static final int MAX_NUMBER = 1_000_000;
    private static final Set<String> FILE_KEYS = Set.of("trader", "mode", "funds", "sale", "levels", "groups"),
        POOL_KEYS = Set.of("name", "group_chance", "pick", "pick_sells", "pick_buys", "sells", "buys"),
        LEVEL_KEYS = Set.of("name", "group_chance", "pick", "pick_sells", "pick_buys", "sells", "buys", "groups", "max_offers"),
        ENTRY_KEYS = Set.of("id", "item", "tag", "original", "match", "mystery", "with", "count", "components", "price", "extra", "limit", "per_day", "sale", "xp", "price_multiplier", "chance", "types", "except_types", "name", "tooltip", "requires", "requires_text", "icon", "unless", "standing", "only_with"),
        COST_KEYS = Set.of("item", "count", "components");
    static final Map<String, Integer> CHANCES = Map.of("rare", 1, "normal", 4, "often", 12);
    /** Instead of a word. */
    static final int MAX_CHANCE = 1_000_000_000;

    /** The values of an entry that are not in the file: those of the game. */
    record Defaults(int sellsXp, int buysXp, float priceMultiplier) {
        static final int SELLS_LIMIT = 12, BUYS_LIMIT = 16;
        private static final int[] SELLS_XP = {1, 5, 10, 15, 30}, BUYS_XP = {2, 10, 20, 30, 30};

        static Defaults of(ResourceLocation trader, String pool) {
            int level = Traders.hasLevels(trader) && pool.matches("[1-5]") ? Integer.parseInt(pool) : 0;
            // Only prices of villagers ever go up with the demand. For the others it is just a number to be left out.
            return new Defaults(level == 0 ? 1 : SELLS_XP[level - 1], level == 0 ? 1 : BUYS_XP[level - 1], level > 0 || trader.equals(Traders.WANDERING_TRADER) ? 0.05F : 0);
        }

        int xp(boolean buys) {
            return buys ? buysXp : sellsXp;
        }

        static int limit(boolean buys) {
            return buys ? BUYS_LIMIT : SELLS_LIMIT;
        }
    }

    /** Leaves out the entry it happens in. */
    private static final class Wrong extends Exception {
        private final Message message;

        Wrong(String key, String english, Object... args) {
            super(key, null, false, false);
            message = new Message(key, english, args);
        }

        Message message() {
            return message;
        }
    }

    /** The entry belongs to a mod that is not there, or to a group nothing is in. */
    private static final class MissingMod extends Exception {
        private final Message message;

        MissingMod(String namespace) {
            this(namespace, new Message("missing_mod", "belongs to the mod %s, which is not there", namespace));
        }

        MissingMod(String what, Message message) {
            super(what, null, false, false);
            this.message = message;
        }
    }

    private final HolderLookup.Provider registries;
    private final Predicate<ResourceLocation> advancements;
    private final Report report;
    private final String source;
    private final PropertySet properties;
    private final List<Rejected> rejected = new ArrayList<>();
    private boolean damaged;
    /** By level: what is never drawn. */
    private final Map<String, List<TraderEntry>> standing = new LinkedHashMap<>();
    private boolean levels;

    TraderFileReader(String source, HolderLookup.Provider registries, Predicate<ResourceLocation> advancements, Report report) {
        this(source, registries, PropertyFiles.current(), advancements, report);
    }

    TraderFileReader(String source, HolderLookup.Provider registries, PropertySet properties, Predicate<ResourceLocation> advancements, Report report) {
        this.source = source;
        this.properties = properties;
        this.registries = registries;
        this.advancements = advancements;
        this.report = report;
    }

    /** A part of the file that is not used: an entry, a level or a number. */
    record Rejected(JsonElement json, String place, Message message) {}

    /** Everything that was left out, in the order of the file. */
    List<Rejected> rejected() {
        return rejected;
    }

    private void problem(String place, String key, String english, Object... args) {
        report.problem(source, place, new Message(key, english, args));
    }

    private void reject(JsonElement json, String place, String key, String english, Object... args) {
        reject(json, place, new Message(key, english, args));
    }

    private void reject(JsonElement json, String place, Message message) {
        report.problem(source, place, message);
        rejected.add(new Rejected(json, place, message));
    }

    private void skip(JsonElement json, String place, MissingMod missing) {
        report.skipped(source, missing.getMessage());
        rejected.add(new Rejected(json, place, missing.message));
    }

    /** Null if the file is of no use, for example because it is for a mod that is not there. */
    @Nullable
    TraderFile read(JsonElement file) {
        try {
            if (!(file instanceof JsonObject root)) throw new Wrong("no_object", "expected { ... } around everything");
            ResourceLocation trader = id(root, "trader", true);
            if (!Traders.exists(trader)) {
                if (isMissingMod(trader)) throw new MissingMod(trader.getNamespace());
                problem("trader", "unknown_trader", "expected a profession like \"minecraft:farmer\" or an entity like \"minecraft:wandering_trader\", there is no %s", trader);
                return null;
            }
            String mode = text(root, "mode");
            if (mode != null && !mode.equals("replace") && !mode.equals("add")) {
                reject(root.get("mode"), "mode", "mode", "expected \"replace\" or \"add\", found \"%s\"; using \"replace\"", mode);
            }
            levels = Traders.isProfession(trader);
            Map<String, Pool> pools = new LinkedHashMap<>();
            Set<String> ids = new HashSet<>();
            Map<Integer, Integer> funds = funds(root.get("funds"), Traders.hasLevels(trader));
            boolean sales = sale(root, "sale");
            if (Traders.hasLevels(trader)) {
                unknown(root, FILE_KEYS, "", Set.of("groups"), new Message("use_levels", "a profession has \"levels\""));
                JsonObject levels = object(root, "levels");
                if (levels == null && funds.isEmpty() && sales) throw new Wrong("no_levels", "expected \"levels\": { \"1\": { ... } }");
                if (levels != null) for (String level : levels.keySet()) {
                    if (level.matches("[1-5]")) pool(levels, level, "levels." + level, level + "/", Defaults.of(trader, level), true, false, pools, ids);
                    else reject(levels.get(level), "levels." + level, "level", "expected a level from \"1\" to \"5\"");
                }
            } else {
                Set<String> keys = new HashSet<>(FILE_KEYS);
                keys.addAll(POOL_KEYS);
                unknown(root, keys, "", Set.of("levels"), new Message("use_groups", "only professions have levels, use \"groups\" or put \"sells\" and \"buys\" right into the file"));
                JsonObject groups = object(root, "groups");
                if (groups != null) for (String group : groups.keySet()) pool(groups, group, "groups." + group, group + "/", Defaults.of(trader, group), false, false, pools, ids);
                if (root.has("sells") || root.has("buys")) pool(root, null, "", "", Defaults.of(trader, ""), false, false, pools, ids);
            }
            return new TraderFile(source, trader, "add".equals(mode), pools, funds, sales, standing, damaged, root);
        } catch (Wrong e) {
            report.problem(source, "", e.message());
            return null;
        } catch (MissingMod e) {
            report.skipped(source, e.getMessage());
            return null;
        }
    }

    /** True as long as nobody says that there are no sales. */
    private boolean sale(JsonObject json, String place) {
        if (!json.has("sale")) return true;
        if (json.get("sale") instanceof JsonPrimitive value && value.isBoolean()) return value.getAsBoolean();
        reject(json.get("sale"), place, "sale", "expected true or false, found %s", json.get("sale"));
        return true;
    }

    /** One number for everything, or one for each level. Null in a list stands for the usual one. */
    private Map<Integer, Integer> funds(@Nullable JsonElement value, boolean levels) {
        Map<Integer, Integer> funds = new LinkedHashMap<>();
        if (value == null) return funds;
        if (!(value instanceof JsonArray list)) {
            funds(value, "funds", 0, funds);
        } else if (!levels) {
            reject(value, "funds", "funds_one", "expected one whole number, only professions have levels");
        } else {
            for (int i = 0; i < list.size(); i++) {
                if (i >= VillagerData.MAX_VILLAGER_LEVEL) reject(list.get(i), "funds[" + (i + 1) + "]", "funds_levels", "expected at most 5 numbers, one for each level");
                else if (!list.get(i).isJsonNull()) funds(list.get(i), "funds[" + (i + 1) + "]", i + 1, funds);
            }
        }
        return funds;
    }

    private void funds(JsonElement value, String place, int level, Map<Integer, Integer> funds) {
        try {
            funds.put(level, whole(value, 0, MAX_NUMBER));
        } catch (Wrong e) {
            reject(value, place, e.message());
        }
    }

    /**
     * @param name  its key in {@code parent}, null if everything stands right in there
     * @param id    what the ids of its entries begin with
     * @param level of a profession: it can have groups of its own
     * @param limited the level around it leaves some offers out, so a chance always means something
     */
    private void pool(JsonObject parent, @Nullable String name, String place, String id, Defaults defaults, boolean level, boolean limited, Map<String, Pool> pools, Set<String> ids) {
        String prefix = place.isEmpty() ? "" : place + ".";
        JsonObject json = parent;
        if (name != null) {
            if (!(parent.get(name) instanceof JsonObject own)) {
                reject(parent.get(name), place, "pool", "expected { \"sells\": [ ... ], \"buys\": [ ... ] }");
                damaged = true;
                return;
            }
            json = own;
            unknown(json, level ? LEVEL_KEYS : POOL_KEYS, prefix, Set.of(), null);
        }
        // Only the editor shows it. The ids come from the key, so another name never cuts offers off from their entries.
        if (json.has("name") && !(json.get("name") instanceof JsonPrimitive text && text.isString())) reject(json.get("name"), prefix + "name", "group_name", "expected text in quotes, found %s", json.get("name"));
        double chance = 1;
        if (json.has("group_chance")) {
            Double value = json.get("group_chance") instanceof JsonPrimitive number && number.isNumber() ? number.getAsDouble() : null;
            if (value != null && value >= 0 && value <= 1) chance = value;
            else reject(json.get("group_chance"), prefix + "group_chance", "group_chance", "expected a number from 0 to 1, found %s", json.get("group_chance"));
        }
        Pick both = pick(json, "pick", prefix), sellsPick = pick(json, "pick_sells", prefix), buysPick = pick(json, "pick_buys", prefix);
        if (both != null && (sellsPick != null || buysPick != null)) {
            problem(prefix + "pick", "pick_twice", "use either \"pick\" for both lists together or \"pick_sells\" and \"pick_buys\"; \"pick\" is not used");
            both = null;
        }
        Integer most = level ? most(json, prefix) : null;
        limited |= most != null;
        List<TraderEntry> sells = entries(json, false, prefix, id, defaults, both != null || sellsPick != null || limited, ids);
        List<TraderEntry> buys = entries(json, true, prefix, id, defaults, both != null || buysPick != null || limited, ids);
        boolean written = json.get("sells") instanceof JsonArray a && !a.isEmpty() || json.get("buys") instanceof JsonArray b && !b.isEmpty();
        Map<String, Pool> groups = new LinkedHashMap<>();
        if (level && json.has("groups")) {
            if (json.get("groups") instanceof JsonObject more) {
                for (String group : more.keySet()) pool(more, group, prefix + "groups." + group, id + group + "/", defaults, false, limited, groups, ids);
                written |= !more.isEmpty();
            } else {
                reject(json.get("groups"), prefix + "groups", "groups", "expected { \"any name\": { \"sells\": [ ... ] } }");
                damaged = true;
            }
        }
        if (level) {
            List<TraderEntry> always = pool(chance, both, sellsPick, buysPick, sells, buys, groups, most).all().stream().filter(TraderEntry::standing).toList();
            if (!always.isEmpty()) {
                standing.put(name, always);
                sells = drawn(sells);
                buys = drawn(buys);
                groups.replaceAll((group, one) -> new Pool(one.chance(), one.pick(), one.pickSells(), one.pickBuys(), drawn(one.sells()), drawn(one.buys()), one.groups(), one.most()));
                written = false; // also with nothing else in it the level is written as it should be
            }
        }
        // Nothing usable is left: the level keeps its normal offers. Written as empty on purpose it stays empty.
        Pool pool = new Pool(chance, both, sellsPick, buysPick, sells, buys, groups, most);
        if (!written || !pool.all().isEmpty()) pools.put(name == null ? "" : name, pool);
    }

    private static Pool pool(double chance, @Nullable Pick pick, @Nullable Pick sellsPick, @Nullable Pick buysPick, List<TraderEntry> sells, List<TraderEntry> buys, Map<String, Pool> groups, @Nullable Integer most) {
        return new Pool(chance, pick, sellsPick, buysPick, sells, buys, groups, most);
    }

    private static List<TraderEntry> drawn(List<TraderEntry> entries) {
        return entries.stream().filter(entry -> !entry.standing()).toList();
    }

    @Nullable
    private Integer most(JsonObject json, String prefix) {
        if (!json.has("max_offers")) return null;
        try {
            return whole(json.get("max_offers"), 1, MAX_NUMBER);
        } catch (Wrong e) {
            reject(json.get("max_offers"), prefix + "max_offers", e.message());
            return null;
        }
    }

    @Nullable
    private Pick pick(JsonObject json, String key, String prefix) {
        JsonElement value = json.get(key);
        if (value == null) return null;
        try {
            if (value instanceof JsonArray range && range.size() == 2) {
                int from = whole(range.get(0), 0, MAX_NUMBER), to = whole(range.get(1), 0, MAX_NUMBER);
                return new Pick(Math.min(from, to), Math.max(from, to));
            }
            int number = whole(value, 0, MAX_NUMBER);
            return new Pick(number, number);
        } catch (Wrong e) {
            reject(value, prefix + key, "pick", "expected a whole number like 2 or a range like [2, 4], found %s; everything is offered", value);
            return null;
        }
    }

    // ---------------------------------------------------------------- entries

    /** "unless": [ ... ] names other mystery goods. If all of them are there this entry is not needed: the narrower kinds of a mod replace the ones of the game. Null if it counts. */
    @Nullable
    private static String better(JsonObject entry) {
        if (!entry.has("unless") || !MysteryFiles.isKnown()) return null;
        List<JsonElement> names = entry.get("unless") instanceof JsonArray several ? several.asList() : List.of(entry.get("unless"));
        List<String> there = new ArrayList<>();
        for (JsonElement name : names) {
            ResourceLocation id = name instanceof JsonPrimitive text && text.isString() ? ResourceLocation.tryParse(text.getAsString()) : null;
            if (id == null || !MysteryFiles.templates().containsKey(id)) return null;
            there.add(id.toString());
        }
        return there.isEmpty() ? null : String.join(", ", there);
    }

    /** An entry whose id is not settled yet. */
    private record Draft(TraderEntry entry, String place, boolean named, String details) {}

    private List<TraderEntry> entries(JsonObject pool, boolean buys, String prefix, String id, Defaults defaults, boolean drawn, Set<String> ids) {
        String side = buys ? "buys" : "sells";
        JsonElement list = pool.get(side);
        if (list == null) return List.of();
        if (!(list instanceof JsonArray array)) {
            reject(list, prefix + side, "list", "expected a list [ ... ]");
            damaged = true;
            return List.of();
        }
        List<Draft> drafts = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            String place = prefix + side + "[" + (i + 1) + "]";
            try {
                String better = array.get(i) instanceof JsonObject one ? better(one) : null;
                if (better != null) {
                    rejected.add(new Rejected(array.get(i), place, new Message("unless", "not sold, because there is %s", better))); // nothing is wrong with it
                    continue;
                }
                if (!(array.get(i) instanceof JsonObject json)) throw new Wrong("entry", "expected { \"item\": ..., \"price\": ... }, found %s", array.get(i));
                if (json.has("only_with")) {
                    if (!(json.get("only_with") instanceof JsonPrimitive word) || !word.getAsString().equals("coins")) throw new Wrong("only_with", "\"only_with\": expected \"coins\", found %s", json.get("only_with"));
                    if (!Currency.current().hasPurse()) {
                        rejected.add(new Rejected(json, place, new Message("only_with_coins", "not there, because players do not pay with coins"))); // nothing is wrong with it
                        continue;
                    }
                }
                drafts.add(entry(json, buys, place, id + side + "/", defaults, drawn));
            } catch (Wrong e) {
                reject(array.get(i), place, e.message());
                damaged = true;
            } catch (MissingMod e) {
                skip(array.get(i), place, e);
                damaged = true;
            } catch (RuntimeException e) { // data of a mod that does not check its values
                reject(array.get(i), place, "cannot_read", "cannot be read: %s", e);
                damaged = true;
            }
        }
        return settle(drafts, ids);
    }

    /**
     * Entries without an id get one from their level or group, the side and the item. If that is the same for several of them, a
     * check sum of price, count and extra tells them apart. The order in the file never matters.
     */
    private List<TraderEntry> settle(List<Draft> drafts, Set<String> ids) {
        Map<String, Integer> counts = new HashMap<>();
        for (Draft draft : drafts) if (!draft.named()) counts.merge(draft.entry().id(), 1, Integer::sum);
        List<TraderEntry> entries = new ArrayList<>();
        for (Draft draft : drafts) {
            TraderEntry entry = draft.entry();
            String id = entry.id();
            if (draft.named()) {
                if (!ids.add(id)) {
                    reject(entry.raw(), draft.place() + ".id", "same_id", "expected an id of its own, \"%s\" is used twice; the entry is left out", id);
                    damaged = true;
                    continue;
                }
            } else {
                if (counts.get(id) > 1) id += "~" + sum(draft.details());
                String base = id;
                for (int n = 2; !ids.add(id); n++) id = base + "#" + n;
            }
            entries.add(new TraderEntry(id, entry.buys(), entry.goods(), entry.count(), entry.price(), entry.extra(), entry.limit(), entry.xp(), entry.priceMultiplier(), entry.perDay(), entry.sale(), entry.weight(), entry.kinds(),
                entry.name(), entry.tooltip(), entry.requires(), entry.requiresText(), entry.icon(), entry.standing(), entry.raw()));
        }
        return entries;
    }

    private Draft entry(JsonObject json, boolean buys, String place, String idBase, Defaults defaults, boolean drawn) throws Wrong, MissingMod {
        int kinds = (json.has("item") ? 1 : 0) + (json.has("tag") ? 1 : 0) + (json.has("original") ? 1 : 0) + (json.has("match") ? 1 : 0) + (json.has("mystery") ? 1 : 0);
        if (kinds != 1) throw new Wrong("one_kind", "expected exactly one of \"item\", \"tag\", \"original\", \"match\" or \"mystery\"");
        boolean original = json.has("original"), matching = json.has("match"), hidden = json.has("mystery");
        if (json.has("with") && !matching) throw new Wrong("with_needs_match", "\"with\" only works together with \"match\": { \"match\": \"minecraft:bow\", \"with\": { ... } }");
        if (matching && !buys) throw new Wrong("match_sells", "\"match\" is only possible in \"buys\"");
        if (hidden && buys) throw new Wrong("mystery_buys", "\"mystery\" is only possible in \"sells\"");
        if (json.has("icon") && !matching && !hidden) problem(place + ".icon", "icon_without_match", "has no effect without \"match\", the item itself is shown");
        unknown(json, ENTRY_KEYS, place + ".", original ? Set.of("count", "components", "extra") : matching ? Set.of("components", "price_multiplier") : hidden ? Set.of("count", "components", "price_multiplier", "sale") : Set.of(),
            original ? new Message("not_with_original", "not possible together with \"original\"") : hidden ? new Message("not_with_mystery", "not possible together with \"mystery\", it is always one item and its price never changes") : new Message("not_with_match", "not possible together with \"match\", conditions stand in \"with\" and the price is always the same"));

        Goods goods;
        String what;
        int count = 1;
        List<ItemCost> extra = List.of();
        if (original) {
            String key = text(json, "original");
            if (key == null || key.isBlank()) throw new Wrong("original", "expected the name of an original offer, as /tradescope export writes it");
            goods = new Goods.Original(key);
            what = "original:" + key;
        } else {
            count = json.has("count") && !hidden ? whole(json, "count", 1, matching ? 64 : 99) : 1;
            if (hidden) {
                Goods.Hidden mystery = hidden(json, place);
                goods = mystery;
                what = "mystery:" + (mystery.template() != null ? mystery.template() : json.get("mystery") instanceof JsonObject own ? List.of("template", "kind", "enchantments", "loot_table").stream().filter(own::has).findFirst().map(key -> own.get(key).toString().replace("\"", "")).orElse("own") : json.get("mystery").getAsString());
            } else if (matching) {
                Wanted wanted = wanted(json);
                goods = new Goods.Matching(wanted);
                what = "match~" + sum(wanted.text());
            } else if (json.has("tag")) {
                TagKey<Item> tag = tag(json, place, count, buys);
                DataComponentPatch data = components(json);
                goods = new Goods.Tag(tag, data);
                what = "#" + tag.location() + sum(data);
            } else {
                Goods.Single single = item(json);
                limitStack(single, count, "count");
                goods = single;
                what = name(single.item()) + sum(single.data());
            }
            extra = extra(json);
        }

        Fraction price = null;
        MysteryGoods mystery = goods instanceof Goods.Hidden known ? known.goods() : null;
        if (mystery != null && !json.has("price") && extra.isEmpty() && mystery.price() != null) price = Fraction.of(mystery.price());
        if (json.has("price")) price = price(json, buys, original, hidden, goods, place, buys || !extra.isEmpty() ? MAX_PRICE : 2 * MAX_PRICE);
        if (!original && !(hidden && mystery == null)) {
            if (buys && price == null) throw new Wrong("price_buys", "expected \"price\": the emeralds the trader pays, from 1 to %s", MAX_PRICE);
            if (price == null && extra.isEmpty()) throw new Wrong("price_sells", "expected \"price\" in emeralds or \"extra\" for a swap");
            int costs = extra.size() + (buys || price != null ? 1 : 0);
            if (costs > 2) {
                if (buys) throw new Wrong("costs_buys", "too many things to give, an offer of the game has room for two: the wanted item and one \"extra\"");
                throw new Wrong("costs_sells", "too many things to give, an offer of the game has room for two: emeralds and one \"extra\", or two \"extra\" without \"price\"");
            }
        }

        if (hidden && price == null && extra.isEmpty()) price = Fraction.of(1); // a client that does not know the template, it only shows it

        JsonElement chance = json.get("chance");
        Integer weight = weight(chance);
        if (weight == null) {
            problem(place + ".chance", "chance", "expected \"rare\", \"normal\", \"often\" or a whole number from 1 (normal is 4), found %s; using \"normal\"", chance);
            weight = CHANCES.get("normal");
        } else if (chance != null && !drawn) {
            problem(place + ".chance", "chance_no_effect", "has no effect, because nothing is drawn here: \"%s\" is missing", buys ? "pick_buys" : "pick_sells");
        }

        String name = hidden ? null : text(json, "name");
        List<String> lines = new ArrayList<>();
        if (json.get("tooltip") instanceof JsonArray several) for (JsonElement line : several) lines.add(text(line, "tooltip"));
        else if (json.has("tooltip")) lines.add(text(json, "tooltip"));

        ResourceLocation requires = id(json, "requires", false);
        if (requires != null && !advancements.test(requires)) problem(place + ".requires", "no_advancement", "there is no advancement %s; the entry stays locked for everyone", requires);
        String requiresText = text(json, "requires_text");
        if (requiresText != null && requires == null) problem(place + ".requires_text", "requires_text", "has no effect without \"requires\"");

        if (buys && json.has("sale")) problem(place + ".sale", "sale_buys", "has no effect, only what a trader sells can be on sale");

        String id = text(json, "id");
        if (id != null && id.isBlank()) throw new Wrong("empty_id", "\"id\" must not be empty");
        TraderEntry entry = new TraderEntry(id == null ? idBase + what : id, buys, goods, count, price, extra,
            json.has("limit") ? (Integer) whole(json, "limit", 1, MAX_NUMBER) : hidden ? (Integer) (mystery == null ? MysteryGoods.USUAL_LIMIT : mystery.limit()) : original ? null : (Integer) Defaults.limit(buys),
            json.has("xp") ? (Integer) whole(json, "xp", 0, MAX_NUMBER) : original ? null : (Integer) defaults.xp(buys),
            json.has("price_multiplier") ? (Float) decimal(json, "price_multiplier") : original ? null : (Float) defaults.priceMultiplier(),
            json.has("per_day") ? (Integer) whole(json, "per_day", 1, MAX_NUMBER) : null,
            sale(json, place + ".sale"), weight, new VillagerKinds(types(json, "types", place), types(json, "except_types", place)), name, List.copyOf(lines), requires, requiresText, matching && json.has("icon") ? icon(json.get("icon")) : TraderEntry.Icon.USUAL, standing(json, place), json);
        return new Draft(entry, place, id != null, "" + sorted(json.get("count")) + sorted(json.get("price")) + sorted(json.get("extra")));
    }

    private boolean standing(JsonObject json, String place) {
        if (!json.has("standing")) return false;
        boolean yes = json.get("standing") instanceof JsonPrimitive value && value.isBoolean() && value.getAsBoolean();
        if (!yes && !json.get("standing").equals(new JsonPrimitive(false))) reject(json.get("standing"), place + ".standing", "sale", "expected true or false, found %s", json.get("standing"));
        else if (yes && !levels) problem(place + ".standing", "standing", "only works for professions of villagers");
        return yes && levels;
    }

    /**
     * Emeralds, also parts of one. Those only count with coins. Without them the price is rounded in favor of the trader, and what would bring less than an emerald is not there.
     */
    private Fraction price(JsonObject json, boolean buys, boolean original, boolean hidden, Goods goods, String place, int most) throws Wrong {
        boolean coins = Currency.current().hasPurse();
        Fraction price = part(json.get("price"), most);
        if (price == null) price = Fraction.of(whole(json, "price", 1, most));
        boolean small = price.compareTo(Fraction.of(1)) < 0;
        if (goods instanceof Goods.Single single && coins && Currency.current().isMoney(new ItemStack(single.item())) && !buys) throw new Wrong("price_money", "with coins emeralds cannot be sold, only bought");
        if (price.denominator() == 1) {
            if (buys && goods instanceof Goods.Single single && !single.data().isEmpty() && coins && Currency.current().isMoney(new ItemStack(single.item()))) throw new Wrong("price_data", "a price below one emerald, and emeralds themselves, only work for items without own data; use \"match\" and \"with\"");
            return price;
        }
        if (hidden) throw new Wrong("price_mystery", "the price of mystery goods has to be whole emeralds, found %s", json.get("price"));
        if (buys && small) {
            if (original) throw new Wrong("price_original", "a price below one emerald is not possible for an \"original\", write the item instead");
            if (goods instanceof Goods.Single single && !single.data().isEmpty() || goods instanceof Goods.Tag tag && !tag.data().isEmpty()) throw new Wrong("price_data", "a price below one emerald, and emeralds themselves, only work for items without own data; use \"match\" and \"with\"");
            if (!coins) throw new Wrong("price_small", "a price below one emerald only works with coins, found %s", json.get("price"));
        }
        if (!coins) problem(place + ".price", "price_rounded", "prices are whole emeralds without coins, %s counts as %s", json.get("price"), buys ? price.floor() : price.ceil());
        return price;
    }

    /** A number with at most six decimals that is not whole, null for everything else. */
    @Nullable
    private static Fraction part(JsonElement value, int most) {
        if (!(value instanceof JsonPrimitive number) || !number.isNumber()) return null;
        try {
            BigDecimal exact = number.getAsBigDecimal().stripTrailingZeros();
            if (exact.scale() <= 0 || exact.scale() > 6 || exact.signum() <= 0 || exact.compareTo(BigDecimal.valueOf(most)) > 0) return null;
            return new Fraction(exact.unscaledValue().longValueExact(), BigInteger.TEN.pow(exact.scale()).longValueExact());
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
    }

    /** Null if it is neither a word nor a number. */
    @Nullable
    static Integer weight(@Nullable JsonElement chance) {
        if (chance == null) return CHANCES.get("normal");
        if (!(chance instanceof JsonPrimitive value) || !value.isNumber()) return chance instanceof JsonPrimitive word && word.isString() ? CHANCES.get(word.getAsString()) : null;
        double exact = value.getAsDouble();
        return exact == Math.rint(exact) && exact >= 1 && exact <= MAX_CHANCE ? (Integer) (int) exact : null;
    }

    /** One name or a list of them. A type that is not there does no harm: no villager has it. */
    private Set<ResourceLocation> types(JsonObject json, String key, String place) throws Wrong {
        JsonElement written = json.get(key);
        if (written == null) return Set.of();
        Set<ResourceLocation> types = new LinkedHashSet<>();
        for (JsonElement one : written instanceof JsonArray several ? several.asList() : List.of(written)) {
            ResourceLocation type = ResourceLocation.tryParse(text(one, key));
            if (type == null) throw new Wrong("type_name", "\"%s\": expected a type of villager like \"minecraft:desert\", found %s", key, one);
            if (!BuiltInRegistries.VILLAGER_TYPE.containsKey(type) && !isMissingMod(type)) problem(place + "." + key, "no_type", "there is no type of villager %s", type);
            types.add(type);
        }
        return Collections.unmodifiableSet(types);
    }

    // ---------------------------------------------------------------- items

    /** The same picture for somebody who has no file, the usual one if it cannot be read. */
    public static TraderEntry.Icon icon(@Nullable JsonElement json, HolderLookup.Provider registries, PropertySet properties) {
        if (json == null) return TraderEntry.Icon.USUAL;
        try {
            return new TraderFileReader("", registries, properties, id -> true, new Report()).icon(json);
        } catch (Wrong | MissingMod | RuntimeException e) {
            return TraderEntry.Icon.USUAL;
        }
    }

    private TraderEntry.Icon icon(JsonElement json) throws Wrong, MissingMod {
        if (!(json instanceof JsonObject icon) || !Set.of("item", "components", "style").containsAll(icon.keySet())) throw new Wrong("icon", "\"icon\": expected { \"item\": \"minecraft:bow\", \"style\": \"cycling\", \"fixed\" or \"veiled\" }, found %s", json);
        String word = text(icon, "style");
        WantedIcon.Style style = word == null ? null : java.util.Arrays.stream(WantedIcon.Style.values()).filter(one -> one.key().equals(word)).findFirst().orElseThrow(() -> new Wrong("icon", "\"icon\": expected { \"item\": \"minecraft:bow\", \"style\": \"cycling\", \"fixed\" or \"veiled\" }, found %s", json));
        if (!icon.has("item")) return new TraderEntry.Icon(ItemStack.EMPTY, style);
        Goods.Single single = item(icon);
        return new TraderEntry.Icon(new ItemStack(single.item(), 1, single.data()), style);
    }

    private Wanted wanted(JsonObject json) throws Wrong, MissingMod {
        try {
            return Wanted.read(json, properties);
        } catch (WantedException e) {
            if (e.missing() != null) throw new MissingMod(e.missing(), new Message(e.key(), e.english(), e.args()));
            throw new Wrong(e.key(), e.english(), e.args());
        }
    }

    /** Mystery goods: a template, a kind of items, or all of it written down right here. What is sold looks as the entry says. */
    private Goods.Hidden hidden(JsonObject json, String place) throws Wrong, MissingMod {
        JsonElement written = json.get("mystery");
        ResourceLocation template = null;
        JsonObject content = new JsonObject();
        if (written instanceof JsonObject own) content = own;
        else {
            String text = text(json, "mystery");
            content.addProperty(text.startsWith("#") ? "kind" : "template", text);
            if (!text.startsWith("#")) template = ResourceLocation.tryParse(text);
        }
        List<String> lines = new ArrayList<>();
        if (json.has("tooltip")) for (JsonElement line : json.get("tooltip") instanceof JsonArray several ? several.asList() : List.of(json.get("tooltip"))) lines.add(text(line, "tooltip"));
        String name = text(json, "name");
        Thing picture = null;
        if (json.has("icon")) {
            JsonObject icon = new JsonObject();
            if (json.get("icon") instanceof JsonObject own) icon = own;
            else icon.add("item", json.get("icon"));
            Goods.Single single = item(icon);
            picture = new Thing(single.item(), 1, single.data());
        }
        if (!MysteryFiles.isKnown()) return new Goods.Hidden(template, null);
        try {
            return new Goods.Hidden(template, MysteryFiles.read(content, registries, (where, problem) -> problem(place + ".mystery." + where, "mystery", "%s", problem)).shownAs(name, picture, lines));
        } catch (MysteryGoods.Refused e) {
            if (e.mod != null) throw new MissingMod(e.mod);
            throw new Wrong("at", "\"%s\": %s", "mystery", e.getMessage());
        }
    }

    private Goods.Single item(JsonObject json) throws Wrong, MissingMod {
        String text = text(json, "item");
        if (text == null) throw new Wrong("item", "expected \"item\": \"minecraft:bread\"");
        int bracket = text.indexOf('[');
        String name = bracket < 0 ? text : text.substring(0, bracket);
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null) throw new Wrong("item_name", "\"item\": expected a name like \"minecraft:bread\", found \"%s\"", name);
        if (!BuiltInRegistries.ITEM.containsKey(id)) {
            if (isMissingMod(id)) throw new MissingMod(id.getNamespace());
            throw new Wrong("no_item", "\"item\": there is no item %s", id);
        }
        Holder<Item> item = BuiltInRegistries.ITEM.getHolder(id).orElseThrow();
        if (item.value() == Items.AIR) throw new Wrong("air", "\"item\": air cannot be traded");
        if (bracket < 0) return new Goods.Single(item, checked(item, components(json)));
        if (json.has("components")) throw new Wrong("components_twice", "use either \"components\" or [ ... ] behind the item, not both");
        try {
            StringReader reader = new StringReader(text);
            DataComponentPatch data = new ItemParser(registries).parse(reader).components();
            if (reader.canRead()) throw new Wrong("item_rest", "\"item\": unexpected \"%s\" at the end", reader.getRemaining());
            return new Goods.Single(item, data);
        } catch (CommandSyntaxException e) {
            throw new Wrong("at", "\"%s\": %s", "item", e.getMessage());
        }
    }

    private static DataComponentPatch checked(Holder<Item> item, DataComponentPatch data) throws Wrong {
        DataResult<?> valid = ItemStack.validateComponents(new ItemStack(item, 1, data).getComponents());
        if (valid.isError()) throw new Wrong("at", "\"%s\": %s", "components", valid.error().orElseThrow().message());
        return data;
    }

    private DataComponentPatch components(JsonObject json) throws Wrong {
        if (!json.has("components")) return DataComponentPatch.EMPTY;
        DataResult<DataComponentPatch> data = DataComponentPatch.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE), json.get("components"));
        return data.result().orElseThrow(() -> new Wrong("at", "\"%s\": %s", "components", data.error().orElseThrow().message()));
    }

    private static String name(Holder<Item> item) {
        return "" + BuiltInRegistries.ITEM.getKey(item.value());
    }

    private static void limitStack(Goods.Single single, int count, String key) throws Wrong {
        int most = new ItemStack(single.item(), 1, single.data()).getMaxStackSize();
        if (count > most) throw new Wrong("stack", "\"%s\": expected a whole number from 1 to %s, more of %s do not fit into one slot", key, most, name(single.item()));
    }

    private TagKey<Item> tag(JsonObject json, String place, int count, boolean buys) throws Wrong, MissingMod {
        String text = text(json, "tag");
        ResourceLocation id = text == null ? null : ResourceLocation.tryParse(text.startsWith("#") ? text.substring(1) : text);
        if (id == null) throw new Wrong("tag_name", "\"tag\": expected a name like \"c:crops\", found %s", json.get("tag"));
        TagKey<Item> tag = TagKey.create(Registries.ITEM, id);
        long all = BuiltInRegistries.ITEM.getTag(tag).map(items -> items.stream().count()).orElse(0L);
        if (all == 0) {
            if (!id.getNamespace().equals("c") && isMissingMod(id)) throw new MissingMod(id.getNamespace());
            throw new Wrong("no_tag", "\"tag\": there is no item tag %s, or it is empty", id);
        }
        int fitting = TraderEntry.items(tag, count).size();
        if (fitting == 0) throw new Wrong("tag_count", "\"count\": no item of the tag %s stacks up to %s", id, count);
        if (buys && fitting > TraderEntry.MAX_TAG_ITEMS) {
            problem(place + ".tag", "tag_large", "the tag %s has %s items, only the first %s are bought; use a smaller tag", id, fitting, TraderEntry.MAX_TAG_ITEMS);
        }
        if (fitting < all) problem(place + ".count", "tag_left_out", "%s items of the tag %s are left out, they do not stack up to %s", all - fitting, id, count);
        return tag;
    }

    private List<ItemCost> extra(JsonObject json) throws Wrong, MissingMod {
        JsonElement extra = json.get("extra");
        if (extra == null) return List.of();
        List<ItemCost> costs = new ArrayList<>();
        for (JsonElement one : extra instanceof JsonArray several ? several.asList() : List.of(extra)) {
            JsonObject cost;
            if (one instanceof JsonObject object) cost = object;
            else if (one instanceof JsonPrimitive name && name.isString()) {
                cost = new JsonObject();
                cost.add("item", name);
            } else throw new Wrong("extra", "\"extra\": expected { \"item\": \"minecraft:gold_ingot\", \"count\": 2 }, found %s", one);
            if (cost.has("match")) throw new Wrong("extra_match", "\"extra\": conditions are only possible for what a trader buys, here it has to be a single item");
            for (String key : cost.keySet()) if (!COST_KEYS.contains(key)) throw new Wrong("extra_key", "\"extra\": only \"item\", \"count\" and \"components\" are possible, found \"%s\"", key);
            Goods.Single single = item(cost);
            int count = cost.has("count") ? whole(cost, "count", 1, 99) : 1;
            limitStack(single, count, "extra.count");
            costs.add(TraderEntry.cost(single.item(), count, single.data()));
        }
        return costs;
    }

    static boolean isMissingMod(ResourceLocation id) {
        return !id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) && !Services.PLATFORM.isModLoaded(id.getNamespace());
    }

    // ---------------------------------------------------------------- values

    /** Reports settings that mean nothing here. They stay in the file, a newer version may know them. */
    private void unknown(JsonObject json, Set<String> known, String prefix, Set<String> wrongHere, @Nullable Message why) {
        for (String key : new TreeSet<>(json.keySet())) {
            if (wrongHere.contains(key)) problem(prefix + key, "not_used", "not used: %s", why);
            else if (!known.contains(key)) problem(prefix + key, "unknown", "unknown setting, not used");
        }
    }

    @Nullable
    private static JsonObject object(JsonObject json, String key) throws Wrong {
        JsonElement value = json.get(key);
        if (value == null || value instanceof JsonObject) return (JsonObject) value;
        throw new Wrong("object", "\"%s\": expected { ... }", key);
    }

    @Nullable
    private static String text(JsonObject json, String key) throws Wrong {
        return json.has(key) ? text(json.get(key), key) : null;
    }

    private static String text(JsonElement value, String key) throws Wrong {
        if (value instanceof JsonPrimitive text && text.isString()) return text.getAsString();
        throw new Wrong("text", "\"%s\": expected text in quotes, found %s", key, value);
    }

    @Nullable
    private static ResourceLocation id(JsonObject json, String key, boolean needed) throws Wrong {
        String text = text(json, key);
        if (text == null && !needed) return null;
        ResourceLocation id = text == null ? null : ResourceLocation.tryParse(text);
        String example = key.equals("trader") ? "farmer" : "nether/root";
        if (text == null) throw new Wrong("name", "\"%s\": expected a name like \"minecraft:%s\"", key, example);
        if (id == null) throw new Wrong("name_found", "\"%s\": expected a name like \"minecraft:%s\", found \"%s\"", key, example, text);
        return id;
    }

    private static int whole(JsonObject json, String key, int min, int max) throws Wrong {
        try {
            return whole(json.get(key), min, max);
        } catch (Wrong e) {
            throw new Wrong("at", "\"%s\": %s", key, e.message());
        }
    }

    private static int whole(JsonElement value, int min, int max) throws Wrong {
        if (value instanceof JsonPrimitive number && number.isNumber()) {
            double exact = number.getAsDouble();
            if (exact == Math.rint(exact) && exact >= min && exact <= max) return (int) exact;
        }
        throw new Wrong("whole", "expected a whole number from %s to %s, found %s", min, max, value);
    }

    private static float decimal(JsonObject json, String key) throws Wrong {
        if (json.get(key) instanceof JsonPrimitive number && number.isNumber() && number.getAsFloat() >= 0 && number.getAsFloat() <= 100) return number.getAsFloat();
        throw new Wrong("decimal", "\"%s\": expected a number from 0 to 100, found %s", key, json.get(key));
    }

    // ---------------------------------------------------------------- ids

    private String sum(DataComponentPatch data) {
        if (data.isEmpty()) return "";
        return "~" + DataComponentPatch.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), data).result().map(json -> sum("" + sorted(json))).orElse("?");
    }

    @Nullable
    private static JsonElement sorted(@Nullable JsonElement json) {
        return json == null ? null : Wanted.sorted(json);
    }

    static String sum(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8)), 0, 4);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
