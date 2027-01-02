package com.drehverschluss.tradescope.client.config;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Rows of any height below each other, with a scroll bar if they do not fit. Nothing outside the area is drawn or takes clicks. */
final class ScrollArea extends AbstractContainerEventHandler implements Renderable, NarratableEntry {
    private static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
    private static final ResourceLocation SCROLLER_BACKGROUND = ResourceLocation.withDefaultNamespace("widget/scroller_background");
    private static final int SCROLLER_WIDTH = 6;
    private static final int SCROLLER_GAP = 4;
    private static final int MIN_SCROLLER_HEIGHT = 16;
    private static final int WHEEL_STEP = 14;

    private final Font font;
    private List<? extends Row> rows = List.of();
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private int x;
    private int y;
    private int width;
    private int height;
    private double scroll;
    private boolean draggingScroller;
    private double dragOffset;

    ScrollArea(Font font) {
        this.font = font;
    }

    void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.setScroll(this.scroll);
    }

    void setRows(List<? extends Row> rows) {
        this.setFocused((GuiEventListener) null);
        this.rows = rows;
        this.widgets.clear();
        rows.forEach(row -> this.widgets.addAll(row.widgets()));
        this.draggingScroller = false;
        this.setScroll(0);
    }

    double scroll() {
        return this.scroll;
    }

    void setScroll(double scroll) {
        this.scroll = Mth.clamp(scroll, 0, Math.max(0, this.contentHeight() - this.height));
        this.placeRows();
    }

    private int contentHeight() {
        return this.rows.stream().mapToInt(Row::height).sum();
    }

    private boolean scrolls() {
        return this.contentHeight() > this.height;
    }

    private int rowWidth() {
        return this.scrolls() ? this.width - SCROLLER_WIDTH - SCROLLER_GAP : this.width;
    }

    private void placeRows() {
        int rowY = this.y - (int) this.scroll;
        for (Row row : this.rows) {
            row.place(this.x, rowY, this.rowWidth());
            rowY += row.height();
        }
    }

    // --- Drawing ---

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.placeRows();
        boolean inside = this.isMouseOver(mouseX, mouseY) && !this.draggingScroller;
        int rowMouseX = inside ? mouseX : Integer.MIN_VALUE / 2;
        int rowMouseY = inside ? mouseY : Integer.MIN_VALUE / 2;
        guiGraphics.enableScissor(this.x, this.y, this.x + this.width, this.y + this.height);
        int rowY = this.y - (int) this.scroll;
        for (Row row : this.rows) {
            if (rowY < this.y + this.height && rowY + row.height() > this.y) {
                row.render(guiGraphics, this.font, rowMouseX, rowMouseY, partialTick);
            }
            rowY += row.height();
        }
        guiGraphics.disableScissor();
        if (this.scrolls()) {
            int scrollerX = this.x + this.width - SCROLLER_WIDTH;
            guiGraphics.blitSprite(SCROLLER_BACKGROUND, scrollerX, this.y, SCROLLER_WIDTH, this.height);
            guiGraphics.blitSprite(SCROLLER, scrollerX, this.scrollerY(), SCROLLER_WIDTH, this.scrollerHeight());
        }
    }

    /** The tooltip of the row under the mouse. */
    @Nullable
    List<Component> tooltip(double mouseX, double mouseY) {
        if (!this.isMouseOver(mouseX, mouseY) || this.draggingScroller || mouseX >= this.x + this.rowWidth()) {
            return null;
        }
        int rowY = this.y - (int) this.scroll;
        for (Row row : this.rows) {
            if (mouseY >= rowY && mouseY < rowY + row.height()) {
                return row.tooltip(mouseX, mouseY);
            }
            rowY += row.height();
        }
        return null;
    }

    private int scrollerHeight() {
        return Mth.clamp(this.height * this.height / Math.max(1, this.contentHeight()), MIN_SCROLLER_HEIGHT, this.height);
    }

    private int scrollerY() {
        int way = this.contentHeight() - this.height;
        return this.y + (way <= 0 ? 0 : (int) (this.scroll * (this.height - this.scrollerHeight()) / way));
    }

    // --- Input ---

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return mouseX >= this.x && mouseX < this.x + this.width && mouseY >= this.y && mouseY < this.y + this.height;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!this.isMouseOver(mouseX, mouseY)) {
            return false;
        }
        if (button == 0 && this.scrolls() && mouseX >= this.x + this.width - SCROLLER_WIDTH) {
            boolean onScroller = mouseY >= this.scrollerY() && mouseY < this.scrollerY() + this.scrollerHeight();
            this.dragOffset = onScroller ? mouseY - this.scrollerY() : this.scrollerHeight() / 2.0;
            this.draggingScroller = true;
            this.setFocused((GuiEventListener) null);
            this.dragScroller(mouseY);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void dragScroller(double mouseY) {
        int way = this.height - this.scrollerHeight();
        this.setScroll(way <= 0 ? 0 : (mouseY - this.dragOffset - this.y) * (this.contentHeight() - this.height) / way);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.draggingScroller) {
            this.dragScroller(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.draggingScroller) {
            this.draggingScroller = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** The wheel only scrolls. Passed on, it would change the value of the button that happens to be under the mouse. */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        this.setScroll(this.scroll - scrollY * WHEEL_STEP);
        return true;
    }

    /** Going through the controls with the keyboard scrolls along. */
    @Override
    @Nullable
    public ComponentPath nextFocusPath(FocusNavigationEvent event) {
        ComponentPath path = super.nextFocusPath(event);
        if (path instanceof ComponentPath.Path next && next.childPath().component() instanceof AbstractWidget widget) {
            if (widget.getY() < this.y) {
                this.setScroll(this.scroll - (this.y - widget.getY()) - 1);
            } else if (widget.getBottom() > this.y + this.height) {
                this.setScroll(this.scroll + widget.getBottom() - this.y - this.height + 1);
            }
        }
        return path;
    }

    @Override
    public void setFocused(boolean focused) {
        // Without this a text field keeps its cursor when something outside the area is clicked.
        if (!focused) {
            this.setFocused((GuiEventListener) null);
        }
    }

    @Override
    public List<? extends GuiEventListener> children() {
        return this.widgets;
    }

    @Override
    public ScreenRectangle getRectangle() {
        return new ScreenRectangle(this.x, this.y, this.width, this.height);
    }

    // --- Narrator ---

    @Override
    public NarrationPriority narrationPriority() {
        return this.getFocused() != null ? NarrationPriority.FOCUSED
                : this.widgets.stream().anyMatch(AbstractWidget::isHovered) ? NarrationPriority.HOVERED : NarrationPriority.NONE;
    }

    @Override
    public void updateNarration(NarrationElementOutput output) {
        for (AbstractWidget widget : this.widgets) {
            if (widget == this.getFocused() || (this.getFocused() == null && widget.isHovered())) {
                widget.updateNarration(output);
                return;
            }
        }
    }
}
