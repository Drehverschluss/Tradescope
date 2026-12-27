package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Small parts for lists with settings: a tick, a button with a sign on it, a closed list, a scroll bar. They are only drawn, whoever uses them knows what a click means. */
final class FieldParts {
    static final int CHECK = 9, SMALL = 11;
    private static final String[] TICK = {".......", "......#", ".....##", "#...##.", "##.##..", ".###...", "..#...."};

    private static final String[] LOCK = {"..###..", ".#...#.", ".#...#.", "#######", "#######", "###.###", "###.###", "#######"};

    private FieldParts() {}

    static void check(GuiGraphics graphics, Style style, int x, int y, boolean on, boolean hovered) {
        graphics.fill(x, y, x + CHECK, y + CHECK, style.color(hovered ? StyleColor.FIELD_TEXT : StyleColor.FIELD_MUTED));
        graphics.fill(x + 1, y + 1, x + CHECK - 1, y + CHECK - 1, 0xFF17131A);
        if (!on) return;
        for (int row = 0; row < TICK.length; row++) for (int column = 0; column < TICK[row].length(); column++) if (TICK[row].charAt(column) == '#') graphics.fill(x + 1 + column, y + 1 + row, x + 2 + column, y + 2 + row, style.color(StyleColor.FIELD_GAIN));
    }

    /** In the place of a tick: something that comes with a higher level. */
    static void lock(GuiGraphics graphics, Style style, int x, int y) {
        for (int row = 0; row < LOCK.length; row++) for (int column = 0; column < LOCK[row].length(); column++) if (LOCK[row].charAt(column) == '#') graphics.fill(x + column, y + row, x + column + 1, y + row + 1, style.color(StyleColor.MORE));
    }

    /** Plus or minus. */
    static void small(GuiGraphics graphics, Style style, StyleSprite icon, int x, int y, boolean hovered) {
        graphics.blitSprite(style.sprite(hovered ? StyleSprite.BUTTON_HOVER : StyleSprite.BUTTON), x, y, SMALL, SMALL);
        int color = style.color(StyleColor.ICON);
        RenderSystem.enableBlend();
        graphics.setColor((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, 1);
        graphics.blitSprite(style.sprite(icon), x + 3, y + 3, 5, 5);
        graphics.setColor(1, 1, 1, 1);
    }

    /** A sign without a button around it. */
    static void icon(GuiGraphics graphics, Style style, StyleSprite icon, int x, int y, int size, StyleColor tint) {
        int color = style.color(tint);
        RenderSystem.enableBlend();
        graphics.setColor((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, 1);
        graphics.blitSprite(style.sprite(icon), x, y, size, size);
        graphics.setColor(1, 1, 1, 1);
    }

    static void button(GuiGraphics graphics, Style style, String text, int x, int y, int width, int height, boolean hovered, boolean active) {
        graphics.blitSprite(style.sprite(!active ? StyleSprite.BUTTON_DISABLED : hovered ? StyleSprite.BUTTON_HOVER : StyleSprite.BUTTON), x, y, width, height);
        var font = Minecraft.getInstance().font;
        graphics.drawString(font, text, x + (width - font.width(text) + 1) / 2, y + (height - 8) / 2, style.color(active ? StyleColor.BUTTON_TEXT : StyleColor.BUTTON_TEXT_DISABLED));
    }

    /** A closed list with what is chosen. */
    static void closed(GuiGraphics graphics, Style style, String text, int x, int y, int width, boolean hovered, boolean on) {
        graphics.blitSprite(style.sprite(hovered ? StyleSprite.SEARCH_FOCUSED : StyleSprite.SEARCH), x, y, width, 12);
        graphics.drawString(Minecraft.getInstance().font, text, x + 3, y + 2, style.color(on ? StyleColor.SEARCH_TEXT : StyleColor.SEARCH_HINT));
        for (int i = 0; i < 3; i++) graphics.fill(x + width - 9 + i, y + 5 + i, x + width - 4 - i, y + 6 + i, style.color(StyleColor.ICON));
    }

    /** Room for the text of a closed list. */
    static int room(int width) {
        return width - 14;
    }

    static void scroller(GuiGraphics graphics, Style style, int x, int y, int height, int scroll, int most) {
        if (most <= 0) return;
        int size = Math.max(9, height * height / (height + most));
        graphics.fill(x, y, x + 4, y + height, 0x60000000);
        int top = y + (height - size) * scroll / most;
        graphics.fill(x, top, x + 4, top + size, style.color(StyleColor.FIELD_MUTED));
    }
}
