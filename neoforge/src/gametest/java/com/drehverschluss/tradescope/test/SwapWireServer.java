package com.drehverschluss.tradescope.test;

import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** A dedicated server with two real clients that trade with each other. In every single tick it counts what both own together. */
final class SwapWireServer {
    private static final Script SCRIPT = new Script();
    private static MinecraftServer server;
    private static Ledger before;
    private static boolean started;
    private static int counted;
    private static String wrong;

    private SwapWireServer() {}

    static void tick(MinecraftServer running) {
        server = running;
        if (!started) {
            started = true;
            Wire.write("up", "");
            script();
        }
        if (before != null && both()) {
            String difference = Ledger.compare(before, owned(), List.of(), null);
            counted++;
            if (difference != null && wrong == null) wrong = difference;
        }
        SCRIPT.run();
    }

    private static ServerPlayer player(String name) {
        return server.getPlayerList().getPlayerByName(name);
    }

    private static boolean both() {
        return player("Dev1") != null && player("Dev2") != null && player("Dev1").tickCount > 20 && player("Dev2").tickCount > 20;
    }

    private static Ledger owned() {
        Ledger ledger = Ledger.of(player("Dev1"));
        for (int i = 0; i < 41; i++) ledger.add(player("Dev2").getInventory().getItem(i), 1);
        return ledger.add(player("Dev2").inventoryMenu.getCarried(), 1);
    }

    private static void place() {
        ServerPlayer a = player("Dev1"), b = player("Dev2");
        a.setGameMode(GameType.SURVIVAL);
        b.setGameMode(GameType.SURVIVAL);
        a.teleportTo(a.serverLevel(), 0.5, -60, 0.5, 0, 0);
        b.teleportTo(a.serverLevel(), 0.5, -60, 2.5, 180, 0);
    }

    private static void script() {
        SCRIPT.step("two clients", 240_000, () -> {}, SwapWireServer::both);
        SCRIPT.act("items", () -> {
            place();
            for (ServerPlayer player : List.of(player("Dev1"), player("Dev2"))) player.getInventory().clearContent();
            var a = player("Dev1").getInventory();
            var b = player("Dev2").getInventory();
            a.setItem(9, new ItemStack(Items.EMERALD, 60));
            a.setItem(10, new ItemStack(Items.IRON_INGOT, 50));
            a.setItem(11, InventoryTests.named("A"));
            b.setItem(9, new ItemStack(Items.DIAMOND, 60));
            b.setItem(10, new ItemStack(Items.WHEAT, 50));
            b.setItem(11, Deals.box(new ItemStack(Items.DIAMOND, 3)));
            before = owned();
        });
        for (int delay : Wire.DELAYS) {
            SCRIPT.act("go", () -> { place(); Wire.write("delay" + delay, ""); });
            SCRIPT.step("round " + delay, 200_000, () -> {}, () -> Wire.has("delay" + delay + "_end_Dev1") && Wire.has("delay" + delay + "_end_Dev2"));
            SCRIPT.act("counted", () -> SCRIPT.check(delay + " ms: counted in " + counted + " ticks, " + (wrong == null ? "nothing made or lost" : wrong), wrong == null && counted > 400));
        }
        for (String name : List.of("Dev1", "Dev2")) {
            SCRIPT.step(name + " says what it shows", 60_000, () -> {}, () -> Wire.has("inventory_" + name));
            SCRIPT.act("same", () -> SCRIPT.same(name + " shows what the server has", Wire.read("inventory_" + name), WireServer.inventory(player(name))));
        }
        SCRIPT.act("items for the last round", () -> { place(); Wire.write("lost", ""); });
        SCRIPT.step("the connection breaks", 120_000, () -> {}, () -> player("Dev1") == null);
        SCRIPT.step("and comes back", 120_000, () -> {}, () -> Wire.has("back") && both());
        SCRIPT.pause(30);
        SCRIPT.act("counted", () -> SCRIPT.check("connection lost after confirming, " + (wrong == null ? "nothing made or lost" : wrong), wrong == null && Ledger.compare(before, owned(), List.of(), null) == null));
        SCRIPT.act("end", () -> { Wire.write("done", ""); TestMod.LOG.info("[RESULT] server with two clients: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures); });
        SCRIPT.pause(60);
        SCRIPT.act("stop", () -> Runtime.getRuntime().halt(SCRIPT.failures == 0 ? 0 : 1));
    }
}
