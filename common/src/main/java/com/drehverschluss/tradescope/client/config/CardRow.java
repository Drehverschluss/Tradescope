package com.drehverschluss.tradescope.client.config;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** A choice by pictures: cards with a preview and a name, two side by side, the chosen one with a white frame. */
public final class CardRow<T> extends Row {
    private static final int COLUMNS = 2;
    private static final int GAP = 4;
    private static final int CARD_HEIGHT = 90;
    private static final int CARD_STEP = 92;
    private static final int PREVIEW_WIDTH = 120;
    private static final int PREVIEW_HEIGHT = 68;
    private static final int PREVIEW_Y = 5;
    private static final int NAME_Y = 77;
    private static final int SPACE_BELOW = 4;

    /** Draws a small picture that fills this area. */
    @FunctionalInterface
    public interface Preview {
        void draw(GuiGraphics guiGraphics, int x, int y, int width, int height);
    }

    public record Card<T>(T value, Component name, @Nullable Component details, Preview preview) {
    }

    private final Setting<T> setting;
    private final UnaryOperator<T> inUse;
    private final List<CardButton> buttons = new ArrayList<>();

    public CardRow(Setting<T> setting, List<Card<T>> cards) {
        this(setting, cards, value -> value);
    }

    /** @param inUse what is really shown for a value, for example if the chosen one comes from a resource pack that is turned off */
    public CardRow(Setting<T> setting, List<Card<T>> cards, UnaryOperator<T> inUse) {
        this.setting = setting;
        this.inUse = inUse;
        for (Card<T> card : cards) {
            this.buttons.add(new CardButton(card));
        }
    }

    @Override
    protected int height() {
        return (this.buttons.size() + COLUMNS - 1) / COLUMNS * CARD_STEP + SPACE_BELOW;
    }

    @Override
    protected List<? extends AbstractWidget> widgets() {
        return this.buttons;
    }

    @Override
    protected Setting<?> setting() {
        return this.setting;
    }

    @Override
    protected void refresh() {
        boolean unlocked = this.setting.lockReason() == null;
        this.buttons.forEach(button -> button.active = unlocked);
    }

    @Override
    protected void place(int x, int y, int width) {
        int cardWidth = (width - (COLUMNS - 1) * GAP) / COLUMNS;
        for (int i = 0; i < this.buttons.size(); i++) {
            CardButton button = this.buttons.get(i);
            button.setPosition(x + i % COLUMNS * (cardWidth + GAP), y + i / COLUMNS * CARD_STEP);
            button.setWidth(cardWidth);
        }
    }

    @Override
    protected void render(GuiGraphics guiGraphics, Font font, int mouseX, int mouseY, float partialTick) {
        this.buttons.forEach(button -> button.render(guiGraphics, font, mouseX, mouseY, partialTick));
    }

    @Override
    @Nullable
    protected List<Component> tooltip(double mouseX, double mouseY) {
        for (CardButton button : this.buttons) {
            if (mouseX >= button.getX() && mouseX < button.getRight() && mouseY >= button.getY() && mouseY < button.getBottom()) {
                List<Component> lines = new ArrayList<>(List.of(button.card.name()));
                if (button.card.details() != null) {
                    lines.add(button.card.details().copy().withStyle(ChatFormatting.GRAY));
                }
                if (this.setting.lockReason() != null) {
                    lines.add(this.setting.lockReason().copy().withStyle(ChatFormatting.YELLOW));
                }
                return lines;
            }
        }
        return null;
    }

    private final class CardButton extends AbstractButton {
        private static final int FILL = 0xFF000000;
        private static final int FRAME = 0xFFFFFFFF;
        private static final int FRAME_HOVERED = 0xFF808080;

        private final Card<T> card;
        private Font font;

        private CardButton(Card<T> card) {
            super(0, 0, PREVIEW_WIDTH, CARD_HEIGHT, card.name());
            this.card = card;
        }

        private void render(GuiGraphics guiGraphics, Font font, int mouseX, int mouseY, float partialTick) {
            this.font = font;
            this.render(guiGraphics, mouseX, mouseY, partialTick);
        }

        @Override
        protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            boolean chosen = this.card.value().equals(CardRow.this.inUse.apply(CardRow.this.setting.value()));
            if (chosen) {
                guiGraphics.fill(this.getX(), this.getY(), this.getRight(), this.getBottom(), FILL);
            }
            if (chosen || this.isHoveredOrFocused()) {
                guiGraphics.renderOutline(this.getX(), this.getY(), this.getWidth(), this.getHeight(), chosen ? FRAME : FRAME_HOVERED);
            }
            int previewWidth = Math.min(PREVIEW_WIDTH, this.getWidth() - 2 * PREVIEW_Y);
            int previewHeight = PREVIEW_HEIGHT * previewWidth / PREVIEW_WIDTH;
            this.card.preview().draw(guiGraphics, this.getX() + (this.getWidth() - previewWidth) / 2,
                    this.getY() + PREVIEW_Y + (PREVIEW_HEIGHT - previewHeight) / 2, previewWidth, previewHeight);
            var name = fit(this.font, this.card.name(), this.getWidth() - 4);
            guiGraphics.drawString(this.font, name, this.getX() + (this.getWidth() - this.font.width(name)) / 2, this.getY() + NAME_Y, this.active ? TEXT : TEXT_GRAY);
        }

        @Override
        public void onPress() {
            CardRow.this.setting.change(this.card.value());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }
}
