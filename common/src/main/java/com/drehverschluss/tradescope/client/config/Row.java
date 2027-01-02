package com.drehverschluss.tradescope.client.config;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/** One line of a {@link ScrollArea}. Kept as long as the screen, also while another section is shown. */
public abstract class Row {
    protected static final int TEXT = 0xFFFFFFFF;
    protected static final int TEXT_GRAY = 0xFFA0A0A0;
    protected static final int TEXT_LOCKED = 0xFF707070;
    protected static final int TEXT_NOTE = 0xFFFFD75E;

    /** Height with the free space below. */
    protected abstract int height();

    /** Everything that takes clicks and keys, in the order of the Tab key. */
    protected abstract List<? extends AbstractWidget> widgets();

    /** Called before every frame. */
    protected abstract void place(int x, int y, int width);

    protected abstract void render(GuiGraphics guiGraphics, Font font, int mouseX, int mouseY, float partialTick);

    /** The setting behind this row, for Defaults and Cancel. */
    @Nullable
    protected Setting<?> setting() {
        return null;
    }

    /** Once per tick: shows the current value and lock. Settings can depend on each other, so this does not wait for a change. */
    protected void refresh() {
    }

    /** What to show while the mouse is on this row; null for nothing. */
    @Nullable
    protected List<Component> tooltip(double mouseX, double mouseY) {
        return null;
    }

    /** The text, shortened with an ellipsis if it does not fit. */
    protected static FormattedCharSequence fit(Font font, Component text, int width) {
        if (font.width(text) <= width) {
            return text.getVisualOrderText();
        }
        FormattedText cut = font.substrByWidth(text, Math.max(0, width - font.width(CommonComponents.ELLIPSIS)));
        return Language.getInstance().getVisualOrder(FormattedText.composite(cut, CommonComponents.ELLIPSIS));
    }
}
