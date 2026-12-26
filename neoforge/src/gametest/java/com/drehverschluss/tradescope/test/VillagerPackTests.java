package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.client.editor.DraftPool;
import com.drehverschluss.tradescope.network.EditorRequest.Action;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import com.drehverschluss.tradescope.trader.Report;
import com.drehverschluss.tradescope.trader.TraderExport;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

/** M14: what packs for Villager API change stays exactly like that, and comes along into the editor and start files. The two packs are in resources/villagerpacks. */
final class VillagerPackTests {
    private static final Class<?> TRADES = Mods.loaded("villagerapi") ? Mods.type("com.frikinjay.villagerapi.villagerpack.VillagerPackTrades") : null;
    private static final List<String> PACKS = List.of("tradescope_one", "tradescope_two");
    /** Desert has offers of its own only, taiga more than the others. */
    private static final List<VillagerType> TYPES = List.of(VillagerType.PLAINS, VillagerType.DESERT, VillagerType.TAIGA);

    private VillagerPackTests() {}

    static void register() {
        TestList.add("m2_groups_types_and_numbers", VillagerPackTests::format);
        TestList.add("m3_wrong_groups_types_and_numbers", VillagerPackTests::wrong);
        add("m14_packs_without_files", VillagerPackTests::withoutFiles);
        add("m14_another_pack", VillagerPackTests::anotherPack);
        add("m14_start_file", VillagerPackTests::startFile);
        add("m14_editor", VillagerPackTests::editor);
        add("m14_wandering_trader_warns", VillagerPackTests::wanderingTrader);
        for (String mod : List.of("villagertrades", "data_trades", "villagertradingplus", "dynamicvillagertrades")) if (Mods.loaded(mod)) TestList.add("m15_" + mod, scene -> FileTests.usualFeatures(scene, () -> otherMod(scene, mod)));
    }

    // ---------------------------------------------------------------- the packs

    private static void add(String name, Consumer<Scene> test) {
        TestList.addWith("villagerapi", name, scene -> FileTests.usualFeatures(scene, () -> {
            com.drehverschluss.tradescope.test.Files.use(scene);
            // When a pack that replaces a level is taken away without a restart, Villager API 1.26.11.3 leaves this level empty in the table of the game.
            Map<Object, Map<Integer, VillagerTrades.ItemListing[]>> tables = new java.util.HashMap<>();
            VillagerTrades.TRADES.forEach((profession, levels) -> { Map<Integer, VillagerTrades.ItemListing[]> copy = new java.util.HashMap<>(); levels.int2ObjectEntrySet().forEach(level -> copy.put(level.getIntKey(), level.getValue().clone())); tables.put(profession, copy); });
            install(scene, PACKS);
            try {
                test.accept(scene);
            } finally {
                install(scene, List.of());
                VillagerTrades.TRADES.forEach((profession, levels) -> levels.putAll(tables.getOrDefault(profession, Map.of())));
                TraderFiles.apply(scene.level.getServer());
            }
        }));
    }

    private static Path folder(String pack) {
        return FMLPaths.GAMEDIR.get().resolve("villagerpacks").resolve(pack);
    }

    /** Only these of the two, and Villager API reads them again. */
    private static void install(Scene scene, List<String> packs) {
        try {
            for (String pack : PACKS) {
                if (Files.isDirectory(folder(pack))) try (Stream<Path> files = Files.walk(folder(pack))) {
                    for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
                }
                if (!packs.contains(pack)) continue;
                Path from = ModList.get().getModFileById(TestMod.ID).getFile().findResource("villagerpacks", pack);
                try (Stream<Path> files = Files.walk(from)) {
                    for (Path file : files.toList()) {
                        Path to = folder(pack).resolve(from.relativize(file).toString());
                        if (Files.isDirectory(file)) Files.createDirectories(to);
                        else Files.copy(file, to);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        read(scene);
    }

    private static void read(Scene scene) {
        Mods.call(TRADES, "rebuild", scene.level.registryAccess());
        TraderFiles.apply(scene.level.getServer());
    }

    // ---------------------------------------------------------------- helpers

    private static final List<String> TRADERS = Mods.loaded("morevillagers") ? List.of("minecraft:farmer", "minecraft:cleric", "morevillagers:hunter", "minecraft:mason") : List.of("minecraft:farmer", "minecraft:cleric", "minecraft:mason");

    /** Not in the world. */
    private static Villager villager(Scene scene, String profession, VillagerType type, int level, long seed) {
        Villager villager = FileTests.seeded(scene, BuiltInRegistries.VILLAGER_PROFESSION.get(ResourceLocation.parse(profession)), level, seed);
        villager.setVillagerData(villager.getVillagerData().setType(type));
        scene.level.getRandom().setSeed(seed); // counts of a pack that are random come from the world
        return villager;
    }

    /** Treasure maps search the whole world. */
    private static boolean hasMap(String profession, int level) {
        return profession.equals("minecraft:farmer") && level == 5;
    }

    /** The same seed gives the same offers as Villager API itself. */
    private static int sameSeeds(Scene scene, String what) {
        int offers = 0;
        for (String profession : TRADERS) for (VillagerType type : TYPES) for (int level = 1; level <= 5; level++) for (long seed = 1; seed <= 30 && !hasMap(profession, level); seed++) {
            MerchantOffers rolled = villager(scene, profession, type, level, seed).getOffers();
            Villager twin = villager(scene, profession, type, level, seed);
            twin.setOffers(new MerchantOffers());
            boolean api = (boolean) Mods.call(Mods.type("com.frikinjay.villagerapi.villagerpack.VillagerPackTradeSelector"), "addOffers", twin);
            if (!api) continue; // a level no pack changes, see m1
            same(FileTests.text(scene, rolled), FileTests.text(scene, twin.getOffers()), what + ": " + profession + " " + type + " level " + level + " seed " + seed);
            offers += rolled.size();
        }
        check(offers > 300, what + ": only " + offers + " offers");
        return offers;
    }

    private static Map<String, Integer> pot(Scene scene, String profession, VillagerType type, int level, int rolls) {
        Map<String, Integer> pot = new TreeMap<>();
        SplittableRandom seeds = new SplittableRandom(level);
        for (int i = 0; i < rolls; i++) {
            List<MerchantOffer> offers = villager(scene, profession, type, level, seeds.nextLong()).getOffers();
            pot.merge("offers " + offers.size(), 1, Integer::sum);
            for (MerchantOffer offer : offers) {
                boolean random = offer.getResult().isEnchanted() || offer.getResult().has(DataComponents.STORED_ENCHANTMENTS) || offer.getResult().has(DataComponents.SUSPICIOUS_STEW_EFFECTS) || offer.getResult().has(DataComponents.DYED_COLOR) || offer.getResult().is(Items.TIPPED_ARROW);
                pot.merge((random ? offer.getResult().getItem() + "" : Deals.text(offer) + offer.getResult().getComponentsPatch() + offer.getItemCostA().components() + " x" + offer.getPriceMultiplier()) + " limit " + offer.getMaxUses() + " xp " + offer.getXp(), 1, Integer::sum);
            }
        }
        return pot;
    }

    /** Every offer of every trader, type and level, and how often it comes. */
    private static Map<String, Map<String, Integer>> pots(Scene scene, int rolls) {
        Map<String, Map<String, Integer>> pots = new TreeMap<>();
        for (String profession : TRADERS) for (VillagerType type : TYPES) for (int level = 1; level <= 5; level++) if (!hasMap(profession, level)) pots.put(profession + " " + type + " level " + level, pot(scene, profession, type, level, rolls));
        return pots;
    }

    private static void samePots(Map<String, Map<String, Integer>> now, Map<String, Map<String, Integer>> before, String what) {
        before.forEach((where, pot) -> Mods.call(FileTests.class, "samePot", what + ", " + where, pot, now.get(where)));
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    // ---------------------------------------------------------------- without a file of our own

    private static void withoutFiles(Scene scene) {
        int offers = sameSeeds(scene, "packs");
        check(TraderFiles.file(ResourceLocation.parse("minecraft:farmer")) == null, "there is a file");
        for (long seed = 1; seed <= 200; seed++) {
            WanderingTrader trader = EntityType.WANDERING_TRADER.create(scene.level), twin = EntityType.WANDERING_TRADER.create(scene.level);
            for (WanderingTrader one : List.of(trader, twin)) {
                one.setPos(scene.origin.getX(), scene.origin.getY(), scene.origin.getZ());
                one.getRandom().setSeed(seed);
            }
            scene.level.getRandom().setSeed(seed);
            twin.overrideOffers(new MerchantOffers());
            ((com.drehverschluss.tradescope.mixin.AbstractVillagerAccessor) twin).tradescope$offers(new MerchantOffers());
            check((boolean) Mods.call(Mods.type("com.frikinjay.villagerapi.villagerpack.VillagerPackWanderingTrades"), "addOffers", twin, scene.level), "the packs have nothing for the wandering trader");
            same(FileTests.text(scene, trader.getOffers()), FileTests.text(scene, twin.getOffers()), "wandering trader, seed " + seed);
            check(trader.getOffers().stream().anyMatch(offer -> offer.getResult().is(Items.ELYTRA)) && trader.getOffers().stream().noneMatch(offer -> offer.getResult().is(Items.PACKED_ICE)), "not the offers of the pack");
            offers += trader.getOffers().size();
        }
        TestMod.LOG.info("[INFO] m14: {} offers are the same as without Tradescope", offers);
    }

    /** Somebody changes the pack: whoever rolls from now on has the new offers. */
    private static void anotherPack(Scene scene) {
        Path file = folder("tradescope_one").resolve("villagers/trades/farmer.json");
        try {
            Files.writeString(file, Files.readString(file).replace("minecraft:honey_bottle", "minecraft:honeycomb"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        read(scene);
        Map<String, Integer> pot = pot(scene, "minecraft:farmer", VillagerType.PLAINS, 1, 300);
        check(pot.keySet().stream().anyMatch(offer -> offer.contains("honeycomb")) && pot.keySet().stream().noneMatch(offer -> offer.contains("honey_bottle")), "offers: " + pot.keySet());
        sameSeeds(scene, "changed pack");
        install(scene, List.of("tradescope_two"));
        sameSeeds(scene, "one pack less");
    }

    // ---------------------------------------------------------------- with a file made from them

    private static void startFile(Scene scene) {
        Bot bot = scene.bot();
        Map<String, Map<String, Integer>> before = pots(scene, 1500);
        for (String trader : TRADERS) {
            same(TraderExport.write(bot.player(), ResourceLocation.parse(trader)).outcome(), TraderExport.Outcome.WRITTEN, trader);
        }
        Report report = TraderFiles.apply(scene.level.getServer());
        check(report.problems().isEmpty(), "problems: " + report.problems());
        String text = com.drehverschluss.tradescope.test.Files.all().get("traders/minecraft_farmer.json");
        TestMod.LOG.info("[INFO] m14 start file:\n{}", text);
        JsonObject levels = json(text).getAsJsonObject("levels"), first = levels.getAsJsonObject("1");
        same(first.get("max_offers").getAsInt(), 4, "limit of level 1");
        same(first.getAsJsonObject("groups").size(), 2, "more groups on level 1");
        check(first.toString().contains("\"except_types\":[\"minecraft:desert\",\"minecraft:savanna\"]") && first.toString().contains("\"types\":[\"minecraft:taiga\"]"), "types: " + first);
        check(levels.getAsJsonObject("5").toString().contains("TreasureMap"), "the map: " + levels.get("5"));
        // Rare luck and places are not seen by trying it out: they have to stay with the pack.
        String cleric = com.drehverschluss.tradescope.test.Files.all().get("traders/minecraft_cleric.json");
        same(json(cleric).getAsJsonObject("levels").getAsJsonObject("1").toString().split("\"original\"").length - 1, 3, "offers of the cleric that depend on something: " + cleric);
        samePots(pots(scene, 1500), before, "start files");
    }

    private static Draft open(Scene scene, Bot bot) {
        Result result = bot.editor(Action.OPEN, "");
        same(result.kind(), Kind.OPENED, "opened: " + result.message().map(Component::getString).orElse(""));
        return new Draft(result.file().orElseThrow(), scene.level.registryAccess());
    }

    private static Draft save(Scene scene, Bot bot, Draft draft) {
        Result result = bot.save(draft.base(), false, draft.write().toString());
        same(result.kind(), Kind.SAVED, "saved: " + result.message().map(Component::getString).orElse(""));
        return new Draft(result.file().orElseThrow(), scene.level.registryAccess());
    }

    private static void editor(Scene scene) {
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        Map<String, Map<String, Integer>> before = pots(scene, 1500);
        List<Runnable> restore = new ArrayList<>();
        for (String trader : TRADERS) {
            scene.removeMerchants();
            Villager merchant = scene.villager(trader, 1, null);
            scene.open(bot);
            Draft draft = open(scene, bot);
            check(draft.file().warning().isEmpty(), trader + ": a warning although everything is known: " + draft.file().warning());
            check(!draft.isChanged() && draft.unfinished() == null, trader + " is unchanged and complete");
            if (trader.equals("minecraft:farmer")) shown(draft);
            Draft again = save(scene, bot, draft); // without having changed anything
            check(!again.isChanged(), trader + " is unchanged after saving");
            same(again.write(), json(again.file().json()), trader + ": writing it again changes nothing");
            scene.step("close", bot::close);
        }
        check(TraderFiles.file(ResourceLocation.parse("minecraft:farmer")) != null, "nothing was saved");
        samePots(pots(scene, 1500), before, "saved in the editor");

        // One price is changed: everything the editor only shows is still there.
        scene.removeMerchants();
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        Draft draft = open(scene, bot);
        JsonObject levels = draft.write().getAsJsonObject("levels");
        DraftEntry bread = draft.pools().getFirst().entries(false).stream().filter(entry -> entry.stack().is(Items.BREAD)).findFirst().orElseThrow();
        bread.setPrice(13);
        JsonObject now = save(scene, bot, draft).write().getAsJsonObject("levels");
        for (String part : new String[] {"groups", "max_offers", "pick", "buys"}) same(now.getAsJsonObject("1").get(part), levels.getAsJsonObject("1").get(part), part);
        for (String level : new String[] {"2", "3", "4", "5"}) same(now.get(level), levels.get(level), "level " + level);
        check(now.getAsJsonObject("1").get("sells").toString().contains("13"), "the new price");

        // And back again
        for (String trader : TRADERS) {
            scene.step("close", bot::close);
            scene.removeMerchants();
            scene.villager(trader, 1, null);
            scene.open(bot);
            same(bot.editor(Action.RESTORE, open(scene, bot).base()).kind(), Kind.RESTORED, "restored");
        }
        check(TraderFiles.file(ResourceLocation.parse("minecraft:farmer")) == null, "there still is a file");
        sameSeeds(scene, "restored");
    }

    /** What the editor tells about level 1 of the farmer. */
    private static void shown(Draft draft) {
        DraftPool first = draft.pools().getFirst(), second = draft.pools().get(1);
        same(first.most(), 4, "limit");
        same(new TreeMap<>(first.groups()).toString(), "{villagerpack_1=" + (first.groups().get("villagerpack_1")) + ", villagerpack_2=" + first.groups().get("villagerpack_2") + "}", "groups");
        same(first.groups().values().stream().mapToInt(Integer::intValue).sum(), 9, "entries in the groups");
        same(second.groups().size(), 1, "groups of level 2");
        DraftEntry bread = first.entries(false).stream().filter(entry -> entry.stack().is(Items.BREAD)).findFirst().orElseThrow();
        same(bread.kinds().except().size(), 2, "types without bread");
        DraftEntry number = draft.pools().get(1).entries(false).stream().filter(DraftEntry::hasOwnChance).findFirst().orElse(null);
        if (number == null) return; // the order of the packs decides which group stands first
        String before = number.chance();
        for (int i = 0; i < 4; i++) number.nextChance();
        same(number.chance(), before, "all words and back to the number");
        check(!draft.isChanged(), "back at the number is no change");
    }

    private static void wanderingTrader(Scene scene) {
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        for (boolean pack : new boolean[] {true, false}) {
            if (!pack) install(scene, List.of("tradescope_two"));
            scene.removeMerchants();
            scene.mob("minecraft:wandering_trader");
            scene.open(bot);
            EditorFile file = open(scene, bot).file();
            same(file.warning().isPresent(), pack, "a warning before saving");
            TraderExport.Result written = TraderExport.write(bot.player(), ResourceLocation.parse("minecraft:wandering_trader"));
            same(written.warning() != null, pack, "a warning of the command");
            com.drehverschluss.tradescope.test.Files.use(scene);
            // Somebody saves anyway: a file counts, and resetting brings the pack back.
            Draft draft = open(scene, bot);
            Draft saved = save(scene, bot, draft);
            check(saved.file().warning().isEmpty(), "still a warning although the file counts already");
            same(bot.editor(Action.RESTORE, saved.base()).kind(), Kind.RESTORED, "restored");
            scene.step("close", bot::close);
        }
        install(scene, PACKS);
        scene.removeMerchants();
        check(((WanderingTrader) scene.mob("minecraft:wandering_trader")).getOffers().stream().anyMatch(offer -> offer.getResult().is(Items.ELYTRA)), "the pack does not count any more");
    }

    // ---------------------------------------------------------------- mods that change offers in other ways

    /** Saving in the editor without having changed anything: either everything stays as it was, or there was a warning before. */
    private static void otherMod(Scene scene, String mod) {
        com.drehverschluss.tradescope.test.Files.use(scene);
        if (mod.equals("villagertradingplus")) Mods.set(Mods.get(Mods.type("com.lion.villagertradingplus.VillagerTradingPlus"), "CONFIG"), Mods.type("com.lion.villagertradingplus.config.VTPConfig"), "trade_offers_per_level", 3);
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        List<String> warned = new ArrayList<>(), kept = new ArrayList<>();
        List<ResourceLocation> traders = com.drehverschluss.tradescope.trader.Traders.known().stream().filter(id -> !id.getPath().matches("cartographer|oceanographer|librarian")).toList(); // maps, and books in a hundred kinds
        for (ResourceLocation trader : traders) {
            boolean profession = BuiltInRegistries.VILLAGER_PROFESSION.containsKey(trader);
            List<Map<String, Integer>> before = otherPots(scene, trader, profession);
            scene.removeMerchants();
            if (profession) scene.villager(trader.toString(), 1, null);
            else scene.mob(trader.toString());
            scene.open(bot);
            Draft draft = open(scene, bot);
            if (draft.file().warning().isPresent()) warned.add(trader.toString());
            else {
                Draft again = save(scene, bot, draft);
                List<Map<String, Integer>> after = otherPots(scene, trader, profession);
                for (int i = 0; i < before.size(); i++) Mods.call(FileTests.class, "samePot", mod + ", " + trader + " level " + (i + 1), before.get(i), after.get(i));
                kept.add(trader.toString());
                same(bot.editor(Action.RESTORE, again.base()).kind(), Kind.RESTORED, "restored");
            }
            scene.step("close", bot::close);
        }
        TestMod.LOG.info("[INFO] m15 {}: a warning for {}, the same offers after saving for {}", mod, warned, kept);
        if (mod.equals("dynamicvillagertrades")) check(warned.contains("minecraft:farmer"), "its offers are made when they are rolled, but there is no warning");
        else check(kept.contains("minecraft:farmer") && kept.size() > 8, "a warning although everything can be read: " + warned);
    }

    private static List<Map<String, Integer>> otherPots(Scene scene, ResourceLocation trader, boolean profession) {
        List<Map<String, Integer>> pots = new ArrayList<>();
        for (int level = 1; level <= (profession ? 5 : 1); level++) pots.add(profession ? pot(scene, trader.toString(), VillagerType.PLAINS, level, 800) : wanderingPot(scene, 800));
        return pots;
    }

    private static Map<String, Integer> wanderingPot(Scene scene, int rolls) {
        Map<String, Integer> pot = new TreeMap<>();
        for (int i = 0; i < rolls; i++) {
            WanderingTrader trader = EntityType.WANDERING_TRADER.create(scene.level);
            trader.setPos(scene.origin.getX(), scene.origin.getY(), scene.origin.getZ());
            pot.merge("offers " + trader.getOffers().size(), 1, Integer::sum);
            for (MerchantOffer offer : trader.getOffers()) pot.merge((offer.getResult().isEnchanted() ? offer.getResult().getItem() + "" : Deals.text(offer)) + " limit " + offer.getMaxUses(), 1, Integer::sum);
        }
        return pot;
    }

    // ---------------------------------------------------------------- the format, also without Villager API

    private static void near(int actual, double expected, String what) {
        check(Math.abs(actual - expected) < 5 * Math.sqrt(expected), what + ": " + actual + ", expected about " + Math.round(expected));
    }

    private static Map<String, Integer> count(Scene scene, VillagerType type, int rolls) {
        Map<String, Integer> counts = new TreeMap<>();
        Villager villager = villager(scene, "minecraft:farmer", type, 1, 5);
        for (int i = 0; i < rolls; i++) {
            villager.setOffers(null);
            counts.merge("size " + villager.getOffers().size(), 1, Integer::sum);
            for (MerchantOffer offer : villager.getOffers()) counts.merge(BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()).getPath(), 1, Integer::sum);
        }
        return counts;
    }

    private static String level(String level) {
        return "{ 'trader': 'minecraft:farmer', 'levels': { '1': { " + level + " } } }";
    }

    private static void format(Scene scene) {
        int rolls = 20_000;
        FileTests.good(scene, "farmer", level("""
            'pick': 1, 'sells': [ { 'item': 'minecraft:stone', 'price': 1, 'chance': 30 }, { 'item': 'minecraft:dirt', 'price': 1 }, { 'item': 'minecraft:sand', 'price': 1, 'chance': 'rare' } ],
            'groups': { 'more': { 'pick': 1, 'sells': [ { 'item': 'minecraft:gravel', 'price': 1 }, { 'item': 'minecraft:clay', 'price': 1, 'types': 'minecraft:desert' }, { 'item': 'minecraft:ice', 'price': 1, 'except_types': [ 'minecraft:desert', 'minecraft:snow' ] } ] },
                        'all': { 'buys': [ { 'item': 'minecraft:coal', 'price': 1, 'types': [ 'minecraft:snow' ] } ] } }"""));
        Map<String, Integer> plains = count(scene, VillagerType.PLAINS, rolls), desert = count(scene, VillagerType.DESERT, rolls), snow = count(scene, VillagerType.SNOW, rolls);
        near(plains.get("stone"), rolls * 30 / 35.0, "a number");
        near(plains.get("dirt"), rolls * 4 / 35.0, "normal beside a number");
        near(plains.get("sand"), rolls * 1 / 35.0, "rare beside a number");
        same(plains.keySet().toString(), "[dirt, gravel, ice, sand, size 2, stone]", "plains");
        same(desert.keySet().toString(), "[clay, dirt, gravel, sand, size 2, stone]", "desert");
        same(snow.keySet().toString(), "[dirt, emerald, gravel, sand, size 3, stone]", "snow");
        near(plains.get("ice"), rolls / 2.0, "ice");
        near(desert.get("clay"), rolls / 2.0, "clay");
        same(snow.get("gravel"), rolls, "the only one that is left");
        same(villager(scene, "minecraft:farmer", VillagerType.SNOW, 1, 3).getOffers().stream().map(offer -> com.drehverschluss.tradescope.trader.OfferMark.of(offer).entry()).filter(id -> id.contains("coal")).toList(), List.of("1/all/buys/minecraft:coal"), "id in a group");

        // Three come out, two may stay: what weighs more stays more often.
        FileTests.good(scene, "farmer", level("'max_offers': 2, 'sells': [ { 'item': 'minecraft:stone', 'price': 1, 'chance': 12 }, { 'item': 'minecraft:dirt', 'price': 1 } ], 'groups': { 'b': { 'sells': [ { 'item': 'minecraft:sand', 'price': 1, 'chance': 1 } ] } }"));
        Map<String, Integer> limited = count(scene, VillagerType.PLAINS, rolls);
        same(limited.get("size 2"), rolls, "never more than two");
        near(rolls - limited.get("sand"), rolls * (12 / 17.0 * 4 / 5.0 + 4 / 17.0 * 12 / 13.0), "sand is left out");
        near(rolls - limited.get("stone"), rolls * (4 / 17.0 * 1 / 13.0 + 1 / 17.0 * 4 / 16.0), "stone is left out");
        // The largest numbers do not overflow.
        FileTests.good(scene, "farmer", level("'pick': 2, 'sells': [ " + "{ 'item': 'minecraft:stone', 'price': 1, 'chance': 1000000000 }, { 'item': 'minecraft:dirt', 'price': 1, 'chance': 1000000000 }, { 'item': 'minecraft:sand', 'price': 1, 'chance': 1000000000 }, { 'item': 'minecraft:clay', 'price': 1 }" + " ]"));
        Map<String, Integer> large = count(scene, VillagerType.PLAINS, rolls);
        for (String one : new String[] {"stone", "dirt", "sand"}) near(large.get(one), rolls * 2 / 3.0, one + " with a very large number");
        // Only groups, and a level of its own without any.
        FileTests.good(scene, "farmer", level("'groups': { 'only': { 'sells': [ { 'item': 'minecraft:stone', 'price': 1 } ] } }"));
        same(count(scene, VillagerType.PLAINS, 10).toString(), "{size 1=10, stone=10}", "only a group");
        // New prices reach offers out of a group as well.
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        FileTests.good(scene, "farmer", level("'groups': { 'only': { 'sells': [ { 'item': 'minecraft:stone', 'price': 6 } ] } }"));
        same(villager.getOffers().getFirst().getBaseCostA().getCount(), 6, "a new price in a group");
    }

    private static void wrong(Scene scene) {
        String bread = "{ 'item': 'minecraft:bread', 'price': 1 }";
        String[][] cases = {
            {"'pick': 1, 'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'chance': 0 } ]", "chance: expected"}, {"'pick': 1, 'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'chance': 2.5 } ]", "chance: expected"},
            {"'pick': 1, 'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'chance': 'always' } ]", "chance: expected"}, {"'pick': 1, 'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'chance': [ 3 ] } ]", "chance: expected"},
            {"'sells': [ { 'item': 'minecraft:bread', 'price': 1, 'types': 'minecraft:moon' } ]", "no type of villager minecraft:moon"}, {"'sells': [ " + bread + ", { 'item': 'minecraft:cake', 'price': 1, 'types': 7 } ]", "expected text"},
            {"'sells': [ " + bread + ", { 'item': 'minecraft:cake', 'price': 1, 'except_types': 'Not a name' } ]", "expected a type of villager"},
            {"'max_offers': 0, 'sells': [ " + bread + " ]", "max_offers: expected"}, {"'max_offers': 'two', 'sells': [ " + bread + " ]", "max_offers: expected"},
            {"'groups': [ 1 ], 'sells': [ " + bread + " ]", "groups: expected"}, {"'groups': { 'a': 3 }, 'sells': [ " + bread + " ]", "groups.a: expected"},
            {"'groups': { 'a': { 'sells': [ { 'item': 'minecraft:nothing', 'price': 1 } ] } }, 'sells': [ " + bread + " ]", "groups.a.sells[1]"},
            {"'groups': { 'a': { 'groups': {}, 'sells': [ " + bread + " ] } }, 'sells': [ " + bread + " ]", "groups.a.groups: unknown"},
        };
        for (String[] one : cases) {
            Report report = com.drehverschluss.tradescope.test.Files.use(scene, "farmer", level(one[0]));
            same(report.problems().size(), 1, one[0] + ": problems " + report.problems());
            check(report.problems().getFirst().contains(one[1]), one[0] + ": " + report.problems());
            Villager villager = villager(scene, "minecraft:farmer", one[0].contains("moon") ? VillagerType.PLAINS : VillagerType.SNOW, 1, 1);
            check(one[0].contains("moon") ? villager.getOffers().isEmpty() : villager.getOffers().stream().anyMatch(offer -> ItemStack.isSameItem(offer.getResult(), new ItemStack(Items.BREAD))), one[0] + ": the rest does not count: " + villager.getOffers().size());
        }
    }
}
