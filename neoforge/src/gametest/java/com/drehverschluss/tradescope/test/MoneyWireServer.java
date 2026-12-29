package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Stalls;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** A dedicated server with two real clients and money: first they trade with each other, then one buys and sells at the shop of the other. Counts everything in every single tick. */
final class MoneyWireServer {
    static final BlockPos MAIN = new BlockPos(20, -60, 20);
    private static final Script SCRIPT = new Script();
    private static final Item[] KINDS = {Items.EMERALD, Items.DIAMOND, Items.BREAD, Items.BOW};
    private static MinecraftServer server;
    private static boolean started;
    private static String before, wrong;
    private static int counted;

    private MoneyWireServer() {}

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

    /** Money in bronze, and how many there are of each thing. */
    private static int atMouse(ServerPlayer player, Item kind) {
        ItemStack held = player.containerMenu.getCarried();
        return held.is(kind) ? held.getCount() : 0;
    }

    private static String all() {
        long money = 0;
        int[] items = new int[KINDS.length];
        for (String name : List.of("Dev1", "Dev2")) {
            money += CoinTests.owned(player(name));
            for (int i = 0; i < KINDS.length; i++) items[i] += player(name).getInventory().countItem(KINDS[i]) + atMouse(player(name), KINDS[i]);
        }
        if (shop() != null) {
            money += shop().money();
            for (int i = 0; i < KINDS.length; i++) {
                Item kind = KINDS[i];
                for (ItemStack stack : shop().earnings()) if (stack.is(kind)) items[i] += stack.getCount();
                for (StallShop.Row row : shop().rows()) for (ItemStack stack : row.held()) if (stack.is(kind)) items[i] += stack.getCount();
            }
        }
        return money + " bronze " + java.util.Arrays.toString(items);
    }

    private static void both(BiConsumer<ServerPlayer, Boolean> action) {
        action.accept(player("Dev1"), true);
        action.accept(player("Dev2"), false);
    }

    private static void counted(String what, int ticks) {
        SCRIPT.act("counted", () -> SCRIPT.check(what + ": counted in " + counted + " ticks, " + (wrong == null ? "nothing made or lost: " + before : wrong), wrong == null && counted > ticks));
        for (String name : List.of("Dev1", "Dev2")) {
            SCRIPT.step(name + " says what it shows", 60_000, () -> {}, () -> Wire.has(what + "_shows_" + name));
            SCRIPT.act("same", () -> SCRIPT.same(what + ": " + name + " shows what the server has", Wire.read(what + "_shows_" + name), CoinTests.purse(player(name)) + " " + WireServer.inventory(player(name))));
        }
    }

    private static void script() {
        SCRIPT.step("two clients", 240_000, () -> {}, MoneyWireServer::both);
        SCRIPT.act("things", () -> both((player, first) -> {
            player.setGameMode(GameType.SURVIVAL);
            player.setInvulnerable(true);
            player.teleportTo(player.serverLevel(), 0.5, -60, first ? 0.5 : 2.5, first ? 0 : 180, 0);
            player.getInventory().clearContent();
            player.getInventory().setItem(9, new ItemStack(first ? Items.EMERALD : Items.DIAMOND, 60));
            if (!first) player.getInventory().setItem(10, CoinTests.coins(Coins.GOLD, 20));
            CoinTests.purse(player, first ? 700 : 1300);
        }));
        SCRIPT.pause(40); // both clients have to stand there before one of them clicks on the other
        SCRIPT.act("go", () -> { before = all(); Wire.write("money", ""); });
        SCRIPT.step("two players", 200_000, () -> {}, () -> Wire.has("swapped_Dev1") && Wire.has("swapped_Dev2"));
        SCRIPT.act("a trade", () -> SCRIPT.check("Dev2 has paid for 5 emeralds at first: " + Wire.read("swapped_Dev2"), Wire.read("swapped_Dev2").equals("true")));
        counted("players", 200);
        SCRIPT.act("a shop", () -> {
            before = null;
            wrong = null;
            counted = 0;
            StallTests.floor(server.overworld(), MAIN); // it says where a test would put one, here both clients know the place
            Stalls.place(server.overworld(), MAIN, Direction.NORTH, StallData.NEW.withTier(5).withOwner(player("Dev1").getGameProfile()).withKeeper(StallData.Keeper.OWNER));
            StallShop shop = shop();
            Mods.call(shop, "add", false, new ItemStack(Items.BREAD), 1, List.of(), 35L, List.of(new ItemStack(Items.BREAD, 64)), null);
            Mods.call(shop, "add", true, new ItemStack(Items.BOW), 1, List.of(), 120L, List.of(), null);
            Mods.call(shop, "pay", shop.rows().getLast(), 600L);
            both((player, first) -> {
                player.teleportTo(player.serverLevel(), MAIN.getX() + (first ? 0.1 : 0.9), -60, MAIN.getZ() - 1.5, 0, 10);
                player.getInventory().clearContent();
                if (!first) for (int i = 9; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.BOW));
                CoinTests.purse(player, 5000);
            });
            before = all();
        });
        SCRIPT.pause(40);
        SCRIPT.act("go", () -> Wire.write("shop", ""));
        SCRIPT.step("owner and customer", 200_000, () -> {}, () -> Wire.has("shopped_Dev1") && Wire.has("shopped_Dev2"));
        SCRIPT.act("trades", () -> {
            int bread = player("Dev2").getInventory().countItem(Items.BREAD), bows = 27 - player("Dev2").getInventory().countItem(Items.BOW);
            SCRIPT.check("while the owner has worked at it the customer has bought " + bread + " bread and sold " + bows + " bows", bread > 0 && bows > 0);
        });
        counted("shop", 200);
        SCRIPT.act("end", () -> { Wire.write("done", ""); TestMod.LOG.info("[RESULT] server with two clients and money: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures); });
        SCRIPT.pause(60);
        SCRIPT.act("stop", () -> Runtime.getRuntime().halt(SCRIPT.failures == 0 ? 0 : 1));
    }
}
