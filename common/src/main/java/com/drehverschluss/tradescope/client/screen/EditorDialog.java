package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** A question or a message over the editor. Nothing behind it can be clicked until it is answered. */
final class EditorDialog {
    private static final int PADDING = 9, BUTTON_HEIGHT = 18, GAP = 4, MIN_WIDTH = 170, MAX_WIDTH = 262, LINE = 10;

    /** One answer. The last one is also what Escape does, it never loses anything. */
    record Choice(Component label, Runnable action) {}

    private final Component text;
    private final List<Choice> choices;
    private final List<StyledButton> buttons = new ArrayList<>();
    private List<FormattedCharSequence> lines = List.of();
    private int x, y, width, height;

    EditorDialog(Component text, Choice... choices) {
        this.text = text;
        this.choices = List.of(choices);
    }

    /** Escape. */
    void dismiss() {
        choices.getLast().action().run();
    }

    /** Places it in the middle of the screen; again whenever that changes. */
    void layout(Font font, int screenWidth, int screenHeight, Supplier<Style> style) {
        int[] widths = choices.stream().mapToInt(choice -> font.width(choice.label()) + 14).toArray();
        int row = GAP * (widths.length - 1);
        for (int one : widths) row += one;
        boolean beside = row <= MAX_WIDTH - 2 * PADDING;
        width = Math.clamp(beside ? row + 2 * PADDING : 0, MIN_WIDTH, MAX_WIDTH);
        if (font.width(text) > 3 * (width - 2 * PADDING)) width = MAX_WIDTH;
        lines = font.split(text, width - 2 * PADDING);
        height = 2 * PADDING + lines.size() * LINE + 4 + (beside ? 1 : choices.size()) * (BUTTON_HEIGHT + GAP) - GAP;
        x = (screenWidth - width) / 2;
        y = (screenHeight - height) / 2;
        buttons.clear();
        int buttonX = x + (width - row) / 2, buttonY = y + PADDING + lines.size() * LINE + 4;
        for (int i = 0; i < widths.length; i++) {
            StyledButton button = new StyledButton(beside ? buttonX : x + PADDING, buttonY, beside ? widths[i] : width - 2 * PADDING, BUTTON_HEIGHT, choices.get(i).label(), null, 0, choices.get(i).action());
            button.style = style;
            buttons.add(button);
            if (beside) buttonX += widths[i] + GAP;
            else buttonY += BUTTON_HEIGHT + GAP;
        }
    }

    void render(GuiGraphics graphics, Font font, Style style, int mouseX, int mouseY, float partialTick) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 420); // in front of items, their numbers and locks
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0x90000000);
        graphics.blitSprite(style.sprite(StyleSprite.PANEL), x, y, width, height);
        for (int i = 0; i < lines.size(); i++) graphics.drawString(font, lines.get(i), x + PADDING, y + PADDING + i * LINE, style.color(StyleColor.FIELD_TEXT));
        for (StyledButton button : buttons) button.render(graphics, mouseX, mouseY, partialTick);
        graphics.pose().popPose();
    }

    void click(double mouseX, double mouseY, int button) {
        for (StyledButton one : buttons) if (one.mouseClicked(mouseX, mouseY, button)) return;
    }

    List<StyledButton> buttons() {
        return buttons;
    }
}
