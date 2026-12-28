package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.text;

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
import net.minecraft.world.item.ItemStack;

/** The own inventory at the bottom of a window for patterns, and what is at the mouse pointer: only a picture of an item, the inventory never changes. Places are relative to the window. */
final class PatternHand {
    private static final int COLUMNS = 9, ROWS = 3, HOTBAR = 9, NOWHERE = -1, IN_LIST = -2, CLICK_DISTANCE = 8;

    private final ItemWindow<?> window;
    private ItemStack held = ItemStack.EMPTY;
    private int from = NOWHERE, pressedSlot = NOWHERE, pressedButton;
    private boolean fromList;
    private double pressedX, pressedY;
    /** Shows the hotbar in the place of the inventory, as long as there is no room for both. */
    private boolean hotbar;

    PatternHand(ItemWindow<?> window) {
        this.window = window;
    }

    private static ItemStack there(int slot) {
        return Minecraft.getInstance().player.getInventory().getItem(slot);
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    private static boolean showsBoth() {
        return MerchantWindow.showsHotbar();
    }

    void init() {
        if (showsBoth()) hotbar = false;
    }

    boolean isEmpty() {
        return held.isEmpty();
    }

    void putBack() {
        held = ItemStack.EMPTY;
        from = NOWHERE;
        fromList = false;
    }

    private void take(int slot, boolean half) {
        putBack();
        ItemStack stack = there(slot);
        if (stack.isEmpty()) return;
        held = stack.copyWithCount(half ? Math.ceilDiv(stack.getCount(), 2) : stack.getCount());
        from = slot;
    }

    /** With its number key. */
    void takeHotbar(int slot) {
        take(slot, false);
    }

    /** Out of the list of another mod, in coordinates of the window. */
    void hold(ItemStack stack, double x, double y, int button) {
        putBack();
        if (stack.isEmpty()) return;
        held = stack.copy();
        fromList = true;
        pressedSlot = IN_LIST;
        pressedButton = button;
        pressedX = x;
        pressedY = y;
    }

    // ---------------------------------------------------------------- places

    int slotAt(double x, double y) {
        if (showsBoth() && ItemWindow.inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS * 18, 18)) return (int) (x - TradeScreen.INVENTORY_X) / 18;
        if (!ItemWindow.inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS * 18, ROWS * 18)) return NOWHERE;
        int slot = (int) (x - TradeScreen.INVENTORY_X) / 18 + (int) (y - TradeScreen.INVENTORY_Y) / 18 * COLUMNS;
        return !hotbar ? slot + HOTBAR : slot < HOTBAR ? slot : NOWHERE;
    }

    private static int slotX(int slot) {
        return TradeScreen.INVENTORY_X + slot % COLUMNS * 18;
    }

    private static int slotY(int slot) {
        return slot < HOTBAR ? showsBoth() ? TradeScreen.HOTBAR_Y : TradeScreen.INVENTORY_Y : TradeScreen.INVENTORY_Y + (slot / COLUMNS - 1) * 18;
    }

    /** Without what is at the pointer. */
    private ItemStack shown(int slot) {
        ItemStack stack = there(slot);
        if (slot != from || held.isEmpty() || !ItemStack.isSameItemSameComponents(stack, held)) return stack;
        return stack.getCount() <= held.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - held.getCount());
    }

    @Nullable
    ItemWindow.ShownItem itemAt(double x, double y) {
        int slot = slotAt(x, y);
        ItemStack stack = slot < 0 ? ItemStack.EMPTY : shown(slot);
        return stack.isEmpty() ? null : new ItemWindow.ShownItem(stack, window.margin + slotX(slot) + 1, window.margin + slotY(slot) + 1);
    }

    private int tabX() {
        return TradeScreen.INVENTORY_X + 1 + font().width(text("editor.inventory")) + 10;
    }

    private int tabsY() {
        return TradeScreen.INVENTORY_Y - 9 + window.offsets.headings();
    }

    /** 0 for the inventory, 1 for the hotbar, -1 for none of the two words. */
    private int tabAt(double x, double y) {
        if (showsBoth() || !ItemWindow.inside(x, y, TradeScreen.INVENTORY_X, tabsY() - 1, COLUMNS * 18, 9)) return -1;
        return x < TradeScreen.INVENTORY_X + 1 + font().width(text("editor.inventory")) ? 0 : x >= tabX() && x < tabX() + font().width(text("editor.hotbar")) ? 1 : -1;
    }

    @Nullable
    List<Component> hint(double x, double y) {
        return tabAt(x, y) == 1 ? List.of(text("editor.hint.hotbar")) : null;
    }

    // ---------------------------------------------------------------- mouse

    private static ItemTarget at(List<ItemTarget> targets, double mouseX, double mouseY) {
        return targets.stream().filter(target -> target.contains(mouseX, mouseY)).findFirst().orElse(null);
    }

    private void drop(ItemTarget target, boolean one) {
        target.acceptor().put(held.copy(), one ? Amount.ONE : fromList ? Amount.LISTED : Amount.ALL);
        putBack();
    }

    /**
     * True if the click was for the inventory or for what is at the pointer.
     *
     * @param targets where it fits, in coordinates of the screen
     * @param quick   what a click with Shift does
     */
    boolean click(double mouseX, double mouseY, int button, List<ItemTarget> targets, java.util.function.Consumer<ItemStack> quick) {
        double x = mouseX - window.left, y = mouseY - window.top;
        if (tabAt(x, y) >= 0) {
            hotbar = tabAt(x, y) == 1;
            return true;
        }
        int slot = slotAt(x, y);
        if (!held.isEmpty()) {
            ItemTarget target = at(targets, mouseX, mouseY);
            if (target != null) drop(target, button == 1);
            else if (slot >= 0 && slot != from) take(slot, button == 1);
            else putBack();
            return true;
        }
        if (slot < 0) return false;
        if (net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
            if (!there(slot).isEmpty()) quick.accept(there(slot).copy());
            return true;
        }
        take(slot, button == 1);
        pressedSlot = slot;
        pressedButton = button;
        return true;
    }

    /** Letting go somewhere else than where the click has started: the item was dragged there. */
    void release(double mouseX, double mouseY, int button, List<ItemTarget> targets) {
        int pressed = pressedSlot;
        pressedSlot = NOWHERE;
        double x = mouseX - window.left, y = mouseY - window.top;
        if (pressed == NOWHERE || button != pressedButton || held.isEmpty() || (pressed == IN_LIST ? Math.hypot(x - pressedX, y - pressedY) < CLICK_DISTANCE : slotAt(x, y) == pressed)) return;
        ItemTarget target = at(targets, mouseX, mouseY);
        if (target != null) drop(target, false);
        putBack();
    }

    // ---------------------------------------------------------------- drawing

    void draw(GuiGraphics graphics, Style style, int x, int y) {
        boolean both = showsBoth();
        if (both) window.label(graphics, style, text("editor.inventory"), TradeScreen.INVENTORY_X + 1, tabsY(), 160);
        for (int tab = 0; tab < 2 && !both; tab++) {
            graphics.drawString(font(), text(tab == 0 ? "editor.inventory" : "editor.hotbar"), tab == 0 ? TradeScreen.INVENTORY_X + 1 : tabX(), tabsY(),
                style.color(hotbar == (tab == 1) || tabAt(x, y) == tab ? StyleColor.TEXT : StyleColor.PRICE_OLD), style.textShadow());
        }
        ItemWindow.slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS, hotbar ? 1 : ROWS);
        if (both) ItemWindow.slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS, 1);
        for (int slot = both || hotbar ? 0 : HOTBAR; slot < (hotbar ? HOTBAR : HOTBAR + COLUMNS * ROWS); slot++) {
            ItemStack stack = shown(slot);
            if (!stack.isEmpty()) window.item(graphics, stack, stack.getCount(), null, slotX(slot) + 1, slotY(slot) + 1);
            if (ItemWindow.inside(x, y, slotX(slot), slotY(slot), 18, 18)) ItemWindow.highlight(graphics, slotX(slot) + 1, slotY(slot) + 1);
        }
    }

    /** At the mouse pointer, in coordinates of the screen. */
    void drawHeld(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 370); // in front of everything, like the item at the pointer in the game
        graphics.renderItem(held, mouseX - 8, mouseY - 8);
        graphics.renderItemDecorations(font(), held, mouseX - 8, mouseY - 8);
        graphics.pose().popPose();
    }
}
