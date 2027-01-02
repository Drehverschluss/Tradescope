package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** A button in the active style, with its name or with an icon on it. */
final class StyledButton extends AbstractButton {
    @Nullable
    private final StyleSprite icon;
    private final int iconSize;
    private final Runnable action;
    Supplier<Style> style = Styles::active;
    /** Stands for what is shown at the moment, for example the present level. */
    boolean selected;
    /** Color of the name, null for the usual one. */
    @Nullable
    StyleColor color;
    /** Something that cannot be taken back. */
    boolean danger;
    /** Lies over the whole button, null for nothing. */
    @Nullable
    StyleColor tint;

    StyledButton(int x, int y, int width, int height, Component name, @Nullable StyleSprite icon, int iconSize, Runnable action) {
        super(x, y, width, height, name);
        this.icon = icon;
        this.iconSize = iconSize;
        this.action = action;
    }

    @Override
    public void onPress() {
        action.run();
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Style style = this.style.get();
        Bundle.pictures(graphics, together -> together.blitSprite(style.sprite(!active ? StyleSprite.BUTTON_DISABLED : selected || isHoveredOrFocused() ? StyleSprite.BUTTON_HOVER : StyleSprite.BUTTON), getX(), getY(), width, height));
        if (danger) graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, active ? isHoveredOrFocused() ? 0xFFC03A32 : 0xFF9C2A24 : 0xFF4E2624);
        if (active && tint != null) graphics.fill(getX(), getY(), getX() + width, getY() + height, style.color(tint));
        if (icon == null) {
            var font = Minecraft.getInstance().font;
            String label = font.plainSubstrByWidth(getMessage().getString(), width - 6);
            graphics.drawString(font, label, getX() + (width - font.width(label) + 1) / 2, getY() + (height - 8) / 2, danger ? active ? 0xFFFFFFFF : 0xFFB8A09E : style.color(active ? color != null ? color : StyleColor.BUTTON_TEXT : StyleColor.BUTTON_TEXT_DISABLED));
            return;
        }
        int color = style.color(active ? StyleColor.ICON : StyleColor.ICON_DISABLED);
        RenderSystem.enableBlend();
        graphics.setColor((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, (color >>> 24) / 255F);
        graphics.blitSprite(style.sprite(icon), getX() + (width - iconSize) / 2, getY() + (height - iconSize) / 2, iconSize, iconSize);
        graphics.setColor(1, 1, 1, 1);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
