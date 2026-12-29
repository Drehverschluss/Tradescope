package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.click;
import static com.drehverschluss.tradescope.test.ClientInput.given;
import static com.drehverschluss.tradescope.test.ClientInput.hold;
import static com.drehverschluss.tradescope.test.ClientInput.key;
import static com.drehverschluss.tradescope.test.ClientInput.offer;
import static com.drehverschluss.tradescope.test.ClientInput.sent;
import static com.drehverschluss.tradescope.test.ClientInput.slot;
import static com.drehverschluss.tradescope.test.ClientInput.watch;
import static com.drehverschluss.tradescope.test.ClientTests.agree;
import static com.drehverschluss.tradescope.test.ClientTests.at;
import static com.drehverschluss.tradescope.test.ClientTests.clickAt;
import static com.drehverschluss.tradescope.test.ClientTests.ghosts;
import static com.drehverschluss.tradescope.test.ClientTests.offerAll;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** Offering something at a trader with the usual clicks of the game: Shift, or putting it down on the table. */
final class OfferClientTests {
    private static final Supplier<int[]> GIVE = () -> given(5), TRADE = () -> new int[] {229, 80}, AWAY = () -> new int[] {150, 118};
    private static Script s;

    private OfferClientTests() {}

    static void script(Script script) {
        s = script;
        ClientTests.use(script);
        putDown();
        refused();
        leaves();
        waits();
        for (String style : List.of("ashen", "hudscope", "vanilla")) pictures(style);
        hiddenHotbar();
        slow();
    }

    // ---------------------------------------------------------------- helpers

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    private static String onTable() {
        return table().given().stream().map(entry -> entry.count() + " " + entry.stack().getHoverName().getString()).toList() + " > " + table().received().stream().map(entry -> entry.count() + " " + entry.stack().getHoverName().getString()).toList();
    }

    private static String held() {
        ItemStack stack = MC.player.containerMenu.getCarried();
        return stack.isEmpty() ? "-" : stack.getCount() + " " + stack.getHoverName().getString();
    }

    private static String in(int slot) {
        ItemStack stack = MC.player.getInventory().getItem(slot);
        return stack.isEmpty() ? "-" : stack.getCount() + " " + stack.getHoverName().getString();
    }

    private static String text(String field) {
        return Mods.get(MC.screen, field) instanceof Component text ? text.getString() : "none";
    }

    private static void see(String what, Supplier<Object> actual, Object expected) {
        s.act(what, () -> s.same(what, actual.get(), expected));
    }

    private static void items(ServerPlayer player) {
        var inventory = player.getInventory();
        inventory.setItem(0, new ItemStack(Items.WHEAT, 45));
        inventory.setItem(9, new ItemStack(Items.WHEAT, 64));
        inventory.setItem(10, new ItemStack(Items.WHEAT, 13));
        inventory.setItem(12, new ItemStack(Items.EMERALD, 20));
        inventory.setItem(14, InventoryTests.named("A"));
        inventory.setItem(15, new ItemStack(Items.DIRT, 5));
        inventory.setItem(20, new ItemStack(Items.COBBLESTONE, 50));
        inventory.setItem(22, InventoryTests.named("B"));
        inventory.setItem(35, Deals.box(new ItemStack(Items.DIAMOND, 3)));
    }

    // ---------------------------------------------------------------- putting something down

    private static void putDown() {
        ClientTests.open(OfferClientTests::items);
        clickAt(() -> slot(9), 0);
        see("a click takes the stack", () -> held() + " " + in(9) + " " + onTable(), "64 Wheat - [] > []");
        clickAt(GIVE, 0);
        see("three bundles of 64, all of it back in its slot", () -> held() + " " + in(9) + " " + onTable() + " " + table().left(9).getCount(), "- 64 Wheat [60 Wheat] > [] 4");
        agree("put down");
        s.act("clear", () -> table().clear());
        clickAt(() -> slot(9), 0);
        clickAt(GIVE, 1);
        see("the smallest step", () -> held() + " " + in(9) + " " + onTable(), "44 Wheat 20 Wheat [20 Wheat] > []");
        clickAt(GIVE, 1);
        see("one more", () -> held() + " " + in(9) + " " + onTable(), "24 Wheat 40 Wheat [40 Wheat] > []");
        clickAt(() -> slot(9), 0);
        see("the rest goes back, the table stays", () -> held() + " " + in(9) + " " + onTable(), "- 64 Wheat [40 Wheat] > []");
        agree("step by step");
        // A sword goes for a bow, there is nothing else it could be for.
        clickAt(() -> slot(14), 0);
        clickAt(GIVE, 0);
        see("a sword", () -> held() + " " + in(14) + " " + onTable(), "- 1 A [40 Wheat, 1 A] > [1 Bow]");
        // Its slot has been taken by something else meanwhile: the next free one.
        clickAt(() -> slot(22), 0);
        onServer("somebody puts something there", player -> player.getInventory().setItem(22, new ItemStack(Items.STICK, 3)));
        waitFor("it is there", () -> in(22).equals("3 Stick"));
        clickAt(GIVE, 0);
        see("into the next free slot", () -> held() + " " + in(11) + " " + in(22), "- 1 B 3 Stick");
        agree("into another slot");
        // Exactly the row under the mouse, although there are several for cobblestone.
        clickAt(() -> slot(20), 0);
        clickAt(GIVE, 0);
        see("several goods: it stays in the hand", () -> held() + " " + text("clickProblem"), "50 Cobblestone Choose the goods on the left.");
        clickAt(() -> offer(Deals.COBBLE_TO_CLAY), 1);
        see("one step for this row", () -> held() + " " + in(20) + " " + onTable(), "40 Cobblestone 10 Cobblestone [40 Wheat, 1 A, 1 B, 10 Cobblestone] > [2 Bow, 5 Clay Ball]");
        clickAt(() -> offer(Deals.COBBLE_TO_CLAY), 0);
        see("all of it for this row", () -> held() + " " + in(20) + " " + table().left(20).getCount(), "- 50 Cobblestone 0");
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("traded");
        see("what is left", () -> in(9) + " " + in(11) + " " + in(14) + " " + in(20), "24 Wheat 1 Bow 25 Clay Ball -");
    }

    private static void refused() {
        ClientTests.open(OfferClientTests::items);
        clickAt(() -> slot(15), 0);
        clickAt(GIVE, 0);
        see("nobody wants dirt", () -> held() + " " + onTable() + " " + text("clickProblem"), "5 Dirt [] > [] This trader has no use for this.");
        clickAt(() -> offer(Deals.SELL_WHEAT), 0);
        see("not in this row either", () -> held() + " " + onTable() + " " + text("clickProblem"), "5 Dirt [] > [] This trader has no use for this.");
        clickAt(() -> offer(Deals.BUY_CAKE), 0);
        see("goods for money are chosen as always", () -> held() + " " + onTable(), "5 Dirt [] > [1 Cake]");
        clickAt(() -> slot(15), 0);
        clickAt(() -> slot(9), 0);
        clickAt(() -> offer(Deals.COBBLE_TO_CLAY), 0);
        see("another row", () -> held() + " " + text("clickProblem"), "64 Wheat This offer asks for something else.");
        clickAt(() -> slot(9), 0);
        clickAt(() -> slot(12), 0);
        clickAt(GIVE, 0);
        see("money", () -> held() + " " + text("clickProblem"), "20 Emerald Counts as money.");
        clickAt(() -> slot(12), 0);
        // No slot is free any more, and the item came from nowhere.
        clickAt(() -> slot(10), 0);
        onServer("full", player -> { ClientTests.fill(player); player.getInventory().setItem(0, new ItemStack(Items.DIRT, 64)); });
        waitFor("full", () -> ghosts() == null && !in(10).equals("-"));
        clickAt(GIVE, 1);
        see("nowhere to go", () -> held() + " " + onTable() + " " + text("clickProblem"), "13 Wheat [] > [1 Cake] There is no free slot for it in your inventory.");
        s.act("close", () -> MC.screen.onClose());
        waitFor("closed", () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
        onServer("on the ground, like in a chest", player -> s.same("thrown", player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(9)).stream().mapToInt(item -> item.getItem().getCount()).sum(), 13));
        onServer("clean", player -> player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(9)).forEach(net.minecraft.world.entity.Entity::discard));
    }

    // ---------------------------------------------------------------- what is moved leaves the table

    /** Everything on the table, then one thing happens to the stack: it leaves at once, with the message, and nothing else is taken instead. */
    private static void leaves() {
        Object[][] ways = {
            {"taken", (Runnable) () -> clickAt(() -> slot(9), 0), "[1 A] > [1 Bow]"},
            {"half of it taken, what is left is enough for one bundle", (Runnable) () -> clickAt(() -> slot(9), 1), "[1 A, 20 Wheat] > [1 Bow]"},
            {"a number", (Runnable) () -> pressed(9, GLFW.GLFW_KEY_5), "[1 A] > [1 Bow]"},
            {"the other hand", (Runnable) () -> pressed(9, GLFW.GLFW_KEY_F), "[1 A] > [1 Bow]"},
            {"thrown away", (Runnable) () -> { s.act("control", () -> hold(GLFW.GLFW_KEY_LEFT_CONTROL)); pressed(9, GLFW.GLFW_KEY_Q); s.act("no control", () -> hold()); }, "[1 A] > [1 Bow]"},
            {"one thrown away", (Runnable) () -> pressed(9, GLFW.GLFW_KEY_Q), "[1 A, 60 Wheat] > [1 Bow]"},
            {"exchanged", (Runnable) () -> { clickAt(() -> slot(15), 0); clickAt(() -> slot(9), 0); }, "[1 A] > [1 Bow]"},
            {"something else is moved", (Runnable) () -> { clickAt(() -> slot(10), 0); clickAt(() -> slot(11), 0); }, "[1 A, 60 Wheat] > [1 Bow]"}};
        for (Object[] way : ways) {
            ClientTests.open(OfferClientTests::items);
            offerAll(14);
            offerAll(9);
            see("on the table", OfferClientTests::onTable, "[1 A, 60 Wheat] > [1 Bow]");
            ((Runnable) way[1]).run();
            see((String) way[0], OfferClientTests::onTable, way[2]);
            s.act("message", () -> s.check(way[0] + ", the message: " + text("notice"), way[2].toString().contains("60") == text("notice").equals("none") && (text("notice").equals("none") || text("notice").equals("No longer there, taken off the table: Wheat"))));
            agree((String) way[0]);
            onServer("clean", player -> player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(9)).forEach(net.minecraft.world.entity.Entity::discard));
        }
        // Shift and a double click offers all of a kind, like it moves all of them in a chest.
        ClientTests.open(OfferClientTests::items);
        at(() -> slot(9));
        s.act("shift and a double click", () -> { hold(GLFW.GLFW_KEY_LEFT_SHIFT); click(0); click(0); hold(); });
        see("all wheat", () -> table().given().getFirst().count() + " " + in(9) + " " + in(0), "100 64 Wheat 45 Wheat");
    }

    private static void pressed(int slot, int key) {
        at(() -> slot(slot));
        s.act("key", () -> key(key));
        s.pause(1);
    }

    // ---------------------------------------------------------------- no trade with something in the hand

    private static void waits() {
        ClientTests.open(OfferClientTests::items);
        offerAll(9);
        see("possible", () -> ((AbstractWidget) Mods.get(MC.screen, "trade")).active, true);
        clickAt(() -> slot(15), 0);
        at(TRADE);
        s.act("grey", () -> {
            s.same("the button is grey and says why", ((AbstractWidget) Mods.get(MC.screen, "trade")).active + " " + FundsClientTests.hint(TRADE), "false Put down the item you're holding first.");
            watch();
            click(0);
            s.check("a click on it sends nothing " + sent(), sent().isEmpty());
        });
        shot("hand_trade_grey");
        // A client that does not care: the server looks itself.
        s.act("sent all the same", () -> com.drehverschluss.tradescope.client.ClientTrading.trade(((TradeScreen) MC.screen).getMenu(), table().lines(), List.of(), 0, -1));
        waitFor("answer", ClientTests::ready);
        s.pause(2);
        see("refused", () -> Mods.get(MC.screen, "refusal") + " " + held() + " " + onTable(), "ITEM_AT_MOUSE 5 Dirt [60 Wheat] > []");
        clickAt(() -> slot(15), 0);
        see("possible again", () -> ((AbstractWidget) Mods.get(MC.screen, "trade")).active, true);
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("after waiting");
        see("sold", () -> in(9), "4 Wheat");
        // Closed with something in the hand: it lies in the inventory again.
        clickAt(() -> slot(20), 0);
        s.act("close", () -> MC.screen.onClose());
        waitFor("closed", () -> MC.screen == null && ghosts() == null);
        see("back in the inventory", () -> MC.player.getInventory().countItem(Items.COBBLESTONE), 50);
    }

    // ---------------------------------------------------------------- pictures

    private static void pictures(String style) {
        ClientTests.style(style);
        ClientTests.open(OfferClientTests::items);
        offerAll(9);
        offerAll(14);
        clickAt(() -> offer(Deals.COBBLE_TO_CLAY), 0);
        at(AWAY);
        shot("hand_" + style + "_table");
        at(() -> slot(9));
        shot("hand_" + style + "_hover_offered");
        at(() -> slot(12));
        shot("hand_" + style + "_hover");
        clickAt(() -> slot(10), 0);
        at(GIVE);
        shot("hand_" + style + "_carried");
        clickAt(() -> slot(10), 0);
        at(() -> given(6));
        shot("hand_" + style + "_hint");
    }

    /** What the player does not see cannot be reached, and nothing ends up there. */
    private static void hiddenHotbar() {
        ClientTests.showHotbar(false);
        ClientTests.open(player -> { items(player); for (int slot = 9; slot < 36; slot++) if (player.getInventory().getItem(slot).isEmpty()) player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64)); });
        clickAt(() -> slot(14), 0);
        onServer("its slot is taken", player -> player.getInventory().setItem(14, new ItemStack(Items.DIRT, 64)));
        waitFor("taken", () -> in(14).equals("64 Dirt"));
        clickAt(GIVE, 0);
        see("not into the hotbar nobody sees", () -> held() + " " + in(1) + " " + text("clickProblem"), "1 A - There is no free slot for it in your inventory.");
        clickAt(() -> slot(15), 0);
        clickAt(() -> slot(16), 0);
        s.act("close", () -> MC.screen.onClose());
        waitFor("closed", () -> MC.screen == null);
        ClientTests.showHotbar(true);
    }

    // ---------------------------------------------------------------- a slow connection

    /** The server answers much later than the player clicks. Nothing on the table is lost because of it. */
    private static void slow() {
        for (int delay : new int[] {150, 600}) {
            ClientTests.open(OfferClientTests::items);
            s.act("delay", () -> Delay.set(MC.getConnection().getConnection(), delay));
            clickAt(() -> slot(9), 0);
            clickAt(GIVE, 1);
            clickAt(() -> slot(9), 0);
            clickAt(() -> slot(14), 0);
            clickAt(GIVE, 0);
            clickAt(() -> slot(20), 0);
            clickAt(() -> slot(30), 0);
            clickAt(() -> slot(30), 0);
            clickAt(() -> offer(Deals.COBBLE_TO_CLAY), 0);
            see(delay + " ms: at once", OfferClientTests::onTable, "[20 Wheat, 1 A, 50 Cobblestone] > [1 Bow, 25 Clay Ball]");
            ClientTests.quiet(delay);
            see(delay + " ms: and when all answers are there", OfferClientTests::onTable, "[20 Wheat, 1 A, 50 Cobblestone] > [1 Bow, 25 Clay Ball]");
            clickAt(TRADE, 0);
            s.act("at once into the hand", () -> { int[] to = slot(9); ClientInput.move(to[0], to[1]); click(0); });
            ClientTests.quiet(delay);
            s.act("counted", () -> s.same(delay + " ms: all or nothing", server(player -> { Ledger all = Ledger.of(player); return all.count(Items.WHEAT) + " " + all.count(Items.DIAMOND_SWORD) + " " + all.count(Items.BOW) + " " + all.count(Items.COBBLESTONE) + " " + all.count(Items.CLAY_BALL) + " " + all.money(); }), "102 1 1 0 25 21"));
            s.act("no delay", () -> Delay.set(MC.getConnection().getConnection(), 0));
            ClientTests.quiet(delay);
            agree(delay + " ms");
        }
    }
}
