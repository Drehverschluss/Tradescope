package com.drehverschluss.tradescope.client.config;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** Name and summary on the left, the control on the right; the whole explanation and the reason of a lock in the tooltip. */
abstract class SettingRow<T, W extends AbstractWidget> extends Row {
    static final int HEIGHT = 28;
    static final int CONTROL_WIDTH = 126;
    static final int CONTROL_HEIGHT = 20;
    private static final int GAP = 6;

    protected final Setting<T> setting;
    protected final W control;
    private int x;
    private int y;
    private int width;

    SettingRow(Setting<T> setting, W control) {
        this.setting = setting;
        this.control = control;
    }

    @Override
    protected int height() {
        return HEIGHT;
    }

    @Override
    protected List<? extends AbstractWidget> widgets() {
        return List.of(this.control);
    }

    @Override
    protected Setting<?> setting() {
        return this.setting;
    }

    @Override
    protected void refresh() {
        this.control.active = this.setting.lockReason() == null;
    }

    @Override
    protected void place(int x, int y, int width) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.control.setPosition(x + width - this.control.getWidth(), y + 1);
    }

    /** Room for name and summary. */
    protected int textWidth(int width) {
        return width - this.control.getWidth() - GAP;
    }

    @Override
    protected void render(GuiGraphics guiGraphics, Font font, int mouseX, int mouseY, float partialTick) {
        boolean locked = this.setting.lockReason() != null;
        int room = this.textWidth(this.width);
        guiGraphics.drawString(font, fit(font, this.setting.name(), room), this.x, this.y + 2, locked ? TEXT_GRAY : TEXT);
        Component note = this.setting.note();
        guiGraphics.drawString(font, fit(font, note != null ? note : this.setting.summary(), room), this.x, this.y + 13, note != null ? TEXT_NOTE : locked ? TEXT_LOCKED : TEXT_GRAY);
        this.control.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    @Override
    protected List<Component> tooltip(double mouseX, double mouseY) {
        List<Component> lines = new ArrayList<>();
        lines.add(this.setting.name());
        lines.add(this.setting.details().copy().withStyle(ChatFormatting.GRAY));
        if (this.setting.note() != null) {
            lines.add(this.setting.note().copy().withStyle(ChatFormatting.YELLOW));
        }
        Component reason = this.setting.lockReason();
        if (reason != null) {
            lines.add(reason.copy().withStyle(ChatFormatting.YELLOW));
        }
        return lines;
    }
}
