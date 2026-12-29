package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.key;
import static com.drehverschluss.tradescope.test.ClientInput.offer;
import static com.drehverschluss.tradescope.test.ClientInput.slot;

import static com.drehverschluss.tradescope.test.ClientTests.at;
import static com.drehverschluss.tradescope.test.ClientTests.clickAt;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;
import static com.drehverschluss.tradescope.test.CoinTests.coin;
import static com.drehverschluss.tradescope.test.CoinTests.coins;
import static com.drehverschluss.tradescope.test.CoinTests.purse;
import static com.drehverschluss.tradescope.test.StallClientTests.COLLECT;
import static com.drehverschluss.tradescope.test.StallClientTests.GOODS;
import static com.drehverschluss.tradescope.test.StallClientTests.PRICE;
import static com.drehverschluss.tradescope.test.StallClientTests.PRICE_2;
import static com.drehverschluss.tradescope.test.StallClientTests.SAVE;
import static com.drehverschluss.tradescope.test.StallClientTests.line;
import static com.drehverschluss.tradescope.test.StallClientTests.press;
import static com.drehverschluss.tradescope.test.StallClientTests.shop;
import static com.drehverschluss.tradescope.test.StallClientTests.stall;
import static com.drehverschluss.tradescope.test.SwapClientTests.alex;
import static com.drehverschluss.tradescope.test.SwapClientTests.own;
import static com.drehverschluss.tradescope.test.SwapClientTests.swap;
import static com.drehverschluss.tradescope.test.SwapClientTests.withAlex;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.screen.StallToasts;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.CurrencyFile;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.stall.StallMessages;
import com.drehverschluss.tradescope.network.stall.StallSale;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** Money between two players and at the own stall, in a real client: the small window for amounts with the mouse and the keys, and pictures of everything. */
final class MoneyClientTests {
    private static final int SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT;
    private static final Supplier<int[]> AWAY = () -> new int[] {150, 3};
    private static Script s;

    private MoneyClientTests() {}

    // ---------------------------------------------------------------- the small window

    private static Object small() {
        return MC.screen instanceof com.drehverschluss.tradescope.client.screen.StallScreen ? Mods.get(StallClientTests.sellPage(), "small") : Mods.get(MC.screen, "purse");
    }

    private static boolean isOpen() {
        return (boolean) Mods.call(small(), "isOpen");
    }

    /** A place in it, relative to the window behind it. */
    private static Supplier<int[]> inSmall(int x, java.util.function.ToIntFunction<Integer> y) {
        return () -> {
            Object window = small();
            Mods.call(window, "lay");
            int rows = ((int[]) Mods.call(window, "counts")).length;
            return new int[] {(int) Mods.get(window, "x") + x - (int) Mods.get(MC.screen, "left"), (int) Mods.get(window, "y") + 15 + y.applyAsInt(rows) - (int) Mods.get(MC.screen, "top")};
        };
    }

    private static Supplier<int[]> number(int row) {
        return inSmall(33, rows -> row * 16 + 7);
    }

    private static Supplier<int[]> arrow(int row, boolean up) {
        return inSmall(53, rows -> row * 16 + (up ? 3 : 11));
    }

    private static final Supplier<int[]> DONE = inSmall(33, rows -> rows * 16 + 8), CLEAR = inSmall(33, rows -> rows * 16 + 25);

    private static void keys(int... keys) {
        for (int key : keys) {
            s.act("key", () -> key(key));
            s.pause(1);
        }
    }

    private static void digits(String text) {
        for (char digit : text.toCharArray()) keys(digit == ' ' ? GLFW.GLFW_KEY_TAB : digit);
    }

    private static void see(String what, Supplier<Object> actual, Object expected) {
        s.act(what, () -> s.same(what, actual.get(), expected));
    }

    private static void language(String language) {
        s.act("language", () -> Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)));
    }

    private static void size(int width, int height) {
        s.act("size", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), width, height));
        s.pause(30);
    }

    private static void leave() {
        s.step("no window", () -> { ClientInput.hold(); if (MC.screen instanceof com.drehverschluss.tradescope.client.screen.StallScreen) Mods.call(MC.screen, "leave"); else for (int i = 0; i < 8 && MC.screen != null; i++) MC.screen.onClose(); }, () -> MC.screen == null);
    }

    // ---------------------------------------------------------------- two players

    private static final Supplier<int[]> BAG = () -> new int[] {192, 223 + down()}, TRADE = () -> new int[] {215, 242 + down()}, CANCEL = () -> new int[] {263, 242 + down()}, THEIR_MONEY = () -> new int[] {60, 63};

    private static int down() {
        return ((int) Mods.call(MC.screen, "chatRows") - 4) * 11;
    }

    private static void openSwap(long own, long theirs) {
        leave();
        onServer("coins", player -> { CoinTests.on(player.server); purse(player, own); });
        waitFor("the client knows", () -> Currency.current().hasPurse());
        SwapClientTests.open();
        onServer("money of alex", player -> purse(alex.player(), theirs));
        waitFor("the purse has arrived", () -> com.drehverschluss.tradescope.client.ClientPurse.wallet().money() == own);
        s.pause(5);
    }

    static void swapMoney(Script script) {
        s = script;
        openSwap(1325, 500);
        see("no money", () -> swap().money() + " " + isOpen(), "0 false");
        clickAt(BAG, 0);
        see("the small window", MoneyClientTests::isOpen, true);
        digits("12 5");
        see("nothing counts yet", () -> swap().money(), 0L);
        keys(GLFW.GLFW_KEY_ENTER);
        waitFor("the server knows", () -> !swap().isWaiting());
        see("12 gold 5 silver", () -> swap().money() + " " + swap().view().money() + " " + isOpen(), "1250 1250 false");
        see("the chat", () -> swap().lines().stream().map(line -> ((net.minecraft.network.chat.Component) Mods.call(MC.screen, "line", line)).getString()).toList().toString(), "[You add: 12 Gold 5 Silver]");
        clickAt(BAG, 0);
        digits("99 9 9");
        see("never more than there is", () -> Mods.call(small(), "chosen"), 1299L); // 12 gold, 9 silver, 9 bronze
        keys(GLFW.GLFW_KEY_ESCAPE);
        see("Escape only closes the small window", () -> isOpen() + " " + (MC.screen != null) + " " + swap().money(), "false true 1250");
        clickAt(BAG, 0);
        clickAt(arrow(0, false), 0);
        s.act("shift", () -> ClientInput.hold(SHIFT));
        clickAt(arrow(0, false), 0);
        s.act("no shift", () -> ClientInput.hold());
        at(number(1));
        s.act("wheel", () -> ClientInput.wheel(1));
        clickAt(number(2), 0);
        digits("7");
        keys(GLFW.GLFW_KEY_BACKSPACE);
        digits("4");
        see("arrows, wheel and digits", () -> Mods.call(small(), "chosen"), 164L);
        clickAt(DONE, 0);
        waitFor("the server knows", () -> !swap().isWaiting());
        see("less", () -> swap().money(), 164L);
        SwapClientTests.one(10);
        withAlex("alex offers", bot -> bot.offerMoney(25, 0, 1));
        waitFor("the offer is there", () -> swap().view().theirMoney() == 25 && !swap().isWaiting());
        // A click beside the small window closes it and does nothing else.
        clickAt(BAG, 0);
        clickAt(own(10), 0);
        see("closed, nothing offered", () -> isOpen() + " " + swap().own().getFirst().count(), "false 1");
        s.step("five quiet seconds", 9_000, () -> {}, () -> swap().seconds() == 0);
        s.pause(3);
        withAlex("alex agrees", Bot::confirm);
        waitFor("agreed", () -> swap().view().theyReady());
        clickAt(TRADE, 0);
        waitFor("traded", () -> swap().view().isEmpty() && swap().money() == 0);
        see("both purses", () -> server(player -> purse(player) + " " + purse(alex.player()) + " " + player.getInventory().countItem(Items.DIAMOND_SWORD)), "1186 639 1");
        waitFor("the own purse", () -> com.drehverschluss.tradescope.client.ClientPurse.wallet().money() == 1186);
        // Coins go while the window is open: it is the usual one at once.
        clickAt(BAG, 0);
        digits("3");
        clickAt(DONE, 0);
        waitFor("offered", () -> !swap().isWaiting() && swap().view().money() == 300);
        onServer("off", player -> CoinTests.off(player.server));
        waitFor("no money any more", () -> !Currency.current().hasPurse() && swap().view().money() == 0);
        s.pause(5);
        see("the window without money", () -> Mods.get(MC.screen, "coins") + " " + ((net.minecraft.client.gui.components.AbstractWidget) Mods.get(MC.screen, "trade")).getWidth(), "false 90");
        onServer("on", player -> CoinTests.on(player.server));
        waitFor("coins again", () -> Currency.current().hasPurse());
        s.pause(5);
        see("and with it", () -> Mods.get(MC.screen, "coins"), true);
        clickAt(CANCEL, 0);
        waitFor("closed", () -> MC.screen == null);
        onServer("off", player -> CoinTests.off(player.server));
    }

    static void swapPictures(Script script, String style) {
        s = script;
        Language[] before = {Language.getInstance()};
        ClientTests.style(style);
        for (String language : List.of("en_us", "de_de")) {
            language(language);
            String name = "cash_" + style + "_" + language + "_";
            size(640, 660);
            openSwap(123_456, 5_000);
            shot(name + "swap_empty");
            SwapClientTests.one(10);
            SwapClientTests.one(15);
            s.act("money", () -> swap().offerMoney(1250));
            withAlex("alex offers", bot -> bot.offerMoney(25, 1, 1));
            withAlex("alex says", bot -> bot.say("Deal!"));
            waitFor("both", () -> swap().view().theirMoney() == 25 && !swap().isWaiting());
            at(AWAY);
            shot(name + "swap_countdown");
            s.step("five quiet seconds", 9_000, () -> {}, () -> swap().seconds() == 0);
            withAlex("alex agrees", Bot::confirm);
            waitFor("agreed", () -> swap().view().theyReady());
            shot(name + "swap_ready");
            at(BAG);
            shot(name + "swap_bag");
            clickAt(BAG, 0);
            shot(name + "swap_window");
            size(640, 480);
            s.act("closed", () -> Mods.call(small(), "close"));
            clickAt(BAG, 0);
            at(number(1));
            shot(name + "swap_window_small");
            s.act("closed", () -> Mods.call(small(), "close"));
            onServer("rich", player -> { purse(player, 9_999_999); purse(alex.player(), 9_999_999); });
            waitFor("rich", () -> com.drehverschluss.tradescope.client.ClientPurse.wallet().money() == 9_999_999);
            s.act("the most", () -> swap().offerMoney(99_999));
            withAlex("alex offers the most", bot -> bot.offerMoney(99_999, 1, 1));
            waitFor("no room", () -> swap().view().theirMoney() == 99_999 && !swap().isWaiting());
            s.act("nothing", () -> swap().offerMoney(1));
            waitFor("the time stands still", () -> !swap().view().running());
            at(THEIR_MONEY);
            shot(name + "swap_no_room");
            s.act("the most", () -> swap().offerMoney(99_999));
            waitFor("it fits", () -> swap().view().running());
            at(AWAY);
            shot(name + "swap_most");
            s.step("five quiet seconds", 9_000, () -> {}, () -> swap().seconds() == 0);
            clickAt(TRADE, 0);
            waitFor("waiting", () -> swap().view().ready());
            shot(name + "swap_waiting");
            onServer("own currency", player -> { CoinTests.read("{'emerald_value': 100, 'coins': [{'item': 'minecraft:gold_ingot', 'value': 100, 'name': 'Crowns'}, {'item': 'minecraft:gold_nugget', 'value': 1, 'name': 'Pennies'}]}"); CurrencyFile.tick(player.server); });
            waitFor("two coins", () -> Currency.current().coins().size() == 2 && swap().view().money() == 0);
            s.act("crowns", () -> swap().offerMoney(99_999));
            withAlex("alex offers crowns", bot -> bot.offerMoney(1_234, 1, 1));
            waitFor("both", () -> swap().view().theirMoney() == 1_234 && !swap().isWaiting());
            clickAt(BAG, 0);
            shot(name + "swap_crowns");
            leave();
            onServer("the usual one", player -> { Mods.set(null, CurrencyFile.class, "content", null); CurrencyFile.tick(player.server); });
            waitFor("three coins", () -> Currency.current().coins().size() == 3);
        }
        s.act("usual language", () -> Language.inject(before[0]));
        ClientTests.style("vanilla");
        onServer("off", player -> CoinTests.off(player.server));
        size(940, 480);
    }

    // ---------------------------------------------------------------- the own stall

    private static final Supplier<int[]> PAY_IN = () -> new int[] {157, 73}, TAKE_OUT = () -> new int[] {157, 89}, STOCK = () -> new int[] {190, 59}, INCOME = () -> new int[] {240, 38};

    private static void ownStall(long money, Object... items) {
        leave();
        onServer("coins", player -> CoinTests.on(player.server));
        StallClientTests.place(5, null);
        onServer("things", player -> { StallClientTests.set(player, items); purse(player, money); });
        s.pause(20);
        StallClientTests.sellMyself();
        waitFor("the purse", () -> com.drehverschluss.tradescope.client.ClientPurse.wallet().money() == money);
    }

    private static String rows() {
        return shop(shop -> {
            StringBuilder text = new StringBuilder();
            for (StallShop.Row row : shop.rows()) text.append(row.buys() ? "wants " : "sells ").append(row.amount()).append(' ').append(row.item().getItem()).append(" for ").append(row.money()).append(' ').append(row.price()).append(" with ").append(row.paid()).append("; ");
            return text.append(shop.income()).toString().replace("minecraft:", "");
        });
    }

    private static void save() {
        press(SAVE);
        s.pause(3);
    }

    static void stallMoney(Script script) {
        s = script;
        ownStall(1000, 9, Items.BREAD, 40, 10, Items.BOW, 1, 11, coin(Coins.SILVER), 20, 12, Items.STICK, 9, 13, Items.APPLE, 5);
        s.act("shift", () -> ClientInput.hold(SHIFT));
        press(() -> slot(9));
        s.act("no shift", () -> ClientInput.hold());
        clickAt(PRICE, 0);
        see("the small window", MoneyClientTests::isOpen, true);
        clickAt(DONE, 0);
        see("nothing is no price", MoneyClientTests::isOpen, true);
        digits("1 2 5");
        keys(GLFW.GLFW_KEY_ENTER);
        see("not saved yet", MoneyClientTests::rows, "sells 1 bread for 0 [] with 0; 0");
        save();
        see("a price in money", MoneyClientTests::rows, "sells 1 bread for 125 [] with 0; 0");
        StallClientTests.turnWheel(PRICE, 3);
        save();
        see("the wheel", MoneyClientTests::rows, "sells 1 bread for 128 [] with 0; 0");
        // Coins as items become money, in both places and also on top of it.
        StallClientTests.carry(11, PRICE_2);
        save();
        see("20 silver coins", MoneyClientTests::rows, "sells 1 bread for 200 [] with 0; 0");
        StallClientTests.carry(12, PRICE);
        save();
        see("an item instead", MoneyClientTests::rows, "sells 1 bread for 0 [9 stick] with 0; 0");
        StallClientTests.carry(11, PRICE_2);
        s.act("both", () -> s.check("a reason: " + notice(), notice().contains("either money or items")));
        clickAt(PRICE, 0);
        clickAt(PRICE, 0);
        digits("3");
        keys(GLFW.GLFW_KEY_ENTER);
        clickAt(PRICE, 0);
        clickAt(CLEAR, 0);
        see("both places again", () -> isOpen() + " " + ((List<?>) Mods.call(StallClientTests.sellPage(), "targets")).size(), "false 5");
        clickAt(PRICE, 0);
        digits("4");
        keys(GLFW.GLFW_KEY_ENTER);
        save();
        coinsToThePurse();
        onServer("as before", player -> { purse(player, purse(player) - 60); });
        s.pause(3);
        // Buying: the money goes in before.
        StallClientTests.carry(10, line("wish"));
        s.step("the conditions", () -> { Object page = Mods.get(StallClientTests.sellPage(), "page"); if (page != null) key(GLFW.GLFW_KEY_ESCAPE); }, () -> Mods.get(StallClientTests.sellPage(), "page") == null);
        clickAt(PRICE, 0);
        digits("0 3");
        keys(GLFW.GLFW_KEY_ENTER);
        save();
        see("a wish", () -> rows().contains("wants 1 bow for 30 [] with 0"), true);
        clickAt(PAY_IN, 0);
        see("one trade stands there", () -> Mods.call(small(), "chosen"), 30L);
        press(DONE);
        see("paid in", () -> rows().contains("with 30") + " " + server(CoinTests::owned), "true 1170");
        s.act("shift", () -> ClientInput.hold(SHIFT));
        press(PAY_IN);
        s.act("no shift", () -> ClientInput.hold());
        see("39 more, and what is left buys nothing", () -> rows().contains("with 1200") + " " + server(CoinTests::owned), "true 0");
        clickAt(TAKE_OUT, 0);
        press(DONE);
        see("one back", () -> rows().contains("with 1170") + " " + server(CoinTests::owned), "true 30");
        StallClientTests.carry(13, PRICE);
        s.act("take it out first", () -> s.check("a reason: " + notice(), notice().contains("Take out what is still")));
        s.act("shift", () -> ClientInput.hold(SHIFT));
        press(TAKE_OUT);
        s.act("no shift", () -> ClientInput.hold());
        see("all of it", () -> rows().contains("wants 1 bow for 30 [] with 0") + " " + server(CoinTests::owned), "true 1200");
        // Earnings
        onServer("earnings", player -> Mods.call(stall(player).shop(), "setEarnings", List.of(new ItemStack(Items.STICK, 5)), 3150L));
        waitFor("they are there", () -> ((com.drehverschluss.tradescope.network.stall.StallView) Mods.get(MC.screen, "view")).income() == 3150);
        s.pause(3);
        press(COLLECT);
        see("collected", () -> shop(shop -> shop.income() + " " + shop.earnings().size()) + " " + server(CoinTests::owned), "0 0 4350");
        // As a customer, with the window of the traders
        leave();
        StallClientTests.place(3, "Alex");
        onServer("goods", player -> {
            StallShop shop = stall(player).shop();
            player.getInventory().clearContent();
            player.getInventory().setItem(9, new ItemStack(Items.BOW));
            purse(player, 300);
            Mods.call(shop, "add", false, new ItemStack(Items.BREAD), 4, List.of(), 125L, List.of(new ItemStack(Items.BREAD, 40)), null);
            Mods.call(shop, "add", true, new ItemStack(Items.BOW), 1, List.of(), 40L, List.of(), null);
            Mods.call(shop, "pay", shop.rows().getLast(), 400L);
        });
        StallClientTests.open();
        waitFor("money", () -> com.drehverschluss.tradescope.client.ClientPurse.wallet().money() == 300);
        s.act("shift", () -> ClientInput.hold(SHIFT));
        clickAt(() -> offer(0), 0);
        s.act("no shift", () -> ClientInput.hold());
        see("as many as the money is enough for", () -> ((com.drehverschluss.tradescope.client.TradeTable) Mods.get(MC.screen, "table")).lines().getFirst().pieces(), 8);
        ClientTests.step(9);
        press(StallClientTests.TRADE);
        waitFor("answer", ClientTests::ready);
        see("bread and money", () -> server(player -> purse(player) + " " + player.getInventory().countItem(Items.BREAD) + " " + stall(player).shop().income()), "90 8 250");
        leave();
        onServer("off", player -> CoinTests.off(player.server));
    }

    /** Shift and a click on coins: into the purse, like in every other window. */
    private static void coinsToThePurse() {
        long[] before = new long[1];
        onServer("coins", player -> { player.getInventory().setItem(21, new ItemStack(coin(Coins.SILVER), 6)); before[0] = purse(player); });
        waitFor("they are there", () -> MC.player.getInventory().getItem(21).getCount() == 6);
        s.act("shift", () -> ClientInput.hold(SHIFT));
        press(() -> slot(21));
        s.act("no shift", () -> ClientInput.hold());
        waitFor("gone", () -> MC.player.getInventory().getItem(21).isEmpty());
        see("in the purse", () -> server(player -> purse(player)) - before[0], 60L);
        see("not in the shop", () -> rows().contains("silver"), false);
    }

    private static String notice() {
        Object notice = Mods.get(MC.screen, "notice");
        return notice == null ? "" : ((net.minecraft.network.chat.Component) notice).getString();
    }

    private static ItemStack bow(ServerPlayer player) {
        ItemStack bow = new ItemStack(Items.BOW);
        bow.enchant(player.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.POWER), 3);
        return bow;
    }

    /** As in the picture the user has seen: a sword for 24 gold, golden apples, and a bow that is wanted. */
    private static void goods(ServerPlayer player, StallShop shop, boolean most) {
        Mods.call(shop, "add", false, new ItemStack(Items.DIAMOND_SWORD), 1, List.of(), most ? 99_999L : 2400L, List.of(new ItemStack(Items.DIAMOND_SWORD)), null);
        Mods.call(shop, "add", false, new ItemStack(Items.GOLDEN_APPLE), 2, List.of(), 95L, List.of(new ItemStack(Items.GOLDEN_APPLE, 16)), null);
        Mods.call(shop, "add", false, new ItemStack(Items.ENDER_PEARL), 4, List.of(new ItemStack(Items.EMERALD, 3), new ItemStack(Items.GOLD_INGOT, 2)), 0L, List.of(new ItemStack(Items.ENDER_PEARL, 16)), null);
        Mods.call(shop, "add", true, bow(player), 1, List.of(), most ? 99_999L : 125L, List.of(), null);
        Mods.call(shop, "pay", shop.rows().getLast(), most ? 9_000_000L : 500L);
        Mods.call(shop, "setEarnings", List.of(), most ? 999_999L : 3150L);
    }

    static void stallPictures(Script script, String style) {
        s = script;
        Language[] before = {Language.getInstance()};
        ClientTests.style(style);
        size(640, 480);
        for (String language : List.of("en_us", "de_de")) {
            language(language);
            String name = "cash_" + style + "_" + language + "_";
            ownStall(123_456, 9, Items.BOW, 1, 13, Items.EMERALD, 17, 15, Items.ARROW, 48, 18, Items.OAK_LOG, 32, 26, Items.COOKED_BEEF, 14, 28, Items.IRON_INGOT, 21, 0, Items.IRON_PICKAXE, 1, 4, Items.BREAD, 9);
            onServer("goods", player -> goods(player, stall(player).shop(), false));
            waitFor("rows", () -> ((com.drehverschluss.tradescope.network.stall.StallView) Mods.get(MC.screen, "view")).rows().size() == 4);
            s.pause(5);
            clickAt(line(3), 0);
            at(AWAY);
            shot(name + "shop_wanted");
            at(PRICE);
            shot(name + "shop_price_hint");
            clickAt(PRICE, 0);
            at(DONE);
            shot(name + "shop_price");
            clickAt(DONE, 0);
            clickAt(PAY_IN, 0);
            shot(name + "shop_pay_in");
            s.act("closed", () -> Mods.call(small(), "close"));
            clickAt(line(2), 0);
            at(AWAY);
            shot(name + "shop_items");
            onServer("both", player -> Mods.call(stall(player).shop(), "setEarnings", List.of(new ItemStack(Items.EMERALD, 12), new ItemStack(Items.GOLD_INGOT, 5)), 3150L));
            s.pause(20);
            clickAt(line(1), 0);
            clickAt(PRICE, 0);
            clickAt(CLEAR, 0);
            at(AWAY);
            shot(name + "shop_empty");
            at(PRICE);
            shot(name + "shop_empty_hint");
            leave();
            ownStall(9_999_999, 9, Items.BOW, 1);
            onServer("the most", player -> goods(player, stall(player).shop(), true));
            waitFor("rows", () -> ((com.drehverschluss.tradescope.network.stall.StallView) Mods.get(MC.screen, "view")).rows().size() == 4);
            s.pause(5);
            clickAt(line(3), 0);
            at(AWAY);
            shot(name + "shop_most");
            onServer("coins are off", player -> CoinTests.off(player.server));
            waitFor("no coins", () -> !Currency.current().hasPurse() && ((com.drehverschluss.tradescope.network.stall.StallView) Mods.get(MC.screen, "view")).rows().getFirst().trouble().isPresent());
            s.pause(5);
            at(() -> new int[] {60, line(0).get()[1]});
            shot(name + "shop_halted");
            onServer("coins", player -> CoinTests.on(player.server));
            waitFor("coins", () -> Currency.current().hasPurse());
            onServer("own currency", player -> { CoinTests.read("{'emerald_value': 100, 'coins': [{'item': 'minecraft:gold_ingot', 'value': 100, 'name': 'Crowns'}, {'item': 'minecraft:gold_nugget', 'value': 1, 'name': 'Pennies'}]}"); CurrencyFile.tick(player.server); });
            waitFor("two coins", () -> Currency.current().coins().size() == 2);
            s.pause(10);
            clickAt(PRICE, 0);
            shot(name + "shop_crowns");
            leave();
            onServer("the usual one", player -> { Mods.set(null, CurrencyFile.class, "content", null); CurrencyFile.tick(player.server); });
            waitFor("three coins", () -> Currency.current().coins().size() == 3);
            for (boolean most : new boolean[] {false, true}) {
                StallClientTests.place(5, "Alex");
                onServer("goods", player -> {
                    goods(player, stall(player).shop(), most);
                    player.getInventory().clearContent();
                    StallClientTests.set(player, 9, Items.EMERALD, 12, 10, Items.GOLD_INGOT, 9, 12, coin(Coins.SILVER), 13);
                    player.getInventory().setItem(11, bow(player));
                    purse(player, most ? 9_999_999 : 12_320);
                });
                StallClientTests.open();
                waitFor("money", () -> com.drehverschluss.tradescope.client.ClientPurse.wallet().money() == (most ? 9_999_999 : 12_320));
                clickAt(() -> offer(0), 0);
                clickAt(() -> offer(1), 0);
                clickAt(() -> offer(2), 0);
                if (!most) ClientTests.step(11);
                at(() -> new int[] {60, offer(0)[1]});
                shot(name + "customer" + (most ? "_most" : ""));
                leave();
            }
            for (long[] one : new long[][] {{335, 0}, {-1250, 0}, {99_999, 1}, {-9_999_999, 2}}) {
                s.act("a message", () -> {
                    StallToasts.clear();
                    if (one[1] == 0) StallToasts.receive(new StallSale(90, one[0] > 0 ? 1 : 0, one[0] > 0 ? 0 : 1, new ItemStack(Items.BREAD), 4, true, List.of(), "Alex", 1, false, one[0]));
                    else StallToasts.receive(new StallMessages(91, Optional.of(new StallMessages.Away(12, one[1] == 2 ? 30 : 0, 0, 1, one[0])), List.of(), 1));
                });
                s.step("it has slid in", () -> MC.setScreen(null), () -> true);
                long[] since = new long[1];
                s.step("a moment", () -> since[0] = System.currentTimeMillis(), () -> System.currentTimeMillis() > since[0] + 700);
                shot(name + "message_" + one[0]);
            }
            s.act("no message", StallToasts::clear);
        }
        s.act("usual language", () -> Language.inject(before[0]));
        ClientTests.style("vanilla");
        onServer("off", player -> CoinTests.off(player.server));
        size(940, 480);
    }

    // ---------------------------------------------------------------- short summaries

    private static final Supplier<int[]> WALLET = () -> new int[] {262, 100};

    private static StallMessages.Away away(int sold, int bought, int empty, long coins) {
        return new StallMessages.Away(sold, bought, 0, empty, coins);
    }

    private static void message(StallMessages.Away away) {
        StallToasts.clear();
        StallToasts.receive(new StallMessages(91, Optional.of(away), List.of(), 1));
    }

    /** The second line of the message that is there now: "amount | words", and that it has room. */
    private static String second(String what, boolean sale) {
        Object text = Mods.call(StallToasts.class, sale ? "saleText" : "messageText");
        int room = StallToasts.WIDTH - 34 - 5;
        Object line = Mods.call(StallToasts.class, "line", MC.font, text, room), amount = Mods.call(line, "amount");
        String rest = (String) Mods.call(line, "rest"), title = ((net.minecraft.network.chat.Component) Mods.call(text, "title")).getString();
        int items = ((List<?>) Mods.call(text, "money")).stream().limit((int) Mods.call(line, "items")).mapToInt(money -> 14 + MC.font.width("+" + ((StallSale.Money) money).count())).sum();
        int width = (amount == null ? 0 : MC.font.width("+") + 1 + (int) Mods.call(amount, "width") + (int) Mods.call(line, "gap")) + items + MC.font.width(rest);
        s.check(what + ": " + title + " / " + rest + ", " + width + " of " + room, width <= room && MC.font.width(title) <= room && (!rest.isEmpty() || what.contains("WWWW") && what.endsWith("9999999")) && !rest.contains("...") && !title.contains("..."));
        StringBuilder written = new StringBuilder();
        if (amount != null) for (Object part : (List<?>) Mods.call(amount, "parts")) written.append(Mods.call(part, "number")).append(' ');
        return written + "| " + rest;
    }

    /** No message ever cuts words off, and the purse says every amount once. */
    static void summaries(Script script) {
        s = script;
        Language[] before = {Language.getInstance()};
        size(640, 480);
        for (String language : List.of("en_us", "de_de")) {
            boolean german = language.equals("de_de");
            language(language);
            leave();
            onServer("coins", player -> CoinTests.on(player.server));
            StallClientTests.place(5, "Alex");
            onServer("goods", player -> { goods(player, stall(player).shop(), false); player.getInventory().clearContent(); purse(player, 12_345); });
            StallClientTests.open();
            waitFor("money", () -> com.drehverschluss.tradescope.client.ClientPurse.wallet().money() == 12_345);
            see("all of it is in the purse", () -> FundsClientTests.hint(WALLET), german ? "123 Gold 4 Silber 5 Bronze" : "123 Gold 4 Silver 5 Bronze");
            at(WALLET);
            shot("cash_summary_" + language + "_hint");
            onServer("coins in the inventory", player -> player.getInventory().setItem(12, coins(Coins.SILVER, 13)));
            waitFor("they are there", () -> MC.player.getInventory().getItem(12).getCount() == 13);
            s.pause(5);
            see("in two places", () -> FundsClientTests.hint(WALLET), german ? "124 Gold 7 Silber 5 Bronze | Im Beutel: 123 Gold 4 Silber 5 Bronze | Münzen im Inventar: 1 Gold 3 Silber" : "124 Gold 7 Silver 5 Bronze | In the purse: 123 Gold 4 Silver 5 Bronze | Coins in the inventory: 1 Gold 3 Silver");
            leave();
            s.act("every length", () -> {
                for (int sold : new int[] {0, 1, 12, 345, 9999}) for (int bought : new int[] {0, 1, 30, 678}) for (int empty : new int[] {0, 1, 27}) for (long coins : new long[] {0, 5, -53, 335, 1250, -99_999, 123_456, -9_999_999}) {
                    if (sold + bought == 0) continue;
                    message(away(sold, bought, empty, coins));
                    second(language + " " + sold + " " + bought + " " + empty + " " + coins, false);
                }
                for (String name : new String[] {"Al", "SomebodyWithName", "WWWWWWWWWWWWWWWW"}) for (int customers : new int[] {1, 25}) for (int bought : new int[] {0, 1, 40}) for (int sold : new int[] {0, 1, 60}) for (boolean gone : new boolean[] {false, true}) for (long coins : new long[] {5, 335, 99_999, 999_999, -999_999, 9_999_999}) {
                    if (sold + bought == 0) continue;
                    StallToasts.receive(new StallSale(92, sold, bought, new ItemStack(Items.BREAD), 4, true, List.of(new StallSale.Money(new ItemStack(Items.EMERALD), 24)), name, customers, gone, coins));
                    second(language + " " + name + " " + customers + " " + sold + " " + bought + " " + coins, true);
                }
                StallToasts.clear();
            });
            s.act("in this order", () -> {
                String sales = german ? "12 Verkäufe" : "12 sales";
                long[] coins = {335, 99_999, 9_999_999};
                String[] lines = new String[3];
                for (int i = 0; i < 3; i++) {
                    message(away(12, 0, 0, coins[i]));
                    lines[i] = second("12 sales", false);
                }
                TestMod.LOG.info("[INFO] {}: {}", language, String.join(" / ", lines));
                s.check("the words stay: " + String.join(" / ", lines), java.util.Arrays.stream(lines).allMatch(line -> line.endsWith("| " + sales)) && lines[0].startsWith("3 3 5 ") && lines[2].startsWith("99"));
            });
            String[] names = {"longest", "usual", "short"};
            StallMessages.Away[] all = {away(345, 678, 27, 9_999_999), away(12, 1, 1, 99_999), away(12, 0, 0, 123_456)};
            for (int i = 0; i < 3; i++) {
                StallMessages.Away one = all[i];
                s.step("a message", () -> { MC.setScreen(null); MC.gui.getChat().clearMessages(false); message(one); }, () -> true);
                long[] since = new long[1];
                s.step("a moment", () -> since[0] = System.currentTimeMillis(), () -> System.currentTimeMillis() > since[0] + 700);
                shot("cash_summary_" + language + "_" + names[i]);
            }
            s.act("no message", StallToasts::clear);
        }
        s.act("usual language", () -> Language.inject(before[0]));
        onServer("off", player -> CoinTests.off(player.server));
        size(940, 480);
    }
}
