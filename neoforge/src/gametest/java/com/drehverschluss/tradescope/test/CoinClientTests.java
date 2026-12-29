package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.click;
import static com.drehverschluss.tradescope.test.ClientInput.hold;
import static com.drehverschluss.tradescope.test.ClientInput.key;
import static com.drehverschluss.tradescope.test.ClientInput.move;
import static com.drehverschluss.tradescope.test.ClientInput.slot;
import static com.drehverschluss.tradescope.test.ClientInput.wheel;
import static com.drehverschluss.tradescope.test.ClientTests.at;
import static com.drehverschluss.tradescope.test.ClientTests.clickAt;
import static com.drehverschluss.tradescope.test.ClientTests.ghosts;
import static com.drehverschluss.tradescope.test.ClientTests.offerAll;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.ready;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientTests.step;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;

import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.screen.InventoryPurse;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.CurrencyFile;
import com.drehverschluss.tradescope.coin.Purse;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** Coins in the real window: prices, single pieces, the purse with its small window, and the same in the inventory of the game. */
final class CoinClientTests {
    private static final Minecraft MC = Minecraft.getInstance();
    /** One arrow and one stick are worth exactly one bronze coin, so every amount can be put on the table. */
    private static final int BREAD = 0, APPLE = 1, COOKIES = 2, SWORD = 3, ARROW = 4, WHEAT = 5, STICK = 6;
    private static final Supplier<int[]> TRADE = () -> new int[] {229, 80}, AWAY = () -> new int[] {150, 118}, BAG = () -> new int[] {214, 102}, MONEY = () -> new int[] {262, 100};
    private static Script s;
    private static Villager villager;

    private CoinClientTests() {}

    // ---------------------------------------------------------------- helpers

    private static Item coin(ResourceLocation id) {
        return BuiltInRegistries.ITEM.get(id);
    }

    private static long purse(ServerPlayer player) {
        return (long) Mods.call(((Purse.Holder) player).tradescope$purse(), "money");
    }

    private static void purse(ServerPlayer player, long money) {
        Mods.call(((Purse.Holder) player).tradescope$purse(), "set", money);
    }

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    private static Object window() {
        return Mods.get(MC.screen, "purse");
    }

    private static boolean isOpen() {
        return (boolean) Mods.call(window(), "isOpen");
    }

    private static void close() {
        s.step("close", () -> { hold(); while (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
    }

    /** @param funds the trader has 6 gold 4 silver left */
    private static void talk(long money, boolean funds, java.util.function.Consumer<ServerPlayer> inventory) {
        close();
        onServer("a farmer", player -> {
            CoinTests.on(player.server);
            ServerConfig.FUNDS.set(funds ? ServerConfig.Extra.ON : ServerConfig.Extra.OFF);
            player.getInventory().clearContent();
            inventory.accept(player);
            purse(player, money);
            player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
            villager = EntityType.VILLAGER.create(player.serverLevel());
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER).setLevel(4));
            MerchantOffer cookies = Deals.offer(Items.EMERALD, 3, new ItemStack(Items.COOKIE, 18)), wheat = Deals.offer(Items.WHEAT, 20, new ItemStack(Items.EMERALD));
            villager.setOffers(Deals.of(Deals.offer(Items.EMERALD, 1, new ItemStack(Items.BREAD, 6)), Deals.offer(Items.EMERALD, 1, new ItemStack(Items.APPLE, 4)), cookies, Deals.offer(Items.EMERALD, 51, new ItemStack(Items.DIAMOND_SWORD)),
                Deals.offer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD, 1), null, new ItemStack(Items.ARROW, 10), 200, 1), wheat, Deals.offer(new net.minecraft.world.item.trading.ItemCost(Items.STICK, 10), null, new ItemStack(Items.EMERALD), 200, 1)));
            cookies.setSpecialPriceDiff(-1);
            wheat.setSpecialPriceDiff(-2);
            villager.setVillagerXp(180);
            villager.setNoAi(true);
            villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
            player.serverLevel().addFreshEntity(villager);
        });
        onServer("open", player -> player.interactOn(villager, InteractionHand.MAIN_HAND));
        waitFor("trade window", ClientTests::ready);
        waitFor("inventory and money have arrived", () -> ghosts() == null && table().wallet().money() == server(CoinClientTests::purse));
        s.pause(3);
    }

    private static void things(ServerPlayer player) {
        var inventory = player.getInventory();
        inventory.setItem(9, new ItemStack(Items.WHEAT, 57));
        inventory.setItem(10, new ItemStack(Items.WHEAT, 38));
        inventory.setItem(12, new ItemStack(coin(Coins.SILVER), 13));
        inventory.setItem(15, new ItemStack(Items.EMERALD, 12));
        inventory.setItem(18, new ItemStack(coin(Coins.BRONZE), 40));
        inventory.setItem(20, new ItemStack(Items.EGG, 11));
        inventory.setItem(3, new ItemStack(coin(Coins.GOLD), 2));
        inventory.setItem(1, new ItemStack(Items.STONE_HOE));
    }

    private static void sticks(ServerPlayer player) {
        for (int slot = 9; slot < 27; slot++) player.getInventory().setItem(slot, new ItemStack(Items.STICK, 64));
    }

    private static void put(int offer, int pieces) {
        s.act("put", () -> table().put(table().pieces(offer, null, pieces)));
    }

    private static String onTable() {
        return table().lines().stream().map(line -> line.pieces() + "x" + line.offer()).toList() + " " + table().plan().balance() + " " + table().plan().reason();
    }

    private static void trade(String what) {
        clickAt(TRADE, 0);
        waitFor("answer", () -> ready() && table().isEmpty());
        ClientTests.agree(what);
    }

    @SuppressWarnings("unchecked")
    private static String offerHint(int offer) {
        return String.join(" | ", ((List<Component>) Mods.call(Mods.type("com.drehverschluss.tradescope.client.screen.Hints"), "offer", table(), table().one(offer, null), java.util.Set.of())).stream().map(Component::getString).toList());
    }

    /** A place of the small window: {@code row} -1 for "Take out", -2 for "Put in". */
    private static Supplier<int[]> purseAt(int row, boolean up) {
        return () -> new int[] {204 + (row < 0 ? 33 : 53), 114 + (row == -1 ? 5 + 48 + 8 : row == -2 ? 5 + 48 + 25 : 5 + row * 16 + (up ? 3 : 11))};
    }

    private static int[] counts() {
        return (int[]) Mods.call(window(), "counts");
    }

    // ---------------------------------------------------------------- tests

    static void script(Script script) {
        s = script;
        pieces();
        purse();
        belowThePurse();
        inventory();
        switching();
        widths();
        close();
        onServer("off", player -> { CoinTests.off(player.server); LimitTests.off(null); });
    }

    private static void pieces() {
        talk(324, false, CoinClientTests::things);
        s.act("money", () -> s.same("3 gold 2 silver 4 bronze, 13 silver, 40 bronze and 2 gold", FundsClientTests.hint(MONEY), "6 Gold 9 Silver 4 Bronze | In the purse: 3 Gold 2 Silver 4 Bronze | Coins in the inventory: 3 Gold 7 Silver"));
        clickAt(() -> ClientInput.offer(BREAD), 0);
        s.act("bundle", () -> s.same("a click is a bundle", onTable(), "[6x0] -1 OK"));
        clickAt(() -> ClientInput.offer(BREAD), 1);
        s.act("piece", () -> s.same("a right click is a piece", onTable(), "[7x0] -6/5 OK"));
        clickAt(() -> ClientInput.received(0), 1);
        clickAt(() -> ClientInput.received(0), 1);
        s.act("back", () -> s.same("and back in the same way", onTable(), "[5x0] -9/10 OK"));
        clickAt(() -> ClientInput.received(0), 0);
        s.act("empty", () -> s.same("a click takes a bundle, or what is there", onTable(), "[] 0 NOTHING_ON_TABLE"));
        clickAt(() -> ClientInput.offer(WHEAT), 0);
        s.act("a bundle of wheat", () -> s.same("18 with the discount", onTable(), "[18x5] 1 OK"));
        step(9);
        s.act("a piece of wheat", () -> s.check("one more: " + onTable(), onTable().startsWith("[19x5]")));
        for (int slot = 9; slot < 36; slot++) {
            int at = slot;
            s.act("wheat", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
            at(() -> slot(at));
            s.act("only wheat", () -> { if (MC.player.getInventory().getItem(at).is(Items.WHEAT)) click(0); hold(); });
        }
        s.act("all wheat", () -> s.same("nothing stays behind", onTable(), "[95x5] 26/5 OK"));
        s.act("hint", () -> s.same("what a piece costs", offerHint(BREAD), "1 piece costs 2 Bronze. | Click: once · Shift: as many as possible | Right click: 1 piece"));
        s.act("hint", () -> s.check("the usual price: " + offerHint(COOKIES), offerHint(COOKIES).contains("2 Silver instead of 3 Silver")));
        s.act("hint", () -> s.check("what pieces bring: " + offerHint(WHEAT), offerHint(WHEAT).contains("2 pieces bring 1 Bronze.")));
        trade("95 wheat");
        s.act("sold", () -> s.same("52 bronze", server(CoinClientTests::purse), 376L));
        // One piece of wheat alone is worth nothing.
        onServer("one wheat", player -> player.getInventory().setItem(9, new ItemStack(Items.WHEAT)));
        waitFor("it is there", () -> ghosts() == null);
        step(9);
        s.act("too little", () -> s.same("why", onTable() + " " + FundsClientTests.hint(TRADE), "[1x5] 0 TOO_LITTLE That is not even worth the smallest coin. Add more."));
        // A click on coins puts them into the purse, emeralds never.
        offerAll(12);
        waitFor("13 silver", () -> table().wallet().money() == 506);
        offerAll(15);
        s.act("emeralds", () -> s.check("still there", MC.player.getInventory().getItem(15).getCount() == 12));
        for (int i = 0; i < 36; i++) {
            int slot = i;
            s.act("shift", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
            at(() -> slot(slot));
            s.act("only coins", () -> { if (table().currency().coin(MC.player.getInventory().getItem(slot)) != null) click(0); hold(); });
        }
        waitFor("all others, one stack after the other", () -> table().wallet().money() == 746);
        ClientTests.agree("all coins are in the purse");
    }

    private static void purse() {
        talk(1234, false, CoinClientTests::things);
        clickAt(BAG, 0);
        s.act("open", () -> s.check("open", isOpen()));
        clickAt(purseAt(1, true), 0);
        s.act("shift", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
        clickAt(purseAt(0, true), 0);
        s.act("no shift", () -> hold());
        at(purseAt(2, true));
        s.act("wheel", () -> { wheel(1); wheel(1); wheel(1); wheel(-1); });
        s.act("numbers", () -> s.same("gold, silver, bronze", java.util.Arrays.toString(counts()), "[10, 1, 2]"));
        s.act("shift", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
        clickAt(purseAt(0, true), 0);
        s.act("no shift", () -> hold());
        s.act("numbers", () -> s.same("never more than there is", java.util.Arrays.toString(counts()), "[12, 1, 2]"));
        clickAt(purseAt(-1, false), 0);
        waitFor("taken out", () -> table().wallet().money() == 22 && ghosts() == null);
        s.act("taken", () -> s.same("exactly these", MC.player.getInventory().countItem(coin(Coins.GOLD)) + " " + MC.player.getInventory().countItem(coin(Coins.SILVER)) + " " + MC.player.getInventory().countItem(coin(Coins.BRONZE)) + " " + java.util.Arrays.toString(counts()), "14 14 42 [0, 0, 0]"));
        clickAt(purseAt(-2, false), 0);
        waitFor("put in", () -> table().wallet().money() == 22 + 1400 + 140 + 42 && ghosts() == null);
        s.act("still open", () -> s.check("still open", isOpen()));
        // Escape, a click beside it and a second click only close the small window.
        s.act("escape", () -> { key(GLFW.GLFW_KEY_ESCAPE); s.check("only the small window", MC.screen instanceof TradeScreen && !isOpen()); });
        clickAt(BAG, 0);
        clickAt(() -> ClientInput.offer(BREAD), 0);
        s.act("beside", () -> s.check("closed, and nothing is on the table", MC.screen instanceof TradeScreen && !isOpen() && table().isEmpty()));
        clickAt(BAG, 0);
        clickAt(BAG, 0);
        s.act("twice", () -> s.check("closed", !isOpen()));
        clickAt(() -> ClientInput.offer(BREAD), 0);
        s.act("again", () -> s.check("now it counts", !table().isEmpty()));
        // Taking money out in the middle of a trade: the table follows.
        talk(20, false, player -> {});
        clickAt(() -> ClientInput.offer(COOKIES), 0);
        clickAt(BAG, 0);
        clickAt(purseAt(1, true), 0);
        clickAt(purseAt(-1, false), 0);
        waitFor("10 less", () -> table().wallet().money() == 10 && ghosts() == null);
        s.act("the coin counts as well", () -> s.same("still enough", onTable(), "[18x2] -2 OK"));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        trade("purse and coin");
        s.act("nothing left", () -> s.same("nothing left", server(player -> purse(player) + player.getInventory().countItem(coin(Coins.SILVER))), 0L));
    }

    private static void belowThePurse() {
        talk(5000, false, CoinClientTests::things);
        onServer("something below", player -> { for (int slot : new int[] {15, 16, 17, 24, 25, 26, 33, 34, 35}) player.getInventory().setItem(slot, new ItemStack(Items.WHEAT, 20)); });
        waitFor("it is there", () -> ghosts() == null);
        for (boolean open : new boolean[] {false, true}) {
            if (open) clickAt(BAG, 0);
            for (int slot : new int[] {15, 16, 17, 24, 25, 26, 33, 34, 35, 7}) {
                at(() -> slot(slot));
                s.act("slot", () -> {
                    boolean covered = open && slot != 7 || open && (int) Mods.call(Mods.type("com.drehverschluss.tradescope.client.screen.PurseWindow"), "height") + 114 > 193;
                    s.same("slot " + slot + " with the window " + (open ? "open" : "closed"), ((TradeScreen) MC.screen).getSlotUnderMouse() == null, covered || MC.player.getInventory().getItem(slot).isEmpty() && open);
                });
            }
        }
        close();
    }

    private static Supplier<int[]> inInventory(int row, boolean up) {
        return () -> new int[] {102 + (row < 0 ? 33 : 53), 83 + (row == -1 ? 5 + 48 + 8 : row == -2 ? 5 + 48 + 25 : 5 + row * 16 + (up ? 3 : 11))};
    }

    private static void inventory() {
        Supplier<int[]> bag = () -> new int[] {159, 70};
        close();
        onServer("coins", player -> { player.getInventory().clearContent(); things(player); purse(player, 555); });
        s.step("inventory", () -> MC.setScreen(new InventoryScreen(MC.player)), () -> MC.screen instanceof InventoryScreen && ghosts() == null);
        clickAt(bag, 0);
        s.act("open", () -> s.check("open", (boolean) Mods.call(Mods.get(InventoryPurse.class, "WINDOW"), "isOpen")));
        clickAt(inInventory(0, true), 0);
        clickAt(inInventory(2, true), 0);
        clickAt(inInventory(-1, false), 0);
        waitFor("1 gold and 1 bronze", () -> server(CoinClientTests::purse) == 454 && ghosts() == null);
        at(() -> new int[] {150, 92});
        s.act("below", () -> s.check("no slot below it", ((InventoryScreen) MC.screen).getSlotUnderMouse() == null));
        shotAt("coins_inventory_open", inInventory(0, true));
        clickAt(inInventory(-2, false), 0);
        waitFor("everything in", () -> server(CoinClientTests::purse) == 555 + 200 + 130 + 40 && ghosts() == null);
        // An item at the mouse, and a click on the part of the window that is outside of the inventory: nothing is thrown away.
        s.act("escape", () -> { key(GLFW.GLFW_KEY_ESCAPE); s.check("only the small window", MC.screen instanceof InventoryScreen); });
        clickAt(() -> new int[] {8 + 9, 84 + 8}, 0);
        waitFor("wheat at the mouse", () -> !MC.player.containerMenu.getCarried().isEmpty());
        clickAt(bag, 0);
        clickAt(() -> new int[] {106, 170}, 0);
        s.act("carried", () -> s.same("still there", MC.player.containerMenu.getCarried().getCount(), 57));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        clickAt(() -> new int[] {8 + 9, 84 + 8}, 0);
        waitFor("back", () -> ghosts() == null);
        s.act("setting", () -> { ClientConfig.PURSE_BUTTON.set(false); s.check("off", !(boolean) Mods.call(InventoryPurse.class, "isShown", MC.screen)); ClientConfig.PURSE_BUTTON.set(true); s.check("on", (boolean) Mods.call(InventoryPurse.class, "isShown", MC.screen)); });
        shotAt("coins_inventory", bag);
        s.act("a button of another mod", () -> {
            var area = new net.minecraft.client.renderer.Rect2i((int) Mods.get(MC.screen, "leftPos"), (int) Mods.get(MC.screen, "topPos"), 176, 166);
            s.same("the usual place", java.util.Arrays.toString((int[]) Mods.call(InventoryPurse.class, "place", MC.screen, area)), "[151, 62]");
            Mods.call(MC.screen, "addWidget", net.minecraft.client.gui.components.Button.builder(Component.literal("s"), button -> {}).bounds(area.getX() + 156, area.getY() + 70, 10, 10).build());
            s.same("beside it", java.util.Arrays.toString((int[]) Mods.call(InventoryPurse.class, "place", MC.screen, area)), "[151, 48]");
        });
        clickAt(() -> new int[] {159, 56}, 0);
        s.act("open there", () -> s.check("open", (boolean) Mods.call(Mods.get(InventoryPurse.class, "WINDOW"), "isOpen")));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        onServer("creative", player -> player.setGameMode(GameType.CREATIVE));
        s.step("creative inventory", () -> MC.setScreen(null), () -> MC.gameMode.hasInfiniteItems());
        s.act("creative", () -> { MC.setScreen(new InventoryScreen(MC.player)); s.check("no purse there", !(boolean) Mods.call(InventoryPurse.class, "isShown", MC.screen)); });
        close();
        onServer("survival", player -> player.setGameMode(GameType.SURVIVAL));
        waitFor("survival", () -> !MC.gameMode.hasInfiniteItems());
    }

    private static void shotAt(String name, Supplier<int[]> place) {
        at(place);
        shot(name);
    }

    /** An operator changes the currency while the window is open. */
    private static void switching() {
        talk(324, false, CoinClientTests::things);
        clickAt(() -> ClientInput.offer(BREAD), 1);
        clickAt(BAG, 0);
        onServer("emeralds", player -> CoinTests.off(player.server));
        waitFor("emeralds", () -> !Currency.current().hasPurse());
        s.pause(4);
        s.act("emeralds", () -> s.same("the table is empty, the purse closed", onTable() + isOpen() + FundsClientTests.hint(MONEY), "[] 0 NOTHING_ON_TABLEfalse12 emeralds | Emeralds and blocks, including the hotbar."));
        clickAt(() -> ClientInput.offer(BREAD), 1);
        s.act("no pieces", () -> s.check("a right click does nothing", table().isEmpty()));
        onServer("coins", player -> CoinTests.on(player.server));
        waitFor("coins", () -> Currency.current().hasPurse() && table().wallet().money() == 324);
        clickAt(() -> ClientInput.offer(BREAD), 1);
        s.act("pieces", () -> s.same("and pieces again", onTable(), "[1x0] -1/5 OK"));
        // Off and on so fast that the client only hears about it afterwards. Both sides share the currency here, old news once took the coins away from the server as well.
        s.act("old news", () -> Mods.call(com.drehverschluss.tradescope.client.ClientPurse.class, "receive", com.drehverschluss.tradescope.network.CurrencyNews.of(Currency.EMERALDS)));
        s.pause(10);
        s.act("still coins", () -> s.check("old news change nothing", Currency.current().hasPurse()));
        for (int i = 0; i < 5; i++) {
            onServer("off and on", player -> { CoinTests.off(player.server); CoinTests.on(player.server); });
            s.pause(3);
        }
        waitFor("coins after all of it", () -> Currency.current().hasPurse() && table().wallet().money() == 324);
    }

    /** The largest amounts have room, in both languages, and the own money is never more than there is. */
    private static void widths() {
        talk(324, false, CoinClientTests::things);
        Language[] before = new Language[1];
        Class<?> money = Mods.type("com.drehverschluss.tradescope.client.screen.Money");
        for (String language : List.of("en_us", "de_de")) s.act("widths " + language, () -> {
            if (before[0] == null) before[0] = Language.getInstance();
            Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false));
            int widest = (int) Mods.call(money, "width", MC.font, Mods.call(money, "parts", Currency.current(), 5888L));
            for (String key : new String[] {"bought", "sold"}) s.check(language + ", " + key + ": room for 58 gold 8 silver 8 bronze", MC.font.width(Component.translatable("tradescope.screen." + key + ".short")) + 2 + widest <= 86);
            for (boolean pays : new boolean[] {true, false}) for (long units : new long[] {17, 987, 5888}) {
                int room = 86 - 2 - (int) Mods.call(money, "width", MC.font, Mods.call(money, "parts", Currency.current(), units));
                String name = (String) Mods.call(MC.screen, "balanceName", pays, room);
                s.check(language + ": \"" + Component.translatable("tradescope." + name).getString() + "\" beside " + units, MC.font.width(Component.translatable("tradescope." + name)) - 1 <= room);
            }
            Object window = window();
            for (String button : new String[] {"take", "put"}) s.check(language + ": the button " + button, MC.font.width(((net.minecraft.client.gui.components.AbstractWidget) Mods.get(window, button)).getMessage()) <= 59 - 6);
        });
        s.act("usual language", () -> Language.inject(before[0]));
        Class<?> purse = Mods.type("com.drehverschluss.tradescope.client.screen.PurseWindow");
        for (long[] one : new long[][] {{0, 0}, {9, 0}, {10, 1}, {99, 1}, {100, 2}, {9_999_999, 2}}) s.act("bag", () -> s.same("the picture for " + one[0] + " bronze", (int) Mods.call(purse, "fullness", Currency.current().coins(), one[0]), (int) one[1]));
        for (Object[] one : new Object[][] {{0L, "0b"}, {7L, "7b"}, {324L, "3g 2s 4b"}, {999L, "9g 9s 9b"}, {1000L, "10g"}, {1009L, "10g"}, {1019L, "10g 1s"}, {99_999L, "999g 9s"}, {100_000L, "1kg"}, {119_999L, "1.1kg"}, {123_456L, "1.2kg"}, {9_999_999L, "99.9kg"}}) {
            s.act("own money", () -> {
                StringBuilder text = new StringBuilder();
                int room = 45;
                List<?> parts = (List<?>) Mods.call(money, "brief", MC.font, Currency.current(), one[0], room);
                for (Object part : parts) text.append(text.isEmpty() ? "" : " ").append(Mods.call(part, "number")).append(((Currency.Coin) Mods.call(part, "coin")).item() == coin(Coins.GOLD) ? "g" : ((Currency.Coin) Mods.call(part, "coin")).item() == coin(Coins.SILVER) ? "s" : "b");
                s.same(one[0] + " bronze", text.toString(), one[1]);
                s.check(one[0] + " has room", (int) Mods.call(money, "width", MC.font, parts) <= room);
            });
        }
    }

    // ---------------------------------------------------------------- pictures

    /** @param style one client for each, so they can run beside each other */
    static void pictures(Script script, String style) {
        s = script;
        Language[] before = new Language[1];
        s.act("small", () -> { before[0] = Language.getInstance(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(30);
        ClientTests.style(style);
        for (String language : List.of("en_us", "de_de")) {
            s.act("language", () -> Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)));
            String name = "coins_" + style + "_" + language + "_";
            talk(12_320, false, CoinClientTests::things);
            put(BREAD, 4);
            put(COOKIES, 9);
            clickAt(() -> ClientInput.offer(WHEAT), 0);
            clickAt(() -> ClientInput.offer(WHEAT), 0);
            shotAt(name + "window", AWAY);
            shotAt(name + "hint_offer", () -> new int[] {60, ClientInput.offer(BREAD)[1]});
            shotAt(name + "hint_money", MONEY);
            shotAt(name + "bag", BAG);
            clickAt(BAG, 0);
            clickAt(purseAt(0, true), 0);
            clickAt(purseAt(1, true), 0);
            clickAt(purseAt(1, true), 0);
            shotAt(name + "purse", purseAt(1, true));
            shotAt(name + "purse_put", purseAt(-2, false));
            // what has to fit: own money, what is bought and what is sold
            long[][] cases = {{324, 17, 50}, {999, 987, 325}, {1000, 987, 325}, {99_999, 987, 325}, {100_000, 5123, 989}, {123_456, 5123, 989}, {9_999_999, 5123, 989}, {3, 17, 0}, {17, 0, 17}};
            for (long[] one : cases) for (boolean funds : new boolean[] {true, false}) {
                talk(one[0], funds, CoinClientTests::sticks);
                if (one[1] > 5100) put(SWORD, 10);
                if (one[1] > 0) put(ARROW, (int) (one[1] > 5100 ? one[1] - 5100 : one[1]));
                if (one[2] > 0) put(STICK, (int) one[2]);
                shotAt(name + "amounts_" + one[0] + (funds ? "_funds" : ""), AWAY);
            }
            talk(99_999, false, CoinClientTests::things);
            onServer("another currency", player -> { CoinTests.read("{'emerald_value': 100, 'coins': [{'item': 'minecraft:gold_ingot', 'value': 100, 'name': 'Crowns'}, {'item': 'minecraft:gold_nugget', 'value': 1, 'name': 'Pennies'}]}"); CurrencyFile.tick(player.server); });
            waitFor("two coins", () -> Currency.current().coins().size() == 2 && table().currency().equals(Currency.current()));
            put(BREAD, 5);
            put(COOKIES, 40);
            shotAt(name + "hundred", AWAY);
            clickAt(BAG, 0);
            shotAt(name + "hundred_purse", purseAt(0, true));
            close();
            s.step("inventory", () -> MC.setScreen(new InventoryScreen(MC.player)), () -> MC.screen instanceof InventoryScreen);
            onServer("the usual one", player -> { Mods.set(null, CurrencyFile.class, "content", null); CurrencyFile.tick(player.server); });
        }
        waitFor("three coins", () -> Currency.current().coins().size() == 3);
        clickAt(() -> new int[] {159, 70}, 0);
        shotAt("coins_" + style + "_inventory", inInventory(0, true));
        s.act("usual language", () -> { Language.inject(before[0]); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); });
        ClientTests.style("vanilla");
        close();
        onServer("off", player -> { CoinTests.off(player.server); LimitTests.off(null); });
    }
}
