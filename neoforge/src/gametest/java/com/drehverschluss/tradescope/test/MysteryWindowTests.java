package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.EditorClientTests.note;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientMysteries;
import com.drehverschluss.tradescope.client.editor.MysteryDraft;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.trader.TraderFiles;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.lwjgl.glfw.GLFW;

/** The window for mystery goods with real clicks and keys: opened with the item in the hand and out of the editor, every page, saving, and the way a pack developer goes from the creative inventory to a trader. */
final class MysteryWindowTests {
    private static final int SHIFT = GLFW.GLFW_KEY_LEFT_SHIFT, ESCAPE = GLFW.GLFW_KEY_ESCAPE, ENTER = GLFW.GLFW_KEY_ENTER;
    private static final Supplier<int[]> PICTURE = () -> new int[] {122, 43}, KIND = () -> new int[] {165, 43}, NAME = () -> new int[] {150, 62}, ODDS = () -> new int[] {157, 77}, MORE = () -> new int[] {157, 91}, TRY = () -> new int[] {157, 105}, ALL = () -> new int[] {200, 12},
        NEW = () -> new int[] {239, 65}, SAVE = () -> new int[] {239, 84}, BACK = () -> new int[] {239, 105}, AWAY = () -> new int[] {105, 3};
    private static Script s;
    private static int clicks;

    private MysteryWindowTests() {}

    static void use(Script script) {
        s = script;
        EditorClientTests.use(script);
        wholeWay();
        pages();
        refusals();
        changedBySomebody();
        leaving();
        reset();
    }

    static void looks(Script script, boolean small) {
        s = script;
        EditorClientTests.use(script);
        for (String style : List.of("ashen", "hudscope", "vanilla")) pictures(style, small);
        reset();
    }

    private static int[] powerRow() {
        return row(((List<?>) Mods.call(MC.screen, "rows")).size() - 1, 160);
    }

    private static String level() {
        var power = draft().odds().power();
        return power.mode() + " " + power.from() + " " + power.to();
    }

    /** The power level with Dungeon Difficulty: the last line of the odds, the page behind it, a try and a loot table. @param scale of the window, 1 means 320 x 240 */
    static void power(Script script, int scale) {
        s = script;
        boolean apotheosis = net.neoforged.fml.ModList.get().isLoaded("apotheosis"), rarity = net.neoforged.fml.ModList.get().isLoaded("raritycore");
        String goods = net.neoforged.fml.ModList.get().isLoaded("rogues") ? "tradescope:one_handed" : "tradescope:weapon";
        s.act("size", () -> {
            GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), scale == 3 ? 1410 : scale == 2 ? 940 : 640, scale == 3 ? 720 : 480);
            MC.options.guiScale().set(Math.max(2, scale));
            MC.resizeDisplay();
        });
        for (String style : List.of("ashen", "hudscope", "vanilla")) {
            String name = "power" + scale + "_" + style + "_";
            s.act("style", () -> ClientConfig.STYLE.set("tradescope:" + style));
            s.pause(15);
            open(goods);
            clickAt(ODDS, 0);
            picture(name + "odds");
            s.act("all of it without scrolling", () -> {
                List<?> rows = (List<?>) Mods.call(MC.screen, "rows");
                s.same("rows", rows.size(), draft().tiers().size() + 2);
                s.check("inside of the field", rows.size() * (int) Mods.call(MC.screen, "rowHeight", rows.size()) <= 80);
                s.same("as it comes", level(), apotheosis ? "WORLD_TIER 0 0" : "OFF 0 0");
            });
            at(MysteryWindowTests::powerRow);
            shot("goods_" + name + "odds_hint");
            clickAt(MysteryWindowTests::powerRow, 0);
            s.act("its own page", () -> s.same("page", page(), "POWER"));
            picture(name + "page");
            for (int mode = 0; mode < (apotheosis ? 3 : 2); mode++) {
                int now = mode;
                at(() -> new int[] {150, 42 + 12 * now});
                shot("goods_" + name + "mode_" + mode);
            }
            clickAt(() -> new int[] {150, 54}, 0);
            s.act("fixed", () -> s.same("fixed", level(), "FIXED 1 5"));
            at(() -> new int[] {150, 80});
            s.act("wheel", () -> { wheel(1); wheel(1); wheel(-1); });
            s.act("lowest", () -> s.same("wheel", level(), "FIXED 2 5"));
            clickAt(() -> new int[] {195, 93}, 0);
            clickAt(() -> new int[] {159, 80}, 0);
            clickAt(() -> new int[] {159, 80}, 0);
            s.act("buttons", () -> s.same("never below 1", level(), "FIXED 1 6"));
            clickAt(() -> new int[] {178, 80}, 0);
            picture(name + "typing");
            s.act("type", () -> { MC.screen.keyPressed(GLFW.GLFW_KEY_A, 0, GLFW.GLFW_MOD_CONTROL); type("9"); key(ENTER); });
            s.act("typed", () -> s.same("the other end follows", level(), "FIXED 9 9"));
            at(() -> new int[] {150, 93});
            s.act("large steps", () -> { hold(SHIFT); wheel(-1); hold(); });
            s.act("down", () -> s.same("the other end follows", level(), "FIXED 1 1"));
            s.act("one to five", () -> { for (int i = 0; i < 4; i++) wheel(1); });
            picture(name + "fixed");
            at(() -> new int[] {120, 93});
            shot("goods_" + name + "end_hint");
            if (apotheosis) {
                clickAt(() -> new int[] {150, 66}, 0);
                at(() -> new int[] {150, 93});
                s.act("on top", () -> { wheel(1); wheel(1); });
                s.act("world tier", () -> s.same("world tier", level(), "WORLD_TIER 0 2"));
                picture(name + "world");
                clickAt(() -> new int[] {150, 54}, 0);
                s.act("still there", () -> s.same("what was chosen before", level(), "FIXED 1 5"));
                clickAt(() -> new int[] {150, 66}, 0);
                s.act("this one too", () -> s.same("what was chosen before", level(), "WORLD_TIER 0 2"));
            }
            clickAt(BACK, 0);
            s.act("back to the odds", () -> s.same("page", page(), "ODDS"));
            picture(name + "odds_changed");
            clickAt(BACK, 0);
            clickAt(TRY, 0);
            waitFor("tried", () -> isOpen() && page().equals("TRY"));
            picture(name + "tried");
            s.act("all of it", () -> {
                List<?> rows = (List<?>) Mods.call(MC.screen, "tried");
                s.check("without scrolling: " + rows.size(), rows.size() * (int) Mods.call(MysteryScreen.class, "triedHeight", rows.size()) <= 78);
                s.same("levels", new java.util.TreeSet<>(((com.drehverschluss.tradescope.mystery.MysteryTrial) Mods.get(MC.screen, "trial")).levels().keySet()).toString(), apotheosis ? "[1, 2, 3]" : "[1, 2, 3, 4, 5]");
            });
            at(() -> { int rows = ((List<?>) Mods.call(MC.screen, "tried")).size(); return new int[] {150, 34 + (int) Mods.call(MysteryScreen.class, "rowTop", rows - 1, rows, 78) + 4}; });
            shot("goods_" + name + "tried_hint");
            clickAt(NEW, 0);
            waitFor("again", () -> isOpen() && !(boolean) Mods.call(MC.screen, "isBusy"));
            clickAt(BACK, 0);
            s.act("a loot table", () -> draft().setTable("minecraft:gameplay/fishing/treasure"));
            clickAt(ODDS, 0);
            picture(name + "table_odds");
            s.act("only what comes on top", () -> s.same("rows", ((List<?>) Mods.call(MC.screen, "rows")).size(), 2));
            clickAt(BACK, 0);
            clickAt(TRY, 0);
            waitFor("tried", () -> isOpen() && page().equals("TRY"));
            picture(name + "table_tried");
            reset();
        }
        s.act("as before", () -> { MC.options.guiScale().set(2); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); MC.resizeDisplay(); });
    }

    /** With RarityCore, Apotheosis, the RPG Series and FTB Filter System: seven levels, affixes, the new kinds and a filter. Needs all of them. */
    static void mods(Script script, boolean small) {
        s = script;
        EditorClientTests.use(script);
        for (String style : List.of("ashen", "hudscope", "vanilla")) {
            String name = "mods_" + style + (small ? "_small_" : "_");
            s.act("style", () -> { ClientConfig.STYLE.set("tradescope:" + style); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), small ? 640 : 940, 480); });
            s.pause(15);
            open("tradescope:one_handed");
            picture(name + "one_handed");
            s.act("colors", () -> draft().items().forEach(item -> s.same("color of " + item.choice().thing().item().getRegisteredName(), Mods.call(MC.screen, "color", item.choice().tier()), com.drehverschluss.tradescope.value.Rarity.color(item.choice().tier()) | 0xFF000000)));
            at(() -> cell(indexOf(Items.DIAMOND_SWORD)).get());
            shot("goods_" + name + "hint");
            s.act("wheel", () -> { hold(SHIFT); wheel(1); hold(); });
            s.act("the level stays", () -> s.check("RarityCore says it", !draft().isChanged() && Mods.get(MC.screen, "notice") != null));
            s.pause(2);
            shot("goods_" + name + "level_stays");
            clickAt(ODDS, 0);
            picture(name + "odds");
            s.act("eight rows, and all of them can be read", () -> {
                List<?> rows = (List<?>) Mods.call(MC.screen, "rows");
                s.same("rows", rows.size(), 8);
                s.check("inside of the field", rows.size() * (int) Mods.call(MC.screen, "rowHeight", 8) <= 80);
                s.check("nothing is cut", ((List<?>) Mods.get(MC.screen, "shortened")).isEmpty());
                s.same("names", rows.stream().map(row -> ((Component) Mods.call(row, "name")).getString()).toList().toString(), "[Unique, Mythical, Legendary, Epic, Rare, Uncommon, Common, " + Component.translatable("tradescope.mystery.window.affixes").getString() + "]");
            });
            at(() -> row(7, 185));
            shot("goods_" + name + "odds_hint");
            clickAt(() -> row(0, 190), 0);
            picture(name + "odds_typing");
            s.act("type", () -> { type("1:2000"); key(ENTER); });
            s.act("typed", () -> s.same("unique", MysteryDraftShare.of(draft(), 7), "1:2000"));
            at(() -> row(7, 190));
            s.act("wheel", () -> wheel(1));
            s.act("affixes", () -> s.same("affixes", com.drehverschluss.tradescope.mystery.Odds.text(draft().odds().affixes()), "31 %"));
            clickAt(NEW, 0);
            s.act("back to default", () -> s.check("as they came: " + draft().oddsText(), draft().isUsualOdds() && !draft().isChanged()));
            clickAt(BACK, 0);
            clickAt(TRY, 0);
            waitFor("tried", () -> isOpen() && page().equals("TRY"));
            picture(name + "tried");
            s.act("calculated", () -> {
                List<?> rows = (List<?>) Mods.call(MC.screen, "tried");
                s.same("rows", rows.size(), 7); // nothing is common in there, uncommon ones get that share
                s.same("the two best ones", Mods.call(rows.get(0), "shown") + " " + Mods.call(rows.get(1), "shown"), "1:4000 1:800");
            });
            at(() -> new int[] {150, 38});
            shot("goods_" + name + "tried_hint");
            clickAt(BACK, 0);
            clickAt(ALL, 0);
            s.pause(2);
            picture(name + "all");
            s.act("close it", () -> key(ESCAPE));
            clickAt(KIND, 0);
            s.pause(2);
            picture(name + "kinds");
            clickAt(() -> option("" + draft().kinds().indexOf(MysteryDraft.Kind.FILTER)).get(), 0);
            s.pause(2);
            picture(name + "filter_empty");
            onServer("filters", player -> {
                player.getInventory().setItem(20, MysteryModsTests.smartFilter("or(item_tag(rpg_series:weapon_type/claymore)item(minecraft:trident))"));
                player.getInventory().setItem(21, MysteryModsTests.smartFilter("not(item(minecraft:bread))"));
            });
            waitFor("they have arrived", () -> !MC.player.getInventory().getItem(21).isEmpty() && ghosts() == null);
            note(21, () -> new int[] {50, 150});
            s.act("too wide", () -> s.check("refused", draft().items().isEmpty() && Mods.get(MC.screen, "notice") != null));
            s.pause(2);
            shot("goods_" + name + "filter_wide");
            note(20, () -> new int[] {50, 150});
            s.act("a list", () -> s.check("claymores and a trident: " + draft().items().size(), draft().items().size() > 5 && indexOf(Items.TRIDENT) >= 0 && ghosts() == null));
            clickAt(() -> cell(indexOf(Items.TRIDENT)).get(), 0);
            s.act("one off", () -> s.check("the trident is off", !draft().items().get(indexOf(Items.TRIDENT)).on()));
            picture(name + "filter");
            s.act("forget it", () -> Mods.call(MC.screen, "close"));
        }
        reset();
    }

    // ---------------------------------------------------------------- helpers

    private static MysteryDraft draft() {
        return (MysteryDraft) Mods.get(MC.screen, "draft");
    }

    private static boolean isOpen() {
        return MC.screen instanceof MysteryScreen && Mods.get(MC.screen, "waiting") == null;
    }

    private static String page() {
        return Mods.get(MC.screen, "page").toString();
    }

    private static void click(Supplier<int[]> place) {
        clickAt(place, 0);
        s.act("count", () -> clicks++);
    }

    private static void reset() {
        s.step("close", () -> { hold(); if (MC.screen instanceof MysteryScreen) Mods.call(MC.screen, "close"); else PlainInventoryTests.closeAll(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
        onServer("no files", player -> {
            for (String name : Files.all().keySet()) if (name.startsWith("mystery")) Files.folder().resolve(name).toFile().delete();
            Files.delete();
            MysteryFiles.apply(player.server);
            TraderFiles.apply(player.server);
        });
    }

    private static void stock(net.minecraft.server.level.ServerPlayer player, ItemStack hand) {
        player.setGameMode(GameType.CREATIVE);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(0));
        player.getInventory().setItem(0, hand);
        List<ItemStack> items = List.of(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.TRIDENT), new ItemStack(Items.BREAD, 12), new ItemStack(Items.SHEARS), new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.ENCHANTED_BOOK), new ItemStack(Items.MACE), new ItemStack(Items.CHEST, 3), new ItemStack(Items.EMERALD, 30));
        for (int i = 0; i < items.size(); i++) player.getInventory().setItem(9 + i, items.get(i));
    }

    /** With the item in the hand, by the real key of the game. */
    private static void open(String goods) {
        reset();
        openAgain(goods);
    }

    static void window(Script script, String goods) {
        s = script;
        EditorClientTests.use(script);
        openAgain(goods);
    }

    private static void openAgain(String goods) {
        onServer("in the hand", player -> stock(player, goods.isEmpty() ? new ItemStack(Mystery.item) : MysteryFiles.find(goods).closed(goods, List.of())));
        waitFor("it has arrived", () -> Mystery.isMystery(MC.player.getMainHandItem()) && MC.player.isCreative() && ghosts() == null);
        s.act("look up", () -> MC.player.setXRot(-80));
        s.pause(3);
        s.act("right click", () -> { MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND); clicks++; });
        waitFor("window", MysteryWindowTests::isOpen);
        s.act("the right goods", () -> s.same("goods", draft().view.id(), goods));
    }

    private static Supplier<int[]> cell(int index) {
        return () -> new int[] {8 + 7 + index % 4 * 18 + 9, 35 + index / 4 * 18 + 9};
    }

    private static int indexOf(net.minecraft.world.level.ItemLike item) {
        for (int i = 0; i < draft().items().size(); i++) if (draft().items().get(i).choice().thing().item().value() == item.asItem()) return i;
        return -1;
    }

    /** A row of an open list, by the words in it. */
    private static Supplier<int[]> option(String id) {
        return () -> {
            Object list = Mods.get(MC.screen, "open");
            List<?> options = (List<?>) Mods.call(list, "options");
            for (int i = 0; i < options.size(); i++) if (Mods.call(options.get(i), "id").equals(id)) {
                int most = Math.max(0, options.size() - (int) Mods.call(list, "shown"));
                Mods.set(list, list.getClass(), "scroll", Math.min(i, most));
                return new int[] {(int) Mods.get(list, "x") + 20, (int) Mods.call(list, "rowsTop") + (i - Math.min(i, most)) * (int) Mods.get(list, "line") + 5};
            }
            throw new IllegalStateException("no option " + id + " in " + options);
        };
    }

    private static void choose(Supplier<int[]> list, String id) {
        click(list);
        s.pause(2);
        click(option(id));
        s.pause(2);
    }

    private static String kind(String name) {
        List<MysteryDraft.Kind> kinds = draft().kinds();
        for (int i = 0; i < kinds.size(); i++) if (name.isEmpty() ? kinds.get(i).id() == null : kinds.get(i).id() != null && kinds.get(i).id().getPath().equals("random/" + name)) return "" + i;
        throw new IllegalStateException(name);
    }

    private static void chooseKind(String name) {
        click(KIND);
        s.pause(2);
        clickAt(() -> option(kind(name)).get(), 0);
        s.act("count", () -> clicks++);
        s.pause(2);
    }

    /** No text is cut that nobody can read in a hint, and every button shows all of its name. */
    private static void picture(String name) {
        at(AWAY);
        shot("goods_" + name);
        s.act("buttons of " + name, () -> {
            if (MC.screen instanceof MysteryScreen) for (var child : MC.screen.children()) if (child instanceof net.minecraft.client.gui.components.AbstractButton button && button.visible) s.check(name + ": the button \"" + button.getMessage().getString() + "\" is too narrow", MC.font.width(button.getMessage()) <= button.getWidth() - 6);
            if (MC.screen instanceof MysteryScreen) for (Object cut : (List<?>) Mods.get(MC.screen, "shortened")) {
                String full = ((Component) Mods.call(cut, "full")).getString();
                s.check(name + ": cut off: " + full, full.equals(draft().name().getString()) || full.startsWith("minecraft:") || draft().spells().stream().anyMatch(one -> one.enchantment().value().description().getString().equals(full)));
            }
        });
    }

    // ---------------------------------------------------------------- tests

    /** Everything a pack developer does, with every click counted. */
    private static void wholeWay() {
        reset();
        s.act("count from here", () -> clicks = 0);
        onServer("creative mode", player -> stock(player, ItemStack.EMPTY));
        waitFor("the list of all goods", () -> ClientMysteries.all().size() == 6 && ghosts() == null);
        s.pause(40);
        lists("before", 7);
        s.act("creative inventory", () -> MC.setScreen(new CreativeModeInventoryScreen(MC.player, MC.level.enabledFeatures(), true)));
        s.pause(5);
        s.act("tab of Tradescope", () -> {
            var tab = BuiltInRegistries.CREATIVE_MODE_TAB.get(ClientMysteries.TAB);
            s.same("in the tab", tab.getDisplayItems().stream().filter(Mystery::isMystery).count(), 7L);
            s.check("the empty one is there", tab.getDisplayItems().stream().anyMatch(stack -> Mystery.isMystery(stack) && !stack.has(Mystery.DATA)));
            Mods.call(MC.screen, "selectTab", tab);
            clicks++;
        });
        s.pause(5);
        shot("goods_creative_tab");
        s.act("take the empty one", () -> { // into the hotbar, like with a number key
            MC.player.getInventory().setItem(0, new ItemStack(Mystery.item));
            MC.gameMode.handleCreativeModeItemAdd(MC.player.getInventory().getItem(0), 36);
            clicks++;
            MC.screen.onClose();
        });
        waitFor("in the hand", () -> server(player -> Mystery.isMystery(player.getMainHandItem())));
        s.act("right click", () -> { MC.player.setXRot(-80); MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND); clicks++; });
        waitFor("window", MysteryWindowTests::isOpen);
        picture("way_1_empty");
        note(9, PICTURE);
        s.act("count", () -> clicks += 2);
        s.act("weapons", () -> s.same("a sword means weapons", draft().kindName().getString(), Component.translatable("tradescope.mystery.kind.weapon").getString()));
        click(NAME);
        s.act("type", () -> type("Klinge"));
        picture("way_2_ready");
        click(SAVE);
        waitFor("saved", () -> isOpen() && draft().view.id().equals("config:klinge"));
        s.act("the hand", () -> s.same("the item in the hand", server(player -> player.getMainHandItem().get(Mystery.DATA).goods()), "config:klinge"));
        picture("way_3_saved");
        lists("with the new one", 8);
        s.act("escape", () -> { key(ESCAPE); });
        waitFor("closed", () -> MC.screen == null);
        // To the trader
        s.act("until here", () -> TestMod.LOG.info("[INFO] {} clicks until the goods are ready", clicks));
        EditorClientTests.use(s);
        onServer("trader", player -> EditorClientTests.meet(player, 1));
        s.pause(5);
        EditorClientTests.talk();
        s.act("count", () -> clicks++);
        click(EditorClientTests.PENCIL);
        waitFor("editor", () -> MC.screen instanceof EditorScreen);
        s.pause(3);
        click(() -> slot(0));
        click(() -> plusRow(false));
        clickAt(() -> slot(0), 0);
        s.act("entry", () -> s.check("mystery goods in the list", selected() != null && selected().mystery().equals("config:klinge") && selected().price() == null));
        s.act("wheel", () -> { move(178, 74); });
        s.act("price", () -> { for (int i = 0; i < 9; i++) wheel(1); clicks++; });
        s.act("price is there", () -> s.same("price", selected().price(), 9));
        picture("way_4_editor");
        click(EditorClientTests.SAVE);
        waitFor("saved", () -> !server(player -> TraderFiles.sellers(ResourceLocation.parse("config:klinge")).isEmpty()));
        s.act("done", () -> TestMod.LOG.info("[INFO] {} clicks from the creative inventory to the trader", clicks));
        s.pause(10);
        s.act("answer", () -> { while (!((java.util.Collection<?>) Mods.get(MC.screen, "dialogs")).isEmpty()) Mods.call(((java.util.Deque<?>) Mods.get(MC.screen, "dialogs")).getFirst(), "dismiss"); });
        // The pencil in the row opens the same window, and the editor is behind it.
        clickAt(() -> { int[] row = mysteryRow(); return new int[] {8 + 73, row[1]}; }, 0);
        waitFor("window out of the editor", MysteryWindowTests::isOpen);
        s.act("the right goods", () -> s.same("goods", draft().view.id(), "config:klinge"));
        clickAt(BACK, 0);
        waitFor("editor again", () -> MC.screen instanceof EditorScreen);
        // A click on the plus with an empty hand
        clickAt(() -> plusRow(false), 0);
        s.pause(3);
        at(AWAY);
        shot("goods_editor_list");
        clickAt(option("tradescope:armor"), 0);
        s.act("armor", () -> s.check("armor with its price: " + selected().priceText(), selected().mystery().equals("tradescope:armor") && selected().price() != null));
        // Out of the window as a new one: the entry sells that.
        clickAt(() -> new int[] {157, 110}, 0);
        waitFor("window of armor", () -> isOpen() && draft().view.id().equals("tradescope:armor"));
        clickAt(NEW, 0);
        s.pause(2);
        shot("goods_name");
        s.act("a name", () -> { type("Helme"); key(ENTER); });
        waitFor("saved as a new one", () -> isOpen() && draft().view.id().equals("config:helme"));
        clickAt(BACK, 0);
        waitFor("editor again", () -> MC.screen instanceof EditorScreen);
        s.act("the entry has the new one", () -> s.same("entry", selected().mystery(), "config:helme"));
        s.act("out of a list of all items", () -> {
            int[] at = plusRow(false);
            int left = (int) Mods.get(MC.screen, "left"), top = (int) Mods.get(MC.screen, "top");
            s.check("dropped into the list", com.drehverschluss.tradescope.client.items.ItemLists.drop((EditorScreen) MC.screen, ClientMysteries.picture("tradescope:book"), left + at[0], top + at[1]) && selected().mystery().equals("tradescope:book"));
        });
        s.act("throw it away", () -> { Mods.call(MC.screen, "close"); });
        // Bought in survival mode
        s.step("close", () -> MC.screen.onClose(), () -> MC.screen == null);
        onServer("survival", player -> { player.setGameMode(GameType.SURVIVAL); player.getInventory().clearContent(); player.getInventory().setItem(9, new ItemStack(Items.EMERALD, 30)); });
        s.pause(5);
    }

    /** JEI, REI and EMI show every kind once, also one that was just made. */
    private static void lists(String when, int expected) {
        if (Mods.loaded("emi")) waitFor("EMI has all " + when, () -> count(((List<?>) Mods.get(Mods.type("dev.emi.emi.registry.EmiStackList"), "stacks")).stream().map(one -> ((ItemStack) Mods.call(one, "getItemStack")))) == expected);
        else if (Mods.loaded("roughlyenoughitems")) waitFor("REI has all " + when, () -> count(((java.util.stream.Stream<?>) Mods.call(Mods.call(Mods.type("me.shedaniel.rei.api.client.registry.entry.EntryRegistry"), "getInstance"), "getEntryStacks")).map(one -> Mods.call(one, "getValue") instanceof ItemStack stack ? stack : ItemStack.EMPTY)) == expected);
        else if (Mods.loaded("jei")) waitFor("JEI has all " + when, () -> count(((java.util.Collection<?>) Mods.call(Mods.call(Mods.get(((List<?>) Mods.get(com.drehverschluss.tradescope.client.items.ItemLists.class, "LISTS")).getFirst(), "runtime"), "getIngredientManager"), "getAllItemStacks")).stream().map(one -> (ItemStack) one)) == expected);
        s.act("list " + when, () -> s.check("the list has all of them " + when, true));
    }

    private static long count(java.util.stream.Stream<ItemStack> stacks) {
        return stacks.filter(Mystery::isMystery).count();
    }

    private static int[] mysteryRow() {
        Object list = Mods.get(MC.screen, "list");
        for (Object row : (List<?>) Mods.call(list, "rows")) if (Mods.call(row, "entry") instanceof com.drehverschluss.tradescope.client.editor.DraftEntry entry && !entry.mystery().isEmpty()) return new int[] {17, reveal(list, row)};
        throw new IllegalStateException("no mystery goods in the list");
    }

    private static int[] plusRow(boolean buys) {
        Object list = Mods.get(MC.screen, "list");
        for (Object row : (List<?>) Mods.call(list, "rows")) if (Mods.call(row, "entry") == null && (boolean) Mods.call(row, "buys") == buys) return new int[] {17, reveal(list, row)};
        throw new IllegalStateException();
    }

    private static int reveal(Object list, Object row) {
        int y = (int) Mods.call(row, "y"), scroll = (int) Mods.call(list, "scroll");
        if (y - scroll < 34 || y - scroll + 18 > height() - 7) Mods.call(list, "scrollTo", y - 100);
        return y + 9 - (int) Mods.call(list, "scroll");
    }

    private static com.drehverschluss.tradescope.client.editor.DraftEntry selected() {
        return (com.drehverschluss.tradescope.client.editor.DraftEntry) Mods.get(MC.screen, "selected");
    }

    private static void pages() {
        open("tradescope:weapon");
        s.act("nothing to save", () -> s.check("not changed", !draft().isChanged()));
        clickAt(ODDS, 0);
        clickAt(BACK, 0);
        clickAt(MORE, 0);
        clickAt(BACK, 0);
        clickAt(TRY, 0);
        waitFor("tried", () -> isOpen() && page().equals("TRY"));
        s.act("looking and trying", () -> s.check("looking at every page and trying is no change: " + draft().json(), !draft().isChanged() && ((net.minecraft.client.gui.components.AbstractWidget) Mods.get(MC.screen, "save")).getMessage().equals(Component.translatable("tradescope.editor.saved"))));
        clickAt(BACK, 0);
        // One item off with a click, on again with another one
        clickAt(() -> cell(indexOf(Items.DIAMOND_SWORD)).get(), 0);
        s.act("off", () -> s.check("diamond sword is off", !draft().items().get(indexOf(Items.DIAMOND_SWORD)).on() && draft().isChanged()));
        clickAt(() -> cell(indexOf(Items.DIAMOND_SWORD)).get(), 0);
        s.act("on", () -> s.check("diamond sword is on", draft().items().get(indexOf(Items.DIAMOND_SWORD)).on() && !draft().isChanged()));
        // Another tier with Shift and the wheel
        at(() -> cell(indexOf(Items.DIAMOND_SWORD)).get());
        s.act("wheel", () -> { hold(SHIFT); wheel(1); hold(); });
        s.act("tier", () -> s.same("tier", draft().items().get(indexOf(Items.DIAMOND_SWORD)).choice().tier(), 5));
        at(() -> cell(indexOf(Items.DIAMOND_SWORD)).get());
        s.act("wheel", () -> { hold(SHIFT); wheel(-1); hold(); });
        s.act("back", () -> s.check("not changed", !draft().isChanged()));
        // Something put in by dragging it into the list
        note(12, () -> new int[] {50, 120});
        s.act("shears", () -> s.check("shears are in it", indexOf(Items.SHEARS) >= 0 && ghosts() == null));
        // Odds: for all, typed, only here
        clickAt(ODDS, 0);
        s.act("page", () -> s.same("page", page(), "ODDS"));
        s.act("rows", () -> s.same("the rest is the last tier", draft().tiers().getLast(), draft().odds().rest()));
        at(() -> row(1, 178));
        s.act("wheel", () -> wheel(1));
        s.act("one more", () -> s.same("tier 4", MysteryDraftShare.of(draft(), 4), "9"));
        clickAt(() -> row(0, 178), 0);
        s.act("type", () -> { type("1:2000"); key(ENTER); });
        s.act("typed", () -> s.same("tier 5", MysteryDraftShare.of(draft(), 5), "1:2000"));
        clickAt(() -> row(0, 178), 0);
        s.act("type", () -> { type("0,05 %"); key(ENTER); });
        s.act("typed", () -> s.same("tier 5 again", MysteryDraftShare.of(draft(), 5), "1:2000"));
        clickAt(() -> row(0, 178), 0);
        s.act("type nonsense", () -> { type("1:%"); key(ENTER); });
        s.act("refused", () -> s.same("tier 5 stays", MysteryDraftShare.of(draft(), 5), "1:2000"));
        s.act("for all", () -> s.check("for all: " + draft().oddsText(), !draft().hasOwnOdds() && !draft().oddsText().isEmpty()));
        clickAt(NEW, 0); // "to default" is there on this page
        s.act("back to default", () -> s.check("as they came", draft().isUsualOdds() && draft().oddsText().isEmpty()));
        clickAt(() -> new int[] {185, 22}, 0);
        s.act("only here", () -> s.check("own odds", draft().hasOwnOdds()));
        clickAt(() -> new int[] {125, 22}, 0);
        s.act("for all again", () -> s.check("no own odds", !draft().hasOwnOdds()));
        clickAt(BACK, 0);
        // More
        clickAt(MORE, 0);
        clickAt(() -> new int[] {150, 50}, 0);
        s.act("type", () -> type("Eins | Zwei"));
        s.act("two lines", () -> s.same("tooltip", draft().json().get("tooltip").toString(), "[\"Eins\",\"Zwei\"]"));
        clickAt(() -> new int[] {150, 79}, 0);
        s.act("type", () -> type("minecraft:gameplay/fishing/treasure"));
        clickAt(BACK, 0);
        s.act("a loot table", () -> s.same("loot table", draft().way().toString(), "TABLE"));
        clickAt(TRY, 0);
        waitFor("tried", () -> isOpen() && page().equals("TRY"));
        s.act("result", () -> s.same("tries", Mods.call(Mods.get(MC.screen, "trial"), "found"), 1000));
        picture("table_tried");
        clickAt(BACK, 0);
        chooseKind("weapon");
        s.act("weapons again", () -> s.same("kind", draft().way().toString(), "KIND"));
        // Looking at another one asks first
        choose(ALL, "tradescope:book");
        s.act("a question", () -> s.check("asked", Mods.get(MC.screen, "dialog") != null));
        shot("goods_question");
        s.act("stay", () -> key(ESCAPE));
        s.act("still weapons", () -> s.same("goods", draft().view.id(), "tradescope:weapon"));
        reset();
    }

    private static int[] row(int row, int x) {
        return new int[] {x, 34 + (int) Mods.call(MysteryScreen.class, "rowTop", row, ((List<?>) Mods.call(MC.screen, "rows")).size(), 79) + 4};
    }

    private static void pictures(String style, boolean small) {
        String name = style + (small ? "_small" : "") + "_";
        s.act("style", () -> { ClientConfig.STYLE.set("tradescope:" + style); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), small ? 640 : 940, 480); });
        s.pause(15);
        open("");
        picture(name + "new");
        clickAt(KIND, 0);
        s.pause(2);
        picture(name + "kinds");
        s.act("close it", () -> key(ESCAPE));
        clickAt(ALL, 0);
        s.pause(2);
        picture(name + "all");
        clickAt(option("tradescope:weapon"), 0);
        waitFor("weapons", () -> isOpen() && draft().view.id().equals("tradescope:weapon"));
        picture(name + "weapon");
        at(() -> cell(3).get());
        shot("goods_" + name + "weapon_hint");
        at(PICTURE);
        shot("goods_" + name + "picture_hint");
        clickAt(ODDS, 0);
        picture(name + "odds");
        clickAt(() -> new int[] {185, 22}, 0);
        picture(name + "odds_own");
        s.act("as before", () -> draft().setOwnOdds(false));
        clickAt(BACK, 0);
        clickAt(MORE, 0);
        picture(name + "more");
        clickAt(BACK, 0);
        clickAt(TRY, 0);
        waitFor("tried", () -> isOpen() && page().equals("TRY"));
        picture(name + "tried");
        clickAt(BACK, 0);
        s.act("as before", () -> { draft().setOwnOdds(false); });
        clickAt(ALL, 0);
        s.pause(2);
        clickAt(option("tradescope:book"), 0);
        waitFor("books", () -> isOpen() && draft().view.id().equals("tradescope:book"));
        picture(name + "book");
        clickAt(ODDS, 0);
        picture(name + "book_odds");
        clickAt(BACK, 0);
        clickAt(TRY, 0);
        waitFor("tried", () -> isOpen() && page().equals("TRY"));
        picture(name + "book_tried");
        clickAt(BACK, 0);
        clickAt(ALL, 0);
        s.pause(2);
        clickAt(option("tradescope:armor"), 0);
        waitFor("armor", () -> isOpen() && draft().view.id().equals("tradescope:armor"));
        picture(name + "armor");
        reset();
    }

    private static void refusals() {
        open("tradescope:weapon");
        for (int[] wrong : new int[][] {{11, 0}, {15, 1}, {13, 2}}) {
            note(wrong[0], () -> new int[] {50, 150});
            s.act("refused", () -> s.check("why slot " + wrong[0] + " does not fit", Mods.get(MC.screen, "notice") != null && !draft().isChanged()));
            if (wrong[1] == 0) shot("goods_refused");
        }
        // The inventory is what it was, whatever was clicked.
        s.act("nothing has moved", () -> s.check("ghosts: " + ghosts(), ghosts() == null));
        chooseKind("");
        s.act("own list", () -> s.check("empty", draft().problem() != null));
        clickAt(SAVE, 0);
        s.act("not saved", () -> s.check("waiting", isOpen() && draft().isChanged()));
        note(11, () -> new int[] {50, 150});
        s.act("bread", () -> s.check("bread is in it", draft().problem() == null && indexOf(Items.BREAD) == 0));
        chooseKind("book");
        clickAt(() -> new int[] {60, 35 + 5}, 0);
        s.act("an enchantment", () -> s.same("one is off", draft().spells().stream().filter(one -> !one.on()).count(), 1L));
        s.act("to the end", () -> Mods.call(MC.screen, "scrollTo", 10000));
        clickAt(() -> new int[] {60, 35 + (draft().spells().size()) * 12 - (int) Mods.get(MC.screen, "scroll") + 5}, 0);
        s.pause(2);
        shot("goods_more_spells");
        clickAt(option("minecraft:soul_speed"), 0);
        s.act("soul speed", () -> s.check("soul speed is in it", draft().spells().stream().anyMatch(one -> one.on() && one.enchantment().getRegisteredName().equals("minecraft:soul_speed"))));
        reset();
    }

    /** Somebody else has saved the same goods: a question, and the player decides. */
    private static void changedBySomebody() {
        for (String choice : new String[] {"overwrite", "reload"}) {
            reset();
            onServer("goods", player -> {
                MysteryTests.write("mystery/mine.json", "{\"kind\":\"#tradescope:random/tool\",\"name\":\"Mine\"}");
                MysteryFiles.apply(player.server);
            });
            s.step("in the list", () -> {}, () -> true);
            openAgain("config:mine");
            clickAt(() -> cell(0).get(), 0);
            onServer("somebody else", player -> MysteryTests.write("mystery/mine.json", "{\"kind\":\"#tradescope:random/tool\",\"name\":\"Others\"}"));
            clickAt(SAVE, 0);
            waitFor("asked", () -> isOpen() && Mods.get(MC.screen, "dialog") != null);
            if (choice.equals("overwrite")) shot("goods_changed");
            s.act(choice, () -> ((net.minecraft.client.gui.components.AbstractButton) ((List<?>) Mods.call(Mods.get(MC.screen, "dialog"), "buttons")).get(choice.equals("overwrite") ? 0 : 1)).onPress());
            waitFor("done", () -> isOpen() && Mods.get(MC.screen, "dialog") == null && !draft().isChanged());
            s.act("name", () -> s.same(choice, server(player -> MysteryFiles.find("config:mine").shownName().getString()), choice.equals("overwrite") ? "Mine" : "Others"));
        }
        reset();
    }

    private static void leaving() {
        open("tradescope:tool");
        clickAt(() -> cell(0).get(), 0);
        s.act("escape", () -> key(ESCAPE));
        s.act("asked", () -> s.check("a question", Mods.get(MC.screen, "dialog") != null));
        s.act("stay", () -> key(ESCAPE));
        s.act("still there", () -> s.check("changed", draft().isChanged() && Mods.get(MC.screen, "dialog") == null));
        clickAt(SAVE, 0);
        waitFor("saved", () -> isOpen() && !draft().isChanged());
        s.act("changed on this server", () -> s.same("origin", draft().view.origin().toString(), "CHANGED"));
        clickAt(MORE, 0);
        picture("restore");
        clickAt(TRY, 0); // the same place: back to what it was
        s.act("asked", () -> s.check("are you sure", Mods.get(MC.screen, "dialog") != null));
        shot("goods_sure");
        s.act("yes", () -> ((List<?>) Mods.call(Mods.get(MC.screen, "dialog"), "buttons")).stream().map(button -> (net.minecraft.client.gui.components.AbstractButton) button).findFirst().orElseThrow().onPress());
        waitFor("as it came", () -> isOpen() && draft().view.origin().toString().equals("SHIPPED"));
        s.act("escape", () -> key(ESCAPE));
        waitFor("closed", () -> MC.screen == null);
        // In survival mode nothing happens.
        onServer("survival", player -> { player.setGameMode(GameType.SURVIVAL); player.getInventory().clearContent(); });
        waitFor("list is gone", () -> ClientMysteries.all().isEmpty());
        s.act("right click", () -> { MC.player.getInventory().setItem(0, new ItemStack(Mystery.item)); MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND); });
        s.pause(20);
        s.act("no window", () -> s.check("no window", MC.screen == null));
    }

    /** The way a number is shown in the window. */
    private static final class MysteryDraftShare {
        static String of(MysteryDraft draft, int tier) {
            return com.drehverschluss.tradescope.mystery.Odds.text(draft.odds().share(tier)).replace(" %", "");
        }
    }
}
