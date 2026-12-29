package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.ClientTests.offerAll;
import static com.drehverschluss.tradescope.test.ClientTests.step;
import static com.drehverschluss.tradescope.test.EditorClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/** Purchases with conditions in real windows: the page of the editor with its lists, and the row at the merchant. */
final class ConditionClientTests {
    /** Places on the page. */
    static final Supplier<int[]> SAMPLE = () -> new int[] {122, 40};
    private static final Supplier<int[]> GROUP = () -> new int[] {220, 40}, DONE = () -> new int[] {190, 109}, BUTTON = () -> new int[] {157, 110};
    private static final String SWORDS = """
        { 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread', 'count': 6, 'price': 1 } ],
          'buys': [ { 'match': '#minecraft:swords', 'with': { 'enchantments': { 'min': 1 }, 'durability': '50+' }, 'price': 7, 'limit': 3 },
                    { 'match': '#minecraft:swords', 'with': { 'enchantments': 'sharpness' }, 'count': 2, 'price': 9, 'icon': { 'item': 'minecraft:golden_sword', 'style': 'veiled' } },
                    { 'item': 'minecraft:wheat', 'count': 20, 'price': 1 } ] } } }""";
    private static Script s;

    private ConditionClientTests() {}

    // ---------------------------------------------------------------- helpers

    private static ItemStack enchanted(ServerPlayer player, Item item, int level, ResourceKey<Enchantment> key, double left) {
        ItemStack stack = new ItemStack(item);
        if (level > 0) stack.enchant(player.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key), level);
        stack.setDamageValue((int) (stack.getMaxDamage() * (1 - left)));
        return stack;
    }

    /** 9: Sharpness 3, 11: Looting 1, 12: Sharpness 1 and nearly broken, 13: plain, 14: an axe with Sharpness 2, 15: bread, 16: emeralds, 0: the same as 9 in the hotbar. */
    private static void swords(ServerPlayer player) {
        var inventory = player.getInventory();
        inventory.clearContent();
        inventory.setItem(9, enchanted(player, Items.DIAMOND_SWORD, 3, Enchantments.SHARPNESS, 1));
        inventory.setItem(11, enchanted(player, Items.IRON_SWORD, 1, Enchantments.LOOTING, 0.8));
        inventory.setItem(12, enchanted(player, Items.IRON_SWORD, 1, Enchantments.SHARPNESS, 0.1));
        inventory.setItem(13, new ItemStack(Items.STONE_SWORD));
        inventory.setItem(14, enchanted(player, Items.DIAMOND_AXE, 2, Enchantments.SHARPNESS, 1));
        inventory.setItem(15, new ItemStack(Items.BREAD, 5));
        inventory.setItem(16, new ItemStack(Items.EMERALD, 20));
        inventory.setItem(0, enchanted(player, Items.DIAMOND_SWORD, 3, Enchantments.SHARPNESS, 1));
    }

    private static void inventory(Consumer<ServerPlayer> change) {
        onServer("inventory", change);
        waitFor("inventory has arrived", () -> ghosts() == null);
        s.act("remember", () -> { EditorClientTests.before = owned() + slots(); watch(); });
    }

    private static Object page() {
        return Mods.get(MC.screen, "page");
    }

    private static MatchDraft match() {
        return (MatchDraft) Mods.get(page(), "draft");
    }

    static String json() {
        DraftEntry entry = (DraftEntry) Mods.get(MC.screen, "selected");
        return String.valueOf(Mods.call(entry, "json")).replace('"', '\'');
    }

    /** Which places of the inventory light up. */
    private static String fitting() {
        return IntStream.range(0, 36).filter(i -> (boolean) Mods.call(page(), "fits", i)).boxed().toList().toString();
    }

    /** Middle of a line of the list, it is scrolled there. @param x from the left of the window */
    static Supplier<int[]> line(String where, int x) {
        return () -> {
            List<?> lines = (List<?>) Mods.call(page(), "lines");
            for (Object line : lines) {
                MatchDraft.Row row = (MatchDraft.Row) Mods.call(line, "row");
                if (row == null ? !where.equals((boolean) Mods.call(line, "adds") ? "+" : "...") : !row.where().equals(where)) continue;
                int y = (int) Mods.call(line, "y"), most = (int) Mods.call(page(), "mostScroll");
                Mods.set(page(), page().getClass(), "scroll", Math.clamp(y - 13, 0, most));
                return new int[] {x, 52 + y - (int) Mods.get(page(), "scroll") + 5};
            }
            throw new IllegalStateException(where + " has no line");
        };
    }

    private static Object open() {
        return Mods.get(page(), "open");
    }

    /** An option of the open list, scrolled into sight. */
    private static Supplier<int[]> option(String id, int fromRight) {
        return () -> {
            List<?> options = (List<?>) Mods.call(open(), "options");
            int index = options.stream().map(option -> (String) Mods.call(option, "id")).toList().indexOf(id), shown = (int) Mods.call(open(), "shown");
            if (index < 0) throw new IllegalStateException(id + " is not in the list");
            Mods.set(open(), open().getClass(), "scroll", Math.clamp(index, 0, Math.max(0, options.size() - shown)));
            int x = (int) Mods.get(open(), "x"), width = (int) Mods.get(open(), "width");
            return new int[] {fromRight > 0 ? x + width - fromRight : x + 10, (int) Mods.call(open(), "rowsTop") + (index - (int) Mods.get(open(), "scroll")) * 12 + 6};
        };
    }

    private static void hovered(String what, Supplier<int[]> place, String... texts) {
        at(place);
        s.act(what, () -> {
            int[] at = place.get();
            String text = hint(at);
            s.check(what + ": " + text, Arrays.stream(texts).allMatch(text::contains));
        });
    }

    @SuppressWarnings("unchecked")
    private static String hint(int[] at) {
        List<Component> lines = (List<Component>) Mods.call(MC.screen, "fieldHint", at[0], at[1]);
        return lines == null ? "" : String.join(" | ", lines.stream().map(Component::getString).toList());
    }

    // ---------------------------------------------------------------- the page

    static void editor(Script script) {
        s = script;
        for (String style : List.of("vanilla", "ashen", "hudscope")) {
            style(style);
            page(style);
        }
        saved();
        keys();
        small();
        style("vanilla");
    }

    private static void page(String style) {
        trade(1, "farmer", FARMER);
        inventory(ConditionClientTests::swords);
        edit();
        clickAt(() -> slot(9), 0);
        clickAt(row(4), 0);
        s.act("open", () -> s.check("an item with data opens the page", page() != null));
        see("nothing is ticked", ConditionClientTests::json, "{'match':'minecraft:diamond_sword'}");
        see("the same item fits, twice", ConditionClientTests::fitting, "[0, 9]");
        s.act("sample", () -> s.check("back in the inventory", held().isEmpty()));
        at(AWAY);
        shot("match_" + style);
        clickAt(GROUP, 0);
        s.act("groups", () -> s.check("a list of groups", open() != null));
        shot("match_groups_" + style);
        clickAt(option("#tradescope:found/weapons", 0), 0);
        see("weapons", ConditionClientTests::fitting, "[0, 9, 11, 12, 13, 14]");
        s.act("closed", () -> s.check("the list is closed again", open() == null));
        clickAt(line("enchantments", 230), 0);
        s.act("filled in", () -> s.check("nothing is chosen by opening the list", !match().rows().stream().filter(row -> row.where().equals("enchantments")).findFirst().orElseThrow().isOn()));
        clickAt(option("minecraft:sharpness", 0), 0);
        see("sharpness from 3 on", ConditionClientTests::json, "{'match':'#tradescope:found/weapons','with':{'enchantments':{'minecraft:sharpness':'3+'}}}");
        see("what fits", ConditionClientTests::fitting, "[0, 9]");
        clickAt(option("minecraft:sharpness", 9 + 40 - 5), 0);
        see("one less", ConditionClientTests::fitting, "[0, 9, 14]");
        clickAt(option("minecraft:looting", 0), 0);
        s.act("both", () -> s.check("all of them by default: " + json(), json().contains("'all':[") && fitting().equals("[]")));
        shot("match_enchantments_" + style);
        clickAt(() -> new int[] {(int) Mods.get(open(), "x") + (int) Mods.get(open(), "width") - 35, (int) Mods.call(open(), "rowsTop") + 60 + 8}, 0);
        see("one is enough", ConditionClientTests::fitting, "[0, 9, 11, 14]");
        s.act("typing", () -> type("mend"));
        s.pause(2);
        s.act("search", () -> s.same("only what was searched for, and the way to more", ((List<?>) Mods.call(open(), "options")).stream().map(one -> Mods.call(one, "id") + " " + Mods.call(one, "more")).toList().toString(), "[minecraft:mending false, \u0000more true]"));
        s.act("more", () -> { type(""); Mods.call(Mods.get(open(), "search"), "setValue", "resp"); });
        s.act("not in the list", () -> s.same("no weapon has Respiration", ((List<?>) Mods.call(open(), "options")).size(), 1));
        clickAt(option("\u0000more", 0), 0);
        s.act("again", () -> Mods.call(Mods.get(open(), "search"), "setValue", "resp"));
        s.act("now it is", () -> s.same("everything after a click on more", ((List<?>) Mods.call(open(), "options")).stream().map(one -> Mods.call(one, "id") + " " + Mods.call(one, "small")).toList().toString(), "[minecraft:respiration not possible]"));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        s.act("list closed", () -> s.check("escape closes only the list", open() == null && page() != null));
        clickAt(line("durability", 118), 0);
        shot("match_conditions_" + style);
        clickAt(SAMPLE, 0);
        s.act("picture", () -> s.check("the choice of the picture", (boolean) Mods.get(page(), "picker")));
        shot("match_choice_" + style);
        clickAt(() -> new int[] {150, 51 + 13 + 2 * 19 + 9}, 0);
        s.act("veiled", () -> s.check("veiled: " + json(), json().contains("'style':'veiled'")));
        shot("match_picture_" + style);
        clickAt(SAMPLE, 0);
        clickAt(() -> slot(15), 0);
        clickAt(() -> new int[] {250, 78}, 0); // beside the small window
        s.act("beside", () -> s.check("only a click on a place puts it in: " + json(), !json().contains("bread")));
        clickAt(() -> slot(15), 0);
        clickAt(() -> new int[] {150, 70}, 0);
        s.act("only the picture", () -> s.check("an item in there changes only the picture: " + json(), json().contains("'icon':{'item':'minecraft:bread'") && json().contains("found/weapons") && match().sample().is(Items.DIAMOND_SWORD)));
        clickAt(() -> new int[] {260, 26}, 0);
        clickAt(line("+", 160), 0);
        shot("match_add_" + style);
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        clickAt(DONE, 0);
        s.act("done", () -> s.check("the usual page again", page() == null));
        s.act("price", () -> ((DraftEntry) Mods.get(MC.screen, "selected")).setPrice(10));
        at(AWAY);
        shot("match_done_" + style);
        untouched("conditions with " + style);
    }

    /** Written, read again by the server, and there after opening it once more. */
    private static void saved() {
        style("hudscope");
        trade(1, "farmer", FARMER);
        inventory(ConditionClientTests::swords);
        edit();
        clickAt(() -> slot(14), 0);
        clickAt(row(4), 0);
        clickAt(GROUP, 0);
        clickAt(option("*", 0), 0);
        s.act("everything", () -> s.check("everything needs a condition: " + match().problem(), match().problem() != null && match().isUnfinished()));
        clickAt(DONE, 0);
        s.act("refused", () -> s.check("it cannot be finished", page() != null));
        hovered("why", DONE, "needs at least one condition");
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        s.act("price", () -> ((DraftEntry) Mods.get(MC.screen, "selected")).setPrice(5));
        s.pause(2);
        see("nor saved", EditorClientTests::saveButton, "save false FIELD_PROBLEM");
        clickAt(SAVE, 0);
        s.act("jump", () -> s.check("the grey button leads to the page", page() != null));
        clickAt(line("enchantments", 118), 0);
        clickAt(DONE, 0);
        clickAt(SAVE, 0);
        waitFor("saved", () -> !draft().isChanged());
        s.act("no more questions", () -> { while (!dialogs().isEmpty()) Mods.call(MC.screen, "closeDialog"); });
        s.act("file", () -> s.check("in the file: " + file("farmer"), file("farmer").replaceAll("\\s", "").contains("'match':'*'") && file("farmer").contains("minecraft:sharpness")));
        clickAt(row(4), 0);
        clickAt(BUTTON, 0);
        s.act("again", () -> s.check("it is all there again", page() != null && match().rows().stream().filter(MatchDraft.Row::isOn).count() == 1 && !draft().isChanged()));
        clickAt(DONE, 0);
        s.act("unchanged", () -> s.check("looking changes nothing", !draft().isChanged()));
        untouched("saved");
        // A usual purchase stays a usual one until somebody wants something else.
        clickAt(row(3), 0);
        clickAt(BUTTON, 0);
        clickAt(DONE, 0);
        s.act("wheat", () -> s.check("still a usual item: " + json(), json().contains("'item':'minecraft:wheat'") && !draft().isChanged()));
    }

    /** Numbers by hand, with the wheel and with Shift, and what Escape does. */
    private static void keys() {
        trade(1, "farmer", SWORDS);
        inventory(ConditionClientTests::swords);
        edit();
        clickAt(row(2), 0);
        clickAt(BUTTON, 0);
        see("what is in the file", ConditionClientTests::fitting, "[0, 9, 11]");
        clickAt(line("durability", 248), 0);
        s.act("open", () -> s.check("a field for the number", Mods.get(page(), "number") != null && ((EditorScreen) MC.screen).isWriting()));
        s.act("type", () -> type("5"));
        s.act("enter", () -> key(GLFW.GLFW_KEY_ENTER));
        s.pause(2);
        s.act("typed", () -> s.check("from 5 percent on: " + json(), json().contains("'durability':'5+'") && fitting().equals("[0, 9, 11, 12]")));
        at(line("durability", 248));
        s.act("wheel", () -> wheel(1));
        s.act("wheel", () -> s.check("one more: " + json(), json().contains("'durability':'6+'")));
        s.act("back", () -> { key(GLFW.GLFW_KEY_ESCAPE); });
        s.act("left", () -> s.check("escape leaves the page and keeps the changes", page() == null && MC.screen instanceof EditorScreen && draft().isChanged()));
        clickAt(BACK, 0);
        answer("ask.unsaved", 1);
        waitFor("trade window", ClientTests::ready);
        untouched("keys");
    }

    /** At 320 x 240 everything is still on the screen. */
    private static void small() {
        int[] before = new int[1];
        s.act("small", () -> { before[0] = MC.options.guiScale().get(); org.lwjgl.glfw.GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(20);
        trade(1, "farmer", SWORDS);
        inventory(ConditionClientTests::swords);
        s.act("size", () -> s.same("size", MC.getWindow().getGuiScaledWidth() + "x" + MC.getWindow().getGuiScaledHeight(), "320x240"));
        edit();
        clickAt(row(2), 0);
        clickAt(BUTTON, 0);
        for (String where : List.of("durability", "+")) {
            clickAt(line(where, where.equals("+") ? 160 : 118), 0);
            if (where.equals("durability")) clickAt(line("enchantments", 230), 0);
            s.pause(3);
            s.act("inside", () -> {
                int x = (int) Mods.get(open(), "x") + (int) Mods.get(MC.screen, "left"), y = (int) Mods.get(open(), "y") + (int) Mods.get(MC.screen, "top");
                s.check("the list is on the screen: " + x + " " + y, x >= 0 && y >= 0 && x + (int) Mods.get(open(), "width") <= 320 && y + (int) Mods.call(open(), "height") <= 240);
            });
            shot("match_small_" + (where.equals("+") ? "add" : where));
            s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        }
        s.act("large", () -> org.lwjgl.glfw.GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480));
        s.pause(20);
    }

    // ---------------------------------------------------------------- templates

    static final Supplier<int[]> TEMPLATES = () -> new int[] {240, (int) Mods.call(page(), "templatesY") + 6};

    private static Object naming() {
        return Mods.get(page(), "naming");
    }

    /** The first button is to save, the second one to leave. */
    private static Supplier<int[]> nameButton(int button) {
        return () -> new int[] {(int) Mods.get(naming(), "x") + 20 + button * 80, (int) Mods.get(naming(), "y") + 85 - 14};
    }

    private static Supplier<int[]> more() {
        return () -> new int[] {(int) Mods.get(open(), "x") + 20, (int) Mods.get(open(), "y") + (int) Mods.call(open(), "height") - 9};
    }

    private static List<String> templateNames() {
        return com.drehverschluss.tradescope.wanted.ClientProperties.templates().stream().map(com.drehverschluss.tradescope.wanted.Template::name).toList();
    }

    private static void clearFolder(String name) {
        onServer("empty folder " + name, player -> {
            java.nio.file.Path folder = Files.folder().resolve(name);
            if (java.nio.file.Files.isDirectory(folder)) try (var files = java.nio.file.Files.walk(folder)) {
                for (java.nio.file.Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) java.nio.file.Files.delete(file);
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            com.drehverschluss.tradescope.wanted.PropertyFiles.apply(player.server);
            com.drehverschluss.tradescope.wanted.TemplateFiles.apply();
        });
    }

    static void templates(Script script) {
        s = script;
        for (String style : List.of("vanilla", "ashen", "hudscope")) {
            clearFolder("templates");
            style(style);
            keep(style);
        }
        smallTemplates();
        clearFolder("templates");
        style("vanilla");
    }

    private static void keep(String style) {
        trade(1, "farmer", FARMER);
        inventory(ConditionClientTests::swords);
        edit();
        clickAt(() -> slot(9), 0);
        clickAt(row(4), 0);
        clickAt(TEMPLATES, 0);
        s.act("empty", () -> s.check("an empty list", open() != null && ((List<?>) Mods.call(open(), "options")).isEmpty()));
        hovered("nothing to keep", more(), "Tick at least one");
        shot("keep_none_" + style);
        clickAt(more(), 0);
        s.act("grey", () -> s.check("nothing happens without a tick", open() != null && naming() == null));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        clickAt(line("enchantments", 118), 0);
        clickAt(line("durability", 118), 0);
        clickAt(TEMPLATES, 0);
        clickAt(more(), 0);
        s.act("name", () -> s.check("asks for a name", naming() != null && open() == null && ((EditorScreen) MC.screen).isWriting()));
        s.act("type", () -> type("Good loot"));
        shot("keep_name_" + style);
        clickAt(nameButton(0), 0);
        waitFor("saved", () -> templateNames().equals(List.of("Good loot")));
        s.act("closed", () -> s.check("back on the page", naming() == null && page() != null));
        // The same name again: only the second click counts.
        clickAt(TEMPLATES, 0);
        clickAt(more(), 0);
        s.act("type", () -> type("good LOOT"));
        clickAt(nameButton(0), 0);
        s.act("asked", () -> s.check("asks before it overwrites", naming() != null && (boolean) Mods.get(naming(), "asked")));
        shot("keep_overwrite_" + style);
        clickAt(nameButton(1), 0);
        s.act("left", () -> s.check("not overwritten", naming() == null && templateNames().equals(List.of("Good loot"))));
        for (String name : List.of("As new", "To take apart")) {
            clickAt(TEMPLATES, 0);
            clickAt(more(), 0);
            s.act("type", () -> type(name));
            s.act("enter", () -> key(GLFW.GLFW_KEY_ENTER));
            waitFor("saved", () -> templateNames().contains(name));
        }
        clickAt(TEMPLATES, 0);
        hovered("what is in it", option("good_loot", 0), "Enchantments", "Durability");
        shot("keep_list_" + style);
        // The cross: only the second click counts, and going somewhere else is no.
        clickAt(option("to_take_apart", 9), 0);
        s.act("asked", () -> s.check("not deleted yet", templateNames().size() == 3 && "to_take_apart".equals(Mods.get(open(), "removing"))));
        shot("keep_delete_" + style);
        at(option("as_new", 0));
        s.pause(2);
        s.act("forgotten", () -> s.check("the question is gone", Mods.get(open(), "removing") == null));
        clickAt(option("to_take_apart", 9), 0);
        clickAt(option("to_take_apart", 0), 0);
        waitFor("deleted", () -> templateNames().equals(List.of("As new", "Good loot")));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        clickAt(DONE, 0);
        // Bread cannot be worn out.
        clickAt(() -> slot(15), 0);
        clickAt(row(5), 0);
        s.act("page of the bread", () -> { if (page() == null) Mods.call(MC.screen, "openPage"); });
        s.pause(2);
        clickAt(TEMPLATES, 0);
        clickAt(option("good_loot", 0), 0);
        s.act("used", () -> s.check("only what bread can have: " + match().with(), open() == null && match().with().has("enchantments") && !match().with().has("durability")));
        hovered("the rest is named", () -> new int[] {140, 109}, "1 of 2", "Durability");
        at(AWAY);
        shot("keep_used_" + style);
        clickAt(line("enchantments", 118), 0);
        s.act("again", () -> s.check("the note goes with the next change", Mods.get(page(), "taken") == null));
        untouched("templates with " + style);
    }

    private static void smallTemplates() {
        s.act("small", () -> org.lwjgl.glfw.GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480));
        s.pause(20);
        trade(1, "farmer", SWORDS);
        edit();
        clickAt(row(2), 0);
        clickAt(BUTTON, 0);
        s.act("size", () -> s.same("size", MC.getWindow().getGuiScaledWidth() + "x" + MC.getWindow().getGuiScaledHeight(), "320x240"));
        clickAt(TEMPLATES, 0);
        s.pause(3);
        s.act("inside", () -> {
            int x = (int) Mods.get(open(), "x") + (int) Mods.get(MC.screen, "left"), y = (int) Mods.get(open(), "y") + (int) Mods.get(MC.screen, "top");
            s.check("the list is on the screen: " + x + " " + y, x >= 0 && y >= 0 && x + (int) Mods.get(open(), "width") <= 320 && y + (int) Mods.call(open(), "height") <= 240);
        });
        shot("keep_small");
        clickAt(more(), 0);
        s.act("name", () -> s.check("the question as well", naming() != null));
        shot("keep_small_name");
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        s.act("large", () -> org.lwjgl.glfw.GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480));
        s.pause(20);
    }

    // ---------------------------------------------------------------- only this farmer, or all of them

    static void everybody(Script script) {
        s = script;
        for (String style : List.of("vanilla", "ashen", "hudscope")) {
            style(style);
            trade(1, "farmer", FARMER);
            onServer("nobody waits for anything", player -> ((java.util.Map<?, ?>) Mods.get(Mods.call(com.drehverschluss.tradescope.trader.RollOrders.class, "of", player.server), "before")).clear());
            edit();
            clickAt(row(0), 0);
            s.act("something else", () -> { ((DraftEntry) Mods.get(MC.screen, "selected")).setItem(new ItemStack(Items.CLOCK)); });
            clickAt(SAVE, 0);
            waitFor("question", () -> dialog().equals("answer.saved"));
            s.act("three ways", () -> s.same("buttons", labels().toString(), "[Only this Farmer, All Farmers, Later]"));
            at(AWAY);
            shot("roll_" + style);
            answer("answer.saved", 1);
            waitFor("sure", () -> dialog().startsWith("roll.sure"));
            s.act("locked", () -> {
                AbstractWidget yes = button(0);
                s.check("the button counts down: " + yes.getMessage().getString(), !yes.active && yes.getMessage().getString().matches("I know what I'm doing \\([123]\\)") && dialogText().contains("All Farmers lose their current offers of level 1"));
            });
            shot("roll_sure_" + style);
            clickAt(() -> middle(button(0)), 0);
            s.act("too early", () -> s.check("a click does nothing yet", dialog().startsWith("roll.sure")));
            s.act("enter", () -> key(GLFW.GLFW_KEY_ENTER));
            waitFor("enter is cancel", () -> dialog().equals("answer.saved"));
            answer("answer.saved", 1);
            s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
            waitFor("escape is cancel", () -> dialog().equals("answer.saved"));
            answer("answer.saved", 1);
            waitFor("three seconds", () -> button(0).active);
            shot("roll_open_" + style);
            clickAt(() -> middle(button(0)), 0);
            waitFor("rolled", () -> dialogs().isEmpty() && ((AbstractWidget) Mods.get(MC.screen, "reroll")).active);
            s.act("new offers", () -> s.check("the open window has them", ((EditorScreen) MC.screen).getMenu().getOffers().stream().anyMatch(offer -> offer.getResult().is(Items.CLOCK))));
            shot("roll_done_" + style);
        }
        style("vanilla");
    }

    private static java.util.ArrayDeque<?> dialogs() {
        return EditorClientTests.dialogs();
    }

    private static AbstractWidget button(int index) {
        return (AbstractWidget) ((List<?>) Mods.call(dialogs().getFirst(), "buttons")).get(index);
    }

    private static List<String> labels() {
        return ((List<?>) Mods.call(dialogs().getFirst(), "buttons")).stream().map(button -> ((AbstractWidget) button).getMessage().getString()).toList();
    }

    private static String dialogText() {
        return ((Component) Mods.get(dialogs().getFirst(), "text")).getString();
    }

    private static int[] middle(AbstractWidget widget) {
        return new int[] {widget.getX() + widget.getWidth() / 2 - (int) Mods.get(MC.screen, "left"), widget.getY() + widget.getHeight() / 2 - (int) Mods.get(MC.screen, "top")};
    }

    // ---------------------------------------------------------------- values of mods nobody knows

    private static MatchDraft.Row find(String where) {
        return match().rows().stream().filter(row -> row.where().equals(where)).findFirst().orElseThrow(() -> new IllegalStateException(where + " is not in " + match().rows().stream().map(MatchDraft.Row::where).toList()));
    }

    /** What a player can see stands with the others and has the name from the tooltip, everything else is folded away. A pencil gives it a name for everybody. */
    private static void unknown() {
        clearFolder("properties");
        trade(1, "farmer", FARMER);
        inventory(player -> {
            player.getInventory().clearContent();
            player.getInventory().setItem(9, TestValues.on(new ItemStack(Items.IRON_SWORD)));
            player.getInventory().setItem(10, new ItemStack(Items.IRON_SWORD));
        });
        edit();
        int[] before = new int[2];
        s.act("count", () -> { before[0] = TestValues.asked; before[1] = TestValues.wrong; });
        openPage(9);
        String level = "tradescope_tests:shown_level", kind = "tradescope_tests:kinds", counter = "tradescope_tests:counter", angry = "tradescope_tests:angry";
        s.act("seen", () -> {
            s.same("name of the number", find(level).title().getString() + " " + find(level).isAside(), "Strange Level false");
            s.same("name of the text", find(kind).title().getString() + " " + find(kind).isAside(), "Element false");
            s.same("nobody sees it", find(counter).title().getString() + " " + find(counter).isAside(), "counter true");
            s.same("a tooltip that breaks", find(angry).title().getString() + " " + find(angry).isAside(), "angry true");
            s.check("the other mod was asked with values it does not know: " + (TestValues.wrong - before[1]), TestValues.wrong > before[1]);
            s.check("the item itself is as it was", MC.player.getInventory().getItem(9).get(TestValues.LEVEL) == 7);
        });
        at(NOWHERE);
        int[] later = new int[1];
        s.act("count", () -> later[0] = TestValues.asked);
        s.pause(20);
        s.act("once", () -> s.same("the tooltip is not worked out in every frame", TestValues.asked, later[0]));
        shot("names_seen");
        clickAt(line(kind, 230), 0);
        s.act("list", () -> s.same("everything of the same kind, out of the language file", ((List<?>) Mods.call(open(), "options")).stream().map(option -> ((Component) Mods.call(option, "name")).getString()).toList().toString(), "[Burning, Frozen]"));
        shot("names_list");
        clickAt(option("tradescope_tests:ice", 0), 0);
        s.act("written", () -> s.check("the value itself is written: " + json(), json().contains("'tradescope_tests:kinds':'tradescope_tests:ice'")));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        clickAt(line(kind, 118), 0);
        clickAt(line(level, 118), 0);
        see("only the one", ConditionClientTests::fitting, "[9]");
        Supplier<int[]> pencil = () -> new int[] {(int) Mods.call(page(), "pencil", find(level)) + 3, line(level, 0).get()[1]};
        hovered("the pencil", pencil, "Give it a name");
        clickAt(pencil, 0);
        s.act("asks", () -> s.check("asks for a name", naming() != null));
        shot("names_pencil");
        s.act("type", () -> type("Power"));
        s.act("enter", () -> key(GLFW.GLFW_KEY_ENTER));
        waitFor("named", () -> match().rows().stream().anyMatch(row -> row.where().equals("power")));
        s.act("goes on", () -> s.check("the tick goes on under the new name: " + json(), find("power").isOn() && find("power").title().getString().equals("Power") && json().contains("'with':{'power':7}") && fitting().equals("[9]")));
        shot("names_named");
        s.act("file", () -> s.check("written: " + Files.all().keySet(), Files.all().containsKey("properties/power.json")));
        untouched("own names");
        clearFolder("properties");
    }

    // ---------------------------------------------------------------- properties of mods, lists, pictures

    /** A component of another mod, written like in a file. */
    private static <V> ItemStack with(ServerPlayer player, ItemStack stack, String component, String json) {
        @SuppressWarnings("unchecked") DataComponentType<V> type = (DataComponentType<V>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse(component));
        stack.set(type, type.codecOrThrow().parse(player.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), JsonParser.parseString(json.replace('\'', '"'))).getOrThrow());
        return stack;
    }

    private static void openPage(int slot) {
        clickAt(() -> slot(slot), 0);
        clickAt(row(4), 0);
        s.act("page", () -> { if (page() == null) Mods.call(MC.screen, "openPage"); });
        s.pause(2);
    }

    static void properties(Script script) {
        s = script;
        style("hudscope");
        veiled();
        rawData();
        unknown();
        hidden();
        if (Mods.loaded("apotheosis")) affixes();
        if (Mods.loaded("ftbfiltersystem")) filter();
        style("vanilla");
    }

    /** Three-dimensional items keep their form in violet. Seen in the picture, and counted. */
    private static void veiled() {
        Item[] items = {Items.SHIELD, Items.CHEST, Items.TRIDENT, Items.CREEPER_HEAD, Items.DIAMOND_SWORD, Items.STONE, Items.POTION, Items.DECORATED_POT, Items.WHITE_BED};
        StringBuilder buys = new StringBuilder();
        for (Item item : items) buys.append(buys.isEmpty() ? "" : ", ").append("{ 'match': '").append(BuiltInRegistries.ITEM.getKey(item)).append("', 'price': 1, 'icon': { 'style': 'veiled' } }");
        for (String style : List.of("hudscope", "vanilla", "ashen")) {
            style(style);
            trade(1, "farmer", "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread', 'price': 1 } ], 'buys': [ " + buys + " ] } } }");
            at(NOWHERE);
            shot("veiled_" + style);
        }
        s.act("pictures", () -> {
            java.util.Map<?, ?> pictures = (java.util.Map<?, ?>) Mods.get(Mods.type("com.drehverschluss.tradescope.client.screen.Veil"), "PICTURES");
            for (java.util.Map.Entry<?, ?> one : pictures.entrySet()) {
                var pixels = ((net.minecraft.client.renderer.texture.DynamicTexture) MC.getTextureManager().getTexture((ResourceLocation) one.getValue())).getPixels();
                int seen = 0, violet = 0;
                for (int pixel : pixels.getPixelsRGBA()) if (pixel >>> 24 > 0) {
                    seen++;
                    if ((pixel >> 16 & 255) > (pixel & 255) && (pixel & 255) > (pixel >> 8 & 255)) violet++;
                }
                s.check("violet and not empty: " + Mods.get(one.getKey(), "stack") + " " + seen + " of " + pixels.getWidth() * pixels.getHeight(), seen > pixels.getWidth() * pixels.getHeight() / 12 && violet == seen);
            }
            s.check("a picture for each item: " + pictures.size(), pictures.size() >= items.length - 1);
        });
    }

    /** Data nobody has a file for. */
    private static void rawData() {
        style("hudscope");
        trade(1, "farmer", FARMER);
        inventory(player -> {
            player.getInventory().clearContent();
            ItemStack sword = WantedTests.data(Items.IRON_SWORD, "{strange: {level: 7, owner: 'Alex'}, 'some.mod': {'a.level': 5}}");
            sword.set(DataComponents.REPAIR_COST, 3);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("Fork"));
            player.getInventory().setItem(9, sword);
            player.getInventory().setItem(10, WantedTests.data(Items.IRON_SWORD, "{strange: {level: 2, owner: 'Alex'}}"));
        });
        edit();
        openPage(9);
        at(AWAY);
        s.act("folded", () -> s.check("data without a file is folded away", ((List<?>) Mods.call(page(), "lines")).stream().noneMatch(line -> Mods.call(line, "row") instanceof MatchDraft.Row row && row.isRaw())));
        clickAt(line("...", 160), 0);
        hovered("the whole name", line("minecraft:custom_data > strange > level", 118), "custom_data > strange > level");
        clickAt(line("minecraft:custom_data > strange > level", 118), 0);
        see("only this one", ConditionClientTests::fitting, "[9]");
        s.act("written", () -> s.check("written: " + json(), json().contains("'minecraft:custom_data':{'strange':{'level':7}}")));
        at(AWAY);
        shot("match_raw");
        s.act("scrolled", () -> Mods.set(page(), page().getClass(), "scroll", (int) Mods.call(page(), "mostScroll")));
        shot("match_scrolled");
        // Something typed that is in no list.
        clickAt(line("minecraft:custom_data > strange > owner", 230), 0);
        s.act("type", () -> { type("Sam"); });
        s.act("enter", () -> key(GLFW.GLFW_KEY_ENTER));
        s.pause(2);
        s.act("typed", () -> s.check("a name of one's own: " + json(), json().contains("'owner':'Sam'")));
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        untouched("data without a file");
    }

    /** What an operator has hidden cannot be chosen any more, but it stays where it is ticked. */
    private static void hidden() {
        java.nio.file.Path file = com.drehverschluss.tradescope.platform.Services.PLATFORM.configFolder().resolve("tradescope/lists/enchantments.json");
        onServer("hide", player -> {
            try {
                java.nio.file.Files.createDirectories(file.getParent());
                java.nio.file.Files.writeString(file, "{\"minecraft:mending\": false, \"minecraft:flame\": false}");
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            com.drehverschluss.tradescope.wanted.PropertyFiles.apply(player.server);
        });
        trade(1, "farmer", "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread', 'price': 1 } ], 'buys': [ { 'match': 'minecraft:bow', 'with': { 'enchantments': 'mending' }, 'price': 1 } ] } } }");
        edit();
        clickAt(row(2), 0);
        clickAt(BUTTON, 0);
        clickAt(line("enchantments", 230), 0);
        s.act("hidden", () -> {
            List<String> ids = ((List<?>) Mods.call(open(), "options")).stream().map(option -> (String) Mods.call(option, "id")).toList();
            s.check("hidden: " + ids.size(), !ids.contains("minecraft:flame") && ids.contains("minecraft:power"));
            s.check("ticked, so it is still there", ids.contains("minecraft:mending"));
        });
        onServer("show", player -> { Files.deleteLists(); com.drehverschluss.tradescope.wanted.PropertyFiles.apply(player.server); });
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
    }

    private static void affixes() {
        for (String style : List.of("vanilla", "ashen", "hudscope")) {
            style(style);
            trade(1, "farmer", FARMER);
            inventory(player -> {
                player.getInventory().clearContent();
                String vampiric = "'apotheosis:melee/attribute/vampiric': 0.5", glacial = "'apotheosis:melee/attribute/glacial': 0.2";
                player.getInventory().setItem(9, with(player, with(player, new ItemStack(Items.DIAMOND_SWORD), "apotheosis:affixes", "{" + vampiric + ", " + glacial + "}"), "apotheosis:rarity", "'apotheosis:epic'"));
                player.getInventory().setItem(10, with(player, with(player, new ItemStack(Items.IRON_AXE), "apotheosis:affixes", "{" + glacial + "}"), "apotheosis:rarity", "'apotheosis:rare'"));
                player.getInventory().setItem(11, new ItemStack(Items.DIAMOND_SWORD));
            });
            edit();
            openPage(9);
            clickAt(GROUP, 0);
            clickAt(option("#tradescope:found/weapons", 0), 0);
            at(AWAY);
            shot("affix_page_" + style);
            clickAt(line("affixes", 230), 0);
            clickAt(option("vampiric", 0), 0);
            see("vampiric", ConditionClientTests::fitting, "[9]");
            clickAt(option("glacial", 0), 0);
            s.act("least", () -> s.check("both: " + json(), json().contains("'all':[")));
            at(() -> { int[] at = option("glacial", 0).get(); return new int[] {at[0] - 40, at[1]}; });
            s.act("top", () -> Mods.set(open(), open().getClass(), "scroll", 0));
            shot("affix_list_" + style);
        }
        s.act("names", () -> {
            List<?> options = (List<?>) Mods.call(open(), "options");
            TestMod.LOG.info("[INFO] {} affixes to choose from, for example {}", options.size(), options.stream().skip(4).limit(5).map(option -> ((Component) Mods.call(option, "name")).getString() + " " + Mods.call(option, "small") + " " + Mods.call(option, "hint")).toList());
            s.check("one entry for each ending", options.stream().map(option -> Mods.call(option, "id")).distinct().count() == options.size() && options.stream().noneMatch(option -> ((String) Mods.call(option, "id")).contains("/")));
        });
        s.act("escape", () -> key(GLFW.GLFW_KEY_ESCAPE));
        untouched("affixes");
    }

    /** The rows somebody sees without opening "more". */
    private static List<String> order() {
        return match().rows().stream().filter(row -> !row.isRaw()).map(MatchDraft.Row::where).toList();
    }

    private static void filter() {
        for (String style : List.of("vanilla", "ashen", "hudscope")) {
            style(style);
            trade(1, "farmer", FARMER);
            inventory(player -> {
                player.getInventory().clearContent();
                Item filter = Mods.item("ftbfiltersystem:smart_filter");
                ItemStack melee = with(player, new ItemStack(filter), "ftbfiltersystem:filter", "'ftbfiltersystem:item_tag(minecraft:swords)'");
                melee.set(DataComponents.CUSTOM_NAME, Component.literal("Melee"));
                player.getInventory().setItem(9, melee);
                player.getInventory().setItem(10, new ItemStack(filter));
                player.getInventory().setItem(11, new ItemStack(Items.DIAMOND_SWORD));
                player.getInventory().setItem(12, new ItemStack(Items.IRON_AXE));
            });
            edit();
            // As the example it moves into its own place.
            clickAt(() -> slot(9), 0);
            clickAt(row(4), 0);
            s.act("moved", () -> s.check("a filter as the example: " + json(), page() != null && match().sample().isEmpty() && json().contains("'match':'*'") && json().contains("'ftb_filter':{'filter':'ftbfiltersystem:item_tag(minecraft:swords)','name':'Melee'}")));
            see("what fits", ConditionClientTests::fitting, "[11]");
            at(AWAY);
            shot("filter_" + style);
            clickAt(() -> slot(10), 0);
            clickAt(line("ftb_filter", 253), 0);
            s.act("empty", () -> s.check("an empty filter is refused: " + json(), json().contains("minecraft:swords") && Mods.get(MC.screen, "notice") != null));
            hovered("content", line("ftb_filter", 118), "Item Tag minecraft:swords");
            shot("filter_hint_" + style);
            clickAt(line("ftb_filter", 253), 0);
            s.act("out", () -> s.check("taken out: " + json(), !match().rows().stream().filter(row -> row.where().equals("ftb_filter")).findFirst().orElseThrow().isOn()));
            // The usual way round: a picture, all items, the filter in its place.
            clickAt(() -> slot(11), 0);
            clickAt(SAMPLE, 0);
            s.act("empty", () -> s.check("an empty place for a filter comes last: " + order(), order().size() > 2 && order().getLast().equals("ftb_filter")));
            at(AWAY);
            shot("filter_empty_" + style);
            s.act("everything", () -> match().choose(match().groups().getLast()));
            clickAt(() -> slot(9), 0);
            clickAt(line("ftb_filter", 253), 0);
            s.act("by hand", () -> s.check("all items, the filter and the picture: " + json(), json().contains("'match':'*'") && json().contains("'name':'Melee'") && json().contains("'icon':{'item':'minecraft:diamond_sword'}") && fitting().equals("[11]")));
            s.act("not under the mouse", () -> s.check("it stays there while the page is open: " + order(), order().getLast().equals("ftb_filter")));
            clickAt(DONE, 0);
            clickAt(BUTTON, 0);
            s.act("opened again", () -> s.check("with a filter in it the place comes first: " + order(), order().getFirst().equals("ftb_filter")));
            at(AWAY);
            shot("filter_first_" + style);
            untouched("filter");
        }
    }

    // ---------------------------------------------------------------- at the merchant

    private static final Supplier<int[]> TRADE = () -> new int[] {229, 80}, NOWHERE = () -> new int[] {150, 118};

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    private static String onTable() {
        return table().given().stream().map(entry -> entry.count() + " " + entry.stack().getItem()).toList() + " " + table().plan().reason();
    }

    private static List<Integer> wantedOffers() {
        return IntStream.range(0, table().plan() == null ? 0 : ((TradeScreen) MC.screen).getMenu().getOffers().size()).filter(table()::isWanted).boxed().toList();
    }

    private static int shown() {
        return (int) Mods.call(MC.screen, "shownWanted");
    }

    static void merchant(Script script) {
        s = script;
        EditorClientTests.use(script);
        for (String style : List.of("ashen", "hudscope", "vanilla")) {
            style(style);
            trade(1, "farmer", SWORDS);
            onServer("survival", player -> player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL));
            inventory(ConditionClientTests::swords);
            s.act("rows", () -> s.same("offers with conditions", wantedOffers().size(), 2));
            at(NOWHERE);
            shot("wanted_" + style);
            at(() -> offer(wantedOffers().get(0)));
            s.act("hover", () -> s.same("the mouse on the row shows what fits", shown(), wantedOffers().get(0)));
            shot("wanted_hover_" + style);
        }
        // Nothing of it goes on the table by itself, whatever is missing.
        s.act("hold shift", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
        clickAt(() -> offer(IntStream.range(0, 9).filter(i -> !table().isWanted(i) && ((TradeScreen) MC.screen).getMenu().getOffers().get(i).getResult().is(Items.BREAD)).findFirst().orElseThrow()), 0);
        s.act("release", ClientInput::hold);
        s.act("no sword", () -> s.check("nothing with conditions by itself: " + onTable(), table().given().stream().noneMatch(entry -> entry.stack().is(net.minecraft.tags.ItemTags.SWORDS))));
        clickAt(() -> new int[] {263, 80}, 0);
        // Pinned, like the found items.
        clickAt(() -> offer(wantedOffers().get(0)), 0);
        at(NOWHERE);
        s.act("pinned", () -> s.check("a click keeps it in sight", shown() == wantedOffers().get(0) && table().isEmpty()));
        step(9);
        s.act("sold for this one", () -> s.same("the click means the row that is shown", onTable() + " " + table().plan().sold(), "[1 minecraft:diamond_sword] OK 7"));
        clickAt(() -> given(0), 0);
        clickAt(() -> offer(wantedOffers().get(0)), 0);
        at(NOWHERE);
        s.act("not pinned", () -> s.same("another click hides it", shown(), -1));
        // It fits both rows: the player decides.
        offerAll(9);
        s.act("choose", () -> s.check("both are possible: " + onTable(), table().isEmpty()));
        clickAt(() -> offer(wantedOffers().get(1)), 0);
        s.act("half a trade", () -> s.same("one of two pieces", onTable(), "[1 minecraft:diamond_sword] WHOLE_BUNDLES"));
        at(TRADE);
        shot("wanted_half");
        s.act("grey", () -> s.check("no trade with half of it", !((AbstractWidget) Mods.get(MC.screen, "trade")).active));
        step(12); // only fits the second one: it is nearly broken
        s.act("whole", () -> s.same("two different ones", onTable() + " " + table().plan().sold(), "[1 minecraft:diamond_sword, 1 minecraft:iron_sword] OK 9"));
        step(11); // only fits the first one
        s.act("three", () -> s.same("both at once", table().plan().sold().toString(), "16"));
        shot("wanted_table");
        // Two different swords belong to the row the trader has no money for: neither of them alone is what to take back.
        onServer("7 emeralds a day", player -> { ServerConfig.FUNDS_BY_LEVEL.set(List.of(7, 7, 7, 7, 7)); ServerConfig.FUNDS.set(ServerConfig.Extra.ON); });
        waitFor("funds", () -> table().funds() != null && table().plan().spare() > 0);
        s.act("take back", () -> s.check("both swords by the name of the group: " + FundsClientTests.hint(TRADE), FundsClientTests.hint(TRADE).contains("Take back 2x ") && !FundsClientTests.hint(TRADE).contains("Iron Sword") && !FundsClientTests.hint(TRADE).contains("Diamond Sword")));
        onServer("no funds", player -> { ServerConfig.FUNDS.set(ServerConfig.Extra.OFF); ServerConfig.FUNDS_BY_LEVEL.set(List.of(16, 24, 32, 48, 64)); });
        waitFor("no funds", () -> table().funds() == null);
        step(13);
        step(15);
        s.act("plain", () -> s.same("what does not fit stays", table().given().size(), 3));
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("after the trade");
        s.act("sold", () -> {
            s.same("money", server(player -> player.getInventory().countItem(Items.EMERALD)), 36);
            s.check("the right ones are gone", server(player -> player.getInventory().getItem(9).isEmpty() && player.getInventory().getItem(11).isEmpty() && player.getInventory().getItem(12).isEmpty() && player.getInventory().getItem(0).has(DataComponents.ENCHANTMENTS)));
        });
        s.act("stock", () -> s.same("one trade less", table().terms(wantedOffers().get(0)).stock(), 2L));
        s.step("close", () -> MC.screen.onClose(), () -> MC.screen == null);
    }
}
