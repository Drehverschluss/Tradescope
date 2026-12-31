package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import org.lwjgl.glfw.GLFW;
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
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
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
 *
 * <p>Wherever somebody writes an amount it is the same window with other buttons, see {@link Question}.
 */
public final class PurseWindow {
    static final int WIDTH = 67;
    /** From the picture of the purse to the window, filled by its pointer. */
    static final int GAP = 4;
    /** The more is in it, the thicker it is: nothing or only the smallest coins, the next ones, and the largest. */
    private static final List<ResourceLocation> BAGS = Stream.of("purse_0", "purse_1", "purse_2").map(name -> ResourceLocation.fromNamespaceAndPath(com.drehverschluss.tradescope.Constants.MOD_ID, name)).toList();
    /**
     * What an amount is for: money for another player, a price. It only counts with the button.
     *
     * @param amount        what stands there at first
     * @param most          nobody can choose more than this right now
     * @param mayBeNothing  is 0 an answer?
     * @param clear         a second button, null for none
     */
    public record Question(Component title, long amount, LongSupplier most, boolean mayBeNothing, LongConsumer done, @Nullable Runnable clear) {}

    private static final int TITLE_HEIGHT = 10, ROW_Y = 5, ROW_STEP = 16, COIN_X = 12, FIELD_X = 23, FIELD_WIDTH = 20, FIELD_HEIGHT = 15, ARROW_X = 46, ARROW_WIDTH = 14, ARROW_HEIGHT = 7, ARROW_STEP = 8,
        BUTTON_X = 4, BUTTON_WIDTH = 59, BUTTON_HEIGHT = 15, BUTTON_STEP = 17, STEP_WITH_SHIFT = 10;

    private final StyledButton take = new StyledButton(0, 0, BUTTON_WIDTH, BUTTON_HEIGHT, text("purse.take"), null, 0, this::take),
        put = new StyledButton(0, 0, BUTTON_WIDTH, BUTTON_HEIGHT, text("purse.put"), null, 0, this::put);
    private int[] counts = {};
    /** With another currency the numbers mean something else. */
    private Currency currency = Currency.EMERALDS;
    private final StyledButton done = new StyledButton(0, 0, BUTTON_WIDTH, BUTTON_HEIGHT, text("purse.done"), null, 0, this::done),
        clear = new StyledButton(0, 0, BUTTON_WIDTH, BUTTON_HEIGHT, text("purse.clear"), null, 0, this::clear);
    private int x, y, pointer;
    private boolean open;
    /** The window stands on this line and not below it. */
    private boolean above;
    private int anchor;
    /** Null: coins go out of the purse. */
    @Nullable
    private Question question;
    /** The number that gets what somebody types, -1 for none, and whether the next digit begins a new one. */
    private int field = -1;
    private boolean fresh;

    /** @param pointer the middle of the purse the window belongs to */
    public void place(int x, int y, int pointer) {
        this.x = x;
        anchor = y;
        this.pointer = pointer;
        above = false;
        lay();
    }

    /** The same for a purse at the lower edge of a window. @param bottom where the window ends, its pointer is below that */
    public void placeAbove(int x, int bottom, int pointer) {
        place(x, bottom, pointer);
        above = true;
        lay();
    }

    /** It has as many rows as there are coins right now. */
    private void lay() {
        y = above ? anchor - height(counts().length) : anchor;
    }

    /** For three coins, the most there can be. */
    static int height() {
        return ROW_Y + 3 * ROW_STEP + 1 + 2 * BUTTON_STEP + 2;
    }

    private int height(int rows) {
        return rowsY() + rows * ROW_STEP + 1 + shownButtons().size() * BUTTON_STEP + 2;
    }

    private int rowsY() {
        return question == null ? ROW_Y : ROW_Y + TITLE_HEIGHT;
    }

    private List<StyledButton> shownButtons() {
        return question == null ? List.of(take, put) : question.clear() == null ? List.of(done) : List.of(done, clear);
    }

    public boolean isOpen() {
        // Right after leaving the server there are no coins any more, or other ones: the numbers would mean something else.
        if (open && (!ClientPurse.isThere() || question != null && !currency.equals(Currency.current()))) open = false;
        return open;
    }

    public void toggle() {
        open = !open && ClientPurse.isThere();
        question = null;
        field = -1;
        Arrays.fill(counts(), 0);
        lay();
        click();
    }

    /** Asks for an amount, or closes if it does so already. */
    public void ask(Question question) {
        if (isOpen()) close();
        else if (ClientPurse.isThere()) {
            this.question = question;
            currency = Currency.current();
            long[] amount = currency.split(question.amount());
            counts = new int[amount.length];
            field = 0;
            for (int i = amount.length - 1; i >= 0; i--) if ((counts[i] = (int) Math.min(amount[i], mostIn(i))) > 0) field = i;
            fresh = open = true;
            lay();
        }
        click();
    }

    public void close() {
        open = false;
    }

    /** Is this point on the open window, with its frame? */
    public boolean covers(double mouseX, double mouseY) {
        if (!isOpen()) return false;
        lay();
        return ItemWindow.inside(mouseX, mouseY, x, y, WIDTH, height(counts().length));
    }

    // ---------------------------------------------------------------- numbers

    private static long money() {
        return ClientPurse.wallet().money();
    }

    /** So much can be chosen altogether. */
    private long limit() {
        return question == null ? money() : Math.clamp(question.most().getAsLong(), 0, currency.mostWritten());
    }

    /** And of one coin. More than that only if a larger one is worth even more of them. */
    private long mostIn(int row) {
        return question == null || row == 0 ? PurseRequest.MOST : Math.max(PurseRequest.MOST, currency.coins().get(row - 1).value() / currency.coins().get(row).value() - 1);
    }

    /** Never more than there is. */
    private int[] counts() {
        if (!currency.equals(Currency.current())) {
            currency = Currency.current();
            counts = new int[currency.coins().size()];
        }
        long left = limit();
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
        long affordable = (limit() - chosen()) / currency.coins().get(row).value();
        return (int) Math.min(Math.min(step, mostIn(row) - counts[row]), affordable);
    }

    /** A digit behind the others, or without the last one (below 0). What is too much becomes as much as possible. */
    private void type(int digit) {
        if (field < 0 || field >= counts().length) {
            field = 0;
            fresh = true;
        }
        long now = fresh ? Math.max(0, digit) : digit < 0 ? counts[field] / 10 : counts[field] * 10L + digit;
        fresh = false;
        if (now > mostIn(field)) return;
        counts[field] = 0;
        counts[field] = change(field, true, (int) now);
    }

    /** Every key while the window is open. True if it was for it. */
    public boolean key(int keyCode) {
        if (!isOpen()) return false;
        int digit = keyCode >= GLFW.GLFW_KEY_0 && keyCode <= GLFW.GLFW_KEY_9 ? keyCode - GLFW.GLFW_KEY_0 : keyCode >= GLFW.GLFW_KEY_KP_0 && keyCode <= GLFW.GLFW_KEY_KP_9 ? keyCode - GLFW.GLFW_KEY_KP_0 : -1;
        switch (keyCode) {
            case GLFW.GLFW_KEY_ESCAPE -> close(); // only the small window, not the one behind it
            case GLFW.GLFW_KEY_BACKSPACE, GLFW.GLFW_KEY_DELETE -> type(-1);
            case GLFW.GLFW_KEY_TAB -> {
                field = Math.floorMod(field + (Screen.hasShiftDown() ? -1 : 1), counts().length);
                fresh = true;
            }
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> step(Math.clamp(field, 0, counts().length - 1), keyCode == GLFW.GLFW_KEY_UP);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (question != null && cannotFinish() == null) {
                    click();
                    done();
                }
            }
            default -> {
                if (digit < 0) return false;
                type(digit);
            }
        }
        return true;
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

    @Nullable
    private Component cannotFinish() {
        return chosen() > 0 || question.mayBeNothing() ? null : text(limit() < currency.step() ? "purse.empty" : "purse.choose");
    }

    private void done() {
        long amount = chosen();
        close();
        question.done().accept(amount);
    }

    private void clear() {
        close();
        question.clear().run();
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
        return y + rowsY() + row * ROW_STEP + (up ? 0 : ARROW_STEP);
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
        for (StyledButton one : shownButtons()) if (one.active && one.isMouseOver(mouseX, mouseY)) {
            click();
            one.onPress();
            return;
        }
        for (int row = 0; row < counts().length; row++) for (boolean up : new boolean[] {true, false}) if (onArrow(mouseX, mouseY, row, up)) {
            step(row, up);
            return;
        }
        int row = rowAt(mouseY);
        if (row < 0 || !ItemWindow.inside(mouseX, mouseY, x + FIELD_X, y, FIELD_WIDTH, height(counts().length))) return;
        field = row;
        fresh = true;
    }

    /** -1 for none. */
    private int rowAt(double mouseY) {
        int row = (int) Math.floor((mouseY - y - rowsY()) / ROW_STEP);
        return row >= 0 && row < counts().length ? row : -1;
    }

    /** The wheel changes the number of the coin the mouse is on. */
    public void scrolled(double mouseY, double notches) {
        int row = rowAt(mouseY);
        if (notches != 0 && row >= 0) step(row, notches > 0);
    }

    // ---------------------------------------------------------------- drawing

    private void buttons() {
        int below = y + rowsY() + counts().length * ROW_STEP + 1;
        for (StyledButton one : shownButtons()) {
            one.setPosition(x + BUTTON_X, below);
            below += BUTTON_STEP;
        }
        if (question != null) done.active = cannotFinish() == null;
        else {
            take.active = cannotTake() == null;
            put.active = cannotPut() == null;
        }
    }

    /** The purse someone can click, 16 x 16 pixels, with a bright frame if the mouse is on it. */
    static void bag(GuiGraphics graphics, Style style, int x, int y, boolean bright) {
        if (bright) {
            graphics.fill(x, y, x + 16, y + 16, style.color(StyleColor.PURSE_FIELD));
            graphics.renderOutline(x - 1, y - 1, 18, 18, style.color(StyleColor.PURSE_BRIGHT));
        }
        graphics.blitSprite(BAGS.get(fullness(Currency.current().coins(), money())), x, y, 16, 16);
    }

    /** The same picture without its empty edges, for the button of another mod. It fills the height. */
    static void bag(GuiGraphics graphics, int x, int y, int size) {
        float scale = size / 14F; // the thickest one is 14 pixels high, from 2 to 13 and from 1 to 15
        graphics.pose().pushPose();
        graphics.pose().translate(x + size / 2F - 7.5F * scale, y - scale, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.blitSprite(BAGS.get(fullness(Currency.current().coins(), money())), 0, 0, 16, 16);
        graphics.pose().popPose();
    }

    /** Only what is in the purse counts, not the coins beside it. @param coins the most valuable first */
    static int fullness(List<Coin> coins, long money) {
        if (money >= coins.getFirst().value()) return 2;
        return coins.size() > 2 && money >= coins.get(1).value() ? 1 : 0;
    }

    /** @param depth in front of all items and their numbers */
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, int depth) {
        if (!isOpen()) return;
        lay();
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
            int line = above ? bottom + GAP - 2 - i : y - GAP + 1 + i;
            graphics.fill(pointer - i, line, pointer + i + 1, line + 1, style.color(StyleColor.PURSE_BORDER));
            if (i > 0) graphics.fill(pointer - i + 1, line, pointer + i, line + 1, style.color(StyleColor.PURSE_FILL));
        }
        int inner = above ? bottom - 2 : y + 1;
        graphics.fill(pointer - GAP + 2, inner, pointer + GAP - 1, inner + 1, style.color(StyleColor.PURSE_FILL));
        if (question != null) graphics.drawString(font, font.plainSubstrByWidth(question.title().getString(), WIDTH - 8), x + 5, y + 4, style.color(StyleColor.TEXT), style.textShadow());
        for (int row = 0; row < counts.length; row++) {
            Coin coin = currency.coins().get(row);
            int top = y + rowsY() + row * ROW_STEP, fieldRight = x + FIELD_X + FIELD_WIDTH;
            Money.coin(graphics, coin, x + COIN_X - Money.width(coin) / 2, top + 4);
            graphics.fill(x + FIELD_X, top, fieldRight, top + FIELD_HEIGHT, style.color(StyleColor.PURSE_FIELD_DARK));
            graphics.fill(x + FIELD_X + 1, top + 1, fieldRight, top + FIELD_HEIGHT, style.color(StyleColor.PURSE_FIELD_LIGHT));
            graphics.fill(x + FIELD_X + 1, top + 1, fieldRight - 1, top + FIELD_HEIGHT - 1, style.color(StyleColor.PURSE_FIELD));
            if (row == field) graphics.renderOutline(x + FIELD_X, top, FIELD_WIDTH, FIELD_HEIGHT, style.color(StyleColor.PURSE_BRIGHT));
            if (counts[row] > PurseRequest.MOST) TinyFont.draw(graphics, "" + counts[row], fieldRight - 2 - TinyFont.width("" + counts[row]), top + 5, style.color(StyleColor.FIELD_TEXT));
            else graphics.drawString(font, "" + counts[row], fieldRight - 1 - font.width("" + counts[row]), top + 4, style.color(StyleColor.FIELD_TEXT));
            for (boolean up : new boolean[] {true, false}) arrow(graphics, style, row, up, onArrow(mouseX, mouseY, row, up));
        }
        buttons();
        for (StyledButton one : shownButtons()) one.render(graphics, mouseX, mouseY, partialTick);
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
        for (StyledButton one : shownButtons()) {
            if (!ItemWindow.inside(mouseX, mouseY, one.getX(), one.getY(), one.getWidth(), one.getHeight())) continue;
            if (one == clear) return null;
            Component why = one == take ? cannotTake() : one == done ? cannotFinish() : cannotPut();
            return why != null ? List.of(bad(why)) : one != put ? List.of(com.drehverschluss.tradescope.coin.Coins.text(currency, chosen())) : List.of(muted(text("purse.put.hint")));
        }
        for (int row = 0; row < counts().length; row++) if (mouseY >= y + rowsY() + row * ROW_STEP && mouseY < y + rowsY() + (row + 1) * ROW_STEP) {
            return List.of(com.drehverschluss.tradescope.coin.Coins.name(currency.coins().get(row)), muted(text("purse.step")), muted(text("purse.step.shift")), muted(text("purse.type")));
        }
        return null;
    }
}
