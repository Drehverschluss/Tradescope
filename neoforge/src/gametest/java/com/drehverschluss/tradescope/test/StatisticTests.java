package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.picked;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;
import static com.drehverschluss.tradescope.test.SkinRuleTests.fresh;
import static com.drehverschluss.tradescope.test.SkinRuleTests.rulesAll;
import static com.drehverschluss.tradescope.test.SkinTests.has;
import static com.drehverschluss.tradescope.test.SkinTests.told;

import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallStatistics;
import com.drehverschluss.tradescope.stall.StallTotals;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.stats.Stats;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Y15 to Y17: what Tradescope counts in the statistics of the game, also for owners who are not there, and trades with villagers like the game counts them. */
final class StatisticTests {
    private StatisticTests() {}

    static void register() {
        add("y15_sales_and_purchases", StatisticTests::sales);
        add("y15_owner_is_away", StatisticTests::away);
        add("y15_after_a_crash", StatisticTests::crash);
        add("y15_turned_taken_down_another_owner", StatisticTests::moved);
        add("y15_skin_after_a_hundred_sales", StatisticTests::skin);
        TestList.add("y15_without_the_mod", StatisticTests::withoutTheMod);
        add("y16_trades_with_players", StatisticTests::swaps);
        add("y17_villagers_count_like_the_game", StatisticTests::villagers);
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, SkinTests.clean(scene -> {
            forget(scene.level.getServer());
            try {
                test.accept(scene);
            } finally {
                forget(scene.level.getServer());
                rulesAll(scene.level.getServer(), null);
            }
        }));
    }

    private static Map<?, ?> tallies(MinecraftServer server) {
        return (Map<?, ?>) Mods.get(Mods.call(StallTotals.class, "of", server), "tallies");
    }

    private static void forget(MinecraftServer server) {
        tallies(server).clear();
    }

    private static int value(Bot bot, ResourceLocation what) {
        return bot.player().getStats().getValue(Stats.CUSTOM.get(what));
    }

    /** "sales emeralds purchases trades". */
    private static String all(Bot bot) {
        return value(bot, StallStatistics.SALES) + " " + value(bot, StallStatistics.EMERALDS) + " " + value(bot, StallStatistics.PURCHASES) + " " + value(bot, StallStatistics.PLAYER_TRADES);
    }

    private static Market market(Scene scene, int tier) {
        Market market = new Market(scene, tier);
        ((Map<?, ?>) Mods.get(market.owner.player().getStats(), "stats")).clear();
        return market;
    }

    private static Bot customer(Scene scene, Market market) {
        Bot customer = fresh(scene);
        customer.set(9, new ItemStack(Items.EMERALD, 64)).set(10, new ItemStack(Items.WHEAT, 64)).set(11, new ItemStack(Items.EMERALD, 64));
        customer.openStall(market.stall());
        return customer;
    }

    private static void sales(Scene scene) {
        Market market = market(scene, 5);
        Bot owner = market.owner;
        try {
            Row bread = market.sell(new ItemStack(Items.BREAD, 40), 2, new ItemStack(Items.EMERALD, 3));
            Row cake = market.sell(new ItemStack(Items.CAKE, 1), 1, new ItemStack(Items.WHEAT, 5));
            Row wants = market.buy(new ItemStack(Items.WHEAT, 10), List.of(new ItemStack(Items.EMERALD, 1)), new ItemStack(Items.EMERALD, 20));
            Bot customer = customer(scene, market);
            same(market.trade(customer, line(bread, 4)), TradeReason.OK, "four bundles");
            same(all(owner) + ", " + all(customer), "4 12 0 0, 0 0 4 0", "four sales for three emeralds each");
            same(market.trade(customer, line(market.shop().row(wants.id()), 2, 10, 20)), TradeReason.OK, "the stall buys");
            same(all(owner) + ", " + all(customer), "4 12 0 0, 0 0 4 0", "what the stall buys is no sale, and costs nothing here");
            same(market.trade(customer, line(market.shop().row(cake.id()), 1, 10, 5)), TradeReason.OK, "for goods");
            same(all(owner) + ", " + all(customer), "5 12 0 0, 0 0 5 0", "for goods it is a sale without emeralds");
            // Several rows in one trade
            same(market.trade(customer, line(market.shop().row(bread.id()), 1), line(market.shop().row(wants.id()), 1, 10, 10)), TradeReason.OK, "both at once");
            same(all(owner) + ", " + all(customer), "6 15 0 0, 0 0 6 0", "both at once");
            // Refused, forged, sold out
            Row now = market.shop().row(bread.id());
            check(!customer.stallTrade(line(now, 1000)).ok() && !customer.stallTrade(line(now.mark() + 99, 1)).ok() && !customer.stallTrade(line(now, -1)).ok(), "it went through");
            same(all(owner) + ", " + all(customer), "6 15 0 0, 0 0 6 0", "refused");
            // At the own stall, whatever way somebody finds
            owner.set(20, new ItemStack(Items.EMERALD, 64));
            owner.close();
            owner.openStall(market.stall());
            owner.stallTrade(line(now, 1));
            same(all(owner), "6 15 0 0", "the owner buys the own goods");
            Mods.call(StallStatistics.class, "traded", market.stall(), owner.player(), List.of(Mods.create("com.drehverschluss.tradescope.stall.StallShop$Sale", now, 5, null)));
            same(all(owner), "6 15 0 0", "and if it was possible, it would not count");
        } finally {
            market.end();
        }
    }

    private static void away(Scene scene) {
        Market market = market(scene, 3);
        Bot owner = market.owner;
        try {
            Row bread = market.sell(new ItemStack(Items.BREAD, 60), 1, new ItemStack(Items.EMERALD, 2));
            Bot customer = customer(scene, market);
            same(market.trade(customer, line(bread, 3)), TradeReason.OK, "while the owner is there");
            same(all(owner), "3 6 0 0", "at once");
            owner.disconnect();
            for (int i = 0; i < 4; i++) same(market.trade(customer, line(market.shop().row(bread.id()), 5)), TradeReason.OK, "while nobody is there");
            same(all(customer), "0 0 23 0", "the customer");
            owner.join();
            same(all(owner), "23 46 0 0", "when the owner is back");
            for (int i = 0; i < 3; i++) {
                owner.disconnect();
                owner.join();
            }
            same(all(owner), "23 46 0 0", "again and again");
            same(market.trade(customer, line(market.shop().row(bread.id()), 1)), TradeReason.OK, "one more");
            same(all(owner), "24 48 0 0", "goes on from there");
        } finally {
            market.end();
        }
    }

    /** The files of the stall, of the totals and of the player are each from another moment. */
    private static void crash(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Market market = market(scene, 3);
        Bot owner = market.owner;
        try {
            Row bread = market.sell(new ItemStack(Items.BREAD, 60), 1, new ItemStack(Items.EMERALD, 1));
            Bot customer = customer(scene, market);
            same(market.trade(customer, line(bread, 10)), TradeReason.OK, "ten");
            CompoundTag before = totals(server);
            owner.disconnect();
            same(market.trade(customer, line(market.shop().row(bread.id()), 5)), TradeReason.OK, "five more while away");
            CompoundTag stall = CopyTests.saved(market.stall()), after = totals(server);
            check((boolean) Mods.get(StallTotals.class, "urgent"), "a saved chunk does not ask for the totals");
            StallTotals.tick(server);
            check(!(boolean) Mods.get(StallTotals.class, "urgent") && !((StallTotals) Mods.call(StallTotals.class, "of", server)).isDirty(), "the totals are not written with it");
            // The totals are lost, the stall was saved: it says so as soon as it is loaded
            load(server, before);
            owner.join();
            same(all(owner), "10 10 0 0", "nobody has seen the stall yet");
            Mods.call(Mods.call(StallTotals.class, "of", server), "note", server, market.stall());
            same(all(owner), "15 15 0 0", "the stall knows better");
            // The statistics of the player are lost
            ((Map<?, ?>) Mods.get(owner.player().getStats(), "stats")).clear();
            StallTotals.joined(owner.player());
            same(all(owner), "15 15 0 0", "the totals know better");
            // The stall is older than the totals: the last sales have never happened, and are not counted a second time
            load(server, after);
            CompoundTag older = stall.copy();
            older.getCompound("tally").putLong("sales", 10);
            older.getCompound("tally").putLong("emeralds", 10);
            StallEntity again = market.stall();
            Mods.call(again, "load", older, server.registryAccess());
            Mods.call(Mods.call(StallTotals.class, "of", server), "note", server, again);
            same(all(owner), "15 15 0 0", "nothing is taken away");
            customer.close();
            customer.openStall(again);
            same(market.trade(customer, line(again.shop().row(bread.id()), 5)), TradeReason.OK, "the same five again");
            same(all(owner), "15 15 0 0", "the same five count once");
            same(market.trade(customer, line(again.shop().row(bread.id()), 1)), TradeReason.OK, "one more");
            same(all(owner), "16 16 0 0", "one more");
        } finally {
            market.end();
        }
    }

    private static CompoundTag totals(MinecraftServer server) {
        return ((StallTotals) Mods.call(StallTotals.class, "of", server)).save(new CompoundTag(), server.registryAccess());
    }

    @SuppressWarnings("unchecked")
    private static void load(MinecraftServer server, CompoundTag tag) {
        Map<Object, Object> now = (Map<Object, Object>) tallies(server);
        now.clear();
        now.putAll((Map<Object, Object>) Mods.get(Mods.call(StallTotals.class, "load", tag, server.registryAccess()), "tallies"));
    }

    private static void moved(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Market market = market(scene, 3);
        Bot owner = market.owner;
        try {
            Row bread = market.sell(new ItemStack(Items.BREAD, 60), 1, new ItemStack(Items.EMERALD, 1));
            Bot customer = customer(scene, market);
            same(market.trade(customer, line(bread, 3)), TradeReason.OK, "three");
            StallEntity stall = market.stall();
            Stalls.turn(stall, stall.facing().getClockWise());
            check(market.stall() != null && market.stall() != stall, "it was not turned");
            customer.openStall(market.stall());
            same(market.trade(customer, line(market.shop().row(bread.id()), 2)), TradeReason.OK, "after turning");
            same(all(owner) + " " + tallies(server).size(), "5 5 0 0 1", "after turning it is still the same stall");
            // A copy knows nothing of it
            check(!market.stall().saveForClone(false, server.registryAccess()).contains("tally") && !market.stall().getUpdateTag(server.registryAccess()).contains("tally"), "somebody else gets to know it");
            StallTests.sweep(scene.level, market.main);
            owner.disconnect();
            owner.join();
            same(all(owner), "5 5 0 0", "the stall is gone, what it has sold stays");
        } finally {
            market.end();
        }
    }

    private static void skin(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        rulesAll(server, "{\"tradescope_tests:by_command\": {\"custom\": \"tradescope:stall_sales\", \"count\": 100}}");
        Market market = market(scene, 5);
        Bot owner = market.owner;
        try {
            market.sell(new ItemStack(Items.WHEAT, 64), 1, new ItemStack(Items.EMERALD));
            market.sell(new ItemStack(Items.POTATO, 64), 1, new ItemStack(Items.EMERALD));
            Bot customer = customer(scene, market);
            same(market.trade(customer, line(market.row(0), 64)), TradeReason.OK, "64");
            told(owner);
            owner.disconnect();
            same(market.trade(customer, line(market.row(1), 35)), TradeReason.OK, "99");
            owner.join();
            check(told(owner).isEmpty() && SkinTests.progress(owner, SkinTests.test("by_command")).equals("99 / 100"), "one is missing");
            owner.disconnect();
            same(market.trade(customer, line(market.row(1), 1)), TradeReason.OK, "100");
            owner.join();
            check(told(owner).size() == 1 && has(owner, SkinTests.test("by_command")), "a hundred sales, the last ones while the owner was away");
        } finally {
            market.end();
        }
    }

    /** What a world finds in the file of a player when a mod is gone: its own numbers are left out, everything else is there. */
    private static void withoutTheMod(Scene scene) {
        java.nio.file.Path file = java.nio.file.Path.of("statistics_test.json");
        try {
            java.nio.file.Files.writeString(file, "{\"stats\": {\"minecraft:custom\": {\"mod_that_is_gone:stall_sales\": 128, \"minecraft:jump\": 7}}, \"DataVersion\": 3955}");
            var stats = new net.minecraft.stats.ServerStatsCounter(scene.level.getServer(), file.toFile());
            same(stats.getValue(Stats.CUSTOM.get(Stats.JUMP)) + " " + ((Map<?, ?>) Mods.get(stats, "stats")).size(), "7 1", "the numbers of the game");
            java.nio.file.Files.delete(file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void swaps(Scene scene) {
        Bot[] bots = SwapTests.trading(scene);
        for (Bot bot : bots) ((Map<?, ?>) Mods.get(bot.player().getStats(), "stats")).clear();
        scene.step("offers", () -> { bots[0].offer(9, 5); bots[1].offer(9, 12); });
        scene.pass(200);
        scene.step("one of them", () -> bots[0].confirm());
        same(all(bots[0]) + ", " + all(bots[1]), "0 0 0 0, 0 0 0 0", "nobody has agreed yet");
        scene.step("both", () -> bots[1].confirm());
        check(SwapTests.traded(bots[0]), "they have not traded");
        same(all(bots[0]) + ", " + all(bots[1]), "0 0 0 1, 0 0 0 1", "once for each");
        scene.step("again", () -> { for (Bot bot : bots) bot.confirm(); });
        same(all(bots[0]), "0 0 0 1", "with nothing in it");
    }

    /** Several bundles at once: shift and click in the window of the game, one trade in ours. */
    private static void villagers(Scene scene) {
        var statistic = Stats.CUSTOM.get(Stats.TRADED_WITH_VILLAGER);
        int[] counted = new int[2];
        for (int way = 0; way < 2; way++) {
            Bot bot = scene.customer();
            int before = bot.player().getStats().getValue(statistic);
            int uses = bot.offers().get(Deals.BUY_BREAD).getUses(), wanted = 5;
            if (way == 0) {
                scene.step("the game picks", () -> bot.selectOffer(Deals.BUY_BREAD));
                scene.step("and takes all", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
                wanted = bot.offers().get(Deals.BUY_BREAD).getUses() - uses;
                check(wanted > 1, "only " + wanted + " bundles, this proves nothing");
            } else scene.trade("trade", bot, TradeReason.OK, picked(bot, Deals.BUY_BREAD, wanted, new int[36]));
            counted[way] = bot.player().getStats().getValue(statistic) - before;
            same(counted[way], wanted, "one for each bundle, " + (way == 0 ? "the game" : "Tradescope"));
            bot.disconnect();
            scene.removeMerchants();
        }
    }
}
