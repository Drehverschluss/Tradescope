package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import java.util.Random;
import java.util.function.Supplier;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;

/** One of the two real clients of {@link MoneyWireServer}. Real clicks and digits over a slow connection. */
final class MoneyWire {
    private static final Supplier<int[]> BAG = () -> new int[] {192, 223 + down()};
    static final Supplier<int[]> TRADE = () -> new int[] {215, 242 + down()};
    private static Script s;
    private static boolean first;

    private MoneyWire() {}

    static void script(Script script) {
        s = script;
        first = MC.getUser().getName().equals("Dev1");
        SwapWire.prepare(s);
        players();
        shop();
        s.step("the server is done", 120_000, () -> {}, () -> Wire.has("done"));
    }

    private static int down() {
        return ((int) Mods.call(MC.screen, "chatRows") - 4) * 11;
    }

    private static void tell(String name, Supplier<Object> text) {
        s.act("tell", () -> Wire.write(name + "_" + MC.getUser().getName(), "" + text.get()));
    }

    private static void key(int key) {
        s.act("key", () -> { if (MC.screen != null) ClientInput.key(key); });
        s.pause(1);
    }

    private static void digits(String digits) {
        for (char one : digits.toCharArray()) key(one);
        key(GLFW.GLFW_KEY_ENTER);
    }

    private static void delay(int delay) {
        s.act("slow connection", () -> Delay.set(MC.getConnection().getConnection(), delay));
    }

    /** What this client believes at last. */
    private static void shows(String what) {
        ClientTests.quiet(200);
        delay(0);
        s.pause(100);
        tell(what + "_shows", () -> ClientPurse.wallet().money() + " " + WireServer.inventory(MC.player));
    }

    // ---------------------------------------------------------------- two players

    private static void players() {
        SwapWire.window("money");
        delay(150);
        if (first) for (int i = 0; i < 5; i++) SwapClientTests.one(9);
        else {
            SwapWire.click(BAG);
            digits("12");
        }
        SwapWire.both("money_offers", () -> first ? SwapClientTests.swap().view().theirMoney() == 1200 : SwapClientTests.places(false).equals("[5 minecraft:emerald]"));
        SwapWire.quiet();
        if (!first) s.step("green", 20_000, () -> {}, () -> { Mods.call(MC.screen, "update"); return SwapClientTests.swap().view().theyReady(); });
        SwapWire.click(TRADE);
        SwapWire.both("money_traded", () -> SwapClientTests.swap().lines().stream().anyMatch(line -> line.kind() == SwapTalk.Kind.DONE));
        s.step("the purse", () -> {}, () -> ClientPurse.wallet().money() == (first ? 1900 : 100));
        // Both change everything all the time, and agree in between.
        Random random = new Random(first ? 1 : 2);
        for (int i = 0; i < 170; i++) {
            s.act("wild", () -> {
                if (!(MC.screen instanceof SwapScreen)) return;
                int what = random.nextInt(12);
                if (what < 2) {
                    SwapWire.own(SwapClientTests.own(9 + random.nextInt(2)), random);
                    return;
                }
                if (what > 4 && random.nextInt(3) > 0) SwapWire.putDown(SwapClientTests::own);
                int[] at = (what < 3 ? SwapClientTests.given(0, true) : what < 5 ? BAG : TRADE).get();
                ClientInput.move(at[0], at[1]);
                ClientInput.click(0);
                if (what < 3 || what > 4) return;
                ClientInput.key('0' + random.nextInt(10));
                ClientInput.key(GLFW.GLFW_KEY_TAB);
                ClientInput.key('0' + random.nextInt(10));
                ClientInput.key(GLFW.GLFW_KEY_ENTER);
            });
            s.pause(random.nextInt(8) == 0 ? 600 : 6);
        }
        ClientTests.quiet(150);
        s.act("close", () -> { if (first && MC.screen != null) MC.screen.onClose(); });
        s.step("closed", 30_000, () -> {}, () -> MC.screen == null);
        shows("players");
        tell("swapped", () -> true);
    }

    // ---------------------------------------------------------------- a shop

    private static void shop() {
        s.step("the shop", 60_000, () -> {}, () -> Wire.has("shop") && MC.level.getBlockEntity(MoneyWireServer.MAIN) instanceof com.drehverschluss.tradescope.stall.StallEntity);
        s.pause(60);
        StallClientTests.main = MoneyWireServer.MAIN;
        s.step("open", () -> MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, Aim.at(MC.level, MoneyWireServer.MAIN)), () -> first ? MC.screen instanceof TradeScreen || MC.screen instanceof StallScreen : ClientTests.ready());
        s.pause(20);
        s.act("the own window", () -> { if (MC.screen instanceof TradeScreen screen && first) com.drehverschluss.tradescope.client.ClientStall.keep(screen.getMenu()); });
        s.step("it is there", () -> {}, () -> first ? StallClientTests.idle() : ClientTests.ready());
        SwapWire.both("shop_open", () -> true);
        delay(100);
        Random random = new Random(first ? 3 : 4);
        for (int i = 0; i < 90; i++) {
            s.act("wild", () -> { if (first) own(random); else buy(random); });
            s.pause(random.nextInt(4) == 0 ? 250 : 40);
        }
        SwapWire.both("shop_quiet", () -> true);
        ClientTests.quiet(100);
        // At the end everything goes back, one after the other.
        if (first) for (Supplier<int[]> place : java.util.List.of(StallClientTests.COLLECT, StallClientTests.COLLECT)) {
            s.act("small window", () -> { if (MC.screen instanceof StallScreen) Mods.call(Mods.get(StallClientTests.sellPage(), "small"), "close"); });
            SwapWire.click(place);
            s.pause(120);
        }
        s.act("close", () -> { if (MC.screen instanceof StallScreen screen) Mods.call(screen, "leave"); else if (MC.screen != null) MC.screen.onClose(); });
        s.step("closed", 30_000, () -> {}, () -> MC.screen == null);
        SwapWire.both("shop_closed", () -> true);
        shows("shop");
        tell("shopped", () -> true);
    }

    private static void at(Supplier<int[]> place) {
        int[] at = place.get();
        ClientInput.move(at[0], at[1]);
        ClientInput.click(0);
    }

    /** Another price, money in and out, collecting: while the customer trades. */
    private static void own(Random random) {
        if (!(MC.screen instanceof StallScreen)) return;
        int what = random.nextInt(8);
        at(StallClientTests.line(what < 3 ? 0 : 1));
        boolean shift = random.nextBoolean();
        switch (what) {
            case 0, 1, 2, 3 -> {
                at(StallClientTests.PRICE);
                ClientInput.key(GLFW.GLFW_KEY_TAB);
                ClientInput.key('1' + random.nextInt(9));
                ClientInput.key(GLFW.GLFW_KEY_ENTER);
                at(StallClientTests.SAVE);
            }
            case 4, 5 -> pay(() -> new int[] {157, 73}, shift);
            case 6 -> { if (((com.drehverschluss.tradescope.network.stall.StallView) Mods.get(MC.screen, "view")).rows().getLast().paid() > 0) pay(() -> new int[] {157, 89}, shift); } // the same button removes an empty row
            default -> at(StallClientTests.COLLECT);
        }
    }

    private static void pay(Supplier<int[]> button, boolean shift) {
        if (shift) ClientInput.hold(GLFW.GLFW_KEY_LEFT_SHIFT);
        at(button);
        ClientInput.hold();
        if (!shift) ClientInput.key(GLFW.GLFW_KEY_ENTER);
    }

    private static void buy(Random random) {
        if (!(MC.screen instanceof TradeScreen)) return;
        for (int n = random.nextInt(4); n >= 0; n--) {
            if (random.nextBoolean()) at(() -> ClientInput.offer(0));
            else SwapWire.own(() -> ClientInput.slot(9 + random.nextInt(27)), random);
        }
        if (random.nextInt(4) > 0) SwapWire.putDown(i -> () -> ClientInput.slot(i));
        at(StallClientTests.TRADE);
    }
}
