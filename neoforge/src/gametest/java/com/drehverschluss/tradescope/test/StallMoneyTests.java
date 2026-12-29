package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.CoinTests.coin;
import static com.drehverschluss.tradescope.test.CoinTests.coins;
import static com.drehverschluss.tradescope.test.CoinTests.on;
import static com.drehverschluss.tradescope.test.CoinTests.owned;
import static com.drehverschluss.tradescope.test.CoinTests.purse;
import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.fail;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.PurseNews;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.stall.StallMessages;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallSale;
import com.drehverschluss.tradescope.stall.Clearing;
import com.drehverschluss.tradescope.stall.StallNews;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallStatistics;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Prices in money at the stall of a player. Purses, coins, earnings and what is paid in always add up to the same, see {@link Market}. */
final class StallMoneyTests {
    private static final ItemStack NONE = ItemStack.EMPTY;

    private StallMoneyTests() {}

    static void register() {
        add("cash20_selling_and_buying", 3, StallMoneyTests::bothSides);
        add("cash21_money_and_items_in_one_trade", 5, StallMoneyTests::mixed);
        add("cash22_what_a_price_can_be", 3, StallMoneyTests::prices);
        add("cash23_paying_in_and_out", 3, StallMoneyTests::inAndOut);
        add("cash24_full_shop", 3, StallMoneyTests::fullShop);
        add("cash25_collecting", 3, StallMoneyTests::collecting);
        add("cash26_only_what_the_customer_has_seen", 3, StallMoneyTests::seen);
        add("cash27_coins_are_turned_off", 3, StallMoneyTests::turnedOff);
        add("cash28_other_coins", 3, StallMoneyTests::otherCoins);
        add("cash29_copies_are_empty", 3, StallMoneyTests::copies);
        add("cash30_shop_is_gone", 3, StallMoneyTests::gone);
        add("cash31_forged_work", 3, StallMoneyTests::forged);
        add("cash32_experience_and_statistics", 1, StallMoneyTests::experience);
        add("cash33_messages", 3, StallMoneyTests::messages);
        add("cash34_nothing_new_without_coins", 3, StallMoneyTests::withoutCoins);
        add("cash35_nobody_hears_how_much_there_is", 3, StallMoneyTests::secret);
        add("cash36_saved_and_loaded", 5, StallMoneyTests::savedAndLoaded);
        add("cash37_on_a_marketplace", 1, StallMoneyTests::marketplace);
        TestList.addWith("ftbchunks", "cash37_on_a_claim", scene -> with(scene, 1, market -> LandTests.claims(market, StallMoneyTests::claim)));
        TestList.addWith("structurize", "cash38_builder", scene -> with(scene, 3, StallMoneyTests::builder));
        TestList.addWith("sophisticatedbackpacks", "cash39_backpacks", scene -> with(scene, 3, StallMoneyTests::backpacks));
    }

    private static void add(String name, int tier, Consumer<Market> test) {
        TestList.add(name, scene -> with(scene, tier, test));
    }

    private static void with(Scene scene, int tier, Consumer<Market> test) {
        on(scene.level.getServer());
        Market market = new Market(scene, tier);
        try {
            for (Bot bot : scene.bots) empty(bot);
            test.accept(market);
            market.rules("at the end");
        } finally {
            ServerConfig.PURSE_LIMIT.set(99_999);
            market.end();
        }
    }

    private static MinecraftServer server(Market market) {
        return market.scene.level.getServer();
    }

    private static void empty(Bot bot) {
        bot.player().getInventory().clearContent();
        purse(bot.player(), 0);
    }

    private static Bot customer(Market market, long money) {
        Bot bot = market.scene.bot();
        empty(bot);
        purse(bot.player(), money);
        bot.openStall(market.stall());
        return bot;
    }

    private static ItemStack of(Item item, int count) {
        return new ItemStack(item, count);
    }

    private static int has(Bot bot, Item item) {
        return bot.player().getInventory().countItem(item);
    }

    private static Row now(Market market, Row row) {
        return market.shop().row(row.id());
    }

    private static void trades(Market market, Bot bot, TradeReason expected, String what, com.drehverschluss.tradescope.network.stall.StallTrade.Line... lines) {
        same(market.trade(bot, lines), expected, what);
    }

    private static void bothSides(Market market) {
        Row swords = market.sellFor(of(Items.BREAD, 40), 4, 125), bow = market.buyFor(of(Items.BOW, 1), 240, 1000);
        same(bow.paid() + " " + bow.uses() + " " + purse(market.owner.player()), "1000 4 0", "paid in");
        Bot bot = customer(market, 130);
        bot.set(20, coins(Coins.GOLD, 3));
        trades(market, bot, TradeReason.OK, "the purse is enough", line(swords, 1));
        same(purse(bot.player()) + " " + has(bot, Items.BREAD) + " " + market.shop().income(), "5 4 125", "one trade");
        trades(market, bot, TradeReason.OK, "coins of the inventory, and change into the purse", line(now(market, swords), 2));
        same(purse(bot.player()) + " " + has(bot, coin(Coins.GOLD)) + " " + market.shop().income(), "55 0 375", "two trades");
        trades(market, bot, TradeReason.NOT_ENOUGH_MONEY, "too little money", line(now(market, swords), 1));
        bot.set(10, of(Items.BOW, 1)).set(11, of(Items.BOW, 1));
        trades(market, bot, TradeReason.OK, "selling two bows", line(now(market, bow), 2, 10, 1, 11, 1));
        same(purse(bot.player()) + " " + now(market, bow).paid() + " " + now(market, bow).uses(), "535 520 2", "paid out of what was paid in");
        for (int i = 12; i < 15; i++) bot.set(i, of(Items.BOW, 1));
        trades(market, bot, TradeReason.NOT_ENOUGH_STOCK, "more than was paid in", line(now(market, bow), 3, 12, 1, 13, 1, 14, 1));
        same(market.shop().earnings().stream().mapToInt(ItemStack::getCount).sum(), 2, "the bows lie in the earnings");
    }

    /** Everything is settled in one amount, things and emeralds are only swapped. */
    private static void mixed(Market market) {
        Row bread = market.sellFor(of(Items.BREAD, 64), 1, 7), pearls = market.sell(of(Items.ENDER_PEARL, 16), 2, of(Items.EMERALD, 3), of(Items.GOLD_INGOT, 1)), bows = market.buyFor(of(Items.BOW, 1), 50, 500);
        market.owner.set(9, of(Items.EMERALD, 30));
        Row wheat = market.buy(of(Items.WHEAT, 10), List.of(of(Items.EMERALD, 2)), of(Items.EMERALD, 30));
        same(wheat.count() + " " + wheat.uses(), "30 15", "emeralds are paid in as items");
        Bot bot = customer(market, 10);
        bot.set(9, of(Items.EMERALD, 7)).set(10, of(Items.GOLD_INGOT, 5)).set(11, of(Items.BOW, 1)).set(12, of(Items.WHEAT, 64));
        trades(market, bot, TradeReason.WRONG_ITEM, "emeralds are no money any more, somebody has to put them there", line(pearls, 1, 10, 1));
        // 8 bread are 56 bronze, a bow brings 50: 6 to pay.
        trades(market, bot, TradeReason.OK, "all at once", line(bread, 8), line(pearls, 2, 9, 6, 10, 2), line(bows, 1, 11, 1), line(wheat, 3, 12, 30));
        same(purse(bot.player()) + " " + has(bot, Items.BREAD) + " " + has(bot, Items.ENDER_PEARL) + " " + has(bot, Items.EMERALD) + " " + has(bot, Items.WHEAT), "4 8 4 7 34", "the customer");
        same(market.shop().income() + " " + now(market, bows).paid() + " " + now(market, wheat).count(), "56 450 24", "the shop");
        Row gold = market.sellFor(coins(Coins.GOLD, 5), 1, 90);
        purse(bot.player(), 100);
        trades(market, bot, TradeReason.OK, "coins are goods like everything else", line(gold, 1));
        same(purse(bot.player()) + " " + has(bot, coin(Coins.GOLD)), "10 1", "a gold coin for 9 silver");
        // Found by the random sequences: a coin with data another mod writes into everything is no money, so it never goes for one that is.
        try {
            ServerConfig.USUAL_CUSTOM_DATA.set(UsualDataTests.LEVEL_ONE);
            market.owner.openStall(market.stall());
            market.owner.set(9, UsualDataTests.level(coins(Coins.GOLD, 5), 1));
            refused(market.owner.stall(Action.FILL, gold.id(), 9, 5), "answer.nothing_to_fill", "coins nobody can pay with");
            market.owner.set(10, UsualDataTests.level(of(Items.BREAD, 5), 1));
            done(market.owner.stall(Action.FILL, bread.id(), 10, 5), "bread with the same data is bread");
            done(market.owner.stall(Action.TAKE_OUT, bread.id(), -1, 0), "all of it back");
        } finally {
            ServerConfig.USUAL_CUSTOM_DATA.set(List.of());
        }
    }

    private static void prices(Market market) {
        Bot owner = market.owner;
        Row row = market.sellFor(of(Items.BREAD, 10), 1, 1);
        for (long money : new long[] {99_999, 1, 125}) {
            done(owner.stallMoney(row.id(), row.mark(), NONE, 1, money), "price " + money);
            row = now(market, row);
            same(row.money() + " " + row.price().size(), money + " 0", "the price");
        }
        long mark = row.mark();
        for (List<Chosen> bad : List.of(List.of(new Chosen(coin(Coins.GOLD), 1000)), List.of(new Chosen(coin(Coins.GOLD), -1)), List.of(new Chosen(coin(Coins.GOLD), 0)), List.of(new Chosen(Items.EMERALD, 1)), List.of(new Chosen(coin(Coins.GOLD), 999), new Chosen(coin(Coins.BRONZE), 100))))
            refused(owner.stallMoney(row.id(), mark, NONE, 1, List.of(), bad, false), "answer.bad_pattern", "price " + bad);
        refused(owner.stallMoney(row.id(), mark, NONE, 1, List.of(of(Items.BREAD, 1)), Bot.amount(5), false), "answer.bad_pattern", "money and an item");
        same(now(market, row).mark(), mark, "nothing has changed");
        done(owner.stallMoney(row.id(), mark, NONE, 3, List.of(), List.of(), true), "only the amount");
        same(now(market, row).money() + " " + now(market, row).amount(), "125 3", "the price stays");
        // Coins as items are money, wherever they come from.
        done(owner.stallSave(row.id(), now(market, row).mark(), NONE, 1, coins(Coins.GOLD, 3), coins(Coins.SILVER, 4)), "coins as the price");
        same(now(market, row).money() + " " + now(market, row).price(), "340 []", "they became money");
        refused(owner.stallSave(row.id(), now(market, row).mark(), NONE, 1, coins(Coins.GOLD, 3), of(Items.STICK, 4)), "answer.money_or_items", "a coin and a stick");
        done(owner.stallSave(row.id(), now(market, row).mark(), NONE, 1, of(Items.STICK, 4)), "sticks instead");
        same(now(market, row).money() + " " + now(market, row).price().size(), "0 1", "a price in items");
        done(owner.stallSave(row.id(), now(market, row).mark(), NONE, 1), "no price");
        same(customer(market, 500).client.goods.rows().size(), 0, "not for sale");
        // What was paid in has to go before the price becomes something else.
        owner.openStall(market.stall());
        Row wants = market.buyFor(of(Items.BOW, 1), 50, 120);
        refused(owner.stallSave(wants.id(), wants.mark(), of(Items.BOW, 1), 1, of(Items.STICK, 4)), "answer.take_out_first", "sticks while money is in it");
        refused(owner.stallSave(wants.id(), wants.mark(), of(Items.BOW, 1), 1), "answer.take_out_first", "nothing while money is in it");
        refused(owner.stall(Action.REMOVE, wants.id(), -1, 0), "answer.take_out_first", "removing it");
        done(owner.stallMoney(wants.id(), wants.mark(), of(Items.BOW, 1), 1, 40), "another amount");
        same(now(market, wants).uses(), 3, "what is paid in counts for the new price");
        done(owner.stallPay(false, wants.id(), 0), "all of it back");
        done(owner.stallSave(wants.id(), now(market, wants).mark(), of(Items.BOW, 1), 1, of(Items.STICK, 4)), "now it works");
        owner.set(9, of(Items.STICK, 40));
        done(owner.stall(Action.FILL, wants.id(), -1, 0), "sticks go in");
        refused(owner.stallMoney(wants.id(), now(market, wants).mark(), of(Items.BOW, 1), 1, 40), "answer.take_out_first", "money while sticks are in it");
        same(purse(owner.player()), 120L, "the owner has everything back");
    }

    private static void inAndOut(Market market) {
        Bot owner = market.owner;
        Row row = market.buyFor(of(Items.BOW, 1), 30, 0);
        refused(owner.stallPay(true, row.id(), 0), "answer.no_money", "nothing there");
        purse(owner.player(), 50);
        owner.set(15, coins(Coins.SILVER, 9));
        same(owned(owner.player()), 140L, "what the owner has");
        refused(owner.stallPay(true, row.id(), 141), "answer.no_money", "one bronze too much");
        done(owner.stallPay(true, row.id(), 55), "out of the purse and one coin");
        same(now(market, row).paid() + " " + purse(owner.player()) + " " + has(owner, coin(Coins.SILVER)), "55 5 8", "paid in");
        done(owner.stallPay(true, row.id(), 0), "as much as possible");
        same(now(market, row).paid() + " " + owned(owner.player()), "120 20", "4 whole trades, the rest stays with the owner");
        refused(owner.stallPay(true, row.id(), 0), "answer.no_money", "not enough for one more");
        refused(owner.stallPay(false, row.id(), 121), "answer.changed", "more than there is");
        done(owner.stallPay(false, row.id(), 25), "some of it");
        same(now(market, row).paid(), 95L, "left");
        ServerConfig.PURSE_LIMIT.set(1); // 199 bronze at most
        purse(owner.player(), 150);
        refused(owner.stallPay(false, row.id(), 0), "answer.purse_full", "the rest stays");
        same(now(market, row).paid() + " " + purse(owner.player()), "46 199", "what had room");
        refused(owner.stallPay(false, row.id(), 0), "answer.purse_full", "no room at all");
        ServerConfig.PURSE_LIMIT.set(99_999);
        done(owner.stallPay(false, row.id(), 0), "all of it");
        done(owner.stall(Action.REMOVE, row.id(), -1, 0), "and away");
        Row bread = market.sellFor(of(Items.BREAD, 10), 1, 5);
        refused(owner.stallPay(true, bread.id(), 5), "answer.price_first", "paying in for goods");
        done(owner.stallPay(false, bread.id(), 5), "nothing to take out");
    }

    private static void fullShop(Market market) {
        ServerConfig.PURSE_LIMIT.set(2); // 299 at most, in a purse and in a shop
        Row bread = market.sellFor(of(Items.BREAD, 60), 1, 100), bow = market.buyFor(of(Items.BOW, 1), 50, 50);
        Bot bot = customer(market, 299);
        trades(market, bot, TradeReason.OK, "two fit", line(bread, 2));
        same(Market.shown(bot, now(market, bread).mark()).uses() + " " + Market.shown(bot, now(market, bread).mark()).closed(), "0 " + TradeReason.STALL_FULL, "the next one would be too much");
        purse(bot.player(), 299);
        trades(market, bot, TradeReason.STALL_FULL, "too much", line(now(market, bread), 1));
        purse(bot.player(), 200);
        bot.set(20, of(Items.BOW, 1));
        trades(market, bot, TradeReason.OK, "it can still pay", line(now(market, bow), 1, 20, 1));
        same(market.shop().money(), 200L, "less in it");
        purse(bot.player(), 0);
        refused(payIn(market, 150), "answer.money_full", "the owner has no room either");
        market.owner.openStall(market.stall());
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
        bot.openStall(market.stall());
        purse(bot.player(), 299);
        trades(market, bot, TradeReason.OK, "there is room again", line(now(market, bread), 1));
        // One that was too full before can pay, but not get more.
        ServerConfig.PURSE_LIMIT.set(1);
        purse(bot.player(), 199);
        trades(market, bot, TradeReason.STALL_FULL, "a lower limit", line(now(market, bread), 1));
        check(market.shop().income() == 100, "nothing is gone");
        // The purse of the customer has an end as well.
        ServerConfig.PURSE_LIMIT.set(2);
        Row sticks = market.buyFor(of(Items.STICK, 1), 60, 60);
        bot.openStall(market.stall());
        purse(bot.player(), 240);
        bot.set(21, of(Items.STICK, 1));
        trades(market, bot, TradeReason.PURSE_FULL, "no room in the purse", line(sticks, 1, 21, 1));
    }

    private static Object payIn(Market market, long money) {
        Bot owner = market.owner;
        owner.openStall(market.stall());
        purse(owner.player(), 299);
        try {
            return owner.stallPay(true, market.row(1).id(), money);
        } finally {
            purse(owner.player(), 0);
        }
    }

    private static void collecting(Market market) {
        Bot owner = market.owner, bot = customer(market, 5000);
        owner.openStall(market.stall());
        Row bread = market.sellFor(of(Items.BREAD, 60), 1, 100), apple = market.sell(of(Items.APPLE, 60), 1, of(Items.STICK, 1));
        bot.openStall(market.stall());
        bot.set(20, of(Items.STICK, 30));
        trades(market, bot, TradeReason.OK, "both", line(bread, 30), line(apple, 30, 20, 30));
        owner.openStall(market.stall());
        same(owner.client.stall.income() + " " + owner.client.stall.earnings().size() + " " + owner.client.stall.empty(), "3000 1 false", "what the owner sees");
        check(owner.stall(Action.TAKE_DOWN, 0, -1, 0) != null && market.stall() != null, "a shop with money in it was taken down");
        ServerConfig.PURSE_LIMIT.set(9); // 999 at most
        refused(owner.stall(Action.COLLECT, 0, -1, 0), "answer.purse_full", "some of it");
        same(purse(owner.player()) + " " + market.shop().income() + " " + has(owner, Items.STICK) + " " + market.shop().earnings().size(), "999 2001 30 0", "what has room, items and money each for itself");
        refused(owner.stall(Action.COLLECT, 0, -1, 0), "answer.purse_full", "nothing of it");
        ServerConfig.PURSE_LIMIT.set(99_999);
        for (int i = 0; i < 36; i++) if (owner.item(i).isEmpty()) owner.set(i, of(Items.COBBLESTONE, 64));
        done(owner.stall(Action.COLLECT, 0, -1, 0), "money needs no room in the inventory");
        done(owner.stall(Action.COLLECT, 0, -1, 0), "once more");
        same(purse(owner.player()) + " " + market.shop().income(), "3000 0", "all of it once");
        for (Row row : List.copyOf(market.shop().rows())) {
            owner.set(1, NONE).set(2, NONE);
            done(owner.stall(Action.TAKE_OUT, row.id(), -1, 0), "goods");
        }
        done(owner.stall(Action.TAKE_DOWN, 0, -1, 0), "now it can go");
        check(market.stall() == null, "it still stands");
    }

    private static void seen(Market market) {
        Bot owner = market.owner;
        Row row = market.sellFor(of(Items.BREAD, 10), 1, 50);
        Bot a = customer(market, 1000), b = customer(market, 1000);
        a.read();
        int revision = a.client.goods.revision();
        owner.openStall(market.stall());
        done(owner.stallMoney(row.id(), row.mark(), NONE, 1, 500), "a higher price in the same tick");
        same(a.stallTrade(new com.drehverschluss.tradescope.network.stall.StallTrade(a.containerId(), revision, List.of(line(row, 1)))), TradeReason.OFFERS_CHANGED, "the old price");
        same(purse(a.player()), 1000L, "nothing was paid");
        done(owner.stallMoney(row.id(), now(market, row).mark(), NONE, 1, 60), "another one");
        for (Bot bot : new Bot[] {a, b}) {
            bot.player().containerMenu.broadcastChanges();
            bot.read();
        }
        long mark = now(market, row).mark();
        same(a.stallTrade(line(mark, 7)) + " " + b.stallTrade(line(mark, 7)), TradeReason.OK + " " + TradeReason.NOT_ENOUGH_STOCK, "two want the same goods in one tick");
        same(purse(a.player()) + " " + purse(b.player()) + " " + market.shop().income(), "580 1000 420", "only one has paid");
        // The same number in other coins is another price.
        Currency usual = Currency.current();
        try {
            Currency.use(Currency.ofCoins(10, List.of(new Currency.Coin(coin(Coins.BRONZE), 1, true), new Currency.Coin(coin(Coins.GOLD), 20, true))));
            same(b.stallTrade(line(mark, 1)), TradeReason.OUTDATED, "coins the customer has not seen");
            CoinTests.off(server(market));
            same(b.stallTrade(line(mark, 1)).ok(), false, "no coins at all");
        } finally {
            Currency.use(usual);
        }
        on(server(market));
        b.player().containerMenu.broadcastChanges();
        same(b.stallTrade(line(mark, 1)), TradeReason.OK, "now the customer has seen them");
    }

    private static void turnedOff(Market market) {
        Bot owner = market.owner;
        Row bread = market.sellFor(of(Items.BREAD, 20), 1, 100), bow = market.buyFor(of(Items.BOW, 1), 50, 200), pearl = market.sell(of(Items.ENDER_PEARL, 16), 1, of(Items.EMERALD, 2));
        Bot bot = customer(market, 1000);
        bot.set(20, of(Items.EMERALD, 10)).set(21, of(Items.BOW, 1));
        trades(market, bot, TradeReason.OK, "with coins", line(bread, 3), line(pearl, 1, 20, 2));
        CompoundTag before = CopyTests.saved(market.stall());
        CoinTests.off(server(market));
        bot.player().containerMenu.broadcastChanges();
        bot.read();
        same(bot.client.goods.rows().size(), 1, "customers only see what they can pay");
        check(!bot.stallTrade(line(now(market, bread), 1)).ok() && !bot.stallTrade(line(now(market, bow), 1, 21, 1)).ok(), "a trade for money without coins");
        trades(market, bot, TradeReason.OK, "emeralds are money again, and the price was never another one", line(now(market, pearl), 2));
        same(has(bot, Items.EMERALD), 4, "4 emeralds");
        owner.openStall(market.stall());
        var shown = owner.client.stall.rows().stream().filter(row -> row.id() == bread.id()).findFirst().orElseThrow();
        check(shown.trouble().isPresent(), "nobody tells the owner why the row stands still");
        refused(shown.trouble().get(), "wish.no_coins", "why");
        refused(owner.stallPay(false, bow.id(), 0), "answer.no_coins", "taking money out");
        refused(owner.stallMoney(bread.id(), bread.mark(), NONE, 1, List.of(), List.of(new Chosen(coin(Coins.GOLD), 5)), false), "answer.no_coins", "a price in money");
        done(owner.stallMoney(bread.id(), bread.mark(), NONE, 2, List.of(), List.of(), true), "only the amount");
        done(owner.stall(Action.TAKE_OUT, bread.id(), -1, 0), "goods can always go out");
        done(owner.stall(Action.TAKE_OUT, pearl.id(), -1, 0), "these as well");
        owner.stall(Action.COLLECT, 0, -1, 0);
        refused(owner.stall(Action.COLLECT, 0, -1, 0), "answer.no_coins", "only money is left");
        check(owner.stall(Action.TAKE_DOWN, 0, -1, 0) != null, "money would be lost");
        same(market.shop().income() + " " + now(market, bow).paid() + " " + now(market, bread).money(), "300 200 100", "all of it waits");
        CompoundTag after = CopyTests.saved(market.stall());
        same(after.getCompound("shop").getLong("income"), before.getCompound("shop").getLong("income"), "saved without coins");
        on(server(market));
        done(owner.stall(Action.COLLECT, 0, -1, 0), "coins are back");
        done(owner.stallPay(false, bow.id(), 0), "this as well");
        same(purse(owner.player()), 500L, "everything is there");
        // Rows for emeralds do not become something else.
        Row emeralds = now(market, pearl);
        same(emeralds.money() + " " + emeralds.price().getFirst().getItem(), "0 " + Items.EMERALD, "a price in emeralds");
    }

    private static void otherCoins(Market market) {
        Row odd = market.sellFor(of(Items.BREAD, 20), 1, 7), tiny = market.sellFor(of(Items.APPLE, 20), 1, 3), bow = market.buyFor(of(Items.BOW, 1), 25, 57);
        Currency usual = Currency.current();
        Bot bot = customer(market, 103);
        try {
            Currency.use(Currency.ofCoins(10, List.of(new Currency.Coin(coin(Coins.BRONZE), 5, true), new Currency.Coin(coin(Coins.GOLD), 100, true))));
            bot.player().containerMenu.broadcastChanges();
            bot.read();
            same(now(market, odd).cost() + " " + now(market, tiny).cost() + " " + now(market, bow).uses(), "5 0 2", "the same numbers in whole coins");
            same(bot.client.goods.rows().size(), 2, "nothing is ever for free");
            check(!bot.stallTrade(line(tiny, 1)).ok(), "for free");
            same(bot.stallTrade(line(odd, 2)), TradeReason.OK, "5 for each");
            same(purse(bot.player()) + " " + market.shop().income(), "93 10", "paid");
            market.owner.openStall(market.stall());
            var shown = market.owner.client.stall.rows().stream().filter(row -> row.id() == tiny.id()).findFirst().orElseThrow();
            refused(shown.trouble().orElse(null), "wish.other_coins", "why it stands still");
            done(market.owner.stallPay(false, bow.id(), 0), "all of it");
            same(purse(market.owner.player()), 57L, "the number stays, also what is less than a coin");
        } finally {
            Currency.use(usual);
        }
        same(now(market, tiny).cost() + " " + now(market, odd).cost(), "3 7", "and with the old coins all is as before");
    }

    /** Every way to ask for the data of a shop, as builders, schematics and commands do. */
    private static void copies(Market market) {
        market.sellFor(of(Items.BREAD, 20), 1, 77_777);
        market.buyFor(of(Items.BOW, 1), 50, 88_888);
        Mods.call(market.shop(), "setEarnings", List.of(), 66_666L);
        var stall = market.stall();
        var registries = market.scene.level.registryAccess();
        ItemStack item = new ItemStack(Stalls.item);
        stall.saveToItem(item, registries);
        List<String> all = List.of("" + stall.saveWithFullMetadata(registries), "" + stall.saveWithId(registries), "" + stall.saveWithoutMetadata(registries), "" + stall.saveCustomOnly(registries), "" + stall.saveCustomAndMetadata(registries),
            "" + stall.getUpdateTag(registries), "" + stall.saveForClone(false, registries), "" + item.getComponentsPatch(), "" + stall.getBlockState().getBlock().getCloneItemStack(market.scene.level, stall.getBlockPos(), stall.getBlockState()).getComponentsPatch());
        for (String one : all) for (String part : new String[] {"77777", "88888", "66666", "income", "paid"}) check(!one.contains(part), "money in a copy: " + one);
        long before = market.shop().money();
        BlockPos low = market.main.offset(-3, -1, -3), high = market.main.offset(3, 5, 3);
        command(market, "clone " + at(low) + " " + at(high) + " " + at(low.above(20)) + " replace");
        check(market.scene.level.getBlockEntity(market.main.above(20)) instanceof com.drehverschluss.tradescope.stall.StallEntity copy && copy.isEmpty() && copy.shop().rows().isEmpty(), "a copy has something in it");
        StallTests.sweep(market.scene.level, market.main.above(20));
        same(market.shop().money(), before, "the real one still has it");
        // The real data in the hands of somebody who builds: nothing comes in.
        CompoundTag saved = CopyTests.saved(market.stall());
        var other = Stalls.place(market.scene.level, market.main.above(40), net.minecraft.core.Direction.NORTH, com.drehverschluss.tradescope.stall.StallData.NEW);
        other.loadWithComponents(saved, registries);
        check(other.isEmpty() && other.shop().money() == 0, "money out of a schematic");
        StallTests.sweep(market.scene.level, market.main.above(40));
        for (String way : new String[] {"replace move", "filtered tradescope:shop move"}) {
            command(market, "clone " + at(low) + " " + at(high) + " " + at(low.above(20)) + " " + way);
            command(market, "clone " + at(low.above(20)) + " " + at(high.above(20)) + " " + at(low) + " " + way);
            same(market.shop().money() + " " + Market.kept(market.owner), before + " 0", "moved away and back with " + way);
        }
        market.owner.openStall(market.stall());
        done(market.owner.stall(Action.TURN, 0, -1, 0), "turning");
        same(market.shop().money(), before, "turned");
    }

    private static void command(Market market, String command) {
        MinecraftServer server = server(market);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(market.scene.level).withSuppressedOutput(), command);
    }

    private static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static void again(Market market) {
        Stalls.place(market.scene.level, StallTests.floor(market.scene.level, market.scene.origin), net.minecraft.core.Direction.NORTH, com.drehverschluss.tradescope.stall.StallData.NEW.withTier(3).withOwner(market.owner.player().getGameProfile()));
        market.owner.openStall(market.stall());
        done(market.owner.stall(Action.SELL_MYSELF, 0, -1, 0), "selling");
    }

    private static void gone(Market market) {
        Bot owner = market.owner;
        int n = 0;
        for (String how : new String[] {"/setblock", "/fill", "cleared away", "another shop over it", "/setblock while the owner is away"}) {
            if (n > 0) again(market);
            empty(owner);
            market.sellFor(of(Items.BREAD, 20), 1, 100);
            market.buyFor(of(Items.BOW, 1), 50, 700);
            Mods.call(market.shop(), "setEarnings", List.of(of(Items.STICK, 3)), 4_321L);
            owner.close();
            BlockPos main = market.stall().getBlockPos();
            switch (n++) {
                case 0 -> market.scene.level.setBlock(main.above(2), Blocks.AIR.defaultBlockState(), 3);
                case 1 -> command(market, "fill " + at(main.offset(-2, 0, -2)) + " " + at(main.offset(2, 4, 2)) + " air");
                case 2 -> done(Clearing.clear(market.stall()), how);
                case 3 -> {
                    command(market, "setblock " + at(main) + " stone");
                    command(market, "setblock " + at(main) + " air");
                }
                default -> {
                    ServerConfig.PURSE_LIMIT.set(20); // 2099 at most
                    CoinTests.off(server(market));
                    market.scene.level.setBlock(main, Blocks.AIR.defaultBlockState(), 3);
                }
            }
            Clearing.tick();
            check(market.stall() == null, how + ": it still stands");
            same(Market.kept(owner), 5_021L, how + ": the money waits for its owner");
            owner.read();
            String said = owner.client.chat.getLast();
            check(said.contains("Money from a shop") == !how.equals("cleared away"), how + ": the chat says what waits: " + said);
            check(market.scene.ground().stream().noneMatch(entity -> CoinTests.worth(entity.getItem()) > 0), how + ": coins on the ground");
            if (n == 5) {
                collect(market);
                same(Market.kept(owner) + " " + purse(owner.player()), "5021 0", "without coins it goes on waiting");
                on(server(market));
                ServerConfig.PURSE_LIMIT.set(20);
                for (int i = 0; i < 36; i++) if (i != 20) owner.set(i, of(Items.COBBLESTONE, 64));
            }
            for (int i = 0; i < 3; i++) collect(market);
            if (n < 5) same(Market.kept(owner) + " " + owned(owner.player()), "0 5021", how + ": collected exactly once");
            else {
                // 2099 in the purse, 29 gold coins in the only slot, and 22 bronze find no place.
                same(purse(owner.player()) + " " + has(owner, coin(Coins.GOLD)) + " " + Market.kept(owner), "2099 29 22", "purse, coins, and the rest waits");
                ServerConfig.PURSE_LIMIT.set(99_999);
                collect(market);
                same(Market.kept(owner) + " " + owned(owner.player()), "0 5021", "in the end all of it");
            }
            market.scene.clearGround();
        }
    }

    private static void collect(Market market) {
        market.owner.close();
        Clearing.collect(market.owner.player());
    }

    private static void forged(Market market) {
        Row row = market.buyFor(of(Items.BOW, 1), 50, 500), bread = market.sellFor(of(Items.BREAD, 20), 1, 100);
        Bot thief = customer(market, 1000), owner = market.owner;
        thief.stallPay(thief.containerId(), false, row.id(), List.of());
        thief.stallPay(thief.containerId(), true, row.id(), Bot.amount(100));
        same(purse(thief.player()) + " " + now(market, row).paid(), "1000 500", "somebody else's shop");
        owner.openStall(market.stall());
        int menu = owner.containerId();
        purse(owner.player(), 300);
        for (List<Chosen> bad : List.of(List.of(new Chosen(coin(Coins.GOLD), -2)), List.of(new Chosen(coin(Coins.GOLD), Integer.MAX_VALUE)), List.of(new Chosen(coin(Coins.GOLD), Integer.MIN_VALUE)), List.of(new Chosen(Items.EMERALD, 1)), List.of(new Chosen(coin(Coins.GOLD), 0)),
            List.of(new Chosen(coin(Coins.GOLD), 3), new Chosen(coin(Coins.SILVER), -10)))) for (boolean in : new boolean[] {true, false}) check(owner.stallPay(menu, in, row.id(), bad) != null, "forged: " + bad);
        for (int id : new int[] {0, -1, 99}) check(owner.stallPay(menu, false, id, List.of()) != null, "a row that is not there");
        same(purse(owner.player()) + " " + now(market, row).paid(), "300 500", "nothing has moved");
        // Twice in the same tick, and with the window closed.
        owner.stallPay(menu, false, row.id(), Bot.amount(300));
        owner.stallPay(menu, false, row.id(), Bot.amount(300));
        same(purse(owner.player()) + " " + now(market, row).paid(), "600 200", "there is only so much");
        owner.close();
        owner.stallPay(menu, false, row.id(), List.of());
        same(now(market, row).paid(), 200L, "the window is closed");
        owner.openStall(market.stall());
        BlockPos far = market.main.offset(40, 0, 0);
        int again = owner.containerId();
        owner.player().teleportTo(market.scene.level, far.getX(), far.getY(), far.getZ(), 0, 0);
        owner.stallPay(again, false, row.id(), List.of());
        same(now(market, row).paid(), 200L, "too far away");
        for (int bundles : new int[] {0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE, 1000}) check(!thief.stallTrade(line(now(market, bread), bundles)).ok(), "bundles " + bundles);
        thief.set(9, coins(Coins.GOLD, 2));
        check(!thief.stallTrade(line(now(market, bread), 1, 9, 1)).ok(), "a coin named as an item");
        same(owned(thief.player()) + " " + market.shop().income(), "1200 0", "nothing was traded");
    }

    private static int stat(Bot bot) {
        return bot.player().getStats().getValue(Stats.CUSTOM.get(StallStatistics.EMERALDS));
    }

    /** All stalls of all tests belong to the same owner. */
    private static int expected(Market market) {
        long emeralds = 0, coins = 0;
        for (Object tally : ((java.util.Map<?, ?>) Mods.get(Mods.call(Mods.type("com.drehverschluss.tradescope.stall.StallTotals"), "of", server(market)), "tallies")).values()) {
            if (!Mods.call(tally, "owner").equals(market.owner.player().getUUID())) continue;
            emeralds += (long) Mods.call(tally, "emeralds");
            coins += (long) Mods.call(tally, "coins");
        }
        return (int) (emeralds + coins / 10);
    }

    private static void experience(Market market) {
        Bot owner = market.owner;
        Row bread = market.sellFor(of(Items.BREAD, 60), 1, 4);
        int before = market.stall().progress().experience(), counted = stat(owner);
        owner.close();
        purse(owner.player(), 100);
        owner.openStall(market.stall());
        owner.stallTrade(line(bread, 5));
        same(market.stall().progress().experience() + " " + stat(owner), before + " " + counted, "nobody learns from oneself");
        Bot bot = customer(market, 1000);
        market.scene.level.getServer();
        trades(market, bot, TradeReason.OK, "4 bronze each", line(now(market, bread), 2));
        int one = market.stall().progress().experience();
        check(one > before, "a customer with money counts like every other one");
        same(Mods.call(Mods.call(market.stall(), "tally"), "coins"), 8L, "what this shop has sold");
        trades(market, bot, TradeReason.OK, "more", line(now(market, bread), 8));
        same(Mods.call(Mods.call(market.stall(), "tally"), "coins"), 40L, "added up");
        same(stat(owner), expected(market), "10 bronze are worth an emerald, nothing is lost between two trades");
        same(StallStatistics.MONEY.format(31), "3 Gold 1 Silver", "written in coins");
        check(StallStatistics.nameOf(StallStatistics.EMERALDS).endsWith(".coins"), "with another name");
        CoinTests.off(server(market));
        same(StallStatistics.MONEY.format(31) + " " + StallStatistics.nameOf(StallStatistics.EMERALDS), "31 stat.tradescope.shop_emeralds", "without coins as always");
        on(server(market));
        for (int i = 0; i < 20; i++) bot.stallTrade(line(now(market, bread), 1));
        check(market.stall().progress().experience() - before <= 5 * (one - before), "one customer brings only so much: " + market.stall().progress());
    }

    private static void messages(Market market) {
        MinecraftServer server = server(market);
        ((java.util.Map<?, ?>) Mods.get(StallNews.of(server), "owners")).clear();
        Bot owner = market.owner;
        Row bread = market.sellFor(of(Items.BREAD, 60), 1, 125), bow = market.buyFor(of(Items.BOW, 1), 40, 400);
        Bot bot = customer(market, 5000);
        bot.set(20, of(Items.BOW, 1));
        List<StallSale> sales = new ArrayList<>();
        List<StallMessages> summaries = new ArrayList<>();
        owner.wire = packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof StallSale sale) sales.add(sale);
            if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof StallMessages message) summaries.add(message);
        };
        trades(market, bot, TradeReason.OK, "bread", line(bread, 2));
        trades(market, bot, TradeReason.OK, "more bread and a bow", line(now(market, bread), 1), line(bow, 1, 20, 1));
        for (int i = 0; i < 12; i++) StallNews.tick(server);
        owner.read();
        same(sales.getLast().coins() + " " + sales.getLast().sold() + " " + sales.getLast().bought() + " " + sales.getLast().money(), "335 3 1 []", "added up: 375 came in, 40 went out");
        owner.disconnect();
        trades(market, bot, TradeReason.OK, "while the owner is away", line(now(market, bread), 4));
        var all = (java.util.Map<?, ?>) Mods.get(StallNews.of(server), "owners");
        StallNews loaded = (StallNews) Mods.call(StallNews.class, "load", StallNews.of(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        same(Mods.get(((java.util.Map<?, ?>) Mods.get(loaded, "owners")).values().iterator().next(), "coins"), 500L, "saved");
        same(Mods.get(all.values().iterator().next(), "coins"), 500L, "5 gold");
        all.clear();
    }

    private static void withoutCoins(Market market) {
        CoinTests.off(server(market));
        Market emeralds = market;
        emeralds.owner.openStall(market.stall());
        Row bread = market.sell(of(Items.BREAD, 20), 1, of(Items.EMERALD, 2)), bow = market.buy(of(Items.BOW, 1), List.of(of(Items.EMERALD, 2)), of(Items.EMERALD, 20));
        Bot bot = customer(market, 0);
        bot.set(20, of(Items.EMERALD, 20)).set(21, of(Items.BOW, 1));
        trades(market, bot, TradeReason.OK, "for emeralds", line(bread, 3), line(bow, 1, 21, 1));
        CompoundTag shop = CopyTests.saved(market.stall()).getCompound("shop");
        same(new java.util.TreeSet<>(shop.getAllKeys()), new java.util.TreeSet<>(List.of("rows", "earnings", "last_id")), "what a shop saves");
        for (var row : shop.getList("rows", 10)) same(new java.util.TreeSet<>(((CompoundTag) row).getAllKeys()), new java.util.TreeSet<>(List.of("id", "buys", "item", "amount", "price", "price_parts", "held")), "what a row saves");
        check(!("" + CopyTests.saved(market.stall()).getCompound("tally")).contains("coins"), "the tally has coins in it");
        check(!StallNews.of(server(market)).save(new CompoundTag(), market.scene.level.registryAccess()).toString().contains("coins"), "the messages have coins in them");
    }

    private static void secret(Market market) {
        long rich = 7_654_321;
        Row bread = market.sellFor(of(Items.BREAD, 20), 1, 100), bow = market.buyFor(of(Items.BOW, 1), 50, 500);
        Bot owner = market.owner, bot = customer(market, rich), other = customer(market, 10);
        purse(owner.player(), 8_765_432);
        List<String> heard = new ArrayList<>();
        java.util.Map<Bot, String> own = java.util.Map.of(owner, "8765432", bot, "7654321");
        for (Bot one : new Bot[] {owner, bot, other}) one.wire = packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof PurseNews news) same(news.money(), purse(one.player()), "the purse of somebody else");
            else heard.add("" + packet);
        };
        owner.openStall(market.stall());
        for (int i = 0; i < 4; i++) {
            bot.set(20, of(Items.BOW, 1));
            final int round = i;
            if (i < 2) trades(market, bot, TradeReason.OK, "trading", line(now(market, bread), 1), line(now(market, bow), 1, 20, 1));
            else bot.stallTrade(line(now(market, bread), 5000));
            if (round == 1) owner.stallPay(true, bow.id(), 100);
            if (round == 2) ServerConfig.PURSE_LIMIT.set(76_543);
            if (round == 3) owner.stallPay(false, bow.id(), 0);
            Purses.tick(server(market));
            StallNews.tick(server(market));
            for (Bot one : new Bot[] {owner, bot, other}) {
                one.player().containerMenu.broadcastChanges();
                one.read();
            }
        }
        for (String one : heard) for (String part : new String[] {"76543", "87654", "76542", "87653"}) if (one.contains(part)) fail("somebody hears " + part + ": " + one);
        check(!heard.isEmpty(), "nothing was sent at all");
    }

    private static void savedAndLoaded(Market market) {
        market.sellFor(of(Items.BREAD, 20), 3, 12_345);
        market.buyFor(of(Items.BOW, 1), 50, 777);
        market.sell(of(Items.APPLE, 20), 3, of(Items.EMERALD, 4));
        Mods.call(market.shop(), "setEarnings", List.of(of(Items.STICK, 3)), 9_999_000L);
        String before = text(market);
        for (int i = 0; i < 4; i++) {
            if (i == 2) CoinTests.off(server(market));
            StallWishTests.replace(market, CopyTests.saved(market.stall()));
            same(text(market), before, "round " + i);
        }
        on(server(market));
        StallWishTests.replace(market, CopyTests.saved(market.stall()));
        same(text(market), before, "with coins again");
    }

    private static String text(Market market) {
        StringBuilder text = new StringBuilder("" + market.shop().income());
        for (Row row : market.shop().rows()) text.append(" | ").append(row.id()).append(" ").append(row.money()).append(" ").append(row.paid()).append(" ").append(row.amount()).append(" ").append(row.price()).append(" ").append(row.held());
        return text.toString();
    }

    /** One trade in each direction, wherever the shop stands. */
    private static void trades(Market market, Bot bot, String where) {
        empty(market.owner);
        Row bread = market.sellFor(of(Items.BREAD, 10), 2, 35), bow = market.buyFor(of(Items.BOW, 1), 150, 300);
        bot.openStall(market.stall());
        bot.set(10, of(Items.BOW, 1));
        long before = purse(bot.player());
        trades(market, bot, TradeReason.OK, where, line(bread, 2), line(bow, 1, 10, 1));
        same(purse(bot.player()) - before + " " + has(bot, Items.BREAD) + " " + market.shop().income() + " " + now(market, bow).paid(), "80 4 70 150", where);
    }

    private static void marketplace(Market market) {
        var markets = com.drehverschluss.tradescope.market.Markets.of(server(market));
        try {
            markets.add("cash", com.drehverschluss.tradescope.market.Area.of(market.scene.level.dimension(), market.main.offset(-4, -1, -4), market.main.offset(4, -1, 4)));
            trades(market, customer(market, 500), "on a marketplace");
            // Its place is needed for something else: everything waits for the owner, the money too.
            market.owner.close();
            long money = market.shop().money();
            done(Clearing.clear(market.stall()), "clearing");
            same(money + " " + Market.kept(market.owner), "220 220", "the money waits");
            collect(market);
            same(Market.kept(market.owner) + " " + purse(market.owner.player()) + " " + has(market.owner, Items.BOW), "0 220 1", "collected");
            again(market);
        } finally {
            markets.remove("cash");
        }
    }

    private static void claim(Market market) {
        LandTests.claim(market.owner.player(), new net.minecraft.world.level.ChunkPos(market.main));
        Bot stranger = customer(market, 500);
        LandTests.meet(stranger);
        trades(market, stranger, "a stranger on the claim of the owner");
    }

    private static void builder(Market market) {
        market.sellFor(of(Items.BREAD, 20), 1, 100);
        market.buyFor(of(Items.BOW, 1), 50, 700);
        Mods.call(market.shop(), "setEarnings", List.of(of(Items.STICK, 3)), 4_321L);
        market.owner.close();
        long before = market.shop().money();
        try {
            CopyTests.builder(market);
            same(before + " " + market.shop().money() + " " + Market.kept(market.owner), "5021 5021 0", "only the original has money");
        } finally {
            for (BlockPos pos : BlockPos.betweenClosed(market.main.offset(-3, CopyTests.UP - 1, -3), market.main.offset(3, CopyTests.UP + 6, 3))) market.scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    /** A full backpack never goes to anybody else, no matter what is paid for it. */
    private static void backpacks(Market market) {
        ItemStack pack = of(Mods.item("sophisticatedbackpacks:backpack"), 1);
        BoxTests.put(pack, of(Items.DIAMOND, 1)); // it has a number of its own now
        BoxTests.put(pack, NONE);
        Row row = market.sellFor(pack, 1, 300), wanted = market.buyFor(of(Mods.item("sophisticatedbackpacks:backpack"), 1), 200, 400);
        Bot bot = customer(market, 1000);
        ItemStack held = now(market, row).held().getFirst();
        BoxTests.put(held, of(Items.DIAMOND, 5));
        trades(market, bot, TradeReason.STALL_BOX_LOCKED, "filled in the shop", line(row, 1));
        BoxTests.put(held, NONE);
        trades(market, bot, TradeReason.OK, "empty again", line(row, 1));
        same(purse(bot.player()) + " " + market.shop().income(), "700 300", "paid once");
        ItemStack fresh = of(Mods.item("sophisticatedbackpacks:backpack"), 1);
        BoxTests.put(fresh, of(Items.DIAMOND, 1));
        bot.set(9, fresh);
        check(market.trade(bot, line(wanted, 1, 9, 1)) != TradeReason.OK, "money for a full backpack");
        bot.set(9, of(Mods.item("sophisticatedbackpacks:backpack"), 1));
        trades(market, bot, TradeReason.OK, "a new one", line(wanted, 1, 9, 1));
        same(purse(bot.player()) + " " + now(market, wanted).paid(), "900 200", "money for an empty backpack");
    }
}
