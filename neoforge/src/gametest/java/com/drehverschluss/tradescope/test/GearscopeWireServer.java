package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.coin.Coins;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** The dedicated server of {@link GearscopeWire}. Counts the money and the items of the player in every single tick. */
final class GearscopeWireServer {
    static final int PORT = 25592 - Integer.getInteger("tradescope.window", 0);
    private static final Script SCRIPT = new Script();
    private static MinecraftServer server;
    private static boolean started;
    private static String before, wrong, chest;
    private static int counted;

    private GearscopeWireServer() {}

    private static ServerPlayer player() {
        return server.getPlayerList().getPlayers().isEmpty() ? null : server.getPlayerList().getPlayers().getFirst();
    }

    static void tick(MinecraftServer running) {
        server = running;
        if (!started) {
            started = true;
            CoinTests.on(server);
            script();
            Wire.write("up", "");
        }
        if (before != null && player() != null) {
            counted++;
            if (!before.equals(all()) && wrong == null) wrong = all() + " instead of " + before;
        }
        SCRIPT.run();
    }

    /** With the crafting field and the accessories, wherever they are. */
    private static String all() {
        ServerPlayer player = player();
        long money = CoinTests.owned(player);
        int diamonds = player.containerMenu.getCarried().is(Items.DIAMOND) ? player.containerMenu.getCarried().getCount() : 0, others = 0;
        diamonds += player.getInventory().countItem(Items.DIAMOND);
        for (Slot slot : player.containerMenu.slots) {
            if (slot.container == player.getInventory() || slot.getItem().isEmpty()) continue;
            money += CoinTests.worth(slot.getItem());
            if (slot.index >= 46) others++;
        }
        return money + " bronze, " + diamonds + " diamonds, " + others + " accessories";
    }

    /** Does what the client asks for, once it has asked. */
    private static void answer(String note, Runnable action) {
        SCRIPT.step(note, 240_000, () -> {}, () -> Wire.has(note));
        SCRIPT.act(note, () -> { action.run(); Wire.write(note + "_done", ""); });
    }

    private static void script() {
        SCRIPT.step("client joins", 240_000, () -> {}, () -> player() != null && player().tickCount > 40);
        SCRIPT.act("things", () -> {
            ServerPlayer player = player();
            player.setGameMode(GameType.SURVIVAL);
            player.setInvulnerable(true);
            player.getInventory().clearContent();
            player.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 7));
            player.getInventory().setItem(10, CoinTests.coins(Coins.GOLD, 3));
            player.getInventory().setItem(11, CoinTests.coins(Coins.SILVER, 5));
            player.getInventory().setItem(12, CoinTests.coins(Coins.BRONZE, 20));
            player.getInventory().setItem(40, CoinTests.coins(Coins.BRONZE, 8));
            CoinTests.purse(player, 500);
            Wire.write("things", "");
        });
        if (Mods.loaded("gearscope") && com.drehverschluss.tradescope.compat.gearscope.GearscopeCompat.isSupported()) {
            answer("fill", () -> {
                ServerPlayer player = player();
                for (Slot slot : player.containerMenu.slots) {
                    if (slot.index < 46 || !slot.getItem().isEmpty()) continue;
                    for (Item item : BuiltInRegistries.ITEM) if (slot.mayPlace(new ItemStack(item))) {
                        slot.set(new ItemStack(item));
                        break;
                    }
                }
                player.containerMenu.broadcastChanges();
                before = all();
                TestMod.LOG.info("[INFO] {}", before);
            });
            answer("counted", () -> { SCRIPT.check("counted in " + counted + " ticks, " + (wrong == null ? "nothing made or lost: " + before : wrong), wrong == null && counted > 5); before = null; });
            answer("chest", () -> {
                player().openMenu(new SimpleMenuProvider((id, inventory, who) -> ChestMenu.threeRows(id, inventory), Component.literal("Chest")));
                chest = CoinTests.purse(player()) + " " + WireServer.inventory(player());
            });
            answer("asked", () -> { SCRIPT.check("another menu is open: " + player().containerMenu.getClass().getSimpleName(), player().containerMenu instanceof ChestMenu); SCRIPT.same("nothing has happened", CoinTests.purse(player()) + " " + WireServer.inventory(player()), chest); });
            answer("emeralds", () -> CoinTests.off(server));
            answer("coins", () -> CoinTests.on(server));
        }
        SCRIPT.step("client is done", 240_000, () -> {}, () -> Wire.has("done"));
        SCRIPT.act("end", () -> {
            SCRIPT.same("the client shows", Wire.read("done"), CoinTests.purse(player()) + " " + WireServer.inventory(player()));
            TestMod.LOG.info("[RESULT] server: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures);
        });
        SCRIPT.pause(20);
        SCRIPT.act("stop", () -> Runtime.getRuntime().halt(SCRIPT.failures == 0 ? 0 : 1));
    }
}
