package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** One of the two real clients of {@link TogetherWireServer}: a shop whose owner is there and is not there, a connection that breaks at every point of a trade, and one last piece for two. */
final class TogetherWire {
    private static final Supplier<int[]> BAG = () -> new int[] {192, 223 + ((int) Mods.call(MC.screen, "chatRows") - 4) * 11};
    private static Script s;
    private static boolean first;

    private TogetherWire() {}

    static void script(Script script) {
        s = script;
        first = MC.getUser().getName().equals("Dev1");
        SwapWire.prepare(s);
        shop();
        trade();
        for (int side = 0; side < 2; side++) for (int step = 0; step < TogetherWireServer.STEPS.length; step++) broken(side, step);
        lastPiece();
        s.step("the server is done", 120_000, () -> {}, () -> Wire.has("done"));
    }

    private static void note(String name) {
        s.step("wait for " + name, 200_000, () -> {}, () -> Wire.has(name));
    }

    private static void tell(String name) {
        s.act("tell", () -> Wire.write(name + "_" + MC.getUser().getName(), MC.player == null ? "" : ClientPurse.wallet().money() + " " + WireServer.inventory(MC.player)));
    }

    private static void key(int key) {
        s.act("key", () -> { if (MC.screen != null) ClientInput.key(key); });
        s.pause(1);
    }

    /** A picture with everything around the window, too: the message at the edge belongs to it. */
    private static void shot(String name) {
        s.pause(30);
        ClientTests.shot("together_" + name + "_" + (first ? "Dev1" : "Dev2"));
    }

    // ---------------------------------------------------------------- a shop

    private static void open() {
        s.step("the shop", 60_000, () -> {}, () -> MC.level.getBlockEntity(TogetherWireServer.MAIN) instanceof com.drehverschluss.tradescope.stall.StallEntity);
        s.pause(40);
        StallClientTests.main = TogetherWireServer.MAIN;
        s.step("open", 30_000, () -> MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, Aim.at(MC.level, TogetherWireServer.MAIN)), () -> MC.screen instanceof TradeScreen ? ClientTests.ready() : MC.screen instanceof StallScreen);
        s.pause(20);
    }

    /** So many bundles of the first row. */
    private static void buy(int row, int times) {
        for (int i = 0; i < times; i++) SwapWire.click(() -> ClientInput.offer(row));
        s.pause(5);
    }

    private static void close() {
        s.step("closed", 30_000, () -> { if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null);
        s.pause(20);
    }

    private static void shop() {
        note("shop");
        if (first) { // stands beside it and only watches
            note("bought_online_Dev2");
            shot("owner_online_gets_the_message");
            tell("saw_online");
            note("offline");
            s.act("leave", () -> MC.getConnection().getConnection().disconnect(Component.literal("the owner has gone to bed")));
            s.step("offline", () -> {}, () -> MC.level == null);
            note("owner_back");
            SwapWire.join();
            s.pause(60);
            shot("owner_back_gets_the_message");
            open();
            s.act("the own window", () -> { if (MC.screen instanceof TradeScreen screen) com.drehverschluss.tradescope.client.ClientStall.keep(screen.getMenu()); });
            s.step("it is there", 30_000, () -> {}, StallClientTests::idle);
            shot("earnings_before");
            SwapWire.click(StallClientTests.COLLECT);
            s.step("collected", 30_000, () -> {}, () -> StallClientTests.idle() && ClientPurse.wallet().money() == TogetherWireServer.INCOME);
            shot("earnings_collected");
            s.act("close", () -> Mods.call(MC.screen, "leave"));
            s.step("closed", 30_000, () -> {}, () -> MC.screen == null);
            tell("collected");
        } else {
            open();
            buy(0, 3);
            shot("customer_owner_online");
            SwapWire.click(StallClientTests.TRADE);
            s.step("bought", 30_000, () -> {}, () -> ClientTests.ready() && MC.player.getInventory().countItem(Items.BREAD) == 3);
            close();
            tell("bought_online");
            note("without_the_owner");
            open();
            buy(0, 4);
            buy(1, 1);
            shot("customer_owner_offline");
            SwapWire.click(StallClientTests.TRADE);
            s.step("bought", 30_000, () -> {}, () -> ClientTests.ready() && MC.player.getInventory().countItem(Items.BREAD) == 7 && MC.player.getInventory().countItem(Items.DIAMOND) == 1);
            close();
            tell("bought_offline");
        }
    }

    // ---------------------------------------------------------------- two players and coins

    /** Dev1 sneaks and right-clicks. */
    private static void ask(String name) {
        if (!first) s.act("empty chat", () -> MC.gui.getChat().clearMessages(false));
        SwapWire.both(name + "_ready", () -> MC.screen == null && Wire.has(name));
        s.pause(30);
        if (first) {
            s.act("sneak", () -> { MC.options.keyShift.setDown(true); MC.gui.getChat().clearMessages(false); });
            s.step("sneaking has arrived", () -> {}, () -> MC.player.isShiftKeyDown());
            s.pause(20);
            // Right after joining again the other one is not there yet, or looked at only a moment later.
            s.step("sees the other player", 30_000, () -> {}, () -> MC.hitResult instanceof net.minecraft.world.phys.EntityHitResult);
            s.act("right click on the other player", () -> { s.check("looks at the other player: " + MC.hitResult, MC.hitResult instanceof net.minecraft.world.phys.EntityHitResult); Mods.call(MC, "startUseItem"); });
            s.act("stand up", () -> MC.options.keyShift.setDown(false));
        } else s.step("the request", 40_000, () -> {}, () -> SwapClientTests.chatLines().stream().anyMatch(line -> line.contains("[Accept] [Decline]")));
    }

    private static void accept(String name) {
        if (!first) {
            s.step("open the chat", () -> MC.setScreen(new ChatScreen("")), () -> MC.screen instanceof ChatScreen);
            s.pause(5);
            s.act("click on [Accept]", () -> { int[] at = SwapClientTests.clickable("accept"); ClientInput.move(at[0], at[1]); ClientInput.click(0); });
        }
        SwapWire.both(name + "_window", () -> MC.screen instanceof SwapScreen);
    }

    private static void show(String name) {
        SwapWire.click(() -> new int[] {140, 50});
        SwapWire.both(name + "_shown", () -> SwapClientTests.swap().view().shown());
        s.pause(5);
    }

    /** 5 emeralds for 1200 bronze. */
    private static void offers(String name) {
        if (first) for (int i = 0; i < 5; i++) SwapClientTests.one(9);
        else {
            SwapWire.click(BAG);
            key('1');
            key('2');
            key(GLFW.GLFW_KEY_ENTER);
        }
        SwapWire.both(name + "_offers", () -> first ? SwapClientTests.swap().view().theirMoney() == 1200 : SwapClientTests.places(false).equals("[5 minecraft:emerald]"));
    }

    private static void trade() {
        ask("trade");
        accept("trade");
        show("trade");
        offers("trade");
        SwapWire.quiet();
        shot("players_coins_offered");
        if (!first) s.step("green", 20_000, () -> {}, () -> { Mods.call(MC.screen, "update"); return SwapClientTests.swap().view().theyReady(); });
        SwapWire.click(MoneyWire.TRADE);
        SwapWire.both("trade_done", () -> SwapClientTests.swap().lines().stream().anyMatch(line -> line.kind() == SwapTalk.Kind.DONE));
        shot("players_coins_traded");
        if (first) s.act("close", () -> MC.screen.onClose());
        s.step("closed", 30_000, () -> {}, () -> MC.screen == null);
        s.pause(20);
        tell("trade_end");
    }

    /** @param side who loses the connection, 0: Dev1 */
    private static void broken(int side, int step) {
        String name = "broken_" + side + "_" + step;
        boolean mine = first == (side == 0);
        ask(name);
        if (step == 0) { end(name, mine); return; }
        accept(name);
        if (step == 1) { end(name, mine); return; }
        show(name);
        if (step == 2) { end(name, mine); return; }
        offers(name);
        if (step == 3) { end(name, mine); return; }
        SwapWire.quiet();
        switch (step) {
            case 4 -> { if (mine) SwapWire.click(MoneyWire.TRADE); } // agrees, and is gone
            case 5 -> { // only the other one has agreed
                if (!mine) SwapWire.click(MoneyWire.TRADE);
                else s.step("the other one has agreed", 20_000, () -> {}, () -> SwapClientTests.swap().view().theyReady());
            }
            case 6 -> { // the second yes and the end of the connection in the same moment
                if (!mine) SwapWire.click(MoneyWire.TRADE);
                else {
                    s.step("the other one has agreed", 20_000, () -> {}, () -> SwapClientTests.swap().view().theyReady());
                    s.act("yes and gone", () -> { int[] at = MoneyWire.TRADE.get(); ClientInput.move(at[0], at[1]); ClientInput.click(0); MC.getConnection().getConnection().disconnect(Component.literal("cut by the test")); });
                }
            }
            default -> { // both at once, and one is gone
                SwapWire.both(name + "_now", () -> true);
                s.act("yes", () -> { int[] at = MoneyWire.TRADE.get(); ClientInput.move(at[0], at[1]); ClientInput.click(0); if (mine) MC.getConnection().getConnection().disconnect(Component.literal("cut by the test")); });
            }
        }
        end(name, mine);
    }

    private static void end(String name, boolean mine) {
        if (mine) {
            s.act("cut", () -> { if (MC.getConnection() != null) MC.getConnection().getConnection().disconnect(Component.literal("cut by the test")); });
            s.step("offline", () -> {}, () -> MC.level == null);
            if (name.equals("broken_0_4") || name.equals("broken_1_3")) shot(name);
            SwapWire.join();
        } else {
            s.step("the window closes for the other one", 40_000, () -> {}, () -> { if (MC.screen instanceof ChatScreen) MC.setScreen(null); return MC.screen == null && Wire.has(name + "_gone"); });
            if (name.equals("broken_0_4") || name.equals("broken_1_3")) shot(name);
        }
        s.pause(40);
        tell(name + "_end");
        note(name + "_counted");
    }

    // ---------------------------------------------------------------- one piece, two customers

    private static void lastPiece() {
        for (int round = 0; round < TogetherWireServer.ROUNDS; round++) {
            String name = "last_" + round;
            note(name);
            if (round == 0) s.pause(60);
            open();
            buy(0, 1);
            if (round == 0) shot("last_piece_before");
            SwapWire.both(name + "_table", () -> true);
            SwapWire.click(StallClientTests.TRADE);
            s.step("an answer", 30_000, () -> {}, ClientTests::ready);
            s.pause(30);
            if (round == 0) shot("last_piece_after");
            close();
            tell(name + "_end");
            note(name + "_counted");
        }
    }
}
