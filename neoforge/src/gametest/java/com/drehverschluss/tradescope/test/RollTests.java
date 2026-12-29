package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.mixin.VillagerAccessor;
import com.drehverschluss.tradescope.network.EditorRequest.Action;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.RollOrders;
import com.drehverschluss.tradescope.trader.Rolled;
import com.drehverschluss.tradescope.trader.Traders;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.event.EventHooks;

/** "Only this farmer" or "all farmers": who gets new offers after a file has changed, and what nobody loses by it. */
final class RollTests {
    private static final String LEVEL = "{ 'trader': 'minecraft:%s', 'levels': { '%d': { 'pick': 2, 'sells': [ { 'item': 'minecraft:clock', 'price': 9 }, { 'item': 'minecraft:lead', 'price': 5 } ] } } }";

    private RollTests() {}

    static void register() {
        TestList.add("all1_only_the_level_that_has_changed", RollTests::oneLevel);
        TestList.add("all1_every_profession", RollTests::everyProfession);
        TestList.add("all2_one_is_not_loaded", RollTests::notLoaded);
        TestList.add("all2_server_restart", RollTests::restart);
        TestList.add("all2_new_villages_in_other_threads", RollTests::otherThreads);
        TestList.add("all3_while_somebody_trades", RollTests::whileTrading);
        TestList.add("all4_twice", RollTests::twice);
        TestList.add("all4_changed_and_changed_back", RollTests::back);
        TestList.add("all5_only_operators", RollTests::operators);
        TestList.add("all6_unclear", RollTests::unclear);
        TestList.add("all6_only_this_one", RollTests::onlyThis);
        TestList.add("all7_zombie", RollTests::zombie);
        TestList.add("all7_wandering_trader", RollTests::wandering);
        TestList.add("all8_at_a_stall", scene -> StallStaffTests.with(scene, stand -> stall(scene, stand)));
        TestList.add("all9_locked_without_a_file", RollTests::locked);
        TestList.addWith("goblintraders", "all10_goblin", RollTests::goblin);
        TestList.addWith("morevillagers", "all10_more_villagers", RollTests::moreVillagers);
        TestList.addWith("easy_villagers", "all10_easy_villagers", RollTests::easyVillagers);
    }

    // ---------------------------------------------------------------- helpers

    /** An operator in creative mode. */
    private static Bot operator(Scene scene) {
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        StallTests.op(bot);
        return bot;
    }

    /** It has learned every level like in the game. */
    static Villager grown(Scene scene, String profession, int level) {
        Villager villager = scene.villager(profession, 1, null);
        villager.getOffers();
        for (int i = 1; i < level; i++) ((VillagerAccessor) villager).tradescope$levelUp();
        same(villager.getVillagerData().getLevel(), level, "level");
        return villager;
    }

    private static List<MerchantOffer> offers(Merchant merchant) {
        return List.copyOf(merchant.getOffers());
    }

    private static Map<Integer, String> pools(Merchant merchant) {
        Map<Integer, String> pools = new TreeMap<>();
        for (int i = 0; i < merchant.getOffers().size(); i++) if (OfferMark.of(merchant.getOffers().get(i)) instanceof OfferMark mark) pools.put(i, mark.pool());
        return pools;
    }

    /** Which ones are still the very same objects. */
    private static List<Integer> kept(List<MerchantOffer> before, Merchant merchant) {
        List<MerchantOffer> now = merchant.getOffers();
        return IntStream.range(0, before.size()).filter(i -> now.stream().anyMatch(offer -> offer == before.get(i))).boxed().toList();
    }

    private static Result change(Bot bot, String file) {
        Result opened = bot.editor(Action.OPEN, "");
        Result saved = bot.save(opened.file().orElseThrow().base(), false, file.replace('\'', '"'));
        same(saved.kind(), Kind.SAVED, "saved: " + saved.message());
        return saved;
    }

    private static String everybody(Bot bot) {
        Result result = bot.editor(Action.ROLL_EVERYBODY, "");
        same(result.kind(), Kind.ROLLED, "rolled: " + result.message());
        return result.message().orElseThrow().getString();
    }

    private static Villager through(Scene scene, CompoundTag tag) {
        Villager villager = EntityType.VILLAGER.create(scene.level);
        villager.load(Files.throughBytes(tag));
        villager.setNoAi(true);
        scene.level.addFreshEntity(villager);
        scene.merchants.add(villager);
        return villager;
    }

    private static CompoundTag gone(Scene scene, Villager villager) {
        CompoundTag tag = villager.saveWithoutId(new CompoundTag());
        scene.merchants.remove(villager);
        villager.discard();
        return tag;
    }

    /** Without files, and nobody waits for anything from before. */
    private static void usual(Scene scene, Bot bot, ResourceLocation trader) {
        Files.use(scene);
        RollOrders.give(bot.player(), trader);
    }

    private static List<String> texts(Merchant merchant) {
        return merchant.getOffers().stream().map(offer -> Deals.text(offer) + " " + offer.getResult().getComponentsPatch() + " " + offer.getUses()).toList();
    }

    // ---------------------------------------------------------------- which offers

    /** A book of level 1 somebody has waited for stays when level 2 changes. */
    private static void oneLevel(Scene scene) {
        Files.use(scene);
        Villager librarian = null;
        for (int i = 0; i < 60 && librarian == null; i++) {
            Villager one = grown(scene, "minecraft:librarian", 3);
            if (one.getOffers().stream().limit(2).anyMatch(offer -> offer.getResult().is(Items.ENCHANTED_BOOK)) && one.getOffers().size() == 6) librarian = one;
        }
        check(librarian != null, "no librarian with a book on level 1");
        librarian.setVillagerXp(100);
        librarian.getOffers().getFirst().increaseUses();
        Bot bot = operator(scene);
        scene.merchants.remove(librarian);
        scene.merchants.add(librarian);
        scene.open(bot);
        List<MerchantOffer> before = offers(librarian);
        Result saved = change(bot, String.format(LEVEL, "librarian", 2));
        same(saved.others().orElseThrow(), List.of("2"), "levels for the question");
        check(saved.rollNeeded(), "this one needs it as well");
        same(kept(before, librarian), List.of(0, 1, 2, 3, 4, 5), "nothing happens by saving");
        String answer = everybody(bot);
        same(kept(before, librarian), List.of(0, 1, 4, 5), "all other levels stay");
        same(pools(librarian), Map.of(2, "2", 3, "2"), "the new ones stand where the old ones stood");
        same(librarian.getOffers().getFirst().getUses(), 1, "stock");
        same(librarian.getVillagerXp() + " " + librarian.getVillagerData().getLevel(), "100 3", "experience and level");
        for (Merchant other : scene.merchants) same(pools(other).size(), 2, "every librarian");
        check(answer.startsWith("New offers: " + scene.merchants.size() + " "), answer);
        // Back to the usual offers: only these two change again.
        List<MerchantOffer> second = offers(librarian);
        Result restored = bot.editor(Action.RESTORE, bot.editor(Action.OPEN, "").file().orElseThrow().base());
        same(restored.kind() + " " + restored.others().orElseThrow(), "RESTORED [2]", "back to normal");
        everybody(bot);
        same(kept(second, librarian) + " " + pools(librarian) + " " + librarian.getOffers().size(), "[0, 1, 4, 5] {} 6", "after going back");
    }

    /** Whatever the game offers, it is always clear which level an offer is from. */
    private static void everyProfession(Scene scene) {
        Bot bot = operator(scene);
        long start = System.nanoTime();
        int number = 0, slowest = 0;
        for (VillagerProfession profession : Traders.professions()) {
            ResourceLocation id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
            for (int level = 1; level <= 5; level++) {
                usual(scene, bot, id);
                scene.removeMerchants();
                for (int i = 0; i < 8; i++) grown(scene, id.toString(), 5 - i % 2);
                List<List<MerchantOffer>> before = scene.merchants.stream().map(RollTests::offers).toList();
                Files.use(scene, "one", String.format(LEVEL.replace("minecraft:%s", "%s"), id, level));
                long now = System.nanoTime();
                RollOrders.Done done = RollOrders.give(bot.player(), id);
                slowest = Math.max(slowest, (int) ((System.nanoTime() - now) / 1_000_000));
                // The innkeeper of Loot & Explore draws a random item from a tag for each offer, so sometimes nobody can tell its level. Then this villager has to stay as it is.
                boolean mayBeUnclear = id.getNamespace().equals("loot_n_explore");
                same((mayBeUnclear ? 0 : done.unclear()) + " " + done.pools(), "0 [" + level + "]", id + " level " + level);
                int untouched = 0;
                for (int i = 0; i < scene.merchants.size(); i++) {
                    Villager villager = (Villager) scene.merchants.get(i);
                    boolean has = villager.getVillagerData().getLevel() >= level;
                    int gone = before.get(i).size() - kept(before.get(i), villager).size();
                    if (mayBeUnclear && has && gone == 0 && pools(villager).isEmpty()) {
                        untouched++;
                        continue;
                    }
                    check(gone <= 2 && pools(villager).size() == (has ? 2 : 0) && pools(villager).values().stream().allMatch(("" + level)::equals), id + " level " + level + ": " + gone + " gone, " + pools(villager));
                    number++;
                }
                same(untouched, done.unclear(), id + " level " + level + ": those nobody can tell anything about, and nobody else, keep everything");
            }
        }
        TestMod.LOG.info("[INFO] {} villagers of all professions, every level found, {} ms, slowest order {} ms", number, (System.nanoTime() - start) / 1_000_000, slowest);
    }

    /** Another mod has sorted the list: nobody can tell any more, so nothing is touched. */
    private static void unclear(Scene scene) {
        Files.use(scene);
        Bot bot = operator(scene);
        Villager mixed = null;
        for (int i = 0; i < 40 && mixed == null; i++) {
            Villager one = grown(scene, "minecraft:farmer", 3);
            Collections.reverse(one.getOffers());
            mixed = one;
        }
        List<MerchantOffer> before = offers(mixed);
        scene.open(bot);
        change(bot, String.format(LEVEL, "farmer", 2));
        String answer = everybody(bot);
        same(kept(before, mixed).size(), before.size(), "it keeps all of them");
        check(answer.contains("1 keep their offers"), answer);
        // For the one in front of the player there is still a way: all of its offers.
        same(bot.editor(Action.ROLL_CHANGED, "").kind(), Kind.ROLLED, "only this one");
        same(kept(before, mixed), List.of(), "all new");
        same(pools(mixed), Map.of(2, "2", 3, "2"), "level 2 from the file");
    }

    private static void onlyThis(Scene scene) {
        Files.use(scene);
        Villager other = grown(scene, "minecraft:mason", 3), mine = grown(scene, "minecraft:mason", 3);
        Bot bot = operator(scene);
        scene.open(bot);
        change(bot, String.format(LEVEL, "mason", 3));
        List<MerchantOffer> before = offers(mine), others = offers(other);
        same(bot.editor(Action.ROLL_CHANGED, "").kind(), Kind.ROLLED, "answer");
        same(kept(before, mine), List.of(0, 1, 2, 3), "only level 3 of this one");
        same(kept(others, other).size(), others.size(), "nobody else");
        // Later all others: this one has them already.
        Result again = change(bot, String.format(LEVEL, "mason", 3).replace("'price': 9", "'price': 8"));
        same(again.rollNeeded() + " " + again.others(), "false Optional.empty", "nobody is asked again because of a price");
        String two = String.format(LEVEL, "mason", 3).replace("'levels': {", "'levels': { '5': { 'sells': [ { 'item': 'minecraft:clock', 'price': 1 } ] },");
        again = change(bot, two);
        same(again.rollNeeded() + " " + again.others().orElseThrow(), "false [3, 5]", "with something new the levels from before come along");
        everybody(bot);
        same(pools(other), Map.of(4, "3", 5, "3"), "now the other one");
    }

    // ---------------------------------------------------------------- once, wherever they are

    private static void notLoaded(Scene scene) {
        Files.use(scene);
        Villager here = grown(scene, "minecraft:farmer", 2), away = grown(scene, "minecraft:farmer", 2);
        CompoundTag saved = gone(scene, away);
        check(!saved.contains(Rolled.KEY), "nothing is written without an order");
        Bot bot = operator(scene);
        scene.open(bot);
        change(bot, String.format(LEVEL, "farmer", 2));
        everybody(bot);
        same(pools(here).size(), 2, "the one that is there");
        Villager back = through(scene, saved);
        List<MerchantOffer> first = offers(back);
        same(pools(back), Map.of(2, "2", 3, "2"), "as soon as it is loaded");
        // Saved without anybody having looked at it.
        Villager unseen = through(scene, saved);
        CompoundTag again = gone(scene, unseen);
        List<String> before = texts(through(scene, again));
        same(texts(through(scene, again)), before, "only once: the same offers every time it is loaded");
        same(kept(first, back).size(), first.size(), "nothing changes by asking again");
        // One that is born or gets its profession after the order has the new offers anyway.
        Villager born = scene.villager("minecraft:farmer", 1, null);
        List<MerchantOffer> fresh = offers(born);
        same(kept(fresh, born).size(), fresh.size(), "a new one is left alone");
    }

    private static void restart(Scene scene) {
        Files.use(scene);
        Villager away = grown(scene, "minecraft:shepherd", 2);
        CompoundTag saved = gone(scene, away);
        grown(scene, "minecraft:shepherd", 2);
        Bot bot = operator(scene);
        scene.open(bot);
        change(bot, String.format(LEVEL, "shepherd", 1));
        everybody(bot);
        // Whatever is in the memory is gone, the file of the world counts.
        Map<?, ?> cache = (Map<?, ?>) Mods.get(scene.level.getServer().overworld().getDataStorage(), "cache");
        net.neoforged.neoforge.common.IOUtilities.waitUntilIOWorkerComplete(); // the file is written in another thread
        check(cache.remove("tradescope_rolls") != null, "it was not there");
        RollOrders.stopped();
        RollOrders.ready(scene.level.getServer());
        Villager back = through(scene, saved);
        same(pools(back), Map.of(0, "1", 1, "1"), "after the restart");
        cache.remove("tradescope_rolls");
        RollOrders.ready(scene.level.getServer());
        List<MerchantOffer> before = offers(back);
        same(kept(before, back).size(), before.size(), "not again");
    }

    /** While the world is made, villagers roll their first offers in other threads, also while the server works out what a trader usually has. */
    private static void otherThreads(Scene scene) {
        Files.use(scene, "farmer", String.format(LEVEL, "farmer", 1));
        Bot bot = operator(scene);
        ResourceLocation trader = ResourceLocation.parse("minecraft:farmer");
        RollOrders.give(bot.player(), trader);
        List<Villager> made = new java.util.ArrayList<>();
        for (int i = 0; i < 400; i++) {
            Villager villager = EntityType.VILLAGER.create(scene.level);
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            made.add(villager);
        }
        Villager old = grown(scene, "minecraft:farmer", 1);
        var work = java.util.concurrent.CompletableFuture.allOf(made.stream().map(one -> java.util.concurrent.CompletableFuture.runAsync(() -> one.saveWithoutId(new CompoundTag()))).toArray(java.util.concurrent.CompletableFuture[]::new));
        while (!work.isDone()) RollOrders.give(bot.player(), trader); // the server goes on meanwhile
        work.join();
        for (Villager one : made) same(pools(one), Map.of(0, "1", 1, "1"), "offers from the file");
        check(made.stream().allMatch(one -> ((Rolled) one).tradescope$rolled() > 0), "they know the order");
        List<MerchantOffer> before = offers(old);
        ((Rolled) old).tradescope$rolled(1);
        MerchantOffers elsewhere = java.util.concurrent.CompletableFuture.supplyAsync(old::getOffers).join();
        check(elsewhere.size() == before.size() && IntStream.range(0, before.size()).allMatch(i -> elsewhere.get(i) == before.get(i)) && ((Rolled) old).tradescope$rolled() == 1, "one with offers waits for the thread of the server");
    }

    private static void whileTrading(Scene scene) {
        Files.use(scene, "farmer", "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread', 'price': 1 }, { 'item': 'minecraft:cake', 'price': 2 } ] } } }");
        Villager theirs = scene.villager("minecraft:farmer", 1, null);
        Bot customer = scene.bot();
        Scene.stock(customer);
        scene.open(customer);
        Bot bot = operator(scene);
        scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        TradeRequest table = customer.request(List.of(Deals.line(customer, 1, 1)));
        int updates = customer.client.updates;
        Result restored = bot.editor(Action.RESTORE, bot.editor(Action.OPEN, "").file().orElseThrow().base());
        same(restored.others().orElseThrow(), List.of(), "for the others nothing has changed since the last order, only what is there now does not fit any more");
        scene.step("everybody", () -> everybody(bot));
        customer.read();
        check(customer.client.updates > updates, "the open window hears about it");
        same(customer.client.state.offers().size(), theirs.getOffers().size(), "offers in the window");
        check(theirs.getOffers().stream().noneMatch(offer -> offer.getResult().is(Items.CAKE) && OfferMark.of(offer) != null), "the file is gone");
        same(scene.trade("what was on the table", customer, table), TradeReason.OUTDATED, "an old request");
        same(customer.client.vanilla.size(), theirs.getOffers().size(), "the vanilla window as well");
        scene.step("close", customer::close);
    }

    private static void twice(Scene scene) {
        Files.use(scene);
        Villager farmer = grown(scene, "minecraft:farmer", 2);
        CompoundTag saved = farmer.saveWithoutId(new CompoundTag());
        Bot bot = operator(scene);
        scene.open(bot);
        change(bot, String.format(LEVEL, "farmer", 1));
        everybody(bot);
        List<MerchantOffer> before = offers(farmer);
        everybody(bot);
        same(kept(before, farmer).size(), before.size(), "nothing has changed since then");
        change(bot, String.format(LEVEL, "farmer", 2));
        everybody(bot);
        same(pools(farmer), Map.of(2, "2", 3, "2"), "level 1 is usual again, level 2 from the file");
        same(kept(before, farmer), List.of(), "both levels");
        // One that has missed both does everything at once.
        Villager late = through(scene, saved);
        same(pools(late), Map.of(2, "2", 3, "2"), "two orders at once");
    }

    private static void back(Scene scene) {
        String file = String.format(LEVEL, "farmer", 1);
        Files.use(scene, "farmer", file);
        scene.villager("minecraft:farmer", 1, null);
        Bot bot = operator(scene);
        scene.open(bot);
        everybody(bot);
        same(change(bot, file.replace("'price': 9", "'price': 3, 'limit': 5")).others(), java.util.Optional.empty(), "price and limit reach everybody");
        same(change(bot, file.replace("lead", "bell")).others(), java.util.Optional.of(List.of("1")), "something else to sell");
        same(change(bot, file).others().orElse(List.of()), List.of(), "as it was");
        same(change(bot, file.replace("'pick': 2", "'pick': 1")).others(), java.util.Optional.of(List.of("1")), "another number");
        String wanted = "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:clock', 'price': 9 } ], 'buys': [ { 'id': 'w', 'match': '#minecraft:swords', 'with': { 'durability': '%d+' }, 'price': 3 } ] } } }";
        change(bot, String.format(wanted, 40));
        everybody(bot);
        Result conditions = change(bot, String.format(wanted, 60));
        same(conditions.others() + " " + conditions.rollNeeded(), "Optional.empty false", "other conditions count at once");
    }

    // ---------------------------------------------------------------- who may

    private static void operators(Scene scene) {
        Files.use(scene);
        Villager farmer = grown(scene, "minecraft:farmer", 1);
        Bot bot = scene.bot();
        bot.player().setGameMode(GameType.CREATIVE);
        scene.open(bot);
        same(change(bot, String.format(LEVEL, "farmer", 1)).others(), java.util.Optional.empty(), "nobody else is asked");
        List<MerchantOffer> before = offers(farmer);
        Result refused = bot.editor(Action.ROLL_EVERYBODY, "");
        same(refused.kind() + " " + ((TranslatableContents) refused.message().orElseThrow().getContents()).getKey(), "REFUSED tradescope.editor.answer.not_everybody", "answer");
        same(kept(before, farmer).size(), before.size(), "nothing happened");
        same(bot.editor(Action.ROLL_CHANGED, "").kind(), Kind.ROLLED, "the one in front of the player is fine");
        StallTests.op(bot);
        bot.player().setGameMode(GameType.SURVIVAL);
        same(bot.editor(Action.ROLL_EVERYBODY, "").kind(), Kind.REFUSED, "not without the editor");
        bot.player().setGameMode(GameType.CREATIVE);
        same(bot.editor(Action.ROLL_EVERYBODY, "").kind(), Kind.ROLLED, "an operator");
    }

    // ---------------------------------------------------------------- other merchants

    private static void zombie(Scene scene) {
        Files.use(scene);
        Villager farmer = grown(scene, "minecraft:farmer", 1);
        Bot bot = operator(scene);
        scene.open(bot);
        change(bot, String.format(LEVEL, "farmer", 1));
        everybody(bot);
        scene.step("close", bot::close);
        List<String> before = texts(farmer);
        ZombieVillager zombie = EntityType.ZOMBIE_VILLAGER.create(scene.level);
        zombie.setVillagerData(farmer.getVillagerData());
        zombie.setTradeOffers(farmer.getOffers().copy());
        EventHooks.onLivingConvert(farmer, zombie);
        CompoundTag tag = Files.throughBytes(zombie.saveWithoutId(new CompoundTag()));
        zombie = EntityType.ZOMBIE_VILLAGER.create(scene.level);
        zombie.load(tag);
        Villager healed = EntityType.VILLAGER.create(scene.level);
        healed.setVillagerData(zombie.getVillagerData());
        healed.setOffers((MerchantOffers) Mods.get(zombie, "tradeOffers"));
        EventHooks.onLivingConvert(zombie, healed);
        same(texts(healed), before, "a healed villager keeps its offers");
        zombie.discard();
    }

    private static void wandering(Scene scene) {
        Files.use(scene);
        Merchant one = (Merchant) scene.mob("minecraft:wandering_trader");
        one.getOffers();
        Bot bot = operator(scene);
        scene.open(bot);
        Result saved = change(bot, "{ 'trader': 'minecraft:wandering_trader', 'groups': { 'mine': { 'sells': [ { 'item': 'minecraft:clock', 'price': 9 } ] } } }");
        check(saved.others().orElseThrow().contains("mine"), "groups: " + saved.others());
        everybody(bot);
        same(texts(one).size() + " " + pools(one), "1 {0=mine}", "all of its offers");
    }

    private static void stall(Scene scene, StallStaffTests.Stand stand) {
        Bot bot = operator(scene);
        usual(scene, bot, ResourceLocation.parse("minecraft:mason"));
        Villager villager = stand.villager(VillagerProfession.MASON, 3);
        stand.takesIn(villager);
        Villager worker = stand.stall().worker().villager();
        List<MerchantOffer> before = offers(worker);
        Files.use(scene, "mason", String.format(LEVEL, "mason", 1));
        RollOrders.Done done = RollOrders.give(bot.player(), ResourceLocation.parse("minecraft:mason"));
        same(done.rolled() + " " + done.unclear(), "1 0", "the one behind the counter");
        same(kept(before, worker).size() + " " + pools(worker), before.size() - 2 + " {0=1, 1=1}", "level 1");
        // Not loaded while the order is given.
        CompoundTag tag = CopyTests.saved(stand.stall());
        Files.use(scene, "mason", String.format(LEVEL, "mason", 2));
        var stall = stand.stall();
        stand.level.getChunkAt(stall.getBlockPos()).removeBlockEntity(stall.getBlockPos());
        same(RollOrders.give(bot.player(), ResourceLocation.parse("minecraft:mason")).rolled(), 0, "it is away");
        stand.level.getChunkAt(stall.getBlockPos()).setBlockEntity(CopyTests.loaded(stall, tag));
        same(pools(stand.stall().worker().villager()), Map.of(2, "2", 3, "2"), "after loading");
    }

    /** The whole file is gone: what was locked stays locked until there are new offers. */
    private static void locked(Scene scene) {
        String file = "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'id': 'locked_cake', 'item': 'minecraft:cake', 'price': 2%s }%s ] } } }";
        String lock = ", 'requires': '" + Files.ADVANCEMENT + "'", bread = ", { 'item': 'minecraft:bread', 'price': 1 }";
        Files.use(scene, "farmer", String.format(file, lock, bread));
        Bot bot = scene.bot();
        Scene.stock(bot);
        Files.unlock(bot, false);
        Villager farmer = scene.villager("minecraft:farmer", 1, null);
        scene.open(bot);
        Files.use(scene);
        scene.trade("without the file", bot, TradeReason.LOCKED, Deals.line(bot, 0, 1));
        bot.read();
        same(((TranslatableContents) bot.client.state.infos().get(0).lock().orElseThrow().getContents()).getKey(), "tradescope.lock.no_file", "the reason");
        farmer = through(scene, gone(scene, farmer));
        check(Files.isLocked(farmer, farmer.getOffers().getFirst()) || OfferMark.of(farmer.getOffers().getFirst()).gated(), "also after loading");
        // Back again without the lock, or with other entries only: somebody has taken it out.
        Files.use(scene, "farmer", String.format(file, "", bread));
        farmer.getOffers();
        check(!OfferMark.of(farmer.getOffers().getFirst()).gated(), "the lock was taken out");
        Files.use(scene, "farmer", String.format(file, lock, bread));
        farmer.getOffers();
        check(OfferMark.of(farmer.getOffers().getFirst()).gated(), "locked again");
        Files.use(scene, "farmer", "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread', 'price': 1 } ] } } }");
        farmer.getOffers();
        check(!OfferMark.of(farmer.getOffers().getFirst()).gated(), "only this entry was taken out");
    }

    // ---------------------------------------------------------------- other mods

    private static void goblin(Scene scene) {
        Files.use(scene);
        Entity goblin = scene.mob("goblintraders:goblin_trader");
        ((Merchant) goblin).getOffers();
        CompoundTag saved = goblin.saveWithoutId(new CompoundTag());
        Bot bot = operator(scene);
        scene.open(bot);
        Result result = change(bot, "{ 'trader': 'goblintraders:goblin_trader', 'groups': { 'mine': { 'sells': [ { 'item': 'minecraft:clock', 'price': 9 } ] } } }");
        check(result.others().orElseThrow().contains("mine"), "groups: " + result.others());
        everybody(bot);
        same(pools((Merchant) goblin), Map.of(0, "mine"), "the one that is there");
        Entity back = goblin.getType().create(scene.level);
        back.load(Files.throughBytes(saved));
        same(pools((Merchant) back), Map.of(0, "mine"), "one that was not loaded");
        CompoundTag again = back.saveWithoutId(new CompoundTag());
        check(again.contains(Rolled.KEY), "it remembers the order");
        back.discard();
    }

    private static void moreVillagers(Scene scene) {
        int unclear = 0, all = 0;
        Bot bot = operator(scene);
        for (VillagerProfession profession : Traders.professions()) {
            ResourceLocation id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
            if (!id.getNamespace().equals("morevillagers")) continue;
            usual(scene, bot, id);
            scene.removeMerchants();
            for (int i = 0; i < 6; i++) grown(scene, id.toString(), 4);
            List<List<MerchantOffer>> before = scene.merchants.stream().map(RollTests::offers).toList();
            Files.use(scene, "one", String.format(LEVEL.replace("minecraft:%s", "%s"), id, 2));
            RollOrders.Done done = RollOrders.give(bot.player(), id);
            unclear += done.unclear();
            for (int i = 0; i < 6; i++, all++) {
                Merchant merchant = scene.merchants.get(i);
                int kept = kept(before.get(i), merchant).size();
                check(pools(merchant).isEmpty() ? kept == before.get(i).size() : pools(merchant).size() == 2 && merchant.getOffers().size() == kept + 2, id + ": " + pools(merchant) + ", " + kept + " of " + before.get(i).size());
            }
        }
        TestMod.LOG.info("[INFO] More Villagers: {} of {} keep theirs because it is not clear", unclear, all);
        check(all > 0 && unclear * 4 < all, "mostly unclear: " + unclear + " of " + all);
    }

    private static void easyVillagers(Scene scene) {
        Files.use(scene);
        ItemStack item = new ItemStack(Mods.item("easy_villagers:villager"));
        Villager packed = grown(scene, "minecraft:farmer", 2);
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", item, packed);
        gone(scene, packed);
        var pos = scene.origin.offset(0, 0, 2);
        var block = Mods.traderBlock(scene, pos, grown(scene, "minecraft:farmer", 2));
        same(Mods.inside(block).getOffers().size(), 4, "in the block");
        Bot bot = operator(scene);
        Files.use(scene, "farmer", String.format(LEVEL, "farmer", 2));
        same(RollOrders.give(bot.player(), ResourceLocation.parse("minecraft:farmer")).unclear(), 0, "order");
        same(pools(Mods.inside(block)), Map.of(2, "2", 3, "2"), "in a trader block");
        scene.merchants.clear();
        scene.level.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("easy_villagers:auto_trader")).defaultBlockState(), 3);
        var auto = scene.level.getBlockEntity(pos);
        Mods.call(auto, "setVillager", item);
        Mods.call(auto, "setTradeIndex", 3);
        MerchantOffer offer = (MerchantOffer) Mods.call(auto, "getOffer");
        same(OfferMark.of(offer).pool(), "2", "out of an item into an auto trader");
        same(Mods.call(auto, "getOffer") == offer, true, "only once");
        scene.level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        scene.clearGround();
    }
}
