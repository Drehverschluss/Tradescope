package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTarget;
import com.drehverschluss.tradescope.client.items.ItemTarget.Amount;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * For a window in which every place outside of the inventory is only a note: where the slots of the own inventory lie, and what becomes of a click with something at the mouse. An item of the player
 * stays in the hand whatever it is put on. Something out of a list of another mod is only a picture, it exists in this window alone. Places are relative to the window.
 */
final class PatternHand {
    private static final int COLUMNS = 9, ROWS = 3, HOTBAR = 9, NONE = -1, CLICK_DISTANCE = 8;

    private final ItemWindow<?> window;
    /** Out of a list. */
    private ItemStack pattern = ItemStack.EMPTY;
    private int pressedButton = NONE;
    private double pressedX, pressedY;
    /** Shows the hotbar in the place of the inventory, as long as there is no room for both. */
    private boolean hotbar;

    PatternHand(ItemWindow<?> window) {
        this.window = window;
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    private static boolean showsBoth() {
        return MerchantWindow.showsHotbar();
    }

    /** Is there nothing out of a list at the mouse? */
    boolean isEmpty() {
        return pattern.isEmpty();
    }

    void putBack() {
        pattern = ItemStack.EMPTY;
    }

    /** Out of the list of another mod, in coordinates of the screen. Never together with a real item. */
    void hold(ItemStack stack, double mouseX, double mouseY, int button) {
        pattern = window.hand.isEmpty() ? stack.copy() : ItemStack.EMPTY;
        pressedButton = button;
        pressedX = mouseX;
        pressedY = mouseY;
    }

    // ---------------------------------------------------------------- the slots

    void init() {
        if (showsBoth()) hotbar = false;
        placeSlots();
    }

    /** Everything the player does not see is out of reach. */
    private void placeSlots() {
        Inventory inventory = Minecraft.getInstance().player.getInventory();
        for (Slot slot : window.getMenu().slots) {
            int i = slot.container == inventory ? slot.getContainerSlot() : NONE;
            boolean shown = i >= 0 && (i < HOTBAR ? hotbar || showsBoth() : i < HOTBAR + COLUMNS * ROWS && !hotbar);
            slot.x = shown ? window.margin + TradeScreen.INVENTORY_X + i % COLUMNS * 18 + 1 : ItemWindow.HIDDEN;
            slot.y = shown ? window.margin + 1 + (i >= HOTBAR ? TradeScreen.INVENTORY_Y + (i / COLUMNS - 1) * 18 : showsBoth() ? TradeScreen.HOTBAR_Y : TradeScreen.INVENTORY_Y) : ItemWindow.HIDDEN;
        }
    }

    private boolean isOnSlot(double x, double y) {
        return ItemWindow.inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS * 18, (hotbar ? 1 : ROWS) * 18) || showsBoth() && ItemWindow.inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS * 18, 18);
    }

    /** Is a click there the business of the game: on a slot, or outside of the window, where it throws away what is at the mouse? A click with a pattern only puts that away. */
    boolean leavesToGame(double x, double y) {
        return isEmpty() && (isOnSlot(x, y) || !ItemWindow.inside(x, y, -window.margin, -window.margin, ItemWindow.WIDTH + 2 * window.margin, window.windowHeight() + 2 * window.margin));
    }

    private int tabX() {
        return TradeScreen.INVENTORY_X + 1 + font().width(text("editor.inventory")) + 10;
    }

    int tabsY() {
        return TradeScreen.INVENTORY_Y - 9 + window.offsets.headings();
    }

    /** 0 for the inventory, 1 for the hotbar, -1 for none of the two words. */
    private int tabAt(double x, double y) {
        if (showsBoth() || !ItemWindow.inside(x, y, TradeScreen.INVENTORY_X, tabsY() - 1, COLUMNS * 18, 9)) return NONE;
        return x < TradeScreen.INVENTORY_X + 1 + font().width(text("editor.inventory")) ? 0 : x >= tabX() && x < tabX() + font().width(text("editor.hotbar")) ? 1 : NONE;
    }

    @Nullable
    List<Component> hint(double x, double y) {
        return tabAt(x, y) == 1 ? List.of(text("editor.hint.hotbar")) : null;
    }

    // ---------------------------------------------------------------- mouse

    @Nullable
    private static ItemTarget at(List<ItemTarget> targets, double mouseX, double mouseY) {
        return targets.stream().filter(target -> target.contains(mouseX, mouseY)).findFirst().orElse(null);
    }

    private void drop(ItemTarget target, boolean one) {
        boolean real = isEmpty();
        target.acceptor().put(real ? window.hand.held().copy() : pattern.copy(), one ? Amount.ONE : real ? Amount.ALL : Amount.LISTED);
        if (real) return;
        if (one) pattern.shrink(1);
        else putBack();
    }

    /** A click on one of the two words above the inventory. False if there is none. */
    boolean clickTab(double x, double y) {
        int tab = tabAt(x, y);
        if (tab < 0) return false;
        hotbar = tab == 1;
        placeSlots();
        return true;
    }

    /**
     * A click with something at the mouse: with the left button all of it is noted down, with the right one a single piece. False if the click was not for that.
     *
     * @param targets where it can be noted down, in coordinates of the screen
     */
    boolean click(double mouseX, double mouseY, int button, List<ItemTarget> targets) {
        if (isEmpty() && window.hand.isEmpty()) return false;
        ItemTarget target = at(targets, mouseX, mouseY);
        if (target != null) {
            drop(target, button == 1);
            return true;
        }
        if (isEmpty()) return false;
        putBack();
        return true;
    }

    /** Letting go of a pattern somewhere else than in the list where the click has started: it was dragged there. */
    void release(double mouseX, double mouseY, int button, List<ItemTarget> targets) {
        int pressed = pressedButton;
        pressedButton = NONE;
        if (button != pressed || isEmpty() || Math.hypot(mouseX - pressedX, mouseY - pressedY) < CLICK_DISTANCE) return;
        ItemTarget target = at(targets, mouseX, mouseY);
        if (target != null) drop(target, false);
        putBack();
    }

    // ---------------------------------------------------------------- drawing

    /** The places of the inventory and the words above it. The game draws the items. */
    void draw(GuiGraphics graphics, Style style, int x, int y) {
        boolean both = showsBoth();
        if (both) window.label(graphics, style, text("editor.inventory"), TradeScreen.INVENTORY_X + 1, tabsY(), 160);
        for (int tab = 0; tab < 2 && !both; tab++) {
            graphics.drawString(font(), text(tab == 0 ? "editor.inventory" : "editor.hotbar"), tab == 0 ? TradeScreen.INVENTORY_X + 1 : tabX(), tabsY(),
                style.color(hotbar == (tab == 1) || tabAt(x, y) == tab ? StyleColor.TEXT : StyleColor.PRICE_OLD), style.textShadow());
        }
        ItemWindow.slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS, hotbar ? 1 : ROWS);
        if (both) ItemWindow.slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS, 1);
    }

    /** The places the item at the mouse can be noted down in. For {@code renderLabels}. */
    void glow(GuiGraphics graphics, List<ItemTarget> targets, int mouseX, int mouseY) {
        if (isEmpty() && window.hand.isEmpty() && !ItemLists.isDragging()) return;
        graphics.pose().pushPose();
        graphics.pose().translate(window.margin - window.left, window.margin - window.top, 300);
        ItemTarget.glow(graphics, targets, mouseX, mouseY);
        graphics.pose().popPose();
    }

    /** The pattern at the mouse, in coordinates of the screen. The game draws a real item. */
    void drawPattern(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 370); // in front of everything, like the item at the pointer in the game
        graphics.renderItem(pattern, mouseX - 8, mouseY - 8);
        graphics.renderItemDecorations(font(), pattern, mouseX - 8, mouseY - 8);
        graphics.pose().popPose();
    }
}
