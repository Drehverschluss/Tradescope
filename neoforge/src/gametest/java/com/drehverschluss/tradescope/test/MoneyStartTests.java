package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.CoinTests.coin;
import static com.drehverschluss.tradescope.test.CoinTests.customer;
import static com.drehverschluss.tradescope.test.CoinTests.pieces;
import static com.drehverschluss.tradescope.test.CoinTests.purse;
import static com.drehverschluss.tradescope.test.CoinTests.restart;
import static com.drehverschluss.tradescope.test.CoinTests.server;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.CurrencyFile;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.config.ServerConfig.Money;
import com.drehverschluss.tradescope.config.ServerConfig.Preset;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Emeralds or coins, and the preset: only the start of the server decides. With a real file and real starts: {@link StartWireServer}. */
final class MoneyStartTests {
    private static final String OTHER = "{'emerald_value': 100, 'coins': [{'item': 'minecraft:gold_ingot', 'value': 100, 'name': 'Crowns'}, {'item': 'minecraft:gold_nugget', 'value': 1, 'name': 'Pennies'}]}";

    private MoneyStartTests() {}

    static void register() {
        TestList.add("coin35_only_the_start_decides", scene -> with(scene, () -> decides(scene)));
        TestList.add("coin36_who_hears_about_it", scene -> with(scene, () -> told(scene)));
        TestList.add("coin37_another_file_of_a_pack", scene -> with(scene, () -> file(scene)));
        TestList.add("coin38_a_single_switch_counts_at_once", scene -> with(scene, MoneyStartTests::switches));
    }

    private static void with(Scene scene, Runnable test) {
        try {
            test.run();
        } finally {
            CoinTests.pack = null;
            ServerConfig.SALES.set(Extra.AUTOMATIC);
            CoinTests.preset(Preset.VANILLA);
            CoinTests.off(server(scene));
        }
    }

    private static void ticks(MinecraftServer server, int count) {
        for (int i = 0; i < count; i++) CurrencyFile.tick(server);
    }

    /** Somebody writes into the file. */
    private static void write(Money money, Preset preset) {
        ServerConfig.CURRENCY.set(money);
        ServerConfig.PRESET.set(preset);
    }

    private static String extras() {
        var config = Services.CONFIG;
        return config.usesCoins() + " " + config.limitsTrades() + config.hasFunds() + config.steadyPrices() + config.limitsDiscounts() + config.hasSales() + config.hasRegularSales() + config.hasDemand() + config.buysFoundItems() + config.gamblerAppears();
    }

    private static void decides(Scene scene) {
        Bot bot = customer(scene);
        purse(bot.player(), 500);
        Currency coins = Currency.current();
        String before = extras();
        write(Money.EMERALDS, Preset.RPG);
        ticks(server(scene), 60);
        com.drehverschluss.tradescope.limit.PriceRules.update();
        bot.tick();
        same(Currency.current(), coins, "the currency");
        same(extras(), before, "everything that asks for the preset");
        CoinTests.trade("a loaf for 2 bronze", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1));
        same(purse(bot.player()), 498L, "the old price");
        bot.close();
        // The next start, and nothing of it is mixed: all extras together with the money.
        restart(server(scene));
        same(extras(), "false " + "true".repeat(9), "after the start");
        same(Currency.current(), Currency.EMERALDS, "emeralds");
        CoinTests.preset(Preset.VANILLA);
        restart(server(scene));
        com.drehverschluss.tradescope.limit.PriceRules.update();
        scene.villager();
        scene.open(bot);
        bot.set(20, new ItemStack(Items.EMERALD, 5));
        write(Money.COINS, Preset.VANILLA);
        ticks(server(scene), 60);
        bot.tick();
        same(bot.trade(pieces(bot, Deals.BUY_BREAD, 1)), TradeReason.WHOLE_BUNDLES, "no single pieces with emeralds");
        same(bot.trade(pieces(bot, Deals.BUY_BREAD, 6)), TradeReason.OK, "6 for an emerald");
        same(bot.player().getInventory().countItem(Items.EMERALD) + " " + purse(bot.player()), "4 498", "the purse waits");
        bot.close();
        restart(server(scene));
        same(Currency.current(), coins, "coins again");
        // What is the same in the end is no news: automatic with the preset rpg are coins as well.
        CoinTests.preset(Preset.RPG);
        ServerConfig.CURRENCY.set(Money.AUTOMATIC);
        check(Services.CONFIG.usesCoinsNext() && !Services.CONFIG.presetChangesNext(), "nothing would change");
    }

    private static long heard(Bot bot) {
        bot.read();
        return bot.client.chat.stream().filter(line -> line.equals("Tradescope: The currency and the preset only change when the server restarts.")).count();
    }

    private static void told(Scene scene) {
        MinecraftServer server = server(scene);
        CoinTests.on(server);
        Bot operator = scene.bot(), other = scene.bot();
        server.getPlayerList().getOps().add(new ServerOpListEntry(operator.player().getGameProfile(), 2, false));
        try {
            ticks(server, 100);
            same(heard(operator), 0L, "nothing has changed");
            write(Money.EMERALDS, Preset.VANILLA);
            ticks(server, 10);
            write(Money.COINS, Preset.VANILLA);
            ticks(server, 60);
            same(heard(operator), 0L, "taken back at once, or a file that was half written");
            write(Money.EMERALDS, Preset.VANILLA);
            ticks(server, 200);
            write(Money.EMERALDS, Preset.RPG);
            ticks(server, 200);
            same(heard(operator) + " " + heard(other), "1 0", "once, and only for operators");
            write(Money.COINS, Preset.VANILLA);
            ticks(server, 100);
            write(Money.COINS, Preset.RPG);
            ticks(server, 100);
            same(heard(operator) + " " + heard(other), "2 0", "taken back and changed again, now only the preset");
            write(Money.AUTOMATIC, Preset.RPG);
            CoinTests.preset(Preset.RPG);
            ticks(server, 100);
            same(heard(operator), 2L, "coins before and after the next start");
        } finally {
            server.getPlayerList().getOps().remove(operator.player().getGameProfile());
        }
    }

    private static void file(Scene scene) {
        MinecraftServer server = server(scene);
        Bot bot = customer(scene);
        purse(bot.player(), 500);
        Bot operator = scene.bot();
        server.getPlayerList().getOps().add(new ServerOpListEntry(operator.player().getGameProfile(), 2, false));
        try {
            same(CurrencyFile.check(server), List.of(), "no pack has a file");
            Currency usual = Currency.current();
            same(CoinTests.read(OTHER), List.of(), "another file");
            Mods.set(null, CurrencyFile.class, "next", CoinTests.pack);
            ticks(server, 100);
            same(Currency.current(), usual, "after /reload it only waits");
            same(heard(operator), 1L, "operators hear it");
            CoinTests.trade("a loaf", bot, TradeReason.OK, pieces(bot, Deals.BUY_BREAD, 1));
            same(purse(bot.player()), 498L, "for bronze");
            bot.close();
            restart(server);
            same(Currency.current().coins().size() + " " + Currency.current().emeraldValue() + " " + purse(bot.player()), "2 100 498", "the next start uses it");
            // Without coins nobody has to know what they would be.
            CoinTests.off(server);
            Mods.set(null, CurrencyFile.class, "next", Mods.call(CurrencyFile.class, "own"));
            ticks(server, 100);
            same(heard(operator), 1L, "nothing would change with emeralds");
        } finally {
            server.getPlayerList().getOps().remove(operator.player().getGameProfile());
        }
        CoinTests.pack = null;
        CoinTests.on(server);
        check(Currency.current().coins().stream().anyMatch(coin -> coin.item() == coin(Coins.BRONZE)), "the own coins again");
    }

    private static void switches() {
        for (Extra one : new Extra[] {Extra.ON, Extra.OFF, Extra.ON}) {
            ServerConfig.SALES.set(one);
            same(Services.CONFIG.hasSales(), one == Extra.ON, "sales " + one);
        }
        ServerConfig.PRESET.set(Preset.RPG);
        ServerConfig.SALES.set(Extra.AUTOMATIC);
        check(!Services.CONFIG.hasSales(), "automatic means the preset in use");
    }
}
