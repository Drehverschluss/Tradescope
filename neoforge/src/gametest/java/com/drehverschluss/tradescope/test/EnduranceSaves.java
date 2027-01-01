package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.swap.Swaps;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * A server that runs for hours with 100 shops, 40 of them with a villager, 30 villagers outside and 20 players who never stop: testSaves with -Ptradescope.only=endurance and MINUTES in the
 * environment. Every five minutes it says how much memory is really in use and how long a tick takes. All players leave and come back then, so whatever stays behind for each of them adds up.
 */
final class EnduranceSaves {
    private static final int SHOPS = 100, STAFF = 40, PLAYERS = 20, REPORT = 6000;
    private static final int TICKS = Integer.parseInt(java.util.Objects.requireNonNullElse(System.getenv("MINUTES"), "120")) * 1200;
    private static final Random RANDOM = new Random(12);
    private static final List<Bot> BOTS = new ArrayList<>();
    private static final List<Villager> OUTSIDE = new ArrayList<>();
    private static final Map<String, Integer> DONE = new TreeMap<>();
    private static int tick, reports, failures;
    private static long spent, longest, first;

    private EnduranceSaves() {}

    private static BlockPos main(int index) {
        return new BlockPos(8 + index % 10 * 14, -60, 8 + index / 10 * 14);
    }

    static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        tick++;
        if (tick == 1) for (int x = -2; x <= 12; x++) for (int z = -2; z <= 12; z++) level.setChunkForced(x, z, true);
        if (tick == 100) build(level);
        if (tick <= 200) return;
        spent += server.getAverageTickTimeNanos();
        longest = Math.max(longest, server.getAverageTickTimeNanos());
        for (Bot bot : BOTS) if (RANDOM.nextInt(4) == 0) try {
            act(level, bot);
        } catch (RuntimeException e) {
            if (failures++ < 20) TestMod.LOG.error("[FAIL] endurance, tick {}", tick, e);
            if (bot.online()) bot.close();
        }
        for (Bot bot : BOTS) bot.read();
        if (tick % 20 == 0) for (int i = STAFF; i < SHOPS; i++) refill(level, i);
        if (tick % REPORT == 0) report(server, level);
        if (tick >= TICKS) {
            TestMod.LOG.info("[RESULT] endurance: {} ticks, {} failures", tick, failures);
            server.halt(false);
        }
    }

    private static void report(MinecraftServer server, ServerLevel level) {
        int players = BOTS.size();
        for (Bot bot : BOTS) if (bot.online()) bot.disconnect();
        BOTS.clear();
        for (int i = 0; i < 3; i++) System.gc();
        Runtime runtime = Runtime.getRuntime();
        long used = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024;
        if (reports++ == 0) first = used;
        TestMod.LOG.info("[INFO] endurance: {} min, {} MB in use (first {}), {} ms for a tick on average, {} at most, {} players, entities {}, {}", tick / 1200, used, first, Math.round(spent / (double) REPORT / 10_000) / 100.0, Math.round(longest / 10_000.0) / 100.0, players,
            level.getEntities().getAll().spliterator().estimateSize(), DONE);
        spent = longest = 0;
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(-60, -64, -60, 260, 100, 260), one -> one instanceof net.minecraft.world.entity.item.ItemEntity || one instanceof net.minecraft.world.entity.ExperienceOrb).forEach(net.minecraft.world.entity.Entity::discard);
        players(level);
    }

    private static void players(ServerLevel level) {
        for (int i = 0; i < PLAYERS; i++) {
            Bot bot = new Bot(level, "Runner" + i, Vec3.atBottomCenterOf(main(i * 5).north(2)));
            bot.player().setInvulnerable(true);
            bot.settings(true, RANDOM.nextBoolean());
            BOTS.add(bot);
        }
    }

    private static void build(ServerLevel level) {
        ServerConfig.LOG_TRADES.set(false);
        ServerConfig.CURRENCY.set(ServerConfig.Money.AUTOMATIC);
        CoinTests.preset(ServerConfig.Preset.RPG);
        CoinTests.restart(level.getServer());
        Bot owner = new Bot(level, "Owner", Vec3.atBottomCenterOf(main(0).north(2)));
        List<VillagerProfession> jobs = BuiltInRegistries.VILLAGER_PROFESSION.stream().filter(job -> job != VillagerProfession.NONE && job != VillagerProfession.NITWIT).toList();
        for (int i = 0; i < SHOPS; i++) {
            Stalls.place(level, main(i), Direction.NORTH, StallData.NEW.withTier(1 + i % 5).withOwner(owner.player().getGameProfile()).withKeeper(i < STAFF ? StallData.Keeper.NOBODY : StallData.Keeper.OWNER));
            StallEntity stall = (StallEntity) level.getBlockEntity(main(i));
            if (i < STAFF + 30) {
                Villager villager = EntityType.VILLAGER.create(level);
                villager.setVillagerData(new VillagerData(VillagerType.PLAINS, jobs.get(i % jobs.size()), 1 + i % 5));
                villager.setVillagerXp(VillagerData.getMinXpPerLevel(1 + i % 5) + 1);
                villager.getOffers();
                villager.setNoAi(i >= STAFF);
                villager.moveTo(Vec3.atBottomCenterOf(main(i).east(3)));
                level.addFreshEntity(villager);
                if (i < STAFF) {
                    owner.openStall(stall);
                    Market.done(owner.stall(Action.TAKE_IN, villager.getId(), -1, 0), "taking in");
                    owner.close();
                } else OUTSIDE.add(villager);
            }
            if (i >= STAFF) {
                Mods.call(stall.shop(), "add", false, new ItemStack(Items.BREAD), 1 + i % 3, List.of(), 5L + i, List.of(new ItemStack(Items.BREAD, 64)), null);
                Mods.call(stall.shop(), "add", false, new ItemStack(Items.DIAMOND), 1, List.of(new ItemStack(Items.WHEAT, 2)), 0L, List.of(new ItemStack(Items.DIAMOND, 64)), null);
            }
        }
        owner.disconnect();
        players(level);
        TestMod.LOG.info("[INFO] endurance: {} shops, {} with a villager, {} villagers outside, {} minutes", SHOPS, STAFF, OUTSIDE.size(), TICKS / 1200);
    }

    private static void refill(ServerLevel level, int index) {
        if (!(level.getBlockEntity(main(index)) instanceof StallEntity stall)) throw new IllegalStateException("shop " + index + " is gone");
        StallShop shop = stall.shop();
        for (StallShop.Row row : List.copyOf(shop.rows())) if (row.held().isEmpty()) Mods.call(shop, "hold", row, List.of(row.item().copyWithCount(64)));
        if (shop.income() > 5000 || shop.earnings().size() > 10) Mods.call(shop, "takeAll");
        if (shop.rows().isEmpty()) {
            Mods.call(shop, "add", false, new ItemStack(Items.BREAD), 1, List.of(), 5L + index, List.of(new ItemStack(Items.BREAD, 64)), null);
            Mods.call(shop, "add", false, new ItemStack(Items.DIAMOND), 1, List.of(new ItemStack(Items.WHEAT, 2)), 0L, List.of(new ItemStack(Items.DIAMOND, 64)), null);
        }
    }

    private static void note(String what) {
        DONE.merge(what, 1, Integer::sum);
    }

    private static void act(ServerLevel level, Bot bot) {
        if (!bot.online()) return;
        var menu = bot.player().containerMenu;
        if (bot.swapId() >= 0) {
            switch (RANDOM.nextInt(5)) {
                case 0 -> bot.offer(9, 1 + RANDOM.nextInt(5));
                case 1 -> bot.offerMoney(RANDOM.nextInt(200));
                case 2, 3 -> { bot.confirm(); note("swap confirmed"); }
                default -> { if (RANDOM.nextInt(6) == 0) bot.leave(); else bot.say("hello " + tick); }
            }
            return;
        }
        if (menu == bot.player().inventoryMenu) {
            bot.player().getInventory().clearContent();
            bot.set(9, new ItemStack(Items.WHEAT, 64)).set(10, new ItemStack(Items.EMERALD, 64));
            CoinTests.purse(bot.player(), 5000);
            int what = RANDOM.nextInt(10);
            if (what < 6) {
                bot.openStall((StallEntity) level.getBlockEntity(main(RANDOM.nextInt(SHOPS))));
                note("shop opened");
            } else if (what < 9) {
                Villager villager = OUTSIDE.get(RANDOM.nextInt(OUTSIDE.size()));
                bot.player().teleportTo(level, villager.getX(), villager.getY(), villager.getZ() - 1.5, 0, 0);
                if (bot.open(villager)) note("trader opened");
            } else {
                Bot other = BOTS.get(RANDOM.nextInt(BOTS.size()));
                if (other == bot || !other.online() || other.player().containerMenu != other.player().inventoryMenu || other.swapId() >= 0) return;
                bot.player().teleportTo(level, other.player().getX(), other.player().getY(), other.player().getZ() + 1.5, 180, 0);
                bot.ask(other);
                Swaps.clicked(other.player(), bot.player());
                if (bot.swapId() >= 0) note("swap opened");
            }
            return;
        }
        if (RANDOM.nextInt(4) == 0) {
            bot.close();
            return;
        }
        if (menu instanceof com.drehverschluss.tradescope.stall.StallMenu && bot.client.goods != null && !bot.client.goods.rows().isEmpty()) {
            var row = bot.client.goods.rows().get(RANDOM.nextInt(bot.client.goods.rows().size()));
            note("shop " + (bot.stallTrade(Market.line(row.mark(), 1 + RANDOM.nextInt(3), row.money() > 0 ? new int[0] : new int[] {9, 2})) == TradeReason.OK ? "traded" : "refused"));
        } else if (menu instanceof net.minecraft.world.inventory.MerchantMenu && !bot.offers().isEmpty()) {
            var line = Deals.picked(bot, RANDOM.nextInt(bot.offers().size()), 1, new int[41]);
            if (line != null) note("trader " + (bot.trade(line) == TradeReason.OK ? "traded" : "refused"));
        }
    }
}
