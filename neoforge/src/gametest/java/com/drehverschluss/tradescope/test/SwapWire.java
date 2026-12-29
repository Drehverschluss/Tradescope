package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.screen.SwapScreen;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** One of the two real clients of {@link SwapWireServer}: Dev1 asks, Dev2 accepts, both with real clicks over a slow connection. */
final class SwapWire {
    static final int PORT = 25598;
    private static Script s;
    private static boolean first;
    private static long nextTry;

    private SwapWire() {}

    /** Joins the server. */
    static void prepare(Script script) {
        s = script;
        first = MC.getUser().getName().equals("Dev1");
        ClientTests.use(s);
        Mods.set(null, SwapClientTests.class, "s", s);
        join();
    }

    static void script(Script script) {
        prepare(script);
        editor();
        foundItems();
        for (int delay : Wire.DELAYS) round(delay);
        s.act("no delay", () -> Delay.set(MC.getConnection().getConnection(), 0));
        s.pause(40);
        s.act("what this client shows", () -> Wire.write("inventory_" + MC.getUser().getName(), WireServer.inventory(MC.player)));
        // the connection of one of them breaks right after the confirmation
        window("lost");
        SwapClientTests.one(9);
        both("lost_offer", () -> !SwapClientTests.places(true).equals("[]") && !SwapClientTests.places(false).equals("[]"));
        quiet();
        if (first) {
            click(SwapClientTests.TRADE_BUTTON);
            s.act("cut", () -> MC.getConnection().getConnection().disconnect(Component.literal("cut by the test")));
            s.step("offline", () -> {}, () -> MC.level == null);
            join();
            s.act("back", () -> Wire.write("back", ""));
        } else {
            s.step("closed", 40_000, () -> {}, () -> MC.screen == null);
            s.act("reason", () -> s.check("the other one is told: " + SwapClientTests.chatLines().stream().limit(3).toList(), SwapClientTests.chatLines().stream().limit(4).anyMatch(line -> line.equals("Dev1 is gone, trade cancelled."))));
        }
        s.step("the server is done", 120_000, () -> {}, () -> Wire.has("done"));
    }

    private static void join() {
        s.step("join", 240_000, () -> nextTry = 0, () -> {
            if (MC.player != null && MC.level != null && MC.getConnection() != null) return true;
            boolean idle = MC.screen instanceof TitleScreen || MC.screen instanceof DisconnectedScreen;
            if (idle && Wire.has("up") && System.currentTimeMillis() > nextTry) { // not before the server is there
                nextTry = System.currentTimeMillis() + 3000;
                String address = "127.0.0.1:" + PORT;
                ConnectScreen.startConnecting(new TitleScreen(), MC, ServerAddress.parseString(address), new ServerData("tests", address, ServerData.Type.OTHER), false, null);
            }
            return false;
        });
        s.pause(60);
    }

    /** Dev1 gives a farmer new goods, with the item in the hand all the time. Dev2 buys them from the same farmer. */
    private static void editor() {
        EditorClientTests.use(s);
        if (first) {
            s.step("the trader", 60_000, () -> {}, () -> Wire.has("edit") && ClientTests.ready());
            s.pause(20);
            EditorClientTests.edit();
            click(() -> ClientInput.slot(9));
            click(EditorClientTests.row(1));
            s.act("still in the hand", () -> s.same("still in the hand", "" + MC.player.containerMenu.getCarried(), "5 minecraft:diamond"));
            EditorClientTests.type(1, "2", GLFW.GLFW_KEY_ENTER);
            click(EditorClientTests.SAVE);
            EditorClientTests.answer("answer.saved", 0);
            s.step("rolled", 20_000, () -> {}, () -> !com.drehverschluss.tradescope.client.ClientEditing.isWaiting(((com.drehverschluss.tradescope.client.screen.EditorScreen) MC.screen).getMenu()));
            click(EditorClientTests.BACK);
            s.step("the trade window", 20_000, () -> {}, ClientTests::ready);
            s.act("back in its slot", () -> s.same("back in its slot", MC.player.containerMenu.getCarried() + " " + MC.player.getInventory().getItem(9), "0 minecraft:air 5 minecraft:diamond"));
            s.pause(20);
            s.act("tell", () -> Wire.write("edited", WireServer.inventory(MC.player)));
        } else {
            s.step("the same trader", 120_000, () -> {}, () -> Wire.has("edit_buy") && ClientTests.ready());
            s.pause(20);
            click(() -> ClientInput.offer(1));
            s.pause(5);
            click(() -> new int[] {229, 80});
            s.step("bought", 20_000, () -> {}, () -> ClientTests.ready() && MC.player.getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) == 5);
            s.pause(20);
            s.act("tell", () -> Wire.write("edit_bought", WireServer.inventory(MC.player)));
        }
        s.step("closed by the server", 120_000, () -> {}, () -> MC.screen == null && Wire.has("edit_done"));
    }

    /** Each of them stands at a merchant of its own that buys found items: this client only gets to know what its own items are worth. */
    private static void foundItems() {
        String me = MC.getUser().getName();
        s.step("the merchant", 60_000, () -> {}, () -> Wire.has("found") && ClientTests.ready() && !known().stacks().isEmpty());
        s.pause(20);
        s.act("tell", () -> Wire.write("found_" + me, told()));
        s.act("slow connection", () -> Delay.set(MC.getConnection().getConnection(), 200));
        ClientTests.offerAll(9);
        click(() -> new int[] {229, 80});
        s.act("asked for it", () -> s.check("the request is on its way", !ClientTests.ready()));
        s.step("the answer", 20_000, () -> {}, () -> ClientTests.ready() && !MC.player.getInventory().items.get(9).isDamageableItem() && known().worths().stream().noneMatch(worth -> worth.slot() == 9));
        ClientTests.quiet(200);
        s.act("tell", () -> { Wire.write("found_after_" + me, told() + " " + WireServer.inventory(MC.player)); Delay.set(MC.getConnection().getConnection(), 0); });
        s.step("closed by the server", 60_000, () -> {}, () -> MC.screen == null);
    }

    private static com.drehverschluss.tradescope.client.ClientFound.Known known() {
        return MC.player.containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu ? com.drehverschluss.tradescope.client.ClientFound.of(menu) : com.drehverschluss.tradescope.client.ClientFound.of(null);
    }

    private static String told() {
        return known().worths().stream().map(worth -> worth.slot() + "=" + worth.value() + " " + known().stacks().get(known().worths().indexOf(worth)).getItem()).toList().toString();
    }

    /** Both clients wait for each other. */
    static void both(String name, BooleanSupplier until) {
        s.step(name, 60_000, () -> {}, until);
        s.act(name, () -> Wire.write(name + "_" + MC.getUser().getName(), ""));
        s.step(name + ", the other one", 60_000, () -> {}, () -> Wire.has(name + "_Dev1") && Wire.has(name + "_Dev2"));
    }

    static void click(Supplier<int[]> place) {
        ClientTests.clickAt(place, 0);
    }

    /** Any click on an item of the inventory: taken into the hand, half of it, or offered with Shift. */
    static void own(Supplier<int[]> place, java.util.Random random) {
        int[] at = place.get();
        ClientInput.move(at[0], at[1]);
        if (random.nextBoolean()) ClientInput.hold(GLFW.GLFW_KEY_LEFT_SHIFT);
        ClientInput.click(random.nextInt(4) == 0 ? 1 : 0);
        ClientInput.hold();
    }

    /** With something at the mouse nobody can trade. */
    static void putDown(java.util.function.IntFunction<Supplier<int[]>> slot) {
        if (MC.screen == null || MC.player.containerMenu.getCarried().isEmpty()) return;
        for (int i = 9; i < 36; i++) if (MC.player.getInventory().getItem(i).isEmpty()) {
            int[] at = slot.apply(i).get();
            ClientInput.move(at[0], at[1]);
            ClientInput.click(0);
            return;
        }
    }

    static void quiet() {
        s.step("quiet", 20_000, () -> {}, () -> !SwapClientTests.swap().isWaiting() && SwapClientTests.swap().seconds() == 0);
        s.pause(3);
    }

    /** Dev1 sneaks and right-clicks, Dev2 clicks on the word in the chat. */
    static void window(String name) {
        if (!first) s.act("empty chat", () -> MC.gui.getChat().clearMessages(false)); // before the other one knows that it can start
        both(name + "_ready", () -> MC.screen == null && Wire.has(name));
        s.pause(30);
        if (first) {
            s.act("sneak", () -> { MC.options.keyShift.setDown(true); MC.gui.getChat().clearMessages(false); });
            s.step("sneaking has arrived", () -> {}, () -> MC.player.isShiftKeyDown());
            s.pause(20);
            s.act("right click on the other player", () -> { s.check("looks at the other player: " + MC.hitResult, MC.hitResult instanceof net.minecraft.world.phys.EntityHitResult); Mods.call(MC, "startUseItem"); });
            s.act("stand up", () -> MC.options.keyShift.setDown(false));
        } else {
            s.step("the request", 40_000, () -> {}, () -> SwapClientTests.chatLines().stream().anyMatch(line -> line.contains("[Accept] [Decline]")));
            s.step("open the chat", () -> MC.setScreen(new ChatScreen("")), () -> MC.screen instanceof ChatScreen);
            s.pause(5);
            s.act("click on [Accept]", () -> { int[] at = SwapClientTests.clickable("accept"); ClientInput.move(at[0], at[1]); ClientInput.click(0); });
        }
        both(name + "_window", () -> MC.screen instanceof SwapScreen);
        s.act("covered", () -> s.check("nobody sees the other inventory yet", !SwapClientTests.swap().view().shown() && SwapClientTests.swap().theirs(9).isEmpty()));
        click(() -> new int[] {140, 50});
        both(name + "_shown", () -> SwapClientTests.swap().view().shown() && !SwapClientTests.swap().theirs(9).isEmpty());
        s.pause(5);
    }

    private static void round(int delay) {
        String name = "delay" + delay;
        window(name);
        s.act("slow connection", () -> Delay.set(MC.getConnection().getConnection(), delay));
        // the usual way
        for (int i = 0; i < (first ? 5 : 2); i++) SwapClientTests.one(9);
        both(name + "_offers", () -> SwapClientTests.places(false).equals(first ? "[2 minecraft:diamond]" : "[5 minecraft:emerald]"));
        quiet();
        if (first) click(SwapClientTests.TRADE_BUTTON);
        else {
            s.step("green", 20_000, () -> {}, () -> { Mods.call(MC.screen, "update"); return SwapClientTests.tradeButton().equals(SwapClientTests.GREEN); });
            click(SwapClientTests.TRADE_BUTTON);
        }
        both(name + "_traded", () -> SwapClientTests.swap().lines().stream().anyMatch(line -> line.kind() == com.drehverschluss.tradescope.network.swap.SwapTalk.Kind.DONE));
        // both click wildly, everything overlaps on its way
        java.util.Random random = new java.util.Random(first ? delay : delay + 1);
        for (int i = 0; i < 120; i++) {
            s.act("wild", () -> {
                if (!(MC.screen instanceof SwapScreen)) return;
                int what = random.nextInt(10);
                if (what < 3) {
                    own(SwapClientTests.own(random.nextInt(4) + 9), random);
                    return;
                }
                if (what > 6 && random.nextInt(3) > 0) putDown(SwapClientTests::own);
                int[] at = (what < 5 ? SwapClientTests.given(random.nextInt(3), true) : what < 6 ? SwapClientTests.theirs(9) : SwapClientTests.TRADE_BUTTON).get();
                ClientInput.move(at[0], at[1]);
                ClientInput.click(0);
            });
            s.pause(4);
        }
        s.act("empty hand", () -> putDown(SwapClientTests::own));
        // one offers and confirms, the other one changes at the last moment
        for (int i = 0; i < 3; i++) {
            SwapClientTests.one(9);
            both(name + "_race" + i, () -> true);
            quiet();
            if (first) for (int n = 0; n < 6; n++) { click(SwapClientTests.TRADE_BUTTON); s.pause(6); }
            else { click(SwapClientTests.TRADE_BUTTON); SwapClientTests.whole(10); }
        }
        both(name + "_quiet", () -> true);
        if (first) s.act("trade and close at once", () -> { int[] at = SwapClientTests.TRADE_BUTTON.get(); ClientInput.move(at[0], at[1]); ClientInput.click(0); ClientInput.key(GLFW.GLFW_KEY_ESCAPE); });
        s.step("closed", 30_000, () -> {}, () -> MC.screen == null);
        ClientTests.quiet(delay);
        s.act("fast again", () -> Delay.set(MC.getConnection().getConnection(), 0));
        s.pause(20);
        both(name + "_end", () -> true);
    }
}
