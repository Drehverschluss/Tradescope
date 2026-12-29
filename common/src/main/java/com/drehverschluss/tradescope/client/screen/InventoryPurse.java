package com.drehverschluss.tradescope.client.screen;

import net.minecraft.client.gui.components.AbstractWidget;
import com.drehverschluss.tradescope.api.TradescopeMoney;
import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;

/**
 * The purse in the inventory of the game: a small picture beside the button of the recipe book, with the same window as in a trade. Only with coins, and not in creative mode. A window of another
 * mod can have a place for it as well, see {@link Host}.
 */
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

    /** The window of another mod that has a place for the purse. */
    public interface Host {
        /** Where the button is right now, null if this is not the window or there is no place in it. Asked many times per frame. */
        @Nullable
        Button button(Screen screen);

        /** The button without the picture of the purse, in the look of that mod. */
        void draw(GuiGraphics graphics, Button button, boolean bright);
    }

    /**
     * The button with its frame, on the screen.
     *
     * @param right where the small window ends
     */
    public record Button(int x, int y, int size, int right) {
        private boolean contains(double mouseX, double mouseY) {
            return ItemWindow.inside(mouseX, mouseY, x, y, size, size);
        }
    }

    /** Null without such a mod. */
    @Nullable
    public static Host host;
    /** The hint is the only one that may be drawn above the small window. */
    private static boolean hinting;

    private InventoryPurse() {}

    private static boolean isShown(Screen screen) {
        if (!(screen instanceof InventoryScreen inventory)) return isHosted(screen) && ClientPurse.isThere();
        return ClientServices.CLIENT.purseButton() && !TradescopeMoney.isShownElsewhere() && ClientPurse.isThere() && !(inventory.getRecipeBookComponent().isVisible() && screen.width < NARROW);
    }

    /** Is this the window of another mod with a place for the purse? */
    public static boolean isHosted(Screen screen) {
        return host != null && host.button(screen) != null;
    }

    /** Does the small window of a purse lie here? Then there is no slot for anybody, also not for other mods. */
    public static boolean covers(Screen screen, double mouseX, double mouseY) {
        if (screen instanceof TradeScreen trade) return trade.isPurseAt(mouseX, mouseY);
        if (screen instanceof StallScreen stall) return stall.isPurseAt(mouseX, mouseY);
        if (screen instanceof SwapScreen swap) return swap.isPurseAt(mouseX, mouseY);
        return WINDOW.covers(mouseX, mouseY) && isShown(screen);
    }

    public static void closed() {
        WINDOW.close();
        pressed = false;
    }

    /** Another window took the place of this one. A click that began on the purse still ends there. */
    public static void replaced() {
        WINDOW.close();
    }

    private static Button button(Screen screen, Rect2i area) {
        if (!(screen instanceof InventoryScreen)) return host.button(screen);
        int[] place = place(screen, area);
        return new Button(area.getX() + place[0] - 1, area.getY() + place[1] - 1, 18, area.getX() + area.getWidth() - 7);
    }

    /** Is the mouse on the button, and not on the small window? */
    private static boolean onBag(Button button, double mouseX, double mouseY) {
        return button.contains(mouseX, mouseY) && !WINDOW.covers(mouseX, mouseY);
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
        Button button = button(screen, area);
        lay(screen, button);
        PurseWindow.bag(graphics, Styles.active(), button.x + 1, button.y + 1, onBag(button, mouseX, mouseY) || WINDOW.isOpen());
        WINDOW.render(graphics, mouseX, mouseY, partialTick, DEPTH);
        renderHint(graphics, screen, area, mouseX, mouseY);
    }

    /** Only the button in the window of another mod. Call it after the background of that window: everything else lies in front of it. */
    public static void renderButton(GuiGraphics graphics, Screen screen, Rect2i area, int mouseX, int mouseY) {
        if (!isShown(screen)) return;
        Button button = button(screen, area);
        lay(screen, button);
        host.draw(graphics, button, onBag(button, mouseX, mouseY) || WINDOW.isOpen());
        PurseWindow.bag(graphics, button.x + 1, button.y + 1, button.size - 2);
    }

    /** Only the small window. Call it after the slots and before the item at the mouse. */
    public static void renderWindow(GuiGraphics graphics, Screen screen, Rect2i area, int mouseX, int mouseY, float partialTick) {
        if (!isShown(screen)) return;
        lay(screen, button(screen, area));
        WINDOW.render(graphics, mouseX, mouseY, partialTick, DEPTH);
    }

    /** Whatever lies below the small window in the window of another mod has no hint. Some things there do not ask which slot the mouse is on. */
    public static boolean hidesHint(Screen screen, double mouseX, double mouseY) {
        return !hinting && WINDOW.covers(mouseX, mouseY) && isHosted(screen);
    }

    public static void renderHint(GuiGraphics graphics, Screen screen, Rect2i area, int mouseX, int mouseY) {
        if (!isShown(screen)) return;
        List<Component> hint = onBag(button(screen, area), mouseX, mouseY) ? List.of(Hints.text("purse"), Coins.text(Currency.current(), ClientPurse.wallet().money()), Hints.muted(Hints.text("purse.open"))) : null;
        hinting = true;
        try {
            if (WINDOW.covers(mouseX, mouseY)) WINDOW.drawHint(graphics, mouseX, mouseY);
            if (hint != null) graphics.renderComponentTooltip(Minecraft.getInstance().font, Hints.wrap(hint, mouseX, screen.width), mouseX, mouseY);
        } finally {
            hinting = false;
        }
    }

    /** Below the button, or above it if a pack has moved the button so far down that there is no room. */
    private static void lay(Screen screen, Button button) {
        int x = button.right - PurseWindow.WIDTH, below = button.y + button.size + PurseWindow.GAP, pointer = button.x + button.size / 2;
        if (below + PurseWindow.height() > screen.height && button.y - PurseWindow.GAP >= PurseWindow.height()) WINDOW.placeAbove(x, button.y - PurseWindow.GAP, pointer);
        else WINDOW.place(x, below, pointer);
    }

    /** True if nobody else may have this click. */
    public static boolean clicked(Screen screen, Rect2i area, double mouseX, double mouseY, int button) {
        pressed = false;
        if (!isShown(screen)) return false;
        Button bag = button(screen, area);
        lay(screen, bag);
        if (button == 0 && onBag(bag, mouseX, mouseY)) WINDOW.toggle();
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
