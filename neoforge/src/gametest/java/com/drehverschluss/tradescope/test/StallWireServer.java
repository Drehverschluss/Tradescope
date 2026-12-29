package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallList;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Stalls;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

/**
 * A dedicated server with two real clients at one stall: Dev1 owns it, Dev2 trades there. In every single tick it counts what both own together with everything in the
 * stall. At the end it dies in the tick of a trade and starts again.
 */
final class StallWireServer {
    /** Here, because a server must not load the class of the clients. In milliseconds, for each direction. */
    static final int[] DELAYS = {100, 1000}, STAFF_DELAYS = {60, 400};
    /** First a villager, then the gambler in his own shop. */
    static final String[] STAFF_KINDS = {"staff", "gambler"};
    /** The second one has a lever and nobody owns it. */
    static final BlockPos MAIN = new BlockPos(0, -60, 3), LEVER = MAIN.offset(4, 0, 0);
    static final net.minecraft.resources.ResourceLocation LEVERS = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(TestMod.ID, "levers");
    private static final String CRASHED = "crashed", EXPECTED = "expected";
    private static final Script SCRIPT = new Script();
    private static MinecraftServer server;
    private static Ledger before;
    private static boolean started;
    private static int counted, revision;
    private static String wrong;

    private StallWireServer() {}

    static void tick(MinecraftServer running) {
        server = running;
        if (!started) {
            started = true;
            Wire.write("up", "");
            if (Wire.has(CRASHED)) afterTheCrash();
            else script();
        }
        if (before != null && both()) {
            String difference = Ledger.compare(before, everything(), List.of(), null);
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

    static StallEntity stall() {
        for (BlockPos pos : BlockPos.betweenClosed(MAIN.offset(-3, 0, -3), MAIN.offset(3, 0, 3))) if (server.overworld().getBlockEntity(pos) instanceof StallEntity stall) return stall;
        return null;
    }

    private static Ledger everything() {
        Ledger ledger = Ledger.of(player("Dev1"));
        ServerPlayer customer = player("Dev2");
        for (int i = 0; i < 41; i++) ledger.add(customer.getInventory().getItem(i), 1);
        ledger.add(customer.containerMenu.getCarried(), 1);
        StallShop shop = stall().shop();
        for (StallShop.Row row : shop.rows()) for (ItemStack stack : row.held()) ledger.add(stack, 1);
        for (ItemStack stack : shop.earnings()) ledger.add(stack, 1);
        for (ItemEntity entity : server.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(MAIN).inflate(30))) ledger.add(entity.getItem(), 1);
        return ledger;
    }

    /** Without the numbers of Java objects, they are others after every start. */
    private static String text() {
        return (everything() + " " + everything().money()).replaceAll("@[0-9a-f]+", "");
    }

    /** The stall wants everything with certain properties, and the payment for it lies ready. */
    private static void wish(StallShop shop, String wish, ItemStack example, int amount, int emeralds) {
        Mods.call(shop, "add", true, example, amount, List.of(new ItemStack(Items.EMERALD, emeralds)), List.of(new ItemStack(Items.EMERALD, 64)), Mods.call(Mods.type("com.drehverschluss.tradescope.stall.Wish"), "saved", wish, false));
    }

    private static void script() {
        SCRIPT.step("two clients", 240_000, () -> {}, StallWireServer::both);
        SCRIPT.act("a stall and items", () -> {
            ServerPlayer owner = player("Dev1"), customer = player("Dev2");
            for (ServerPlayer player : List.of(owner, customer)) {
                player.setGameMode(GameType.SURVIVAL);
                player.setInvulnerable(true);
                player.getInventory().clearContent();
            }
            owner.teleportTo(server.overworld(), -0.7, -60, 0.8, 0, 10);
            customer.teleportTo(server.overworld(), 1.7, -60, 0.8, 0, 10);
            Stalls.place(server.overworld(), MAIN, Direction.NORTH, StallData.NEW.withTier(3).withOwner(owner.getGameProfile()));
            Stalls.place(server.overworld(), LEVER, Direction.NORTH, StallData.NEW.withTier(4).withSkin(java.util.Optional.of(LEVERS)));
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tradescope skin unlock Dev1 tradescope:end");
            var a = owner.getInventory();
            var b = customer.getInventory();
            a.setItem(9, new ItemStack(Items.IRON_INGOT, 64));
            a.setItem(10, new ItemStack(Items.GOLD_INGOT, 30));
            a.setItem(11, new ItemStack(Items.EMERALD, 40));
            a.setItem(12, new ItemStack(Items.BREAD, 64));
            a.setItem(13, Deals.box(new ItemStack(Items.DIAMOND, 3)));
            a.setItem(14, new ItemStack(Items.WHEAT, 5));
            b.setItem(9, new ItemStack(Items.GOLD_INGOT, 64));
            b.setItem(10, new ItemStack(Items.EMERALD, 64));
            b.setItem(11, new ItemStack(Items.WHEAT, 64));
            b.setItem(12, WantedTests.worn(Items.IRON_SWORD, 200));
            b.setItem(13, WantedTests.worn(Items.STONE_SWORD, 100));
            b.setItem(14, new ItemStack(Items.ARROW, 64));
            StallShop shop = stall().shop();
            wish(shop, "{\"match\":\"#tradescope:groups/swords\",\"with\":{\"durability\":\"10+\"}}", new ItemStack(Items.IRON_SWORD), 1, 3);
            wish(shop, "{\"match\":\"minecraft:arrow\"}", new ItemStack(Items.ARROW), 2, 1);
            before = everything();
            Wire.write("go", "");
        });
        SCRIPT.step("the owner has laid in goods", 120_000, () -> {}, () -> Wire.has("goods_Dev1"));
        for (int delay : DELAYS) {
            SCRIPT.step("round " + delay, 200_000, () -> {}, () -> Wire.has("end" + delay + "_Dev1") && Wire.has("end" + delay + "_Dev2"));
            SCRIPT.act("counted", () -> SCRIPT.check(delay + " ms: counted in " + counted + " ticks, " + (wrong == null ? "nothing made or lost" : wrong), wrong == null && counted > 100));
        }
        SCRIPT.act("trades", () -> SCRIPT.check("Dev2 has really traded: " + stall().progress(), stall().progress().experience() > 70));
        for (String name : List.of("Dev1", "Dev2")) {
            SCRIPT.step(name + " says what it shows", 60_000, () -> {}, () -> Wire.has("inventory_" + name));
            SCRIPT.act("same", () -> SCRIPT.same(name + " shows what the server has", Wire.read("inventory_" + name), WireServer.inventory(player(name))));
        }
        // The customer trades and is gone in the same moment.
        SCRIPT.act("goods for the rest", () -> {
            StallShop shop = stall().shop();
            for (StallShop.Row row : List.copyOf(shop.rows())) Mods.call(shop, "hold", row, List.of());
            for (StallShop.Row row : List.copyOf(shop.rows())) Mods.call(shop, "remove", row);
            Mods.call(shop, "setEarnings", List.of());
            Mods.call(shop, "add", false, new ItemStack(Items.IRON_INGOT), 1, List.of(new ItemStack(Items.EMERALD, 1)), List.of(new ItemStack(Items.IRON_INGOT, 64)));
            player("Dev2").getInventory().clearContent();
            player("Dev2").getInventory().setItem(9, new ItemStack(Items.EMERALD, 50));
            before = everything();
            wrong = null;
            Wire.write("cut", "");
        });
        SCRIPT.step("the connection breaks", 120_000, () -> {}, () -> player("Dev2") == null);
        SCRIPT.step("and comes back", 120_000, () -> {}, () -> Wire.has("back_Dev2") && both());
        SCRIPT.pause(30);
        SCRIPT.act("counted", () -> SCRIPT.check("connection lost right after a trade, " + stall().shop().earnings() + ", " + (wrong == null ? "nothing made or lost" : wrong), wrong == null && Ledger.compare(before, everything(), List.of(), null) == null));
        // The server dies in the tick of a trade: everything is as it was saved the last time, on both sides. This time the stall buys what fits.
        SCRIPT.act("swords for the rest", () -> {
            StallShop shop = stall().shop();
            for (StallShop.Row row : List.copyOf(shop.rows())) Mods.call(shop, "hold", row, List.of());
            for (StallShop.Row row : List.copyOf(shop.rows())) Mods.call(shop, "remove", row);
            Mods.call(shop, "setEarnings", List.of());
            wish(shop, "{\"match\":\"#tradescope:groups/swords\",\"with\":{\"durability\":\"10+\"}}", new ItemStack(Items.IRON_SWORD), 1, 3);
            player("Dev2").getInventory().clearContent();
            for (int i = 0; i < 4; i++) player("Dev2").getInventory().setItem(9 + i, WantedTests.worn(i % 2 == 0 ? Items.IRON_SWORD : Items.DIAMOND_SWORD, 200 - i));
        });
        SCRIPT.act("save", () -> {
            server.saveEverything(true, true, true);
            server.overworld().noSave = true; // the game saves chunks in between on its own, and the players do not: then a shop is just as safe as a chest, but not what is counted here
            Wire.write(EXPECTED, text());
            revision = stall().version();
            Wire.write("last", "");
        });
        SCRIPT.step("a last trade, then the server dies", 90_000, () -> {}, () -> {
            if (stall().version() == revision) return false;
            Wire.write(CRASHED, SCRIPT.checks + " " + SCRIPT.failures);
            TestMod.LOG.info("[INFO] the server dies in the tick of the trade");
            TestMod.LOG.info("[RESULT] server with a stall before the crash: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures);
            Wire.remove("up");
            Runtime.getRuntime().halt(0); // the second run reports what went wrong here: without it both clients would wait for a server that never comes back
            return true;
        });
    }

    // ---------------------------------------------------------------- a villager at the stall

    private static UUID villager;
    private static int moves, treasure;
    private static boolean wasAtStall;

    /** In every tick there is exactly one of it, in the world or at the stall, and what both players own is worth the same: it gives a diamond for an emerald. */
    private static void lookAfter() {
        int inWorld = 0;
        for (net.minecraft.world.entity.Entity entity : server.overworld().getAllEntities()) if (entity instanceof net.minecraft.world.entity.npc.AbstractVillager) inWorld++;
        boolean atStall = stall().worker() != null;
        if (atStall != wasAtStall) moves++;
        wasAtStall = atStall;
        String now = inWorld + (atStall ? 1 : 0) != 1 ? inWorld + " villagers outside, " + (atStall ? 1 : 0) + " at the stall" : !(atStall ? stall().worker().merchant().getUUID() : server.overworld().getEntity(villager) == null ? null : villager).equals(villager) ? "another villager"
            : treasure() != treasure ? treasure + " emeralds and diamonds became " + treasure() : null;
        if (now != null && wrong == null) wrong = now;
        counted++;
    }

    private static int treasure() {
        int all = 0;
        for (ServerPlayer player : List.of(player("Dev1"), player("Dev2"))) {
            for (int i = 0; i < 41; i++) all += worth(player.getInventory().getItem(i));
            all += worth(player.containerMenu.getCarried());
        }
        for (ItemEntity entity : server.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(MAIN).inflate(30))) all += worth(entity.getItem());
        return all;
    }

    private static int worth(ItemStack stack) {
        return stack.is(Items.EMERALD) || stack.is(Items.DIAMOND) ? stack.getCount() : 0;
    }

    private static void staff() {
        for (String kind : STAFF_KINDS) staff(kind);
    }

    private static net.minecraft.world.entity.npc.AbstractVillager merchant(String kind) {
        if (kind.equals("gambler")) {
            // He always sells what stands in his file
            try {
                java.nio.file.Path file = com.drehverschluss.tradescope.platform.Services.PLATFORM.configFolder().resolve("tradescope/traders/tradescope_gambler.json");
                java.nio.file.Files.createDirectories(file.getParent());
                java.nio.file.Files.writeString(file, "{\"trader\":\"tradescope:gambler\",\"levels\":{\"1\":{\"sells\":[{\"item\":\"minecraft:diamond\",\"price\":1,\"limit\":100000}]}}}");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            com.drehverschluss.tradescope.trader.TraderFiles.apply(server);
            stall().setData(stall().look().data().withForm(com.drehverschluss.tradescope.gambler.Gambler.ID));
            return com.drehverschluss.tradescope.gambler.Gambler.of(server.overworld(), com.drehverschluss.tradescope.gambler.OwnTraders.get(com.drehverschluss.tradescope.gambler.Gambler.ID), 1);
        }
        var one = net.minecraft.world.entity.EntityType.VILLAGER.create(server.overworld());
        one.setVillagerData(one.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.MASON).setLevel(5));
        var offers = new net.minecraft.world.item.trading.MerchantOffers();
        offers.add(new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD), new ItemStack(Items.DIAMOND), 100_000, 0, 0));
        one.setOffers(offers);
        return one;
    }

    private static void staff(String kind) {
        SCRIPT.act("a merchant, " + kind, () -> {
            before = null; // from here on the merchant makes and takes things
            wrong = null;
            counted = 0;
            StallShop shop = stall().shop();
            for (StallShop.Row row : List.copyOf(shop.rows())) Mods.call(shop, "hold", row, List.of());
            for (StallShop.Row row : List.copyOf(shop.rows())) Mods.call(shop, "remove", row);
            Mods.call(shop, "setEarnings", List.of());
            if (stall().worker() != null) Mods.call(stall(), "workerLeft");
            stall().setData(stall().look().data().withKeeper(StallData.Keeper.NOBODY));
            for (net.minecraft.world.entity.Entity entity : server.overworld().getAllEntities()) if (entity instanceof net.minecraft.world.entity.npc.AbstractVillager) entity.discard();
            var one = merchant(kind);
            wasAtStall = false;
            one.moveTo(MAIN.getX() + 0.5, MAIN.getY(), MAIN.getZ() - 1.5);
            one.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
            server.overworld().addFreshEntity(one);
            villager = one.getUUID();
            for (ServerPlayer player : List.of(player("Dev1"), player("Dev2"))) {
                player.getInventory().clearContent();
                for (int i = 9; i < 14; i++) player.getInventory().setItem(i, new ItemStack(Items.EMERALD, 64));
            }
            treasure = treasure();
        });
        for (int delay : STAFF_DELAYS) {
            SCRIPT.pause(20);
            SCRIPT.act("go", () -> { moves = 0; counted = 0; Wire.write(kind + delay, ""); });
            SCRIPT.step(kind + " " + delay, 150_000, () -> {}, () -> {
                lookAfter();
                return Wire.has(kind + "end" + delay + "_Dev1") && Wire.has(kind + "end" + delay + "_Dev2");
            });
            SCRIPT.act("counted", () -> {
                SCRIPT.check(delay + " ms with a merchant, " + kind + ": " + moves + " times in or out in " + counted + " ticks, " + (wrong == null ? "never two, never none" : wrong), wrong == null && moves >= 6);
                for (String name : List.of("Dev1", "Dev2")) SCRIPT.same(name + " shows what the server has", Wire.read(kind + "end" + delay + "_" + name), WireServer.inventory(player(name)));
            });
        }
        SCRIPT.act("trades with " + kind, () -> { for (String name : List.of("Dev1", "Dev2")) SCRIPT.check(name + " has traded with it: " + player(name).getInventory().countItem(Items.DIAMOND), player(name).getInventory().countItem(Items.DIAMOND) > 0); });
    }

    private static void afterTheCrash() {
        SCRIPT.failures += Integer.parseInt(Wire.read(CRASHED).split(" ")[1]);
        SCRIPT.act("somebody who is offline", () -> {
            UUID id = server.getProfileCache().get("Dev1").orElseThrow().getId();
            for (String command : List.of("tradescope shops add Dev1 2", "tradescope shops get Dev1", "tradescope skin unlock Dev2 tradescope:nether")) server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
            SCRIPT.same("stalls for somebody who is offline", StallList.most(server, id), 5);
        });
        SCRIPT.step("two clients", 240_000, () -> {}, StallWireServer::both);
        SCRIPT.act("count", () -> {
            SCRIPT.same("everything after the crash", text(), Wire.read(EXPECTED));
            before = everything();
            StallList list = StallList.of(server);
            SCRIPT.same("the owner still sells at one stall", list.count(server, player("Dev1").getUUID()), 1);
            SCRIPT.check("the lever is still off after the crash", server.overworld().getBlockEntity(LEVER) instanceof StallEntity lever && !lever.controls().isOn("lever"));
            SCRIPT.same("the skin after the crash", stall().look().data().visible().form(), SkinTests.own("end"));
            SCRIPT.check("owner and level are still there: " + stall().look().data(), stall().look().data().isOwner(player("Dev1").getUUID()) && stall().progress().experience() > 70);
            Wire.write("again", "");
        });
        SCRIPT.step("a trade after the restart", 90_000, () -> revision = stall().version(), () -> Wire.has("traded_Dev2"));
        SCRIPT.act("count", () -> SCRIPT.check("a trade after the restart: " + (wrong == null ? "nothing made or lost" : wrong), wrong == null && !stall().shop().earnings().isEmpty()));
        staff();
        SCRIPT.act("end", () -> { Wire.write("done", ""); TestMod.LOG.info("[RESULT] server with a stall after the crash: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures); });
        SCRIPT.pause(60);
        SCRIPT.act("stop", () -> Runtime.getRuntime().halt(SCRIPT.failures == 0 ? 0 : 1));
    }
}
