package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.slot;
import static com.drehverschluss.tradescope.test.ClientTests.at;
import static com.drehverschluss.tradescope.test.ClientTests.clickAt;
import static com.drehverschluss.tradescope.test.ClientTests.ghosts;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;

import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trader.OfferMark;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** Coins beyond the usual price: the cleric, prices between whole emeralds, sales, found items, the editor, and the window of the game. */
final class CoinMoreClientTests {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Supplier<int[]> AWAY = () -> new int[] {150, 118}, TRADE = () -> new int[] {229, 80};
    /** The offers of the cleric, in this order. The one of Tradescope for emeralds is the last. */
    private static final int FLESH = 0, REDSTONE = 1, LAPIS = 2, BOTTLES = 3, PEARL = 4, EMERALDS = 5;
    private static final String FILE = """
        {"trader": "minecraft:cleric", "mode": "add", "levels": {"4": {"sells": [{"id": "bottles", "item": "minecraft:experience_bottle", "count": 4, "price": 1.3}], "buys": [{"id": "pearl", "item": "minecraft:ender_pearl", "count": 3, "price": 0.7}]}}}""";
    private static Script s;
    private static Villager villager;

    private CoinMoreClientTests() {}

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    private static void close() {
        s.step("close", () -> {
            ClientInput.hold();
            for (int i = 0; i < 8 && MC.screen != null; i++) { // a question that is still open keeps the editor open, never wait for it forever
                if (MC.screen instanceof EditorScreen) ((java.util.Collection<?>) Mods.get(MC.screen, "dialogs")).clear();
                MC.screen.onClose();
            }
        }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
    }

    private static void things(ServerPlayer player) {
        player.getInventory().clearContent();
        player.getInventory().setItem(9, new ItemStack(Items.EMERALD, 40));
        player.getInventory().setItem(10, new ItemStack(Items.EMERALD_BLOCK, 3));
        player.getInventory().setItem(11, new ItemStack(Items.ENDER_PEARL, 16));
        player.getInventory().setItem(12, new ItemStack(Items.ROTTEN_FLESH, 64));
        player.getInventory().setItem(13, new ItemStack(Items.TRIDENT));
        player.getInventory().setItem(14, new ItemStack(Items.MACE));
        player.getInventory().setItem(15, new ItemStack(Items.ELYTRA));
        CoinTests.purse(player, 4321);
    }

    /** Everything is on, and the first price of the redstone is on sale. */
    private static void prepare(ServerPlayer player) {
        CoinTests.on(player.server);
        ServerConfig.PRESET.set(ServerConfig.Preset.RPG);
        for (var one : List.of(ServerConfig.DAILY_LIMIT, ServerConfig.STEADY_PRICES, ServerConfig.DISCOUNT_LIMIT, ServerConfig.FUNDS)) one.set(ServerConfig.Extra.ON);
        com.drehverschluss.tradescope.limit.PriceRules.update();
        FoundTests.on(player.server, "{'values': {'minecraft:trident': 0.77, 'minecraft:mace': 3.45, 'minecraft:elytra': 27.5}, 'buyers': {'minecraft:cleric': ['#minecraft:enchantable/trident', '#minecraft:enchantable/mace', '#minecraft:enchantable/equippable']}}");
        for (var one : List.of(ServerConfig.SALES, ServerConfig.REGULAR_SALES, ServerConfig.DEMAND)) one.set(ServerConfig.Extra.AUTOMATIC); // the line above turns them off
        ServerConfig.SALE_CHANCE.set(0.0);
        ServerConfig.SALE_GOODS.set(100);
        Files.use(player.server, "cleric", FILE);
        things(player);
        player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
        villager = EntityType.VILLAGER.create(player.serverLevel());
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.CLERIC).setLevel(4));
        MerchantOffer bottles = Deals.offer(Items.EMERALD, 2, new ItemStack(Items.EXPERIENCE_BOTTLE, 4));
        ((OfferMark.Holder) bottles).tradescope$mark(new OfferMark("bottles", false, "4", new Fraction(13, 10)));
        villager.setOffers(Deals.of(Deals.offer(Items.ROTTEN_FLESH, 32, new ItemStack(Items.EMERALD)), Deals.offer(Items.EMERALD, 1, new ItemStack(Items.REDSTONE, 2)), Deals.offer(Items.EMERALD, 1, new ItemStack(Items.LAPIS_LAZULI)), bottles));
        var added = new net.minecraft.world.item.trading.MerchantOffers();
        added.addAll(villager.getOffers());
        Mods.call(villager, "tradescope$updateTrades");
        villager.getOffers().stream().filter(offer -> OfferMark.of(offer) != null && OfferMark.of(offer).entry().equals("pearl")).findFirst().ifPresent(added::add);
        villager.setOffers(added);
        com.drehverschluss.tradescope.trader.TraderFiles.apply(player.server);
        villager.setNoAi(true);
        villager.setVillagerXp(180);
        villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
        player.serverLevel().addFreshEntity(villager);
        villager.getOffers();
    }

    private static void meet() {
        close();
        onServer("a cleric", CoinMoreClientTests::prepare);
        onServer("open", player -> player.interactOn(villager, InteractionHand.MAIN_HAND));
        waitFor("window", () -> ClientTests.ready() || MC.screen instanceof MerchantScreen);
        s.pause(5);
    }

    private static String onTable() {
        return table().lines().stream().map(line -> line.pieces() + "x" + line.offer()).toList() + " " + table().plan().balance() + " " + table().plan().reason();
    }

    @SuppressWarnings("unchecked")
    private static String offerHint(int offer) {
        return String.join(" | ", ((List<Component>) Mods.call(Mods.type("com.drehverschluss.tradescope.client.screen.Hints"), "offer", table(), table().one(offer, null), java.util.Set.of())).stream().map(Component::getString).toList());
    }

    private static void language(String language) {
        s.act("language", () -> Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)));
    }

    private static void shotAt(String name, Supplier<int[]> place) {
        at(place);
        s.pause(3);
        shot(name);
    }

    // ---------------------------------------------------------------- tests

    static void script(Script script) {
        s = script;
        cleric();
        editor();
        game();
        end();
    }

    private static void end() {
        close();
        onServer("off", player -> {
            Files.delete();
            FoundTests.off();
            LimitTests.off(null);
            CoinTests.off(player.server);
            com.drehverschluss.tradescope.trader.TraderFiles.apply(player.server);
        });
    }

    private static void cleric() {
        meet();
        s.act("offers", () -> s.same("everything is there", table().offers().size(), 6));
        clickAt(() -> slot(9), 0);
        s.act("emeralds", () -> s.same("a click on emeralds sells one", onTable(), "[1x" + EMERALDS + "] 1/2 OK"));
        s.act("shift", () -> ClientInput.hold(GLFW.GLFW_KEY_LEFT_SHIFT));
        clickAt(() -> slot(9), 0);
        s.act("no shift", () -> ClientInput.hold());
        s.act("all", () -> s.same("16 a day", onTable(), "[16x" + EMERALDS + "] 8 OK"));
        clickAt(TRADE, 0);
        waitFor("80 bronze", () -> ClientTests.ready() && table().isEmpty() && table().wallet().money() == 4401);
        ClientTests.agree("sold 16 emeralds");
        s.act("used up", () -> s.same("nothing more today", table().available(EMERALDS) + " " + table().one(EMERALDS, null).reason(), "0 SOLD_OUT"));
        clickAt(() -> slot(11), 0);
        s.act("pearls", () -> s.same("7 bronze for 3", onTable(), "[3x" + PEARL + "] 7/10 OK"));
        clickAt(() -> slot(11), 1);
        s.act("one more", () -> s.same("half of the rest", onTable(), "[10x" + PEARL + "] 23/10 OK"));
        s.act("bottles", () -> { table().clear(); table().put(table().pieces(BOTTLES, null, 4)); });
        s.act("13 bronze", () -> s.same("the exact price", onTable(), "[4x" + BOTTLES + "] -13/10 OK"));
        s.act("one", () -> { table().clear(); table().put(table().pieces(BOTTLES, null, 1)); });
        s.act("4 bronze", () -> s.same("rounded once", onTable(), "[1x" + BOTTLES + "] -2/5 OK"));
        s.act("hint", () -> s.check("in coins: " + offerHint(BOTTLES), offerHint(BOTTLES).contains("1 piece costs 4 Bronze.")));
        clickAt(TRADE, 0);
        waitFor("bought", () -> ClientTests.ready() && table().isEmpty() && table().wallet().money() == 4397);
        clickAt(() -> slot(13), 0);
        clickAt(TRADE, 0);
        waitFor("7 bronze for the trident", () -> ClientTests.ready() && table().isEmpty() && table().wallet().money() == 4404);
        ClientTests.agree("sold a found item");
    }

    private static Supplier<int[]> emeraldRow() {
        return () -> EditorClientTests.row((int) IntStream.range(0, 40).filter(i -> { List<?> rows = (List<?>) Mods.call(Mods.get(MC.screen, "list"), "rows"); return i < rows.size() && Mods.call(rows.get(i), "entry") instanceof DraftEntry entry && entry.stack().is(Items.EMERALD); }).findFirst().orElseThrow()).get();
    }

    private static DraftEntry selected() {
        return (DraftEntry) Mods.get(MC.screen, "selected");
    }

    private static void edit(boolean own) {
        close();
        onServer("creative", player -> {
            player.setGameMode(GameType.CREATIVE);
            if (!own) {
                Files.delete();
                com.drehverschluss.tradescope.trader.TraderFiles.apply(player.server);
            }
        });
        onServer("open", player -> player.interactOn(villager, InteractionHand.MAIN_HAND));
        waitFor("window", ClientTests::ready);
        s.pause(5);
        EditorClientTests.use(s);
        EditorClientTests.edit();
        clickAt(EditorClientTests.level(1), 0); // it opens on the level of the trader
        s.pause(3);
    }

    private static void editor() {
        onServer("three numbers", player -> ServerConfig.DAILY_LIMIT.set(ServerConfig.Extra.OFF));
        edit(false);
        clickAt(emeraldRow(), 0);
        waitFor("emeralds", () -> selected() != null && selected().stack().is(Items.EMERALD));
        s.act("price", () -> s.same("as it is", "" + selected().money(), "1/2"));
        clickAt(EditorClientTests.plus(1), 0);
        s.act("price", () -> s.same("one bronze more", "" + selected().money(), "3/5"));
        EditorClientTests.type(1, "25", GLFW.GLFW_KEY_ENTER);
        s.act("price", () -> s.same("typed in bronze", "" + selected().money(), "5/2"));
        EditorClientTests.type(1, "0", GLFW.GLFW_KEY_ENTER);
        s.act("price", () -> s.same("not for nothing", "" + selected().money(), "1/10"));
        EditorClientTests.type(1, "10", GLFW.GLFW_KEY_ENTER);
        s.act("price", () -> s.same("10 bronze", "" + selected().money(), "1"));
        clickAt(EditorClientTests.SAVE, 0);
        waitFor("saved", () -> (boolean) server(player -> com.drehverschluss.tradescope.trader.TraderFiles.file(net.minecraft.resources.ResourceLocation.parse("minecraft:cleric")) != null && Files.all().toString().contains("tradescope:emeralds")));
        s.pause(10);
        s.act("file", () -> s.check("10 bronze stand there as 1", Files.all().toString().replaceAll("\\s", "").contains("\"item\":\"minecraft:emerald\",\"price\":1,")));
        close();
        onServer("survival", player -> { player.setGameMode(GameType.SURVIVAL); Files.delete(); com.drehverschluss.tradescope.trader.TraderFiles.apply(player.server); });
    }

    private static void game() {
        close();
        s.act("own window off", () -> ClientConfig.SCREEN_ENABLED.set(false));
        meet();
        s.act("offers", () -> {
            var offers = ((MerchantScreen) MC.screen).getMenu().getOffers();
            s.same("silver instead of emeralds", offers.get(FLESH).getResult() + ", " + offers.get(REDSTONE).getCostA() + ", " + offers.get(BOTTLES).getCostA(), "1 tradescope:silver_coin, 1 tradescope:silver_coin, 2 tradescope:silver_coin");
        });
        onServer("silver", player -> player.getInventory().setItem(20, new ItemStack(CoinTests.coin(Coins.SILVER), 9)));
        s.pause(10);
        clickAt(() -> new int[] {30, 47}, 0); // the redstone
        s.pause(10);
        s.act("redstone", () -> s.check("there is a result: " + MC.player.containerMenu.getSlot(2).getItem(), MC.player.containerMenu.getSlot(2).getItem().is(Items.REDSTONE)));
        s.act("take all", () -> MC.gameMode.handleInventoryMouseClick(MC.player.containerMenu.containerId, 2, 0, ClickType.QUICK_MOVE, MC.player));
        s.pause(10);
        ClientTests.agree("the window of the game");
        s.act("money", () -> s.same("9 silver for 18 redstone", MC.player.getInventory().countItem(Items.REDSTONE) + " " + (MC.player.getInventory().countItem(CoinTests.coin(Coins.SILVER)) + MC.player.containerMenu.getSlot(0).getItem().getCount()) + " " + MC.player.getInventory().countItem(Items.EMERALD), "18 0 40"));
        close();
        s.act("own window on", () -> ClientConfig.SCREEN_ENABLED.set(true));
    }

    // ---------------------------------------------------------------- pictures

    static void pictures(Script script, String style) {
        s = script;
        Language[] before = new Language[1];
        s.act("small", () -> { before[0] = Language.getInstance(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(30);
        ClientTests.style(style);
        for (String language : List.of("en_us", "de_de")) {
            language(language);
            String name = "more_" + style + "_" + language + "_";
            meet();
            onServer("a sale for everybody", player -> {
                com.drehverschluss.tradescope.limit.TradeDay.of(player.server);
                player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack().withSuppressedOutput().withPosition(villager.position()), "tradescope sale start all 30 5");
                com.drehverschluss.tradescope.trader.OfferLocks.refreshOpenMenus(player.server);
            });
            s.pause(15);
            shotAt(name + "sale", AWAY);
            shotAt(name + "sale_hint", () -> new int[] {60, ClientInput.offer(REDSTONE)[1]});
            clickAt(() -> slot(9), 0);
            clickAt(() -> slot(13), 0);
            s.act("bottles", () -> table().put(table().pieces(BOTTLES, null, 1)));
            shotAt(name + "mixed", () -> slot(14));
            shotAt(name + "found", () -> { int[] row = ClientInput.offer(TradeTable.FOUND); return new int[] {60, row[1]}; });
            edit(false);
            shotAt(name + "editor_level", AWAY);
            clickAt(emeraldRow(), 0);
            shotAt(name + "editor_emerald", () -> new int[] {130, 72});
            close();
            s.act("own window off", () -> ClientConfig.SCREEN_ENABLED.set(false));
            meet();
            shotAt(name + "game", () -> new int[] {75, 27});
            close();
            s.act("own window on", () -> ClientConfig.SCREEN_ENABLED.set(true));
            onServer("survival", player -> player.setGameMode(GameType.SURVIVAL));
        }
        s.act("usual language", () -> { Language.inject(before[0]); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); });
        ClientTests.style("vanilla");
        end();
    }
}
