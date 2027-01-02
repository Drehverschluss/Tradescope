package com.drehverschluss.tradescope.client.config;

import java.util.List;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * A text or a list as text. What is typed takes effect as soon as it can be read. Otherwise it is red, the tooltip says what is
 * wrong, and the value from before typing is in effect, which the field also shows again once it is left.
 */
public final class TextRow<T> extends SettingRow<T, EditBox> {
    private static final int MAX_LENGTH = 32_000;
    private static final int TEXT_INVALID = 0xFFFF6060;
    private static final int WIDE_CONTROL_Y = 24;

    /** Reads a typed text. */
    @FunctionalInterface
    public interface Parser<T> {
        T parse(String text) throws InvalidTextException;
    }

    /** Says in the tooltip what is wrong with the typed text. */
    public static final class InvalidTextException extends Exception {
        private final transient Component reason;

        public InvalidTextException(Component reason) {
            super(reason.getString(), null, false, false);
            this.reason = reason;
        }
    }

    private final Function<T, String> printer;
    private final Function<T, Component> note;
    private final boolean wide;
    // The value the text in the field stands for.
    private T typed;
    // The value from before typing.
    private T before;
    private boolean showing;
    @Nullable
    private Component problem;

    private TextRow(Setting<T> setting, Function<T, String> printer, Parser<T> parser, Function<T, Component> note, boolean wide) {
        super(setting, new EditBox(Minecraft.getInstance().font, 0, 0, CONTROL_WIDTH, CONTROL_HEIGHT, setting.name()));
        this.printer = printer;
        this.note = note;
        this.wide = wide;
        this.control.setMaxLength(MAX_LENGTH);
        this.show(setting.value());
        this.control.setResponder(text -> {
            if (this.showing) {
                return;
            }
            try {
                this.typed = parser.parse(text);
                this.setProblem(null);
                setting.change(this.typed);
            } catch (InvalidTextException e) {
                // "10, x" went through "10", which nobody asked for.
                this.typed = this.before;
                this.setProblem(e.reason);
                setting.change(this.before);
            }
        });
    }

    /** A short text in the usual place. */
    public static <T> TextRow<T> field(Setting<T> setting, Function<T, String> printer, Parser<T> parser) {
        return new TextRow<>(setting, printer, parser, value -> null, false);
    }

    /**
     * A long text over the whole width below name and summary.
     *
     * @param note a hint about a value that can be used, but may not be what the player wants; null for none
     */
    public static <T> TextRow<T> wide(Setting<T> setting, Function<T, String> printer, Parser<T> parser, Function<T, Component> note) {
        return new TextRow<>(setting, printer, parser, note, true);
    }

    private void setProblem(@Nullable Component problem) {
        this.problem = problem;
        this.control.setTextColor(problem != null ? TEXT_INVALID : EditBox.DEFAULT_TEXT_COLOR);
    }

    private void show(T value) {
        this.typed = value;
        this.before = value;
        this.showing = true;
        try {
            this.control.setValue(this.printer.apply(value));
            this.control.moveCursorToStart(false);
        } finally {
            this.showing = false;
        }
        this.setProblem(null);
    }

    @Override
    protected void refresh() {
        super.refresh();
        this.control.setEditable(this.control.active);
        // Changed by something else, or left with a text that cannot be used.
        if (!this.typed.equals(this.setting.value()) || (this.problem != null && !this.control.isFocused())) {
            this.show(this.setting.value());
        }
        if (!this.control.isFocused()) {
            this.before = this.setting.value();
        }
    }

    @Override
    protected int height() {
        return this.wide ? WIDE_CONTROL_Y + HEIGHT : HEIGHT;
    }

    @Override
    protected int textWidth(int width) {
        return this.wide ? width : super.textWidth(width);
    }

    @Override
    protected void place(int x, int y, int width) {
        if (this.wide) {
            this.control.setWidth(width);
        }
        super.place(x, y, width);
        if (this.wide) {
            this.control.setY(y + WIDE_CONTROL_Y);
        }
    }

    @Override
    @Nullable
    protected List<Component> tooltip(double mouseX, double mouseY) {
        if (this.problem != null) {
            return List.of(this.setting.name(), this.problem.copy().withStyle(ChatFormatting.RED));
        }
        if (this.control.isFocused() && this.control.isMouseOver(mouseX, mouseY)) {
            // Not over the text that is being typed.
            return null;
        }
        List<Component> lines = super.tooltip(mouseX, mouseY);
        Component hint = this.note.apply(this.typed);
        if (hint != null) {
            lines.add(hint.copy().withStyle(ChatFormatting.YELLOW));
        }
        return lines;
    }
}
