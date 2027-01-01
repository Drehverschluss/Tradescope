package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.swap.Swaps;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * What two people do with each other, with two real clients and coins: somebody buys at the shop of the other one, who is there and later is not, and who gets the earnings afterwards. One of
 * them loses the connection at every point of a trade. Both want the last piece in the same moment.
 */
final class TogetherWireServer {
    static final BlockPos MAIN = new BlockPos(20, -60, 20);
    /** Where the connection breaks. */
    static final String[] STEPS = {"asked", "window open", "inventories shown", "both have offered", "has agreed", "the other one has agreed", "the second yes", "both agree at once"};
    static final int ROUNDS = 12, INCOME = 3 * 35 + 4 * 35 + 210;
    private static final Script SCRIPT = new Script();
    private static final Item[] KINDS = {Items.EMERALD, Items.DIAMOND, Items.BREAD, Items.NETHER_STAR};
    private static MinecraftServer server;
    private static boolean started;
    private static String before, wrong;
    private static int counted, traded, one, two;

    private TogetherWireServer() {}

    static void tick(MinecraftServer running) {
        server = running;
        if (!started) {
            started = true;
            CoinTests.on(server);
            Wire.write("up", "");
            script();
        }
        if (before != null && both()) {
            counted++;
            if (!before.equals(all()) && wrong == null) wrong = all() + " instead of " + before;
        }
        SCRIPT.run();
    }

    private static ServerPlayer player(String name) {
        return server.getPlayerList().getPlayerByName(name);
    }

    private static boolean both() {
        return player("Dev1") != null && player("Dev2") != null && player("Dev1").tickCount > 20 && player("Dev2").tickCount > 20;
    }

    private static StallShop shop() {
        return server.overworld().getBlockEntity(MAIN) instanceof StallEntity stall ? stall.shop() : null;
    }

    /** Money in bronze and how many there are of each thing, at both players, in the shop and on the ground. */
    private static String all() {
        long money = 0;
        int[] items = new int[KINDS.length];
        for (String name : List.of("Dev1", "Dev2")) {
            ServerPlayer player = player(name);
            money += CoinTests.owned(player);
            for (int i = 0; i < KINDS.length; i++) items[i] += player.getInventory().countItem(KINDS[i]) + (player.containerMenu.getCarried().is(KINDS[i]) ? player.containerMenu.getCarried().getCount() : 0);
        }
        if (shop() != null) {
            money += shop().money();
            for (int i = 0; i < KINDS.length; i++) {
                for (ItemStack stack : shop().earnings()) if (stack.is(KINDS[i])) items[i] += stack.getCount();
                for (StallShop.Row row : shop().rows()) for (ItemStack stack : row.held()) if (stack.is(KINDS[i])) items[i] += stack.getCount();
            }
        }
        for (var entity : server.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(MAIN).inflate(40))) for (int i = 0; i < KINDS.length; i++) if (entity.getItem().is(KINDS[i])) items[i] += entity.getItem().getCount();
        return money + " bronze " + java.util.Arrays.toString(items);
    }

    private static void counted(String what) {
        SCRIPT.act("counted", () -> SCRIPT.check(what + ": " + (wrong == null && before.equals(all()) ? "nothing made or lost, " + before : wrong + ", now " + all()), wrong == null && before.equals(all())));
    }

    private static void shows(String note, String name) {
        SCRIPT.act("same", () -> SCRIPT.same(note + ": " + name + " shows what the server has", Wire.read(note + "_" + name), CoinTests.purse(player(name)) + " " + WireServer.inventory(player(name))));
    }

    private static void wait(String name) {
        SCRIPT.step("wait for " + name, 200_000, () -> {}, () -> Wire.has(name));
    }

    private static void ready(ServerPlayer player) {
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        player.getInventory().clearContent();
        CoinTests.purse(player, 0);
    }

    private static void atTheShop(ServerPlayer player, boolean first) {
        player.teleportTo(player.serverLevel(), MAIN.getX() + (first ? 0.1 : 0.9), -60, MAIN.getZ() - 1.5, 0, 10);
    }

    private static void script() {
        SCRIPT.step("two clients", 240_000, () -> {}, TogetherWireServer::both);
        shop("Dev1");
        wait("bought_online_Dev2");
        counted("bought while the owner is there");
        SCRIPT.act("earnings", () -> SCRIPT.same("the income so far", shop().income(), 105L));
        shows("bought_online", "Dev2");
        wait("saw_online_Dev1");
        SCRIPT.act("go", () -> { before = null; Wire.write("offline", ""); });
        SCRIPT.step("the owner is gone", 60_000, () -> {}, () -> player("Dev1") == null);
        SCRIPT.act("alone", () -> Wire.write("without_the_owner", ""));
        wait("bought_offline_Dev2");
        SCRIPT.act("earnings", () -> {
            SCRIPT.same("the income while the owner is away", shop().income(), (long) INCOME);
            SCRIPT.check("the owner is still away", player("Dev1") == null);
            SCRIPT.same("goods left", shop().rows().get(0).count() + " " + shop().rows().get(1).count(), "57 9");
            Wire.write("owner_back", "");
        });
        wait("collected_Dev1");
        SCRIPT.act("collected", () -> {
            SCRIPT.same("everything is collected", shop().income() + " " + CoinTests.purse(player("Dev1")), "0 " + INCOME);
            before = "5000 bronze [0, 10, 64, 0]";
            wrong = null;
        });
        counted("a shop without its owner, and the earnings afterwards");
        shows("collected", "Dev1");

        SCRIPT.act("two players", () -> { players(); Wire.write("trade", ""); });
        wait("trade_end_Dev1");
        wait("trade_end_Dev2");
        counted("a trade with coins");
        SCRIPT.act("traded", () -> SCRIPT.same("both have what they have agreed to", state(), "traded"));
        for (String name : List.of("Dev1", "Dev2")) shows("trade_end", name);
        for (int side = 0; side < 2; side++) for (int step = 0; step < STEPS.length; step++) broken(side, step);
        SCRIPT.act("how often", () -> TestMod.LOG.info("[INFO] the connection broke {} times, {} of the trades were settled before that", 2 * STEPS.length, traded));

        for (int round = 0; round < ROUNDS; round++) lastPiece(round);
        SCRIPT.act("who", () -> TestMod.LOG.info("[INFO] the last piece went to Dev1 {} times and to Dev2 {} times", one, two));
        SCRIPT.act("end", () -> { Wire.write("done", ""); TestMod.LOG.info("[RESULT] server with two clients, everything between two people: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures); });
        SCRIPT.pause(60);
        SCRIPT.act("stop", () -> Runtime.getRuntime().halt(SCRIPT.failures == 0 ? 0 : 1));
    }

    private static void shop(String owner) {
        SCRIPT.act("a shop", () -> {
            StallTests.floor(server.overworld(), MAIN);
            Stalls.place(server.overworld(), MAIN, Direction.NORTH, StallData.NEW.withTier(5).withOwner(player(owner).getGameProfile()).withKeeper(StallData.Keeper.OWNER));
            Mods.call(shop(), "add", false, new ItemStack(Items.BREAD), 1, List.of(), 35L, List.of(new ItemStack(Items.BREAD, 64)), null);
            Mods.call(shop(), "add", false, new ItemStack(Items.DIAMOND), 1, List.of(), 210L, List.of(new ItemStack(Items.DIAMOND, 10)), null);
            for (String name : List.of("Dev1", "Dev2")) {
                ready(player(name));
                atTheShop(player(name), name.equals("Dev1"));
            }
            CoinTests.purse(player("Dev2"), 5000);
            before = all();
            wrong = null;
        });
        SCRIPT.pause(40);
        SCRIPT.act("go", () -> Wire.write("shop", ""));
    }

    // ---------------------------------------------------------------- a trade that breaks

    private static void players() {
        ServerPlayer a = player("Dev1"), b = player("Dev2");
        ready(a);
        ready(b);
        a.teleportTo(a.serverLevel(), 0.5, -60, 0.5, 0, 0);
        b.teleportTo(a.serverLevel(), 0.5, -60, 2.5, 180, 0);
        a.getInventory().setItem(9, new ItemStack(Items.EMERALD, 60));
        CoinTests.purse(a, 700);
        b.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 20));
        CoinTests.purse(b, 2000);
        before = all();
        wrong = null;
    }

    private static String state() {
        ServerPlayer a = player("Dev1"), b = player("Dev2");
        String now = a.getInventory().countItem(Items.EMERALD) + " " + CoinTests.purse(a) + " " + b.getInventory().countItem(Items.EMERALD) + " " + CoinTests.purse(b);
        return now.equals("60 700 0 2000") ? "as before" : now.equals("55 1900 5 800") ? "traded" : now;
    }

    private static void broken(int side, int step) {
        String name = "broken_" + side + "_" + step, who = side == 0 ? "Dev1" : "Dev2", what = "connection of " + who + " lost, " + STEPS[step];
        SCRIPT.act("place", () -> { Swaps.clear(); players(); });
        SCRIPT.pause(20);
        SCRIPT.act("go", () -> Wire.write(name, ""));
        SCRIPT.step(what, 120_000, () -> {}, () -> player(who) == null);
        SCRIPT.act("gone", () -> Wire.write(name + "_gone", ""));
        wait(name + "_end_Dev1");
        wait(name + "_end_Dev2");
        SCRIPT.step("both are back", 60_000, () -> {}, TogetherWireServer::both);
        SCRIPT.act("all or nothing", () -> {
            String state = state();
            if (state.equals("traded")) traded++;
            SCRIPT.check(what + ": " + state, state.equals("as before") || step >= 6 && state.equals("traded"));
            SCRIPT.check(what + ": the trade is over", ((Map<?, ?>) Mods.get(Swaps.class, "RUNNING")).isEmpty());
        });
        counted(what);
        for (String one : List.of("Dev1", "Dev2")) shows(name + "_end", one);
        SCRIPT.act("next", () -> Wire.write(name + "_counted", ""));
    }

    // ---------------------------------------------------------------- the last piece

    /** The shop belongs to somebody who has never been here. */
    private static void lastPiece(int round) {
        String name = "last_" + round;
        SCRIPT.act("one piece", () -> {
            for (StallShop.Row row : shop() == null ? List.<StallShop.Row>of() : List.copyOf(shop().rows())) Mods.call(shop(), "hold", row, List.of());
            for (StallShop.Row row : List.copyOf(shop().rows())) Mods.call(shop(), "remove", row);
            Mods.call(shop(), "takeAll");
            if (round == 0) {
                StallEntity stall = (StallEntity) server.overworld().getBlockEntity(MAIN);
                stall.setData(stall.look().data().withOwner(new GameProfile(UUIDUtil.createOfflinePlayerUUID("Alex"), "Alex")));
            }
            Mods.call(shop(), "add", false, new ItemStack(Items.NETHER_STAR), 1, List.of(), 500L, List.of(new ItemStack(Items.NETHER_STAR)), null);
            for (String who : List.of("Dev1", "Dev2")) {
                ready(player(who));
                atTheShop(player(who), who.equals("Dev1"));
                CoinTests.purse(player(who), 900);
            }
            before = all();
            wrong = null;
        });
        SCRIPT.pause(20);
        SCRIPT.act("go", () -> Wire.write(name, ""));
        wait(name + "_end_Dev1");
        wait(name + "_end_Dev2");
        SCRIPT.act("one of them", () -> {
            int a = player("Dev1").getInventory().countItem(Items.NETHER_STAR), b = player("Dev2").getInventory().countItem(Items.NETHER_STAR);
            one += a;
            two += b;
            SCRIPT.check("the last piece, round " + round + ": " + a + " and " + b + ", paid " + shop().income(), a + b == 1 && shop().income() == 500 && CoinTests.purse(player("Dev1")) == 900 - 500L * a && CoinTests.purse(player("Dev2")) == 900 - 500L * b);
        });
        counted("the last piece");
        for (String who : List.of("Dev1", "Dev2")) shows(name + "_end", who);
        SCRIPT.act("next", () -> Wire.write(name + "_counted", ""));
    }
}
