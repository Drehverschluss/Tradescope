package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.button;
import static com.drehverschluss.tradescope.test.ClientInput.click;
import static com.drehverschluss.tradescope.test.ClientInput.hold;
import static com.drehverschluss.tradescope.test.ClientInput.key;
import static com.drehverschluss.tradescope.test.ClientInput.move;
import static com.drehverschluss.tradescope.test.ClientInput.wheel;
import static com.drehverschluss.tradescope.test.ClientTests.ghosts;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.screen.ItemWindow;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** What the inventory mods of a large pack do in a chest, and the same with the same clicks in a window of Tradescope. Prints one line for each of them: [TABLE] mod | what | in a chest | here. */
final class ModCompareTests {
    private static final int SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT;
    private static final int MARKED = 11;
    private static Script s;
    /** What was seen, by check and window. */
    private static final Map<String, Map<String, String>> SEEN = new LinkedHashMap<>();
    private static String window;

    private ModCompareTests() {}

    static void script(Script script, String here) {
        s = script;
        ClientTests.use(script);
        PlainInventoryTests.use(script);
        s.act("nothing seen yet", SEEN::clear); // there can be another window before this one in the same run
        for (String one : new String[] {"chest", here}) {
            if (Mods.loaded("mousetweaks")) mouseTweaks(one, here);
            if (Mods.loaded("trashslot")) trashSlot(one);
            if (Mods.loaded("inventorysorter")) sorter(one);
            if (Mods.loaded("quark")) quark(one);
            if (Mods.loaded("immersiveui")) immersive(one);
            if (Mods.loaded("highlighter") && !here.equals("goods")) highlighter(one); // the item in the hand would be in its way, and the class is the same as out of the editor
            looks(one);
            if (Mods.loaded("sophisticatedbackpacks")) backpack(one);
            if (Mods.loaded("jei")) jei(one);
        }
        s.act("table", () -> SEEN.forEach((what, seen) -> {
            String chest = seen.get("chest"), now = seen.get(here);
            TestMod.LOG.info("[TABLE] {} | {} | {}", what, chest, now);
            boolean differs = what.startsWith("!"); // on purpose, see the report
            s.check(what + ": " + (chest.equals(now) ? "the same" : "chest " + chest + ", here " + now), chest.equals(now) != differs);
        }));
    }

    /** Pictures of the item under the mouse with Immersive UI, in every style: nothing of the size of the slot may lie on it. The light place is behind it, in front of the colors of RarityCore. */
    static void large(Script script, String here) {
        s = script;
        ClientTests.use(script);
        PlainInventoryTests.use(script);
        for (String style : new String[] {"vanilla", "ashen", "hudscope"}) {
            ClientTests.style(style);
            open(here);
            if (here.equals("players")) with(35, Deals.box(new ItemStack(Items.DIAMOND)));
            boolean offers = !here.equals("own");
            if (offers) {
                s.act("shift", () -> hold(SHIFT));
                clicks(9, 0);
                s.act("no shift", () -> hold());
                s.pause(3);
                s.act("offered", () -> s.check(here + ": wheat is offered", offered(9) > 0));
            } else { // what fits a wish has a frame, everything else is darker
                StallClientTests.press(StallClientTests.line(3));
                ClientTests.clickAt(() -> new int[] {157, 105}, 0);
                waitFor("the conditions", () -> Mods.get(StallClientTests.sellPage(), "page") != null);
            }
            Map<String, Integer> places = new LinkedHashMap<>();
            places.put("usual", 14);
            places.put(offers ? "offered" : "fits", 9);
            places.put("coal", 30);
            places.put("stone", 20);
            places.put("box", 35);
            places.forEach((what, slot) -> {
                to(slot);
                long[] end = new long[1];
                s.step("grow", () -> end[0] = System.currentTimeMillis() + 500, () -> System.currentTimeMillis() > end[0]);
                s.act("grown", () -> s.check(style + ", " + here + ": " + what + " has grown", grown(slot) == 1));
                shot("large_" + style + "_" + here + "_" + what);
            });
            s.act("away", () -> { int[] at = PlainInventoryTests.slot(33); move(at[0], at[1]); });
            s.pause(2);
            shot("large_" + style + "_" + here + "_leaving");
        }
    }

    // ---------------------------------------------------------------- helpers

    private static void open(String one) {
        s.act("window", () -> window = one);
        if (one.equals("chest")) PlainInventoryTests.chest();
        else PlainInventoryTests.open(one);
    }

    private static void with(int slot, ItemStack stack) {
        onServer("one more", player -> player.getInventory().setItem(slot, stack.copy()));
        waitFor("it is there", () -> ghosts() == null);
        s.pause(2);
    }

    private static void to(int slot) {
        s.act("move", () -> { int[] at = PlainInventoryTests.slot(slot); move(at[0], at[1]); });
        s.pause(2);
    }

    private static void note(String what, Supplier<Object> seen) {
        s.act(what, () -> SEEN.computeIfAbsent(what, one -> new LinkedHashMap<>()).put(window, "" + seen.get()));
    }

    /** The slots, the mouse and the ground, once both sides agree. */
    private static void state(String what) {
        s.pause(4);
        ClientTests.quiet(20);
        waitFor("agree", () -> ghosts() == null && PlainInventoryTests.sameCursor());
        note(what, PlainInventoryTests::state);
    }

    private static void clicks(int slot, int button) {
        to(slot);
        s.act("click", () -> { Mods.set(MC.screen, AbstractContainerScreen.class, "lastClickTime", 0L); click(button); });
        s.pause(1);
    }

    private static void drags(int button, int... slots) {
        to(slots[0]);
        s.act("press", () -> { Mods.set(MC.screen, AbstractContainerScreen.class, "lastClickTime", 0L); button(button, true); });
        for (int slot : slots) to(slot);
        s.act("let go", () -> button(button, false));
        s.pause(1);
    }

    // ---------------------------------------------------------------- Mouse Tweaks

    private static void mouseTweaks(String one, String here) {
        open(one);
        drags(0, 20, 21, 30);
        state("Mouse Tweaks | drag with the left button collects the same items");
        open(one);
        clicks(20, 0);
        drags(1, 11, 13, 11, 16, 13);
        state("Mouse Tweaks | drag with the right button, also twice over a slot");
        open(one);
        s.act("shift", () -> hold(SHIFT));
        drags(0, 9, 10, 14, 20);
        s.act("no shift", () -> hold());
        s.pause(4);
        if (!one.equals("chest")) ClientTests.quiet(60);
        note("Mouse Tweaks | drag with Shift takes every stack on its way", () -> NoteClientTests.isNotes(one) ? NoteClientTests.areNoted(4) : one.equals("chest") || one.equals("own")
            ? List.of(9, 10, 20).stream().allMatch(slot -> MC.player.getInventory().getItem(slot).isEmpty())
            : List.of(9, 14).stream().allMatch(slot -> offered(slot) > 0)); // 13 wheat are no bundle, and for cobblestone there are several goods
        if (!one.equals("chest") && here.equals("players")) note("Mouse Tweaks | drag with Shift takes every stack on its way", () -> List.of(9, 10, 20).stream().allMatch(slot -> offered(slot) == MC.player.getInventory().getItem(slot).getCount()));
        open(one);
        String[] before = new String[1];
        s.act("before", () -> before[0] = ClientTests.slots());
        to(20);
        s.act("wheel", () -> wheel(-1));
        s.pause(4);
        ClientTests.quiet(20);
        note("!Mouse Tweaks | wheel moves one item into the other inventory", () -> !ClientTests.slots().equals(before[0]));
    }

    private static int offered(int slot) {
        ItemStack stack = MC.player.getInventory().getItem(slot);
        if (window.equals("players")) return stack.getCount() - (int) Mods.call(MC.screen, "left", slot);
        return stack.getCount() - ((com.drehverschluss.tradescope.client.TradeTable) Mods.get(MC.screen, "table")).left(slot).getCount();
    }

    // ---------------------------------------------------------------- Trash Slot

    private static void trashSlot(String one) {
        open(one);
        s.act("away from every slot", () -> move(3, 3));
        s.pause(2);
        s.act("show it", () -> {
            Object settings = Mods.get(Mods.type("net.blay09.mods.trashslot.client.TrashSlotGuiHandler"), "currentContainerSettings");
            if (!(boolean) Mods.call(settings, "isEnabled")) key(GLFW.GLFW_KEY_T);
        });
        s.pause(6);
        clicks(20, 0);
        s.act("to the trash", ModCompareTests::toTrash);
        s.pause(2);
        s.act("throw it in", () -> click(0));
        state("Trash Slot | an item from the mouse into the trash");
        s.act("to the trash", ModCompareTests::toTrash);
        s.pause(2);
        s.act("get it back", () -> click(0));
        s.pause(4);
        ClientTests.quiet(20);
        clicks(31, 0);
        state("Trash Slot | and back again");
        to(15);
        s.act("delete", () -> key(GLFW.GLFW_KEY_DELETE));
        state("Trash Slot | Delete");
        to(9);
        s.act("delete all", () -> { hold(SHIFT); key(GLFW.GLFW_KEY_DELETE); hold(); });
        state("Trash Slot | Shift + Delete");
    }

    private static void toTrash() {
        Slot trash = (Slot) Mods.call(Mods.type("net.blay09.mods.trashslot.client.TrashSlotGuiHandler"), "getTrashSlot");
        int margin = MC.screen instanceof ItemWindow<?> ? (int) Mods.get(MC.screen, "margin") : 0;
        move(trash.x + 8 - margin, trash.y + 8 - margin);
    }

    // ---------------------------------------------------------------- Inventory Sorter and Quark

    private static void sorter(String one) {
        open(one);
        to(20);
        s.act("sort", () -> click(2));
        state("Inventory Sorter | the middle button sorts the inventory");
        to(3);
        s.act("sort", () -> click(2));
        state("Inventory Sorter | and the hotbar");
    }

    private static void quark(String one) {
        open(one);
        if (!one.equals("chest")) s.act("only one", () -> s.same("buttons of Quark", ((AbstractContainerScreen<?>) MC.screen).children().stream().filter(child -> child.getClass().getName().contains("quark")).count(), 1L));
        if (one.equals("own")) for (boolean setUp : new boolean[] {true, false}) {
            StallClientTests.press(setUp ? StallClientTests.SET_UP : StallClientTests.BACK);
            s.act("only beside the inventory", () -> s.same("buttons of Quark on the page " + (setUp ? "without" : "with") + " the inventory", ((AbstractContainerScreen<?>) MC.screen).children().stream().filter(child -> child.getClass().getName().contains("quark")).count(), setUp ? 0L : 1L));
        }
        note("Quark | the button that sorts the inventory", () -> quarkButton() != null);
        s.act("press it", () -> { GuiEventListener button = quarkButton(); if (button != null) Mods.call(button, "onPress"); });
        state("Quark | sorted with its button");
        open(one);
        clicks(15, 0);
        clicks(35, 1);
        state("Quark | a right click puts the item at the mouse into the box");
    }

    /** The one beside the own inventory, a chest has one of its own. */
    private static GuiEventListener quarkButton() {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) MC.screen;
        int[] slot = PlainInventoryTests.slot(17);
        int margin = screen instanceof ItemWindow<?> ? (int) Mods.get(screen, "margin") : 0, y = screen.getGuiTop() + margin + slot[1];
        GuiEventListener last = null; // beside a chest there are others to the left of it
        for (GuiEventListener child : screen.children()) if (child.getClass().getName().contains("quark") && Math.abs(child.getRectangle().top() - y) < 30 && (last == null || child.getRectangle().left() > last.getRectangle().left())) last = child;
        return last;
    }

    // ---------------------------------------------------------------- what is drawn

    /** How far the item in this slot has grown, 0 to 1. */
    private static float grown(int index) {
        Slot slot = ((AbstractContainerScreen<?>) MC.screen).getMenu().slots.stream().filter(one -> one.container == MC.player.getInventory() && one.getContainerSlot() == index).findFirst().orElseThrow();
        float most = 0;
        try {
            for (Field field : AbstractContainerScreen.class.getDeclaredFields()) {
                if (!field.getName().contains("expandingProgress") || field.getType() != Map.class) continue;
                field.setAccessible(true);
                if (field.get(MC.screen) instanceof Map<?, ?> map && map.get(slot) instanceof Float progress) most = Math.max(most, progress);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        return most;
    }

    private static void immersive(String one) {
        open(one);
        to(12);
        long[] end = new long[1];
        s.step("grow", () -> end[0] = System.currentTimeMillis() + 900, () -> System.currentTimeMillis() > end[0]);
        note("Immersive UI | the item under the mouse grows", () -> grown(12) == 1 && grown(14) == 0);
        shot("mods_" + one + "_grown");
        clicks(21, 0);
        s.act("away", () -> { int[] at = PlainInventoryTests.slot(33); move(at[0], at[1]); });
        s.pause(3);
        shot("mods_" + one + "_matching");
        note("Immersive UI | the same items float while one hangs at the mouse", () -> MC.player.containerMenu.getCarried().is(Items.COBBLESTONE)); // seen in the picture
        clicks(21, 0);
    }

    private static void highlighter(String one) {
        s.step("nothing open", () -> { hold(); PlainInventoryTests.closeAll(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
        open(one);
        s.step("nothing open", PlainInventoryTests::closeAll, () -> MC.screen == null);
        onServer("something on the ground", player -> {
            for (int i = 9; i < 36; i++) if (i != MARKED && player.getInventory().getItem(i).isEmpty()) player.getInventory().setItem(i, new ItemStack(Items.STICK, 64));
            for (int i = 0; i < 9; i++) if (player.getInventory().getItem(i).isEmpty()) player.getInventory().setItem(i, new ItemStack(Items.STICK, 64));
            ItemEntity item = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.GOLDEN_APPLE, 2));
            item.setNoPickUpDelay();
            player.level().addFreshEntity(item);
        });
        waitFor("picked up", () -> MC.player.getInventory().countItem(Items.GOLDEN_APPLE) == 2);
        s.pause(5);
        note("Highlighter | what was picked up is marked", () -> marks().contains(MARKED));
        if (one.equals("chest")) onServer("chest", player -> player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, p) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory, new net.minecraft.world.SimpleContainer(27)), net.minecraft.network.chat.Component.literal("Chest"))));
        else PlainInventoryTests.again(one);
        waitFor("open", () -> MC.screen instanceof AbstractContainerScreen<?>);
        s.act("away", () -> move(3, 3));
        s.pause(20);
        note("Highlighter | still marked in the window, drawn in front of the item", () -> marks().contains(MARKED) && MC.player.getInventory().getItem(MARKED).is(Items.GOLDEN_APPLE));
        shot("mods_" + one + "_marked");
        to(MARKED);
        s.pause(10);
        note("Highlighter | gone once the mouse was there", () -> !marks().contains(MARKED));
    }

    @SuppressWarnings("unchecked")
    private static java.util.Set<Integer> marks() {
        return (java.util.Set<Integer>) Mods.get(Mods.type("com.anthonyhilyard.highlighter.Highlighter"), "markedSlots");
    }

    /** RarityCore, Statscope and Tooltip Overhaul: seen in the pictures. */
    private static void looks(String one) {
        open(one);
        with(33, new ItemStack(Items.NETHERITE_CHESTPLATE));
        s.act("away", () -> move(3, 3));
        s.pause(30);
        shot("mods_" + one + "_colors");
        to(33);
        s.act("count hints", () -> ClientInput.hints = 0);
        s.pause(15);
        note("Statscope and Tooltip Overhaul | the tooltip of an item", () -> ClientInput.hints > 0 && !ClientTests.tooltip.isEmpty() && ClientTests.tooltip.getFirst().contains("Netherite"));
        shot("mods_" + one + "_tooltip");
        clicks(33, 0);
        s.act("count hints", () -> ClientInput.hints = 0);
        s.pause(10);
        s.act("which", () -> { if (ClientInput.hints > 0) TestMod.LOG.info("[INFO] {} hints in {} with {} in the hand: {}", ClientInput.hints, window, MC.player.containerMenu.getCarried(), ClientInput.lastHint.stream().map(part -> part.getClass().getSimpleName() + (part instanceof net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip ? " " + Mods.text(part) : "")).toList()); });
        note("Statscope and Tooltip Overhaul | none while something hangs at the mouse", () -> ClientInput.hints == 0);
        clicks(33, 0);
    }

    // ---------------------------------------------------------------- Sophisticated Backpacks and JEI

    private static void backpack(String one) {
        open(one);
        with(33, new ItemStack(Mods.item("sophisticatedbackpacks:backpack")));
        clicks(33, 0);
        clicks(32, 0);
        note("Sophisticated Backpacks | a backpack can be moved", () -> MC.player.getInventory().getItem(32).is(Mods.item("sophisticatedbackpacks:backpack")) && MC.player.getInventory().getItem(33).isEmpty());
        var before = new net.minecraft.client.gui.screens.Screen[1];
        s.act("window", () -> before[0] = MC.screen);
        to(32);
        s.act("open it", () -> key(GLFW.GLFW_KEY_B));
        ClientTests.quiet(60);
        note("!Sophisticated Backpacks | its key opens it", () -> MC.screen != before[0]);
        s.step("close", () -> { if (MC.screen != null) MC.player.closeContainer(); }, () -> MC.screen == null);
    }

    private static void jei(String one) {
        open(one);
        var before = new net.minecraft.client.gui.screens.Screen[1];
        s.act("window", () -> before[0] = MC.screen);
        to(12);
        s.pause(6);
        s.act("uses", () -> key(GLFW.GLFW_KEY_U));
        s.pause(20);
        note("JEI | the recipes of an item in the inventory", () -> MC.screen != before[0]);
        s.act("back", () -> { if (MC.screen != before[0]) key(GLFW.GLFW_KEY_ESCAPE); });
        waitFor("back", () -> MC.screen == before[0]);
        clicks(12, 0);
        clicks(31, 0);
        state("JEI | and afterwards the inventory still works");
    }
}
