package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Nobody stands in the stall yet. */
final class StallEmptyPage extends StallPage {
    private static final int FIELD_X = 8, FIELD_WIDTH = 188, MIDDLE = FIELD_X + FIELD_WIDTH / 2, TEXT_Y = 72, BUTTON_Y = 92, BUTTON_WIDTH = 110, BUTTON_HEIGHT = 20, REASON_Y = 118;
    private StyledButton sell;

    StallEmptyPage(StallScreen window) {
        super(window);
    }

    @Override
    String picture() {
        return "stall_empty";
    }

    @Override
    void init() {
        window.stallButtons();
        sell = window.button(MIDDLE - BUTTON_WIDTH / 2, BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT, text("stall.window.sell_myself"), () -> ClientStall.ask(window.getMenu(), Action.SELL_MYSELF, 0));
    }

    @Override
    void update() {
        if (sell != null) sell.active = window.view.stalls().refusal().isEmpty();
    }

    @Override
    void draw(GuiGraphics graphics, Style style, int headings, int x, int y) {
        Font font = net.minecraft.client.Minecraft.getInstance().font;
        window.label(graphics, style, window.name("stall.window.title"), 8, 8, 170);
        window.stalls(graphics, style);
        window.label(graphics, style, text("stall.window.empty"), 9, headings, FIELD_WIDTH);
        window.stallLabels(graphics, style, headings);
        Component nobody = text("stall.window.nobody");
        graphics.drawString(font, nobody, MIDDLE - font.width(nobody) / 2, TEXT_Y, style.color(StyleColor.FIELD_TEXT));
        if (window.view.stalls().refusal().isEmpty()) return;
        List<FormattedCharSequence> lines = font.split(window.view.stalls().refusal().get(), FIELD_WIDTH - 24);
        for (int i = 0; i < Math.min(5, lines.size()); i++) graphics.drawString(font, lines.get(i), MIDDLE - font.width(lines.get(i)) / 2, REASON_Y + i * 10, style.color(StyleColor.FIELD_PROBLEM));
    }

    @Nullable
    @Override
    List<Component> hint(int x, int y) {
        if (ItemWindow.inside(x, y, MIDDLE - BUTTON_WIDTH / 2, BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT) && window.view.stalls().refusal().isEmpty()) return List.of(text("stall.window.hint.sell_myself"));
        return window.stallHint(x, y);
    }
}
