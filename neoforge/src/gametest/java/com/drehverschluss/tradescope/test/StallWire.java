package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.ClientTrading;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.stall.StallBlock;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** One of the two real clients of {@link StallWireServer}: Dev1 owns the stall, Dev2 is the customer. Real clicks, everything overlaps on its way over a slow connection. */
final class StallWire {
    static final int PORT = 25597;
    private static final int WILD = 150, STAFF = 250, WILD_PAUSE = 120;
    private static Script s;
    private static boolean owner;
    private static long nextTry, lastWild;

    private StallWire() {}

    static void script(Script script) {
        s = script;
        owner = MC.getUser().getName().equals("Dev1");
        ClientTests.use(s);
        Mods.set(null, StallClientTests.class, "s", s);
        StallClientTests.main = StallWireServer.MAIN;
        join();
        note("go");
        s.pause(40);
        lever(true);
        if (owner) s.act("on", () -> Wire.write("lever_Dev1", "")); // not before both have seen it
        else note("lever_Dev1");
        if (!owner) s.act("the lever", () -> MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atLowerCornerOf(StallWireServer.LEVER).add(1.88, 1.2, 0), Direction.NORTH, StallWireServer.LEVER.offset(1, 1, 0), false)));
        lever(false);
        s.act("seen", () -> s.check("this client has seen how it was switched off", controls().moved().containsKey("lever") && !controls().moved().get("lever").atOnce()));
        if (owner) {
            open();
            StallClientTests.press(StallClientTests.SELL_MYSELF);
            goods();
            // Only one of them is unlocked, by a command of the server
            for (String look : new String[] {"wither", "end"}) s.step("choose " + look, 30_000, () -> ClientStall.chooseSkin(((StallScreen) MC.screen).getMenu(), SkinTests.own(look)), StallClientTests::idle);
            s.act("goods", () -> Wire.write("goods_Dev1", ""));
        }
        note("goods_Dev1");
        seesSkin("everybody sees the skin");
        for (int delay : StallWireServer.DELAYS) round(delay);
        s.act("no delay", () -> Delay.set(MC.getConnection().getConnection(), 0));
        s.pause(60);
        s.act("what this client shows", () -> Wire.write("inventory_" + MC.getUser().getName(), WireServer.inventory(MC.player)));
        note("cut");
        s.pause(40);
        if (!owner) {
            open();
            tradeOnce();
            s.act("cut", () -> MC.getConnection().getConnection().disconnect(Component.literal("cut by the test")));
            s.step("offline", () -> {}, () -> MC.level == null);
            join();
            s.act("back", () -> Wire.write("back_Dev2", ""));
        }
        note("last");
        if (!owner) {
            s.pause(40);
            open();
            sellOnce();
        }
        s.step("the server dies", 120_000, () -> {}, () -> MC.level == null);
        join();
        note("again");
        lever(false);
        s.act("not seen", () -> s.check("after the crash it is off, and nobody sees or hears it happen", controls().moved().isEmpty()));
        seesSkin("the skin after the crash");
        if (!owner) s.act("unlocked while offline", () -> s.check("Dev2 has the Nether, unlocked while the player was offline", com.drehverschluss.tradescope.client.ClientSkins.has(SkinTests.own("nether")) && !com.drehverschluss.tradescope.client.ClientSkins.has(SkinTests.own("end"))));
        if (!owner) {
            s.pause(40);
            open();
            sellOnce();
            s.step("answer", 30_000, () -> {}, ClientTests::ready);
            s.act("traded", () -> { s.check("the trade after the restart is settled", ClientTrading.state(((TradeScreen) MC.screen).getMenu()).orElseThrow().revision() == 1); Wire.write("traded_Dev2", ""); });
        }
        for (String kind : StallWireServer.STAFF_KINDS) for (int delay : StallWireServer.STAFF_DELAYS) {
            note(kind + delay);
            s.act("slow connection", () -> Delay.set(MC.getConnection().getConnection(), delay));
            Random random = new Random(owner ? delay : delay + 1);
            for (int i = 0; i < STAFF; i++) {
                boolean away = !owner && i / 20 % 2 == 1; // nobody lets it go while somebody trades with it, so the customer goes away now and then
                s.step("a merchant at the stall", 10_000, () -> { if (!away) staff(random); else if (MC.screen != null) MC.player.closeContainer(); lastWild = System.currentTimeMillis(); }, () -> System.currentTimeMillis() - lastWild > WILD_PAUSE);
            }
            s.step("closed", 60_000, () -> { if (MC.screen != null) MC.player.closeContainer(); }, () -> MC.screen == null);
            ClientTests.quiet(delay);
            s.act("fast again", () -> Delay.set(MC.getConnection().getConnection(), 0));
            s.pause(60);
            s.act("what this client shows", () -> Wire.write(kind + "end" + delay + "_" + MC.getUser().getName(), WireServer.inventory(MC.player)));
        }
        s.step("the server is done", 120_000, () -> {}, () -> Wire.has("done"));
    }

    private static com.drehverschluss.tradescope.stall.ControlLog controls() {
        return MC.level != null && MC.level.getBlockEntity(StallWireServer.LEVER) instanceof com.drehverschluss.tradescope.stall.StallEntity stall && !stall.tier().controls().isEmpty() ? stall.controls() : null;
    }

    private static void lever(boolean on) {
        s.step("both see that the lever is " + (on ? "on" : "off"), 30_000, () -> {}, () -> controls() != null && controls().isOn("lever") == on);
    }

    /** The main part may be anywhere around: the stall was turned. */
    private static void seesSkin(String what) {
        s.step(what, 30_000, () -> {}, () -> {
            for (BlockPos pos : BlockPos.betweenClosed(StallWireServer.MAIN.offset(-3, 0, -3), StallWireServer.MAIN.offset(3, 0, 3)))
                if (MC.level.getBlockEntity(pos) instanceof com.drehverschluss.tradescope.stall.StallEntity stall) return stall.look().data().visible().form().equals(SkinTests.own("end"));
            return false;
        });
    }

    private static void note(String name) {
        s.step("wait for " + name, 200_000, () -> {}, () -> Wire.has(name));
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

    /** The main part or any other one: the stall may have been turned. */
    private static boolean click() {
        for (BlockPos pos : BlockPos.betweenClosed(StallWireServer.MAIN.offset(-2, 0, -2), StallWireServer.MAIN.offset(2, 0, 2))) {
            if (!(MC.level.getBlockState(pos).getBlock() instanceof StallBlock)) continue;
            MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, Aim.at(MC.level, pos));
            return true;
        }
        return false;
    }

    private static boolean isOpen() {
        return owner ? StallClientTests.idle() : ClientTests.ready();
    }

    private static void open() {
        s.step("the client sees the stall", 60_000, () -> {}, () -> { if (MC.screen != null && !isOpen()) return false; return isOpen() || click(); });
        s.step("the window", 60_000, () -> {}, StallWire::isOpen);
        s.pause(10);
    }

    private static void goods() {
        StallClientTests.carry(9, StallClientTests.line("goods"));
        StallClientTests.carry(10, StallClientTests.PRICE);
        StallClientTests.turnWheel(StallClientTests.PRICE, -29);
        StallClientTests.press(StallClientTests.SAVE);
        StallClientTests.carry(12, StallClientTests.line("goods"));
        StallClientTests.carry(11, StallClientTests.PRICE);
        StallClientTests.turnWheel(StallClientTests.PRICE, -38);
        StallClientTests.press(StallClientTests.SAVE);
        StallClientTests.carry(14, StallClientTests.line("wish"));
        StallClientTests.carry(11, StallClientTests.PRICE);
        StallClientTests.turnWheel(StallClientTests.PRICE, -39);
        StallClientTests.press(StallClientTests.SAVE);
        StallClientTests.press(StallClientTests.FILL);
    }

    /** What fits is never on the table by itself: Shift and a click on the item, one on the button. */
    private static void sellOnce() {
        ClientTests.offerAll(9);
        s.pause(10);
        ClientTests.clickAt(StallClientTests.TRADE, 0);
    }

    private static void tradeOnce() {
        ClientTests.clickAt(() -> ClientInput.offer(0), 0);
        ClientTests.clickAt(StallClientTests.TRADE, 0);
    }

    private static void round(int delay) {
        s.act("slow connection", () -> Delay.set(MC.getConnection().getConnection(), delay));
        Random random = new Random(owner ? delay : delay + 1);
        for (int i = 0; i < WILD; i++) {
            // By the clock: steps run once a frame, and with a high frame rate all of them would be over before a single answer has come.
            s.step("wild", 10_000, () -> { wild(random); lastWild = System.currentTimeMillis(); }, () -> System.currentTimeMillis() - lastWild > WILD_PAUSE);
        }
        s.step("closed", 60_000, () -> { if (MC.screen != null) MC.player.closeContainer(); }, () -> MC.screen == null);
        ClientTests.quiet(delay);
        s.act("fast again", () -> Delay.set(MC.getConnection().getConnection(), 0));
        s.pause(40);
        s.act("end", () -> Wire.write("end" + delay + "_" + MC.getUser().getName(), ""));
        note("end" + delay + "_Dev1");
        note("end" + delay + "_Dev2");
        s.pause(20);
    }

    /** The owner takes the villager in and lets it go again and again, while both trade with it. */
    private static void staff(Random random) {
        ClientInput.hold();
        int what = random.nextInt(100);
        if (MC.screen == null) { if (owner || what < 30) click(); }
        else if (MC.screen instanceof StallScreen) {
            boolean there = Mods.get(MC.screen, "page").getClass().getSimpleName().equals("StallWorkerPage");
            if (what < 5) ClientInput.key(GLFW.GLFW_KEY_ESCAPE);
            else if (there) hit((what < 85 ? StallStaffClientTests.DISMISS : StallStaffClientTests.TO_TRADE).get(), 0);
            else hit(StallStaffClientTests.takeIn(0).get(), 0);
        } else if (MC.screen instanceof TradeScreen) {
            if (what < (owner ? 40 : 80)) {
                hit(new int[] {60, 43}, 0);
                hit(StallClientTests.TRADE.get(), 0);
            }
            else if (what < 90 && owner) hit(new int[] {265, 12}, 0); // back to the page of the owner, nothing for a customer
            else ClientInput.key(GLFW.GLFW_KEY_ESCAPE);
        } else MC.player.closeContainer();
    }

    private static void wild(Random random) {
        ClientInput.hold();
        if (MC.screen == null) {
            click();
            return;
        }
        int what = random.nextInt(100);
        if (MC.screen instanceof StallScreen) {
            Object dialog = Mods.get(MC.screen, "dialog");
            if (dialog != null) { // take the changes back and go on
                ((net.minecraft.client.gui.components.AbstractWidget) ((List<?>) Mods.call(dialog, "buttons")).get(1)).onClick(0, 0);
                return;
            }
            if (Mods.get(MC.screen, "page") != StallClientTests.sellPage()) {
                hit(what < 40 ? StallClientTests.TURN.get() : StallClientTests.BACK.get(), 0);
                return;
            }
            if (what < 18) {
                hit(ClientInput.slot(9 + random.nextInt(9)), random.nextInt(2));
                hit(new int[] {17, 43 + 18 * random.nextInt(6)}, random.nextInt(4) == 0 ? 1 : 0);
            } else if (what < 30) { // goods and earnings into the hand, and sometimes back at once
                int[] at = random.nextInt(3) > 0 ? StallClientTests.GOODS.get() : new int[] {221 + 18 * random.nextInt(2), 43};
                if (random.nextInt(4) == 0) ClientInput.hold(StallClientTests.SHIFT);
                hit(at, random.nextInt(2));
                ClientInput.hold();
                if (random.nextBoolean()) hit(random.nextBoolean() ? at : ClientInput.slot(9 + random.nextInt(27)), random.nextInt(2));
            } else if (what < 36) {
                ClientInput.hold(StallClientTests.SHIFT);
                hit(ClientInput.slot(9 + random.nextInt(9)), 0);
                ClientInput.hold();
            } else if (what < 45) hit(StallClientTests.FILL.get(), 0);
            else if (what < 52) hit(StallClientTests.TAKE.get(), 0);
            else if (what < 62) hit(StallClientTests.COLLECT.get(), 0);
            else if (what < 72) hit(new int[] {60, 43 + 18 * random.nextInt(6)}, 0);
            else if (what < 80) { int[] at = StallClientTests.PRICE.get(); ClientInput.move(at[0], at[1]); ClientInput.wheel(random.nextBoolean() ? 1 : -1); }
            else if (what < 94) hit(StallClientTests.SAVE.get(), 0);
            else if (what < 96) hit(StallClientTests.SET_UP.get(), 0);
            else ClientInput.key(GLFW.GLFW_KEY_ESCAPE);
        } else if (MC.screen instanceof TradeScreen) {
            if (what < 45) hit(new int[] {60, 43 + 18 * random.nextInt(5)}, 0);
            else if (what < 60) SwapWire.own(() -> ClientInput.slot(9 + random.nextInt(6)), random);
            else if (what < 92) { if (random.nextInt(4) > 0) SwapWire.putDown(i -> () -> ClientInput.slot(i)); hit(StallClientTests.TRADE.get(), 0); if (random.nextInt(4) == 0) hit(StallClientTests.TRADE.get(), 0); }
            else if (what < 96) hit(ClientInput.given(0), 0);
            else ClientInput.key(GLFW.GLFW_KEY_ESCAPE);
        } else MC.player.closeContainer();
    }

    private static void hit(int[] at, int button) {
        ClientInput.move(at[0], at[1]);
        ClientInput.click(button);
    }
}
