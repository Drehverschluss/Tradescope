package com.drehverschluss.tradescope.client.config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * The settings screen all my mods share: the sections on the left, the rows of the chosen one on the right. Every change takes
 * effect at once. Done keeps the changes, Cancel and Esc put back what was there when the screen opened, Defaults resets the
 * section that is shown. In a small window the sections become one button at the top.
 * <p>
 * This package only knows vanilla. What a mod adds are the {@link Section}s with its {@link Setting}s, and the screen to
 * return to.
 */
public abstract class SettingsScreen extends Screen {
    private static final int WIDTH = 490;
    private static final int HEIGHT = 300;
    private static final int MARGIN = 4;
    // Narrower windows have no room for the sections on the left.
    private static final int MIN_WIDE_WIDTH = 440;
    private static final int PAD = 5;
    private static final int TITLE_HEIGHT = 24;
    private static final int ICON_SIZE = 16;
    private static final int SECTION_WIDTH = 110;
    private static final int SECTION_STEP = 22;
    private static final int BUTTON_HEIGHT = 20;
    private static final int TOOLTIP_WIDTH = 230;

    private static final int PANEL = 0xD0101214;
    private static final int PANEL_BORDER = 0xFF000000;
    private static final int LINE = 0xFF606060;
    private static final int TITLE = 0xFFFFFFFF;
    private static final int HEADING = 0xFFF2D25C;

    private final ResourceLocation icon;
    private final Component defaults;
    private final List<Section> sections;
    private final List<Row> sectionRows = new ArrayList<>();
    private int section;
    private ScrollArea sectionArea;
    private ScrollArea rowArea;

    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private boolean wide;
    private int contentX;

    /**
     * @param icon     square texture of the mod, 64 x 64 is enough for every GUI scale
     * @param defaults label of the button that resets a section
     */
    protected SettingsScreen(Component title, ResourceLocation icon, Component defaults, List<Section> sections) {
        super(title);
        this.icon = icon;
        this.defaults = defaults;
        this.sections = List.copyOf(sections);
        for (int i = 0; i < sections.size(); i++) {
            Component group = sections.get(i).group();
            if (group != null && (i == 0 || !group.equals(sections.get(i - 1).group()))) {
                this.sectionRows.add(new GroupRow(group));
            }
            this.sectionRows.add(new SectionRow(i));
        }
    }

    /** Shows the screen this one was opened from. */
    protected abstract void returnToParent();

    // --- Layout ---

    @Override
    protected void init() {
        double scroll = this.rowArea != null ? this.rowArea.scroll() : 0;
        double sectionScroll = this.sectionArea != null ? this.sectionArea.scroll() : 0;
        this.panelWidth = Math.min(WIDTH, this.width - 2 * MARGIN);
        this.panelHeight = Math.min(HEIGHT, this.height - 2 * MARGIN);
        this.panelX = (this.width - this.panelWidth) / 2;
        this.panelY = (this.height - this.panelHeight) / 2;
        this.wide = this.width >= MIN_WIDE_WIDTH;
        int left = this.panelX + PAD;
        int right = this.panelX + this.panelWidth - PAD;
        int top = this.panelY + TITLE_HEIGHT;
        int bottom = this.panelY + this.panelHeight - PAD - BUTTON_HEIGHT;
        int rowBottom = bottom - 7;

        this.sectionArea = new ScrollArea(this.font);
        if (this.wide) {
            this.contentX = left + SECTION_WIDTH + 16;
            this.sectionArea.setRows(this.sectionRows);
            this.sectionArea.setBounds(left, top + 6, SECTION_WIDTH, rowBottom - top - 6);
            this.sectionArea.setScroll(sectionScroll);
            this.addRenderableWidget(this.sectionArea);
        } else {
            this.contentX = left;
            this.addRenderableWidget(Button.builder(Component.literal("< ").append(this.fullName()).append(" >"),
                            button -> this.showSection(Mth.positiveModulo(this.section + (hasShiftDown() ? -1 : 1), this.sections.size())))
                    .bounds(left, top + 3, right - left, BUTTON_HEIGHT).build());
        }
        int rowTop = top + (this.wide ? 24 : 27);
        this.rowArea = new ScrollArea(this.font);
        this.rowArea.setRows(this.sections.get(this.section).rows());
        this.rowArea.setBounds(this.contentX, rowTop, right - this.contentX, rowBottom - rowTop);
        this.rowArea.setScroll(scroll);
        this.addRenderableWidget(this.rowArea);

        int gap = 6;
        int third = (right - left - 2 * gap) / 3;
        this.addRenderableWidget(Button.builder(this.defaults, button -> this.resetSection()).bounds(left, bottom, third, BUTTON_HEIGHT).build());
        this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> this.cancel())
                .bounds(left + third + gap, bottom, third, BUTTON_HEIGHT).build());
        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> this.done())
                .bounds(right - third, bottom, third, BUTTON_HEIGHT).build());
        this.refresh();
    }

    /** In a small window nothing else says what the section belongs to. */
    private Component fullName() {
        Section shown = this.sections.get(this.section);
        return shown.group() == null ? shown.name() : shown.group().copy().append(": ").append(shown.name());
    }

    /** All changes stay. A mod may have something to say about them before the screen closes. */
    protected void done() {
        this.returnToParent();
    }

    private void showSection(int index) {
        this.section = index;
        this.rowArea.setScroll(0);
        this.rebuildWidgets();
    }

    // --- Values ---

    private static List<Setting<?>> settings(Section section) {
        return section.rows().stream().<Setting<?>>map(Row::setting).filter(Objects::nonNull).toList();
    }

    /**
     * Changes several values and then saves each file once. Saved one by one, the file could be read again in between, and the
     * values that were changed meanwhile would be lost.
     */
    private void write(List<Setting<?>> settings, Predicate<Setting<?>> change) {
        Set<Runnable> savers = new LinkedHashSet<>();
        for (Setting<?> setting : settings) {
            if (change.test(setting)) {
                savers.add(setting.saver());
            }
        }
        savers.forEach(Runnable::run);
        this.refresh();
    }

    private void resetSection() {
        this.write(settings(this.sections.get(this.section)), Setting::writeDefault);
    }

    private void cancel() {
        this.write(this.sections.stream().flatMap(s -> settings(s).stream()).toList(), Setting::writeOpened);
        this.returnToParent();
    }

    private void refresh() {
        this.sections.forEach(s -> s.rows().forEach(Row::refresh));
    }

    @Override
    public void tick() {
        this.sections.forEach(s -> settings(s).forEach(Setting::checkOutside));
        this.refresh();
    }

    /** Esc. */
    @Override
    public void onClose() {
        this.cancel();
    }

    // --- Input ---

    /** From one field to the next in the same area: vanilla would first take the focus from the area, and with it from the new field. */
    @Override
    public void setFocused(@Nullable GuiEventListener listener) {
        if (listener == null || listener != this.getFocused()) {
            super.setFocused(listener);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        if (!handled) {
            this.clearFocus();
        }
        return handled;
    }

    /** A clicked button would stay highlighted like the chosen section; only a text field needs to keep the focus. */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean handled = super.mouseReleased(mouseX, mouseY, button);
        GuiEventListener focused = this.getFocused();
        while (focused instanceof ContainerEventHandler container && container.getFocused() != null) {
            focused = container.getFocused();
        }
        if (focused != null && !(focused instanceof EditBox)) {
            this.clearFocus();
        }
        return handled;
    }

    // --- Drawing ---

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (this.minecraft.level == null) {
            this.renderPanorama(guiGraphics, partialTick);
        }
        this.renderBlurredBackground(partialTick);
        int x = this.panelX;
        int y = this.panelY;
        guiGraphics.fill(x, y, x + this.panelWidth, y + this.panelHeight, PANEL);
        guiGraphics.renderOutline(x, y, this.panelWidth, this.panelHeight, PANEL_BORDER);
        int left = x + PAD;
        int right = x + this.panelWidth - PAD;
        int lineBottom = y + this.panelHeight - PAD - BUTTON_HEIGHT - 5;
        guiGraphics.fill(left, y + TITLE_HEIGHT, right, y + TITLE_HEIGHT + 1, LINE);
        guiGraphics.fill(left, lineBottom, right, lineBottom + 1, LINE);

        int titleWidth = ICON_SIZE + 4 + this.font.width(this.title);
        int titleX = x + (this.panelWidth - titleWidth) / 2;
        // The icon is always drawn smaller than it is.
        this.minecraft.getTextureManager().getTexture(this.icon).setFilter(true, false);
        guiGraphics.blit(this.icon, titleX, y + 5, ICON_SIZE, ICON_SIZE, 0, 0, 1, 1, 1, 1);
        guiGraphics.drawString(this.font, this.title, titleX + ICON_SIZE + 4, y + 9, TITLE);
        if (this.wide) {
            int lineX = left + SECTION_WIDTH + 8;
            guiGraphics.fill(lineX, y + TITLE_HEIGHT + 5, lineX + 1, lineBottom - 4, LINE);
            guiGraphics.drawString(this.font, this.sections.get(this.section).name(), this.contentX, y + TITLE_HEIGHT + 10, HEADING);
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        List<Component> tooltip = this.rowArea.tooltip(mouseX, mouseY);
        if (tooltip != null) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            tooltip.forEach(line -> lines.addAll(this.font.split(line, Math.min(TOOLTIP_WIDTH, this.width - 24))));
            this.setTooltipForNextRenderPass(lines);
        }
    }

    /** A word above the sections on the left that belong together. */
    private static final class GroupRow extends Row {
        private static final int HEIGHT = 14;
        private final Component name;
        private int x;
        private int y;

        private GroupRow(Component name) {
            this.name = name;
        }

        @Override
        protected int height() {
            return HEIGHT;
        }

        @Override
        protected List<? extends AbstractWidget> widgets() {
            return List.of();
        }

        @Override
        protected void place(int x, int y, int width) {
            this.x = x;
            this.y = y;
        }

        @Override
        protected void render(GuiGraphics guiGraphics, Font font, int mouseX, int mouseY, float partialTick) {
            guiGraphics.drawString(font, this.name, this.x + 1, this.y + 3, TEXT_GRAY);
        }
    }

    /** A button on the left that shows its section. */
    private final class SectionRow extends Row {
        private final Button button;

        private SectionRow(int index) {
            this.button = new SectionButton(index);
        }

        @Override
        protected int height() {
            return SECTION_STEP;
        }

        @Override
        protected List<? extends AbstractWidget> widgets() {
            return List.of(this.button);
        }

        @Override
        protected void place(int x, int y, int width) {
            this.button.setPosition(x, y);
            this.button.setWidth(width);
        }

        @Override
        protected void render(GuiGraphics guiGraphics, Font font, int mouseX, int mouseY, float partialTick) {
            this.button.render(guiGraphics, mouseX, mouseY, partialTick);
        }
    }

    private final class SectionButton extends Button {
        private static final int CHOSEN = 0x605080D0;
        private final int index;

        private SectionButton(int index) {
            super(0, 0, SECTION_WIDTH, BUTTON_HEIGHT, SettingsScreen.this.sections.get(index).name(), button -> SettingsScreen.this.showSection(index), DEFAULT_NARRATION);
            this.index = index;
        }

        @Override
        protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(guiGraphics, mouseX, mouseY, partialTick);
            if (this.index == SettingsScreen.this.section) {
                guiGraphics.fill(this.getX() + 1, this.getY() + 1, this.getRight() - 1, this.getBottom() - 1, CHOSEN);
                guiGraphics.renderOutline(this.getX(), this.getY(), this.getWidth(), this.getHeight(), 0xFFFFFFFF);
                this.renderString(guiGraphics, SettingsScreen.this.font, TITLE);
            }
        }
    }
}
