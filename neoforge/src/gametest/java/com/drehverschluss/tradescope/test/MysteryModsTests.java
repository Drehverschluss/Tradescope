package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.MysteryTests.AFFIXES;
import static com.drehverschluss.tradescope.test.MysteryTests.RARITY;
import static com.drehverschluss.tradescope.test.MysteryTests.goods;
import static com.drehverschluss.tradescope.test.MysteryTests.isLucky;
import static com.drehverschluss.tradescope.test.MysteryTests.own;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.api.MysteryRevealEvent;
import com.drehverschluss.tradescope.client.editor.MysteryDraft;
import com.drehverschluss.tradescope.client.editor.MysteryDraft.Kind;
import com.drehverschluss.tradescope.client.editor.MysteryDraft.Way;
import com.drehverschluss.tradescope.mystery.Find;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryDice;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.MysteryGoods;
import com.drehverschluss.tradescope.mystery.MysteryGoods.Content;
import com.drehverschluss.tradescope.mystery.MysterySource;
import com.drehverschluss.tradescope.mystery.Odds;
import com.drehverschluss.tradescope.mystery.Pot;
import com.drehverschluss.tradescope.mystery.Reveals;
import com.drehverschluss.tradescope.mystery.Thing;
import com.drehverschluss.tradescope.network.MysteryAnswer;
import com.drehverschluss.tradescope.network.MysteryNews;
import com.drehverschluss.tradescope.network.MysteryRequest;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Fraction;
import com.google.common.hash.Hasher;
import com.google.common.hash.Hashing;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;

/** Mystery goods together with RarityCore, Apotheosis, the RPG Series and FTB Filter System, and without any of them exactly as they were before. */
final class MysteryModsTests {
    /** What the dice of phase 9d gave, made with that very code: 1500 finds of each kind with all of their data, and what the closed items look like. */
    private static final Map<String, String> BEFORE = Map.of("armor", "a7cea5fd14e5ed5692f52cb2", "book", "441eac310d0c2be8415b9c24", "ranged", "3919b10b85a30a0aa0d8683a", "shelf", "f8694ab9fc00acebc058eaef", "tool", "c7a9b69627e57ddbcc9abaf8",
        "weapon", "afcba03eae61b52ab5f82320");

    /** Kinds of the RPG Series and the tags their items have to have. */
    private static final Map<String, List<String>> TYPES = Map.of("one_handed", List.of("weapon_type/sword", "weapon_type/dagger", "weapon_type/mace", "weapon_type/sickle", "forcemaster_rpg:knuckles", "berserker_rpg:berserker_axes"),
        "two_handed", List.of("weapon_type/claymore", "weapon_type/double_axe", "weapon_type/glaive", "weapon_type/hammer", "weapon_type/spear"), "ranged", List.of("weapon_type/long_bow", "weapon_type/short_bow", "weapon_type/rapid_crossbow", "weapon_type/heavy_crossbow"),
        "staff", List.of("weapon_type/damage_staff", "weapon_type/healing_staff", "weapon_type/damage_wand", "weapon_type/healing_wand"), "shield", List.of("weapon_type/shield"), "magic_armor", List.of("armor_type/magic"), "melee_armor", List.of("armor_type/melee"),
        "archery_armor", List.of("armor_type/archery"), "jewelry", List.of("jewelry:rings", "jewelry:necklaces"));
    private static final List<String> WORLD_TIERS = List.of("HAVEN", "FRONTIER", "ASCENT", "SUMMIT", "PINNACLE");

    private MysteryModsTests() {}

    static void register() {
        add("mystery33_without_mods_as_before", MysteryModsTests::asBefore);
        add("mystery34_missing_levels", MysteryModsTests::missingLevels);
        TestList.addWith("raritycore", "mystery34_levels", with(MysteryModsTests::levels));
        TestList.addWith("raritycore", "mystery34_ten_million", with(MysteryModsTests::tenMillion));
        TestList.addWith("raritycore", "mystery34_levels_in_the_window", with(MysteryModsTests::levelsInTheWindow));
        TestList.addWith("raritycore", "mystery34_other_levels_at_any_time", with(MysteryModsTests::otherLevels));
        TestList.addWith("raritycore", "mystery34_news_of_the_best_two", with(MysteryModsTests::news));
        TestList.addWith("apotheosis", "mystery35_affixes_by_world_tier", with(MysteryModsTests::worldTiers));
        TestList.addWith("apotheosis", "mystery35_same_dice_same_affixes", with(MysteryModsTests::sameAffixes));
        TestList.addWith("apotheosis", "mystery35_mark_stays", with(MysteryModsTests::markStays));
        add("mystery36_kinds_of_mods", MysteryModsTests::kinds);
        add("mystery36_every_find_is_right", MysteryModsTests::rightFinds);
        add("mystery37_mod_goes_and_comes_back", MysteryModsTests::goesAndComes);
        add("mystery38_filter_as_a_list", MysteryModsTests::filterList);
        TestList.addWith("ftbfiltersystem", "mystery38_filter", with(MysteryModsTests::filter));
        add("mystery39_event", MysteryModsTests::event);
        TestList.addWith("kubejs", "mystery39_script_of_the_docs", with(MysteryModsTests::script));
    }

    private static Consumer<Scene> with(Consumer<Scene> test) {
        return scene -> {
            try {
                Reveals.clear();
                com.drehverschluss.tradescope.server.Brake.clear();
                test.accept(scene);
            } finally {
                Files.clear(scene);
                own(scene, Map.of());
            }
        };
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, with(test));
    }

    // ---------------------------------------------------------------- without any of them

    /** Components of an item have another order after every start. */
    static JsonElement sorted(JsonElement json) {
        if (json instanceof JsonArray list) {
            JsonArray sorted = new JsonArray();
            list.forEach(one -> sorted.add(sorted(one)));
            return sorted;
        }
        if (!(json instanceof JsonObject object)) return json;
        JsonObject sorted = new JsonObject();
        object.keySet().stream().sorted().forEach(key -> sorted.add(key, sorted(object.get(key))));
        return sorted;
    }

    private static void asBefore(Scene scene) {
        if (ModList.get().getMods().stream().anyMatch(mod -> !List.of("minecraft", "neoforge", "tradescope", "tradescope_tests").contains(mod.getModId()))) return;
        var ops = scene.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        Map<String, String> now = new TreeMap<>();
        for (String kind : MysteryTests.KINDS) {
            Hasher all = Hashing.sha256().newHasher();
            for (int i = 0; i < 1500; i++) {
                RandomSource random = MysteryDice.of(20261228L, new UUID(7, 9), "tradescope:" + kind, i);
                Find find = MysteryDice.open(MysteryFiles.find("tradescope:" + kind), random, scene.level, null);
                // The mark was a component of its own then. Nothing else may be different.
                ItemStack then = Mystery.unmarked(find.stack());
                if (isLucky(find.stack())) then.set(Mystery.LUCKY, net.minecraft.util.Unit.INSTANCE);
                all.putString(sorted(ItemStack.CODEC.encodeStart(ops, then).getOrThrow()) + " " + find.drawn() + " " + find.tier() + " " + find.isNews() + " " + find.grade() + " " + random.nextLong() + "\n", StandardCharsets.UTF_8);
            }
            now.put(kind, all.hash().toString().substring(0, 24));
        }
        StringBuilder shelf = new StringBuilder(MysteryFiles.odds().share(1) + " " + MysteryFiles.odds().share(2) + " " + MysteryFiles.odds().share(3) + " " + MysteryFiles.odds().share(4) + " " + MysteryFiles.odds().share(5) + " " + MysteryFiles.odds().enchanted());
        MysteryFiles.templates().forEach((id, goods) -> { if (!id.getPath().equals("treasure")) shelf.append('\n').append(id).append(' ').append(goods.price()).append(' ').append(goods.limit()).append(' ').append(sorted(ItemStack.CODEC.encodeStart(ops, goods.closed(id.toString(), List.of())).getOrThrow())); }); // the treasure is new in phase 9f
        now.put("shelf", Hashing.sha256().hashString(shelf, StandardCharsets.UTF_8).toString().substring(0, 24));
        TestMod.LOG.info("[INFO] as before: {}", now);
        Scene.same(now.toString(), new TreeMap<>(BEFORE).toString(), "the dice of phase 9d");
    }

    // ---------------------------------------------------------------- RarityCore

    private static int level(ItemStack stack) {
        return (int) Mods.call(Mods.type("org.yanbwe.raritycore.api.RarityCoreAPI"), "getRarity", stack);
    }

    private static List<Pot.Choice> all(MysteryGoods goods) {
        return goods.content() instanceof Content.Items items ? items.pot().tiers().values().stream().flatMap(List::stream).toList() : List.of();
    }

    /** All 127 pots there can be, with and without RarityCore. What a missing level does to the others is worked out once more here. */
    private static void missingLevels(Scene scene) {
        Odds odds = Odds.USUAL_RARITY;
        same(java.util.stream.IntStream.rangeClosed(1, 7).mapToObj(tier -> odds.share(tier).toString()).collect(Collectors.joining(" ")), "" + Fraction.of(1).minus(new Fraction(28 + 12 + 4, 100)).minus(new Fraction(1, 250)).minus(new Fraction(1, 800)).minus(new Fraction(1, 4000)) + " 7/25 3/25 1/25 1/250 1/800 1/4000", "chances with RarityCore");
        for (int there = 1; there < 128; there++) {
            Map<Integer, List<Pot.Choice>> tiers = new TreeMap<>();
            for (int tier = 1; tier <= 7; tier++) if ((there >> tier - 1 & 1) == 1) tiers.put(tier, List.of(new Pot.Choice(Thing.of(new ItemStack(Items.IRON_SWORD)), tier, false)));
            for (boolean guarded : List.of(false, true)) {
                Pot pot = new Pot(tiers, guarded);
                Map<Integer, Fraction> shares = pot.shares(odds);
                same(shares.values().stream().reduce(Fraction.ZERO, Fraction::plus), Fraction.of(1), "all of " + tiers.keySet());
                check(tiers.keySet().containsAll(shares.keySet()), "a level that is not there: " + tiers.keySet());
                boolean ordinary = tiers.keySet().stream().anyMatch(tier -> tier < 6);
                for (int tier = 1; tier <= 7; tier++) {
                    if (tiers.containsKey(tier)) same(pot.instead(tier), tier, "itself");
                    if (guarded && ordinary && tier > 5) same(shares.getOrDefault(tier, Fraction.ZERO), tiers.containsKey(tier) ? odds.share(tier) : Fraction.ZERO, "level " + tier + " of " + tiers.keySet() + " is not more likely");
                    if (guarded && ordinary && tier > 5 && !tiers.containsKey(tier)) same(pot.instead(tier), tiers.keySet().stream().filter(one -> one < 6).max(Integer::compare).orElseThrow(), "down");
                    int lower = tier;
                    while (lower > 0 && !tiers.containsKey(lower)) lower--;
                    if (tier < 6 && lower > 0) same(pot.instead(tier), lower, "the next lower one");
                }
            }
        }
    }

    private static void levels(Scene scene) {
        MysteryFiles.templates().forEach((id, goods) -> {
            if (!(goods.content() instanceof Content.Items items)) return;
            for (Pot.Choice choice : all(goods)) same(choice.tier(), level(choice.thing().stack()), id + ": " + choice.thing().item().getRegisteredName());
            Map<Integer, Integer> count = new TreeMap<>();
            items.pot().tiers().forEach((tier, choices) -> count.put(tier, choices.size()));
            TestMod.LOG.info("[INFO] {}: items by level {}", id, count);
        });
        // A tier written in a file does not count, and what a pack has set for everybody stays. New lines are at 0 then.
        same(own(scene, Map.of("mystery.json", "{'chances':{'2':'rest','3':45,'4':8,'5':'1:1000'},'enchanted':20}", "mystery/mine.json", "{'add':[{'item':'minecraft:diamond_sword','tier':7},{'item':'minecraft:stone_sword','tier':6}]}")), List.of(), "problems");
        for (Pot.Choice choice : all(MysteryFiles.find("config:mine"))) same(choice.tier(), level(choice.thing().stack()), "a tier of its own");
        Odds odds = MysteryFiles.odds();
        same(odds.share(6) + " " + odds.share(7) + " " + odds.share(1) + " " + odds.share(5) + " " + odds.enchanted() + " " + odds.affixes(), "0 0 0 1/1000 1/5 3/10", "chances somebody has set");
        same(own(scene, Map.of("mystery.json", "{'affixes':55}")), List.of(), "problems");
        same(MysteryFiles.odds().share(7) + " " + MysteryFiles.odds().affixes(), "1/4000 11/20", "only the affixes were set");
    }

    private static void tenMillion(Scene scene) {
        int rolls = 10_000_000;
        RandomSource random = MysteryDice.of(99, new UUID(3, 4), "levels", 0);
        long[] drawn = new long[8];
        for (int i = 0; i < rolls; i++) drawn[Odds.USUAL_RARITY.drawTier(random)]++;
        for (int tier = 1; tier <= 7; tier++) MysteryTests.near("ten million, level " + tier, drawn[tier], Odds.USUAL_RARITY.share(tier), rolls);
        MysteryFiles.templates().forEach((id, goods) -> {
            if (!(goods.content() instanceof Content.Items items)) return;
            Map<Integer, Long> really = new TreeMap<>();
            long[] own = drawn;
            if (goods.odds().share(7).compareTo(Odds.USUAL_RARITY.share(7)) != 0) { // the treasure has chances of its own
                own = new long[8];
                for (int i = 0; i < rolls; i++) own[goods.odds().drawTier(random)]++;
            }
            for (int tier = 1; tier <= 7; tier++) really.merge(items.pot().instead(tier), own[tier], Long::sum);
            Map<Integer, Fraction> shares = items.pot().shares(goods.odds());
            for (int tier : List.of(6, 7)) if (shares.containsKey(tier)) MysteryTests.near(id + ", level " + tier, really.get(tier), shares.get(tier), rolls);
        });
    }

    private static MysteryDraft open(Scene scene, Bot bot, String id) {
        return new MysteryDraft(bot.mystery(MysteryRequest.open(id)).view().orElseThrow(), scene.level.registryAccess());
    }

    private static Bot creative(Scene scene) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        bot.player().setGameMode(GameType.CREATIVE);
        bot.read();
        return bot;
    }

    private static MysteryAnswer save(Bot bot, MysteryDraft draft) {
        return bot.mystery(new MysteryRequest(MysteryRequest.Action.SAVE, draft.view.id(), false, "", draft.json().toString(), draft.oddsText(), draft.base()));
    }

    private static void levelsInTheWindow(Scene scene) {
        Bot bot = creative(scene);
        MysteryDraft draft = open(scene, bot, "tradescope:weapon");
        check(draft.mods().rarity() && draft.mods().affixes() == AFFIXES, "mods: " + draft.mods());
        same(draft.tiers().toString(), "[7, 6, 5, 4, 3, 2, 1]", "always all seven in their order");
        check(draft.isUsualOdds() && !draft.isChanged(), "as it came");
        draft.items().forEach(item -> same(item.choice().tier(), level(item.choice().thing().stack()), "level of " + item.choice().thing().item().getRegisteredName()));
        draft.change(odds -> odds.with(7, new Fraction(1, 2000)));
        draft.change(odds -> AFFIXES ? odds.withAffixes(new Fraction(40, 100)) : odds.withEnchanted(new Fraction(40, 100)));
        same(save(bot, draft).kind(), MysteryAnswer.Kind.SAVED, "saved");
        same(MysteryFiles.odds().share(7) + " " + MysteryFiles.odds().share(6), "1/2000 1/800", "for all");
        same((AFFIXES ? MysteryFiles.odds().affixes() : MysteryFiles.odds().enchanted()) + " " + (AFFIXES ? MysteryFiles.odds().enchanted() : MysteryFiles.odds().affixes()), AFFIXES ? "2/5 1/2" : "2/5 3/10", "only the one that counts");
        check(Files.all().get("mystery.json").contains(AFFIXES ? "affixes" : "enchanted") && !Files.all().get("mystery.json").contains(AFFIXES ? "enchanted" : "affixes"), "file: " + Files.all().get("mystery.json"));
    }

    /** A pack or a command changes the level of an item while the server is running. */
    private static void otherLevels(Scene scene) {
        for (int i = 0; i < 400; i++) MysteryFiles.tick(scene.level.getServer()); // RarityCore needs a moment after the start
        for (int round = 0; round < 20; round++) MysteryFiles.templates().forEach((id, goods) -> all(goods).forEach(choice -> {
            int now = level(choice.thing().stack());
            if (now != choice.tier()) Scene.fail(id + ": " + choice.thing().item().getRegisteredName() + " is " + now + " and was " + choice.tier());
        }));
        Object api = Mods.type("org.yanbwe.raritycore.api.RarityCoreAPI");
        own(scene, Map.of("mystery/mine.json", "{'add':['minecraft:shears','minecraft:brush'],'chances':{'1':'rest'}}"));
        int before = level(new ItemStack(Items.BRUSH)), version = MysteryFiles.version();
        Mods.call(api, "registerRarity", Items.SHEARS, before, false);
        Mods.call(api, "invalidateItem", new ItemStack(Items.SHEARS));
        same(all(MysteryFiles.find("config:mine")).stream().map(Pot.Choice::tier).distinct().count(), 1L, "the same level");
        try {
            Mods.call(api, "registerRarity", Items.SHEARS, 7, false);
            Mods.call(api, "invalidateItem", new ItemStack(Items.SHEARS));
            same(level(new ItemStack(Items.SHEARS)), 7, "RarityCore has another level now");
            // At once, before the server has noticed anything: nobody gets something of another level than the one that was drawn.
            RandomSource random = MysteryDice.of(5, new UUID(1, 1), "x", 0);
            for (int i = 0; i < 300; i++) {
                Find find = MysteryDice.open(MysteryFiles.find("config:mine"), random, scene.level, null);
                check(find.stack().is(Items.BRUSH) && find.tier() == before, "found " + find.stack() + " on level " + find.tier());
            }
            // A player waits for one moment, then everything is new.
            Bot bot = scene.bot();
            bot.player().getInventory().clearContent();
            bot.set(4, MysteryFiles.find("config:mine").closed("config:mine", List.of()));
            Reveals.tick(bot.player());
            check(Mystery.isMystery(bot.item(4)), "still closed");
            MysteryFiles.tick(scene.level.getServer());
            check(MysteryFiles.version() != version && ((Content.Items) MysteryFiles.find("config:mine").content()).pot().tiers().containsKey(7), "read again");
            Reveals.tick(bot.player());
            check(isLucky(bot.item(4)) && bot.item(4).is(Items.BRUSH), "opened: " + bot.item(4));
            // And without anybody who opens something.
            Mods.call(api, "registerRarity", Items.SHEARS, 3, false);
            Mods.call(api, "invalidateItem", new ItemStack(Items.SHEARS));
            int now = MysteryFiles.version();
            for (int i = 0; i < 400 && MysteryFiles.version() == now; i++) MysteryFiles.tick(scene.level.getServer());
            check(((Content.Items) MysteryFiles.find("config:mine").content()).pot().tiers().containsKey(3), "noticed by itself: " + ((Content.Items) MysteryFiles.find("config:mine").content()).pot().tiers().keySet() + ", RarityCore says " + level(new ItemStack(Items.SHEARS)) + ", " + now + " and " + MysteryFiles.version());
            now = MysteryFiles.version();
            for (int i = 0; i < 400; i++) MysteryFiles.tick(scene.level.getServer());
            same(MysteryFiles.version(), now, "and then it is quiet");
        } finally {
            Mods.call(api, "registerRarity", Items.SHEARS, before, false);
            Mods.call(api, "invalidateItem", new ItemStack(Items.SHEARS));
        }
    }

    private static void news(Scene scene) {
        own(scene, Map.of("mystery/low.json", "{'template':'tradescope:weapon','chances':{'5':'rest'}}"));
        Bot alone = MysteryTests.rich(scene), other = MysteryTests.rich(scene);
        List<MysteryNews> heard = new ArrayList<>();
        other.wire = packet -> { if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof MysteryNews now) heard.add(now); };
        for (int i = 0; i < 5; i++) MysteryTests.find(alone, "config:low");
        other.read();
        same(heard.size(), 0, "nothing below mythical");
        Item mythical = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR && item.getDefaultMaxStackSize() == 1 && !MysteryFiles.SERVER.isNever(new ItemStack(item)) && level(new ItemStack(item)) == 6).findFirst().orElse(null), unique = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR && item.getDefaultMaxStackSize() == 1 && !MysteryFiles.SERVER.isNever(new ItemStack(item)) && level(new ItemStack(item)) == 7).findFirst().orElse(null);
        TestMod.LOG.info("[INFO] news with {} and {}", mythical, unique);
        if (mythical == null || unique == null) return; // only the settings of a pack have them
        for (Item item : List.of(mythical, unique)) {
            int level = level(new ItemStack(item));
            own(scene, Map.of("mystery/high.json", "{'add':['" + BuiltInRegistries.ITEM.getKey(item) + "','minecraft:stone_sword'],'chances':{'" + level + "':'rest'}}", "mystery/only.json", "{'add':'" + BuiltInRegistries.ITEM.getKey(item) + "','chances':{'2':'rest'}}"));
            heard.clear();
            ItemStack found = MysteryTests.find(alone, "config:high");
            other.read();
            check(found.is(item) && heard.size() == 1 && ItemStack.matches(heard.getFirst().item(), found), "everybody hears about " + item + ": " + heard);
            check(!heard.getFirst().line().getString().matches(".*(1:\\d|%).*"), "never how likely it was: " + heard.getFirst().line().getString());
            MysteryTests.find(alone, "config:only");
            other.read();
            same(heard.size(), 1, "not if there is nothing else in it");
        }
    }

    // ---------------------------------------------------------------- Apotheosis

    static void tier(ServerPlayer player, String tier) {
        Object now = Mods.call(Mods.type("dev.shadowsoffire.apotheosis.tiers.WorldTier"), "valueOf", tier);
        Mods.call(Mods.type("dev.shadowsoffire.apotheosis.tiers.WorldTier"), "setTier", player, now);
    }

    private static String rarity(ItemStack stack) {
        return Mods.call(Mods.call(Mods.type("dev.shadowsoffire.apotheosis.affix.AffixHelper"), "getRarity", stack), "getId").toString();
    }

    /** The weights of Apotheosis itself. */
    private static Map<String, Integer> weights(ServerPlayer player, float luck) {
        Map<String, Integer> weights = new TreeMap<>();
        Object registry = Mods.get(Mods.type("dev.shadowsoffire.apotheosis.loot.RarityRegistry"), "INSTANCE"), tier = Mods.call(Mods.type("dev.shadowsoffire.apotheosis.tiers.WorldTier"), "getTier", player);
        for (Object rarity : (Iterable<?>) Mods.call(registry, "getValues")) weights.put(Mods.call(registry, "getKey", rarity).toString(), Math.max(0, (int) Mods.call(Mods.call(rarity, "weights"), "getWeight", tier, luck)));
        return weights;
    }

    private static void worldTiers(Scene scene) {
        ServerPlayer player = scene.bot().player();
        int rolls = 20_000;
        for (float luck : new float[] {0, 8}) {
            player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.LUCK).setBaseValue(luck);
            for (String tier : WORLD_TIERS) {
                if (luck > 0 && !tier.equals("SUMMIT")) continue;
                tier(player, tier);
                RandomSource random = MysteryDice.of(17, new UUID(5, 5), tier, 0);
                Map<String, Integer> found = new TreeMap<>();
                int affixes = 0;
                Map<Integer, Integer> levels = new TreeMap<>();
                for (int i = 0; i < rolls; i++) {
                    Find find = MysteryDice.open(goods("weapon"), random, scene.level, player);
                    levels.merge(find.tier(), 1, Integer::sum);
                    same(find.affixes(), Services.PLATFORM.hasAffixes(find.stack()), "it says whether there are affixes");
                    check(find.affixes() || !find.stack().isEnchanted(), "enchantments instead of affixes: " + find.stack());
                    if (!find.affixes()) continue;
                    affixes++;
                    found.merge(rarity(find.stack()), 1, Integer::sum);
                }
                if (!MysteryTests.isRpg()) MysteryTests.near(tier + ", luck " + luck + ", affixes", affixes, new Fraction(30, 100), rolls);
                Map<String, Integer> weights = weights(player, luck);
                int all = weights.values().stream().mapToInt(Integer::intValue).sum(), with = affixes;
                weights.forEach((rarity, weight) -> MysteryTests.near(tier + ", luck " + luck + ", " + rarity, found.getOrDefault(rarity, 0), new Fraction(weight, all), with));
                ((Content.Items) goods("weapon").content()).pot().shares(goods("weapon").odds()).forEach((level, share) -> MysteryTests.near(tier + ", luck " + luck + ", level " + level + " of the item", levels.getOrDefault(level, 0), share, rolls));
            }
        }
    }

    /** The same after every start of the server too: the line in the log is compared between two of them. */
    private static void sameAffixes(Scene scene) {
        ServerPlayer player = scene.bot().player();
        var ops = scene.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        tier(player, "SUMMIT");
        for (int i = 0; i < 400; i++) MysteryFiles.tick(scene.level.getServer()); // RarityCore needs a moment after the start
        String[] sums = new String[2];
        for (int again = 0; again < 2; again++) {
            Hasher sum = Hashing.sha256().newHasher();
            for (int i = 0; i < 1500; i++) {
                Find find = MysteryDice.open(goods(i % 2 == 0 ? "weapon" : "armor"), MysteryDice.of(20261228L, new UUID(7, 9), "affixes", i), scene.level, player);
                ItemStack stack = find.stack().copy();
                if (MysteryFiles.mods().power()) stack.remove(DataComponents.ATTRIBUTE_MODIFIERS); // the mod adds up to 5 percent of its own dice to the damage, the level is always the same
                sum.putString(sorted(ItemStack.CODEC.encodeStart(ops, stack).getOrThrow()) + "\n", StandardCharsets.UTF_8);
                if (again == 0 && find.affixes() && i < 30) TestMod.LOG.info("[INFO] {} ({})", find.stack().getHoverName().getString(), rarity(find.stack()));
            }
            sums[again] = sum.hash().toString().substring(0, 24);
        }
        same(sums[0], sums[1], "the same dice");
        TestMod.LOG.info("[INFO] affixes of this start: {}", sums[0]);
    }

    /** What a smithing table makes out of it. Empty if there is no recipe. */
    static ItemStack smith(ServerPlayer player, ItemStack template, ItemStack base, ItemStack addition) {
        SmithingMenu menu = new SmithingMenu(93, player.getInventory(), net.minecraft.world.inventory.ContainerLevelAccess.create(player.level(), player.blockPosition()));
        menu.getSlot(0).set(template.copy());
        menu.getSlot(1).set(base.copy());
        menu.getSlot(2).set(addition.copy());
        menu.createResult();
        return menu.getSlot(3).getItem().copy();
    }

    private static void markStays(Scene scene) {
        ServerPlayer player = scene.bot().player();
        tier(player, "PINNACLE");
        ItemStack sword = null;
        for (int i = 0; sword == null || !Services.PLATFORM.hasAffixes(sword) || (int) Mods.call(Mods.type("dev.shadowsoffire.apotheosis.socket.SocketHelper"), "getSockets", sword) < 1; i++) {
            Find find = MysteryDice.open(goods("weapon"), MysteryDice.of(1, new UUID(2, 2), "mark", i), scene.level, player);
            if (find.stack().is(Items.IRON_SWORD)) sword = find.stack();
        }
        check(isLucky(sword), "the mark");
        // Another rarity at the reforging table: it works on a copy of the item and calls exactly this.
        Object context = Mods.call(Mods.type("dev.shadowsoffire.apotheosis.tiers.GenContext"), "forPlayer", RandomSource.create(4), player), rarity = Mods.call(Mods.type("dev.shadowsoffire.apotheosis.loot.LootRarity"), "random", context);
        ItemStack reforged = (ItemStack) Mods.call(Mods.type("dev.shadowsoffire.apotheosis.loot.LootController"), "createLootItem", sword.copy(), rarity, context);
        check(isLucky(reforged) && Services.PLATFORM.hasAffixes(reforged), "reforged: " + reforged);
        ItemStack gem = null;
        Object gems = Mods.get(Mods.type("dev.shadowsoffire.apotheosis.socket.gem.GemRegistry"), "INSTANCE");
        int recipes = 0;
        List<ItemStack> additions = new ArrayList<>();
        for (String name : List.of("sigil_of_socketing", "sigil_of_withdrawal", "sigil_of_rebirth", "sigil_of_enhancement", "sigil_of_unnaming", "sigil_of_malice", "sigil_of_supremacy")) BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("apotheosis", name)).ifPresent(item -> additions.add(new ItemStack(item)));
        for (Object one : (Iterable<?>) Mods.call(gems, "getValues")) {
            ItemStack made = (ItemStack) Mods.call(one, "toStack", Mods.call(Mods.type("dev.shadowsoffire.apotheosis.socket.gem.Purity"), "valueOf", "PERFECT"));
            additions.add(made);
        }
        ItemStack socketed = null;
        for (ItemStack addition : additions) for (ItemStack base : socketed == null ? List.of(sword) : List.of(sword, socketed)) {
            ItemStack result = smith(player, ItemStack.EMPTY, base, addition);
            if (result.isEmpty()) continue;
            recipes++;
            check(isLucky(result), addition.getHoverName().getString() + " takes the mark away: " + result);
            if (addition.has((DataComponentType<?>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse("apotheosis:gem")))) socketed = result;
        }
        for (String upgrade : List.of("minecraft:netherite", "apotheosis:diamond")) {
            boolean netherite = upgrade.endsWith("netherite");
            ItemStack base = new ItemStack(netherite ? Items.DIAMOND_SWORD : Items.GOLDEN_SWORD), result;
            Mystery.mark(base);
            result = smith(player, new ItemStack(Mods.item(upgrade + "_upgrade_smithing_template")), base, new ItemStack(netherite ? Items.NETHERITE_INGOT : Items.DIAMOND, 4));
            check(isLucky(result), upgrade + " upgrade: " + result);
        }
        TestMod.LOG.info("[INFO] {} recipes of the smithing table keep the mark, one of them with a gem: {}", recipes, socketed != null);
        check(recipes >= 3 && socketed != null, "recipes: " + recipes);
        Object outputs = Mods.call(Mods.type("dev.shadowsoffire.apotheosis.affix.salvaging.SalvagingMenu"), "getSalvageResults", scene.level, sword);
        check(((List<?>) outputs).stream().noneMatch(one -> isLucky((ItemStack) one)), "material is material: " + outputs);
        TestMod.LOG.info("[INFO] salvaged: {}", outputs);
    }

    // ---------------------------------------------------------------- the RPG Series

    private static boolean isIn(Item item, String tag) {
        return new ItemStack(item).is(TagKey.create(Registries.ITEM, ResourceLocation.parse(tag.contains(":") ? tag : "rpg_series:" + tag)));
    }

    private static void kinds(Scene scene) {
        boolean rpg = MysteryTests.isRpg();
        TYPES.forEach((kind, tags) -> {
            boolean there = BuiltInRegistries.ITEM.stream().anyMatch(item -> tags.stream().anyMatch(tag -> isIn(item, tag)));
            same(MysteryFiles.templates().containsKey(ResourceLocation.parse("tradescope:" + kind)), there || kind.equals("ranged"), kind + " is there");
        });
        Bot bot = creative(scene);
        MysteryDraft draft = open(scene, bot, "tradescope:weapon");
        List<String> kinds = draft.kinds().stream().map(kind -> kind.id() == null ? kind.filter() ? "filter" : "own" : kind.id().getPath().replace("random/", "")).toList();
        TestMod.LOG.info("[INFO] kinds to choose: {}", kinds);
        same(kinds.contains("filter"), ModList.get().isLoaded("ftbfiltersystem"), "a filter");
        for (String kind : TYPES.keySet()) if (!kind.equals("ranged")) same(kinds.contains(kind), MysteryFiles.templates().containsKey(ResourceLocation.parse("tradescope:" + kind)), kind + " to choose");
        if (!rpg) return;
        same(kinds.getFirst(), "one_handed", "the new ones come first");
        com.drehverschluss.tradescope.mystery.MysteryEditing.tell(bot.player());
        bot.read();
        same(bot.client.shelf.entries().getFirst().item().goods(), "tradescope:one_handed", "in lists too");
        MysteryFiles.templates().forEach((id, goods) -> {
            if (!(goods.content() instanceof Content.Items)) return;
            List<String> tags = TYPES.get(id.getPath());
            for (Pot.Choice choice : all(goods)) {
                Item item = choice.thing().item().value();
                String name = choice.thing().item().getRegisteredName();
                check(!name.matches("(?!minecraft:).*:(golden_|aether_|staff_aether|.*_aether).*"), id + ": " + name + " has no loot tier");
                check(name.startsWith("minecraft:") || java.util.stream.IntStream.range(0, 10).anyMatch(tier -> List.of("weapons", "armors", "accessories").stream().anyMatch(what -> isIn(item, "loot_tier/tier_" + tier + "_" + what))), id + ": " + name + " has no loot tier");
                check(tags == null || name.startsWith("minecraft:") || tags.stream().anyMatch(tag -> isIn(item, tag)), id + ": " + name + " is something else");
            }
        });
    }

    /** Is there a spell somebody would have to put in first? */
    static boolean isIdle(ItemStack stack) {
        DataComponentType<?> container = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse("spell_engine:spell_container")), choice = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse("spell_engine:spell_choice"));
        if (container == null || choice == null || stack.has(choice)) return false;
        boolean staff = TYPES.get("staff").stream().anyMatch(tag -> isIn(stack.getItem(), tag));
        Object spells = stack.get(container);
        return spells == null ? staff : ((List<?>) Mods.call(spells, "spell_ids")).isEmpty() && (staff || !Mods.call(spells, "pool").toString().isEmpty());
    }

    private static void rightFinds(Scene scene) {
        int rolls = Math.min(Integer.getInteger("tradescope.rolls", 100_000), 100_000);
        MysteryFiles.templates().forEach((id, goods) -> {
            if (!(goods.content() instanceof Content.Items items)) return;
            for (Pot.Choice choice : all(goods)) {
                ItemStack stack = choice.thing().stack();
                check(!stack.isEmpty() && stack.getMaxStackSize() == 1 && !MysteryFiles.SERVER.isNever(stack), id + ": " + stack);
                check(!isIdle(stack), id + ": there is no spell in " + stack);
            }
            if (MysteryTests.KINDS.contains(id.getPath()) && !RARITY && !AFFIXES) return; // mystery2
            RandomSource random = MysteryDice.of(31, new UUID(8, 8), id.toString(), 0);
            Map<Integer, Integer> levels = new TreeMap<>();
            int second = 0;
            for (int i = 0; i < rolls; i++) {
                Find find = MysteryDice.open(goods, random, scene.level, null);
                levels.merge(find.tier(), 1, Integer::sum);
                if (AFFIXES ? find.affixes() : find.stack().isEnchanted()) second++;
                check(find.stack().getCount() == 1 && isLucky(find.stack()) && items.pot().tiers().get(find.tier()).stream().anyMatch(one -> find.stack().is(one.thing().item())), id + ": found " + find.stack());
            }
            items.pot().shares(goods.odds()).forEach((tier, share) -> MysteryTests.near(id + ", level " + tier, levels.getOrDefault(tier, 0), share, rolls));
            TestMod.LOG.info("[INFO] {}, {}: {} %", id, AFFIXES ? "affixes" : "enchanted", 100.0 * second / rolls);
        });
    }

    // ---------------------------------------------------------------- a mod goes and comes back

    private static void goesAndComes(Scene scene) {
        String with = "{'only_with':['#%s:things'],'kind':'#tradescope:random/weapon','name':'Theirs','icon':['gone_mod:sword','minecraft:stick','minecraft:iron_sword'],'price':5,'limit':9}", trader = "{'trader':'minecraft:cleric','levels':{'1':{'sells':[{'mystery':'config:theirs'},{'mystery':'tradescope:weapon'}],'buys':[]}}}";
        same(own(scene, Map.of("mystery/theirs.json", with.formatted("minecraft").replace("things", "swords"))), List.of(), "problems");
        same(MysteryFiles.find("config:theirs").picture().item().getRegisteredName(), "minecraft:stick", "the first picture that is there");
        Files.use(scene, "cleric", trader);
        Villager villager = scene.villager("minecraft:cleric", 1, null);
        same(villager.getOffers().size(), 2, "offers");
        Bot bot = MysteryTests.rich(scene);
        ItemStack chest = MysteryFiles.find("config:theirs").closed("config:theirs", List.of()), paid = MysteryFiles.find("config:theirs").closed("config:theirs", List.of(Thing.of(new ItemStack(Items.EMERALD, 5))));
        // The mod is gone: nobody complains about a mistake, nobody sells it, and what lies in chests keeps waiting.
        same(own(scene, Map.of("mystery/theirs.json", with.formatted("gone_mod"))), List.of(), "nothing is wrong with the file");
        var report = Files.use(scene, "cleric", trader);
        check(report.problems().isEmpty() && report.skipped().containsKey("gone_mod"), "left out because of the mod: " + report.problems() + " " + report.skipped());
        check(MysteryFiles.find("config:theirs") == null && villager.getOffers().size() == 2, "the trader keeps its place for it");
        scene.open(bot);
        long money = Ledger.of(bot.player()).money();
        scene.send(bot, bot.request(List.of(Deals.line(bot, 0, 1))));
        same(Ledger.of(bot.player()).money(), money, "nobody can buy it");
        bot.close();
        bot.player().getInventory().clearContent();
        bot.set(3, chest.copy());
        Reveals.tick(bot.player());
        check(Mystery.isMystery(bot.item(3)), "nobody has paid, it stays closed");
        Reveals.clear(); // some time later
        bot.set(3, ItemStack.EMPTY);
        bot.set(4, paid.copy());
        Reveals.tick(bot.player());
        check(!Mystery.isMystery(bot.item(4)) && Ledger.of(bot.player()).money() == 5, "paid back: " + bot.item(4));
        bot.set(3, chest.copy());
        // And it is back.
        own(scene, Map.of("mystery/theirs.json", with.formatted("minecraft").replace("things", "swords")));
        Files.use(scene, "cleric", trader);
        same(villager.getOffers().size(), 2, "offers again");
        for (int i = 0; i < 3; i++) Reveals.tick(bot.player());
        check(isLucky(bot.item(3)), "opened: " + bot.item(3));
        villager.discard();
    }

    // ---------------------------------------------------------------- FTB Filter System

    /** What a filter has found stays, also without the mod. */
    private static void filterList(Scene scene) {
        same(own(scene, Map.of("mystery/mine.json", "{'filter':{'text':'item(minecraft:iron_sword)','items':['minecraft:iron_sword','minecraft:mace','minecraft:bread','gone_mod:sword','minecraft:diamond_sword','minecraft:golden_axe']},'remove':'minecraft:golden_axe','add':'minecraft:trident'}")), List.of(), "problems");
        same(all(MysteryFiles.find("config:mine")).stream().map(one -> one.thing().item().getRegisteredName()).sorted().toList().toString(), "[minecraft:diamond_sword, minecraft:iron_sword, minecraft:trident]", "never a mace, nothing that stacks, nothing of a mod that is gone");
        Bot bot = creative(scene);
        MysteryDraft draft = open(scene, bot, "config:mine");
        check(draft.way() == Way.FILTER && !draft.isChanged() && draft.kinds().contains(Kind.FILTER), "it still says that it was a filter");
        same(draft.items().stream().filter(item -> !item.on()).map(item -> item.choice().thing().item().getRegisteredName()).toList().toString(), "[minecraft:golden_axe]", "switched off");
        MysteryDraft.Item sword = draft.items().stream().filter(item -> item.choice().thing().item().value() == Items.IRON_SWORD).findFirst().orElseThrow();
        draft.toggle(sword);
        same(save(bot, draft).kind(), MysteryAnswer.Kind.SAVED, "saved");
        check(all(MysteryFiles.find("config:mine")).stream().noneMatch(one -> one.thing().item().value() == Items.IRON_SWORD), "off");
        check(Files.all().get("mystery/mine.json").contains("gone_mod:sword"), "what is not there stays in the file");
        String many = BuiltInRegistries.ITEM.stream().limit(202).skip(1).map(item -> "'" + BuiltInRegistries.ITEM.getKey(item) + "'").collect(Collectors.joining(","));
        List<String> problems = own(scene, Map.of("mystery/wide.json", "{'filter':{'text':'x','items':[" + many + "]}}"));
        check(problems.size() == 1 && problems.getFirst().contains("more than 200"), "too many: " + problems);
        MysteryAnswer forged = bot.mystery(new MysteryRequest(MysteryRequest.Action.SAVE_NEW, "", false, "Wide", ("{'filter':{'text':'x','items':[" + many + "]}}").replace('\'', '"'), "", ""));
        same(forged.kind(), MysteryAnswer.Kind.REFUSED, "nor over the wire");
    }

    static ItemStack smartFilter(String text) {
        ItemStack filter = new ItemStack(Mods.item("ftbfiltersystem:smart_filter"));
        Mods.call(Mods.type("dev.ftb.mods.ftbfiltersystem.registry.item.SmartFilterItem"), "setFilter", filter, text);
        return filter;
    }

    private static void filter(Scene scene) {
        Bot bot = creative(scene);
        MysteryDraft draft = open(scene, bot, "");
        ItemStack swords = smartFilter("or(item_tag(minecraft:swords)item(minecraft:mace)item(minecraft:bread))"), before = swords.copy();
        check(draft.add(swords) == null, "a filter in empty goods");
        check(ItemStack.matches(swords, before), "it is only read");
        same(draft.way() + " " + draft.stacking(), "FILTER 1", "a list out of it, without the bread");
        long all = BuiltInRegistries.ITEM.stream().filter(item -> new ItemStack(item).is(net.minecraft.tags.ItemTags.SWORDS)).count();
        same((long) draft.items().size(), all, "all swords, no mace");
        MysteryDraft.Item one = draft.items().getFirst();
        draft.toggle(one);
        same(draft.items().stream().filter(MysteryDraft.Item::on).count(), all - 1, "one switched off");
        MysteryAnswer saved = bot.mystery(new MysteryRequest(MysteryRequest.Action.SAVE_NEW, "", false, "Filtered", draft.json().toString(), "", draft.base()));
        same(saved.kind(), MysteryAnswer.Kind.SAVED, "saved: " + saved.message());
        same((long) all(MysteryFiles.find("config:filtered")).size(), all - 1, "the server has the same list");
        // Another filter: what was switched off before belonged to the old one.
        draft = new MysteryDraft(saved.view().orElseThrow(), scene.level.registryAccess());
        check(draft.add(smartFilter("item(minecraft:trident)")) == null && draft.items().size() == 1 && draft.items().getFirst().on(), "another one: " + draft.json());
        MysteryDraft now = draft;
        boolean many = BuiltInRegistries.ITEM.stream().filter(item -> item.getDefaultMaxStackSize() == 1 && !MysteryFiles.SERVER.isNever(new ItemStack(item))).count() > 205; // the game alone has not enough
        for (var wrong : List.of(Map.entry("or()", "filter_empty"), Map.entry("item(minecraft:bread)", "refuse.filter_none"), Map.entry(many ? "not(item(minecraft:bread))" : "or()", many ? "refuse.filter_wide" : "filter_empty"), Map.entry("item(minecraft:mace)", "refuse.filter_none"))) {
            String said = ((net.minecraft.network.chat.contents.TranslatableContents) now.add(smartFilter(wrong.getKey())).getContents()).getKey();
            check(said.endsWith(wrong.getValue()), wrong.getKey() + ": " + said);
            same(now.items().size(), 1, "the list before stays");
        }
        MysteryDraft weapon = open(scene, bot, "tradescope:weapon");
        check(weapon.add(smartFilter("item(minecraft:trident)")) != null && !weapon.isChanged(), "never over another kind by accident");
        weapon.choose(Kind.FILTER);
        check(weapon.way() == Way.FILTER && weapon.problem() != null, "empty, so it cannot be saved");
        check(weapon.add(smartFilter("item(minecraft:trident)")) == null && weapon.problem() == null, "now it is one");
    }

    // ---------------------------------------------------------------- the event

    /** The example of docs/trader-files.md in the real KubeJS, Konzept/Probe-Vorlage/Phase9e/gt.sh puts it into the folder of the run: weapons of tier 2 become iron swords. */
    private static void script(Scene scene) {
        if (!java.nio.file.Files.exists(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("kubejs/server_scripts/docs.js"))) return;
        Bot bot = scene.bot();
        own(scene, Map.of("mystery/low.json", "{'template':'tradescope:weapon','chances':{'2':'rest'}}"));
        int stone = 0, iron = 0;
        for (int i = 0; i < 40; i++) {
            for (String goods : List.of("tradescope:weapon", "config:low")) {
                bot.player().getInventory().clearContent();
                ItemStack found = MysteryTests.find(bot, goods);
                if (found.is(Items.IRON_SWORD) && goods.startsWith("tradescope")) iron++;
                if (found.is(Items.STONE_SWORD) || found.is(Items.STONE_AXE)) stone += goods.startsWith("tradescope") ? 1000 : 1;
            }
        }
        check(iron > 5 && stone > 5 && stone < 1000, "the script changes only what it is made for: " + iron + " iron swords, " + stone);
    }

    private static void event(Scene scene) {
        Bot bot = scene.bot();
        List<Consumer<MysteryRevealEvent>> run = new ArrayList<>();
        List<String> heard = new ArrayList<>();
        Consumer<MysteryRevealEvent> listener = event -> {
            heard.add(event.getEntity().getScoreboardName() + " " + event.getGoods() + " " + event.getTier() + " " + event.hasAffixes());
            check(!event.getItem().isEmpty() && !event.getEntity().level().isClientSide, "what is it about");
            run.forEach(one -> one.accept(event));
        };
        NeoForge.EVENT_BUS.addListener(MysteryRevealEvent.class, listener);
        try {
            for (var one : new java.util.LinkedHashMap<String, Consumer<MysteryRevealEvent>>() {{
                put("nothing", event -> {});
                put("changed", event -> event.getItem().set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("X")));
                put("replaced", event -> event.setItem(new ItemStack(Items.STICK, 40)));
                put("empty", event -> event.setItem(ItemStack.EMPTY));
                put("null", event -> event.setItem(null));
                put("shrunk", event -> event.getItem().setCount(0));
                put("many", event -> event.getItem().setCount(5));
                put("no mark", event -> Mystery.unmark(event.getItem()));
                put("closed again", event -> event.setItem(MysteryTests.closed("tool")));
                put("a mistake", event -> { throw new IllegalStateException("on purpose"); });
                put("something of the player", event -> event.setItem(event.getEntity().getInventory().getItem(20)));
                put("something extra", event -> event.getEntity().getInventory().add(new ItemStack(Items.APPLE)));
            }}.entrySet()) {
                run.clear();
                run.add(one.getValue());
                heard.clear();
                bot.player().getInventory().clearContent();
                bot.set(20, new ItemStack(Items.EMERALD, 7)).set(5, MysteryTests.closed("weapon"));
                Reveals.tick(bot.player());
                bot.read();
                ItemStack found = bot.item(5);
                check(isLucky(found) && found.getCount() == 1 && !Mystery.isMystery(found), one.getKey() + ": " + found);
                same(heard.size(), 1, one.getKey() + ": told once");
                check(heard.getFirst().startsWith("Bot") && heard.getFirst().contains(" tradescope:weapon ") && (AFFIXES || heard.getFirst().endsWith("false")), "what it says: " + heard);
                same(found.is(Items.STICK), one.getKey().equals("replaced"), one.getKey() + ": " + found);
                same(found.has(DataComponents.CUSTOM_NAME) && found.get(DataComponents.CUSTOM_NAME).getString().equals("X"), one.getKey().equals("changed"), one.getKey() + ": the name");
                check(bot.item(20).getCount() == 7 && !isLucky(bot.item(20)), one.getKey() + ": the rest stays as it is: " + bot.item(20));
                String ghost = bot.client.difference(bot.player());
                check(ghost == null, one.getKey() + ": the client shows something else: " + ghost);
            }
            // Somebody takes it away in the middle: it is gone, and nothing comes out of it either.
            run.clear();
            run.add(event -> event.getEntity().getInventory().setItem(5, ItemStack.EMPTY));
            bot.player().getInventory().clearContent();
            bot.set(5, MysteryTests.closed("weapon"));
            Reveals.tick(bot.player());
            check(bot.player().getInventory().isEmpty(), "out of nothing: " + bot.player().getInventory().items);
            // Several in one slot, and somebody fills the last free one.
            run.clear();
            run.add(event -> event.getEntity().getInventory().add(new ItemStack(Items.APPLE)));
            for (int i = 0; i < 36; i++) bot.set(i, new ItemStack(Items.COBBLESTONE, 64));
            ItemStack two = MysteryTests.closed("weapon");
            two.set(DataComponents.MAX_STACK_SIZE, 16);
            two.setCount(2);
            bot.set(5, two);
            bot.set(6, ItemStack.EMPTY);
            Reveals.tick(bot.player());
            check(bot.item(5).getCount() == 2 && bot.item(6).is(Items.APPLE), "nothing is put over it: " + bot.item(5) + ", " + bot.item(6));
            heard.clear();
            creative(scene);
            MysteryDice.open(goods("weapon"), RandomSource.create(1), scene.level, bot.player());
            same(heard.size(), 0, "nobody hears about a try");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }
}
