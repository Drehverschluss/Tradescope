package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.stall.StallMessages;
import com.drehverschluss.tradescope.network.stall.StallMessages.Kind;
import com.drehverschluss.tradescope.network.stall.StallMessagesSeen;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallSale;
import com.drehverschluss.tradescope.stall.StallNews;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What the owner of a stall reads about it: only the owner, everything exactly once, and nothing of it ever touches a trade. */
final class StallNewsTests {
    private StallNewsTests() {}

    static void register() {
        add("news1_sale_and_purchase", StallNewsTests::sales);
        add("news1_several_grow_together", StallNewsTests::together);
        add("news2_sold_out_once", StallNewsTests::soldOut);
        add("news2_full_and_halted", StallNewsTests::fullAndHalted);
        add("news3_while_away", StallNewsTests::away);
        add("news4_only_the_owner", StallNewsTests::onlyTheOwner);
        add("news5_file_and_moving", StallNewsTests::file);
    }

    private static void add(String name, Consumer<Market> test) {
        TestList.add(name, scene -> {
            Market market = new Market(scene, 5);
            clear(market);
            try {
                test.accept(market);
                market.rules("at the end");
            } finally {
                clear(market);
                market.end();
            }
        });
    }

    private static MinecraftServer server(Market market) {
        return market.scene.level.getServer();
    }

    private static void clear(Market market) {
        ((java.util.Map<?, ?>) Mods.get(StallNews.of(server(market)), "owners")).clear();
    }

    private static ItemStack of(net.minecraft.world.item.Item item, int count) {
        return new ItemStack(item, count);
    }

    private static Bot customer(Market market) {
        Bot bot = market.scene.bot();
        bot.set(20, of(Items.EMERALD, 64)).set(21, of(Items.EMERALD, 64));
        bot.openStall(market.stall());
        return bot;
    }

    /** Time passes, also for the stall. */
    private static void pass(Market market, int ticks) {
        for (int i = 0; i < ticks; i++) {
            if (market.stall() != null) Mods.call(StallNews.class, "look", market.stall());
            StallNews.tick(server(market));
        }
        for (Bot bot : market.scene.bots) if (bot.online()) bot.read();
    }

    private static void buy(Market market, Bot bot, Row row, int bundles) {
        bot.player().containerMenu.broadcastChanges();
        bot.read();
        same(market.trade(bot, line(market.shop().row(row.id()), bundles)), TradeReason.OK, "a trade");
    }

    private static String text(StallSale sale) {
        return sale.sold() + " sold " + sale.bought() + " bought " + sale.count() + " " + sale.item().getItem() + " " + sale.same() + " " + sale.money().stream().map(one -> one.count() + " " + one.item().getItem()).toList() + " " + sale.customer() + " " + sale.customers() + " " + sale.empty();
    }

    private static String text(StallMessages messages) {
        return messages.away().map(away -> "away " + away.sold() + " " + away.bought() + " " + away.emeralds() + " " + away.empty() + " ").orElse("") + messages.problems().stream().map(one -> one.kind() + " " + one.item().getString()).toList();
    }

    private static StallMessages last(Bot bot) {
        return bot.client.stallNews.isEmpty() ? new StallMessages(0, java.util.Optional.empty(), List.of(), 0) : bot.client.stallNews.getLast();
    }

    private static void seen(Bot bot, int number) {
        bot.packet(StallMessagesSeen.STREAM_CODEC, new StallMessagesSeen(number));
    }

    // ---------------------------------------------------------------- one by one

    private static void sales(Market market) {
        Row bread = market.sell(of(Items.BREAD, 20), 4, of(Items.EMERALD, 3)), apples = market.sell(of(Items.APPLE, 20), 1, of(Items.GOLD_INGOT, 2), of(Items.EMERALD, 1));
        Row bows = market.wish("{'match':'#tradescope:groups/bows'}", of(Items.BOW, 1), 1, List.of(of(Items.EMERALD, 10)), of(Items.EMERALD, 40));
        Bot bot = customer(market);
        pass(market, 20);
        check(market.owner.client.sales.isEmpty() && last(market.owner).isEmpty(), "a message about nothing");
        buy(market, bot, bread, 2);
        pass(market, 10);
        same(text(market.owner.client.sales.getLast()), "2 sold 0 bought 8 minecraft:bread true [6 minecraft:emerald] " + bot.player().getScoreboardName() + " 1 false", "a sale");
        pass(market, 110);
        bot.set(9, of(Items.GOLD_INGOT, 2));
        same(market.trade(bot, line(market.shop().row(apples.id()), 1, 9, 2)), TradeReason.OK, "barter");
        pass(market, 10);
        same(text(market.owner.client.sales.getLast()), "1 sold 0 bought 1 minecraft:apple true [1 minecraft:emerald, 2 minecraft:gold_ingot] " + bot.player().getScoreboardName() + " 1 false", "barter");
        pass(market, 110);
        ItemStack special = InventoryTests.named("Special");
        ItemStack bow = of(Items.BOW, 1);
        bow.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, special.getHoverName());
        bot.set(9, bow);
        same(market.trade(bot, line(market.shop().row(bows.id()), 1, 9, 1)), TradeReason.OK, "a purchase");
        pass(market, 10);
        same(text(market.owner.client.sales.getLast()), "0 sold 1 bought 1 minecraft:bow true [-10 minecraft:emerald] " + bot.player().getScoreboardName() + " 1 false", "a purchase");
        same(market.owner.client.sales.getLast().item().getHoverName().getString(), "Special", "what the customer has really brought, not the example");
        same(market.owner.client.sales.stream().map(StallSale::number).distinct().count(), 3L, "messages");
        same(StallNews.of(server(market)).save(new CompoundTag(), market.scene.level.registryAccess()).getList("owners", 10).size(), 0, "nothing of it is kept");
    }

    /** Many sales in a second are few packets, and all of them one message. */
    private static void together(Market market) {
        Row bread = market.sell(of(Items.BREAD, 64), 1, of(Items.EMERALD, 1)), apples = market.sell(of(Items.APPLE, 9), 1, of(Items.EMERALD, 2));
        Bot one = customer(market), two = customer(market);
        for (int i = 0; i < 20; i++) {
            buy(market, i % 2 == 0 ? one : two, bread, 1);
            pass(market, 1);
        }
        check(market.owner.client.sales.size() <= 3, "packets: " + market.owner.client.sales.size());
        pass(market, 10);
        same(text(market.owner.client.sales.getLast()), "20 sold 0 bought 20 minecraft:bread true [20 minecraft:emerald] " + two.player().getScoreboardName() + " 2 false", "all of them");
        buy(market, one, apples, 1);
        pass(market, 10);
        same(text(market.owner.client.sales.getLast()), "21 sold 0 bought 1 minecraft:apple false [22 minecraft:emerald] " + one.player().getScoreboardName() + " 2 false", "something else");
        same(market.owner.client.sales.stream().map(StallSale::number).distinct().count(), 1L, "messages");
        pass(market, 120);
        int packets = market.owner.client.sales.size();
        pass(market, 200);
        same(market.owner.client.sales.size(), packets, "nothing new, nothing said");
        buy(market, one, apples, 1);
        pass(market, 10);
        same(text(market.owner.client.sales.getLast()), "1 sold 0 bought 1 minecraft:apple true [2 minecraft:emerald] " + one.player().getScoreboardName() + " 1 false", "a new message");
    }

    private static void soldOut(Market market) {
        Row bread = market.sell(of(Items.BREAD, 4), 2, of(Items.EMERALD, 1)), apples = market.sell(of(Items.APPLE, 1), 1, of(Items.EMERALD, 1));
        Row wheat = market.buy(of(Items.WHEAT, 5), List.of(of(Items.EMERALD, 2)), of(Items.EMERALD, 4));
        Bot bot = customer(market);
        buy(market, bot, bread, 1);
        pass(market, 20);
        same(text(last(market.owner)), "[]", "there is still some");
        buy(market, bot, bread, 1);
        pass(market, 10);
        same(market.owner.client.sales.getLast().empty(), true, "the last sale says it");
        same(text(last(market.owner)), "[SOLD_OUT Bread]", "and it stays");
        int number = last(market.owner).number(), packets = market.owner.client.stallNews.size();
        pass(market, 300);
        same(market.owner.client.stallNews.size(), packets, "said once");
        buy(market, bot, apples, 1);
        bot.set(9, of(Items.WHEAT, 10));
        same(market.trade(bot, line(market.shop().row(wheat.id()), 2, 9, 10)), TradeReason.OK, "wheat");
        pass(market, 10);
        same(text(last(market.owner)), "[SOLD_OUT Bread, SOLD_OUT Apple, PAYMENT_GONE Wheat]", "it grows");
        // Clicked away before the last ones had arrived: those stay.
        seen(market.owner, number);
        pass(market, 10);
        same(text(last(market.owner)), "[SOLD_OUT Apple, PAYMENT_GONE Wheat]", "what the player has not seen");
        // Filled up: the entry goes by itself, and the next time it is said again.
        market.owner.openStall(market.stall());
        market.owner.set(9, of(Items.BREAD, 2)).set(10, of(Items.APPLE, 1));
        done(market.owner.stall(Action.FILL, apples.id(), -1, 0), "filling");
        pass(market, 10);
        same(text(last(market.owner)), "[PAYMENT_GONE Wheat]", "apples are there again");
        pass(market, 200);
        done(market.owner.stall(Action.FILL, bread.id(), -1, 0), "filling");
        pass(market, 10);
        buy(market, bot, bread, 1);
        pass(market, 10);
        same(text(last(market.owner)), "[SOLD_OUT Bread, PAYMENT_GONE Wheat]".replace("SOLD_OUT Bread, PAYMENT_GONE Wheat", "PAYMENT_GONE Wheat, SOLD_OUT Bread"), "again, because it was there in between");
        seen(market.owner, last(market.owner).number());
        pass(market, 200);
        same(text(last(market.owner)), "[]", "clicked away");
        done(market.owner.stall(Action.REMOVE, bread.id(), -1, 0), "removing");
        pass(market, 50);
        same(text(last(market.owner)), "[]", "still");
    }

    private static void fullAndHalted(Market market) {
        Row bread = market.sell(of(Items.BREAD, 20), 1, of(Items.EMERALD, 1));
        market.wish("{'match':'minecraft:bow','with':{'enchantments':'flame'}}", of(Items.BOW, 1), 1, List.of(of(Items.EMERALD, 1)), of(Items.EMERALD, 5));
        Mods.call(market.shop(), "setEarnings", new java.util.ArrayList<>(IntStream.range(0, 27).mapToObj(i -> i == 0 ? of(Items.EMERALD, 63) : of(Items.COBBLESTONE, 64)).toList()));
        Bot bot = customer(market);
        pass(market, 10);
        same(text(last(market.owner)), "[]", "one more fits");
        buy(market, bot, bread, 1);
        pass(market, 10);
        same(text(last(market.owner)), "[STALL_FULL ]", "full now");
        market.owner.openStall(market.stall());
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
        pass(market, 10);
        same(text(last(market.owner)), "[]", "there is room again");
        com.drehverschluss.tradescope.config.ServerConfig.STALL_FILTER_LEVELS.set(true);
        Mods.call(market.stall(), "setData", market.stall().look().data().withTier(1));
        pass(market, 10);
        check(text(last(market.owner)).startsWith("[ROW_HALTED "), "the level is too low for the condition: " + text(last(market.owner)));
        int packets = market.owner.client.stallNews.size();
        seen(market.owner, last(market.owner).number());
        pass(market, 200);
        same(text(last(market.owner)) + " " + (market.owner.client.stallNews.size() - packets), "[] 1", "clicked away, not again and again");
        Mods.call(market.stall(), "setData", market.stall().look().data().withTier(5));
        pass(market, 10);
        Mods.call(market.stall(), "setData", market.stall().look().data().withTier(1));
        pass(market, 10);
        check(text(last(market.owner)).startsWith("[ROW_HALTED "), "it worked in between");
        Mods.call(market.stall(), "setData", market.stall().look().data().withTier(5));
    }

    private static void away(Market market) {
        Row bread = market.sell(of(Items.BREAD, 8), 1, of(Items.EMERALD, 12)), apples = market.sell(of(Items.APPLE, 2), 1, of(Items.EMERALD, 1));
        Row wheat = market.buy(of(Items.WHEAT, 5), List.of(of(Items.EMERALD, 2)), of(Items.EMERALD, 4));
        Bot bot = customer(market), owner = market.owner;
        owner.close();
        owner.disconnect();
        for (int i = 0; i < 4; i++) buy(market, bot, bread, 2);
        buy(market, bot, apples, 1);
        bot.set(9, of(Items.WHEAT, 5));
        same(market.trade(bot, line(market.shop().row(wheat.id()), 1, 9, 5)), TradeReason.OK, "wheat");
        pass(market, 300);
        // The server stops and starts in between.
        reload(market);
        owner.join();
        StallNews.joined(owner.player());
        pass(market, 20);
        check(owner.client.sales.isEmpty(), "single sales afterwards");
        same(text(last(owner)), "away 9 1 95 1 [SOLD_OUT Bread]", "all of it at once");
        // Not clicked away: it is there again, and what comes while the owner is there does not count as away.
        buy(market, bot, apples, 1);
        pass(market, 10);
        same(text(last(owner)), "away 9 1 95 1 [SOLD_OUT Bread, SOLD_OUT Apple]", "one more is empty, but not while the owner was away");
        owner.disconnect();
        owner.join();
        StallNews.joined(owner.player());
        pass(market, 20);
        same(text(last(owner)), "away 9 1 95 1 [SOLD_OUT Bread, SOLD_OUT Apple]", "still there after the next login");
        seen(owner, last(owner).number());
        pass(market, 20);
        same(text(last(owner)), "[]", "clicked away");
        owner.disconnect();
        owner.join();
        StallNews.joined(owner.player());
        pass(market, 20);
        check(owner.client.stallNews.isEmpty(), "and gone after the next login as well: " + owner.client.stallNews);
        seen(owner, Integer.MAX_VALUE);
        seen(owner, -5);
    }

    private static void onlyTheOwner(Market market) {
        Row bread = market.sell(of(Items.BREAD, 8), 1, of(Items.EMERALD, 1));
        Bot bot = customer(market), other = market.scene.bot();
        buy(market, bot, bread, 1);
        pass(market, 20);
        check(bot.client.sales.isEmpty() && bot.client.stallNews.isEmpty() && other.client.sales.isEmpty() && other.client.stallNews.isEmpty(), "somebody else is told about it");
        int before = market.owner.client.sales.size();
        Mods.call(StallNews.class, "traded", market.stall(), market.owner.player(), List.of(new com.drehverschluss.tradescope.stall.StallShop.Sale(market.shop().row(bread.id()), 1, null)));
        pass(market, 20);
        same(market.owner.client.sales.size() + " " + text(last(market.owner)), before + " []", "nothing about the own purchase");
        // Somebody else cannot click anything away, and a trade never fails because of all this.
        seen(bot, Integer.MAX_VALUE);
        seen(other, 1);
    }

    private static void reload(Market market) {
        StallNews now = StallNews.of(server(market));
        CompoundTag saved = now.save(new CompoundTag(), market.scene.level.registryAccess());
        StallNews again = (StallNews) Mods.call(StallNews.class, "load", saved, market.scene.level.registryAccess());
        same(again.save(new CompoundTag(), market.scene.level.registryAccess()), saved, "saved, loaded and saved again");
        server(market).overworld().getDataStorage().set("tradescope_stall_news", again);
    }

    private static void file(Market market) {
        Row bread = market.sell(of(Items.BREAD, 1), 1, of(Items.EMERALD, 1));
        Bot bot = customer(market);
        buy(market, bot, bread, 1);
        pass(market, 10);
        reload(market);
        seen(market.owner, last(market.owner).number());
        market.owner.openStall(market.stall());
        done(market.owner.stall(Action.TURN, 0, -1, 0), "turning");
        pass(market, 100);
        same(text(last(market.owner)), "[]", "turned: what was clicked away stays away");
        market.owner.set(9, of(Items.BREAD, 1));
        done(market.owner.stall(Action.FILL, bread.id(), -1, 0), "filling");
        pass(market, 10);
        bot.openStall(market.stall());
        buy(market, bot, bread, 1);
        pass(market, 10);
        same(text(last(market.owner)), "[SOLD_OUT Bread]", "at the turned stall");
        market.owner.openStall(market.stall());
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
        bot.close();
        market.owner.openStall(market.stall());
        done(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down");
        pass(market, 50);
        same(text(last(market.owner)), "[]", "the stall is gone, and so is its message");
        com.drehverschluss.tradescope.stall.Stalls.place(market.scene.level, market.main, net.minecraft.core.Direction.NORTH, com.drehverschluss.tradescope.stall.StallData.NEW);
    }
}
