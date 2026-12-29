package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.hold;
import static com.drehverschluss.tradescope.test.ClientInput.key;
import static com.drehverschluss.tradescope.test.ClientInput.wheel;
import static com.drehverschluss.tradescope.test.ClientTests.at;
import static com.drehverschluss.tradescope.test.ClientTests.clickAt;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.screen.InventoryPurse;
import com.drehverschluss.tradescope.client.screen.PurseWindow;
import com.drehverschluss.tradescope.compat.gearscope.GearscopeCompat;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** A real client with Gearscope on a dedicated server, see {@link GearscopeWireServer}. Also starts without that mod and with one that is too old: then there is only the purse in the inventory of the game. */
final class GearscopeWire {
    private static final String SCREEN = "com.drehverschluss.gearscope.client.GearscopeScreen", TOGGLE = "com.drehverschluss.gearscope.core.RenderToggleSlot", STYLES = "com.drehverschluss.gearscope.client.style.GearscopeStyles",
        LAYOUT = "com.drehverschluss.gearscope.core.GearscopeLayout", SERVICES = "com.drehverschluss.gearscope.core.GearscopeServices";
    private static Script s;
    private static Screen last;
    private static long money;

    private GearscopeWire() {}

    static void script(Script script) {
        s = script;
        ClientTests.use(s);
        ClientWire.use(s, GearscopeWireServer.PORT);
        ClientWire.join();
        s.step("things", 60_000, () -> {}, () -> Wire.has("things") && ClientPurse.wallet().money() == 500 && MC.screen == null);
        s.pause(20);
        boolean supported = Mods.loaded("gearscope") && GearscopeCompat.isSupported();
        s.act("versions", () -> { TestMod.LOG.info("[INFO] Gearscope: {}, supported: {}", Mods.loaded("gearscope"), supported); s.same("a place for the purse", InventoryPurse.host != null, supported); });
        if (supported) {
            open();
            places();
            money();
            covered();
            styles();
            otherMenu();
            switching();
            otherPurse();
            pictures();
        } else if (Mods.loaded("gearscope")) {
            open();
            s.act("no purse", () -> s.check("no purse in the old Gearscope", !InventoryPurse.isHosted(MC.screen) && !isOpen()));
            for (int[] place : new int[][] {{234, 26}, {200, 80}}) clickAt(() -> place, 0);
            s.act("no purse", () -> s.check("a click there opens nothing", !isOpen()));
        }
        close();
        inventory();
        s.act("done", () -> Wire.write("done", ClientPurse.wallet().money() + " " + WireServer.inventory(MC.player)));
        s.step("the server is gone", 60_000, () -> {}, () -> MC.level == null);
    }

    // ---------------------------------------------------------------- helpers

    private static AbstractContainerScreen<?> screen() {
        return (AbstractContainerScreen<?>) MC.screen;
    }

    private static boolean isGearscope() {
        return Mods.loaded("gearscope") && Mods.type(SCREEN).isInstance(MC.screen);
    }

    private static PurseWindow window() {
        return (PurseWindow) Mods.get(InventoryPurse.class, "WINDOW");
    }

    private static boolean isOpen() {
        return window().isOpen();
    }

    private static void open() {
        s.step("Gearscope", () -> PacketDistributor.sendToServer((CustomPacketPayload) Mods.create("com.drehverschluss.gearscope.network.OpenGearscopePayload")), GearscopeWire::isGearscope);
        s.pause(20);
    }

    private static void close() {
        s.act("close", () -> { hold(); for (int i = 0; i < 8 && MC.screen != null; i++) MC.screen.onClose(); });
        s.step("closed", () -> {}, () -> MC.screen == null);
        s.pause(10);
    }

    private static void ask(String note) {
        s.step(note, 60_000, () -> Wire.write(note, ""), () -> Wire.has(note + "_done"));
    }

    private static InventoryPurse.Button button() {
        return InventoryPurse.host.button(MC.screen);
    }

    /** From the corner of the window behind it, like every place for {@link ClientInput#move}. */
    private static final Supplier<int[]> BAG = () -> new int[] {button().x() - screen().getGuiLeft() + 6, button().y() - screen().getGuiTop() + 6};

    /** @param row -1 for "Take out", -2 for "Put in" */
    private static Supplier<int[]> small(int row, boolean up) {
        return () -> new int[] {(int) Mods.get(window(), "x") - screen().getGuiLeft() + (row < 0 ? 33 : 53), (int) Mods.get(window(), "y") - screen().getGuiTop() + (row == -1 ? 61 : row == -2 ? 78 : 5 + row * 16 + (up ? 3 : 11))};
    }

    private static Supplier<int[]> slot(int index) {
        return () -> new int[] {screen().getMenu().slots.get(index).x + 8, screen().getMenu().slots.get(index).y + 8};
    }

    private static boolean isCovered(int x, int y) {
        return window().covers(x + screen().getGuiLeft() + 0.5, y + screen().getGuiTop() + 0.5);
    }

    private static void purseIs(String what, long expected) {
        s.step(what, () -> {}, () -> ClientPurse.wallet().money() == expected);
        s.pause(5);
    }

    private static void style(String name) {
        s.act("style", () -> { last = MC.screen; Mods.call(Mods.type(STYLES), "select", ResourceLocation.fromNamespaceAndPath("gearscope", name)); });
        s.step("the new window of " + name, () -> {}, () -> isGearscope() && Mods.call(MC.screen, "layout") == Mods.call(Mods.type(LAYOUT), "current"));
        s.pause(8);
    }

    // ---------------------------------------------------------------- tests

    /** In every style exactly where Gearscope wants it, and the small window ends with the button. */
    private static void places() {
        for (String name : List.of("original", "ashen", "vanilla", "hudscope")) {
            style(name);
            s.act("place", () -> {
                Object layout = Mods.call(Mods.type(LAYOUT), "current");
                s.same(name + ": the button", (button().x() - screen().getGuiLeft()) + " " + (button().y() - screen().getGuiTop()) + " " + button().size(), Mods.get(layout, "purseButtonX") + " " + Mods.get(layout, "purseButtonY") + " " + Mods.get(layout, "purseButtonSize"));
            });
            at(BAG);
            s.act("hints", () -> ClientInput.hints = 0);
            s.pause(3);
            s.act("hint", () -> s.check(name + ": the button has a hint", ClientInput.hints > 0));
            clickAt(BAG, 0);
            s.act("open", () -> {
                s.check(name + ": open", isOpen());
                s.same(name + ": ends with the button", (int) Mods.get(window(), "x") + 67, button().x() + button().size());
                s.same(name + ": below the button", (int) Mods.get(window(), "y"), button().y() + button().size() + 4);
            });
            clickAt(BAG, 0);
            s.act("closed", () -> s.check(name + ": closed", !isOpen()));
        }
    }

    /** 7 diamonds at the mouse and a gold coin in the crafting field, neither of them ever moves. */
    private static void money() {
        clickAt(slot(11), 1);
        clickAt(slot(1), 1);
        clickAt(slot(1), 1);
        clickAt(slot(11), 0);
        clickAt(slot(10), 0);
        s.step("diamonds at the mouse", () -> {}, () -> screen().getMenu().getCarried().getCount() == 7);
        ask("fill");
        s.pause(20);
        s.act("crafting field", () -> { s.check("gold in the crafting field: " + screen().getMenu().slots.get(1).getItem(), screen().getMenu().slots.get(1).getItem().getCount() > 0); money = ClientPurse.wallet().money(); });
        clickAt(BAG, 0);
        clickAt(small(0, true), 0);
        clickAt(small(1, true), 0);
        at(small(2, true));
        s.act("wheel", () -> { wheel(1); wheel(1); });
        s.act("numbers", () -> s.same("gold, silver, bronze", Arrays.toString((int[]) Mods.call(window(), "counts")), "[1, 1, 2]"));
        clickAt(small(-1, false), 0);
        purseIs("taken out", 500 - 112);
        s.act("diamonds", () -> s.same("still at the mouse", screen().getMenu().getCarried().getCount(), 7));
        clickAt(small(-2, false), 0);
        s.step("put in", () -> {}, () -> MC.player.getInventory().items.stream().noneMatch(stack -> Currency.current().coin(stack) != null) && MC.player.getOffhandItem().isEmpty());
        s.pause(10);
        s.act("sum", () -> {
            int gold = screen().getMenu().slots.get(1).getItem().getCount();
            s.same("everything but the crafting field", ClientPurse.wallet().money(), 500L + 378 - 100L * gold);
            s.same("still at the mouse", screen().getMenu().getCarried().getCount(), 7);
        });
        s.act("escape", () -> { key(GLFW.GLFW_KEY_ESCAPE); s.check("only the small window", isGearscope() && !isOpen()); });
        clickAt(slot(10), 0);
        s.step("diamonds are back", () -> {}, () -> screen().getMenu().getCarried().isEmpty());
        ask("counted");
    }

    /** Clicks, wheel and keys on every slot below the small window, then on every small switch. */
    private static void covered() {
        List<int[]> slots = new ArrayList<>(), switches = new ArrayList<>();
        clickAt(BAG, 0);
        s.act("what lies below", () -> {
            for (Slot slot : screen().getMenu().slots) {
                if (!slot.isActive() || !isCovered(slot.x + 8, slot.y + 8)) continue;
                slots.add(new int[] {slot.x + 8, slot.y + 8, slot.index});
                if (Mods.type(TOGGLE).isInstance(slot) && isCovered(slot.x + 15, slot.y)) switches.add(new int[] {slot.x + 15, slot.y, slot.index});
            }
            TestMod.LOG.info("[INFO] {} slots and {} switches below the window, {} with an item", slots.size(), switches.size(), slots.stream().filter(one -> screen().getMenu().slots.get(one[2]).hasItem()).count());
            s.check("slots with items and switches are below it", switches.size() >= 3 && slots.stream().filter(one -> screen().getMenu().slots.get(one[2]).hasItem()).count() >= 3);
        });
        for (int number = 0; number < 5; number++) {
            int i = number;
            Supplier<int[]> place = () -> i < slots.size() ? slots.get(i) : slots.getFirst(), toggle = () -> i < switches.size() ? switches.get(i) : switches.getFirst();
            at(place);
            s.act("watch", () -> { ClientInput.watch(); ClientInput.hints = 0; });
            s.act("no slot", () -> s.check("slot " + place.get()[2] + " is not below the mouse", screen().getSlotUnderMouse() == null));
            // Some of this changes numbers of the small window or asks for coins, but nothing of it may reach a slot.
            s.act("wheel, keys", () -> { wheel(1); wheel(-1); key(GLFW.GLFW_KEY_3); key(GLFW.GLFW_KEY_Q); key(GLFW.GLFW_KEY_F); });
            for (int button : new int[] {0, 1, 2}) clickAt(place, button);
            at(toggle);
            boolean[] shown = new boolean[1];
            s.act("switch", () -> { ClientInput.hints = 0; shown[0] = (boolean) Mods.call(screen().getMenu().slots.get(toggle.get()[2]), "gearscope$rendersOnCharacter"); });
            s.pause(3);
            for (int button : new int[] {0, 1}) clickAt(toggle, button);
            s.act("shift", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
            clickAt(toggle, 0);
            for (int button : new int[] {0, 1}) clickAt(place, button);
            s.act("no shift", () -> hold());
            s.pause(4);
            s.act("nothing", () -> {
                List<String> sent = ClientInput.sent().stream().filter(name -> !name.equals("tradescope:purse_request")).toList();
                s.same("slot " + place.get()[2] + ": sent to the server", sent, List.of());
                s.same("switch " + toggle.get()[2], Mods.call(screen().getMenu().slots.get(toggle.get()[2]), "gearscope$rendersOnCharacter"), shown[0]);
                s.check("still open", isOpen());
            });
        }
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        for (int number = 0; number < 3; number++) {
            int i = number;
            at(() -> slots.get(i));
            s.act("free again", () -> s.check("slot " + slots.get(i)[2] + " is below the mouse", screen().getSlotUnderMouse() != null && screen().getSlotUnderMouse().index == slots.get(i)[2]));
            s.act("watch", ClientInput::watch);
            clickAt(() -> switches.get(i), 0);
            s.pause(10);
            s.act("free again", () -> s.check("switch " + switches.get(i)[2] + " works: " + ClientInput.sent(), !ClientInput.sent().isEmpty()));
            clickAt(() -> switches.get(i), 0);
        }
        int[][] full = new int[1][];
        s.act("one with an item", () -> full[0] = slots.stream().filter(one -> screen().getMenu().slots.get(one[2]).hasItem()).findFirst().orElseThrow());
        Supplier<int[]> first = () -> full[0];
        clickAt(first, 0);
        s.step("free again: picked up", () -> {}, () -> !screen().getMenu().getCarried().isEmpty());
        ClientTests.quiet(20); // two fast clicks would be a double click
        clickAt(first, 0);
        s.step("and back", () -> {}, () -> screen().getMenu().getCarried().isEmpty());
        s.pause(5);
        hiddenHints(switches);
    }

    /** At a place of the small window that has no hint of its own. */
    private static void hiddenHints(List<int[]> switches) {
        int[][] found = new int[1][];
        clickAt(BAG, 0);
        s.act("a switch without a hint of the window", () -> {
            for (int[] one : switches) for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) {
                int[] at = {one[0] + x, one[1] + y};
                if (found[0] == null && isCovered(at[0], at[1]) && Mods.call(window(), "hint", at[0] + screen().getGuiLeft() + 0.5, at[1] + screen().getGuiTop() + 0.5) == null) found[0] = at;
            }
            TestMod.LOG.info("[INFO] {}", found[0] == null ? "every switch lies below a hint of the window" : "switch at " + Arrays.toString(found[0]));
        });
        Supplier<int[]> place = () -> found[0] == null ? switches.getFirst() : found[0];
        for (boolean open : new boolean[] {true, false}) {
            if (!open) s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
            int[] frames = new int[1];
            at(place);
            s.act("count", () -> { ClientInput.hints = 0; frames[0] = 0; });
            for (int i = 0; i < 10; i++) { s.pause(0); s.act("frame", () -> frames[0]++); }
            s.act("hints", () -> s.check((open ? "covered" : "free") + ": " + ClientInput.hints + " hints in " + frames[0] + " frames", open ? ClientInput.hints <= (found[0] == null ? frames[0] + 1 : 0) : ClientInput.hints > 0));
        }
    }

    /** With an item at the mouse. The window behind it is a new one afterwards. */
    private static void styles() {
        clickAt(slot(10), 0);
        s.step("diamonds at the mouse", () -> {}, () -> screen().getMenu().getCarried().getCount() == 7);
        clickAt(BAG, 0);
        for (String name : List.of("vanilla", "hudscope")) {
            s.act("open", () -> s.check("open", isOpen()));
            at(small(1, true));
            s.act("press", () -> ClientInput.button(0, true));
            style(name);
            s.act("let go", () -> ClientInput.button(0, false));
            s.pause(5);
            s.act("another window", () -> { s.check(name + ": another window", MC.screen != last); s.same(name + ": still at the mouse", screen().getMenu().getCarried().getCount(), 7); });
            s.act("closed", () -> { if (isOpen()) key(GLFW.GLFW_KEY_ESCAPE); });
            clickAt(BAG, 0);
        }
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        clickAt(slot(10), 0);
        s.step("diamonds are back", () -> {}, () -> screen().getMenu().getCarried().isEmpty());
        // The server opens the menu again, like for new accessory slots.
        clickAt(BAG, 0);
        s.act("again", () -> last = MC.screen);
        s.step("opened again", () -> PacketDistributor.sendToServer((CustomPacketPayload) Mods.create("com.drehverschluss.gearscope.network.OpenGearscopePayload")), () -> isGearscope() && MC.screen != last);
        s.pause(10);
        s.act("closed", () -> { if (isOpen()) key(GLFW.GLFW_KEY_ESCAPE); });
        clickAt(BAG, 0);
        s.act("works", () -> s.check("the small window opens in the new one", isOpen()));
    }

    /** No honest client asks for this. */
    private static void otherMenu() {
        close();
        ask("chest");
        s.step("chest", () -> {}, () -> MC.screen instanceof ContainerScreen);
        s.act("ask", () -> {
            s.check("no purse there", !InventoryPurse.isHosted(MC.screen) && !isOpen());
            ClientPurse.send(PurseRequest.take(Chosen.of(Currency.current(), 111)));
            ClientPurse.send(PurseRequest.storeAll());
            ClientPurse.send(PurseRequest.store(10));
        });
        ClientTests.quiet(100);
        ask("asked");
        close();
    }

    private static void switching() {
        open();
        clickAt(BAG, 0);
        s.act("open", () -> s.check("open", isOpen()));
        ask("emeralds");
        s.step("emeralds", () -> {}, () -> !Currency.current().hasPurse());
        s.pause(5);
        clickAt(BAG, 0);
        s.act("away", () -> s.check("no button and no window", !(boolean) Mods.call(InventoryPurse.class, "isShown", MC.screen) && !isOpen()));
        shot("emeralds");
        ask("coins");
        s.step("coins", () -> {}, () -> Currency.current().hasPurse() && ClientPurse.isThere());
        clickAt(BAG, 0);
        s.act("back", () -> s.check("the button works again", isOpen()));
        clickAt(BAG, 0);
    }

    /** Plays Numismatic Overhaul: its purse has the place, the one of Tradescope is beside it. */
    private static void otherPurse() {
        s.act("another purse", () -> {
            Class<?> type = Mods.type("com.drehverschluss.gearscope.core.CoinPurse");
            Object purse = java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> switch (method.getName()) {
                case "buttonEnabled" -> true;
                case "balance" -> 5000L;
                case "goldColor" -> 0xFFFFFF;
                case "tooltip" -> new net.minecraft.world.inventory.tooltip.BundleTooltip(net.minecraft.world.item.component.BundleContents.EMPTY);
                default -> null;
            });
            int before = button().x();
            Mods.set(null, Mods.type(SERVICES), "coinPurse", purse);
            s.same("to the left of the other one", button().x(), before - 14);
        });
        s.pause(3);
        Supplier<int[]> other = () -> new int[] {BAG.get()[0] + 14, BAG.get()[1]};
        Supplier<Boolean> otherOpen = () -> (boolean) Mods.call(Mods.get(MC.screen, "purse"), "isOpen");
        clickAt(BAG, 0);
        s.act("own", () -> s.check("a click opens the own one", isOpen() && !otherOpen.get()));
        clickAt(other, 0);
        s.act("beside", () -> s.check("a click on the other one only closes it", !isOpen() && !otherOpen.get()));
        clickAt(other, 0);
        clickAt(BAG, 0);
        s.act("both", () -> s.check("both are open", isOpen() && otherOpen.get()));
        s.act("sent", ClientInput::watch);
        int[][] before = new int[1][];
        s.act("numbers", () -> before[0] = ((int[]) Mods.get(Mods.get(MC.screen, "purse"), "counts")).clone());
        for (int row = 0; row < 3; row++) clickAt(small(row, true), 0);
        s.act("the upper one", () -> {
            s.same("the clicks belong to the upper one", Arrays.toString((int[]) Mods.get(window(), "counts")), "[1, 1, 1]");
            s.same("and never to the lower one", Arrays.toString((int[]) Mods.get(Mods.get(MC.screen, "purse"), "counts")), Arrays.toString(before[0]));
        });
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        clickAt(other, 0);
        s.act("away", () -> Mods.set(null, Mods.type(SERVICES), "coinPurse", null));
    }

    private static void pictures() {
        s.act("large", () -> { GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 1900, 990); GLFW.glfwSetWindowPos(MC.getWindow().getWindow(), 5, 32); });
        s.pause(40);
        close();
        s.act("scale", () -> { MC.options.guiScale().set(3); MC.resizeDisplay(); });
        open();
        for (String name : List.of("vanilla", "hudscope")) {
            s.act("own style", () -> ClientConfig.STYLE.set("tradescope:" + name));
            style(name);
            at(() -> new int[] {150, 10});
            shot(name + "_closed");
            at(BAG);
            shot(name + "_hint");
            clickAt(BAG, 0);
            clickAt(small(0, true), 0);
            clickAt(small(1, true), 0);
            at(() -> new int[] {150, 10});
            shot(name + "_open");
            s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
            clickAt(slot(10), 0);
            s.pause(10);
            clickAt(BAG, 0);
            at(small(0, false));
            shot(name + "_carried");
            at(BAG);
            shot(name + "_carried_button");
            s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
            clickAt(slot(10), 0);
            s.pause(10);
        }
        s.act("own style", () -> ClientConfig.STYLE.set("tradescope:vanilla"));
        s.act("small", () -> { MC.options.guiScale().set(2); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); });
        s.pause(20);
    }

    private static void shot(String name) {
        s.pause(8);
        s.act("picture", () -> Screenshot.grab(MC.gameDirectory, name + ".png", MC.getMainRenderTarget(), message -> {}));
        s.pause(3);
    }

    /** The purse in the inventory of the game is still there. */
    private static void inventory() {
        s.step("inventory", () -> MC.setScreen(new InventoryScreen(MC.player)), () -> MC.screen instanceof InventoryScreen);
        s.pause(5);
        // Other mods have buttons there, then it is beside them.
        clickAt(() -> { var place = (InventoryPurse.Button) Mods.call(InventoryPurse.class, "button", MC.screen, com.drehverschluss.tradescope.TradescopeNeoForgeClient.area(screen())); return new int[] {place.x() - screen().getGuiLeft() + 9, place.y() - screen().getGuiTop() + 9}; }, 0);
        s.act("open", () -> { s.check("the purse in the inventory of the game", isOpen()); money = ClientPurse.wallet().money(); });
        clickAt(small(0, true), 0);
        clickAt(small(-1, false), 0);
        s.step("1 gold", () -> {}, () -> ClientPurse.wallet().money() == money - 100);
        s.pause(20);
        close();
    }
}
