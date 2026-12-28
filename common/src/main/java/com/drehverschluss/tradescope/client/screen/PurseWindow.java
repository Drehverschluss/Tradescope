package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Currency.Coin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/**
 * The small window of the purse: how many of each coin to take out, and a button that puts all coins of the inventory in. It hangs below the picture of a purse, in the trade window and in
 * the inventory of the game. Whatever lies below it cannot be reached as long as it is open. All places are on the screen, not in the window behind it.
 */
public final class PurseWindow {
    static final int WIDTH = 67;
    /** From the picture of the purse to the window, filled by its pointer. */
    static final int GAP = 4;
    /** The more is in it, the thicker it is: nothing or only the smallest coins, the next ones, and the largest. */
    private static final List<ResourceLocation> BAGS = Stream.of("purse_0", "purse_1", "purse_2").map(name -> ResourceLocation.fromNamespaceAndPath(com.drehverschluss.tradescope.Constants.MOD_ID, name)).toList();
    private static final int ROW_Y = 5, ROW_STEP = 16, COIN_X = 12, FIELD_X = 23, FIELD_WIDTH = 20, FIELD_HEIGHT = 15, ARROW_X = 46, ARROW_WIDTH = 14, ARROW_HEIGHT = 7, ARROW_STEP = 8,
        BUTTON_X = 4, BUTTON_WIDTH = 59, BUTTON_HEIGHT = 15, BUTTON_STEP = 17, STEP_WITH_SHIFT = 10;

    private final StyledButton take = new StyledButton(0, 0, BUTTON_WIDTH, BUTTON_HEIGHT, text("purse.take"), null, 0, this::take),
        put = new StyledButton(0, 0, BUTTON_WIDTH, BUTTON_HEIGHT, text("purse.put"), null, 0, this::put);
    private int[] counts = {};
    /** With another currency the numbers mean something else. */
    private Currency currency = Currency.EMERALDS;
    private int x, y, pointer;
    private boolean open;

    /** @param pointer the middle of the purse the window belongs to */
    public void place(int x, int y, int pointer) {
        this.x = x;
        this.y = y;
        this.pointer = pointer;
    }

    /** For three coins, the most there can be. */
    static int height() {
        return height(3);
    }

    private static int height(int rows) {
        return ROW_Y + rows * ROW_STEP + 1 + 2 * BUTTON_STEP + 2;
    }

    public boolean isOpen() {
        if (open && !ClientPurse.isThere()) open = false; // an operator has turned the coins off
        return open;
    }

    public void toggle() {
        open = !open && ClientPurse.isThere();
        Arrays.fill(counts, 0);
        click();
    }

    public void close() {
        open = false;
    }

    /** Is this point on the open window, with its frame? */
    public boolean covers(double mouseX, double mouseY) {
        return isOpen() && ItemWindow.inside(mouseX, mouseY, x, y, WIDTH, height(counts().length));
    }

    // ---------------------------------------------------------------- numbers

    private static long money() {
        return ClientPurse.wallet().money();
    }

    /** Never more than there is. */
    private int[] counts() {
        if (!currency.equals(Currency.current())) {
            currency = Currency.current();
            counts = new int[currency.coins().size()];
        }
        long left = money();
        for (int i = 0; i < counts.length; i++) {
            long value = currency.coins().get(i).value();
            counts[i] = (int) Math.min(counts[i], left / value);
            left -= counts[i] * value;
        }
        return counts;
    }

    private long chosen() {
        long sum = 0;
        for (int i = 0; i < counts().length; i++) sum += counts[i] * currency.coins().get(i).value();
        return sum;
    }

    /** By how much a number can change. */
    private int change(int row, boolean up, int step) {
        if (!up) return Math.min(step, counts()[row]);
        long affordable = (money() - chosen()) / currency.coins().get(row).value();
        return (int) Math.min(Math.min(step, PurseRequest.MOST - counts[row]), affordable);
    }

    private void step(int row, boolean up) {
        int change = change(row, up, Screen.hasShiftDown() ? STEP_WITH_SHIFT : 1);
        if (change <= 0) return;
        counts[row] += up ? change : -change;
        click();
    }

    private static List<ItemStack> inventory() {
        return Minecraft.getInstance().player.getInventory().items;
    }

    /** Is there room for at least one of the chosen coins? */
    private boolean hasRoom() {
        InventoryDraft slots = new InventoryDraft(inventory());
        for (int i = 0; i < counts.length; i++) if (counts[i] > 0 && slots.insertSome(new ItemStack(currency.coins().get(i).item()), counts[i]) < counts[i]) return true;
        return false;
    }

    /** Why there is nothing to take out, null if there is. */
    @Nullable
    private Component cannotTake() {
        return money() == 0 ? text("purse.empty") : chosen() == 0 ? text("purse.choose") : hasRoom() ? null : text("purse.no_room");
    }

    @Nullable
    private Component cannotPut() {
        List<Coin> there = Stream.concat(inventory().stream(), Stream.of(Minecraft.getInstance().player.getOffhandItem())).map(Currency.current()::coin).filter(java.util.Objects::nonNull).toList();
        if (there.isEmpty()) return text("purse.no_coins");
        return there.stream().anyMatch(coin -> coin.value() <= ClientPurse.wallet().room()) ? null : text("purse.full");
    }

    private void take() {
        List<Chosen> coins = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) if (counts[i] > 0) coins.add(Chosen.of(currency.coins().get(i), counts[i]));
        ClientPurse.send(PurseRequest.take(coins));
        Arrays.fill(counts, 0);
    }

    private void put() {
        ClientPurse.send(PurseRequest.storeAll());
    }

    // ---------------------------------------------------------------- mouse

    private static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    private int arrowY(int row, boolean up) {
        return y + ROW_Y + row * ROW_STEP + (up ? 0 : ARROW_STEP);
    }

    private boolean onArrow(double mouseX, double mouseY, int row, boolean up) {
        return ItemWindow.inside(mouseX, mouseY, x + ARROW_X, arrowY(row, up), ARROW_WIDTH, ARROW_HEIGHT);
    }

    /** Any click while the window is open. One beside it only closes it. */
    public void clicked(double mouseX, double mouseY, int button) {
        if (!covers(mouseX, mouseY)) {
            close();
            return;
        }
        if (button != 0) return;
        buttons();
        for (StyledButton one : List.of(take, put)) if (one.active && one.isMouseOver(mouseX, mouseY)) {
            click();
            one.onPress();
            return;
        }
        for (int row = 0; row < counts().length; row++) for (boolean up : new boolean[] {true, false}) if (onArrow(mouseX, mouseY, row, up)) step(row, up);
    }

    /** The wheel changes the number of the coin the mouse is on. */
    public void scrolled(double mouseY, double notches) {
        int row = (int) Math.floor((mouseY - y - ROW_Y) / ROW_STEP);
        if (notches != 0 && row >= 0 && row < counts().length) step(row, notches > 0);
    }

    // ---------------------------------------------------------------- drawing

    private void buttons() {
        int below = y + ROW_Y + counts().length * ROW_STEP + 1;
        take.setPosition(x + BUTTON_X, below);
        put.setPosition(x + BUTTON_X, below + BUTTON_STEP);
        take.active = cannotTake() == null;
        put.active = cannotPut() == null;
    }

    /** The purse someone can click, 16 x 16 pixels, with a bright frame if the mouse is on it. */
    static void bag(GuiGraphics graphics, Style style, int x, int y, boolean bright) {
        if (bright) {
            graphics.fill(x, y, x + 16, y + 16, style.color(StyleColor.PURSE_FIELD));
            graphics.renderOutline(x - 1, y - 1, 18, 18, style.color(StyleColor.PURSE_BRIGHT));
        }
        graphics.blitSprite(BAGS.get(fullness(Currency.current().coins(), money())), x, y, 16, 16);
    }

    /** Only what is in the purse counts, not the coins beside it. @param coins the most valuable first */
    static int fullness(List<Coin> coins, long money) {
        if (money >= coins.getFirst().value()) return 2;
        return coins.size() > 2 && money >= coins.get(1).value() ? 1 : 0;
    }

    /** @param depth in front of all items and their numbers */
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, int depth) {
        if (!isOpen()) return;
        Style style = Styles.active();
        Font font = Minecraft.getInstance().font;
        int[] counts = counts();
        int right = x + WIDTH, bottom = y + height(counts.length);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, depth);
        graphics.fill(x, y, right, bottom, style.color(StyleColor.PURSE_BORDER));
        graphics.fill(x + 1, y + 1, right - 1, bottom - 1, style.color(StyleColor.PURSE_LIGHT));
        graphics.fill(x + 2, y + 2, right - 1, bottom - 1, style.color(StyleColor.PURSE_DARK));
        graphics.fill(x + 2, y + 2, right - 2, bottom - 2, style.color(StyleColor.PURSE_FILL));
        for (int i = 0; i < GAP; i++) { // points at the purse, open towards the window
            graphics.fill(pointer - i, y - GAP + 1 + i, pointer + i + 1, y - GAP + 2 + i, style.color(StyleColor.PURSE_BORDER));
            if (i > 0) graphics.fill(pointer - i + 1, y - GAP + 1 + i, pointer + i, y - GAP + 2 + i, style.color(StyleColor.PURSE_FILL));
        }
        graphics.fill(pointer - GAP + 2, y + 1, pointer + GAP - 1, y + 2, style.color(StyleColor.PURSE_FILL));
        for (int row = 0; row < counts.length; row++) {
            Coin coin = currency.coins().get(row);
            int top = y + ROW_Y + row * ROW_STEP, fieldRight = x + FIELD_X + FIELD_WIDTH;
            Money.coin(graphics, coin, x + COIN_X - Money.width(coin) / 2, top + 4);
            graphics.fill(x + FIELD_X, top, fieldRight, top + FIELD_HEIGHT, style.color(StyleColor.PURSE_FIELD_DARK));
            graphics.fill(x + FIELD_X + 1, top + 1, fieldRight, top + FIELD_HEIGHT, style.color(StyleColor.PURSE_FIELD_LIGHT));
            graphics.fill(x + FIELD_X + 1, top + 1, fieldRight - 1, top + FIELD_HEIGHT - 1, style.color(StyleColor.PURSE_FIELD));
            graphics.drawString(font, "" + counts[row], fieldRight - 1 - font.width("" + counts[row]), top + 4, style.color(StyleColor.FIELD_TEXT));
            for (boolean up : new boolean[] {true, false}) arrow(graphics, style, row, up, onArrow(mouseX, mouseY, row, up));
        }
        buttons();
        take.render(graphics, mouseX, mouseY, partialTick);
        put.render(graphics, mouseX, mouseY, partialTick);
        graphics.pose().popPose();
    }

    private void arrow(GuiGraphics graphics, Style style, int row, boolean up, boolean hovered) {
        int left = x + ARROW_X, top = arrowY(row, up), middle = left + ARROW_WIDTH / 2;
        boolean active = change(row, up, 1) > 0;
        graphics.fill(left, top, left + ARROW_WIDTH, top + ARROW_HEIGHT, style.color(active && hovered ? StyleColor.PURSE_BRIGHT : StyleColor.PURSE_ARROW_EDGE));
        graphics.fill(left + 1, top + 1, left + ARROW_WIDTH - 1, top + ARROW_HEIGHT - 1, style.color(StyleColor.PURSE_ARROW_BOX));
        for (int i = 0; i < 3; i++) {
            int half = up ? i : 2 - i;
            graphics.fill(middle - half, top + 2 + i, middle + half + 1, top + 3 + i, style.color(active ? StyleColor.PURSE_ARROW : StyleColor.PURSE_ARROW_DISABLED));
        }
    }

    /** Beside the window, so it never covers the numbers. */
    void drawHint(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Component> hint = hint(mouseX, mouseY);
        if (hint == null) return;
        Font font = Minecraft.getInstance().font;
        List<Component> lines = Hints.wrap(hint, x, 0);
        int width = lines.stream().mapToInt(font::width).max().orElse(0);
        graphics.renderComponentTooltip(font, lines, Math.max(0, x - 6 - width) - 12, mouseY); // the game moves it 12 to the right
    }

    /** What there is to say about the place of the mouse, null for nothing. */
    @Nullable
    private List<Component> hint(double mouseX, double mouseY) {
        buttons();
        for (StyledButton one : List.of(take, put)) {
            if (!ItemWindow.inside(mouseX, mouseY, one.getX(), one.getY(), one.getWidth(), one.getHeight())) continue;
            Component why = one == take ? cannotTake() : cannotPut();
            return why != null ? List.of(bad(why)) : one == take ? List.of(com.drehverschluss.tradescope.coin.Coins.text(currency, chosen())) : List.of(muted(text("purse.put.hint")));
        }
        for (int row = 0; row < counts().length; row++) if (mouseY >= y + ROW_Y + row * ROW_STEP && mouseY < y + ROW_Y + (row + 1) * ROW_STEP) {
            return List.of(com.drehverschluss.tradescope.coin.Coins.name(currency.coins().get(row)), muted(text("purse.step")), muted(text("purse.step.shift")));
        }
        return null;
    }
}
