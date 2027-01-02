package com.drehverschluss.tradescope.client.config;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** A sentence above the other rows, for example why none of them can be changed. Takes no room while there is nothing to say. */
public final class NoteRow extends Row {
    private static final int LINE = 10;
    private static final int SPACE_BELOW = 6;
    /** Until the row knows how wide it is. */
    private static final int USUAL_WIDTH = 330;

    private final Supplier<Component> note;
    private int x;
    private int y;
    private int width = USUAL_WIDTH;

    /** @param note asked all the time; null for nothing */
    public NoteRow(Supplier<Component> note) {
        this.note = note;
    }

    private List<FormattedCharSequence> lines() {
        Component text = this.note.get();
        return text == null ? List.of() : Minecraft.getInstance().font.split(text, this.width);
    }

    @Override
    protected int height() {
        int lines = this.lines().size();
        return lines == 0 ? 0 : lines * LINE + SPACE_BELOW;
    }

    @Override
    protected List<? extends AbstractWidget> widgets() {
        return List.of();
    }

    @Override
    protected void place(int x, int y, int width) {
        this.x = x;
        this.y = y;
        this.width = width;
    }

    @Override
    protected void render(GuiGraphics guiGraphics, Font font, int mouseX, int mouseY, float partialTick) {
        int lineY = this.y + 1;
        for (FormattedCharSequence line : this.lines()) {
            guiGraphics.drawString(font, line, this.x, lineY, TEXT_NOTE);
            lineY += LINE;
        }
    }
}
