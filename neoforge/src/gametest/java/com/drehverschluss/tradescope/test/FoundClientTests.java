package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.agree;
import static com.drehverschluss.tradescope.test.ClientTests.at;
import static com.drehverschluss.tradescope.test.ClientTests.clickAt;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** Found items in the real window: the row, the values, what a click does, and that nothing is sold by mistake. */
final class FoundClientTests {
    /** Things nobody sells, whatever mods there are, or they would be worth less. A name makes an item special here, and a line of text is a gem. */
    private static final String RULES = "{'values': {'minecraft:mace': 1.5, 'minecraft:dragon_head': 0.4, 'minecraft:dragon_egg': 12, 'minecraft:diamond_axe': 0.45, 'minecraft:heavy_core': 7},"
        + "'buyers': {'minecraft:weaponsmith': ['#tradescope:found/weapons', '#tradescope_tests:cores']}, 'ask_first': ['minecraft:custom_name'], 'gems': ['minecraft:lore']}";
    private static final Supplier<int[]> TRADE = () -> new int[] {229, 80}, AWAY = () -> new int[] {150, 118}, ROW = () -> new int[] {60, offer(TradeTable.FOUND)[1]};
    private static Script s;
    private static Villager villager; // on the server

    private FoundClientTests() {}

    static void script(Script script) {
        s = script;
        s.act("english numbers", () -> s.same("language", MC.getLanguageManager().getSelected(), "en_us"));
        row();
        selling();
        tooLittle();
        gems();
        askedFirst();
        moved();
        turnedOff();
    }

    // ---------------------------------------------------------------- helpers

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    private static AbstractWidget button() {
        return (AbstractWidget) Mods.get(MC.screen, "trade");
    }

    private static List<?> rows() {
        return (List<?>) Mods.call(Mods.get(MC.screen, "list"), "rows");
    }

    private static boolean showsFound() {
        return (boolean) Mods.call(MC.screen, "showsFound");
    }

    /** What stands at the mouse where no item is. */
    @SuppressWarnings("unchecked")
    private static String hint(int[] at) {
        double scale = MC.getWindow().getGuiScale();
        List<Component> lines = (List<Component>) Mods.call(MC.screen, "fieldHint", at[0], at[1], (int) (MC.mouseHandler.xpos() / scale), (int) (MC.mouseHandler.ypos() / scale));
        return lines == null ? "" : String.join(" | ", lines.stream().map(Component::getString).toList());
    }

    private static String onTable() {
        return table().given().stream().map(entry -> entry.count() + " " + entry.stack().getItem()).toList() + " " + table().plan().reason();
    }

    private static ItemStack with(ItemStack stack, boolean special, boolean gem) {
        if (special) stack.set(DataComponents.CUSTOM_NAME, Component.literal("Fork"));
        if (gem) stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Ruby"))));
        return stack;
    }

    private static void open(VillagerProfession job, Consumer<ServerPlayer> inventory) {
        close();
        onServer("inventory", player -> {
            FoundTests.on(player.server, RULES);
            ServerConfig.FUNDS.set(ServerConfig.Extra.OFF); // see FundsClientTests
            player.getInventory().clearContent();
            player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
            inventory.accept(player);
            villager = EntityType.VILLAGER.create(player.serverLevel());
            villager.setVillagerData(villager.getVillagerData().setProfession(job));
            villager.setOffers(Deals.all());
            villager.setVillagerXp(1);
            villager.setNoAi(true);
            villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
            player.serverLevel().addFreshEntity(villager);
        });
        onServer("open", player -> player.interactOn(villager, InteractionHand.MAIN_HAND));
        waitFor("trade window", ClientTests::ready);
        waitFor("inventory has arrived", () -> ClientTests.ghosts() == null);
        at(AWAY);
    }

    private static void close() {
        s.step("close", () -> { hold(); if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
    }

    private static void stock(ServerPlayer player) {
        var inventory = player.getInventory();
        inventory.setItem(9, new ItemStack(Items.MACE));
        inventory.setItem(10, new ItemStack(Items.DRAGON_HEAD));
        inventory.setItem(11, new ItemStack(Items.DRAGON_EGG));
        inventory.setItem(12, new ItemStack(Items.WHEAT, 40));
        inventory.setItem(13, new ItemStack(Items.IRON_BOOTS));
        inventory.setItem(14, new ItemStack(Items.EMERALD, 5));
        inventory.setItem(15, new ItemStack(Items.HEAVY_CORE, 5));
        inventory.setItem(16, new ItemStack(Items.DIAMOND_SWORD));
        inventory.setItem(17, new ItemStack(Items.DIAMOND_AXE));
        inventory.setItem(0, new ItemStack(Items.DRAGON_HEAD));
    }

    private static void trade() {
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("after the trade");
    }

    private static void money(String what, int emeralds) {
        s.act("money", () -> s.same(what, server(player -> player.getInventory().countItem(Items.EMERALD)), emeralds));
    }

    // ---------------------------------------------------------------- the row and the values

    private static void row() {
        open(VillagerProfession.FARMER, FoundClientTests::stock);
        s.act("farmer", () -> {
            s.check("no row at a farmer", rows().stream().noneMatch(row -> (int) Mods.call(row, "offer") == TradeTable.FOUND));
            s.check("and no values", table().foundPicture().isEmpty() && MC.player.getInventory().items.stream().allMatch(stack -> table().worth(stack) == null));
        });
        open(VillagerProfession.WEAPONSMITH, FoundClientTests::stock);
        s.act("row", () -> {
            List<Integer> offers = rows().stream().map(row -> (int) Mods.call(row, "offer")).toList();
            s.same("the row comes first of what the merchant wants", offers.indexOf(TradeTable.FOUND), offers.indexOf(Deals.SELL_WHEAT) - 1);
            s.check("nothing is on the table by itself", table().isEmpty());
        });
        clickAt(() -> new int[] {70, 26}, 0);
        for (String[] one : new String[][] {{"found it", "1"}, {"value each", "1"}, {"bread", "0"}}) {
            s.act("search", () -> { ((net.minecraft.client.gui.components.EditBox) Mods.get(MC.screen, "search")).setValue(one[0]); });
            s.pause(1);
            s.act("found", () -> s.same("rows of found items with \"" + one[0] + "\"", "" + rows().stream().filter(row -> (int) Mods.call(row, "offer") == TradeTable.FOUND).count(), one[1]));
        }
        s.act("search", () -> ((net.minecraft.client.gui.components.EditBox) Mods.get(MC.screen, "search")).setValue(""));
        s.act("not yet", () -> s.check("values are not shown yet", !showsFound()));
        at(ROW);
        s.act("hover", () -> {
            s.check("the mouse on the row shows the values", showsFound());
            s.same("values by slot", java.util.stream.IntStream.range(0, 36).filter(i -> table().worth(MC.player.getInventory().items.get(i)) != null)
                .mapToObj(i -> i + "=" + table().worth(MC.player.getInventory().items.get(i)).value()).toList().toString(), "[0=2/5, 9=3/2, 10=2/5, 11=12, 15=7, 16=299/1000, 17=9/20]");
        });
        shot("found_hover");
        at(AWAY);
        s.act("away", () -> s.check("the mouse away hides them", !showsFound()));
        clickAt(ROW, 0);
        at(AWAY);
        s.act("pinned", () -> s.check("a click keeps them", showsFound() && table().isEmpty()));
        shot("found_pinned");
        clickAt(ROW, 0);
        at(AWAY);
        s.act("not pinned", () -> s.check("another click hides them", !showsFound()));

        // The value stands at the item in this window, and nowhere else.
        value(11, "Trader value: 12 emeralds");
        value(9, "Trader value: 1.5 emeralds");
        value(10, "Trader value: 0.4 emeralds");
        value(16, "Trader value: 0.29 emeralds");
        value(13, null);
        value(12, null);
        at(() -> offer(9)); // three diamond swords the merchant sells
        s.act("goods", () -> s.check("no value at the goods: " + ClientTests.tooltip, ClientTests.tooltip.getFirst().contains("Diamond Sword") && ClientTests.tooltip.stream().noneMatch(line -> line.contains("Trader value"))));
        clickAt(() -> slot(11), 0);
        at(() -> given(0));
        s.act("on the table", () -> s.check("the value also stands at the item on the table: " + ClientTests.tooltip, ClientTests.tooltip.contains("Trader value: 12 emeralds")));
        close();
        s.act("own inventory", () -> MC.setScreen(new InventoryScreen(MC.player)));
        s.pause(3);
        for (int slot : new int[] {9, 10, 16}) {
            s.act("forget", () -> ClientTests.tooltip = List.of());
            at(() -> { var at = ((InventoryScreen) MC.screen).getMenu().slots.stream().filter(one -> one.container == MC.player.getInventory() && one.getContainerSlot() == slot).findFirst().orElseThrow(); return new int[] {at.x + 8, at.y + 8}; });
            s.act("tooltip", () -> s.check("no value in the own inventory: " + ClientTests.tooltip, !ClientTests.tooltip.isEmpty() && ClientTests.tooltip.stream().noneMatch(line -> line.contains("Trader value"))));
        }
    }

    private static void value(int slot, String expected) {
        s.act("forget", () -> ClientTests.tooltip = List.of());
        at(() -> slot(slot));
        s.act("tooltip", () -> s.check("slot " + slot + ", " + expected + ": " + ClientTests.tooltip, !ClientTests.tooltip.isEmpty()
            && (expected == null ? ClientTests.tooltip.stream().noneMatch(line -> line.contains("Trader value")) : ClientTests.tooltip.contains(expected))));
    }

    // ---------------------------------------------------------------- selling

    private static void selling() {
        open(VillagerProfession.WEAPONSMITH, FoundClientTests::stock);
        // Goods never take a found item by themselves, however much is missing.
        s.act("hold shift", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
        for (int offer : new int[] {Deals.BUY_CAKE, Deals.BUY_BREAD, Deals.SELL_WHEAT}) clickAt(() -> offer(offer), 0);
        s.act("release", ClientInput::hold);
        s.act("table", () -> s.check("no found item without a click: " + onTable(), table().foundUses().isEmpty() && !table().isEmpty()));
        clickAt(() -> new int[] {263, 80}, 0);

        clickAt(() -> slot(9), 0);
        clickAt(() -> slot(11), 0);
        s.act("table", () -> {
            s.same("on the table", onTable(), "[1 minecraft:mace, 1 minecraft:dragon_egg] OK");
            s.same("sum and payout", table().plan().sold() + " " + table().plan().balance(), "27/2 13");
        });
        at(() -> new int[] {150, 107});
        s.act("rounded", () -> s.check("a hint about rounding: " + hint(new int[] {150, 107}), hint(new int[] {150, 107}).contains("rounded")));
        shot("found_table");
        clickAt(() -> given(0), 0);
        s.act("taken back", () -> s.same("on the table", onTable(), "[1 minecraft:dragon_egg] OK"));
        clickAt(() -> offer(Deals.BUY_CAKE), 0);
        s.act("together", () -> s.same("found items pay for goods", table().plan().balance().toString(), "8"));
        trade();
        money("5 + 12 - 4", 13);
        s.act("cake", () -> s.same("cakes", server(player -> player.getInventory().countItem(Items.CAKE)), 1));

        // A stack: one, half, all of it.
        clickAt(() -> slot(15), 0);
        s.act("one", () -> s.same("a click", onTable(), "[1 minecraft:heavy_core] OK"));
        clickAt(() -> slot(15), 1);
        s.act("half", () -> s.same("a right click takes half of the other four", onTable(), "[3 minecraft:heavy_core] OK"));
        s.act("hold shift", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
        clickAt(() -> slot(15), 0);
        s.act("release", ClientInput::hold);
        s.act("all", () -> s.same("with shift all of it", onTable(), "[5 minecraft:heavy_core] OK"));
        trade();
        money("13 + 35", 48);

        // The offer gives a bow for a sword, the merchant also buys it as a found item: the player chooses.
        clickAt(() -> slot(16), 0);
        s.act("choose", () -> s.check("both are possible: " + onTable(), table().isEmpty()));
        clickAt(ROW, 0);
        s.act("chosen", () -> { s.same("as a found item", onTable(), "[1 minecraft:diamond_sword] FOUND_TOO_LITTLE"); s.check("the row was not pinned by this click", !(boolean) Mods.get(MC.screen, "foundPinned")); });
        clickAt(() -> new int[] {263, 80}, 0);
        clickAt(() -> slot(16), 0);
        clickAt(() -> offer(Deals.SWORD_TO_BOW), 0);
        s.act("chosen", () -> s.same("for a bow", onTable() + " " + table().foundUses().size(), "[1 minecraft:diamond_sword] OK 0"));
        clickAt(() -> new int[] {263, 80}, 0);
        clickAt(ROW, 0);
        clickAt(() -> slot(16), 0);
        s.act("pinned", () -> s.same("while the values are shown a click sells it as a found item", table().foundUses().size(), 1));
        close();
    }

    private static void tooLittle() {
        open(VillagerProfession.WEAPONSMITH, FoundClientTests::stock);
        clickAt(() -> slot(10), 0);
        clickAt(() -> slot(17), 0);
        at(TRADE);
        s.act("too little", () -> {
            s.same("0.4 + 0.45", onTable() + " " + table().plan().sold(), "[1 minecraft:dragon_head, 1 minecraft:diamond_axe] FOUND_TOO_LITTLE 17/20");
            s.check("the button is grey", !button().active);
            s.check("it says why: " + hint(TRADE.get()), hint(TRADE.get()).contains("0.85 emeralds") && hint(TRADE.get()).contains("Add more"));
            watch();
            click(0);
            s.check("a click sends nothing " + sent(), sent().isEmpty());
        });
        shot("found_too_little");
        clickAt(() -> slot(0), 0);
        s.act("enough", () -> s.check("a third one makes it an emerald: " + onTable(), table().plan().reason().ok() && table().plan().balance().toString().equals("1") && button().active));
        trade();
        money("5 + 1.25", 6);
        close();
    }

    // ---------------------------------------------------------------- nothing is sold by mistake

    private static void gems() {
        open(VillagerProfession.WEAPONSMITH, player -> { player.getInventory().setItem(9, with(new ItemStack(Items.DRAGON_EGG), false, true)); player.getInventory().setItem(10, new ItemStack(Items.DRAGON_EGG)); });
        clickAt(() -> slot(10), 0);
        at(TRADE);
        s.act("no gem", () -> s.check("no warning without a gem", Mods.get(MC.screen, "notice") == null && hint(TRADE.get()).isEmpty()));
        clickAt(() -> slot(9), 0);
        s.act("notice", () -> s.check("a notice above the window", Mods.get(MC.screen, "notice") instanceof Component text && text.getString().contains("gem")));
        shot("found_gem_notice");
        at(TRADE);
        s.act("warning", () -> s.check("a warning at the button: " + hint(TRADE.get()), hint(TRADE.get()).contains("gem") && hint(TRADE.get()).contains("Dragon Egg") && button().active));
        shot("found_gem");
        trade();
        money("one click is enough", 24);
        close();
    }

    private static void askedFirst() {
        open(VillagerProfession.WEAPONSMITH, player -> { player.getInventory().setItem(9, with(new ItemStack(Items.DRAGON_EGG), true, true)); player.getInventory().setItem(10, new ItemStack(Items.DRAGON_EGG)); });
        clickAt(() -> slot(9), 0);
        at(TRADE);
        s.act("double click", () -> { watch(); click(0); click(0); });
        s.pause(2);
        s.act("asked", () -> {
            s.check("a double click sells nothing " + sent(), sent().isEmpty() && !table().isEmpty());
            s.same("the button asks", button().getMessage().getString(), "Sure?");
            s.check("and says why: " + hint(TRADE.get()), hint(TRADE.get()).contains("Click once more") && hint(TRADE.get()).contains("Fork") && hint(TRADE.get()).contains("gem"));
        });
        shot("found_ask");
        at(AWAY);
        s.act("away", () -> s.same("the mouse away takes it back", button().getMessage().getString(), "Trade"));
        clickAt(TRADE, 0);
        s.act("asks again", () -> s.check("it asks again " + sent(), sent().isEmpty() && button().getMessage().getString().equals("Sure?")));
        long[] end = new long[1];
        s.step("think", () -> end[0] = System.currentTimeMillis() + 600, () -> System.currentTimeMillis() > end[0]);
        s.act("second click", () -> click(0));
        s.act("sent", () -> s.check("the second click sells " + sent(), sent().contains("tradescope:trade")));
        waitFor("answer", ClientTests::ready);
        agree("after the second click");
        money("sold", 12);
        clickAt(() -> slot(10), 0);
        trade();
        money("a usual one needs one click", 24);
        close();

        // Several of them, a usual one and goods in one trade: one question that names each of them.
        open(VillagerProfession.WEAPONSMITH, player -> {
            ItemStack spoon = new ItemStack(Items.MACE);
            spoon.set(DataComponents.CUSTOM_NAME, Component.literal("Spoon"));
            player.getInventory().setItem(9, with(new ItemStack(Items.DRAGON_EGG), true, false));
            player.getInventory().setItem(10, spoon);
            player.getInventory().setItem(11, new ItemStack(Items.HEAVY_CORE));
        });
        for (int slot = 9; slot <= 11; slot++) { int at = slot; clickAt(() -> slot(at), 0); }
        clickAt(() -> offer(Deals.BUY_CAKE), 0);
        at(TRADE);
        s.act("first click", () -> { watch(); click(0); });
        s.pause(2);
        s.act("one question", () -> s.check("it names both, and only them: " + hint(TRADE.get()) + " " + sent(), sent().isEmpty() && button().getMessage().getString().equals("Sure?") && hint(TRADE.get()).contains("Fork")
            && hint(TRADE.get()).contains("Spoon") && !hint(TRADE.get()).contains("Heavy Core")));
        shot("found_ask_several");
        s.step("think", () -> end[0] = System.currentTimeMillis() + 600, () -> System.currentTimeMillis() > end[0]);
        s.act("second click", () -> click(0));
        s.act("sent once", () -> s.same("one more click sells everything", "" + sent().stream().filter("tradescope:trade"::equals).count(), "1"));
        waitFor("answer", ClientTests::ready);
        agree("after the mixed trade");
        money("12 + 1.5 + 7 - 4", 16);
        close();
    }

    // ---------------------------------------------------------------- changes from outside

    private static void moved() {
        open(VillagerProfession.WEAPONSMITH, FoundClientTests::stock);
        clickAt(() -> slot(11), 0);
        clickAt(() -> slot(9), 0);
        onServer("sorted", player -> { var inventory = player.getInventory(); ItemStack egg = inventory.getItem(11); inventory.setItem(11, inventory.getItem(12)); inventory.setItem(12, ItemStack.EMPTY); inventory.setItem(30, egg); });
        agree("after sorting");
        s.pause(5);
        s.act("table", () -> s.check("the table follows: " + table().foundUses(), onTable().equals("[1 minecraft:dragon_egg, 1 minecraft:mace] OK") && table().foundUses().getFirst().slot() == 30 && button().active));
        onServer("worn", player -> player.getInventory().getItem(9).setDamageValue(250));
        agree("after wear");
        waitFor("the worn one leaves the table", () -> table().isComplete() && onTable().equals("[1 minecraft:dragon_egg] OK"));
        s.act("worn", () -> s.same("its new value", table().worth(MC.player.getInventory().getItem(9)).value().toString(), "3/4"));
        trade();
        money("5 + 12", 17);
        close();
    }

    private static void turnedOff() {
        open(VillagerProfession.WEAPONSMITH, FoundClientTests::stock);
        clickAt(() -> slot(11), 0);
        clickAt(() -> offer(Deals.BUY_CAKE), 0);
        onServer("off", player -> ServerConfig.BUY_FOUND_ITEMS.set(Extra.OFF));
        waitFor("the row is gone", () -> rows().stream().noneMatch(row -> (int) Mods.call(row, "offer") == TradeTable.FOUND));
        s.act("off", () -> s.check("found items leave the table, the rest stays: " + onTable() + " " + table().received().size(), table().foundUses().isEmpty() && table().received().size() == 1 && MC.screen instanceof TradeScreen));
        close();
        onServer("as before", player -> FoundTests.off());
    }
}
