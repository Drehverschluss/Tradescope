package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.MysteryTests.AFFIXES;
import static com.drehverschluss.tradescope.test.MysteryTests.goods;
import static com.drehverschluss.tradescope.test.MysteryTests.isLucky;
import static com.drehverschluss.tradescope.test.MysteryTests.near;
import static com.drehverschluss.tradescope.test.MysteryTests.own;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.api.MysteryRevealEvent;
import com.drehverschluss.tradescope.client.editor.MysteryDraft;
import com.drehverschluss.tradescope.mystery.Find;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryDice;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.MysteryGoods;
import com.drehverschluss.tradescope.mystery.Odds;
import com.drehverschluss.tradescope.mystery.Power;
import com.drehverschluss.tradescope.mystery.Power.Mode;
import com.drehverschluss.tradescope.network.MysteryAnswer;
import com.drehverschluss.tradescope.network.MysteryNews;
import com.drehverschluss.tradescope.network.MysteryRequest;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Fraction;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.GameType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;

/** Power levels of Dungeon Difficulty on mystery goods, and what comes on top of loot tables. */
final class MysteryPowerTests {
    private static final String DD = "dungeon_difficulty", ADDITION = "dungeon_difficulty_addition", BOW_TABLE = "{'loot_table':'tradescope_tests:one_bow','price':5";
    private static final List<String> TIERS = List.of("HAVEN", "FRONTIER", "ASCENT", "SUMMIT", "PINNACLE");
    private static final int ROLLS = Math.min(Integer.getInteger("tradescope.rolls", 100_000), 100_000);

    private MysteryPowerTests() {}

    private static boolean power() {
        return ModList.get().isLoaded(DD);
    }

    static void register() {
        add("mystery40_power_level_rule", MysteryPowerTests::rule);
        add("mystery40_power_level_in_files", MysteryPowerTests::files);
        TestList.addWith(DD, "mystery40_fixed_levels", with(MysteryPowerTests::fixed));
        for (String tier : TIERS) TestList.addWith(DD, "mystery40_world_tier_" + tier.toLowerCase(java.util.Locale.ROOT), with(scene -> world(scene, tier)));
        TestList.addWith(DD, "mystery40_same_dice_same_level", with(MysteryPowerTests::sameDice));
        TestList.addWith(DD, "mystery40_same_as_the_mod", with(MysteryPowerTests::sameAsTheMod));
        TestList.addWith(DD, "mystery40_item_stays_whole", with(MysteryPowerTests::staysWhole));
        TestList.addWith(DD, "mystery40_level_of_a_table_stays", with(MysteryPowerTests::ownLevel));
        TestList.addWith(DD, "mystery43_mark_and_level", with(MysteryPowerTests::markAndLevel));
        add("mystery40_window", MysteryPowerTests::window);
        TestList.addWith("apotheosis", "mystery41_one_item_fails", with(MysteryPowerTests::oneFails));
        TestList.addWith("apotheosis", "mystery41_world_tier_fails_once", with(MysteryPowerTests::tierFails));
        add("mystery41_loot_table_with_more", MysteryPowerTests::table);
        add("mystery41_event_of_a_table", MysteryPowerTests::event);
        add("mystery41_news_of_tables", MysteryPowerTests::news);
        add("mystery41_items_a_pack_has_chosen", MysteryPowerTests::chosen);
        add("mystery41_items_somebody_carries", MysteryPowerTests::carried);
    }

    private static Consumer<Scene> with(Consumer<Scene> test) {
        return scene -> {
            try {
                com.drehverschluss.tradescope.mystery.Reveals.clear();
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

    private static int level(ItemStack stack) {
        return Services.PLATFORM.powerLevel(stack);
    }

    private static Map<Integer, Integer> open(Scene scene, String id, int rolls, ServerPlayer player) {
        RandomSource random = MysteryDice.of(40, new UUID(4, 0), id, 0);
        Map<Integer, Integer> levels = new TreeMap<>();
        for (int i = 0; i < rolls; i++) {
            Find find = MysteryDice.open(MysteryFiles.find(id), random, scene.level, player);
            check(isLucky(find.stack()) && find.stack().getCount() == 1, "found " + find.stack());
            levels.merge(level(find.stack()), 1, Integer::sum);
        }
        return levels;
    }

    // ---------------------------------------------------------------- the rule

    /** Drawn beside the shares, which are worked out once more here. */
    private static void rule(Scene scene) {
        for (var one : Map.of(new Power(Mode.FIXED, 1, 5), 1, new Power(Mode.FIXED, 4, 4), 1, new Power(Mode.WORLD_TIER, 0, 2), 3, new Power(Mode.WORLD_TIER, 1, 4), 5).entrySet()) {
            RandomSource random = RandomSource.create(77);
            Map<Integer, Integer> levels = new TreeMap<>();
            for (int i = 0; i < ROLLS; i++) levels.merge((int) Mods.call(one.getKey(), "draw", random, one.getValue()), 1, Integer::sum);
            shares(one.getKey(), one.getValue(), levels, ROLLS, "" + one.getKey());
        }
        same((int) Mods.call(Power.OFF, "draw", RandomSource.create(1), 5), 0, "off");
        same((int) Mods.call(new Power(Mode.FIXED, Power.MOST, Power.MOST), "draw", RandomSource.create(1), 1), Power.MOST, "the highest one");
        same(new Power(Mode.FIXED, 9, 2), new Power(Mode.FIXED, 9, 9), "never the wrong way round");
    }

    private static void shares(Power power, int worldTier, Map<Integer, Integer> levels, long rolls, String what) {
        int first = power.least(worldTier), n = power.to() - power.from() + 1;
        double all = Math.pow(2, n) - 1;
        same(levels.keySet().stream().allMatch(level -> level >= first && level < first + n), true, what + ": levels " + levels);
        for (int i = 0; i < n; i++) {
            check(Math.abs(power.share(i).numerator() / (double) power.share(i).denominator() - Math.pow(2, n - 1 - i) / all) < 1e-12, what + ": share " + i);
            near(what + ", power level " + (first + i), levels.getOrDefault(first + i, 0), new Fraction(1L << n - 1 - i, (1L << n) - 1), rolls);
        }
    }

    private static void files(Scene scene) {
        Power usual = power() && AFFIXES ? Power.LIKE_THE_WORLD : Power.OFF;
        same(MysteryFiles.odds().power(), usual, "as it comes");
        same(own(scene, Map.of("mystery/old.json", "{'kind':'#tradescope:random/tool','chances':{'2':'rest'},'price':5}")), List.of(), "a file from before");
        same(MysteryFiles.find("config:old").odds().power(), usual, "it goes on as usual");
        for (var one : Map.of("'off'", Power.OFF, "3", new Power(Mode.FIXED, 3, 3), "[1,5]", new Power(Mode.FIXED, 1, 5), "[5,2]", new Power(Mode.FIXED, 2, 5), "{'world_tier':[0,2]}", new Power(Mode.WORLD_TIER, 0, 2), "{'world_tier':1}", new Power(Mode.WORLD_TIER, 1, 1), "[1,100000]", new Power(Mode.FIXED, 1, 100_000)).entrySet()) {
            same(own(scene, Map.of("mystery.json", "{'power_level':" + one.getKey() + "}", "mystery/own.json", "{'template':'tradescope:tool','power_level':" + one.getKey() + "}")), List.of(), one.getKey());
            same(MysteryFiles.odds().power(), one.getValue(), one.getKey() + " for all");
            same(MysteryFiles.find("config:own").odds().power(), one.getValue(), one.getKey() + " for one");
            same(MysteryFiles.find("tradescope:tool").odds().power(), one.getValue(), "templates follow");
            var written = new com.google.gson.JsonObject();
            MysteryFiles.odds().write(written, Odds.About.ITEMS, new com.drehverschluss.tradescope.mystery.MysteryMods(false, true, true));
            Odds again = Odds.read(JsonParser.parseString(written.toString()).getAsJsonObject(), Odds.USUAL, (place, problem) -> Scene.fail(place + ": " + problem));
            same(again.power(), one.getValue(), "written and read again: " + written);
        }
        for (String wrong : List.of("'on'", "0", "[1,2,3]", "[1]", "1.5", "100001", "{'world_tier':-1}", "{'world':[0,1]}", "true", "null", "{'world_tier':'x'}")) {
            List<String> problems = own(scene, Map.of("mystery.json", "{'power_level':" + wrong + "}"));
            check(problems.size() == 1 && problems.getFirst().contains("power_level: expected"), wrong + ": " + problems);
            same(MysteryFiles.odds().power(), usual, wrong + ": the usual one stays");
        }
        List<String> book = own(scene, Map.of("mystery/book.json", "{'template':'tradescope:book','power_level':3}"));
        check(book.size() == 1 && book.getFirst().contains("no effect"), "books have no level: " + book);
        same(new Power(Mode.WORLD_TIER, 1, 2).with(new com.drehverschluss.tradescope.mystery.MysteryMods(true, false, true)), Power.OFF, "no world tier without Apotheosis");
    }

    // ---------------------------------------------------------------- with Dungeon Difficulty

    private static void fixed(Scene scene) {
        own(scene, Map.of("mystery/five.json", "{'template':'tradescope:tool','affixes':0,'enchanted':0,'power_level':[1,5]}", "mystery/three.json", "{'template':'tradescope:tool','power_level':3}", "mystery/off.json", "{'template':'tradescope:tool','power_level':'off'}",
            "mystery/high.json", "{'template':'tradescope:tool','power_level':[1,100000]}"));
        shares(new Power(Mode.FIXED, 1, 5), 1, open(scene, "config:five", ROLLS, null), ROLLS, "fixed 1 to 5");
        same(open(scene, "config:three", 300, null).keySet().toString(), "[3]", "always 3");
        same(open(scene, "config:off", 300, null).keySet().toString(), "[0]", "off");
        Map<Integer, Integer> high = open(scene, "config:high", 5000, null);
        check(high.get(1) > 2300 && high.get(1) < 2700 && high.keySet().stream().allMatch(level -> level >= 1 && level < 40), "a very wide range: " + high);
    }

    /** The world tier of whoever opens it, plus 0 to 2. Without Apotheosis nobody has one, then the item stays as it is. */
    private static void world(Scene scene, String tier) {
        ServerPlayer player = scene.bot().player();
        own(scene, Map.of("mystery/world.json", "{'template':'tradescope:tool','affixes':0,'power_level':{'world_tier':[0,2]}}"));
        if (!AFFIXES) {
            same(open(scene, "config:world", 200, player).keySet().toString(), "[0]", "no world tier");
            return;
        }
        MysteryModsTests.tier(player, tier);
        shares(new Power(Mode.WORLD_TIER, 0, 2), TIERS.indexOf(tier) + 1, open(scene, "config:world", ROLLS, player), ROLLS, tier + " +0 to +2");
        same(open(scene, "tradescope:tool", 200, player).keySet().toString(), "[" + (TIERS.indexOf(tier) + 1) + "]", "as it comes: exactly the world tier");
    }

    /** The level is the last thing that is drawn: it changes nothing about the item, and it is the same after a crash. */
    private static void sameDice(Scene scene) {
        own(scene, Map.of("mystery/a.json", "{'template':'tradescope:weapon','power_level':[1,6]}", "mystery/b.json", "{'template':'tradescope:weapon','power_level':'off'}"));
        ServerPlayer player = scene.bot().player();
        int levels = 0;
        for (int i = 0; i < 2000; i++) {
            Find[] finds = new Find[3];
            for (int k = 0; k < 3; k++) finds[k] = MysteryDice.open(MysteryFiles.find(k == 2 ? "config:b" : "config:a"), MysteryDice.of(9, new UUID(9, 9), "x", i), scene.level, player);
            same(level(finds[0].stack()), level(finds[1].stack()), "the same level again");
            check(level(finds[0].stack()) >= 1 && level(finds[2].stack()) == 0, "levels " + level(finds[0].stack()) + " and " + level(finds[2].stack()));
            check(finds[0].stack().is(finds[2].stack().getItem()) && finds[0].affixes() == finds[2].affixes() && finds[0].tier() == finds[2].tier() && finds[0].stack().getHoverName().getString().equals(finds[2].stack().getHoverName().getString()), "another item: " + finds[0] + ", " + finds[2]);
            same(finds[0].stack().getEnchantments(), finds[2].stack().getEnchantments(), "enchantments");
            levels |= 1 << level(finds[0].stack());
        }
        same(levels, 0b1111110, "all levels from 1 to 6 came");
        // Through a real opening, before and after the server has stopped.
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        bot.set(7, MysteryFiles.find("config:a").closed("config:a", List.of()));
        var before = Files.throughBytes(bot.player().saveWithoutId(new net.minecraft.nbt.CompoundTag()));
        List<Integer> seen = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            bot.player().load(before.copy());
            com.drehverschluss.tradescope.mystery.Reveals.tick(bot.player());
            check(isLucky(bot.item(7)), "opened");
            seen.add(level(bot.item(7)));
        }
        same(seen.stream().distinct().count(), 1L, "after a crash: " + seen);
    }

    /** Both lie in the same place, minecraft:custom_data: whatever changes the level keeps the mark, and the mark never changes the level. */
    private static void markAndLevel(Scene scene) {
        own(scene, Map.of("mystery/two.json", "{'template':'tradescope:weapon','power_level':2}"));
        Bot bot = scene.bot();
        ServerPlayer player = bot.player();
        if (AFFIXES) MysteryModsTests.tier(player, "PINNACLE");
        boolean gems = ModList.get().isLoaded("dungeon_difficulty_addition");
        int upgraded = 0, smithed = 0;
        for (int i = 0; i < 300; i++) {
            ItemStack found = MysteryDice.open(MysteryFiles.find("config:two"), MysteryDice.of(43, new UUID(4, 3), "two", i), scene.level, player).stack();
            check(isLucky(found) && level(found) == 2, "found " + found + " on level " + level(found));
            same(level(com.drehverschluss.tradescope.mystery.Mystery.unmarked(found)), 2, "without the mark");
            var keys = found.get(DataComponents.CUSTOM_DATA).copyTag().getAllKeys();
            for (int level : new int[] {5, 1, 7}) {
                ItemStack other = found.copy();
                Mods.call(Mods.type("net.dungeon_difficulty.logic.ItemScaling"), "rescale", other, level);
                check(isLucky(other) && level(other) == level, "rescaled to " + level + ": " + other.get(DataComponents.CUSTOM_DATA));
                check(other.get(DataComponents.CUSTOM_DATA).copyTag().getAllKeys().containsAll(keys), "something is missing: " + other.get(DataComponents.CUSTOM_DATA) + ", was " + keys);
                other = Services.PLATFORM.withPowerLevel(found, level);
                check(isLucky(other) && level(other) == level, "like the command: " + other.get(DataComponents.CUSTOM_DATA));
            }
            if (gems) { // the next level with a gem in the anvil
                Object kind = Mods.call(Mods.type("com.miki.dungeondifficultyaddition.forge.SalvageEquipment"), "kind", found);
                var anvil = new net.minecraft.world.inventory.AnvilMenu(94, player.getInventory(), net.minecraft.world.inventory.ContainerLevelAccess.create(scene.level, player.blockPosition()));
                for (int level = 1; kind != null && level < 6; level++) {
                    anvil.getSlot(0).set(found.copy());
                    anvil.getSlot(1).set((ItemStack) Mods.call(Mods.type("com.miki.dungeondifficultyaddition.forge.LevelGemItem"), "create", kind, level, 1));
                    ItemStack result = anvil.getSlot(2).getItem();
                    if (result.isEmpty()) continue;
                    upgraded++;
                    check(isLucky(result) && level(result) > 2, "out of the anvil: " + result.get(DataComponents.CUSTOM_DATA));
                }
            }
            if (found.is(Items.DIAMOND_SWORD)) {
                ItemStack result = MysteryModsTests.smith(player, new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), found, new ItemStack(Items.NETHERITE_INGOT));
                check(result.is(Items.NETHERITE_SWORD) && isLucky(result) && level(result) >= 1, "netherite: " + result.get(DataComponents.CUSTOM_DATA));
                smithed++;
            }
        }
        // Carried around: the mods look at it every now and then
        player.getInventory().clearContent();
        ItemStack carried = MysteryDice.open(MysteryFiles.find("config:two"), MysteryDice.of(43, new UUID(4, 3), "two", 1), scene.level, player).stack();
        for (int slot : new int[] {0, 20, 40}) bot.set(slot, carried.copy());
        for (int i = 0; i < 100; i++) player.doTick();
        for (int slot : new int[] {0, 20, 40}) check(isLucky(bot.item(slot)) && level(bot.item(slot)) == 2, "carried: " + bot.item(slot).get(DataComponents.CUSTOM_DATA));
        player.getInventory().clearContent();
        TestMod.LOG.info("[INFO] the mark stays: {} upgrades in the anvil, {} at the smithing table", upgraded, smithed);
        check(!gems || upgraded > 0, "no gem fits");
    }

    private static ItemStack byTheMod(ItemStack stack, int level) {
        ItemStack made = stack.copy();
        if (ModList.get().isLoaded(ADDITION)) Mods.call(Mods.type("com.miki.dungeondifficultyaddition.scaling.AccessoryItemScaling"), "applyCommandLevel", made, level);
        else Mods.call(Mods.type("net.dungeon_difficulty.logic.ItemScaling"), "rescale", made, level);
        return made;
    }

    /** Names of attributes and their values. Weapons get a small random part from the mod, and some are rounded to half a point, so two of the same are never quite the same there either. */
    private static Map<String, Double> values(ItemStack stack) {
        Map<String, Double> values = new TreeMap<>();
        stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers().forEach(one -> values.merge(one.attribute().getRegisteredName() + " " + one.slot() + " " + one.modifier().operation(), one.modifier().amount(), Double::sum));
        return values;
    }

    /** What comes out is what the mod makes with its own command, and like at a boss the affixes are on it before. */
    private static void sameAsTheMod(Scene scene) {
        List<Item> items = new ArrayList<>(List.of(Items.DIAMOND_SWORD, Items.BOW, Items.NETHERITE_CHESTPLATE, Items.SHIELD));
        for (String other : List.of("jewelry:unique_attack_ring", "jewelry:ruby_ring", "wizards:staff_arcane", "archers:royal_longbow")) BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(other)).ifPresent(items::add);
        ServerPlayer player = scene.bot().player();
        for (Item item : items) for (int level : new int[] {1, 2, 5}) {
            ItemStack plain = new ItemStack(item), affixes = AFFIXES ? Services.PLATFORM.withAffixes(plain.copy(), RandomSource.create(5), scene.level, player) : null;
            for (ItemStack start : affixes == null ? List.of(plain) : List.of(plain, affixes)) {
                ItemStack before = start.copy(), ours = Services.PLATFORM.withPowerLevel(start, level), theirs = byTheMod(start, level);
                check(ItemStack.matches(start, before), "the stack that is given stays as it is");
                same(level(ours), level(theirs), item + " on level " + level);
                Map<String, Double> mine = values(ours), other = values(theirs);
                same(mine.keySet(), other.keySet(), item + ": attributes");
                mine.forEach((name, value) -> check(Math.abs(value - other.get(name)) <= 0.1 * Math.abs(other.get(name)) + 0.5, item + " on level " + level + ", " + name + ": " + value + " and " + other.get(name)));
                if (start == affixes) {
// Without Curios Apotheosis takes a ring for a weapon, and on a level it does not any more: then they do nothing, at a boss as well.
                    same(Services.PLATFORM.hasAffixes(ours), Services.PLATFORM.hasAffixes(theirs), item + ": affixes that do something");
                    var component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse("apotheosis:affixes"));
                    same(ours.get(component), affixes.get(component), item + ": affixes stay on it");
                    same(ours.getHoverName().getString(), affixes.getHoverName().getString(), "the name too");
                }
            }
            TestMod.LOG.info("[INFO] {} on level {}: is on {}", item, level, level(Services.PLATFORM.withPowerLevel(plain, level)));
        }
        ItemStack bread = new ItemStack(Items.BREAD);
        check(Services.PLATFORM.withPowerLevel(bread, 3) == bread, "nothing for bread");
    }

    /** Whatever goes wrong inside of the mod: the item is still there, and the next one works. */
    private static void staysWhole(Scene scene) {
        ItemStack broken = new ItemStack(Items.GOLDEN_SWORD);
        broken.set(DataComponents.ATTRIBUTE_MODIFIERS, new ItemAttributeModifiers(java.util.Collections.singletonList(null), true));
        for (int i = 0; i < 3; i++) check(Services.PLATFORM.withPowerLevel(broken, 4) == broken, "it stays as it was");
        same(level(Services.PLATFORM.withPowerLevel(new ItemStack(Items.IRON_SWORD), 4)), 4, "and the next one has its level");
        check(Services.PLATFORM.givesPowerLevels(), "it is not switched off");
    }

    private static void ownLevel(Scene scene) {
        own(scene, Map.of("mystery/bow.json", BOW_TABLE + ",'power_level':3}", "mystery/seven.json", "{'loot_table':'tradescope_tests:level_seven','price':5,'power_level':3}"));
        MysteryFiles.tick(scene.level.getServer());
        same(open(scene, "config:bow", 200, null).keySet().toString(), "[3]", "a table that says nothing");
        same(open(scene, "config:seven", 200, null).keySet().toString(), "[7]", "a table that has set one itself");
    }

    // ---------------------------------------------------------------- loot tables

    private static void table(Scene scene) {
        same(own(scene, Map.of("mystery/bow.json", BOW_TABLE + "}", "mystery/none.json", BOW_TABLE + ",'affixes':0,'enchanted':0}", "mystery/half.json", BOW_TABLE + ",'affixes':50,'enchanted':50}", "mystery/magic.json", "{'loot_table':'tradescope_tests:magic_bow','affixes':100,'enchanted':100}")), List.of(), "problems");
        MysteryFiles.tick(scene.level.getServer());
        // Without Apotheosis nothing has changed for tables from before, whatever is set for all other goods.
        for (var one : Map.of("bow", AFFIXES ? new Fraction(30, 100) : Fraction.ZERO, "none", Fraction.ZERO, "half", new Fraction(1, 2)).entrySet()) {
            RandomSource random = MysteryDice.of(41, new UUID(4, 1), one.getKey(), 0);
            int second = 0;
            for (int i = 0; i < 20_000; i++) {
                Find find = MysteryDice.open(MysteryFiles.find("config:" + one.getKey()), random, scene.level, null);
                check(find.stack().is(Items.BOW), "found " + find.stack());
                same(find.affixes(), Services.PLATFORM.hasAffixes(find.stack()), "it says whether there are affixes");
                if (AFFIXES ? find.affixes() : find.stack().isEnchanted()) second++;
            }
            near("a table, " + one.getKey(), second, one.getValue(), 20_000);
        }
        // What the table has put on it itself stays exactly so.
        RandomSource random = RandomSource.create(3);
        for (int i = 0; i < 50; i++) {
            ItemStack stack = MysteryDice.open(MysteryFiles.find("config:magic"), random, scene.level, null).stack();
            same(stack.getEnchantments().size(), 1, "one enchantment of the table: " + stack);
        }
    }

    private static void event(Scene scene) {
        own(scene, Map.of("mystery/bow.json", BOW_TABLE + "}"));
        MysteryFiles.tick(scene.level.getServer());
        List<String> heard = new ArrayList<>();
        Consumer<MysteryRevealEvent> listener = event -> {
            heard.add(event.getGoods());
            event.getItem().set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("X"));
        };
        NeoForge.EVENT_BUS.addListener(MysteryRevealEvent.class, listener);
        try {
            Bot bot = scene.bot();
            bot.player().getInventory().clearContent();
            ItemStack found = MysteryTests.find(bot, "config:bow");
            same(heard, List.of("config:bow"), "told once, with the name of the goods");
            check(found.is(Items.BOW) && isLucky(found) && found.has(DataComponents.CUSTOM_NAME) && found.get(DataComponents.CUSTOM_NAME).getString().equals("X"), "changed: " + found);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    /** Something very good out of a table is told to everybody, but only if it is rare in there. */
    private static void news(Scene scene) {
        int best = MysteryFiles.mods().rarest();
        boolean unique = MysteryTests.RARITY;
        Item good = unique ? BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("arsenal:unique_dagger_1")).orElse(null) : Items.NETHERITE_SWORD;
        if (good == null) return; // nothing here is good enough for RarityCore
        check(MysteryFiles.SERVER.guessTier(new ItemStack(good)) >= best, "tier of " + good);
        String kind = unique ? "unique" : "sword";
        own(scene, Map.of("mystery/rare.json", "{'loot_table':'tradescope_tests:rare_" + kind + "'}", "mystery/only.json", "{'loot_table':'tradescope_tests:only_" + kind + "'}", "mystery/two.json", "{'loot_table':'tradescope_tests:two_of_a_hundred_" + kind + "'}"));
        Bot bot = MysteryTests.rich(scene), other = MysteryTests.rich(scene);
        List<MysteryNews> heard = new ArrayList<>();
        other.wire = packet -> { if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof MysteryNews now) heard.add(now); };
        for (var one : Map.of("rare", true, "only", false, "two", false).entrySet()) {
            MysteryFiles.tick(scene.level.getServer());
            RandomSource random = MysteryDice.of(42, new UUID(4, 2), one.getKey(), 0);
            int swords = 0;
            for (int i = 0; i < 5000; i++) {
                Find find = MysteryDice.open(MysteryFiles.find("config:" + one.getKey()), random, scene.level, null);
                same(find.isNews(), find.stack().is(good) && one.getValue(), one.getKey() + ": " + find);
                if (find.stack().is(good)) swords++;
            }
            check(swords > 0, one.getKey() + ": it came");
        }
        heard.clear();
        MysteryTests.find(bot, "config:only");
        other.read();
        same(heard.size(), 0, "nobody hears about a table with nothing else in it");
    }

    // ---------------------------------------------------------------- Apotheosis

    /** One single item makes Apotheosis fail: only that one comes without affixes, and the next one has some again. */
    private static void oneFails(Scene scene) {
        ServerPlayer player = scene.bot().player();
        ItemStack golden = new ItemStack(Items.GOLDEN_SWORD);
        // Dice that break as soon as Apotheosis throws them, like a mistake in some affix would.
        RandomSource broken = (RandomSource) java.lang.reflect.Proxy.newProxyInstance(RandomSource.class.getClassLoader(), new Class<?>[] {RandomSource.class}, (proxy, method, args) -> { throw new IllegalStateException("on purpose"); });
        java.util.Set<?> warned = (java.util.Set<?>) Mods.get(Mods.type("com.drehverschluss.tradescope.compat.apotheosis.AffixDice"), "WARNED");
        warned.clear();
        for (int i = 0; i < 3; i++) {
            check(Services.PLATFORM.withAffixes(golden.copy(), broken, scene.level, player) == null, "this one comes without");
            same(warned.size(), 1, "it really failed, and there is one line in the log for it");
            ItemStack other = Services.PLATFORM.withAffixes(new ItemStack(Items.IRON_SWORD), RandomSource.create(i), scene.level, player);
            check(other != null && Services.PLATFORM.hasAffixes(other) && Services.PLATFORM.givesAffixes(), "the next one has some: " + other);
        }
        check(Services.PLATFORM.withAffixes(golden.copy(), RandomSource.create(1), scene.level, player) != null, "even the same item works again");
    }

    /** Apotheosis fails with one player: only this time it is the first tier, for this player and for nobody else. */
    private static void tierFails(Scene scene) {
        ServerPlayer player = scene.bot().player();
        MysteryModsTests.tier(player, "SUMMIT");
        same(Services.PLATFORM.worldTier(player), 4, "the world tier");
        boolean[] broken = {false};
        var trouble = new net.neoforged.neoforge.common.util.FakePlayer(scene.level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Trouble")) {
            @Override
            public net.minecraft.server.MinecraftServer getServer() {
                if (broken[0]) throw new IllegalStateException("on purpose");
                return super.getServer();
            }
        };
        MysteryModsTests.tier(trouble, "ASCENT");
        java.util.Set<?> warned = (java.util.Set<?>) Mods.get(Mods.type("com.drehverschluss.tradescope.compat.apotheosis.WorldTiers"), "WARNED");
        warned.clear();
        broken[0] = true;
        for (int i = 0; i < 3; i++) same(Services.PLATFORM.worldTier(trouble), 1, "the first one if nobody can say it");
        same(warned.size(), 1, "it really failed, and there is one line in the log");
        same(Services.PLATFORM.worldTier(player), 4, "everybody else as before");
        broken[0] = false;
        same(Services.PLATFORM.worldTier(trouble), 3, "and it is asked again");
    }

    // ---------------------------------------------------------------- the window, and what packs choose

    private static MysteryDraft draft(Scene scene, Bot bot, String id) {
        return new MysteryDraft(bot.mystery(MysteryRequest.open(id)).view().orElseThrow(), scene.level.registryAccess());
    }

    private static Bot creative(Scene scene) {
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        bot.player().setGameMode(GameType.CREATIVE);
        bot.read();
        return bot;
    }

    private static MysteryAnswer send(Bot bot, MysteryDraft draft, MysteryRequest.Action action) {
        return bot.mystery(new MysteryRequest(action, draft.view.id(), false, "", draft.json().toString(), draft.oddsText(), draft.base()));
    }

    private static void window(Scene scene) {
        own(scene, Map.of("mystery/bow.json", BOW_TABLE + "}"));
        MysteryFiles.tick(scene.level.getServer());
        Bot bot = creative(scene);
        MysteryDraft draft = draft(scene, bot, "config:bow");
        same(draft.mods().power(), power(), "the window knows whether there are levels");
        check(!draft.hasOwnOdds() && !draft.isChanged(), "as it is in the file");
        draft.change(odds -> AFFIXES ? odds.withAffixes(new Fraction(40, 100)) : odds.withEnchanted(new Fraction(40, 100)));
        same(draft.hasOwnOdds(), !AFFIXES, "enchantments on a table are always only for these goods");
        same(send(bot, draft, MysteryRequest.Action.SAVE).kind(), MysteryAnswer.Kind.SAVED, "saved");
        MysteryGoods goods = MysteryFiles.find("config:bow");
        same(AFFIXES ? goods.odds().affixes() : goods.odds().enchanted(), new Fraction(2, 5), "it counts");
        same(goods("weapon").odds().enchanted(), new Fraction(1, 2), "other goods are as before");
        String file = Files.all().get(AFFIXES ? "mystery.json" : "mystery/bow.json");
        check(!file.contains("chances") && file.contains(AFFIXES ? "affixes" : "enchanted"), "only what a table has: " + file);
        if (!power()) {
            check(!file.contains("power_level"), "nothing about levels: " + file);
            return;
        }
        draft = draft(scene, bot, "tradescope:weapon");
        draft.setOwnOdds(true);
        draft.change(odds -> odds.withPower(new Power(Mode.FIXED, 2, 4)));
        MysteryAnswer tried = send(bot, draft, MysteryRequest.Action.TRY);
        same(new java.util.TreeSet<>(tried.trial().orElseThrow().levels().keySet()).toString(), "[2, 3, 4]", "a try shows the levels");
        same(tried.trial().orElseThrow().levels().values().stream().mapToInt(Integer::intValue).sum(), 1000, "all of them");
        same(send(bot, draft, MysteryRequest.Action.SAVE).kind(), MysteryAnswer.Kind.SAVED, "saved");
        same(goods("weapon").odds().power() + " " + goods("tool").odds().power().equals(MysteryFiles.odds().power()), new Power(Mode.FIXED, 2, 4) + " true", "only these");
    }

    /** Dungeon Difficulty Addition writes level 1 into everything somebody carries. With the setting of the pack such a sword is an ordinary one, on level 2 it is not. */
    private static void carried(Scene scene) {
        var before = List.copyOf(com.drehverschluss.tradescope.config.ServerConfig.USUAL_CUSTOM_DATA.get());
        try {
            for (boolean set : new boolean[] {true, false}) {
                com.drehverschluss.tradescope.config.ServerConfig.USUAL_CUSTOM_DATA.set(set ? List.of("dd.rsf=1") : List.of());
                for (int level = 1; level < 3; level++) {
                    MysteryDraft draft = draft(scene, creative(scene), "");
                    ItemStack sword = new ItemStack(Items.IRON_SWORD);
                    var data = new net.minecraft.nbt.CompoundTag();
                    data.putInt("dd.rsf", level);
                    sword.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(data));
                    ItemStack copy = sword.copy();
                    var refused = draft.add(sword);
                    // A file cannot say what kind of number it is, so a sword with such data would not be the same any more: the window says so and leaves it out.
                    boolean ordinary = set && level == 1;
                    same(refused == null, ordinary, "level " + level + ", setting " + set + ": " + draft.json() + ", " + refused);
                    if (ordinary) check(draft.items().size() == 1 && !draft.items().getFirst().choice().exact(), "like any other one: " + draft.json());
                    check(ItemStack.matches(sword, copy), "it is only read");
                }
            }
        } finally {
            com.drehverschluss.tradescope.config.ServerConfig.USUAL_CUSTOM_DATA.set(before);
        }
    }

    /** Items a pack puts into the tag of a kind itself count always. Those that only come with a tag of another mod need a tier, as before. */
    private static void chosen(Scene scene) {
        own(scene, Map.of("mystery/tests.json", "{'kind':'#tradescope:random/tests'}"));
        MysteryGoods goods = MysteryFiles.find("config:tests");
        List<String> names = ((MysteryGoods.Content.Items) goods.content()).pot().tiers().values().stream().flatMap(List::stream).map(one -> one.thing().item().getRegisteredName()).sorted().toList();
        same(names.toString(), "[minecraft:brush, minecraft:iron_hoe, minecraft:shears]", "by name and with a tag, never what is forbidden");
        same(MysteryFiles.SERVER.known(Items.BRUSH), 0, "nobody has said how good a brush is");
        same(MysteryFiles.SERVER.tier(ResourceLocation.parse("tradescope:random/tool"), Items.BRUSH), 0, "and in other kinds it counts for nothing");
        MysteryDraft draft = draft(scene, creative(scene), "");
        draft.choose(draft.kinds().stream().filter(kind -> kind.id() != null && kind.id().getPath().equals("random/tests")).findFirst().orElseThrow());
        same(draft.items().stream().map(one -> one.choice().thing().item().getRegisteredName()).sorted().toList(), names, "the window shows the same");
    }
}
