package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.CoinTests.coin;
import static com.drehverschluss.tradescope.test.CoinTests.coins;
import static com.drehverschluss.tradescope.test.CoinTests.on;
import static com.drehverschluss.tradescope.test.CoinTests.owned;
import static com.drehverschluss.tradescope.test.CoinTests.purse;
import static com.drehverschluss.tradescope.test.CoinTests.server;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.fail;
import static com.drehverschluss.tradescope.test.Scene.same;
import static com.drehverschluss.tradescope.test.SwapTests.QUIET;
import static com.drehverschluss.tradescope.test.SwapTests.open;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.Purse;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.PurseNews;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import com.drehverschluss.tradescope.network.swap.SwapTalk.Kind;
import com.drehverschluss.tradescope.swap.SwapTrouble;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.SlotUse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;

/** Money in a trade between two players. In the end the sum of both is always the same, down to the last bronze. */
final class SwapMoneyTests {
    private SwapMoneyTests() {}

    static void register() {
        TestList.add("cash1_sword_for_money", SwapMoneyTests::sword);
        TestList.add("cash1_money_from_both_and_as_a_gift", SwapMoneyTests::both);
        TestList.add("cash2_every_change_starts_again", SwapMoneyTests::changes);
        TestList.add("cash3_coins_on_the_table_count_once", SwapMoneyTests::once);
        TestList.add("cash4_too_little_money_left", SwapMoneyTests::tooLittle);
        TestList.add("cash5_no_room_in_the_purse", SwapMoneyTests::fullPurse);
        TestList.add("cash6_forged_amounts", SwapMoneyTests::forged);
        TestList.add("cash7_other_coins_in_the_middle", SwapMoneyTests::otherCoins);
        TestList.add("cash8_nobody_hears_how_much_there_is", SwapMoneyTests::secret);
        TestList.add("cash9_endings", SwapMoneyTests::endings);
        TestList.add("cash10_both_files_know_it", SwapMoneyTests::files);
        TestList.add("cash11_without_coins", SwapMoneyTests::withoutCoins);
        TestList.addWith("sophisticatedbackpacks", "cash12_backpack_for_money", SwapMoneyTests::backpack);
    }

    /** A has a sword, B has money. Both have nothing else. */
    private static Bot[] trading(Scene scene, long a, long b) {
        on(server(scene));
        Bot[] bots = {scene.bot(), scene.bot()};
        for (Bot bot : bots) {
            bot.player().getInventory().clearContent();
            bot.settings(true, false);
        }
        purse(bots[0].player(), a);
        purse(bots[1].player(), b);
        bots[0].set(9, new ItemStack(Items.DIAMOND_SWORD));
        Purses.tick(server(scene));
        open(scene, bots[0], bots[1]);
        return bots;
    }

    private static void agree(Scene scene, Bot[] bots) {
        scene.pass(QUIET);
        for (Bot bot : bots) bot.confirm();
        for (Bot bot : bots) bot.read();
    }

    private static int trades(Bot bot) {
        bot.read();
        return (int) bot.client.talk.stream().filter(line -> line.kind() == Kind.DONE).count();
    }

    private static String money(Bot[] bots) {
        return purse(bots[0].player()) + " " + purse(bots[1].player());
    }

    private static List<String> lines(Bot bot) {
        bot.read();
        return bot.client.talk.stream().filter(line -> line.money() != 0).map(line -> line.kind() + " " + (line.own() ? "own " : "other ") + line.money()).toList();
    }

    private static void sword(Scene scene) {
        Bot[] bots = trading(scene, 7, 1000);
        bots[1].set(20, coins(Coins.GOLD, 5));
        bots[0].offerMoney(0, 9, 1);
        bots[1].offerMoney(1255);
        same(lines(bots[1]) + " " + lines(bots[0]), "[ADDED own 1255] [ADDED other 1255]", "what both read");
        same(bots[0].client.view.theirMoney() + " " + bots[0].client.view.money(), "1255 0", "what the seller sees");
        agree(scene, bots);
        same(trades(bots[0]), 1, "traded");
        // First the purse, then three of the gold coins with 45 bronze change.
        same(money(bots) + ", " + bots[1].player().getInventory().countItem(coin(Coins.GOLD)), "1262 45, 2", "exactly the amount");
        same(bots[1].player().getInventory().countItem(Items.DIAMOND_SWORD) + " " + bots[0].player().getInventory().countItem(Items.DIAMOND_SWORD), "1 0", "the sword");
        same(bots[0].client.view.money() + " " + bots[0].client.view.theirMoney(), "0 0", "nothing is left on the table");
        for (Bot bot : bots) for (int i = 0; i < 3; i++) bot.confirm();
        same(money(bots), "1262 45", "confirmed once more");
    }

    private static void both(Scene scene) {
        Bot[] bots = trading(scene, 500, 300);
        bots[0].offerMoney(120);
        bots[1].offerMoney(35);
        agree(scene, bots);
        same(money(bots), "415 385", "money from both");
        bots[0].offerMoney(415);
        agree(scene, bots);
        same(trades(bots[0]) + ": " + money(bots), "2: 0 800", "a gift, all there is");
        agree(scene, bots);
        same(trades(bots[0]), 2, "nothing on both sides is no trade");
    }

    private static void changes(Scene scene) {
        Bot[] bots = trading(scene, 0, 1000);
        bots[0].offerMoney(0, 9, 1);
        bots[1].offerMoney(500);
        scene.pass(QUIET);
        bots[0].confirm();
        bots[1].read();
        int seen = bots[1].client.view.state();
        check(bots[1].client.view.theyReady(), "the seller has agreed");
        bots[1].offerMoney(400);
        bots[0].read();
        check(!bots[0].client.view.ready() && bots[0].client.view.quiet() == QUIET, "less money: " + bots[0].client.view);
        bots[1].confirm(seen, true);
        same(trades(bots[0]) + ", " + lines(bots[0]), "0, [ADDED other 500, REMOVED other 100]", "the old state does not count");
        scene.pass(QUIET - 1);
        for (Bot bot : bots) bot.confirm();
        same(trades(bots[0]), 0, "one tick too early");
        scene.pass(1);
        bots[0].confirm();
        bots[1].offerMoney(400); // the same again is no change
        bots[1].read();
        check(bots[1].client.view.theyReady(), "the same amount again takes nothing back");
        // In the same tick: more, and agreed to what was there before.
        int before = bots[1].client.view.state();
        bots[1].offerMoney(401);
        bots[1].confirm(before, true);
        same(trades(bots[0]), 0, "changed in the last moment");
        agree(scene, bots);
        same(trades(bots[0]) + ": " + money(bots), "1: 401 599", "what stood there at last");
    }

    private static void once(Scene scene) {
        Bot[] bots = trading(scene, 0, 0);
        bots[1].set(9, coins(Coins.GOLD, 10));
        bots[1].offerMoney(500, 9, 5);
        bots[1].read();
        same(bots[1].client.view.money() + " " + bots[1].client.view.own().size(), "500 1", "half as items and half as money");
        bots[1].offerMoney(500, 9, 6);
        bots[1].read();
        same(bots[1].client.view.money() + " " + bots[1].client.view.own().getFirst().count(), "0 6", "one coin more on the table is one less for the money");
        bots[1].offerMoney(401, 9, 6);
        bots[1].read();
        same(bots[1].client.view.money(), 0L, "one bronze too much");
        bots[1].offerMoney(400, 9, 6);
        agree(scene, bots);
        same(purse(bots[0].player()) + " " + bots[0].player().getInventory().countItem(coin(Coins.GOLD)) + " " + owned(bots[1].player()), "400 6 0", "every coin once");
    }

    private static void tooLittle(Scene scene) {
        Bot[] bots = trading(scene, 0, 1000);
        bots[0].offerMoney(0, 9, 1);
        bots[1].offerMoney(900);
        scene.pass(QUIET);
        bots[0].confirm();
        purse(bots[1].player(), 899); // an operator, or another mod
        bots[1].confirm();
        same(trades(bots[0]) + " " + money(bots), "0 0 899", "in the same tick");
        scene.pass(1);
        same(lines(bots[0]).getLast() + ", " + bots[0].client.view.theirMoney() + " " + bots[0].client.view.ready() + " " + bots[0].client.view.theirTrouble(), "REMOVED other 900, 0 false NONE", "the other one only reads that it is gone");
        purse(bots[1].player(), 5000);
        scene.pass(QUIET);
        same(bots[1].client.view.money(), 0L, "it does not come back by itself");
    }

    private static void fullPurse(Scene scene) {
        Bot[] bots = trading(scene, 0, 1000);
        ServerConfig.PURSE_LIMIT.set(5); // 5 gold 9 silver 9 bronze
        purse(bots[0].player(), 500);
        bots[0].offerMoney(0, 9, 1);
        bots[1].offerMoney(100);
        scene.pass(QUIET);
        bots[1].read();
        same(bots[1].client.view.theirTrouble() + " " + bots[1].client.view.running(), SwapTrouble.NO_ROOM + " false", "one bronze too much, the time stands still");
        for (Bot bot : bots) bot.confirm();
        same(trades(bots[0]), 0, "nobody can agree");
        purse(bots[0].player(), 499);
        scene.pass(2 * QUIET);
        for (Bot bot : bots) bot.confirm();
        same(trades(bots[0]) + ": " + money(bots), "1: 599 900", "now it fits exactly");
        // What a player gives makes room for what comes, also in a purse that was too full before.
        bots[0].offerMoney(200);
        bots[1].offerMoney(200);
        agree(scene, bots);
        same(trades(bots[0]) + ": " + money(bots), "2: 599 900", "the same from both");
        bots[0].offerMoney(200);
        bots[1].offerMoney(199);
        scene.pass(QUIET);
        bots[0].read();
        same(bots[0].client.view.theirTrouble(), SwapTrouble.NO_ROOM, "one bronze more for the one that is too full");
        ServerConfig.PURSE_LIMIT.set(99_999);
    }

    private static void forged(Scene scene) {
        Bot[] bots = trading(scene, 0, 1_000_000);
        bots[1].set(9, coins(Coins.BRONZE, 5));
        List<Chosen> fine = Bot.amount(200);
        bots[1].offerMoney(List.of(), fine);
        List<List<Chosen>> bad = List.of(List.of(new Chosen(coin(Coins.GOLD), -5)), List.of(new Chosen(coin(Coins.GOLD), Integer.MIN_VALUE)), List.of(new Chosen(coin(Coins.GOLD), Integer.MAX_VALUE)), List.of(new Chosen(coin(Coins.GOLD), 1000)),
            List.of(new Chosen(coin(Coins.GOLD), 999), new Chosen(coin(Coins.SILVER), 10)), List.of(new Chosen(Items.EMERALD, 3)), List.of(new Chosen(coin(Coins.GOLD), 1), new Chosen(Items.EMERALD, 3)),
            List.of(new Chosen(coin(Coins.GOLD), 500), new Chosen(coin(Coins.GOLD), 500)), List.of(new Chosen(coin(Coins.GOLD), 2), new Chosen(coin(Coins.SILVER), -10)));
        for (List<Chosen> one : bad) {
            bots[1].offerMoney(List.of(), one);
            bots[1].read();
            same(bots[1].client.view.money(), 200L, "forged: " + one);
        }
        purse(bots[1].player(), 200);
        bots[1].offerMoney(List.of(), Bot.amount(206));
        bots[1].read();
        same(bots[1].client.view.money(), 200L, "one bronze more than there is");
        bots[1].offerMoney(List.of(new SlotUse(9, 1, coins(Coins.BRONZE, 1))), Bot.amount(205));
        bots[1].read();
        same(bots[1].client.view.money(), 200L, "one coin twice");
        // Somebody who is not part of it, and a trade that is over.
        Bot third = scene.bot();
        purse(third.player(), 500);
        third.packet(com.drehverschluss.tradescope.network.swap.SwapOffer.STREAM_CODEC, new com.drehverschluss.tradescope.network.swap.SwapOffer(bots[0].swapId(), 9, List.of(), Bot.amount(300)));
        bots[0].read();
        same(bots[0].client.view.theirMoney() + " " + bots[0].client.view.money(), "200 0", "a third one");
        bots[0].leave();
        bots[1].offerMoney(List.of(), fine);
        bots[1].confirm();
        same(money(bots) + " " + purse(third.player()), "0 200 500", "after the end");
    }

    private static void otherCoins(Scene scene) {
        Bot[] bots = trading(scene, 50, 1000);
        bots[0].offerMoney(10, 9, 1);
        bots[1].offerMoney(700);
        scene.pass(QUIET);
        bots[0].confirm();
        CoinTests.off(server(scene));
        bots[1].confirm();
        same(trades(bots[0]) + " " + money(bots), "0 50 1000", "turned off in the same tick");
        scene.pass(1);
        same(bots[0].client.view.money() + " " + bots[0].client.view.theirMoney() + " " + bots[0].client.view.ready() + " " + bots[0].client.view.own().size(), "0 0 false 1", "only the sword is left on the table");
        check(lines(bots[0]).contains("REMOVED other " + SwapTalk.ALL_MONEY), "both read it, without an amount nobody can write any more: " + lines(bots[0]));
        bots[1].offerMoney(List.of(), List.of(new Chosen(coin(Coins.GOLD), 3)));
        bots[1].read();
        same(bots[1].client.view.money(), 0L, "money without coins");
        on(server(scene));
        scene.pass(1);
        // The same number in other coins is another amount.
        bots[1].offerMoney(700);
        scene.pass(QUIET);
        bots[0].confirm();
        Currency usual = Currency.current();
        try {
            Currency.use(Currency.ofCoins(50, List.of(new Currency.Coin(coin(Coins.BRONZE), 1, true), new Currency.Coin(coin(Coins.GOLD), 100, true))));
            bots[1].confirm();
            same(trades(bots[0]) + " " + money(bots), "0 50 1000", "other coins in the same tick");
            scene.pass(1);
            same(bots[0].client.view.theirMoney() + " " + bots[0].client.view.ready(), "0 false", "nothing is left of it");
        } finally {
            Currency.use(usual);
        }
        scene.pass(1);
    }

    /** Whatever happens: no packet to the other one says how much there is, or lets anybody work it out. */
    private static void secret(Scene scene) {
        long rich = 7_654_321;
        Bot[] bots = trading(scene, rich, 60);
        List<String> heard = new ArrayList<>();
        bots[1].wire = packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof PurseNews news) {
                check(news.money() < 100_000, "the purse of the other one: " + news.money());
                return;
            }
            heard.add("" + packet);
        };
        Runnable look = () -> {
            Purses.tick(server(scene));
            scene.pass(5);
            for (String one : heard) for (String part : new String[] {"7654321", "7654", "76543 Gold", "7654311", "7654221"}) if (one.contains(part)) fail("the other one hears " + part + ": " + one);
            heard.clear();
        };
        look.run();
        bots[0].offerMoney(100, 9, 1); // 7654221 are left
        look.run();
        for (Bot bot : bots) bot.agree(true);
        look.run();
        bots[0].offerMoney(99_999);
        bots[1].offerMoney(50);
        look.run();
        check(bots[1].client.view.shown() && bots[1].client.view.theirMoney() == 99_999, "both show their inventory, and the offer is there: " + bots[1].client.view);
        // Too much, a full purse, too little: three troubles that could tell something.
        bots[0].offerMoney(List.of(), List.of(new Chosen(coin(Coins.GOLD), 999), new Chosen(coin(Coins.SILVER), 99)));
        look.run();
        ServerConfig.PURSE_LIMIT.set(76_542);
        bots[1].offerMoney(60);
        bots[0].offerMoney(0);
        look.run();
        same(bots[1].client.view.theirTrouble(), SwapTrouble.NO_ROOM, "there is no room, whatever for");
        ServerConfig.PURSE_LIMIT.set(99_999);
        bots[0].offerMoney(5_000);
        purse(bots[0].player(), 4_999);
        look.run();
        same(bots[1].client.view.theirMoney(), 0L, "it is gone, and nobody says why");
        purse(bots[0].player(), rich);
        bots[0].offerMoney(10, 9, 1);
        agree(scene, bots);
        look.run();
        same(trades(bots[1]) + " " + purse(bots[1].player()), "1 10", "traded");
    }

    private static void endings(Scene scene) {
        int n = 0;
        for (String what : new String[] {"leaves", "dies", "disconnects", "is somewhere else", "opens a chest"}) {
            Bot[] bots = trading(scene, 100, 1000);
            scene.level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY).set(true, null);
            bots[0].offerMoney(0, 9, 1);
            bots[1].offerMoney(900);
            scene.pass(QUIET);
            bots[0].confirm();
            Bot other = bots[1];
            int id = other.swapId(), state = other.client.view.state();
            switch (n++) {
                case 0 -> other.leave();
                case 1 -> other.die();
                case 2 -> other.disconnect();
                case 3 -> other.player().teleportTo(scene.level, other.player().getX() + 100, other.player().getY(), other.player().getZ(), 0, 0);
                default -> other.player().openMenu(new net.minecraft.world.SimpleMenuProvider((menu, inventory, player) -> net.minecraft.world.inventory.ChestMenu.threeRows(menu, inventory), net.minecraft.network.chat.Component.literal("chest")));
            }
            if (other.online()) other.packet(com.drehverschluss.tradescope.network.swap.SwapConfirm.STREAM_CODEC, new com.drehverschluss.tradescope.network.swap.SwapConfirm(id, state, true));
            scene.pass(3);
            same(money(bots) + " " + bots[0].player().getInventory().countItem(Items.DIAMOND_SWORD), "100 1000 1", "the other one " + what);
            for (Bot bot : bots) if (bot.online() && bot.player().isAlive()) bot.leave();
            if (other.online() && !other.player().isAlive()) other.respawn();
            com.drehverschluss.tradescope.swap.Swaps.clear();
        }
    }

    /** Right after the trade both are on the disk: a server that dies now gives nobody both. */
    private static void files(Scene scene) {
        Bot[] bots = trading(scene, 0, 1000);
        bots[0].offerMoney(0, 9, 1);
        bots[1].offerMoney(640);
        agree(scene, bots);
        same(trades(bots[0]), 1, "traded");
        same(saved(scene, bots), "640 0, 360 1, ", "both files");
        // The same without any money, with coins and with emeralds.
        for (boolean on : new boolean[] {true, false}) {
            if (!on) CoinTests.off(server(scene));
            Purses.tick(server(scene));
            bots[1].offer(sword(bots[1]), 1);
            agree(scene, bots);
            same(saved(scene, bots).replaceAll("[0-9]+ ([0-9]+), ", "$1 "), "1 0 ", "both files after a trade without money, coins " + on);
            Bot first = bots[0];
            bots[0] = bots[1];
            bots[1] = first;
        }
    }

    private static int sword(Bot bot) {
        for (int slot = 0; slot < 36; slot++) if (bot.item(slot).is(Items.DIAMOND_SWORD)) return slot;
        return -1;
    }

    /** Money and number of items of both, as their files say it. */
    private static String saved(Scene scene, Bot[] bots) {
        String saved = "";
        for (Bot bot : bots) {
            try {
                CompoundTag tag = NbtIo.readCompressed(server(scene).getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(bot.player().getStringUUID() + ".dat"), NbtAccounter.unlimitedHeap());
                saved += tag.getLong(Purse.KEY) + " " + tag.getList("Inventory", 10).size() + ", ";
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        return saved;
    }

    private static void withoutCoins(Scene scene) {
        Bot[] bots = trading(scene, 0, 1000);
        bots[0].leave();
        CoinTests.off(server(scene));
        Purses.tick(server(scene)); // the last news about coins
        for (Bot bot : bots) bot.read();
        List<String> heard = new ArrayList<>();
        for (Bot bot : bots) bot.wire = packet -> heard.add("" + packet);
        bots[1].set(9, new ItemStack(Items.EMERALD, 5));
        scene.pass(50);
        open(scene, bots[0], bots[1]);
        bots[0].offer(9, 1);
        bots[1].offerMoney(List.of(new SlotUse(9, 5, new ItemStack(Items.EMERALD))), List.of(new Chosen(coin(Coins.GOLD), 2)));
        agree(scene, bots);
        same(trades(bots[0]) + " " + money(bots) + " " + bots[0].player().getInventory().countItem(Items.EMERALD), "1 0 1000 5", "only the items");
        check(heard.stream().noneMatch(one -> one.contains("PurseNews") || one.contains("CurrencyNews")), "packets about money: " + heard);
    }

    /** Somebody offers money, and in the last moment the backpack is not empty any more. */
    private static void backpack(Scene scene) {
        Bot[] bots = trading(scene, 0, 1000);
        ItemStack pack = new ItemStack(Mods.item("sophisticatedbackpacks:backpack"));
        BoxTests.put(pack, new ItemStack(Items.DIAMOND));
        BoxTests.put(pack, ItemStack.EMPTY);
        bots[0].set(10, pack);
        bots[0].offer(10, 1);
        bots[1].offerMoney(600);
        scene.pass(QUIET);
        BoxTests.put(bots[0].item(10), new ItemStack(Items.COBBLESTONE));
        for (Bot bot : bots) bot.confirm();
        same(trades(bots[0]) + ": " + money(bots), "0: 0 1000", "a full backpack for money");
        BoxTests.put(bots[0].item(10), ItemStack.EMPTY);
        scene.pass(2 * QUIET);
        agree(scene, bots);
        same(trades(bots[0]) + ": " + money(bots), "1: 600 400", "an empty one");
    }
}
