package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.items.ItemTarget;
import com.drehverschluss.tradescope.client.screen.ItemWindow.ShownItem;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.network.stall.StallView;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** One page of {@link StallScreen}. All places are relative to the window. It keeps what is not saved yet while another page is shown. */
abstract class StallPage {
    final StallScreen window;

    StallPage(StallScreen window) {
        this.window = window;
    }

    /** Its background in a style file, without the end for the hotbar. */
    abstract String picture();

    /** Another background than the one of {@link #picture}, null for none. */
    @Nullable
    ResourceLocation background(Style style) {
        return null;
    }

    abstract void init();

    /** Before every frame and every click. */
    void update() {}

    void tick() {}

    /** The server has dealt with a request. */
    void answered(StallView view) {}

    boolean isChanged() {
        return false;
    }

    void save() {}

    abstract void draw(GuiGraphics graphics, Style style, int headings, int x, int y);

    /** In front of the buttons. */
    void drawFront(GuiGraphics graphics, Style style, int x, int y) {}

    /** Is something open there that lies over everything else? */
    boolean covers(double x, double y) {
        return false;
    }

    /** What is open, in front of everything else. */
    void drawOpen(GuiGraphics graphics, int x, int y) {}

    /** A letter for something this page writes itself. */
    boolean type(char letter, int modifiers) {
        return false;
    }

    /** The server knows other properties of items now. */
    void propertiesChanged() {}

    /** An item at the mouse pointer, in coordinates of the screen. True: there is one, so no tooltip. */
    boolean drawPointer(GuiGraphics graphics, int mouseX, int mouseY) {
        return false;
    }

    /** The item in a place and the upper left corner of the place. */
    @Nullable
    ShownItem itemAt(int x, int y) {
        return null;
    }

    @Nullable
    abstract List<Component> hint(int x, int y);

    /** The same for something with a price, comes first. */
    @Nullable
    PriceTag tag(int x, int y) {
        return null;
    }

    /** The list that lies over this page. */
    @Nullable
    Dropdown openList() {
        return null;
    }

    /** A slot of the inventory, or a place outside of the window: the game deals with a click there. */
    boolean leavesToGame(double x, double y) {
        return false;
    }

    /** While an item of the inventory is at the mouse. */
    @Nullable
    List<Component> hintInHand(int x, int y) {
        return null;
    }

    /** On anything that is no button and no field. */
    void click(double x, double y, int button) {}

    /** True if the page does something with it. */
    boolean drag(double x, double y) {
        return false;
    }

    void release(double x, double y, int button) {}

    void wheel(double x, double y, double notches) {}

    boolean key(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    /** Places for patterns from a list of all items, relative to the window. Never a place for something real. */
    List<ItemTarget> patternPlaces() {
        return List.of();
    }

    boolean isHolding() {
        return false;
    }

    /** A pattern from a list goes to the pointer, empty: what is there goes back. In coordinates of the window. */
    void hold(ItemStack stack, double x, double y, int button) {}

    boolean isWriting() {
        return false;
    }

    /** After every click, also on a button. */
    void clicked() {}
}
