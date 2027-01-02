package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.click;
import static com.drehverschluss.tradescope.test.ClientInput.move;
import static com.drehverschluss.tradescope.test.ClientInput.wheel;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.TradescopeSettings;
import com.drehverschluss.tradescope.client.config.Setting;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import org.lwjgl.glfw.GLFW;

/** The settings in a real client: every value of both files is there and can be changed, everything fits in both languages, and what waits for the next start says so. Leaves the world at the end. */
final class SettingsClientTests {
    private static Script s;
    private static Language usual;

    private SettingsClientTests() {}

    static void script(Script script) {
        s = script;
        everythingIsThere();
        fits();
        everyValue();
        clicks();
        typing();
        locks();
        restart();
    }

    /** On the server of somebody else: its settings are there to read and never change, not even with Defaults. The own ones are open. */
    static void onServer(Script script) {
        s = script;
        open();
        section("server.extras");
        String[] before = new String[1];
        s.act("closed", () -> {
            before[0] = state();
            s.same("why", reason("preset"), "This belongs to the server. Its owner changes it in tradescope-server.toml.");
            s.check("the value of the server can be read: " + control("preset").getMessage().getString(), List.of("Vanilla", "RPG").contains(control("preset").getMessage().getString()));
            s.check("nobody can press it", !control("preset").active && control("tradeRequests").active);
        });
        press(() -> control("preset"));
        press(() -> bottom(0));
        shot("settings_server");
        press(() -> bottom(2));
        s.act("as before", () -> s.same("nothing has changed", MC.screen + state(), "null" + before[0]));
    }

    // ---------------------------------------------------------------- helpers

    private static void open() {
        s.step("settings", () -> MC.setScreen(new TradescopeSettings(null)), () -> MC.screen instanceof TradescopeSettings);
        s.pause(3);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Setting<Object>> settings() {
        return (Map<String, Setting<Object>>) Mods.get(MC.screen, "settings");
    }

    private static List<?> sections() {
        return (List<?>) Mods.get(MC.screen, "sections");
    }

    private static void section(String name) {
        s.act("section " + name, () -> {
            for (int i = 0; i < sections().size(); i++) if (key(sections().get(i)).equals(name)) { Mods.call(MC.screen, "showSection", i); return; }
            throw new IllegalStateException("no section " + name);
        });
        s.pause(3);
    }

    /** "server.sales" */
    private static String key(Object section) {
        return last((Component) Mods.call(section, "group")) + "." + last((Component) Mods.call(section, "name"));
    }

    private static String last(Component text) {
        return ((net.minecraft.network.chat.contents.TranslatableContents) text.getContents()).getKey().replace("tradescope.config.", "");
    }

    private static Object row(String key) {
        Setting<?> wanted = settings().get(key);
        for (Object section : sections()) for (Object row : (List<?>) Mods.call(section, "rows")) if (Mods.call(row, "setting") == wanted) return row;
        throw new IllegalStateException("no row for " + key);
    }

    private static AbstractWidget control(String key) {
        return (AbstractWidget) Mods.get(row(key), "control");
    }

    private static void press(Supplier<AbstractWidget> which) {
        s.act("there", () -> { AbstractWidget widget = which.get(); move(widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0); });
        s.pause(2);
        s.act("click", () -> click(0));
        s.pause(3);
    }

    /** Defaults, Cancel, Done */
    private static AbstractWidget bottom(int which) {
        return (AbstractWidget) MC.screen.children().stream().filter(one -> one instanceof Button button && button.getY() > MC.screen.height / 2).skip(which).findFirst().orElseThrow();
    }

    private static void size(int width, int height) {
        s.act("size", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), width, height));
        s.pause(40);
    }

    private static void language(String language) {
        s.act("language", () -> {
            if (usual == null) usual = Language.getInstance();
            ResourceManager files = MC.getResourceManager();
            Language.inject(ClientLanguage.loadFrom(files, List.of("en_us", language), false));
        });
    }

    private static Map<String, ConfigValue<?>> values(ModConfigSpec... files) {
        Map<String, ConfigValue<?>> all = new LinkedHashMap<>();
        for (ModConfigSpec file : files) for (UnmodifiableConfig.Entry section : file.getValues().entrySet()) for (UnmodifiableConfig.Entry entry : ((UnmodifiableConfig) section.getRawValue()).entrySet()) all.put(entry.getKey(), (ConfigValue<?>) entry.getRawValue());
        return all;
    }

    private static String state() {
        Map<String, Object> now = new LinkedHashMap<>();
        values(ClientConfig.SPEC, ServerConfig.SPEC).forEach((key, value) -> now.put(key, value.getRaw()));
        return now.toString();
    }

    private static void see(String what, Supplier<Object> actual, Object expected) {
        s.act(what, () -> s.same(what, actual.get(), expected));
    }

    // ---------------------------------------------------------------- what is there

    private static void everythingIsThere() {
        open();
        s.act("every value", () -> {
            s.same("the values of both files and the rows", settings().keySet().stream().sorted().toList(), values(ClientConfig.SPEC, ServerConfig.SPEC).keySet().stream().sorted().toList());
            s.check("that are many: " + settings().size(), settings().size() >= 94);
            int rows = 0;
            for (Object section : sections()) for (Object row : (List<?>) Mods.call(section, "rows")) if (Mods.call(row, "setting") != null) rows++;
            s.same("every one of them once", rows, settings().size());
            s.same("the first section", key(sections().getFirst()), "you.style");
        });
    }

    /** No name and no explanation is cut, and every value a button can have fits on it. */
    private static void fits() {
        for (int[] size : new int[][] {{940, 480}, {640, 480}}) {
            size(size[0], size[1]);
            for (String language : new String[] {"en_us", "de_de"}) {
                language(language);
                open();
                s.act("every row", () -> {
                    List<String> cut = new ArrayList<>();
                    for (int i = 0; i < sections().size(); i++) {
                        Mods.call(MC.screen, "showSection", i);
                        Object area = Mods.get(MC.screen, "rowArea"), section = sections().get(i);
                        int width = (int) Mods.call(area, "rowWidth");
                        if (MC.font.width((Component) Mods.call(section, "name")) > 104) cut.add("section " + key(section));
                        for (Object row : (List<?>) Mods.call(section, "rows")) {
                            if (!(Mods.call(row, "setting") instanceof Setting<?> setting) || row.getClass().getSimpleName().equals("CardRow")) continue;
                            int room = (int) Mods.call(row, "textWidth", width);
                            for (Component text : List.of(setting.name(), setting.summary())) if (MC.font.width(text) > room) cut.add(text.getString() + " needs " + MC.font.width(text) + " of " + room);
                            if (Mods.get(row, "control") instanceof CycleButton<?> button) {
                                Object before = button.getValue();
                                for (Object value : (List<?>) Mods.call(Mods.get(button, "values"), "getSelectedList")) {
                                    Mods.call(button, "setValue", value);
                                    if (MC.font.width(button.getMessage()) > button.getWidth() - 6) cut.add(setting.name().getString() + ": " + button.getMessage().getString() + " needs " + MC.font.width(button.getMessage()));
                                }
                                Mods.call(button, "setValue", before);
                            }
                            for (Component text : List.of(setting.name(), setting.summary(), setting.details())) if (text.getString().startsWith("tradescope.")) cut.add("no text for " + text.getString());
                        }
                    }
                    s.same(language + " at " + MC.getWindow().getGuiScaledWidth() + " pixels: what is cut", cut, List.of());
                });
                for (String section : new String[] {"you.style", "server.extras", "server.sales"}) {
                    section(section);
                    s.act("nobody is there", () -> move(2, 2));
                    shot("settings_" + language + "_" + size[0] + "_" + section.replace('.', '_'));
                }
            }
        }
        size(940, 480);
        s.act("language", () -> Language.inject(usual));
    }

    // ---------------------------------------------------------------- changing something

    private static Object another(ConfigValue<?> value, Object shown) {
        return switch (shown) {
            case Boolean on -> !on;
            case Enum<?> one -> one.getDeclaringClass().getEnumConstants()[(one.ordinal() + 1) % one.getDeclaringClass().getEnumConstants().length];
            case Integer number -> value.getSpec().test(number + 1) ? number + 1 : number - 1;
            case Double number when value.getDefault() instanceof Integer -> value.getSpec().test((int) (number + 1)) ? number + 1 : number - 1;
            case Double number -> number + 0.5;
            case List<?> list when list.isEmpty() -> List.of(value.getPath().getLast().equals("usualCustomData") ? "some.key=1" : "minecraft:librarian");
            case List<?> list -> List.of(3, 5, 7, 9, 11);
            default -> value.getPath().getLast().equals("style") ? "tradescope:ashen" : "More shops through quests.";
        };
    }

    /** Each of them really ends up in its file, Cancel brings all of them back, and Defaults does for a section what it says. */
    private static void everyValue() {
        open();
        String[] before = new String[1];
        List<String> wrong = new ArrayList<>();
        s.act("change all", () -> {
            before[0] = state();
            values(ClientConfig.SPEC, ServerConfig.SPEC).forEach((key, value) -> {
                Object old = value.getRaw(), next = another(value, settings().get(key).value());
                settings().get(key).change(next);
                Object now = value.getRaw();
                boolean same = next instanceof Double number && now instanceof Integer whole ? whole == number.intValue() : now.equals(next);
                if (!same || now.equals(old)) wrong.add(key + ": " + old + ", asked for " + next + ", now " + now);
            });
            s.same("values that did not change", wrong, List.of());
        });
        s.pause(60);
        s.act("still there after a while", () -> s.check("nothing is as before", !state().equals(before[0])));
        press(() -> bottom(1));
        see("Cancel closes the settings", () -> MC.screen == null, true);
        s.act("and brings back everything", () -> s.same("all values", state(), before[0]));
        s.pause(60);
        s.act("also after a while", () -> s.same("all values later", state(), before[0]));
        open();
        section("you.shops");
        s.act("two of them", () -> { settings().get("shopPreview").change(false); settings().get("shopNameDistance").change(33.0); settings().get("tradeRequests").change(false); });
        press(() -> bottom(0));
        see("Defaults: this section", () -> ClientConfig.STALL_PREVIEW.get() + " " + ClientConfig.STALL_NAME_DISTANCE.get(), "true 10");
        see("and no other one", () -> ClientConfig.TRADE_REQUESTS.get(), false);
        press(() -> bottom(2));
        see("Done keeps it", () -> MC.screen == null && !ClientConfig.TRADE_REQUESTS.get(), true);
        open();
        s.act("escape", () -> { settings().get("tradeRequests").change(true); MC.screen.onClose(); });
        see("Escape is Cancel", () -> ClientConfig.TRADE_REQUESTS.get(), false);
        s.act("as before", () -> { ClientConfig.TRADE_REQUESTS.set(true); ClientConfig.SPEC.save(); });
        s.pause(40);
    }

    private static void clicks() {
        open();
        section("you.style");
        for (String style : new String[] {"ashen", "hudscope", "vanilla"}) {
            press(() -> ((List<?>) Mods.call(row("style"), "widgets")).stream().map(one -> (AbstractWidget) one).filter(one -> Mods.call(Mods.get(one, "card"), "value").equals("tradescope:" + style)).findFirst().orElseThrow());
            see("the card of " + style, () -> ClientConfig.STYLE.get(), "tradescope:" + style);
            s.act("nobody is there", () -> move(2, 2));
            shot("settings_style_" + style);
        }
        section("you.window");
        press(() -> control("showHotbar"));
        see("a switch", () -> ClientConfig.HOTBAR_SHOWN.get(), false);
        press(() -> control("showHotbar"));
        see("and back", () -> ClientConfig.HOTBAR_SHOWN.get(), true);
        section("you.shops");
        s.act("the end of a slider", () -> { AbstractWidget slider = control("shopNameDistance"); move(slider.getX() + slider.getWidth() - 2, slider.getY() + 9); });
        s.pause(2);
        s.act("click", () -> click(0));
        see("a slider", () -> ClientConfig.STALL_NAME_DISTANCE.get(), 64);
        s.act("the other end", () -> { AbstractWidget slider = control("shopNameDistance"); move(slider.getX() + 2, slider.getY() + 9); });
        s.pause(2);
        s.act("click", () -> click(0));
        see("0 is never", () -> ClientConfig.STALL_NAME_DISTANCE.get() + " " + control("shopNameDistance").getMessage().getString(), "0 Never");
        s.act("wheel", () -> wheel(-3));
        s.pause(2);
        see("the wheel only scrolls", () -> ClientConfig.STALL_NAME_DISTANCE.get(), 0);
        press(() -> bottom(1));
    }

    private static void text(String key, String text) {
        s.act("type " + text, () -> ((EditBox) control(key)).setValue(text));
        s.pause(2);
    }

    /** Also a field that is not in sight right now. */
    private static void focus(String key) {
        s.act("focus", () -> ((net.minecraft.client.gui.components.events.ContainerEventHandler) Mods.get(MC.screen, "rowArea")).setFocused(control(key)));
    }

    private static String problem(String key) {
        Object problem = Mods.get(row(key), "problem");
        return problem == null ? "none" : ((Component) problem).getString();
    }

    private static void typing() {
        open();
        s.act("the switch before them", () -> settings().get("dailyLimit").change(ServerConfig.Extra.ON));
        section("server.daily_limit");
        press(() -> control("buyPerDay"));
        text("buyPerDay", "2,5");
        see("a comma", () -> ServerConfig.BUY_PER_DAY.get() + " " + problem("buyPerDay"), "2.5 none");
        text("buyPerDay", "2,5x");
        see("no number", () -> ServerConfig.BUY_PER_DAY.get() + " " + problem("buyPerDay"), "4.0 Expected a number from 0.01 to 1000.");
        text("buyPerDay", "0");
        see("too low", () -> ServerConfig.BUY_PER_DAY.get(), 4.0);
        press(() -> control("villageRadius"));
        text("villageRadius", "300");
        see("a whole number", () -> ServerConfig.VILLAGE_RADIUS.get() + " " + ServerConfig.BUY_PER_DAY.get(), "300 4.0");
        section("server.own_shops");
        press(() -> control("shopPlaces"));
        text("shopPlaces", "1, 2, 3, 4, 5");
        see("a list of numbers", () -> ServerConfig.STALL_PLACES.get().toString(), "[1, 2, 3, 4, 5]");
        text("shopPlaces", "1, 2, 99");
        see("one that is too high", () -> ServerConfig.STALL_PLACES.get() + " " + problem("shopPlaces"), "[2, 4, 6, 8, 10] Expected whole numbers with commas, like 2, 4, 6, 8, 10.");
        focus("disabledSkins");
        text("disabledSkins", "tradescope:wither, tradescope:end");
        see("a list of names", () -> ServerConfig.DISABLED_SKINS.get().toString(), "[tradescope:wither, tradescope:end]");
        text("disabledSkins", "");
        see("an empty one", () -> ServerConfig.DISABLED_SKINS.get().toString(), "[]");
        section("server.windows");
        focus("rerollExcluded");
        text("rerollExcluded", "librarian");
        see("no id", () -> ServerConfig.REROLL_EXCLUDED.get() + " " + problem("rerollExcluded"), "[] \"librarian\" can't be used here.");
        press(() -> bottom(1));
        see("nothing of it stays", () -> ServerConfig.VILLAGE_RADIUS.get() + " " + ServerConfig.BUY_PER_DAY.get() + " " + ServerConfig.STALL_PLACES.get() + " " + ServerConfig.DAILY_LIMIT.get(), "128 4.0 [2, 4, 6, 8, 10] AUTOMATIC");
    }

    // ---------------------------------------------------------------- what cannot be changed

    private static String reason(String key) {
        Component reason = settings().get(key).lockReason();
        return reason == null ? "none" : reason.getString();
    }

    private static void locks() {
        open();
        see("off, so the numbers do nothing", () -> reason("buyPerDay"), "Has no effect while \"Daily limit\" is off.");
        see("automatic says what it is", () -> control("dailyLimit").getMessage().getString(), "Automatic: Off");
        s.act("on", () -> settings().get("dailyLimit").change(ServerConfig.Extra.ON));
        s.pause(20);
        see("on", () -> reason("buyPerDay") + " " + control("buyPerDay").active, "none true");
        s.act("as if the world was open to others", () -> Mods.set(MC.getSingleplayerServer(), net.minecraft.client.server.IntegratedServer.class, "publishedPort", 1));
        s.pause(20);
        see("the settings of the server are closed", () -> reason("dailyLimit") + " " + control("dailyLimit").active + " " + control("showHotbar").active, "Can't be changed while your world is open to LAN. false true");
        section("server.extras");
        s.act("nobody is there", () -> move(2, 2));
        shot("settings_locked");
        s.act("closed again", () -> Mods.set(MC.getSingleplayerServer(), net.minecraft.client.server.IntegratedServer.class, "publishedPort", -1));
        s.pause(20);
        press(() -> bottom(1));
    }

    private static String note(String key) {
        Object note = Mods.call(settings().get(key), "note");
        return note == null ? "none" : ((Component) note).getString();
    }

    /** See CurrencyFile: both only change when the world is opened again. */
    private static void restart() {
        open();
        section("server.extras");
        see("nothing waits", () -> note("preset") + " " + note("currency"), "none none");
        press(() -> bottom(2));
        see("no question without a reason", () -> MC.screen == null, true);
        open();
        section("server.extras");
        s.act("automatic money", () -> settings().get("currency").change(ServerConfig.Money.AUTOMATIC));
        press(() -> control("preset"));
        see("the preset waits, and with it the money", () -> note("preset") + " | " + note("currency"), "After a restart. Until then: Vanilla | After a restart. Until then: Emeralds");
        s.act("nobody is there", () -> move(2, 2));
        shot("settings_waits");
        see("until then nothing else changes", () -> control("dailyLimit").getMessage().getString() + " " + com.drehverschluss.tradescope.platform.Services.CONFIG.limitsTrades(), "Automatic: Off false");
        see("but the numbers can be chosen already", () -> reason("buyPerDay"), "none");
        press(() -> bottom(2));
        see("a question", () -> MC.screen instanceof ConfirmScreen, true);
        s.pause(30);
        shot("settings_question");
        press(() -> button("Later"));
        see("later", () -> MC.screen == null && MC.level != null && ServerConfig.PRESET.getRaw() == ServerConfig.Preset.RPG, true);
        open();
        press(() -> bottom(2));
        see("nobody is asked twice", () -> MC.screen == null, true);
        open();
        section("server.extras");
        press(() -> control("preset"));
        see("as before, so nothing waits", () -> note("preset"), "none");
        press(() -> bottom(2));
        see("and there is no question", () -> MC.screen == null, true);
        open();
        section("server.extras");
        press(() -> control("preset"));
        press(() -> bottom(2));
        s.pause(30);
        press(() -> button("Save and leave the world"));
        s.step("the title screen", 60_000, () -> {}, () -> MC.level == null && MC.screen instanceof TitleScreen);
        Screen[] title = new Screen[1];
        s.step("settings", () -> { title[0] = MC.screen; MC.setScreen(new TradescopeSettings(title[0])); }, () -> MC.screen instanceof TradescopeSettings);
        see("without a world nobody knows the server", () -> reason("preset") + " " + control("preset").getMessage().getString() + " " + ((EditBox) control("buyPerDay")).getValue() + "|", "Open a world to see and change it. - |");
        see("the own settings are open", () -> reason("showHotbar") + " " + control("showHotbar").active, "none true");
        section("server.sales");
        s.act("nobody is there", () -> move(2, 2));
        shot("settings_no_world");
        press(() -> bottom(0));
        press(() -> bottom(2));
        see("back where they were opened", () -> MC.screen == title[0], true);
    }

    private static AbstractWidget button(String name) {
        return (AbstractWidget) MC.screen.children().stream().filter(one -> one instanceof Button button && button.getMessage().getString().equals(name)).findFirst().orElseThrow();
    }
}
