package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.EditorClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.wanted.Rarities;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.npc.VillagerProfession;
import org.lwjgl.glfw.GLFW;

/** In English and in German no text is wider than its button, and a message above the window is never wider than the smallest screen. */
final class TextFitTests {
    private static Script s;

    private TextFitTests() {}

    static void script(Script script) {
        s = script;
        Language[] before = new Language[1];
        s.act("small", () -> { before[0] = Language.getInstance(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(20);
        for (String style : List.of("vanilla", "ashen", "hudscope")) for (String language : List.of("en_us", "de_de")) {
            style(style);
            trade(1, "farmer", FARMER);
            edit();
            s.act("language", () -> Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)));
            s.act("questions", () -> questions(style + " " + language));
            s.act("names", () -> names(style + " " + language));
            s.act("messages", () -> messages(style + " " + language));
            s.act("a long message", () -> Mods.call(MC.screen, "showNotice", everybody(true), net.minecraft.ChatFormatting.GREEN));
            at(AWAY);
            shot("fit_message_long_" + style + "_" + language);
            s.act("the second line", () -> Mods.set(MC.screen, com.drehverschluss.tradescope.client.screen.ItemWindow.class, "noticeTicks", 70));
            shot("fit_message_second_" + style + "_" + language);
            s.act("a short message", () -> Mods.call(MC.screen, "showNotice", everybody(false), net.minecraft.ChatFormatting.GREEN));
            shot("fit_message_" + style + "_" + language);
            s.act("the name again", () -> { Mods.set(MC.screen, com.drehverschluss.tradescope.client.screen.ItemWindow.class, "notice", null); name(true); });
            shot("fit_name_" + style + "_" + language);
            s.act("usual language", () -> { Mods.call(Mods.get(MC.screen, "page"), "closeOpen"); Language.inject(before[0]); });
        }
        s.act("large", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480));
        s.pause(20);
        s.act("a wide screen", () -> {
            Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", "de_de"), false));
            Mods.call(MC.screen, "showNotice", everybody(true), net.minecraft.ChatFormatting.GREEN);
        });
        shot("fit_message_wide");
        s.act("high", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 560));
        s.pause(20);
        s.act("room for two lines", () -> {
            Component message = Component.translatable("tradescope.mystery.window.refuse.kind", about("tradescope.mystery.window.refuse.kind"), Component.translatable("tradescope.mystery.kind.weapon"));
            Mods.call(MC.screen, "showNotice", message, net.minecraft.ChatFormatting.RED);
            List<FormattedCharSequence> lines = (List<FormattedCharSequence>) Mods.call(MC.screen, "noticeLines", Mods.get(MC.screen, "notice"));
            s.check("two lines, none wider than the window: " + lines.stream().map(line -> MC.font.width(line)).toList(), lines.size() == 2 && lines.stream().allMatch(line -> MC.font.width(line) <= (int) Mods.get(MC.screen, "imageWidth")) && !isCut(lines, message));
        });
        shot("fit_message_two_lines");
        s.act("usual language", () -> Language.inject(before[0]));
        style("vanilla");
        s.act("brackets", () -> {
            Component rarity = Component.empty().append(Component.literal("Rarity ")).append(Component.translatable("tradescope.wanted.list", Component.translatableWithFallback("rarity.core.4", "[Epic]").withColor(0xAA00AA), Component.literal("[mine]")));
            Component plain = Rarities.withoutBrackets(rarity);
            s.check("only the rarity loses its brackets: " + plain.getString(), !plain.getString().contains("[E") && plain.getString().contains("Epic") && plain.getString().contains("[mine]"));
        });
    }

    private static Component everybody(boolean unclear) {
        Component news = Component.translatable("tradescope.editor.answer.everybody", 1);
        return unclear ? Component.empty().append(news).append("\n").append(Component.translatable("tradescope.editor.answer.unclear", 12)) : news;
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("tradescope.editor." + key, values);
    }

    // ---------------------------------------------------------------- questions

    private static void questions(String where) {
        EditorFile file = ((Draft) Mods.get(MC.screen, "draft")).file();
        int[] looked = new int[2];
        for (Kind kind : List.of(Kind.SAVED, Kind.RESTORED)) for (boolean roll : new boolean[] {true, false}) for (Optional<List<String>> others : List.of(Optional.<List<String>>empty(), Optional.of(List.of("2")))) {
            Result result = new Result(kind, Optional.of(text("answer.copied", "config/tradescope/traders/minecraft_farmer.json")), Optional.empty(), roll, others);
            look(where, looked, () -> Mods.call(MC.screen, "receive", result));
        }
        Runnable nothing = () -> {};
        for (List<String> pools : List.of(List.<String>of(), List.of("2"), List.of("1", "2", "3", "4", "5"))) look(where, looked, () -> Mods.call(MC.screen, "askEverybody", text("answer.saved"), new Result(Kind.SAVED, Optional.empty(), Optional.empty(), true, Optional.of(pools)), nothing));
        look(where, looked, () -> Mods.call(MC.screen, "receive", new Result(Kind.CHANGED, Optional.empty(), Optional.of(file), false)));
        look(where, looked, () -> Mods.call(MC.screen, "receive", new Result(Kind.BROKEN, Optional.empty(), Optional.empty(), false)));
        for (String why : List.of("not_creative", "operators_only", "not_supported", "other_trader", "no_draft", "nothing_left", "too_large", "failed", "not_everybody", "no_template", "name")) look(where, looked, () -> Mods.call(MC.screen, "receive", Result.refused(text("answer." + why))));
        look(where, looked, () -> Mods.call(MC.screen, "askRestore"));
        look(where, looked, () -> { Mods.set(MC.screen, MC.screen.getClass(), "selected", null); Mods.call(MC.screen, "delete"); });
        look(where, looked, () -> { pool().entries(false).getFirst().setPrice(pool().entries(false).getFirst().price() + 1); Mods.call(MC.screen, "leave"); });
        look(where, looked, () -> { pool().entries(false).getFirst().setPrice(null); Mods.call(MC.screen, "leave"); });
        // Every merchant there is, also those with long names.
        for (VillagerProfession profession : Traders.professions()) {
            var id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
            Component name = Component.translatable("entity.minecraft.villager." + (id.getNamespace().equals("minecraft") ? "" : id.getNamespace() + ".") + id.getPath());
            String plural = "tradescope.plural." + id.toLanguageKey();
            Component all = Language.getInstance().has(plural) ? text("roll.all", Component.translatable(plural)) : text("roll.all.kind", name);
            look(where, looked, () -> dialogs().add(dialog(text("answer.saved"), text("roll.this", name), all, text("later"))));
        }
        s.check(where + ": " + looked[0] + " questions with " + looked[1] + " buttons", looked[0] >= 40);
    }

    @SuppressWarnings("unchecked")
    private static ArrayDeque<Object> dialogs() {
        return (ArrayDeque<Object>) Mods.get(MC.screen, "dialogs");
    }

    private static Object dialog(Component text, Component... labels) {
        String type = "com.drehverschluss.tradescope.client.screen.EditorDialog";
        Object choices = java.lang.reflect.Array.newInstance(Mods.type(type + "$Choice"), labels.length);
        for (int i = 0; i < labels.length; i++) java.lang.reflect.Array.set(choices, i, Mods.create(type + "$Choice", labels[i], (Runnable) () -> {}));
        return Mods.create(type, text, choices);
    }

    /** Asks something and measures it. */
    private static void look(String where, int[] looked, Runnable ask) {
        dialogs().clear();
        ask.run();
        s.check(where + ": there is a question", !dialogs().isEmpty());
        Supplier<?> style = () -> com.drehverschluss.tradescope.client.style.Styles.forEditor();
        for (Object dialog : dialogs()) {
            Mods.call(dialog, "layout", MC.font, MC.screen.width, MC.screen.height, style);
            looked[0]++;
            int x = (int) Mods.get(dialog, "x"), y = (int) Mods.get(dialog, "y"), width = (int) Mods.get(dialog, "width"), height = (int) Mods.get(dialog, "height");
            String text = ((Component) Mods.get(dialog, "text")).getString();
            if (x < 0 || y < 0 || x + width > MC.screen.width || y + height > MC.screen.height) s.check(where + ": not on the screen: " + text, false);
            for (FormattedCharSequence line : (List<FormattedCharSequence>) Mods.get(dialog, "lines")) if (MC.font.width(line) > width - 18) s.check(where + ": a line is too wide: " + text, false);
            for (Object one : (List<?>) Mods.call(dialog, "buttons")) {
                AbstractWidget button = (AbstractWidget) one;
                looked[1]++;
                String label = button.getMessage().getString() + ((boolean) Mods.get(button, "danger") ? " (3)" : "");
                if (MC.font.width(label) > button.getWidth() - 6) s.check(where + ": \"" + label + "\" needs " + MC.font.width(label) + " of " + button.getWidth(), false);
                if (button.getX() < x || button.getX() + button.getWidth() > x + width || button.getY() + button.getHeight() > y + height) s.check(where + ": \"" + label + "\" is not in the frame", false);
            }
        }
        dialogs().clear();
    }

    // ---------------------------------------------------------------- the question for a name

    private static Object name(boolean asked) {
        if (Mods.get(MC.screen, "page") == null) {
            Mods.set(MC.screen, MC.screen.getClass(), "selected", pool().entries(true).getFirst());
            Mods.call(MC.screen, "openPage");
        }
        Object page = Mods.get(MC.screen, "page");
        MatchDraft draft = (MatchDraft) Mods.get(page, "draft");
        if (!draft.canKeep()) draft.use(com.google.gson.JsonParser.parseString("{\"minecraft:rarity\": \"common\", \"enchantments\": \"none\"}").getAsJsonObject());
        Mods.call(Mods.call(page, "templates"), "doMore");
        Object box = Mods.get(page, "naming");
        ((net.minecraft.client.gui.components.EditBox) Mods.get(box, "field")).setValue("Gute Beute");
        Mods.set(box, box.getClass(), "asked", asked);
        return box;
    }

    private static void names(String where) {
        for (boolean asked : new boolean[] {false, true}) {
            Object box = name(asked);
            int inner = (int) Mods.get(box, "width") - 16;
            for (int i = 0; i < 2; i++) {
                String label = (String) Mods.call(box, "label", i);
                int width = (int) Mods.call(box, "buttonWidth", i);
                s.check(where + ": \"" + label + "\" needs " + MC.font.width(label) + " of " + width, MC.font.width(label) <= width - 6);
            }
            s.same(where + ": both buttons fill the row", (int) Mods.call(box, "buttonWidth", 0) + (int) Mods.call(box, "buttonWidth", 1) + 4, inner);
        }
        s.check(where + ": the question has room", MC.font.split(text("name.taken"), 146).size() <= 2);
        Mods.call(Mods.get(MC.screen, "page"), "closeOpen");
    }

    // ---------------------------------------------------------------- messages above the window

    @SuppressWarnings("unchecked")
    /** Some messages name an item, and that can be a long one. */
    private static Object about(String key) {
        return key.contains(".window.refuse.") || key.contains(".hint.g") ? new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE).getHoverName() : "12";
    }

    private static boolean isCut(List<FormattedCharSequence> lines, Component message) {
        StringBuilder last = new StringBuilder();
        lines.getLast().accept((index, style, letter) -> { last.appendCodePoint(letter); return true; });
        return last.toString().endsWith("...") && !message.getString().endsWith("...");
    }

    /** What stands above any window right now, null if all of it can be read. Every picture of every test asks this. */
    @SuppressWarnings("unchecked")
    static String cutNotice(com.drehverschluss.tradescope.client.screen.ItemWindow<?> window) {
        if (!(Mods.get(window, "notice") instanceof Component notice)) return null;
        List<FormattedCharSequence> lines = (List<FormattedCharSequence>) Mods.call(window, "noticeLines", notice);
        return isCut(lines, notice) || lines.size() > 2 || lines.stream().anyMatch(line -> MC.font.width(line) > window.width - 8) ? notice.getString() : null;
    }

    private static void messages(String where) {
        int looked = 0, two = 0;
        List<String> cut = new java.util.ArrayList<>();
        Stream<Component> plain = java.util.stream.Stream.of("tradescope.editor.answer.", "tradescope.editor.notice.", "tradescope.editor.match.", "tradescope.hint.gone", "tradescope.shop.answer.", "tradescope.shop.window.notice.", "tradescope.shop.match.", "tradescope.shop.wish.", "tradescope.mystery.window.refuse.", "tradescope.mystery.window.plus", "tradescope.mystery.window.odds.typed", "tradescope.mystery.window.odds.all.notice",
                "tradescope.mystery.window.table.wrong", "tradescope.mystery.window.too_large", "tradescope.box.", "tradescope.hint.gem", "tradescope.skin.window.no_pictures")
            .flatMap(start -> ((com.drehverschluss.tradescope.mixin.client.ClientLanguageAccessor) Language.getInstance()).tradescope$texts().keySet().stream().filter(key -> key.startsWith(start) && !key.endsWith(".hint")).sorted()).map(key -> Component.translatable(key, about(key), key.endsWith("refuse.kind") ? Component.translatable("tradescope.mystery.kind.tool") : "12", "12"));
        for (Component message : Stream.concat(Stream.of(everybody(true), everybody(false)), plain).toList()) {
            Mods.call(MC.screen, "showNotice", message, net.minecraft.ChatFormatting.GREEN);
            List<FormattedCharSequence> lines = (List<FormattedCharSequence>) Mods.call(MC.screen, "noticeLines", Mods.get(MC.screen, "notice"));
            looked++;
            if (lines.size() > 1) two++;
            if (lines.size() > 2 || lines.stream().anyMatch(line -> MC.font.width(line) > MC.screen.width - 8)) s.check(where + ": too wide: " + message.getString(), false);
            if (isCut(lines, message)) cut.add(message.getString());
        }
        int top = (int) Mods.get(MC.screen, "topPos");
        s.check(where + ": " + looked + " messages, " + two + " in two lines, room above the window " + top + ", cut " + cut, top >= 10 && cut.isEmpty());
        Mods.set(MC.screen, com.drehverschluss.tradescope.client.screen.ItemWindow.class, "notice", null);
    }
}
