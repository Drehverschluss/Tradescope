package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * An open list to choose from: with a search as soon as it is long, a scroll bar, one or several ticks, a number behind each of them, and "at least so many" below. It lies over
 * everything else, places are relative to the window. For every window of Tradescope.
 */
final class Dropdown {
    private static final int CROSS = 11, LINE = 12, SHOWN = 5, SEARCH = 14, FOOTER = 16, PADDING = 3, SEARCH_FROM = 8, DEPTH = 380, STEPPER = 40;
    /** A cross the mouse is not near. */
    private static final int FAINT = 0x59000000;

    /**
     * @param id     never seen
     * @param small  in tiny letters behind the name, empty for nothing
     * @param hint   more about it, for the mouse
     * @param first  stands above all others
     * @param aside  can be chosen, but not together with the others: gray
     * @param more   no option but the way to more of them: below a line at the end, whatever somebody searches
     */
    record Option(String id, Component name, String small, List<Component> hint, boolean first, boolean aside, boolean more) {
        Option(String id, Component name, String small, List<Component> hint, boolean first) {
            this(id, name, small, hint, first, false, false);
        }

        Option(String id, Component name) {
            this(id, name, "", List.of(), false);
        }
    }

    /** What the list is about. Everything is asked again in every frame. */
    interface Choice {
        List<Option> options();

        boolean isOn(String id);

        void click(String id);

        /** Is there a box for a tick before every option? Without one a click closes the list. */
        default boolean ticks() {
            return false;
        }

        /** The number behind an option that is on, null for none. */
        @Nullable
        default String number(String id) {
            return null;
        }

        default void step(String id, int by) {}

        /** "At least" so many of them, 0 for no such line. */
        default int least() {
            return 0;
        }

        default void stepLeast(int by) {}

        /** Has this option a cross to throw it away? */
        default boolean canRemove(String id) {
            return false;
        }

        default void remove(String id) {}

        /** Is the second click the question? Otherwise {@link #remove} asks in its own way, and the list closes. */
        default boolean asksInList() {
            return true;
        }

        /** Why this option cannot be chosen yet, in tiny letters behind it. Empty if it can. */
        default String lock(String id) {
            return "";
        }

        /** Somebody wants one that is locked. */
        default void refused(String id) {}

        /** Beside {@link #more}, empty for nothing. */
        default String count() {
            return "";
        }

        /** One more thing to do, below a line at the end. Null for nothing. */
        @Nullable
        default Component more() {
            return null;
        }

        default boolean canDoMore() {
            return true;
        }

        default void doMore() {}

        /** Why it cannot be done, or what it does. */
        default List<Component> moreHint() {
            return List.of();
        }

        /** Is there an item before every name? The rows are higher then. */
        default boolean hasPictures() {
            return false;
        }

        default ItemStack picture(String id) {
            return ItemStack.EMPTY;
        }

        /** So many rows are seen at once. */
        default int rows() {
            return SHOWN;
        }

        /** Stands there if there is no option. */
        default Component nothing() {
            return text("editor.match.nothing");
        }

        /** Something typed that is in no list, false if only what is there can be chosen. */
        default boolean takesAnything() {
            return false;
        }
    }

    private final Choice choice;
    private final Supplier<Style> style;
    private final int anchorX, anchorY, anchorWidth;
    private final int width;
    /** Height of a row. */
    private final int line;
    private int x, y, scroll;
    @Nullable
    private SearchBox search;
    private boolean scrolling;
    /** The cross of this one was clicked once. */
    @Nullable
    private String removing;

    /** @param x the closed list it belongs to, it opens below it or above it */
    Dropdown(Choice choice, Supplier<Style> style, int x, int y, int anchorWidth, int width) {
        this.choice = choice;
        this.style = style;
        anchorX = x;
        anchorY = y;
        this.anchorWidth = anchorWidth;
        this.width = width;
        line = choice.hasPictures() ? 18 : LINE;
        if (choice.options().size() < SEARCH_FROM && !choice.takesAnything()) return;
        search = new SearchBox(font(), 0, 0, width - 2 * PADDING, LINE, null);
        search.style = style;
        search.hintWhileFocused = true;
        search.setMaxLength(64);
        search.setFocused(true);
    }

    /** The same list again with other options, whatever was typed. */
    Dropdown with(Choice other) {
        return new Dropdown(other, style, anchorX, anchorY, anchorWidth, width);
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    private String typed() {
        return search == null ? "" : search.getValue().trim();
    }

    /** What the search leaves over: the first ones, then all others by their names. Two with the same name have the end of their own names behind them. */
    private List<Option> options() {
        String wanted = typed().toLowerCase(Locale.ROOT);
        List<Option> all = new ArrayList<>(choice.options());
        Map<String, Integer> names = new HashMap<>();
        all.forEach(option -> names.merge(option.name.getString(), 1, Integer::sum));
        all.replaceAll(option -> names.get(option.name.getString()) > 1 && option.small.isEmpty() ? new Option(option.id, option.name, option.id.substring(option.id.lastIndexOf(':') + 1).replace('_', ' '), option.hint, option.first, option.aside, option.more) : option);
        all.removeIf(option -> !option.more && !(option.name.getString() + " " + option.id).toLowerCase(Locale.ROOT).contains(wanted));
        if (choice.takesAnything() && !wanted.isEmpty() && all.stream().noneMatch(option -> option.id.equals(typed()))) all.addFirst(new Option(typed(), Component.literal("\"" + typed() + "\"")));
        return all;
    }

    private int rowsTop() {
        return y + PADDING + (search == null ? 0 : SEARCH);
    }

    private int shown() {
        return Math.min(choice.rows(), Math.max(1, choice.options().size() + (choice.takesAnything() ? 1 : 0)));
    }

    private int height() {
        return 2 * PADDING + (search == null ? 0 : SEARCH) + shown() * line + (choice.least() > 0 || choice.more() != null ? FOOTER : 0);
    }

    private int mostScroll(int options) {
        return Math.max(0, options - shown());
    }

    /** @param bottom the lower edge of the screen, relative to the window, @param top the upper one */
    private void place(int top, int bottom, int right) {
        x = Math.min(anchorX + anchorWidth - width, right - width);
        x = Math.max(x, 2);
        y = anchorY + LINE;
        if (y + height() > bottom) y = Math.max(top, anchorY - height() >= top ? anchorY - height() : bottom - height());
    }

    boolean contains(double mouseX, double mouseY) {
        return ItemWindow.inside(mouseX, mouseY, x, y, width, height());
    }

    int top() {
        return y;
    }

    int bottom() {
        return y + height();
    }

    /** Is the mouse on a row that can be thrown away? */
    boolean hasCross(double mouseX, double mouseY) {
        return at(mouseX, mouseY) instanceof Option option && choice.canRemove(option.id);
    }

    boolean isOnAnchor(double mouseX, double mouseY) {
        return ItemWindow.inside(mouseX, mouseY, anchorX, anchorY, anchorWidth, LINE);
    }

    @Nullable
    private Option at(double mouseX, double mouseY) {
        int row = (int) Math.floor((mouseY - rowsTop()) / line);
        if (row < 0 || row >= shown() || mouseX < x + 1 || mouseX >= x + width - 7) return null;
        List<Option> options = options();
        int index = row + Math.clamp(scroll, 0, mostScroll(options.size()));
        return index < options.size() ? options.get(index) : null;
    }

    // ---------------------------------------------------------------- mouse and keys

    /** False: the list closes. */
    boolean click(double mouseX, double mouseY, boolean large) {
        if (!contains(mouseX, mouseY)) return false;
        if (search != null && mouseY < rowsTop()) return true;
        List<Option> options = options();
        if (mouseX >= x + width - 7 && mouseY < rowsTop() + shown() * line) {
            scrolling = mostScroll(options.size()) > 0;
            drag(mouseY);
            return true;
        }
        int footer = rowsTop() + shown() * line + 2;
        if (choice.least() > 0 && mouseY >= footer) {
            if (mouseX >= x + width - STEPPER) choice.stepLeast(mouseX < x + width - STEPPER + FieldParts.SMALL + 4 ? -1 : mouseX >= x + width - FieldParts.SMALL - 6 ? 1 : 0);
            return true;
        }
        if (choice.more() != null && mouseY >= footer) {
            if (!choice.canDoMore()) return true;
            choice.doMore();
            return false;
        }
        Option option = at(mouseX, mouseY);
        if (option == null) return true;
        if (choice.canRemove(option.id) && (option.id.equals(removing) || mouseX >= end() - CROSS)) {
            if (!choice.asksInList()) {
                choice.remove(option.id);
                return false;
            }
            if (option.id.equals(removing)) choice.remove(option.id);
            removing = option.id.equals(removing) ? null : option.id;
            return true;
        }
        if (!choice.lock(option.id).isEmpty()) {
            choice.refused(option.id);
            return true;
        }
        int right = x + width - 9;
        if (choice.ticks() && choice.isOn(option.id) && choice.number(option.id) != null && mouseX >= right - STEPPER) {
            choice.step(option.id, (mouseX < right - STEPPER + FieldParts.SMALL + 4 ? -1 : mouseX >= right - FieldParts.SMALL - 4 ? 1 : 0) * (large ? 10 : 1));
            return true;
        }
        int place = options.indexOf(option) - scroll;
        choice.click(option.id);
        if (!choice.ticks()) return false;
        // Others may have moved, but not the one under the mouse.
        List<Option> now = options();
        for (int i = 0; i < now.size(); i++) if (now.get(i).id.equals(option.id)) scroll = Math.clamp(i - place, 0, mostScroll(now.size()));
        return true;
    }

    /** Right edge of the options. */
    private int end() {
        return x + width - (mostScroll(options().size()) > 0 ? 9 : 4);
    }

    private boolean isOnMore(double mouseX, double mouseY) {
        return choice.more() != null && contains(mouseX, mouseY) && mouseY >= rowsTop() + shown() * line + 2;
    }

    void drag(double mouseY) {
        if (!scrolling) return;
        int most = mostScroll(options().size());
        scroll = Math.clamp(Math.round((mouseY - rowsTop() - 5) / (shown() * line - 10) * most), 0, most);
    }

    void release() {
        scrolling = false;
    }

    void wheel(double mouseX, double mouseY, int by, boolean large) {
        Option option = at(mouseX, mouseY);
        if (option != null && choice.ticks() && choice.isOn(option.id) && choice.number(option.id) != null && mouseX >= x + width - 9 - STEPPER) choice.step(option.id, large ? 10 * by : by);
        else scroll = Math.clamp(scroll - by, 0, mostScroll(options().size()));
    }

    boolean isWriting() {
        return search != null;
    }

    /** False: the list closes. */
    boolean key(int keyCode, int scanCode, int modifiers) {
        List<Option> options = options();
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && !typed().isEmpty() && !options.isEmpty()) {
            if (!choice.lock(options.getFirst().id).isEmpty()) {
                choice.refused(options.getFirst().id);
                return true;
            }
            choice.click(options.getFirst().id);
            search.setValue("");
            return choice.ticks();
        }
        if (search != null) search.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    void type(char letter, int modifiers) {
        if (search == null) return;
        search.charTyped(letter, modifiers);
        scroll = 0;
    }

    // ---------------------------------------------------------------- drawing

    void draw(GuiGraphics graphics, int mouseX, int mouseY, int left, int top) {
        place(4 - top, graphics.guiHeight() - top - 4, graphics.guiWidth() - left - 2);
        Style style = this.style.get();
        Font font = font();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, DEPTH);
        graphics.blitSprite(style.sprite(StyleSprite.DROPDOWN), x, y, width, height());
        if (search != null) {
            search.setPosition(x + PADDING, y + PADDING);
            search.render(graphics, mouseX, mouseY, 0);
        }
        List<Option> options = options();
        scroll = Math.clamp(scroll, 0, mostScroll(options.size()));
        Option hovered = at(mouseX, mouseY);
        if (hovered == null || !hovered.id.equals(removing)) removing = null;
        for (int row = 0; row < shown() && row + scroll < options.size(); row++) {
            Option option = options.get(row + scroll);
            int rowTop = rowsTop() + row * line, rowY = rowTop + (line - LINE) / 2, textX = x + (choice.ticks() ? 16 : 5), end = x + width - (mostScroll(options.size()) > 0 ? 9 : 4);
            boolean on = choice.isOn(option.id), goes = option.id.equals(removing), pointed = hovered != null && option.id.equals(hovered.id); // most lists make new options every time
            if (option.more && row + scroll > 0) graphics.fill(x + 3, rowTop, end - 1, rowTop + 1, style.color(StyleColor.FIELD_MUTED));
            if (on || pointed) graphics.fill(x + 2, rowTop, end, rowTop + line, style.color(on ? StyleColor.FIELD_CHOSEN : StyleColor.FIELD_ROW));
            if (choice.hasPictures()) {
                graphics.renderItem(choice.picture(option.id), textX - 2, rowTop + 1);
                textX += 17;
            }
            // Always there, or nobody knows that it can be done.
            if (choice.canRemove(option.id)) cross(graphics, end -= CROSS, rowY + 3, !pointed ? style.color(StyleColor.FIELD_TEXT) & 0xFFFFFF | FAINT : style.color(goes || mouseX >= end ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_TEXT));
            String lock = choice.lock(option.id);
            if (!lock.isEmpty()) {
                textX = x + 16;
                FieldParts.lock(graphics, style, x + 5, rowY + 1);
                if (TinyFont.canWrite(lock) && TinyFont.width(lock) < (end - textX) * 2 / 3) {
                    end -= TinyFont.width(lock) + 3;
                    TinyFont.draw(graphics, lock, end + 1, rowY + 4, style.color(StyleColor.MORE));
                }
            } else if (option.more) textX = x + 5;
            else if (choice.ticks()) FieldParts.check(graphics, style, x + 4, rowY + 1, on, pointed);
            String number = on && choice.ticks() ? choice.number(option.id) : null;
            if (number != null) {
                int right = x + width - 9;
                FieldParts.small(graphics, style, StyleSprite.ICON_MINUS, right - STEPPER, rowY, pointed && mouseX >= right - STEPPER && mouseX < right - STEPPER + FieldParts.SMALL);
                FieldParts.small(graphics, style, StyleSprite.ICON_PLUS, right - FieldParts.SMALL, rowY, pointed && mouseX >= right - FieldParts.SMALL);
                String from = text("editor.match.from").getString();
                end = right - STEPPER;
                boolean room = font.width(option.name.getString()) + font.width(from) + 6 <= end - textX;
                number(graphics, style, room ? number : number + "+", right - STEPPER / 2, rowY + 2);
                if (room) graphics.drawString(font, from, (end -= font.width(from) + 3) + 1, rowY + 2, style.color(StyleColor.FIELD_MUTED));
            } else if (lock.isEmpty() && !option.small.isEmpty() && TinyFont.canWrite(option.small) && TinyFont.width(option.small) < (end - textX) * 3 / 5) {
                end -= TinyFont.width(option.small) + 3;
                TinyFont.draw(graphics, option.small, end + 1, rowY + 4, style.color(option.first ? StyleColor.MORE : StyleColor.FIELD_MUTED));
            }
            String name = goes ? text("editor.match.template.delete").getString() : option.name.getString().replace("[", "").replace("]", "");
            if (font.width(name) > end - textX - 1) name = font.plainSubstrByWidth(name, end - textX - 1 - font.width("...")) + "...";
            graphics.drawString(font, name, textX, rowY + 2, style.color(goes ? StyleColor.FIELD_PROBLEM : lock.isEmpty() && (!option.aside || on) ? StyleColor.FIELD_TEXT : StyleColor.FIELD_MUTED));
        }
        if (options.isEmpty()) graphics.drawString(font, font.plainSubstrByWidth((typed().isEmpty() ? choice.nothing() : text("editor.match.nothing")).getString(), width - 10), x + 5, rowsTop() + 2, style.color(StyleColor.FIELD_MUTED));
        FieldParts.scroller(graphics, style, x + width - 7, rowsTop(), shown() * line, scroll, mostScroll(options.size()));
        if (choice.more() != null) {
            int footer = rowsTop() + shown() * line + 2;
            graphics.fill(x + 3, footer, x + width - 3, footer + 1, style.color(StyleColor.FIELD_MUTED));
            if (isOnMore(mouseX, mouseY) && choice.canDoMore()) graphics.fill(x + 2, footer + 2, x + width - 4, footer + 2 + LINE, style.color(StyleColor.FIELD_ROW));
            graphics.drawString(font, font.plainSubstrByWidth(choice.more().getString(), width - 10), x + 5, footer + 4, style.color(choice.canDoMore() ? StyleColor.FIELD_TEXT : StyleColor.BUTTON_TEXT_DISABLED));
            graphics.drawString(font, choice.count(), x + width - 5 - font.width(choice.count()), footer + 4, style.color(StyleColor.FIELD_MUTED));
        }
        if (choice.least() > 0) {
            int footer = rowsTop() + shown() * line + 2;
            graphics.fill(x + 3, footer, x + width - 3, footer + 1, style.color(StyleColor.FIELD_MUTED));
            graphics.drawString(font, font.plainSubstrByWidth(text("editor.match.least").getString(), width - STEPPER - 10), x + 5, footer + 4, style.color(StyleColor.FIELD_TEXT));
            FieldParts.small(graphics, style, StyleSprite.ICON_MINUS, x + width - STEPPER, footer + 2, ItemWindow.inside(mouseX, mouseY, x + width - STEPPER, footer + 2, FieldParts.SMALL, FieldParts.SMALL));
            FieldParts.small(graphics, style, StyleSprite.ICON_PLUS, x + width - FieldParts.SMALL - 3, footer + 2, ItemWindow.inside(mouseX, mouseY, x + width - FieldParts.SMALL - 3, footer + 2, FieldParts.SMALL, FieldParts.SMALL));
            number(graphics, style, "" + choice.least(), x + width - (STEPPER + 3) / 2, footer + 4);
        }
        graphics.pose().popPose();
    }

    private static void cross(GuiGraphics graphics, int x, int y, int color) {
        for (int i = 0; i < 5; i++) {
            graphics.fill(x + 3 + i, y + i, x + 4 + i, y + i + 1, color);
            if (i != 2) graphics.fill(x + 7 - i, y + i, x + 8 - i, y + i + 1, color);
        }
    }

    private static void number(GuiGraphics graphics, Style style, String number, int middle, int y) {
        if (font().width(number) <= 17) graphics.drawString(font(), number, middle - font().width(number) / 2, y, style.color(StyleColor.FIELD_TEXT));
        else TinyFont.draw(graphics, number, middle - TinyFont.width(number) / 2, y + 1, style.color(StyleColor.FIELD_TEXT));
    }

    @Nullable
    List<Component> hint(double mouseX, double mouseY) {
        if (isOnMore(mouseX, mouseY)) return choice.moreHint().isEmpty() ? null : choice.moreHint();
        Option option = at(mouseX, mouseY);
        if (option != null && choice.canRemove(option.id) && (option.id.equals(removing) || mouseX >= end() - CROSS)) return null; // the question has to be seen
        if (option == null || option.hint.isEmpty() && font().width(option.name.getString()) < width - (choice.ticks() ? 30 : 16)) return null; // it would only cover the list
        List<Component> lines = new ArrayList<>(List.of(option.name));
        lines.addAll(option.hint);
        return lines;
    }
}
