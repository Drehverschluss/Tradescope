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

    /** Before every round: both have moved everything around in the one before. */
    private static void items() {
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
    }

    private static final java.util.Map<String, net.minecraft.world.entity.npc.Villager> SMITHS = new java.util.HashMap<>();

    /** One of them changes a farmer, afterwards the other one buys the new goods from him. */
    private static void editor() {
        net.minecraft.world.entity.npc.Villager[] farmer = new net.minecraft.world.entity.npc.Villager[1];
        SCRIPT.act("a farmer", () -> {
            place();
            Files.use(server, "farmer", "{'trader':'minecraft:farmer','levels':{'1':{'sells':[{'item':'minecraft:bread','count':6,'price':1}],'buys':[]}}}");
            ServerPlayer one = player("Dev1"), two = player("Dev2");
            one.setGameMode(GameType.CREATIVE);
            for (ServerPlayer player : List.of(one, two)) player.getInventory().clearContent();
            one.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 5));
            two.getInventory().setItem(9, new ItemStack(Items.EMERALD, 20));
            farmer[0] = net.minecraft.world.entity.EntityType.VILLAGER.create(one.serverLevel());
            farmer[0].setVillagerData(farmer[0].getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.FARMER));
            farmer[0].setNoAi(true);
            farmer[0].moveTo(2.5, -60, 1.5);
            one.serverLevel().addFreshEntity(farmer[0]);
        });
        SCRIPT.pause(40);
        SCRIPT.act("open", () -> { player("Dev1").interactOn(farmer[0], net.minecraft.world.InteractionHand.MAIN_HAND); Wire.write("edit", ""); });
        SCRIPT.step("changed", 120_000, () -> {}, () -> Wire.has("edited"));
        SCRIPT.act("the file and the inventory", () -> {
            SCRIPT.check("the new goods are in the file: " + Files.all().get("traders/farmer.json"), Files.all().get("traders/farmer.json").contains("minecraft:diamond\""));
            SCRIPT.same("Dev1 still has the item, once", player("Dev1").getInventory().countItem(Items.DIAMOND) + " " + player("Dev1").containerMenu.getCarried(), "5 0 minecraft:air");
            SCRIPT.same("Dev1 shows what the server has", Wire.read("edited"), WireServer.inventory(player("Dev1")));
            player("Dev1").closeContainer();
        });
        SCRIPT.pause(20);
        SCRIPT.act("the other one", () -> { player("Dev2").interactOn(farmer[0], net.minecraft.world.InteractionHand.MAIN_HAND); Wire.write("edit_buy", ""); });
        SCRIPT.step("bought", 120_000, () -> {}, () -> Wire.has("edit_bought"));
        SCRIPT.act("paid", () -> {
            SCRIPT.same("Dev2 has bought the new goods from the same trader", player("Dev2").getInventory().countItem(Items.DIAMOND) + " " + player("Dev2").getInventory().countItem(Items.EMERALD), "5 18");
            SCRIPT.same("Dev2 shows what the server has", Wire.read("edit_bought"), WireServer.inventory(player("Dev2")));
            SCRIPT.same("Dev1 has lost nothing", player("Dev1").getInventory().countItem(Items.DIAMOND), 5);
            player("Dev2").closeContainer();
            farmer[0].discard();
            Files.use(server);
            place();
            Wire.write("edit_done", "");
        });
        SCRIPT.pause(20);
    }

    /** Both have other things, and both deal with a weaponsmith at the same time. */
    private static void foundItems() {
        SCRIPT.act("found items", () -> {
            place();
            FoundTests.on(server, "{'values': {'minecraft:mace': 1.5, 'minecraft:trident': 7, 'minecraft:iron_sword': 1.25, 'minecraft:diamond_axe': 0.8}}");
            for (String name : List.of("Dev1", "Dev2")) {
                ServerPlayer player = player(name);
                boolean first = name.equals("Dev1");
                player.getInventory().clearContent();
                player.getInventory().setItem(9, new ItemStack(first ? Items.MACE : Items.TRIDENT));
                player.getInventory().setItem(10, new ItemStack(first ? Items.IRON_SWORD : Items.DIAMOND_AXE));
                player.getInventory().setItem(first ? 20 : 30, new ItemStack(first ? Items.MACE : Items.TRIDENT));
                player.getInventory().setItem(11, new ItemStack(Items.WHEAT, 20));
                var smith = net.minecraft.world.entity.EntityType.VILLAGER.create(player.serverLevel());
                smith.setVillagerData(smith.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.WEAPONSMITH));
                smith.setOffers(Deals.all());
                smith.setNoAi(true);
                smith.moveTo(player.getX() + 2, player.getY(), player.getZ());
                player.serverLevel().addFreshEntity(smith);
                SMITHS.put(name, smith);
            }
        });
        SCRIPT.pause(40);
        SCRIPT.act("open", () -> { SMITHS.forEach((name, smith) -> player(name).interactOn(smith, net.minecraft.world.InteractionHand.MAIN_HAND)); Wire.write("found", ""); });
        for (String when : List.of("found_", "found_after_")) for (String name : List.of("Dev1", "Dev2")) {
            SCRIPT.step(name + " knows its values", 90_000, () -> {}, () -> Wire.has(when + name));
            SCRIPT.act("same", () -> SCRIPT.same(name + ", " + when + "knows only what its own items are worth", Wire.read(when + name), when.equals("found_") ? (name.equals("Dev1") ? "[9=3/2 minecraft:mace, 10=9/10 minecraft:iron_sword, 20=3/2 minecraft:mace]" : "[9=7 minecraft:trident, 10=4/5 minecraft:diamond_axe, 30=7 minecraft:trident]")
                : (name.equals("Dev1") ? "[10=9/10 minecraft:iron_sword, 20=3/2 minecraft:mace]" : "[10=4/5 minecraft:diamond_axe, 30=7 minecraft:trident]") + " " + WireServer.inventory(player(name))));
        }
        SCRIPT.act("paid", () -> SCRIPT.same("paid to both", player("Dev1").getInventory().countItem(Items.EMERALD) + " " + player("Dev2").getInventory().countItem(Items.EMERALD), "1 7"));
        SCRIPT.act("off", () -> { for (String name : SMITHS.keySet()) player(name).closeContainer(); SMITHS.values().forEach(net.minecraft.world.entity.Entity::discard); FoundTests.off(); });
        SCRIPT.pause(20);
    }

    private static void script() {
        SCRIPT.step("two clients", 240_000, () -> {}, SwapWireServer::both);
        editor();
        foundItems();
        for (int delay : Wire.DELAYS) {
            SCRIPT.act("go", () -> { place(); items(); Wire.write("delay" + delay, ""); });
            SCRIPT.step("round " + delay, 200_000, () -> {}, () -> Wire.has("delay" + delay + "_end_Dev1") && Wire.has("delay" + delay + "_end_Dev2"));
            SCRIPT.act("counted", () -> SCRIPT.check(delay + " ms: counted in " + counted + " ticks, " + (wrong == null ? "nothing made or lost" : wrong), wrong == null && counted > 400));
        }
        for (String name : List.of("Dev1", "Dev2")) {
            SCRIPT.step(name + " says what it shows", 60_000, () -> {}, () -> Wire.has("inventory_" + name));
            SCRIPT.act("same", () -> SCRIPT.same(name + " shows what the server has", Wire.read("inventory_" + name), WireServer.inventory(player(name))));
        }
        SCRIPT.act("items for the last round", () -> { place(); items(); Wire.write("lost", ""); });
        SCRIPT.step("the connection breaks", 120_000, () -> {}, () -> player("Dev1") == null);
        SCRIPT.step("and comes back", 120_000, () -> {}, () -> Wire.has("back") && both());
        SCRIPT.pause(30);
        SCRIPT.act("counted", () -> SCRIPT.check("connection lost after confirming, " + (wrong == null ? "nothing made or lost" : wrong), wrong == null && Ledger.compare(before, owned(), List.of(), null) == null));
        SCRIPT.act("end", () -> { Wire.write("done", ""); TestMod.LOG.info("[RESULT] server with two clients: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures); });
        SCRIPT.pause(60);
        SCRIPT.act("stop", () -> Runtime.getRuntime().halt(SCRIPT.failures == 0 ? 0 : 1));
    }
}
