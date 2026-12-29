package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientBoxes;
import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.ClientSwap;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.swap.Places;
import com.drehverschluss.tradescope.swap.SwapTrouble;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.SlotUse;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Two players trade: the other one above, the own inventory below, and between them what they say. The menu is a second view of the own
 * inventory with the same numbers for the slots, so mods that sort still work. The other inventory is only a picture, no slot of it exists here.
 */
public final class SwapScreen extends ItemWindow<InventoryMenu> {
    private static final int SLOTS = Inventory.INVENTORY_SIZE, ROW = 11, FEWEST_ROWS = 1, MOST_ROWS = 8, USUAL_ROWS = 4;
    /** Height of everything but the rows of the chat, and of the picture, which has as many rows as possible. */
    private static final int BASE_HEIGHT = 216, PICTURE_HEIGHT = BASE_HEIGHT + MOST_ROWS * ROW;
    private static final int LEFT_X = 8, THEIRS_X = 110, TOP_Y = 18, TOP_HOTBAR_Y = 76, PLACE_COLUMNS = 5;
    private static final int STATE_Y = 58, STATE_WIDTH = 90;
    private static final int ROWS_Y = 102, TEXT_X = 12, TEXT_WIDTH = 252;
    private static final int BAR_X = 266, BAR_WIDTH = 3, SHORTEST_BAR = 6;
    /** These are the places with the usual number of rows, see {@link #below}. */
    private static final int FIELD_Y = 148, OWN_Y = 176, OWN_HOTBAR_Y = 234, GIVE_X = 182, TRADE_Y = 216, CANCEL_Y = 235, BUTTON_HEIGHT = 17;
    /** With coins: the money of the other one above the signs, the own one below the own offer, and both buttons beside each other. */
    private static final int MONEY_Y = 56, MONEY_END = LEFT_X + 87, COIN_STATE_Y = 74, GIVE_MONEY_Y = 214, BAG_X = GIVE_X + 2, GIVE_MONEY_END = GIVE_X + 86, COIN_TRADE_Y = 234, COIN_TRADE_WIDTH = 70, COIN_CANCEL_X = GIVE_X + 72, COIN_CANCEL_WIDTH = 18;
    /** In front of the items and everything that lies on them. */
    private static final int PURSE_DEPTH = 360;
    private static final int GLOW = 0x5FFFCE5A;
    /** The question whether both show their inventory lies over the other one. */
    private static final int ASK_X = 119, ASK_Y = 26, ASK_WIDTH = 145, ASK_HEIGHT = 59, ASK_YOU_X = 136, ASK_THEY_X = 195, ASK_CHECK_Y = 46;
    /** Afterwards the tick stays above it. */
    private static final int TICK_X = 262, TICK_Y = 6;
    private static final String DOTS = "...";

    /** What the mouse is on. */
    private sealed interface Target {
        record OwnSlot(int slot) implements Target {}
        record TheirSlot(int slot) implements Target {}
        record Place(boolean own, int place) implements Target {}
        /** An item somebody has mentioned. */
        record Link(SwapTalk line, int row) implements Target {}
    }

    private record Row(FormattedCharSequence text, SwapTalk line) {}

    /** The own inventory with other places for its slots. Every click goes to the menu of the player, so the item at the mouse is the one there. */
    private static final class View extends InventoryMenu {
        private final Player player;

        private View(Player player) {
            super(player.getInventory(), false, player);
            this.player = player;
        }

        @Override
        public ItemStack getCarried() {
            return player == null ? ItemStack.EMPTY : player.inventoryMenu.getCarried(); // the menu asks while it is still being made
        }

        @Override
        public void setCarried(ItemStack stack) {
            player.inventoryMenu.setCarried(stack);
        }
    }

    private final ClientSwap swap;
    private List<Row> rows = List.of();
    private int rowsVersion = -1;
    /** Rows between the end and the last one that is shown. */
    private int scroll;
    /** Something was said while the player was reading further up. */
    private boolean unread;
    private boolean dragging;
    private List<ItemStack> ownPlaces = List.of(), theirPlaces = List.of();
    @Nullable
    private Target hoverTarget;
    @Nullable
    private Slot displaySlot;
    /** Why the last click did nothing, until the mouse leaves the place. */
    @Nullable
    private Component clickProblem;
    private ChatField chat;
    private StyledButton trade, cancel;
    private final PurseWindow purse = new PurseWindow();
    /** The window was made for coins. */
    private boolean coins;

    public SwapScreen(ClientSwap swap, Player player) {
        super(new View(player), player.getInventory(), text("swap.title", swap.partner));
        this.swap = swap;
    }

    @Override
    Style style() {
        return Styles.forPlayers();
    }

    @Override
    public boolean hasInventory() {
        return true;
    }

    /** As many rows of the chat as fit on the screen. All slots, buttons and the field for writing always do. */
    private int chatRows() {
        return Mth.clamp((height - 2 * style().background().margin() - BASE_HEIGHT - 2) / ROW, FEWEST_ROWS, MOST_ROWS);
    }

    @Override
    int windowHeight() {
        return BASE_HEIGHT + chatRows() * ROW;
    }

    /** Everything under the chat moves with the number of its rows. */
    private int below(int y) {
        return y + (chatRows() - USUAL_ROWS) * ROW;
    }

    @Override
    protected void init() {
        super.init();
        for (Slot slot : menu.slots) {
            int i = slot.container == minecraft.player.getInventory() && slot.getContainerSlot() < SLOTS ? slot.getContainerSlot() : -1;
            slot.x = i < 0 ? HIDDEN : margin + slotX(LEFT_X, i) + 1;
            slot.y = i < 0 ? HIDDEN : margin + slotY(below(OWN_Y), i) + 1;
        }
        chat = addRenderableWidget(new ChatField(font, left + 10, top + below(FIELD_Y), 260, ROW, text(ClientSwap.hasChat() ? "swap.chat" : "swap.chat.off", swap.partner), chat));
        chat.active = ClientSwap.hasChat();
        coins = Currency.current().hasPurse();
        trade = button(GIVE_X, coins ? COIN_TRADE_Y : TRADE_Y, coins ? COIN_TRADE_WIDTH : PLACE_COLUMNS * 18, text("screen.trade"), null, () -> swap.confirm(!swap.isReady()));
        cancel = button(coins ? COIN_CANCEL_X : GIVE_X, coins ? COIN_TRADE_Y : CANCEL_Y, coins ? COIN_CANCEL_WIDTH : PLACE_COLUMNS * 18, text("swap.cancel"), coins ? StyleSprite.ICON_CLEAR : null, this::onClose);
        purse.placeAbove(left + GIVE_X, top + below(GIVE_MONEY_Y) - 2, left + BAG_X + 8);
        rowsVersion = -1;
        update();
    }

    private StyledButton button(int x, int y, int width, Component name, @Nullable StyleSprite icon, Runnable action) {
        StyledButton button = addRenderableWidget(new StyledButton(left + x, top + below(y), width, BUTTON_HEIGHT, name, icon, 6, action));
        button.style = this::style;
        return button;
    }

    private static int slotX(int x, int slot) {
        return x + slot % 9 * 18;
    }

    /** The hotbar is below the inventory, with a small gap. */
    private static int slotY(int y, int slot) {
        return slot < Inventory.getSelectionSize() ? y + TOP_HOTBAR_Y - TOP_Y : y + (slot / 9 - 1) * 18;
    }

    // ---------------------------------------------------------------- state

    private void update() {
        ownPlaces = Places.of(swap.own());
        theirPlaces = Places.of(swap.view().theirs());
        boolean ready = swap.isReady() && !swap.isWaiting();
        int seconds = swap.view().isEmpty() ? 0 : swap.seconds();
        trade.active = ready || swap.mayConfirm() && hand.isEmpty();
        boolean finishes = trade.active && !ready && swap.view().theyReady(); // the next click exchanges everything at once
        trade.color = ready ? StyleColor.MORE : finishes ? StyleColor.BUTTON_GO_TEXT : null;
        trade.tint = finishes ? StyleColor.BUTTON_GO : null;
        trade.setMessage(ready ? text("swap.waiting") : seconds > 0 ? text("swap.trade_in", seconds) : text("screen.trade"));
        if (rowsVersion != swap.linesVersion()) {
            Row first = firstRow() < rows.size() ? rows.get(firstRow()) : null;
            int inLine = first == null ? 0 : firstRow() - indexOf(rows, first.line());
            rows = swap.lines().stream().flatMap(line -> rows(line).stream().map(row -> new Row(row, line))).toList();
            if (scroll > 0) { // who reads further up stays there, also if old lines are dropped
                int now = first == null ? -1 : indexOf(rows, first.line());
                scroll = now < 0 ? rows.size() : rows.size() - chatRows() - now - inLine;
                unread |= rowsVersion >= 0;
            }
            rowsVersion = swap.linesVersion();
        }
        scrollTo(scroll);
    }

    private static int indexOf(List<Row> rows, SwapTalk line) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).line() == line) return i;
        return -1;
    }

    private int maxScroll() {
        return Math.max(0, rows.size() - chatRows());
    }

    private void scrollTo(int rows) {
        scroll = Mth.clamp(rows, 0, maxScroll());
        if (scroll == 0) unread = false;
    }

    /** What was said takes as many rows as it needs. Names of items can be very long, a line about an item is cut: its tooltip has the whole name. */
    private List<FormattedCharSequence> rows(SwapTalk line) {
        Component text = line(line);
        if (line.item().isEmpty()) return font.split(text, TEXT_WIDTH);
        if (font.width(text) <= TEXT_WIDTH) return List.of(text.getVisualOrderText());
        net.minecraft.network.chat.Style[] end = {net.minecraft.network.chat.Style.EMPTY};
        FormattedText cut = font.substrByWidth(text, TEXT_WIDTH - font.width(DOTS));
        cut.visit((style, part) -> { end[0] = style; return Optional.empty(); }, net.minecraft.network.chat.Style.EMPTY);
        return List.of(Language.getInstance().getVisualOrder(FormattedText.composite(cut, FormattedText.of(DOTS, end[0]))));
    }

    /** What is left in a slot of the own inventory without the offer. */
    private int left(int slot) {
        ItemStack stack = minecraft.player.getInventory().getItem(slot);
        int offered = swap.own().stream().filter(use -> use.slot() == slot && ItemStack.isSameItemSameComponents(use.item(), stack)).mapToInt(SlotUse::count).sum();
        return Math.max(0, stack.getCount() - offered);
    }

    private ItemStack theirs(int slot) {
        return swap.view().shown() ? swap.theirs(slot) : ItemStack.EMPTY;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (swap.isOver()) minecraft.setScreen(null); // it ended while recipes were in front
    }

    @Override
    public void onClose() {
        swap.leave();
        super.onClose();
    }

    // ---------------------------------------------------------------- the talk

    private MutableComponent name(boolean own) {
        return own ? text("swap.you") : Component.literal(swap.partner);
    }

    private MutableComponent line(SwapTalk line) {
        int you = color(StyleColor.CHAT_YOU), other = color(StyleColor.CHAT_OTHER);
        return switch (line.kind()) {
            case SAID -> name(line.own()).append(": ").withColor(line.own() ? you : other).append(Component.literal(line.text()).withColor(color(StyleColor.CHAT_TEXT)));
            case POINTED, SHOWN -> name(line.own()).append(": ").withColor(line.own() ? you : other).append(mentioned(line.item(), line.item().getDisplayName()));
            case ADDED -> change(line, "added").withColor(color(StyleColor.MORE));
            case REMOVED -> change(line, "removed").withColor(color(StyleColor.LESS));
            case CHANGED -> change(line, "changed").withColor(color(StyleColor.MORE));
            case DONE -> text("swap.done").withColor(color(StyleColor.READY));
            case NOT_HEARD -> text("swap.not_heard", swap.partner).withColor(color(StyleColor.LESS));
            case TOO_FAST -> text("swap.too_fast").withColor(color(StyleColor.LESS));
        };
    }

    private int color(StyleColor color) {
        return style().color(color) & 0xFFFFFF;
    }

    /** Whoever turns the coins off or takes other ones: nobody can say any more how much it was. */
    private static Component money(long units) {
        return units == SwapTalk.ALL_MONEY || !Currency.current().hasPurse() ? text("swap.money") : Coins.text(Currency.current(), units);
    }

    private MutableComponent change(SwapTalk line, String what) {
        Component item = line.money() > 0 ? money(line.money()) : mentioned(line.item(), line.count() > 1 ? text("hint.amount", line.count(), line.item().getHoverName()) : line.item().getHoverName());
        return line.own() ? text("swap." + what + ".you", item) : text("swap." + what, swap.partner, item);
    }

    private static Component mentioned(ItemStack item, Component name) {
        return name.copy().withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM, new HoverEvent.ItemStackInfo(item))));
    }

    /** While somebody writes, no key does anything else. */
    public boolean isWriting() {
        return chat != null && chat.isFocused();
    }

    // ---------------------------------------------------------------- mouse and keys

    /** Coordinates relative to the window. */
    @Nullable
    private Target targetAt(double x, double y) {
        if (purse.covers(x + left, y + top)) return null;
        int slot = slotAt(x, y, LEFT_X, below(OWN_Y));
        if (slot >= 0) return minecraft.player.getInventory().getItem(slot).isEmpty() ? null : new Target.OwnSlot(slot);
        slot = slotAt(x, y, THEIRS_X, TOP_Y);
        if (slot >= 0) return theirs(slot).isEmpty() ? null : new Target.TheirSlot(slot);
        for (boolean own : new boolean[] {true, false}) {
            int left = own ? GIVE_X : LEFT_X, top = own ? below(OWN_Y) : TOP_Y;
            if (!inside(x, y, left, top, PLACE_COLUMNS * 18, 36)) continue;
            int place = (int) (x - left) / 18 + (int) (y - top) / 18 * PLACE_COLUMNS;
            return place < (own ? ownPlaces : theirPlaces).size() ? new Target.Place(own, place) : null;
        }
        if (inside(x, y, TEXT_X, ROWS_Y, TEXT_WIDTH, chatRows() * ROW)) {
            int row = firstRow() + (int) (y - ROWS_Y) / ROW;
            if (row >= rows.size()) return null;
            var style = font.getSplitter().componentStyleAtWidth(rows.get(row).text(), (int) (x - TEXT_X));
            if (style != null && style.getHoverEvent() != null && !rows.get(row).line().item().isEmpty()) return new Target.Link(rows.get(row).line(), row);
        }
        return null;
    }

    private static int slotAt(double x, double y, int left, int top) {
        if (x < left || x >= left + 9 * 18) return -1;
        for (int slot = 0; slot < SLOTS; slot += 9) if (y >= slotY(top, slot) && y < slotY(top, slot) + 18) return slot + (int) (x - left) / 18;
        return -1;
    }

    private int firstRow() {
        return Math.max(0, rows.size() - chatRows() - scroll);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        update();
        boolean overChat = chat.isMouseOver(mouseX, mouseY);
        if (!overChat) setFocused(null);
        double x = mouseX - left, y = mouseY - top;
        if (button == 0 && isOnBag(x, y) && !purse.covers(mouseX, mouseY)) {
            purse.ask(new PurseWindow.Question(text("swap.your_money"), swap.money(), swap::affordable, true, swap::offerMoney, null));
            return ownClick(button);
        }
        if (purse.isOpen()) {
            purse.clicked(mouseX, mouseY, button);
            return ownClick(button);
        }
        if (button == 0 && unread && isOnUnread(x, y)) {
            scrollTo(0);
            play(SoundEvents.UI_BUTTON_CLICK.value());
            return ownClick(button);
        }
        if (button == 0 && maxScroll() > 0 && inside(x, y, BAR_X - 1, ROWS_Y, BAR_WIDTH + 2, chatRows() * ROW)) {
            dragging = true;
            dragBar(y);
            return ownClick(button);
        }
        if (button == 0 && isOnTick(x, y)) {
            swap.agree(!swap.view().agreed());
            play(SoundEvents.UI_BUTTON_CLICK.value());
            return ownClick(button);
        }
        Target target = targetAt(x, y);
        if (!hand.isEmpty() && button <= 1 && isOnGiven(x, y)) {
            drop(target, button == 1);
            return ownClick(button);
        }
        if (button == 0 && hand.isEmpty() && hasControlDown() && target instanceof Target.OwnSlot own) { // Cmd on a Mac
            clickProblem = null;
            swap.show(own.slot());
            scrollTo(0);
            play(SoundEvents.UI_BUTTON_CLICK.value());
            return ownClick(button);
        }
        if (target != null && !(target instanceof Target.OwnSlot)) {
            if (button == 0) click(target, hasShiftDown() ? Integer.MAX_VALUE : 1);
            return ownClick(button);
        }
        super.mouseClicked(mouseX, mouseY, button); // the slots are the business of the game
        if (!overChat) setFocused(null); // or Enter would press the button again
        return true;
    }

    private int barHeight() {
        int track = chatRows() * ROW;
        return Math.max(SHORTEST_BAR, track * chatRows() / Math.max(1, rows.size()));
    }

    /** The middle of the bar follows the mouse. */
    private void dragBar(double y) {
        double share = (y - ROWS_Y - barHeight() / 2.0) / Math.max(1, chatRows() * ROW - barHeight());
        scrollTo((int) Math.round((1 - share) * maxScroll()));
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!dragging) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        dragBar(mouseY - top);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** The own tick: in the question, or above the other inventory as soon as it can be seen. */
    private boolean isOnTick(double x, double y) {
        if (swap.view().shown()) return inside(x, y, TICK_X - 1, TICK_Y - 1, FieldParts.CHECK + 2, FieldParts.CHECK + 2);
        return inside(x, y, ASK_YOU_X - 2, ASK_CHECK_Y - 2, FieldParts.CHECK + 7 + font.width(text("swap.you")), FieldParts.CHECK + 4);
    }

    private boolean isOnBag(double x, double y) {
        return coins && inside(x, y, BAG_X - 1, below(GIVE_MONEY_Y), 18, 18);
    }

    /** Does the small window for the own money lie at this place of the screen? */
    boolean isPurseAt(double mouseX, double mouseY) {
        return purse != null && purse.covers(mouseX, mouseY); // the game asks while the window is still being made
    }

    private boolean isOnUnread(double x, double y) {
        int width = Badge.width(font, text("swap.unread"));
        return inside(x, y, BAR_X - 3 - width, ROWS_Y + chatRows() * ROW - 9, width, 9);
    }

    private void click(Target target, int most) {
        hover(target);
        clickProblem = null;
        List<SlotUse> offer = new ArrayList<>(swap.own());
        switch (target) {
            case Target.Place place when place.own() -> {
                ItemStack stack = ownPlaces.get(place.place());
                Places.take(offer, stack, Math.min(most, stack.getCount()));
                swap.offer(offer);
            }
            case Target.TheirSlot their -> swap.point(their.slot());
            default -> { return; }
        }
        play(SoundEvents.UI_BUTTON_CLICK.value());
        update();
    }

    // ---------------------------------------------------------------- offering something of the inventory

    private static final int GIVE_ROWS = Places.MAX / PLACE_COLUMNS;

    /** Anywhere on the places for the own offer, whether something lies there or not. */
    private boolean isOnGiven(double x, double y) {
        return inside(x, y, GIVE_X, below(OWN_Y), PLACE_COLUMNS * 18, GIVE_ROWS * 18);
    }

    private void refuse(Component why) {
        clickProblem = why;
        play(SoundEvents.VILLAGER_NO);
    }

    /** The whole stack. Coins go into the purse, like in every window. */
    @Override
    void offerStack(Slot slot) {
        int i = slot.getContainerSlot();
        if (i >= SLOTS || left(i) <= 0) return;
        ItemStack stack = slot.getItem();
        hover(new Target.OwnSlot(i));
        if (Currency.current().coin(stack) != null) {
            ClientPurse.send(PurseRequest.store(i));
            play(SoundEvents.UI_BUTTON_CLICK.value());
            return;
        }
        if (ClientBoxes.isLocked(i)) {
            refuse(Boxes.why(stack));
            return;
        }
        List<SlotUse> offer = new ArrayList<>(swap.own());
        Places.add(offer, new SlotUse(i, left(i), stack.copyWithCount(1)));
        if (!swap.offer(offer)) {
            refuse(text("swap.hint.full", Places.MAX));
            return;
        }
        clickProblem = null;
        play(SoundEvents.UI_BUTTON_CLICK.value());
        update();
    }

    /** The item at the mouse goes back into the inventory and is offered there. If that is not possible it stays at the mouse. @param step only one piece of it */
    private void drop(@Nullable Target on, boolean step) {
        hover(on);
        ItemStack held = hand.held().copyWithCount(1);
        if (ClientBoxes.isLocked(SLOTS)) {
            refuse(Boxes.why(held));
            return;
        }
        List<Hand.Place> places = hand.places(step ? 1 : hand.held().getCount());
        List<SlotUse> offer = new ArrayList<>(swap.own());
        for (Hand.Place place : places) Places.add(offer, new SlotUse(place.slot().getContainerSlot(), place.count(), held));
        if (places.isEmpty() || Places.of(offer).size() > Places.MAX) {
            refuse(places.isEmpty() ? text("hint.no_room") : text("swap.hint.full", Places.MAX));
            return;
        }
        hand.put(places, this::clickSlot);
        swap.offer(offer);
        clickProblem = null;
        play(SoundEvents.UI_BUTTON_CLICK.value());
        update();
    }

    /** The server says in the chat of the window what has been taken away, to both. */
    @Override
    void inventoryMoved() {
        clickProblem = null;
        if (!hand.isEmpty()) swap.holdsSomething();
        swap.release();
        update();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (purse.covers(mouseX, mouseY)) {
            purse.scrolled(mouseY, scrollY);
            return true;
        }
        if (inside(mouseX - left, mouseY - top, LEFT_X, ROWS_Y - 3, 264, chatRows() * ROW + 18)) scrollTo(scroll + (int) Math.signum(scrollY));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
        if (isWriting()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) setFocused(null);
            else if (enter) {
                if (!chat.getValue().isBlank()) swap.say(chat.getValue());
                chat.setValue("");
                scrollTo(0);
            } else chat.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (purse.key(keyCode)) return true;
        if (enter && chat.active) {
            setFocused(chat);
            return true;
        }
        if (enter || keyCode == GLFW.GLFW_KEY_TAB || keyCode >= GLFW.GLFW_KEY_RIGHT && keyCode <= GLFW.GLFW_KEY_UP) return true; // no button has the focus here
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (coins != Currency.current().hasPurse()) rebuildWidgets(); // somebody has turned them on or off
        followStyle();
        update();
        hover(targetAt(mouseX - left, mouseY - top));
        boolean covered = purse.covers(mouseX, mouseY); // nothing below it lights up
        super.render(graphics, covered ? HIDDEN : mouseX, covered ? HIDDEN : mouseY, partialTick);
        purse.render(graphics, mouseX, mouseY, partialTick, PURSE_DEPTH);
        tooltip(graphics, mouseX, mouseY);
    }

    private void hover(@Nullable Target target) {
        ItemStack stack = target == null ? ItemStack.EMPTY : stack(target);
        // The same slot as long as the mouse stays on the same item: other mods measure the time with it.
        if (!Objects.equals(target, hoverTarget) || displaySlot == null || !ItemStack.matches(displaySlot.getItem(), stack)) displaySlot = stack.isEmpty() ? null : new DisplaySlot(stack, HIDDEN, HIDDEN);
        if (!Objects.equals(target, hoverTarget)) clickProblem = null;
        hoverTarget = target;
    }

    private ItemStack stack(Target target) {
        return switch (target) {
            case Target.OwnSlot own -> ItemStack.EMPTY; // that one is in a real slot
            case Target.TheirSlot their -> theirs(their.slot());
            case Target.Place place -> (place.own() ? ownPlaces : theirPlaces).get(place.place());
            case Target.Link link -> link.line().item();
        };
    }

    /** Every item that is in no real slot: the other inventory, both offers and what was mentioned. */
    @Override
    public Optional<ShownItem> shownItemAt(double mouseX, double mouseY) {
        Target target = targetAt(mouseX - left, mouseY - top);
        if (target == null || target instanceof Target.OwnSlot) return Optional.empty();
        int x, y;
        switch (target) {
            case Target.TheirSlot their -> {
                x = slotX(THEIRS_X, their.slot());
                y = slotY(TOP_Y, their.slot());
            }
            case Target.Place place -> {
                x = (place.own() ? GIVE_X : LEFT_X) + place.place() % PLACE_COLUMNS * 18;
                y = (place.own() ? below(OWN_Y) : TOP_Y) + place.place() / PLACE_COLUMNS * 18;
            }
            case Target.Link link -> {
                x = (int) (mouseX - left) - 8;
                y = ROWS_Y + (link.row() - firstRow()) * ROW - 4;
            }
            default -> throw new IllegalStateException();
        }
        return Optional.of(new ShownItem(stack(target), margin + x + 1, margin + y + 1));
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        Style style = style();
        shortened.clear();
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        picture(graphics, style);
        int headings = offsets.headings();
        label(graphics, style, text("swap.their_offer", swap.partner), LEFT_X + 1, 8 + headings, 94);
        label(graphics, style, text("swap.their_inventory", swap.partner), THEIRS_X + 1, 8 + headings, swap.view().shown() ? 148 : 160);
        label(graphics, style, text("swap.own_inventory"), LEFT_X + 1, below(166) + headings, 160);
        label(graphics, style, text("screen.give"), GIVE_X + 1, below(166) + headings, 88);
        for (int[] grid : new int[][] {{LEFT_X, TOP_Y, 5, 2}, {THEIRS_X, TOP_Y, 9, 3}, {THEIRS_X, TOP_HOTBAR_Y, 9, 1}, {LEFT_X, below(OWN_Y), 9, 3}, {LEFT_X, below(OWN_HOTBAR_Y), 9, 1}, {GIVE_X, below(OWN_Y), 5, 2}}) {
            slots(graphics, style, StyleSprite.SLOT, grid[0], grid[1], grid[2], grid[3]);
        }
        theirInventory(graphics, style);
        shows(graphics, style, headings, mouseX - left, mouseY - top);
        offer(graphics, style, false, LEFT_X, TOP_Y);
        offer(graphics, style, true, GIVE_X, below(OWN_Y));
        state(graphics, style, false, Component.literal(swap.partner), swap.view().theyReady(), swap.view().theirTrouble(), coins ? COIN_STATE_Y : STATE_Y + 5);
        state(graphics, style, true, text("swap.you"), swap.isReady() && !swap.isWaiting(), swap.view().trouble(), coins ? COIN_STATE_Y + 10 : STATE_Y + 21);
        if (coins) money(graphics, style, mouseX - left, mouseY - top);
        for (int i = 0; i < chatRows() && firstRow() + i < rows.size(); i++) graphics.drawString(font, rows.get(firstRow() + i).text(), TEXT_X, ROWS_Y + i * ROW, style.color(StyleColor.CHAT_TEXT));
        if (maxScroll() > 0) {
            int track = chatRows() * ROW, bar = barHeight(), y = ROWS_Y + (track - bar) * (maxScroll() - scroll) / maxScroll();
            graphics.fill(BAR_X, ROWS_Y, BAR_X + BAR_WIDTH, ROWS_Y + track, 0x60000000);
            graphics.fill(BAR_X, y, BAR_X + BAR_WIDTH, y + bar, style.color(StyleColor.ICON_DISABLED));
        }
        if (unread) {
            Component unreadText = text("swap.unread");
            Badge.draw(graphics, font, style, BAR_X - 3 - Badge.width(font, unreadText), ROWS_Y + chatRows() * ROW - 8, unreadText, StyleColor.BADGE_OPEN, StyleColor.BADGE_OPEN_TEXT);
        }
        graphics.pose().popPose();
    }

    /** The picture has the most rows a chat can have, those that are too many are left out. */
    private void picture(GuiGraphics graphics, Style style) {
        var texture = coins ? style.background().playersMoney() : style.background().players();
        minecraft.getTextureManager().getTexture(texture).setFilter(style.background().linear(), false);
        int width = WIDTH + 2 * margin, whole = PICTURE_HEIGHT + 2 * margin, upper = margin + ROWS_Y + chatRows() * ROW, from = margin + ROWS_Y + MOST_ROWS * ROW;
        graphics.blit(texture, -margin, -margin, width, upper, 0, 0, width, upper, width, whole);
        graphics.blit(texture, -margin, upper - margin, width, whole - from, 0, from, width, whole - from, width, whole);
    }

    /** The money of the other one is only there to look at, the own one has the purse as a button. */
    private void money(GuiGraphics graphics, Style style, int x, int y) {
        Currency currency = Currency.current();
        if (!currency.hasPurse()) return; // for one frame
        Component name = text("swap.money");
        int label = LEFT_X + 3, given = below(GIVE_MONEY_Y);
        graphics.drawString(font, name, label, MONEY_Y + 3, style.color(StyleColor.FIELD_TEXT));
        long theirs = swap.view().theirMoney(), own = swap.money();
        Money.right(graphics, font, Money.written(font, currency, theirs, MONEY_END - label - font.width(name) - 2), MONEY_END, MONEY_Y + 3, style.color(theirs == 0 ? StyleColor.ICON_DISABLED : StyleColor.FIELD_TEXT));
        PurseWindow.bag(graphics, style, BAG_X, given + 1, purse.isOpen() || isOnBag(x, y));
        Money.right(graphics, font, Money.written(font, currency, own, GIVE_MONEY_END - BAG_X - 18), GIVE_MONEY_END, given + 5, style.color(own == 0 ? StyleColor.ICON_DISABLED : StyleColor.FIELD_TEXT));
        blink(graphics, style, swap.moneyBlink(false), LEFT_X, MONEY_Y, 14);
        blink(graphics, style, swap.moneyBlink(true), GIVE_X, given, 18);
    }

    private static void blink(GuiGraphics graphics, Style style, @Nullable ClientSwap.Blink blink, int x, int y, int height) {
        long left = blink == null ? 0 : blink.until() - Util.getMillis();
        if (left <= 0 || left / 300 % 2 == 0) return;
        int color = style.color(blink.more() ? StyleColor.MORE : StyleColor.LESS);
        outline(graphics, x, y, PLACE_COLUMNS * 18, height, color);
        graphics.fill(x + 1, y + 1, x + PLACE_COLUMNS * 18 - 1, y + height - 1, color & 0xFFFFFF | 0x50000000);
    }

    private void theirInventory(GuiGraphics graphics, Style style) {
        if (!swap.view().shown()) {
            return;
        }
        for (int i = 0; i < SLOTS; i++) {
            int slot = i, x = slotX(THEIRS_X, i) + 1, y = slotY(TOP_Y, i) + 1;
            ItemStack stack = theirs(i);
            boolean pointed = swap.isPointed(false, i);
            if (pointed) glow(graphics, x, y);
            if (!stack.isEmpty()) {
                int offered = swap.view().theirs().stream().filter(use -> use.slot() == slot && ItemStack.isSameItemSameComponents(use.item(), stack)).mapToInt(SlotUse::count).sum();
                int left = stack.getCount() - offered;
                item(graphics, stack, left > 0 ? left : stack.getCount(), null, x, y);
                if (left <= 0) dim(graphics, style, x, y);
            }
            if (pointed) outline(graphics, x - 1, y - 1, 18, 18, style.color(StyleColor.MORE));
            if (hoverTarget instanceof Target.TheirSlot their && their.slot() == i) highlight(graphics, x, y);
        }
    }

    /** Whether both see the inventory of the other one. Nothing is shown before both of them want it. */
    private void shows(GuiGraphics graphics, Style style, int headings, int x, int y) {
        boolean agreed = swap.view().agreed(), theyAgreed = swap.view().theyAgreed(), hovered = isOnTick(x, y);
        Component how = text(minecraft.ON_OSX ? "swap.show_item.mac" : "swap.show_item");
        int end = freeUntil(LEFT_X + 9 * 18, below(166)), room = end - LEFT_X - 8 - font.width(text("swap.own_inventory"));
        if (font.width(how) <= room) graphics.drawString(font, how, end - font.width(how), below(166) + headings, style.color(StyleColor.TEXT) & 0xFFFFFF | 0x90000000, false);
        else TinyFont.draw(graphics, how.getString(), end - TinyFont.width(how.getString()), below(168) + headings, style.color(StyleColor.TEXT) & 0xFFFFFF | 0x90000000);
        if (swap.view().shown()) {
            FieldParts.check(graphics, style, TICK_X, TICK_Y, true, hovered);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 260); // in front of the places
        graphics.fill(ASK_X, ASK_Y, ASK_X + ASK_WIDTH, ASK_Y + ASK_HEIGHT, 0xE6211F28);
        int middle = ASK_X + ASK_WIDTH / 2;
        Component question = text("swap.show");
        graphics.drawString(font, question, middle - font.width(question) / 2, ASK_Y + 7, 0xFFFFFFFF);
        FieldParts.check(graphics, style, ASK_YOU_X, ASK_CHECK_Y, agreed, hovered);
        graphics.drawString(font, text("swap.you"), ASK_YOU_X + 15, ASK_CHECK_Y + 1, agreed || hovered ? 0xFFFFFFFF : 0xFFD0D0D0);
        FieldParts.check(graphics, style, ASK_THEY_X, ASK_CHECK_Y, theyAgreed, false);
        if (!theyAgreed) graphics.fill(ASK_THEY_X, ASK_CHECK_Y, ASK_THEY_X + FieldParts.CHECK, ASK_CHECK_Y + FieldParts.CHECK, 0x80211F28); // only to look at
        graphics.drawString(font, fit(Component.literal(swap.partner), ASK_THEY_X + 15, ASK_CHECK_Y + 1, ASK_X + ASK_WIDTH - ASK_THEY_X - 18), ASK_THEY_X + 15, ASK_CHECK_Y + 1, theyAgreed ? 0xFFFFFFFF : 0xFF808080);
        String key = agreed ? "swap.show.waiting" : theyAgreed ? "swap.show.they_agree" : "swap.show.both", name = swap.partner;
        while (font.width(text(key, name + DOTS)) > ASK_WIDTH - 8 && !name.isEmpty()) name = name.substring(0, name.length() - 1);
        Component state = text(key, name.equals(swap.partner) || font.width(text(key, swap.partner)) <= ASK_WIDTH - 8 ? swap.partner : name + DOTS);
        graphics.drawString(font, state, middle - font.width(state) / 2, ASK_Y + 44, agreed || theyAgreed ? 0xFFFFCE5A : 0xFFA0A0A0);
        graphics.pose().popPose();
    }

    /** In the middle of empty places, on a dark ground so that it can be read in every style. */
    private void note(GuiGraphics graphics, Component text, int middleX, int middleY, int width, int color) {
        List<FormattedCharSequence> lines = font.split(text, width);
        int y = middleY - lines.size() * 11 / 2;
        for (FormattedCharSequence line : lines) {
            int x = middleX - font.width(line) / 2;
            graphics.fill(x - 2, y, x + font.width(line) + 2, y + 11, 0xB4202020);
            graphics.drawString(font, line, x, y + 2, color);
            y += 11;
        }
    }

    private static void glow(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + 16, y + 16, GLOW);
    }

    private static void outline(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 260); // in front of the items
        graphics.renderOutline(x, y, width, height, color);
        graphics.pose().popPose();
    }

    private static void mark(GuiGraphics graphics, int x, int y, int color) {
        outline(graphics, x, y, 18, 18, color);
        graphics.fill(x + 1, y + 1, x + 17, y + 17, color & 0xFFFFFF | 0x50000000);
    }

    private void offer(GuiGraphics graphics, Style style, boolean own, int left, int top) {
        List<ItemStack> places = own ? ownPlaces : theirPlaces;
        for (int i = 0; i < places.size() && i < Places.MAX; i++) item(graphics, places.get(i), places.get(i).getCount(), null, left + i % PLACE_COLUMNS * 18 + 1, top + i / PLACE_COLUMNS * 18 + 1);
        // Only a hint, giving something away is fine. The other player does not see it.
        if (!own && theirPlaces.isEmpty() && swap.view().theirMoney() == 0 && (!ownPlaces.isEmpty() || swap.money() > 0)) note(graphics, text("swap.for_nothing"), left + PLACE_COLUMNS * 9, top + 18, 80, style.color(StyleColor.MORE));
        int restless = own ? swap.view().restless() : swap.view().theirRestless();
        for (int i = 0; i < places.size() && i < Places.MAX; i++) if ((restless >> i & 1) != 0) mark(graphics, left + i % PLACE_COLUMNS * 18, top + i / PLACE_COLUMNS * 18, style.color(StyleColor.MORE));
        int locked = own ? swap.view().locked() : swap.view().theirLocked();
        for (int i = 0; i < places.size() && i < Places.MAX; i++) if ((locked >> i & 1) != 0) locked(graphics, style, left + i % PLACE_COLUMNS * 18 + 1, top + i / PLACE_COLUMNS * 18 + 1);
        long now = Util.getMillis();
        for (ClientSwap.Blink blink : swap.blinks(own)) {
            if (blink.place() >= Places.MAX || blink.until() <= now || (blink.until() - now) / 300 % 2 == 0) continue;
            if ((restless >> blink.place() & 1) == 0) mark(graphics, left + blink.place() % PLACE_COLUMNS * 18, top + blink.place() / PLACE_COLUMNS * 18, style.color(blink.more() ? StyleColor.MORE : StyleColor.LESS));
        }
        if (own ? swap.isReady() && !swap.isWaiting() : swap.view().theyReady()) outline(graphics, left - 1, top - 1, PLACE_COLUMNS * 18 + 2, 38, style.color(StyleColor.READY));
        if (hoverTarget instanceof Target.Place place && place.own() == own) highlight(graphics, left + place.place() % PLACE_COLUMNS * 18 + 1, top + place.place() / PLACE_COLUMNS * 18 + 1);
    }

    /** With something at the mouse the button does nothing, and the own sign says why. For the other one this player just chooses. */
    private boolean mustPutDown() {
        return !hand.isEmpty() && !swap.view().isEmpty();
    }

    /** The sign says what the player is doing, or what keeps the time from running. It is always whole, a long name gives way. */
    private void state(GuiGraphics graphics, Style style, boolean own, Component name, boolean ready, SwapTrouble trouble, int y) {
        Component state = text(trouble == SwapTrouble.NO_ROOM ? "swap.no_room" : trouble == SwapTrouble.FULL_BOX ? "swap.full_box" : trouble == SwapTrouble.CHANGING ? "swap.changing" : own && trouble == SwapTrouble.NONE && mustPutDown() ? "swap.put_down" : ready ? "swap.ready" : "swap.choosing");
        StyleColor color = trouble == SwapTrouble.NO_ROOM || trouble == SwapTrouble.FULL_BOX ? StyleColor.BADGE_BAD : trouble == SwapTrouble.NONE && ready ? StyleColor.BADGE_GOOD : StyleColor.BADGE_OPEN;
        StyleColor letters = color == StyleColor.BADGE_BAD ? StyleColor.BADGE_BAD_TEXT : color == StyleColor.BADGE_GOOD ? StyleColor.BADGE_GOOD_TEXT : StyleColor.BADGE_OPEN_TEXT;
        int width = Badge.width(font, state), right = LEFT_X + STATE_WIDTH - 4;
        Badge.draw(graphics, font, style, right - width, y, state, color, letters);
        graphics.drawString(font, fit(name, TEXT_X, y, right - width - 3 - TEXT_X), TEXT_X, y, style.color(StyleColor.FIELD_TEXT));
    }

    /** What is offered is pale, of a part of a stack the rest is shown. Other mods draw their own slots with this too (Trash Slot). */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.x == HIDDEN) return;
        if (slot.container != minecraft.player.getInventory() || slot.getContainerSlot() >= SLOTS) {
            super.renderSlot(graphics, slot);
            return;
        }
        int left = left(slot.getContainerSlot());
        boolean pointed = swap.isPointed(true, slot.getContainerSlot());
        if (pointed) glow(graphics, slot.x, slot.y);
        boolean large = isLarge(slot);
        renderSlot(graphics, slot, left > 0 ? left : slot.getItem().getCount());
        if (left <= 0 && slot.hasItem()) offered(graphics, style(), slot.x, slot.y, large);
        if (left > 0 && ClientBoxes.isLocked(slot.getContainerSlot())) {
            if (large) lock(graphics, style(), slot.x, slot.y);
            else locked(graphics, style(), slot.x, slot.y);
        }
        if (pointed && !large) outline(graphics, slot.x - 1, slot.y - 1, 18, 18, style().color(StyleColor.MORE));
    }

    @Override
    void frameBehind(GuiGraphics graphics, Slot slot) {
        if (slot.container == minecraft.player.getInventory() && slot.getContainerSlot() < SLOTS && swap.isPointed(true, slot.getContainerSlot())) graphics.renderOutline(slot.x - 1, slot.y - 1, 18, 18, style().color(StyleColor.MORE));
    }

    // ---------------------------------------------------------------- tooltips

    private void tooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (purse.covers(mouseX, mouseY)) {
            purse.drawHint(graphics, mouseX, mouseY);
            return;
        }
        if (clickProblem != null) hint(graphics, List.of(bad(clickProblem)), mouseX, mouseY);
        else if (hoverTarget instanceof Target.OwnSlot) renderTooltip(graphics, mouseX, mouseY); // the one of the game
        else if (hoverTarget != null) itemTooltip(graphics, displaySlot, shownItemAt(mouseX, mouseY).orElse(null), mouseX, mouseY);
        else hint(graphics, fieldHint(mouseX - left, mouseY - top), mouseX, mouseY);
    }

    @Nullable
    private List<Component> moneyHint(int x, int y) {
        Currency currency = Currency.current();
        if (!currency.hasPurse()) return null;
        if (inside(x, y, COIN_CANCEL_X, below(COIN_TRADE_Y), COIN_CANCEL_WIDTH, BUTTON_HEIGHT)) return List.of(text("swap.cancel"));
        if (isOnBag(x, y)) {
            long inPurse = ClientPurse.wallet().money(), all = currency.units(new InventoryDraft(minecraft.player.getInventory().items), ClientPurse.wallet());
            List<Component> lines = new ArrayList<>(List.of(Coins.text(currency, all)));
            if (all > inPurse) lines.addAll(List.of(muted(text("purse.in_purse", Coins.text(currency, inPurse))), muted(text("purse.in_inventory", Coins.text(currency, all - inPurse)))));
            lines.add(muted(text("swap.hint.money")));
            return lines;
        }
        if (inside(x, y, GIVE_X, below(GIVE_MONEY_Y), PLACE_COLUMNS * 18, 18) && swap.money() > 0) return List.of(text("swap.hint.your_money", Coins.text(currency, swap.money())));
        if (inside(x, y, LEFT_X, MONEY_Y, STATE_WIDTH, 14) && swap.view().theirMoney() > 0) return List.of(text("swap.hint.their_money", swap.partner, Coins.text(currency, swap.view().theirMoney())));
        return null;
    }

    @Nullable
    private List<Component> fieldHint(int x, int y) {
        if (isOnTick(x, y)) return List.of(text(swap.view().shown() ? "swap.hint.hide" : "swap.hint.show", swap.partner));
        if (coins && moneyHint(x, y) instanceof List<Component> lines) return lines;
        if (inside(x, y, LEFT_X, below(164), 9 * 18, 12)) return List.of(muted(text(minecraft.ON_OSX ? "swap.hint.show_item.mac" : "swap.hint.show_item", swap.partner)));
        if (inside(x, y, GIVE_X, below(OWN_Y), PLACE_COLUMNS * 18, 36)) return hand.isEmpty() ? List.of(muted(text("swap.hint.offer")), muted(text("hint.give.drop"))) : List.of(muted(text("swap.hint.offer.one")));
        return shortenedAt(x, y);
    }
}
