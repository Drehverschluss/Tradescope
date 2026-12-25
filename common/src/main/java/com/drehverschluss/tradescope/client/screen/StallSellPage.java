package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;
import static com.drehverschluss.tradescope.client.screen.ItemWindow.inside;

import com.drehverschluss.tradescope.client.ClientBoxes;
import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTarget;
import com.drehverschluss.tradescope.client.items.ItemTarget.Amount;
import com.drehverschluss.tradescope.client.screen.ItemWindow.ShownItem;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallSave;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.network.stall.StallView.Shown;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallShop;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Goods, wishes, prices and earnings. It works like the editor for merchants, with one difference: goods and what is paid in are real. They leave the inventory as
 * soon as the server has taken them, so they need no saving. Amounts, prices and wanted items are notes until they are saved.
 */
final class StallSellPage extends StallPage {
    private static final int GOODS_X = 113, PRICE_X = 165, ITEM_Y = 34, STOCK_Y = 60, FIELD_X = 110, FIELD_WIDTH = 94, FIELD_END = 201, BUTTON_X = 113, BUTTON_WIDTH = 88, FILL_Y = 73, TAKE_Y = 92, BUTTON_HEIGHT = 15;
    private static final int RIGHT_X = 206, RIGHT_WIDTH = 66, EARNINGS_X = 212, EARNINGS_PLACES = 3, COLLECT_X = 210, COLLECT_Y = 55, COLLECT_WIDTH = 58, COLLECT_HEIGHT = 14, SAVE_Y = 76, SET_UP_Y = 97;
    private static final int TEXT_X = 21, DOT_X = 80, GAP = 4, COUNT_END = 94, EXPERIENCE_X = 150, EXPERIENCE_MAX_X = 170, EXPERIENCE_Y = 9, EXPERIENCE_WIDTH = 102, EXPERIENCE_HEIGHT = 5;
    private static final int X = OfferList.X, Y = OfferList.Y, WIDTH = OfferList.WIDTH, ROW_X = OfferList.ROW_X, ROW_WIDTH = OfferRow.WIDTH, ROW_HEIGHT = OfferRow.HEIGHT;
    private static final int COLUMNS = 9, HOTBAR = 9, ROWS = 3, LARGE_STEP = 10, NOWHERE = -1, IN_LIST = -2, CLICK_DISTANCE = 4;

    /** Changes of one row that are not saved yet. The keys of new rows are negative, all others are the ids of the server. */
    private record Note(ItemStack item, int amount, List<ItemStack> price, int sent) {
        Note sent(int number) {
            return new Note(item, amount, price, number);
        }

        boolean sameAs(Note other) {
            return amount == other.amount && ItemStack.isSameItemSameComponents(item, other.item) && ItemStack.listMatches(price, other.price);
        }
    }

    /** A row as the window shows it. {@code real}: null as long as it was never saved. */
    private record Entry(int key, boolean buys, @Nullable Shown real, Note note, boolean changed) {
        /** What really lies there. */
        int count() {
            return real == null ? 0 : buys ? real.paidIn().stream().mapToInt(ItemStack::getCount).sum() : real.count();
        }

        int count(ItemStack like) {
            return real == null ? 0 : real.paidIn().stream().filter(stack -> ItemStack.isSameItemSameComponents(stack, like)).mapToInt(ItemStack::getCount).sum();
        }

        /** How often the stall can still pay. */
        int uses() {
            return note.price.stream().mapToInt(pay -> count(pay) / pay.getCount()).min().orElse(0);
        }
    }

    /** One line of the list: a row, an empty place, or a place that comes with a higher level. */
    private record Row(@Nullable Entry entry, boolean buys, int tier, int y) {}

    private final Map<Integer, Note> notes = new LinkedHashMap<>();
    private int lastNew;
    /** Key of the row in the middle, 0 for none. */
    private int selected;
    /** This wish was just added, so the row the server makes of it is selected. */
    private boolean follows;
    private List<Entry> entries = List.of();
    private List<Row> rows = List.of();
    private int divider, height, scroll;
    private boolean scrolling, saving;

    /** At the mouse pointer, only a picture of what is in the inventory. */
    private ItemStack held = ItemStack.EMPTY;
    private int heldFrom = NOWHERE, pressedSlot = NOWHERE, pressedButton;
    private double pressedX, pressedY;
    /** The hotbar in the place of the inventory, if the window has no room for both. */
    private boolean hotbar;

    private StyledButton fill, take, collect, save;

    StallSellPage(StallScreen window) {
        super(window);
    }

    @Override
    String picture() {
        return "stall_sell";
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    private static Inventory inventory() {
        return Minecraft.getInstance().player.getInventory();
    }

    // ---------------------------------------------------------------- rows

    private int places() {
        return window.view.level().places().get(window.view.level().tier() - 1);
    }

    private ItemStack item(Shown real) {
        return window.getMenu().known.getOrDefault(real.mark(), ItemStack.EMPTY);
    }

    private Note saved(Shown real) {
        return new Note(item(real), real.amount(), real.price(), 0);
    }

    private int used() {
        return entries.size();
    }

    /** Everything that depends on the server and the notes. */
    private void arrange() {
        List<Entry> now = new ArrayList<>();
        for (Shown real : window.view.rows()) {
            Note saved = saved(real), note = notes.getOrDefault(real.id(), saved);
            now.add(new Entry(real.id(), real.buys(), real, note, !note.sameAs(saved)));
        }
        notes.forEach((key, note) -> { if (key < 0) now.add(new Entry(key, true, null, note, true)); });
        entries = now;
        List<Row> placed = new ArrayList<>();
        int y = Y + 1;
        for (boolean buys : new boolean[] {false, true}) {
            if (buys) {
                divider = y + 1;
                y += 15;
            }
            for (Entry entry : entries) if (entry.buys == buys) y = place(placed, new Row(entry, buys, 0, y));
            if (used() < places()) y = place(placed, new Row(null, buys, 0, y));
        }
        // What comes next, place by place.
        List<Integer> places = window.view.level().places();
        for (int tier = window.view.level().tier() + 1; tier <= StallData.TIERS; tier++) for (int i = places.get(tier - 2); i < places.get(tier - 1); i++) y = place(placed, new Row(null, false, tier, y));
        rows = placed;
        height = y - Y;
        scrollTo(scroll);
        if (entry() == null) selected = entries.isEmpty() ? 0 : entries.getFirst().key;
    }

    private static int place(List<Row> placed, Row row) {
        placed.add(row);
        return row.y + ROW_HEIGHT;
    }

    @Nullable
    private Entry entry() {
        return entry(selected);
    }

    @Nullable
    private Entry entry(int key) {
        return entries.stream().filter(entry -> entry.key == key).findFirst().orElse(null);
    }

    private void change(Entry entry, ItemStack item, int amount, List<ItemStack> price) {
        Note note = new Note(item.copyWithCount(1), Math.clamp(amount, 1, item.getMaxStackSize()), List.copyOf(price), 0);
        if (entry.real != null && note.sameAs(saved(entry.real))) notes.remove(entry.key);
        else notes.put(entry.key, note);
        arrange();
    }

    @Override
    boolean isChanged() {
        return !notes.isEmpty();
    }

    /** Row by row: whatever is refused stays here as it is. */
    @Override
    void save() {
        for (Map.Entry<Integer, Note> one : List.copyOf(notes.entrySet())) {
            Entry entry = entry(one.getKey());
            if (entry == null) continue;
            Note note = one.getValue();
            int number = ClientStall.save(window.getMenu(), Math.max(0, entry.key), entry.real == null ? 0 : entry.real.mark(), entry.buys ? note.item : ItemStack.EMPTY, note.amount, note.price);
            notes.put(entry.key, note.sent(number));
            if (entry.key == selected && entry.key < 0) follows = true;
        }
        saving = !notes.isEmpty();
    }

    @Override
    void answered(StallView view) {
        for (Map.Entry<Integer, Note> one : List.copyOf(notes.entrySet())) {
            if (one.getValue().sent == 0 || one.getValue().sent != view.answered()) continue;
            if (view.problem().isPresent()) {
                notes.put(one.getKey(), one.getValue().sent(0));
                saving = false;
                continue;
            }
            notes.remove(one.getKey());
            if (follows && one.getKey() == selected && !view.rows().isEmpty()) {
                selected = view.rows().getLast().id();
                follows = false;
            }
        }
        // A row somebody else has removed meanwhile
        notes.keySet().removeIf(key -> key > 0 && view.rows().stream().noneMatch(row -> row.id() == key));
        if (saving && notes.values().stream().noneMatch(note -> note.sent != 0)) {
            saving = false;
            if (notes.isEmpty()) window.saved();
        }
        if (newGoods && !view.rows().isEmpty()) {
            newGoods = false;
            if (view.problem().isEmpty()) {
                selected = view.rows().getLast().id();
                arrange();
                reveal();
            }
        }
    }

    // ---------------------------------------------------------------- widgets

    @Override
    void init() {
        if (StallScreen.showsHotbar()) hotbar = false;
        fill = window.button(BUTTON_X, FILL_Y, BUTTON_WIDTH, BUTTON_HEIGHT, Component.empty(), () -> ClientStall.ask(window.getMenu(), Action.FILL, selected));
        take = window.button(BUTTON_X, TAKE_Y, BUTTON_WIDTH, BUTTON_HEIGHT, Component.empty(), this::takeOut);
        collect = window.button(COLLECT_X, COLLECT_Y, COLLECT_WIDTH, COLLECT_HEIGHT, text("stall.window.collect"), () -> ClientStall.ask(window.getMenu(), Action.COLLECT, 0));
        save = window.button(RIGHT_X, SAVE_Y, RIGHT_WIDTH, 16, text("editor.save"), this::save);
        window.button(RIGHT_X, SET_UP_Y, RIGHT_WIDTH, 17, text("stall.window.set_up"), () -> window.show(true));
        arrange();
    }

    private void takeOut() {
        Entry entry = entry();
        if (entry == null) return;
        if (entry.count() > 0) ClientStall.ask(window.getMenu(), Action.TAKE_OUT, entry.key);
        else {
            notes.remove(entry.key);
            if (entry.key > 0) ClientStall.ask(window.getMenu(), Action.REMOVE, entry.key);
            arrange();
        }
    }

    /** Why nothing can be paid in: what the stall pays with has to be known to the server first. */
    private boolean isPriceOpen(Entry entry) {
        return entry.real == null || !ItemStack.listMatches(entry.note.price, entry.real.price()) || entry.note.price.isEmpty();
    }

    @Override
    void update() {
        arrange();
        Entry entry = entry();
        fill.visible = take.visible = entry != null;
        if (entry != null) {
            fill.setMessage(text(entry.buys ? "stall.window.pay_in" : "stall.window.fill"));
            fill.active = entry.buys ? !isPriceOpen(entry) : entry.count() < entry.note.item.getMaxStackSize();
            take.setMessage(text(entry.count() > 0 ? "stall.window.take_out" : "stall.window.remove"));
        }
        collect.active = !window.view.earnings().isEmpty();
        boolean changed = isChanged();
        save.color = changed ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_GAIN;
        save.setMessage(text(saving ? "editor.saving" : changed ? "editor.save" : "editor.saved"));
    }

    /** What is at the pointer is only as real as what is left in its slot. */
    @Override
    void tick() {
        if (held.isEmpty() || heldFrom == IN_LIST) return; // that one is only a pattern
        ItemStack there = inventory().getItem(heldFrom);
        if (!ItemStack.isSameItemSameComponents(there, held)) putBack();
        else if (there.getCount() < held.getCount()) held.setCount(there.getCount());
    }

    // ---------------------------------------------------------------- items

    private boolean newGoods;

    private interface Taker {
        void take(ItemStack stack, Amount amount);
    }

    /** @param real only for something out of the own inventory, never for a pattern */
    private record Target(int x, int y, boolean filled, boolean real, Taker taker) {}

    /** Every place that takes the item at the pointer. */
    private List<Target> targets() {
        List<Target> targets = new ArrayList<>();
        if (window.isBusy()) return targets;
        for (Row row : rows) {
            int y = row.y - scroll;
            if (row.tier > 0 || y < Y || y + ROW_HEIGHT > Y + visible()) continue;
            if (row.entry == null) targets.add(new Target(ROW_X, y, false, !row.buys, row.buys ? this::wish : this::lay));
            else targets.add(new Target(ROW_X, y, true, !row.entry.buys, (stack, amount) -> into(row.entry, stack, amount)));
        }
        Entry entry = entry();
        if (entry == null) return targets;
        targets.add(new Target(GOODS_X, ITEM_Y, true, !entry.buys, (stack, amount) -> into(entry, stack, amount)));
        for (int i = 0; i < StallShop.PRICES; i++) {
            int place = i;
            if (i <= entry.note.price.size()) targets.add(new Target(PRICE_X + i * 18, ITEM_Y, i < entry.note.price.size(), false, (stack, amount) -> price(entry, place, stack, amount)));
        }
        return targets;
    }

    /** The places that take what is at the pointer. */
    private List<Target> openTargets() {
        return heldFrom == IN_LIST ? targets().stream().filter(target -> !target.real).toList() : targets();
    }

    @Override
    List<ItemTarget> patternPlaces() {
        return targets().stream().filter(target -> !target.real).map(target -> new ItemTarget(target.x, target.y, 18, 18, target.filled, target.taker::take)).toList();
    }

    @Override
    boolean isHolding() {
        return !held.isEmpty();
    }

    @Override
    void hold(ItemStack stack, double x, double y, int button) {
        putBack();
        if (stack.isEmpty() || window.isBusy()) return;
        held = stack.copy();
        heldFrom = pressedSlot = IN_LIST;
        pressedButton = button;
        pressedX = x;
        pressedY = y;
    }

    private static int count(ItemStack stack, Amount amount) {
        return amount == Amount.ONE ? 1 : stack.getCount();
    }

    /** Real goods into a new row. */
    private void lay(ItemStack stack, Amount amount) {
        newGoods = true;
        ClientStall.ask(window.getMenu(), Action.PUT, 0, heldFrom, count(stack, amount));
        window.click();
    }

    /** Something the stall wants, only a pattern. The number counts. */
    private void wish(ItemStack stack, Amount amount) {
        stack = Boxes.asPattern(stack);
        if (isTooLarge(stack)) return;
        selected = --lastNew;
        notes.put(selected, new Note(stack.copyWithCount(1), count(stack, amount), List.of(), 0));
        arrange();
        reveal();
        window.click();
    }

    private void into(Entry entry, ItemStack stack, Amount amount) {
        selected = entry.key;
        if (entry.buys) {
            stack = Boxes.asPattern(stack);
            if (isTooLarge(stack)) return;
            boolean more = amount == Amount.ONE && ItemStack.isSameItemSameComponents(entry.note.item, stack);
            boolean keeps = amount == Amount.LISTED && stack.getCount() == 1; // one from a list only means the item
            change(entry, stack, more ? entry.note.amount + 1 : keeps ? entry.note.amount : count(stack, amount), entry.note.price);
        } else if (ItemStack.isSameItemSameComponents(entry.note.item, stack)) {
            ClientStall.ask(window.getMenu(), Action.FILL, entry.key, heldFrom, count(stack, amount));
        } else if (entry.count() > 0) {
            window.refuse(text("stall.answer.take_out_first"));
            return;
        } else {
            notes.remove(entry.key); // the old price does not belong to these goods
            ClientStall.ask(window.getMenu(), Action.PUT, entry.key, heldFrom, count(stack, amount));
        }
        window.click();
    }

    private void price(Entry entry, int place, ItemStack given, Amount amount) {
        ItemStack stack = Boxes.asPattern(given);
        if (isTooLarge(stack)) return;
        List<ItemStack> price = new ArrayList<>(entry.note.price);
        ItemStack before = place < price.size() ? price.get(place) : ItemStack.EMPTY, now = ItemTarget.put(before, stack, amount);
        for (int i = 0; i < price.size(); i++) {
            if (i == place || !ItemStack.isSameItemSameComponents(price.get(i), stack)) continue;
            window.refuse(text("stall.window.notice.twice"));
            return;
        }
        if (place < price.size()) price.set(place, now);
        else price.add(now);
        change(entry, entry.note.item, entry.note.amount, price);
        window.click();
    }

    /** With an empty hand. */
    private void changePrice(Entry entry, int place, int by) {
        List<ItemStack> price = new ArrayList<>(entry.note.price);
        ItemStack pay = price.get(place);
        if (by == 0) price.remove(place);
        else price.set(place, pay.copyWithCount(Math.clamp(pay.getCount() + by, 1, pay.getMaxStackSize())));
        change(entry, entry.note.item, entry.note.amount, price);
    }

    /** A pattern goes to the server as a whole, a box full of books does not fit. */
    @SuppressWarnings("deprecation") // NeoForge deprecates the vanilla constructor, common has no other
    private boolean isTooLarge(ItemStack stack) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), Minecraft.getInstance().level.registryAccess());
        ItemStack.STREAM_CODEC.encode(buffer, stack);
        boolean large = buffer.readableBytes() > StallSave.MOST_DATA;
        buffer.release();
        if (large) window.refuse(text("stall.window.notice.large_pattern"));
        return large;
    }

    /** What the inventory shows in this slot: without what is at the pointer. */
    private ItemStack inventory(int slot) {
        ItemStack stack = inventory().getItem(slot);
        if (slot != heldFrom || held.isEmpty() || !ItemStack.isSameItemSameComponents(stack, held)) return stack;
        return stack.getCount() <= held.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - held.getCount());
    }

    /** A box with something in it, neither goods nor a pattern. */
    private boolean isLockedBox(int slot) {
        if (!ClientBoxes.isLocked(slot)) return false;
        window.refuse(Boxes.why(inventory().getItem(slot)));
        return true;
    }

    private void take(int slot, boolean half) {
        ItemStack stack = inventory().getItem(slot);
        putBack();
        if (stack.isEmpty() || isLockedBox(slot)) return;
        held = stack.copyWithCount(half ? Math.ceilDiv(stack.getCount(), 2) : stack.getCount());
        heldFrom = slot;
    }

    private void putBack() {
        held = ItemStack.EMPTY;
        heldFrom = NOWHERE;
    }

    private void drop(Target target, boolean one) {
        target.taker.take(held.copy(), one ? Amount.ONE : heldFrom == IN_LIST ? Amount.LISTED : Amount.ALL);
        if (one) held.shrink(1);
        if (!one || held.isEmpty()) putBack();
    }

    /** Shift-click: to the row in the middle if it can use the item, otherwise into a new one. */
    private void send(int slot, boolean half) {
        ItemStack stack = inventory().getItem(slot);
        if (stack.isEmpty() || isLockedBox(slot)) return;
        int count = half ? Math.ceilDiv(stack.getCount(), 2) : stack.getCount();
        Entry entry = entry();
        boolean goods = entry != null && !entry.buys && ItemStack.isSameItemSameComponents(entry.note.item, stack) && entry.count() < stack.getMaxStackSize();
        boolean payment = entry != null && entry.buys && !isPriceOpen(entry) && entry.note.price.stream().anyMatch(pay -> ItemStack.isSameItemSameComponents(pay, stack));
        if (goods || payment) ClientStall.ask(window.getMenu(), Action.FILL, entry.key, slot, count);
        else if (used() >= places()) {
            window.refuse(text("stall.answer.no_place"));
            return;
        } else {
            newGoods = true;
            ClientStall.ask(window.getMenu(), Action.PUT, 0, slot, count);
        }
        window.click();
    }

    // ---------------------------------------------------------------- places

    private int visible() {
        return OfferList.HEIGHT + MerchantWindow.extraHeight();
    }

    private int track() {
        return TradeScreen.SCROLL_TRACK + MerchantWindow.extraHeight();
    }

    private int maxScroll() {
        return Math.max(0, height - visible());
    }

    private void scrollTo(int to) {
        scroll = Mth.clamp(to, 0, maxScroll());
    }

    private void reveal() {
        rows.stream().filter(row -> row.entry != null && row.entry.key == selected).findFirst().ifPresent(row -> scrollTo(Mth.clamp(scroll, row.y + 2 * ROW_HEIGHT - Y - visible(), row.y - Y - 1)));
    }

    @Nullable
    private Row rowAt(double x, double y) {
        if (x < ROW_X || x >= ROW_X + ROW_WIDTH || y < Y || y >= Y + visible()) return null;
        return rows.stream().filter(row -> y + scroll >= row.y && y + scroll < row.y + ROW_HEIGHT).findFirst().orElse(null);
    }

    private int slotAt(double x, double y) {
        if (StallScreen.showsHotbar() && inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS * 18, 18)) return (int) (x - TradeScreen.INVENTORY_X) / 18;
        if (!inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS * 18, ROWS * 18)) return NOWHERE;
        int slot = (int) (x - TradeScreen.INVENTORY_X) / 18 + (int) (y - TradeScreen.INVENTORY_Y) / 18 * COLUMNS;
        return !hotbar ? slot + HOTBAR : slot < HOTBAR ? slot : NOWHERE;
    }

    private static int slotX(int slot) {
        return TradeScreen.INVENTORY_X + slot % COLUMNS * 18;
    }

    private static int slotY(int slot) {
        return slot < HOTBAR ? StallScreen.showsHotbar() ? TradeScreen.HOTBAR_Y : TradeScreen.INVENTORY_Y : TradeScreen.INVENTORY_Y + (slot / COLUMNS - 1) * 18;
    }

    /** 0 for the inventory, 1 for the hotbar, -1 for none of the two words. */
    private int tabAt(double x, double y) {
        if (StallScreen.showsHotbar() || !inside(x, y, TradeScreen.INVENTORY_X, tabsY() - 1, COLUMNS * 18, 9)) return -1;
        return x < TradeScreen.INVENTORY_X + 1 + font().width(text("editor.inventory")) ? 0 : x >= tabX() && x < tabX() + font().width(text("editor.hotbar")) ? 1 : -1;
    }

    private static int tabX() {
        return TradeScreen.INVENTORY_X + 1 + font().width(text("editor.inventory")) + 10;
    }

    private int tabsY() {
        return TradeScreen.INVENTORY_Y - 9 + window.offsets.headings();
    }

    /** Number of the filled place for the price, -1 if the mouse is on none. */
    private int priceAt(double x, double y) {
        Entry entry = entry();
        if (entry != null) for (int i = 0; i < entry.note.price.size(); i++) if (inside(x, y, PRICE_X + i * 18, ITEM_Y, 18, 18)) return i;
        return -1;
    }

    // ---------------------------------------------------------------- mouse and keys

    @Override
    void click(double x, double y, int button) {
        if (button != 0 && button != 1) return;
        if (button == 0 && maxScroll() > 0 && inside(x, y, TradeScreen.SCROLLER_X, TradeScreen.SCROLLER_Y, TradeScreen.SCROLLER_WIDTH, track())) {
            scrolling = true;
            dragScroller(y);
            return;
        }
        int tab = tabAt(x, y), slot = slotAt(x, y);
        if (tab >= 0) {
            hotbar = tab == 1;
            return;
        }
        if (window.isBusy()) return;
        if (!held.isEmpty()) {
            Target target = openTargets().stream().filter(place -> inside(x, y, place.x, place.y, 18, 18)).findFirst().orElse(null);
            if (target != null) drop(target, button == 1);
            else if (slot >= 0 && slot != heldFrom) take(slot, button == 1);
            else putBack();
            return;
        }
        if (slot >= 0) {
            if (Screen.hasShiftDown()) {
                send(slot, button == 1);
                return;
            }
            take(slot, button == 1);
            pressedSlot = slot;
            pressedButton = button;
            return;
        }
        Row row = rowAt(x, y);
        if (row != null) {
            if (row.entry != null) {
                selected = row.entry.key;
                window.click();
            }
            return;
        }
        int price = priceAt(x, y);
        if (price >= 0) changePrice(entry(), price, 0);
    }

    private void dragScroller(double y) {
        double share = (y - TradeScreen.SCROLLER_Y - TradeScreen.SCROLLER_HEIGHT / 2.0) / (track() - TradeScreen.SCROLLER_HEIGHT);
        scrollTo((int) Math.round(share * maxScroll()));
    }

    @Override
    boolean drag(double x, double y) {
        if (scrolling) dragScroller(y);
        return scrolling;
    }

    /** Letting go somewhere else than in the slot where the click started: the item was dragged there. */
    @Override
    void release(double x, double y, int button) {
        scrolling = false;
        int from = pressedSlot;
        pressedSlot = NOWHERE;
        if (from == NOWHERE || button != pressedButton || held.isEmpty() || (from == IN_LIST ? Math.hypot(x - pressedX, y - pressedY) < CLICK_DISTANCE : slotAt(x, y) == from)) return;
        openTargets().stream().filter(place -> inside(x, y, place.x, place.y, 18, 18)).findFirst().ifPresent(target -> drop(target, false));
        putBack();
    }

    @Override
    void wheel(double x, double y, double notches) {
        int by = (notches > 0 ? 1 : -1) * (Screen.hasShiftDown() ? LARGE_STEP : 1), price = priceAt(x, y);
        if (inside(x, y, 0, 0, TradeScreen.SCROLLER_X + TradeScreen.SCROLLER_WIDTH + 1, window.windowHeight())) scrollTo(scroll - (int) Math.round(notches * ROW_HEIGHT));
        else if (window.isBusy() || entry() == null) return;
        else if (price >= 0) changePrice(entry(), price, by);
        else if (inside(x, y, GOODS_X, ITEM_Y, 18, 18)) change(entry(), entry().note.item, entry().note.amount + by, entry().note.price);
    }

    @Override
    boolean key(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && !held.isEmpty()) {
            putBack();
            return true;
        }
        for (int i = 0; i < HOTBAR; i++) {
            if (!Minecraft.getInstance().options.keyHotbarSlots[i].matches(keyCode, scanCode)) continue;
            if (!window.isBusy()) take(i, false);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(GuiGraphics graphics, Style style, int headings, int x, int y) {
        header(graphics, style);
        window.label(graphics, style, text("stall.window.selling"), 8, headings, 52);
        String count = used() + " / " + places();
        graphics.drawString(font(), count, COUNT_END - font().width(count), headings, style.color(StyleColor.STOCK), style.textShadow());
        list(graphics, style, rowAt(x, y));
        middle(graphics, style, headings, x, y);
        earnings(graphics, style, headings, x, y);
        inventory(graphics, style, x, y);
    }

    private int experienceX(Component name) {
        return Mth.clamp(8 + font().width(name) + 6, EXPERIENCE_X, EXPERIENCE_MAX_X);
    }

    private Component name() {
        return window.view.own() ? text("stall.window.level", Component.translatable("merchant.level." + window.view.level().tier())) : window.name("");
    }

    private void header(GuiGraphics graphics, Style style) {
        StallView.Level level = window.view.level();
        int x = experienceX(name());
        window.label(graphics, style, name(), 8, 8, (level.to() > 0 ? x : 272) - 12);
        if (level.to() <= 0) return;
        int now = Mth.clamp(EXPERIENCE_WIDTH * (level.experience() - level.from()) / Math.max(1, level.to() - level.from()), 0, EXPERIENCE_WIDTH);
        graphics.blitSprite(style.sprite(StyleSprite.EXPERIENCE_BACKGROUND), x, EXPERIENCE_Y, EXPERIENCE_WIDTH, EXPERIENCE_HEIGHT);
        if (now > 0) graphics.blitSprite(style.sprite(StyleSprite.EXPERIENCE), EXPERIENCE_WIDTH, EXPERIENCE_HEIGHT, 0, 0, x, EXPERIENCE_Y, now, EXPERIENCE_HEIGHT);
    }

    private void list(GuiGraphics graphics, Style style, @Nullable Row hovered) {
        graphics.enableScissor(window.left + X, window.top + Y, window.left + X + WIDTH, window.top + Y + visible());
        graphics.pose().pushPose();
        graphics.pose().translate(0, -scroll, 0);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.y - scroll > Y + visible() || row.y - scroll + ROW_HEIGHT < Y) continue;
            if (row.entry != null && row.entry.key == selected) graphics.fill(ROW_X + 18, row.y, ROW_X + ROW_WIDTH, row.y + ROW_HEIGHT, style.color(StyleColor.ROW_POINTED));
            StallScreen.slot(graphics, style, ROW_X, row.y);
            if (row.entry != null) entry(graphics, style, row);
            else if (row.tier > 0) {
                ItemWindow.dim(graphics, style, ROW_X + 1, row.y + 1);
                ItemWindow.lock(graphics, style, ROW_X + 5, row.y - 3);
                graphics.drawString(font(), text("stall.window.tier", row.tier), ROW_X + TEXT_X, row.y + 5, style.color(StyleColor.STOCK), style.textShadow());
            } else {
                EditorList.plus(graphics, style, ROW_X, row.y);
                graphics.drawString(font(), text(row.buys ? "editor.new_wish" : "editor.new_goods"), ROW_X + TEXT_X, row.y + 5, style.color(StyleColor.STOCK), style.textShadow());
            }
            if (row == hovered && row.tier == 0) ItemWindow.highlight(graphics, ROW_X + 1, row.y + 1);
        }
        graphics.fill(8, divider, 94, divider + 1, style.color(StyleColor.LINE_DARK));
        graphics.fill(8, divider + 1, 94, divider + 2, style.color(StyleColor.LINE_LIGHT));
        window.label(graphics, style, text("screen.wants"), 8, divider + 4, 86);
        graphics.pose().popPose();
        graphics.disableScissor();
        int offset = maxScroll() == 0 ? 0 : (track() - TradeScreen.SCROLLER_HEIGHT) * scroll / maxScroll();
        graphics.blitSprite(style.sprite(maxScroll() == 0 ? StyleSprite.SCROLLER_DISABLED : StyleSprite.SCROLLER), TradeScreen.SCROLLER_X, TradeScreen.SCROLLER_Y + offset, TradeScreen.SCROLLER_WIDTH, TradeScreen.SCROLLER_HEIGHT);
    }

    /** Is this row beyond the places of the present level? That only happens if the level or the settings of the server were changed. */
    private boolean isLocked(Entry entry) {
        return entry.real != null && window.view.rows().indexOf(entry.real) >= places();
    }

    /** The owner can only take it out, nobody buys it. */
    private static boolean hasFullBox(Entry entry) {
        return entry.real != null && entry.real.locked();
    }

    private void entry(GuiGraphics graphics, Style style, Row row) {
        Entry entry = row.entry;
        Note note = entry.note;
        int x = ROW_X + 1, y = row.y + 1, left = ROW_X + TEXT_X;
        window.item(graphics, note.item, note.amount, null, x, y);
        for (ItemStack pay : note.price) {
            ItemWindow.smallItem(graphics, pay, left, y);
            graphics.drawString(font(), "" + pay.getCount(), left + 9, y + 1, style.color(StyleColor.PRICE), style.textShadow());
            left += 9 + font().width("" + pay.getCount()) - 1 + GAP;
        }
        boolean closed = isLocked(entry) || hasFullBox(entry), problem = note.price.isEmpty() || entry.count() == 0 || closed;
        Component status = closed ? text("screen.locked") : note.price.isEmpty() ? text("stall.window.tiny.no_price") : entry.buys ? text("screen.stock", entry.uses())
            : entry.count() == 0 ? text("stall.window.tiny.empty") : text("stall.window.tiny.stock", entry.count());
        if (closed) ItemWindow.locked(graphics, style, x, y);
        tiny(graphics, status, ROW_X + TEXT_X, note.price.isEmpty() ? y + 6 : y + 11, style.color(problem || entry.buys && entry.uses() == 0 ? StyleColor.PRICE_WORSE : StyleColor.STOCK));
        if (entry.changed) EditorList.dot(graphics, style, ROW_X + DOT_X, row.y + 7);
    }

    /** Other alphabets have no small letters, the number alone says enough then. */
    private static void tiny(GuiGraphics graphics, Component text, int x, int y, int color) {
        if (TinyFont.canWrite(text.getString())) TinyFont.draw(graphics, text.getString(), x, y, color);
    }

    private void middle(GuiGraphics graphics, Style style, int headings, int x, int y) {
        Entry entry = entry();
        if (entry == null) {
            window.label(graphics, style, text("stall.window.goods"), FIELD_X + 1, headings, PRICE_X - FIELD_X - 4);
            window.label(graphics, style, text("stall.window.price"), PRICE_X, headings, FIELD_X + FIELD_WIDTH - PRICE_X);
            for (int slotX : new int[] {GOODS_X, PRICE_X, PRICE_X + 18}) StallScreen.slot(graphics, style, slotX, ITEM_Y);
            List<FormattedCharSequence> lines = font().split(text("stall.window.start"), FIELD_WIDTH - 8);
            for (int i = 0; i < Math.min(6, lines.size()); i++) graphics.drawString(font(), lines.get(i), FIELD_X + 4, 57 + i * 10, style.color(StyleColor.FIELD_TEXT));
            return;
        }
        Note note = entry.note;
        window.label(graphics, style, text(entry.buys ? "stall.window.wanted" : "stall.window.goods"), FIELD_X + 1, headings, PRICE_X - FIELD_X - 4);
        window.label(graphics, style, text(entry.buys ? "stall.window.you_pay" : "stall.window.price"), PRICE_X, headings, FIELD_X + FIELD_WIDTH - PRICE_X);
        place(graphics, style, note.item, note.amount, GOODS_X, x, y);
        for (int i = 0; i < StallShop.PRICES; i++) {
            ItemStack pay = i < note.price.size() ? note.price.get(i) : ItemStack.EMPTY;
            place(graphics, style, pay, pay.getCount(), PRICE_X + i * 18, x, y);
        }
        graphics.drawString(font(), window.fit(text(entry.buys ? "stall.window.paid_in" : "stall.window.stock"), GOODS_X, STOCK_Y, 52), GOODS_X, STOCK_Y, style.color(StyleColor.FIELD_TEXT));
        List<ItemStack> paidIn = entry.real == null ? List.of() : entry.real.paidIn();
        int right = FIELD_END;
        if (!entry.buys || paidIn.size() < 2) {
            String count = entry.buys ? "" + entry.count() : entry.count() + " / " + note.item.getMaxStackSize();
            graphics.drawString(font(), count, right - font().width(count), STOCK_Y, style.color(entry.count() == 0 ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_TEXT));
            return;
        }
        for (ItemStack stack : paidIn.reversed()) {
            String count = "" + stack.getCount();
            right -= font().width(count);
            graphics.drawString(font(), count, right, STOCK_Y, style.color(StyleColor.FIELD_TEXT));
            right -= 9;
            ItemWindow.smallItem(graphics, stack, right, STOCK_Y - 1);
            right -= 3;
        }
    }

    private void place(GuiGraphics graphics, Style style, ItemStack stack, int count, int slotX, int x, int y) {
        StallScreen.slot(graphics, style, slotX, ITEM_Y);
        if (!stack.isEmpty()) window.item(graphics, stack, count, null, slotX + 1, ITEM_Y + 1);
        if (inside(x, y, slotX, ITEM_Y, 18, 18)) ItemWindow.highlight(graphics, slotX + 1, ITEM_Y + 1);
    }

    /** Every kind once with the whole number. */
    private List<ItemStack> kinds() {
        List<ItemStack> kinds = new ArrayList<>();
        for (ItemStack stack : window.view.earnings()) {
            ItemStack same = kinds.stream().filter(kind -> ItemStack.isSameItemSameComponents(kind, stack)).findFirst().orElse(null);
            if (same == null) kinds.add(stack.copy());
            else same.grow(stack.getCount());
        }
        return kinds;
    }

    private static int shownKinds(List<ItemStack> kinds) {
        return kinds.size() > EARNINGS_PLACES ? EARNINGS_PLACES - 1 : kinds.size();
    }

    private void earnings(GuiGraphics graphics, Style style, int headings, int x, int y) {
        window.label(graphics, style, text("stall.window.earnings"), RIGHT_X + 1, headings, RIGHT_WIDTH);
        List<ItemStack> kinds = kinds();
        for (int i = 0; i < shownKinds(kinds); i++) {
            window.item(graphics, kinds.get(i), kinds.get(i).getCount(), null, EARNINGS_X + i * 18 + 1, ITEM_Y + 1);
            if (inside(x, y, EARNINGS_X + i * 18, ITEM_Y, 18, 18)) ItemWindow.highlight(graphics, EARNINGS_X + i * 18 + 1, ITEM_Y + 1);
        }
        if (kinds.size() <= EARNINGS_PLACES) return;
        String more = "+" + (kinds.size() - shownKinds(kinds));
        graphics.drawString(font(), more, EARNINGS_X + (EARNINGS_PLACES - 1) * 18 + 9 - font().width(more) / 2, ITEM_Y + 5, style.color(StyleColor.FIELD_TEXT));
    }

    private void inventory(GuiGraphics graphics, Style style, int x, int y) {
        boolean both = StallScreen.showsHotbar();
        if (both) window.label(graphics, style, text("editor.inventory"), TradeScreen.INVENTORY_X + 1, tabsY(), 160);
        for (int tab = 0; tab < 2 && !both; tab++) {
            boolean shown = hotbar == (tab == 1);
            graphics.drawString(font(), text(tab == 0 ? "editor.inventory" : "editor.hotbar"), tab == 0 ? TradeScreen.INVENTORY_X + 1 : tabX(), tabsY(), style.color(shown || tabAt(x, y) == tab ? StyleColor.TEXT : StyleColor.PRICE_OLD), style.textShadow());
        }
        ItemWindow.slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS, hotbar ? 1 : ROWS);
        if (both) ItemWindow.slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS, 1);
        for (int slot = both || hotbar ? 0 : HOTBAR; slot < (hotbar ? HOTBAR : HOTBAR + COLUMNS * ROWS); slot++) {
            ItemStack stack = inventory(slot);
            if (!stack.isEmpty()) window.item(graphics, stack, stack.getCount(), null, slotX(slot) + 1, slotY(slot) + 1);
            if (!stack.isEmpty() && ClientBoxes.isLocked(slot)) ItemWindow.locked(graphics, style, slotX(slot) + 1, slotY(slot) + 1);
            if (inside(x, y, slotX(slot), slotY(slot), 18, 18)) ItemWindow.highlight(graphics, slotX(slot) + 1, slotY(slot) + 1);
        }
    }

    /** The places the item at the pointer fits into. */
    @Override
    void drawFront(GuiGraphics graphics, Style style, int x, int y) {
        if (!held.isEmpty() || ItemLists.isDragging()) ItemTarget.glow(graphics, (held.isEmpty() ? targets().stream().filter(place -> !place.real).toList() : openTargets()).stream().map(place -> new ItemTarget(place.x, place.y, 18, 18, place.filled, (stack, amount) -> {})).toList(), x, y);
    }

    @Override
    boolean drawPointer(GuiGraphics graphics, int mouseX, int mouseY) {
        if (held.isEmpty()) return false;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 370); // in front of everything, like the item at the pointer in the game
        graphics.renderItem(held, mouseX - 8, mouseY - 8);
        graphics.renderItemDecorations(font(), held, mouseX - 8, mouseY - 8);
        graphics.pose().popPose();
        return true;
    }

    // ---------------------------------------------------------------- tooltips

    @Nullable
    @Override
    ShownItem itemAt(int x, int y) {
        if (scrolling) return null;
        int slot = slotAt(x, y);
        if (slot >= 0) return new ShownItem(inventory(slot), slotX(slot), slotY(slot));
        Row row = rowAt(x, y);
        if (row != null) return row.entry == null || x >= ROW_X + 18 ? null : new ShownItem(row.entry.note.item.copyWithCount(row.entry.note.amount), ROW_X, row.y - scroll);
        List<ItemStack> kinds = kinds();
        for (int i = 0; i < shownKinds(kinds); i++) if (inside(x, y, EARNINGS_X + i * 18, ITEM_Y, 18, 18)) return new ShownItem(kinds.get(i), EARNINGS_X + i * 18, ITEM_Y);
        Entry entry = entry();
        if (entry == null) return null;
        if (inside(x, y, GOODS_X, ITEM_Y, 18, 18)) return new ShownItem(entry.note.item.copyWithCount(entry.note.amount), GOODS_X, ITEM_Y);
        int price = priceAt(x, y);
        return price < 0 ? null : new ShownItem(entry.note.price.get(price), PRICE_X + price * 18, ITEM_Y);
    }

    @Nullable
    @Override
    List<Component> hint(int x, int y) {
        Row row = rowAt(x, y);
        if (row != null) return rowHint(row);
        StallView.Level level = window.view.level();
        if (level.to() > 0 && inside(x, y, experienceX(name()), EXPERIENCE_Y - 1, EXPERIENCE_WIDTH, EXPERIENCE_HEIGHT + 2)) return List.of(text("hint.experience", level.experience() - level.from(), level.to() - level.from()));
        if (inside(x, y, COUNT_END - 40, window.headings() - 1, 40, 10)) return List.of(text("stall.window.hint.places", used(), places()));
        List<ItemStack> kinds = kinds();
        if (kinds.size() > EARNINGS_PLACES && inside(x, y, EARNINGS_X + (EARNINGS_PLACES - 1) * 18, ITEM_Y, 18, 18)) {
            List<Component> lines = new ArrayList<>();
            for (ItemStack kind : kinds) lines.add(text("hint.amount", kind.getCount(), kind.getHoverName()));
            return lines;
        }
        if (inside(x, y, COLLECT_X, COLLECT_Y, COLLECT_WIDTH, COLLECT_HEIGHT)) return List.of(text(kinds.isEmpty() ? "stall.window.hint.no_earnings" : "stall.window.hint.collect"));
        if (inside(x, y, RIGHT_X, SAVE_Y, RIGHT_WIDTH, 16)) return isChanged() ? List.of(text("stall.window.hint.save")) : null;
        Entry entry = entry();
        if (entry == null) return tabAt(x, y) == 1 ? List.of(text("editor.hint.hotbar")) : null;
        boolean top = y >= ITEM_Y - 14 && y < ITEM_Y + 18;
        if (top && x >= PRICE_X && x < FIELD_X + FIELD_WIDTH) return pattern(text(entry.buys ? "stall.window.hint.you_pay" : "stall.window.hint.price"), muted(text("editor.hint.extra_use")));
        if (top && x >= FIELD_X && x < GOODS_X + 28) return entry.buys ? pattern(text("stall.window.hint.wanted"), muted(text("stall.window.hint.wheel"))) : List.of(text("stall.window.hint.amount"), muted(text("stall.window.hint.wheel")));
        if (inside(x, y, BUTTON_X, FILL_Y, BUTTON_WIDTH, BUTTON_HEIGHT)) {
            if (entry.buys) return isPriceOpen(entry) ? List.of(bad(text(entry.note.price.isEmpty() ? "stall.answer.price_first" : "stall.window.hint.save_first"))) : List.of(text("stall.window.hint.pay_in"), muted(text("stall.window.hint.shift")));
            return entry.count() >= entry.note.item.getMaxStackSize() ? List.of(bad(text("stall.answer.row_full"))) : List.of(text("stall.window.hint.fill"), muted(text("stall.window.hint.shift")));
        }
        if (inside(x, y, BUTTON_X, TAKE_Y, BUTTON_WIDTH, BUTTON_HEIGHT)) return List.of(text(entry.count() > 0 ? "stall.window.hint.take_out" : "stall.window.hint.remove"));
        if (tabAt(x, y) == 1) return List.of(text("editor.hint.hotbar"));
        return null;
    }

    /** What can be said about a place for patterns, and that a list of all items helps, if there is one. */
    private static List<Component> pattern(Component... lines) {
        List<Component> all = new ArrayList<>(List.of(lines));
        if (!ItemLists.isEmpty()) all.add(muted(text("editor.hint.from_list")));
        return all;
    }

    private List<Component> rowHint(Row row) {
        if (row.tier > 0) return List.of(text("stall.window.hint.tier", row.tier));
        Entry entry = row.entry;
        if (entry == null) return row.buys ? pattern(text("stall.window.hint.new_wish")) : List.of(text("stall.window.hint.new_goods"));
        List<Component> lines = new ArrayList<>(List.of(entry.note.item.getHoverName()));
        if (isLocked(entry)) lines.add(bad(text("stall.window.hint.locked")));
        if (hasFullBox(entry)) lines.add(bad(text("stall.window.hint.full_box")));
        if (entry.note.price.isEmpty()) lines.add(bad(text(entry.buys ? "stall.window.hint.no_payment" : "stall.window.hint.no_price")));
        else if (entry.buys && entry.uses() == 0) lines.add(bad(text("stall.window.hint.nothing_paid_in")));
        else if (!entry.buys && entry.count() == 0) lines.add(bad(text("stall.window.hint.empty")));
        else if (!entry.buys && entry.count() < entry.note.amount) lines.add(bad(text("stall.window.hint.too_few")));
        if (entry.changed) lines.add(muted(text("stall.window.hint.not_saved")));
        return lines;
    }
}
