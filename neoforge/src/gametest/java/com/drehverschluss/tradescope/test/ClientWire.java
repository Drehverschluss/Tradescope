package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientTrading;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

/** The client of {@link WireServer}: trades with real clicks and pulls the plug. */
final class ClientWire {
    private static Script s;
    private static long nextTry;

    private ClientWire() {}

    static void script(Script script) {
        s = script;
        editor();
        for (int round = 1; round <= Wire.ROUNDS; round++) {
            int number = round;
            trade(number);
            join();
            s.pause(100);
            s.step("inventory has arrived", () -> {}, () -> MC.player.tickCount > 40);
            s.act("tell", () -> Wire.write("round" + number, WireServer.inventory(MC.player)));
        }
        trade(0);
        s.step("the server is gone", 60_000, () -> {}, () -> MC.level == null);
        join();
        s.step("the server is done", 240_000, () -> {}, () -> Wire.has("done"));
    }

    /** Real packets there and back: opening, a draft in several parts, and one that survives the end of the connection. */
    private static void editor() {
        ClientTests.use(s);
        Mods.set(EditorClientTests.class, EditorClientTests.class, "s", s);
        join();
        openEditor();
        for (int slot : new int[] {9, 10}) {
            s.act("hold shift", () -> ClientInput.hold(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT));
            ClientTests.clickAt(() -> ClientInput.slot(slot), 0);
            s.act("release", () -> ClientInput.hold());
            price(7);
        }
        ClientTests.clickAt(EditorClientTests.SAVE, 0);
        EditorClientTests.answer("answer.saved", 0);
        s.step("rolled", () -> {}, () -> !com.drehverschluss.tradescope.client.ClientEditing.isWaiting(((EditorScreen) MC.screen).getMenu()));
        s.act("items", () -> {
            var goods = EditorClientTests.draft().pools().getFirst().entries(false);
            s.check("the book and the sword come back as they were", net.minecraft.world.item.ItemStack.matches(goods.getLast().stack(), MC.player.getInventory().getItem(10)) && goods.get(goods.size() - 2).stack().getHoverName().getString().equals("B"));
            s.check("a random book has a price", goods.stream().anyMatch(entry -> entry.priceText().matches("\\d+-\\d+")));
            Wire.write("editor_saved", "");
        });
        price(8);
        ClientTests.clickAt(() -> ClientInput.slot(11), 0);
        s.pause(20);
        s.act("cut", ClientWire::cut);
        s.step("offline", () -> {}, () -> MC.level == null);
        join();
        openEditor();
        EditorClientTests.answer("ask.kept", 1);
        s.act("hold shift", () -> ClientInput.hold(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT));
        ClientTests.clickAt(() -> ClientInput.slot(11), 0);
        s.act("release", () -> ClientInput.hold());
        price(3);
        ClientTests.clickAt(EditorClientTests.SAVE, 0);
        EditorClientTests.answer("answer.saved", 1);
        s.act("tell", () -> Wire.write("editor_again", ""));
        s.step("closed by the server", () -> {}, () -> MC.screen == null);
    }

    private static void openEditor() {
        s.step("trade window", 60_000, () -> {}, () -> MC.screen instanceof TradeScreen screen && !ClientTrading.isWaiting(screen.getMenu()));
        s.pause(20);
        EditorClientTests.edit();
    }

    private static void price(int price) {
        ClientTests.clickAt(EditorClientTests.number(1), 0);
        s.act("price", () -> { ClientInput.type("" + price); ClientInput.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER); });
        s.pause(2);
    }

    private static void join() {
        s.step("join", 240_000, () -> nextTry = 0, () -> {
            if (MC.player != null && MC.level != null && MC.getConnection() != null) return true;
            // Never a second attempt while the first one is still loading, that takes long when all tests run at once.
            boolean idle = MC.screen instanceof TitleScreen || MC.screen instanceof DisconnectedScreen;
            if (idle && Wire.has("up") && System.currentTimeMillis() > nextTry) { // not before the server is there
                nextTry = System.currentTimeMillis() + 3000;
                String address = "127.0.0.1:" + Wire.PORT; // localhost could become an IPv6 address
                ConnectScreen.startConnecting(new TitleScreen(), MC, ServerAddress.parseString(address), new ServerData("tests", address, ServerData.Type.OTHER), false, null);
            }
            return false;
        });
    }

    /** @param round how the connection ends: later and later after the request; 0: the server dies */
    private static void trade(int round) {
        if (round == 1) join();
        s.step("trade window", 60_000, () -> {}, () -> MC.screen instanceof TradeScreen screen && !ClientTrading.isWaiting(screen.getMenu()));
        s.pause(10);
        s.act("table", () -> {
            TradeTable table = (TradeTable) Mods.get(MC.screen, "table");
            table.put(table.one(Deals.SELL_WHEAT, null));
            table.put(table.one(Deals.BUY_CAKE, null));
        });
        s.pause(3);
        s.act("trade", () -> {
            ClientInput.move(229, 80);
            if (round == 4) Delay.set(MC.getConnection().getConnection(), 150); // the request leaves, the answer never arrives
            ClientInput.click(0);
            s.check("round " + round + ": the request was sent", ClientTrading.isWaiting(((TradeScreen) MC.screen).getMenu()));
            if (round == 1) cut();
        });
        if (round > 1) {
            long[] end = new long[1];
            s.step("wait", () -> end[0] = System.currentTimeMillis() + (round == 2 ? 5 : round == 3 ? 60 : 200), () -> System.currentTimeMillis() >= end[0]);
            s.act("cut", ClientWire::cut);
        }
        if (round > 0) s.step("offline", () -> {}, () -> MC.level == null);
    }

    private static void cut() {
        MC.getConnection().getConnection().disconnect(Component.literal("cut by the test"));
    }
}
