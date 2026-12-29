package com.drehverschluss.tradescope.client.screen;

import net.minecraft.client.gui.components.AbstractWidget;
import com.drehverschluss.tradescope.api.TradescopeMoney;
import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;

/** The purse in the inventory of the game: a small picture beside the button of the recipe book, with the same window as in a trade. Only with coins, and not in creative mode. */
public final class InventoryPurse {
    /** In the window of the game, where nothing else is. If a button of another mod is there already, the next place. */
    private static final int[][] PLACES = {{151, 62}, {151, 48}, {133, 62}, {133, 48}};
    /** In front of the slots and their numbers, but behind the item at the mouse. */
    private static final int DEPTH = 340;
    /** Below this width the recipe book covers the whole inventory. */
    private static final int NARROW = 379;
    private static final PurseWindow WINDOW = new PurseWindow();
    /** The click belonged to the purse, so nobody else may hear that the button was let go. */
    private static boolean pressed;

    private InventoryPurse() {}

    private static boolean isShown(Screen screen) {
        return screen instanceof InventoryScreen inventory && ClientServices.CLIENT.purseButton() && !TradescopeMoney.isShownElsewhere() && ClientPurse.isThere()
            && !(inventory.getRecipeBookComponent().isVisible() && screen.width < NARROW);
    }

    /** Does the small window of a purse lie here? Then there is no slot for anybody, also not for other mods. */
    public static boolean covers(Screen screen, double mouseX, double mouseY) {
        if (screen instanceof TradeScreen trade) return trade.isPurseAt(mouseX, mouseY);
        if (screen instanceof StallScreen stall) return stall.isPurseAt(mouseX, mouseY);
        if (screen instanceof SwapScreen swap) return swap.isPurseAt(mouseX, mouseY);
        return isShown(screen) && WINDOW.covers(mouseX, mouseY);
    }

    public static void closed() {
        WINDOW.close();
        pressed = false;
    }

    private static boolean onBag(Screen screen, Rect2i area, double mouseX, double mouseY) {
        int[] place = place(screen, area);
        return ItemWindow.inside(mouseX, mouseY, area.getX() + place[0] - 1, area.getY() + place[1] - 1, 18, 18);
    }

    /** Many mods put small buttons for sorting here, and nobody could click them below the purse. */
    static int[] place(Screen screen, Rect2i area) {
        for (int[] place : PLACES) {
            int x = area.getX() + place[0], y = area.getY() + place[1];
            if (screen.children().stream().noneMatch(one -> one instanceof AbstractWidget button && button.visible && button.getX() < x + 16 && x < button.getX() + button.getWidth() && button.getY() < y + 16 && y < button.getY() + button.getHeight())) return place;
        }
        return PLACES[0];
    }

    /** @param area the window of the game, it moves with the recipe book */
    public static void render(GuiGraphics graphics, Screen screen, Rect2i area, int mouseX, int mouseY, float partialTick) {
        if (!isShown(screen)) return;
        int[] place = place(screen, area);
        open(area, place);
        boolean onBag = onBag(screen, area, mouseX, mouseY) && !WINDOW.covers(mouseX, mouseY);
        PurseWindow.bag(graphics, Styles.active(), area.getX() + place[0], area.getY() + place[1], onBag || WINDOW.isOpen());
        WINDOW.render(graphics, mouseX, mouseY, partialTick, DEPTH);
        List<Component> hint = onBag ? List.of(Hints.text("purse"), Coins.text(Currency.current(), ClientPurse.wallet().money()), Hints.muted(Hints.text("purse.open"))) : null;
        if (WINDOW.covers(mouseX, mouseY)) WINDOW.drawHint(graphics, mouseX, mouseY);
        if (hint != null) graphics.renderComponentTooltip(Minecraft.getInstance().font, Hints.wrap(hint, mouseX, screen.width), mouseX, mouseY);
    }

    private static void open(Rect2i area, int[] place) {
        WINDOW.place(area.getX() + area.getWidth() - 7 - PurseWindow.WIDTH, area.getY() + place[1] + 16 + PurseWindow.GAP + 1, area.getX() + place[0] + 8);
    }

    /** True if nobody else may have this click. */
    public static boolean clicked(Screen screen, Rect2i area, double mouseX, double mouseY, int button) {
        pressed = false;
        if (!isShown(screen)) return false;
        open(area, place(screen, area));
        if (button == 0 && onBag(screen, area, mouseX, mouseY) && !WINDOW.covers(mouseX, mouseY)) WINDOW.toggle();
        else if (WINDOW.isOpen()) WINDOW.clicked(mouseX, mouseY, button);
        else return false;
        return pressed = true;
    }

    /** The same for the end of that click: with an item at the mouse it would be dropped otherwise. */
    public static boolean released() {
        boolean own = pressed;
        pressed = false;
        return own;
    }

    public static boolean isPressed() {
        return pressed;
    }

    public static boolean scrolled(Screen screen, double mouseX, double mouseY, double notches) {
        if (!isShown(screen) || !WINDOW.covers(mouseX, mouseY)) return false;
        WINDOW.scrolled(mouseY, notches);
        return true;
    }

    /** Digits go into the small window, and Escape only closes that. */
    public static boolean key(Screen screen, int keyCode) {
        return isShown(screen) && WINDOW.key(keyCode);
    }
}
