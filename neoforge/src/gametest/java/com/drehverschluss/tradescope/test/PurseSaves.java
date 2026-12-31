package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;

/**
 * Somebody trades with coins, takes them out of the purse and puts them back, on a server that dies in the middle of it again and again, see testSaves in neoforge/build.gradle,
 * -Ptradescope.only=purse. After every start purse, coins, goods and the pieces that count for the limit have to fit together.
 */
final class PurseSaves {
    private static final int WHEAT = 20 * 64, MONEY = 10_000;
    private static int tick, checks, failures;

    private PurseSaves() {}

    static void tick(MinecraftServer server) {
        if (++tick != 40) return;
        ServerLevel level = server.overworld();
        BlockPos place = new BlockPos(8, -60, 8);
        Path marker = Path.of("begun.txt");
        boolean first = !Files.exists(marker);
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES)) one.set(Extra.ON);
        ServerConfig.SELL_PER_DAY.set(1000.0);
        ServerConfig.BUY_PER_DAY.set(1000.0);
        com.drehverschluss.tradescope.limit.TradeDay.tick(server); // the limits are only on since this very tick
        boolean trades = CoinTests.flips(server);
        Bot bot = new Bot(level, "Saver", place.getBottomCenter(), true);
        if (first) {
            bot.player().getInventory().clearContent();
            for (int i = 0; i < 20; i++) bot.set(i, new ItemStack(Items.WHEAT, 64));
            CoinTests.purse(bot.player(), MONEY);
            LimitTests.bought(bot);
            server.saveEverything(true, true, true); // the day as well: a world that was never saved has none after a crash
            try {
                Files.writeString(marker, "");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        check(bot, "after the start");
        TestMod.LOG.info("[INFO] purse {} bronze, {} wheat, {} bread", CoinTests.purse(bot.player()), bot.player().getInventory().countItem(Items.WHEAT), bot.player().getInventory().countItem(Items.BREAD));
        if (!trades) {
            TestMod.LOG.info("[RESULT] purse with emeralds: {} checks, {} failures", checks, failures);
            Runtime.getRuntime().halt(0);
        }
        level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(place).inflate(20)).forEach(Villager::discard);
        Villager villager = EntityType.VILLAGER.create(level);
        villager.setVillagerData(new VillagerData(VillagerType.PLAINS, BuiltInRegistries.VILLAGER_PROFESSION.get(ResourceLocation.parse("minecraft:farmer")), 1));
        villager.setNoAi(true);
        villager.moveTo(place.getX() + 0.5, place.getY(), place.getZ() + 2.5);
        villager.setOffers(Deals.of(Deals.offer(new ItemCost(Items.WHEAT, 20), null, new ItemStack(Items.EMERALD), 1000, 0), Deals.offer(new ItemCost(Items.EMERALD, 1), null, new ItemStack(Items.BREAD, 5), 1000, 0)));
        level.addFreshEntity(villager);
        bot.open(villager);
        bot.read();
        int wait = ThreadLocalRandom.current().nextInt(first ? 300 : 900);
        Thread killer = new Thread(() -> {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                // then at once
            }
            TestMod.LOG.info("[RESULT] purse: {} checks, {} failures", checks, failures);
            Runtime.getRuntime().halt(0);
        });
        killer.start();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int round = 0; round < 1_000_000; round++) {
            villager.restock();
            int slot = java.util.stream.IntStream.range(0, 36).filter(i -> bot.item(i).is(Items.WHEAT)).findFirst().orElse(-1), pieces = 2 + 2 * random.nextInt(10);
            TradeReason reason = TradeReason.OK;
            switch (random.nextInt(5)) {
                case 0 -> { if (slot >= 0 && bot.item(slot).getCount() >= pieces) reason = bot.trade(CoinTests.pieces(bot, 0, pieces, Deals.use(bot, slot, pieces))); }
                case 1 -> { if (bot.player().getInventory().countItem(Items.BREAD) < 300) reason = bot.trade(CoinTests.pieces(bot, 1, 1 + random.nextInt(9))); } // a loaf is 2 bronze
                case 2 -> CoinTests.request(bot, PurseRequest.take(List.of(new Chosen(CoinTests.coin(Coins.SILVER), random.nextInt(5)), new Chosen(CoinTests.coin(Coins.BRONZE), random.nextInt(20)), new Chosen(CoinTests.coin(Coins.GOLD), random.nextInt(2)))));
                case 3 -> CoinTests.request(bot, PurseRequest.storeAll());
                default -> server.getPlayerList().saveAll();
            }
            if (!reason.ok()) {
                failures++;
                TestMod.LOG.error("[FAIL] trade: {}", reason);
            }
            check(bot, "round " + round);
            bot.read();
        }
    }

    /** Nothing is free and nothing is lost: 2 wheat are a bronze, a loaf is 2. */
    private static void check(Bot bot, String what) {
        checks++;
        int wheat = bot.player().getInventory().countItem(Items.WHEAT), bread = bot.player().getInventory().countItem(Items.BREAD);
        long money = CoinTests.owned(bot.player()), expected = MONEY + (WHEAT - wheat) / 2 - 2L * bread;
        long[] counted = new long[2];
        LimitTests.bought(bot).all(false).values().forEach(goods -> {
            counted[0] += goods.getOrDefault("s|minecraft:wheat", 0L);
            counted[1] += goods.getOrDefault("b|minecraft:bread", 0L);
        });
        if (money == expected && counted[0] == WHEAT - wheat && counted[1] == bread) return;
        failures++;
        TestMod.LOG.error("[FAIL] {}: {} bronze instead of {}, {} wheat sold and {} counted, {} loaves and {} counted", what, money, expected, WHEAT - wheat, counted[0], bread, counted[1]);
    }
}
