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
    private static int port = Wire.PORT;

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
        // What items can be asked about is only known from the server.
        s.act("properties", () -> {
            var told = (com.drehverschluss.tradescope.wanted.PropertySet) Mods.get(com.drehverschluss.tradescope.wanted.ClientProperties.class, "told");
            s.check("the server has told its properties", told != null && told.find("durability") != null && !told.all().get("enchantments").known().isEmpty() && com.drehverschluss.tradescope.wanted.PropertyFiles.current().all().isEmpty());
        });
        ClientTests.clickAt(() -> ClientInput.slot(10), 0);
        ClientTests.clickAt(() -> EditorClientTests.row(((java.util.List<?>) Mods.call(Mods.get(MC.screen, "list"), "rows")).size() - 1).get(), 0);
        s.act("page", () -> {
            s.check("a purchase of an item with data opens the page", Mods.get(MC.screen, "page") != null);
            Mods.call(MC.screen, "openPage");
        });
        ClientTests.clickAt(() -> ClientInput.slot(10), 0); // it was only a note
        s.step("back in its slot", () -> {}, () -> MC.player.containerMenu.getCarried().isEmpty() && !MC.player.getInventory().getItem(10).isEmpty());
        s.act("page", () -> Mods.call(MC.screen, "openPage"));
        ClientTests.clickAt(() -> new int[] {190, 109}, 0);
        price(2);
        ClientTests.clickAt(EditorClientTests.SAVE, 0);
        EditorClientTests.answer("answer.saved", 0);
        s.step("rolled", () -> {}, () -> !com.drehverschluss.tradescope.client.ClientEditing.isWaiting(((EditorScreen) MC.screen).getMenu()));
        s.act("items", () -> {
            var goods = EditorClientTests.draft().pools().getFirst().entries(false);
            s.check("the book and the sword come back as they were", net.minecraft.world.item.ItemStack.matches(goods.getLast().stack(), MC.player.getInventory().getItem(10)) && goods.get(goods.size() - 2).stack().getHoverName().getString().equals("B"));
            var bought = EditorClientTests.draft().pools().getFirst().entries(true).getLast();
            s.check("the purchase with conditions comes back: " + bought.kind(), bought.kind() == com.drehverschluss.tradescope.client.editor.DraftEntry.Kind.MATCHING && bought.wanted() != null && bought.wanted().isBought(MC.player.getInventory().getItem(10)));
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
        EditorClientTests.answer("answer.saved", -1);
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

    /** For another server with a real client. */
    static void use(Script script, int port) {
        s = script;
        ClientWire.port = port;
    }

    static void join() {
        s.step("join", 240_000, () -> nextTry = 0, () -> {
            if (MC.player != null && MC.level != null && MC.getConnection() != null) return true;
            // Never a second attempt while the first one is still loading, that takes long when all tests run at once.
            boolean idle = MC.screen instanceof TitleScreen || MC.screen instanceof DisconnectedScreen;
            if (idle && Wire.has("up") && System.currentTimeMillis() > nextTry) { // not before the server is there
                nextTry = System.currentTimeMillis() + 3000;
                String address = "127.0.0.1:" + port; // localhost could become an IPv6 address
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
