package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.client.ClientTrading;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** K and the parts of A and B that need a real client: real clicks and keys, mods of the inventory, slow connections, ghost items. */
final class ClientTests {
    private static Script s;
    private static Villager villager; // on the server
    private static String before;
    /** The text of the last item tooltip. */
    static List<String> tooltip = List.of();

    private ClientTests() {}

    /** The helpers in here also work for other scripts. */
    static void use(Script script) {
        s = script;
    }

    static void script(Script script) {
        use(script);
        s.pause(100);
        Map<String, Runnable> parts = new LinkedHashMap<>();
        parts.put("items", () -> { followsItems(); missingItems(); fullInventory(); hotbar(); });
        parts.put("found", () -> FoundClientTests.script(s));
        parts.put("clicks", ClientTests::everyClick);
        parts.put("keys", ClientTests::everyKey);
        parts.put("styles", ClientTests::styles);
        parts.put("mods", ClientTests::mods);
        parts.put("files", () -> { lockedGoods(); otherFilesWithFullTable(); vanillaWindow(); overview(); });
        if (!Boolean.getBoolean("tradescope.short")) for (int delay : new int[] {0, 200, 1000}) parts.put("slow" + delay, () -> slowConnection(delay));
        List<String> only = List.of(System.getProperty("tradescope.only", "").split(","));
        parts.forEach((name, part) -> { if (only.stream().anyMatch(name::startsWith)) part.run(); });
    }

    private static void styles() {
        for (boolean shown : new boolean[] {false, true}) {
            showHotbar(shown);
            hiddenSlots();
        }
        style("hudscope"); // the only one with a frame around the window
        hiddenSlots();
        automaticStyle();
        frame();
        style("vanilla");
        changeStyles();
    }

    private static void mods() {
        if (Mods.loaded("inventorysorter")) inventorySorter();
        if (Mods.loaded("trashslot")) trashSlot();
        if (Mods.loaded("sophisticatedbackpacks")) backpack();
        if (Mods.loaded("quark")) backKey();
    }

    // ---------------------------------------------------------------- helpers

    /** Runs on the server and waits for it. */
    static <T> T server(Function<ServerPlayer, T> action) {
        var server = MC.getSingleplayerServer();
        return server.submit(() -> action.apply(server.getPlayerList().getPlayer(MC.player.getUUID()))).join();
    }

    static void onServer(String name, Consumer<ServerPlayer> action) {
        s.act(name, () -> server(player -> { action.accept(player); return null; }));
    }

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    static boolean ready() {
        return MC.screen instanceof TradeScreen screen && !ClientTrading.isWaiting(screen.getMenu());
    }

    private static boolean tradeAllowed() {
        return ((AbstractWidget) Mods.get(MC.screen, "trade")).active;
    }

    /** Client and server slot by slot, null if they agree. */
    static String ghosts() {
        List<ItemStack> client = new ArrayList<>();
        for (int i = 0; i < 41; i++) client.add(MC.player.getInventory().getItem(i).copy());
        return server(player -> {
            for (int i = 0; i < 41; i++) if (!ItemStack.matches(client.get(i), player.getInventory().getItem(i))) return "slot " + i + ": client " + client.get(i) + ", server " + player.getInventory().getItem(i);
            return null;
        });
    }

    static String slots() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 41; i++) text.append(MC.player.getInventory().getItem(i)).append(i == 8 ? " | " : ", ");
        return text.toString();
    }

    static String owned() {
        return server(player -> { Ledger ledger = Ledger.of(player); return ledger.money() + " " + ledger; });
    }

    /** Like {@link #owned}, but without the data: a new backpack gets its key when it is opened for the first time. */
    private static String kinds() {
        return server(player -> {
            Map<String, Integer> counts = new java.util.TreeMap<>();
            for (ItemStack stack : player.getInventory().items) if (!stack.isEmpty()) counts.merge(stack.getItem().toString(), stack.getCount(), Integer::sum);
            return counts.toString();
        });
    }

    static void waitFor(String what, BooleanSupplier until) {
        s.step(what, () -> {}, until);
    }

    static void quiet(int delay) {
        long[] end = new long[1];
        s.step("wait for the connection", () -> end[0] = System.currentTimeMillis() + 5L * delay + 400, () -> System.currentTimeMillis() >= end[0]);
    }

    static void agree(String what) {
        waitFor("client and server agree: " + what, () -> ghosts() == null);
        s.act(what, () -> { String ghost = ghosts(); s.check(what + ": client and server show the same" + (ghost == null ? "" : ", but " + ghost), ghost == null); });
    }

    static void shot(String name) {
        s.pause(6);
        s.act("picture", () -> Screenshot.grab(MC.gameDirectory, name + ".png", MC.getMainRenderTarget(), message -> {}));
        s.pause(3);
    }

    static void at(Supplier<int[]> place) {
        s.act("move", () -> { int[] at = place.get(); move(at[0], at[1]); });
        s.pause(2);
    }

    static void clickAt(Supplier<int[]> place, int button) {
        at(place);
        s.act("click", () -> click(button));
        s.pause(1);
    }

    private static final Supplier<int[]> TRADE = () -> new int[] {229, 80}, AWAY = () -> new int[] {150, 118};

    /** A villager with all offers, the given inventory and an open window. */
    private static void open(Consumer<ServerPlayer> inventory) {
        close();
        onServer("inventory", player -> {
            player.getInventory().clearContent();
            player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
            inventory.accept(player);
            villager = EntityType.VILLAGER.create(player.serverLevel());
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            villager.setOffers(Deals.all());
            villager.setVillagerXp(1);
            villager.setNoAi(true);
            villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
            player.serverLevel().addFreshEntity(villager);
        });
        s.act("remember", () -> before = owned());
        onServer("open", player -> player.interactOn(villager, InteractionHand.MAIN_HAND));
        waitFor("trade window", ClientTests::ready);
        waitFor("inventory has arrived", () -> ghosts() == null);
        s.pause(3);
    }

    private static void close() {
        s.step("close", () -> { if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
    }

    private static void stock(ServerPlayer player) {
        var inventory = player.getInventory();
        inventory.setItem(0, new ItemStack(Items.WHEAT, 40));
        inventory.setItem(9, new ItemStack(Items.DIRT, 5));
        inventory.setItem(12, new ItemStack(Items.WHEAT, 64));
        inventory.setItem(16, new ItemStack(Items.EMERALD, 20));
        inventory.setItem(20, InventoryTests.named("A"));
        inventory.setItem(23, new ItemStack(Items.COBBLESTONE, 50));
        inventory.setItem(26, InventoryTests.named("B"));
        inventory.setItem(30, new ItemStack(Items.WHEAT, 30));
        inventory.setItem(35, box(new ItemStack(Items.DIAMOND, 3)));
    }

    private static String onTable() {
        return names(table().given()) + " > " + names(table().received()) + " " + table().plan().reason();
    }

    private static String names(List<TradeTable.Entry> entries) {
        return entries.stream().map(entry -> entry.count() + " " + entry.stack().getHoverName().getString()).toList().toString();
    }

    private static void swap(ServerPlayer player, int a, int b) {
        ItemStack stack = player.getInventory().getItem(a);
        player.getInventory().setItem(a, player.getInventory().getItem(b));
        player.getInventory().setItem(b, stack);
    }

    // ---------------------------------------------------------------- items on the table are moved or taken away

    private static void followsItems() {
        open(ClientTests::stock);
        clickAt(() -> slot(26), 0); // the sword called B
        clickAt(() -> slot(12), 0);
        clickAt(() -> slot(12), 0);
        s.act("table", () -> s.same("on the table", onTable(), "[1 B, 40 Wheat] > [1 Bow] OK"));
        onServer("everything changes its place", player -> { swap(player, 26, 9); swap(player, 12, 31); swap(player, 20, 26); });
        agree("after moving");
        s.pause(5);
        s.act("table", () -> {
            s.same("the table follows the items", onTable(), "[1 B, 40 Wheat] > [1 Bow] OK");
            s.check("slots of the table: " + table().lines(), table().lines().stream().flatMap(line -> line.slots().stream()).allMatch(use -> use.item().is(Items.WHEAT) ? use.slot() == 30 || use.slot() == 31 : use.slot() == 9));
            s.check("trade is allowed", tradeAllowed());
        });
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("after the trade");
        s.act("sold", () -> s.check("the right sword was sold: " + slots(), server(player -> player.getInventory().getItem(26).getHoverName().getString().equals("A") && !player.getInventory().getItem(9).is(Items.DIAMOND_SWORD))));
        // split over two slots
        clickAt(() -> offer(COBBLE_TO_CLAY), 0);
        clickAt(() -> offer(COBBLE_TO_CLAY), 0);
        onServer("split", player -> { player.getInventory().setItem(33, player.getInventory().getItem(23).split(45)); });
        agree("after splitting");
        s.pause(5);
        s.act("table", () -> s.check("cobblestone from two slots: " + onTable(), onTable().equals("[20 Cobblestone] > [10 Clay Ball] OK")));
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("after the trade from two slots");
        close();
    }

    private static void missingItems() {
        open(ClientTests::stock);
        clickAt(() -> slot(26), 0);
        clickAt(() -> offer(COBBLE_TO_CLAY), 0);
        s.act("table", () -> s.same("on the table", onTable(), "[1 B, 10 Cobblestone] > [1 Bow, 5 Clay Ball] OK"));
        onServer("the sword is gone, another one takes its place", player -> { player.getInventory().setItem(26, player.getInventory().getItem(20)); player.getInventory().setItem(20, ItemStack.EMPTY); });
        agree("after taking the sword away");
        s.act("locked", () -> s.check("not tradeable while something is missing", !tradeAllowed()));
        waitFor("the table lets go", () -> table().isComplete());
        s.act("table", () -> {
            s.same("only the rest is left", onTable(), "[10 Cobblestone] > [5 Clay Ball] OK");
            s.check("a notice says so: " + Mods.get(MC.screen, "notice"), Mods.get(MC.screen, "notice") != null);
        });
        at(AWAY);
        shot("item_gone");
        s.act("trade again", () -> s.check("the rest can be traded", tradeAllowed()));
        waitFor("the notice disappears", () -> Mods.get(MC.screen, "notice") == null);
        close();
    }

    // ---------------------------------------------------------------- full inventory

    private static void fullInventory() {
        Map<String, Consumer<ServerPlayer>> cases = new LinkedHashMap<>();
        cases.put("goods", player -> { player.getInventory().setItem(9, new ItemStack(Items.EMERALD, 64)); fill(player); });
        cases.put("change", player -> { player.getInventory().setItem(9, new ItemStack(Items.EMERALD_BLOCK, 2)); player.getInventory().setItem(10, new ItemStack(Items.CAKE)); player.getInventory().setItem(11, new ItemStack(Items.BREAD, 40)); fill(player); });
        cases.put("payout", player -> { player.getInventory().setItem(9, new ItemStack(Items.WHEAT, 64)); fill(player); });
        cases.forEach((name, inventory) -> {
            open(inventory);
            clickAt(() -> name.equals("payout") ? slot(9) : offer(name.equals("change") ? BUY_BREAD : BUY_CAKE), 0);
            at(TRADE);
            s.act("full", () -> {
                s.same(name + " do not fit, reason", table().plan().reason(), TradeReason.INVENTORY_FULL);
                s.check(name + " do not fit: the button is grey", !tradeAllowed());
                watch();
                click(0);
                s.check(name + " do not fit: a click sends nothing " + sent(), sent().isEmpty());
            });
            shot("inventory_full_" + name);
            onServer("make room", player -> { for (int i = 30; i < 36; i++) player.getInventory().setItem(i, ItemStack.EMPTY); });
            waitFor(name + " fit now", ClientTests::tradeAllowed);
            clickAt(TRADE, 0);
            waitFor("answer", ClientTests::ready);
            agree("after making room for the " + name);
            close();
        });
    }

    static void fill(ServerPlayer player) {
        for (int i = 0; i < 36; i++) if (player.getInventory().getItem(i).isEmpty()) player.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
    }

    // ---------------------------------------------------------------- every click and every key

    private static Map<String, Supplier<int[]>> places() {
        Map<String, Supplier<int[]>> places = new LinkedHashMap<>();
        places.put("wanted item", () -> slot(12));
        places.put("unwanted item", () -> slot(9));
        places.put("sword", () -> slot(20));
        places.put("box", () -> slot(35));
        places.put("empty slot", () -> slot(14));
        places.put("item in the hotbar", () -> slot(0));
        places.put("empty slot in the hotbar", () -> slot(4));
        places.put("item given", () -> given(0));
        places.put("item received", () -> received(0));
        places.put("empty place of the table", () -> given(6));
        places.put("goods", () -> offer(BUY_CAKE));
        places.put("text of a row", () -> new int[] {60, offer(BUY_CAKE)[1]});
        places.put("trade button", TRADE);
        places.put("clear button", () -> new int[] {263, 80});
        places.put("new offers button", () -> new int[] {265, 12});
        places.put("border", () -> new int[] {3, 100});
        places.put("outside", () -> new int[] {-15, 60});
        return places;
    }

    static int[][] modifiers() {
        int shift = GLFW.GLFW_KEY_LEFT_SHIFT, control = GLFW.GLFW_KEY_LEFT_CONTROL, alt = GLFW.GLFW_KEY_LEFT_ALT;
        return new int[][] {{}, {shift}, {control}, {alt}, {shift, control}, {shift, alt}, {control, alt}, {shift, control, alt}};
    }

    /** Something on both sides of the table; nothing for the trade button, so that it stays locked. */
    private static void prepareTable(String place) {
        table().clear();
        if (place.equals("trade button")) return;
        table().put(table().one(SELL_WHEAT, null));
        table().put(table().one(BUY_BREAD, null));
    }

    private static int tried;
    private static boolean closed;

    private static void combination(String place, Supplier<int[]> at, String what, int[] held, Runnable action) {
        s.act("prepare", () -> { if (!(MC.screen instanceof TradeScreen)) return; hold(held); prepareTable(place); int[] p = at.get(); move(p[0], p[1]); watch(); before = slots(); });
        s.pause(1);
        s.act(what, () -> { if (MC.screen instanceof TradeScreen) action.run(); });
        s.pause(1);
        s.act("check", () -> {
            tried++;
            String name = what + " on " + place + " with " + held.length + " keys held " + java.util.Arrays.toString(held);
            if (!(MC.screen instanceof TradeScreen)) {
                if (!closed) s.check(name + ": the window is still open, now " + MC.screen, false);
                closed = true; // once is enough
                return;
            }
            if (!MC.player.containerMenu.getCarried().isEmpty()) s.check(name + ": nothing at the cursor, but " + MC.player.containerMenu.getCarried(), false);
            // The middle click of Inventory Sorter sorts, and the answer may arrive some combinations later.
            boolean same = Mods.loaded("inventorysorter") ? sorted(slots()).equals(sorted(before)) : slots().equals(before);
            if (!same) s.check(name + ": nothing moved, but " + before + " became " + slots(), false);
            if (sent().stream().anyMatch(packet -> !packet.contains(":") || packet.startsWith("tradescope:"))) s.check(name + ": no click reaches the server, but " + sent(), false);
        });
    }

    private static List<String> sorted(String slots) {
        return java.util.Arrays.stream(slots.split("[,|] *")).map(String::trim).sorted().toList();
    }

    private static void everyClick() {
        open(ClientTests::stock);
        String[] start = new String[1];
        s.act("count", () -> { start[0] = owned(); tried = 0; });
        places().forEach((place, at) -> {
            for (int[] held : modifiers()) {
                for (int button = 0; button < 5; button++) {
                    if (button == 3 && Mods.loaded("quark")) continue; // the back key of Quark closes every window, see backKey()
                    int b = button;
                    combination(place, at, "click " + b, held, () -> click(b));
                }
                for (int button = 0; button < 3; button++) {
                    int b = button;
                    combination(place, at, "double click " + b, held, () -> { click(b); click(b); });
                    combination(place, at, "drag " + b, held, () -> {
                        button(b, true);
                        for (int slot = 9; slot < 18; slot++) move(slot(slot)[0], slot(slot)[1]);
                        move(-15, 60);
                        button(b, false);
                    });
                }
                for (int notch : new int[] {1, -1}) combination(place, at, "wheel " + notch, held, () -> wheel(notch));
            }
        });
        s.act("release", ClientInput::hold);
        quiet(20);
        agree("after all clicks");
        s.act("count", () -> { s.check(tried + " combinations of clicks tried", tried > 1000); s.same("items after all clicks", owned(), start[0]); });
        close();
    }

    private static void everyKey() {
        open(ClientTests::stock);
        String[] start = new String[1];
        s.act("count", () -> { start[0] = owned(); tried = 0; });
        places().forEach((place, at) -> {
            for (int[] held : modifiers()) for (int key : new int[] {GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_3, GLFW.GLFW_KEY_4, GLFW.GLFW_KEY_5, GLFW.GLFW_KEY_6, GLFW.GLFW_KEY_7, GLFW.GLFW_KEY_8, GLFW.GLFW_KEY_9, GLFW.GLFW_KEY_Q,
                GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_ENTER}) {
                // Trash Slot really deletes there, see trashSlot()
                if (key == GLFW.GLFW_KEY_DELETE && Mods.loaded("trashslot") && List.of("wanted item", "unwanted item", "sword", "box", "item in the hotbar").contains(place)) continue;
                combination(place, at, "key " + GLFW.glfwGetKeyName(key, 0) + " " + key, held, () -> key(key));
            }
        });
        s.act("release", ClientInput::hold);
        quiet(20);
        agree("after all keys");
        s.act("count", () -> { s.check(tried + " combinations of keys tried", tried > 1000); s.same("items after all keys", owned(), start[0]); });
        close();
    }

    /** K6: no point of the screen leads to a slot the player does not see, and buttons of other mods cover nothing. */
    private static void hiddenSlots() {
        open(ClientTests::stock);
        s.act("slots", () -> {
            TradeScreen screen = (TradeScreen) MC.screen;
            List<Integer> found = new ArrayList<>();
            for (double x = 0; x < screen.width; x += 2) for (double y = 0; y < screen.height; y += 2) {
                Slot slot = (Slot) Mods.call(screen, "findSlot", x, y);
                if (slot != null && !found.contains(slot.index)) found.add(slot.index);
            }
            int last = Styles.showsHotbar() ? 39 : 30;
            s.check("reachable slots: " + found.size() + ", only those the player sees", found.size() == last - 3 && found.stream().allMatch(index -> index >= 3 && index < last));
            for (GuiEventListener child : screen.children()) {
                if (child.getClass().getName().startsWith("com.drehverschluss.")) continue;
                var place = child.getRectangle();
                boolean covers = place.left() < screen.getGuiLeft() + screen.getXSize() && place.right() > screen.getGuiLeft() && place.top() < screen.getGuiTop() + screen.getYSize() && place.bottom() > screen.getGuiTop();
                TestMod.LOG.info("[INFO] button of another mod: {} at {}", child.getClass().getName(), place);
                s.check("button of another mod covers nothing: " + child.getClass().getName(), !covers);
            }
        });
        close();
    }

    // ---------------------------------------------------------------- hotbar

    static void showHotbar(boolean shown) {
        s.act("hotbar " + shown, () -> ClientConfig.HOTBAR_SHOWN.set(shown));
        s.pause(2);
    }

    /** Nothing leaves the hotbar by itself, only what is clicked there. */
    private static void hotbar() {
        Consumer<ServerPlayer> items = player -> {
            var inventory = player.getInventory();
            inventory.setItem(0, new ItemStack(Items.WHEAT, 45));
            inventory.setItem(1, new ItemStack(Items.COBBLESTONE, 12));
            inventory.setItem(2, InventoryTests.named("A"));
            inventory.setItem(3, new ItemStack(Items.BREAD, 7));
            inventory.setItem(4, new ItemStack(Items.BREAD, 7));
            inventory.setItem(6, new ItemStack(Items.EMERALD, 5));
            inventory.setItem(12, new ItemStack(Items.WHEAT, 30));
        };
        open(items);
        clickAt(() -> offer(COBBLE_TO_CLAY), 0);
        s.act("only in the hotbar", () -> s.same("goods for an item in the hotbar", table().isEmpty() + " " + problem(), "true In your hotbar. Click it there."));
        shot("hotbar_click_there");
        s.act("hold shift", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
        clickAt(() -> slot(12), 0);
        s.act("shift", () -> s.same("shift and click in the inventory", onTable(), "[20 Wheat] > [] OK"));
        s.act("clear", () -> table().clear());
        clickAt(() -> slot(0), 0);
        s.act("shift", () -> {
            s.same("shift and click in the hotbar", onTable(), "[60 Wheat] > [] OK");
            s.same("what is left", table().left(0) + " " + table().left(12), "0 minecraft:air 15 minecraft:wheat");
        });
        s.act("release", () -> hold());
        s.act("clear", () -> table().clear());
        clickAt(() -> slot(6), 0);
        s.act("money", () -> s.same("money", table().isEmpty() + " " + problem(), "true Counts as money."));
        clickAt(() -> slot(3), 0);
        s.act("two stacks", () -> s.same("twelve bread in two stacks of the hotbar", table().isEmpty() + " " + problem(), "true Only in your hotbar. Put it in the inventory."));
        clickAt(() -> slot(1), 0);
        s.act("several goods", () -> s.same("cobblestone fits to several goods", table().isEmpty() + " " + problem(), "true Choose the goods on the left."));
        clickAt(() -> offer(COBBLE_TO_CLAY), 0);
        clickAt(() -> slot(2), 0);
        clickAt(() -> slot(0), 0);
        s.act("table", () -> s.same("clicked in the hotbar", onTable(), "[10 Cobblestone, 1 A, 20 Wheat] > [5 Clay Ball, 1 Bow] OK"));
        onServer("the hotbar is sorted", player -> { swap(player, 0, 8); swap(player, 1, 2); });
        agree("after sorting the hotbar");
        s.pause(5);
        s.act("table", () -> s.same("the table follows in the hotbar", onTable() + " " + table().isComplete(), "[10 Cobblestone, 1 A, 20 Wheat] > [5 Clay Ball, 1 Bow] OK true"));
        shot("hotbar_table");
        for (boolean shown : new boolean[] {false, true}) {
            showHotbar(shown);
            s.act("table", () -> {
                s.same("hotbar shown " + shown + ": height", ((TradeScreen) MC.screen).getYSize(), shown ? 208 : 186);
                s.same("hotbar shown " + shown + ": the table stays", onTable(), "[10 Cobblestone, 1 A, 20 Wheat] > [5 Clay Ball, 1 Bow] OK");
            });
        }
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("after a trade from the hotbar");
        s.act("traded", () -> s.same("exactly the clicked items are gone", server(player -> player.getInventory().getItem(8) + " " + player.getInventory().getItem(2) + " " + player.getInventory().getItem(1) + " " + player.getInventory().getItem(12)),
            "25 minecraft:wheat 2 minecraft:cobblestone 0 minecraft:air 30 minecraft:wheat"));
        // an item of the inventory that was moved into the hotbar is not taken from there
        clickAt(() -> slot(12), 0);
        onServer("into the hotbar", player -> swap(player, 12, 0));
        agree("after moving it into the hotbar");
        waitFor("the table lets go", () -> table().isComplete() && table().isEmpty());
        close();
        showHotbar(false);
        open(items);
        clickAt(() -> offer(COBBLE_TO_CLAY), 0);
        s.act("hidden", () -> s.same("hidden hotbar: the old advice", table().isEmpty() + " " + problem(), "true Only in your hotbar. Put it in the inventory."));
        clickAt(() -> slot(0), 0);
        s.act("hidden", () -> s.check("hidden hotbar: nothing to click there", table().isEmpty()));
        shot("hotbar_hidden");
        close();
        showHotbar(true);
    }

    // ---------------------------------------------------------------- styles

    static void style(String name) {
        s.act("style " + name, () -> ClientConfig.STYLE.set("tradescope:" + name));
    }

    /** An own choice always counts. Without one the style follows Gearscope, then the resource pack that draws the slots of the game, then it is the vanilla one. */
    private static void automaticStyle() {
        s.act("automatic", () -> {
            String before = ClientConfig.STYLE.get(), pack = (String) Mods.get(Styles.class, "guiPack");
            try {
                s.same("nothing chosen yet", ClientConfig.STYLE.getDefault(), "automatic");
                // {chosen in Gearscope, slots from, the style, why}
                for (String[] one : new String[][] {
                    {null, "vanilla", "vanilla", "NOTHING"}, {null, "file/ashen_16x.zip", "ashen", "RESOURCE_PACK"}, {"gearscope:hudscope", "file/ashen_16x.zip", "hudscope", "GEARSCOPE"}, {"gearscope:hudscope", "vanilla", "hudscope", "GEARSCOPE"},
                    {"gearscope:ashen", "vanilla", "ashen", "GEARSCOPE"}, {"gearscope:vanilla", "file/ashen_16x.zip", "vanilla", "GEARSCOPE"}, {"gearscope:original", "file/ashen_16x.zip", "ashen", "RESOURCE_PACK"},
                    {"gearscope:original", "vanilla", "vanilla", "NOTHING"}, {"mypack:unknown", "file/ashen_16x.zip", "ashen", "RESOURCE_PACK"}, {"mypack:hudscope", "vanilla", "hudscope", "GEARSCOPE"}, {"", "file/ashen_16x.zip", "ashen", "RESOURCE_PACK"},
                    {"not an id !", "vanilla", "vanilla", "NOTHING"}}) {
                    Styles.Automatic now = (Styles.Automatic) Mods.call(Styles.class, "automatic", Styles.all(), one[0], one[1]);
                    s.same("Gearscope " + one[0] + ", slots from " + one[1], now.style().id().getPath() + " " + now.origin(), one[2] + " " + one[3]);
                }
                // Styles of resource packs: the very same id wins over an own one of that name
                Style hudscope = Styles.all().stream().filter(style -> style.id().getPath().equals("hudscope")).findFirst().orElseThrow();
                List<Style> more = new java.util.ArrayList<>(Styles.all());
                for (String id : new String[] {"mypack:hudscope", "mypack:night"}) more.add(new Style(net.minecraft.resources.ResourceLocation.parse(id), hudscope.name(), null, 1, null, hudscope.background(), false, hudscope.offsets(), hudscope.sprites(), hudscope.colors()));
                for (String[] one : new String[][] {{"mypack:hudscope", "mypack:hudscope"}, {"gearscope:hudscope", "tradescope:hudscope"}, {"mypack:night", "mypack:night"}, {"gearscope:night", "mypack:night"}})
                    s.same("Gearscope " + one[0] + " with styles of a resource pack", ((Styles.Automatic) Mods.call(Styles.class, "automatic", more, one[0], "vanilla")).style().id().toString(), one[1]);
                if (Mods.loaded("gearscope")) gearscope();
                for (String[] one : Mods.loaded("gearscope") ? new String[0][] : new String[][] {{"vanilla", "automatic", "vanilla"}, {"file/ashen_16x.zip", "automatic", "ashen"}, {"file/something_else.zip", "automatic", "vanilla"}, {"file/ashen_16x.zip", "tradescope:hudscope", "hudscope"}, {"file/ashen_16x.zip", "tradescope:vanilla", "vanilla"}}) {
                    ClientConfig.STYLE.set(one[1]);
                    Mods.set(null, Styles.class, "guiPack", one[0]);
                    s.same("slots from " + one[0] + ", chosen " + one[1], Styles.active().id().getPath(), one[2]);
                }
            } finally {
                ClientConfig.STYLE.set(before);
                Mods.set(null, Styles.class, "guiPack", pack);
            }
        });
    }

    /** The real mod: whatever is chosen there counts at once, and nothing is ever written there. */
    private static void gearscope() {
        var setting = (net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<String>) Mods.get(Mods.type("com.drehverschluss.gearscope.client.GearscopeClientConfig"), "STYLE");
        String there = setting.get();
        ClientConfig.STYLE.set("automatic");
        for (String[] one : new String[][] {{"gearscope:hudscope", "hudscope"}, {"gearscope:ashen", "ashen"}, {"gearscope:vanilla", "vanilla"}, {"gearscope:original", "vanilla"}}) {
            setting.set(one[0]);
            s.same("chosen in the window of Gearscope: " + one[0], Styles.active().id().getPath(), one[1]);
            ClientConfig.STYLE.set("tradescope:ashen");
            s.same("an own choice counts more than " + one[0], Styles.active().id().getPath(), "ashen");
            ClientConfig.STYLE.set("automatic");
            s.same("nothing is changed in Gearscope", setting.get(), one[0]);
        }
        setting.set(there);
    }

    /** The frame belongs to the window: a click on it with an item at the cursor throws nothing away. */
    private static void frame() {
        open(ClientTests::stock);
        s.act("frame", () -> s.same("width of the frame", Styles.active().background().margin(), 5));
        onServer("item at the cursor", player -> player.containerMenu.setCarried(new ItemStack(Items.DIAMOND, 7)));
        waitFor("item at the cursor", () -> MC.player.containerMenu.getCarried().getCount() == 7);
        s.act("count", () -> before = owned());
        int[][] frame = {{-3, 90}, {282, 90}, {140, -3}, {140, 210}, {-5, -5}, {284, 212}}, outside = {{-15, 60}, {140, 220}};
        for (int[] place : java.util.stream.Stream.of(frame, outside).flatMap(java.util.Arrays::stream).toList()) {
            for (int[] held : new int[][] {{}, {GLFW.GLFW_KEY_LEFT_SHIFT}, {GLFW.GLFW_KEY_LEFT_CONTROL}}) {
                s.act("move", () -> { hold(held); move(place[0], place[1]); watch(); });
                s.pause(1);
                s.act("click", () -> {
                    for (int button = 0; button < 3; button++) { click(button); click(button); }
                    button(0, true); // drag it into the window
                    move(slot(14)[0], slot(14)[1]);
                    button(0, false);
                });
                s.pause(1);
                s.act("check", () -> s.check("clicks at " + place[0] + "," + place[1] + " with an item at the cursor: still " + MC.player.containerMenu.getCarried() + ", sent " + sent(), MC.screen instanceof TradeScreen
                    && MC.player.containerMenu.getCarried().getCount() == 7 && sent().stream().allMatch(packet -> packet.contains(":") && !packet.startsWith("tradescope:"))));
            }
        }
        s.act("release", ClientInput::hold);
        quiet(20);
        agree("after clicks on the frame");
        s.act("count", () -> s.same("items after clicks on the frame", owned(), before));
        close();
        quiet(50);
        agree("the item is back in the inventory");
        s.act("count", () -> s.same("items after closing", owned(), before));

        // With a touchscreen the game closes a window when somebody taps next to it. The frame is not next to it.
        open(ClientTests::stock);
        s.act("touchscreen", () -> MC.options.touchscreen().set(true));
        for (int[] place : frame) {
            clickAt(() -> place, 0);
            s.act("open", () -> s.check("a tap on the frame at " + place[0] + "," + place[1] + " keeps the window open", MC.screen instanceof TradeScreen));
        }
        clickAt(() -> outside[0], 0);
        s.act("closed", () -> { s.check("a tap next to the frame closes it", MC.screen == null); MC.options.touchscreen().set(false); });
        close();
    }

    /** Another style while something is on the table: nothing leaves it, and clicks hit the right places afterwards. */
    private static void changeStyles() {
        open(ClientTests::stock);
        clickAt(() -> slot(26), 0);
        clickAt(() -> slot(12), 0);
        for (String name : List.of("hudscope", "ashen", "hudscope", "vanilla", "hudscope")) {
            style(name);
            s.pause(3);
            s.act("table", () -> {
                Style style = Styles.active();
                TradeScreen screen = (TradeScreen) MC.screen;
                s.same("style", style.id().getPath(), name);
                s.same(name + ": size of the window", screen.getXSize() + "x" + screen.getYSize(), 280 + 2 * style.background().margin() + "x" + (height() + 2 * style.background().margin()));
                s.same(name + ": the table stays", onTable(), "[1 B, 20 Wheat] > [1 Bow] OK");
            });
            clickAt(() -> offer(BUY_CAKE), 0);
            s.act("table", () -> s.same(name + ": click on goods", onTable(), "[1 B, 20 Wheat] > [1 Bow, 1 Cake] OK"));
            clickAt(() -> received(1), 0);
            s.act("table", () -> s.same(name + ": click on the table", onTable(), "[1 B, 20 Wheat] > [1 Bow] OK"));
        }
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("trade after changing the style");
        s.act("sold", () -> s.check("the chosen items were traded", server(player -> Ledger.of(player).count(Items.WHEAT) == 114 && player.getInventory().items.stream().noneMatch(stack -> stack.getHoverName().getString().equals("B")))));
        close();
        style("vanilla");
    }

    // ---------------------------------------------------------------- mods of the inventory

    private static void inventorySorter() {
        open(ClientTests::stock);
        clickAt(() -> slot(26), 0);
        clickAt(() -> slot(12), 0);
        s.act("table", () -> { s.same("on the table", onTable(), "[1 B, 20 Wheat] > [1 Bow] OK"); before = slots(); });
        clickAt(() -> slot(23), 2); // middle click
        waitFor("sorted", () -> !slots().equals(before));
        agree("after sorting");
        s.pause(5);
        s.act("table", () -> s.same("the table follows Inventory Sorter", onTable(), "[1 B, 20 Wheat] > [1 Bow] OK"));
        at(AWAY);
        shot("sorted_with_items_on_the_table");
        s.act("sort and trade in one frame", () -> {
            server(player -> { swap(player, 9, 33); swap(player, 10, 25); player.containerMenu.broadcastChanges(); return null; });
        });
        agree("mixed up again");
        s.pause(5);
        at(() -> slot(33));
        s.act("sort and trade in one frame", () -> { before = slots(); click(2); move(229, 80); click(0); });
        waitFor("answer", ClientTests::ready);
        quiet(50);
        agree("sorting and trading in one frame");
        s.act("result", () -> s.check("either everything or nothing: " + onTable() + " " + owned(), server(player -> villager.getOffers().get(SWORD_TO_BOW).getUses() == villager.getOffers().get(SELL_WHEAT).getUses()
            && player.getInventory().items.stream().anyMatch(stack -> stack.getHoverName().getString().equals("A")))));
        close();
    }

    /** Trash Slot remembers this between two runs. */
    private static void showTrash(boolean show) {
        Object settings = Mods.get(Mods.type("net.blay09.mods.trashslot.client.TrashSlotGuiHandler"), "currentContainerSettings");
        if ((boolean) Mods.call(settings, "isEnabled") != show) key(GLFW.GLFW_KEY_T);
        s.check("trash slot visible: " + show, (boolean) Mods.call(settings, "isEnabled") == show);
    }

    private static void trashSlot() {
        open(ClientTests::stock);
        clickAt(() -> slot(12), 0);
        clickAt(() -> offer(COBBLE_TO_CLAY), 0);
        s.act("table", () -> s.same("on the table", onTable(), "[20 Wheat, 10 Cobblestone] > [5 Clay Ball] OK"));
        at(AWAY);
        s.act("show the trash slot", () -> showTrash(true));
        s.pause(10);
        shot("trash_slot_visible");
        at(() -> slot(23));
        s.act("delete", () -> { watch(); key(GLFW.GLFW_KEY_DELETE); });
        quiet(50);
        agree("after the delete key");
        s.act("deleted", () -> TestMod.LOG.info("[INFO] Trash Slot, delete key: sent {}, slot 23 now {}", sent(), MC.player.getInventory().getItem(23)));
        waitFor("the table lets go", () -> table().isComplete());
        s.act("table", () -> s.same("deleted items leave the table", onTable(), MC.player.getInventory().getItem(23).isEmpty() ? "[20 Wheat] > [] OK" : "[20 Wheat, 10 Cobblestone] > [5 Clay Ball] OK"));
        // Taking it back puts it at the cursor. Our window cannot put it down, so it comes back when the window closes.
        clickAt(() -> { Slot trash = (Slot) Mods.call(Mods.type("net.blay09.mods.trashslot.client.TrashSlotGuiHandler"), "getTrashSlot"); return new int[] {trash.x + 8, trash.y + 8}; }, 0);
        quiet(50);
        s.act("cursor", () -> TestMod.LOG.info("[INFO] Trash Slot, item taken back: at the cursor {}", MC.player.containerMenu.getCarried()));
        s.act("hide the trash slot", () -> showTrash(false));
        s.pause(5);
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("trade after deleting");
        close();
        quiet(50);
        agree("closed with an item at the cursor");
        s.act("count", () -> s.same("nothing lost with Trash Slot", server(player -> Ledger.of(player).count(Items.COBBLESTONE) + " " + Ledger.of(player).count(Items.WHEAT)), "50 114"));
    }

    private static void backpack() {
        open(player -> { stock(player); player.getInventory().setItem(14, new ItemStack(Mods.item("sophisticatedbackpacks:backpack"))); });
        clickAt(() -> slot(12), 0);
        at(() -> slot(14));
        s.act("open the backpack", () -> { before = kinds(); key(GLFW.GLFW_KEY_B); });
        quiet(50);
        s.act("opened", () -> {
            TestMod.LOG.info("[INFO] Sophisticated Backpacks, key B: window {}", MC.screen == null ? null : MC.screen.getClass().getSimpleName());
            s.check("the backpack stays closed", MC.screen instanceof TradeScreen && server(player -> villager.getTradingPlayer() == player));
        });
        s.act("back", () -> { if (MC.screen != null) MC.screen.onClose(); });
        quiet(50);
        agree("after the backpack");
        s.act("count", () -> s.same("items after the backpack", kinds(), before));
        close();
    }

    /** The back key of Quark (mouse button 4) with something on the table. */
    private static void backKey() {
        open(ClientTests::stock);
        clickAt(() -> slot(12), 0);
        at(() -> slot(23));
        s.act("back", () -> { watch(); click(3); });
        quiet(50);
        s.act("closed", () -> TestMod.LOG.info("[INFO] Quark, back key: window {}, sent {}, menu on the server {}", MC.screen, sent(), server(player -> player.containerMenu.getClass().getSimpleName())));
        s.act("count", () -> s.same("items after the back key", owned(), before));
        s.act("close completely", () -> MC.player.closeContainer());
        quiet(50);
        agree("after the back key");
    }

    /** Everything at once in one picture. */
    private static void overview() {
        open(player -> {
            stock(player);
            if (Mods.loaded("sophisticatedbackpacks")) player.getInventory().setItem(14, new ItemStack(Mods.item("sophisticatedbackpacks:backpack")));
            player.getInventory().setItem(15, new ItemStack(Items.NETHERITE_CHESTPLATE));
            player.getInventory().setItem(17, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 3));
            player.getInventory().setItem(24, new ItemStack(Items.TOTEM_OF_UNDYING));
        });
        clickAt(() -> slot(26), 0);
        clickAt(() -> slot(12), 0);
        clickAt(() -> offer(BUY_CAKE), 0);
        at(AWAY);
        s.pause(200);
        shot("overview");
        at(() -> slot(15));
        shot("overview_item_tooltip");
        close();
    }

    // ---------------------------------------------------------------- slow connections

    // ---------------------------------------------------------------- trader files

    private static final String FILE = """
        { 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [
          { 'id': 'locked_cake', 'item': 'minecraft:cake', 'price': 2, 'requires': 'minecraft:nether/root', 'requires_text': 'Visit the Nether first.' },
          { 'item': 'minecraft:bread', 'count': 6, 'price': 1, 'name': 'Still warm', 'tooltip': [ 'item.minecraft.egg', 'Baked today' ] },
          { 'item': 'minecraft:apple', 'price': 1 } ],
          'buys': [ { 'id': 'locked_wheat', 'item': 'minecraft:wheat', 'count': 20, 'price': 1, 'requires': 'minecraft:nether/root', 'requires_text': 'Visit the Nether first.' } ] } } }""";

    /** A farmer with the offers of this file and an open window. */
    private static void openWithFile(String file, boolean unlocked, BooleanSupplier open) {
        close();
        onServer("farmer with a file", player -> {
            s.same("problems", Files.use(player.server, "farmer", file).problems(), List.of());
            Files.unlock(player, Files.ADVANCEMENT, unlocked);
            player.getInventory().clearContent();
            stock(player);
            player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
            villager = EntityType.VILLAGER.create(player.serverLevel());
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            villager.setNoAi(true);
            villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
            player.serverLevel().addFreshEntity(villager);
        });
        s.pause(3);
        onServer("open", player -> player.interactOn(villager, InteractionHand.MAIN_HAND));
        waitFor("window", open);
        waitFor("inventory has arrived", () -> ghosts() == null);
        s.pause(3);
    }

    private static String problem() {
        return Mods.get(MC.screen, "clickProblem") instanceof net.minecraft.network.chat.Component text ? text.getString() : "none";
    }

    private static void lockedGoods() {
        openWithFile(FILE, false, ClientTests::ready);
        for (int[] held : new int[][] {{}, {GLFW.GLFW_KEY_LEFT_SHIFT}}) {
            s.act("hold", () -> hold(held));
            clickAt(() -> offer(0), 0);
            s.act("locked goods", () -> s.same("click on locked goods, on the table and reason", table().isEmpty() + " " + problem(), "true Visit the Nether first."));
            shot("locked");
            clickAt(() -> slot(12), 0);
            s.act("locked wish", () -> s.same("click on an item for a locked offer", table().isEmpty() + " " + problem(), "true Visit the Nether first."));
        }
        s.act("release", () -> hold());
        at(() -> offer(1));
        s.pause(4);
        s.act("own lines", () -> {
            List<?> lines = tooltip;
            s.check("own lines at the end of the item tooltip: " + lines, lines.size() >= 4 && lines.subList(lines.size() - 3, lines.size()).toString().equals("[Still warm, Egg, Baked today]") && lines.getFirst().equals("Bread"));
        });
        shot("own_lines");
        at(() -> offer(2));
        s.pause(4);
        s.act("no own lines", () -> s.check("other goods keep their tooltip: " + tooltip, tooltip.getFirst().equals("Apple") && !tooltip.contains("Still warm")));
        clickAt(() -> offer(1), 0);
        onServer("advancement", player -> Files.unlock(player, Files.ADVANCEMENT, true));
        waitFor("the lock opens", () -> !table().info(0).isLocked() && !table().info(3).isLocked());
        s.act("table", () -> s.same("the table stays", onTable(), "[] > [6 Bread] OK"));
        clickAt(() -> offer(0), 0);
        clickAt(() -> slot(12), 0);
        s.act("table", () -> s.same("open now", onTable(), "[20 Wheat] > [6 Bread, 1 Cake] OK"));
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("after the trade");
        s.act("bought", () -> s.check("the bread is a normal bread", server(player -> player.getInventory().items.stream().filter(stack -> stack.is(Items.BREAD)).allMatch(stack -> stack.getComponentsPatch().isEmpty() && stack.getCount() == 6))));
        close();
    }

    private static void otherFilesWithFullTable() {
        openWithFile(FILE, true, ClientTests::ready);
        clickAt(() -> offer(0), 0);
        clickAt(() -> offer(2), 0);
        clickAt(() -> slot(12), 0);
        s.act("table", () -> s.same("full table", onTable(), "[20 Wheat] > [1 Cake, 1 Apple] OK"));
        onServer("price of something else", player -> Files.use(player.server, "farmer", FILE.replace("'count': 6, 'price': 1", "'count': 6, 'price': 7")));
        waitFor("new price", () -> table().offers().get(1).getCostA().getCount() == 7);
        s.act("table", () -> s.same("the table stays if its own prices are the same", onTable(), "[20 Wheat] > [1 Cake, 1 Apple] OK"));
        onServer("price of the cake", player -> Files.use(player.server, "farmer", FILE.replace("'price': 2,", "'price': 9,")));
        waitFor("new price", () -> table().offers().getFirst().getCostA().getCount() == 9);
        s.pause(2);
        s.act("table", () -> s.same("the table is cleared, with a reason", table().isEmpty() + " " + Mods.get(MC.screen, "refusal"), "true OFFERS_CHANGED"));
        clickAt(() -> offer(0), 0);
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("after a trade with the new price");
        close();
    }

    /** The window of the game, turned on in the settings: it has to show locks too. */
    private static void vanillaWindow() {
        s.act("own window off", () -> ClientServices.CLIENT.setScreenEnabled(false));
        openWithFile(FILE, false, () -> MC.screen instanceof MerchantScreen);
        s.act("locked", () -> {
            var offers = ((MerchantScreen) MC.screen).getMenu().getOffers();
            s.check("the vanilla window shows locked goods as used up", offers.get(0).isOutOfStock() && !offers.get(1).isOutOfStock() && offers.get(3).isOutOfStock());
            s.check("and why", offers.get(0).getResult().getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(MC.level), MC.player, net.minecraft.world.item.TooltipFlag.NORMAL).stream().anyMatch(line -> line.getString().equals("Visit the Nether first.")));
        });
        clickAt(() -> new int[] {30, 27}, 0);
        shot("vanilla_locked");
        agree("vanilla: locked offer chosen");
        s.act("no result", () -> s.check("no result to take", MC.player.containerMenu.getSlot(2).getItem().isEmpty()));
        onServer("advancement", player -> Files.unlock(player, Files.ADVANCEMENT, true));
        waitFor("open in the vanilla window", () -> !((MerchantScreen) MC.screen).getMenu().getOffers().getFirst().isOutOfStock());
        close();
        s.act("own window on", () -> ClientServices.CLIENT.setScreenEnabled(true));
        onServer("no files", player -> Files.use(player.server));
    }

    private static void slowConnection(int delay) {
        String name = delay + " ms delay, ";
        s.act("delay", () -> Delay.set(MC.getConnection().getConnection(), delay));
        for (int round = 0; round < 5; round++) {
            int way = round;
            String what = name + List.of("trade and wait", "trade and close at once", "trade, close and open again at once", "five clicks on trade", "items move while the trade is on its way").get(way);
            open(ClientTests::stock);
            quiet(delay);
            clickAt(() -> slot(12), 0);
            clickAt(() -> slot(26), 0);
            clickAt(() -> offer(BUY_CAKE), 0);
            at(TRADE);
            s.act(what, () -> {
                s.check(what + ": trade is allowed: " + onTable(), tradeAllowed());
                click(0);
                if (way == 3) for (int i = 0; i < 4; i++) click(0);
                if (way == 1 || way == 2) MC.screen.onClose();
                if (way == 4) server(player -> { swap(player, 12, 9); swap(player, 26, 20); return null; });
            });
            if (way == 2) onServer("open again", player -> { player.closeContainer(); player.interactOn(villager, InteractionHand.MAIN_HAND); });
            quiet(delay);
            agree(what);
            s.act(what, () -> {
                int uses = server(player -> villager.getOffers().get(SELL_WHEAT).getUses());
                int swords = server(player -> villager.getOffers().get(SWORD_TO_BOW).getUses()), cakes = server(player -> villager.getOffers().get(BUY_CAKE).getUses());
                s.check(what + ": all or nothing, booked " + uses + " " + swords + " " + cakes, uses == swords && uses == cakes && uses <= 1 && (way == 2 || way == 4 || uses == 1));
                String expected = server(player -> {
                    Ledger ledger = Ledger.of(player);
                    return ledger.count(Items.WHEAT) + " " + ledger.count(Items.DIAMOND_SWORD) + " " + ledger.count(Items.BOW) + " " + ledger.count(Items.CAKE) + " " + ledger.money();
                });
                s.same(what + ": counted", expected, uses == 0 ? "134 2 0 0 20" : "114 1 1 1 17");
                s.check(what + ": sword A is still there", server(player -> player.getInventory().items.stream().anyMatch(stack -> stack.getHoverName().getString().equals("A"))));
                if (MC.screen instanceof TradeScreen) s.check(what + ": the window works again", !ClientTrading.isWaiting(((TradeScreen) MC.screen).getMenu()));
            });
            close();
            quiet(delay);
        }
        s.act("no delay", () -> Delay.set(MC.getConnection().getConnection(), 0));
        s.pause(20);
    }
}
