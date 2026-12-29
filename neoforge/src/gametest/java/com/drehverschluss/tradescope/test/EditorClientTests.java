package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.client.editor.DraftPool;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.MerchantWindow;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.Styles;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** N with a real client: every way to use the editor with real clicks and keys, and that no item ever moves. */
final class EditorClientTests {
    private static final int SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT, ESCAPE = GLFW.GLFW_KEY_ESCAPE;
    static final String FARMER = """
        { 'trader': 'minecraft:farmer', 'levels': { '1': { 'pick_sells': 2, 'sells': [ { 'item': 'minecraft:bread', 'count': 6, 'price': 1 }, { 'item': 'minecraft:cake', 'price': 3, 'chance': 'rare' } ],
          'buys': [ { 'item': 'minecraft:wheat', 'count': 20, 'price': 1 } ] }, '2': { 'sells': [ { 'item': 'minecraft:apple', 'price': 2 } ] } } }""";
    private static Script s;
    static Villager villager; // on the server
    static String before;

    private EditorClientTests() {}

    static void use(Script script) {
        s = script;
    }

    static void script(Script script) {
        s = script;
        ClientTests.use(script);
        s.pause(100);
        Map<String, Runnable> parts = new LinkedHashMap<>();
        parts.put("using", () -> { pencil(); putIn(); rightClicks(); dragging(); hotbar(); numbers(); levelPage(); });
        parts.put("saving", () -> { savingShowsItsState(); leaving(); keptDraft(); gameMode(); changedFile(); brokenFile(); restoring(); leaveTheWorld(); });
        parts.put("looks", () -> { for (String style : List.of("hudscope", "ashen", "vanilla")) hiddenSlots(style); otherStyle(); wanderingTrader(); sameTradeWindow(); });
        parts.put("groups", () -> { manyGroups(); groupChance(); newPool(); if (Mods.loaded("goblintraders")) goblin(); if (Mods.loaded("morevillagers")) hunter(); if (Mods.loaded("easy_villagers")) traderBlock(); });
        parts.put("conditions", () -> ConditionClientTests.editor(s));
        parts.put("properties", () -> ConditionClientTests.properties(s));
        parts.put("templates", () -> ConditionClientTests.templates(s));
        parts.put("everybody", () -> ConditionClientTests.everybody(s));
        parts.put("texts", () -> TextFitTests.script(s));
        parts.put("funds", () -> FundsClientTests.editor(s));
        for (String style : List.of("vanilla", "ashen", "hudscope")) parts.put("hints_" + style, () -> HintClientTests.script(s, style));
        parts.put("mystery_use", () -> MysteryWindowTests.use(s));
        parts.put("mystery_looks", () -> MysteryWindowTests.looks(s, false));
        parts.put("mystery_small", () -> MysteryWindowTests.looks(s, true));
        parts.put("mystery_mods", () -> MysteryWindowTests.mods(s, false));
        parts.put("mystery_modssmall", () -> MysteryWindowTests.mods(s, true));
        for (int scale : new int[] {1, 2, 3}) parts.put("mystery_power" + (scale == 1 ? "small" : scale), () -> MysteryWindowTests.power(s, scale));
        parts.put("per_day", () -> { LimitClientTests.editor(s); LimitClientTests.editorPictures(s); });
        for (String hand : List.of("empty", "full")) parts.put("clicks_" + hand, () -> everythingAnywhere(hand.equals("full")));
        List<String> only = List.of(System.getProperty("tradescope.only", "").split(","));
        parts.forEach((name, part) -> { if (only.stream().anyMatch(name::startsWith)) part.run(); });
    }

    // ---------------------------------------------------------------- helpers

    static void stock(ServerPlayer player) {
        var inventory = player.getInventory();
        inventory.clearContent();
        inventory.setItem(0, new ItemStack(Items.STICK, 11));
        inventory.setItem(2, new ItemStack(Items.GOLDEN_APPLE, 3));
        inventory.setItem(9, new ItemStack(Items.DIAMOND, 5));
        inventory.setItem(10, new ItemStack(Items.IRON_INGOT, 3));
        inventory.setItem(12, new ItemStack(Items.ROTTEN_FLESH, 40));
        inventory.setItem(16, new ItemStack(Items.EMERALD, 20));
        inventory.setItem(20, InventoryTests.named("A"));
        inventory.setItem(23, new ItemStack(Items.COBBLESTONE, 64));
        inventory.setItem(35, Deals.box(new ItemStack(Items.DIAMOND, 3)));
    }

    /** A farmer whose offers come from this file (none if it is empty), and the open trade window in creative mode. */
    static void trade(int level, String... files) {
        s.step("close", () -> { if (MC.player.containerMenu != MC.player.inventoryMenu) MC.player.closeContainer(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
        s.act("forget drafts", () -> ((Map<?, ?>) Mods.get(Mods.type("com.drehverschluss.tradescope.client.ClientEditing"), "KEPT")).clear());
        onServer("farmer", player -> {
            Files.use(player.server, files);
            player.setGameMode(GameType.CREATIVE);
            stock(player);
            meet(player, level);
        });
        s.pause(3);
        talk();
    }

    static void meet(ServerPlayer player, int level) {
        player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
        villager = EntityType.VILLAGER.create(player.serverLevel());
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER).setLevel(level));
        villager.setNoAi(true);
        villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
        player.serverLevel().addFreshEntity(villager);
    }

    static void talk() {
        onServer("open", player -> player.interactOn(villager, InteractionHand.MAIN_HAND));
        waitFor("trade window", ClientTests::ready);
        waitFor("inventory has arrived", () -> ghosts() == null);
        s.pause(3);
        s.act("remember", () -> { before = owned() + slots(); watch(); });
    }

    static final Supplier<int[]> PENCIL = () -> header("edit"), DELETE = () -> new int[] {239, 65}, SAVE = () -> new int[] {239, 84}, BACK = () -> new int[] {239, 105}, GOODS = () -> new int[] {122, 43}, EXTRA = () -> new int[] {168, 43},
        CHANCE = () -> new int[] {177, 99}, AWAY = () -> new int[] {150, 3}, TOGETHER = () -> new int[] {157, 40}, RESTORE = () -> new int[] {157, 104}, ROLL = () -> header("reroll");

    /** Middle of a button in the header: its place depends on which others are there. */
    static int[] header(String button) {
        return new int[] {((AbstractWidget) Mods.get(MC.screen, button)).getX() - (int) Mods.get(MC.screen, "left") + 7, 12};
    }

    static Supplier<int[]> level(int level) {
        return () -> new int[] {((AbstractWidget[]) Mods.get(MC.screen, "levels"))[level - 1].getX() - (int) Mods.get(MC.screen, "left") + 6, 26 + Styles.forEditor().offsets().search()};
    }

    static Supplier<int[]> minus(int row) {
        return () -> new int[] {159, 60 + 13 * row};
    }

    static Supplier<int[]> plus(int row) {
        return () -> new int[] {195, 60 + 13 * row};
    }

    static Supplier<int[]> number(int row) {
        return () -> new int[] {178, 60 + 13 * row};
    }

    /** The slot of a row on the left; the empty places count as rows. */
    static Supplier<int[]> row(int index) {
        return () -> {
            Object list = Mods.get(MC.screen, "list"), row = ((List<?>) Mods.call(list, "rows")).get(index);
            int y = (int) Mods.call(row, "y");
            if (y - (int) Mods.call(list, "scroll") < 35 || y - (int) Mods.call(list, "scroll") > 160) Mods.call(list, "scrollTo", y - 80);
            return new int[] {17, y + 9 - (int) Mods.call(list, "scroll")};
        };
    }

    static void edit() {
        clickAt(PENCIL, 0);
        waitFor("editor", () -> MC.screen instanceof EditorScreen);
        s.pause(3);
    }

    static Draft draft() {
        return (Draft) Mods.get(MC.screen, "draft");
    }

    static DraftPool pool() {
        return (DraftPool) Mods.get(MC.screen, "pool");
    }

    static String entries(boolean buys) {
        return pool().entries(buys).stream().map(entry -> entry.stack() + " " + entry.priceText() + " " + entry.limit() + (entry.extras().isEmpty() ? "" : " " + entry.extras())).toList().toString();
    }

    static ItemStack held() {
        return (ItemStack) Mods.get(MC.screen, "held");
    }

    static ArrayDeque<?> dialogs() {
        return (ArrayDeque<?>) Mods.get(MC.screen, "dialogs");
    }

    static String dialog() {
        return MC.screen instanceof EditorScreen && !dialogs().isEmpty() ? textKey((Component) Mods.get(dialogs().getFirst(), "text")) : "none";
    }

    private static String textKey(Component text) {
        return text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents contents ? contents.getKey().replace("tradescope.editor.", "") : text.getString();
    }

    /** Presses the button of the open question with this number, -1 for the last one: that is always the harmless answer. */
    static void answer(String question, int button) {
        waitFor("question " + question, () -> dialog().equals(question));
        s.pause(2);
        clickAt(() -> {
            AbstractWidget widget = (AbstractWidget) ((List<?>) Mods.call(dialogs().getFirst(), "buttons")).get(button < 0 ? ((List<?>) Mods.call(dialogs().getFirst(), "buttons")).size() - 1 : button);
            return new int[] {widget.getX() + widget.getWidth() / 2 - (int) Mods.get(MC.screen, "left"), widget.getY() + widget.getHeight() / 2 - (int) Mods.get(MC.screen, "top")};
        }, 0);
        s.pause(2);
    }

    static String saveButton() {
        AbstractWidget save = (AbstractWidget) Mods.get(MC.screen, "save");
        return textKey(save.getMessage()) + " " + save.active + " " + Mods.get(save, "color");
    }

    private static final String RED = "save true FIELD_PROBLEM", GREY = "save false FIELD_PROBLEM", GREEN = "saved true FIELD_GAIN";

    static void see(String what, Supplier<Object> actual, Object expected) {
        s.act(what, () -> s.same(what, actual.get(), expected));
    }

    /** Nothing in the inventory has changed, and no packet could have changed it. */
    static void untouched(String what) {
        s.pause(3);
        s.act(what, () -> {
            s.same(what + ": inventory", owned() + slots(), before);
            s.check(what + ": only packets of the editor, " + sent(), sent().stream().allMatch(packet -> packet.startsWith("tradescope:editor") || packet.equals("tradescope:template") || packet.equals("tradescope:property")));
            s.check(what + ": client and server agree", ghosts() == null);
            s.check(what + ": nothing at the real cursor", MC.player.containerMenu.getCarried().isEmpty() && server(player -> player.containerMenu.getCarried().isEmpty()));
        });
    }

    static String file(String name) {
        return Files.all().getOrDefault("traders/" + name + ".json", "").replace('"', '\'');
    }

    // ---------------------------------------------------------------- the button

    private static void pencil() {
        trade(3);
        s.act("button", () -> s.check("a pencil in creative mode", ((AbstractWidget) Mods.get(MC.screen, "edit")).visible));
        s.act("experience", () -> {
            Object header = Mods.call(MC.screen, "header");
            s.check("the experience and the days end before it", (int) Mods.call(header, "experience") + (int) Mods.call(header, "bar") < 241 && (int) Mods.call(header, "days") + (int) Mods.call(header, "width") < 241);
        });
        onServer("survival", player -> player.setGameMode(GameType.SURVIVAL));
        waitFor("no pencil", () -> !((AbstractWidget) Mods.get(MC.screen, "edit")).visible);
        s.act("watch", ClientInput::watch);
        clickAt(PENCIL, 0);
        quiet(10);
        s.act("nothing", () -> s.check("a click there does nothing in survival mode: " + sent(), sent().isEmpty() && MC.screen instanceof TradeScreen));
        onServer("creative", player -> player.setGameMode(GameType.CREATIVE));
        waitFor("pencil", () -> ((AbstractWidget) Mods.get(MC.screen, "edit")).visible);
        edit();
        see("the level of the villager is shown", () -> pool().name(), "3");
        s.act("not changed", () -> s.check("opening changes nothing", !draft().isChanged() && file("minecraft_farmer").isEmpty()));
        see("state", EditorClientTests::saveButton, GREEN);
        clickAt(PENCIL, 0);
        waitFor("the pencil leads back", ClientTests::ready);
        s.act("table", () -> s.check("the trade window works", MC.screen instanceof TradeScreen));
        edit();
        s.act("escape", () -> key(ESCAPE));
        waitFor("escape leads back", ClientTests::ready);
        edit();
        clickAt(BACK, 0);
        waitFor("back leads back", ClientTests::ready);
        untouched("opened and left");
    }

    // ---------------------------------------------------------------- items

    private static void putIn() {
        trade(1, "farmer", FARMER);
        edit();
        clickAt(() -> slot(9), 0);
        see("in the hand", () -> held() + " " + Mods.call(MC.screen, "inventory", 9), "5 minecraft:diamond 0 minecraft:air");
        s.act("targets", () -> s.same("places that light up", ((EditorScreen) MC.screen).itemTargets().size(), 3 + 2 + 2)); // three entries, two empty places, the item and the extra in the middle
        at(row(2));
        shot("editor_hold");
        clickAt(row(2), 0);
        see("new goods", () -> entries(false), "[6 minecraft:bread 1 12, 1 minecraft:cake 3 12, 5 minecraft:diamond ? 12]");
        see("back in the inventory", () -> held() + " " + Mods.call(MC.screen, "inventory", 9), "0 minecraft:air 5 minecraft:diamond");
        see("a price is missing", EditorClientTests::saveButton, GREY);
        clickAt(level(3), 0);
        see("another level", () -> pool().name(), "3");
        clickAt(SAVE, 0);
        see("a click on the grey button jumps there", () -> pool().name() + " " + ((DraftEntry) Mods.get(MC.screen, "selected")).stack(), "1 5 minecraft:diamond");
        see("and saves nothing", () -> file("farmer"), FARMER);
        // on existing goods, on something extra, on what is wanted
        clickAt(() -> slot(20), 0);
        clickAt(row(0), 0);
        see("replaced, price and stock stay", () -> entries(false), "[1 minecraft:diamond_sword 1 12, 1 minecraft:cake 3 12, 5 minecraft:diamond ? 12]");
        s.act("name", () -> s.same("with its data", pool().entries(false).getFirst().stack().getHoverName().getString(), "A"));
        clickAt(() -> slot(10), 0);
        clickAt(EXTRA, 0);
        see("something extra", () -> entries(false).split(", 1 ")[0], "[1 minecraft:diamond_sword 1 12 [3 minecraft:iron_ingot]");
        at(EXTRA);
        s.act("wheel", () -> wheel(1));
        s.pause(1);
        see("mouse wheel", () -> "" + pool().entries(false).getFirst().extras(), "[4 minecraft:iron_ingot]");
        clickAt(EXTRA, 0);
        see("taken out", () -> "" + pool().entries(false).getFirst().extras(), "[]");
        clickAt(() -> slot(12), 0);
        clickAt(row(5), 0);
        see("wanted", () -> entries(true), "[20 minecraft:wheat 1 16, 40 minecraft:rotten_flesh ? 16]");
        clickAt(() -> slot(35), 0);
        clickAt(GOODS, 0);
        s.act("box", () -> s.check("a box with its content", ItemStack.matches(pool().entries(true).get(1).stack(), Deals.box(new ItemStack(Items.DIAMOND, 3)))));
        s.act("hold shift", () -> hold(SHIFT));
        clickAt(() -> slot(23), 0);
        s.act("release", () -> hold());
        see("shift and click", () -> entries(false).replaceAll(".*, ", ""), "64 minecraft:cobblestone ? 12]");
        clickAt(DELETE, 0);
        see("deleted", () -> pool().entries(false).size(), 3);
        // letting go of it
        clickAt(() -> slot(9), 0);
        s.act("escape", () -> key(ESCAPE));
        see("escape puts it back and stays", () -> held().isEmpty() + " " + (MC.screen instanceof EditorScreen) + " " + dialog(), "true true none");
        clickAt(() -> slot(9), 0);
        clickAt(() -> slot(9), 0);
        see("a second click puts it back", () -> held().isEmpty(), true);
        clickAt(() -> slot(9), 0);
        clickAt(() -> slot(23), 0);
        see("another item instead", () -> "" + held(), "64 minecraft:cobblestone");
        clickAt(level(2), 0);
        see("it stays in the hand on another level", () -> held() + " " + pool().name(), "64 minecraft:cobblestone 2");
        clickAt(() -> new int[] {-15, 60}, 0);
        see("a click outside puts it back", () -> held().isEmpty() + " " + (MC.screen instanceof EditorScreen), "true true");
        untouched("putting items in");
    }

    private static void rightClicks() {
        trade(1, "farmer", FARMER);
        edit();
        clickAt(() -> slot(9), 0);
        clickAt(row(2), 1);
        see("one", () -> entries(false).replaceAll(".*, ", "") + " " + held(), "1 minecraft:diamond ? 12] 4 minecraft:diamond");
        clickAt(row(2), 1);
        clickAt(row(2), 1);
        see("one more each time", () -> entries(false).replaceAll(".*, ", "") + " " + held(), "3 minecraft:diamond ? 12] 2 minecraft:diamond");
        clickAt(EXTRA, 1);
        clickAt(EXTRA, 1);
        see("also at the extra", () -> pool().entries(false).get(2).extras() + " " + held(), "[2 minecraft:diamond] 0 minecraft:air");
        clickAt(() -> slot(23), 1);
        see("a right click takes half", () -> held() + " " + Mods.call(MC.screen, "inventory", 23), "32 minecraft:cobblestone 32 minecraft:cobblestone");
        clickAt(row(0), 1);
        see("one of another item replaces it", () -> "" + pool().entries(false).getFirst().stack(), "1 minecraft:cobblestone");
        clickAt(() -> slot(20), 0);
        clickAt(GOODS, 1);
        see("an item that does not stack", () -> pool().entries(false).getFirst().count() + " " + pool().entries(false).getFirst().maxCount(), "1 1");
        untouched("right clicks");
    }

    private static void drag(Supplier<int[]> from, Supplier<int[]> to, int button) {
        at(from);
        s.act("press", () -> button(button, true));
        s.pause(1);
        at(() -> new int[] {130, 110});
        at(to);
        s.act("let go", () -> button(button, false));
        s.pause(1);
    }

    private static void dragging() {
        trade(1, "farmer", FARMER);
        edit();
        drag(() -> slot(9), row(2), 0);
        see("dragged", () -> entries(false).replaceAll(".*, ", "") + " " + held(), "5 minecraft:diamond ? 12] 0 minecraft:air");
        drag(() -> slot(10), EXTRA, 0);
        see("dragged to the extra", () -> "" + pool().entries(false).get(2).extras(), "[3 minecraft:iron_ingot]");
        drag(() -> slot(23), () -> slot(14), 0);
        see("dragged to another slot: nothing", () -> held().isEmpty(), true);
        drag(() -> slot(23), () -> new int[] {-20, 50}, 0);
        see("dragged outside: nothing", () -> held().isEmpty() + " " + pool().entries(false).size(), "true 3");
        drag(() -> slot(23), row(0), 1);
        see("half a stack with the right button", () -> "" + pool().entries(false).getFirst().stack(), "32 minecraft:cobblestone");
        untouched("dragging");
    }

    private static void hotbar() {
        trade(1, "farmer", FARMER);
        edit();
        clickAt(() -> slot(2), 0);
        see("from the hotbar below the inventory", () -> held() + " " + Mods.call(MC.screen, "inventory", 2), "3 minecraft:golden_apple 0 minecraft:air");
        clickAt(row(2), 0);
        see("new goods from there", () -> entries(false).replaceAll(".*, ", ""), "3 minecraft:golden_apple ? 12]");
        clickAt(() -> new int[] {111 + MC.font.width("Inventory") + 15, 120}, 0);
        see("no second page", () -> Mods.get(MC.screen, "hotbar"), false);
        see("the same height as the trade window", () -> ((MerchantWindow) MC.screen).getYSize(), 208);
        untouched("hotbar below the inventory");
        showHotbar(false);
        trade(1, "farmer", FARMER);
        see("lower without it", () -> ((MerchantWindow) MC.screen).getYSize(), 186);
        edit();
        s.act("key", () -> key(GLFW.GLFW_KEY_3));
        see("key 3 takes the third item of the hotbar", () -> "" + held(), "3 minecraft:golden_apple");
        clickAt(row(2), 0);
        see("new goods", () -> entries(false).replaceAll(".*, ", ""), "3 minecraft:golden_apple ? 12]");
        clickAt(() -> new int[] {111 + MC.font.width("Inventory") + 15, 120}, 0);
        see("the hotbar is shown", () -> Mods.get(MC.screen, "hotbar"), true);
        at(AWAY);
        shot("editor_hotbar");
        clickAt(() -> slot(9), 0);
        see("its first slot", () -> "" + held(), "11 minecraft:stick");
        clickAt(row(5), 0);
        see("wanted", () -> entries(true).replaceAll(".*, ", ""), "11 minecraft:stick ? 16]");
        clickAt(() -> slot(20), 0);
        see("there is nothing below it", () -> held().isEmpty(), true);
        clickAt(() -> new int[] {116, 120}, 0);
        see("the inventory again", () -> Mods.get(MC.screen, "hotbar"), false);
        untouched("hotbar");
        showHotbar(true);
    }

    // ---------------------------------------------------------------- numbers

    static void type(int row, String text, int end) {
        clickAt(number(row), 0);
        s.act("open", () -> s.check("a field for the number", Mods.get(MC.screen, "number") != null));
        s.act("type " + text, () -> { if (text.isEmpty()) key(GLFW.GLFW_KEY_BACKSPACE); else ClientInput.type(text); });
        s.act("end", () -> { if (end > 0) key(end); });
        s.pause(1);
    }

    private static Supplier<Object> selected() {
        return () -> { DraftEntry entry = (DraftEntry) Mods.get(MC.screen, "selected"); return entry.count() + " " + entry.priceText() + " " + entry.limit() + " " + entry.chance(); };
    }

    private static void numbers() {
        trade(1, "farmer", FARMER);
        edit();
        see("start", selected(), "6 1 12 normal");
        for (int i = 0; i < 3; i++) clickAt(plus(i), 0);
        see("plus", selected(), "7 2 13 normal");
        s.act("hold shift", () -> hold(SHIFT));
        for (int i = 0; i < 3; i++) clickAt(plus(i), 0);
        see("shift and plus", selected(), "17 12 23 normal");
        clickAt(minus(2), 0);
        clickAt(minus(2), 0);
        clickAt(minus(2), 0);
        s.act("release", () -> hold());
        see("not below 1", selected(), "17 12 1 normal");
        clickAt(minus(1), 0);
        see("minus", selected(), "17 11 1 normal");
        type(0, "64", GLFW.GLFW_KEY_ENTER);
        type(1, "128", GLFW.GLFW_KEY_TAB);
        type(2, "250", 0);
        clickAt(AWAY, 0); // a click somewhere else is fine too
        see("typed", selected(), "64 128 250 normal");
        type(0, "999", GLFW.GLFW_KEY_ENTER);
        type(1, "7x-.", GLFW.GLFW_KEY_ENTER);
        see("only what is possible", selected(), "64 7 250 normal");
        type(1, "55", ESCAPE);
        see("escape keeps the old number and stays", () -> selected().get() + " " + (MC.screen instanceof EditorScreen), "64 7 250 normal true");
        type(1, "", GLFW.GLFW_KEY_ENTER);
        see("nothing typed", selected(), "64 7 250 normal");
        for (String next : List.of("often", "rare", "normal")) {
            clickAt(CHANCE, 0);
            see("chance", () -> ((DraftEntry) Mods.get(MC.screen, "selected")).chance(), next);
        }
        at(number(1));
        s.act("wheel", () -> { wheel(1); wheel(1); wheel(-1); });
        see("mouse wheel", selected(), "64 8 250 normal");
        // a swap without emeralds
        type(1, "0", GLFW.GLFW_KEY_ENTER);
        see("price 0 without anything to give", EditorClientTests::saveButton, GREY);
        clickAt(() -> slot(10), 0);
        clickAt(EXTRA, 0);
        see("a swap", EditorClientTests::saveButton, RED);
        clickAt(() -> slot(9), 0);
        clickAt(() -> new int[] {186, 43}, 0);
        see("room for a second item", () -> "" + pool().entries(false).getFirst().extras(), "[3 minecraft:iron_ingot, 5 minecraft:diamond]");
        clickAt(plus(1), 0);
        see("no room for emeralds then", selected(), "64 0 250 normal");
        clickAt(() -> new int[] {186, 43}, 0);
        clickAt(plus(1), 0);
        see("emeralds and one item", () -> selected().get() + " " + pool().entries(false).getFirst().extras(), "64 1 250 normal [3 minecraft:iron_ingot]");
        untouched("numbers");
    }

    private static void levelPage() {
        trade(1);
        edit();
        clickAt(level(1), 0);
        see("page of the level", () -> Mods.get(MC.screen, "selected") + " " + pool().drawsTogether(), "null true");
        clickAt(plus(0), 0);
        see("draws one more", () -> pool().pick(DraftPool.Side.BOTH)[0] + " " + draft().isChanged(), "3 true");
        clickAt(minus(0), 0);
        see("and back", () -> pool().pick(DraftPool.Side.BOTH)[0] + " " + draft().isChanged(), "2 false");
        clickAt(TOGETHER, 0);
        see("separately", () -> pool().drawsTogether() + " " + pool().pick(DraftPool.Side.SELLS)[0] + " " + pool().pick(DraftPool.Side.BUYS)[0], "false 1 1");
        type(0, "1-3", GLFW.GLFW_KEY_ENTER);
        see("a range", () -> pool().pick(DraftPool.Side.SELLS)[0] + "-" + pool().pick(DraftPool.Side.SELLS)[1], "1-3");
        type(1, "", GLFW.GLFW_KEY_ENTER);
        see("everything", () -> pool().pick(DraftPool.Side.BUYS) == null, true);
        clickAt(row(0), 0);
        s.act("chance", () -> s.check("a chance where something is drawn", ((AbstractWidget) Mods.get(MC.screen, "chance")).active));
        clickAt(level(1), 0);
        clickAt(TOGETHER, 0);
        see("together again", () -> draft().isChanged(), false);
        clickAt(level(5), 0);
        see("level 5", () -> pool().name(), "5");
        untouched("page of a level");
    }

    // ---------------------------------------------------------------- saving

    private static void savingShowsItsState() {
        trade(1, "farmer", FARMER);
        edit();
        see("nothing to save", EditorClientTests::saveButton, GREEN);
        clickAt(plus(1), 0);
        see("changed", EditorClientTests::saveButton, RED);
        clickAt(minus(1), 0);
        see("taken back by hand", EditorClientTests::saveButton, GREEN);
        clickAt(plus(1), 0);
        clickAt(level(2), 0);
        clickAt(row(0), 0);
        clickAt(plus(2), 0);
        see("dots at both levels", () -> draft().pools().stream().map(DraftPool::isChanged).toList().toString(), "[true, true, false, false, false]");
        at(SAVE);
        s.act("save", () -> { click(0); s.check("not green before the server has answered: " + saveButton(), !saveButton().equals(GREEN)); });
        waitFor("saved", () -> saveButton().equals(GREEN));
        s.act("file", () -> s.check("both levels at once: " + file("farmer"), file("farmer").contains("'minecraft:bread', 'count': 6, 'price': 2") && file("farmer").contains("'minecraft:apple', 'price': 2, 'limit': 13")));
        see("no question, prices count at once", EditorClientTests::dialog, "none");
        see("still at the same place", () -> pool().name() + " " + ((DraftEntry) Mods.get(MC.screen, "selected")).limit(), "2 13");
        clickAt(BACK, 0);
        waitFor("trade window", ClientTests::ready);
        s.act("price", () -> s.check("the trade window has the new price", ((TradeScreen) MC.screen).getMenu().getOffers().stream().anyMatch(offer -> offer.getCostA().is(Items.EMERALD) && offer.getCostA().getCount() == 2)));
        // new goods, and the roll that is offered
        edit();
        s.act("hold shift", () -> hold(SHIFT));
        clickAt(() -> slot(9), 0);
        s.act("release", () -> hold());
        type(1, "9", GLFW.GLFW_KEY_ENTER);
        clickAt(level(1), 0);
        type(0, "3", GLFW.GLFW_KEY_ENTER);
        clickAt(SAVE, 0);
        answer("answer.saved", 0);
        waitFor("rolled", () -> ((EditorScreen) MC.screen).getMenu().getOffers().stream().anyMatch(offer -> offer.getResult().is(Items.DIAMOND) && offer.getCostA().getCount() == 9));
        clickAt(PENCIL, 0);
        waitFor("trade window", ClientTests::ready);
        s.act("offers", () -> s.same("offers", ((TradeScreen) MC.screen).getMenu().getOffers().size(), 4));
        untouched("saving");
    }

    private static void leaving() {
        trade(1, "farmer", FARMER);
        edit();
        clickAt(plus(1), 0);
        for (Supplier<int[]> way : List.of(PENCIL, BACK)) {
            clickAt(way, 0);
            answer("ask.unsaved", 2);
            see("keep editing", () -> draft().isChanged() + " " + dialog(), "true none");
        }
        s.act("escape", () -> key(ESCAPE));
        waitFor("question", () -> dialog().equals("ask.unsaved"));
        at(AWAY);
        shot("editor_question");
        s.act("click behind it", () -> { move(195, 60 + 13); click(0); });
        see("nothing behind a question can be clicked", selected(), "6 2 12 normal");
        s.act("escape", () -> key(ESCAPE));
        see("escape means keep editing", () -> draft().isChanged() + " " + dialog(), "true none");
        s.act("inventory key", () -> key(GLFW.GLFW_KEY_E));
        answer("ask.unsaved", 0);
        waitFor("saved and left", ClientTests::ready);
        s.act("file", () -> s.check("saved", file("farmer").contains("'count': 6, 'price': 2")));
        edit();
        clickAt(plus(1), 0);
        s.act("escape", () -> key(ESCAPE));
        answer("ask.unsaved", 1);
        waitFor("left", ClientTests::ready);
        s.act("file", () -> s.check("not saved", file("farmer").contains("'count': 6, 'price': 2")));
        edit();
        see("thrown away for good", () -> dialog() + " " + draft().isChanged(), "none false");
        s.act("hold shift", () -> hold(SHIFT));
        clickAt(() -> slot(9), 0);
        s.act("release", () -> hold());
        clickAt(BACK, 0);
        answer("ask.unfinished", 1);
        see("unfinished goods", () -> pool().entries(false).size(), 3);
        clickAt(BACK, 0);
        answer("ask.unfinished", 0);
        waitFor("left", ClientTests::ready);
        untouched("leaving");
    }

    /** The window goes by itself, with something in the hand. */
    private static void keptDraft() {
        trade(1, "farmer", FARMER);
        edit();
        clickAt(plus(1), 0);
        clickAt(() -> slot(9), 0);
        onServer("the merchant is gone", player -> player.closeContainer());
        waitFor("closed", () -> MC.screen == null);
        untouched("closed with an item in the hand");
        talk();
        edit();
        answer("ask.kept", 1);
        see("the draft is back", () -> selected().get() + " " + held().isEmpty(), "6 2 12 normal true");
        clickAt(SAVE, 0);
        waitFor("saved", () -> saveButton().equals(GREEN));
        s.act("file", () -> s.check("saved", file("farmer").contains("'count': 6, 'price': 2")));
        onServer("closed again", player -> player.closeContainer());
        waitFor("closed", () -> MC.screen == null);
        talk();
        edit();
        see("nothing is left over", () -> dialog() + " " + draft().isChanged(), "none false");
        clickAt(plus(1), 0);
        onServer("closed", player -> player.closeContainer());
        waitFor("closed", () -> MC.screen == null);
        talk();
        edit();
        answer("ask.kept", 0);
        see("thrown away", () -> draft().isChanged(), false);
        // saving and closing at the same moment
        clickAt(plus(1), 0);
        at(SAVE);
        s.act("save and close", () -> { click(0); MC.player.closeContainer(); });
        waitFor("closed", () -> MC.screen == null);
        quiet(50);
        talk();
        edit();
        see("it was saved, so there is no draft", () -> dialog() + " " + draft().isChanged() + " " + selected().get(), "none false 6 3 12 normal");
        untouched("drafts");
    }

    private static void gameMode() {
        trade(1, "farmer", FARMER);
        edit();
        clickAt(plus(1), 0);
        clickAt(() -> slot(9), 0);
        onServer("survival", player -> player.setGameMode(GameType.SURVIVAL));
        waitFor("survival", () -> !MC.player.isCreative());
        clickAt(row(2), 0);
        clickAt(DELETE, 0);
        clickAt(SAVE, 0);
        answer("answer.not_creative", 0);
        s.act("refused", () -> s.check("nothing was saved, the draft stays", draft().isChanged() && file("farmer").equals(FARMER) && saveButton().equals(RED)));
        onServer("creative", player -> player.setGameMode(GameType.CREATIVE));
        waitFor("creative", () -> MC.player.isCreative());
        clickAt(SAVE, 0);
        waitFor("saved", () -> saveButton().equals(GREEN));
        untouched("another game mode");
    }

    private static void changedFile() {
        trade(1, "farmer", FARMER);
        edit();
        for (int answer : new int[] {2, 1, 0}) {
            String theirs = FARMER.replace("'price': 3", "'price': " + (20 + answer));
            clickAt(plus(1), 0);
            onServer("somebody else", player -> Files.write("farmer.json", theirs));
            clickAt(SAVE, 0);
            answer("ask.changed", answer);
            s.act("answer " + answer, () -> {
                if (answer == 2) s.check("keep editing: " + selected().get(), selected().get().equals("6 2 12 normal") && draft().isChanged() && file("farmer").equals(theirs));
                if (answer == 1) s.check("their file: " + entries(false), !draft().isChanged() && pool().entries(false).get(1).price() == 21 && file("farmer").equals(theirs));
            });
            if (answer == 0) waitFor("overwritten", () -> saveButton().equals(GREEN) && file("farmer").contains("'count': 6, 'price': 2") && file("farmer").contains("'price': 21"));
        }
        untouched("a changed file");
    }

    private static void brokenFile() {
        String broken = FARMER.substring(0, FARMER.length() - 9);
        trade(1, "farmer", broken);
        edit();
        answer("ask.broken_file", 0);
        s.act("normal offers", () -> s.check("the normal offers are shown", !pool().entries(false).isEmpty() && !draft().isChanged()));
        clickAt(plus(1), 0);
        clickAt(SAVE, 0);
        answer("ask.replace_broken", 1);
        see("nothing was written", () -> file("farmer"), broken);
        clickAt(SAVE, 0);
        answer("ask.replace_broken", 0);
        answer("answer.saved", -1);
        s.act("file", () -> s.check("replaced, with a copy", !file("farmer").equals(broken) && Files.all().keySet().stream().anyMatch(name -> name.startsWith("backup/"))));
        trade(1, "farmer", FARMER.replace("'minecraft:cake'", "'minecraft:caek'"));
        edit();
        answer("ask.broken_parts", 0);
        clickAt(row(1), 0);
        see("the entry is marked", () -> pool().entries(false).get(1).kind(), DraftEntry.Kind.BROKEN);
        shot("editor_broken_entry");
        clickAt(row(0), 0);
        clickAt(plus(1), 0);
        clickAt(SAVE, 0);
        waitFor("saved", () -> saveButton().equals(GREEN));
        s.act("file", () -> s.check("what cannot be read is still there", file("farmer").contains("minecraft:caek")));
        untouched("a broken file");
    }

    private static void restoring() {
        trade(1, "farmer", FARMER);
        edit();
        clickAt(level(1), 0);
        clickAt(RESTORE, 0);
        answer("ask.restore", 1);
        see("cancelled", () -> file("farmer"), FARMER);
        clickAt(RESTORE, 0);
        answer("ask.restore", 0);
        answer("answer.restored", 0);
        s.act("file", () -> s.check("no file any more, only a copy", file("farmer").isEmpty() && Files.all().size() == 1));
        clickAt(level(1), 0);
        clickAt(plus(0), 0);
        clickAt(RESTORE, 0);
        answer("ask.restore_draft", 0);
        see("only the draft", () -> draft().isChanged(), false);
        waitFor("rolled", () -> ((EditorScreen) MC.screen).getMenu().getOffers().size() == 2);
        clickAt(ROLL, 0);
        waitFor("rolled once more", () -> ((AbstractWidget) Mods.get(MC.screen, "reroll")).active);
        untouched("restoring");
    }

    // ---------------------------------------------------------------- any click, any key, anywhere

    private static Map<String, Supplier<int[]>> places() {
        Map<String, Supplier<int[]>> places = new LinkedHashMap<>();
        places.put("diamonds", () -> slot(9));
        places.put("sword", () -> slot(20));
        places.put("hotbar", () -> slot(2));
        places.put("empty slot", () -> slot(14));
        places.put("box", () -> slot(35));
        places.put("goods", row(0));
        places.put("text of a row", () -> new int[] {60, row(0).get()[1]});
        places.put("empty place", row(2));
        places.put("item in the middle", GOODS);
        places.put("extra", EXTRA);
        places.put("number", number(1));
        places.put("plus", plus(0));
        places.put("chance", CHANCE);
        places.put("level", level(2));
        places.put("delete", DELETE);
        places.put("save", SAVE);
        places.put("back", BACK);
        places.put("border", () -> new int[] {3, 100});
        places.put("outside", () -> new int[] {-15, 60});
        return places;
    }

    private static int tried;

    private static void combination(String place, Supplier<int[]> at, String what, int[] held, boolean inHand, Runnable action) {
        s.act("prepare", () -> {
            if (MC.screen instanceof TradeScreen screen) { // left by a click on "back" or a key
                hold();
                Mods.call(Mods.type("com.drehverschluss.tradescope.client.ClientEditing"), "open", screen.getMenu());
            }
        });
        waitFor("editor", () -> MC.screen instanceof EditorScreen);
        s.act("prepare", () -> {
            dialogs().clear();
            Mods.set(MC.screen, EditorScreen.class, "number", null);
            Mods.call(MC.screen, "choose", draft().pools().getFirst());
            Mods.set(MC.screen, EditorScreen.class, "selected", pool().entries(false).isEmpty() ? null : pool().entries(false).getFirst());
            Mods.call(MC.screen, "putBack");
            if (inHand) Mods.call(MC.screen, "take", 23, false);
            hold(held);
            int[] p = at.get();
            move(p[0], p[1]);
        });
        s.pause(1);
        s.act(what, action);
        s.pause(1);
        s.act("check", () -> {
            tried++;
            String name = what + " on " + place + " with " + java.util.Arrays.toString(held) + (inHand ? " and an item in the hand" : "");
            if (!(MC.screen instanceof MerchantWindow)) s.check(name + ": the window is still open, now " + MC.screen, false);
            if (!MC.player.containerMenu.getCarried().isEmpty()) s.check(name + ": nothing at the real cursor", false);
            if (!before.endsWith(slots())) s.check(name + ": nothing moved, but " + slots(), false);
            if (sent().stream().anyMatch(packet -> !packet.startsWith("tradescope:editor") && !packet.contains(":"))) {
                s.check(name + ": no click reaches the server, but " + sent(), false);
                watch();
            }
        });
    }

    /** Also with the mods that sort, delete, drop and open things. */
    private static void everythingAnywhere(boolean inHand) {
        trade(1, "farmer", FARMER);
        edit();
        s.act("count", () -> tried = 0);
        places().forEach((place, at) -> {
            for (int[] held : new int[][] {{}, {SHIFT}, {GLFW.GLFW_KEY_LEFT_CONTROL}, {SHIFT, GLFW.GLFW_KEY_LEFT_ALT}}) {
                for (int button = 0; button < 5; button++) {
                    if (button == 3 && Mods.loaded("quark")) continue; // the back key of Quark closes every window
                    int b = button;
                    combination(place, at, "click " + b, held, inHand, () -> click(b));
                    if (b < 3) combination(place, at, "double click " + b, held, inHand, () -> { click(b); click(b); });
                    if (b < 3) combination(place, at, "drag " + b, held, inHand, () -> {
                        button(b, true);
                        for (int slot = 9; slot < 15; slot++) move(slot(slot)[0], slot(slot)[1]);
                        move(-15, 60);
                        button(b, false);
                    });
                }
                combination(place, at, "wheel", held, inHand, () -> { wheel(1); wheel(-1); });
                combination(place, at, "keys", held, inHand, () -> {
                    for (int key : new int[] {GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_9, GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_UP}) key(key);
                });
            }
        });
        s.act("release", () -> { hold(); if (MC.screen instanceof EditorScreen) dialogs().clear(); });
        quiet(20);
        s.act("count", () -> s.check(tried + " combinations tried", tried > 700));
        agree("after all clicks in the editor");
        s.act("count", () -> s.same("items after all clicks in the editor", owned() + slots(), before));
    }

    /** No point of the screen leads to a slot of the menu, so no other mod finds one to sort or to empty. */
    private static void hiddenSlots(String style) {
        style(style);
        trade(1, "farmer", FARMER);
        edit();
        s.act("slots", () -> {
            EditorScreen screen = (EditorScreen) MC.screen;
            List<Integer> found = new ArrayList<>();
            for (double x = 0; x < screen.width; x += 3) for (double y = 0; y < screen.height; y += 3) {
                Slot slot = (Slot) Mods.call(screen, "findSlot", x, y);
                if (slot != null) found.add(slot.index);
            }
            s.same(style + ": slots that can be reached", found, List.of());
            s.same(style + ": size", screen.getXSize() + "x" + screen.getYSize(), 280 + 2 * Styles.active().background().margin() + "x" + (height() + 2 * Styles.active().background().margin()));
        });
        clickAt(() -> slot(9), 0);
        clickAt(row(2), 0);
        clickAt(plus(1), 0);
        see(style + ": clicks hit their places", () -> entries(false).replaceAll(".*, ", ""), "5 minecraft:diamond 1 12]");
        shot("editor_" + style);
        // the trade window has its slots back
        clickAt(BACK, 0);
        answer("ask.unsaved", 1);
        waitFor("trade window", ClientTests::ready);
        ClientTests.offerAll(9); // on the table, the item stays where it is
        s.act("slots", () -> s.check(style + ": the slots of the trade window are back", ((TradeScreen) MC.screen).getMenu().slots.stream().filter(slot -> slot.x > 0).count() == 36));
        untouched(style);
    }

    /** A style of a resource pack from before there was an editor: the editor uses the vanilla style, the trade window keeps its own. */
    private static void otherStyle() {
        Map<ResourceLocation, Style> all = new java.util.HashMap<>();
        s.act("style without an editor", () -> {
            Styles.all().forEach(style -> all.put(style.id(), style));
            Style vanilla = Styles.all().getFirst();
            Style.Picture picture = vanilla.background();
            ResourceLocation id = ResourceLocation.parse("tradescope:plain");
            Map<ResourceLocation, Style> more = new java.util.HashMap<>(all);
            more.put(id, new Style(id, vanilla.name(), null, 1, new Style.Picture(picture.texture(), null, picture.hotbar(), null, null, null, null, null, Map.of(), false, 3), false, vanilla.offsets(), vanilla.sprites(), vanilla.colors()));
            Mods.call(Styles.class, "finishReload", more);
        });
        style("plain");
        trade(1, "farmer", FARMER);
        see("trade window", () -> ((MerchantWindow) MC.screen).getXSize() + " " + Styles.active().id(), "286 tradescope:plain");
        edit();
        see("editor", () -> ((MerchantWindow) MC.screen).getXSize() + " " + Styles.forEditor().id(), "280 tradescope:vanilla");
        clickAt(plus(1), 0);
        see("clicks hit their places", selected(), "6 2 12 normal");
        clickAt(BACK, 0);
        answer("ask.unsaved", 1);
        waitFor("trade window", ClientTests::ready);
        see("trade window again", () -> ((MerchantWindow) MC.screen).getXSize(), 286);
        s.act("styles", () -> Mods.call(Styles.class, "finishReload", all));
        style("vanilla");
    }

    /** Groups instead of levels, and the longest list of the game. */
    private static void wanderingTrader() {
        trade(1);
        s.step("close", () -> MC.player.closeContainer(), () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
        onServer("wandering trader", player -> {
            villager.discard();
            var trader = EntityType.WANDERING_TRADER.create(player.serverLevel());
            trader.setNoAi(true);
            trader.moveTo(player.getX(), player.getY(), player.getZ() + 2);
            player.serverLevel().addFreshEntity(trader);
            player.interactOn(trader, InteractionHand.MAIN_HAND);
        });
        waitFor("trade window", ClientTests::ready);
        s.pause(5);
        edit();
        see("two groups", () -> draft().pools().stream().map(DraftPool::name).toList(), List.of("common", "rare"));
        clickAt(plus(1), 0);
        s.act("time", () -> {
            for (int i = 0; i < 200; i++) Mods.call(MC.screen, "update");
            long start = System.nanoTime();
            for (int i = 0; i < 200; i++) Mods.call(MC.screen, "update");
            long micros = (System.nanoTime() - start) / 200_000;
            s.check("working out the window takes " + micros + " microseconds a frame with " + pool().entries(false).size() + " entries", micros < 1500);
        });
        clickAt(level(2), 0);
        see("page of the second group", () -> pool().name() + " " + Mods.get(MC.screen, "selected"), "rare null");
        clickAt(SAVE, 0);
        answer("answer.saved", 0);
        waitFor("rolled", () -> ((AbstractWidget) Mods.get(MC.screen, "reroll")).active && dialogs().isEmpty());
        s.act("file", () -> s.check("both groups are in the file", file("minecraft_wandering_trader").contains("'common'") && file("minecraft_wandering_trader").contains("'rare'")));
        s.act("offers", () -> s.same("offers", ((EditorScreen) MC.screen).getMenu().getOffers().size(), 6));
        onServer("away", player -> player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.npc.WanderingTrader.class, new AABB(player.blockPosition()).inflate(20)).forEach(net.minecraft.world.entity.Entity::discard));
    }

    // ---------------------------------------------------------------- merchants of other mods, and groups instead of levels

    /** Any merchant, and the editor for it. */
    static void editorFor(String type, String... files) {
        trade(1);
        s.step("close", () -> MC.player.closeContainer(), () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
        onServer(type, player -> {
            Files.use(player.server, files);
            villager.discard();
            clearMobs(player);
            var id = ResourceLocation.parse(type);
            Mob mob;
            if (net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.containsKey(id)) {
                Villager other = EntityType.VILLAGER.create(player.serverLevel());
                other.setVillagerData(other.getVillagerData().setProfession(net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.get(id)));
                mob = other;
            } else mob = (Mob) net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(id).create(player.serverLevel());
            mob.setNoAi(true);
            mob.moveTo(player.getX(), player.getY(), player.getZ() + 2);
            player.serverLevel().addFreshEntity(mob);
            player.interactOn(mob, InteractionHand.MAIN_HAND);
        });
        waitFor("trade window", ClientTests::ready);
        s.pause(5);
        s.act("remember", () -> { before = owned() + slots(); watch(); });
        edit();
    }

    static void clearMobs(ServerPlayer player) {
        player.serverLevel().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(20)).forEach(Mob::discard);
    }

    private static String shownGroups() {
        StringBuilder text = new StringBuilder();
        for (AbstractWidget button : (AbstractWidget[]) Mods.get(MC.screen, "levels")) if (button.visible) text.append((boolean) Mods.get(button, "selected") ? "[" : "").append(button.getMessage().getString()).append((boolean) Mods.get(button, "selected") ? "] " : " ");
        return text.toString().trim();
    }

    /** More groups than there is room for. */
    private static void manyGroups() {
        StringBuilder file = new StringBuilder("{ 'trader': 'minecraft:wandering_trader', 'groups': { ");
        for (int i = 1; i <= 11; i++) file.append(i > 1 ? ", " : "").append("'g").append(i).append("': { 'sells': [ { 'item': 'minecraft:stick', 'count': ").append(i).append(", 'price': 1 } ] }");
        editorFor("minecraft:wandering_trader", "many", file.append(" } }").toString());
        see("first page", EditorClientTests::shownGroups, "[1] 2 3 4 >");
        clickAt(level(5), 0);
        see("second page", EditorClientTests::shownGroups, "5 6 7 8 >");
        clickAt(level(2), 0);
        see("group 6", () -> shownGroups() + " " + pool().name() + " " + entries(false), "5 [6] 7 8 > g6 [6 minecraft:stick 1 12]");
        clickAt(level(5), 0);
        see("last page", EditorClientTests::shownGroups, "9 10 11 + >");
        clickAt(level(3), 0);
        see("group 11", () -> shownGroups() + " " + pool().name(), "9 10 [11] + > g11");
        clickAt(() -> slot(9), 0);
        clickAt(row(1), 0);
        see("new goods in the last group", () -> entries(false), "[11 minecraft:stick 1 12, 5 minecraft:diamond ? 12]");
        clickAt(level(5), 0);
        see("round again", EditorClientTests::shownGroups, "1 2 3 4 >");
        clickAt(level(1), 0);
        clickAt(SAVE, 0);
        see("the grey button jumps to the right page", () -> shownGroups() + " " + pool().name() + " " + ((DraftEntry) Mods.get(MC.screen, "selected")).stack(), "9 10 [11] + > g11 5 minecraft:diamond");
        clickAt(plus(1), 0);
        clickAt(SAVE, 0);
        answer("answer.saved", -1);
        see("still there after saving", () -> shownGroups() + " " + saveButton(), "9 10 [11] + > " + GREEN);
        clickAt(level(4), 0);
        see("one more", () -> shownGroups() + " " + pool().name(), "9 10 11 [12] > pool_12");
        clickAt(level(5), 0);
        see("the plus on a page of its own", EditorClientTests::shownGroups, "+ >");
        clickAt(level(1), 0);
        clickAt(DELETE, 0);
        see("and away again", () -> shownGroups() + " " + pool().name(), "9 10 11 [12] > pool_12");
        clickAt(DELETE, 0);
        see("as it was saved", () -> shownGroups() + " " + saveButton(), "9 10 [11] + > " + GREEN);
        s.act("file", () -> s.check("all groups are in the file", java.util.stream.IntStream.rangeClosed(1, 11).allMatch(i -> file("many").contains("'g" + i + "'"))));
        untouched("many groups");
    }

    private static void groupChance() {
        editorFor("minecraft:wandering_trader", "w", "{ 'trader': 'minecraft:wandering_trader', 'groups': { 'common': { 'pick': 1, 'sells': [ { 'item': 'minecraft:stick', 'price': 1 } ] }, 'rare': { 'group_chance': 0.4, 'sells': [ { 'item': 'minecraft:apple', 'price': 1 } ] } } }");
        clickAt(level(2), 0);
        Supplier<Object> shown = () -> ((List<?>) Mods.call(MC.screen, "values")).stream().map(value -> (String) Mods.get(value, "shown")).toList();
        see("goods, wants and the chance", shown, List.of("all", "all", "40%"));
        clickAt(plus(2), 0);
        see("plus", shown, List.of("all", "all", "41%"));
        s.act("hold shift", () -> hold(SHIFT));
        clickAt(minus(2), 0);
        s.act("release", () -> hold());
        see("shift and minus", shown, List.of("all", "all", "31%"));
        type(2, "12.5", GLFW.GLFW_KEY_ENTER);
        see("typed", shown, List.of("all", "all", "12.5%"));
        at(number(2));
        shot("editor_group_chance");
        type(2, "33,3", GLFW.GLFW_KEY_ENTER);
        see("with a comma", shown, List.of("all", "all", "33.3%"));
        type(2, "900", GLFW.GLFW_KEY_ENTER);
        see("not more than always", shown, List.of("all", "all", "100%"));
        type(2, "x-", GLFW.GLFW_KEY_ENTER);
        see("nonsense changes nothing", shown, List.of("all", "all", "100%"));
        type(2, "40", GLFW.GLFW_KEY_ENTER);
        see("as it was", () -> draft().isChanged() + " " + shown.get(), "false [all, all, 40%]");
        clickAt(level(1), 0);
        see("always there", shown, List.of("1", "100%"));
        type(1, "0", GLFW.GLFW_KEY_ENTER);
        clickAt(level(2), 0);
        type(2, "0", GLFW.GLFW_KEY_ENTER);
        clickAt(SAVE, 0);
        answer("answer.saved", 0);
        waitFor("rolled", () -> ((AbstractWidget) Mods.get(MC.screen, "reroll")).active && dialogs().isEmpty());
        waitFor("the new offers have arrived", () -> MC.screen instanceof EditorScreen window && window.getMenu().getOffers().isEmpty());
        see("a merchant without any offer", () -> ((EditorScreen) MC.screen).getMenu().getOffers().size(), 0);
        clickAt(BACK, 0);
        waitFor("trade window", ClientTests::ready);
        shot("trade_without_offers");
        s.act("still open", () -> s.check("the empty trade window works", MC.screen instanceof TradeScreen));
        untouched("chance of a group");
    }

    static final Supplier<int[]> NAME = () -> new int[] {150, 25};

    /** The plus behind the pools: a new one with a name of its own, goods, and away again. */
    private static void newPool() {
        editorFor("minecraft:wandering_trader");
        see("a plus behind the pools", EditorClientTests::shownGroups, "[1] 2 +");
        clickAt(level(3), 0);
        see("its page is open", () -> shownGroups() + " " + pool().title().getString() + " " + Mods.get(MC.screen, "selected") + " " + ((List<?>) Mods.call(MC.screen, "values")).stream().map(value -> (String) Mods.get(value, "shown")).toList(), "1 2 [3] + Pool 3 null [1, 100%]");
        clickAt(NAME, 0);
        s.act("letters", () -> { s.check("a field for the name", ((EditorScreen) MC.screen).isWriting()); ClientInput.type("Even 1e"); });
        s.act("the key of the inventory", () -> key(GLFW.GLFW_KEY_E));
        see("still writing", () -> ((EditorScreen) MC.screen).isWriting(), true);
        s.act("done", () -> key(GLFW.GLFW_KEY_ENTER));
        see("the name", () -> pool().title().getString(), "Even 1e");
        clickAt(NAME, 0);
        s.act("letters", () -> { ClientInput.type("no"); key(GLFW.GLFW_KEY_ESCAPE); });
        see("escape changes nothing", () -> pool().title().getString(), "Even 1e");
        type(1, "20", GLFW.GLFW_KEY_ENTER);
        clickAt(SAVE, 0);
        answer("answer.saved", -1); // the first file of this merchant
        see("still there", () -> shownGroups() + " " + pool().title().getString(), "1 2 [3] + Even 1e");
        clickAt(() -> slot(9), 0);
        clickAt(row(0), 0);
        clickAt(plus(1), 0);
        clickAt(level(3), 0);
        clickAt(DELETE, 0);
        answer("ask.delete_pool", 1);
        see("cancelled", EditorClientTests::shownGroups, "1 2 [3] +");
        clickAt(DELETE, 0);
        answer("ask.delete_pool", 0);
        see("deleted", () -> shownGroups() + " " + saveButton().equals(GREEN), "1 [2] + false");
        clickAt(SAVE, 0);
        answer("answer.saved", -1);
        s.act("file", () -> s.check("not in the file any more: " + file("minecraft_wandering_trader").contains("pool_3"), !file("minecraft_wandering_trader").contains("pool_3")));
        untouched("a new pool");
        trade(1);
        edit();
        see("no plus for professions", EditorClientTests::shownGroups, "[1] 2 3 4 5");
        clickAt(level(1), 0);
        clickAt(NAME, 0);
        see("and no other name", () -> ((EditorScreen) MC.screen).isWriting(), false);
    }

    private static void goblin() {
        editorFor("goblintraders:goblin_trader");
        see("its groups", () -> draft().pools().stream().map(DraftPool::name).toList(), List.of("common", "uncommon", "rare", "epic", "legendary"));
        see("five pools and the plus", EditorClientTests::shownGroups, "[1] 2 3 4 5 +");
        clickAt(level(5), 0);
        clickAt(level(5), 0);
        at(level(5));
        shot("editor_goblin");
        see("names", () -> draft().pools().stream().map(pool -> pool.title().getString()).toList(), List.of("Common", "Uncommon", "Rare", "Epic", "Legendary"));
        clickAt(ROLL, 0);
        waitFor("rolled", () -> ((AbstractWidget) Mods.get(MC.screen, "reroll")).active);
        s.pause(5);
        s.act("offers", () -> {
            int client = ((EditorScreen) MC.screen).getMenu().getOffers().size();
            s.same("offers of the goblin", server(player -> ((net.minecraft.world.inventory.MerchantMenu) player.containerMenu).trader.getOffers().size()), client);
        });
        clickAt(minus(1), 0);
        clickAt(SAVE, 0);
        answer("answer.saved", -1);
        s.act("file", () -> s.check("saved with every group", file("goblintraders_goblin_trader").contains("'legendary'") && file("goblintraders_goblin_trader").contains("'group_chance': 0.74")));
        untouched("goblin");
    }

    private static void hunter() {
        editorFor("morevillagers:hunter");
        see("levels", EditorClientTests::shownGroups, "[1] 2 3 4 5");
        see("its name", () -> draft().trader().getString(), "Hunter");
        clickAt(() -> slot(9), 0);
        clickAt(() -> row(pool().entries(false).size()).get(), 0);
        clickAt(plus(1), 0);
        shot("editor_hunter");
        clickAt(SAVE, 0);
        answer("answer.saved", 0);
        waitFor("rolled", () -> ((AbstractWidget) Mods.get(MC.screen, "reroll")).active && dialogs().isEmpty());
        s.act("file", () -> s.check("only the first level", file("morevillagers_hunter").contains("'1'") && !file("morevillagers_hunter").contains("'2'")));
        untouched("hunter");
    }

    /** A villager inside a block: a real click on it, the editor, a roll, and the block is broken while the editor is open. */
    private static void traderBlock() {
        trade(1);
        s.step("close", () -> MC.player.closeContainer(), () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
        net.minecraft.core.BlockPos[] pos = new net.minecraft.core.BlockPos[1];
        onServer("block", player -> {
            Files.use(player.server);
            pos[0] = player.blockPosition().offset(0, 0, 2);
            ItemStack item = new ItemStack(Mods.item("easy_villagers:villager"));
            Mods.call(Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", item, villager);
            clearMobs(player);
            player.serverLevel().setBlock(pos[0], net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.parse("easy_villagers:trader")).defaultBlockState(), 3);
            Mods.call(player.serverLevel().getBlockEntity(pos[0]), "setVillager", item);
        });
        s.pause(20);
        onServer("empty hand", player -> player.getInventory().selected = 1);
        onServer("open", player -> player.gameMode.useItemOn(player, player.level(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos[0]), net.minecraft.core.Direction.NORTH, pos[0], false)));
        waitFor("trade window", ClientTests::ready);
        s.pause(5);
        s.act("remember", () -> { before = owned() + slots(); watch(); });
        edit();
        clickAt(() -> slot(9), 0);
        clickAt(() -> row(pool().entries(false).size()).get(), 0);
        clickAt(plus(1), 0);
        clickAt(SAVE, 0);
        answer("answer.saved", 0);
        waitFor("rolled", () -> ((AbstractWidget) Mods.get(MC.screen, "reroll")).active && dialogs().isEmpty());
        s.act("offers", () -> {
            int client = ((EditorScreen) MC.screen).getMenu().getOffers().size();
            s.same("offers in the block", server(player -> Mods.inside(player.serverLevel().getBlockEntity(pos[0])).getOffers().size()), client);
        });
        shot("editor_trader_block");
        String[] saved = new String[1];
        s.act("remember the file", () -> saved[0] = file("minecraft_farmer"));
        clickAt(plus(1), 0);
        onServer("the block is gone", player -> player.serverLevel().destroyBlock(pos[0], false));
        s.pause(20);
        clickAt(SAVE, 0);
        waitFor("answer or closed", () -> MC.screen == null || MC.screen instanceof EditorScreen && !dialogs().isEmpty());
        s.act("not saved", () -> s.check("nothing is saved without the block", !saved[0].isEmpty() && file("minecraft_farmer").equals(saved[0])));
        untouched("trader block");
        onServer("away", player -> player.getInventory().selected = 0);
    }

    // ---------------------------------------------------------------- outside of the editor

    private static NativeImage picture;

    /** Apart from the pencil nothing in the trade window depends on the game mode. */
    private static void sameTradeWindow() {
        for (String style : List.of("vanilla", "hudscope", "ashen")) {
            style(style);
            trade(1, "farmer", FARMER);
            at(() -> new int[] {150, 120});
            s.pause(60);
            s.act("picture", () -> picture = Screenshot.takeScreenshot(MC.getMainRenderTarget()));
            onServer("survival", player -> player.setGameMode(GameType.SURVIVAL));
            waitFor("survival", () -> !MC.player.isCreative());
            s.pause(60);
            s.act("compare", () -> {
                TradeScreen screen = (TradeScreen) MC.screen;
                double scale = MC.getWindow().getGuiScale();
                int left = (int) Mods.get(screen, "left"), top = (int) Mods.get(screen, "top"), different = 0, pencil = 0;
                try (NativeImage now = Screenshot.takeScreenshot(MC.getMainRenderTarget()); NativeImage then = picture) {
                    for (int x = 2; x < 278; x++) for (int y = 2; y < height() - 2; y++) {
                        int pixelX = (int) ((left + x + 0.5) * scale), pixelY = (int) ((top + y + 0.5) * scale);
                        if (now.getPixelRGBA(pixelX, pixelY) == then.getPixelRGBA(pixelX, pixelY)) continue;
                        if (x >= header("edit")[0] - 7 && x < header("edit")[0] + 7 && y >= 5 && y < 19) pencil++;
                        else different++;
                    }
                }
                s.same(style + ": pixels that differ besides the pencil", different, 0);
                s.check(style + ": the pencil is there in creative mode only: " + pencil, pencil > 100);
            });
        }
        style("vanilla");
    }

    // ---------------------------------------------------------------- the connection ends

    /** With some mods the game asks about experimental settings before it opens a world again. Goes on without a backup. */
    private static boolean confirmed() {
        if (MC.screen instanceof BackupConfirmScreen screen) {
            screen.children().stream().filter(child -> child instanceof Button button && button.getMessage().equals(Component.translatable("selectWorld.backupJoinSkipButton"))).findFirst().ifPresent(button -> ((Button) button).onPress());
        }
        return true;
    }

    /** Leaves the world with a draft and an item in the hand, and comes back: other registries, the same draft. */
    static void leave() {
        s.step("leave", 60_000, () -> { MC.level.disconnect(); MC.disconnect(new GenericMessageScreen(Component.literal(""))); MC.setScreen(new TitleScreen()); }, () -> MC.level == null && MC.getSingleplayerServer() == null && MC.screen instanceof TitleScreen);
    }

    static void comeBack() {
        s.step("come back", 60_000, () -> MC.createWorldOpenFlows().openWorld("tests", () -> {}), () -> confirmed() && MC.player != null && MC.level != null && MC.screen == null && MC.getSingleplayerServer() != null && !MC.getSingleplayerServer().getPlayerList().getPlayers().isEmpty());
        s.pause(100);
    }

    private static void leaveTheWorld() {
        trade(1, "farmer", FARMER);
        edit();
        clickAt(plus(1), 0);
        clickAt(() -> slot(20), 0);
        clickAt(row(1), 0);
        clickAt(() -> slot(9), 0);
        see("in the hand", () -> "" + held(), "5 minecraft:diamond");
        leave();
        comeBack();
        s.act("items", () -> s.same("items after coming back", owned() + slots(), before));
        onServer("the villager again", player -> meet(player, 1));
        s.pause(3);
        talk();
        edit();
        answer("ask.kept", 1);
        see("the draft is back", () -> entries(false), "[6 minecraft:bread 2 12, 1 minecraft:diamond_sword 3 12]");
        clickAt(() -> slot(9), 0);
        clickAt(row(2), 0);
        clickAt(plus(1), 0);
        clickAt(SAVE, 0);
        waitFor("saved", () -> dialog().equals("answer.saved"));
        answer("answer.saved", -1);
        s.act("file", () -> s.check("saved after coming back", file("farmer").contains("minecraft:diamond'") && file("farmer").contains("minecraft:diamond_sword")));
        untouched("leaving the world");
        s.act("end", () -> { server(player -> { Files.use(player.server); player.setGameMode(GameType.SURVIVAL); return null; }); MC.player.closeContainer(); });
    }
}
