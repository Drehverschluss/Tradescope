package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.click;
import static com.drehverschluss.tradescope.test.ClientInput.hold;
import static com.drehverschluss.tradescope.test.ClientInput.key;
import static com.drehverschluss.tradescope.test.ClientInput.move;
import static com.drehverschluss.tradescope.test.ClientInput.slot;
import static com.drehverschluss.tradescope.test.TestClient.MC;
import static com.drehverschluss.tradescope.test.ClientTests.at;
import static com.drehverschluss.tradescope.test.ClientTests.clickAt;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;
import static com.drehverschluss.tradescope.test.StallClientTests.GOODS;
import static com.drehverschluss.tradescope.test.StallClientTests.PRICE;
import static com.drehverschluss.tradescope.test.StallClientTests.PRICE_2;
import static com.drehverschluss.tradescope.test.StallClientTests.SAVE;
import static com.drehverschluss.tradescope.test.StallClientTests.SHIFT;
import static com.drehverschluss.tradescope.test.StallClientTests.line;
import static com.drehverschluss.tradescope.test.StallClientTests.press;
import static com.drehverschluss.tradescope.test.StallClientTests.sellPage;
import static com.drehverschluss.tradescope.test.StallClientTests.set;
import static com.drehverschluss.tradescope.test.StallClientTests.shop;
import static com.drehverschluss.tradescope.test.StallClientTests.stall;

import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.stall.StallShop;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** The own shop with real clicks: goods and earnings like in a chest, prices and wanted items as notes that never take anything out of the hand. */
final class ShopHandClientTests {
    private static final Supplier<int[]> EARNING = () -> new int[] {221, 43}, EARNING_2 = () -> new int[] {239, 43}, AWAY = () -> new int[] {150, 119};
    private static Script s;

    private ShopHandClientTests() {}

    private static void see(String what, Supplier<Object> actual, Object expected) {
        s.act(what, () -> s.same(what, actual.get(), expected));
    }

    private static String hand() {
        ItemStack held = MC.player.containerMenu.getCarried();
        return held.isEmpty() ? "-" : held.toString().replace("minecraft:", "");
    }

    private static String there() {
        return shop(shop -> {
            StringBuilder text = new StringBuilder();
            for (StallShop.Row row : shop.rows()) text.append(row.count()).append(' ').append(row.item().getItem()).append(row.buys() ? " wanted" : "").append(", ");
            return text.append(shop.earnings()).toString().replace("minecraft:", "");
        });
    }

    private static int own(int slot) {
        return server(player -> player.getInventory().getItem(slot).getCount());
    }

    /** What is not saved yet. */
    private static String price() {
        for (Object entry : (List<?>) Mods.get(sellPage(), "entries")) if (Mods.call(entry, "key").equals(Mods.get(sellPage(), "selected"))) return Mods.call(Mods.call(entry, "note"), "price").toString().replace("minecraft:", "");
        return "no row";
    }

    /** The next click is no second half of a double click. */
    private static void calm() {
        s.act("calm", () -> { Mods.set(sellPage(), sellPage().getClass(), "lastTaken", 0L); Mods.set(MC.screen, net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class, "lastClickTime", 0L); });
    }

    private static void click(Supplier<int[]> place, int button) {
        calm();
        clickAt(place, button);
        s.step("answer", () -> {}, () -> !(MC.screen instanceof StallScreen) || StallClientTests.idle() && ClientTests.ghosts() == null && PlainInventoryTests.sameCursor());
        s.pause(2);
    }

    private static void shift(Supplier<int[]> place) {
        s.act("shift", () -> hold(SHIFT));
        click(place, 0);
        s.act("no shift", () -> hold());
    }

    private static String hint(Supplier<int[]> at) {
        Object lines = Mods.call(sellPage(), "hintInHand", at.get()[0], at.get()[1]);
        return lines == null ? "-" : ((Component) ((List<?>) lines).getFirst()).getString();
    }

    private static void start(int tier) {
        StallClientTests.with(s);
        StallClientTests.place(tier, null);
        StallClientTests.sellMyself();
    }

    static void script(Script script) {
        s = script;
        ClientTests.use(script);
        start(3);
        onServer("items", player -> set(player, 2, Items.EMERALD, 46, 9, Items.CANDLE, 16, 10, Items.IRON_INGOT, 50, 11, Items.IRON_INGOT, 40, 12, Items.STICK, 5));
        waitFor("items", () -> MC.player.getInventory().getItem(12).getCount() == 5);
        // What the user has done in the first test: in and out again, and then to where it should be.
        click(() -> slot(2), 0);
        see("emeralds in the hand", ShopHandClientTests::hand, "46 emerald");
        click(line("goods"), 0);
        see("in the shop", () -> hand() + " / " + there(), "- / 46 emerald, []");
        click(GOODS, 0);
        see("and in the hand again", () -> hand() + " / " + there(), "46 emerald / 0 emerald, []");
        click(() -> slot(25), 0);
        see("in any slot", () -> hand() + " " + own(25), "- 46");
        click(() -> slot(25), 0);
        click(GOODS, 1);
        see("one of them", () -> hand() + " / " + there(), "45 emerald / 1 emerald, []");
        s.act("four clicks in one frame", () -> { move(GOODS.get()[0], GOODS.get()[1]); for (int i = 0; i < 4; i++) ClientInput.click(1); });
        s.step("answers", () -> {}, StallClientTests::idle);
        s.pause(5);
        see("each of them counts", () -> hand() + " / " + there(), "41 emerald / 5 emerald, []");
        click(GOODS, 0);
        click(GOODS, 1);
        see("half of it", () -> hand() + " / " + there(), "23 emerald / 23 emerald, []");
        click(() -> slot(25), 0);
        shift(GOODS);
        see("with Shift into the inventory", () -> hand() + " " + server(player -> player.getInventory().countItem(Items.EMERALD)) + " / " + there(), "- 46 / 0 emerald, []");
        click(GOODS, 0);
        see("an empty place gives nothing", ShopHandClientTests::hand, "-");
        // A price is a note
        click(() -> slot(9), 0);
        see("the hint on an empty place", () -> hint(PRICE), "Only the price, your item stays with you.");
        see("and none on the goods", () -> hint(GOODS), "-");
        for (int i = 1; i <= 3; i++) {
            click(PRICE, 1);
            int count = i;
            see("a right click counts one more", () -> hand() + " " + price(), "16 candle [" + count + " candle]");
        }
        click(PRICE, 0);
        see("a click takes the number", () -> hand() + " " + price(), "16 candle [16 candle]");
        see("the inventory never saw it", () -> own(9), 0);
        click(PRICE_2, 0);
        s.act("twice", () -> s.check("a reason: " + StallClientTests.problem(), StallClientTests.problem().contains("part of the price already")));
        see("other goods", () -> { return hint(PRICE_2); }, "Only the price, your item stays with you.");
        click(line("wish"), 1);
        see("a wanted item is one as well", () -> hand() + " " + there(), "16 candle 0 emerald, []");
        click(() -> slot(9), 0);
        see("all of them are back", () -> hand() + " " + own(9), "- 16");
        s.act("away with the wish", () -> { ((java.util.Map<?, ?>) Mods.get(sellPage(), "notes")).entrySet().removeIf(one -> (int) one.getKey() < 0); });
        s.pause(2);
        click(line(0), 0);
        click(PRICE, 0);
        see("with an empty hand it goes away", ShopHandClientTests::price, "[]");
        // Shift and a click in the inventory
        shift(() -> slot(10));
        see("new goods", ShopHandClientTests::there, "0 emerald, 50 iron_ingot, []");
        click(line(0), 0);
        shift(() -> slot(11));
        see("the row that sells it, not the one in the middle", () -> there() + " " + own(11), "0 emerald, 64 iron_ingot, [] 26");
        see("and it is shown now", () -> { Object row = ((List<?>) Mods.get(sellPage(), "entries")).get(1); return Mods.call(row, "key").equals(Mods.get(sellPage(), "selected")); }, true);
        // Other goods on top of these
        click(() -> slot(12), 0);
        click(GOODS, 0);
        s.act("a reason", () -> s.check("why not: " + StallClientTests.problem(), StallClientTests.problem().contains("Take out what is still in there")));
        see("nothing has happened", () -> hand() + " / " + there(), "5 stick / 0 emerald, 64 iron_ingot, []");
        click(() -> slot(12), 0);
        // A double click does not put it back
        calm();
        at(GOODS);
        s.act("double click", () -> { ClientInput.click(0); ClientInput.click(0); });
        s.pause(20);
        see("still in the hand", () -> hand() + " / " + there(), "64 iron_ingot / 0 emerald, 0 iron_ingot, []");
        click(GOODS, 0);
        // Also if the answer of the server comes in between
        long[] first = new long[1];
        calm();
        at(GOODS);
        s.step("the first half", () -> { ClientInput.click(0); first[0] = System.currentTimeMillis(); }, () -> !MC.player.containerMenu.getCarried().isEmpty());
        s.act("the second half", () -> { s.check("fast enough: " + (System.currentTimeMillis() - first[0]) + " ms", System.currentTimeMillis() - first[0] < 230); ClientInput.click(0); });
        s.pause(20);
        see("still in the hand as well", () -> hand() + " / " + there(), "64 iron_ingot / 0 emerald, 0 iron_ingot, []");
        click(GOODS, 0);
        // Earnings
        onServer("earnings", player -> Mods.call(stall(player).shop(), "setEarnings", List.of(new ItemStack(Items.GOLD_INGOT, 64), new ItemStack(Items.GOLD_INGOT, 30), new ItemStack(Items.WHEAT, 9))));
        s.pause(20);
        click(EARNING, 0);
        see("a stack of the gold", () -> hand() + " / " + shop(shop -> shop.earnings().toString().replace("minecraft:", "")), "64 gold_ingot / [30 gold_ingot, 9 wheat]");
        click(EARNING_2, 0);
        see("something else does not go on top", ShopHandClientTests::hand, "64 gold_ingot");
        click(() -> slot(26), 0);
        click(EARNING_2, 1);
        see("half of the wheat", ShopHandClientTests::hand, "5 wheat");
        click(EARNING_2, 0);
        see("and the rest", ShopHandClientTests::hand, "9 wheat");
        click(EARNING, 0);
        see("no place for it", () -> hand() + " / " + shop(shop -> shop.earnings().toString().replace("minecraft:", "")), "9 wheat / [30 gold_ingot]");
        click(() -> slot(27), 0);
        shift(EARNING);
        see("all of it", () -> shop(shop -> shop.earnings().size()) + " " + server(player -> player.getInventory().countItem(Items.GOLD_INGOT)), "0 94");
        // The other pages have no place for it
        click(() -> slot(9), 0);
        click(StallClientTests.SET_UP, 0);
        see("back in the inventory", () -> hand() + " " + own(9), "- 16");
        s.act("a number key", () -> { int[] at = slot(10); move(at[0], at[1]); });
        s.pause(2);
        String[] before = new String[1];
        s.act("before", () -> before[0] = server(player -> player.getInventory().items.toString()));
        s.act("keys", () -> { key(GLFW.GLFW_KEY_1); key(GLFW.GLFW_KEY_Q); ClientInput.click(0); });
        s.pause(10);
        see("no slot can be reached there", () -> server(player -> player.getInventory().items.toString()).equals(before[0]), true);
        click(StallClientTests.BACK, 0);
        // Escape closes the window like a chest
        click(() -> slot(9), 0);
        s.step("escape", () -> key(GLFW.GLFW_KEY_ESCAPE), () -> MC.screen == null);
        s.pause(10);
        see("back again", () -> server(player -> player.getInventory().countItem(Items.CANDLE)) + " " + ClientTests.ghosts(), "16 null");
        full();
    }

    /** Level 1 has two places. */
    private static void full() {
        start(1);
        onServer("items", player -> set(player, 9, Items.IRON_INGOT, 64, 10, Items.IRON_INGOT, 5, 11, Items.STICK, 5, 12, Items.DIRT, 1));
        waitFor("items", () -> MC.player.getInventory().getItem(12).getCount() == 1);
        s.act("all of them at once, faster than any answer", () -> { hold(SHIFT); for (int slot : new int[] {9, 11, 10, 12}) { int[] at = slot(slot); move(at[0], at[1]); Mods.set(MC.screen, net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class, "lastClickTime", 0L); ClientInput.click(0); } hold(); });
        s.step("answers", () -> {}, StallClientTests::idle);
        s.pause(5);
        see("two places", () -> there() + " " + own(10) + " " + own(12), "64 iron_ingot, 5 stick, [] 5 1");
        shift(() -> slot(10));
        see("why", StallClientTests::problem, "The stack in the shop is full, and all other places are taken.");
        shift(() -> slot(12));
        see("why", StallClientTests::problem, "All places are taken. The next level brings new ones.");
        s.act("close", () -> MC.player.closeContainer());
    }

    /** Places for real goods and for notes, with and without an item, and with one in the hand. */
    static void pictures(Script script, String style) {
        s = script;
        ClientTests.use(script);
        ClientTests.style(style);
        for (boolean hotbar : new boolean[] {true, false}) {
            ClientTests.showHotbar(hotbar);
            start(3);
            onServer("goods", player -> {
                StallShop shop = stall(player).shop();
                Mods.call(shop, "add", false, new ItemStack(Items.EMERALD), 1, List.of(new ItemStack(Items.CANDLE, 16)), List.of(new ItemStack(Items.EMERALD, 46)));
                Mods.call(shop, "add", false, new ItemStack(Items.IRON_INGOT), 3, List.of(), List.of(new ItemStack(Items.IRON_INGOT, 48)));
                Mods.call(shop, "add", true, new ItemStack(Items.WHEAT), 20, List.of(new ItemStack(Items.EMERALD, 1), new ItemStack(Items.GOLD_INGOT, 1)), List.of(new ItemStack(Items.EMERALD, 5), new ItemStack(Items.GOLD_INGOT, 5)));
                Mods.call(shop, "setEarnings", List.of(new ItemStack(Items.CANDLE, 48), new ItemStack(Items.GOLD_INGOT, 3)));
                set(player, 3, Items.NETHERITE_INGOT, 2, 9, Items.CANDLE, 16, 10, Items.WHEAT, 34, 11, Items.EMERALD, 12, 12, Items.DIAMOND, 2, 20, Items.GOLDEN_APPLE, 3);
                player.getInventory().setItem(30, Deals.box(new ItemStack(Items.DIAMOND)));
            });
            waitFor("items", () -> MC.player.getInventory().getItem(20).getCount() == 3 && ((List<?>) Mods.get(sellPage(), "entries")).size() == 3);
            s.pause(25);
            String name = "tags_" + style + (hotbar ? "" : "_low");
            click(line(0), 0);
            at(AWAY);
            shot(name + "_goods");
            click(line(2), 0);
            at(AWAY);
            shot(name + "_wanted");
            click(line(1), 0);
            at(() -> slot(20));
            shot(name + "_tooltip");
            at(PRICE);
            shot(name + "_empty_hint");
            click(() -> slot(9), 0);
            at(PRICE);
            shot(name + "_in_hand");
            click(PRICE, 1);
            shot(name + "_one");
            click(() -> slot(9), 0);
            s.act("forget it", () -> ((java.util.Map<?, ?>) Mods.get(sellPage(), "notes")).clear());
            s.step("close", () -> MC.player.closeContainer(), () -> MC.screen == null);
        }
        ClientTests.showHotbar(true);
        ClientTests.style("vanilla");
    }
}
