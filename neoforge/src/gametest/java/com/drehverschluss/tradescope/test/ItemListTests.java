package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.EditorClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTargetScreen;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.ItemWindow;
import com.drehverschluss.tradescope.client.screen.MerchantWindow;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.lwjgl.glfw.GLFW;

/** P with a real client: items from the lists of JEI, REI or EMI, whichever is there. All of them have to pass the very same tests. */
final class ItemListTests {
    private static final int SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT, CTRL = GLFW.GLFW_KEY_LEFT_CONTROL, ALT = GLFW.GLFW_KEY_LEFT_ALT;
    private static final String JEI = "mezz.jei.common.Internal", EMI = "dev.emi.emi.", REI = "me.shedaniel.rei.api.client.";
    private static Script s;
    private static String mod;
    private static Screen window;
    private static String drafted;
    private static long pressedAt;
    private static ItemStack taken = ItemStack.EMPTY;

    private ItemListTests() {}

    static void script(Script script) {
        s = script;
        EditorClientTests.use(script);
        ClientTests.use(script);
        mod = Mods.loaded("emi") ? "emi" : Mods.loaded("roughlyenoughitems") ? "rei" : Mods.loaded("jei") ? "jei" : "none";
        s.act("mod", () -> TestMod.LOG.info("[INFO] list: {}", mod));
        s.pause(60);
        if (mod.equals("none")) {
            s.act("no list", () -> s.check("a list to test", false));
            return;
        }
        Map<String, Runnable> parts = new LinkedHashMap<>();
        parts.put("items", () -> { ready(false); dragging(); amounts(); withData(); bookmarks(); noItem(); nowhere(); notNow(); });
        parts.put("cheat", () -> { ready(true); cheating(); cheatedPattern(); cheatKeys(); unknownVersion(); });
        for (String window : List.of("editor", "mystery", "goods")) parts.put("hand_" + window, () -> withAnItemInTheHand(window));
        parts.put("between", () -> { ready(true); keysBetween(); s.act("off", () -> cheat(false)); });
        parts.put("keys", () -> { ready(false); typing(); recipes(); recipesInTheTradeWindow(); answerBehindRecipes(); });
        parts.put("leaving", () -> { ready(false); interrupted(); });
        parts.put("conditions", () -> { ready(false); conditions(); });
        parts.put("name", ItemListTests::name);
        parts.put("stall", ItemListTests::stall);
        parts.put("money", ItemListTests::money);
        parts.put("gambler", ItemListTests::gambler);
        parts.put("coins", ItemListTests::coins);
        parts.put("worlds", ItemListTests::worlds);
        List<String> only = List.of(System.getProperty("tradescope.only", "").split(","));
        parts.forEach((name, part) -> { if (only.stream().anyMatch(name::startsWith)) part.run(); });
    }

    /** The hint names the mod whose list is really there, in the editor and in the own shop. */
    private static void name() {
        String name = mod.toUpperCase(java.util.Locale.ROOT), line = "Or drag one over from " + name + ".";
        ready(false);
        s.act("the name", () -> s.same("the mod that is there", com.drehverschluss.tradescope.client.items.ItemLists.name(), name));
        Supplier<int[]> plus = EditorClientTests.row(2);
        at(plus);
        s.act("the hint", () -> {
            List<net.minecraft.network.chat.Component> lines = (List<net.minecraft.network.chat.Component>) Mods.call(MC.screen, "hintAt", plus.get()[0], plus.get()[1]);
            s.check("in the editor: " + lines, lines.stream().filter(one -> one.getString().contains("drag")).map(net.minecraft.network.chat.Component::getString).toList().equals(List.of(line)));
        });
        shot("list_name_" + mod);
        StallClientTests.with(s);
        StallClientTests.place(5, null);
        StallClientTests.sellMyself();
        waitFor("the list is loaded", ItemListTests::loaded);
        s.act("in the own shop", () -> {
            List<?> lines = (List<?>) Mods.call(StallClientTests.sellPage().getClass(), "pattern", (Object) new net.minecraft.network.chat.Component[] {net.minecraft.network.chat.Component.literal("x")});
            s.check("in the own shop: " + lines, lines.size() == 2 && ((net.minecraft.network.chat.Component) lines.getLast()).getString().equals(line));
        });
    }

    // ---------------------------------------------------------------- the own market stall

    private static String notes() {
        StringBuilder text = new StringBuilder();
        for (Object entry : (List<?>) Mods.get(StallClientTests.sellPage(), "entries")) {
            Object note = Mods.call(entry, "note");
            text.append((boolean) Mods.call(entry, "buys") ? "wants " : "sells ").append(Mods.call(note, "amount")).append(' ').append(((ItemStack) Mods.call(note, "item")).getItem()).append(" for ").append(Mods.call(note, "price")).append("; ");
        }
        return text.toString().replace("minecraft:", "").trim();
    }

    private static ItemStack stallHeld() {
        return (ItemStack) Mods.get(StallClientTests.sellPage(), "pattern");
    }

    /** A coin out of the list becomes an amount in the price of the own shop. It never is a real coin, and never money in the purse. */
    private static void money() {
        StallClientTests.with(s);
        s.act("coins", () -> server(player -> { CoinTests.on(player.server); return null; }));
        StallClientTests.place(5, null);
        s.act("goods", () -> server(player -> { player.getInventory().setItem(9, new ItemStack(Items.IRON_INGOT, 50)); CoinTests.purse(player, 1234); return null; }));
        s.pause(20);
        StallClientTests.sellMyself();
        waitFor("the list is loaded", ItemListTests::loaded);
        s.pause(60);
        s.act("cheat mode", () -> cheat(false));
        search("coin");
        StallClientTests.carry(9, StallClientTests.line("goods"));
        String[] real = new String[1];
        Supplier<String> all = () -> StallClientTests.everything() + server(player -> CoinTests.purse(player));
        s.act("count", () -> real[0] = all.get());
        Supplier<String> price = () -> server(player -> { var row = StallClientTests.stall(player).shop().rows().getFirst(); return row.money() + " " + row.price(); });
        drag(inList(CoinTests.coin(com.drehverschluss.tradescope.coin.Coins.GOLD)), StallClientTests.PRICE);
        StallClientTests.press(StallClientTests.SAVE);
        s.pause(5);
        see("a gold coin out of the list", price::get, "100 []");
        drag(inList(CoinTests.coin(com.drehverschluss.tradescope.coin.Coins.SILVER)), StallClientTests.PRICE);
        StallClientTests.press(StallClientTests.SAVE);
        s.pause(5);
        see("a silver coin on top or instead", () -> price.get().equals("110 []") || price.get().equals("10 []"), true);
        for (var place : List.of(StallClientTests.line("goods"), StallClientTests.line(0), StallClientTests.GOODS)) drag(inList(CoinTests.coin(com.drehverschluss.tradescope.coin.Coins.GOLD)), place);
        shot("list_money_" + mod);
        s.act("cheat mode", () -> cheat(true));
        s.act("remember", () -> window = MC.screen);
        at(inList(CoinTests.coin(com.drehverschluss.tradescope.coin.Coins.GOLD)));
        s.act("cheat", () -> click(0));
        s.pause(2);
        clickAt(StallClientTests.line("goods"), 0);
        s.act("empty hand", () -> { if (!stallHeld().isEmpty()) key(GLFW.GLFW_KEY_ESCAPE); });
        quiet(20);
        s.act("nothing real", () -> s.same("everything real, and the purse", all.get(), real[0]));
        s.act("off", () -> { cheat(false); server(player -> { CoinTests.off(player.server); return null; }); });
        search("");
    }

    /** Wanted items and prices come out of the list, goods never do. */
    private static void stall() {
        StallClientTests.with(s);
        StallClientTests.place(5, null);
        s.act("goods", () -> server(player -> { player.getInventory().setItem(9, new ItemStack(Items.IRON_INGOT, 50)); player.getInventory().setItem(20, new ItemStack(Items.COBBLESTONE, 7)); return null; }));
        s.pause(20);
        StallClientTests.sellMyself();
        waitFor("the list is loaded", ItemListTests::loaded);
        s.pause(60);
        s.act("cheat mode", () -> cheat(false));
        search("diamond");
        overlap("stall");
        StallClientTests.carry(9, StallClientTests.line("goods"));
        String[] real = new String[1];
        s.act("count", () -> real[0] = StallClientTests.everything());
        grab(inList(Items.DIAMOND));
        s.act("glow", () -> s.check("only patterns: " + ((ItemTargetScreen) MC.screen).itemTargets().size(), ((ItemTargetScreen) MC.screen).itemTargets().size() == 2));
        at(StallClientTests.line("wish"));
        shot("list_stall_drag_" + mod);
        s.act("let go", () -> button(0, false));
        s.pause(3);
        see("wanted", ItemListTests::notes, "sells 1 iron_ingot for []; wants 1 diamond for [];");
        drag(inList(Items.DIAMOND_SWORD), StallClientTests.PRICE);
        see("what the stall pays", ItemListTests::notes, "sells 1 iron_ingot for []; wants 1 diamond for [1 diamond_sword];");
        clickAt(StallClientTests.line(0), 0);
        for (var place : List.of(StallClientTests.line("goods"), StallClientTests.line(0), StallClientTests.GOODS)) {
            drag(inList(Items.DIAMOND), place);
            see("never as goods", ItemListTests::notes, "sells 1 iron_ingot for []; wants 1 diamond for [1 diamond_sword];");
        }
        drag(inList(Items.DIAMOND), StallClientTests.PRICE);
        StallClientTests.turnWheel(StallClientTests.PRICE, 2);
        drag(inList(Items.DIAMOND_BLOCK), StallClientTests.PRICE);
        see("a price keeps its number", ItemListTests::notes, "sells 1 iron_ingot for [3 diamond_block]; wants 1 diamond for [1 diamond_sword];");
        StallClientTests.press(StallClientTests.SAVE);
        s.act("nothing real", () -> s.same("everything real after dragging", StallClientTests.everything(), real[0]));
        // Recipes, and back to the same window
        for (Supplier<int[]> place : List.of(StallClientTests.line(0), StallClientTests.GOODS, StallClientTests.PRICE, (Supplier<int[]>) () -> slot(20))) {
            at(place);
            s.act("remember", () -> window = MC.screen);
            s.act("key", () -> key(GLFW.GLFW_KEY_U));
            waitFor("recipes", () -> MC.screen != window);
            s.pause(5);
            s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
            waitFor("back", () -> MC.screen == window);
            s.pause(3);
        }
        // Cheat mode: a pattern at the pointer, never a real item
        s.act("cheat mode", () -> cheat(true));
        for (int[] held : new int[][] {{}, {SHIFT}, {CTRL}, {ALT}}) for (int button = 0; button < 3; button++) for (var place : List.of(StallClientTests.line("goods"), StallClientTests.GOODS)) {
            int b = button;
            at(inList(Items.DIAMOND));
            s.act("cheat", () -> { hold(held); click(b); hold(); });
            s.pause(2);
            s.act("back", () -> { if (MC.screen != window && MC.screen != null) key(GLFW.GLFW_KEY_ESCAPE); });
            waitFor("back", () -> MC.screen == window);
            clickAt(place, 0);
            s.act("empty hand", () -> { if (!stallHeld().isEmpty()) key(GLFW.GLFW_KEY_ESCAPE); });
            waitFor("answer", StallClientTests::idle);
            s.pause(2);
            StallClientTests.putDown(9); // without a pattern the goods are taken like out of a chest
        }
        // A click in the list never throws away or deletes what is in the hand
        for (int[] held : new int[][] {{}, {SHIFT}, {CTRL}, {ALT}}) for (int button = 0; button < 2; button++) {
            int b = button;
            clickAt(() -> slot(20), 0);
            at(inList(Items.DIAMOND));
            s.act("cheat with something in the hand", () -> { hold(held); click(b); hold(); });
            quiet(20);
            see("still in the hand after button " + button + " with " + held.length + " keys", () -> server(player -> player.containerMenu.getCarried().toString()), "7 minecraft:cobblestone");
            StallClientTests.putDown(20);
        }
        quiet(20);
        see("nothing has changed", ItemListTests::notes, "sells 1 iron_ingot for [3 diamond_block]; wants 1 diamond for [1 diamond_sword];");
        s.act("nothing real", () -> s.same("everything real after cheating", StallClientTests.everything(), real[0]));
        s.act("off", () -> cheat(false));
        // Conditions: a sword opens the page, and the example and the picture come out of the list too
        search("diamond");
        drag(inList(Items.DIAMOND_SWORD), StallClientTests.line("wish"));
        Supplier<Object> page = () -> Mods.get(StallClientTests.sellPage(), "page");
        Supplier<String> wish = () -> page.get() == null ? "no page" : String.valueOf(((com.drehverschluss.tradescope.client.editor.MatchDraft) Mods.get(page.get(), "draft")).wish()).replace('"', '\'');
        see("exactly this sword", wish::get, "null");
        clickAt(() -> new int[] {118, 52 + 13 * (int) ((List<?>) Mods.call(page.get(), "lines")).stream().takeWhile(line -> !((com.drehverschluss.tradescope.client.editor.MatchDraft.Row) Mods.call(line, "row")).property.isDurability()).count() + 5}, 0);
        see("with a condition", wish::get, "{'match':'minecraft:diamond_sword','with':{'durability':'100+'}}");
        drag(inList(Items.DIAMOND_PICKAXE), ConditionClientTests.SAMPLE);
        see("another example", wish::get, "{'match':'minecraft:diamond_pickaxe','with':{'durability':'100+'}}");
        shot("list_stall_conditions_" + mod);
        clickAt(ConditionClientTests.SAMPLE, 0);
        drag(inList(Items.DIAMOND), () -> new int[] {150, 70});
        see("another picture", wish::get, "{'icon':{'item':'minecraft:diamond'},'match':'minecraft:diamond_pickaxe','with':{'durability':'100+'}}");
        s.act("nothing real", () -> s.same("everything real after choosing conditions", StallClientTests.everything(), real[0]));
    }

    // ---------------------------------------------------------------- the three mods

    static void cheat(boolean on) {
        switch (mod) {
            case "jei" -> Mods.call(Mods.call(Mods.type(JEI), "getClientToggleState"), "setCheatItemsEnabled", on);
            case "rei" -> Mods.call(Mods.call(Mods.type(REI + "config.ConfigObject"), "getInstance"), "setCheating", on);
            // In creative mode it is on without a setting, and only certain clicks give items. So that is the normal case here.
            default -> Mods.set(null, Mods.type(EMI + "config.EmiConfig"), "cheatMode", emiMode(on));
        }
    }

    private static Object emiMode(boolean on) {
        Class<?> type = Mods.get(Mods.type(EMI + "config.EmiConfig"), "cheatMode").getClass();
        for (Object value : type.getEnumConstants()) if (((Enum<?>) value).name().equals(on ? "TRUE" : "CREATIVE")) return value;
        throw new IllegalStateException("no cheat mode in " + type);
    }

    static void search(String text) {
        s.act("search " + text, () -> {
            switch (mod) {
                case "jei" -> Mods.call(Mods.call(jei(), "getIngredientFilter"), "setFilterText", text);
                case "rei" -> Mods.call(Mods.call(Mods.call(Mods.type(REI + "REIRuntime"), "getInstance"), "getSearchTextField"), "setText", text);
                default -> Mods.call(Mods.type(EMI + "api.EmiApi"), "setSearchText", text);
            }
        });
        s.pause(40);
    }

    private static String searched() {
        return (String) switch (mod) {
            case "jei" -> Mods.call(Mods.call(jei(), "getIngredientFilter"), "getFilterText");
            case "rei" -> Mods.call(Mods.call(Mods.call(Mods.type(REI + "REIRuntime"), "getInstance"), "getSearchTextField"), "getText");
            default -> Mods.call(Mods.type(EMI + "api.EmiApi"), "getSearchText");
        };
    }

    private static Object jei() {
        return Mods.call(Mods.call(Mods.type(JEI), "getJeiRuntime"), "getGuiRuntime");
    }

    private static boolean loaded() {
        return switch (mod) {
            case "jei" -> ((java.util.Optional<?>) Mods.call(Mods.type(JEI), "getOptionalJeiRuntime")).isPresent();
            case "rei" -> !(boolean) Mods.call(Mods.type("me.shedaniel.rei.api.common.plugins.PluginManager"), "areAnyReloading");
            default -> (boolean) Mods.call(Mods.type(EMI + "runtime.EmiReloadManager"), "isLoaded");
        };
    }

    /** Middle of the search field on the screen. */
    private static int[] searchField() {
        Object field = switch (mod) {
            case "jei" -> Mods.call(Mods.get(Mods.call(jei(), "getIngredientListOverlay"), "searchField"), "getArea");
            case "rei" -> Mods.call(Mods.call(Mods.call(Mods.type(REI + "REIRuntime"), "getInstance"), "getSearchTextField"), "getBounds");
            default -> Mods.get(Mods.type(EMI + "screen.EmiScreenManager"), "search");
        };
        return new int[] {measure(field, "getX") + measure(field, "getWidth") / 2, measure(field, "getY") + measure(field, "getHeight") / 2};
    }

    private static int measure(Object target, String name) {
        return ((Number) Mods.call(target, name)).intValue();
    }

    // ---------------------------------------------------------------- the shop of the gambler

    private static boolean isHisShop(ItemStack stack) {
        return stack.is(com.drehverschluss.tradescope.stall.Stalls.item) && com.drehverschluss.tradescope.gambler.GamblerShop.kind(stack).equals("tradescope:gambler");
    }

    private static boolean isHisEgg(ItemStack stack) {
        return stack.is(com.drehverschluss.tradescope.gambler.GamblerCommand.egg);
    }

    /** His egg comes and goes with him, in the list and in the creative inventory. */
    private static void egg(boolean there) {
        search("");
        search("gambler");
        s.act("egg", () -> s.check("his egg in the list: " + there, (find(ItemListTests::isHisEgg, 0) != null) == there));
        s.act("tab", () -> {
            // What the game does when somebody opens the creative inventory: with REI nobody has filled it before
            net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(MC.getConnection().enabledFeatures(), false, MC.getConnection().registryAccess());
            s.check("his egg in the creative inventory: " + there, net.minecraft.world.item.CreativeModeTabs.allTabs().stream().anyMatch(tab -> tab.getDisplayItems().stream().anyMatch(ItemListTests::isHisEgg)) == there);
        });
        search("");
        search("shop");
    }

    private static void turn(boolean on) {
        s.act("the gambler comes: " + on, () -> server(player -> { com.drehverschluss.tradescope.config.ServerConfig.GAMBLER.set(on ? com.drehverschluss.tradescope.config.ServerConfig.Extra.ON : com.drehverschluss.tradescope.config.ServerConfig.Extra.OFF); return null; }));
        waitFor("the client knows it", () -> com.drehverschluss.tradescope.client.ClientGamblerShop.isThere() == on);
        s.pause(20);
        waitFor("the list is loaded", ItemListTests::loaded);
        s.pause(60);
        search("");
        search("shop");
    }

    /** One item more in the list and one recipe, as long as he comes. Without joining the world again. */
    private static void gambler() {
        trade(1, "farmer", FARMER);
        waitFor("the list is loaded", ItemListTests::loaded);
        s.pause(60);
        s.act("cheat mode", () -> cheat(false));
        search("shop");
        s.act("not without him", () -> s.check("his shop is in the list although he never comes", find(ItemListTests::isHisShop, 0) == null));
        egg(false);
        s.act("the usual one", () -> s.check("the usual shop is in the list", find(stack -> stack.is(com.drehverschluss.tradescope.stall.Stalls.item), 0) != null));
        for (int i = 0; i < 2; i++) {
            turn(true);
            egg(true);
            s.act("his shop", () -> s.check("his shop is in the list", find(ItemListTests::isHisShop, 0) != null));
            at(inList(ItemListTests::isHisShop));
            s.act("key", () -> key(GLFW.GLFW_KEY_R));
            waitFor("his recipe", () -> MC.screen != null && !(MC.screen instanceof MerchantWindow));
            s.pause(20);
            shot("recipe_gambler_" + mod + (i == 0 ? "" : "_again"));
            s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
            waitFor("back", () -> MC.screen instanceof MerchantWindow);
            s.pause(30); // REI moves its list once more
            // What the usual shop is good for: it is part of that recipe
            at(inList(stack -> stack.is(com.drehverschluss.tradescope.stall.Stalls.item) && !isHisShop(stack)));
            s.act("key", () -> key(GLFW.GLFW_KEY_U));
            waitFor("uses of the usual shop", () -> MC.screen != null && !(MC.screen instanceof MerchantWindow));
            s.pause(20);
            shot("recipe_gambler_use_" + mod);
            s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
            waitFor("back", () -> MC.screen instanceof MerchantWindow);
            turn(false);
            egg(false);
            s.act("gone", () -> s.check("his shop stays in the list", find(ItemListTests::isHisShop, 0) == null));
        }
        s.act("usual", () -> server(player -> { com.drehverschluss.tradescope.config.ServerConfig.GAMBLER.set(com.drehverschluss.tradescope.config.ServerConfig.Extra.AUTOMATIC); return null; }));
        search("");
    }

    private static java.nio.file.Path ofTheWorld(String world) {
        return MC.gameDirectory.toPath().resolve("saves").resolve(world).resolve("serverconfig/tradescope-server.toml");
    }

    /** The money of a world as its own file says it. */
    private static void write(String world, String money) {
        try {
            java.nio.file.Files.createDirectories(ofTheWorld(world).getParent());
            java.nio.file.Files.writeString(ofTheWorld(world), "[extras]\n\tpreset = \"VANILLA\"\n[money]\n\tcurrency = \"" + money + "\"\n");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void inTheList(String where, boolean coins) {
        s.act("money", () -> s.same(where + ", coins", com.drehverschluss.tradescope.trade.Currency.current().hasPurse(), coins));
        trade(1, "farmer", FARMER);
        waitFor("the list is loaded", ItemListTests::loaded);
        s.pause(100);
        search("");
        search("coin");
        for (var id : List.of(com.drehverschluss.tradescope.coin.Coins.BRONZE, com.drehverschluss.tradescope.coin.Coins.SILVER, com.drehverschluss.tradescope.coin.Coins.GOLD))
            s.act("" + id, () -> s.same(where + ", " + id + " is in the list", find(stack -> stack.is(CoinTests.coin(id)), 0) != null, coins));
        s.act("the window", () -> s.same(where + ", the window pays with", ((com.drehverschluss.tradescope.client.TradeTable) Mods.get(MC.screen, "table")).currency().hasPurse(), coins));
        search("");
        s.step("no window", () -> { for (int i = 0; i < 8 && MC.screen != null; i++) MC.screen.onClose(); }, () -> MC.screen == null);
    }

    private static long told() {
        return ((List<?>) Mods.get(MC.gui.getChat(), "allMessages")).stream().filter(line -> ((net.minecraft.client.GuiMessage) line).content().getString().equals("Tradescope: The currency and the preset only change when you open the world again.")).count();
    }

    /** One click on the button beside a name of the settings of NeoForge. */
    private static void change(String setting) {
        s.act("change " + setting, () -> {
            var list = Mods.get(MC.screen, "list");
            for (Object child : ((net.minecraft.client.gui.components.ContainerObjectSelectionList<?>) list).children()) {
                var parts = ((net.minecraft.client.gui.components.events.ContainerEventHandler) child).children();
                if (parts.size() < 2 || !List.of(setting, setting + "...").contains(((net.minecraft.client.gui.components.AbstractWidget) parts.get(0)).getMessage().getString())) continue; // a section has the dots
                var button = (net.minecraft.client.gui.components.AbstractWidget) parts.get(1);
                button.onClick(button.getX() + 3, button.getY() + 3);
                return;
            }
            s.check("there is no setting " + setting, false);
        });
        s.pause(3);
    }

    /** The settings are changed in an open world, then the world is closed and opened, and after that one with the other money. All of it in the same game, with the same list. */
    private static void worlds() {
        s.act("the file decides", () -> TestMod.keepsMoney = true);
        leave();
        s.act("two worlds", () -> {
            try {
                org.apache.commons.io.FileUtils.deleteDirectory(MC.gameDirectory.toPath().resolve("saves/other").toFile());
                org.apache.commons.io.FileUtils.copyDirectory(MC.gameDirectory.toPath().resolve("saves/tests").toFile(), MC.gameDirectory.toPath().resolve("saves/other").toFile(), file -> !file.getName().equals("session.lock"));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            write("tests", "AUTOMATIC");
            write("other", "EMERALDS");
        });
        comeBack("tests");
        inTheList("emeralds at first", false);
        s.act("empty chat", () -> MC.gui.getChat().clearMessages(false));
        // The way everybody goes: Mods, Tradescope, Config, All settings, Server Settings
        s.act("size", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480));
        s.step("all settings", () -> MC.setScreen(new com.drehverschluss.tradescope.platform.NeoForgeClientHelper().allSettings(null)), () -> MC.screen instanceof net.neoforged.neoforge.client.gui.ConfigurationScreen);
        s.act("server settings", () -> {
            var mod = net.neoforged.fml.ModList.get().getModContainerById(com.drehverschluss.tradescope.Constants.MOD_ID).orElseThrow();
            var config = net.neoforged.fml.config.ModConfigs.getConfigSet(net.neoforged.fml.config.ModConfig.Type.SERVER).stream().filter(one -> one.getModId().equals(com.drehverschluss.tradescope.Constants.MOD_ID)).findFirst().orElseThrow();
            MC.setScreen(new net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen(MC.screen, net.neoforged.fml.config.ModConfig.Type.SERVER, config, net.minecraft.network.chat.Component.literal("Tradescope: Server Settings")));
        });
        s.pause(10);
        change(net.minecraft.network.chat.Component.translatable("tradescope.configuration.money").getString());
        s.pause(10);
        change(net.minecraft.network.chat.Component.translatable("tradescope.configuration.currency").getString());
        change(net.minecraft.network.chat.Component.translatable("tradescope.configuration.currency").getString());
        s.act("the hint", () -> { // over the name of the setting
            for (Object child : ((net.minecraft.client.gui.components.ContainerObjectSelectionList<?>) Mods.get(MC.screen, "list")).children()) {
                var name = (net.minecraft.client.gui.components.AbstractWidget) ((net.minecraft.client.gui.components.events.ContainerEventHandler) child).children().getFirst();
                if (name.getMessage().getString().equals("Currency")) move((name.getX() + 20), name.getY() + 8);
            }
        });
        s.pause(60);
        shot("next_start_setting");
        for (int i = 0; i < 3; i++) {
            s.act("back", () -> { if (MC.screen instanceof net.neoforged.neoforge.client.gui.ConfigurationScreen || MC.screen instanceof net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen) MC.screen.onClose(); });
            s.pause(5);
        }
        s.act("the question of NeoForge", () -> s.same("NeoForge says that the world has to be opened again", MC.screen == null ? "nothing" : MC.screen.getTitle().getString(), "World needs to be reloaded"));
        shot("next_start_neoforge");
        s.act("stay", () -> { // the other button
            var buttons = MC.screen.children().stream().filter(part -> part instanceof net.minecraft.client.gui.components.Button).toList();
            ((net.minecraft.client.gui.components.Button) buttons.getLast()).onPress();
        });
        s.step("in the world", () -> { for (int i = 0; i < 8 && MC.screen != null; i++) MC.screen.onClose(); }, () -> MC.screen == null);
        waitFor("the message", () -> told() == 1);
        s.pause(200);
        shot("next_start_message");
        inTheList("while the world is open", false);
        s.act("once", () -> s.same("told once", told(), 1L));
        leave();
        s.act("nothing left", () -> s.check("no coins in the menu", !com.drehverschluss.tradescope.trade.Currency.current().hasPurse()));
        comeBack("tests");
        inTheList("opened again", true);
        s.act("no message", () -> s.same("nothing waits any more", told(), 0L));
        leave();
        comeBack("other");
        inTheList("the other world", false);
        leave();
        comeBack("tests");
        inTheList("and back", true);
        leave();
        s.act("as for all others", () -> { TestMod.keepsMoney = false; });
        comeBack("tests");
    }

    /** The three coins, as long as players pay with them. A click on one in the list gives nobody any money. */
    private static void coins() {
        trade(1, "farmer", FARMER);
        waitFor("the list is loaded", ItemListTests::loaded);
        s.pause(60);
        s.act("cheat mode", () -> cheat(false));
        for (boolean on : new boolean[] {false, true, false, true, false}) {
            s.act("coins: " + on, () -> server(player -> { if (on) CoinTests.on(player.server); else CoinTests.off(player.server); return null; }));
            waitFor("the client knows it", () -> com.drehverschluss.tradescope.trade.Currency.current().hasPurse() == on);
            s.pause(20);
            waitFor("the list is loaded", ItemListTests::loaded);
            s.pause(40);
            search("");
            search("coin");
            for (var id : List.of(com.drehverschluss.tradescope.coin.Coins.BRONZE, com.drehverschluss.tradescope.coin.Coins.SILVER, com.drehverschluss.tradescope.coin.Coins.GOLD))
                s.act("" + id, () -> s.same(id + " is in the list", find(stack -> stack.is(CoinTests.coin(id)), 0) != null, on));
            if (on) shot("coins_" + mod);
        }
        search("");
    }

    // ---------------------------------------------------------------- finding something in the list

    static ItemStack listed(double x, double y) {
        for (Object list : (List<?>) Mods.get(ItemLists.class, "LISTS")) {
            ItemStack stack = ((ItemLists.ItemList) list).at(x, y);
            if (stack != null) return stack;
        }
        return null;
    }

    /** Puts the mouse there, in the coordinates of the screen. */
    static void point(double x, double y) {
        move(x - left(), y - top());
    }

    private static int left() {
        return MC.screen instanceof ItemWindow<?> ? (int) Mods.get(MC.screen, "left") : 0;
    }

    private static int top() {
        return MC.screen instanceof ItemWindow<?> ? (int) Mods.get(MC.screen, "top") : 0;
    }

    /** A place relative to the window where the list shows this, or null. The side: -1 left of the window, 1 right of it, 0 both. */
    static int[] find(Predicate<ItemStack> wanted, int side) {
        for (int y = 5; y < MC.screen.height; y += 6) for (int x = 5; x < MC.screen.width; x += 6) {
            if (side < 0 && x > left() || side > 0 && x < left() + 280) continue;
            point(x, y);
            ItemStack stack = listed(x + 0.5, y + 0.5);
            if (stack != null && wanted.test(stack)) return new int[] {x - left(), y - top()};
        }
        return null;
    }

    static Supplier<int[]> inList(Predicate<ItemStack> wanted) {
        return () -> {
            int[] place = find(wanted, 0);
            if (place != null) return place;
            s.check("found in the list", false);
            return new int[] {-20, 5};
        };
    }

    static Supplier<int[]> inList(Item item) {
        return inList(stack -> stack.is(item));
    }

    private static void ready(boolean cheat) {
        trade(1, "farmer", FARMER);
        waitFor("the list is loaded", ItemListTests::loaded);
        s.pause(60);
        s.act("cheat mode", () -> cheat(cheat));
        search("");
        overlap("trade window");
        edit();
        s.pause(20);
        overlap("editor");
    }

    /** The list leaves the window free. */
    private static void overlap(String what) {
        waitFor("the list is loaded", ItemListTests::loaded); // EMI makes it again when mystery goods come or go, like after a change of the game mode
        s.pause(10);
        s.act("overlap", () -> {
            List<String> covered = new ArrayList<>();
            int entries = 0;
            for (int y = 2; y < MC.screen.height; y += 5) for (int x = 2; x < MC.screen.width; x += 5) {
                point(x, y);
                if (listed(x, y) == null) continue;
                entries++;
                if (x >= left() && x < left() + 280 && y >= top() && y < top() + height()) covered.add(x + "," + y);
            }
            s.check(what + ": the list is there, " + entries + " points", entries > 20);
            s.same(what + ": covered by the list", covered, List.of());
        });
    }

    // ---------------------------------------------------------------- dragging

    static void grab(Supplier<int[]> from) {
        waitFor("the list is loaded", ItemListTests::loaded); // not while EMI makes it again
        s.pause(10);
        at(from);
        s.act("press", () -> { int[] at = from.get(); taken = listed(at[0] + left() + 0.5, at[1] + top() + 0.5); move(at[0], at[1]); button(0, true); });
        s.pause(12); // JEI waits a moment before it is a drag
        s.act("remember the time", () -> pressedAt = System.currentTimeMillis());
        waitFor("long enough", () -> System.currentTimeMillis() > pressedAt + 250);
        at(() -> new int[] {150, 118});
    }

    static void drag(Supplier<int[]> from, Supplier<int[]> to) {
        grab(from);
        at(to);
        s.act("let go", () -> button(0, false));
        s.pause(3);
    }

    /** The page of the editor for purchases with conditions: an example, and another picture. */
    private static void conditions() {
        clickAt(row(3), 0);
        clickAt(() -> new int[] {157, 110}, 0);
        search("diamond sword");
        drag(inList(Items.DIAMOND_SWORD), ConditionClientTests.SAMPLE);
        s.act("example", () -> s.check("another example: " + ConditionClientTests.json(), ConditionClientTests.json().contains("'match':'minecraft:diamond_sword'") && !ConditionClientTests.json().contains("icon")));
        shot("list_conditions_" + mod);
        clickAt(ConditionClientTests.SAMPLE, 0);
        search("diamond");
        drag(inList(Items.DIAMOND), () -> new int[] {150, 70});
        s.act("picture", () -> s.check("only the picture: " + ConditionClientTests.json(), ConditionClientTests.json().contains("'match':'minecraft:diamond_sword'") && ConditionClientTests.json().contains("'icon':{'item':'minecraft:diamond'")));
        drag(inList(Items.DIAMOND), () -> new int[] {200, 90});
        clickAt(() -> new int[] {190, 109}, 0);
        untouched("conditions from the list");
    }

    private static void dragging() {
        search("diamond");
        grab(inList(Items.DIAMOND));
        s.act("glow", () -> s.check("the window knows that something is coming", ItemLists.isDragging()));
        at(row(2));
        shot("list_drag_" + mod);
        s.act("let go", () -> button(0, false));
        s.pause(3);
        see("new goods", () -> entries(false), "[6 minecraft:bread 1 12, 1 minecraft:cake 3 12, 1 minecraft:diamond ? 12]");
        s.act("no glow", () -> s.check("nothing is on its way any more", !ItemLists.isDragging()));
        see("a price is missing", EditorClientTests::saveButton, "save false FIELD_PROBLEM");
        drag(inList(Items.DIAMOND), EXTRA);
        see("something extra", () -> "" + pool().entries(false).get(2).extras(), "[1 minecraft:diamond]");
        drag(inList(Items.DIAMOND), row(5));
        see("wanted", () -> entries(true), "[20 minecraft:wheat 1 16, 1 minecraft:diamond ? 16]");
        untouched("dragged from the list");
    }

    /** One from the list only means the item: what is replaced keeps its number, its price and its stock. */
    private static void amounts() {
        trade(1, "farmer", FARMER);
        edit();
        search("diamond");
        drag(inList(Items.DIAMOND), row(0));
        see("the count stays", () -> entries(false), "[6 minecraft:diamond 1 12, 1 minecraft:cake 3 12]");
        EditorClientTests.note(10, EXTRA);
        drag(inList(Items.DIAMOND), EXTRA);
        see("also at the extra", () -> "" + pool().entries(false).getFirst().extras(), "[3 minecraft:diamond]");
        search("diamond sword");
        drag(inList(Items.DIAMOND_SWORD), GOODS);
        see("but never more than a stack", () -> pool().entries(false).getFirst().count(), 1);
        untouched("replaced from the list");
    }

    private static void withData() {
        trade(1, "farmer", FARMER);
        edit();
        for (String text : List.of("potion", "enchanted book", "goat horn")) {
            search(text);
            Predicate<ItemStack> special = stack -> !stack.getComponentsPatch().isEmpty() && !stack.getComponentsPatch().equals(new ItemStack(stack.getItem()).getComponentsPatch());
            drag(inList(special), row(0));
            s.act("same data", () -> {
                ItemStack now = pool().entries(false).getFirst().stack();
                s.check(text + " with all its data: " + now.getHoverName().getString() + " " + now.getComponentsPatch(), !taken.isEmpty() && special.test(taken) && ItemStack.isSameItemSameComponents(now, taken));
            });
        }
        untouched("items with data");
    }

    private static void bookmarks() {
        trade(1, "farmer", FARMER);
        edit();
        search("golden apple");
        at(inList(Items.GOLDEN_APPLE));
        s.act("bookmark", () -> key(GLFW.GLFW_KEY_A));
        s.pause(20);
        search("zzzz");
        s.act("bookmark", () -> s.check("a bookmark on the other side", find(stack -> stack.is(Items.GOLDEN_APPLE), -1) != null));
        drag(inList(Items.GOLDEN_APPLE), row(2));
        see("dragged from the bookmarks", () -> entries(false).replaceAll(".*, ", ""), "1 minecraft:golden_apple ? 12]");
        shot("list_bookmarks_" + mod);
        s.act("bookmark", () -> s.check("the bookmark is still there", find(stack -> stack.is(Items.GOLDEN_APPLE), -1) != null));
        at(inList(Items.GOLDEN_APPLE));
        s.act("remove the bookmark", () -> key(GLFW.GLFW_KEY_A));
        s.pause(10);
        search("");
        untouched("bookmarks");
    }

    private static void noItem() {
        trade(1, "farmer", FARMER);
        edit();
        search("water");
        s.act("before", () -> drafted = entries(false) + entries(true));
        drag(inList(ItemStack::isEmpty), row(2));
        see("a fluid is not taken", () -> entries(false) + entries(true), "[6 minecraft:bread 1 12, 1 minecraft:cake 3 12][20 minecraft:wheat 1 16]");
        drag(inList(ItemStack::isEmpty), row(0));
        see("and replaces nothing", () -> entries(false) + entries(true), "[6 minecraft:bread 1 12, 1 minecraft:cake 3 12][20 minecraft:wheat 1 16]");
        untouched("fluids");
    }

    private static void nowhere() {
        search("diamond");
        for (int[] place : new int[][] {{150, 118}, {240, 45}, {130, 150}, {150, -8}, {60, 28}, {265, 12}}) {
            drag(inList(Items.DIAMOND), () -> place);
            see("dropped at " + place[0] + " " + place[1], () -> entries(false) + dialog() + held().isEmpty() + (MC.screen instanceof EditorScreen), "[6 minecraft:bread 1 12, 1 minecraft:cake 3 12]nonetruetrue");
        }
        untouched("dropped where no place is");
    }

    /** Questions, saving and typing a number: no place takes anything. */
    private static void notNow() {
        trade(1, "farmer", FARMER);
        edit();
        search("diamond");
        clickAt(number(0), 0);
        s.act("open", () -> s.check("a number is being typed", Mods.get(MC.screen, "number") != null && ((EditorScreen) MC.screen).itemTargets().isEmpty()));
        if (!mod.equals("rei")) { // with REI the click reaches the window as well and ends the typing, like every other click beside it
            drag(inList(Items.DIAMOND), row(2));
            see("not while typing", () -> pool().entries(false).size(), 2);
        }
        s.act("enter", () -> key(GLFW.GLFW_KEY_ENTER));
        clickAt(plus(1), 0);
        clickAt(BACK, 0);
        waitFor("question", () -> dialog().equals("ask.unsaved"));
        drag(inList(Items.DIAMOND), row(2));
        drag(inList(Items.DIAMOND), row(0));
        see("not behind a question", () -> entries(false) + dialog(), "[6 minecraft:bread 2 12, 1 minecraft:cake 3 12]ask.unsaved");
        answer("ask.unsaved", 2);
        // the question comes up while something is on its way
        grab(inList(Items.DIAMOND));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        s.pause(3);
        at(row(0));
        s.act("let go", () -> button(0, false));
        s.pause(3);
        see("not even if it came in the meantime", () -> entries(false), "[6 minecraft:bread 2 12, 1 minecraft:cake 3 12]");
        s.act("close it", () -> { while (!dialogs().isEmpty()) key(GLFW.GLFW_KEY_ESCAPE); });
        s.pause(2);
        // waiting for the server
        s.act("waiting", () -> Mods.set(null, Mods.type("com.drehverschluss.tradescope.client.ClientEditing"), "asked", new java.lang.ref.WeakReference<>(MC.player.containerMenu)));
        drag(inList(Items.DIAMOND), row(0));
        see("not while it is saved", () -> entries(false), "[6 minecraft:bread 2 12, 1 minecraft:cake 3 12]");
        s.act("answered", () -> Mods.set(null, Mods.type("com.drehverschluss.tradescope.client.ClientEditing"), "asked", new java.lang.ref.WeakReference<>(null)));
        untouched("dragged at the wrong moment");
    }

    // ---------------------------------------------------------------- cheat mode

    /** Whatever is done to the list in cheat mode: no real item. */
    private static void cheating() {
        search("diamond");
        int[][] keys = {{}, {SHIFT}, {CTRL}, {ALT}, {SHIFT, CTRL}, {SHIFT, ALT}};
        for (int[] held : keys) for (int button = 0; button < 3; button++) {
            int b = button;
            for (String how : List.of("click", "double click", "drag")) {
                String what = how + " " + button + " with " + java.util.Arrays.toString(held);
                backToTheEditor();
                at(inList(Items.DIAMOND));
                s.act(what, () -> {
                    hold(held);
                    int[] at = find(stack -> stack.is(Items.DIAMOND), 0);
                    move(at[0], at[1]);
                    if (how.equals("drag")) button(b, true);
                    else click(b);
                    if (how.equals("double click") && MC.screen instanceof EditorScreen) click(b);
                });
                s.pause(2);
                if (how.equals("drag")) {
                    at(() -> new int[] {150, 118});
                    s.act("let go", () -> button(b, false));
                }
                s.pause(2);
                s.act(what, () -> hold());
                s.act("check", () -> { if (!server(player -> player.containerMenu.getCarried().isEmpty() && player.inventoryMenu.getCarried().isEmpty())) s.check(what + ": something is at the real cursor", false); });
            }
        }
        backToTheEditor();
        s.act("empty hand", () -> { if (!held().isEmpty()) key(GLFW.GLFW_KEY_ESCAPE); });
        quiet(20);
        untouched("every click in cheat mode");
    }

    /** Other keys are held when the button goes down than when it goes up again, once also beside the list in between. */
    private static void keysBetween() {
        search("diamond");
        int[][] keys = {{}, {SHIFT}, {CTRL}, {ALT}};
        for (int button = 0; button < 2; button++) for (int[] down : keys) for (int[] up : keys) for (boolean away : new boolean[] {false, true}) {
            int b = button;
            String what = "button " + b + " down with " + java.util.Arrays.toString(down) + ", up with " + java.util.Arrays.toString(up) + (away ? " after a drag that ended elsewhere" : "");
            backToTheEditor();
            Runnable press = () -> {
                int[] at = find(stack -> stack.is(Items.DIAMOND), 0);
                move(at[0], at[1]);
                hold(down);
                button(b, true);
            };
            if (away) {
                s.act("press", press);
                s.pause(1);
                at(() -> new int[] {150, 118});
                s.act("let go", () -> button(b, false));
                s.pause(1);
                backToTheEditor();
            }
            s.act("press", press);
            s.pause(1);
            s.act("let go", () -> { hold(up); button(b, false); });
            s.pause(1);
            s.act("check", () -> { // REI lets a click with Ctrl through: beside the window and with an empty hand that is nothing, like in a chest
                hold();
                if (!sent().stream().allMatch(packet -> packet.startsWith("tradescope:editor") || packet.equals("ServerboundContainerClickPacket"))) { s.check(what + ": " + sent(), false); watch(); }
                double x = MC.mouseHandler.xpos();
                if (x < 0) s.check(what + ": the mouse is still away", false);
            });
        }
        backToTheEditor();
        s.act("empty hand", () -> { if (!held().isEmpty()) key(GLFW.GLFW_KEY_ESCAPE); });
        quiet(20);
        untouched("other keys in between");
    }

    /** Out of the recipes, if a click has opened them. */
    private static void backToTheEditor() {
        s.act("release", () -> hold());
        int[] calls = {0};
        waitFor("editor again", () -> {
            if (MC.screen instanceof EditorScreen) return true;
            if (MC.screen != null && calls[0]++ % 15 == 5) key(GLFW.GLFW_KEY_ESCAPE);
            return false;
        });
    }

    /** The click that would make an item gives a pattern, and it is used like one from the inventory. */
    private static void cheatedPattern() {
        trade(1, "farmer", FARMER);
        edit();
        search("diamond");
        Runnable one = () -> { // the clicks that give a single one or a stack
            s.act("hold", () -> { if (mod.equals("emi")) hold(CTRL); });
            clickAt(inList(Items.DIAMOND), mod.equals("emi") ? 1 : 0);
            s.act("release", () -> hold());
        }, stack = () -> {
            s.act("hold", () -> hold(mod.equals("emi") ? CTRL : SHIFT));
            clickAt(inList(Items.DIAMOND), 0);
            s.act("release", () -> hold());
        };
        one.run();
        see("a pattern in the hand", () -> "" + held(), "1 minecraft:diamond");
        clickAt(row(0), 0);
        see("it replaces the item and keeps the count", () -> entries(false) + held().isEmpty(), "[6 minecraft:diamond 1 12, 1 minecraft:cake 3 12]true");
        stack.run();
        see("a whole stack", () -> "" + held(), "64 minecraft:diamond");
        clickAt(row(2), 0);
        see("new goods with its count", () -> entries(false).replaceAll(".*, ", ""), "64 minecraft:diamond ? 12]");
        stack.run();
        clickAt(row(1), 1);
        clickAt(row(1), 1);
        see("right clicks put one after the other", () -> pool().entries(false).get(1).stack() + " " + held(), "2 minecraft:diamond 62 minecraft:diamond");
        one.run();
        see("a click on the list puts it back", () -> held().isEmpty(), true);
        one.run();
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        see("escape as well", () -> held().isEmpty() + " " + (MC.screen instanceof EditorScreen), "true true");
        one.run();
        clickAt(() -> slot(23), 0);
        see("a click on a slot only puts it away", () -> held().isEmpty() + " " + MC.player.getInventory().getItem(23), "true 64 minecraft:cobblestone");
        // A click in the list never throws away or deletes what is really in the hand, and never makes more of it
        for (int[] keys : new int[][] {{}, {SHIFT}, {CTRL}, {ALT}}) for (int button = 0; button < 3; button++) {
            int b = button;
            clickAt(() -> slot(23), 0);
            at(inList(Items.DIAMOND));
            s.act("cheat with something in the hand", () -> { hold(keys); click(b); hold(); });
            quiet(20);
            backToTheEditor();
            see("still in the hand after button " + button + " with " + keys.length + " keys", () -> server(player -> player.containerMenu.getCarried().toString()), "64 minecraft:cobblestone");
            clickAt(() -> slot(23), 0);
        }
        // pressed on the list and let go over a place
        s.act("hold", () -> { if (mod.equals("emi")) hold(CTRL); });
        at(inList(Items.DIAMOND));
        s.act("press", () -> button(mod.equals("emi") ? 1 : 0, true));
        s.pause(2);
        at(row(5));
        s.act("let go", () -> { button(mod.equals("emi") ? 1 : 0, false); hold(); });
        s.pause(2);
        see("dragged in cheat mode", () -> entries(true).replaceAll(".*, ", "") + held().isEmpty(), "1 minecraft:diamond ? 16]true");
        untouched("patterns in cheat mode");
    }

    private static void cheatKeys() {
        trade(1, "farmer", FARMER);
        edit();
        search("diamond");
        for (int key : new int[] {GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_3, GLFW.GLFW_KEY_9}) {
            at(inList(Items.DIAMOND));
            s.act("key", () -> key(key));
            s.pause(2);
        }
        see("a number key over the list does nothing", () -> held().isEmpty(), true);
        quiet(20);
        untouched("number keys in cheat mode");
        s.act("off", () -> cheat(false));
    }

    /**
     * In cheat mode these mods delete what hangs at the mouse when somebody clicks into their list, or make more of it. Neither may happen while one of these windows is open, also not with recipes
     * in front of it, and a click beside the window that belongs to the list never throws the item away.
     */
    private static void withAnItemInTheHand(String name) {
        PlainInventoryTests.use(s);
        EditorClientTests.use(s);
        PlainInventoryTests.open(name);
        PlainInventoryTests.reset(s, EditorClientTests::stock);
        waitFor("the list is loaded", ItemListTests::loaded);
        s.pause(60);
        search("diamond");
        String[] whole = new String[1];
        s.act("count", () -> { whole[0] = server(PlainInventoryTests::total); window = MC.screen; });
        for (boolean cheats : new boolean[] {true, false}) for (boolean inHand : new boolean[] {false, true}) for (boolean recipes : new boolean[] {false, true}) for (int[] keys : new int[][] {{}, {SHIFT}, {CTRL}, {ALT}}) for (int button = 0; button < 3; button++) {
            if (recipes && keys.length > 0 && button == 2 || !cheats && (recipes || !inHand)) continue;
            int b = button;
            String what = name + ", button " + b + " with " + java.util.Arrays.toString(keys) + (inHand ? ", with an item in the hand" : "") + (recipes ? ", behind recipes" : "") + (cheats ? "" : ", without cheat mode");
            if (inHand) clickAt(() -> slot(23), 0);
            if (recipes) {
                s.act("no cheat mode", () -> cheat(false));
                at(inList(Items.DIAMOND));
                s.act("recipes", () -> key(GLFW.GLFW_KEY_U));
                waitFor("recipes", () -> MC.screen != window && MC.screen != null);
                s.pause(4);
            }
            s.act("cheat mode", () -> cheat(cheats));
            at(inList(Items.DIAMOND));
            s.act(what, () -> { hold(keys); click(b); hold(); });
            quiet(20);
            int[] calls = {0};
            waitFor("back", () -> { if (MC.screen == window) return true; if (MC.screen != null && calls[0]++ % 15 == 5) key(GLFW.GLFW_KEY_ESCAPE); return false; });
            s.act("no pattern", () -> { if (((ItemTargetScreen) MC.screen).isHolding()) key(GLFW.GLFW_KEY_ESCAPE); });
            s.pause(1);
            s.act(what, () -> {
                String hand = server(player -> player.containerMenu.getCarried().toString());
                if (!hand.equals(inHand ? "64 minecraft:cobblestone" : "0 minecraft:air")) s.check(what + ": in the hand " + hand, false);
                String now = server(PlainInventoryTests::total);
                if (!now.equals(whole[0])) s.check(what + ": " + whole[0] + " became " + now, false);
            });
            if (inHand) clickAt(() -> slot(23), 0);
        }
        s.act("off", () -> { cheat(false); s.check(name + ": nothing deleted, thrown away or made", server(PlainInventoryTests::total).equals(whole[0])); });
        search("");
        PlainInventoryTests.close();
    }

    /** A version of the mod in which nothing can be read from inside: every click gives a pattern, and still no real item. */
    private static void unknownVersion() {
        if (mod.equals("rei")) return; // everything is in its API
        String list = "com.drehverschluss.tradescope.compat." + (mod.equals("jei") ? "jei.JeiList" : "emi.EmiList");
        trade(1, "farmer", FARMER);
        edit();
        search("diamond");
        s.act("unknown", () -> { cheat(true); Mods.set(null, Mods.type(list), "unknown", true); });
        for (int[] held : new int[][] {{}, {SHIFT}, {CTRL}}) for (int button = 0; button < 2; button++) {
            int b = button;
            s.act("hold", () -> hold(held));
            clickAt(inList(Items.DIAMOND), b);
            s.act("release", () -> hold());
            see("click " + b + " with " + java.util.Arrays.toString(held), () -> held() + " " + (MC.screen instanceof EditorScreen), "1 minecraft:diamond true");
            s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        }
        s.act("known", () -> { cheat(false); Mods.set(null, Mods.type(list), "unknown", false); });
        quiet(20);
        untouched("unknown version");
    }

    // ---------------------------------------------------------------- keys

    private static void typing() {
        search("");
        s.act("click into the search", () -> { int[] at = searchField(); point(at[0], at[1]); click(0); });
        s.pause(3);
        s.act("focus", () -> s.check("the search has the keyboard", ItemLists.isTyping()));
        for (char c : "123e9rqa".toCharArray()) {
            s.act("type " + c, () -> { key(Character.toUpperCase(c)); ClientInput.type("" + c); });
            s.pause(1);
        }
        see("everything went into the search", ItemListTests::searched, "123e9rqa");
        see("and nothing into the editor", () -> held().isEmpty() + " " + (MC.screen instanceof EditorScreen) + " " + draft().isChanged(), "true true false");
        s.act("backspace", () -> { for (int i = 0; i < 8; i++) key(GLFW.GLFW_KEY_BACKSPACE); });
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        s.pause(3);
        see("escape only leaves the search", () -> (MC.screen instanceof EditorScreen) + " " + dialog(), "true none");
        // the other way round
        at(inList(stack -> !stack.isEmpty()));
        clickAt(number(1), 0);
        at(inList(stack -> !stack.isEmpty()));
        s.act("type", () -> { for (char c : "42rua".toCharArray()) { key(Character.toUpperCase(c)); ClientInput.type("" + c); } });
        s.pause(2);
        see("the number gets the digits and the list nothing", () -> searched() + "|" + (MC.screen instanceof EditorScreen), "|true");
        s.act("enter", () -> key(GLFW.GLFW_KEY_ENTER));
        s.pause(2);
        see("typed", () -> pool().entries(false).getFirst().priceText(), "42");
        untouched("typing");
    }

    private static void look(String what, int key, Supplier<int[]> place) {
        at(place);
        s.act("remember", () -> { window = MC.screen; drafted = state(); });
        s.act("key", () -> key(key));
        waitFor(what + ": recipes", () -> MC.screen != null && !(MC.screen instanceof MerchantWindow));
        s.pause(5);
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        waitFor(what + ": back", () -> MC.screen instanceof MerchantWindow);
        s.pause(4);
        s.act(what, () -> { s.check(what + ": the same window as before", MC.screen == window); s.same(what + ": at the same place", state(), drafted); });
    }

    private static String state() {
        if (!(MC.screen instanceof EditorScreen)) return "trade";
        return draft().write() + " " + pool().name() + " " + Mods.get(MC.screen, "selected") + " " + Mods.call(Mods.get(MC.screen, "list"), "scroll") + " " + Mods.get(Mods.get(MC.screen, "pointer"), "hotbar") + " " + held() + " " + dialog();
    }

    private static void recipes() {
        trade(1, "farmer", FARMER.replace("'price': 3,", "'price': 3, 'extra': 'minecraft:bread',"));
        edit();
        clickAt(plus(1), 0);
        look("goods in the list", GLFW.GLFW_KEY_R, row(0));
        look("wanted", GLFW.GLFW_KEY_U, row(3));
        clickAt(row(1), 0);
        look("goods in the middle", GLFW.GLFW_KEY_R, GOODS);
        look("extra", GLFW.GLFW_KEY_R, EXTRA);
        look("inventory", GLFW.GLFW_KEY_U, () -> slot(9));
        look("inventory below", GLFW.GLFW_KEY_U, () -> slot(23));
        clickAt(level(2), 0);
        look("on another level", GLFW.GLFW_KEY_U, row(0));
        search("diamond");
        look("from the list itself", GLFW.GLFW_KEY_U, inList(Items.DIAMOND));
        clickAt(number(1), 0);
        at(row(0));
        s.act("key", () -> key(GLFW.GLFW_KEY_R));
        s.pause(5);
        see("not while a number is typed", () -> MC.screen instanceof EditorScreen, true);
        s.act("enter", () -> key(GLFW.GLFW_KEY_ENTER));
        clickAt(BACK, 0);
        waitFor("question", () -> dialog().equals("ask.unsaved"));
        at(row(0));
        s.act("key", () -> key(GLFW.GLFW_KEY_R));
        s.pause(5);
        see("not behind a question", () -> (MC.screen instanceof EditorScreen) + dialog(), "trueask.unsaved");
        answer("ask.unsaved", 2);
        untouched("recipes");
    }

    private static void recipesInTheTradeWindow() {
        trade(1, "farmer", FARMER.replace("'pick_sells': 2,", ""));
        search("");
        look("goods", GLFW.GLFW_KEY_R, () -> offer(0));
        look("wanted", GLFW.GLFW_KEY_U, () -> offer(2));
        clickAt(() -> offer(0), 0);
        look("on the table", GLFW.GLFW_KEY_R, () -> received(0));
        look("inventory", GLFW.GLFW_KEY_U, () -> slot(9));
        s.act("table", () -> s.check("the table is as it was", !((com.drehverschluss.tradescope.client.TradeTable) Mods.get(MC.screen, "table")).isEmpty()));
        shot("list_trade_" + mod);
        s.act("only looking", () -> s.check("no packet: " + sent(), sent().isEmpty()));
    }

    /** Saved, and at the same moment recipes are in front of the editor. */
    private static void answerBehindRecipes() {
        trade(1, "farmer", FARMER);
        edit();
        clickAt(plus(1), 0);
        at(row(0));
        s.act("save and look at recipes", () -> {
            Mods.call(MC.screen, "save");
            int[] at = row(0).get();
            move(at[0], at[1]);
            key(GLFW.GLFW_KEY_R);
            s.check("recipes", !(MC.screen instanceof MerchantWindow));
        });
        waitFor("saved", () -> file("farmer").contains("'count': 6, 'price': 2"));
        quiet(20);
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        waitFor("editor", () -> MC.screen instanceof EditorScreen);
        s.pause(20);
        see("the editor knows that it is saved", () -> saveButton() + " " + dialog() + " " + draft().isChanged(), "saved true FIELD_GAIN none false");
        clickAt(plus(1), 0);
        clickAt(SAVE, 0);
        waitFor("saved again", () -> file("farmer").contains("'count': 6, 'price': 3"));
        s.pause(10);
        see("without a question", () -> saveButton() + " " + dialog(), "saved true FIELD_GAIN none");
        untouched("saving behind recipes");
    }

    // ---------------------------------------------------------------- interrupted

    private static void interrupted() {
        search("diamond");
        grab(inList(Items.DIAMOND));
        onServer("the merchant is gone", player -> player.closeContainer());
        waitFor("closed", () -> MC.screen == null);
        s.act("let go", () -> button(0, false));
        s.pause(5);
        untouched("closed while dragging");
        trade(1, "farmer", FARMER);
        edit();
        s.act("nothing is left over", () -> s.check("no drag is left over", !ItemLists.isDragging() && held().isEmpty()));

        grab(inList(Items.DIAMOND));
        onServer("survival", player -> player.setGameMode(GameType.SURVIVAL));
        s.pause(20);
        at(row(2));
        s.act("let go", () -> button(0, false));
        s.pause(5);
        s.act("only a draft", () -> s.check("nothing is written: " + Files.all().keySet(), Files.all().size() == 1 && file("farmer").equals(FARMER)));
        untouched("another game mode while dragging");
        onServer("creative", player -> player.setGameMode(GameType.CREATIVE));

        trade(1, "farmer", FARMER);
        edit();
        grab(inList(Items.DIAMOND));
        leave();
        s.act("let go", () -> button(0, false));
        comeBack();
        s.act("items", () -> s.same("items after leaving the world while dragging", owned() + slots(), EditorClientTests.before));
        // everything starts again with the new world
        trade(1, "farmer", FARMER);
        waitFor("the list is loaded", ItemListTests::loaded);
        s.pause(60);
        edit();
        search("diamond");
        drag(inList(Items.DIAMOND), row(2));
        see("dragging works in the next world", () -> entries(false).replaceAll(".*, ", ""), "1 minecraft:diamond ? 12]");
        untouched("in the next world");
    }
}
