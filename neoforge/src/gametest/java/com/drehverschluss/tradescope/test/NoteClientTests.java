package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.button;
import static com.drehverschluss.tradescope.test.ClientInput.click;
import static com.drehverschluss.tradescope.test.ClientInput.hold;
import static com.drehverschluss.tradescope.test.ClientInput.key;
import static com.drehverschluss.tradescope.test.ClientInput.move;
import static com.drehverschluss.tradescope.test.ClientInput.sent;
import static com.drehverschluss.tradescope.test.ClientInput.slot;
import static com.drehverschluss.tradescope.test.ClientInput.watch;
import static com.drehverschluss.tradescope.test.ClientInput.wheel;
import static com.drehverschluss.tradescope.test.ClientTests.at;
import static com.drehverschluss.tradescope.test.ClientTests.clickAt;
import static com.drehverschluss.tradescope.test.ClientTests.ghosts;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;
import static com.drehverschluss.tradescope.test.EditorClientTests.draft;
import static com.drehverschluss.tradescope.test.EditorClientTests.pool;
import static com.drehverschluss.tradescope.test.EditorClientTests.see;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientEditing;
import com.drehverschluss.tradescope.client.ClientMysteries;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.editor.MysteryDraft;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.ItemWindow;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.lwjgl.glfw.GLFW;

/**
 * In the editor and the window for mystery goods every place outside of the inventory is only a note. Whatever is clicked there: nothing leaves the hand, nothing is made and nothing gets lost, also when
 * one window follows the other, the server closes them, or the player dies with something at the mouse.
 */
final class NoteClientTests {
    private static final int SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT, CONTROL = GLFW.GLFW_KEY_LEFT_CONTROL, ALT = GLFW.GLFW_KEY_LEFT_ALT;
    private static final Supplier<int[]> PICTURE = () -> new int[] {122, 43}, LIST = () -> new int[] {50, 150}, AWAY = () -> new int[] {150, 3};
    private static Script s;
    private static int tried;
    private static String whole;

    private NoteClientTests() {}

    private static void use(Script script) {
        s = script;
        ClientTests.use(script);
        EditorClientTests.use(script);
        PlainInventoryTests.use(script);
    }

    static boolean isNotes(String window) {
        return List.of("editor", "conditions", "mystery", "goods").contains(window);
    }

    /** After a drag over four stacks with Shift: were they noted down? The items themselves stay where they are. */
    static boolean areNoted(int stacks) {
        return MC.screen instanceof EditorScreen ? pool().entries(false).size() == 2 + stacks : goods().isChanged();
    }

    private static MysteryDraft goods() {
        return (MysteryDraft) Mods.get(MC.screen, "draft");
    }

    private static ItemStack carried() {
        return MC.player.containerMenu.getCarried();
    }

    private static String hand() {
        return carried() + " " + MC.player.getInventory().getItem(9);
    }

    private static boolean settled() {
        return ghosts() == null && PlainInventoryTests.sameCursor();
    }

    // ---------------------------------------------------------------- any click, any key, anywhere

    private static Map<String, Supplier<int[]>> places(String window) {
        Map<String, Supplier<int[]>> places = new LinkedHashMap<>();
        places.put("diamonds", () -> slot(9));
        places.put("sword", () -> slot(20));
        places.put("hotbar", () -> slot(2));
        places.put("empty slot", () -> slot(14));
        places.put("box", () -> slot(35));
        places.put("border", () -> new int[] {3, 100});
        places.put("outside", () -> new int[] {-15, 60});
        if (window.equals("editor") || window.equals("conditions")) {
            places.put("goods", EditorClientTests.row(0));
            places.put("text of a row", () -> new int[] {60, EditorClientTests.row(0).get()[1]});
            places.put("empty place", EditorClientTests.row(2));
            places.put("empty place for a purchase", EditorClientTests.row(4));
            places.put("level", EditorClientTests.level(2));
        }
        switch (window) {
            case "editor" -> {
                places.put("item in the middle", EditorClientTests.GOODS);
                places.put("extra", EditorClientTests.EXTRA);
                places.put("number", EditorClientTests.number(1));
                places.put("plus", EditorClientTests.plus(0));
                places.put("chance", EditorClientTests.CHANCE);
                places.put("delete", EditorClientTests.DELETE);
                places.put("save", EditorClientTests.SAVE);
                places.put("back", EditorClientTests.BACK);
            }
            case "conditions" -> {
                places.put("example", ConditionClientTests.SAMPLE);
                places.put("group", () -> new int[] {220, 40});
                places.put("line", () -> new int[] {118, 57});
                places.put("templates", () -> new int[] {240, 25});
                places.put("done", () -> new int[] {190, 109});
            }
            default -> {
                places.put("picture", PICTURE);
                places.put("item in the pool", () -> new int[] {24, 44});
                places.put("list", LIST);
                places.put("kind", () -> new int[] {165, 43});
                places.put("name", () -> new int[] {150, 62});
                places.put("odds", () -> new int[] {157, 77});
                places.put("all goods", () -> new int[] {200, 12});
            }
        }
        return places;
    }

    /** The items everything begins with, in the hand or not. */
    private static void items(ServerPlayer player, boolean inHand) {
        EditorClientTests.stock(player);
        if (!inHand) return;
        player.containerMenu.setCarried(player.getInventory().getItem(23));
        player.getInventory().setItem(23, ItemStack.EMPTY);
    }

    private static boolean isWindow(String window) {
        return window.equals("editor") || window.equals("conditions") ? MC.screen instanceof EditorScreen editor && !ClientEditing.isWaiting(editor.getMenu()) : MC.screen instanceof MysteryScreen && Mods.get(MC.screen, "waiting") == null;
    }

    /** The window as it was in the beginning, without its files being asked again. */
    private static void again(String window) {
        if (MC.screen instanceof EditorScreen screen) {
            EditorClientTests.dialogs().clear();
            for (String field : List.of("number", "open", "page")) Mods.set(screen, EditorScreen.class, field, null);
            Mods.call(screen, "reload", draft().file());
            Mods.call(Mods.get(screen, "pointer"), "putBack");
            Mods.call(screen, "choose", draft().pools().getFirst());
            Mods.set(screen, EditorScreen.class, "selected", pool().entries(window.equals("conditions")).getFirst());
            if (window.equals("conditions")) Mods.call(screen, "openPage");
            return;
        }
        for (String field : List.of("dialog", "naming", "open", "number")) Mods.set(MC.screen, MysteryScreen.class, field, null);
        Mods.call(Mods.get(MC.screen, "pointer"), "putBack");
        Mods.call(MC.screen, "load", goods().view);
        Object main = Mods.get(MC.screen, "page").getClass().getEnumConstants()[0];
        Mods.set(MC.screen, MysteryScreen.class, "page", main);
        MC.screen.setFocused(null);
    }

    private static void combination(String window, String place, Supplier<int[]> at, String what, int[] held, boolean inHand, Runnable action) {
        s.act("back into the editor", () -> { // left by a click on "back"
            if (!(MC.screen instanceof TradeScreen screen)) return;
            hold();
            server(player -> { player.setGameMode(GameType.CREATIVE); return null; });
            ClientEditing.open(screen.getMenu());
        });
        waitFor(window, () -> isWindow(window));
        boolean[] changed = new boolean[1];
        s.act("look", () -> changed[0] = !settled() || inHand == carried().isEmpty() || !ClientTests.slots().equals(EditorClientTests.before));
        s.step("the same items again", () -> {
            if (!changed[0]) return;
            server(player -> {
                player.setGameMode(GameType.SURVIVAL); // there no click makes an item out of nothing, and the window does not care
                player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(player.blockPosition()).inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
                player.containerMenu.setCarried(ItemStack.EMPTY);
                items(player, inHand);
                player.inventoryMenu.sendAllDataToRemote();
                player.containerMenu.sendAllDataToRemote();
                return null;
            });
        }, () -> settled() && inHand != carried().isEmpty());
        s.act("prepare", () -> {
            again(window);
            EditorClientTests.before = ClientTests.slots();
            if (whole == null) whole = server(PlainInventoryTests::total);
            hold(held);
            int[] p = at.get();
            move(p[0], p[1]);
            watch();
        });
        s.pause(1);
        s.act(what, action);
        s.pause(1);
        s.act("check", () -> {
            if (++tried % 100 == 0) TestMod.LOG.info("[INFO] {} combinations, now {} on {}", tried, what, place);
            String name = window + ": " + what + " on " + place + " with " + java.util.Arrays.toString(held) + (inHand ? " and an item in the hand" : "");
            if (!(MC.screen instanceof ItemWindow<?>)) s.check(name + ": the window is still open, now " + MC.screen, false);
            String now = server(PlainInventoryTests::total);
            if (!now.equals(whole)) s.check(name + ": " + whole + " became " + now, false);
            if (sent().stream().anyMatch(packet -> !packet.contains(":") && !packet.equals("ServerboundContainerClickPacket"))) s.check(name + ": only clicks of the game, but " + sent(), false);
            boolean slot = List.of("diamonds", "sword", "hotbar", "empty slot", "box", "outside").contains(place);
            if (!slot && what.startsWith("click") && inHand && !(MC.screen instanceof TradeScreen) && !carried().is(Items.COBBLESTONE)) s.check(name + ": a note takes nothing out of the hand, but there is " + carried(), false);
            if (!slot && what.startsWith("click") && sent().contains("ServerboundContainerClickPacket") && MC.screen instanceof ItemWindow<?> && !(MC.screen instanceof TradeScreen) && !place.equals("back")) s.check(name + ": a note asks nobody, but " + sent(), false);
        });
    }

    /** Also with the mods that sort, delete, drop and open things. */
    static void everyPlace(Script script, String window, boolean inHand) {
        use(script);
        PlainInventoryTests.open(window);
        s.act("count", () -> { tried = 0; whole = null; EditorClientTests.before = ""; });
        places(window).forEach((place, at) -> {
            for (int[] held : new int[][] {{}, {SHIFT}, {CONTROL}, {SHIFT, ALT}}) {
                for (int button = 0; button < 5; button++) {
                    if (button == 3 && Mods.loaded("quark")) continue; // the back key of Quark closes every window
                    int b = button;
                    combination(window, place, at, "click " + b, held, inHand, () -> click(b));
                    if (b < 3) combination(window, place, at, "double click " + b, held, inHand, () -> { click(b); click(b); });
                    if (b < 3) combination(window, place, at, "drag " + b, held, inHand, () -> {
                        button(b, true);
                        for (int slot = 9; slot < 15; slot++) move(slot(slot)[0], slot(slot)[1]);
                        move(-15, 60);
                        button(b, false);
                    });
                }
                combination(window, place, at, "wheel", held, inHand, () -> { wheel(1); wheel(-1); });
                combination(window, place, at, "keys", held, inHand, () -> {
                    for (int key : new int[] {GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_9, GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_UP})
                        if (key != GLFW.GLFW_KEY_DELETE || !Mods.loaded("trashslot")) key(key); // Trash Slot really deletes there
                });
            }
        });
        s.act("release", ClientInput::hold);
        s.act("count", () -> s.check(tried + " combinations tried in the window " + window, tried > (Mods.loaded("quark") ? 600 : 700)));
        s.act("ready to close", () -> again(window));
        end();
    }

    private static void end() {
        s.step("close", () -> { hold(); if (MC.screen != null) MC.player.closeContainer(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu && player.inventoryMenu.getCarried().isEmpty()));
        ClientTests.quiet(20);
    }

    // ---------------------------------------------------------------- one window after the other

    /** In parts that can run side by side. */
    static Map<String, Runnable> parts(Script script) {
        Map<String, Runnable> parts = new LinkedHashMap<>();
        parts.put("notes", NoteClientTests::notes);
        parts.put("windows", () -> { throughTheWindows(false); throughTheWindows(true); });
        parts.put("table", NoteClientTests::table);
        parts.put("low", NoteClientTests::low);
        parts.put("coins", NoteClientTests::coins);
        parts.put("goods", NoteClientTests::byHand);
        for (String window : List.of("editor", "mystery", "goods")) parts.put("ends_" + window, () -> endings(window));
        if (Mods.loaded("quark")) parts.put("box", NoteClientTests::box);
        parts.replaceAll((name, part) -> () -> { use(script); part.run(); });
        return parts;
    }

    private static void start(String window, java.util.function.Consumer<ServerPlayer> items) {
        PlainInventoryTests.open(window);
        PlainInventoryTests.reset(s, items);
        s.act("remember", () -> whole = server(PlainInventoryTests::total));
    }

    private static void complete(String what) {
        waitFor(what + ": both sides agree", NoteClientTests::settled);
        s.act(what, () -> s.same(what + ": everything is there once", server(PlainInventoryTests::total), whole));
    }

    /** With the left button all of it, with the right one a single piece more, and the hand never gets empty. */
    private static void notes() {
        start("conditions", EditorClientTests::stock);
        clickAt(() -> slot(20), 0);
        clickAt(ConditionClientTests.SAMPLE, 0);
        see("an example", () -> ((com.drehverschluss.tradescope.client.editor.MatchDraft) Mods.get(Mods.get(MC.screen, "page"), "draft")).sample().getHoverName().getString() + " " + carried().getHoverName().getString(), "A A");
        clickAt(ConditionClientTests.SAMPLE, 1);
        see("also with the right button", () -> carried().getHoverName().getString(), "A");
        clickAt(() -> slot(20), 0);
        s.act("shift", () -> hold(SHIFT));
        clickAt(() -> slot(9), 0);
        s.act("no shift", () -> hold());
        see("shift and a click", () -> ((com.drehverschluss.tradescope.client.editor.MatchDraft) Mods.get(Mods.get(MC.screen, "page"), "draft")).sample().getItem() + " " + hand(), "minecraft:diamond 0 minecraft:air 5 minecraft:diamond");
        complete("examples");

        start("goods", EditorClientTests::stock);
        clickAt(() -> slot(20), 0);
        clickAt(PICTURE, 0);
        see("a picture", () -> goods().hasPicture() + " " + carried().getHoverName().getString(), "true A");
        int[] before = new int[1];
        s.act("count", () -> before[0] = goods().items().size());
        clickAt(LIST, 0);
        see("in the pool", () -> goods().items().size() - before[0] + " " + carried().getHoverName().getString(), "1 A");
        clickAt(() -> slot(20), 0);
        complete("mystery goods");
    }

    /** From the trade window to the editor, to the mystery goods and back, always with something at the mouse. */
    private static void throughTheWindows(boolean full) {
        String how = full ? "without any room" : "with room";
        PlainInventoryTests.open("editor");
        PlainInventoryTests.reset(s, player -> {
            EditorClientTests.stock(player);
            if (full) for (int i = 0; i < 36; i++) player.getInventory().setItem(i, InventoryTests.named("" + i));
            player.containerMenu.setCarried(new ItemStack(Items.DIAMOND, 7));
        });
        s.act("remember", () -> whole = server(PlainInventoryTests::total));
        String there = full ? "7 minecraft:diamond" : "0 minecraft:air";
        s.act("to the mystery goods", () -> ClientMysteries.open("tradescope:weapon", name -> {}));
        waitFor("window", () -> MC.screen instanceof MysteryScreen);
        see("mystery goods " + how, () -> "" + carried(), there);
        complete("into the mystery goods " + how);
        if (!full) clickAt(() -> slot(23), 0);
        s.act("back", () -> MC.screen.onClose());
        waitFor("editor", () -> MC.screen instanceof EditorScreen);
        see("editor " + how, () -> "" + carried(), there);
        complete("back in the editor " + how);
        if (!full) see("in its old slot", () -> MC.player.getInventory().getItem(23).getCount(), 64);
        if (!full) clickAt(() -> slot(23), 0);
        s.act("back", () -> MC.screen.onClose());
        waitFor("trade window", ClientTests::ready);
        see("trade window " + how, () -> "" + carried(), there);
        complete("back in the trade window " + how);
        if (!full) clickAt(() -> slot(23), 0);
        s.act("pencil", () -> ClientEditing.open(((TradeScreen) MC.screen).getMenu()));
        waitFor("editor", () -> MC.screen instanceof EditorScreen);
        see("into the editor " + how, () -> "" + carried(), there);
        complete("into the editor " + how);
        end();
        complete("closed " + how);
        see("on the ground " + how, () -> server(player -> player.getInventory().countItem(Items.DIAMOND)), full ? 0 : 12);
    }

    /** What lies on the table of the trade window while the player tidies up in the editor. */
    private static void table() {
        ClientTests.open(player -> {
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().setItem(12, new ItemStack(Items.WHEAT, 64));
            player.getInventory().setItem(13, new ItemStack(Items.WHEAT, 60));
        });
        Supplier<TradeTable> table = () -> (TradeTable) Mods.get(MC.screen, "table");
        ClientTests.offerAll(12);
        ClientTests.offerAll(13);
        see("on the table", () -> (64 - table.get().left(12).getCount()) + " " + (60 - table.get().left(13).getCount()), "60 60");
        for (boolean mystery : new boolean[] {false, true}) {
            s.act("pencil", () -> ClientEditing.open(((TradeScreen) MC.screen).getMenu()));
            waitFor("editor", () -> MC.screen instanceof EditorScreen);
            s.pause(3);
            if (mystery) {
                s.act("mystery goods", () -> ClientMysteries.open("tradescope:weapon", name -> {}));
                waitFor("window", () -> MC.screen instanceof MysteryScreen);
                s.pause(3);
            }
            int from = mystery ? 13 : 12, to = mystery ? 31 : 30;
            clickAt(() -> slot(from), 0);
            clickAt(() -> slot(to), 0);
            s.act("back", () -> { for (int i = 0; i < 4 && !(MC.screen instanceof TradeScreen); i++) MC.screen.onClose(); });
            waitFor("trade window", ClientTests::ready);
            s.pause(3);
            see("what was taken into the hand is not offered any more, the rest still is" + (mystery ? ", also with mystery goods" : ""), () -> table.get().lines().stream().flatMap(line -> line.slots().stream()).mapToInt(use -> use.slot()).distinct().boxed().toList(), mystery ? List.of() : List.of(13));
            s.act("a message", () -> s.check("the window says so", Mods.get(MC.screen, "notice") != null));
        }
        // Moved by another mod: followed like always
        ClientTests.offerAll(30);
        s.act("pencil", () -> ClientEditing.open(((TradeScreen) MC.screen).getMenu()));
        waitFor("editor", () -> MC.screen instanceof EditorScreen);
        onServer("sorted", player -> { player.getInventory().setItem(20, player.getInventory().getItem(30)); player.getInventory().setItem(30, ItemStack.EMPTY); });
        waitFor("sorted", () -> settled() && MC.player.getInventory().getItem(20).is(Items.WHEAT));
        s.act("back", () -> MC.screen.onClose());
        waitFor("trade window", ClientTests::ready);
        s.pause(15);
        see("followed", () -> table.get().lines().stream().flatMap(line -> line.slots().stream()).mapToInt(use -> use.slot()).distinct().boxed().toList(), List.of(20));
        end();
    }

    /** The slots that have a place in the window. One below another could be reached without being seen. */
    private static String shown() {
        List<Integer> slots = ((net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) MC.screen).getMenu().slots.stream().filter(slot -> slot.x > 0).map(slot -> slot.container == MC.player.getInventory() ? slot.getContainerSlot() : -1).sorted().toList();
        return slots.size() == slots.getLast() - slots.getFirst() + 1 ? slots.getFirst() + " to " + slots.getLast() : "" + slots;
    }

    /** Without room for the hotbar: nothing of it can be reached before its page is open, and an item at the mouse goes from one page to the other. */
    private static void low() {
        ClientTests.showHotbar(false);
        for (String window : List.of("editor", "goods")) {
            start(window, EditorClientTests::stock);
            clickAt(() -> slot(2), 0);
            see(window + ": below the inventory there is nothing", () -> carried().isEmpty() + " " + MC.player.getInventory().getItem(2), "true 3 minecraft:golden_apple");
            see(window + ": slots that can be reached", NoteClientTests::shown, "9 to 35");
            clickAt(() -> slot(9), 0);
            clickAt(() -> new int[] {111 + MC.font.width("Inventory") + 15, 120}, 0);
            see(window + ": still in the hand on the page of the hotbar", () -> "" + carried(), "5 minecraft:diamond");
            clickAt(() -> slot(9), 0); // now the first slot of the hotbar
            see(window + ": exchanged there", () -> carried() + " " + MC.player.getInventory().getItem(0), "11 minecraft:stick 5 minecraft:diamond");
            see(window + ": slots that can be reached on the page of the hotbar", NoteClientTests::shown, "0 to 8");
            clickAt(() -> new int[] {116, 120}, 0);
            clickAt(() -> slot(9), 0);
            see(window + ": and put down on the other page", () -> hand(), "0 minecraft:air 11 minecraft:stick");
            complete(window + " without the hotbar");
        }
        throughTheWindows(false);
        ClientTests.showHotbar(true);
    }

    /** With coins a click with Shift in the editor is still only a note, nothing goes into the purse. */
    private static void coins() {
        onServer("coins", player -> { CoinTests.on(player.server); CoinTests.purse(player, 1234); });
        s.pause(20);
        java.util.function.Consumer<ServerPlayer> items = player -> {
            EditorClientTests.stock(player);
            player.getInventory().setItem(14, new ItemStack(CoinTests.coin(com.drehverschluss.tradescope.coin.Coins.SILVER), 7));
        };
        start("editor", items);
        for (int slot : new int[] {14, 9}) {
            clickAt(() -> slot(slot), 0);
            clickAt(EditorClientTests.EXTRA, 0);
            clickAt(() -> slot(slot), 0);
        }
        s.act("shift", () -> hold(SHIFT));
        clickAt(() -> slot(14), 0);
        clickAt(() -> slot(23), 0);
        s.act("no shift", () -> hold());
        see("noted down", () -> pool().entries(false).size() >= 3 && pool().entries(false).getLast().stack().is(Items.COBBLESTONE), true);
        complete("the editor with coins");
        see("the purse", () -> server(CoinTests::purse), 1234L);
        end();
        onServer("no coins", player -> CoinTests.off(player.server));
        s.pause(10);
    }

    /** Opened with the item in the hand: only the menu of the inventory is there, and the next window must not show anything old. */
    private static void byHand() {
        start("goods", EditorClientTests::stock);
        clickAt(() -> slot(9), 0);
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        s.act("at once", () -> s.same("back in its slot before the server has said anything", MC.screen + " " + MC.player.inventoryMenu.getCarried() + " " + MC.player.getInventory().getItem(9), "null 0 minecraft:air 5 minecraft:diamond"));
        complete("closed with escape");
        PlainInventoryTests.open("goods");
        PlainInventoryTests.reset(s, player -> {
            for (int i = 0; i < 36; i++) player.getInventory().setItem(i, InventoryTests.named("" + i));
            player.containerMenu.setCarried(new ItemStack(Items.DIAMOND, 7));
        });
        s.act("remember", () -> whole = server(PlainInventoryTests::total));
        s.act("no room, and the creative inventory right behind it", () -> {
            MC.screen.onClose();
            MC.setScreen(new CreativeModeInventoryScreen(MC.player, MC.level.enabledFeatures(), true));
            s.check("nothing is left at the mouse: " + MC.player.inventoryMenu.getCarried(), MC.player.inventoryMenu.getCarried().isEmpty());
        });
        s.pause(20);
        s.act("close", () -> MC.screen.onClose());
        complete("closed without any room");
        // Saved while the goods themselves hang at the mouse
        PlainInventoryTests.open("goods");
        PlainInventoryTests.reset(s, player -> {
            EditorClientTests.stock(player);
            player.containerMenu.setCarried(com.drehverschluss.tradescope.mystery.MysteryFiles.find("tradescope:weapon").closed("tradescope:weapon", List.of()));
        });
        s.act("remember", () -> whole = server(PlainInventoryTests::total));
        s.act("another name", () -> goods().setName("Klingen"));
        clickAt(() -> new int[] {239, 84}, 0);
        waitFor("saved", () -> isWindow("goods") && !goods().isChanged());
        waitFor("the name has arrived", NoteClientTests::settled);
        see("the one at the mouse has its new name", () -> carried().getHoverName().getString(), "Klingen");
        complete("saved with the goods at the mouse");
        end();
        onServer("as it came", player -> {
            for (String name : Files.all().keySet()) if (name.startsWith("mystery")) Files.folder().resolve(name).toFile().delete();
            com.drehverschluss.tradescope.mystery.MysteryFiles.apply(player.server);
        });
    }

    /** The server ends it, in every way there is. */
    private static void endings(String window) {
        Map<String, java.util.function.Consumer<ServerPlayer>> all = new LinkedHashMap<>();
        all.put("closed by the server", ServerPlayer::closeContainer);
        all.put("another window", player -> player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, one) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory), net.minecraft.network.chat.Component.literal("Chest"))));
        all.put("another game mode", player -> player.setGameMode(GameType.SURVIVAL));
        all.forEach((how, end) -> {
            if (how.equals("closed by the server") && window.equals("goods")) return; // it has no menu that could be closed
            start(window, EditorClientTests::stock);
            clickAt(() -> slot(9), 0);
            onServer(how, end);
            ClientTests.quiet(20);
            if (how.equals("another game mode")) {
                see("the window stays, and the item in the hand", () -> isWindow(window) + " " + carried(), "true 5 minecraft:diamond");
                clickAt(() -> slot(14), 0);
                see("it can be put down", () -> carried() + " " + MC.player.getInventory().getItem(14), "0 minecraft:air 5 minecraft:diamond");
            } else see("another window is there, or none", () -> !(MC.screen instanceof MysteryScreen) && !(MC.screen instanceof EditorScreen), true);
            complete(window + ", " + how);
            end();
            complete(window + ", " + how + " and closed");
        });
        // Dying drops everything, what was in the hand as well
        start(window, player -> { player.setGameMode(GameType.SURVIVAL); player.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 5)); player.getInventory().setItem(20, new ItemStack(Items.COBBLESTONE, 64)); });
        clickAt(() -> slot(9), 0);
        onServer("dies", player -> { player.serverLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY).set(Mods.loaded("tombstone") || Mods.loaded("quark"), player.server); player.kill(); });
        s.act("once", () -> s.same(window + ", dead with an item in the hand", server(player -> player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(player.blockPosition()).inflate(24)).stream().filter(item -> item.getItem().is(Items.DIAMOND)).mapToInt(item -> item.getItem().getCount()).sum()
            + player.getInventory().countItem(Items.DIAMOND) + player.inventoryMenu.getCarried().getCount() + (player.containerMenu == player.inventoryMenu ? 0 : player.containerMenu.getCarried().getCount())), 5));
        s.step("respawn", () -> MC.player.respawn(), () -> MC.player.isAlive() && server(ServerPlayer::isAlive));
        s.act("no window", () -> { if (MC.screen != null) MC.setScreen(null); });
        ClientTests.quiet(40);
    }

    /** Quark opens a shulker box out of the inventory with a right click. What is not saved in this window would be gone. */
    private static void box() {
        start("goods", EditorClientTests::stock);
        clickAt(() -> slot(35), 1);
        ClientTests.quiet(40);
        see("the box is in the hand, and the window still open", () -> isWindow("goods") + " " + carried().is(Items.SHULKER_BOX), "true true");
        clickAt(() -> slot(35), 0);
        complete("a box");
        end();
    }

    // ---------------------------------------------------------------- how it looks

    static void pictures(Script script, String style) {
        use(script);
        ClientTests.style(style);
        for (boolean hotbar : new boolean[] {true, false}) {
            ClientTests.showHotbar(hotbar);
            String name = "notes_" + style + (hotbar ? "" : "_low");
            start("editor", EditorClientTests::stock);
            at(AWAY);
            shot(name + "_editor");
            clickAt(() -> slot(9), 0);
            at(EditorClientTests.row(2));
            shot(name + "_editor_in_hand");
            at(EditorClientTests.EXTRA);
            shot(name + "_editor_extra");
            s.act("not twice", () -> Mods.set(MC.screen, net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class, "lastClickTime", 0L)); // with many frames per second both clicks are one double click
            clickAt(() -> slot(9), 0);
            at(EditorClientTests.row(2));
            shot(name + "_editor_hint");
            start("conditions", EditorClientTests::stock);
            clickAt(() -> slot(20), 0);
            clickAt(ConditionClientTests.SAMPLE, 0);
            clickAt(() -> slot(20), 0);
            at(ConditionClientTests.SAMPLE);
            shot(name + "_conditions");
            at(() -> slot(20));
            shot(name + "_conditions_fits");
            start("goods", EditorClientTests::stock);
            at(AWAY);
            shot(name + "_goods");
            at(PICTURE);
            shot(name + "_goods_hint");
            s.act("to the plus", () -> Mods.call(MC.screen, "scrollTo", 10000));
            clickAt(() -> slot(20), 0);
            at(LIST);
            shot(name + "_goods_in_hand");
            clickAt(() -> slot(20), 0);
            // Random goods: the picture has the hint of its row
            end();
            EditorClientTests.editorFor("minecraft:librarian");
            s.act("random goods", () -> Mods.call(Mods.get(MC.screen, "list"), "scrollTo", 0));
            Supplier<int[]> random = () -> {
                var entries = pool().entries(false);
                for (int i = 0; i < entries.size(); i++) if (entries.get(i).kind() == com.drehverschluss.tradescope.client.editor.DraftEntry.Kind.ORIGINAL) return EditorClientTests.row(i).get();
                throw new IllegalStateException("no random goods");
            };
            at(random);
            see("no tooltip of an example", () -> ((ItemWindow<?>) MC.screen).shownItemAt((int) Mods.get(MC.screen, "left") + random.get()[0], (int) Mods.get(MC.screen, "top") + random.get()[1]).isEmpty(), true);
            shot(name + "_random");
            end();
        }
        ClientTests.showHotbar(true);
        ClientTests.style("vanilla");
    }
}
