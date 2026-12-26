package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.platform.SafeFiles;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/** Asks for a name, with what it is for below. It lies over everything else, places are relative to the window. */
final class NameBox {
    private static final int PADDING = 8, FIELD_Y = 19, LINES_Y = 35, LINE = 9, SHOWN = 3, BUTTON_HEIGHT = 13, HEIGHT = 85, DEPTH = 380, GAP = 4, EDGE = 8;

    private final Component title;
    private final List<Component> lines;
    private final Supplier<Style> style;
    private final Predicate<String> isTaken;
    /** With the name, and whether it takes the place of another one. */
    private final BiConsumer<String, Boolean> save;
    private final int x, y, width;
    private final SearchBox field;
    /** There is one with this name, and the player was asked. */
    private boolean asked;

    NameBox(Component title, String name, List<Component> lines, Supplier<Style> style, int x, int y, int width, Predicate<String> isTaken, BiConsumer<String, Boolean> save) {
        this.title = title;
        this.lines = lines;
        this.style = style;
        this.x = x;
        this.y = y;
        this.width = width;
        this.isTaken = isTaken;
        this.save = save;
        field = new SearchBox(font(), x + PADDING, y + FIELD_Y, width - 2 * PADDING, 12, null);
        field.style = style;
        field.setMessage(title);
        field.setMaxLength(SafeFiles.LONGEST_NAME);
        field.setValue(name);
        field.moveCursorToEnd(false);
        field.setHighlightPos(0);
        field.setResponder(typed -> asked = false);
        field.setFocused(true);
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    /** Null as long as it cannot be used. */
    @Nullable
    private String name() {
        return SafeFiles.shownName(field.getValue());
    }

    private String label(int button) {
        return text(button == 1 ? "editor.cancel" : asked ? "editor.overwrite" : "editor.save").getString();
    }

    /** Each as wide as its text needs, what is left over is for both. */
    private int buttonWidth(int button) {
        int both = width - 2 * PADDING - GAP, first = font().width(label(0)), second = font().width(label(1));
        int left = Math.clamp((both + first - second) / 2, Math.min(first + EDGE, both / 2), both - Math.min(second + EDGE, both / 2));
        return button == 0 ? left : both - left;
    }

    private int buttonX(int button) {
        return x + PADDING + (button == 0 ? 0 : buttonWidth(0) + GAP);
    }

    /** 0 to save, 1 to leave, -1 for neither. */
    private int buttonAt(double mouseX, double mouseY) {
        for (int i = 0; i < 2; i++) if (ItemWindow.inside(mouseX, mouseY, buttonX(i), y + HEIGHT - PADDING - BUTTON_HEIGHT, buttonWidth(i), BUTTON_HEIGHT)) return i;
        return -1;
    }

    /** False: it closes. */
    boolean click(double mouseX, double mouseY) {
        if (field.isMouseOver(mouseX, mouseY)) field.onClick(mouseX, mouseY);
        int button = buttonAt(mouseX, mouseY);
        return button != 1 && (button != 0 || !use());
    }

    /** True if it is done. */
    private boolean use() {
        String name = name();
        if (name == null) return false;
        if (isTaken.test(name) && !asked) {
            asked = true;
            return false;
        }
        save.accept(name, asked);
        return true;
    }

    /** False: it closes. */
    boolean key(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) return false;
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) return !use();
        field.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    void type(char letter, int modifiers) {
        field.charTyped(letter, modifiers);
    }

    void draw(GuiGraphics graphics, int mouseX, int mouseY) {
        Style style = this.style.get();
        Font font = font();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, DEPTH);
        graphics.blitSprite(style.sprite(StyleSprite.PANEL), x, y, width, HEIGHT);
        graphics.drawString(font, fit(title.getString()), x + PADDING, y + PADDING, style.color(StyleColor.FIELD_TEXT));
        field.render(graphics, mouseX, mouseY, 0);
        if (asked) {
            List<FormattedCharSequence> question = font.split(text("editor.name.taken"), width - 2 * PADDING);
            for (int i = 0; i < Math.min(SHOWN, question.size()); i++) graphics.drawString(font, question.get(i), x + PADDING, y + LINES_Y + i * LINE, style.color(StyleColor.FIELD_PROBLEM));
        }
        else for (int i = 0; i < Math.min(SHOWN, lines.size()); i++) {
            boolean rest = i == SHOWN - 1 && lines.size() > SHOWN;
            graphics.drawString(font, fit((rest ? text("hint.and_more", lines.size() - i) : lines.get(i)).getString()), x + PADDING, y + LINES_Y + i * LINE, style.color(StyleColor.FIELD_MUTED));
        }
        int hovered = buttonAt(mouseX, mouseY);
        for (int i = 0; i < 2; i++) FieldParts.button(graphics, style, label(i), buttonX(i), y + HEIGHT - PADDING - BUTTON_HEIGHT, buttonWidth(i), BUTTON_HEIGHT, hovered == i, i == 1 || name() != null);
        graphics.pose().popPose();
    }

    private String fit(String text) {
        Font font = font();
        return font.width(text) <= width - 2 * PADDING ? text : font.plainSubstrByWidth(text, width - 2 * PADDING - font.width("...")) + "...";
    }

    /** All conditions if not every one of them fits in. */
    @Nullable
    List<Component> hint(double mouseX, double mouseY) {
        return (lines.size() > SHOWN || lines.stream().anyMatch(line -> font().width(line) > width - 2 * PADDING)) && ItemWindow.inside(mouseX, mouseY, x + PADDING, y + LINES_Y, width - 2 * PADDING, SHOWN * LINE) ? lines : null;
    }
}
