package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.Styles;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;

/** The trade window and the editor: the same size and the same places, with or without the hotbar below the inventory. */
public abstract class MerchantWindow extends ItemWindow<MerchantMenu> {
    static final int HEIGHT = 186;
    /** What the hotbar adds to the height: a row and the gap above it. */
    static final int HOTBAR_HEIGHT = 22;

    /** How long the name of a waiting player is shown, in ticks. */
    private static final int WAITING_TICKS = 120;

    @Nullable
    private Component waiting;
    private int waitingTicks;

    MerchantWindow(MerchantMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    static boolean showsHotbar() {
        return Styles.showsHotbar();
    }

    /** How much higher the window is than without the hotbar; the list on the left grows by it. */
    static int extraHeight() {
        return showsHotbar() ? HOTBAR_HEIGHT : 0;
    }

    @Override
    int windowHeight() {
        return HEIGHT + extraHeight();
    }

    /** Another player would like to have the merchant. */
    public void showWaiting(Component text) {
        waiting = text;
        waitingTicks = WAITING_TICKS;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (waitingTicks > 0 && --waitingTicks == 0) waiting = null;
    }

    /** In small letters above the inventory on the right, where nothing else is. Names in other alphabets need the font of the game. */
    void waiting(GuiGraphics graphics, Style style) {
        if (waiting == null) return;
        int y = TradeScreen.INVENTORY_Y - 9 + offsets.headings(), right = freeUntil(TradeScreen.INVENTORY_X + 162, y);
        String text = waiting.getString();
        if (TinyFont.canWrite(text)) TinyFont.draw(graphics, text, right - TinyFont.width(text), y + 2, style.color(StyleColor.TEXT));
        else graphics.drawString(font, text, right - font.width(text), y, style.color(StyleColor.TEXT), style.textShadow());
    }

    int scrollTrack() {
        return TradeScreen.SCROLL_TRACK + extraHeight();
    }
}
