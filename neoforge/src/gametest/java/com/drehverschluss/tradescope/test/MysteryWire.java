package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientTrading;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import net.minecraft.client.Screenshot;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;

/** A real client on a dedicated server, see {@link MysteryWireServer}: sets up mystery goods with a right click, buys them, and looks at closed ones in the world. */
final class MysteryWire {
    private static Script s;

    private MysteryWire() {}

    private static boolean isOpen() {
        return MC.screen instanceof MysteryScreen && Mods.get(MC.screen, "waiting") == null;
    }

    static void script(Script script) {
        s = script;
        ClientTests.use(s);
        ClientWire.use(s, MysteryWireServer.PORT);
        ClientWire.join();
        s.step("the empty goods are in the hand", 60_000, () -> {}, () -> Mystery.isMystery(MC.player.getInventory().getItem(0)) && MC.player.isCreative() && MC.screen == null); // with many mods the window that waits for the terrain stays longer
        s.act("this client has no files of its own", () -> s.check("the client knows no content", !MysteryFiles.isKnown() && MysteryFiles.templates().isEmpty()));
        SettingsClientTests.onServer(s);
        s.act("right click", () -> { MC.player.getInventory().selected = 0; MC.player.setXRot(-80); });
        s.pause(10);
        s.act("right click", () -> MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND));
        s.step("window", 60_000, () -> {}, MysteryWire::isOpen);
        ClientTests.clickAt(() -> ClientInput.slot(9), 0);
        ClientTests.clickAt(() -> new int[] {122, 43}, 0);
        s.act("only a note", () -> s.check("the sword is still in the hand", MC.player.containerMenu.getCarried().is(net.minecraft.world.item.Items.DIAMOND_SWORD)));
        ClientTests.clickAt(() -> new int[] {150, 62}, 0);
        s.act("name", () -> ClientInput.type("Klinge"));
        ClientTests.clickAt(() -> new int[] {157, 105}, 0);
        s.step("tried on the server", 60_000, () -> {}, () -> isOpen() && Mods.get(MC.screen, "trial") != null);
        shot("wire_tried");
        ClientTests.clickAt(() -> new int[] {239, 84}, 0);
        s.step("saved", 60_000, () -> {}, () -> isOpen() && ((com.drehverschluss.tradescope.client.editor.MysteryDraft) Mods.get(MC.screen, "draft")).view.id().equals("config:klinge"));
        shot("wire_saved");
        s.act("close", () -> ClientInput.key(GLFW.GLFW_KEY_ESCAPE)); // with the sword in the hand
        s.step("the sword is back in its slot", 60_000, () -> {}, () -> MC.screen == null && MC.player.getInventory().getItem(9).is(net.minecraft.world.item.Items.DIAMOND_SWORD) && MC.player.inventoryMenu.getCarried().isEmpty());
        s.act("tell", () -> Wire.write("made", ""));
        // Bought with real clicks
        s.step("trade window", 60_000, () -> {}, () -> MC.screen instanceof TradeScreen screen && !ClientTrading.isWaiting(screen.getMenu()));
        s.pause(30);
        for (int offer : new int[] {0, 1, 2, 0}) ClientTests.clickAt(() -> ClientInput.offer(offer), 0);
        shot("wire_table");
        ClientTests.clickAt(() -> new int[] {229, 80}, 0);
        s.step("everything is open", 60_000, () -> {}, () -> MC.player.getInventory().items.stream().filter(stack -> Mystery.isLucky(stack)).count() == 4);
        s.pause(30);
        shot("wire_bought");
        s.act("tell", () -> Wire.write("bought", WireServer.inventory(MC.player)));
        // Closed ones in the world, also with shaders
        s.step("world", 60_000, () -> {}, () -> Wire.has("world") && MC.screen == null && MC.player.getInventory().items.stream().filter(Mystery::isMystery).count() == MysteryWireServer.PICTURES.size());
        s.step("the sun stands high", 30_000, () -> {}, () -> MC.level.getDayTime() % 24000 > 5000);
        s.pause(Integer.getInteger("tradescope.frames", 300));
        for (int slot : new int[] {0, 5, 7}) {
            s.act("hold", () -> MC.player.getInventory().selected = slot);
            s.pause(60);
            shot("wire_world_" + slot);
        }
        s.act("done", () -> Wire.write("done", ""));
        s.step("the server is gone", 60_000, () -> {}, () -> MC.level == null);
    }

    private static void shot(String name) {
        s.pause(8);
        s.act("picture", () -> Screenshot.grab(MC.gameDirectory, name + ".png", MC.getMainRenderTarget(), message -> {}));
        s.pause(3);
    }
}
