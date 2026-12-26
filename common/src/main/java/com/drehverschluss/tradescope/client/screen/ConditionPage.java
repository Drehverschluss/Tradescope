package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.client.editor.MatchDraft.Filter;
import com.drehverschluss.tradescope.client.editor.MatchDraft.Group;
import com.drehverschluss.tradescope.client.editor.MatchDraft.Mark;
import com.drehverschluss.tradescope.client.editor.MatchDraft.Names;
import com.drehverschluss.tradescope.client.editor.MatchDraft.Numbers;
import com.drehverschluss.tradescope.client.editor.MatchDraft.Row;
import com.drehverschluss.tradescope.client.items.ItemTarget;
import com.drehverschluss.tradescope.client.screen.Dropdown.Choice;
import com.drehverschluss.tradescope.client.screen.Dropdown.Option;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.trade.WantedIcon;
import com.drehverschluss.tradescope.wanted.Property;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * "What does it have to have?": an example item, what it stands for, and a row for each of its properties. It lies in the place of the fields on the right of a window, all
 * places are relative to the window. The window hands on what the mouse and the keys do and draws the inventory.
 */
final class ConditionPage {
    static final int X = 110, Y = 31, WIDTH = 162, HEIGHT = 85;
    private static final int LEFT = X + 3, RIGHT = X + WIDTH - 4, SAMPLE_Y = Y + 1, GROUP_X = 176, GROUP_Y = Y + 3, LINE_Y = Y + 19, ROWS_Y = Y + 21, ROWS_HEIGHT = 51, ROW = 13, FILTER_ROW = 19;
    private static final int DONE_Y = Y + HEIGHT - 13, DONE_HEIGHT = 12, NAMES_WIDTH = 68, LIST_WIDTH = 116;
    private static final int PICKER_X = X + 2, PICKER_Y = Y + 20, PICKER_WIDTH = 106, PICKER_ROW = 19, PICKER_HEIGHT = 13 + 3 * PICKER_ROW + 3;
    private static final String ANY = "\u0000any", NONE = "\u0000none", MORE_TAGS = "\u0000tags";

    /** The rows of the list, with the two lines that are none: add something, and show the rest. */
    private record Line(@Nullable Row row, boolean adds, int y, int height) {}

    private final ItemWindow<?> window;
    private final java.util.function.Supplier<Style> style;
    final MatchDraft draft;
    /** After every change. */
    private final Runnable changed;
    private final Runnable done;
    @Nullable
    private Dropdown open;
    /** The small window for the picture of the row. */
    private boolean picker;
    private boolean showsRaw, dragging;
    private int scroll;
    /** Open while a number is typed in. */
    @Nullable
    private SearchBox number;
    private Row numberRow;
    private boolean numberEnd;

    ConditionPage(ItemWindow<?> window, java.util.function.Supplier<Style> style, MatchDraft draft, Runnable changed, Runnable done) {
        this.window = window;
        this.style = style;
        this.draft = draft;
        this.changed = changed;
        this.done = done;
        showsRaw = draft.rows().stream().anyMatch(row -> row.isRaw() && row.isOn());
    }

    // ---------------------------------------------------------------- the inventory

    /** What was looked at last and whether it fits: with many mods it takes too long to ask in every frame. */
    private List<ItemStack> looked = List.of();
    private boolean[] fits = {};
    private Object lookedFor;

    int fitting(List<ItemStack> inventory) {
        if (lookedFor != draft.wanted() || !ItemStack.listMatches(looked, inventory)) {
            lookedFor = draft.wanted();
            looked = inventory.stream().map(ItemStack::copy).toList();
            fits = new boolean[looked.size()];
            for (int i = 0; i < fits.length; i++) fits[i] = draft.fits(looked.get(i));
        }
        int count = 0;
        for (boolean one : fits) if (one) count++;
        return count;
    }

    boolean fits(int slot) {
        return slot < fits.length && fits[slot];
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    private void change(Runnable change) {
        change.run();
        changed.run();
        window.play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    // ---------------------------------------------------------------- the list

    private List<Line> lines() {
        List<Line> lines = new ArrayList<>();
        int y = 0;
        long raw = draft.rows().stream().filter(Row::isRaw).count();
        for (Row row : draft.rows()) {
            if (row.isRaw()) continue;
            int height = row.asked instanceof Filter ? FILTER_ROW : ROW;
            lines.add(new Line(row, false, y, height));
            y += height;
        }
        if (!draft.addable().isEmpty()) {
            lines.add(new Line(null, true, y, ROW));
            y += ROW;
        }
        if (raw > 0) {
            lines.add(new Line(null, false, y, ROW));
            y += ROW;
        }
        if (showsRaw) for (Row row : draft.rows()) if (row.isRaw()) {
            lines.add(new Line(row, false, y, ROW));
            y += ROW;
        }
        return lines;
    }

    private int mostScroll() {
        List<Line> lines = lines();
        return lines.isEmpty() ? 0 : Math.max(0, lines.getLast().y + lines.getLast().height - 2 - ROWS_HEIGHT);
    }

    /** Right edge of everything in a row. */
    private int end() {
        return mostScroll() > 0 ? RIGHT - 6 : RIGHT;
    }

    private int top(Line line) {
        return ROWS_Y + line.y - scroll;
    }

    @Nullable
    private Line lineAt(double x, double y) {
        if (!ItemWindow.inside(x, y, X + 1, ROWS_Y, end() - X, ROWS_HEIGHT)) return null;
        return lines().stream().filter(line -> y >= top(line) && y < top(line) + line.height).findFirst().orElse(null);
    }

    /** Where the two numbers of a row stand: left edge of each and how wide the number itself is. */
    private record Places(int first, int second, int width) {
        /** 0: first minus, 1: first number, 2: first plus, 3 to 5: the same for the second one, -1: none of them. */
        int at(double x) {
            for (int i = 0; i < 2; i++) {
                int left = i == 0 ? first : second;
                if (left < 0 || x < left || x >= left + 2 * FieldParts.SMALL + width) continue;
                return i * 3 + (x < left + FieldParts.SMALL ? 0 : x < left + FieldParts.SMALL + width ? 1 : 2);
            }
            return -1;
        }
    }

    private Places places(Row row, Numbers numbers) {
        boolean one = isOpen(row, numbers);
        int width = Math.clamp(Math.max(font().width(shown(row, numbers.from)), one ? 0 : font().width(shown(row, numbers.to))) + 4, 11, one ? 34 : 22), all = 2 * FieldParts.SMALL + width;
        return one ? new Places(end() - all, -1, width) : new Places(end() - 2 * all - 7, end() - all, width);
    }

    /** Only the lower end counts. */
    private static boolean isOpen(Row row, Numbers numbers) {
        return numbers.to == null && row.property.isDurability();
    }

    private static String shown(Row row, @Nullable Double number) {
        return number == null ? text("editor.match.open").getString() : MatchDraft.text(number) + (row.property.isDurability() ? " %" : "");
    }

    // ---------------------------------------------------------------- choosing

    private Choice groups() {
        return new Choice() {
            @Override
            public List<Option> options() {
                List<Option> options = new ArrayList<>();
                for (Group group : draft.groups()) options.add(new Option(group.match(), group.name(), "", List.of(), false));
                if (!draft.tags().isEmpty()) options.add(new Option(MORE_TAGS, text("editor.match.more_tags")));
                return options;
            }

            @Override
            public boolean isOn(String id) {
                return draft.chosen().match().equals(id);
            }

            @Override
            public void click(String id) {
                if (id.equals(MORE_TAGS)) open = new Dropdown(tags(), style, GROUP_X, GROUP_Y, RIGHT - GROUP_X, WIDTH - 6);
                else choose(draft.groups(), id);
            }
        };
    }

    private Choice tags() {
        return new Choice() {
            @Override
            public List<Option> options() {
                return draft.tags().stream().map(tag -> new Option(tag.match(), tag.name(), "", List.of(muted(text("editor.match.items", tag.size()))), false)).toList();
            }

            @Override
            public boolean isOn(String id) {
                return draft.chosen().match().equals(id);
            }

            @Override
            public void click(String id) {
                choose(draft.tags(), id);
            }
        };
    }

    private void choose(List<Group> groups, String id) {
        groups.stream().filter(group -> group.match().equals(id)).findFirst().ifPresent(group -> change(() -> draft.choose(group)));
    }

    private Choice properties() {
        return new Choice() {
            @Override
            public List<Option> options() {
                return draft.addable().stream().sorted(java.util.Comparator.comparing(Property::order).thenComparing(property -> property.title().getString())).map(property -> new Option(property.key(), property.title(), "", property.hint() == null ? List.of() : List.of(muted(Component.translatable(property.hint()))), false)).toList();
            }

            @Override
            public boolean isOn(String id) {
                return false;
            }

            @Override
            public void click(String id) {
                draft.addable().stream().filter(property -> property.key().equals(id)).findFirst().ifPresent(property -> change(() -> draft.add(property)));
            }
        };
    }

    /** Everything a property can be: "any" and "none" first, then what the example has, then the rest. */
    private Choice names(Row row, Names names) {
        Property property = row.property;
        Map<String, Double> onItem = draft.onItem(property);
        Map<String, List<String>> entries = property.entries();
        Set<String> hidden = draft.properties().hidden().getOrDefault(property.key(), Set.of());
        // Asked for once: with hundreds of entries nobody wants to do that in every frame. What is ticked later is in it already.
        List<Option> all = new ArrayList<>();
        if (names.several) {
            all.add(new Option(ANY, text("wanted.any"), "", List.of(muted(text("editor.match.any.hint"))), false));
            all.add(new Option(NONE, text("wanted.none"), "", List.of(muted(text("editor.match.none.hint"))), false));
        }
        Set<String> ids = new HashSet<>(entries.keySet());
        ids.removeIf(id -> hidden.contains(id) && !names.chosen.containsKey(id) && !onItem.containsKey(id));
        ids.addAll(names.chosen.keySet());
        ids.addAll(onItem.keySet());
        Set<String> there = property.isRaw() ? new HashSet<>(names.chosen.keySet()) : onItem.keySet();
        String mark = text("editor.match.on_item").getString();
        ids.stream().map(id -> {
            List<String> meant = entries.getOrDefault(id, List.of(id));
            List<Component> hint = !property.shortNames() ? List.of() : meant.stream().limit(8).<Component>map(one -> muted(Component.literal(one))).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
            if (meant.size() > 8) hint.add(muted(text("hint.and_more", meant.size() - 8)));
            return new Option(id, property.nameOf(meant.getFirst()), there.contains(id) ? mark : "", hint, there.contains(id));
        }).sorted(java.util.Comparator.comparing((Option option) -> !option.first()).thenComparing(option -> option.name().getString().toLowerCase(java.util.Locale.ROOT)).thenComparing(Option::id)).forEach(all::add);
        return new Choice() {
            @Override
            public List<Option> options() {
                return all;
            }

            @Override
            public boolean ticks() {
                return true;
            }

            @Override
            public boolean isOn(String id) {
                return row.isOn() && (id.equals(NONE) ? names.none : id.equals(ANY) ? !names.none && names.chosen.isEmpty() : !names.none && names.chosen.containsKey(id));
            }

            @Override
            public void click(String id) {
                change(() -> {
                    if (!row.isOn() && !names.none && !id.equals(ANY) && !id.equals(NONE)) { // filled in from the example, but nobody has chosen it yet
                        names.chosen.clear();
                        names.min = 1;
                    }
                    if (id.equals(ANY) || id.equals(NONE)) {
                        names.none = id.equals(NONE);
                        names.chosen.clear();
                        names.min = 1;
                    } else names.toggle(id, onItem.get(id));
                    draft.changed(row);
                });
                if (property.known().isEmpty() && all.stream().noneMatch(option -> option.id().equals(id))) all.add(new Option(id, Component.literal(id)));
            }

            @Nullable
            @Override
            public String number(String id) {
                if (!names.numbers || !names.chosen.containsKey(id)) return null;
                Double number = names.number(id);
                return number != null ? MatchDraft.text(number) : names.chosen.get(id) == null ? "1" : names.chosen.get(id).getAsString();
            }

            @Override
            public void step(String id, int by) {
                Double number = names.number(id);
                double now = number == null ? 1 : number, step = now == Math.rint(now) ? 1 : 0.1;
                if (by != 0) change(() -> { names.setNumber(id, Math.max(0, Math.round((now + by * step) * 100) / 100.0)); draft.changed(row); });
            }

            @Override
            public int least() {
                return names.several && !names.none ? Math.max(1, Math.min(names.min, names.mostMin())) : 0;
            }

            @Override
            public void stepLeast(int by) {
                if (by != 0) change(() -> { names.min = Math.clamp(least() + by, 1, names.mostMin()); draft.changed(row); });
            }

            @Override
            public boolean takesAnything() {
                return property.known().isEmpty();
            }
        };
    }

    /** What stands in the closed list. */
    private static String shown(Property property, Names names) {
        if (names.none) return text("wanted.none").getString();
        if (names.chosen.isEmpty()) return names.min <= 1 ? text("wanted.any").getString() : text("wanted.some", names.min).getString();
        if (names.chosen.size() > 1) return names.several && names.min < names.chosen.size() ? text("editor.match.some_of", names.min, names.chosen.size()).getString() : text("editor.match.chosen", names.chosen.size()).getString();
        String id = names.chosen.keySet().iterator().next();
        Double number = names.numbers ? names.number(id) : null;
        return nameOf(property, id).replace("[", "").replace("]", "") + (number != null && number > 1 ? " " + MatchDraft.text(number) + "+" : "");
    }

    private static String nameOf(Property property, String id) {
        return property.nameOf(property.entries().getOrDefault(id, List.of(id)).getFirst()).getString();
    }

    // ---------------------------------------------------------------- items

    List<ItemTarget> targets(int left, int top) {
        if (open != null || number != null) return List.of();
        if (picker) return List.of(new ItemTarget(left + PICKER_X, top + PICKER_Y, PICKER_WIDTH, PICKER_HEIGHT, true, (stack, amount) -> change(() -> draft.setPicture(stack))));
        List<ItemTarget> targets = new ArrayList<>(List.of(new ItemTarget(left + LEFT, top + SAMPLE_Y, 18, 18, !draft.sample().isEmpty(), (stack, amount) -> sample(stack))));
        for (Line line : lines()) if (line.row != null && line.row.asked instanceof Filter filter && top(line) >= ROWS_Y - 1 && top(line) + 18 <= ROWS_Y + ROWS_HEIGHT + 1) {
            targets.add(new ItemTarget(left + end() - 18, top + top(line), 18, 18, !filter.text.isEmpty(), (stack, amount) -> filter(stack)));
        }
        return targets;
    }

    /** Also for a click with Shift in the inventory. */
    void sample(ItemStack stack) {
        if (com.drehverschluss.tradescope.wanted.FtbFilter.isFilter(stack) && !isFine(stack)) return;
        change(() -> draft.setSample(stack));
        scroll = Math.min(scroll, mostScroll());
    }

    private void filter(ItemStack stack) {
        if (!com.drehverschluss.tradescope.wanted.FtbFilter.isFilter(stack)) refuse(text("editor.match.not_a_filter"));
        else if (isFine(stack)) change(() -> draft.setFilter(stack));
    }

    private boolean isFine(ItemStack filter) {
        Component why = draft.filterProblem(com.drehverschluss.tradescope.wanted.FtbFilter.textOf(filter));
        if (why != null) refuse(why);
        return why == null;
    }

    private void refuse(Component why) {
        window.showNotice(why);
        window.play(SoundEvents.VILLAGER_NO);
    }

    // ---------------------------------------------------------------- mouse and keys

    /** False if the click was for something else in the window. */
    boolean click(double x, double y, int button) {
        if (number != null && number.isMouseOver(x, y)) {
            number.onClick(x, y);
            return true;
        }
        closeNumber(true);
        if (open != null) {
            Dropdown before = open;
            boolean stays = before.click(x, y, net.minecraft.client.gui.screens.Screen.hasShiftDown());
            if (!stays && open == before) open = null;
            if (stays || before.contains(x, y) || before.isOnAnchor(x, y)) return true;
        }
        if (picker) {
            int row = (int) Math.floor((y - PICKER_Y - 13) / PICKER_ROW);
            boolean inside = ItemWindow.inside(x, y, PICKER_X, PICKER_Y, PICKER_WIDTH, PICKER_HEIGHT);
            if (inside && row >= 0 && row < 3) {
                WantedIcon.Style chosen = WantedIcon.Style.values()[row];
                change(() -> draft.setStyle(draft.wanted() != null && chosen == draft.wanted().usualStyle() && draft.icon(chosen).pictures().size() != 1 ? null : chosen));
            }
            if (!inside && (y >= Y + HEIGHT || y < 0 || x < 0 || x >= ItemWindow.WIDTH)) return false; // an item for it is still in the inventory, or in a list beside the window
            picker = inside && row < 0;
            if (inside || ItemWindow.inside(x, y, LEFT, SAMPLE_Y, 18, 18)) return true;
        }
        if (!ItemWindow.inside(x, y, X, Y - 1, WIDTH, HEIGHT + 1)) return false;
        if (button != 0) return true;
        if (ItemWindow.inside(x, y, LEFT, SAMPLE_Y, 18, 18)) picker = true;
        else if (ItemWindow.inside(x, y, GROUP_X, GROUP_Y, RIGHT - GROUP_X, 12)) open = new Dropdown(groups(), style, GROUP_X, GROUP_Y, RIGHT - GROUP_X, LIST_WIDTH);
        else if (ItemWindow.inside(x, y, LEFT, DONE_Y, RIGHT - LEFT, DONE_HEIGHT)) {
            if (draft.problem() != null) refuse(draft.problem());
            else {
                window.play(SoundEvents.UI_BUTTON_CLICK.value());
                done.run();
            }
        } else if (mostScroll() > 0 && x >= RIGHT - 5 && y >= ROWS_Y && y < ROWS_Y + ROWS_HEIGHT) {
            dragging = true;
            drag(y);
        } else if (lineAt(x, y) instanceof Line line) click(line, x);
        return true;
    }

    private void click(Line line, double x) {
        Row row = line.row;
        if (row == null) {
            if (line.adds) open = new Dropdown(properties(), style, LEFT, top(line), RIGHT - LEFT, LIST_WIDTH);
            else {
                showsRaw = !showsRaw;
                window.play(SoundEvents.UI_BUTTON_CLICK.value());
            }
            return;
        }
        switch (row.asked) {
            case Numbers numbers when places(row, numbers).at(x) >= 0 -> {
                int place = places(row, numbers).at(x);
                if (place % 3 == 1) openNumber(line, numbers, place > 2);
                else step(row, numbers, place > 2, place % 3 == 0 ? -1 : 1);
            }
            case Names names when x >= end() - NAMES_WIDTH -> open = new Dropdown(names(row, names), style, end() - NAMES_WIDTH, top(line), NAMES_WIDTH, LIST_WIDTH);
            case Mark mark when x >= end() - NAMES_WIDTH -> change(() -> { mark.there = !mark.there; draft.changed(row); });
            case Filter filter when !filter.text.isEmpty() && x >= end() - 18 -> change(() -> draft.clearFilter(row));
            case Filter filter when filter.text.isEmpty() -> refuse(text("editor.match.no_filter"));
            default -> change(() -> draft.toggle(row));
        }
    }

    void drag(double y) {
        if (open != null) open.drag(y);
        if (dragging) scroll = (int) Math.clamp(Math.round((y - ROWS_Y - 6) / (ROWS_HEIGHT - 12) * mostScroll()), 0, mostScroll());
    }

    void release() {
        dragging = false;
        if (open != null) open.release();
    }

    /** False if there is nothing to scroll or to change here. */
    boolean wheel(double x, double y, int by) {
        if (open != null) {
            open.wheel(x, y, by, net.minecraft.client.gui.screens.Screen.hasShiftDown());
            return true;
        }
        if (picker || !ItemWindow.inside(x, y, X, Y - 1, WIDTH, HEIGHT + 1)) return false;
        if (number == null && lineAt(x, y) instanceof Line line && line.row != null && line.row.asked instanceof Numbers numbers && places(line.row, numbers).at(x) >= 0) step(line.row, numbers, places(line.row, numbers).at(x) > 2, by);
        else {
            closeNumber(true);
            scroll = Math.clamp(scroll - by * ROW, 0, mostScroll());
        }
        return true;
    }

    private void step(Row row, Numbers numbers, boolean end, int by) {
        double step = numbers.step() * by * (net.minecraft.client.gui.screens.Screen.hasShiftDown() ? 10 : 1);
        change(() -> {
            if (!end) set(row, numbers, false, numbers.from + step);
            else if (numbers.to == null) numbers.to = numbers.from; // out of "no end" there is only this way
            else set(row, numbers, true, numbers.to + step < numbers.from ? null : (Double) (numbers.to + step));
            draft.changed(row);
        });
    }

    /** The upper one never gets below the lower one. */
    private static void set(Row row, Numbers numbers, boolean end, @Nullable Double value) {
        Double fine = value == null ? null : (Double) Math.clamp(Math.round(value * 100) / 100.0, 0, row.property.isDurability() ? 100 : 1_000_000);
        if (end) numbers.to = fine == null ? null : (Double) Math.max(numbers.from, fine);
        else {
            numbers.from = fine == null ? 0 : fine;
            if (numbers.to != null) numbers.to = Math.max(numbers.from, numbers.to);
        }
    }

    private void openNumber(Line line, Numbers numbers, boolean end) {
        Places places = places(line.row, numbers);
        numberRow = line.row;
        numberEnd = end;
        number = new SearchBox(font(), (end ? places.second : places.first) + FieldParts.SMALL, top(line), places.width, FieldParts.SMALL, null);
        number.style = style;
        number.setMaxLength(7);
        number.setFilter(typed -> typed.matches("[\\d.,]*"));
        Double now = end ? numbers.to : (Double) numbers.from;
        number.setValue(now == null ? "" : MatchDraft.text(now));
        number.moveCursorToEnd(false);
        number.setHighlightPos(0);
        number.setFocused(true);
    }

    private void closeNumber(boolean use) {
        if (number == null) return;
        String typed = number.getValue().replace(',', '.');
        number = null;
        if (!use || !(numberRow.asked instanceof Numbers numbers)) return;
        Double now = numberEnd ? numbers.to : (Double) numbers.from;
        if (typed.equals(now == null ? "" : MatchDraft.text(now)) || !typed.isEmpty() && !typed.matches("\\d+(\\.\\d*)?|\\.\\d+")) return;
        Row row = numberRow;
        change(() -> {
            set(row, numbers, numberEnd, typed.isEmpty() ? null : (Double) Double.parseDouble(typed));
            draft.changed(row);
        });
    }

    /** Whatever lies over the page goes away, for example because an item is on its way. */
    void closeOpen() {
        closeNumber(true);
        open = null;
    }

    boolean isWriting() {
        return number != null || open != null && open.isWriting();
    }

    /** False if the key is for the window: with nothing open, Escape leaves the page. */
    boolean key(int keyCode, int scanCode, int modifiers) {
        boolean escape = keyCode == GLFW.GLFW_KEY_ESCAPE;
        if (open != null) {
            if (escape) open = null;
            else open.key(keyCode, scanCode, modifiers);
            return true;
        }
        if (number != null) {
            if (escape) closeNumber(false);
            else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_TAB) closeNumber(true);
            else number.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (!picker || !escape) return false;
        picker = false;
        return true;
    }

    boolean type(char letter, int modifiers) {
        if (open != null) open.type(letter, modifiers);
        else if (number != null) number.charTyped(letter, modifiers);
        else return false;
        return true;
    }

    // ---------------------------------------------------------------- drawing

    void draw(GuiGraphics graphics, int mouseX, int mouseY) {
        Style style = this.style.get();
        boolean covered = open != null && open.contains(mouseX, mouseY) || picker && ItemWindow.inside(mouseX, mouseY, PICKER_X, PICKER_Y, PICKER_WIDTH, PICKER_HEIGHT);
        int x = covered ? ItemWindow.HIDDEN : mouseX, y = covered ? ItemWindow.HIDDEN : mouseY;
        ItemWindow.slots(graphics, style, StyleSprite.SLOT_LIST, LEFT, SAMPLE_Y, 1, 1);
        WantedIcon shown = shownPicture();
        if (shown.now().isEmpty()) EditorList.plus(graphics, style, LEFT, SAMPLE_Y);
        else window.icon(graphics, shown, 1, LEFT + 1, SAMPLE_Y + 1);
        if (picker) ItemWindow.frame(graphics, style, LEFT + 1, SAMPLE_Y + 1);
        else if (ItemWindow.inside(x, y, LEFT, SAMPLE_Y, 18, 18)) ItemWindow.highlight(graphics, LEFT + 1, SAMPLE_Y + 1);
        String fitsFor = window.fit(text("editor.match.for"), LEFT + 21, GROUP_Y + 2, GROUP_X - LEFT - 24);
        graphics.drawString(font(), fitsFor, LEFT + 21, GROUP_Y + 2, style.color(StyleColor.FIELD_MUTED));
        FieldParts.closed(graphics, style, window.fit(draft.chosen().name(), GROUP_X + 3, GROUP_Y + 2, FieldParts.room(RIGHT - GROUP_X)), GROUP_X, GROUP_Y, RIGHT - GROUP_X, ItemWindow.inside(x, y, GROUP_X, GROUP_Y, RIGHT - GROUP_X, 12), true);
        graphics.fill(LEFT, LINE_Y, RIGHT, LINE_Y + 1, style.color(StyleColor.LINE_DARK));
        scroll = Math.clamp(scroll, 0, mostScroll());
        graphics.enableScissor(window.left + X + 1, window.top + ROWS_Y, window.left + X + WIDTH - 1, window.top + ROWS_Y + ROWS_HEIGHT);
        Line hovered = lineAt(x, y);
        for (Line line : lines()) if (top(line) + line.height > ROWS_Y && top(line) < ROWS_Y + ROWS_HEIGHT) draw(graphics, style, line, line.equals(hovered), x);
        if (number != null) number.render(graphics, x, y, 0);
        graphics.disableScissor();
        FieldParts.scroller(graphics, style, RIGHT - 4, ROWS_Y, ROWS_HEIGHT, scroll, mostScroll());
        FieldParts.button(graphics, style, text("editor.match.done").getString(), LEFT, DONE_Y, RIGHT - LEFT, DONE_HEIGHT, ItemWindow.inside(x, y, LEFT, DONE_Y, RIGHT - LEFT, DONE_HEIGHT), draft.problem() == null);
    }

    /** With items that change nobody would see which one the conditions come from. */
    private WantedIcon shownPicture() {
        if (!draft.hasPicture()) return new WantedIcon(WantedIcon.Style.FIXED, List.of());
        return draft.style() == WantedIcon.Style.CYCLING && !draft.sample().isEmpty() ? new WantedIcon(WantedIcon.Style.FIXED, List.of(draft.sample())) : draft.icon(draft.style());
    }

    private void draw(GuiGraphics graphics, Style style, Line line, boolean hovered, int mouseX) {
        int y = top(line), textY = y + 2;
        Row row = line.row;
        if (row == null) {
            Component label = line.adds ? text("editor.match.add") : text(showsRaw ? "editor.match.less" : "editor.match.more", draft.rows().stream().filter(Row::isRaw).count());
            graphics.drawString(font(), window.fit(label, LEFT + 12, textY, end() - LEFT - 12), LEFT + 12, textY, style.color(hovered ? StyleColor.FIELD_TEXT : StyleColor.FIELD_MUTED));
            return;
        }
        if (row.asked instanceof Filter) textY = (y += 3) + 2;
        FieldParts.check(graphics, style, LEFT, y + 1, row.isOn(), hovered && mouseX < end() - NAMES_WIDTH);
        int color = style.color(row.isOn() ? StyleColor.FIELD_TEXT : StyleColor.FIELD_MUTED), right = end() - NAMES_WIDTH;
        switch (row.asked) {
            case Numbers numbers -> {
                Places places = places(row, numbers);
                right = places.first;
                String from = text("editor.match.from").getString();
                if (places.second < 0 && font().width(row.title()) + font().width(from) + LEFT + 18 <= right) {
                    right -= font().width(from) + 3;
                    graphics.drawString(font(), from, right, textY, style.color(StyleColor.FIELD_MUTED));
                }
                int at = hovered ? places.at(mouseX) : -1;
                for (int i = 0; i < (places.second < 0 ? 1 : 2); i++) {
                    int left = i == 0 ? places.first : places.second;
                    FieldParts.small(graphics, style, StyleSprite.ICON_MINUS, left, y, at == i * 3);
                    FieldParts.small(graphics, style, StyleSprite.ICON_PLUS, left + FieldParts.SMALL + places.width, y, at == i * 3 + 2);
                    if (number == null || numberRow != row || numberEnd != (i == 1)) number(graphics, shown(row, i == 0 ? (Double) numbers.from : numbers.to), left + FieldParts.SMALL + places.width / 2, textY, places.width, color);
                }
                if (places.second >= 0) graphics.fill(places.second - 5, y + 5, places.second - 2, y + 6, color);
            }
            case Names names -> FieldParts.closed(graphics, style, window.fit(Component.literal(shown(row.property, names)), right + 3, textY, FieldParts.room(NAMES_WIDTH)), right, y, NAMES_WIDTH, hovered && mouseX >= right, row.isOn());
            case Mark mark -> graphics.drawString(font(), text(mark.there ? "wanted.yes" : "wanted.no"), right + 3, textY, color);
            case Filter filter -> {
                graphics.blitSprite(style.sprite(StyleSprite.TEXT_FIELD), right, y - 1, NAMES_WIDTH - 18, 14); // higher than the picture of a search
                Component name = filter.text.isEmpty() ? text("editor.match.empty_filter") : filter.name == null ? text("wanted.filter") : Component.literal(filter.name);
                graphics.drawString(font(), window.fit(name, right + 3, textY, NAMES_WIDTH - 24), right + 3, textY, style.color(filter.text.isEmpty() ? StyleColor.SEARCH_HINT : StyleColor.SEARCH_TEXT));
                ItemWindow.slots(graphics, style, StyleSprite.SLOT_LIST, end() - 18, y - 3, 1, 1);
                if (filter.text.isEmpty()) EditorList.plus(graphics, style, end() - 18, y - 3);
                else window.item(graphics, draft.filterItem(), 1, null, end() - 17, y - 2);
            }
            case MatchDraft.Other other -> {
                String same = text("editor.match.as_written").getString();
                if (TinyFont.canWrite(same)) TinyFont.draw(graphics, same, right + 3, textY + 1, color);
            }
        }
        graphics.drawString(font(), window.fit(row.title(), LEFT + 12, textY, right - LEFT - 14), LEFT + 12, textY, color);
    }

    private static void number(GuiGraphics graphics, String text, int middle, int y, int width, int color) {
        if (font().width(text) <= width) graphics.drawString(font(), text, middle - font().width(text) / 2, y, color);
        else if (TinyFont.canWrite(text)) TinyFont.draw(graphics, text, middle - TinyFont.width(text) / 2, y + 1, color);
    }

    /** Lists and the choice of the picture, in front of everything else in the window. */
    void drawOpen(GuiGraphics graphics, int mouseX, int mouseY) {
        if (open != null) open.draw(graphics, mouseX, mouseY, window.left, window.top);
        if (!picker) return;
        Style style = this.style.get();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.blitSprite(style.sprite(StyleSprite.DROPDOWN), PICKER_X, PICKER_Y, PICKER_WIDTH, PICKER_HEIGHT);
        graphics.drawString(font(), text("editor.match.picture"), PICKER_X + 4, PICKER_Y + 3, style.color(StyleColor.FIELD_MUTED));
        for (WantedIcon.Style one : WantedIcon.Style.values()) {
            int y = PICKER_Y + 13 + one.ordinal() * PICKER_ROW;
            boolean hovered = ItemWindow.inside(mouseX, mouseY, PICKER_X, y, PICKER_WIDTH, PICKER_ROW);
            if (one == draft.style() || hovered) graphics.fill(PICKER_X + 2, y, PICKER_X + PICKER_WIDTH - 2, y + 18, style.color(one == draft.style() ? StyleColor.FIELD_CHOSEN : StyleColor.FIELD_ROW));
            ItemWindow.slots(graphics, style, StyleSprite.SLOT_LIST, PICKER_X + 2, y, 1, 1);
            window.icon(graphics, draft.icon(one), 1, PICKER_X + 3, y + 1);
            graphics.drawString(font(), text("editor.match.picture." + one.key()), PICKER_X + 25, y + 5, style.color(StyleColor.FIELD_TEXT));
        }
        graphics.pose().popPose();
    }

    // ---------------------------------------------------------------- hints

    /** The example, for its own tooltip. Null if something else is under the mouse. */
    @Nullable
    ItemWindow.ShownItem itemAt(int x, int y) {
        if (open != null || picker || !ItemWindow.inside(x, y, LEFT, SAMPLE_Y, 18, 18)) return null; // its tooltip would cover what has just been opened
        ItemStack stack = shownPicture().now();
        return stack.isEmpty() ? null : new ItemWindow.ShownItem(stack, window.margin + LEFT + 1, window.margin + SAMPLE_Y + 1);
    }

    boolean covers(int x, int y) {
        return open != null && open.contains(x, y) || picker && ItemWindow.inside(x, y, PICKER_X, PICKER_Y, PICKER_WIDTH, PICKER_HEIGHT);
    }

    @Nullable
    List<Component> hint(int x, int y) {
        if (open != null) return open.contains(x, y) ? open.hint(x, y) : null; // nothing may cover the list
        if (picker && covers(x, y)) {
            int row = (int) Math.floor((y - PICKER_Y - 13) / (double) PICKER_ROW);
            return row < 0 || row > 2 ? List.of(text("editor.match.picture.hint"), muted(text("editor.match.picture.put"))) : List.of(text("editor.match.picture." + WantedIcon.Style.values()[row].key()), muted(text("editor.match.picture." + WantedIcon.Style.values()[row].key() + ".hint")));
        }
        if (!ItemWindow.inside(x, y, X, Y - 1, WIDTH, HEIGHT + 1)) return null;
        if (picker) return List.of();
        if (ItemWindow.inside(x, y, LEFT, SAMPLE_Y, 18, 18)) return List.of(text("editor.match.sample"), muted(text("editor.match.sample.put")));
        if (y < LINE_Y) return x < GROUP_X ? List.of(text("editor.match.for.hint"), muted(text("editor.match.sample.click"))) : groupHint();
        if (ItemWindow.inside(x, y, LEFT, DONE_Y, RIGHT - LEFT, DONE_HEIGHT)) return draft.problem() == null ? null : List.of(bad(draft.problem()));
        Line line = lineAt(x, y);
        if (line == null) return null;
        if (line.row == null) return List.of(line.adds ? text("editor.match.add.hint") : text("editor.match.more.hint"));
        return hint(line.row, x);
    }

    private List<Component> groupHint() {
        Group group = draft.chosen();
        List<Component> lines = new ArrayList<>(List.of(group.name()));
        if (group.match().startsWith("#")) lines.add(muted(Component.literal(group.match())));
        if (group.size() != 1) lines.add(muted(text(group.size() == 0 ? "editor.match.items.all" : "editor.match.items", group.size())));
        return lines;
    }

    private List<Component> hint(Row row, int x) {
        if (row.asked instanceof Numbers numbers && x >= places(row, numbers).first) return isOpen(row, numbers) ? List.of(muted(text("editor.hint.steps"))) : List.of(muted(text("editor.hint.steps")), muted(text("editor.match.open.hint")));
        List<Component> lines = new ArrayList<>(List.of(row.title()));
        if (row.property.hint() != null) lines.add(muted(Component.translatable(row.property.hint())));
        if (row.isRaw()) lines.add(muted(Component.literal(row.where())));
        switch (row.asked) {
            case Numbers numbers -> {
            }
            case Names names -> {
                if (x >= end() - NAMES_WIDTH && !names.none) names.chosen.keySet().stream().limit(8).forEach(id -> lines.add(Component.literal("- " + nameOf(row.property, id) + (names.numbers && names.number(id) != null ? " " + MatchDraft.text(names.number(id)) + "+" : ""))));
                if (names.chosen.size() > 8) lines.add(muted(text("hint.and_more", names.chosen.size() - 8)));
            }
            case Filter filter -> {
                if (filter.text.isEmpty()) break;
                List<Component> says = draft.filterLines(filter.text);
                says.stream().limit(12).forEach(lines::add);
                if (says.size() > 12) lines.add(muted(text("hint.and_more", says.size() - 12)));
                if (x >= end() - 18) lines.add(muted(text("editor.match.filter.remove")));
            }
            case MatchDraft.Other other -> lines.add(muted(Component.literal(other.json.toString())));
            case Mark mark -> {}
        }
        if (!row.isOn()) lines.add(muted(text("editor.match.off")));
        return lines;
    }
}
