package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.button;
import static com.drehverschluss.tradescope.test.ClientInput.click;
import static com.drehverschluss.tradescope.test.ClientInput.hold;
import static com.drehverschluss.tradescope.test.ClientInput.key;
import static com.drehverschluss.tradescope.test.ClientInput.move;
import static com.drehverschluss.tradescope.test.ClientTests.ghosts;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.screen.ItemWindow;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** The own inventory in the windows of Tradescope is the one of the game: the same real clicks and keys in a chest and in there, and afterwards everything lies in the same slots. */
final class PlainInventoryTests {
    private static final int CONTROL = GLFW.GLFW_KEY_LEFT_CONTROL;
    private static final int SEQUENCES = Integer.getInteger("tradescope.plain", 6), LENGTH = 25;
    private static Script s;

    /** One thing a player does, written down so a difference can be read. */
    private record Act(String name, Runnable steps) {}

    private PlainInventoryTests() {}

    // ---------------------------------------------------------------- the three windows and the chest

    private static void clean(ServerPlayer player) {
        ground(player).forEach(ItemEntity::discard);
    }

    private static List<ItemEntity> ground(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(ItemEntity.class, new AABB(player.blockPosition()).inflate(24));
    }

    static void items(ServerPlayer player) {
        clean(player);
        var inventory = player.getInventory();
        inventory.clearContent();
        inventory.selected = 0;
        ItemStack named = new ItemStack(Items.DIAMOND_SWORD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("A"));
        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(new ItemStack(Items.COAL, 3))));
        Object[] all = {0, new ItemStack(Items.WHEAT, 40), 1, new ItemStack(Items.IRON_PICKAXE), 3, new ItemStack(Items.ENDER_PEARL, 9), 9, new ItemStack(Items.WHEAT, 64), 10, new ItemStack(Items.WHEAT, 13), 12, new ItemStack(Items.EMERALD, 20),
            14, named, 15, new ItemStack(Items.DIRT, 5), 20, new ItemStack(Items.COBBLESTONE, 50), 21, new ItemStack(Items.COBBLESTONE, 7), 24, new ItemStack(Items.ENDER_PEARL, 12), 27, bundle, 30, new ItemStack(Items.COAL, 31), 35, Deals.box(new ItemStack(Items.DIAMOND, 3))};
        for (int i = 0; i < all.length; i += 2) inventory.setItem((int) all[i], (ItemStack) all[i + 1]);
        player.inventoryMenu.sendAllDataToRemote(); // no other menu says anything about the other hand
    }

    static void close() {
        s.step("close", () -> { hold(); closeAll(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu && player.inventoryMenu.getCarried().isEmpty() && !com.drehverschluss.tradescope.swap.Swaps.isTrading(player)));
        ClientTests.quiet(40); // trading with a player uses the menu of the inventory: the server would close the next window with the packet that ends the trade
    }

    /** Out of the editor there is the trade window behind it. */
    static void closeAll() {
        for (int i = 0; i < 8 && MC.screen != null; i++) {
            boolean notes = MC.screen instanceof com.drehverschluss.tradescope.client.screen.EditorScreen || MC.screen instanceof com.drehverschluss.tradescope.client.screen.MysteryScreen;
            if (notes && (boolean) Mods.call(Mods.get(MC.screen, "draft"), "isChanged")) { // it would ask what to do with the changes
                Mods.call(MC.screen, "close");
                continue;
            }
            MC.screen.onClose();
        }
    }

    static void chest() {
        close();
        onServer("chest", player -> {
            items(player);
            player.openMenu(new SimpleMenuProvider((id, inventory, one) -> ChestMenu.threeRows(id, inventory, new SimpleContainer(27)), Component.literal("Chest")));
        });
        waitFor("chest", () -> MC.screen instanceof ContainerScreen);
        settle();
    }

    private static void settle() {
        waitFor("inventory has arrived", () -> ghosts() == null);
        s.pause(3);
    }

    private static void merchant() {
        ClientTests.open(PlainInventoryTests::items);
    }

    private static void shop() {
        StallClientTests.with(s);
        StallClientTests.place(3, "Alex");
        onServer("goods", player -> { StallClientTests.goods(player); items(player); });
        StallClientTests.open();
        waitFor("shop", () -> MC.screen instanceof TradeScreen);
        settle();
    }

    private static void players() {
        SwapClientTests.use(s);
        SwapClientTests.open();
        onServer("the same items", PlainInventoryTests::items);
        waitFor("window", () -> MC.screen instanceof SwapScreen);
        settle();
    }

    /** The own shop, on the page where the player sells. */
    private static void own() {
        StallClientTests.with(s);
        StallClientTests.place(5, null);
        StallClientTests.sellMyself();
        onServer("goods", player -> { StallClientTests.goods(player); items(player); });
        waitFor("goods", () -> ((List<?>) Mods.get(StallClientTests.sellPage(), "entries")).size() == 5);
        settle();
    }

    /** The editor of a trader, with the page of an entry in the middle. */
    private static void editor() {
        close();
        EditorClientTests.use(s);
        EditorClientTests.trade(1, "farmer", EditorClientTests.FARMER);
        EditorClientTests.edit();
        onServer("the same items", PlainInventoryTests::items);
        settle();
    }

    /** The conditions of what the trader wants. */
    private static void conditions() {
        editor();
        ClientTests.clickAt(EditorClientTests.row(3), 0);
        ClientTests.clickAt(() -> new int[] {157, 110}, 0);
        waitFor("the conditions", () -> Mods.get(MC.screen, "page") != null);
        settle();
    }

    /** The window for mystery goods, out of the editor and with the menu of the trader. */
    private static void mystery() {
        editor();
        s.act("mystery goods", () -> com.drehverschluss.tradescope.client.ClientMysteries.open("tradescope:weapon", name -> {}));
        waitFor("window", () -> MC.screen instanceof com.drehverschluss.tradescope.client.screen.MysteryScreen);
        settle();
    }

    /** The same window, opened with the item in the hand: only the menu of the inventory is behind it. */
    private static void goods() {
        close();
        MysteryWindowTests.window(s, "tradescope:weapon");
        onServer("the same items", PlainInventoryTests::items);
        settle();
    }

    /** One of the windows of Tradescope with the usual items. */
    static void open(String window) {
        if (window.equals("merchant")) merchant();
        else if (window.equals("editor")) editor();
        else if (window.equals("conditions")) conditions();
        else if (window.equals("mystery")) mystery();
        else if (window.equals("goods")) goods();
        else if (window.equals("shop")) shop();
        else if (window.equals("own")) own();
        else players();
    }

    /** The same window with whatever the player has right now. */
    static void again(String window) {
        if (window.equals("players")) SwapClientTests.again();
        else if (window.equals("own")) StallClientTests.open();
        else if (window.equals("editor") || window.equals("mystery")) {
            EditorClientTests.talk();
            EditorClientTests.edit();
            if (window.equals("mystery")) {
                s.act("mystery goods", () -> com.drehverschluss.tradescope.client.ClientMysteries.open("tradescope:weapon", name -> {}));
                waitFor("window", () -> MC.screen instanceof com.drehverschluss.tradescope.client.screen.MysteryScreen);
            }
        }
        else ClientTests.again();
    }

    // ---------------------------------------------------------------- what a player does

    /** The middle of a slot of the own inventory in whichever window is open. */
    static int[] slot(int slot) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) MC.screen;
        int margin = screen instanceof ItemWindow<?> ? (int) Mods.get(screen, "margin") : 0;
        for (Slot one : screen.getMenu().slots) if (one.container == MC.player.getInventory() && one.getContainerSlot() == slot) return new int[] {one.x + 8 - margin, one.y + 8 - margin};
        throw new IllegalStateException("no slot " + slot);
    }

    private static void to(int slot) {
        s.act("move", () -> { int[] at = slot(slot); move(at[0], at[1]); });
        s.pause(1);
    }

    /** Two clicks of different actions are never a double click, however fast the test is. */
    private static void calm() {
        s.act("calm", () -> Mods.set(MC.screen, AbstractContainerScreen.class, "lastClickTime", 0L));
    }

    private static Act clicks(int slot, int button) {
        return new Act("click " + button + " on " + slot, () -> { calm(); to(slot); s.act("click", () -> click(button)); s.pause(1); });
    }

    private static Act twice(int slot) {
        return new Act("double click on " + slot, () -> { calm(); to(slot); s.act("double click", () -> { click(0); click(0); }); s.pause(1); });
    }

    private static Act drags(int button, int... slots) {
        return new Act("drag " + button + " over " + java.util.Arrays.toString(slots), () -> {
            calm();
            to(slots[0]);
            s.act("press", () -> button(button, true));
            for (int slot : slots) to(slot);
            s.act("let go", () -> button(button, false));
            s.pause(1);
        });
    }

    private static Act keys(int slot, int key, int... held) {
        return new Act("key " + key + (held.length > 0 ? " with " + held[0] : "") + " on " + slot, () -> { calm(); to(slot); s.act("key", () -> { hold(held); key(key); hold(); }); s.pause(1); });
    }

    private static Act outside(int button) {
        return new Act("click " + button + " outside", () -> { calm(); s.act("move", () -> move(-30, 60)); s.pause(1); s.act("click", () -> click(button)); s.pause(1); });
    }

    /** Everything on the list once, in an order in which each of them does something. */
    private static List<Act> everything() {
        return List.of(clicks(9, 0), clicks(16, 0), clicks(16, 1), clicks(17, 1), clicks(17, 1), clicks(16, 0), // pick up, put down, halve, one by one, together
            clicks(14, 0), clicks(15, 0), clicks(14, 0), // exchange
            clicks(20, 0), drags(0, 11, 13, 18, 19), clicks(12, 0), clicks(12, 0), drags(1, 22, 23, 25), clicks(26, 0), // spread with both buttons
            clicks(10, 0), clicks(28, 0), clicks(28, 0), clicks(29, 0), twice(29), clicks(29, 0), // a double click collects
            keys(14, GLFW.GLFW_KEY_1), keys(24, GLFW.GLFW_KEY_4), keys(30, GLFW.GLFW_KEY_9), keys(31, GLFW.GLFW_KEY_2), keys(15, GLFW.GLFW_KEY_F), keys(32, GLFW.GLFW_KEY_F), // numbers and the other hand
            keys(21, GLFW.GLFW_KEY_Q), keys(21, GLFW.GLFW_KEY_Q, CONTROL), keys(33, GLFW.GLFW_KEY_Q), clicks(30, 0), outside(1), outside(0), // thrown away
            clicks(27, 1), clicks(33, 0), clicks(27, 0), clicks(21, 1), clicks(34, 0), clicks(35, 0), clicks(21, 0)); // the bundle and the box
    }

    private static Act random(Random random) {
        int slot = random.nextInt(4) == 0 ? random.nextInt(9) : 9 + random.nextInt(27), button = random.nextInt(2);
        return switch (random.nextInt(12)) {
            case 0, 1, 2, 3, 4 -> clicks(slot, button);
            case 5 -> twice(slot);
            case 6, 7 -> drags(button, random.ints(2 + random.nextInt(4), 0, 36).distinct().toArray());
            case 8, 9 -> keys(slot, GLFW.GLFW_KEY_1 + random.nextInt(9));
            case 10 -> random.nextInt(3) == 0 ? outside(button) : keys(slot, GLFW.GLFW_KEY_F);
            default -> random.nextBoolean() ? keys(slot, GLFW.GLFW_KEY_Q) : keys(slot, GLFW.GLFW_KEY_Q, CONTROL);
        };
    }

    // ---------------------------------------------------------------- the same in both

    /** Every slot, what hangs at the mouse and what was thrown away, on the server. */
    static String state() {
        return server(player -> {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < 41; i++) text.append(i).append(':').append(name(player.getInventory().getItem(i))).append(' ');
            Map<String, Integer> thrown = new java.util.TreeMap<>();
            for (ItemEntity item : ground(player)) thrown.merge(name(item.getItem().copyWithCount(1)), item.getItem().getCount(), Integer::sum);
            return text + "mouse:" + name(player.containerMenu.getCarried()) + " ground:" + thrown;
        });
    }

    private static String name(ItemStack stack) {
        if (stack.isEmpty()) return "-";
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        return stack.getCount() + " " + stack.getHoverName().getString().replace(' ', '_') + (bundle == null ? "" : "(" + bundle.itemCopyStream().map(PlainInventoryTests::name).toList() + ")");
    }

    private static void play(String name, Runnable open, List<Act> acts, List<String> states) {
        open.run();
        for (Act act : acts) {
            act.steps.run();
            waitFor("client and server agree after " + act.name, () -> ghosts() == null && sameCursor());
            s.act("remember", () -> states.add(state()));
        }
        s.act(name, () -> s.check(name + ": the window is still open", MC.screen instanceof AbstractContainerScreen<?>));
    }

    /** Everything the player has and what lies around, with the content of boxes and bundles one by one. Nothing of it may ever get more or less. */
    static String total(ServerPlayer player) {
        return total(player, true);
    }

    static String total(ServerPlayer player, boolean ground) {
        Map<String, Integer> count = new java.util.TreeMap<>();
        for (int i = 0; i < 41; i++) unpack(count, player.getInventory().getItem(i), 1);
        unpack(count, player.containerMenu.getCarried(), 1);
        if (player.containerMenu != player.inventoryMenu) unpack(count, player.inventoryMenu.getCarried(), 1);
        for (int i = 1; i < 5; i++) unpack(count, player.inventoryMenu.getSlot(i).getItem(), 1);
        if (player.containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu) for (int i = 0; i < 2; i++) if (menu.getSlot(i).hasItem()) count.merge("where nobody can see it: " + menu.getSlot(i).getItem(), 1, Integer::sum);
        if (ground) for (ItemEntity item : ground(player)) unpack(count, item.getItem(), 1);
        return count.toString();
    }

    private static void unpack(Map<String, Integer> count, ItemStack stack, int times) {
        if (stack.isEmpty()) return;
        count.merge(stack.getItem().toString(), stack.getCount() * times, Integer::sum);
        stack.getOrDefault(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.EMPTY).nonEmptyItems().forEach(one -> unpack(count, one, stack.getCount() * times));
        stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).items().forEach(one -> unpack(count, one, stack.getCount() * times));
    }

    /** Back to these items if anything has changed. Whatever the client still has on its way arrives before that. */
    static void reset(Script script, java.util.function.Consumer<ServerPlayer> items) {
        script.step("the same items again", () -> server(player -> {
            clean(player);
            player.containerMenu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();
            items.accept(player);
            player.inventoryMenu.sendAllDataToRemote();
            player.containerMenu.sendAllDataToRemote();
            return null;
        }), () -> ghosts() == null && sameCursor());
    }

    static boolean sameCursor() {
        ItemStack client = MC.player.containerMenu.getCarried().copy();
        return server(player -> ItemStack.matches(client, player.containerMenu.getCarried()));
    }

    private static void compare(String what, List<Act> acts, List<String> chest, List<String> here) {
        s.act(what, () -> {
            for (int i = 0; i < acts.size(); i++) {
                if (chest.get(i).equals(here.get(i))) continue;
                s.check(what + ": step " + (i + 1) + ", " + acts.get(i).name + "\n  chest: " + chest.get(i) + "\n  here:  " + here.get(i), false);
                return;
            }
            s.check(what + ": " + acts.size() + " steps like in a chest", true);
        });
    }

    static void use(Script script) {
        s = script;
    }

    /** @param windows which of them, "merchant", "shop", "own", "players", "editor", "conditions", "mystery" and "goods" */
    static void script(Script script, String... windows) {
        use(script);
        ClientTests.use(s);
        Map<String, Runnable> all = new LinkedHashMap<>();
        all.put("merchant", PlainInventoryTests::merchant);
        all.put("shop", PlainInventoryTests::shop);
        all.put("own", PlainInventoryTests::own);
        all.put("players", PlainInventoryTests::players);
        for (String window : List.of("editor", "conditions", "mystery", "goods")) all.put(window, () -> open(window));
        if (!all.keySet().stream().limit(4).toList().containsAll(List.of(windows))) onServer("creative mode", player -> player.setGameMode(net.minecraft.world.level.GameType.CREATIVE)); // the chest as well
        List<List<Act>> lists = new ArrayList<>(List.of(everything()));
        for (int seed = 0; seed < SEQUENCES; seed++) {
            Random random = new Random(20261229 + seed);
            lists.add(java.util.stream.Stream.generate(() -> random(random)).limit(LENGTH).toList());
        }
        for (int i = 0; i < lists.size(); i++) {
            List<Act> acts = lists.get(i);
            List<String> chest = new ArrayList<>();
            play("chest", PlainInventoryTests::chest, acts, chest);
            for (String window : windows) {
                List<String> here = new ArrayList<>();
                play(window, all.get(window), acts, here);
                compare(window + (i == 0 ? ", everything once" : ", random sequence " + i), acts, chest, here);
            }
        }
        close();
        onServer("clean", PlainInventoryTests::clean);
    }
}
