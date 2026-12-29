package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.Report;
import com.drehverschluss.tradescope.trader.TraderExport;
import com.drehverschluss.tradescope.trader.TraderFileWriter;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.trader.Traders;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.storage.WorldData;

/** M: trader files. */
final class FileTests {
    private FileTests() {}

    static void register() {
        TestList.add("m1_without_files_like_vanilla", scene -> usualFeatures(scene, () -> withoutFiles(scene, false)));
        TestList.add("m1_without_files_like_vanilla_with_rebalanced_trades", scene -> withoutFiles(scene, true));
        TestList.add("m1_nothing_is_saved_without_files", FileTests::nothingSaved);
        TestList.add("m2_every_setting", FileTests::everySetting);
        TestList.add("m2_examples_in_the_description", FileTests::examples);
        TestList.add("m2_ids_do_not_depend_on_the_order", FileTests::ids);
        TestList.add("m2_tags", FileTests::tags);
        TestList.add("m3_wrong_files", FileTests::wrongFiles);
        TestList.add("m3_damaged_files_never_crash", FileTests::damagedFiles);
        TestList.add("m3_unknown_settings_are_kept", FileTests::unknownSettings);
        TestList.add("m4_config_wins_over_data_pack", FileTests::bothPlaces);
        TestList.add("m5_replace_and_add", FileTests::replaceAndAdd);
        TestList.add("m5_no_goods_left", FileTests::noGoodsLeft);
        TestList.add("m6_draw", FileTests::draw);
        TestList.add("m7_reroll_level_up_restock", FileTests::levels);
        TestList.add("m8_other_files_while_the_window_is_open", FileTests::openWindow);
        TestList.add("m8_other_files_with_a_result_in_the_vanilla_slot", FileTests::vanillaResult);
        TestList.add("m8_reload_command", FileTests::reload);
        TestList.add("m9_rolled_offers_follow_price_and_limit", FileTests::rolledOffers);
        TestList.add("m10_locked", FileTests::locked);
        TestList.add("m10_locked_in_the_vanilla_window", scene -> lockedVanilla(scene, false));
        TestList.add("m10_locked_for_a_client_without_tradescope", scene -> lockedVanilla(scene, true));
        TestList.add("m10_reasons", FileTests::reasons);
        TestList.add("m10_mistakes_do_not_unlock", FileTests::mistakesDoNotUnlock);
        TestList.add("m11_export_and_load_again", scene -> usualFeatures(scene, () -> export(scene)));
        TestList.add("m11_export_with_rebalanced_trades", FileTests::export);
        TestList.add("m11_export_command", FileTests::exportCommand);
        TestList.add("m11_maps_of_other_mods_never_search", scene -> usualFeatures(scene, () -> foreignMaps(scene)));
        TestList.add("m12_saved_with_the_villager", FileTests::saved);
        TestList.addWith("easy_villagers", "m12_picked_up_and_put_down", FileTests::pickedUp);
        TestList.addWith("easy_villagers", "m12_auto_trader_sells_nothing_locked", FileTests::autoTrader);
        TestList.add("m13_wandering_trader", scene -> groups(scene, "minecraft:wandering_trader"));
        TestList.addWith("goblintraders", "m13_goblin", scene -> groups(scene, "goblintraders:goblin_trader"));
    }

    /** The test server turns on every experiment of the game, also the rebalanced trades. A usual world has none of them. */
    static void usualFeatures(Scene scene, Runnable test) {
        WorldData world = scene.level.getServer().getWorldData();
        WorldDataConfiguration all = world.getDataConfiguration();
        world.setDataConfiguration(new WorldDataConfiguration(all.dataPacks(), FeatureFlags.DEFAULT_FLAGS));
        try {
            test.run();
        } finally {
            world.setDataConfiguration(all);
        }
    }

    static String text(Scene scene, List<MerchantOffer> offers) {
        MerchantOffers list = new MerchantOffers();
        list.addAll(offers);
        return MerchantOffers.CODEC.encodeStart(scene.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), list).getOrThrow().toString();
    }

    private static MerchantOffer only(Villager villager) {
        same(villager.getOffers().size(), 1, "offers");
        return villager.getOffers().getFirst();
    }

    private static Villager farmer(Scene scene, long seed) {
        return seeded(scene, VillagerProfession.FARMER, 1, seed);
    }

    /** A file for the farmer with these entries on level 1. */
    private static String farmer(String level) {
        return "{ 'trader': 'minecraft:farmer', 'levels': { '1': { " + level + " } } }";
    }

    static Report good(Scene scene, String... files) {
        Report report = Files.use(scene, files);
        check(report.problems().isEmpty(), "problems: " + report.problems());
        return report;
    }

    /** Not in the world, with offers from this seed. */
    static Villager seeded(Scene scene, VillagerProfession profession, int level, long seed) {
        Villager villager = EntityType.VILLAGER.create(scene.level);
        villager.setPos(scene.origin.getX(), scene.origin.getY(), scene.origin.getZ());
        villager.setVillagerData(new VillagerData(VillagerType.PLAINS, profession, level));
        villager.getRandom().setSeed(seed);
        return villager;
    }

    /** What the game does without Tradescope, written down once more: two entries of the level, drawn one after the other. */
    private static List<MerchantOffer> vanilla(AbstractVillager merchant, VillagerTrades.ItemListing[] listings, int count) {
        List<VillagerTrades.ItemListing> left = new ArrayList<>(List.of(listings));
        List<MerchantOffer> offers = new ArrayList<>();
        while (offers.size() < count && !left.isEmpty()) {
            MerchantOffer offer = left.remove(merchant.getRandom().nextInt(left.size())).getOffer(merchant, merchant.getRandom());
            if (offer != null) offers.add(offer);
        }
        return offers;
    }

    /** The same seed gives the same offers as the game itself, or as Villager API for its professions. */
    private static void withoutFiles(Scene scene, boolean rebalanced) {
        TreeMap<String, Long> digests = new TreeMap<>();
        for (VillagerProfession profession : BuiltInRegistries.VILLAGER_PROFESSION) {
            ResourceLocation id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
            if (id.getPath().equals("cartographer") || id.getPath().equals("oceanographer") || id.getPath().equals("explorer")) continue; // maps search the world
            if (id.getPath().equals("nitwit")) continue; // has a file in the data pack of the tests
            StringBuilder all = new StringBuilder();
            for (int level = 1; level <= 5; level++) for (long seed = 1; seed <= 20; seed++) {
                String rolled = text(scene, seeded(scene, profession, level, seed).getOffers());
                all.append(rolled);
                Villager twin = seeded(scene, profession, level, seed);
                twin.setOffers(new MerchantOffers());
                boolean api = Mods.loaded("villagerapi") && (boolean) Mods.call(Mods.type("com.frikinjay.villagerapi.villagerpack.VillagerPackTradeSelector"), "addOffers", twin);
                Int2ObjectMap<VillagerTrades.ItemListing[]> table = rebalanced && VillagerTrades.EXPERIMENTAL_TRADES.containsKey(profession)
                    ? VillagerTrades.EXPERIMENTAL_TRADES.get(profession) : VillagerTrades.TRADES.get(profession);
                List<MerchantOffer> expected = api ? twin.getOffers() : table == null || table.get(level) == null ? List.of() : vanilla(twin, table.get(level), 2);
                same(rolled, text(scene, expected), id + " level " + level + " seed " + seed);
            }
            digests.put(id.toString(), sum(all.toString()));
        }
        TestMod.LOG.info("[OFFERS] rebalanced {}: {}", rebalanced, digests);
        check(digests.size() > 10, "professions");
    }

    static long sum(String text) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8));
            return Long.parseUnsignedLong(HexFormat.of().formatHex(hash, 0, 6), 16);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void nothingSaved(Scene scene) {
        CompoundTag saved = new CompoundTag();
        farmer(scene, 1).addAdditionalSaveData(saved);
        check(!saved.toString().contains("tradescope"), "Tradescope left something in the save: " + saved);
    }

    // ---------------------------------------------------------------- the format

    private static void everySetting(Scene scene) {
        good(scene, "farmer", farmer("""
            'sells': [
              { 'item': 'minecraft:bread', 'price': 3 },
              { 'item': 'minecraft:cake', 'count': 1, 'price': 5, 'extra': { 'item': 'minecraft:egg', 'count': 7 }, 'limit': 3, 'xp': 9, 'price_multiplier': 0.2, 'id': 'cake' },
              { 'item': 'minecraft:gold_ingot', 'count': 2, 'extra': { 'item': 'minecraft:iron_ingot', 'count': 3 } },
              { 'item': 'minecraft:diamond', 'extra': [ 'minecraft:apple', { 'item': 'minecraft:stick', 'count': 4 } ] },
              { 'item': 'minecraft:netherite_ingot', 'price': 100 },
              { 'item': 'minecraft:potion', 'components': { 'minecraft:potion_contents': { 'potion': 'minecraft:strong_healing' } }, 'price': 6 },
              { 'item': 'minecraft:enchanted_book[stored_enchantments={levels:{\\"minecraft:mending\\":1}}]', 'price': 30, 'extra': 'minecraft:book' },
              { 'item': 'minecraft:apple', 'components': { 'minecraft:custom_name': '\\"Red one\\"' }, 'price': 2 } ],
            'buys': [
              { 'item': 'minecraft:wheat', 'count': 20, 'price': 1 },
              { 'item': 'minecraft:potion[potion_contents={potion:\\"minecraft:water\\"}]', 'price': 2, 'extra': { 'item': 'minecraft:glass', 'count': 2 }, 'limit': 5, 'xp': 0 } ]"""));
        List<String> offers = farmer(scene, 1).getOffers().stream().map(offer -> Deals.text(offer) + " limit " + offer.getMaxUses() + " xp " + offer.getXp() + " x" + offer.getPriceMultiplier()).toList();
        same(offers.size(), 10, "offers");
        same(offers.get(0), "3 minecraft:emerald -> 1 minecraft:bread limit 12 xp 1 x0.05", "defaults");
        same(offers.get(1), "5 minecraft:emerald + 7 minecraft:egg -> 1 minecraft:cake limit 3 xp 9 x0.2", "all values");
        same(offers.get(2), "3 minecraft:iron_ingot -> 2 minecraft:gold_ingot limit 12 xp 1 x0.05", "swap");
        same(offers.get(3), "1 minecraft:apple + 4 minecraft:stick -> 1 minecraft:diamond limit 12 xp 1 x0.05", "swap with two items");
        same(offers.get(4), "64 minecraft:emerald + 36 minecraft:emerald -> 1 minecraft:netherite_ingot limit 12 xp 1 x0.05", "high price");
        same(offers.get(8), "20 minecraft:wheat -> 1 minecraft:emerald limit 16 xp 2 x0.05", "defaults of a wanted item");
        List<MerchantOffer> all = farmer(scene, 1).getOffers();
        same(all.get(5).getResult().getHoverName().getString(), "Potion of Healing", "potion");
        same(all.get(6).getResult().get(DataComponents.STORED_ENCHANTMENTS).size(), 1, "enchantment");
        same(all.get(7).getResult().getHoverName().getString(), "Red one", "name");
        MerchantOffer water = all.get(9);
        check(water.satisfiedBy(PotionContents.createItemStack(Items.POTION, Potions.WATER), new ItemStack(Items.GLASS, 2)), "water is wanted");
        check(!water.satisfiedBy(PotionContents.createItemStack(Items.POTION, Potions.HEALING), new ItemStack(Items.GLASS, 2)), "healing is not wanted");
        same(water.getXp(), 0, "no experience");

        // Every offer can be traded for real.
        Bot bot = scene.bot();
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        for (int i = 0; i < villager.getOffers().size(); i++) {
            MerchantOffer offer = villager.getOffers().get(i);
            bot.player().getInventory().clearContent();
            bot.set(12, offer.getItemCostA().itemStack().copyWithCount(offer.getCostA().getCount()));
            if (!offer.getCostB().isEmpty()) bot.set(13, offer.getCostB().copy());
            bot.tick();
            scene.trade(Deals.text(offer), bot, TradeReason.OK, Deals.picked(bot, i, 1, new int[36]));
        }
    }

    /** The complete files in docs/trader-files.md. */
    private static void examples(Scene scene) {
        String text;
        try {
            text = java.nio.file.Files.readString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("../../../docs/trader-files.md").normalize());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        int files = 0;
        for (String block : text.replace("\r", "").split("```json\n")) {
            String json = block.substring(0, Math.max(0, block.indexOf("```")));
            if (!json.contains("\"trader\"") || json.contains("\"price\": 0.")) continue; // prices between whole emeralds need coins, see coin34
            good(scene, "example", json);
            files++;
        }
        same(files, 6, "examples");
    }

    private static List<String> entryIds(Scene scene) {
        return farmer(scene, 1).getOffers().stream().map(offer -> OfferMark.of(offer).entry()).sorted().toList();
    }

    private static void ids(Scene scene) {
        String a = "{ 'item': 'minecraft:bread', 'price': 1 }", b = "{ 'item': 'minecraft:bread', 'count': 5, 'price': 4 }", c = "{ 'item': 'minecraft:cake', 'price': 1 }",
            d = "{ 'item': 'minecraft:potion', 'components': { 'potion_contents': { 'potion': 'minecraft:water' } }, 'price': 1 }", e = "{ 'item': 'minecraft:potion[potion_contents={potion:water}]', 'price': 1 }",
            f = "{ 'id': 'mine', 'item': 'minecraft:cake', 'price': 9 }";
        good(scene, "farmer", farmer("'sells': [" + String.join(",", a, b, c, d, f) + "]"));
        List<String> ids = entryIds(scene);
        same(new java.util.HashSet<>(ids).size(), 5, "different ids: " + ids);
        check(ids.contains("1/sells/minecraft:cake") && ids.contains("mine"), "readable ids: " + ids);
        good(scene, "farmer", farmer("'sells': [" + String.join(",", f, d, c, b, a) + "]"));
        same(entryIds(scene), ids, "other order");
        good(scene, "farmer", farmer("'sells': [" + String.join(",", f, e, c, b, a) + "]"));
        same(entryIds(scene), ids, "the other way to write a potion");
        good(scene, "farmer", farmer("'sells': [ { 'item': 'minecraft:cake', 'price': 60, 'limit': 1 } ]"));
        same(entryIds(scene), List.of("1/sells/minecraft:cake"), "other price");
        good(scene, "farmer", farmer("'sells': [" + a + "," + a + "]"));
        same(entryIds(scene).size(), 2, "the very same entry twice");
        same(Files.use(scene, "farmer", farmer("'sells': [" + f + "," + f + "]")).problems().size(), 1, "id used twice");
    }

    private static void tags(Scene scene) {
        good(scene, "farmer", farmer("'pick_buys': 1, 'buys': [ { 'tag': 'minecraft:coals', 'count': 24, 'price': 1 } ]"));
        same(farmer(scene, 1).getOffers().stream().map(offer -> "" + offer.getCostA()).toList(), List.of("24 minecraft:coal", "24 minecraft:charcoal"), "every item of the tag");
        good(scene, "farmer", farmer("'sells': [ { 'tag': '#minecraft:coals', 'count': 2, 'price': 1 } ]"));
        java.util.Set<String> sold = new java.util.TreeSet<>();
        for (int seed = 0; seed < 40; seed++) sold.add("" + only(farmer(scene, seed * 7919L)).getResult());
        same(sold.toString(), "[2 minecraft:charcoal, 2 minecraft:coal]", "one item of the tag at random");
        Report large = Files.use(scene, "farmer", farmer("'buys': [ { 'tag': 'minecraft:planks', 'price': 1 }, { 'tag': 'minecraft:stairs', 'price': 1 } ]"));
        check(large.problems().stream().anyMatch(problem -> problem.contains("levels.1.buys[2].tag") && problem.contains("16")), "a large tag is reported: " + large.problems());
        long stairs = farmer(scene, 1).getOffers().stream().filter(offer -> offer.getBaseCostA().is(net.minecraft.tags.ItemTags.STAIRS)).count();
        same(stairs, 16L, "items of a large tag");
    }

    private static void wrongFiles(Scene scene) {
        String fine = "{ 'item': 'minecraft:bread', 'price': 1 }";
        String[][] wrong = {
            {"{ 'item': 'minecraft:braed', 'price': 1 }", "minecraft:braed"}, {"{ 'item': 'Bread!', 'price': 1 }", "Bread!"}, {"{ 'price': 1 }", "exactly one of"},
            {"{ 'item': 'minecraft:bread', 'tag': 'c:crops', 'price': 1 }", "exactly one of"}, {"{ 'item': 'minecraft:bread' }", "price"}, {"{ 'item': 'minecraft:bread', 'price': 0 }", "from 1 to"},
            {"{ 'item': 'minecraft:bread', 'price': -3 }", "from 1 to"}, {"{ 'item': 'minecraft:bread', 'price': 'one' }", "whole number"},
            {"{ 'item': 'minecraft:bread', 'price': 129 }", "from 1 to 128"}, {"{ 'item': 'minecraft:bread', 'price': 65, 'extra': 'minecraft:egg' }", "from 1 to 64"},
            {"{ 'item': 'minecraft:bread', 'price': 1, 'extra': [ 'minecraft:egg', 'minecraft:apple' ] }", "room for two"}, {"{ 'item': 'minecraft:bread', 'extra': [ 'minecraft:egg', 'minecraft:apple', 'minecraft:stick' ] }", "room for two"},
            {"{ 'item': 'minecraft:bread', 'count': 65, 'price': 1 }", "from 1 to 64"}, {"{ 'item': 'minecraft:diamond_sword', 'count': 2, 'price': 1 }", "a slot can't hold more"}, {"{ 'item': 'minecraft:air', 'price': 1 }", "air"},
            {"{ 'tag': 'minecraft:nothing_like_this', 'price': 1 }", "item tag minecraft:nothing_like_this"}, {"{ 'item': 'minecraft:potion', 'components': { 'minecraft:nonsense': 1 }, 'price': 1 }", "components"},
            {"{ 'item': 'minecraft:potion[potion_contents=', 'price': 1 }", "item"}, {"{ 'item': 'minecraft:bread', 'price': 1, 'limit': 0 }", "limit"}, {"{ 'item': 'minecraft:bread', 'price': 1, 'xp': -1 }", "xp"},
            {"{ 'item': 'minecraft:bread', 'price': 1, 'extra': { 'tag': 'c:crops' } }", "extra"}, {"17", "expected {"}, {"null", "expected {"}, {"{ 'item': 5, 'price': 1 }", "text in quotes"},
            {"{ 'item': 'minecraft:bread', 'price': 1, 'requires': 'Not An Id' }", "requires"}, {"{ 'item': 'minecraft:bread', 'price': 9999999999999999999999 }", "whole number"}
        };
        for (String[] one : wrong) {
            Report report = Files.use(scene, "farmer", farmer("'sells': [ " + fine + ", " + one[0] + " ]"));
            same(report.problems().size(), 1, one[0] + ": " + report.problems());
            String problem = report.problems().getFirst();
            check(problem.contains("farmer.json") && problem.contains("levels.1.sells[2]") && problem.contains(one[1]), one[0] + " says " + problem);
            same("" + only(farmer(scene, 1)).getResult(), "1 minecraft:bread", "the rest counts, after " + one[0]);
        }
        String[][] small = { // a mistake that does not cost the entry
            {"'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'chance': 'sometimes' } ]", "chance"}, {"'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'chance': 'rare' } ]", "no effect"},
            {"'pick_sells': 'two', 'sells': [ " + fine + " ]", "pick_sells"}, {"'pick': 1, 'pick_sells': 1, 'sells': [ " + fine + " ]", "pick"}, {"'pcik_sells': 1, 'sells': [ " + fine + " ]", "unknown setting"},
            {"'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'requires': 'minecraft:nether/roof' } ]", "advancement minecraft:nether/roof doesn't exist"}, {"'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'requires_text': 'x' } ]", "no effect"},
            {"'buys': 5, 'sells': [ " + fine + " ]", "buys"}, {"'group_chance': 2, 'sells': [ " + fine + " ]", "from 0 to 1"},
            {"'sells': [ { 'item': 'minecraft:bread', 'price': 1.5 } ]", "whole emeralds without coins, 1.5 counts as 2"}, {"'buys': [ { 'item': 'minecraft:apple', 'price': 0.5 } ], 'sells': [ " + fine + " ]", "only works with coins"}
        };
        for (String[] one : small) {
            Report report = Files.use(scene, "farmer", farmer(one[0]));
            same(report.problems().size(), 1, one[0] + ": " + report.problems());
            check(report.problems().getFirst().contains(one[1]), one[0] + " says " + report.problems());
            same("" + only(farmer(scene, 1)).getResult(), "1 minecraft:bread", one[0]);
        }
        String usual = text(scene, farmer(scene, 1).getOffers());
        for (String file : new String[] {"", "{", "[]", "5", "{ 'trader': 'minecraft:farmer' }", "{ 'trader': 'minecraft:framer', 'levels': {} }", "{ 'levels': {} }", "{ 'trader': 7 }",
            "{ 'trader': 'minecraft:farmer', 'levels': [] }", "{ 'trader': 'minecraft:farmer', 'levels': { '9': {} } }", "{ 'trader': 'minecraft:farmer', 'levels': { '1': 3 } }"}) {
            same(Files.use(scene, "farmer", file).problems().isEmpty(), false, "reported: " + file);
            Files.clear(scene);
            usual = text(scene, farmer(scene, 1).getOffers());
            Files.use(scene, "farmer", file);
            same(text(scene, farmer(scene, 1).getOffers()), usual, "normal offers with " + file);
        }
        Report twice = Files.use(scene, "a", farmer("'sells': [ " + fine + " ]"), "b", farmer("'sells': [ { 'item': 'minecraft:cake', 'price': 1 } ]"));
        check(twice.problems().size() == 1 && twice.problems().getFirst().contains("has a file already"), "two files for one trader: " + twice.problems());
        Report missing = Files.use(scene, "farmer", farmer("'sells': [ " + fine + ", { 'item': 'notthere:thing', 'price': 1 }, { 'tag': 'notthere:things', 'price': 1 } ]"),
            "other", "{ 'trader': 'notthere:trader', 'levels': {} }");
        check(missing.problems().isEmpty() && missing.skipped().keySet().equals(java.util.Set.of("notthere")), "a missing mod is no problem: " + missing.problems() + missing.skipped());
        same(farmer(scene, 1).getOffers().size(), 1, "the rest counts without the mod");
        Report bom = Files.use(scene, "farmer", "\uFEFF" + farmer("'sells': [ " + fine + " ]"));
        check(bom.problems().isEmpty(), "a file from the Windows editor: " + bom.problems());
    }

    /** Cuts, doubles and exchanges pieces of a good file. */
    private static void damagedFiles(Scene scene) {
        String good = farmer("""
            'group_chance': 0.5, 'pick_sells': [1, 2], 'sells': [ { 'item': 'minecraft:bread', 'count': 6, 'price': 1, 'limit': 16 },
            { 'item': 'minecraft:potion', 'components': { 'potion_contents': { 'potion': 'water' } }, 'price': 5, 'extra': { 'item': 'minecraft:gold_ingot', 'count': 2 }, 'chance': 'rare', 'requires': 'minecraft:nether/root' },
            { 'original': '1/ItemsForEmeralds/bread', 'price': 3 } ], 'pick_buys': 1, 'buys': [ { 'tag': 'c:crops', 'count': 24, 'price': 1, 'tooltip': [ 'a', 'b' ] } ]""");
        String[] pieces = {"{", "}", "[", "]", ",", ":", "'", "null", "true", "-1", "1e99", "''", "{}", "[]", "'minecraft:bread'", "'x'", "0", "99999999999"};
        Random random = new Random(5);
        int problems = 0;
        for (int i = 0; i < 1500; i++) {
            StringBuilder text = new StringBuilder(good);
            for (int n = 1 + random.nextInt(3); n > 0; n--) {
                int from = random.nextInt(text.length()), to = Math.min(text.length(), from + random.nextInt(12));
                String piece = pieces[random.nextInt(pieces.length)];
                switch (random.nextInt(3)) {
                    case 0 -> text.delete(from, to);
                    case 1 -> text.insert(from, piece);
                    default -> text.replace(from, to, piece);
                }
            }
            try {
                if (!Files.use(scene, "farmer", text.toString()).problems().isEmpty()) problems++;
                farmer(scene, i).getOffers();
            } catch (RuntimeException e) {
                throw new IllegalStateException("file: " + text, e);
            }
        }
        check(problems > 1000, "problems were reported: " + problems);
    }

    private static void unknownSettings(Scene scene) {
        String text = farmer("'later': { 'a': [1, 2] }, 'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'later_too': true }, { 'item': 'notthere:thing', 'price': 2 } ]").replace("'levels'", "'note': 'keep me', 'levels'");
        Report report = Files.use(scene, "farmer", text);
        same(report.problems().size(), 3, "reported: " + report.problems());
        var raw = TraderFiles.file(ResourceLocation.parse("minecraft:farmer")).raw();
        same(com.google.gson.JsonParser.parseString(TraderFileWriter.write(raw)), com.google.gson.JsonParser.parseString(text.replace('\'', '"')), "written again");
    }

    // ---------------------------------------------------------------- which file counts

    private static void bothPlaces(Scene scene) {
        Files.use(scene);
        MerchantOffer fromPack = only(seeded(scene, VillagerProfession.NITWIT, 1, 1));
        same(Deals.text(fromPack), "7 minecraft:emerald -> 1 minecraft:stick", "data pack");
        good(scene, "sub/folder", "{ 'trader': 'minecraft:nitwit', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:stick', 'price': 2 } ] } } }");
        same(Deals.text(only(seeded(scene, VillagerProfession.NITWIT, 1, 1))), "2 minecraft:emerald -> 1 minecraft:stick", "config folder");
        check(TraderFiles.file(ResourceLocation.parse("minecraft:nitwit")).source().equals("config/tradescope/traders/sub/folder.json"), "the source is known");
    }

    private static void replaceAndAdd(Scene scene) {
        String usual = text(scene, farmer(scene, 3).getOffers()), usualSecond = text(scene, seeded(scene, VillagerProfession.FARMER, 2, 3).getOffers());
        String file = farmer("'sells': [ { 'item': 'minecraft:stick', 'price': 2 } ]");
        good(scene, "farmer", file);
        same("" + only(farmer(scene, 3)).getResult(), "1 minecraft:stick", "replaced");
        same(text(scene, seeded(scene, VillagerProfession.FARMER, 2, 3).getOffers()), usualSecond, "a level that is not in the file");
        good(scene, "farmer", file.replace("'levels'", "'mode': 'add', 'levels'"));
        List<MerchantOffer> added = farmer(scene, 3).getOffers();
        same(added.size(), 3, "added");
        same("" + added.get(2).getResult(), "1 minecraft:stick", "added offer");
        same(text(scene, added.subList(0, 2)), usual, "the normal ones are the same as before");
        good(scene, "farmer", file.replace("'levels': { ", "'levels': { '2': {}, "));
        same(seeded(scene, VillagerProfession.FARMER, 2, 3).getOffers().size(), 0, "a level that is empty on purpose");
    }

    private static void noGoodsLeft(Scene scene) {
        String usual = text(scene, farmer(scene, 3).getOffers());
        Report report = Files.use(scene, "farmer", farmer("'sells': [ { 'item': 'minecraft:braed', 'price': 1 } ]"));
        same(report.problems().size(), 2, "both are reported: " + report.problems());
        same(text(scene, farmer(scene, 3).getOffers()), usual, "normal offers");
        Files.use(scene, "farmer", farmer("'sells': [ { 'item': 'minecraft:braed', 'price': 1 } ]").replace("'levels': { ", "'levels': { '2': { 'sells': [ { 'item': 'minecraft:stick', 'price': 1 } ] }, "));
        same(text(scene, farmer(scene, 3).getOffers()), usual, "normal offers for the level without goods");
    }

    // ---------------------------------------------------------------- rolling

    private static void draw(Scene scene) {
        good(scene, "farmer", farmer("""
            'pick_sells': 2, 'sells': [ { 'item': 'minecraft:stone', 'price': 1, 'chance': 'rare' }, { 'item': 'minecraft:dirt', 'price': 1 }, { 'item': 'minecraft:sand', 'price': 1, 'chance': 'often' } ],
            'pick_buys': [1, 3], 'buys': [ { 'item': 'minecraft:coal', 'price': 1 }, { 'item': 'minecraft:flint', 'price': 1 }, { 'item': 'minecraft:clay', 'price': 1 }, { 'item': 'minecraft:bone', 'price': 1 } ]"""));
        Map<String, Integer> counts = new TreeMap<>();
        Villager villager = farmer(scene, 42);
        int rolls = 20_000;
        for (int i = 0; i < rolls; i++) {
            villager.setOffers(null);
            List<MerchantOffer> offers = villager.getOffers();
            long goods = offers.stream().filter(offer -> offer.getBaseCostA().is(Items.EMERALD)).count(), wants = offers.size() - goods;
            check(goods == 2 && wants >= 1 && wants <= 3, "drawn " + goods + " and " + wants);
            same(offers.stream().map(offer -> OfferMark.of(offer).entry()).distinct().count(), (long) offers.size(), "every entry at most once");
            counts.merge("wants " + wants, 1, Integer::sum);
            for (MerchantOffer offer : offers) if (offer.getBaseCostA().is(Items.EMERALD)) counts.merge("" + offer.getResult().getItem(), 1, Integer::sum);
        }
        // Weights 1, 4 and 12, two of them drawn: calculated by hand.
        near(counts.get("minecraft:stone"), rolls * (1 / 17.0 + 4 / 17.0 * 1 / 13.0 + 12 / 17.0 * 1 / 5.0), "rare");
        near(counts.get("minecraft:dirt"), rolls * (4 / 17.0 + 1 / 17.0 * 4 / 16.0 + 12 / 17.0 * 4 / 5.0), "normal");
        near(counts.get("minecraft:sand"), rolls * (12 / 17.0 + 1 / 17.0 * 12 / 16.0 + 4 / 17.0 * 12 / 13.0), "often");
        for (int n = 1; n <= 3; n++) near(counts.get("wants " + n), rolls / 3.0, "range " + n);

        good(scene, "farmer", farmer("'pick': 2, 'sells': [ { 'item': 'minecraft:stone', 'price': 1 }, { 'item': 'minecraft:dirt', 'price': 1 } ], 'buys': [ { 'item': 'minecraft:coal', 'price': 1 } ]"));
        for (int seed = 0; seed < 50; seed++) same(farmer(scene, seed).getOffers().size(), 2, "both lists together");
        good(scene, "farmer", farmer("'pick_sells': 9, 'sells': [ { 'item': 'minecraft:stone', 'price': 1 } ], 'pick_buys': 0, 'buys': [ { 'item': 'minecraft:coal', 'price': 1 } ]"));
        same(farmer(scene, 1).getOffers().size(), 1, "more than there are, and none");
    }

    private static void near(int actual, double expected, String what) {
        check(Math.abs(actual - expected) < 5 * Math.sqrt(expected), what + ": " + actual + ", expected about " + Math.round(expected));
    }

    private static void levels(Scene scene) {
        good(scene, "farmer", """
            { 'trader': 'minecraft:farmer', 'levels': { '1': { 'pick_sells': 1, 'sells': [ { 'item': 'minecraft:stone', 'price': 1, 'xp': 5 }, { 'item': 'minecraft:dirt', 'price': 1, 'xp': 5 } ] },
              '2': { 'sells': [ { 'item': 'minecraft:gold_ingot', 'price': 2 } ] } } }""");
        Bot bot = scene.bot();
        Scene.stock(bot);
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        java.util.Set<String> seen = new java.util.TreeSet<>();
        for (int i = 0; i < 40; i++) scene.step("roll", () -> {
            same(bot.reroll(), TradeReason.OK, "reroll");
            seen.add("" + only(villager).getResult());
        });
        same(seen.toString(), "[1 minecraft:dirt, 1 minecraft:stone]", "rolled goods");
        scene.trade("buy", bot, TradeReason.OK, Deals.line(bot, 0, 2));
        same(bot.reroll(), TradeReason.REROLL_HAS_EXPERIENCE, "no reroll after a trade");
        MerchantOffer first = villager.getOffers().getFirst();
        scene.step("close", bot::close);
        Mods.call(villager, "increaseMerchantCareer");
        same(villager.getOffers().size(), 2, "offers after the level up");
        check(villager.getOffers().getFirst() == first && first.getUses() == 2, "the old offer is still there");
        same(Deals.text(villager.getOffers().get(1)), "2 minecraft:emerald -> 1 minecraft:gold_ingot", "new offer of level 2");
        villager.restock();
        same(first.getUses(), 0, "stock after the restock");
        same(first.getDemand(), 2 - 10, "demand like in vanilla");
    }

    // ---------------------------------------------------------------- changes

    private static final String BREAD = "'sells': [ { 'item': 'minecraft:bread', 'count': 6, 'price': %d, 'limit': %d }, { 'item': 'minecraft:cake', 'price': 2 } ], 'buys': [ { 'item': 'minecraft:wheat', 'count': %d, 'price': 1 } ]";

    private static void openWindow(Scene scene) {
        good(scene, "farmer", farmer(String.format(BREAD, 1, 16, 20)));
        Bot bot = scene.bot();
        Scene.stock(bot);
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        scene.trade("before", bot, TradeReason.OK, Deals.line(bot, 0, 3));
        TradeRequest table = bot.request(List.of(Deals.line(bot, 0, 2), Deals.line(bot, 1, 1), Deals.line(bot, 2, 1, Deals.use(bot, 9, 20))));
        int updates = bot.client.updates;
        good(scene, "farmer", farmer(String.format(BREAD, 4, 5, 10)));
        bot.read();
        same("" + bot.client.vanilla.getFirst().getCostA(), "4 minecraft:emerald", "the client sees the new price");
        same(bot.client.vanilla.getFirst().getUses(), 3, "used stock");
        same(scene.trade("the old table", bot, table), TradeReason.OFFERS_CHANGED, "old prices");
        same(Deals.text(bot.client.answers.getLast().offers().getFirst()), "4 minecraft:emerald -> 6 minecraft:bread", "the answer has the new price");
        scene.trade("too much for the new limit", bot, TradeReason.NOT_ENOUGH_STOCK, Deals.line(bot, 0, 3));
        scene.trade("new price", bot, TradeReason.OK, Deals.line(bot, 0, 2), Deals.line(bot, 2, 1, Deals.use(bot, 9, 10)));
        same(villager.getOffers().getFirst().getUses(), 5, "stock");
        // Same prices, but locked now: the old request fits every number and must still be refused.
        TradeRequest cake = bot.request(List.of(Deals.line(bot, 1, 1)));
        good(scene, "farmer", farmer(String.format(BREAD, 4, 5, 10).replace("'price': 2 }", "'price': 2, 'requires': '" + Files.ADVANCEMENT + "' }")));
        bot.read();
        check(bot.client.updates > updates && bot.client.state.infos().get(1).isLocked(), "the client knows about the lock");
        same(scene.trade("locked meanwhile", bot, cake), TradeReason.LOCKED, "lock");
        Files.use(scene);
        scene.trade("without files the rolled offers stay", bot, TradeReason.OK, Deals.line(bot, 2, 1, Deals.use(bot, 9, 10)));
        scene.trade("and what was locked stays locked", bot, TradeReason.LOCKED, Deals.line(bot, 1, 1));
    }

    /** The payment lies in the vanilla slots and the result next to it when the price goes up. */
    private static void vanillaResult(Scene scene) {
        good(scene, "farmer", farmer(String.format(BREAD.replace("'price': 2", "'price': 60"), 1, 16, 20)));
        Bot bot = scene.bot();
        bot.set(9, new ItemStack(Items.EMERALD, 3));
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        scene.step("vanilla picks", () -> bot.selectOffer(0));
        check(bot.player().containerMenu.getSlot(2).getItem().is(Items.BREAD), "the result is there");
        good(scene, "farmer", farmer(String.format(BREAD.replace("'price': 2", "'price': 60"), 4, 16, 20)));
        check(bot.player().containerMenu.getSlot(2).getItem().isEmpty(), "the result for the old price is gone");
        scene.step("vanilla takes", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
        same(villager.getOffers().getFirst().getUses(), 0, "nothing was sold for the old price");
        good(scene, "farmer", farmer(String.format(BREAD.replace("'price': 2", "'price': 60"), 2, 16, 20)));
        scene.step("vanilla takes for the new price", () -> bot.click(2, 0, ClickType.PICKUP));
        same(villager.getOffers().getFirst().getUses(), 1, "sold for the new price");
        good(scene, "farmer", farmer(String.format(BREAD.replace("'price': 2", "'price': 60"), 1, 16, 20).replace("'limit': 16 }", "'limit': 16, 'requires': '" + Files.ADVANCEMENT + "' }")));
        check(bot.player().containerMenu.getSlot(2).getItem().isEmpty(), "no result once it is locked");
        bot.player().containerMenu.setCarried(ItemStack.EMPTY);
    }

    /** The real thing: every data pack is read again. */
    private static void reload(Scene scene) {
        good(scene, "farmer", farmer(String.format(BREAD, 1, 16, 20)));
        Bot bot = scene.bot(), admin = scene.bot();
        Scene.stock(bot);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        TradeRequest table = bot.request(List.of(Deals.line(bot, 0, 1)));
        var server = scene.level.getServer();
        server.getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(admin.player().getGameProfile(), 4, false)); // op() gives level 0 on a test server
        try {
            try {
                java.nio.file.Files.writeString(TraderFiles.folder().resolve("farmer.json"), farmer(String.format(BREAD, 3, 16, 20).replace("'price': 2 }", "'price': 'two' }")).replace('\'', '"'));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            bot.read();
            admin.read();
            bot.client.chat.clear();
            admin.client.chat.clear();
            server.reloadResources(server.getPackRepository().getSelectedIds()).join();
            bot.read();
            admin.read();
            check(admin.client.chat.stream().anyMatch(line -> line.contains("farmer.json") && line.contains("sells[2]")), "summary for admins: " + admin.client.chat);
            check(bot.client.chat.isEmpty(), "nothing for others: " + bot.client.chat);
            same("" + bot.client.vanilla.getFirst().getCostA(), "3 minecraft:emerald", "new price in the open window");
            same(scene.trade("the old table", bot, table), TradeReason.OFFERS_CHANGED, "old price");
            scene.trade("the new price", bot, TradeReason.OK, Deals.line(bot, 0, 1));
        } finally {
            server.getPlayerList().getOps().remove(admin.player().getGameProfile());
        }
    }

    private static void rolledOffers(Scene scene) {
        String file = "'sells': [ { 'item': 'minecraft:bread', 'count': 6, 'price': 10, 'limit': 16 }, { 'id': 'x', 'item': 'minecraft:cake', 'price': 2 } ], 'buys': [ { 'tag': 'minecraft:coals', 'count': 20, 'price': 1 } ]";
        good(scene, "farmer", farmer(file));
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        MerchantOffer bread = villager.getOffers().getFirst();
        for (int i = 0; i < 12; i++) bread.increaseUses();
        villager.restock();
        int demand = bread.getDemand();
        for (int i = 0; i < 5; i++) bread.increaseUses();
        bread.setSpecialPriceDiff(-3);
        good(scene, "farmer", farmer(file)); // nothing has changed
        check(villager.getOffers().getFirst() == bread, "the very same offer if nothing changes");
        good(scene, "farmer", farmer(file.replace("'price': 10, 'limit': 16", "'price': 20, 'limit': 8").replace("'item': 'minecraft:cake', 'price': 2", "'item': 'minecraft:pumpkin_pie', 'price': 7").replace("'count': 20", "'count': 5")));
        MerchantOffer now = villager.getOffers().getFirst();
        same(now.getBaseCostA().getCount() + " emeralds, limit " + now.getMaxUses() + ", used " + now.getUses() + ", demand " + now.getDemand() + ", discount " + now.getSpecialPriceDiff(),
            "20 emeralds, limit 8, used 5, demand " + demand + ", discount -6", "new price, the rest stays");
        same(Deals.text(villager.getOffers().get(1)), "2 minecraft:emerald -> 1 minecraft:cake", "new goods only with the next roll");
        same("" + villager.getOffers().get(2).getBaseCostA(), "5 minecraft:coal", "a wanted item");
        same(villager.getOffers().size(), 4, "offers");
        good(scene, "farmer", farmer("'sells': [ { 'item': 'minecraft:stick', 'price': 1 } ]"));
        same(villager.getOffers().size(), 4, "entries that are gone stay until the next roll");
        villager.setOffers(null);
        same("" + only(villager).getResult(), "1 minecraft:stick", "after the next roll");
    }

    // ---------------------------------------------------------------- locks

    private static final String LOCKED = "'sells': [ { 'id': 'locked_cake', 'item': 'minecraft:cake', 'price': 2, 'requires': '" + Files.ADVANCEMENT + "' }, { 'item': 'minecraft:bread', 'price': 1 } ], "
        + "'buys': [ { 'id': 'locked_wheat', 'item': 'minecraft:wheat', 'count': 20, 'price': 1, 'requires': '" + Files.ADVANCEMENT + "' } ]";

    private static void locked(Scene scene) {
        good(scene, "farmer", farmer(LOCKED));
        Bot bot = scene.bot(), other = scene.bot();
        Scene.stock(bot);
        Files.unlock(bot, false);
        Files.unlock(other, true);
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        same(bot.client.state.infos().keySet(), java.util.Set.of(0, 2), "locked offers");
        check(!bot.client.state.offers().getFirst().isOutOfStock(), "Tradescope gets the real offer");
        same("" + bot.client.state.offers().getFirst().getResult().getComponentsPatch(), "{}", "nothing is written on the goods");
        scene.trade("buy", bot, TradeReason.LOCKED, Deals.line(bot, 0, 1));
        scene.trade("sell", bot, TradeReason.LOCKED, Deals.line(bot, 2, 1, Deals.use(bot, 9, 20)));
        scene.trade("together with an open one", bot, TradeReason.LOCKED, Deals.line(bot, 1, 1), Deals.line(bot, 0, 1));
        scene.trade("the open one", bot, TradeReason.OK, Deals.line(bot, 1, 1));
        int answers = bot.client.answers.size();
        TradeRequest request = bot.request(List.of(Deals.line(bot, 0, 1)));
        Files.unlock(bot, true);
        OfferLocks.tick(scene.level.getServer());
        bot.read();
        check(bot.client.state.infos().isEmpty() && bot.client.answers.size() == answers, "open at once, without a request");
        same(scene.trade("a request from before", bot, request), TradeReason.OK, "open now");
        Files.unlock(bot, false);
        same(scene.trade("taken away in the same tick", bot, bot.request(List.of(Deals.line(bot, 0, 1)))), TradeReason.LOCKED, "locked again");
        OfferLocks.tick(scene.level.getServer());
        bot.read();
        check(bot.client.state.infos().get(0).isLocked(), "the client knows");
        scene.step("close", bot::close);
        Scene.stock(other);
        scene.open(other);
        check(other.client.state.infos().isEmpty(), "open for the other player");
        scene.trade("the other player", other, TradeReason.OK, Deals.line(other, 0, 1), Deals.line(other, 2, 1, Deals.use(other, 9, 20)));
        same(villager.getOffers().getFirst().getUses(), 2, "sold");
    }

    private static void lockedVanilla(Scene scene, boolean without) {
        good(scene, "farmer", farmer(LOCKED));
        Bot bot = scene.bot();
        Scene.stock(bot);
        Files.unlock(bot, false);
        if (without) bot.withoutTradescope();
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        check(bot.open(villager), "opened");
        MerchantOffer shown = bot.client.vanilla.getFirst();
        check(shown.isOutOfStock() && shown.getResult().get(DataComponents.LORE).lines().getFirst().getString().contains(title(Files.ADVANCEMENT, scene)), "the vanilla window shows the lock: " + shown.getResult().getComponents());
        check(!bot.client.vanilla.get(1).isOutOfStock(), "the open one is open");
        check(!villager.getOffers().getFirst().getResult().has(DataComponents.LORE) || villager.getOffers().getFirst().getResult().get(DataComponents.LORE).lines().isEmpty(), "the real goods are untouched");
        for (int offer : new int[] {0, 2}) {
            scene.step("vanilla picks", () -> bot.selectOffer(offer));
            for (ClickType type : ClickType.values()) scene.vanillaStep("vanilla takes " + type, () -> bot.click(2, 0, type));
        }
        // Put in by hand, without choosing an offer
        scene.step("payment by hand", () -> { bot.player().containerMenu.setCarried(ItemStack.EMPTY); bot.click(0, 0, ClickType.QUICK_MOVE); bot.click(1, 0, ClickType.QUICK_MOVE); });
        same(villager.getOffers().get(0).getUses() + villager.getOffers().get(2).getUses(), 0, "nothing locked was traded");
        Files.unlock(bot, true);
        OfferLocks.tick(scene.level.getServer());
        bot.read();
        check(!bot.client.vanilla.getFirst().isOutOfStock(), "open at once");
        scene.step("vanilla picks", () -> bot.selectOffer(0));
        scene.step("vanilla takes", () -> bot.click(2, 0, ClickType.PICKUP));
        same(villager.getOffers().getFirst().getUses(), 1, "sold after unlocking");
        check(bot.player().containerMenu.getCarried().is(Items.CAKE) && bot.player().containerMenu.getCarried().getComponentsPatch().isEmpty(), "a normal cake");
        if (without) check(bot.client.state == null, "no packet to a client without Tradescope");
    }

    private static String title(String advancement, Scene scene) {
        return Files.advancement(scene, advancement).value().display().orElseThrow().getTitle().getString();
    }

    private static String reason(Scene scene, String entry) {
        Files.use(scene, "farmer", farmer("'sells': [ { 'item': 'minecraft:cake', 'price': 2, " + entry + " } ]"));
        scene.removeMerchants();
        Bot bot = scene.bot();
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        String reason = bot.client.state.infos().containsKey(0) ? bot.client.state.infos().get(0).lock().map(Component::getString).orElse("open") + bot.client.state.infos().get(0).lines().stream().map(Component::getString).toList() : "open";
        same(bot.trade(Deals.line(bot, 0, 1)), reason.startsWith("open") ? TradeReason.NOT_ENOUGH_MONEY : TradeReason.LOCKED, entry);
        bot.disconnect();
        return reason;
    }

    private static void reasons(Scene scene) {
        same(reason(scene, "'requires': 'minecraft:nether/root'"), "Requires the advancement \"" + title(Files.ADVANCEMENT, scene) + "\".[]", "name of the advancement");
        same(reason(scene, "'requires': 'minecraft:nether/all_effects'"), "Not unlocked yet.[]", "hidden advancement");
        same(reason(scene, "'requires': 'minecraft:recipes/root'"), "Not unlocked yet.[]", "advancement without a name");
        same(reason(scene, "'requires': 'minecraft:not/there'"), "Not unlocked yet.[]", "advancement that does not exist");
        same(reason(scene, "'requires': 'minecraft:nether/root', 'requires_text': 'First 100% of the Nether!'"), "First 100% of the Nether![]", "own text");
        same(reason(scene, "'requires': 'minecraft:nether/root', 'requires_text': 'block.minecraft.cake'"), "Cake[]", "translation key");
        same(reason(scene, "'name': 'Grandma\\u0027s cake', 'tooltip': [ 'Fresh', 'item.minecraft.egg' ]"), "open[Grandma's cake, Fresh, Egg]", "own lines");
    }

    /** What was locked must not open because someone forgets a comma. */
    private static void mistakesDoNotUnlock(Scene scene) {
        String gated = LOCKED.replace("locked_cake", "gated"); // the check after every step only knows the word "locked"
        good(scene, "farmer", farmer(gated));
        Bot bot = scene.bot();
        Scene.stock(bot);
        Files.unlock(bot, false);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        Files.use(scene, "farmer", farmer(gated).replace("'price': 2,", "'price': 'two',"));
        scene.trade("the entry has a mistake", bot, TradeReason.LOCKED, Deals.line(bot, 0, 1));
        Files.use(scene, "farmer", farmer(gated).replace("},", "}"));
        scene.trade("the file has a mistake", bot, TradeReason.LOCKED, Deals.line(bot, 0, 1));
        scene.trade("offers without a lock stay open", bot, TradeReason.OK, Deals.line(bot, 1, 1));
        good(scene, "farmer", farmer("'sells': [ { 'item': 'minecraft:bread', 'price': 1 } ]"));
        scene.trade("the entry is gone on purpose", bot, TradeReason.OK, Deals.line(bot, 0, 1));
    }

    // ---------------------------------------------------------------- start files

    /** Every offer a trader makes, with how often: whole offers if they are fixed, otherwise only goods and costs without data. */
    private static Map<String, Integer> pot(Scene scene, ResourceLocation trader, int level, int rolls) {
        Map<String, Integer> pot = new TreeMap<>();
        java.util.SplittableRandom seeds = new java.util.SplittableRandom(level);
        for (int i = 0; i < rolls; i++) {
            List<MerchantOffer> offers;
            if (BuiltInRegistries.VILLAGER_PROFESSION.containsKey(trader)) offers = seeded(scene, BuiltInRegistries.VILLAGER_PROFESSION.get(trader), level, seeds.nextLong()).getOffers(); // numbers in a row would give similar first draws
            else {
                var merchant = BuiltInRegistries.ENTITY_TYPE.get(trader).create(scene.level);
                merchant.setPos(scene.origin.getX(), scene.origin.getY(), scene.origin.getZ());
                offers = ((net.minecraft.world.item.trading.Merchant) merchant).getOffers();
            }
            pot.merge("offers " + offers.size(), 1, Integer::sum);
            for (MerchantOffer offer : offers) {
                boolean random = offer.getResult().isEnchanted() || offer.getResult().has(DataComponents.DYED_COLOR) || offer.getResult().is(Items.ENCHANTED_BOOK) || offer.getResult().is(Items.TIPPED_ARROW);
                String text = random ? offer.getResult().getItem() + " for " + offer.getBaseCostA().getItem() + " and " + offer.getCostB()
                    : Deals.text(offer) + offer.getResult().getComponentsPatch() + offer.getItemCostA().components();
                pot.merge(text + " limit " + offer.getMaxUses() + " xp " + offer.getXp() + " x" + offer.getPriceMultiplier(), 1, Integer::sum);
            }
        }
        return pot;
    }

    /** The gambler and traders of packs have no other offers than those of their files, see GamblerTests. */
    static List<ResourceLocation> notOwn() {
        return Traders.known().stream().filter(trader -> com.drehverschluss.tradescope.gambler.OwnTraders.get(trader) == null).toList();
    }

    private static void export(Scene scene) {
        Bot bot = scene.bot();
        List<ResourceLocation> traders = notOwn();
        check(traders.size() >= 14, "traders: " + traders);
        Files.use(scene);
        int entries = 0, originals = 0;
        for (ResourceLocation trader : traders) {
            boolean profession = BuiltInRegistries.VILLAGER_PROFESSION.containsKey(trader), maps = trader.getPath().matches("cartographer|oceanographer|explorer") || trader.getNamespace().equals("goblintraders");
            int rolls = profession ? 1500 : 600;
            List<Map<String, Integer>> before = new ArrayList<>(), after = new ArrayList<>();
            if (!maps) for (int level = 1; level <= (profession ? 5 : 1); level++) before.add(pot(scene, trader, level, rolls));
            long start = System.nanoTime();
            TraderExport.Result result = TraderExport.write(bot.player(), trader);
            same(result.outcome(), TraderExport.Outcome.WRITTEN, "" + trader);
            check(System.nanoTime() - start < 2_000_000_000L, trader + " took " + (System.nanoTime() - start) / 1_000_000 + " ms");
            same(TraderExport.write(bot.player(), trader).outcome(), TraderExport.Outcome.HAS_FILE, "never written twice: " + trader);
            entries += result.entries();
            originals += result.originals();
            Report report = TraderFiles.apply(scene.level.getServer());
            check(report.problems().isEmpty(), trader + ": " + report.problems());
            check(TraderFiles.file(trader).entries().size() == result.entries(), trader + " has all entries");
            same(TraderExport.write(bot.player(), trader).outcome(), TraderExport.Outcome.HAS_FILE, "not while the file is in use: " + trader);
            if (!maps) for (int level = 1; level <= (profession ? 5 : 1); level++) after.add(pot(scene, trader, level, rolls));
            for (int level = 0; level < before.size(); level++) samePot(trader + " level " + (level + 1), before.get(level), after.get(level));
        }
        traders.forEach(trader -> TraderFiles.file(trader).entries().values().stream().filter(entry -> entry.raw().has("original")).forEach(entry -> TestMod.LOG.info("[ORIGINAL] {} {}", trader, entry.raw().get("original"))));
        TestMod.LOG.info("[INFO] {} traders written with {} entries, {} of them refer to the original", traders.size(), entries, originals);
    }

    /** The same offers, and each about as often as before. */
    private static void samePot(String what, Map<String, Integer> before, Map<String, Integer> after) {
        java.util.Set<String> all = new java.util.TreeSet<>(before.keySet());
        all.addAll(after.keySet());
        for (String offer : all) {
            int a = before.getOrDefault(offer, 0), b = after.getOrDefault(offer, 0);
            check(Math.abs(a - b) <= 6 * Math.sqrt(a + b + 1), what + ", " + offer + ": " + a + " times before, " + b + " times with the file");
            check(a + b < 40 || a > 0 && b > 0, what + ", " + offer + ": " + a + " times before, " + b + " times with the file");
        }
    }

    /** Loot & Explore and others have treasure maps of their own: trying them out searched the world 42 times, and the server stood still. The same for an offer that is just slow. */
    private static void foreignMaps(Scene scene) {
        Files.use(scene);
        Bot bot = scene.bot();
        var levels = VillagerTrades.TRADES.get(VillagerProfession.FARMER);
        VillagerTrades.ItemListing[] usual = levels.get(5);
        int[] calls = new int[3];
        VillagerTrades.ItemListing map = (merchant, random) -> {
            calls[0]++;
            if (((net.minecraft.server.level.ServerLevel) merchant.level()).findNearestMapStructure(net.minecraft.tags.StructureTags.VILLAGE, merchant.blockPosition(), 100, true) == null) return null;
            calls[1]++;
            return Deals.offer(Items.EMERALD, 9, new ItemStack(Items.FILLED_MAP));
        };
        VillagerTrades.ItemListing slow = (merchant, random) -> {
            calls[2]++;
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return Deals.offer(Items.EMERALD, 5, new ItemStack(Items.CLOCK));
        };
        VillagerTrades.ItemListing[] more = java.util.Arrays.copyOf(usual, usual.length + 2);
        more[usual.length] = map;
        more[usual.length + 1] = slow;
        levels.put(5, more);
        try {
            long start = System.nanoTime();
            same(TraderExport.write(bot.player(), ResourceLocation.parse("minecraft:farmer")).outcome(), TraderExport.Outcome.WRITTEN, "export");
            long took = (System.nanoTime() - start) / 1_000_000;
            String file = Files.all().get("traders/minecraft_farmer.json");
            same(file.split("\"original\"", -1).length - 1, 2, "entries that stay random in " + file);
            same(calls[0] + " " + calls[1], "1 0", "the map was tried out, and it has searched");
            check(calls[2] < 12 && took < 3000, "the slow one was tried out " + calls[2] + " times, all of it took " + took + " ms");
            same(TraderFiles.apply(scene.level.getServer()).problems().size(), 0, "problems");
            // The editor shows a map, and does not try it out again.
            var trader = scene.villager("minecraft:farmer", 5, null);
            bot.player().setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            check(bot.open(trader), "opens");
            var samples = bot.editor(com.drehverschluss.tradescope.network.EditorRequest.Action.OPEN, "").file().orElseThrow().originals();
            check(samples.values().stream().anyMatch(sample -> sample.item().is(Items.FILLED_MAP)), "no map in the editor: " + samples);
            same(calls[1], 0, "searched by the editor");
        } finally {
            levels.put(5, usual);
        }
    }

    private static void exportCommand(Scene scene) {
        Files.use(scene);
        Bot bot = scene.bot();
        var server = scene.level.getServer();
        server.getCommands().performPrefixedCommand(bot.player().createCommandSourceStack(), "tradescope export minecraft:cleric");
        check(!java.nio.file.Files.exists(TraderFiles.folder().resolve("minecraft_cleric.json")), "not without permission");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tradescope export minecraft:cleric");
        check(!java.nio.file.Files.exists(TraderFiles.folder().resolve("minecraft_cleric.json")), "not from the console");
        var admin = bot.player().createCommandSourceStack().withPermission(2);
        server.getCommands().performPrefixedCommand(admin, "tradescope export minecraft:cleric");
        Path file = TraderFiles.folder().resolve("minecraft_cleric.json");
        check(java.nio.file.Files.exists(file), "written: " + bot.client.chat);
        try {
            java.nio.file.Files.writeString(file, "mine");
            server.getCommands().performPrefixedCommand(admin, "tradescope export minecraft:cleric");
            server.getCommands().performPrefixedCommand(admin, "tradescope export all");
            same(java.nio.file.Files.readString(file), "mine", "an existing file is never touched");
            try (var files = java.nio.file.Files.list(TraderFiles.folder())) {
                same((int) files.count(), notOwn().size(), "one file for each trader, own ones have one in their pack");
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        bot.read();
        check(bot.client.chat.stream().anyMatch(line -> line.contains("has a file already")), "messages: " + bot.client.chat);
    }

    // ---------------------------------------------------------------- saving

    private static void saved(Scene scene) {
        good(scene, "farmer", farmer(LOCKED));
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        List<OfferMark> marks = villager.getOffers().stream().map(OfferMark::of).toList();
        same(marks, List.of(new OfferMark("locked_cake", true, "1"), new OfferMark("1/sells/minecraft:bread", false, "1"), new OfferMark("locked_wheat", true, "1")), "marks");
        CompoundTag saved = new CompoundTag();
        villager.addAdditionalSaveData(saved);
        good(scene, "farmer", farmer(LOCKED.replace("'price': 2", "'price': 9")));
        Villager loaded = EntityType.VILLAGER.create(scene.level);
        loaded.readAdditionalSaveData(saved);
        same(loaded.getOffers().stream().map(OfferMark::of).toList(), marks, "marks after loading");
        same(loaded.getOffers().getFirst().getBaseCostA().getCount(), 9, "price of the file that applies when it is loaded");
        ZombieVillager zombie = villager.convertTo(EntityType.ZOMBIE_VILLAGER, false);
        zombie.setVillagerData(villager.getVillagerData());
        zombie.setTradeOffers(villager.getOffers().copy());
        CompoundTag zombieSaved = new CompoundTag();
        zombie.addAdditionalSaveData(zombieSaved);
        ZombieVillager zombieLoaded = EntityType.ZOMBIE_VILLAGER.create(scene.level);
        zombieLoaded.readAdditionalSaveData(zombieSaved);
        zombieLoaded.setPos(villager.position());
        Mods.call(zombieLoaded, "finishConversion", scene.level);
        List<Villager> cured = scene.level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(villager.blockPosition()).inflate(3), found -> found != villager);
        check(!cured.isEmpty(), "cured");
        same(cured.getFirst().getOffers().stream().map(OfferMark::of).toList(), marks, "marks after a zombie was cured");
        cured.forEach(net.minecraft.world.entity.Entity::discard);
        zombie.discard();
    }

    private static void pickedUp(Scene scene) {
        good(scene, "farmer", farmer(LOCKED));
        Bot bot = scene.bot();
        Scene.stock(bot);
        Files.unlock(bot, false);
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        villager.getOffers().get(1).increaseUses();
        BlockPos pos = scene.origin.offset(0, 0, 2);
        var block = Mods.traderBlock(scene, pos, villager);
        Villager inside = Mods.inside(block);
        same(inside.getOffers().stream().map(offer -> OfferMark.of(offer).entry()).toList(), List.of("locked_cake", "1/sells/minecraft:bread", "locked_wheat"), "marks in the block");
        check(Mods.open(block, bot), "opened");
        bot.tick();
        scene.trade("locked in the block", bot, TradeReason.LOCKED, Deals.line(bot, 0, 1));
        scene.step("vanilla picks", () -> bot.selectOffer(0));
        scene.step("vanilla takes", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
        good(scene, "farmer", farmer(LOCKED.replace("'minecraft:bread', 'price': 1", "'minecraft:bread', 'price': 3")));
        scene.trade("new price in the block", bot, TradeReason.OK, Deals.line(bot, 1, 1));
        same(inside.getOffers().get(1).getUses(), 2, "stock");
        for (int i = 0; i < 5; i++) same(bot.reroll(), TradeReason.REROLL_HAS_EXPERIENCE, "reroll");
        scene.step("close", bot::close);
        inside.setVillagerXp(0);
        inside.setOffers(null);
        check(Mods.open(block, bot), "opened again");
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.events.GuiEvents"), "onCycleTrades", bot.player());
        same(inside.getOffers().size(), 3, "rolled by Easy Villagers");
        bot.read();
        check(bot.client.vanilla.getFirst().isOutOfStock() && bot.client.state.infos().get(0).isLocked(), "locks after rolling with Easy Villagers");
        scene.step("close", bot::close);
        net.minecraft.world.item.ItemStack item = (ItemStack) Mods.call(block, "removeVillager");
        Mods.call(block, "setVillager", item);
        same(Mods.inside(block).getOffers().stream().map(offer -> OfferMark.of(offer).entry()).toList(), List.of("locked_cake", "1/sells/minecraft:bread", "locked_wheat"), "marks after picking up");
        scene.level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        scene.clearGround();
    }

    private static void autoTrader(Scene scene) {
        good(scene, "farmer", farmer(LOCKED));
        BlockPos pos = scene.origin.offset(0, 0, 2);
        ItemStack item = new ItemStack(Mods.item("easy_villagers:villager"));
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", item, farmer(scene, 1));
        scene.level.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("easy_villagers:auto_trader")).defaultBlockState(), 3);
        var block = scene.level.getBlockEntity(pos);
        Mods.call(block, "setVillager", item);
        Mods.call(block, "setTradeIndex", 0);
        check(Mods.call(block, "getOffer") == null, "nothing locked without a player");
        Mods.call(block, "setTradeIndex", 1);
        check(Mods.call(block, "getOffer") != null, "the open offer works");
        scene.level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        scene.clearGround();
    }

    // ---------------------------------------------------------------- merchants without levels

    private static void groups(Scene scene, String trader) {
        String simple = "{ 'trader': '" + trader + "', 'sells': [ { 'id': 'locked_cake', 'item': 'minecraft:cake', 'price': 2, 'requires': '" + Files.ADVANCEMENT + "' }, { 'item': 'minecraft:bread', 'price': 1 } ] }";
        good(scene, "trader", simple);
        Bot bot = scene.bot();
        Scene.stock(bot);
        Files.unlock(bot, false);
        var mob = scene.mob(trader);
        var merchant = (net.minecraft.world.item.trading.Merchant) mob;
        same(merchant.getOffers().size(), 2, "only the entries of the file");
        scene.open(bot);
        scene.trade("locked", bot, TradeReason.LOCKED, Deals.line(bot, 0, 1));
        scene.step("vanilla picks", () -> bot.selectOffer(0));
        scene.step("vanilla takes", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
        scene.trade("open", bot, TradeReason.OK, Deals.line(bot, 1, 1));
        good(scene, "trader", simple.replace("'price': 1", "'price': 5"));
        same(merchant.getOffers().get(1).getBaseCostA().getCount() + " used " + merchant.getOffers().get(1).getUses(), "5 used 1", "new price");
        scene.trade("new price", bot, TradeReason.OK, Deals.line(bot, 1, 1));
        scene.step("close", bot::close);
        CompoundTag saved = new CompoundTag();
        mob.addAdditionalSaveData(saved);
        var loaded = (net.minecraft.world.entity.Mob) mob.getType().create(scene.level);
        loaded.readAdditionalSaveData(saved);
        List<MerchantOffer> offers = ((net.minecraft.world.item.trading.Merchant) loaded).getOffers();
        same(offers.stream().map(offer -> OfferMark.of(offer).entry() + " " + offer.getCostA() + " used " + offer.getUses() + " xp " + offer.getXp()).toList(),
            List.of("locked_cake 2 minecraft:emerald used 0 xp 1", "sells/minecraft:bread 5 minecraft:emerald used 2 xp 1"), "after loading");

        good(scene, "trader", "{ 'trader': '" + trader + "', 'groups': { 'a': { 'pick_sells': 1, 'sells': [ { 'item': 'minecraft:stone', 'price': 1 }, { 'item': 'minecraft:dirt', 'price': 1 } ] }, "
            + "'b': { 'group_chance': 0.25, 'buys': [ { 'item': 'minecraft:coal', 'price': 1 } ] } } }");
        int with = 0, rolls = 800;
        for (int i = 0; i < rolls; i++) {
            int size = ((net.minecraft.world.item.trading.Merchant) mob.getType().create(scene.level)).getOffers().size();
            check(size == 1 || size == 2, "offers: " + size);
            if (size == 2) with++;
        }
        near(with, rolls * 0.25, "chance of a group");
        good(scene, "trader", simple.replace("'sells'", "'mode': 'add', 'sells'"));
        List<MerchantOffer> added = ((net.minecraft.world.item.trading.Merchant) mob.getType().create(scene.level)).getOffers();
        same(added.stream().filter(offer -> OfferMark.of(offer) != null).count(), 2L, "added");
        check(added.size() >= 6, "the normal ones are there as well: " + added.size());
    }
}
