package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.StallClientTests.AWAY;
import static com.drehverschluss.tradescope.test.ClientTests.at;
import static com.drehverschluss.tradescope.test.ClientTests.clickAt;
import static com.drehverschluss.tradescope.test.ClientInput.offer;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientInput.slot;
import static com.drehverschluss.tradescope.test.ClientTests.style;
import static com.drehverschluss.tradescope.test.StallClientTests.PRICE;
import static com.drehverschluss.tradescope.test.StallClientTests.SAVE;
import static com.drehverschluss.tradescope.test.StallClientTests.carry;
import static com.drehverschluss.tradescope.test.StallClientTests.line;
import static com.drehverschluss.tradescope.test.StallClientTests.open;
import static com.drehverschluss.tradescope.test.StallClientTests.place;
import static com.drehverschluss.tradescope.test.StallClientTests.press;
import static com.drehverschluss.tradescope.test.StallClientTests.sellMyself;
import static com.drehverschluss.tradescope.test.StallClientTests.sellPage;
import static com.drehverschluss.tradescope.test.StallClientTests.shop;
import static com.drehverschluss.tradescope.test.StallClientTests.stall;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.StallTemplates;
import com.drehverschluss.tradescope.wanted.ClientProperties;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.Template;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.lwjgl.glfw.GLFW;

/** Buying with conditions at the own stall, with real clicks: the page with its locks, templates, rows that stand still, and the customer in front of them. */
final class StallWishClientTests {
    private static final Supplier<int[]> GROUP = () -> new int[] {220, 40}, DONE = () -> new int[] {190, 109}, MATCH = () -> new int[] {157, 105}, FILL = () -> new int[] {157, 73}, TAKE = () -> new int[] {157, 89},
        TEMPLATES = () -> new int[] {240, (int) Mods.call(page(), "templatesY") + 6};
    private static Script s;

    private StallWishClientTests() {}

    /** @param which a style, or "small" for 320 x 240 */
    static void script(Script script, String which) {
        s = script;
        onServer("nothing of other tests in the list", player -> testLevel(player, false));
        if (which.equals("lost")) for (String style : new String[] {"vanilla", "ashen", "hudscope", "small"}) lost(style);
        else if (which.equals("small")) small();
        else {
            style(which);
            for (int tier : new int[] {1, 3, 5}) level(which, tier);
            locks(which);
            templates(which);
            stopped(which);
            customer(which);
        }
        style("vanilla");
        s.act("no list", Files::deleteLists);
        onServer("back", player -> testLevel(player, true));
    }

    private static void testLevel(ServerPlayer player, boolean there) {
        java.nio.file.Path file = Files.folder().resolve("properties").resolve("test_level.json");
        try {
            java.nio.file.Files.createDirectories(file.getParent());
            if (there) java.nio.file.Files.deleteIfExists(file);
            else java.nio.file.Files.writeString(file, "{\"component\": \"minecraft:custom_data\", \"path\": [\"nothing\"]}"); // without a name
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        PropertyFiles.apply(player.server);
    }

    // ---------------------------------------------------------------- helpers

    private static Object page() {
        return Mods.get(sellPage(), "page");
    }

    private static MatchDraft draft() {
        return (MatchDraft) Mods.get(page(), "draft");
    }

    private static Object list() {
        return Mods.get(page(), "open");
    }

    private static String wish() {
        String wish = draft().wish();
        return wish == null ? "exact" : wish.replace('"', '\'');
    }

    /** Middle of a line of the page, it is scrolled there. */
    private static Supplier<int[]> row(String key, int x) {
        return () -> {
            for (Object line : (List<?>) Mods.call(page(), "lines")) {
                MatchDraft.Row row = (MatchDraft.Row) Mods.call(line, "row");
                if (row == null || !row.property.key().equals(key)) continue;
                int y = (int) Mods.call(line, "y"), most = (int) Mods.call(page(), "mostScroll");
                Mods.set(page(), page().getClass(), "scroll", Math.clamp(y - 13, 0, most));
                return new int[] {x, 52 + y - (int) Mods.get(page(), "scroll") + 5};
            }
            throw new IllegalStateException(key + " has no line");
        };
    }

    private static Supplier<int[]> option(String id) {
        return () -> {
            List<?> options = (List<?>) Mods.call(list(), "options");
            int index = options.stream().map(option -> (String) Mods.call(option, "id")).toList().indexOf(id), shown = (int) Mods.call(list(), "shown");
            if (index < 0) throw new IllegalStateException(id + " is not in the list");
            Mods.set(list(), list().getClass(), "scroll", Math.clamp(index, 0, Math.max(0, options.size() - shown)));
            return new int[] {(int) Mods.get(list(), "x") + 10, (int) Mods.call(list(), "rowsTop") + (index - (int) Mods.get(list(), "scroll")) * 12 + 6};
        };
    }

    private static String fitting() {
        return IntStream.range(0, 36).filter(i -> (boolean) Mods.call(page(), "fits", i)).boxed().toList().toString();
    }

    private static void see(String what, Supplier<Object> actual, Object expected) {
        s.act(what, () -> s.same(what, actual.get(), expected));
    }

    private static void waitFor(String what, java.util.function.BooleanSupplier until) {
        s.step(what, () -> {}, until);
        s.pause(3);
    }

    private static ItemStack enchanted(ServerPlayer player, Item item, int level, net.minecraft.resources.ResourceKey<Enchantment> key, int damage) {
        ItemStack stack = new ItemStack(item);
        if (level > 0) stack.enchant(player.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(key), level);
        stack.setDamageValue(damage);
        return stack;
    }

    /** 9: a bow with flame, 10: a plain one, 11: a worn one with power, 12: a crossbow, 13: a sword, 14: emeralds, 15: bread. */
    private static void bows(ServerPlayer player) {
        var inventory = player.getInventory();
        inventory.clearContent();
        inventory.setItem(9, enchanted(player, Items.BOW, 1, Enchantments.FLAME, 0));
        inventory.setItem(10, new ItemStack(Items.BOW));
        inventory.setItem(11, enchanted(player, Items.BOW, 4, Enchantments.POWER, 200));
        inventory.setItem(12, new ItemStack(Items.CROSSBOW));
        inventory.setItem(13, enchanted(player, Items.DIAMOND_SWORD, 3, Enchantments.SHARPNESS, 0));
        inventory.setItem(14, new ItemStack(Items.EMERALD, 40));
        inventory.setItem(15, new ItemStack(Items.BREAD, 12));
    }

    private static void own(int tier) {
        place(tier, null);
        onServer("bows", StallWishClientTests::bows);
        sellMyself();
        waitFor("the bows are there", () -> MC.player.getInventory().getItem(15).is(Items.BREAD));
        carry(15, line("goods"));
        waitFor("the bread is there", () -> !MC.player.getInventory().getItem(15).is(Items.BREAD));
    }

    private static void escape() {
        s.act("escape", () -> ClientInput.key(GLFW.GLFW_KEY_ESCAPE));
        s.pause(2);
    }

    private static void hide(boolean now) {
        onServer(now ? "flame is hidden" : "flame is back", player -> {
            Files.deleteLists();
            if (now) try {
                java.nio.file.Files.createDirectories(Files.folder().resolve("lists"));
                java.nio.file.Files.writeString(Files.folder().resolve("lists").resolve("enchantments.json"), "{\"minecraft:flame\": false}");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            PropertyFiles.apply(player.server);
        });
        waitFor("the owner knows it", () -> !(MC.screen instanceof StallScreen) || ClientProperties.current().hidden().isEmpty() != now); // a customer does not need to
    }

    // ---------------------------------------------------------------- the page

    /** The same bow on three levels: what is open and what has a lock. */
    private static void level(String style, int tier) {
        own(tier);
        carry(9, line("wish"));
        waitFor("a bow opens the page by itself", () -> page() != null);
        see("nothing is chosen", StallWishClientTests::wish, "exact");
        s.act("room", () -> { for (String[] one : new String[][] {{"tradescope.shop.match.title", "94"}, {"tradescope.shop.match.exactly", "78"}, {"tradescope.editor.match", "84"}}) s.check(Component.translatable(one[0]).getString() + " fits", MC.font.width(Component.translatable(one[0])) <= Integer.parseInt(one[1])); });
        see("only the very same bow fits", StallWishClientTests::fitting, "[9]");
        at(AWAY);
        shot("wish_" + style + "_" + tier + "_exact");
        clickAt(GROUP, 0);
        shot("wish_" + style + "_" + tier + "_groups");
        String ranged = "#tradescope:found/ranged";
        clickAt(option(ranged), 0);
        see("a group on level " + tier, StallWishClientTests::wish, tier < 3 ? "exact" : "{'match':'" + ranged + "','with':{'durability':'100+'}}");
        if (tier < 3) {
            see("why not", StallClientTests::problem, Component.translatable("tradescope.shop.match.level.why", 3).getString());
            escape();
            clickAt(row("durability", 118), 0);
            see("the durability always works", StallWishClientTests::wish, "{'match':'minecraft:bow','with':{'durability':'100+'}}");
            clickAt(row("enchantments", 118), 0);
            see("a locked row stays off", StallWishClientTests::wish, "{'match':'minecraft:bow','with':{'durability':'100+'}}");
            see("what fits", StallWishClientTests::fitting, "[9, 10]");
        } else {
            clickAt(row("enchantments", 118), 0);
            s.act("ticked", () -> s.check("with an enchantment: " + wish(), wish().contains("'enchantments'") && fitting().equals("[9]")));
            if (tier == 5) {
                clickAt(row("enchantments", 230), 0);
                for (String id : new String[] {"minecraft:power", "minecraft:punch"}) clickAt(option(id), 0);
                shot("wish_" + style + "_" + tier + "_enchantments");
                at(option("minecraft:multishot"));
                s.act("why it is gray", () -> { var small = ((List<?>) Mods.call(list(), "options")).stream().filter(one -> Mods.call(one, "id").equals("minecraft:multishot")).findFirst().orElseThrow(); s.check("only one short word beside the name: " + small, ((String) Mods.call(small, "small")).length() <= 4 && ((List<?>) Mods.call(small, "hint")).size() == 1); });
                shot("wish_" + style + "_" + tier + "_or_hint");
                escape();
            }
        }
        s.act("from the top", () -> Mods.set(page(), page().getClass(), "scroll", 0));
        at(AWAY);
        s.pause(4);
        shot("wish_" + style + "_" + tier);
        s.act("to the end", () -> Mods.set(page(), page().getClass(), "scroll", Mods.call(page(), "mostScroll")));
        s.pause(4);
        shot("wish_" + style + "_" + tier + "_end");
        clickAt(DONE, 0);
        waitFor("closed", () -> page() == null);
        carry(14, PRICE);
        StallClientTests.turnWheel(PRICE, -20);
        press(SAVE);
        s.act("saved", () -> { String saved = shop(shop -> "" + shop.rows().getLast().wish()); s.check("saved: " + saved + " " + StallClientTests.problem(), saved.startsWith("{") && shop(shop -> shop.rows().getLast().price().getFirst().getCount()) == 20); });
        press(FILL);
        at(AWAY);
        s.pause(4);
        shot("wish_" + style + "_" + tier + "_saved");
        at(line(1));
        s.pause(4);
        shot("wish_" + style + "_" + tier + "_hint");
        // Looking changes nothing.
        clickAt(MATCH, 0);
        clickAt(DONE, 0);
        see("still saved", () -> Mods.call(sellPage(), "isChanged"), false);
    }

    /** One enchantment on level 2, and the second one has a lock. Then the stall gets better while the window is open. */
    private static void locks(String style) {
        own(2);
        carry(10, line("wish"));
        waitFor("the page", () -> page() != null);
        clickAt(row("enchantments", 230), 0);
        clickAt(option("minecraft:flame"), 0);
        see("the first one", StallWishClientTests::wish, "{'match':'minecraft:bow','with':{'durability':'100+','enchantments':'minecraft:flame'}}");
        clickAt(option("minecraft:punch"), 0);
        see("the second one", StallWishClientTests::wish, "{'match':'minecraft:bow','with':{'durability':'100+','enchantments':'minecraft:flame'}}");
        see("why not", StallClientTests::problem, Component.translatable("tradescope.shop.match.level.why", 4).getString());
        s.act("from the top", () -> Mods.set(list(), list().getClass(), "scroll", 0));
        at(AWAY);
        s.pause(4);
        shot("wish_" + style + "_second");
        onServer("a better stall", player -> Mods.call(stall(player), "setProgress", new StallProgress(4, StallProgress.needed(4))));
        waitFor("the window knows it", () -> ((StallScreen) MC.screen).getMenu() != null && com.drehverschluss.tradescope.client.ClientStall.view(((StallScreen) MC.screen).getMenu()).filters().level() == 4);
        s.act("still open", () -> s.check("the list is still open", list() != null));
        clickAt(option("minecraft:punch"), 0);
        s.act("open now", () -> s.check("both of them: " + wish(), wish().contains("'all':['minecraft:flame','minecraft:punch']")));
        escape();
        clickAt(DONE, 0);
        StallClientTests.press(TAKE); // away with it
    }

    // ---------------------------------------------------------------- templates

    private static void templates(String style) {
        onServer("no templates", player -> StallTemplates.all(player.server, player.getUUID()).forEach(one -> Mods.call(StallTemplates.class, "delete", player.server, player.getUUID(), one.id())));
        own(3);
        carry(9, line("wish"));
        waitFor("the page", () -> page() != null);
        clickAt(row("durability", 118), 0);
        for (String name : new String[] {"Wie neu", "Gute Beute", "Zum Zerlegen"}) {
            clickAt(TEMPLATES, 0);
            clickAt(() -> new int[] {(int) Mods.get(list(), "x") + 20, (int) Mods.get(list(), "y") + (int) Mods.call(list(), "height") - 9}, 0);
            s.act("write", () -> ClientInput.type(name));
            s.act("enter", () -> ClientInput.key(GLFW.GLFW_KEY_ENTER));
            waitFor("kept", () -> ClientProperties.templates().stream().map(Template::name).toList().contains(name) && StallClientTests.idle());
        }
        clickAt(TEMPLATES, 0);
        s.pause(3);
        see("how many", () -> Mods.call(Mods.get(list(), "choice"), "count"), Component.translatable("tradescope.editor.match.some_of", 3, 6).getString());
        shot("wish_" + style + "_templates");
        escape();
        // One with something this stall cannot do yet.
        onServer("a template from a better stall", player -> Mods.call(StallTemplates.class, "save", player.server, player.getUUID(), "Vom Meister", "{\"durability\":\"50+\",\"enchantments\":{\"min\":2}}", false, -1));
        s.act("the window again", () -> MC.player.closeContainer());
        waitFor("closed", () -> MC.screen == null);
        open();
        carry(9, line("wish"));
        waitFor("the page", () -> page() != null);
        clickAt(TEMPLATES, 0);
        clickAt(() -> { int index = ClientProperties.templates().stream().map(Template::name).toList().indexOf("Vom Meister"); return new int[] {(int) Mods.get(list(), "x") + 20, (int) Mods.call(list(), "rowsTop") + index * 12 + 6}; }, 0);
        see("only what is possible here", StallWishClientTests::wish, "{'match':'minecraft:bow','with':{'durability':'50+'}}");
        at(() -> new int[] {150, 109});
        s.pause(4);
        shot("wish_" + style + "_taken");
        clickAt(DONE, 0);
        press(TAKE);
        onServer("no templates", player -> StallTemplates.all(player.server, player.getUUID()).forEach(one -> Mods.call(StallTemplates.class, "delete", player.server, player.getUUID(), one.id())));
    }

    // ---------------------------------------------------------------- a row that stands still

    private static void add(ServerPlayer player, String wish, ItemStack example, int amount, ItemStack pays) {
        Mods.call(stall(player).shop(), "add", true, example, amount, List.of(pays), List.of(pays.copyWithCount(Math.min(64, pays.getCount() * 3))), Mods.call(Mods.type("com.drehverschluss.tradescope.stall.Wish"), "of", wish.replace('\'', '"'), false));
    }

    /** The lines below the mouse. */
    private static String hints() {
        Object entry = Mods.call(sellPage(), "entry"), row = ((List<?>) Mods.get(sellPage(), "rows")).stream().filter(one -> Mods.call(one, "entry") == entry).findFirst().orElseThrow();
        List<?> lines = (List<?>) Mods.call(sellPage(), "rowHint", row);
        return lines.stream().map(line -> ((net.minecraft.network.chat.Component) line).getString()).toList().toString();
    }

    /** Goods and earnings of a mod that is not there: the owner sees them, collects the rest and throws them away only after a question. */
    private static void lost(String style) {
        if (style.equals("small")) {
            s.act("small", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480));
            s.pause(20);
        } else style(style);
        own(5);
        s.step("close", () -> MC.player.closeContainer(), () -> MC.screen == null);
        onServer("a mod is gone", player -> {
            var shop = stall(player).shop();
            Mods.call(shop, "add", false, new ItemStack(Items.GOLDEN_SWORD), 1, List.of(new ItemStack(Items.EMERALD, 9)), List.of(new ItemStack(Items.GOLDEN_SWORD)));
            Mods.call(shop, "setEarnings", List.of(new ItemStack(Items.GOLD_INGOT, 2), new ItemStack(Items.EMERALD, 20), new ItemStack(Items.WHEAT, 7), new ItemStack(Items.BREAD, 3)));
            var old = stall(player);
            var tag = StallWishTests.renamed(CopyTests.saved(old), "minecraft:gold_ingot", "gone:coin", "minecraft:golden_sword", "gone:sword");
            var chunk = player.serverLevel().getChunkAt(old.getBlockPos());
            var again = CopyTests.loaded(old, tag);
            chunk.removeBlockEntity(old.getBlockPos());
            chunk.setBlockEntity(again);
        });
        s.pause(20);
        StallClientTests.open();
        s.step("the row", () -> {}, () -> ((List<?>) Mods.get(sellPage(), "entries")).size() == 2);
        at(AWAY);
        s.pause(4);
        shot("wish_lost_" + style + "_1");
        at(() -> new int[] {212 + 2 * 18 + 9, (int) Mods.get(sellPage().getClass(), "ITEM_Y") + 9});
        s.pause(4);
        shot("wish_lost_" + style + "_2_hint");
        clickAt(StallClientTests.COLLECT, 0);
        waitFor("the others are collected", () -> server(player -> player.getInventory().countItem(Items.EMERALD) == 60 && player.getInventory().countItem(Items.BREAD) == 3 && !stall(player).isEmpty()));
        s.pause(6);
        s.act("the text fits", () -> { var button = (net.minecraft.client.gui.components.AbstractWidget) Mods.get(sellPage(), "collect"); s.check("" + MC.font.width(button.getMessage()), MC.font.width(button.getMessage()) <= button.getWidth() - 6); });
        see("the button", () -> ((net.minecraft.client.gui.components.AbstractWidget) Mods.get(sellPage(), "collect")).getMessage().getString().matches("Discard|Wegwerfen"), true);
        clickAt(StallClientTests.COLLECT, 0);
        s.pause(4);
        s.act("a question first", () -> {
            Object dialog = Mods.get(MC.screen, "dialog");
            s.check("a question: " + dialog, dialog != null && server(player -> !stall(player).isEmpty()));
            for (Object one : (List<?>) Mods.call(dialog, "buttons")) {
                var button = (net.minecraft.client.gui.components.AbstractWidget) one;
                s.check("wide enough: " + button.getMessage().getString(), MC.font.width(button.getMessage()) <= button.getWidth() - 6);
            }
        });
        at(AWAY);
        shot("wish_lost_" + style + "_3_question");
        s.act("no", () -> ((net.minecraft.client.gui.components.AbstractWidget) ((List<?>) Mods.call(Mods.get(MC.screen, "dialog"), "buttons")).get(1)).onClick(0, 0));
        s.pause(20);
        s.act("still there", () -> s.same("items that wait for their mod", server(player -> Mods.call(stall(player).shop(), "lostEarnings")), 2));
        clickAt(StallClientTests.COLLECT, 0);
        s.pause(4);
        s.act("yes", () -> ((net.minecraft.client.gui.components.AbstractWidget) ((List<?>) Mods.call(Mods.get(MC.screen, "dialog"), "buttons")).get(0)).onClick(0, 0));
        waitFor("thrown away", () -> server(player -> (int) Mods.call(stall(player).shop(), "lostEarnings") == 0));
        s.act("the goods are still there", () -> s.same("goods", server(player -> stall(player).shop().rows().getLast().lost()), 1));
        // The hints say what to do if the mod never comes back, and it works.
        clickAt(line(1), 0);
        at(line(1));
        s.pause(4);
        s.act("the way out", () -> s.check("the hint of the row: " + hints(), hints().contains("throws them away") || hints().contains("throws it away") || hints().contains("wirfst du es weg")));
        shot("wish_lost_" + style + "_4_row");
        press(StallClientTests.SET_UP);
        at(StallClientTests.TAKE_DOWN);
        s.pause(4);
        s.act("why it cannot be taken down", () -> s.check("the hint of the stall: " + Mods.call(MC.screen, "inTheWay"), "not_empty".equals(Mods.call(MC.screen, "inTheWay"))));
        shot("wish_lost_" + style + "_5_take_down");
        press(StallClientTests.BACK);
        clickAt(line(1), 0);
        s.pause(6);
        clickAt(StallClientTests.TAKE, 0);
        s.pause(4);
        shot("wish_lost_" + style + "_6_remove");
        s.act("yes", () -> ((net.minecraft.client.gui.components.AbstractWidget) ((List<?>) Mods.call(Mods.get(MC.screen, "dialog"), "buttons")).get(0)).onClick(0, 0));
        waitFor("the row is gone", () -> server(player -> stall(player).shop().rows().size() == 1));
        s.pause(6);
        clickAt(line(0), 0);
        press(StallClientTests.TAKE);
        waitFor("nothing in the way", () -> Mods.call(MC.screen, "inTheWay") == null);
        s.act("large", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480));
        s.pause(20);
    }

    private static final String FLAME = "{'match':'minecraft:bow','with':{'durability':100,'enchantments':'minecraft:flame'}}", SWORDS = "{'match':'#tradescope:groups/swords','with':{'enchantments':{'min':1}}}";

    private static void stopped(String style) {
        own(5);
        onServer("wishes", player -> { add(player, FLAME, new ItemStack(Items.BOW), 1, new ItemStack(Items.EMERALD, 20)); add(player, SWORDS, new ItemStack(Items.DIAMOND_SWORD), 1, new ItemStack(Items.EMERALD, 9)); });
        waitFor("three rows", () -> ((List<?>) Mods.get(sellPage(), "entries")).size() == 3);
        hide(true);
        s.pause(5);
        clickAt(line(1), 0);
        at(line(1));
        s.pause(4);
        s.act("trouble", () -> { Object entry = Mods.call(sellPage(), "entry"); s.check("the owner reads why: " + Mods.call(entry, "trouble"), Mods.call(entry, "trouble") != null); });
        shot("wish_" + style + "_stopped");
        at(AWAY);
        s.pause(4);
        shot("wish_" + style + "_stopped_row");
        clickAt(MATCH, 0);
        s.act("the page", () -> s.check("the page says why as well: " + draft().problem(), draft().problem() != null));
        at(DONE);
        s.pause(4);
        shot("wish_" + style + "_stopped_page");
        clickAt(DONE, 0);
        s.act("not done", () -> s.check("it cannot be finished like this", page() != null));
        escape();
        press(TAKE);
        see("what was paid in comes back", () -> shop(shop -> shop.rows().get(1).count()), 0);
        hide(false);
        waitFor("it goes on by itself", () -> Mods.call(Mods.call(sellPage(), "entry"), "trouble") == null);
    }

    // ---------------------------------------------------------------- the customer

    private static void customer(String style) {
        place(5, "Alex");
        onServer("wishes", player -> {
            bows(player);
            player.getInventory().setItem(14, ItemStack.EMPTY);
            StallClientTests.goods(player);
            add(player, FLAME, new ItemStack(Items.BOW), 1, new ItemStack(Items.EMERALD, 20));
            add(player, SWORDS, new ItemStack(Items.DIAMOND_SWORD), 1, new ItemStack(Items.DIAMOND, 2));
            add(player, "{'match':'#tradescope:found/ranged'}", new ItemStack(Items.BOW), 3, new ItemStack(Items.GOLD_INGOT, 5));
        });
        open();
        waitFor("what fits is known", () -> table().fitting(MC.player.getInventory().getItem(9)) != null);
        at(() -> offer(5));
        s.pause(4);
        shot("wish_" + style + "_customer");
        see("nothing goes on the table by itself", () -> table().isEmpty(), true);
        // The bow fits two rows, so the player says which one.
        ClientTests.offerAll(9);
        see("a bow for two rows", () -> table().isEmpty(), true);
        clickAt(() -> offer(5), 0);
        ClientTests.offerAll(9);
        see("one piece", () -> table().lines().size(), 1);
        // A sword is wanted for diamonds and not for money. That is a click on this very piece too.
        ClientTests.offerAll(13);
        waitFor("maybe asked again", () -> true);
        see("two pieces", () -> table().lines().size(), 2);
        at(AWAY);
        s.pause(4);
        shot("wish_" + style + "_customer_table");
        press(StallClientTests.TRADE);
        s.pause(5);
        s.act("maybe asked again", () -> { if (!table().isEmpty()) ClientInput.click(0); });
        waitFor("traded", () -> ClientTests.ready() && table().isEmpty());
        s.act("everything as it was", () -> s.check("the very same sword and bow are in the stall now", ClientTests.server(player -> stall(player).shop().earnings().stream().filter(stack -> stack.isEnchanted()).count()) == 2));
        see("20 emeralds and 2 diamonds", () -> ClientTests.server(player -> player.getInventory().countItem(Items.EMERALD) + " " + player.getInventory().countItem(Items.DIAMOND)), "20 2");
        // Three different ones for five gold.
        clickAt(() -> offer(7), 0);
        for (int slot : new int[] {10, 11}) ClientTests.offerAll(slot);
        at(StallClientTests.TRADE);
        s.pause(3);
        shot("wish_" + style + "_customer_three");
        s.act("one is missing", () -> s.check("two of three: " + table().plan().reason(), !table().plan().reason().ok()));
        hide(true);
        waitFor("the row is grey", () -> table().info(5).isLocked());
        at(() -> offer(5));
        s.pause(4);
        shot("wish_" + style + "_customer_stopped");
        hide(false);
    }

    private static com.drehverschluss.tradescope.client.TradeTable table() {
        return (com.drehverschluss.tradescope.client.TradeTable) Mods.get(MC.screen, "table");
    }

    // ---------------------------------------------------------------- 320 x 240

    private static void small() {
        s.act("small", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480));
        s.pause(20);
        s.act("size", () -> s.same("size", MC.getWindow().getGuiScaledWidth() + "x" + MC.getWindow().getGuiScaledHeight(), "320x240"));
        own(2);
        carry(9, line("wish"));
        waitFor("the page", () -> page() != null);
        clickAt(row("durability", 118), 0);
        at(AWAY);
        shot("wish_small_page");
        clickAt(row("enchantments", 230), 0);
        clickAt(option("minecraft:flame"), 0);
        inside();
        shot("wish_small_second");
        escape();
        clickAt(GROUP, 0);
        inside();
        shot("wish_small_groups");
        escape();
        clickAt(TEMPLATES, 0);
        inside();
        shot("wish_small_templates");
        escape();
        clickAt(DONE, 0);
        at(AWAY);
        shot("wish_small_row");
        press(TAKE);
        s.act("large", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480));
        s.pause(20);
    }

    private static void inside() {
        s.pause(3);
        s.act("inside", () -> {
            int x = (int) Mods.get(list(), "x") + (int) Mods.get(MC.screen, "left"), y = (int) Mods.get(list(), "y") + (int) Mods.get(MC.screen, "top");
            s.check("the list is on the screen: " + x + " " + y, x >= 0 && y >= 0 && x + (int) Mods.get(list(), "width") <= 320 && y + (int) Mods.call(list(), "height") <= 240);
        });
    }
}
