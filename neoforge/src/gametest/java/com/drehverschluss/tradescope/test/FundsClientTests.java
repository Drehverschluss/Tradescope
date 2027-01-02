package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.editor.DraftPool;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** The money of the merchant in the real window: what it shows, the question before selling for less, and why something is not possible. */
final class FundsClientTests {
    private static final int SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT, WHEAT = 9, DIAMOND = 14, MACE = 16;
    private static final Supplier<int[]> TRADE = () -> new int[] {229, 80}, AWAY = () -> new int[] {150, 118}, MONEY = () -> new int[] {240, 100};
    private static Script s;
    private static Merchant merchant; // on the server

    private FundsClientTests() {}

    // ---------------------------------------------------------------- helpers

    /** Noon after a morning awake. Weaponsmiths pay 70 for a mace, more than anybody ever has. */
    private static void on(ServerPlayer player) {
        FoundTests.on(player.server, "{'values': {'minecraft:mace': 70, 'minecraft:nether_star': 10}, 'buyers': {'minecraft:weaponsmith': ['#tradescope:found/weapons', '#c:nether_stars']}, 'ask_first': ['minecraft:custom_name']}");
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT)) one.set(Extra.OFF);
        ServerConfig.FUNDS.set(Extra.ON);
        PriceRules.update();
        ServerLevel level = player.server.overworld();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, player.server);
        level.setDayTime(24_000L * 30 + 6000);
        TradeDay day = TradeDay.of(player.server);
        Mods.set(day, TradeDay.class, "awake", 6000.0);
        day.resetAll();
        ((Map<?, ?>) Mods.get(Villages.of(player.server), "all")).clear();
        TradeDay.tick(player.server);
    }

    private static void off(ServerPlayer player) {
        LimitTests.off(null);
        FoundTests.off();
        player.server.overworld().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
    }

    private static void things(ServerPlayer player) {
        player.getInventory().clearContent();
        for (int slot = 9; slot < 12; slot++) player.getInventory().setItem(slot, new ItemStack(Items.WHEAT, 64));
        player.getInventory().setItem(12, new ItemStack(Items.EMERALD, 12));
        player.getInventory().setItem(DIAMOND, new ItemStack(Items.DIAMOND, 5));
        ItemStack mace = new ItemStack(Items.MACE);
        mace.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Old Friend"));
        player.getInventory().setItem(MACE, mace);
    }

    private static void meet(ServerPlayer player, EntityType<? extends Mob> type, VillagerProfession job, int level) {
        player.serverLevel().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(20)).forEach(Mob::discard);
        Mob mob = type.create(player.serverLevel());
        if (mob instanceof Villager villager) villager.setVillagerData(villager.getVillagerData().setProfession(job).setLevel(level));
        merchant = (Merchant) mob;
        merchant.getOffers().clear();
        merchant.getOffers().addAll(FundsTests.goods());
        mob.setNoAi(true);
        mob.moveTo(player.getX(), player.getY(), player.getZ() + 2);
        player.serverLevel().addFreshEntity(mob);
    }

    private static void close() {
        s.step("close", () -> { hold(); if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
    }

    private static void talk() {
        onServer("open", player -> player.interactOn((Mob) merchant, InteractionHand.MAIN_HAND));
        waitFor("window", () -> ready() || MC.screen instanceof MerchantScreen);
        waitFor("inventory has arrived", () -> ghosts() == null);
        s.pause(3);
    }

    private static void farmer(int level) {
        close();
        onServer("a farmer", player -> { on(player); things(player); meet(player, EntityType.VILLAGER, VillagerProfession.FARMER, level); });
        talk();
    }

    /** The player got this much money already, here (0) or in other villages. */
    private static void paid(int emeralds, int others) {
        onServer("money from before", player -> {
            var bought = LimitTests.boughtBy(player);
            if (emeralds > 0) com.drehverschluss.tradescope.limit.MerchantFunds.pay(player, merchant, com.drehverschluss.tradescope.trade.Fraction.of(emeralds));
            for (int i = 0; i < others; i++) Mods.call(bought, "add", false, 1000 + i + "/minecraft:farmer", "money", 5000L);
        });
        waitFor("the window knows it", () -> server(player -> com.drehverschluss.tradescope.limit.MerchantFunds.of(player, merchant)).equals(table().funds()));
    }

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    private static AbstractWidget button() {
        return (AbstractWidget) Mods.get(MC.screen, "trade");
    }

    private static String label() {
        return ((Component) Mods.call(MC.screen, "fundsText", table().funds())).getString();
    }

    /** What stands at the mouse where no item is. */
    @SuppressWarnings("unchecked")
    static String hint(Supplier<int[]> place) {
        double scale = MC.getWindow().getGuiScale();
        List<Component> lines = (List<Component>) Mods.call(MC.screen, "fieldHint", place.get()[0], place.get()[1], (int) (MC.mouseHandler.xpos() / scale), (int) (MC.mouseHandler.ypos() / scale));
        return lines == null ? "" : String.join(" | ", lines.stream().map(Component::getString).toList());
    }

    private static void funds(String what, String expected) {
        waitFor(what, () -> MC.screen instanceof TradeScreen && table().funds() != null && label().equals(expected));
        s.act(what, () -> s.same(what, label(), expected));
    }

    private static void sell(int slot, int times) {
        for (int i = 0; i < times; i++) ClientTests.step(slot);
    }

    private static void most(int slot) {
        ClientTests.offerAll(slot);
    }

    private static void trade(String what) {
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree(what);
    }

    /** The second click only counts once nobody can mistake it for a double click. */
    private static void think() {
        waitFor("the question", () -> button().getMessage().getString().equals(Component.translatable("tradescope.screen.trade.sure").getString()) && (int) Mods.get(MC.screen, "askedTicks") > 8);
    }

    private static void sunrise() {
        onServer("sunrise", player -> {
            TradeDay day = TradeDay.of(player.server);
            Mods.set(day, TradeDay.class, "awake", 12_000.0);
            Mods.set(day, TradeDay.class, "lastTime", 24_000L * 31 - 1);
            Mods.set(day, TradeDay.class, "lastTick", player.server.getTickCount() - 1);
            player.server.overworld().setDayTime(24_000L * 31);
            TradeDay.tick(player.server);
        });
    }

    // ---------------------------------------------------------------- the trade window

    static void script(Script script) {
        s = script;
        asked();
        tooMuch();
        pieces();
        empty();
        towns();
        found();
        visitor();
        inGame();
        widths();
        pictures();
        close();
        onServer("off", FundsClientTests::off);
    }

    private static void asked() {
        farmer(5);
        funds("all funds", "Funds 64/64");
        s.act("hint", () -> s.same("hint", hint(MONEY), "12 emeralds | Emeralds and blocks, including the hotbar. | This trader can still pay you 64 of 64 today. Shared by all Farmers in this village."));
        sell(WHEAT, 4);
        trade("4 wheat");
        funds("4 less", "Funds 60/64");
        sell(DIAMOND, 1);
        s.act("short", () -> {
            s.same("what the player really gets", table().plan().balance() + " of " + table().plan().worth(), "60 of 61");
            s.check("the button works", button().active && button().getMessage().getString().equals("Trade"));
            s.same("the question before the click", hint(TRADE), "This trader only has 60 left, but it's worth 61. | Sell it for 60 anyway? | Or add goods, or take something off the table.");
        });
        ClientTests.still();
        clickAt(TRADE, 0);
        s.act("asked", () -> { s.same("the button asks", button().getMessage().getString(), "Sure?"); s.same("nothing is sold yet", MC.player.getInventory().getItem(DIAMOND).getCount(), 5); });
        // The mouse leaves the button: that was a no.
        at(AWAY);
        s.pause(2);
        s.act("not asked any more", () -> s.same("the button", button().getMessage().getString(), "Trade"));
        // A new day between both clicks: the question was about another amount.
        ClientTests.still();
        clickAt(TRADE, 0);
        think();
        s.act("asked again", () -> s.same("the button asks", button().getMessage().getString(), "Sure?"));
        sunrise();
        funds("a new day in the open window", "Funds 64/64");
        s.act("nothing to ask", () -> { s.same("the button", button().getMessage().getString(), "Trade"); s.same("61 of 61", table().plan().balance() + "", "61"); });
        paid(4, 0);
        funds("money from somewhere else", "Funds 60/64");
        ClientTests.still();
        clickAt(TRADE, 0);
        think();
        trade("sold for 60");
        funds("nothing left", "No funds");
        s.act("sold", () -> { s.same("60 emeralds", MC.player.getInventory().countItem(Items.EMERALD), 12 + 4 + 60); s.same("one diamond", MC.player.getInventory().getItem(DIAMOND).getCount(), 4); });
        // Nobody asks if there is enough.
        farmer(5);
        sell(WHEAT, 1);
        trade("one click is enough");
        funds("sold at once", "Funds 63/64");
    }

    private static void tooMuch() {
        farmer(3);
        paid(14, 0);
        funds("the example", "Funds 18/32");
        most(WHEAT);
        s.act("shift", () -> { s.same("only what the funds pays", table().given().getFirst().count(), 18L); s.check("possible", button().active && !table().plan().isShort()); });
        most(WHEAT);
        s.act("no more", () -> s.same("and why", ((Component) Mods.get(MC.screen, "clickProblem")).getString(), "This trader can't pay for more. Choose goods first, or put a single item into \"You give\"."));
        sell(WHEAT, 4);
        s.act("22", () -> {
            s.same("a simple click may do more", table().given().getFirst().count(), 22L);
            s.check("the button is grey", !button().active);
            s.same("the reason", hint(TRADE), "This trader can't pay for all of that. Take back 4x Wheat and you still get 18.");
        });
        // Bread for 4, and everything fits again.
        s.act("bread", () -> {});
        for (int i = 0; i < 4; i++) clickAt(() -> ClientInput.offer(FundsTests.BREAD), 0);
        s.act("goods help", () -> s.check("possible again: " + table().plan().reason(), button().active && !table().plan().isShort()));
        clickAt(() -> ClientInput.offer(FundsTests.BREAD), 0);
        most(WHEAT);
        s.act("shift counts the goods", () -> s.same("one more", table().given().getFirst().count(), 23L));
        trade("wheat and bread");
        funds("empty", "No funds");
    }

    /** Wheat in bundles of 20 for 1, and 10 wheat with a diamond for 20. 18 of 32 are left. */
    private static void bundles() {
        close();
        onServer("a farmer who wants bundles", player -> {
            on(player);
            things(player);
            for (int slot = 9; slot < 16; slot++) player.getInventory().setItem(slot, new ItemStack(Items.WHEAT, 64));
            player.getInventory().setItem(17, new ItemStack(Items.DIAMOND, 5));
            meet(player, EntityType.VILLAGER, VillagerProfession.FARMER, 3);
            merchant.getOffers().clear();
            merchant.getOffers().add(new MerchantOffer(new ItemCost(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 1000, 2, 0));
            merchant.getOffers().add(new MerchantOffer(new ItemCost(Items.WHEAT, 10), java.util.Optional.of(new ItemCost(Items.DIAMOND)), new ItemStack(Items.EMERALD, 20), 1000, 2, 0));
        });
        talk();
        paid(14, 0);
    }

    /** 440 wheat, 80 too many. */
    private static void tooManyBundles() {
        bundles();
        for (int i = 0; i < 22; i++) clickAt(() -> ClientInput.offer(0), 0);
        s.act("22 bundles", () -> s.same("on the table", table().given().getFirst().count(), 440L));
    }

    /** What to take back is said in pieces, nobody counts bundles. */
    private static void pieces() {
        tooManyBundles();
        s.act("18 left", () -> s.same("funds", label(), "Funds 18/32"));
        s.act("pieces", () -> s.same("bundles of 20", hint(TRADE), "This trader can't pay for all of that. Take back 80x Wheat and you still get 18."));
        for (int i = 0; i < 4; i++) clickAt(() -> given(0), 0);
        s.act("taken back", () -> { s.same("80 less", table().given().getFirst().count(), 360L); s.check("and it is possible", button().active && !table().plan().isShort()); });
        bundles();
        for (int i = 0; i < 2; i++) clickAt(() -> ClientInput.offer(1), 0);
        s.act("two costs", () -> s.same("the first one is enough", hint(TRADE), "This trader can't pay for all of that. Take back 10x Wheat and you still get 18."));
        for (int count : new int[] {4, 5}) {
            smith(2);
            onServer("nether stars", player -> player.getInventory().setItem(17, new ItemStack(Items.NETHER_STAR, 5)));
            waitFor("its value", () -> MC.player.getInventory().getItem(17).getCount() == 5 && com.drehverschluss.tradescope.client.ClientFound.of(((TradeScreen) MC.screen).getMenu()).stacks().stream().anyMatch(stack -> stack.is(Items.NETHER_STAR)));
            sell(17, count);
            s.act("found items", () -> s.same(count + " for 10 each", hint(TRADE), "This trader can't pay for all of that. Take back " + (count == 4 ? "Nether Star" : "2x Nether Star") + " and you still get 24."));
        }
    }

    private static void empty() {
        farmer(1);
        paid(16, 0);
        funds("empty", "No funds");
        s.act("hint", () -> s.same("hint", hint(MONEY), "12 emeralds | Emeralds and blocks, including the hotbar. | This trader has no money left for you. | You can still trade for goods. There is new money after sunrise. | More experienced traders carry more money."));
        sell(WHEAT, 5);
        s.act("grey", () -> {
            s.same("nothing", table().plan().balance() + " of " + table().plan().worth(), "0 of 5");
            s.check("the button is grey", !button().active);
            s.same("the reason", hint(TRADE), "This trader has no money left for you. | You can still trade for goods. There is new money after sunrise.");
        });
        for (int i = 0; i < 5; i++) clickAt(() -> ClientInput.offer(FundsTests.BREAD), 0);
        s.act("goods", () -> s.check("goods for goods", button().active));
        trade("wheat for bread");
        s.act("same money", () -> s.same("emeralds", MC.player.getInventory().countItem(Items.EMERALD), 12));
        onServer("never", player -> ServerConfig.FUNDS_BY_LEVEL.set(List.of(0, 0, 0, 0, 0)));
        waitFor("one that never pays", () -> table().funds().isNone());
        s.act("hint", () -> s.check("and says so: " + hint(MONEY), hint(MONEY).endsWith("This trader never pays money. | You can trade your items for goods.")));
        onServer("usual", player -> ServerConfig.FUNDS_BY_LEVEL.set(List.of(16, 24, 32, 48, 64)));
        waitFor("empty again", () -> !table().funds().isNone());
    }

    private static void towns() {
        farmer(5);
        paid(0, 2);
        s.act("third", () -> {
            s.same("still full", label(), "Funds 64/64");
            s.check("the hint comes before the first money: " + hint(MONEY), hint(MONEY).endsWith("This is your third village with Farmers today. Farmers in other villages won't pay you today."));
        });
        sell(WHEAT, 1);
        s.act("at the button", () -> s.same("the button says it as well", hint(TRADE), "This is your third village with Farmers today. Farmers in other villages won't pay you today."));
        trade("the third village");
        sell(WHEAT, 1);
        s.act("used", () -> s.check("only once: " + hint(TRADE), hint(TRADE).isEmpty() && hint(MONEY).contains("third village")));
        farmer(5);
        paid(0, 3);
        funds("the fourth one", "No funds");
        s.act("hint", () -> s.check("why: " + hint(MONEY), hint(MONEY).endsWith("Farmers have paid you money in 3 villages today. | Here you can trade for goods. There is money again after sunrise.")));
        sell(WHEAT, 1);
        s.act("the button", () -> s.check("grey, with the same reason", !button().active && hint(TRADE).startsWith("Farmers have paid you money in 3 villages today.")));
        for (int i = 0; i < 1; i++) clickAt(() -> ClientInput.offer(FundsTests.BREAD), 0);
        s.act("goods", () -> s.check("goods for goods", button().active));
    }

    private static void smith(int level) {
        close();
        onServer("a weaponsmith", player -> { on(player); things(player); meet(player, EntityType.VILLAGER, VillagerProfession.WEAPONSMITH, level); });
        talk();
        waitFor("values", () -> !table().foundPicture().isEmpty());
    }

    private static void found() {
        for (int level : new int[] {2, 5}) {
            smith(level);
            sell(MACE, 1);
            s.act("too valuable", () -> {
                String most = level == 2 ? "24" : "64";
                s.same("short", table().plan().balance() + " of " + table().plan().worth(), most + " of 70");
                s.same("the merchant never has that much", hint(TRADE), "This trader only has " + most + " left, but it's worth 70. | Sell it for " + most + " anyway? | This trader never carries that much." + (level == 2 ? " A more experienced trader pays more." : "") + " | Or add goods, or take something off the table.");
            });
            ClientTests.still();
            clickAt(TRADE, 0);
            think();
            s.act("one question for both reasons", () -> { s.same("the button", button().getMessage().getString(), "Sure?"); s.check("special as well: " + hint(TRADE), hint(TRADE).contains("never carries that much") && hint(TRADE).contains("Click again to really sell it") && hint(TRADE).contains("Old Friend")); });
            if (level == 2) shot("funds_two_reasons");
            trade("sold after one question");
            s.act("sold", () -> s.check("sold", MC.player.getInventory().getItem(MACE).isEmpty()));
        }
        smith(5);
        most(MACE);
        s.act("shift", () -> s.check("a single piece goes on the table, and the button asks before it is sold for less", !table().isEmpty() && table().plan().isShort()));
    }

    private static void visitor() {
        close();
        onServer("wandering trader", player -> { on(player); things(player); meet(player, EntityType.WANDERING_TRADER, null, 0); });
        s.pause(5);
        onServer("only our offers", player -> { merchant.getOffers().clear(); merchant.getOffers().addAll(FundsTests.goods()); });
        talk();
        funds("a visitor", "Funds 32/32");
        s.act("hint", () -> s.check("for the whole stay: " + hint(MONEY), hint(MONEY).endsWith("This trader can still pay you 32 of 32.")));
        most(WHEAT);
        trade("32 wheat");
        funds("empty", "No funds");
        s.act("hint", () -> s.check("it is never full again: " + hint(MONEY), hint(MONEY).endsWith("This trader has no money left for you. | You can still trade for goods. There won't be any more from this trader.")));
    }

    private static void inGame() {
        close();
        s.act("own window off", () -> ClientServices.CLIENT.setScreenEnabled(false));
        onServer("farmer", player -> { on(player); things(player); meet(player, EntityType.VILLAGER, VillagerProfession.FARMER, 1); });
        talk();
        s.act("offers", () -> s.same("so many times", ((MerchantScreen) MC.screen).getMenu().getOffers().get(FundsTests.WHEAT).getMaxUses() + " " + ((MerchantScreen) MC.screen).getMenu().getOffers().get(FundsTests.DIAMOND).isOutOfStock(), "16 true"));
        clickAt(() -> new int[] {30, 27}, 0);
        s.act("take all", () -> MC.gameMode.handleInventoryMouseClick(MC.player.containerMenu.containerId, 2, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, MC.player));
        s.pause(10);
        agree("the window of the game");
        s.act("money", () -> s.same("16 and nothing more", MC.player.getInventory().countItem(Items.EMERALD), 12 + 16));
        // The client works out by itself that it is used up, the reason comes a moment later. Every item has lore, an empty one.
        waitFor("used up", () -> !((MerchantScreen) MC.screen).getMenu().getOffers().get(FundsTests.WHEAT).getResult().getOrDefault(net.minecraft.core.component.DataComponents.LORE, net.minecraft.world.item.component.ItemLore.EMPTY).lines().isEmpty());
        s.act("reason", () -> {
            List<String> lines = ((MerchantScreen) MC.screen).getMenu().getOffers().get(FundsTests.WHEAT).getResult().getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(MC.level), MC.player, net.minecraft.world.item.TooltipFlag.NORMAL).stream().map(Component::getString).toList();
            s.check("and why: " + lines + ", " + server(player -> com.drehverschluss.tradescope.limit.MerchantFunds.of(player, merchant)), lines.contains("No money left for you. There is new money after sunrise."));
        });
        at(() -> new int[] {75, 27});
        shot("funds_window_of_the_game");
        sunrise();
        waitFor("a new day in the window of the game", () -> !((MerchantScreen) MC.screen).getMenu().getOffers().get(FundsTests.WHEAT).isOutOfStock());
        close();
        s.act("own window on", () -> ClientServices.CLIENT.setScreenEnabled(true));
    }

    /** Every number has room, in both languages. */
    private static void widths() {
        farmer(5);
        Language[] before = new Language[1];
        for (String language : List.of("en_us", "de_de")) s.act("widths " + language, () -> {
            if (before[0] == null) before[0] = Language.getInstance();
            Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false));
            Class<?> badge = Mods.type("com.drehverschluss.tradescope.client.screen.Badge");
            for (int most : new int[] {0, 1, 9, 16, 64, 100, 128, 999, 1000, 9999, 12_345, 1_000_000}) for (int paid : new int[] {0, 1, most / 2, most}) {
                Funds funds = new Funds(most * 1000L, paid * 1000L, true, Funds.Town.FINE, 3, Refill.NEVER);
                Component text = (Component) Mods.call(MC.screen, "fundsText", funds);
                int width = (int) Mods.call(badge, "width", MC.font, text);
                if (width > 47) s.check(language + ": \"" + text.getString() + "\" needs " + width, false);
                if (!(boolean) Mods.call(Mods.type("com.drehverschluss.tradescope.client.screen.TinyFont"), "canWrite", text.getString())) s.check(language + ": \"" + text.getString() + "\" cannot be written", false);
            }
            s.same("the usual one with both numbers", ((Component) Mods.call(MC.screen, "fundsText", new Funds(64_000, 4000, true, Funds.Town.FINE, 3, Refill.NEVER))).getString(), language.equals("de_de") ? "Kasse 60/64" : "Funds 60/64");
            s.same("three digits", ((Component) Mods.call(MC.screen, "fundsText", new Funds(128_000, 0, true, Funds.Town.FINE, 3, Refill.NEVER))).getString(), language.equals("de_de") ? "Kasse 128" : "Funds 128");
            s.check("the words of the button and the settlement have room", MC.font.width(Component.translatable("tradescope.screen.trade.sure")) <= 43);
        });
        s.act("usual language", () -> Language.inject(before[0]));
    }

    private static void pictures() {
        Language[] before = new Language[1];
        boolean[] hotbar = new boolean[1];
        s.act("small", () -> { before[0] = Language.getInstance(); hotbar[0] = ClientConfig.HOTBAR_SHOWN.get(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(20);
        for (String style : List.of("vanilla", "ashen", "hudscope")) for (String language : List.of("de_de", "en_us")) {
            String name = style + "_" + language;
            style(style);
            s.act("language", () -> { ClientConfig.HOTBAR_SHOWN.set(language.equals("de_de")); Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)); });
            picture("normal_" + name, 5, 4, 0, () -> sell(WHEAT, 6), MONEY);
            picture("short_" + name, 5, 4, 0, () -> { sell(DIAMOND, 1); clickAt(TRADE, 0); }, TRADE);
            picture("too_much_" + name, 3, 14, 0, () -> { most(WHEAT); sell(WHEAT, 4); }, TRADE);
            tooManyBundles();
            at(TRADE);
            shot("funds_bundles_" + name);
            picture("empty_" + name, 1, 16, 0, () -> sell(WHEAT, 5), TRADE);
            picture("third_" + name, 5, 0, 2, () -> sell(WHEAT, 6), TRADE);
            picture("fourth_" + name, 5, 0, 3, () -> sell(WHEAT, 6), TRADE);
            smith(3);
            sell(MACE, 1);
            at(TRADE);
            shot("funds_found_" + name);
        }
        s.act("usual language", () -> { ClientConfig.HOTBAR_SHOWN.set(hotbar[0]); Language.inject(before[0]); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); });
        style("vanilla");
        s.pause(20);
    }

    private static void picture(String name, int level, int paid, int others, Runnable table, Supplier<int[]> mouse) {
        farmer(level);
        paid(paid, others);
        table.run();
        at(mouse);
        shot("funds_" + name);
    }

    // ---------------------------------------------------------------- the editor

    private static Supplier<int[]> middle(String name, int row) {
        return () -> {
            AbstractWidget button = ((AbstractWidget[]) Mods.get(MC.screen, name))[row];
            return new int[] {button.getX() + 5 - (int) Mods.get(MC.screen, "left"), button.getY() + 5 - (int) Mods.get(MC.screen, "top")};
        };
    }

    private static DraftPool pool() {
        return (DraftPool) Mods.get(MC.screen, "pool");
    }

    private static int rows() {
        return ((List<?>) Mods.call(MC.screen, "values")).size();
    }

    static void editor(Script script) {
        s = script;
        EditorClientTests.trade(1, "farmer", EditorClientTests.FARMER);
        EditorClientTests.edit();
        clickAt(middle("levels", 0), 0);
        int[] before = new int[1];
        s.act("without funds", () -> { before[0] = rows(); s.check("no funds", !EditorClientTests.draft().hasFunds()); });
        onServer("funds", FundsClientTests::on);
        EditorClientTests.trade(1, "farmer", EditorClientTests.FARMER);
        EditorClientTests.edit();
        clickAt(middle("levels", 0), 0);
        s.act("a row more", () -> { s.same("one more", rows(), before[0] + 1); s.check("automatic: 16", EditorClientTests.draft().funds(pool()) == 16 && EditorClientTests.draft().isUsualFunds(pool())); });
        s.pause(1);
        clickAt(() -> middle("plus", rows() - 1).get(), 0);
        s.act("set", () -> s.check("one more is a number of its own", EditorClientTests.draft().funds(pool()) == 17 && !EditorClientTests.draft().isUsualFunds(pool()) && EditorClientTests.draft().isChanged(pool()) && !pool().isChanged()));
        clickAt(() -> new int[] {178, middle("plus", rows() - 1).get()[1]}, 0);
        s.act("type", () -> { type("5"); key(GLFW.GLFW_KEY_ENTER); });
        s.pause(2);
        s.act("typed", () -> s.same("typed in", EditorClientTests.draft().funds(pool()), 5));
        clickAt(EditorClientTests.SAVE, 0);
        waitFor("saved", () -> EditorClientTests.saveButton().startsWith("saved") || !EditorClientTests.dialogs().isEmpty());
        s.act("file", () -> s.check("in the file: " + server(player -> Files.all().toString()), server(player -> Files.all().toString()).replace(" ", "").contains("\"funds\":[5]")));
        s.act("answer", () -> { while (!EditorClientTests.dialogs().isEmpty()) Mods.call(EditorClientTests.dialogs().getFirst(), "dismiss"); });
        s.pause(3);
        clickAt(() -> new int[] {178, middle("plus", rows() - 1).get()[1]}, 0);
        s.act("empty", () -> { key(GLFW.GLFW_KEY_BACKSPACE); key(GLFW.GLFW_KEY_ENTER); });
        s.pause(2);
        s.act("automatic again", () -> s.check("left empty it is automatic again", EditorClientTests.draft().isUsualFunds(pool()) && EditorClientTests.draft().funds(pool()) == 16));
        clickAt(EditorClientTests.BACK, 0);
        s.act("discard", () -> { while (MC.screen instanceof EditorScreen && !EditorClientTests.dialogs().isEmpty()) Mods.call(MC.screen, "close"); });
        waitFor("trade window", () -> MC.screen instanceof TradeScreen);
        funds("the window knows it", "Funds 5/5");
        editorPictures();
        onServer("off", FundsClientTests::off);
    }

    /** A level with groups and a limit, and everything drawn on its own: the most numbers a page can have. */
    private static final String MUCH = """
        { 'trader': 'minecraft:farmer', 'funds': [20], 'levels': { '1': { 'pick_sells': 2, 'pick_buys': 1, 'max_offers': 3, 'sells': [ { 'item': 'minecraft:bread', 'count': 6, 'price': 1 } ],
          'buys': [ { 'item': 'minecraft:wheat', 'count': 20, 'price': 1 } ], 'groups': { 'finds': { 'sells': [ { 'item': 'minecraft:cake', 'price': 3 } ] } } } } }""";

    private static void editorPictures() {
        Language[] before = new Language[1];
        s.act("small", () -> { before[0] = Language.getInstance(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(20);
        for (String style : List.of("vanilla", "ashen", "hudscope")) for (String language : List.of("de_de", "en_us")) for (boolean much : new boolean[] {false, true}) {
            style(style);
            s.act("language", () -> Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)));
            onServer("funds", FundsClientTests::on);
            EditorClientTests.trade(1, "farmer", much ? MUCH : EditorClientTests.FARMER);
            EditorClientTests.edit();
            clickAt(middle("levels", 0), 0);
            s.act("rows", () -> {
                AbstractWidget last = ((AbstractWidget[]) Mods.get(MC.screen, "minus"))[rows() - 1], restore = (AbstractWidget) Mods.get(MC.screen, "restore");
                s.check(style + " " + language + ": the last number ends above the button", last.getY() + last.getHeight() <= restore.getY());
                s.check(style + " " + language + ": the name has room", MC.font.width(Component.translatable("tradescope.editor.funds")) <= 39);
            });
            at(() -> new int[] {130, middle("plus", rows() - 1).get()[1]});
            shot("funds_editor_hint_" + (much ? "much_" : "") + style + "_" + language);
            at(() -> new int[] {150, 3});
            shot("funds_editor_" + (much ? "much_" : "") + style + "_" + language);
        }
        s.act("usual language", () -> { Language.inject(before[0]); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); });
        style("vanilla");
        s.pause(20);
    }
}
