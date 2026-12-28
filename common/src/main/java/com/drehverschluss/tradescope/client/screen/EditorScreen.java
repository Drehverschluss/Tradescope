package com.drehverschluss.tradescope.client.screen;

import net.minecraft.network.chat.MutableComponent;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.coin.Coins;
import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientEditing;
import com.drehverschluss.tradescope.client.ClientMysteries;
import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.client.editor.DraftPool;
import com.drehverschluss.tradescope.client.editor.DraftPool.Side;
import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTarget;
import com.drehverschluss.tradescope.client.items.ItemTarget.Amount;
import com.drehverschluss.tradescope.client.items.ItemTargetScreen;
import com.drehverschluss.tradescope.client.screen.EditorDialog.Choice;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import com.drehverschluss.tradescope.wanted.FtbFilter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.StringUtils;
import org.lwjgl.glfw.GLFW;

/**
 * The editor for merchants, in the place of the trade window. Whatever is changed is only a {@link Draft} until the server has saved
 * it. Items are taken from the inventory as a pattern: what is at the mouse pointer exists in this window alone, the inventory never
 * changes. No slot of the menu is reachable while the window is open, so other mods find none to click, sort or empty either.
 */
public class EditorScreen extends MerchantWindow implements ItemTargetScreen {
    private static final int LEVELS_X = 37, LEVELS_Y = 20, LEVEL_SIZE = 12, LEVELS_SHOWN = 5;
    /** With the plus behind them there can be one more, a little closer together. */
    private static final int BUTTONS = LEVELS_SHOWN + 1;
    private static final int FIELD_X = 110, FIELD_WIDTH = 94, VALUES_X = 113, ITEM_Y = 34, GOODS_X = 113, EXTRA_X = 159;
    private static final int[] VALUES_Y = {55, 68, 81};
    /** The same places a little closer together: with limits an entry has one number more. */
    private static final int[] MORE_VALUES_Y = {53, 63, 73, 83};
    /** And the same on the page of a level or pool, below its note. */
    private static final int[] MORE_POOL_Y = {56, 66, 76, 86};
    private static final int MORE_SIZE = 10, MORE_CHANCE_Y = 94, MORE_CHANCE_HEIGHT = 11;
    private static final int MINUS_X = 154, PLUS_X = 190, STEP_SIZE = 11, NUMBER_X = 165, NUMBER_WIDTH = 25, NUMBER_MIDDLE = 178;
    private static final int CHANCE_X = 152, CHANCE_Y = 93, CHANCE_WIDTH = 50, STATUS_Y = 107, MATCH_Y = 105, MATCH_HEIGHT = 10;
    private static final int WIDE_WIDTH = 88, MODE_Y = 34, RESTORE_Y = 97, NOTE_Y = 49, WHOLE_Y = 86;
    private static final int RIGHT_X = 206, RIGHT_WIDTH = 66, NAME_Y = 38, DELETE_Y = 57, SAVE_Y = 76, BACK_Y = 97, BUTTON_HEIGHT = 16;
    private static final int COLUMNS = 9, HOTBAR = 9, ROWS = 3;
    private static final int LARGE_STEP = 10, MAX_DIGITS = 7, MAX_COIN_DIGITS = 9;
    private static final int TINY_GROUND = 0x90000000;
    /** Typed in where the name of the pool stands, and not in the place of a number. */
    private static final int NAME_ROW = -1;
    /** Where a click has started that has put something into the hand, besides the number of a slot. */
    private static final int NOWHERE = -1, IN_LIST = -2;
    /** The mouse may move that far during a click. */
    private static final int CLICK_DISTANCE = 8;
    /** One number with its two buttons. */
    private record Value(Component name, String shown, boolean enabled, boolean problem, IntConsumer step, Consumer<String> typed, List<Component> hint, List<Money.Part> coins, String plain) {
        Value(Component name, String shown, boolean enabled, boolean problem, IntConsumer step, Consumer<String> typed, List<Component> hint) {
            this(name, shown, enabled, problem, step, typed, hint, List.of(), shown.replace("%", ""));
        }

        /** An amount of coins. It is typed in as a number of the smallest one. */
        static Value money(Component name, Fraction emeralds, boolean paidOut, boolean problem, IntConsumer step, Consumer<String> typed, List<Component> hint) {
            Currency currency = Currency.current();
            long units = currency.units(paidOut ? currency.roundedDown(emeralds) : currency.roundedUp(emeralds));
            return new Value(name, "" + units, true, problem, step, typed, hint, Money.price(emeralds, paidOut), "" + units);
        }
    }

    private enum Asked { NOTHING, SAVE, RESTORE }

    private final TradeScreen parent;
    private final EditorList list = new EditorList();
    private final Deque<EditorDialog> dialogs = new ArrayDeque<>();
    private Draft draft;
    private DraftPool pool;
    /** Null shows the page of the level. */
    @Nullable
    private DraftEntry selected;
    private int firstPool;
    /** The conditions of an entry, in the place of its numbers. Null if they are not open. */
    @Nullable
    private ConditionPage page;
    @Nullable
    private DraftEntry pageEntry;
    /** The list of mystery goods. */
    @Nullable
    private Dropdown open;

    /** At the mouse pointer. Only a picture of what is in the inventory, or of an item in the list of another mod. */
    private ItemStack held = ItemStack.EMPTY;
    private int heldFrom = -1;
    private boolean heldFromList;
    /** The slot the present click has started on, or one of the two other values. */
    private int pressedSlot = NOWHERE, pressedButton;
    private double pressedX, pressedY;
    /** Shows the hotbar in the place of the inventory; only used as long as the window has no room for both. */
    private boolean hotbar;
    private boolean scrolling;

    private Asked asked = Asked.NOTHING;
    private boolean confirmed, leaveWhenDone, leaving;
    /** An answer that came while recipes were in front of this window. */
    @Nullable
    private Result missed;

    private final StyledButton[] levels = new StyledButton[BUTTONS], minus = new StyledButton[MORE_VALUES_Y.length], plus = new StyledButton[MORE_VALUES_Y.length];
    private StyledButton chance, match, together, restore, delete, save, back, edit, reroll;
    /** Open while a number is typed in. */
    @Nullable
    private SearchBox number;
    private int numberRow;
    @Nullable
    private Slot displaySlot;

    public EditorScreen(TradeScreen parent, EditorFile file) {
        super(parent.getMenu(), Minecraft.getInstance().player.getInventory(), parent.getTitle());
        this.parent = parent;
        load(file);
        int level = draft.hasLevels() ? Math.clamp(menu.getTraderLevel(), 1, draft.pools().size()) - 1 : 0;
        choose(draft.pools().get(level));
        selected = first();
        ClientEditing.takeKept(file).ifPresent(kept -> ask(text("editor.ask.kept"),
            new Choice(text("editor.discard"), this::closeDialog),
            new Choice(text("editor.continue"), () -> { closeDialog(); continueWith(kept); })));
        file.broken().ifPresent(why -> ask(text(file.json().isEmpty() ? "editor.ask.broken_file" : "editor.ask.broken_parts", file.source(), why), new Choice(text("editor.ok"), this::closeDialog)));
        file.warning().ifPresent(why -> ask(why, new Choice(text("editor.ok"), this::closeDialog)));
    }

    @Override
    Style style() {
        return Styles.forEditor();
    }

    private void load(EditorFile file) {
        draft = new Draft(file, Minecraft.getInstance().level.registryAccess());
    }

    private void continueWith(Draft kept) {
        kept.continueWith(minecraft.level.registryAccess());
        draft = kept;
        choose(draft.pools().stream().filter(DraftPool::isChanged).findFirst().orElse(draft.pools().getFirst()));
        selected = pool.entries(false).stream().filter(pool::isChanged).findFirst().orElse(first());
    }

    private int poolIndex() {
        return Math.max(0, draft.pools().indexOf(pool));
    }

    /** The new state after saving, still at the same place. */
    private void reload(EditorFile file) {
        int level = poolIndex(), index = selected == null ? -1 : pool.entries(selected.buys()).indexOf(selected);
        boolean buys = selected != null && selected.buys();
        load(file);
        choose(draft.pools().get(Math.min(level, draft.pools().size() - 1)));
        if (index >= 0 && index < pool.entries(buys).size()) selected = pool.entries(buys).get(index);
    }

    @Nullable
    private DraftEntry first() {
        return !pool.entries(false).isEmpty() ? pool.entries(false).getFirst() : !pool.entries(true).isEmpty() ? pool.entries(true).getFirst() : null;
    }

    /** Shows the page of a level. */
    private void choose(DraftPool pool) {
        if (this.pool != pool) list.scrollTo(0);
        this.pool = pool;
        if (!hasPages()) firstPool = 0;
        else if (poolIndex() < firstPool || poolIndex() >= firstPool + LEVELS_SHOWN - 1) firstPool = poolIndex() / (LEVELS_SHOWN - 1) * (LEVELS_SHOWN - 1);
        selected = null;
        list.show(pool);
    }

    /** Everything the row at the top has a button for: all pools, and the plus for a new one. */
    private int places() {
        return draft.pools().size() + (draft.canAddPool() ? 1 : 0);
    }

    private boolean hasPages() {
        return places() > (draft.pools().size() > LEVELS_SHOWN ? LEVELS_SHOWN : BUTTONS);
    }

    /** The number of the pool a button is for, or of the place with the plus. -1 for the button with more of them, -2 for none. */
    private int placeOf(int button) {
        if (hasPages() && button == LEVELS_SHOWN - 1) return -1;
        return button < (hasPages() ? LEVELS_SHOWN : BUTTONS) && firstPool + button < places() ? firstPool + button : -2;
    }

    private boolean isPlus(int button) {
        return placeOf(button) == draft.pools().size();
    }

    // ---------------------------------------------------------------- widgets

    @Override
    protected void init() {
        super.init();
        ClientEditing.shown(this, draft); // another window may have been in front of this one
        ItemLists.opened(this);
        list.stretch(extraHeight());
        if (showsHotbar()) hotbar = false;
        for (Slot slot : menu.slots) slot.x = slot.y = HIDDEN;
        for (int i = 0; i < BUTTONS; i++) {
            int index = i;
            levels[i] = button(LEVELS_X + i * (LEVEL_SIZE + 1), LEVELS_Y + offsets.search(), LEVEL_SIZE, LEVEL_SIZE, Component.literal(""), null, 0, () -> level(index));
        }
        for (int i = 0; i < minus.length; i++) {
            int row = i;
            minus[i] = button(MINUS_X, MORE_VALUES_Y[i], STEP_SIZE, STEP_SIZE, text("editor.less"), StyleSprite.ICON_MINUS, 5, () -> step(row, -1));
            plus[i] = button(PLUS_X, MORE_VALUES_Y[i], STEP_SIZE, STEP_SIZE, text("editor.more"), StyleSprite.ICON_PLUS, 5, () -> step(row, 1));
        }
        chance = button(CHANCE_X, CHANCE_Y, CHANCE_WIDTH, LEVEL_SIZE, Component.literal(""), null, 0, () -> selected.nextChance());
        match = button(VALUES_X, MATCH_Y, WIDE_WIDTH, MATCH_HEIGHT, text("editor.match"), null, 0, () -> { if (selected.kind() == DraftEntry.Kind.MYSTERY) openMystery(selected); else openPage(); });
        together = button(VALUES_X, MODE_Y, WIDE_WIDTH, 14, Component.literal(""), null, 0, () -> pool.drawTogether(!pool.drawsTogether()));
        restore = button(VALUES_X, RESTORE_Y, WIDE_WIDTH, 14, text("editor.restore"), null, 0, this::askRestore);
        delete = button(RIGHT_X, DELETE_Y, RIGHT_WIDTH, BUTTON_HEIGHT, text("editor.delete"), null, 0, this::delete);
        save = button(RIGHT_X, SAVE_Y, RIGHT_WIDTH, BUTTON_HEIGHT, text("editor.save"), null, 0, () -> { if (draft.isChanged()) save(); });
        back = button(RIGHT_X, BACK_Y, RIGHT_WIDTH, BUTTON_HEIGHT + 1, text("editor.back"), null, 0, this::leave);
        edit = button(parent.editX(), TradeScreen.HEADER_Y, TradeScreen.HEADER_SIZE, TradeScreen.HEADER_SIZE, text("editor.close"), StyleSprite.ICON_EDIT, 8, this::leave);
        edit.selected = true;
        reroll = button(parent.editorRerollX(), TradeScreen.HEADER_Y, TradeScreen.HEADER_SIZE, TradeScreen.HEADER_SIZE, text("screen.reroll"), StyleSprite.ICON_REROLL, 8, () -> ClientEditing.roll(menu));
        number = null;
        if (!dialogs.isEmpty()) dialogs.getFirst().layout(font, width, height, this::style);
        update();
    }

    private StyledButton button(int x, int y, int width, int height, Component name, @Nullable StyleSprite icon, int iconSize, Runnable action) {
        StyledButton button = addRenderableWidget(new StyledButton(left + x, top + y, width, height, name, icon, iconSize, action));
        button.style = this::style;
        return button;
    }

    private boolean isBusy() {
        return ClientEditing.isWaiting(menu);
    }

    private boolean canSave() {
        return draft.isChanged() && draft.unfinished() == null && !draft.isEmpty();
    }

    /** Everything that depends on the draft. */
    private void update() {
        boolean busy = isBusy();
        if (page != null && pageEntry != selected) page = null;
        list.show(pool);
        boolean close = !hasPages() && places() > LEVELS_SHOWN;
        for (int i = 0; i < BUTTONS; i++) {
            int place = placeOf(i);
            levels[i].visible = place != -2;
            levels[i].setWidth(close ? LEVEL_SIZE - 1 : LEVEL_SIZE);
            levels[i].setX(left + LEVELS_X + i * (close ? LEVEL_SIZE - 1 : LEVEL_SIZE + 1));
            levels[i].setMessage(Component.literal(place == -1 ? ">" : isPlus(i) ? "+" : "" + (place + 1)));
            levels[i].selected = place >= 0 && !isPlus(i) && draft.pools().get(place) == pool;
            levels[i].active = !busy || !isPlus(i);
        }
        List<Value> values = values();
        for (int i = 0; i < minus.length; i++) {
            for (StyledButton button : new StyledButton[] {minus[i], plus[i]}) {
                if (i < values.size()) button.setY(top + valueY(i));
                button.setHeight(valueSize());
            }
            minus[i].visible = plus[i].visible = i < values.size() && page == null;
            minus[i].active = plus[i].active = i < values.size() && values.get(i).enabled() && !busy;
        }
        boolean readable = selected != null && selected.kind() != DraftEntry.Kind.BROKEN;
        chance.visible = readable && page == null;
        chance.setY(top + chanceY());
        chance.setHeight(hasPerDay() ? MORE_CHANCE_HEIGHT : LEVEL_SIZE);
        boolean mystery = readable && selected.kind() == DraftEntry.Kind.MYSTERY;
        match.visible = readable && (selected.canMatch() || mystery) && page == null;
        match.setMessage(text(mystery ? "mystery.window.open" : "editor.match"));
        match.active = !busy;
        delete.visible = save.visible = back.visible = page == null;
        chance.active = readable && pool.isDrawn(selected.buys()) && !busy;
        if (readable) chance.setMessage(selected.hasOwnChance() ? Component.literal(selected.chance()) : text("editor.chance." + selected.chance()));
        together.visible = restore.visible = selected == null;
        together.active = !busy;
        together.setMessage(text(pool.drawsTogether() ? "editor.together" : "editor.apart"));
        restore.active = !busy && (draft.isChanged() || !draft.file().source().isEmpty() && !draft.file().dataPack());
        delete.active = !busy && (selected != null || draft.canDelete());
        boolean changed = draft.isChanged();
        save.active = !busy && (!changed || canSave());
        save.color = changed ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_GAIN;
        save.setMessage(text(busy && asked == Asked.SAVE ? "editor.saving" : changed ? "editor.save" : "editor.saved"));
        reroll.active = !busy && !changed;
    }

    private void level(int button) {
        int place = placeOf(button);
        if (place == -1) {
            firstPool = firstPool + LEVELS_SHOWN - 1 >= places() ? 0 : firstPool + LEVELS_SHOWN - 1;
            return;
        }
        choose(isPlus(button) ? draft.addPool() : draft.pools().get(place));
    }

    // ---------------------------------------------------------------- numbers

    /** Does the present entry have a number for each day? */
    private boolean hasPerDay() {
        return selected != null && selected.perDay() != null;
    }

    /** Has the present page more numbers than usual? */
    private boolean isTight() {
        if (selected != null) return hasPerDay();
        int rows = (pool.drawsTogether() ? 1 : 2) + (pool.hasChance() ? 1 : 0) + (draft.hasFunds() ? 1 : 0);
        return rows > VALUES_Y.length || rows == VALUES_Y.length && hasMore();
    }

    private int valueY(int row) {
        return !isTight() ? VALUES_Y[row] : selected == null ? MORE_POOL_Y[row] : MORE_VALUES_Y[row];
    }

    private int valueSize() {
        return isTight() ? MORE_SIZE : STEP_SIZE;
    }

    /** Where letters stand in such a row. */
    private int textY(int row) {
        return valueY(row) + (isTight() ? 1 : 2);
    }

    private int chanceY() {
        return hasPerDay() ? MORE_CHANCE_Y : CHANCE_Y;
    }

    private List<Value> values() {
        if (selected == null) {
            List<Value> values = new ArrayList<>(pool.drawsTogether() ? List.of(pick(Side.BOTH, "editor.draws")) : List.of(pick(Side.SELLS, "editor.goods"), pick(Side.BUYS, "screen.wants")));
            if (pool.hasChance()) values.add(poolChance());
            if (draft.hasFunds()) values.add(funds());
            return values;
        }
        DraftEntry entry = selected;
        if (entry.kind() == DraftEntry.Kind.BROKEN) return List.of();
        boolean item = entry.kind() == DraftEntry.Kind.ITEM || entry.kind() == DraftEntry.Kind.MATCHING, random = entry.kind() == DraftEntry.Kind.ORIGINAL;
        List<Component> steps = List.of(muted(text("editor.hint.steps")));
        boolean coins = Currency.current().hasPurse();
        List<Component> price = new ArrayList<>(List.of(entry.buys() ? moneyText("editor.hint.price_buys") : random ? text("editor.hint.price_random") : moneyText("editor.hint.price")));
        if (coins) price.add(muted(typedCoins()));
        price.addAll(steps);
        Consumer<String> typedPrice = typed -> price(() -> {
            if (typed.isEmpty()) entry.setPrice(null);
            else number(typed, number -> entry.setMoney(coins ? Currency.current().inEmeralds(number) : Fraction.of(number)));
        });
        Component priceName = text("editor.price");
        List<Value> values = new ArrayList<>(List.of(
            new Value(text("editor.count"), random ? "-" : "" + entry.count(), item, false, by -> entry.setCount(entry.count() + by), typed -> number(typed, entry::setCount),
                item ? steps : entry.kind() == DraftEntry.Kind.MYSTERY ? List.of(text("editor.hint.mystery_count")) : List.of(text(random ? "editor.hint.random" : "editor.hint.tag", entry.tag()))),
            coins && entry.money() != null ? Value.money(priceName, entry.money(), entry.buys(), entry.missing() != null, by -> price(() -> entry.stepPrice(by)), typedPrice, price)
                : new Value(priceName, entry.priceText(), true, entry.missing() != null, by -> price(() -> entry.stepPrice(by)), typedPrice, price),
            new Value(text("editor.stock"), entry.limit() == 0 ? "..." : TradeScreen.number(entry.limit()), true, false, by -> entry.setLimit(entry.limit() + by), typed -> {
                if (typed.isEmpty()) entry.resetLimit();
                else number(typed, entry::setLimit);
            }, List.of(text("editor.hint.stock"), steps.getFirst()))));
        if (hasPerDay()) values.add(perDay(entry, steps.getFirst()));
        return values;
    }

    /** With coins some hints have another text. */
    private static MutableComponent moneyText(String key, Object... more) {
        return text(Currency.current().hasPurse() ? key + ".coins" : key, more);
    }

    /** What a number means that is typed in: "25 is 2 Silver 5 Bronze" */
    private static Component typedCoins() {
        return text("editor.hint.typed_coins", 25, Coins.text(Currency.current(), 25));
    }

    /** In brackets as long as it follows from the stock. */
    private Value perDay(DraftEntry entry, Component steps) {
        boolean visitor = draft.file().daily().get().visitor(), usual = entry.isUsualPerDay();
        String number = TradeScreen.number(entry.perDay()), shown = usual && font.width("(" + number + ")") <= NUMBER_WIDTH ? "(" + number + ")" : number;
        List<Component> hint = new ArrayList<>(List.of(text(visitor ? "editor.hint.per_visit" : "editor.hint.per_day")));
        if (usual) hint.add(text("editor.hint.per_day.automatic", entry.perDay()));
        hint.add(muted(text("editor.hint.per_day.reset")));
        hint.add(steps);
        return new Value(text(visitor ? "editor.per_visit" : "editor.per_day"), shown, true, false, by -> entry.setPerDay(entry.perDay() + by), typed -> {
            if (typed.isEmpty()) entry.setPerDay(0);
            else number(typed, entry::setPerDay);
        }, hint);
    }

    /** Money for each player and day. In brackets as long as it is the usual one. */
    private Value funds() {
        boolean usual = draft.isUsualFunds(pool);
        String number = TradeScreen.number(draft.funds(pool)), shown = usual && font.width("(" + number + ")") <= NUMBER_WIDTH ? "(" + number + ")" : number;
        Currency currency = Currency.current();
        Fraction money = Fraction.of(draft.funds(pool));
        List<Component> hint = new ArrayList<>(List.of(moneyText(draft.hasLevels() ? "editor.hint.funds" : "editor.hint.funds_visit")));
        if (usual) hint.add(text("editor.hint.funds.automatic", currency.hasPurse() ? Coins.text(currency, money) : draft.funds(pool)));
        if (currency.hasPurse()) hint.add(muted(typedCoins()));
        hint.add(muted(text("editor.hint.per_day.reset")));
        hint.add(muted(text("editor.hint.steps")));
        if (currency.hasPurse()) return Value.money(text("editor.funds"), money, true, false, by -> draft.setFunds(pool, draft.funds(pool) + by), typed -> {
            if (typed.isEmpty()) draft.setFunds(pool, null);
            else number(typed, units -> draft.setFunds(pool, (int) currency.inEmeralds(units).floor()));
        }, hint);
        return new Value(text("editor.funds"), shown, true, false, by -> draft.setFunds(pool, draft.funds(pool) + by), typed -> {
            if (typed.isEmpty()) draft.setFunds(pool, null);
            else number(typed, emeralds -> draft.setFunds(pool, emeralds));
        }, hint);
    }

    private Value pick(Side side, String name) {
        int[] now = pool.pick(side);
        String shown = now == null ? text("editor.all").getString() : now[0] == now[1] ? "" + now[0] : now[0] + "-" + now[1];
        return new Value(text(name), shown, true, false, by -> pool.stepPick(side, by), typed -> {
            if (typed.isEmpty()) pool.setPick(side, null);
            String[] parts = typed.split("-");
            if (parts.length == 1) number(parts[0], n -> pool.setPick(side, new int[] {n, n}));
            else if (parts.length == 2) number(parts[0], from -> number(parts[1], to -> pool.setPick(side, new int[] {Math.min(from, to), Math.max(from, to)})));
        }, List.of(text((side == Side.BOTH ? "editor.hint.draws" : "editor.hint.draws_one") + (draft.hasLevels() ? "" : "_group")), muted(text("editor.hint.steps"))));
    }

    /** How often a trader has this group at all. */
    private Value poolChance() {
        String percent = percent(pool.chance());
        return new Value(text("editor.chance"), percent + "%", true, false, by -> pool.setChance(pool.chance() + by), typed -> {
            String number = typed.replace(',', '.');
            if (number.matches("\\d{1,3}(\\.\\d{0,3})?")) pool.setChance(Double.parseDouble(number));
        }, List.of(text("editor.hint.group_chance", percent), muted(text("editor.hint.group_chance_use")), muted(text("editor.hint.steps"))));
    }

    /** "40" or "12.5" */
    private static String percent(double value) {
        return value == Math.rint(value) ? "" + (int) value : "" + value;
    }

    private static void number(String typed, IntConsumer use) {
        if (typed.matches("\\d{1,9}")) use.accept(Integer.parseInt(typed));
    }

    /** Emeralds need one of the two places for things to give. */
    private void price(Runnable change) {
        int before = selected.extras().size();
        if (before > 1 && selected.kind() == DraftEntry.Kind.ITEM) {
            refuse(text("editor.notice.two_extras"));
            return;
        }
        change.run();
    }

    private void step(int row, int by) {
        List<Value> values = values();
        if (row < values.size() && values.get(row).enabled()) values.get(row).step().accept(hasShiftDown() ? by * LARGE_STEP : by);
    }

    private boolean canRename() {
        return selected == null && !draft.hasLevels() && !isBusy();
    }

    private void openName() {
        closeNumber(true);
        numberRow = NAME_ROW;
        number = addRenderableWidget(new SearchBox(font, left + FIELD_X, top + nameY(), FIELD_WIDTH, STEP_SIZE, null));
        number.style = this::style;
        number.setMaxLength(DraftPool.MAX_NAME);
        number.setValue(pool.title().getString());
        number.moveCursorToEnd(false);
        number.setHighlightPos(0);
        setFocused(number);
    }

    private int nameY() {
        return TradeScreen.HEADING_Y + offsets.headings() - 2;
    }

    /** Every key is a letter of a name then, other mods do not get to see it. */
    public boolean isWriting() {
        return dialogs.isEmpty() && (open != null && open.isWriting() || number != null && numberRow == NAME_ROW || page != null && page.isWriting());
    }

    private void openNumber(int row) {
        closeNumber(true);
        Value value = values().get(row);
        if (!value.enabled()) return;
        numberRow = row;
        number = addRenderableWidget(new SearchBox(font, left + NUMBER_X, top + valueY(row), NUMBER_WIDTH, valueSize(), null));
        number.style = this::style;
        number.setMaxLength(values().get(row).coins().isEmpty() ? MAX_DIGITS : MAX_COIN_DIGITS);
        number.setFilter(typed -> typed.matches(selected == null ? "[\\d.,-]*" : "\\d*"));
        if (value.plain().matches("[\\d.-]+")) number.setValue(value.plain());
        number.moveCursorToEnd(false);
        number.setHighlightPos(0);
        setFocused(number);
    }

    private void closeNumber(boolean use) {
        if (number == null) return;
        SearchBox box = number;
        number = null;
        removeWidget(box);
        setFocused(null);
        if (numberRow == NAME_ROW) {
            if (use) pool.rename(box.getValue());
            return;
        }
        List<Value> values = values();
        if (use && numberRow < values.size() && !box.getValue().equals(values.get(numberRow).plain())) values.get(numberRow).typed().accept(box.getValue());
    }

    // ---------------------------------------------------------------- items

    @Override
    public List<ItemTarget> itemTargets() {
        List<ItemTarget> targets = new ArrayList<>();
        if (isBusy() || !dialogs.isEmpty() || number != null) return targets;
        for (EditorList.Row row : list.rows()) {
            if (!list.isVisible(row)) continue;
            DraftEntry entry = row.entry();
            if (entry == null) targets.add(target(OfferList.ROW_X, row.y() - list.scroll(), false, (stack, amount) -> create(row.buys(), stack, amount)));
            else if (entry.kind() == DraftEntry.Kind.ITEM || entry.kind() == DraftEntry.Kind.MYSTERY) targets.add(target(OfferList.ROW_X, row.y() - list.scroll(), true, (stack, amount) -> replace(entry, stack, amount)));
        }
        if (page != null) {
            targets.addAll(page.targets(left, top));
            return targets;
        }
        if (selected == null) return targets;
        DraftEntry entry = selected;
        if (entry.kind() == DraftEntry.Kind.ITEM || entry.kind() == DraftEntry.Kind.MYSTERY) targets.add(target(GOODS_X, ITEM_Y, true, (stack, amount) -> replace(entry, stack, amount)));
        if (entry.kind() == DraftEntry.Kind.MATCHING) targets.add(target(GOODS_X, ITEM_Y, true, (stack, amount) -> { openPage(); page.sample(stack); }));
        if (takesExtras(entry)) {
            for (int i = 0; i < entry.extraPlaces(); i++) {
                int place = i;
                targets.add(target(EXTRA_X + i * 18, ITEM_Y, i < entry.extras().size(), (stack, amount) -> extra(entry, place, stack, amount)));
            }
        }
        return targets;
    }

    private ItemTarget target(int x, int y, boolean filled, ItemTarget.Acceptor put) {
        return new ItemTarget(left + x, top + y, 18, 18, filled, put);
    }

    private void create(boolean buys, ItemStack stack, Amount amount) {
        if (DraftEntry.refusal(stack, buys) instanceof Component why) {
            refuse(why);
            return;
        }
        DraftEntry entry = pool.add(buys, ItemTarget.put(ItemStack.EMPTY, stack, amount));
        if (entry == null) {
            refuse(text("editor.notice.item"));
            return;
        }
        selected = entry;
        list.show(pool);
        list.reveal(entry);
        play(SoundEvents.UI_BUTTON_CLICK.value());
        // Nobody has a second item with exactly this damage or these affixes, so the player says what matters.
        if (!buys || stack.getComponentsPatch().isEmpty() && !FtbFilter.isFilter(stack)) return;
        openPage();
        if (FtbFilter.isFilter(stack)) page.sample(stack);
        else entry.setMatch(page.draft);
    }

    /** "What does it need?" for the selected entry. Every change counts at once. */
    private void openPage() {
        closeNumber(true);
        DraftEntry entry = selected;
        MatchDraft conditions = entry.match();
        pageEntry = entry;
        page = new ConditionPage(this, this::style, conditions, ClientEditing.templates(menu), (row, name) -> ClientEditing.name(menu, row, name), () -> { if (conditions.problem() == null || conditions.isUnfinished()) entry.setMatch(conditions); }, () -> page = null);
    }

    /** The goods themselves have a window of their own. If others are made of them there, this entry sells the new ones. */
    private void openMystery(DraftEntry entry) {
        closeNumber(true);
        play(SoundEvents.UI_BUTTON_CLICK.value());
        ClientMysteries.open(entry.mystery(), entry::setMystery);
    }

    /** All mystery goods there are, for a click on the plus without anything at the pointer. */
    private Dropdown.Choice mysteries() {
        return new Dropdown.Choice() {
            @Override
            public List<Dropdown.Option> options() {
                return ClientMysteries.all().stream().map(one -> new Dropdown.Option(one.item().goods(), one.item().name(), "", List.of(muted(Component.literal(one.item().goods()))), false)).toList();
            }

            @Override
            public boolean isOn(String id) {
                return false;
            }

            @Override
            public boolean hasPictures() {
                return true;
            }

            @Override
            public ItemStack picture(String id) {
                return ClientMysteries.picture(id);
            }

            @Override
            public void click(String id) {
                create(false, ClientMysteries.item(ClientMysteries.find(id)), Amount.ALL);
            }
        };
    }

    /** Somebody has given a value of a mod a name. */
    public void propertiesChanged() {
        if (page == null) return;
        page.closeOpen();
        page.draft.propertiesChanged();
        if (pageEntry.kind() == DraftEntry.Kind.MATCHING && (page.draft.problem() == null || page.draft.isUnfinished())) pageEntry.setMatch(page.draft);
    }

    private static boolean takesExtras(DraftEntry entry) {
        return entry.kind() == DraftEntry.Kind.ITEM || entry.kind() == DraftEntry.Kind.MYSTERY || entry.kind() == DraftEntry.Kind.TAG || entry.kind() == DraftEntry.Kind.MATCHING;
    }

    private void replace(DraftEntry entry, ItemStack stack, Amount amount) {
        if (DraftEntry.refusal(stack, entry.buys()) instanceof Component why) {
            refuse(why);
            return;
        }
        if (entry.setItem(ItemTarget.put(entry.stack(), stack, amount))) play(SoundEvents.UI_BUTTON_CLICK.value());
        else refuse(text("editor.notice.item"));
        selected = entry;
    }

    private void extra(DraftEntry entry, int place, ItemStack stack, Amount amount) {
        if (Mystery.isMystery(stack)) {
            refuse(text("editor.notice.mystery_buys"));
            return;
        }
        if (entry.price() != null && entry.price() > DraftEntry.MAX_PRICE) {
            refuse(moneyText("editor.notice.high_price", Currency.current().hasPurse() ? Coins.text(Currency.current(), Fraction.of(DraftEntry.MAX_PRICE)) : DraftEntry.MAX_PRICE));
            return;
        }
        List<ItemStack> extras = new ArrayList<>(entry.extras());
        ItemStack now = ItemTarget.put(place < extras.size() ? extras.get(place) : ItemStack.EMPTY, stack, amount);
        if (place < extras.size()) extras.set(place, now);
        else extras.add(now);
        if (entry.setExtras(extras)) play(SoundEvents.UI_BUTTON_CLICK.value());
        else refuse(text("editor.notice.item"));
    }

    /** With an empty hand: takes something extra out again, or changes its number. */
    private void changeExtra(int place, int by) {
        List<ItemStack> extras = new ArrayList<>(selected.extras());
        if (by == 0) extras.remove(place);
        else extras.set(place, extras.get(place).copyWithCount(Math.clamp(extras.get(place).getCount() + by, 1, extras.get(place).getMaxStackSize())));
        selected.setExtras(extras);
    }

    private void refuse(Component why) {
        showNotice(why);
        play(SoundEvents.VILLAGER_NO);
    }

    /** What the inventory shows in this slot: without what is at the pointer. */
    private ItemStack inventory(int slot) {
        ItemStack stack = minecraft.player.getInventory().getItem(slot);
        if (slot != heldFrom || held.isEmpty() || !ItemStack.isSameItemSameComponents(stack, held)) return stack;
        return stack.getCount() <= held.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - held.getCount());
    }

    private void take(int slot, boolean half) {
        ItemStack stack = minecraft.player.getInventory().getItem(slot);
        putBack();
        if (stack.isEmpty()) return;
        held = stack.copyWithCount(half ? Math.ceilDiv(stack.getCount(), 2) : stack.getCount());
        heldFrom = slot;
    }

    private void putBack() {
        held = ItemStack.EMPTY;
        heldFrom = -1;
        heldFromList = false;
    }

    @Override
    public boolean isHolding() {
        return !held.isEmpty();
    }

    @Override
    public void hold(ItemStack stack, double mouseX, double mouseY, int button) {
        if (isBusy() || !dialogs.isEmpty()) return;
        closeNumber(true);
        if (page != null) page.closeOpen();
        open = null;
        putBack();
        if (stack.isEmpty()) return;
        held = stack.copy();
        heldFromList = true;
        pressedSlot = IN_LIST;
        pressedButton = button;
        pressedX = mouseX;
        pressedY = mouseY;
    }

    private void drop(ItemTarget target, boolean one) {
        target.acceptor().put(held.copy(), one ? Amount.ONE : heldFromList ? Amount.LISTED : Amount.ALL);
        if (one) held.shrink(1);
        if (!one || held.isEmpty()) putBack();
    }

    /** The slot of the inventory at this place of the window, -1 if there is none. */
    private int slotAt(double x, double y) {
        if (showsHotbar() && inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS * 18, 18)) return (int) (x - TradeScreen.INVENTORY_X) / 18;
        if (!inside(x, y, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS * 18, ROWS * 18)) return -1;
        int slot = (int) (x - TradeScreen.INVENTORY_X) / 18 + (int) (y - TradeScreen.INVENTORY_Y) / 18 * COLUMNS;
        return !hotbar ? slot + HOTBAR : slot < HOTBAR ? slot : -1;
    }

    private static int slotX(int slot) {
        return TradeScreen.INVENTORY_X + slot % COLUMNS * 18;
    }

    private int slotY(int slot) {
        return slot < HOTBAR ? showsHotbar() ? TradeScreen.HOTBAR_Y : TradeScreen.INVENTORY_Y : TradeScreen.INVENTORY_Y + (slot / COLUMNS - 1) * 18;
    }

    @Nullable
    private ItemTarget targetAt(double mouseX, double mouseY) {
        return itemTargets().stream().filter(target -> target.contains(mouseX, mouseY)).findFirst().orElse(null);
    }

    // ---------------------------------------------------------------- saving and leaving

    private void ask(Component text, Choice... choices) {
        dialogs.add(new EditorDialog(text, choices));
        if (minecraft != null) dialogs.getFirst().layout(font, width, height, this::style);
    }

    private void closeDialog() {
        dialogs.poll();
        if (!dialogs.isEmpty()) dialogs.getFirst().layout(font, width, height, this::style);
    }

    private Choice goOn(String label) {
        return new Choice(text(label), () -> { closeDialog(); leaveWhenDone = false; confirmed = false; });
    }

    private void delete() {
        if (selected == null) {
            if (!pool.hasGoods()) deletePool();
            else ask(text("editor.ask.delete_pool", pool.title(), pool.entries(false).size() + pool.entries(true).size()), new Choice(text("editor.delete"), () -> { closeDialog(); deletePool(); }), goOn("editor.cancel"));
            return;
        }
        List<DraftEntry> entries = pool.entries(selected.buys());
        int index = entries.indexOf(selected);
        pool.remove(selected);
        selected = entries.isEmpty() ? first() : entries.get(Math.min(index, entries.size() - 1));
    }

    private void deletePool() {
        int index = poolIndex();
        draft.delete(pool);
        choose(draft.pools().get(Math.min(index, draft.pools().size() - 1)));
    }

    private void save() {
        if (isBusy() || !canSave()) return;
        asked = Asked.SAVE;
        if (!ClientEditing.save(menu, draft, confirmed)) {
            asked = Asked.NOTHING;
            leaveWhenDone = confirmed = false;
            refuse(text("editor.answer.too_large"));
        }
    }

    private void restore() {
        asked = Asked.RESTORE;
        ClientEditing.restore(menu, draft.base());
    }

    private void askRestore() {
        EditorFile file = draft.file();
        boolean hasFile = !file.source().isEmpty() && !file.dataPack();
        ask(text(hasFile ? "editor.ask.restore" : "editor.ask.restore_draft", draft.trader()), new Choice(text("editor.restore.yes"), () -> {
            closeDialog();
            if (hasFile) restore();
            else reload(file);
        }), goOn("editor.cancel"));
    }

    /** Back to the trade window, with a question if something would be lost. */
    private void leave() {
        closeNumber(true);
        if (!draft.isChanged()) {
            close();
            return;
        }
        Choice discard = new Choice(text("editor.discard"), this::close), stay = goOn("editor.stay");
        if (!canSave()) ask(text("editor.ask.unfinished", problem()), discard, stay);
        else ask(text("editor.ask.unsaved"), new Choice(text("editor.save"), () -> { closeDialog(); leaveWhenDone = true; save(); }), discard, stay);
    }

    private void close() {
        leaving = true;
        minecraft.setScreen(parent);
    }

    /** Escape, the inventory key and other mods. The menu stays open, the trade window is back. */
    @Override
    public void onClose() {
        if (dialogs.isEmpty()) leave();
    }

    /** Also if the merchant is gone, the player is hurt or the connection breaks. */
    @Override
    public void removed() {
        super.removed();
        if (leaving) return;
        closeNumber(true);
        if (draft.isChanged()) ClientEditing.keep(draft);
    }

    @Override
    public boolean isBehind() {
        return !leaving && minecraft != null && minecraft.screen != this && minecraft.player != null && minecraft.player.containerMenu == menu;
    }

    /** The answer waits until this window is in front again. */
    public void receiveLater(Result result) {
        missed = result;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (missed == null) return;
        Result result = missed;
        missed = null;
        receive(result);
    }

    /** What keeps the draft from being saved. */
    private Component problem() {
        Draft.Unfinished unfinished = draft.unfinished();
        return unfinished != null ? unfinished.entry().missing() : text("editor.missing.everything");
    }

    public void receive(Result result) {
        Asked before = asked;
        asked = Asked.NOTHING;
        switch (result.kind()) {
            case OPENED -> result.file().ifPresent(this::reload);
            case SAVED, RESTORED -> {
                confirmed = false;
                result.file().ifPresent(this::reload);
                play(SoundEvents.VILLAGER_YES);
                Runnable next = leaveWhenDone ? this::close : this::closeDialog;
                Component done = text(result.kind() == Kind.SAVED ? "editor.answer.saved" : "editor.answer.restored");
                Component more = result.message().<Component>map(message -> done.copy().append(" ").append(message)).orElse(done);
                if (result.rollNeeded() || result.others().isPresent()) askRoll(more, result, next);
                else if (result.message().isPresent()) ask(more, new Choice(text("editor.ok"), next));
                else {
                    (leaveWhenDone ? parent : this).showNotice(done, ChatFormatting.GREEN);
                    if (leaveWhenDone) close();
                }
                leaveWhenDone = false;
            }
            case ROLLED -> {
                showNotice(result.message().orElse(text("editor.answer.rolled")), ChatFormatting.GREEN);
                play(SoundEvents.VILLAGER_YES);
            }
            case CHANGED -> result.file().ifPresent(file -> ask(text("editor.ask.changed"),
                new Choice(text(before == Asked.RESTORE ? "editor.restore.yes" : "editor.overwrite"), () -> {
                    closeDialog();
                    draft.replaces(file.base());
                    if (before == Asked.RESTORE) restore();
                    else save();
                }),
                new Choice(text("editor.reload"), () -> { closeDialog(); leaveWhenDone = confirmed = false; reload(file); }), goOn("editor.stay")));
            case BROKEN -> ask(text("editor.ask.replace_broken"), new Choice(text("editor.overwrite"), () -> { closeDialog(); confirmed = true; save(); }), goOn("editor.stay"));
            case REFUSED -> {
                play(SoundEvents.VILLAGER_NO);
                leaveWhenDone = confirmed = false;
                ask(result.message().orElse(Component.empty()), new Choice(text("editor.ok"), this::closeDialog));
            }
        }
    }

    /** Who gets new offers for what has changed? */
    private void askRoll(Component done, Result result, Runnable next) {
        List<Choice> choices = new ArrayList<>();
        if (result.rollNeeded()) choices.add(new Choice(text("editor.roll.this", draft.trader()), () -> { ClientEditing.rollChanged(menu, false); next.run(); }));
        if (result.others().isPresent()) choices.add(new Choice(everybody("editor.roll.all"), () -> {
            closeDialog();
            askEverybody(done, result, next);
        }));
        choices.add(new Choice(text("editor.later"), next));
        ask(done.copy().append(" ").append(text(!result.rollNeeded() ? "editor.ask.roll_others" : menu.getTraderXp() > 0 ? "editor.ask.roll_experienced" : "editor.ask.roll")), choices.toArray(Choice[]::new));
    }

    /** Players roll a long time for a certain book, so nobody does this by accident. */
    private void askEverybody(Component done, Result result, Runnable next) {
        List<String> pools = result.others().orElseThrow();
        String all = String.join(", ", pools);
        Component where = !draft.hasLevels() ? null : pools.size() == 1 ? text("editor.roll.level", all) : text("editor.roll.levels", all);
        Component what = pools.isEmpty() ? everybody("editor.roll.lose_old") : where == null ? everybody("editor.roll.lose") : everybody("editor.roll.lose_levels", where);
        ask(text("editor.roll.sure").withStyle(ChatFormatting.BOLD).append(Component.literal("\n").append(what).withStyle(style -> style.withBold(false))), new Choice(text("editor.roll.yes"), () -> { ClientEditing.rollChanged(menu, true); next.run(); }, true), new Choice(text("editor.cancel"), () -> {
            closeDialog();
            askRoll(done, result, next);
        }));
    }

    /** With the plural of a profession if there is a text for it. */
    private Component everybody(String key, Object... more) {
        String plural = "tradescope.plural." + draft.file().trader().toLanguageKey();
        List<Object> values = new ArrayList<>(List.of(I18n.exists(plural) ? Component.translatable(plural) : draft.trader()));
        values.addAll(List.of(more));
        return text(I18n.exists(plural) ? key : key + ".kind", values.toArray());
    }

    // ---------------------------------------------------------------- mouse and keys

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!dialogs.isEmpty()) {
            dialogs.getFirst().click(mouseX, mouseY, button);
            return true;
        }
        update();
        if (open != null) {
            Dropdown before = open;
            boolean stays = before.click(mouseX - left, mouseY - top, hasShiftDown());
            if (!stays && open == before) open = null;
            if (stays || before.contains(mouseX - left, mouseY - top)) return true;
        }
        if (page != null && !isBusy() && page.covers((int) Math.floor(mouseX) - left, (int) Math.floor(mouseY) - top) && held.isEmpty()) { // also if there is a button under the list
            page.click(mouseX - left, mouseY - top, button);
            return true;
        }
        if (number != null) {
            if (number.isMouseOver(mouseX, mouseY)) return super.mouseClicked(mouseX, mouseY, button);
            closeNumber(true);
            update();
        }
        double x = mouseX - left, y = mouseY - top;
        boolean overButton = children().stream().anyMatch(child -> child.isMouseOver(mouseX, mouseY));
        if (button == 0 && page == null && !isBusy() && inside(x, y, RIGHT_X, SAVE_Y, RIGHT_WIDTH, BUTTON_HEIGHT) && draft.unfinished() != null) jump(draft.unfinished()); // it is grey then
        else if (!isBusy() && !overButton && (button == 0 || button == 1)) clickPlace(x, y, mouseX, mouseY, button);
        else if (overButton) super.mouseClicked(mouseX, mouseY, button);
        if (number == null) setFocused(null); // or Enter would press the button again
        return true;
    }

    private void jump(Draft.Unfinished unfinished) {
        choose(unfinished.pool());
        selected = unfinished.entry();
        list.reveal(selected);
        if (selected.kind() == DraftEntry.Kind.MATCHING && selected.wanted() == null) openPage();
        play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    /** A click on anything that is no button. */
    private void clickPlace(double x, double y, double mouseX, double mouseY, int button) {
        if (page != null && held.isEmpty() && page.click(x, y, button)) return;
        if (button == 0 && list.maxScroll() > 0 && inside(x, y, TradeScreen.SCROLLER_X, TradeScreen.SCROLLER_Y, TradeScreen.SCROLLER_WIDTH, scrollTrack())) {
            scrolling = true;
            dragScroller(y);
            return;
        }
        int tab = tabAt(x, y);
        if (tab >= 0) {
            hotbar = tab == 1;
            return;
        }
        int slot = slotAt(x, y);
        if (!held.isEmpty()) {
            ItemTarget target = targetAt(mouseX, mouseY);
            if (target != null) drop(target, button == 1);
            else if (slot >= 0 && slot != heldFrom) take(slot, button == 1);
            else putBack();
            return;
        }
        if (slot >= 0) {
            if (hasShiftDown()) {
                ItemStack stack = minecraft.player.getInventory().getItem(slot);
                if (stack.isEmpty()) return;
                if (page != null) page.sample(stack);
                else create(false, stack, button == 1 ? Amount.ONE : Amount.ALL);
                return;
            }
            take(slot, button == 1);
            pressedSlot = slot;
            pressedButton = button;
            return;
        }
        var row = list.rowAt(x, y);
        if (row.isPresent()) {
            if (row.get().entry() != null) {
                selected = row.get().entry();
                if (EditorList.isOnPencil(row.get(), x)) openMystery(selected);
                else play(SoundEvents.UI_BUTTON_CLICK.value());
            } else if (!row.get().buys() && button == 0 && !ClientMysteries.all().isEmpty()) open = new Dropdown(mysteries(), this::style, OfferList.ROW_X, row.get().y() - list.scroll() + 6, 184, 184);
            return;
        }
        int extra = extraAt(x, y);
        if (button == 0 && canRename() && inside(x, y, FIELD_X, nameY(), FIELD_WIDTH, STEP_SIZE)) openName();
        else if (extra >= 0) changeExtra(extra, 0);
        else if (button == 0 && valueAt(x, y) >= 0 && x >= NUMBER_X) openNumber(valueAt(x, y));
    }

    /** Number of the filled place for something extra, -1 if the mouse is on none. */
    private int extraAt(double x, double y) {
        if (selected == null || page != null || !takesExtras(selected)) return -1;
        for (int i = 0; i < selected.extras().size(); i++) if (inside(x, y, EXTRA_X + i * 18, ITEM_Y, 18, 18)) return i;
        return -1;
    }

    private int valueAt(double x, double y) {
        if (page != null) return -1;
        for (int i = 0; i < values().size(); i++) if (inside(x, y, VALUES_X, valueY(i), PLUS_X + STEP_SIZE - VALUES_X, valueSize())) return i;
        return -1;
    }

    /** 0 for the inventory, 1 for the hotbar, -1 for none of the two words. */
    private int tabAt(double x, double y) {
        if (showsHotbar() || !inside(x, y, TradeScreen.INVENTORY_X, tabsY() - 1, COLUMNS * 18, 9)) return -1;
        int first = font.width(text("editor.inventory")), second = tabX();
        return x < TradeScreen.INVENTORY_X + 1 + first ? 0 : x >= second && x < second + font.width(text("editor.hotbar")) ? 1 : -1;
    }

    private int tabX() {
        return TradeScreen.INVENTORY_X + 1 + font.width(text("editor.inventory")) + 10;
    }

    private int tabsY() {
        return TradeScreen.INVENTORY_Y - 9 + offsets.headings();
    }

    private void dragScroller(double y) {
        double share = (y - TradeScreen.SCROLLER_Y - TradeScreen.SCROLLER_HEIGHT / 2.0) / (scrollTrack() - TradeScreen.SCROLLER_HEIGHT);
        list.scrollTo((int) Math.round(share * list.maxScroll()));
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (open != null) open.drag(mouseY - top);
        else if (scrolling) dragScroller(mouseY - top);
        else if (page != null) page.drag(mouseY - top);
        else if (number != null) number.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        return true;
    }

    /** Letting go somewhere else than in the slot where the click started: the item was dragged there. */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        scrolling = false;
        if (open != null) open.release();
        if (page != null) page.release();
        int from = pressedSlot;
        pressedSlot = NOWHERE;
        if (from == NOWHERE || button != pressedButton || held.isEmpty() || !dialogs.isEmpty()) return true;
        if (from == IN_LIST ? Math.hypot(mouseX - pressedX, mouseY - pressedY) < CLICK_DISTANCE : slotAt(mouseX - left, mouseY - top) == from) return true; // a click: it stays in the hand
        ItemTarget target = targetAt(mouseX, mouseY);
        if (target != null) drop(target, false);
        putBack();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!dialogs.isEmpty() || isBusy() || scrollY == 0) return true;
        if (open != null) {
            open.wheel(mouseX - left, mouseY - top, scrollY > 0 ? 1 : -1, hasShiftDown());
            return true;
        }
        double x = mouseX - left, y = mouseY - top;
        int by = (scrollY > 0 ? 1 : -1) * (hasShiftDown() ? LARGE_STEP : 1);
        if (page != null && page.wheel(x, y, scrollY > 0 ? 1 : -1)) return true;
        if (inside(x, y, 0, 0, TradeScreen.SCROLLER_X + TradeScreen.SCROLLER_WIDTH + 1, windowHeight())) list.scrollBy(scrollY);
        else if (extraAt(x, y) >= 0) changeExtra(extraAt(x, y), by);
        else if (valueAt(x, y) >= 0 && number == null && values().get(valueAt(x, y)).enabled()) values().get(valueAt(x, y)).step().accept(by);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!dialogs.isEmpty()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) dialogs.getFirst().dismiss();
            else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) dialogs.getFirst().confirm();
            return true;
        }
        if (open != null) {
            Dropdown before = open;
            if ((keyCode == GLFW.GLFW_KEY_ESCAPE || !before.key(keyCode, scanCode, modifiers)) && open == before) open = null;
            return true;
        }
        if (number != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) closeNumber(false);
            else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_TAB) closeNumber(true);
            else number.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && !held.isEmpty()) {
            putBack();
            return true;
        }
        if (page != null) {
            if (page.key(keyCode, scanCode, modifiers)) return true;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                page = null;
                return true;
            }
        }
        for (int i = 0; i < HOTBAR && !isBusy(); i++) {
            if (!minecraft.options.keyHotbarSlots[i].matches(keyCode, scanCode)) continue;
            take(i, false);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_TAB || keyCode >= GLFW.GLFW_KEY_RIGHT && keyCode <= GLFW.GLFW_KEY_UP) return true; // no button has the focus here
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char letter, int modifiers) {
        if (dialogs.isEmpty() && open != null) {
            open.type(letter, modifiers);
            return true;
        }
        return dialogs.isEmpty() && page != null && page.type(letter, modifiers) || super.charTyped(letter, modifiers);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        followStyle();
        update();
        boolean covered = !dialogs.isEmpty();
        int x = covered ? HIDDEN : mouseX, y = covered ? HIDDEN : mouseY;
        boolean below = isBelow(x - left, y - top); // an open list: nothing under it may light up
        super.render(graphics, below ? HIDDEN : x, below ? HIDDEN : y, partialTick);
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        if (page != null) page.drawOpen(graphics, x - left, y - top);
        if (open != null) open.draw(graphics, x - left, y - top, left, top);
        graphics.pose().popPose();
        notice(graphics);
        if (covered) dialogs.getFirst().render(graphics, font, style(), mouseX, mouseY, partialTick);
        else if (ItemLists.isDragging()) displaySlot = null; // no text over what is on its way
        else if (held.isEmpty()) tooltip(graphics, mouseX, mouseY);
        else {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 370); // in front of everything, like the item at the pointer in the game
            graphics.renderItem(held, mouseX - 8, mouseY - 8);
            graphics.renderItemDecorations(font, held, mouseX - 8, mouseY - 8);
            graphics.pose().popPose();
        }
    }

    private boolean isBelow(int x, int y) {
        return page != null && page.covers(x, y) || open != null && open.contains(x, y);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        Style style = style();
        shortened.clear();
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        ResourceLocation usual = showsHotbar() ? style.background().editorHotbar() : style.background().editor(), conditions = showsHotbar() ? style.background().matchHotbar() : style.background().match();
        background(graphics, style, page != null && conditions != null ? conditions : usual, windowHeight(), style.background().linear());
        if (page != null && conditions == null) graphics.blitSprite(style.sprite(StyleSprite.PANEL), ConditionPage.X, ConditionPage.Y - 1, ConditionPage.WIDTH, ConditionPage.HEIGHT + 1);
        int headings = TradeScreen.HEADING_Y + offsets.headings(), x = mouseX - left, y = mouseY - top;
        label(graphics, style, draft.hasLevels() || pool.name().isEmpty() ? text("editor.title", draft.trader()) : text("editor.title_group", draft.trader(), pool.title()), 8, 8, Math.min(parent.editX(), parent.editorRerollX()) - 12);
        label(graphics, style, text(draft.hasLevels() ? "editor.levels" : "editor.groups"), 8, headings, LEVELS_X - 10);
        list.draw(this, graphics, style, pool, selected, list.rowAt(x, y).orElse(null), x);
        if (page != null) {
            label(graphics, style, text("editor.match.title"), FIELD_X + 1, headings, ConditionPage.headingWidth());
            page.draw(graphics, x, y);
        } else {
            if (selected != null) entry(graphics, style, headings, x, y);
            else pool(graphics, style, headings);
            values(graphics, style);
            label(graphics, style, text("editor.for_all"), RIGHT_X + 1, headings, RIGHT_WIDTH);
            traderName(graphics, style);
        }
        inventory(graphics, style, x, y);
        if (showsHotbar()) waiting(graphics, style); // otherwise the two words for the pages are there
        graphics.pose().popPose();
    }

    /** In two lines if one is too short. */
    private void traderName(GuiGraphics graphics, Style style) {
        String name = draft.trader().getString();
        int space = name.indexOf(' ');
        List<String> lines = font.width(name) > RIGHT_WIDTH - 4 && space > 0 ? List.of(name.substring(0, space), name.substring(space + 1)) : List.of(name);
        for (int i = 0; i < lines.size(); i++) {
            int y = NAME_Y + i * 9 - (lines.size() - 1) * 4;
            String line = fit(Component.literal(lines.get(i)), RIGHT_X + 2, y, RIGHT_WIDTH - 4);
            graphics.drawString(font, line, RIGHT_X + (RIGHT_WIDTH - font.width(line) + 1) / 2, y, style.color(StyleColor.FIELD_TEXT));
        }
    }

    private void slot(GuiGraphics graphics, Style style, ItemStack stack, int slotX, int slotY, int x, int y) {
        slots(graphics, style, StyleSprite.SLOT_LIST, slotX, slotY, 1, 1);
        if (!stack.isEmpty()) item(graphics, stack, stack.getCount(), null, slotX + 1, slotY + 1);
        if (inside(x, y, slotX, slotY, 18, 18)) highlight(graphics, slotX + 1, slotY + 1);
    }

    /** The middle: one entry. */
    private void entry(GuiGraphics graphics, Style style, int headings, int x, int y) {
        label(graphics, style, text(selected.buys() ? "screen.wants" : "editor.goods"), FIELD_X + 1, headings, EXTRA_X - FIELD_X - 4);
        if (selected.icon() == null) slot(graphics, style, EditorList.shown(selected), GOODS_X, ITEM_Y, x, y);
        else {
            slot(graphics, style, ItemStack.EMPTY, GOODS_X, ITEM_Y, x, y);
            icon(graphics, selected.icon(), selected.count(), GOODS_X + 1, ITEM_Y + 1);
        }
        if (selected.isLocked()) lock(graphics, style, GOODS_X + 1, ITEM_Y + 1);
        if (selected.kind() == DraftEntry.Kind.BROKEN) {
            List<FormattedCharSequence> lines = font.split(selected.problem() == null ? text("editor.entry") : selected.problem(), FIELD_WIDTH - 8);
            for (int i = 0; i < Math.min(6, lines.size()); i++) graphics.drawString(font, lines.get(i), VALUES_X, VALUES_Y[0] + i * 10, style.color(StyleColor.FIELD_PROBLEM));
            return;
        }
        if (selected.kind() == DraftEntry.Kind.TAG || selected.kind() == DraftEntry.Kind.ORIGINAL) tiny(graphics, style, selected.kind() == DraftEntry.Kind.TAG ? "editor.tiny.tag" : "editor.tiny.random", GOODS_X + 20, ITEM_Y + 7, StyleColor.FIELD_TEXT);
        label(graphics, style, text("editor.extra"), EXTRA_X, headings, FIELD_X + FIELD_WIDTH - EXTRA_X);
        if (selected.kind() != DraftEntry.Kind.ORIGINAL || !selected.extras().isEmpty()) {
            List<ItemStack> extras = selected.extras();
            for (int i = 0; i < Math.max(selected.extraPlaces(), extras.size()); i++) slot(graphics, style, i < extras.size() ? extras.get(i) : ItemStack.EMPTY, EXTRA_X + i * 18, ITEM_Y, x, y);
        }
        graphics.drawString(font, text("editor.chance"), VALUES_X, chanceY() + 2, style.color(StyleColor.FIELD_TEXT));
        boolean swap = selected.price() != null && selected.price() == 0;
        if (selected.canMatch() || selected.kind() == DraftEntry.Kind.MYSTERY) return; // the way to the conditions is there, and the row says what is missing
        if (selected.missing() != null) tiny(graphics, style, swap ? "editor.tiny.no_extra" : "editor.tiny.no_price", VALUES_X, STATUS_Y, StyleColor.FIELD_PROBLEM);
        else if (swap) tiny(graphics, style, Currency.current().hasPurse() ? "editor.tiny.swap.coins" : "editor.tiny.swap", VALUES_X, STATUS_Y, StyleColor.FIELD_PAYOUT);
        else if (isForSome(selected)) tiny(graphics, style, "editor.tiny.types", VALUES_X, STATUS_Y, StyleColor.FIELD_TEXT);
    }

    private static boolean isForSome(DraftEntry entry) {
        return !entry.kinds().only().isEmpty() || !entry.kinds().except().isEmpty();
    }

    /** "Desert, Taiga" */
    private static Component types(Set<ResourceLocation> types) {
        return Component.literal(types.stream().map(type -> Component.translatableWithFallback("tradescope.villager_type." + type.toLanguageKey(), StringUtils.capitalize(type.getPath().replace('_', ' '))).getString()).sorted().collect(Collectors.joining(", ")));
    }

    /** Who offers it, if not everybody does. */
    private static List<Component> types(DraftEntry entry) {
        List<Component> lines = new ArrayList<>();
        if (!entry.kinds().only().isEmpty()) lines.add(text("editor.hint.types", types(entry.kinds().only())));
        if (!entry.kinds().except().isEmpty()) lines.add(text("editor.hint.except_types", types(entry.kinds().except())));
        return lines;
    }

    /** The middle: the page of a level. */
    private void pool(GuiGraphics graphics, Style style, int headings) {
        if (number == null || numberRow != NAME_ROW) label(graphics, style, pool.title(), FIELD_X + 1, headings, FIELD_WIDTH - 2);
        boolean taken = hasMore() && moreY() == NOTE_Y;
        if (taken) tiny(graphics, style, more(), VALUES_X, NOTE_Y, StyleColor.FIELD_TEXT);
        else if (draft.addsOnly()) tiny(graphics, style, "editor.tiny.adds", VALUES_X, NOTE_Y, StyleColor.FIELD_TEXT);
        else if (!draft.hasLevels() && !pool.hasGoods()) tiny(graphics, style, "editor.tiny.empty_pool", VALUES_X, NOTE_Y, StyleColor.FIELD_TEXT);
        else if (!pool.isInFile() && !pool.isChanged()) tiny(graphics, style, "editor.tiny.normal", VALUES_X, NOTE_Y, StyleColor.FIELD_TEXT);
        if (hasMore() && !taken) tiny(graphics, style, more(), VALUES_X, moreY(), StyleColor.FIELD_TEXT);
        if (values().size() < VALUES_Y.length && (!hasMore() || moreY() + 8 < WHOLE_Y)) graphics.drawString(font, fit(text("editor.whole_trader"), VALUES_X, WHOLE_Y, WIDE_WIDTH), VALUES_X, WHOLE_Y, style.color(StyleColor.FIELD_TEXT)); // the button explains itself as well
    }

    /** What a level has besides its two lists. The editor only shows it. */
    private Component more() {
        int groups = pool.groups().size();
        Component most = text("editor.tiny.most", pool.most());
        if (groups == 0) return most;
        Component more = text(groups == 1 ? "editor.tiny.group" : "editor.tiny.groups", groups);
        return pool.most() == 0 ? more : more.copy().append(" - ").append(most);
    }

    private boolean hasMore() {
        return pool.most() > 0 || !pool.groups().isEmpty();
    }

    /** Below the last number, or above the first one if there is no room. */
    private int moreY() {
        int below = valueY(values().size() - 1) + valueSize() + (isTight() ? 3 : 4);
        return below + 7 > RESTORE_Y ? NOTE_Y : below;
    }

    /** Small capital letters. Their own dark ground makes them readable on every style. */
    private static void tiny(GuiGraphics graphics, Style style, String key, int x, int y, StyleColor color) {
        tiny(graphics, style, text(key, ""), x, y, color);
    }

    private static void tiny(GuiGraphics graphics, Style style, Component what, int x, int y, StyleColor color) {
        String text = what.getString().trim();
        if (!TinyFont.canWrite(text)) return;
        graphics.fill(x - 1, y - 1, x + TinyFont.width(text) + 1, y + 6, TINY_GROUND);
        TinyFont.draw(graphics, text, x, y, style.color(color));
    }

    private void values(GuiGraphics graphics, Style style) {
        List<Value> values = values();
        for (int i = 0; i < values.size(); i++) {
            Value value = values.get(i);
            graphics.drawString(font, fit(value.name(), VALUES_X, textY(i), MINUS_X - VALUES_X - 2), VALUES_X, textY(i), style.color(StyleColor.FIELD_TEXT));
            if (number != null && numberRow == i) continue;
            int color = style.color(value.problem() ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_TEXT);
            if (!value.coins().isEmpty()) coins(graphics, value.coins(), textY(i), color);
            else if (font.width(value.shown()) <= NUMBER_WIDTH) graphics.drawString(font, value.shown(), NUMBER_MIDDLE - font.width(value.shown()) / 2, textY(i), color);
            else if (TinyFont.canWrite(value.shown())) TinyFont.draw(graphics, value.shown(), NUMBER_MIDDLE - TinyFont.width(value.shown()) / 2, textY(i) + 1, color);
        }
    }

    /** Small, or as much of it as there is room for: the hint has all of it. */
    private static void coins(GuiGraphics graphics, List<Money.Part> parts, int y, int color) {
        while (parts.size() > 1 && Money.tinyWidth(parts) > NUMBER_WIDTH) parts = parts.subList(0, parts.size() - 1);
        Money.tiny(graphics, parts, NUMBER_MIDDLE - Money.tinyWidth(parts) / 2, y + 1, color);
    }

    private void inventory(GuiGraphics graphics, Style style, int x, int y) {
        boolean both = showsHotbar();
        if (both) label(graphics, style, text("editor.inventory"), TradeScreen.INVENTORY_X + 1, tabsY(), 160);
        boolean shows = page != null && page.draft.wanted() != null;
        if (shows) {
            int fitting = page.fitting(minecraft.player.getInventory().items);
            String text = fitting == 1 ? text("editor.match.fit_one").getString() : text("editor.match.fit", fitting).getString();
            graphics.drawString(font, text, TradeScreen.INVENTORY_X + COLUMNS * 18 - font.width(text), tabsY(), style.color(fitting == 0 ? StyleColor.PRICE_WORSE : StyleColor.PRICE_BETTER), style.textShadow());
        }
        for (int tab = 0; tab < 2 && !both; tab++) {
            boolean shown = hotbar == (tab == 1);
            graphics.drawString(font, text(tab == 0 ? "editor.inventory" : "editor.hotbar"), tab == 0 ? TradeScreen.INVENTORY_X + 1 : tabX(), tabsY(),
                style.color(shown || tabAt(x, y) == tab ? StyleColor.TEXT : StyleColor.PRICE_OLD), style.textShadow());
        }
        slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.INVENTORY_Y, COLUMNS, hotbar ? 1 : ROWS);
        if (both) slots(graphics, style, StyleSprite.SLOT, TradeScreen.INVENTORY_X, TradeScreen.HOTBAR_Y, COLUMNS, 1);
        for (int slot = both || hotbar ? 0 : HOTBAR; slot < (hotbar ? HOTBAR : HOTBAR + COLUMNS * ROWS); slot++) {
            ItemStack stack = inventory(slot);
            int slotX = slotX(slot), slotY = slotY(slot);
            if (!stack.isEmpty()) item(graphics, stack, stack.getCount(), null, slotX + 1, slotY + 1);
            if (shows && !stack.isEmpty()) {
                if (page.fits(slot)) frame(graphics, style, slotX + 1, slotY + 1);
                else dim(graphics, style, slotX + 1, slotY + 1);
            }
            if (inside(x, y, slotX, slotY, 18, 18)) highlight(graphics, slotX + 1, slotY + 1);
        }
    }

    /** In front of the buttons: unsaved levels, and the places the item at the pointer fits into. */
    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        Style style = style();
        for (int i = 0; i < BUTTONS; i++) {
            StyledButton button = levels[i];
            if (placeOf(i) >= 0 && !isPlus(i) && draft.isChanged(draft.pools().get(placeOf(i)))) EditorList.dot(graphics, style, button.getX() - leftPos + button.getWidth() - 3, button.getY() - topPos - 1);
        }
        if (held.isEmpty() && !ItemLists.isDragging()) return;
        graphics.pose().pushPose();
        graphics.pose().translate(-leftPos, -topPos, 300);
        ItemTarget.glow(graphics, itemTargets(), mouseX, mouseY);
        graphics.pose().popPose();
    }

    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.x != HIDDEN) super.renderSlot(graphics, slot); // another mod draws one of its own
    }

    // ---------------------------------------------------------------- tooltips

    /** Every item in the window: none of them is in a real slot. */
    @Override
    public Optional<ShownItem> shownItemAt(double mouseX, double mouseY) {
        return dialogs.isEmpty() && !scrolling ? Optional.ofNullable(itemAt((int) Math.floor(mouseX) - left, (int) Math.floor(mouseY) - top)) : Optional.empty();
    }

    /** An item that lies in some place of the window, null if the mouse is on none. */
    @Nullable
    private ShownItem itemAt(int x, int y) {
        if (isBelow(x, y)) return null;
        int slot = slotAt(x, y);
        if (slot >= 0) {
            return shown(inventory(slot), slotX(slot), slotY(slot));
        }
        var row = list.rowAt(x, y);
        if (row.isPresent()) return x >= OfferList.ROW_X + 18 || row.get().entry() == null || row.get().entry().icon() != null ? null : shown(row.get().entry().stack(), OfferList.ROW_X, row.get().y() - list.scroll());
        if (page != null) return page.itemAt(x, y);
        if (selected == null || selected.icon() != null && inside(x, y, GOODS_X, ITEM_Y, 18, 18)) return null;
        if (inside(x, y, GOODS_X, ITEM_Y, 18, 18)) return shown(selected.stack(), GOODS_X, ITEM_Y);
        for (int i = 0; i < selected.extras().size(); i++) if (inside(x, y, EXTRA_X + i * 18, ITEM_Y, 18, 18)) return shown(selected.extras().get(i), EXTRA_X + i * 18, ITEM_Y);
        return null;
    }

    @Nullable
    private ShownItem shown(ItemStack stack, int slotX, int slotY) {
        return stack.isEmpty() ? null : new ShownItem(stack, margin + slotX + 1, margin + slotY + 1);
    }

    private void tooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = mouseX - left, y = mouseY - top;
        if (scrolling) return;
        ShownItem shown = itemAt(x, y);
        if (shown == null) {
            displaySlot = null;
            hint(graphics, fieldHint(x, y), mouseX, mouseY);
            return;
        }
        // The same slot as long as the mouse stays on the same item: other mods measure the time with it.
        if (displaySlot == null || displaySlot.x != shown.x() || displaySlot.y != shown.y() || !ItemStack.matches(displaySlot.getItem(), shown.stack())) displaySlot = new DisplaySlot(shown.stack(), shown.x(), shown.y());
        itemTooltip(graphics, displaySlot, shown, mouseX, mouseY);
    }

    /** What a place is for, null if there is nothing to say. */
    @Nullable
    private List<Component> fieldHint(int x, int y) {
        if (open != null) return open.contains(x, y) ? open.hint(x, y) : null;
        if (page != null && page.hint(x, y) instanceof List<Component> lines) return lines;
        for (int i = 0; i < BUTTONS; i++) {
            if (levels[i].visible && inside(x, y, levels[i].getX() - left, levels[i].getY() - top, levels[i].getWidth(), LEVEL_SIZE)) {
                if (isPlus(i)) return List.of(text("editor.hint.new_pool"), muted(text("editor.hint.new_pool_use")));
                return placeOf(i) == -1 ? List.of(text("editor.hint.more_groups")) : List.of(draft.pools().get(placeOf(i)).title(), muted(text(draft.hasLevels() ? "editor.hint.level" : "editor.hint.group")));
            }
        }
        var row = list.rowAt(x, y);
        if (row.isPresent()) return EditorList.isOnPencil(row.get(), x) ? List.of(text("editor.hint.mystery")) : rowHint(row.get());
        if (inside(x, y, edit.getX() - left, edit.getY() - top, edit.getWidth(), edit.getHeight())) return List.of(edit.getMessage());
        if (inside(x, y, reroll.getX() - left, reroll.getY() - top, reroll.getWidth(), reroll.getHeight())) return List.of(reroll.getMessage(), muted(text(draft.isChanged() ? "editor.hint.save_first" : "editor.hint.roll")));
        if (page != null) return tabAt(x, y) == 1 ? List.of(text("editor.hint.hotbar")) : shortenedAt(x, y);
        if (inside(x, y, RIGHT_X, SAVE_Y, RIGHT_WIDTH, BUTTON_HEIGHT)) {
            if (isBusy() || !draft.isChanged()) return null;
            if (!canSave()) return draft.unfinished() == null ? List.of(bad(problem())) : List.of(bad(problem()), muted(text("editor.hint.jump")));
            List<Component> lines = new ArrayList<>(List.of(text("editor.hint.save", draft.trader())));
            draft.file().warning().ifPresent(why -> lines.add(bad(why)));
            return lines;
        }
        if (inside(x, y, RIGHT_X, 30, RIGHT_WIDTH, 24)) return List.of(text("editor.hint.for_all", draft.trader()), muted(draft.file().source().isEmpty() ? text("editor.hint.no_file") : text("editor.hint.file", draft.file().source())));
        if (selected != null && y >= ITEM_Y - 14 && y < ITEM_Y + 18 && x >= EXTRA_X && x < FIELD_X + FIELD_WIDTH && selected.kind() != DraftEntry.Kind.ORIGINAL && selected.kind() != DraftEntry.Kind.BROKEN) {
            return List.of(text(selected.buys() ? "editor.hint.extra_buys" : "editor.hint.extra"), muted(text("editor.hint.extra_use")));
        }
        if (selected == null && hasMore() && inside(x, y, VALUES_X - 1, moreY() - 1, WIDE_WIDTH, 7)) return moreHint();
        if (selected != null && selected.missing() == null && isForSome(selected) && inside(x, y, VALUES_X - 1, STATUS_Y - 1, WIDE_WIDTH, 7)) return types(selected);
        if (canRename() && number == null && inside(x, y, FIELD_X, nameY(), FIELD_WIDTH, STEP_SIZE)) return List.of(pool.title(), muted(text("editor.hint.rename")));
        if (selected == null && draft.canAddPool() && inside(x, y, RIGHT_X, DELETE_Y, RIGHT_WIDTH, BUTTON_HEIGHT)) return List.of(draft.canDelete() ? text("editor.hint.delete_pool", pool.title()) : bad(text("editor.hint.last_pool")));
        if (selected != null && selected.icon() != null && inside(x, y, GOODS_X, ITEM_Y, 18, 18)) return wantedHint(selected);
        if (match.visible && inside(x, y, VALUES_X, MATCH_Y, WIDE_WIDTH, MATCH_HEIGHT)) return selected.kind() == DraftEntry.Kind.MYSTERY ? List.of(text("editor.hint.mystery")) : selected.icon() == null ? List.of(text("editor.match.hint")) : wantedHint(selected);
        int value = valueAt(x, y);
        if (value >= 0) return values().get(value).hint();
        if (chance.visible && inside(x, y, VALUES_X, chanceY(), CHANCE_X + CHANCE_WIDTH - VALUES_X, LEVEL_SIZE)) return List.of(text("editor.hint.chance"), !chance.active ? muted(text("editor.hint.chance_all")) : selected.hasOwnChance() ? muted(text("editor.hint.chance_number", selected.chance())) : muted(text("editor.hint.chance_use")));
        if (selected != null && selected.problem() != null && inside(x, y, FIELD_X, ITEM_Y, FIELD_WIDTH, 80)) return List.of(bad(selected.problem()));
        if (selected == null && inside(x, y, VALUES_X, MODE_Y, WIDE_WIDTH, 14)) return List.of(text(pool.drawsTogether() ? "editor.hint.together" : "editor.hint.apart"));
        if (selected == null && inside(x, y, VALUES_X, WHOLE_Y, WIDE_WIDTH, RESTORE_Y + 14 - WHOLE_Y)) return List.of(text("editor.hint.restore"));
        if (tabAt(x, y) == 1) return List.of(text("editor.hint.hotbar"));
        return shortenedAt(x, y);
    }

    private List<Component> moreHint() {
        List<Component> lines = new ArrayList<>();
        if (!pool.groups().isEmpty()) lines.add(text("editor.hint.more"));
        pool.groups().forEach((name, entries) -> lines.add(muted(text("editor.hint.more_group", name, entries))));
        if (pool.most() > 0) lines.add(text("editor.hint.most", pool.most()));
        lines.add(muted(text("editor.hint.more_stays")));
        return lines;
    }

    /** The picture is only an example, this is what counts. */
    private static List<Component> wantedHint(DraftEntry entry) {
        List<Component> lines = new ArrayList<>(List.of(entry.name()));
        if (entry.wanted() != null) lines.addAll(Hints.conditions(entry.wanted().conditions()));
        return lines;
    }

    private List<Component> rowHint(EditorList.Row row) {
        DraftEntry entry = row.entry();
        if (entry == null) {
            Component use = text(row.buys() ? "editor.hint.new_wish" : "editor.hint.new_goods");
            List<Component> lines = new ArrayList<>(List.of(use));
            if (!ItemLists.isEmpty()) lines.add(muted(text("editor.hint.from_list")));
            if (!row.buys() && !ClientMysteries.all().isEmpty()) lines.add(muted(text("editor.hint.mystery_list")));
            return lines;
        }
        List<Component> lines = wantedHint(entry);
        if (entry.kind() == DraftEntry.Kind.BROKEN) lines.add(bad(entry.problem() == null ? text("editor.entry") : entry.problem()));
        if (entry.kind() == DraftEntry.Kind.ORIGINAL) lines.add(text("editor.hint.random", ""));
        if (entry.kind() == DraftEntry.Kind.TAG) lines.add(text(entry.buys() ? "editor.hint.tag_all" : "editor.hint.tag_one"));
        if (entry.isLocked()) lines.add(text("editor.hint.locked"));
        lines.addAll(types(entry));
        if (entry.missing() != null) lines.add(bad(entry.missing()));
        return lines;
    }
}
