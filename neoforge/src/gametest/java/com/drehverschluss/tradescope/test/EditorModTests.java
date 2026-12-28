package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.client.editor.DraftPool;
import com.drehverschluss.tradescope.client.editor.DraftPool.Side;
import com.drehverschluss.tradescope.network.EditorRequest.Action;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.trader.Traders;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;

/** O: the editor with merchants of other mods. */
final class EditorModTests {
    private static final String BREAD = "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread', 'count': 6, 'price': %d } ] } } }";

    private EditorModTests() {}

    static void register() {
        TestList.add("o1_every_merchant", scene -> FileTests.usualFeatures(scene, () -> everyMerchant(scene)));
        TestList.add("o1_what_is_unknown_stays", EditorModTests::unknown);
        for (String trader : new String[] {"minecraft:wandering_trader", "goblintraders:goblin_trader", "goblintraders:vein_goblin_trader"}) if (Mods.loaded(ResourceLocation.parse(trader).getNamespace())) TestList.add("o5_new_pool_" + trader.replaceAll("[^a-z]", "_"), scene -> FileTests.usualFeatures(scene, () -> newPool(scene, trader)));
        TestList.add("o5_own_pools_of_a_file", EditorModTests::ownPools);
        TestList.add("o5_pool_with_a_chance", scene -> FileTests.usualFeatures(scene, () -> thirdPool(scene)));
        TestList.add("o2_group_chance", scene -> FileTests.usualFeatures(scene, () -> groupChance(scene)));
        TestList.addWith("goblintraders", "o3_goblins_roll_like_before", scene -> FileTests.usualFeatures(scene, () -> goblins(scene)));
        TestList.addWith("goblintraders", "o3_goblin_groups", scene -> FileTests.usualFeatures(scene, () -> goblinGroups(scene)));
        TestList.addWith("tombstone", "o3_no_editor_for_others", EditorModTests::noEditor);
        TestList.addWith("easy_villagers", "o4_trader_block", EditorModTests::traderBlock);
        TestList.addWith("easy_villagers", "o4_picked_up_villager", EditorModTests::pickedUp);
        TestList.addWith("easy_villagers", "o4_auto_trader_never_uses_the_old_price", EditorModTests::autoTrader);
    }

    // ---------------------------------------------------------------- helpers

    private static Bot creative(Scene scene) {
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        return bot;
    }

    private static Merchant merchant(Scene scene, ResourceLocation trader) {
        scene.removeMerchants();
        return BuiltInRegistries.VILLAGER_PROFESSION.containsKey(trader) ? scene.villager(trader.toString(), 1, null) : (Merchant) scene.mob(trader.toString());
    }

    private static Draft draft(Scene scene, Bot bot) {
        Result result = bot.editor(Action.OPEN, "");
        same(result.kind(), Kind.OPENED, "opened: " + result.message().map(Component::getString).orElse(""));
        return new Draft(result.file().orElseThrow(), scene.level.registryAccess());
    }

    private static Result save(Bot bot, Draft draft) {
        Result result = bot.save(draft.base(), false, draft.write().toString());
        same(result.kind(), Kind.SAVED, "saved: " + result.message().map(Component::getString).orElse(""));
        return result;
    }

    private static List<String> entries(DraftPool pool) {
        List<String> entries = new ArrayList<>();
        for (boolean buys : new boolean[] {false, true}) for (DraftEntry entry : pool.entries(buys)) entries.add(buys + " " + entry.kind() + " " + entry.name().getString() + " " + entry.stack() + " " + entry.priceText() + " " + entry.limit() + " " + entry.chance() + " " + entry.extras());
        return entries;
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject();
    }

    private static List<String> offers(Merchant merchant) {
        return merchant.getOffers().stream().map(offer -> Deals.text(offer) + " " + offer.getUses() + "/" + offer.getMaxUses()).toList();
    }

    // ---------------------------------------------------------------- every merchant

    /** Real merchants: a button, everything readable, nothing changed without a change, and after saving the same again. */
    private static void everyMerchant(Scene scene) {
        Files.use(scene);
        Bot bot = creative(scene);
        Set<String> mods = new TreeSet<>();
        for (ResourceLocation trader : FileTests.notOwn()) {
            mods.add(trader.getNamespace());
            merchant(scene, trader);
            scene.open(bot);
            check(bot.client.answers.getLast().editor(), "a button for " + trader);
            Draft draft = draft(scene, bot);
            check(!draft.isChanged() && draft.unfinished() == null && !draft.isEmpty(), trader + " is unchanged and complete");
            String name = draft.trader().getString();
            check(!name.isBlank() && !name.contains("entity."), trader + " has a name: " + name);
            int shown = 0, hidden = 0;
            List<List<String>> before = new ArrayList<>();
            for (DraftPool pool : draft.pools()) {
                before.add(entries(pool));
                for (boolean buys : new boolean[] {false, true}) for (DraftEntry entry : pool.entries(buys)) {
                    check(entry.kind() != DraftEntry.Kind.BROKEN, trader + ": " + entry.problem());
                    check(!entry.name().getString().isBlank(), trader + ": a name for every entry");
                    if (entry.stack().isEmpty()) {
                        hidden++;
                        TestMod.LOG.info("[INFO] {} has nothing to show for {}", trader, entry.name().getString());
                    } else shown++;
                }
                // forwards and back again
                double chance = pool.chance();
                pool.setChance(37.5);
                check(pool.isChanged(), trader + ": another chance is a change");
                pool.setChance(chance);
                check(!pool.isChanged(), trader + " " + pool.name() + " is back at " + chance);
                for (boolean buys : new boolean[] {false, true}) if (!pool.entries(buys).isEmpty()) {
                    DraftEntry first = pool.entries(buys).stream().filter(entry -> entry.extras().size() < 2).findFirst().orElse(null); // two extras leave no room for emeralds
                    if (first == null) continue;
                    Integer price = first.price();
                    first.setPrice(price == null || price != 7 ? 7 : 8);
                    check(pool.isChanged(first), trader + ": a new price is a change");
                    if (price == null || price > 0) first.setPrice(price);
                    else first.setPrice(0);
                    check(!pool.isChanged(), trader + " " + pool.name() + " is back at price " + price + ": " + first.name().getString());
                }
            }
            check(shown >= 4, trader + " has " + shown + " entries");
            check(Files.all().isEmpty(), "nothing is written yet");
            // One more thing in every pool: now all of them are in the file.
            for (DraftPool pool : draft.pools()) pool.add(false, new ItemStack(Items.STICK, 3)).setPrice(1);
            Result result = save(bot, draft);
            check(TraderFiles.file(trader) != null && !TraderFiles.file(trader).damaged(), trader + " has a good file");
            EditorFile file = result.file().orElseThrow();
            check(file.broken().isEmpty(), trader + ": " + file.broken().map(Component::getString).orElse(""));
            Draft again = new Draft(file, scene.level.registryAccess());
            check(!again.isChanged() && again.unfinished() == null, trader + " is unchanged after opening it again");
            same(again.write(), json(file.json()), trader + ": writing it again changes nothing");
            for (int i = 0; i < before.size(); i++) {
                List<String> now = entries(again.pools().get(i));
                check(now.stream().anyMatch(entry -> entry.contains("3 minecraft:stick 1 ")), trader + ": the new entry is there");
                // examples of random offers are different every time
                same(now.stream().filter(entry -> !entry.contains(" ORIGINAL ") && !entry.contains("3 minecraft:stick 1 ")).toList(), before.get(i).stream().filter(entry -> !entry.contains(" ORIGINAL ")).toList(), trader + ": the others are as before");
                same(now.size(), before.get(i).size() + 1, trader + ": number of entries");
            }
            Map<String, String> files = Files.all();
            save(bot, again);
            same(Files.all(), files, trader + ": saving without a change writes nothing");
            same(bot.editor(Action.RESTORE, again.base()).kind(), Kind.RESTORED, "restored");
            check(TraderFiles.file(trader) == null, trader + " has no file any more");
            if (hidden > 0) TestMod.LOG.info("[INFO] {}: {} of {} entries have nothing to show", trader, hidden, hidden + shown);
            scene.step("close", bot::close);
            Files.use(scene);
        }
        TestMod.LOG.info("[INFO] editor with {} merchants of {}", Traders.known().size(), mods);
        for (String mod : new String[] {"morevillagers", "goblintraders"}) check(!Mods.loaded(mod) || mods.contains(mod), "merchants of " + mod);
    }

    private static List<String> names(Draft draft) {
        return draft.pools().stream().map(pool -> pool.name() + "=" + pool.title().getString()).toList();
    }

    private static List<String> marks(Merchant merchant) {
        return merchant.getOffers().stream().map(offer -> com.drehverschluss.tradescope.trader.OfferMark.of(offer)).map(mark -> mark == null ? "-" : mark.entry()).toList();
    }

    /** Added, saved empty, filled, renamed and deleted. */
    private static void newPool(Scene scene, String trader) {
        Files.use(scene);
        Bot bot = creative(scene);
        ResourceLocation id = ResourceLocation.parse(trader);
        Merchant merchant = merchant(scene, id);
        scene.open(bot);
        Draft draft = draft(scene, bot);
        int usual = draft.pools().size();
        check(draft.canAddPool() && draft.canDelete() && !draft.isChanged(), "a merchant without levels");
        check(draft.pools().stream().allMatch(DraftPool::hasChance), "a chance for every pool");
        // There and away again is no change.
        draft.delete(draft.addPool());
        check(!draft.isChanged() && draft.pools().size() == usual, "added and deleted");

        DraftPool pool = draft.addPool();
        same(pool.name() + " " + java.util.Arrays.toString(pool.pick(Side.BOTH)) + " " + pool.chance() + " " + pool.title().getString(), "pool_" + (usual + 1) + " [1, 1] 100.0 Pool " + (usual + 1), "a new pool");
        check(draft.isChanged() && pool.isChanged() && !draft.isEmpty(), "a new pool is a change");
        Draft again = new Draft(save(bot, draft).file().orElseThrow(), scene.level.registryAccess());
        check(!again.isChanged() && again.pools().size() == usual + 1 && !again.pools().getLast().hasGoods(), "saved empty: " + names(again));
        for (int i = 0; i < 20; i++) {
            bot.editor(Action.ROLL, "");
            check(!merchant.getOffers().isEmpty() && marks(merchant).stream().noneMatch("-"::equals), "the other pools do not count: " + marks(merchant));
        }

        again.pools().getLast().add(false, new ItemStack(Items.STICK, 3)).setPrice(1);
        again = new Draft(save(bot, again).file().orElseThrow(), scene.level.registryAccess());
        bot.editor(Action.ROLL, "");
        String mark = "pool_" + (usual + 1) + "/sells/minecraft:stick";
        check(marks(merchant).contains(mark), "offers out of the new pool: " + marks(merchant));
        // Another name: the offers that are there already still belong to it, a new price reaches them.
        pool = again.pools().getLast();
        pool.rename("  Günstiges \u00a7cZeug  ");
        same(pool.title().getString(), "Günstiges cZeug", "the new name");
        check(again.isChanged(), "another name is a change");
        pool.entries(false).getFirst().setPrice(9);
        again = new Draft(save(bot, again).file().orElseThrow(), scene.level.registryAccess());
        same(again.pools().getLast().title().getString(), "Günstiges cZeug", "saved name");
        check(marks(merchant).contains(mark), "the offers are cut off: " + marks(merchant));
        same(merchant.getOffers().stream().filter(offer -> offer.getResult().is(Items.STICK)).findFirst().orElseThrow().getBaseCostA().getCount(), 9, "the new price reaches the old offer");
        pool = again.pools().getLast();
        pool.rename("");
        same(pool.title().getString(), "Pool " + (usual + 1), "without a name of its own");
        pool.rename("Günstiges cZeug");
        check(!again.isChanged(), "back at the saved name");
        pool.rename("x".repeat(200));
        same(pool.title().getString().length(), DraftPool.MAX_NAME, "a long name");

        // One pool after the other goes, also one of the normal ones, but never the last.
        String first = again.pools().getFirst().name();
        again.delete(again.pools().getFirst());
        Draft less = new Draft(save(bot, again).file().orElseThrow(), scene.level.registryAccess());
        check(less.pools().size() == usual && names(less).stream().noneMatch(name -> name.startsWith(first + "=")), "deleted: " + names(less));
        while (less.canDelete()) less.delete(less.pools().getFirst());
        same(less.pools().size(), 1, "the last pool");
        less.delete(less.pools().getFirst());
        same(less.pools().size(), 1, "the last pool is still there");
        less = new Draft(save(bot, less).file().orElseThrow(), scene.level.registryAccess());
        bot.editor(Action.ROLL, "");
        same(marks(merchant), List.of(mark), "only the new pool is left");
        DraftPool next = less.addPool();
        check(!next.name().equals(mark.substring(0, mark.indexOf('/'))), "the same key twice: " + names(less));

        same(bot.editor(Action.RESTORE, less.base()).kind(), Kind.RESTORED, "restored");
        same(draft(scene, bot).pools().size(), usual, "pools after restoring the default");
        bot.editor(Action.ROLL, "");
        check(marks(merchant).stream().allMatch("-"::equals), "the normal offers are back: " + marks(merchant));
        scene.step("close", bot::close);
    }

    /** Written by hand, with names nobody else would choose, some goods right in the file, and saved as it is. */
    private static void ownPools(Scene scene) {
        String file = "{ 'trader': 'minecraft:wandering_trader', 'name': 'Right in the file', 'pick': 1, 'sells': [ { 'item': 'minecraft:stick', 'price': 1 } ], 'groups': { 'My own/one': { 'name': 'Shown', 'group_chance': 0.4, 'sells': [ { 'item': 'minecraft:apple', 'price': 1 } ], 'mine': 7 },"
            + " 'pool_4': { 'pick_sells': [1, 2], 'sells': [ { 'item': 'minecraft:cake', 'price': 1 } ] }, 'nothing': { 'pick': 1 } } }";
        Bot bot = creative(scene);
        FileTests.good(scene, "w", file.replace("'mine': 7", "'group_chance': 0.4"));
        Files.use(scene, "w", file);
        merchant(scene, ResourceLocation.parse("minecraft:wandering_trader"));
        scene.open(bot);
        Draft draft = draft(scene, bot);
        same(names(draft), List.of("=Right in the file", "My own/one=Shown", "pool_4=Pool 4", "nothing=nothing"), "pools");
        check(!draft.isChanged(), "unchanged");
        same(draft.write(), json(file), "written again");
        Map<String, String> before = Files.all();
        save(bot, draft);
        same(Files.all(), before, "saving without a change writes nothing");
        same(draft.addPool().name(), "pool_5", "the next free key");
        // What stands right in the file goes completely, everything else stays.
        draft.delete(draft.pools().getFirst());
        JsonObject written = draft.write(), groups = written.getAsJsonObject("groups");
        same(written.keySet().toString(), "[trader, groups]", "what is left in the file");
        same(groups.keySet().toString(), "[My own/one, pool_4, nothing, pool_5]", "groups");
        same(groups.getAsJsonObject("My own/one").get("mine").getAsInt(), 7, "unknown settings");
        same(bot.save(draft.base(), false, file.replace("'Shown'", "[ 1 ]").replace('\'', '"')).kind(), Kind.REFUSED, "a name that is no text");
        scene.step("close", bot::close);
        // Professions keep their five levels.
        Files.use(scene);
        merchant(scene, ResourceLocation.parse("minecraft:farmer"));
        scene.open(bot);
        Draft farmer = draft(scene, bot);
        check(!farmer.canAddPool() && !farmer.canDelete(), "a level can be added or deleted");
        farmer.delete(farmer.pools().getFirst());
        same(farmer.pools().size(), 5, "levels");
        scene.step("close", bot::close);
    }

    /** A third pool of the wandering trader that every fifth one has. */
    private static void thirdPool(Scene scene) {
        Files.use(scene);
        Bot bot = creative(scene);
        merchant(scene, ResourceLocation.parse("minecraft:wandering_trader"));
        scene.open(bot);
        Draft draft = draft(scene, bot);
        DraftPool pool = draft.addPool();
        pool.setChance(20);
        pool.add(false, new ItemStack(Items.NETHERITE_INGOT)).setPrice(60);
        save(bot, draft);
        int some = 0;
        for (int i = 0; i < 1000; i++) {
            var trader = net.minecraft.world.entity.EntityType.WANDERING_TRADER.create(scene.level);
            trader.setPos(scene.origin.getX(), scene.origin.getY(), scene.origin.getZ());
            List<String> marks = marks(trader);
            if (marks.contains("pool_3/sells/minecraft:netherite_ingot")) some++;
            same(marks.stream().filter(mark -> !mark.startsWith("pool_3")).count(), 6L, "offers of the other pools");
        }
        TestMod.LOG.info("[INFO] o5: {} of 1000 have the third pool", some);
        check(some > 140 && some < 260, some + " of 1000 have the third pool, expected about 200");
        scene.step("close", bot::close);
    }

    /** Random offers of a mod that is gone, or that make nothing right now. */
    private static void unknown(Scene scene) {
        String file = BREAD.replace("%d", "1").replace("'sells': [", "'sells': [ { 'original': '1/GoneListing/thing', 'price': 9 }, { 'item': 'gonemod:thing', 'price': 2 },");
        Files.use(scene, "farmer", file);
        Bot bot = creative(scene);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        Draft draft = draft(scene, bot);
        DraftPool pool = draft.pools().getFirst();
        same(pool.entries(false).stream().map(DraftEntry::kind).toList(), List.of(DraftEntry.Kind.ORIGINAL, DraftEntry.Kind.BROKEN, DraftEntry.Kind.ITEM), "kinds");
        same(pool.entries(false).getFirst().name().getString(), "1/GoneListing/thing", "it says what it is");
        check(pool.entries(false).getFirst().stack().isEmpty() && pool.entries(false).get(1).problem() != null, "nothing to show");
        pool.entries(false).get(2).setPrice(5);
        save(bot, draft);
        same(json(Files.all().get("traders/farmer.json")), json(file.replace("'count': 6, 'price': 1", "'count': 6, 'price': 5")), "everything else is as before");
    }

    // ---------------------------------------------------------------- groups

    private static void groupChance(Scene scene) {
        String file = "{ 'trader': 'minecraft:wandering_trader', 'groups': { 'a': { 'sells': [ { 'item': 'minecraft:stone', 'price': 1 } ] }, 'b': { 'group_chance': %s, 'buys': [ { 'item': 'minecraft:coal', 'price': 1 } ] } } }";
        Files.use(scene, "w", String.format(file, "0.50"));
        Bot bot = creative(scene);
        Merchant trader = (Merchant) scene.mob("minecraft:wandering_trader");
        scene.open(bot);
        Draft draft = draft(scene, bot);
        DraftPool first = draft.pools().get(0), second = draft.pools().get(1);
        check(first.hasChance() && first.chance() == 100 && second.chance() == 50, "read: " + first.chance() + " " + second.chance());
        for (double percent : new double[] {0, 0.1, 1, 12.5, 29, 35, 57, 99, 100}) {
            second.setChance(percent);
            same(second.chance(), percent, "chance");
            check(second.isChanged(), "changed");
        }
        second.setChance(29);
        check(draft.write().toString().contains("\"group_chance\":0.29,"), "written without tiny mistakes: " + draft.write());
        second.setChance(500);
        same(second.chance(), 100.0, "highest");
        second.setChance(-3);
        same(second.chance(), 0.0, "lowest");
        second.setChance(50);
        check(!draft.isChanged(), "0.50 is back: " + draft.write());
        first.setChance(100);
        check(!draft.isChanged(), "still without a number");
        first.setChance(0);
        second.setChance(100);
        same(save(bot, draft).rollNeeded(), true, "the merchant has to roll");
        same(bot.editor(Action.ROLL, "").kind(), Kind.ROLLED, "rolled");
        same(offers(trader), List.of("1 minecraft:coal -> 1 minecraft:emerald 0/16"), "only the second group");
        same(json(Files.all().get("traders/w.json")).getAsJsonObject("groups").getAsJsonObject("a").get("group_chance").getAsDouble(), 0.0, "written");
        // Villagers have no such number, unless somebody has written one.
        Files.use(scene, "farmer", BREAD.replace("%d", "1").replace("'1': {", "'1': { 'group_chance': 0.4,"));
        scene.step("close", bot::close);
        scene.removeMerchants();
        scene.villager("minecraft:farmer", 1, null);
        scene.villager("minecraft:farmer", 1, Deals.all());
        scene.open(bot);
        draft = draft(scene, bot);
        check(draft.pools().get(0).hasChance() && draft.pools().get(0).chance() == 40 && !draft.pools().get(1).hasChance(), "levels");
        // Something that is no number stays until it is changed.
        Files.use(scene, "farmer", BREAD.replace("%d", "1").replace("'1': {", "'1': { 'group_chance': 'often',"));
        draft = draft(scene, bot);
        check(draft.pools().getFirst().chance() == 100 && !draft.isChanged() && draft.write().toString().contains("often"), "unreadable");
    }

    /** What a goblin has after rolling in the editor is what Goblin Traders itself would have drawn. */
    private static void goblins(Scene scene) {
        Files.use(scene);
        Bot bot = creative(scene);
        for (String type : new String[] {"goblintraders:goblin_trader", "goblintraders:vein_goblin_trader"}) {
            Merchant goblin = merchant(scene, ResourceLocation.parse(type));
            scene.open(bot);
            Set<String> seen = new TreeSet<>();
            Map<String, Integer> alone = new TreeMap<>(), rolled = new TreeMap<>();
            EntityType<?> kind = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(type));
            for (int i = 0; i < 600; i++) {
                Mob fresh = (Mob) kind.create(scene.level);
                fresh.setPos(((Entity) goblin).position());
                count(alone, (Merchant) fresh);
                List<MerchantOffer> held = List.copyOf(goblin.getOffers());
                same(bot.editor(Action.ROLL, "").kind(), Kind.ROLLED, "rolled");
                count(rolled, goblin);
                check(goblin.getOffers().stream().noneMatch(held::contains), "no old offer is left");
                check(goblin.getOffers().stream().allMatch(offer -> offer.getClass().getSimpleName().equals("GoblinMerchantOffer")), "still offers of the mod");
                same(bot.client.state.offers().size(), goblin.getOffers().size(), "the client has them");
                seen.addAll(offers(goblin));
            }
            Set<String> all = new TreeSet<>(alone.keySet());
            all.addAll(rolled.keySet());
            for (String offer : all) {
                int a = alone.getOrDefault(offer, 0), b = rolled.getOrDefault(offer, 0);
                check(Math.abs(a - b) <= 6 * Math.sqrt(a + b + 1), type + ", " + offer + ": " + a + " times alone, " + b + " times in the editor");
            }
            check(seen.size() > 10, "different offers: " + seen.size());
            scene.step("close", bot::close);
        }
    }

    /** How many offers it has, and which goods. */
    private static void count(Map<String, Integer> counts, Merchant merchant) {
        counts.merge(merchant.getOffers().size() + " offers", 1, Integer::sum);
        for (MerchantOffer offer : merchant.getOffers()) counts.merge(offer.getBaseCostA().getItem() + " -> " + offer.getResult().getItem(), 1, Integer::sum);
    }

    private static void goblinGroups(Scene scene) {
        Files.use(scene);
        Bot bot = creative(scene);
        Merchant goblin = merchant(scene, ResourceLocation.parse("goblintraders:goblin_trader"));
        scene.open(bot);
        Draft draft = draft(scene, bot);
        List<String> names = draft.pools().stream().map(DraftPool::name).toList();
        TestMod.LOG.info("[INFO] goblin: {}", draft.pools().stream().map(pool -> pool.name() + " " + pool.chance() + "% " + java.util.Arrays.toString(pool.pick(Side.BOTH)) + " of " + (pool.entries(false).size() + pool.entries(true).size())).toList());
        check(List.of("common", "uncommon", "rare", "epic", "legendary").containsAll(names) && names.size() >= 4, "groups: " + names);
        check(draft.pools().stream().allMatch(DraftPool::hasChance), "each with a chance");
        check(draft.pools().stream().anyMatch(pool -> pool.chance() < 100), "some are not always there");
        for (DraftPool pool : draft.pools()) {
            pool.setChance(pool == draft.pools().getLast() ? 100 : 0);
            pool.setPick(Side.BOTH, new int[] {999, 999});
        }
        DraftPool last = draft.pools().getLast();
        last.entries(true).clear();
        last.entries(false).clear();
        last.add(false, new ItemStack(Items.ELYTRA)).setPrice(60);
        last.add(true, new ItemStack(Items.DIRT, 64)).setPrice(2);
        check(save(bot, draft).rollNeeded(), "it has to roll");
        scene.step("roll", () -> bot.editor(Action.ROLL, ""));
        same(offers(goblin).stream().sorted().toList(), List.of("60 minecraft:emerald -> 1 minecraft:elytra 0/12", "64 minecraft:dirt -> 2 minecraft:emerald 0/16"), "only the last group");
        check(goblin.getOffers().stream().allMatch(offer -> OfferMark.of(offer) != null), "from the file");
        // It trades, and a new price counts at once.
        bot.set(9, new ItemStack(Items.DIRT, 64));
        bot.tick();
        bot.player().setGameMode(GameType.SURVIVAL);
        int dirt = goblin.getOffers().getFirst().getResult().is(Items.EMERALD) ? 0 : 1;
        scene.trade("sell to the goblin", bot, TradeReason.OK, Deals.line(bot, dirt, 1, Deals.use(bot, 9, 64)));
        bot.player().setGameMode(GameType.CREATIVE);
        draft = draft(scene, bot);
        draft.pools().getLast().entries(true).getFirst().setPrice(3);
        check(!save(bot, draft).rollNeeded(), "a price needs no roll");
        same(offers(goblin).get(dirt), "64 minecraft:dirt -> 3 minecraft:emerald 1/16", "new price, same stock");
        CompoundTag saved = new CompoundTag();
        ((Mob) goblin).addAdditionalSaveData(saved);
        Mob loaded = (Mob) ((Mob) goblin).getType().create(scene.level);
        loaded.readAdditionalSaveData(saved);
        same(offers((Merchant) loaded), offers(goblin), "after loading");
        // Whatever the config of the mod or another file has in the way of groups, all of them are there.
        StringBuilder many = new StringBuilder("{ 'trader': 'goblintraders:goblin_trader', 'groups': { ");
        for (int i = 1; i <= 11; i++) many.append(i > 1 ? ", " : "").append("'g").append(i).append("': { 'sells': [ { 'item': 'minecraft:stick', 'count': ").append(i).append(", 'price': 1 } ] }");
        Files.use(scene, "many", many.append(" } }").toString());
        draft = draft(scene, bot);
        same(draft.pools().size(), 11, "groups");
        draft.pools().get(10).entries(false).getFirst().setPrice(2);
        save(bot, draft);
        same(json(Files.all().get("traders/many.json")).getAsJsonObject("groups").size(), 11, "none is lost");
    }

    private static void noEditor(Scene scene) {
        Bot bot = creative(scene);
        scene.mob("tombstone:grave_guardian");
        scene.open(bot);
        check(!bot.client.answers.getLast().editor(), "no button");
        for (Action action : Action.values()) same(bot.editor(action, "").kind(), Kind.REFUSED, "" + action);
    }

    // ---------------------------------------------------------------- Easy Villagers

    /** Saves the block like the game does with its chunk and builds it again from that. */
    private static BlockEntity reload(Scene scene, BlockPos pos) {
        BlockEntity block = scene.level.getBlockEntity(pos);
        CompoundTag saved = block.saveWithFullMetadata(scene.level.registryAccess());
        BlockEntity loaded = BlockEntity.loadStatic(pos, block.getBlockState(), saved, scene.level.registryAccess());
        scene.level.removeBlockEntity(pos);
        scene.level.setBlockEntity(loaded);
        scene.merchants.clear();
        scene.merchants.add(Mods.inside(loaded));
        return loaded;
    }

    private static void traderBlock(Scene scene) {
        Files.use(scene);
        BlockPos pos = scene.origin.offset(0, 0, 2);
        Villager villager = scene.villager("minecraft:farmer", 3, null);
        villager.setVillagerXp(80);
        BlockEntity block = Mods.traderBlock(scene, pos, villager);
        Bot bot = creative(scene);
        check(Mods.open(block, bot), "opened");
        check(bot.client.answers.getLast().editor(), "a button at the block");
        Draft draft = draft(scene, bot);
        DraftPool pool = draft.pools().getFirst();
        pool.entries(false).clear();
        pool.entries(true).clear();
        pool.add(false, new ItemStack(Items.DIAMOND, 2)).setPrice(9);
        pool.add(true, new ItemStack(Items.STICK, 5)).setPrice(1);
        pool.setPick(Side.BOTH, new int[] {2, 2});
        check(save(bot, draft).rollNeeded(), "it has to roll");
        scene.level.getChunkAt(pos).setUnsaved(false);
        scene.step("roll", () -> same(bot.editor(Action.ROLL, "").kind(), Kind.ROLLED, "rolled"));
        check(scene.level.getChunkAt(pos).isUnsaved(), "the game knows that the block has to be saved");
        Villager inside = Mods.inside(block);
        List<String> rolled = offers(inside);
        check(rolled.containsAll(List.of("9 minecraft:emerald -> 2 minecraft:diamond 0/12", "5 minecraft:stick -> 1 minecraft:emerald 0/16")) && rolled.size() == 6, "offers of all three levels: " + rolled);
        same(inside.getVillagerData().getLevel() + " " + inside.getVillagerXp(), "3 80", "level and experience");
        scene.step("close", bot::close);

        same(offers(Mods.inside(reload(scene, pos))), rolled, "after loading the world again");
        block = scene.level.getBlockEntity(pos);
        ItemStack item = (ItemStack) Mods.call(block, "removeVillager");
        item = ItemStack.parse(scene.level.registryAccess(), item.save(scene.level.registryAccess())).orElseThrow(); // in a chest over night
        Mods.call(block, "setVillager", item);
        scene.merchants.clear();
        scene.merchants.add(Mods.inside(block));
        same(offers(Mods.inside(block)), rolled, "after picking it up and putting it back");
        same(offers(Mods.inside(reload(scene, pos))), rolled, "and loading again");

        // The new price reaches it wherever it was in the meantime.
        block = scene.level.getBlockEntity(pos);
        check(Mods.open(block, bot), "opened again");
        draft = draft(scene, bot);
        draft.pools().getFirst().entries(false).getFirst().setPrice(4);
        check(!save(bot, draft).rollNeeded(), "a price needs no roll");
        check(offers(Mods.inside(block)).contains("4 minecraft:emerald -> 2 minecraft:diamond 0/12"), "new price in the block: " + offers(Mods.inside(block)));

        // The block is broken while the editor is open.
        scene.level.destroyBlock(pos, false);
        for (Action action : Action.values()) same(bot.editor(action, draft.base()).kind(), Kind.REFUSED, action + " without the block");
        same(bot.save(draft.base(), true, draft.write().toString()).kind(), Kind.REFUSED, "save without the block");
        scene.clearGround();
    }

    /** Out of the item into the world: a normal villager with everything it had. */
    private static void pickedUp(Scene scene) {
        Files.use(scene);
        Bot bot = creative(scene);
        Villager villager = scene.villager("minecraft:cleric", 2, null);
        villager.setVillagerXp(20);
        scene.open(bot);
        Draft draft = draft(scene, bot);
        draft.pools().get(1).add(false, new ItemStack(Items.APPLE, 7)).setPrice(2);
        draft.pools().get(1).setPick(Side.BOTH, new int[] {50, 50});
        save(bot, draft);
        scene.step("roll", () -> bot.editor(Action.ROLL, ""));
        List<String> rolled = offers(villager);
        check(rolled.contains("2 minecraft:emerald -> 7 minecraft:apple 0/12"), "rolled: " + rolled);
        scene.step("close", bot::close);
        ItemStack item = new ItemStack(Mods.item("easy_villagers:villager"));
        Class<?> data = Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData");
        Mods.call(data, "applyToItem", item, villager);
        scene.removeMerchants();
        item = ItemStack.parse(scene.level.registryAccess(), item.save(scene.level.registryAccess())).orElseThrow();
        // The price changes while it is in somebody's pocket.
        Files.use(scene, "cleric", Files.all().get("traders/minecraft_cleric.json").replaceAll("(\"count\": 7,\\s*\"price\": )2", "$15"));
        Villager placed = scene.place((Villager) Mods.call(data, "createEasyVillager", item, scene.level));
        List<String> expected = rolled.stream().map(offer -> offer.replace("2 minecraft:emerald -> 7 minecraft:apple", "5 minecraft:emerald -> 7 minecraft:apple")).toList();
        same(offers(placed), expected, "put down again");
        same(placed.getVillagerData().getLevel() + " " + placed.getVillagerXp(), "2 20", "level and experience");
        scene.open(bot);
        check(bot.client.answers.getLast().editor(), "a button for the villager that was put down");
        check(!draft(scene, bot).isChanged(), "opened");
        scene.step("roll", () -> same(bot.editor(Action.ROLL, "").kind(), Kind.ROLLED, "rolled again"));
        scene.step("close", bot::close);
    }

    /** The class it stands in also has fields for the client, so only this one may be looked up. */
    private static Object easyVillagersConfig() {
        try {
            return java.lang.invoke.MethodHandles.lookup().findStaticGetter(Mods.type("de.maxhenkel.easyvillagers.Main"), "SERVER_CONFIG", Mods.type("de.maxhenkel.easyvillagers.ServerConfig")).invoke();
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private static void autoTrader(Scene scene) {
        Files.use(scene, "farmer", String.format(BREAD, 1));
        BlockPos pos = scene.origin.offset(0, 0, 2);
        Villager villager = scene.villager("minecraft:farmer", 1, null);
        ItemStack item = new ItemStack(Mods.item("easy_villagers:villager"));
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", item, villager);
        scene.removeMerchants();
        scene.level.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("easy_villagers:auto_trader")).defaultBlockState(), 3);
        BlockEntity block = scene.level.getBlockEntity(pos);
        Mods.call(block, "setVillager", item);
        Mods.call(block, "setTradeIndex", 0);
        @SuppressWarnings("unchecked") List<ItemStack> input = (List<ItemStack>) Mods.get(block, "inputInventory"), output = (List<ItemStack>) Mods.get(block, "outputInventory");
        input.set(0, new ItemStack(Items.EMERALD, 64));
        int cooldown = (int) Mods.call(Mods.get(easyVillagersConfig(), "autoTraderCooldown"), "get");
        // It trades by the time of the world, so the test asks at a moment at which it would.
        var data = (net.minecraft.world.level.storage.ServerLevelData) scene.level.getLevelData();
        long time = data.getGameTime();
        data.setGameTime(time - time % cooldown + cooldown);
        try {
            Mods.call(block, "tick");
            same(input.getFirst().getCount() + " " + output.getFirst(), "63 6 minecraft:bread", "one trade at the old price");

            // Somebody saves another price at an ordinary farmer, the auto trader works on in the same tick.
            Bot bot = creative(scene);
            scene.villager("minecraft:farmer", 1, null);
            scene.open(bot);
            for (int price : new int[] {10, 3, 20}) {
                Draft draft = draft(scene, bot);
                draft.pools().getFirst().entries(false).getFirst().setPrice(price);
                save(bot, draft);
                int before = input.getFirst().getCount(), bread = output.stream().mapToInt(ItemStack::getCount).sum();
                Mods.call(block, "tick");
                same(before - input.getFirst().getCount(), price, "paid");
                same(output.stream().mapToInt(ItemStack::getCount).sum() - bread, 6, "bread");
                same(((net.minecraft.world.Container) Mods.call(block, "getTradeGuiInv")).getItem(0).getCount(), price, "its own window shows it");
            }
            // Other goods: what it has rolled stays, but never for less than it says.
            Draft draft = draft(scene, bot);
            draft.pools().getFirst().entries(false).getFirst().setItem(new ItemStack(Items.CAKE));
            save(bot, draft);
            MerchantOffer offer = (MerchantOffer) Mods.call(block, "getOffer");
            TestMod.LOG.info("[INFO] auto trader after the goods were exchanged: {}", offer == null ? "nothing" : Deals.text(offer));
            int before = input.getFirst().getCount();
            Mods.call(block, "tick");
            same(before - input.getFirst().getCount(), offer == null ? 0 : offer.getCostA().getCount(), "paid as shown");
            scene.step("close", bot::close);
        } finally {
            data.setGameTime(time);
        }
        scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        scene.clearGround();
    }
}
