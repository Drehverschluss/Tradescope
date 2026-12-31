package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Money at a shop and between two players, on a server that dies in the middle of it again and again, see testSaves in neoforge/build.gradle, -Ptradescope.only=money. With every
 * amount of money a thing goes the same way in the same moment: 4 bronze and a stick for bread, 10 bronze and a gold ingot for wheat. So whatever file is older after a crash, in
 * each of them money and things still have to fit together. That is what "as safe as the items" means.
 */
final class MoneySaves {
    private static final int STICKS = 1500, INGOTS = 600, DIAMONDS = 300;
    private static final long MONEY = 100_000;
    private static final BlockPos MAIN = new BlockPos(8, -60, 8);
    private static int tick, checks, failures;
    private static final int[] DONE = new int[6];

    private MoneySaves() {}

    private static StallEntity stall(ServerLevel level) {
        return level.getBlockEntity(MAIN) instanceof StallEntity stall ? stall : null;
    }

    private static int count(Bot bot, Item item) {
        return bot.player().getInventory().countItem(item);
    }

    private static int count(List<ItemStack> stacks, Item item) {
        return stacks.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    static void tick(MinecraftServer server) {
        if (++tick != 40) return;
        ServerLevel level = server.overworld();
        boolean trades = CoinTests.flips(server);
        Path marker = Path.of("begun.txt");
        boolean first = !Files.exists(marker);
        BlockPos front = MAIN.relative(Direction.NORTH, 2);
        Bot owner = new Bot(level, "Owner", front.getBottomCenter(), true), customer = new Bot(level, "Customer", front.east().getBottomCenter(), true);
        if (first) {
            StallTests.floor(level, MAIN);
            Stalls.place(level, MAIN, Direction.NORTH, StallData.NEW.withTier(5).withOwner(owner.player().getGameProfile()).withKeeper(StallData.Keeper.OWNER));
            StallShop shop = stall(level).shop();
            Mods.call(shop, "add", false, new ItemStack(Items.BREAD), 1, List.of(), 4L, List.of(new ItemStack(Items.BREAD, 64)), null);
            Mods.call(shop, "add", false, new ItemStack(Items.APPLE), 1, List.of(new ItemStack(Items.STICK)), 0L, List.of(new ItemStack(Items.APPLE, 64)), null);
            Mods.call(shop, "add", true, new ItemStack(Items.WHEAT), 1, List.of(), 10L, List.of(), null);
            Mods.call(shop, "add", true, new ItemStack(Items.FEATHER), 1, List.of(new ItemStack(Items.GOLD_INGOT)), 0L, List.of(), null);
            for (Bot bot : new Bot[] {owner, customer}) {
                bot.player().getInventory().clearContent();
                CoinTests.purse(bot.player(), MONEY);
            }
            fill(customer, 0, Items.STICK, STICKS);
            fill(owner, 0, Items.GOLD_INGOT, INGOTS);
            fill(owner, 12, Items.DIAMOND, DIAMONDS);
            server.saveEverything(true, true, true);
            try {
                Files.writeString(marker, "");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        check(level, owner, customer, "after the start");
        int diamonds = count(owner, Items.DIAMOND) + count(customer, Items.DIAMOND);
        TestMod.LOG.info("[INFO] money: owner {}, customer {}, shop {} and {} paid in; {} diamonds in both files instead of {}", CoinTests.owned(owner.player()), CoinTests.owned(customer.player()), stall(level).shop().income(), stall(level).shop().money() - stall(level).shop().income(), diamonds, DIAMONDS);
        if (!trades) {
            TestMod.LOG.info("[RESULT] money with emeralds: {} checks, {} failures", checks, failures);
            Runtime.getRuntime().halt(0);
        }
        int wait = ThreadLocalRandom.current().nextInt(first ? 400 : 1200);
        Thread killer = new Thread(() -> {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                // then at once
            }
            TestMod.LOG.info("[RESULT] money: {} checks, {} failures; bought {}, sold {}, collected {}, paid in {}, taken out {}, between players {}", checks, failures, DONE[0], DONE[1], DONE[2], DONE[3], DONE[4], DONE[5]);
            Runtime.getRuntime().halt(0);
        });
        killer.start();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int round = 0; round < 1_000_000; round++) {
            supply(level, owner, customer);
            int what = random.nextInt(8);
            StallShop shop = stall(level).shop();
            List<Row> rows = shop.rows();
            if (what < 4) {
                if (!(customer.player().containerMenu instanceof com.drehverschluss.tradescope.stall.StallMenu)) customer.openStall(stall(level));
                customer.player().containerMenu.broadcastChanges();
                int slot = slot(customer, what < 2 ? Items.STICK : Items.WHEAT), other = slot(customer, Items.FEATHER);
                int n = 1 + random.nextInt(4);
                if (what < 2 && slot >= 0 && customer.item(slot).getCount() >= n && rows.get(0).uses() >= n) done(0, customer.stallTrade(Market.line(rows.get(0), n), Market.line(rows.get(1), n, slot, n)));
                else if (what > 1 && rows.get(2).uses() >= n) done(1, customer.stallTrade(Market.line(rows.get(2), n, slot, n), Market.line(rows.get(3), n, other, n)));
            } else if (what < 7) {
                if (!(owner.player().containerMenu instanceof com.drehverschluss.tradescope.stall.OwnStallMenu)) owner.openStall(stall(level));
                if (what == 4) {
                    refused(owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
                    DONE[2]++;
                } else if (what == 5) {
                    int slot = slot(owner, Items.GOLD_INGOT), n = 1 + random.nextInt(5);
                    if (slot < 0 || owner.item(slot).getCount() < n || rows.get(3).count() + n > 64) continue;
                    refused(owner.stallPay(true, rows.get(2).id(), 10L * n), "paying in");
                    refused(owner.stall(Action.FILL, rows.get(3).id(), slot, n), "paying in ingots");
                    DONE[3]++;
                } else {
                    refused(owner.stallPay(false, rows.get(2).id(), 0), "taking out");
                    refused(owner.stall(Action.TAKE_OUT, rows.get(3).id(), -1, 0), "taking out ingots");
                    DONE[4]++;
                }
            } else if (random.nextInt(3) == 0) between(owner, customer, random.nextBoolean());
            if (random.nextInt(4) == 0) server.saveEverything(true, random.nextBoolean(), true);
            else if (random.nextInt(3) == 0) server.getPlayerList().saveAll();
            check(level, owner, customer, "round " + round);
        }
    }

    /** A diamond for 100 bronze, in the one or in the other direction. */
    private static void between(Bot owner, Bot customer, boolean back) {
        Bot seller = back ? customer : owner, buyer = back ? owner : customer;
        int slot = slot(seller, Items.DIAMOND);
        if (slot < 0) return;
        com.drehverschluss.tradescope.swap.Swaps.clear();
        for (Bot bot : new Bot[] {owner, customer}) {
            bot.close();
            bot.settings(true, true);
        }
        seller.ask(buyer);
        buyer.ask(seller);
        seller.offer(slot, 1);
        buyer.offerMoney(100);
        for (int i = 0; i < SwapTests.QUIET; i++) com.drehverschluss.tradescope.swap.Swaps.tick();
        seller.confirm();
        buyer.confirm();
        if (SwapTests.traded(seller)) DONE[5]++;
        seller.leave();
    }

    private static void fill(Bot bot, int from, Item item, int count) {
        for (int slot = from; count > 0; slot++, count -= 64) bot.set(slot, new ItemStack(item, Math.min(64, count)));
    }

    /** Goods come out of nothing here, only what goes together with money is counted. */
    private static void supply(ServerLevel level, Bot owner, Bot customer) {
        StallShop shop = stall(level).shop();
        for (int i = 0; i < 2; i++) if (shop.rows().get(i).count() < 10) Mods.call(shop, "hold", shop.rows().get(i), List.of(new ItemStack(i == 0 ? Items.BREAD : Items.APPLE, 64)));
        customer.set(34, new ItemStack(Items.WHEAT, 64)).set(35, new ItemStack(Items.FEATHER, 64));
        for (Bot bot : new Bot[] {owner, customer}) for (int i = 0; i < 36; i++) if (bot.item(i).is(Items.BREAD) || bot.item(i).is(Items.APPLE) || bot == owner && (bot.item(i).is(Items.WHEAT) || bot.item(i).is(Items.FEATHER))) bot.set(i, ItemStack.EMPTY);
    }

    private static int slot(Bot bot, Item item) {
        for (int i = 0; i < 36; i++) if (bot.item(i).is(item)) return i;
        return -1;
    }

    private static void done(int what, TradeReason reason) {
        if (reason.ok()) DONE[what]++;
        else if (reason != TradeReason.STALL_FULL) fail("a trade was refused: " + reason);
    }

    private static void refused(Object problem, String what) {
        if (problem != null) fail(what + ": " + problem);
    }

    private static void fail(String what) {
        failures++;
        if (failures < 20) TestMod.LOG.error("[FAIL] {}", what);
    }

    private static void same(String what, long money, long expected) {
        checks++;
        if (money != expected) fail(what + ": " + money + " bronze instead of " + expected);
    }

    /** Every file for itself. */
    private static void check(ServerLevel level, Bot owner, Bot customer, String when) {
        StallShop shop = stall(level).shop();
        same(when + ", the customer", CoinTests.owned(customer.player()), MONEY - 4L * (STICKS - count(customer, Items.STICK)) + 10L * count(customer, Items.GOLD_INGOT) - 100L * count(customer, Items.DIAMOND));
        same(when + ", the owner", CoinTests.owned(owner.player()), MONEY + 4L * count(owner, Items.STICK) - 10L * (INGOTS - count(owner, Items.GOLD_INGOT)) + 100L * (DIAMONDS - count(owner, Items.DIAMOND)));
        same(when + ", the earnings", shop.income(), 4L * count(shop.earnings(), Items.STICK));
        same(when + ", what is paid in", shop.rows().get(2).paid(), 10L * shop.rows().get(3).count());
    }
}
