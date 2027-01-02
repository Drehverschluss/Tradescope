package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;
import static com.drehverschluss.tradescope.client.screen.ItemWindow.inside;

import com.drehverschluss.tradescope.client.ClientBoxes;
import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTarget;
import com.drehverschluss.tradescope.client.items.ItemTarget.Amount;
import com.drehverschluss.tradescope.client.screen.ItemWindow.ShownItem;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.stall.StallRequest;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallSave;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.network.stall.StallView.Shown;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Wish;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.WantedIcon;
import com.drehverschluss.tradescope.trade.WantedInfo;
import com.drehverschluss.tradescope.trader.TraderEntry;
import com.drehverschluss.tradescope.trader.TraderFileReader;
import com.drehverschluss.tradescope.wanted.ClientProperties;
import com.drehverschluss.tradescope.wanted.PropertySet;
import com.drehverschluss.tradescope.wanted.StallFilters;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/**
 * Goods, wishes, prices and earnings. The inventory and the item at the mouse are those of the game. The places for goods and earnings are like those of a chest: what is put down there leaves the
 * hand as soon as the server has taken it, and needs no saving. Prices and wanted items are only notes ({@link StallScreen#tag}): nothing ever leaves the hand for them, and they count once they are saved.
 */
final class StallSellPage extends StallPage {
    private static final int GOODS_X = 113, PRICE_X = 165, ITEM_Y = 34, STOCK_Y = 60, FIELD_X = 110, FIELD_WIDTH = 94, FIELD_END = 201, BUTTON_X = 113, BUTTON_WIDTH = 88, FILL_Y = 73, TAKE_Y = 92, BUTTON_HEIGHT = 15;
    private static final int RIGHT_X = 206, RIGHT_WIDTH = 66, EARNINGS_X = 212, EARNINGS_PLACES = 3, COLLECT_X = 209, COLLECT_Y = 55, COLLECT_WIDTH = 60, COLLECT_HEIGHT = 14, SAVE_Y = 76, SET_UP_Y = 97;
    /** With the button for the conditions there are three of them. */
    private static final int WISH_STOCK_Y = 55, WISH_FILL_Y = 66, WISH_TAKE_Y = 82, WISH_MATCH_Y = 98, WISH_HEIGHT = 14;
    /** A price in money has one place instead of both, a bit wider. With items as well the earnings move closer together. */
    private static final int MONEY_X = 155, MONEY_WIDTH = 47, INCOME_Y = 39, BOTH_INCOME_Y = 33, BOTH_ITEM_Y = 41, BOTH_COLLECT_Y = 58, SMALL_X = 145, SMALL_GAP = 3;
    /** In front of the items and everything that lies on them. */
    private static final int SMALL_DEPTH = 360;
    private static final ResourceLocation PURSE = ResourceLocation.fromNamespaceAndPath(com.drehverschluss.tradescope.Constants.MOD_ID, "icon/purse");
    private static final int TEXT_X = 21, DOT_X = 80, GAP = 4, COUNT_END = 94, EXPERIENCE_X = 150, EXPERIENCE_MAX_X = 170, EXPERIENCE_Y = 9, EXPERIENCE_WIDTH = 102, EXPERIENCE_HEIGHT = 5;
    private static final int X = OfferList.X, Y = OfferList.Y, WIDTH = OfferList.WIDTH, ROW_X = OfferList.ROW_X, ROW_WIDTH = OfferRow.WIDTH, ROW_HEIGHT = OfferRow.HEIGHT;
    private static final int COLUMNS = 9, HOTBAR = 9, ROWS = 3, LARGE_STEP = 10, NONE = -1, CLICK_DISTANCE = 4;
    /** Two clicks within this time are a double click, as in the game. */
    private static final long DOUBLE_CLICK = 250;

    /**
     * What a wish means for this client.
     *
     * @param wanted null if it cannot be read
     */
    private record Meaning(String wish, ItemStack item, PropertySet properties, @Nullable Wanted wanted, WantedIcon icon) {}

    /**
     * Changes of one row that are not saved yet. The keys of new rows are negative, all others are the ids of the server.
     *
     * @param money the price as an amount in the smallest coin, then there are no things; 0 for none
     */
    private record Note(ItemStack item, int amount, List<ItemStack> price, @Nullable String wish, long money, int sent) {
        Note sent(int number) {
            return new Note(item, amount, price, wish, money, number);
        }

        boolean hasPrice() {
            return money > 0 || !price.isEmpty();
        }

        /** 0 as long as nobody can pay it: there are no coins, or other ones. */
        long cost() {
            return money > 0 && Currency.current().hasPurse() ? Currency.current().inCoins(money) : 0;
        }

        boolean sameAs(Note other) {
            return amount == other.amount && ItemStack.isSameItemSameComponents(item, other.item) && ItemStack.listMatches(price, other.price) && Objects.equals(wish, other.wish) && money == other.money;
        }
    }

    /** A row as the window shows it. {@code real}: null as long as it was never saved. */
    private record Entry(int key, boolean buys, @Nullable Shown real, Note note, boolean changed) {
        /** What really lies there. */
        int count() {
            return real == null ? 0 : buys ? real.paidIn().stream().mapToInt(ItemStack::getCount).sum() : real.count();
        }

        /** Money that was paid in, in the smallest coin. */
        long paid() {
            return real == null ? 0 : real.paid();
        }

        /** Something in it can be taken out. */
        boolean isFilled() {
            return count() > 0 || paid() > 0;
        }

        int count(ItemStack like) {
            return real == null ? 0 : real.paidIn().stream().filter(stack -> ExactOffer.fits(stack, like)).mapToInt(ItemStack::getCount).sum();
        }

        /** How often the stall can still pay. */
        /** Items in it that belong to a mod that is not there. */
        int lost() {
            return real == null ? 0 : real.lost();
        }

        /** Its item belongs to a mod that is not there: the picture is only a sign, nobody has laid in a barrier. */
        boolean isUnknown() {
            return real != null && trouble() != null && note.wish == null && note.item.is(Items.BARRIER);
        }

        /** Why the server has stopped this row, null if it goes on or if it was changed since then. */
        @Nullable
        Component trouble() {
            return real == null || changed ? null : real.trouble().orElse(null);
        }

        int uses() {
            if (note.money > 0) return note.cost() == 0 ? 0 : (int) Math.min(paid() / note.cost(), Integer.MAX_VALUE);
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
    /** The last tag of a row, and everything it was made of. */
    @Nullable
    private PriceTag tag;
    private List<Object> tagAbout = List.of();
    private Note tagNote;
    /** By the key of the row. */
    private final Map<Integer, Meaning> meanings = new HashMap<>();
    /** The conditions of a wish, in the place of its numbers. Null if they are not open. */
    @Nullable
    private ConditionPage page;
    private int pageKey;
    @Nullable
    private StallFilters lastFilters;

    /** Out of a list of all items: it is only a picture at the mouse, and only fits into places for notes. */
    private ItemStack pattern = ItemStack.EMPTY;
    /** The button that is still down since then, {@link #NONE} if there is none. */
    private int pressedButton = NONE;
    private double pressedX, pressedY;
    /** When something was taken out of the stall the last time. */
    private long lastTaken;
    /** How much of the goods lay in every row when something was sent there, null if nothing is on its way. Then the row it went into is shown. */
    @Nullable
    private Map<Integer, Integer> before;
    /** The hotbar in the place of the inventory, if the window has no room for both. */
    private boolean hotbar;

    /** For every amount of money: the price, and what goes in and out. */
    private final PurseWindow small = new PurseWindow();
    private StyledButton fill, take, match, collect, save, setUp;

    StallSellPage(StallScreen window) {
        super(window);
    }

    @Override
    String picture() {
        return "shop_sell";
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
        return new Note(item(real), real.amount(), real.price(), real.wish().orElse(null), real.money(), 0);
    }

    /** Null for a row that is about exactly one item. */
    @Nullable
    private Meaning meaning(Entry entry) {
        Note note = entry.note;
        if (note.wish == null) return null;
        Meaning known = meanings.get(entry.key);
        PropertySet properties = ClientProperties.current();
        if (known != null && known.wish.equals(note.wish) && known.properties == properties && ItemStack.isSameItemSameComponents(known.item, note.item)) return known;
        Wanted wanted = null;
        WantedIcon icon = new WantedIcon(WantedIcon.Style.FIXED, List.of(note.item));
        try {
            JsonObject json = JsonParser.parseString(note.wish).getAsJsonObject();
            wanted = Wanted.read(json, properties);
            TraderEntry.Icon chosen = TraderFileReader.icon(json.get("icon"), Minecraft.getInstance().level.registryAccess(), properties);
            icon = wanted.icon(chosen.item().isEmpty() ? note.item : chosen.item(), chosen.style());
        } catch (WantedException | RuntimeException e) {
            // the server says why it stands still
        }
        Meaning now = new Meaning(note.wish, note.item, properties, wanted, icon);
        meanings.put(entry.key, now);
        return now;
    }

    /** Pieces somebody can ask for at once. */
    private int most(ItemStack item, @Nullable String wish, @Nullable Meaning meaning) {
        return wish == null ? item.getMaxStackSize() : StallShop.Row.most(item, meaning != null && meaning.wanted != null && meaning.wanted.isOneItem());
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
        change(entry, item, amount, price, entry.note.wish);
    }

    private void change(Entry entry, ItemStack item, int amount, List<ItemStack> price, @Nullable String wish) {
        change(entry, item, amount, price, wish, entry.note.money);
    }

    private void change(Entry entry, ItemStack item, int amount, List<ItemStack> price, @Nullable String wish, long money) {
        Note asked = new Note(item.copyWithCount(1), amount, List.copyOf(price), wish, money, 0);
        Note note = new Note(asked.item, Math.clamp(amount, 1, most(item, wish, meaning(new Entry(entry.key, entry.buys, entry.real, asked, true)))), asked.price, wish, money, 0);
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
            int number = ClientStall.save(window.getMenu(), Math.max(0, entry.key), entry.real == null ? 0 : entry.real.mark(), entry.buys ? note.item : ItemStack.EMPTY, note.amount, note.price, Optional.ofNullable(note.wish), note.money, entry.real != null && note.money == entry.real.money());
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
        if (before == null) return;
        Map<Integer, Integer> since = before;
        before = ClientStall.isWaiting(window.getMenu()) ? counts() : null;
        view.rows().stream().filter(row -> row.count() > since.getOrDefault(row.id(), 0)).reduce((one, other) -> other).ifPresent(row -> {
            selected = row.id();
            arrange();
            reveal();
        });
    }

    private Map<Integer, Integer> counts() {
        Map<Integer, Integer> counts = new HashMap<>();
        for (Shown row : window.view.rows()) counts.put(row.id(), row.count());
        return counts;
    }

    // ---------------------------------------------------------------- widgets

    @Override
    void init() {
        if (StallScreen.showsHotbar()) hotbar = false;
        fill = window.button(BUTTON_X, FILL_Y, BUTTON_WIDTH, BUTTON_HEIGHT, Component.empty(), this::fill);
        take = window.button(BUTTON_X, TAKE_Y, BUTTON_WIDTH, BUTTON_HEIGHT, Component.empty(), this::takeOut);
        collect = window.button(COLLECT_X, COLLECT_Y, COLLECT_WIDTH, COLLECT_HEIGHT, text("shop.window.collect"), this::collect);
        match = window.button(BUTTON_X, WISH_MATCH_Y, BUTTON_WIDTH, WISH_HEIGHT, text("editor.match"), () -> openPage(entry()));
        save = window.button(RIGHT_X, SAVE_Y, RIGHT_WIDTH, 16, text("editor.save"), this::save);
        setUp = window.button(RIGHT_X, SET_UP_Y, RIGHT_WIDTH, 17, text("shop.window.set_up"), () -> window.show(true));
        arrange();
    }

    // ---------------------------------------------------------------- money

    /** @param below lower edge of what the window belongs to, @param middle its middle */
    private void ask(int below, int middle, PurseWindow.Question question) {
        small.place(window.left + SMALL_X, window.top + below + SMALL_GAP, window.left + middle);
        small.ask(question);
    }

    /** The coins of the inventory count as well. */
    private static long ownMoney() {
        return Currency.current().units(new InventoryDraft(inventory().items), ClientPurse.wallet());
    }

    boolean isSmallAt(double mouseX, double mouseY) {
        return small.covers(mouseX, mouseY);
    }

    private void askPrice(Entry entry) {
        int key = entry.key;
        ask(ITEM_Y + 18, PRICE_X + 13, new PurseWindow.Question(text("shop.window.price"), entry.note.cost(), () -> Long.MAX_VALUE, false, amount -> setMoney(entry(key), amount), () -> setMoney(entry(key), 0)));
    }

    /** What was paid in has to go before the price changes between money and things: it would lie there for nothing. */
    private boolean staysAsItIs(Entry entry, boolean money) {
        if (!entry.buys || !entry.isFilled() || entry.real.money() > 0 == money) return false;
        window.refuse(text("shop.answer.take_out_first"));
        return true;
    }

    private void setMoney(@Nullable Entry entry, long amount) {
        if (entry == null || amount == entry.note.money || staysAsItIs(entry, amount > 0)) return;
        change(entry, entry.note.item, entry.note.amount, List.of(), entry.note.wish, amount);
    }

    /** One trade stands there at first. With Shift it is as much as possible, without a question. */
    private void pay(Entry entry, boolean in) {
        if (Screen.hasShiftDown() || !Currency.current().hasPurse()) {
            ClientStall.pay(window.getMenu(), in, entry.key, 0);
            return;
        }
        int key = entry.key, y = in ? WISH_FILL_Y : WISH_TAKE_Y;
        LongSupplier most = () -> entry(key) == null ? 0 : in ? Math.min(ownMoney(), window.view.room()) : Math.min(entry(key).paid(), ClientPurse.wallet().room());
        ask(y + WISH_HEIGHT, BUTTON_X + BUTTON_WIDTH / 2, new PurseWindow.Question(text(in ? "shop.window.pay_in" : "shop.window.take_out"), Math.min(entry.note.cost(), most.getAsLong()), most, false, amount -> {
            if (!window.isBusy() && entry(key) != null) ClientStall.pay(window.getMenu(), in, key, amount);
        }, null));
    }

    private void fill() {
        Entry entry = entry();
        if (entry != null && entry.buys && entry.note.money > 0) pay(entry, true);
        else ClientStall.ask(window.getMenu(), Action.FILL, selected);
    }

    private void takeOut() {
        Entry entry = entry();
        if (entry == null) return;
        if (entry.count() == 0 && entry.paid() > 0) pay(entry, false);
        else if (entry.count() > 0) ClientStall.ask(window.getMenu(), Action.TAKE_OUT, entry.key);
        else if (entry.lost() > 0) askToThrowAway(entry.lost(), () -> ClientStall.ask(window.getMenu(), Action.REMOVE, entry.key));
        else {
            notes.remove(entry.key);
            if (entry.key > 0) ClientStall.ask(window.getMenu(), Action.REMOVE, entry.key);
            arrange();
        }
    }

    /** There is something in this row or in the earnings that cannot be taken out, because its mod is not there. */
    private void askToThrowAway(int count, Runnable action) {
        window.ask(lost("shop.window.ask.throw_away", count), new EditorDialog.Choice(text("shop.window.throw_away"), () -> {
            window.closeDialog();
            action.run();
        }), new EditorDialog.Choice(text("editor.cancel"), window::closeDialog));
    }

    /** "1 item" or "3 items". */
    private static Component lost(String key, int count) {
        return text(count == 1 ? key + ".one" : key, count);
    }

    /** One place says how much belongs to a mod that is not there. */
    private int earningPlaces() {
        return window.view.lost() > 0 ? EARNINGS_PLACES - 1 : EARNINGS_PLACES;
    }

    private boolean isOnLost(int x, int y) {
        return window.view.lost() > 0 && inside(x, y, EARNINGS_X + (EARNINGS_PLACES - 1) * 18, itemsY(), 18, 18);
    }

    private boolean showsIncome() {
        return window.view.income() > 0 && Currency.current().hasPurse();
    }

    /** Money and items: then both need the whole box. */
    private boolean showsBoth() {
        return showsIncome() && (!window.view.earnings().isEmpty() || window.view.lost() > 0);
    }

    private int itemsY() {
        return showsBoth() ? BOTH_ITEM_Y : ITEM_Y;
    }

    private int collectY() {
        return showsBoth() ? BOTH_COLLECT_Y : COLLECT_Y;
    }

    private void collect() {
        if (window.view.earnings().isEmpty() && window.view.income() == 0) askToThrowAway(window.view.lost(), () -> ClientStall.ask(window.getMenu(), Action.THROW_AWAY, 0));
        else ClientStall.ask(window.getMenu(), Action.COLLECT, 0);
    }

    /** Why nothing can be paid in: what the stall pays with has to be known to the server first. */
    private boolean isPriceOpen(Entry entry) {
        return entry.real == null || !ItemStack.listMatches(entry.note.price, entry.real.price()) || entry.note.money != entry.real.money() || !entry.note.hasPrice() || entry.note.money > 0 && entry.note.cost() == 0;
    }

    @Override
    void update() {
        arrange();
        Entry entry = entry();
        StallFilters filters = window.view.filters();
        if (page != null && (entry == null || entry.key != pageKey || !entry.buys)) page = null;
        if (page != null && !filters.equals(lastFilters)) page.draft.levelChanged(); // the stall has got a higher level, or the player another game mode
        lastFilters = filters;
        fill.visible = take.visible = entry != null && page == null;
        collect.visible = save.visible = setUp.visible = page == null;
        match.visible = entry != null && entry.buys && page == null;
        if (entry != null) {
            boolean three = entry.buys;
            fill.setY(window.top + (three ? WISH_FILL_Y : FILL_Y));
            take.setY(window.top + (three ? WISH_TAKE_Y : TAKE_Y));
            fill.setHeight(three ? WISH_HEIGHT : BUTTON_HEIGHT);
            take.setHeight(three ? WISH_HEIGHT : BUTTON_HEIGHT);
            fill.setMessage(text(entry.buys ? "shop.window.pay_in" : "shop.window.fill"));
            fill.active = entry.buys ? !isPriceOpen(entry) : entry.count() < entry.note.item.getMaxStackSize();
            take.setMessage(text(entry.isFilled() ? "shop.window.take_out" : "shop.window.remove"));
        }
        collect.setY(window.top + collectY());
        collect.setHeight(showsBoth() ? COLLECT_HEIGHT - 1 : COLLECT_HEIGHT);
        collect.active = !window.view.earnings().isEmpty() || window.view.income() > 0 || window.view.lost() > 0;
        collect.setMessage(text(window.view.earnings().isEmpty() && window.view.income() == 0 && window.view.lost() > 0 ? "shop.window.throw_away" : "shop.window.collect"));
        boolean changed = isChanged();
        save.color = changed ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_GAIN;
        save.setMessage(text(saving ? "editor.saving" : changed ? "editor.save" : "editor.saved"));
    }

    // ---------------------------------------------------------------- conditions

    private MatchDraft draft(Entry entry) {
        return MatchDraft.atStall(Minecraft.getInstance().level.registryAccess(), entry.note.wish, entry.note.item, () -> window.view.filters());
    }

    /** "What are you looking for?" for a wish. Every change counts at once, like all numbers here it only has to be saved. */
    private void openPage(@Nullable Entry entry) {
        if (entry == null || !entry.buys) return;
        MatchDraft conditions = draft(entry);
        selected = pageKey = entry.key;
        page = new ConditionPage(window, window::style, conditions, ClientStall.templates(window.getMenu()), (row, name) -> {}, () -> pageChanged(conditions), () -> page = null);
    }

    private void pageChanged(MatchDraft conditions) {
        Entry entry = entry(pageKey);
        if (entry == null || conditions.problem() != null) return; // the page says what is missing
        String wish = conditions.wish();
        if (wish != null && !Wish.isSmall(wish)) window.refuse(text("shop.window.notice.large_wish"));
        else change(entry, conditions.sample(), entry.note.amount, entry.note.price, wish);
    }

    @Override
    void propertiesChanged() {
        if (page == null) return;
        page.closeOpen();
        page.draft.propertiesChanged();
    }

    @Override
    boolean isWriting() {
        return page != null && page.isWriting();
    }

    @Override
    boolean covers(double x, double y) {
        return small.isOpen() || page != null && page.covers((int) Math.floor(x), (int) Math.floor(y));
    }

    @Override
    void drawOpen(GuiGraphics graphics, int x, int y) {
        if (page != null) page.drawOpen(graphics, x, y);
        if (!small.isOpen()) return;
        graphics.pose().pushPose();
        graphics.pose().translate(-window.left, -window.top, 0); // its places are on the screen
        small.render(graphics, x + window.left, y + window.top, 0, SMALL_DEPTH);
        if (small.covers(x + window.left, y + window.top)) small.drawHint(graphics, x + window.left, y + window.top);
        graphics.pose().popPose();
    }

    @Override
    boolean type(char letter, int modifiers) {
        return page != null && page.type(letter, modifiers);
    }

    /** The same picture as in the editor. A style without one gets a panel over its usual background. */
    @Nullable
    @Override
    ResourceLocation background(Style style) {
        return page == null ? null : StallScreen.showsHotbar() ? style.background().matchHotbar() : style.background().match();
    }

    // ---------------------------------------------------------------- items

    private interface Taker {
        void take(ItemStack stack, Amount amount);
    }

    /** @param real what is put down there leaves the hand, so it is never for something out of a list */
    private record Target(int x, int y, boolean filled, boolean real, Taker taker, int width, int height) {
        private Target(int x, int y, boolean filled, boolean real, Taker taker) {
            this(x, y, filled, real, taker, 18, 18);
        }
    }

    /** Every place that takes the item at the pointer. */
    private List<Target> targets() {
        List<Target> targets = new ArrayList<>();
        if (small.isOpen()) return targets;
        if (window.isBusy()) { // one after the other goes in as fast as somebody clicks, everything else needs to know first what is there now
            for (Row row : rows) if (row.entry != null && takesMore(row.entry) && isInSight(row)) targets.add(new Target(ROW_X, row.y - scroll, true, true, (stack, amount) -> into(row.entry, stack, amount)));
            if (page == null && entry() instanceof Entry entry && takesMore(entry)) targets.add(new Target(GOODS_X, ITEM_Y, true, true, (stack, amount) -> into(entry, stack, amount)));
            return targets;
        }
        for (Row row : rows) {
            int y = row.y - scroll;
            if (row.tier > 0 || !isInSight(row)) continue;
            if (row.entry == null) targets.add(new Target(ROW_X, y, false, !row.buys, row.buys ? this::wish : this::lay));
            else targets.add(new Target(ROW_X, y, true, !row.entry.buys, (stack, amount) -> into(row.entry, stack, amount)));
        }
        Entry entry = entry();
        if (page != null) {
            for (ItemTarget one : page.targets(0, 0)) targets.add(new Target(one.x(), one.y(), one.filled(), false, (stack, amount) -> {
                ItemStack pattern = Boxes.asPattern(stack);
                if (!isTooLarge(pattern)) one.acceptor().put(pattern, amount);
            }, one.width(), one.height()));
            return targets;
        }
        if (entry == null) {
            if (used() < places()) targets.add(new Target(GOODS_X, ITEM_Y, false, true, this::lay)); // it says "Goods" there
            return targets;
        }
        targets.add(new Target(GOODS_X, ITEM_Y, true, !entry.buys, (stack, amount) -> into(entry, stack, amount)));
        if (entry.note.money > 0) targets.add(new Target(MONEY_X, ITEM_Y, true, false, (stack, amount) -> price(entry, 0, stack, amount), MONEY_WIDTH, 18));
        else for (int i = 0; i < StallShop.PRICES; i++) {
            int place = i;
            if (i <= entry.note.price.size()) targets.add(new Target(PRICE_X + i * 18, ITEM_Y, i < entry.note.price.size(), false, (stack, amount) -> price(entry, place, stack, amount)));
        }
        return targets;
    }

    private boolean isInSight(Row row) {
        return row.y - scroll >= Y && row.y - scroll + ROW_HEIGHT <= Y + visible();
    }

    /** More of the same goods out of the hand. */
    private boolean takesMore(Entry entry) {
        return !entry.buys && entry.key > 0 && ExactOffer.fits(held(), entry.note.item);
    }

    /** The places that take what is at the mouse. */
    private List<Target> openTargets() {
        return isHolding() ? targets().stream().filter(target -> !target.real).toList() : targets();
    }

    /** What really is at the mouse. */
    private ItemStack held() {
        return window.hand.held();
    }

    @Override
    List<ItemTarget> patternPlaces() {
        return targets().stream().filter(target -> !target.real).map(target -> new ItemTarget(target.x, target.y, target.width, target.height, target.filled, target.taker::take)).toList();
    }

    @Override
    boolean isHolding() {
        return !pattern.isEmpty();
    }

    @Override
    void hold(ItemStack stack, double x, double y, int button) {
        pattern = stack.copy();
        pressedButton = button;
        pressedX = x;
        pressedY = y;
    }

    private static int count(ItemStack stack, Amount amount) {
        return amount == Amount.ONE ? 1 : stack.getCount();
    }

    /** Real goods out of the hand into a new row. */
    private void lay(ItemStack stack, Amount amount) {
        put(Action.PUT, 0, StallRequest.MOUSE, count(stack, amount));
    }

    private void put(Action action, int row, int slot, int count) {
        if (before == null) before = counts();
        ClientStall.ask(window.getMenu(), action, row, slot, count);
        window.click();
    }

    /** Something the stall wants, only a pattern. The number counts. */
    private void wish(ItemStack stack, Amount amount) {
        stack = Boxes.asPattern(stack);
        if (isTooLarge(stack)) return;
        selected = --lastNew;
        notes.put(selected, new Note(stack.copyWithCount(1), count(stack, amount), List.of(), null, 0, 0));
        arrange();
        reveal();
        window.click();
        // Nobody has a second one with exactly this damage or these enchantments, so the player sees what else can be asked for. As long as nothing is chosen it is exactly this item.
        if (stack.isDamageableItem()) openPage(entry());
    }

    private void into(Entry entry, ItemStack stack, Amount amount) {
        selected = entry.key;
        if (entry.buys) {
            stack = Boxes.asPattern(stack);
            if (isTooLarge(stack)) return;
            boolean more = amount == Amount.ONE && ItemStack.isSameItemSameComponents(entry.note.item, stack);
            boolean keeps = entry.note.wish != null || amount == Amount.LISTED && stack.getCount() == 1; // one from a list only means the item, and so does an example
            if (entry.note.wish != null && !more) {
                MatchDraft conditions = draft(entry);
                conditions.setSample(stack);
                if (conditions.problem() == null) change(entry, stack, entry.note.amount, entry.note.price, conditions.wish());
                openPage(entry(entry.key));
            } else change(entry, stack, more ? entry.note.amount + 1 : keeps ? entry.note.amount : count(stack, amount), entry.note.price);
        } else if (ExactOffer.fits(stack, entry.note.item)) {
            put(Action.FILL, entry.key, StallRequest.MOUSE, count(stack, amount));
            return;
        } else if (entry.count() > 0) {
            window.refuse(text("shop.answer.take_out_first"));
            return;
        } else {
            notes.remove(entry.key); // the old price does not belong to these goods
            put(Action.PUT, entry.key, StallRequest.MOUSE, count(stack, amount));
            return;
        }
        window.click();
    }

    private void price(Entry entry, int place, ItemStack given, Amount amount) {
        ItemStack stack = Boxes.asPattern(given);
        if (isTooLarge(stack)) return;
        Currency.Coin coin = Currency.current().coin(stack);
        if (coin != null) {
            if (entry.note.price.size() > (place < entry.note.price.size() ? 1 : 0)) {
                window.refuse(text("shop.answer.money_or_items"));
                return;
            }
            long more = coin.value() * count(stack, amount);
            setMoney(entry, Math.min(amount == Amount.ONE ? entry.note.cost() + more : more, Currency.current().mostWritten()));
            window.click();
            return;
        }
        if (staysAsItIs(entry, false)) return;
        List<ItemStack> price = new ArrayList<>(entry.note.price);
        ItemStack before = place < price.size() ? price.get(place) : ItemStack.EMPTY, now = ItemTarget.put(before, stack, amount);
        for (int i = 0; i < price.size(); i++) {
            if (i == place || !ExactOffer.fits(stack, price.get(i))) continue;
            window.refuse(text("shop.window.notice.twice"));
            return;
        }
        if (place < price.size()) price.set(place, now);
        else price.add(now);
        change(entry, entry.note.item, entry.note.amount, price, entry.note.wish, 0);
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
        if (large) window.refuse(text("shop.window.notice.large_pattern"));
        return large;
    }

    /** A box with something in it, neither goods nor a pattern. */
    private boolean isLockedBox(int slot) {
        if (!ClientBoxes.isLocked(slot)) return false;
        window.refuse(Boxes.why(slot == StallRequest.MOUSE ? held() : inventory().getItem(slot)));
        return true;
    }

    /** Into a place for goods it really goes, for a note it stays in the hand. */
    private void drop(Target target, boolean one) {
        if (!isHolding()) {
            if (!isLockedBox(StallRequest.MOUSE)) target.taker.take(held().copy(), one ? Amount.ONE : Amount.ALL);
            return;
        }
        target.taker.take(pattern.copy(), one ? Amount.ONE : Amount.LISTED);
        if (one) pattern.shrink(1);
        else pattern = ItemStack.EMPTY;
    }

    /** On something that really lies in the stall, like in a chest: a stack to the mouse, half of it, or with Shift all of it into the inventory. Of the earnings also more of what is in the hand already. */
    private boolean takeUp(double x, double y, int button) {
        Entry entry = page != null ? null : entry();
        ItemStack earned = page != null ? null : earningAt(x, y);
        boolean goods = entry != null && !entry.buys && inside(x, y, GOODS_X, ITEM_Y, 18, 18);
        if (!goods && earned == null) return false;
        if (Util.getMillis() - lastTaken < DOUBLE_CLICK) return true; // the second half of a double click would put it back
        if (!held().isEmpty() && (goods || !ItemStack.isSameItemSameComponents(held(), earned))) return false;
        if (goods && entry.count() == 0) return true;
        lastTaken = Util.getMillis();
        boolean all = Screen.hasShiftDown();
        Action action = button == 1 ? Action.TAKE_HALF : Action.TAKE_UP;
        if (goods) ClientStall.ask(window.getMenu(), all ? Action.TAKE_OUT : action, entry.key);
        else ClientStall.ask(window.getMenu(), all ? Action.COLLECT : action, earned);
        window.click();
        return true;
    }

    /** Shift and a click: into a row that sells it, or into the one in the middle as its payment, otherwise into a new one. The server decides, so it also works for many stacks one after the other. */
    void send(int slot) {
        ItemStack stack = inventory().getItem(slot);
        if (stack.isEmpty() || isLockedBox(slot)) return;
        if (page != null) {
            page.closeOpen();
            ItemStack like = Boxes.asPattern(stack);
            if (!isTooLarge(like)) page.sample(like);
            return;
        }
        if (Currency.current().coin(stack) != null) {
            ClientPurse.send(PurseRequest.store(slot));
            window.click();
            return;
        }
        Entry entry = entry();
        put(Action.SEND, entry == null || entry.key < 0 || entry.buys && isPriceOpen(entry) ? 0 : entry.key, slot, stack.getCount());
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

    /** Is this slot of the inventory in sight? */
    boolean shows(int slot) {
        return slot < HOTBAR ? hotbar || StallScreen.showsHotbar() : slot < HOTBAR + COLUMNS * ROWS && !hotbar;
    }

    private boolean isOnSlot(double x, double y) {
        return inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS * 18, (hotbar ? 1 : ROWS) * 18) || StallScreen.showsHotbar() && inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS * 18, 18);
    }

    static int slotX(int slot) {
        return TradeScreen.INVENTORY_X + slot % COLUMNS * 18;
    }

    static int slotY(int slot) {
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

    /** The price in money, or the place where it can be written. */
    private boolean isOnMoney(double x, double y) {
        Entry entry = entry();
        if (entry == null || page != null || !Currency.current().hasPurse()) return false;
        return entry.note.money > 0 ? inside(x, y, MONEY_X, ITEM_Y, MONEY_WIDTH, 18) : entry.note.price.isEmpty() && inside(x, y, PRICE_X, ITEM_Y, 18, 18);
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
        if (small.isOpen()) {
            small.clicked(x + window.left, y + window.top, button);
            return;
        }
        boolean holding = isHolding(), empty = !holding && held().isEmpty();
        if (page != null && (empty || covers(x, y)) && page.click(x, y, button)) return;
        if (button == 0 && maxScroll() > 0 && !holding && inside(x, y, TradeScreen.SCROLLER_X, TradeScreen.SCROLLER_Y, TradeScreen.SCROLLER_WIDTH, track())) {
            scrolling = true;
            dragScroller(y);
            return;
        }
        int tab = tabAt(x, y);
        if (tab >= 0) {
            hotbar = tab == 1;
            window.placeSlots();
            return;
        }
        if (button <= 1 && !holding && takeUp(x, y, button)) return;
        Target target = button > 1 || empty ? null : openTargets().stream().filter(place -> inside(x, y, place.x, place.y, place.width, place.height)).findFirst().orElse(null);
        if (target != null) {
            drop(target, button == 1);
            return;
        }
        if (holding) {
            pattern = ItemStack.EMPTY;
            return;
        }
        if (page != null && !empty && page.click(x, y, button) || button > 1 || window.isBusy()) return;
        Row row = rowAt(x, y);
        if (row != null) {
            if (row.entry != null) {
                selected = row.entry.key;
                window.click();
            }
            return;
        }
        if (isOnMoney(x, y)) {
            askPrice(entry());
            return;
        }
        int price = page != null || !held().isEmpty() ? -1 : priceAt(x, y);
        if (price >= 0) changePrice(entry(), price, 0);
    }

    @Override
    boolean leavesToGame(double x, double y) {
        if (isHolding()) return false; // the click only puts away what is no real item
        if (!isOnSlot(x, y)) return !inside(x, y, -window.margin, -window.margin, ItemWindow.WIDTH + 2 * window.margin, window.windowHeight() + 2 * window.margin);
        if (page != null) page.closeOpen();
        return true;
    }

    private void dragScroller(double y) {
        double share = (y - TradeScreen.SCROLLER_Y - TradeScreen.SCROLLER_HEIGHT / 2.0) / (track() - TradeScreen.SCROLLER_HEIGHT);
        scrollTo((int) Math.round(share * maxScroll()));
    }

    @Override
    boolean drag(double x, double y) {
        if (page != null) page.drag(y);
        if (scrolling) dragScroller(y);
        return scrolling;
    }

    /** Letting go somewhere else than in the list where the click started: the item was dragged there. */
    @Override
    void release(double x, double y, int button) {
        scrolling = false;
        if (page != null) page.release();
        int pressed = pressedButton;
        pressedButton = NONE;
        if (button != pressed || !isHolding() || Math.hypot(x - pressedX, y - pressedY) < CLICK_DISTANCE) return;
        openTargets().stream().filter(place -> inside(x, y, place.x, place.y, place.width, place.height)).findFirst().ifPresent(target -> drop(target, false));
        pattern = ItemStack.EMPTY;
    }

    @Override
    void wheel(double x, double y, double notches) {
        if (small.isOpen()) {
            if (small.covers(x + window.left, y + window.top)) small.scrolled(y + window.top, notches);
            return;
        }
        if (page != null && page.wheel(x, y, notches > 0 ? 1 : -1)) return;
        int by = (notches > 0 ? 1 : -1) * (Screen.hasShiftDown() ? LARGE_STEP : 1), price = priceAt(x, y);
        if (inside(x, y, 0, 0, TradeScreen.SCROLLER_X + TradeScreen.SCROLLER_WIDTH + 1, window.windowHeight())) scrollTo(scroll - (int) Math.round(notches * ROW_HEIGHT));
        else if (window.isBusy() || entry() == null || page != null) return;
        else if (price >= 0) changePrice(entry(), price, by);
        else if (isOnMoney(x, y) && entry().note.cost() > 0) setMoney(entry(), Math.clamp(entry().note.cost() + by * Currency.current().step(), Currency.current().step(), Currency.current().mostWritten()));
        else if (inside(x, y, GOODS_X, ITEM_Y, 18, 18)) change(entry(), entry().note.item, entry().note.amount + by, entry().note.price);
    }

    @Override
    boolean key(int keyCode, int scanCode, int modifiers) {
        if (small.key(keyCode)) return true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && isHolding()) {
            pattern = ItemStack.EMPTY;
            return true;
        }
        if (page != null) {
            if (page.key(keyCode, scanCode, modifiers)) return true;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                page = null;
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(GuiGraphics graphics, Style style, int headings, int x, int y) {
        header(graphics, style);
        window.label(graphics, style, text("shop.window.selling"), 8, headings, 52);
        String count = used() + " / " + places();
        graphics.drawString(font(), count, COUNT_END - font().width(count), headings, style.color(StyleColor.STOCK), style.textShadow());
        list(graphics, style, rowAt(x, y));
        if (page != null) {
            if (background(style) == null) graphics.blitSprite(style.sprite(StyleSprite.PANEL), ConditionPage.X, ConditionPage.Y - 1, ConditionPage.WIDTH, ConditionPage.HEIGHT + 1);
            window.label(graphics, style, text("shop.match.title"), FIELD_X + 1, headings, ConditionPage.headingWidth());
            page.draw(graphics, x, y);
        } else {
            middle(graphics, style, headings, x, y);
            earnings(graphics, style, headings, x, y);
        }
        inventory(graphics, style, x, y);
    }

    private int experienceX(Component name) {
        return Mth.clamp(8 + font().width(name) + 6, EXPERIENCE_X, EXPERIENCE_MAX_X);
    }

    private Component name() {
        return window.view.own() ? text("shop.window.level", Component.translatable("merchant.level." + window.view.level().tier())) : window.name("");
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
        List<Row> shown = rows.stream().filter(row -> row.y - scroll <= Y + visible() && row.y - scroll + ROW_HEIGHT >= Y).toList();
        for (Row row : shown) if (row.entry != null && row.entry.key == selected) graphics.fill(ROW_X + 18, row.y, ROW_X + ROW_WIDTH, row.y + ROW_HEIGHT, style.color(StyleColor.ROW_POINTED));
        Bundle.pictures(graphics, together -> {
            for (Row row : shown) ItemWindow.place(together, style, !row.buys || row.tier != 0 ? StyleSprite.SLOT_LIST : row.entry != null ? StyleSprite.TAG : StyleSprite.TAG_EMPTY, ROW_X, row.y);
        });
        Bundle bundle = new Bundle();
        for (Row row : shown) {
            if (row.entry != null) entry(graphics, bundle, style, row);
            else if (row.tier > 0) {
                ItemWindow.dim(graphics, style, ROW_X + 1, row.y + 1);
                ItemWindow.lock(graphics, style, ROW_X + 5, row.y - 3);
                bundle.text(() -> graphics.drawString(font(), text("shop.window.tier", row.tier), ROW_X + TEXT_X, row.y + 5, style.color(StyleColor.STOCK), style.textShadow()));
            } else {
                bundle.area(() -> EditorList.plus(graphics, style, ROW_X, row.y));
                bundle.text(() -> graphics.drawString(font(), text(row.buys ? "editor.new_wish" : "editor.new_goods"), ROW_X + TEXT_X, row.y + 5, style.color(StyleColor.STOCK), style.textShadow()));
            }
            if (row == hovered && row.tier == 0) bundle.area(() -> ItemWindow.highlight(graphics, ROW_X + 1, row.y + 1));
        }
        bundle.draw(graphics);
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

    private void entry(GuiGraphics graphics, Bundle bundle, Style style, Row row) {
        Entry entry = row.entry;
        Note note = entry.note;
        int x = ROW_X + 1, y = row.y + 1, left = ROW_X + TEXT_X;
        Meaning meaning = meaning(entry);
        picture(graphics, note, meaning, x, y);
        if (note.cost() > 0) Money.left(graphics, bundle, font(), Money.written(font(), Currency.current(), note.cost(), (entry.changed ? DOT_X - 2 : ROW_WIDTH) - TEXT_X), left, y + 1, style.color(StyleColor.PRICE), style.textShadow());
        else if (note.money > 0) bundle.text(graphics, font(), "?", left, y + 1, style.color(StyleColor.PRICE_OLD), style.textShadow());
        for (ItemStack pay : note.price) {
            ItemWindow.smallItem(graphics, pay, left, y);
            bundle.text(graphics, font(), "" + pay.getCount(), left + 9, y + 1, style.color(StyleColor.PRICE), style.textShadow());
            left += 9 + font().width("" + pay.getCount()) - 1 + GAP;
        }
        boolean halted = entry.trouble() != null, closed = isLocked(entry) || hasFullBox(entry), problem = !note.hasPrice() || !entry.isFilled() || closed || halted;
        // What is asked for matters more than how often it can be paid, as long as nothing is wrong.
        String asked = problem || entry.uses() == 0 || meaning == null || meaning.wanted == null ? "" : OfferRow.brief(meaning.wanted.conditions(), (entry.changed ? DOT_X - 2 : ROW_WIDTH) - TEXT_X);
        if (halted) bundle.area(() -> graphics.renderOutline(ROW_X, row.y, ROW_WIDTH, ROW_HEIGHT, style.color(StyleColor.PRICE_WORSE)));
        Component status = halted ? text("shop.window.tiny.halted") : !asked.isEmpty() ? Component.literal(asked) : closed ? text("screen.locked") : !note.hasPrice() ? text("shop.window.tiny.no_price") : entry.buys ? text("screen.stock", entry.uses() < 1000 ? "" + entry.uses() : ItemWindow.number(entry.uses()))
            : entry.count() == 0 ? text("shop.window.tiny.empty") : text("shop.window.tiny.stock", entry.count());
        if (closed) ItemWindow.locked(graphics, style, x, y);
        bundle.area(() -> tiny(graphics, status, ROW_X + TEXT_X, !note.hasPrice() ? y + 6 : halted ? y + 10 : y + 11, style.color(problem || entry.buys && entry.uses() == 0 ? StyleColor.PRICE_WORSE : asked.isEmpty() ? StyleColor.STOCK : StyleColor.CONDITION)));
        if (entry.changed) bundle.area(() -> EditorList.dot(graphics, style, ROW_X + DOT_X, row.y + 7));
    }

    /** Of a wish with conditions only a sign for everything that fits. */
    private void picture(GuiGraphics graphics, Note note, @Nullable Meaning meaning, int x, int y) {
        if (meaning != null) window.icon(graphics, meaning.icon, note.amount, x, y);
        else window.item(graphics, note.item, note.amount, null, x, y);
    }

    /** Other alphabets have no small letters, the number alone says enough then. */
    private static void tiny(GuiGraphics graphics, Component text, int x, int y, int color) {
        if (TinyFont.canWrite(text.getString())) TinyFont.draw(graphics, text.getString(), x, y, color);
    }

    private void middle(GuiGraphics graphics, Style style, int headings, int x, int y) {
        Entry entry = entry();
        if (entry == null) {
            window.label(graphics, style, text("shop.window.goods"), FIELD_X + 1, headings, PRICE_X - FIELD_X - 4);
            window.label(graphics, style, text("shop.window.price"), PRICE_X, headings, FIELD_X + FIELD_WIDTH - PRICE_X);
            StallScreen.slot(graphics, style, GOODS_X, ITEM_Y);
            for (int i = 0; i < StallShop.PRICES; i++) StallScreen.tag(graphics, style, PRICE_X + i * 18, ITEM_Y, false);
            if (inside(x, y, GOODS_X, ITEM_Y, 18, 18)) ItemWindow.highlight(graphics, GOODS_X + 1, ITEM_Y + 1);
            List<FormattedCharSequence> lines = font().split(text("shop.window.start"), FIELD_WIDTH - 8);
            for (int i = 0; i < Math.min(6, lines.size()); i++) graphics.drawString(font(), lines.get(i), FIELD_X + 4, 57 + i * 10, style.color(StyleColor.FIELD_TEXT));
            return;
        }
        Note note = entry.note;
        window.label(graphics, style, text(entry.buys ? "shop.window.wanted" : "shop.window.goods"), FIELD_X + 1, headings, PRICE_X - FIELD_X - 4);
        window.label(graphics, style, text("shop.window.price"), PRICE_X, headings, FIELD_X + FIELD_WIDTH - PRICE_X);
        if (note.wish == null) place(graphics, style, entry.buys, note.item, note.amount, GOODS_X, x, y);
        else {
            StallScreen.tag(graphics, style, GOODS_X, ITEM_Y, true);
            picture(graphics, note, meaning(entry), GOODS_X + 1, ITEM_Y + 1);
            if (inside(x, y, GOODS_X, ITEM_Y, 18, 18)) ItemWindow.highlight(graphics, GOODS_X + 1, ITEM_Y + 1);
        }
        int stockY = entry.buys ? WISH_STOCK_Y : STOCK_Y;
        if (note.money > 0) moneyPrice(graphics, style, note, isOnMoney(x, y) || small.isOpen());
        else for (int i = 0; i < StallShop.PRICES; i++) {
            ItemStack pay = i < note.price.size() ? note.price.get(i) : ItemStack.EMPTY;
            place(graphics, style, true, pay, pay.getCount(), PRICE_X + i * 18, x, y);
        }
        if (!note.hasPrice() && Currency.current().hasPurse()) outline(graphics, style);
        graphics.drawString(font(), window.fit(text(entry.buys ? "shop.window.paid_in" : "shop.window.stock"), GOODS_X, stockY, 52), GOODS_X, stockY, style.color(StyleColor.FIELD_TEXT));
        List<ItemStack> paidIn = entry.real == null ? List.of() : entry.real.paidIn();
        int right = FIELD_END;
        if (entry.buys && entry.count() == 0 && note.cost() > 0) {
            int room = right - GOODS_X - Math.min(52, font().width(text("shop.window.paid_in"))) - 3;
            Money.right(graphics, font(), Money.written(font(), Currency.current(), entry.paid(), room), right, stockY, style.color(entry.paid() == 0 ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_TEXT));
            return;
        }
        if (!entry.buys || paidIn.size() < 2) {
            String count = entry.buys ? "" + entry.count() : entry.count() + " / " + note.item.getMaxStackSize();
            graphics.drawString(font(), count, right - font().width(count), stockY, style.color(entry.count() == 0 ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_TEXT));
            return;
        }
        for (ItemStack stack : paidIn.reversed()) {
            String count = "" + stack.getCount();
            right -= font().width(count);
            graphics.drawString(font(), count, right, stockY, style.color(StyleColor.FIELD_TEXT));
            right -= 9;
            ItemWindow.smallItem(graphics, stack, right, stockY - 1);
            right -= 3;
        }
    }

    /** Lies over both places, like the numbers in the small window. */
    private static void moneyPrice(GuiGraphics graphics, Style style, Note note, boolean bright) {
        int right = MONEY_X + MONEY_WIDTH;
        graphics.fill(MONEY_X, ITEM_Y, right, ITEM_Y + 18, style.color(StyleColor.PURSE_FIELD_DARK));
        graphics.fill(MONEY_X + 1, ITEM_Y + 1, right, ITEM_Y + 18, style.color(StyleColor.PURSE_FIELD_LIGHT));
        graphics.fill(MONEY_X + 1, ITEM_Y + 1, right - 1, ITEM_Y + 17, style.color(StyleColor.PURSE_FIELD));
        if (bright) graphics.renderOutline(MONEY_X, ITEM_Y, MONEY_WIDTH, 18, style.color(StyleColor.PURSE_BRIGHT));
        if (note.cost() > 0) Money.right(graphics, font(), Money.written(font(), Currency.current(), note.cost(), MONEY_WIDTH - 3), right - 2, ITEM_Y + 5, style.color(StyleColor.FIELD_TEXT));
        else graphics.drawString(font(), "?", right - 9, ITEM_Y + 5, style.color(StyleColor.FIELD_TEXT));
    }

    /** Of a purse, in the first empty place for the price. */
    private static void outline(GuiGraphics graphics, Style style) {
        int color = style.color(StyleColor.SEARCH_HINT);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        graphics.setColor((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, 1);
        graphics.blitSprite(PURSE, PRICE_X + 1, ITEM_Y + 1, 16, 16);
        graphics.setColor(1, 1, 1, 1);
    }

    /** @param tag only a note, nothing real lies there */
    private void place(GuiGraphics graphics, Style style, boolean tag, ItemStack stack, int count, int slotX, int x, int y) {
        if (tag) StallScreen.tag(graphics, style, slotX, ITEM_Y, !stack.isEmpty());
        else StallScreen.slot(graphics, style, slotX, ITEM_Y);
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

    private int shownKinds(List<ItemStack> kinds) {
        return kinds.size() > earningPlaces() ? earningPlaces() - 1 : kinds.size();
    }

    private void earnings(GuiGraphics graphics, Style style, int headings, int x, int y) {
        window.label(graphics, style, text("shop.window.earnings"), RIGHT_X + 1, headings, RIGHT_WIDTH);
        List<ItemStack> kinds = kinds();
        if (showsIncome()) Money.right(graphics, font(), Money.written(font(), Currency.current(), window.view.income(), RIGHT_WIDTH - 6), RIGHT_X + RIGHT_WIDTH - 3, showsBoth() ? BOTH_INCOME_Y : INCOME_Y, style.color(StyleColor.FIELD_TEXT));
        int itemsY = itemsY();
        if (window.view.lost() > 0) {
            int lostX = EARNINGS_X + (EARNINGS_PLACES - 1) * 18;
            window.item(graphics, new ItemStack(Items.BARRIER), window.view.lost(), null, lostX + 1, itemsY + 1);
            if (isOnLost(x, y)) ItemWindow.highlight(graphics, lostX + 1, itemsY + 1);
        }
        for (int i = 0; i < shownKinds(kinds); i++) {
            window.item(graphics, kinds.get(i), kinds.get(i).getCount(), null, EARNINGS_X + i * 18 + 1, itemsY + 1);
            if (inside(x, y, EARNINGS_X + i * 18, itemsY, 18, 18)) ItemWindow.highlight(graphics, EARNINGS_X + i * 18 + 1, itemsY + 1);
        }
        if (kinds.size() <= earningPlaces()) return;
        String more = "+" + (kinds.size() - shownKinds(kinds));
        graphics.drawString(font(), more, EARNINGS_X + (earningPlaces() - 1) * 18 + 9 - font().width(more) / 2, itemsY + 5, style.color(StyleColor.FIELD_TEXT));
    }

    /** Does the inventory show what a wish would take? */
    private boolean showsFitting() {
        return page != null && page.draft.canFit();
    }

    boolean isFramed(int slot) {
        return showsFitting() && !ClientBoxes.isLocked(slot) && page.fits(slot);
    }

    /** On an item of the inventory. @param large it is larger than its slot right now, then nothing of the size of the slot may lie on it */
    void drawOn(GuiGraphics graphics, Style style, Slot slot, boolean large) {
        int i = slot.getContainerSlot();
        if (ClientBoxes.isLocked(i)) {
            if (large) ItemWindow.lock(graphics, style, slot.x, slot.y);
            else ItemWindow.locked(graphics, style, slot.x, slot.y);
        } else if (large || !showsFitting()) return;
        else if (page.fits(i)) ItemWindow.frame(graphics, style, slot.x, slot.y);
        else if (!window.isHovered(slot)) ItemWindow.dim(graphics, style, slot.x, slot.y);
    }

    private void inventory(GuiGraphics graphics, Style style, int x, int y) {
        boolean both = StallScreen.showsHotbar();
        if (both) window.label(graphics, style, text("editor.inventory"), TradeScreen.INVENTORY_X + 1, tabsY(), 160);
        if (showsFitting()) {
            int fitting = page.fitting(inventory().items);
            String fit = fitting == 1 ? text("editor.match.fit_one").getString() : text("editor.match.fit", fitting).getString();
            graphics.drawString(font(), fit, window.freeUntil(TradeScreen.INVENTORY_X + COLUMNS * 18, tabsY()) - font().width(fit), tabsY(), style.color(fitting == 0 ? StyleColor.PRICE_WORSE : StyleColor.PRICE_BETTER), style.textShadow());
        }
        for (int tab = 0; tab < 2 && !both; tab++) {
            boolean shown = hotbar == (tab == 1);
            graphics.drawString(font(), text(tab == 0 ? "editor.inventory" : "editor.hotbar"), tab == 0 ? TradeScreen.INVENTORY_X + 1 : tabX(), tabsY(), style.color(shown || tabAt(x, y) == tab ? StyleColor.TEXT : StyleColor.PRICE_OLD), style.textShadow());
        }
        ItemWindow.slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS, hotbar ? 1 : ROWS);
        if (both) ItemWindow.slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS, 1);
    }

    /** The places the item at the mouse fits into. */
    @Override
    void drawFront(GuiGraphics graphics, Style style, int x, int y) {
        boolean holds = isHolding() || !held().isEmpty();
        if (holds || ItemLists.isDragging()) ItemTarget.glow(graphics, (!holds ? targets().stream().filter(place -> !place.real).toList() : openTargets()).stream().map(place -> new ItemTarget(place.x, place.y, place.width, place.height, place.filled, (stack, amount) -> {})).toList(), x, y);
    }

    @Override
    boolean drawPointer(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!isHolding()) return false;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 370); // in front of everything, like the item at the pointer in the game
        graphics.renderItem(pattern, mouseX - 8, mouseY - 8);
        graphics.renderItemDecorations(font(), pattern, mouseX - 8, mouseY - 8);
        graphics.pose().popPose();
        return true;
    }

    // ---------------------------------------------------------------- tooltips

    @Nullable
    @Override
    ShownItem itemAt(int x, int y) {
        if (scrolling || covers(x, y)) return null;
        Row row = rowAt(x, y);
        if (row != null) return row.entry == null || row.entry.note.wish != null || row.entry.isUnknown() || x >= ROW_X + 18 ? null : new ShownItem(row.entry.note.item.copyWithCount(row.entry.note.amount), ROW_X, row.y - scroll);
        if (page != null) return page.itemAt(x, y) instanceof ShownItem shown ? new ShownItem(shown.stack(), shown.x() - window.margin - 1, shown.y() - window.margin - 1) : null;
        List<ItemStack> kinds = kinds();
        for (int i = 0; i < shownKinds(kinds); i++) if (inside(x, y, EARNINGS_X + i * 18, itemsY(), 18, 18)) return new ShownItem(kinds.get(i), EARNINGS_X + i * 18, itemsY());
        Entry entry = entry();
        if (entry == null) return null;
        if (entry.note.wish == null && !entry.isUnknown() && inside(x, y, GOODS_X, ITEM_Y, 18, 18)) return new ShownItem(entry.note.item.copyWithCount(entry.note.amount), GOODS_X, ITEM_Y);
        int price = priceAt(x, y);
        return price < 0 ? null : new ShownItem(entry.note.price.get(price), PRICE_X + price * 18, ITEM_Y);
    }

    /** Which item of the earnings lies there, null if there is none. */
    @Nullable
    private ItemStack earningAt(double x, double y) {
        List<ItemStack> kinds = kinds();
        for (int i = 0; i < shownKinds(kinds); i++) if (inside(x, y, EARNINGS_X + i * 18, itemsY(), 18, 18)) return kinds.get(i);
        return null;
    }

    /** On an empty place for a note, so nobody is afraid to lose the item. */
    @Nullable
    @Override
    List<Component> hintInHand(int x, int y) {
        if (covers(x, y) || page != null || window.isBusy()) return null;
        Row row = rowAt(x, y);
        if (row != null) return row.buys && row.tier == 0 && row.entry == null && x < ROW_X + 18 ? List.of(text("shop.window.hint.only_pattern")) : null;
        Entry entry = entry();
        return entry != null && entry.note.money == 0 && entry.note.price.size() < StallShop.PRICES && inside(x, y, PRICE_X + entry.note.price.size() * 18, ITEM_Y, 18, 18) ? List.of(text("shop.window.hint.only_price"), muted(text("shop.window.hint.only_price.clicks"))) : null;
    }

    @Nullable
    @Override
    List<Component> hint(int x, int y) {
        if (page != null && page.hint(x, y) instanceof List<Component> lines) return lines;
        if (covers(x, y)) return null;
        Row row = rowAt(x, y);
        if (row != null) return row.entry == null ? rowHint(row) : null;
        StallView.Level level = window.view.level();
        if (level.to() > 0 && inside(x, y, experienceX(name()), EXPERIENCE_Y - 1, EXPERIENCE_WIDTH, EXPERIENCE_HEIGHT + 2)) return List.of(text("hint.experience", level.experience() - level.from(), level.to() - level.from()));
        if (inside(x, y, COUNT_END - 40, window.headings() - 1, 40, 10)) return List.of(text("shop.window.hint.places", used(), places()));
        if (page != null) return null;
        List<ItemStack> kinds = kinds();
        if (kinds.size() > earningPlaces() && inside(x, y, EARNINGS_X + (earningPlaces() - 1) * 18, itemsY(), 18, 18)) {
            List<Component> lines = new ArrayList<>();
            for (ItemStack kind : kinds) lines.add(text("hint.amount", kind.getCount(), kind.getHoverName()));
            return lines;
        }
        if (showsIncome() && inside(x, y, RIGHT_X, ITEM_Y - 3, RIGHT_WIDTH, showsBoth() ? 10 : 20)) return List.of(Coins.text(Currency.current(), window.view.income()));
        if (isOnLost(x, y) || kinds.isEmpty() && window.view.income() == 0 && window.view.lost() > 0 && inside(x, y, COLLECT_X, collectY(), COLLECT_WIDTH, COLLECT_HEIGHT)) return List.of(lost("shop.window.hint.lost_earnings", window.view.lost()), muted(text("shop.window.hint.lost_earnings.stay")), muted(text(kinds.isEmpty() ? "shop.window.hint.lost_earnings.throw" : "shop.window.hint.lost_earnings.throw_later")));
        if (inside(x, y, COLLECT_X, collectY(), COLLECT_WIDTH, COLLECT_HEIGHT)) {
            if (window.view.income() > 0 && !showsIncome()) return List.of(bad(text("shop.answer.no_coins")));
            return List.of(text(window.view.income() > 0 ? "shop.window.hint.collect.money" : kinds.isEmpty() ? "shop.window.hint.no_earnings" : "shop.window.hint.collect"));
        }
        if (inside(x, y, RIGHT_X, SAVE_Y, RIGHT_WIDTH, 16)) return isChanged() ? List.of(text("shop.window.hint.save")) : null;
        Entry entry = entry();
        if (entry == null) return null;
        boolean top = y >= ITEM_Y - 14 && y < ITEM_Y + 18;
        if (isOnMoney(x, y) && entry.note.cost() > 0) return List.of(Coins.text(Currency.current(), entry.note.cost()), muted(text("shop.window.hint.money.change")));
        if (isOnMoney(x, y)) return pattern(text("shop.window.hint.money"), muted(text("shop.window.hint.money.items")), muted(text("shop.window.hint.only_price")));
        if (entry.buys && entry.note.cost() > 0 && inside(x, y, GOODS_X, WISH_STOCK_Y - 1, BUTTON_WIDTH, 10)) return List.of(text("shop.window.hint.paid", Coins.text(Currency.current(), entry.paid())));
        if (top && x >= PRICE_X && x < FIELD_X + FIELD_WIDTH) return pattern(text(entry.buys ? "shop.window.hint.you_pay" : "shop.window.hint.price"), text("shop.window.hint.only_price"), muted(text("editor.hint.extra_use")));
        if (top && x >= FIELD_X && x < GOODS_X + 28 && entry.note.wish == null) return entry.buys ? pattern(text("shop.window.hint.wanted"), text("shop.window.hint.only_pattern"), muted(text("shop.window.hint.wheel"))) : List.of(text("shop.window.hint.amount"), muted(text("shop.window.hint.wheel")), muted(text("shop.window.hint.goods")), muted(text("shop.window.hint.goods.shift")));
        if (entry.isUnknown() && top && x >= GOODS_X && x < GOODS_X + 18) return List.of(text("shop.window.hint.lost_earnings.one"));
        if (match.visible && inside(x, y, BUTTON_X, WISH_MATCH_Y, BUTTON_WIDTH, WISH_HEIGHT)) return List.of(text("shop.window.hint.match"));
        if (inside(x, y, BUTTON_X, entry.buys ? WISH_FILL_Y : FILL_Y, BUTTON_WIDTH, fill.getHeight())) {
            if (entry.buys) return isPriceOpen(entry) ? List.of(bad(text(!entry.note.hasPrice() ? "shop.answer.price_first" : entry.note.money > 0 && entry.note.cost() == 0 ? "shop.answer.no_coins" : "shop.window.hint.save_first"))) : entry.note.money > 0 ? List.of(text("shop.window.hint.pay_in.money"), muted(text("shop.window.hint.pay_in.shift"))) : List.of(text("shop.window.hint.pay_in"), muted(text("shop.window.hint.shift")));
            return entry.count() >= entry.note.item.getMaxStackSize() ? List.of(bad(text("shop.answer.row_full"))) : List.of(text("shop.window.hint.fill"), muted(text("shop.window.hint.shift")));
        }
        if (inside(x, y, BUTTON_X, entry.buys ? WISH_TAKE_Y : TAKE_Y, BUTTON_WIDTH, take.getHeight()) && entry.lost() > 0) return List.of(bad(lost("shop.window.hint.lost", entry.lost())), muted(lost(entry.count() > 0 ? "shop.window.hint.lost.throw_later" : "shop.window.hint.lost.throw", entry.lost())));
        if (inside(x, y, BUTTON_X, entry.buys ? WISH_TAKE_Y : TAKE_Y, BUTTON_WIDTH, take.getHeight())) return entry.count() == 0 && entry.paid() > 0 ? List.of(text("shop.window.hint.take_out.money"), muted(text("shop.window.hint.take_out.shift"))) : List.of(text(entry.count() > 0 ? "shop.window.hint.take_out" : "shop.window.hint.remove"));
        return null;
    }

    /** What can be said about a place for patterns, and that a list of all items helps, if there is one. */
    private static List<Component> pattern(Component... lines) {
        List<Component> all = new ArrayList<>(List.of(lines));
        all.addAll(Hints.fromList());
        return all;
    }

    @Nullable
    @Override
    Dropdown openList() {
        return page == null ? null : page.openList();
    }

    /** A row looks here like it does for customers, with whatever is wrong with it below. The place of a wish says how its number is changed. */
    @Nullable
    @Override
    PriceTag tag(int x, int y) {
        if (covers(x, y) || page != null && page.hint(x, y) != null) return null;
        Row row = rowAt(x, y);
        if (row != null) return row.entry == null ? null : tag(row.entry, false);
        Entry entry = page != null ? null : entry();
        return entry != null && entry.note.wish != null && y >= ITEM_Y - 14 && y < ITEM_Y + 18 && x >= FIELD_X && x < GOODS_X + 28 ? tag(entry, true) : null;
    }

    /** Only made anew if anything on it could be different. */
    private PriceTag tag(Entry entry, boolean number) {
        Meaning meaning = meaning(entry);
        List<Object> about = Arrays.asList(entry.key, entry.real, entry.changed, entry.note.amount, entry.note.money, meaning, isLocked(entry), number, Currency.current(), Language.getInstance());
        if (tag == null || !about.equals(tagAbout) || !entry.note.sameAs(tagNote)) {
            tag = tag(entry, meaning, number);
            tagAbout = about;
            tagNote = entry.note;
        }
        return tag;
    }

    private PriceTag tag(Entry entry, @Nullable Meaning meaning, boolean number) {
        Note note = entry.note;
        WantedInfo wanted = meaning == null || meaning.wanted == null ? null : new WantedInfo(entry.uses(), meaning.wanted.group(), meaning.wanted.conditions(), meaning.icon);
        boolean broken = entry.lost() > 0 && entry.trouble() != null; // everything else is not the reason
        Component name = entry.isUnknown() ? text("shop.window.hint.lost_earnings.one") : wanted != null ? TagNames.of(wanted.group()) : note.wish != null ? text("shop.window.wanted") : OfferTag.name(note.item);
        if (entry.isUnknown() || note.wish != null && wanted == null) return new PriceTag(window).name(name).section().lines(problems(entry, broken));
        PriceTag tag = OfferTag.own(window, name, wanted, note.item, note.amount, entry.buys, note.cost(), broken || note.money > 0 ? List.of() : note.price, broken ? 0 : entry.buys ? (long) entry.uses() * note.amount : entry.count());
        if (number) return tag.line(muted(text("shop.window.hint.wheel")));
        return tag.lines(problems(entry, broken));
    }

    /** Why nobody can buy it or sell it to the shop. */
    private List<Component> problems(Entry entry, boolean broken) {
        List<Component> lines = new ArrayList<>();
        if (entry.trouble() != null) lines.add(bad(TagNames.of(entry.trouble())));
        if (entry.trouble() != null && entry.lost() == 0) lines.add(bad(text(entry.note.money > 0 && !Currency.current().hasPurse() ? "shop.window.hint.halted.money" : "shop.window.hint.halted")));
        if (entry.lost() > 0) {
            lines.add(bad(lost("shop.window.hint.lost", entry.lost())));
            lines.add(muted(lost(entry.count() > 0 ? "shop.window.hint.lost.throw_later" : "shop.window.hint.lost.throw", entry.lost())));
        }
        if (isLocked(entry)) lines.add(bad(text("shop.window.hint.locked")));
        if (hasFullBox(entry)) lines.add(bad(text("shop.window.hint.full_box")));
        if (broken) return lines;
        if (!entry.note.hasPrice()) lines.add(bad(text(entry.buys ? "shop.window.hint.no_payment" : "shop.window.hint.no_price")));
        else if (entry.buys && entry.uses() == 0) lines.add(bad(text("shop.window.hint.nothing_paid_in")));
        else if (!entry.buys && entry.count() == 0) lines.add(bad(text("shop.window.hint.empty")));
        else if (!entry.buys && entry.count() < entry.note.amount) lines.add(bad(text("shop.window.hint.too_few")));
        if (entry.changed) lines.add(muted(text("shop.window.hint.not_saved")));
        return lines;
    }

    /** An empty place. */
    private static List<Component> rowHint(Row row) {
        if (row.tier > 0) return List.of(text("shop.window.hint.tier", row.tier));
        return row.buys ? pattern(text("shop.window.hint.new_wish")) : List.of(text("shop.window.hint.new_goods"));
    }
}
