package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientSwap;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.swap.Places;
import com.drehverschluss.tradescope.trade.SlotUse;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** J with a real client: the window for trading with another player, who is an artificial one on the server. */
final class SwapClientTests {
    private static final int SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT;
    /** What must never be found anywhere afterwards. */
    private static final String SECRET = "secretwords";
    private static Script s;
    static Bot alex;
    private static String before;

    private SwapClientTests() {}

    /** The helpers in here also work for other scripts. */
    static void use(Script script) {
        s = script;
    }

    static void script(Script script) {
        s = script;
        ClientTests.use(script);
        s.act("both ticks from the beginning", () -> ClientConfig.AGREE_AT_ONCE.set(true));
        s.pause(60);
        Map<String, Runnable> parts = new LinkedHashMap<>();
        parts.put("trade", () -> { theWholeWay(); gift(); hiddenInventory(); half(); });
        parts.put("still", () -> { restless(); tight(); });
        parts.put("chat", () -> { writing(); reading(); noTrace(); });
        for (String style : new String[] {"vanilla", "ashen", "hudscope"}) parts.put("ticks_" + style, () -> ticks(style));
        parts.put("ticks_small", () -> {
            s.act("small", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480));
            s.pause(20);
            ticks("vanilla");
        });
        parts.put("money", () -> MoneyClientTests.swapMoney(script));
        for (String style : new String[] {"vanilla", "ashen", "hudscope"}) parts.put("moneypics_" + style, () -> MoneyClientTests.swapPictures(script, style));
        parts.put("plain", () -> PlainInventoryTests.script(s, "players"));
        parts.put("compare", () -> ModCompareTests.script(s, "players"));
        if (Mods.loaded("immersiveui")) parts.put("large", () -> ModCompareTests.large(s, "players"));
        parts.put("clicks", SwapClientTests::everyClick);
        parts.put("boxes", SwapClientTests::boxes);
        parts.put("mods", () -> { reachable(); mods(); endings(); });
        List<String> only = List.of(System.getProperty("tradescope.only", "").split(","));
        parts.forEach((name, part) -> { if (only.stream().anyMatch(name::startsWith)) part.run(); });
    }

    /** One piece with the right button, and the rest back to where it was. */
    static void one(int slot) {
        int[] before = new int[1];
        s.act("offered already", () -> before[0] = MC.player.getInventory().getItem(slot).getCount() - (int) Mods.call(MC.screen, "left", slot));
        clickAt(own(slot), 0);
        at(given(9, true));
        s.act("put down", () -> { for (int i = 0; i <= before[0]; i++) click(1); });
        s.pause(1);
        at(own(slot));
        s.act("the rest", () -> { if (!MC.player.containerMenu.getCarried().isEmpty()) click(0); });
        s.pause(1);
    }

    /** Shift and a click. */
    static void whole(int slot) {
        s.act("shift", () -> hold(SHIFT));
        clickAt(own(slot), 0);
        s.act("no shift", () -> hold());
    }

    /** Half of a stack like everywhere: the right button takes it, and it is put down on the table. */
    private static void half() {
        open();
        clickAt(own(9), 1);
        see("nothing is offered yet", () -> places(true) + " " + MC.player.containerMenu.getCarried(), "[] 20 minecraft:iron_ingot");
        clickAt(given(0, true), 0);
        see("half of 40 iron, back in its slot", () -> places(true) + " " + MC.player.containerMenu.getCarried() + " " + MC.player.getInventory().getItem(9), "[20 minecraft:iron_ingot] 0 minecraft:air 40 minecraft:iron_ingot");
        clickAt(own(15), 0);
        for (int i = 0; i < 3; i++) clickAt(given(0, true), 1);
        see("three of five pearls, the others in the hand", () -> places(true) + " " + MC.player.containerMenu.getCarried(), "[20 minecraft:iron_ingot, 3 minecraft:ender_pearl] 2 minecraft:ender_pearl");
        waitFor("the server knows", () -> !swap().isWaiting());
        see("the button waits, and the sign says why", () -> trade().active + " " + Mods.call(MC.screen, "mustPutDown"), "false true");
        shot("swap_holding");
        clickAt(own(15), 0);
        see("back again", () -> MC.player.getInventory().getItem(15) + " " + places(true), "5 minecraft:ender_pearl [20 minecraft:iron_ingot, 3 minecraft:ender_pearl]");
        // Taken into the hand it leaves the table at once, for both.
        clickAt(own(15), 0);
        see("taken back", () -> places(true), "[20 minecraft:iron_ingot]");
        clickAt(own(16), 0);
        waitFor("alex knows", () -> server(player -> { alex.read(); return alex.client.view.theirs().stream().noneMatch(use -> use.item().is(Items.ENDER_PEARL)); }));
        waitFor("said", () -> talk().getLast().equals("You take away: 3 × Ender Pearl"));
        // Tidying up without anything at the mouse changes nothing about the trade.
        waitFor("quiet", () -> swap().mayConfirm());
        clickAt(TRADE_BUTTON, 0);
        waitFor("agreed", () -> swap().view().ready());
        at(own(18));
        s.act("into the hotbar and back", () -> { key(GLFW.GLFW_KEY_9); key(GLFW.GLFW_KEY_9); });
        s.pause(20);
        see("still agreed", () -> swap().view().ready() + " " + swap().seconds(), "true 0");
        // Whoever takes something into the hand chooses again, but only this player.
        clickAt(own(18), 0);
        see("the own sign at once", () -> trade().active + " " + Mods.call(MC.screen, "mustPutDown") + " " + swap().isReady(), "false true false");
        waitFor("the server knows as well", () -> !swap().view().ready());
        see("for alex this player just chooses", () -> server(player -> { alex.read(); return alex.client.view.theyReady() + " " + alex.client.view.theirTrouble() + " " + alex.client.view.quiet(); }), "false NONE 0");
        withAlex("alex agrees", Bot::confirm);
        waitFor("alex has agreed", () -> swap().view().theyReady());
        clickAt(own(19), 0); // the same slot twice would be a double click
        s.pause(20);
        see("putting it down exchanges nothing", () -> places(true) + " " + swap().view().ready() + " " + swap().view().theyReady() + " " + swap().seconds() + " " + talk().contains("Traded!") + " " + MC.player.containerMenu.getCarried().isEmpty(), "[20 minecraft:iron_ingot] false true 0 false true");
        clickAt(TRADE_BUTTON, 0);
        waitFor("traded with the click", () -> talk().contains("Traded!"));
        see("alex has the iron", () -> server(player -> alex.player().getInventory().countItem(Items.IRON_INGOT)), 20);
        agree("after the trade");
        // Taken, put down and agreed again before the server has answered.
        whole(12);
        waitFor("quiet", () -> swap().mayConfirm());
        clickAt(TRADE_BUTTON, 0);
        waitFor("agreed", () -> swap().view().ready());
        at(own(19));
        s.act("all at once", () -> {
            click(0);
            int[] free = own(18).get();
            ClientInput.move(free[0], free[1]);
            click(0);
            int[] button = TRADE_BUTTON.get();
            ClientInput.move(button[0], button[1]);
            click(0);
        });
        s.pause(20);
        see("agreed again", () -> swap().view().ready() + " " + swap().isReady() + " " + server(player -> { alex.read(); return alex.client.view.theyReady(); }), "true true true");
        clickAt(TRADE_BUTTON, 0);
        waitFor("taken back with the button", () -> !swap().view().ready());
        // This client has an item at the mouse the server knows nothing about: after a click it has refused.
        waitFor("quiet", () -> swap().mayConfirm());
        clickAt(TRADE_BUTTON, 0);
        waitFor("agreed", () -> swap().view().ready());
        s.act("only here", () -> {
            MC.player.inventoryMenu.setCarried(new ItemStack(Items.STICK));
            Mods.call(MC.screen, "inventoryMoved");
            MC.player.inventoryMenu.setCarried(ItemStack.EMPTY);
        });
        s.pause(20);
        see("nobody thinks that this player has agreed", () -> swap().view().ready() + " " + swap().isReady() + " " + server(player -> { alex.read(); return alex.client.view.theyReady(); }), "false false false");
        waitFor("quiet", () -> swap().mayConfirm());
        clickAt(TRADE_BUTTON, 0);
        waitFor("agreed again", () -> swap().view().ready() && swap().isReady());
        clickAt(TRADE_BUTTON, 0);
        waitFor("taken back", () -> !swap().view().ready());
        // The other one goes while something hangs at the mouse.
        clickAt(own(22), 0);
        withAlex("alex leaves", Bot::leave);
        waitFor("closed", () -> MC.screen == null);
        waitFor("it is back in the inventory", () -> ghosts() == null && MC.player.getInventory().countItem(Items.MELON) == 11 && server(player -> player.containerMenu.getCarried().isEmpty()));
    }

    private static AbstractWidget trade() {
        return (AbstractWidget) Mods.get(MC.screen, "trade");
    }

    /** Full ones stay locked, and one that is filled after it was offered stops the time for both. */
    private static void boxes() {
        open();
        onServer("boxes", player -> {
            player.getInventory().setItem(9, Deals.box(new ItemStack(Items.DIAMOND)));
            player.getInventory().setItem(10, BoxTests.emptyBox());
            player.getInventory().setItem(11, BoxTests.elsewhere("mine"));
        });
        waitFor("locked", () -> com.drehverschluss.tradescope.client.ClientBoxes.isLocked(9));
        whole(9);
        see("why", () -> ((net.minecraft.network.chat.Component) Mods.get(MC.screen, "clickProblem")).getString(), "Not empty. Take everything out first.");
        see("not offered", () -> places(true), "[]");
        whole(10);
        whole(11);
        withAlex("alex offers", bot -> bot.offer(35, 5));
        waitFor("quiet", () -> swap().mayConfirm());
        see("empty ones", () -> places(true), "[1 minecraft:shulker_box, 1 minecraft:recovery_compass]");
        withAlex("alex agrees", Bot::confirm);
        waitFor("agreed", () -> swap().view().theyReady());
        shot("boxes_swap_empty");
        onServer("filled", player -> BoxTests.fill("mine", true));
        waitFor("the time stands still", () -> !swap().view().running());
        see("both see it", () -> swap().view().trouble() + " " + swap().view().locked() + " " + swap().view().theyReady() + " " + tradeButton(), "FULL_BOX 2 false " + GREY.replace("Trade", "Trade (5)"));
        at(NOWHERE);
        shot("boxes_swap_full");
        clickAt(TRADE_BUTTON, 0);
        quiet(100);
        onServer("emptied", player -> BoxTests.fill("mine", false));
        waitFor("quiet again", () -> swap().mayConfirm());
        withAlex("alex agrees", Bot::confirm);
        clickAt(TRADE_BUTTON, 0);
        waitFor("traded", () -> places(false).equals("[]"));
        see("diamonds", () -> MC.player.getInventory().countItem(Items.DIAMOND), 5);
    }

    // ---------------------------------------------------------------- helpers

    static void withAlex(String name, Consumer<Bot> action) {
        onServer(name, player -> { action.accept(alex); alex.read(); });
    }

    static ClientSwap swap() {
        return (ClientSwap) Mods.get(MC.screen, "swap");
    }

    /** How far everything below the chat is moved, because of its rows. */
    private static int down() {
        return ((int) Mods.call(MC.screen, "chatRows") - 4) * 11;
    }

    static Supplier<int[]> own(int slot) {
        return () -> new int[] {17 + slot % 9 * 18, (slot < 9 ? 243 : 185 + (slot / 9 - 1) * 18) + down()};
    }

    static Supplier<int[]> theirs(int slot) {
        return () -> new int[] {119 + slot % 9 * 18, slot < 9 ? 85 : 27 + (slot / 9 - 1) * 18};
    }

    static Supplier<int[]> given(int place, boolean own) {
        return () -> own ? new int[] {191 + place % 5 * 18, 185 + place / 5 * 18 + down()} : new int[] {17 + place % 5 * 18, 27 + place / 5 * 18};
    }

    static final Supplier<int[]> TRADE_BUTTON = () -> new int[] {227, 224 + down()}, CANCEL_BUTTON = () -> new int[] {227, 243 + down()}, FIELD = () -> new int[] {100, 153 + down()}, NOWHERE = () -> new int[] {140, 3};

    /** Text, whether it can be clicked, and its color. */
    static String tradeButton() {
        AbstractWidget trade = (AbstractWidget) Mods.get(MC.screen, "trade");
        return trade.getMessage().getString() + " " + trade.active + " " + Mods.get(trade, "color") + " " + Mods.get(trade, "tint");
    }

    static final String GREY = "Trade false null null", NORMAL = "Trade true null null", GREEN = "Trade true BUTTON_GO_TEXT BUTTON_GO", WAITING = "Waiting... true MORE null";

    static void see(String what, Supplier<Object> actual, Object expected) {
        s.act(what, () -> s.same(what, actual.get(), expected));
    }

    static String places(boolean own) {
        return Places.of(own ? swap().own() : swap().view().theirs()).toString();
    }

    /** Alex stands in front of the player, both with things to trade. */
    static void meet() {
        s.step("nothing open", () -> { if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null);
        onServer("alex", player -> {
            player.setGameMode(GameType.SURVIVAL);
            if (alex == null) alex = new Bot(player.serverLevel(), "Alex", player.position().add(0, 0, 2));
            alex.player().teleportTo(player.serverLevel(), player.getX(), player.getY(), player.getZ() + 2, 180, 0);
            alex.settings(true, true);
            player.getInventory().clearContent();
            alex.player().getInventory().clearContent();
            stock(player);
            player.inventoryMenu.sendAllDataToRemote(); // chests say nothing about the other hand
            fill(alex.player().getInventory(), 1, Items.DIAMOND_PICKAXE, 1, 2, Items.BOW, 1, 4, Items.BREAD, 11, 8, Items.WATER_BUCKET, 1, 9, Items.COOKED_BEEF, 23, 10, Items.OAK_LOG, 40, 11, Items.ARROW, 48, 13, Items.GOLD_INGOT, 7, 17, Items.BONE, 12,
                19, Items.REDSTONE, 64, 20, Items.REDSTONE, 21, 22, Items.APPLE, 6, 24, Items.ENDER_PEARL, 9, 27, Items.COBBLESTONE, 64, 28, Items.COBBLESTONE, 33, 31, Items.LAPIS_LAZULI, 30, 35, Items.DIAMOND, 5);
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.enchant(player.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 4);
            alex.set(0, sword);
        });
        waitFor("inventory has arrived", () -> ghosts() == null);
    }

    private static void stock(net.minecraft.server.level.ServerPlayer player) {
        fill(player.getInventory(), 0, Items.IRON_SWORD, 1, 1, Items.IRON_PICKAXE, 1, 2, Items.COOKED_BEEF, 16, 6, Items.PUMPKIN, 3, 9, Items.IRON_INGOT, 40, 10, Items.EMERALD, 20, 12, Items.BREAD, 18, 15, Items.ENDER_PEARL, 5, 18, Items.COAL, 30,
                22, Items.MELON, 11, 25, Items.COBBLESTONE, 64, 29, Items.GUNPOWDER, 14, 35, Items.BOOK, 2);
    }

    private static void fill(Inventory inventory, Object... items) {
        for (int i = 0; i < items.length; i += 3) inventory.setItem((int) items[i], new ItemStack((Item) items[i + 1], (int) items[i + 2]));
    }

    /** Both players in the open window, without the chat in between. */
    static void open() {
        s.act("both ticks from the beginning", () -> ClientConfig.AGREE_AT_ONCE.set(true));
        open(true);
    }

    private static void open(boolean shown) {
        meet();
        ask(shown);
    }

    /** Another trade with the items both have now. */
    static void again() {
        ask(true);
    }

    private static void ask(boolean shown) {
        s.act("pause between two requests", () -> server(player -> { com.drehverschluss.tradescope.swap.Swaps.clear(); return null; }));
        s.act("settings again", () -> Mods.set(null, ClientSwap.class, "told", null));
        waitFor("the settings have arrived", () -> server(player -> ((boolean) Mods.call(Mods.call(com.drehverschluss.tradescope.swap.Swaps.class, "settings", player), "agrees")) == ClientConfig.AGREE_AT_ONCE.get()));
        s.pause(10);
        onServer("ask and accept", player -> {
            alex.settings(true, shown);
            alex.ask(player);
            com.drehverschluss.tradescope.swap.Swaps.clicked(player, alex.player());
            alex.read();
        });
        waitFor("window", () -> MC.screen instanceof SwapScreen);
        if (shown) waitFor("the other inventory", () -> !swap().theirs(0).isEmpty());
        else waitFor("the first word of the server", () -> swap().view().state() >= 0);
        s.pause(3);
        s.act("remember", () -> before = both());
    }

    private static String both() {
        return server(player -> { Ledger ledger = Ledger.of(player); Ledger other = Ledger.of(alex.player()); return ledger.money() + other.money() + " " + ledger + other; });
    }

    /** The countdown in real time. */
    private static void quietSeconds() {
        s.step("five quiet seconds", 9_000, () -> {}, () -> swap().seconds() == 0);
        s.pause(3);
    }

    private static List<String> talk() {
        return swap().lines().stream().map(line -> ((Component) Mods.call(MC.screen, "line", line)).getString()).toList();
    }

    // ---------------------------------------------------------------- the usual way

    private static void theWholeWay() {
        meet();
        onServer("alex asks", player -> alex.ask(player));
        waitFor("the request is in the chat", () -> chatLines().stream().anyMatch(line -> line.contains("[Accept] [Decline]")));
        s.act("nothing above the hotbar", () -> s.check("nothing above the hotbar", Mods.get(MC.gui, "overlayMessageString") == null));
        s.step("open the chat", () -> MC.setScreen(new ChatScreen("")), () -> MC.screen instanceof ChatScreen);
        s.pause(5);
        shot("request_en");
        s.act("click on [Accept]", () -> { int[] at = clickable("accept"); move(at[0], at[1]); click(0); });
        waitFor("window", () -> MC.screen instanceof SwapScreen);
        waitFor("the other inventory", () -> !swap().theirs(0).isEmpty());
        s.pause(3);
        see("nothing offered: grey without a number", SwapClientTests::tradeButton, GREY);
        for (int i = 0; i < 3; i++) one(10);
        see("three clicks, three emeralds", () -> places(true) + " " + Mods.call(MC.screen, "left", 10), "[3 minecraft:emerald] 17");
        waitFor("the server knows", () -> !swap().isWaiting());
        see("every time the stack is taken it leaves the table", () -> talk().toString(), "[You add: Emerald, You take away: Emerald, You add: 2 × Emerald, You take away: 2 × Emerald, You add: 3 × Emerald]");
        s.act("countdown", () -> s.check("grey with a number: " + tradeButton(), tradeButton().matches("Trade \\([345]\\) false null null")));
        see("I get nothing for it", () -> ((List<?>) Mods.get(MC.screen, "theirPlaces")).isEmpty() && !((List<?>) Mods.get(MC.screen, "ownPlaces")).isEmpty(), true);
        whole(9);
        see("shift: the whole stack", () -> places(true), "[3 minecraft:emerald, 40 minecraft:iron_ingot]");
        clickAt(given(1, true), 0);
        see("a click there takes one back", () -> places(true), "[3 minecraft:emerald, 39 minecraft:iron_ingot]");
        clickAt(theirs(0), 0);
        waitFor("it stands in the chat", () -> talk().getLast().equals("You: [Diamond Sword]"));
        s.act("alex", () -> s.check("the slot lights up for Alex", server(player -> { alex.read(); return alex.client.talk.getLast().slot(); }) == 0));
        withAlex("alex offers the sword", bot -> bot.offer(0, 1));
        waitFor("the sword is there", () -> places(false).equals("[1 minecraft:diamond_sword]"));
        s.act("blinks", () -> s.check("something new blinks", swap().blinks(false).stream().anyMatch(blink -> blink.more() && blink.place() == 0)));
        see("it is said", () -> talk().getLast(), "Alex adds: Diamond Sword");
        clickAt(TRADE_BUTTON, 0);
        s.act("too early", () -> s.check("a grey button does nothing", !swap().view().ready()));
        quietSeconds();
        see("quiet: the normal color", SwapClientTests::tradeButton, NORMAL);
        clickAt(TRADE_BUTTON, 0);
        waitFor("confirmed", () -> swap().view().ready());
        s.pause(2);
        see("I wait", SwapClientTests::tradeButton, WAITING);
        clickAt(TRADE_BUTTON, 0);
        waitFor("taken back", () -> !swap().view().ready());
        s.pause(2);
        see("taken back without a new countdown", SwapClientTests::tradeButton, NORMAL);
        withAlex("alex confirms", Bot::confirm);
        waitFor("alex is ready", () -> swap().view().theyReady());
        s.pause(2);
        see("only my click is missing: green", SwapClientTests::tradeButton, GREEN);
        withAlex("alex takes the sword away", bot -> bot.offer());
        waitFor("gone", () -> places(false).equals("[]"));
        s.pause(2);
        s.act("back to the start", () -> {
            s.check("grey again for both: " + tradeButton(), tradeButton().matches("Trade \\([45]\\) false null null") && !swap().view().theyReady());
            s.check("what is gone blinks red", swap().blinks(false).stream().anyMatch(blink -> !blink.more() && blink.place() == 0));
            s.same("it is said", talk().getLast(), "Alex takes away: Diamond Sword");
        });
        withAlex("alex offers it again", bot -> bot.offer(0, 1));
        waitFor("the sword is there", () -> places(false).equals("[1 minecraft:diamond_sword]"));
        quietSeconds();
        withAlex("alex confirms", Bot::confirm);
        waitFor("green", () -> { Mods.call(MC.screen, "update"); return tradeButton().equals(GREEN); });
        clickAt(TRADE_BUTTON, 0);
        waitFor("traded", () -> talk().contains("Traded!"));
        agree("after the trade");
        s.pause(3);
        s.act("result", () -> {
            s.check("the sword is mine: " + slots(), MC.player.getInventory().items.stream().anyMatch(stack -> stack.is(Items.DIAMOND_SWORD) && stack.isEnchanted()));
            s.same("Alex has the rest", server(player -> alex.player().getInventory().countItem(Items.EMERALD) + " " + alex.player().getInventory().countItem(Items.IRON_INGOT)), "3 39");
            s.check("the window stays open and empty: " + tradeButton(), MC.screen instanceof SwapScreen && places(true).equals("[]") && places(false).equals("[]") && tradeButton().equals(GREY));
        });
        clickAt(CANCEL_BUTTON, 0);
        waitFor("closed", () -> MC.screen == null);
        s.act("alex", () -> s.same("alex knows why", server(player -> { alex.read(); return alex.client.ended.reason() + " " + alex.client.ended.own(); }), "LEFT false"));
    }

    static List<String> chatLines() {
        return ((List<?>) Mods.get(MC.gui.getChat(), "allMessages")).stream().map(line -> ((net.minecraft.client.GuiMessage) line).content().getString()).toList();
    }

    /** Where the word stands in the chat that runs this command. */
    static int[] clickable(String command) {
        for (int y = 0; y < MC.screen.height; y += 2) for (int x = 0; x < MC.screen.width; x += 2) {
            var style = MC.gui.getChat().getClickedComponentStyleAt(x, y);
            if (style != null && style.getClickEvent() != null && style.getClickEvent().getValue().contains("tradescope " + command)) return new int[] {x, y};
        }
        throw new IllegalStateException("no " + command + " in the chat");
    }

    private static void gift() {
        open();
        one(9);
        quietSeconds();
        see("a gift is possible", SwapClientTests::tradeButton, NORMAL);
        withAlex("alex says yes", Bot::confirm);
        waitFor("ready", () -> swap().view().theyReady());
        s.pause(2);
        see("green for a gift as well", SwapClientTests::tradeButton, GREEN);
        clickAt(TRADE_BUTTON, 0);
        waitFor("given", () -> talk().contains("Traded!"));
        withAlex("alex gives something", bot -> bot.offer(35, 2));
        waitFor("diamonds", () -> places(false).equals("[2 minecraft:diamond]"));
        see("who gets a gift is not told anything", () -> ((List<?>) Mods.get(MC.screen, "ownPlaces")).isEmpty(), true);
    }

    private static void restless() {
        open();
        withAlex("alex offers the pickaxe", bot -> bot.offer(1, 1));
        waitFor("pickaxe", () -> places(false).contains("pickaxe"));
        for (int pause : new int[] {50, 1000, 3000}) {
            long[] end = new long[2];
            java.util.Set<String> seen = new java.util.TreeSet<>();
            s.act("first change", () -> server(player -> { alex.item(1).setDamageValue(alex.item(1).getDamageValue() + 1); return null; }));
            waitFor("the sign", () -> swap().view().theirTrouble() == com.drehverschluss.tradescope.swap.SwapTrouble.CHANGING);
            s.step("it changes every " + pause + " ms", () -> { end[0] = System.currentTimeMillis() + 7000; end[1] = System.currentTimeMillis() + pause; }, () -> {
                seen.add(tradeButton());
                if (System.currentTimeMillis() < end[1]) return false;
                end[1] += pause;
                server(player -> { alex.item(1).setDamageValue(alex.item(1).getDamageValue() + 1); return null; });
                return System.currentTimeMillis() > end[0];
            });
            s.act("never quiet", () -> {
                TestMod.LOG.info("[INFO] every {} ms the button shows {}", pause, seen);
                s.same("the number stands still", seen.toString(), "[Trade (5) false null null]");
                s.same("one line in the chat for it", talk().stream().filter(line -> line.contains("changed")).count(), 1L);
            });
        }
        at(TRADE_BUTTON);
        s.act("no text at the button", () -> s.check("no text at the button", Mods.call(MC.screen, "fieldHint", 227, 224 + down()) == null));
        shot("restless");
        quietSeconds();
        see("it rests: the usual button", SwapClientTests::tradeButton, NORMAL);
    }

    /** Nobody has room, and names that are longer than anything. */
    private static void tight() {
        open();
        onServer("full", player -> {
            ClientTests.fill(player);
            for (int i = 0; i < 36; i++) if (alex.item(i).isEmpty()) alex.set(i, new ItemStack(Items.DIRT, 64));
            ItemStack sword = alex.item(0).copy();
            sword.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Ancient Enchanted Sky Blade of the Forgotten Kings Beyond the Seventh Sea"));
            alex.set(0, sword);
        });
        waitFor("full", () -> ghosts() == null);
        one(10);
        withAlex("alex offers the sword", bot -> bot.offer(0, 1));
        waitFor("sword", () -> !places(false).equals("[]"));
        s.act("no room", () -> {
            var view = swap().view();
            s.same("signs", view.trouble() + " " + view.theirTrouble() + " " + tradeButton(), "NO_ROOM NONE Trade (5) false null null");
        });
        s.pause(60);
        s.act("a long name", () -> {
            List<?> rows = (List<?>) Mods.get(MC.screen, "rows");
            s.same("one row for each line", rows.size(), swap().lines().size());
            StringBuilder last = new StringBuilder();
            ((net.minecraft.util.FormattedCharSequence) Mods.call(rows.getLast(), "text")).accept((index, style, c) -> { last.appendCodePoint(c); return true; });
            s.check("cut with dots: " + last, last.toString().startsWith("Alex adds: Ancient Enchanted") && last.toString().endsWith("...") && MC.font.width(last.toString()) <= 252);
        });
        at(() -> new int[] {150, 107 + (Math.min(((List<?>) Mods.get(MC.screen, "rows")).size(), (int) Mods.call(MC.screen, "chatRows")) - 1) * 11});
        s.pause(4);
        s.act("tooltip", () -> s.check("the tooltip has the whole name: " + tooltip, tooltip.getFirst().endsWith("Beyond the Seventh Sea")));
        shot("long_name");
        onServer("room", player -> player.getInventory().setItem(20, ItemStack.EMPTY));
        waitFor("it runs", () -> swap().view().running());
        quietSeconds();
        see("room: the usual button", SwapClientTests::tradeButton, NORMAL);
    }

    private static void hiddenInventory() {
        open();
        see("shown", () -> server(player -> { alex.read(); return alex.client.view.shown(); }), true);
        shot("tick_under_a_notice"); // Trash Slot writes something there for some seconds
        clickAt(SMALL_TICK, 0);
        waitFor("alex sees nothing any more", () -> server(player -> { alex.read(); return !alex.client.view.shown(); }));
        s.act("show mine", () -> swap().agree(true));
        withAlex("alex hides", bot -> bot.agree(false));
        waitFor("hidden", () -> !swap().view().shown());
        s.act("nothing left of it", () -> s.check("the client has forgotten the other inventory", java.util.stream.IntStream.range(0, 36).allMatch(i -> swap().theirs(i).isEmpty())));
        s.pause(3);
        shot("hidden");
    }

    /** In the question, and above the other inventory. */
    private static final Supplier<int[]> MY_TICK = () -> new int[] {140, 50}, SMALL_TICK = () -> new int[] {266, 10};

    /** Nobody sees the other inventory before both want it. */
    private static void ticks(String style) {
        String name = (isSmall() ? "small" : style) + "_ticks_";
        s.act("style", () -> { ClientConfig.STYLE.set("tradescope:" + style); ClientConfig.AGREE_AT_ONCE.set(false); });
        open(false);
        onServer("a special item", player -> {
            ItemStack sword = alex.item(0).copy();
            sword.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Oathkeeper"));
            player.getInventory().setItem(11, sword);
        });
        waitFor("it is there", () -> !MC.player.getInventory().getItem(11).isEmpty());
        see("covered", () -> swap().view().agreed() + " " + swap().view().theyAgreed() + " " + java.util.stream.IntStream.range(0, 36).allMatch(i -> swap().theirs(i).isEmpty()), "false false true");
        withAlex("alex offers", bot -> bot.offer(35, 5));
        waitFor("offer", () -> places(false).equals("[5 minecraft:diamond]"));
        at(given(0, false));
        s.act("tooltip of the offer", () -> s.check("with everything about it: " + tooltip, !tooltip.isEmpty() && tooltip.getFirst().contains("Diamant") | tooltip.getFirst().contains("Diamond")));
        at(NOWHERE);
        shot(name + "1_none");
        clickAt(theirs(0), 0);
        see("nothing under the question", () -> talk().stream().noneMatch(line -> line.contains("Sword") || line.contains("schwert")), true);
        withAlex("alex wants to", bot -> bot.agree(true));
        waitFor("alex agrees", () -> swap().view().theyAgreed());
        shot(name + "2_alex");
        withAlex("alex takes it back", bot -> bot.agree(false));
        clickAt(MY_TICK, 0);
        waitFor("I agree", () -> swap().view().agreed());
        at(NOWHERE);
        shot(name + "3_me");
        see("still covered", () -> swap().view().shown(), false);
        waitFor("quiet", () -> swap().mayConfirm());
        withAlex("alex confirms", Bot::confirm);
        waitFor("confirmed", () -> swap().view().theyReady());
        withAlex("alex wants to again", bot -> bot.agree(true));
        waitFor("both", () -> swap().view().shown() && !swap().theirs(0).isEmpty());
        s.act("hold ctrl", () -> hold(GLFW.GLFW_KEY_LEFT_CONTROL));
        clickAt(own(11), 0);
        s.act("let go", () -> hold());
        waitFor("in the chat", () -> talk().getLast().endsWith(": [Oathkeeper]"));
        see("nothing is offered, and nothing starts again", () -> places(true) + " " + swap().view().theyReady() + " " + swap().seconds(), "[] true 0");
        see("alex reads it as well", () -> server(player -> { alex.read(); var last = alex.client.talk.getLast(); return last.item().getHoverName().getString() + " " + last.own(); }), "Oathkeeper false");
        at(() -> new int[] {60, 107 + (Math.min(((List<?>) Mods.get(MC.screen, "rows")).size(), (int) Mods.call(MC.screen, "chatRows")) - 1) * 11});
        s.pause(3);
        s.act("tooltip in the chat", () -> s.check("everything about it: " + tooltip, tooltip.getFirst().equals("Oathkeeper") && tooltip.stream().anyMatch(line -> line.endsWith(" IV"))));
        shot(name + "4_both");
        at(SMALL_TICK);
        shot(name + "5_hint");
        clickAt(SMALL_TICK, 0);
        waitFor("covered again", () -> !swap().view().shown());
        see("nothing is left of it", () -> java.util.stream.IntStream.range(0, 36).allMatch(i -> swap().theirs(i).isEmpty()) + " " + swap().view().theyReady(), "true true");
        see("alex as well", () -> server(player -> { alex.read(); return alex.client.view.shown(); }), false);
        s.act("back", () -> { ClientConfig.STYLE.set("tradescope:vanilla"); ClientConfig.AGREE_AT_ONCE.set(true); });
    }

    private static boolean isSmall() {
        return System.getProperty("tradescope.only", "").contains("small");
    }

    // ---------------------------------------------------------------- writing and reading

    private static EditBox field() {
        return (EditBox) Mods.get(MC.screen, "chat");
    }

    private static void writing() {
        open();
        clickAt(FIELD, 0);
        s.act("every letter", () -> {
            watch();
            for (int key : new int[] {GLFW.GLFW_KEY_E, GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_9, GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_U, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_T, GLFW.GLFW_KEY_O, GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_TAB}) key(key);
            ClientInput.type("e19 qfruabto /kill");
        });
        s.pause(3);
        s.act("still here", () -> {
            s.check("no key does anything else: " + MC.screen, MC.screen instanceof SwapScreen);
            s.same("everything is in the field", field().getValue(), "e19 qfruabto /kill");
            s.same("nothing was sent", sent(), List.of());
        });
        for (int slot : new int[] {10, 25}) at(own(slot));
        s.act("keys over an item", () -> { for (int key : new int[] {GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_U, GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_1}) key(key); });
        s.pause(3);
        s.act("still here", () -> s.check("also over an item: " + MC.screen, MC.screen instanceof SwapScreen && slots().contains("64 minecraft:cobblestone")));
        s.act("enter", () -> key(GLFW.GLFW_KEY_ENTER));
        waitFor("said", () -> talk().contains("You: e19 qfruabto /kill"));
        s.act("sent", () -> s.check("sent once, the field is empty and ready for more", field().getValue().isEmpty() && field().isFocused() && MC.player.isAlive() && sent().equals(List.of("tradescope:swap_say"))));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        s.act("only the field", () -> s.check("escape leaves the field first", MC.screen instanceof SwapScreen && !field().isFocused()));
        s.act("enter", () -> { key(GLFW.GLFW_KEY_ENTER); s.check("enter goes back to it", field().isFocused()); });
        clickAt(own(10), 0);
        s.act("click", () -> s.check("a click on an item leaves it as well", !field().isFocused() && MC.player.containerMenu.getCarried().is(Items.EMERALD)));
        clickAt(own(10), 0);
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        waitFor("escape closes the window", () -> MC.screen == null);
        s.act("chat off", () -> MC.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN));
        s.act("tell the server", () -> MC.options.broadcastOptions());
        open();
        clickAt(FIELD, 0);
        withAlex("alex writes", bot -> bot.say("can you read this"));
        s.pause(20);
        s.act("no chat", () -> s.check("no chat here either: " + talk(), talk().isEmpty() && !field().isFocused()));
        s.act("chat on", () -> { MC.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.FULL); MC.options.broadcastOptions(); });
    }

    private static int scroll() {
        return (int) Mods.get(MC.screen, "scroll");
    }

    private static String topRow() {
        List<?> rows = (List<?>) Mods.get(MC.screen, "rows");
        return ((com.drehverschluss.tradescope.network.swap.SwapTalk) Mods.call(rows.get((int) Mods.call(MC.screen, "firstRow")), "line")).text();
    }

    /** Lines of Alex, without the brake against spam. */
    private static void lines(int from, int to) {
        onServer("lines " + from + " to " + to, player -> {
            for (int i = from; i < to; i++) {
                ((com.drehverschluss.tradescope.platform.services.INetworkHelper) com.drehverschluss.tradescope.platform.Services.NETWORK).sendToPlayer(player,
                    new com.drehverschluss.tradescope.network.swap.SwapTalk(alex.swapId(), com.drehverschluss.tradescope.network.swap.SwapTalk.Kind.SAID, false, "line " + i, ItemStack.EMPTY, 0, -1));
            }
        });
        waitFor("they are here", () -> !swap().lines().isEmpty() && swap().lines().getLast().text().equals("line " + (to - 1)));
        s.pause(2);
    }

    private static void reading() {
        open();
        see("nothing to scroll: no bar", () -> Mods.call(MC.screen, "maxScroll"), 0);
        clickAt(theirs(0), 0);
        waitFor("a link", () -> talk().size() == 1);
        lines(0, 30);
        see("at the end", SwapClientTests::scroll, 0);
        at(() -> new int[] {100, 110});
        s.act("wheel", () -> { for (int i = 0; i < 5; i++) wheel(1); });
        see("scrolled up", SwapClientTests::scroll, 5);
        String[] top = new String[1];
        s.act("remember", () -> top[0] = topRow());
        lines(30, 33);
        s.act("stays", () -> {
            s.same("new lines do not move what is being read", topRow(), top[0]);
            s.same("the small sign is there", Mods.get(MC.screen, "unread"), true);
        });
        shot("chat_unread");
        clickAt(() -> new int[] {240, 102 + (int) Mods.call(MC.screen, "chatRows") * 11 - 5}, 0);
        see("a click on it goes to the end", () -> scroll() + " " + Mods.get(MC.screen, "unread"), "0 false");
        // drag the bar to the top: the item link is still alive there
        at(() -> new int[] {267, 102 + (int) Mods.call(MC.screen, "chatRows") * 11 - 3});
        s.act("press", () -> button(0, true));
        at(() -> new int[] {267, 95});
        s.act("let go", () -> button(0, false));
        see("the bar at the top", () -> scroll() == (int) Mods.call(MC.screen, "maxScroll"), true);
        at(() -> new int[] {50, 107});
        s.pause(4);
        s.act("link", () -> s.check("the item further up has its tooltip: " + tooltip, tooltip.getFirst().equals("Diamond Sword") && tooltip.stream().anyMatch(line -> line.contains("Sharpness"))));
        at(NOWHERE);
        lines(33, 150);
        s.act("a hundred lines", () -> s.check("only the last hundred are kept: " + swap().lines().size() + " from " + topRow(), swap().lines().size() == 100 && topRow().equals("line 50")));
        s.act("write", () -> { key(GLFW.GLFW_KEY_ENTER); ClientInput.type("me"); key(GLFW.GLFW_KEY_ENTER); });
        s.pause(2);
        see("writing goes to the end", SwapClientTests::scroll, 0);
    }

    private static void noTrace() {
        open();
        see("a new trade begins empty", () -> talk().toString(), "[]");
        s.act("write", () -> { key(GLFW.GLFW_KEY_ENTER); ClientInput.type("my " + SECRET); key(GLFW.GLFW_KEY_ENTER); });
        withAlex("alex writes", bot -> bot.say("his " + SECRET));
        waitFor("both lines", () -> talk().size() == 2 && talk().containsAll(List.of("You: my " + SECRET, "Alex: his " + SECRET)));
        java.lang.ref.WeakReference<?>[] old = new java.lang.ref.WeakReference<?>[1];
        s.act("remember", () -> old[0] = new java.lang.ref.WeakReference<>(swap()));
        s.act("close", () -> { key(GLFW.GLFW_KEY_ESCAPE); key(GLFW.GLFW_KEY_ESCAPE); });
        waitFor("closed", () -> MC.screen == null);
        s.act("no trace", () -> {
            s.check("not in the normal chat", chatLines().stream().noneMatch(line -> line.contains(SECRET)));
            s.check("not in its history", MC.gui.getChat().getRecentChat().stream().noneMatch(line -> line.contains(SECRET)));
            s.check("the client keeps no trade", Mods.get(ClientSwap.class, "current") == null);
            List<String> found = new ArrayList<>();
            try (var files = Files.walk(MC.gameDirectory.toPath())) {
                for (var file : files.filter(Files::isRegularFile).filter(path -> !path.toString().endsWith(".jar") && !path.toString().endsWith(".png") && !path.toString().endsWith(".lock")).toList()) {
                    if (new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1).contains(SECRET)) found.add(file.toString());
                }
            } catch (IOException | java.io.UncheckedIOException e) {
                TestMod.LOG.info("[INFO] not every file can be read: {}", e.toString());
            }
            s.same("in no file of the game, logs and world included", found, List.of());
            s.check("the log was among them", Files.exists(MC.gameDirectory.toPath().resolve("logs/latest.log")));
        });
    }

    // ---------------------------------------------------------------- clicks, mods and endings

    private static int tried;

    private static void everyClick() {
        open();
        Map<String, Supplier<int[]>> places = new LinkedHashMap<>();
        places.put("own item", own(10));
        places.put("own hotbar", own(0));
        places.put("empty slot", own(14));
        places.put("item of the other one", theirs(0));
        places.put("empty slot of the other one", theirs(3));
        places.put("own offer", given(0, true));
        places.put("other offer", given(0, false));
        places.put("chat", () -> new int[] {100, 107});
        places.put("field", FIELD);
        places.put("trade button", TRADE_BUTTON);
        places.put("border", () -> new int[] {3, 100});
        places.put("outside", () -> new int[] {-15, 60});
        withAlex("something there", bot -> bot.offer(35, 5));
        s.act("start", () -> { tried = 0; total[0] = server(player -> PlainInventoryTests.total(player) + PlainInventoryTests.total(alex.player(), false)); order[0] = slots() + MC.player.containerMenu.getCarried(); });
        places.forEach((place, at) -> {
            for (int[] held : new int[][] {{}, {SHIFT}, {GLFW.GLFW_KEY_LEFT_CONTROL}, {SHIFT, GLFW.GLFW_KEY_LEFT_ALT}}) {
                for (int button = 0; button < 5; button++) {
                    if (button == 3 && Mods.loaded("quark")) continue; // the back key of Quark closes every window
                    int b = button;
                    combination(place, at, "click " + b, held, () -> { click(b); click(b); });
                    if (b < 3) combination(place, at, "drag " + b, held, () -> { button(b, true); for (int slot : new int[] {10, 11, 14, 25}) { int[] to = own(slot).get(); move(to[0], to[1]); } int[] to = theirs(3).get(); move(to[0], to[1]); button(b, false); });
                }
                combination(place, at, "wheel", held, () -> { wheel(1); wheel(-1); });
                combination(place, at, "keys", held, () -> { for (int key : new int[] {GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_9, GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_UP}) key(key); });
            }
        });
        s.act("release", () -> hold());
        quiet(20);
        agree("after all clicks");
        s.act("count", () -> { s.check(tried + " combinations tried", tried > 400); s.same("items of both after all clicks", both(), before); });
    }

    /** All items of both, and how they lie in the own inventory. */
    private static final String[] total = new String[1], order = new String[1];

    private static void restock() {
        server(player -> {
            player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
            player.inventoryMenu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();
            stock(player);
            player.inventoryMenu.sendAllDataToRemote();
            return null;
        });
    }

    private static void combination(String place, Supplier<int[]> at, String what, int[] held, Runnable action) {
        s.act("prepare", () -> { if (!(MC.screen instanceof SwapScreen)) return; MC.screen.setFocused(null); hold(held); int[] p = at.get(); move(p[0], p[1]); watch(); });
        s.pause(1);
        s.act(what, () -> { if (MC.screen instanceof SwapScreen) action.run(); });
        s.pause(1);
        s.act("check", () -> {
            tried++;
            String name = what + " on " + place + " with " + java.util.Arrays.toString(held);
            if (!(MC.screen instanceof SwapScreen)) s.check(name + ": the window is still open, now " + MC.screen, false);
            if (sent().contains("tradescope:swap_confirm") && !place.equals("trade button")) s.check(name + ": nobody has agreed to anything", false);
            String now = server(player -> PlainInventoryTests.total(player) + PlainInventoryTests.total(alex.player(), false));
            if (!now.equals(total[0])) s.check(name + ": " + total[0] + " became " + now, false);
        });
        s.step("again", () -> { if (MC.screen instanceof SwapScreen && !(slots() + MC.player.containerMenu.getCarried()).equals(order[0])) restock(); }, () -> ghosts() == null && MC.player.containerMenu.getCarried().isEmpty());
    }

    /** Only the own 36 slots can be found by other mods, with the numbers the server uses for them. */
    private static void reachable() {
        for (String style : List.of("vanilla", "hudscope")) {
            style(style);
            open();
            s.act("slots", () -> {
                Map<Integer, Integer> found = new java.util.TreeMap<>();
                for (double x = 0; x < MC.screen.width; x += 2) for (double y = 0; y < MC.screen.height; y += 2) {
                    Slot slot = (Slot) Mods.call(MC.screen, "findSlot", x, y);
                    if (slot != null) found.put(slot.index, slot.getContainerSlot());
                }
                s.check(style + ": 36 slots, all my own: " + found.keySet(), found.size() == 36 && found.keySet().stream().allMatch(index -> index >= 9 && index < 45));
                s.check(style + ": the same numbers as on the server", server(player -> found.entrySet().stream().allMatch(one -> player.inventoryMenu.getSlot(one.getKey()).getContainerSlot() == one.getValue())));
                var screen = (SwapScreen) MC.screen;
                s.check(style + ": the window fits: " + screen.getGuiTop() + " " + screen.getYSize() + " of " + screen.height, screen.getGuiTop() >= 0 && screen.getGuiTop() + screen.getYSize() <= screen.height);
                for (var child : screen.children()) {
                    if (child.getClass().getName().startsWith("com.drehverschluss.") || child.getClass().getName().contains("violetmoon")) continue; // the one of Quark has its place in the line above the inventory
                    var place = child.getRectangle();
                    s.check(style + ": a button of another mod covers nothing: " + child.getClass().getName(), place.right() <= screen.getGuiLeft() || place.left() >= screen.getGuiLeft() + screen.getXSize() || place.bottom() <= screen.getGuiTop() || place.top() >= screen.getGuiTop() + screen.getYSize());
                }
            });
        }
        style("vanilla");
    }

    private static void mods() {
        if (Mods.loaded("inventorysorter")) {
            open();
            one(10);
            one(25);
            waitFor("known", () -> !swap().isWaiting());
            String[] old = new String[1];
            int[] state = new int[1];
            s.act("remember", () -> { old[0] = slots(); state[0] = swap().view().state(); });
            clickAt(own(22), 2);
            long[] since = new long[1];
            waitFor("sorted", () -> !slots().equals(old[0]));
            s.act("clock", () -> since[0] = System.nanoTime());
            // The server says it at its next look, a few ticks later. If it never does, this step fails.
            waitFor("told the new slots", () -> swap().own().stream().allMatch(use -> ItemStack.isSameItem(MC.player.getInventory().getItem(use.slot()), use.item())));
            s.act("clock", () -> TestMod.LOG.info("[INFO] new slots after {} ms", (System.nanoTime() - since[0]) / 1_000_000));
            s.pause(20);
            s.act("sorted", () -> {
                s.same("the offer follows Inventory Sorter", places(true), "[1 minecraft:emerald, 1 minecraft:cobblestone]");
                s.same("and it is no change", swap().view().state(), state[0]);
                s.check("with the new slots", swap().own().stream().allMatch(use -> ItemStack.isSameItem(MC.player.getInventory().getItem(use.slot()), use.item())));
            });
            clickAt(theirs(10), 2);
            quiet(20);
            s.act("other inventory", () -> s.check("nothing of the other one is sorted", server(player -> alex.item(0).is(Items.DIAMOND_SWORD) && alex.item(35).is(Items.DIAMOND))));
        }
        if (Mods.loaded("trashslot")) {
            open();
            one(29);
            waitFor("known", () -> !swap().isWaiting());
            at(own(29));
            s.act("delete", () -> key(GLFW.GLFW_KEY_DELETE));
            quiet(100);
            s.act("deleted", () -> s.same("what is deleted is no longer offered", places(true).equals("[]"), MC.player.getInventory().getItem(29).isEmpty()));
            at(theirs(0));
            s.act("delete there", () -> { key(GLFW.GLFW_KEY_DELETE); });
            quiet(50);
            s.act("other inventory", () -> s.check("nothing of the other one is deleted", server(player -> alex.item(0).is(Items.DIAMOND_SWORD))));
            agree("after deleting");
        }
        if (Mods.loaded("sophisticatedbackpacks")) {
            open();
            onServer("a backpack", player -> player.getInventory().setItem(14, new ItemStack(Mods.item("sophisticatedbackpacks:backpack"))));
            waitFor("backpack", () -> !MC.player.getInventory().getItem(14).isEmpty());
            s.act("open it", () -> { int[] at = own(14).get(); move(at[0], at[1]); });
            s.pause(2);
            s.act("open it", () -> key(GLFW.GLFW_KEY_B));
            quiet(100);
            s.act("backpack", () -> s.check("it stays closed and the trade goes on: " + MC.screen, MC.screen instanceof SwapScreen && server(player -> { alex.read(); return alex.client.ended == null; })));
            s.act("write", () -> key(GLFW.GLFW_KEY_ENTER));
            s.act("type a b", () -> { key(GLFW.GLFW_KEY_B); type("b"); });
            see("a letter in the chat is a letter", () -> ((net.minecraft.client.gui.components.EditBox) Mods.get(MC.screen, "chat")).getValue(), "b");
        }
        if (Mods.loaded("jei") || Mods.loaded("roughlyenoughitems") || Mods.loaded("emi")) {
            open();
            s.act("the list leaves the window free", () -> {
                var window = (SwapScreen) MC.screen;
                List<String> covered = new ArrayList<>();
                int entries = 0;
                for (int y = 2; y < MC.screen.height; y += 9) for (int x = 2; x < MC.screen.width; x += 9) {
                    ItemListTests.point(x, y);
                    if (ItemListTests.listed(x, y) == null) continue;
                    entries++;
                    if (x >= window.getGuiLeft() && x < window.getGuiLeft() + window.getXSize() && y >= window.getGuiTop() && y < window.getGuiTop() + window.getYSize()) covered.add(x + "," + y);
                }
                s.check("the list is there: " + entries, entries > 10);
                s.same("covered by the list", covered, List.of());
            });
            Screen[] window = new Screen[1];
            at(theirs(22));
            s.pause(10);
            s.act("recipes of an item of the other one", () -> { window[0] = MC.screen; key(GLFW.GLFW_KEY_U); });
            waitFor("recipes", () -> MC.screen != window[0] && MC.screen != null);
            withAlex("alex goes on", bot -> bot.offer(35, 2));
            s.pause(20);
            s.act("back", () -> key(GLFW.GLFW_KEY_ESCAPE));
            waitFor("back in the trade", () -> MC.screen == window[0]);
            see("it went on meanwhile", () -> places(false), "[2 minecraft:diamond]");
        }
    }

    private static void endings() {
        Map<String, Consumer<net.minecraft.server.level.ServerPlayer>> events = new LinkedHashMap<>();
        events.put("Alex was hurt, trade cancelled.", player -> { Mods.set(alex.player(), net.minecraft.server.level.ServerPlayer.class, "spawnInvulnerableTime", 0); alex.player().invulnerableTime = 0; alex.player().hurt(player.damageSources().generic(), 1); });
        events.put("Alex has cancelled the trade.", player -> alex.leave());
        events.put("Too far away, trade cancelled.", player -> alex.player().teleportTo(player.serverLevel(), player.getX() + 12, player.getY(), player.getZ(), 0, 0));
        events.forEach((text, event) -> {
            open();
            onServer(text, event);
            waitFor("closed", () -> MC.screen == null);
            s.act("reason", () -> s.check("the reason is in the chat: " + text, chatLines().getFirst().equals(text)));
        });
        open();
        one(10);
        clickAt(own(9), 0);
        s.act("the inventory key closes it, also with something at the mouse", () -> key(GLFW.GLFW_KEY_E));
        waitFor("closed", () -> MC.screen == null);
        agree("after closing");
        s.act("count", () -> s.same("nothing has moved", both(), before));
    }
}
