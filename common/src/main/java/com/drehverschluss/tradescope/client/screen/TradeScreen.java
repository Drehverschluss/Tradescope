package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientBoxes;
import com.drehverschluss.tradescope.client.ClientEditing;
import com.drehverschluss.tradescope.client.ClientFound;
import com.drehverschluss.tradescope.client.ClientMystery;
import com.drehverschluss.tradescope.client.ClientPurse;
import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.ClientTrading;
import com.drehverschluss.tradescope.client.ClientWanted;
import com.drehverschluss.tradescope.client.TradeTable.Amount;
import com.drehverschluss.tradescope.client.TradeTable.Attempt;
import com.drehverschluss.tradescope.client.TradeTable.Demand;
import com.drehverschluss.tradescope.client.TradeTable.Entry;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.network.FoundValues.Worth;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.network.TraderState;
import com.drehverschluss.tradescope.network.WantedItems.Fitting;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.skin.Skin;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.sale.SaleState;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.ItemPicker.Clicked;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trade.PriceComparison;
import com.drehverschluss.tradescope.trade.PriceReason;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * The trade window: buy on the left, sell below, the table on the right. It uses the vanilla menu, and the inventory is the one
 * of the game: everything works there like in a chest, see {@link ItemWindow#slotClicked}. Everything on the table is only a note
 * until the server settles the trade, the items stay in the inventory. Item tooltips are those of the game, the {@link Hints} of
 * Tradescope only appear where no item is.
 */
public class TradeScreen extends MerchantWindow {
    /** Ticks without an answer of the server before a hint mentions it. */
    private static final int WAITING_TICKS = 10;
    /** Ticks on an item of the inventory before the list moves to its offer. */
    private static final int POINTING_TICKS = 6;
    /** Ticks an item on the table may be missing: when another mod sorts, the slots arrive one by one. */
    private static final int MISSING_TICKS = 10;
    /** Ticks after the question whether to sell something special in which a click does not count: it would be the second half of a double click. */
    private static final int THINKING_TICKS = 8;
    static final int GIVE_X = 110, GET_X = 200, TABLE_Y = 32, TABLE_COLUMNS = 4, TABLE_PLACES = 8;
    private static final int SUM_X = 110, SUM_Y = 71, SUM_WIDTH = 94, BOUGHT_Y = SUM_Y + 4, SOLD_Y = SUM_Y + 16, BALANCE_Y = SUM_Y + 32;
    static final int TRADE_X = 206, CLEAR_X = 255, BUTTON_Y = 71, TRADE_WIDTH = 47, CLEAR_WIDTH = 17, BUTTON_HEIGHT = 18;
    /** In front of all items, their numbers and signs, and behind the hints. */
    private static final int PURSE_DEPTH = 360;
    private static final int VALUE_COLOR = 0x80FF20, SALE_COLOR = 0xFFC428;
    /** The small buttons in the header, from right to left. */
    static final int HEADER_X = 258, HEADER_STEP = 17, HEADER_Y = 5, HEADER_SIZE = 14;
    static final int INVENTORY_X = 110, INVENTORY_Y = 126, HOTBAR_Y = 184;
    private static final int MONEY_X = 206, MONEY_Y = 91, MONEY_WIDTH = 66, MONEY_HEIGHT = 23, FUNDS_WIDTH = 47, BAG_X = MONEY_X + 1, BAG_Y = MONEY_Y + 3;
    private static final int EXPERIENCE_X = 104, EXPERIENCE_MAX_X = 152, EXPERIENCE_Y = 9, EXPERIENCE_WIDTH = 102, EXPERIENCE_HEIGHT = 5, LEAST_EXPERIENCE_WIDTH = 78, EXPERIENCE_END = 4;
    /** The days of a regular customer: pixels between the bar and the first one, their size, and how many of them have room. */
    private static final int DAYS_GAP = 5, DAY_SIZE = 5, DAY_STEP = 8, MOST_DOTS = 5;
    static final int SEARCH_X = 47, SEARCH_Y = 20, SEARCH_WIDTH = 53, SEARCH_HEIGHT = 12, HEADING_Y = 22;
    static final int SCROLLER_X = 97, SCROLLER_Y = 35, SCROLLER_WIDTH = 6, SCROLLER_HEIGHT = 27, SCROLL_TRACK = 143;

    /** What the mouse is on. */
    private sealed interface Target {
        record Offer(int index) implements Target {}
        /** The row of all found items. */
        record Found() implements Target {}
        record OnTable(Entry entry) implements Target {}
        /** The last place of a table with more items than places: turns the page. */
        record More(boolean given, List<Entry> hidden) implements Target {}
        record Stack(Slot slot) implements Target {}
    }

    private final TradeTable table = new TradeTable(menu instanceof StallMenu);
    private final OfferList list = new OfferList(table);
    private final int[] page = new int[2];
    /** What the merchant can use the items of the inventory for, by slot. */
    private final Demand[] demands = new Demand[Inventory.INVENTORY_SIZE];
    private int demandsVersion = -1, waitingTicks;

    private TraderState state;
    /** Why the server refused the last request, until the table changes. */
    @Nullable
    private TradeReason refusal;
    private int refusalVersion;
    private int missingTicks;
    /** The values of the found items stay in sight after a click on their row. */
    private boolean foundPinned;
    /** What fits an offer for everything with certain properties stays in sight in the same way, -1 for none. */
    private int wantedPinned = -1;
    /** The table for which the button has asked whether to really sell it, -1 if it has not. Every change of the table or of what the merchant can pay makes it another one. */
    private int askedVersion = -1, askedTicks;

    private Target hoverTarget;
    /** What a simple click on an offer would do. Holding a key changes nothing, other mods use Shift, Ctrl and Alt for their tooltips. */
    @Nullable
    private Attempt hoverAttempt;
    /** The last tag of an offer or an amount, and everything it was made of. */
    @Nullable
    private PriceTag tag;
    private List<Object> tagAbout = List.of();
    private int hoverVersion;
    /** Where the mouse was when the last trade was done, as long as it has not moved. */
    @Nullable
    private double[] restingAt;
    /** Why the last click did nothing. It replaces the item tooltip until the mouse leaves the place. */
    @Nullable
    private Component clickProblem;
    /** An item several goods could take, clicked in the inventory. The next click on one of these goods uses it. */
    @Nullable
    private Clicked picked;
    /** Offers that take the item of the inventory under the mouse. */
    private Set<Integer> pointedOffers = Set.of();
    private int pointingTicks;
    /** Goods and items on the table are in no real slot. This one stands for them, but only while their tooltip is drawn. */
    @Nullable
    private Slot displaySlot;
    private boolean scrolling, hoversBag;
    /** What the merchant could do with the item at the mouse. */
    private Demand heldDemand = null;
    private ItemStack heldBefore = ItemStack.EMPTY;
    private SearchBox search;
    private final PurseWindow purse = new PurseWindow();
    private StyledButton trade, clear, stall, reroll, edit;
    /** Those that were there when the window opened, in their places. One that goes leaves a gap, so nothing jumps to where the mouse is. */
    private final List<HeaderButton> places = new ArrayList<>();

    private enum HeaderButton { STALL, REROLL, EDIT }

    public TradeScreen(MerchantMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        super.init();
        for (Slot slot : menu.slots) {
            int i = slot.container == minecraft.player.getInventory() ? slot.getContainerSlot() : -1;
            boolean shown = i >= firstSlot();
            slot.x = shown ? margin + INVENTORY_X + 1 + i % 9 * 18 : HIDDEN;
            slot.y = !shown ? HIDDEN : margin + 1 + (i < Inventory.getSelectionSize() ? HOTBAR_Y : INVENTORY_Y + (i / 9 - 1) * 18);
        }
        list.stretch(extraHeight());
        purse.place(left + MONEY_X - 2, top + MONEY_Y + MONEY_HEIGHT, left + BAG_X + 8);
        demandsVersion = -1; // the hotbar may have come or gone
        search = addRenderableWidget(new SearchBox(font, left + SEARCH_X, top + SEARCH_Y + offsets.search(), SEARCH_WIDTH, SEARCH_HEIGHT, search));
        search.setResponder(value -> {
            list.search(value);
            list.scrollTo(0);
            showNothingFound();
        });
        showNothingFound();
        trade = addRenderableWidget(new StyledButton(left + TRADE_X, top + BUTTON_Y, TRADE_WIDTH, BUTTON_HEIGHT, text("screen.trade"), null, 0, this::trade));
        clear = addRenderableWidget(new StyledButton(left + CLEAR_X, top + BUTTON_Y, CLEAR_WIDTH, BUTTON_HEIGHT, text("screen.clear"), StyleSprite.ICON_CLEAR, 6, table::clear));
        stall = headerButton("shop.window.keep", StyleSprite.ICON_SHOP, 9, () -> ClientStall.keep(menu));
        reroll = headerButton("screen.reroll", StyleSprite.ICON_REROLL, 8, () -> ClientTrading.reroll(menu));
        edit = headerButton("editor.open", StyleSprite.ICON_EDIT, 8, () -> ClientEditing.open(menu));
        sync();
    }

    private StyledButton headerButton(String name, StyleSprite icon, int size, Runnable action) {
        return addRenderableWidget(new StyledButton(left + HEADER_X, top + HEADER_Y, HEADER_SIZE, HEADER_SIZE, text(name), icon, size, action));
    }

    private StyledButton button(HeaderButton which) {
        return switch (which) {
            case STALL -> stall;
            case REROLL -> reroll;
            case EDIT -> edit;
        };
    }

    /** Only what can be used right now is shown. */
    private void headerButtons() {
        stall.visible = state != null && state.stall().isOpen(minecraft.player);
        reroll.visible = state != null && state.reroll().ok();
        reroll.active = !ClientTrading.isWaiting(menu);
        edit.visible = ClientEditing.isPossible(menu);
        edit.active = !ClientEditing.isWaiting(menu);
        for (HeaderButton which : HeaderButton.values()) if (button(which).visible && !places.contains(which)) places.add(which);
        for (HeaderButton which : places) button(which).setX(left + x(which));
    }

    private int x(HeaderButton which) {
        return HEADER_X - Math.max(0, places.indexOf(which)) * HEADER_STEP;
    }

    /** The editor has the same button at the same place, so the mouse can stay there. */
    int editX() {
        return x(HeaderButton.EDIT);
    }

    /** In the editor it is always there, beside the other one. */
    int editorRerollX() {
        return places.contains(HeaderButton.REROLL) ? x(HeaderButton.REROLL) : editX() == HEADER_X ? HEADER_X - HEADER_STEP : editX() + HEADER_STEP;
    }

    /** Where the header ends for the name and the experience. */
    private int headerEnd() {
        return HEADER_X + HEADER_SIZE - places.size() * HEADER_STEP;
    }

    /** The first slot of the inventory the player sees. */
    private static int firstSlot() {
        return showsHotbar() ? 0 : Inventory.getSelectionSize();
    }

    private void showNothingFound() {
        search.setNothingFound(list.rows().isEmpty() && !search.getValue().isBlank());
    }

    @Override
    Style style() {
        return Styles.active();
    }

    @Override
    public boolean hasInventory() {
        return true;
    }

    // ---------------------------------------------------------------- state

    private void trade() {
        if (!table.isComplete() || !table.plan().reason().ok() || ClientTrading.isWaiting(menu) || !hand.isEmpty()) return;
        if (!isAsked() && (table.plan().isShort() || !table.chosenWith(Worth::special, Fitting::special).isEmpty())) {
            askedVersion = table.version();
            askedTicks = 0;
            return;
        }
        if (isAsked() && askedTicks < THINKING_TICKS) return;
        askedVersion = -1;
        refusal = null;
        ClientTrading.trade(menu, table.lines(), table.foundUses(), table.plan().isShort() ? Funds.units(table.plan().balance()) : 0, table.foundUses().isEmpty() ? -1 : table.foundWorth());
    }

    private boolean isAsked() {
        return askedVersion == table.version();
    }

    /** Does the inventory show what every found item is worth? */
    private boolean showsFound() {
        return hoverTarget instanceof Target.Found || foundPinned && !(hoverTarget instanceof Target.Offer offer && table.isWanted(offer.index()));
    }

    /** The offer whose items the inventory shows, -1 if there is none. */
    private int shownWanted() {
        if (hoverTarget instanceof Target.Offer offer && table.isWanted(offer.index())) return offer.index();
        return hoverTarget instanceof Target.Found ? -1 : wantedPinned;
    }

    /** Takes over what the server sent and what changed in the inventory. Must run before anything uses an offer. */
    private void sync() {
        TraderState answer = ClientTrading.state(menu).orElse(null);
        if (answer != state) {
            boolean settled = answer != null && answer.revision() > (state == null ? 0 : state.revision());
            state = answer;
            if (settled && table.received().stream().anyMatch(entry -> Mystery.isMystery(entry.stack()))) ClientMystery.bought();
            if (settled) table.clear();
            restingAt = settled ? new double[] {ItemLists.mouseX(), ItemLists.mouseY()} : null;
            if (answer != null && !answer.reason().ok()) refuse(answer.reason());
            else if (answer != null && !answer.update()) refusal = null;
        }
        table.limitedBy(state == null ? null : state.refill().orElse(null), state == null ? null : state.funds().orElse(null), state == null ? "" : state.trader());
        table.sales(state == null ? null : state.sales().orElse(null));
        table.paidWith(Currency.current(), ClientPurse.wallet());
        MerchantOffers before = table.offers();
        boolean boughtFound = !table.foundPicture().isEmpty();
        if (!table.update(menu.getOffers(), state == null ? Map.of() : state.infos(), ClientFound.of(menu), ClientWanted.of(menu), minecraft.player.getInventory().items, minecraft.player.registryAccess()) && refusal == null) refuse(TradeReason.OFFERS_CHANGED);
        if (table.offers() != before || boughtFound == table.foundPicture().isEmpty()) {
            if (refusal != null && table.isEmpty()) refusalVersion = -1; // the new offers can come twice, the reason has to stay
            hoverTarget = null; // the same place may be another offer now
            wantedPinned = -1;
            list.offersChanged(search.getValue());
            showNothingFound();
        }
        if (demandsVersion != table.version()) {
            demandsVersion = table.version();
            for (int i = 0; i < demands.length; i++) demands[i] = i < firstSlot() ? null : table.demand(i);
            heldBefore = ItemStack.EMPTY;
        }
        if (!ItemStack.isSameItemSameComponents(heldBefore, hand.held())) {
            heldBefore = hand.held().copyWithCount(1);
            heldDemand = hand.isEmpty() ? null : table.demand(heldBefore);
        }
        if (refusal != null && refusalVersion < 0) refusalVersion = table.version();
        if (refusalVersion != table.version()) refusal = null;
        if (list.rows().stream().noneMatch(row -> row.offer() == TradeTable.FOUND)) foundPinned = false; // or nobody could turn it off
        if (list.rows().stream().noneMatch(row -> row.offer() == wantedPinned)) wantedPinned = -1;

        boolean waiting = ClientTrading.isWaiting(menu);
        trade.active = !waiting && table.isComplete() && table.plan().reason().ok() && hand.isEmpty();
        trade.setMessage(text(isAsked() ? "screen.trade.sure" : "screen.trade"));
        trade.color = isAsked() ? StyleColor.MORE : null;
        clear.active = !table.isEmpty();
        headerButtons();
    }

    private void refuse(TradeReason reason) {
        refusal = reason;
        refusalVersion = -1; // the version the table has after this update
        play(SoundEvents.VILLAGER_NO);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        sync();
        waitingTicks = ClientTrading.isWaiting(menu) ? waitingTicks + 1 : 0;
        askedTicks++;
        // After a trade the slots arrive before the answer, that is no reason to clear anything.
        missingTicks = table.isComplete() || waitingTicks > 0 ? 0 : missingTicks + 1;
        if (missingTicks >= MISSING_TICKS) {
            showNotice(text("hint.gone", table.dropMissing().getHoverName()));
            sync();
        }
        if (hoverTarget instanceof Target.Stack && !pointedOffers.isEmpty() && ++pointingTicks == POINTING_TICKS && !list.anyInSight(pointedOffers)) list.glideTo(pointedOffers);
    }

    // ---------------------------------------------------------------- mouse and keys

    /** Coordinates relative to the window. */
    @Nullable
    private Target targetAt(double x, double y) {
        if (purse.covers(x + left, y + top)) return null;
        Optional<OfferList.Row> row = list.rowAt(x, y);
        if (row.isPresent()) return row.get().offer() == TradeTable.FOUND ? new Target.Found() : new Target.Offer(row.get().offer());
        for (boolean given : new boolean[] {true, false}) {
            int tableX = given ? GIVE_X : GET_X;
            if (!inside(x, y, tableX, TABLE_Y, TABLE_COLUMNS * 18, 36)) continue;
            int place = (int) (x - tableX) / 18 + (int) (y - TABLE_Y) / 18 * TABLE_COLUMNS;
            List<Entry> all = entries(given), shown = shown(all, given);
            if (place < shown.size()) return new Target.OnTable(shown.get(place));
            return all.size() > TABLE_PLACES && place == TABLE_PLACES - 1 ? new Target.More(given, all.stream().filter(entry -> !shown.contains(entry)).toList()) : null;
        }
        for (Slot slot : menu.slots) {
            if (inside(x, y, slot.x - margin - 1, slot.y - margin - 1, 18, 18)) return slot.hasItem() ? new Target.Stack(slot) : null;
        }
        return null;
    }

    private List<Entry> entries(boolean given) {
        return given ? table.given() : table.received();
    }

    /** The entries of the current page. If they do not fit, the last place turns the page. */
    private List<Entry> shown(List<Entry> all, boolean given) {
        if (all.size() <= TABLE_PLACES) return all;
        int size = TABLE_PLACES - 1, pages = Math.ceilDiv(all.size(), size), from = page[given ? 0 : 1] % pages * size;
        return all.subList(from, Math.min(all.size(), from + size));
    }

    /** The item the player has picked for this offer, null if there is none. */
    @Nullable
    private Clicked pickedFor(int offer) {
        if (picked != null && !ItemStack.isSameItemSameComponents(table.left(picked.slot()), picked.like())) picked = null; // moved or used up
        Demand demand = picked == null ? null : demands[picked.slot()];
        return demand != null && (offer == TradeTable.FOUND ? demand.found() : demand.swaps().contains(offer) || demand.buys().contains(offer)) ? picked : null;
    }

    /** What a click on an offer would do. Null if it asks for certain properties and no item was chosen for it. */
    @Nullable
    private Attempt attempt(int offer, Amount amount) {
        Clicked item = pickedFor(offer);
        if (table.isWanted(offer)) return item == null ? null : table.use(item.slot(), offer, amount == Amount.MOST ? item.like().getCount() : 1, amount != Amount.MOST);
        return switch (amount) {
            case MOST -> table.most(offer, item);
            case PIECE -> table.pieces(offer, item, 1);
            case ONE -> table.one(offer, item);
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        sync();
        if (getFocused() != null && !getFocused().isMouseOver(mouseX, mouseY)) setFocused(null);
        double x = mouseX - left, y = mouseY - top;
        if (onBag(x, y) && button == 0) {
            purse.toggle();
            return ownClick(button);
        }
        if (purse.isOpen()) {
            purse.clicked(mouseX, mouseY, button);
            return ownClick(button);
        }
        if (button == 0 && list.maxScroll() > 0 && inside(x, y, SCROLLER_X, SCROLLER_Y, SCROLLER_WIDTH, scrollTrack())) {
            scrolling = true;
            dragScroller(y);
            return ownClick(button);
        }
        Target target = targetAt(x, y);
        if (!hand.isEmpty() && button <= 1) {
            if (isOnGiven(x, y)) {
                drop(target, null, button == 1);
                return ownClick(button);
            }
            int offer = target instanceof Target.Found ? TradeTable.FOUND : target instanceof Target.Offer row ? row.index() : TradeTable.FOUND - 1;
            if (offer >= TradeTable.FOUND && table.asksForItems(offer)) {
                drop(target, offer, button == 1);
                return ownClick(button);
            }
        }
        if (target != null && !(target instanceof Target.Stack)) {
            if (button == 0) click(target, hasShiftDown() ? Amount.MOST : Amount.ONE);
            else if (button == 1 && target instanceof Target.Offer offer && table.isSingle(offer.index())) click(target, Amount.PIECE);
            else if (button == 1 && target instanceof Target.OnTable onTable && table.isSingle(onTable.entry().offer())) {
                table.takePieceBack(onTable.entry());
                play(SoundEvents.UI_BUTTON_CLICK.value());
            }
            return ownClick(button);
        }
        super.mouseClicked(mouseX, mouseY, button); // the slots are the business of the game
        if (getFocused() != search) setFocused(null); // or Enter would press the button again
        return true;
    }

    private void click(Target target, Amount amount) {
        switch (target) {
            case Target.OnTable onTable -> table.takeBack(onTable.entry(), hasShiftDown());
            case Target.More more -> page[more.given() ? 0 : 1]++;
            case Target.Found found -> {
                Clicked item = pickedFor(TradeTable.FOUND);
                if (item == null) {
                    foundPinned = !foundPinned;
                    wantedPinned = -1;
                } else {
                    Attempt attempt = table.use(item.slot(), TradeTable.FOUND, item.like().getCount(), amount != Amount.MOST);
                    if (attempt != null && !attempt.reason().ok()) {
                        hover(target);
                        clickProblem = Hints.refused(table, attempt);
                        return;
                    }
                    if (attempt != null) put(attempt);
                }
                picked = null;
            }
            case Target.Offer offer when table.isWanted(offer.index()) && pickedFor(offer.index()) == null -> {
                wantedPinned = wantedPinned == offer.index() ? -1 : offer.index();
                foundPinned = false;
                picked = null;
            }
            case Target.Offer offer -> {
                hover(target);
                Attempt attempt = attempt(offer.index(), amount);
                clickProblem = attempt.reason().ok() ? null : Hints.refused(table, attempt);
                if (clickProblem != null) return;
                picked = null;
                put(attempt);
            }
            case Target.Stack stack -> { return; }
        }
        play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    // ---------------------------------------------------------------- offering something of the inventory

    /** This stack, as much of it as the merchant takes. Coins go into the purse. */
    @Override
    void offerStack(Slot slot, int button) {
        sync();
        int i = slot.getContainerSlot();
        ItemStack stack = i < demands.length && demands[i] != null ? table.left(i) : ItemStack.EMPTY;
        if (stack.isEmpty()) return; // all of it lies on the table already
        if (table.currency().coin(stack) != null) {
            ClientPurse.send(PurseRequest.store(i));
            play(SoundEvents.UI_BUTTON_CLICK.value());
            return;
        }
        Target target = new Target.Stack(slot);
        hover(target);
        clickProblem = isLockedBox(i) ? Boxes.why(slot.getItem()) : null;
        if (clickProblem != null) return;
        Attempt attempt = table.use(i, stack.getCount(), false, showsFound(), shownWanted());
        clickProblem = attempt == null ? noUse(stack, demands[i]) : attempt.reason().ok() ? null : Hints.refused(table, attempt);
        if (attempt == null && !demands[i].isEmpty()) picked = new Clicked(i, stack.copy()); // the player has to choose between several goods
        if (clickProblem != null) return;
        picked = null;
        put(attempt);
        play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    /** Anywhere on the places for what the player gives, whether something lies there or not. */
    private static boolean isOnGiven(double x, double y) {
        return inside(x, y, GIVE_X, TABLE_Y, TABLE_COLUMNS * 18, TABLE_PLACES / TABLE_COLUMNS * 18);
    }

    /**
     * The item at the mouse is put down on the table: it goes back into the inventory and is offered there. If the merchant does not take it, or there is no room, it stays at the mouse.
     *
     * @param offer only this one, null for the best one
     * @param step  only the smallest step, the rest stays at the mouse
     */
    private void drop(@Nullable Target on, @Nullable Integer offer, boolean step) {
        hover(on);
        List<Hand.Place> places = hand.places(hand.held().getCount());
        clickProblem = whyNot(offer, places);
        Attempt attempt = clickProblem != null ? null : table.ifItWere(hand.with(places), () -> offered(places, offer, step));
        if (attempt != null && attempt.reason().ok() && step) {
            List<Hand.Place> few = hand.places(Math.min(hand.held().getCount(), table.step(attempt.offer(), hand.held())));
            int only = attempt.offer();
            put(few, only, true);
        } else if (attempt != null && attempt.reason().ok()) put(places, attempt.offer(), false);
        else if (clickProblem == null) clickProblem = attempt == null ? text("hint.choose") : Hints.refused(table, attempt);
        if (clickProblem == null) play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    /** What would be offered if the items were in these places. */
    @Nullable
    private Attempt offered(List<Hand.Place> places, @Nullable Integer offer, boolean step) {
        int slot = places.getFirst().slot().getContainerSlot(), count = places.stream().mapToInt(Hand.Place::count).sum();
        return offer == null ? table.use(slot, count, step, showsFound(), shownWanted()) : table.use(slot, offer, count, step);
    }

    private void put(List<Hand.Place> places, int offer, boolean step) {
        hand.put(places, this::clickSlot);
        sync();
        // Only exactly the stack of a slot can be offered for its properties or as a found item, everything else finds the other slots alone.
        boolean each = offer == TradeTable.FOUND || table.isWanted(offer);
        for (List<Hand.Place> part : each ? places.stream().map(List::of).toList() : List.of(places)) {
            Attempt attempt = offered(part, offer, step);
            if (attempt != null && attempt.reason().ok()) put(attempt);
        }
    }

    /** Why the item at the mouse cannot be put down here, null if nothing is known that speaks against it. */
    @Nullable
    private Component whyNot(@Nullable Integer offer, List<Hand.Place> places) {
        ItemStack held = hand.held();
        if (isLockedBox(Inventory.INVENTORY_SIZE)) return Boxes.why(held);
        if (heldDemand == null || heldDemand.isEmpty()) return noUse(held, heldDemand == null ? table.demand(held) : heldDemand);
        if (offer != null && !table.asksFor(offer, held)) return text("hint.not_here");
        return places.isEmpty() ? text("hint.no_room") : null;
    }

    /** What no longer lies where it was offered leaves the table at once. */
    @Override
    void inventoryMoved() {
        releaseMoved();
        clickProblem = null;
        sync();
    }

    /** The same while the editor is in front of this window. The message is still there when this one is back. */
    void releaseMoved() {
        ItemStack gone = table.release(minecraft.player.getInventory().items);
        if (!gone.isEmpty()) showNotice(text("hint.gone", gone.getHoverName()));
    }

    private void put(Attempt attempt) {
        table.put(attempt);
        boolean wanted = table.isWanted(attempt.offer());
        if (attempt.offer() != TradeTable.FOUND && !wanted) return;
        ItemStack stack = attempt.clicked().like();
        if (wanted ? table.fitting(stack) instanceof Fitting one && one.gems() : table.worth(stack).gems()) showNotice(text("hint.gem", stack.getHoverName()), ChatFormatting.YELLOW);
    }

    /** Merchants take full boxes, other players do not. @param slot of the inventory, the one behind the last is the item at the mouse */
    private boolean isLockedBox(int slot) {
        if (table.isStall()) return ClientBoxes.isLocked(slot);
        // It would fit, only what is in it stands in the way.
        boolean atMouse = slot == Inventory.INVENTORY_SIZE;
        Demand demand = atMouse ? heldDemand : demands[slot];
        return demand != null && demand.isEmpty() && table.fitting(atMouse ? hand.held() : table.left(slot)) instanceof Fitting one && one.box();
    }

    /** Why there is nothing to do with this item. */
    private Component noUse(ItemStack stack, Demand demand) {
        if (table.currency().pays(stack)) return text("hint.is_money");
        if (demand.isEmpty()) {
            if (!table.isStall() && Mystery.isRefused(stack)) return TradeReason.LUCKY_ITEM.message();
            return demand.closed().isEmpty() ? text(table.isStall() ? "shop.hint.not_wanted" : "hint.not_wanted")
                : demand.closed().stream().flatMap(offer -> table.info(offer).lock().stream()).findFirst().orElseGet(() -> Hints.message(table, TradeReason.SOLD_OUT));
        }
        return text("hint.choose");
    }

    private void dragScroller(double y) {
        double share = (y - SCROLLER_Y - SCROLLER_HEIGHT / 2.0) / (scrollTrack() - SCROLLER_HEIGHT);
        list.scrollTo((int) Math.round(share * list.maxScroll()));
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!scrolling) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        dragScroller(mouseY - top);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) scrolling = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (purse.covers(mouseX, mouseY)) {
            purse.scrolled(mouseY, scrollY);
            return true;
        }
        if (inside(mouseX - left, mouseY - top, 0, 0, SCROLLER_X + SCROLLER_WIDTH + 1, windowHeight())) list.scrollBy(scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!search.canConsumeInput() && purse.key(keyCode)) return true;
        if (keyCode == 256 && purse.isOpen()) { // only the small window, not the trade
            purse.close();
            return true;
        }
        if (search.canConsumeInput() && keyCode != 256) { // everything but Escape belongs to the search
            search.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        followStyle();
        sync();
        list.glide();
        hover(scrolling ? null : targetAt(mouseX - left, mouseY - top));
        hoversBag = onBag(mouseX - left, mouseY - top);
        if (askedVersion >= 0 && !inside(mouseX - left, mouseY - top, TRADE_X, BUTTON_Y, TRADE_WIDTH, BUTTON_HEIGHT)) {
            askedVersion = -1; // the player has thought better of it
            sync();
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        purse.render(graphics, mouseX, mouseY, partialTick, PURSE_DEPTH);
        notice(graphics);
        tooltip(graphics, mouseX, mouseY);
    }

    private void hover(@Nullable Target target) {
        boolean same = Objects.equals(target, hoverTarget);
        if (same && hoverVersion == table.version()) return;
        if (!same) {
            clickProblem = null;
            pointingTicks = 0;
            displaySlot = switch (target) {
                case Target.Offer offer when !table.isWanted(offer.index()) -> new DisplaySlot(OfferRow.of(table, offer.index()).item(), HIDDEN, HIDDEN);
                case Target.OnTable onTable -> new DisplaySlot(onTable.entry().stack(), HIDDEN, HIDDEN);
                case null, default -> null;
            };
        }
        hoverTarget = target;
        hoverVersion = table.version();
        hoverAttempt = target instanceof Target.Offer offer ? attempt(offer.index(), Amount.ONE) : null;
        pointedOffers = target instanceof Target.Stack stack && demands[stack.slot().getContainerSlot()] instanceof Demand demand ? demand.offers() : Set.of();
    }

    /** Goods or an item on the table at this place of the screen. The items of the inventory are in real slots. */
    @Override
    public Optional<ShownItem> shownItemAt(double mouseX, double mouseY) {
        double x = mouseX - left, y = mouseY - top;
        return switch (targetAt(x, y)) {
            case Target.Offer offer when onItem(x) && !table.isWanted(offer.index()) -> list.rowAt(x, y).map(row -> new ShownItem(OfferRow.of(table, offer.index()).item(), margin + OfferList.ROW_X + 1, margin + row.y() + 1 - list.scroll()));
            case Target.OnTable onTable -> {
                boolean given = onTable.entry().given();
                int place = shown(entries(given), given).indexOf(onTable.entry());
                yield Optional.of(new ShownItem(onTable.entry().stack(), margin + (given ? GIVE_X : GET_X) + 1 + place % TABLE_COLUMNS * 18, margin + TABLE_Y + 1 + place / TABLE_COLUMNS * 18));
            }
            case null, default -> Optional.empty();
        };
    }

    /** Is the mouse on the item of a row and not on its text? */
    private static boolean onItem(double x) {
        return x < OfferList.ROW_X + 18;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        Style style = Styles.active();
        shortened.clear();
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        background(graphics, style, showsHotbar() ? style.background().hotbar() : style.background().texture(), windowHeight(), style.background().linear());
        header(graphics, style);
        offers(graphics, style);
        table(graphics, style, true);
        table(graphics, style, false);
        settlement(graphics, style);
        money(graphics, style);
        label(graphics, style, text("screen.sell"), INVENTORY_X + 1, INVENTORY_Y - 9 + offsets.headings(), 60);
        waiting(graphics, style);
        slots(graphics, style, StyleSprite.SLOT, INVENTORY_X, INVENTORY_Y, 9, 3);
        if (showsHotbar()) slots(graphics, style, StyleSprite.SLOT, INVENTORY_X, HOTBAR_Y, 9, 1);
        graphics.pose().popPose();
    }

    private boolean showsExperience() {
        return menu.showProgressBar() && VillagerData.canLevelUp(menu.getTraderLevel());
    }

    private Component name() {
        int level = menu.getTraderLevel();
        return menu.showProgressBar() && level >= VillagerData.MIN_VILLAGER_LEVEL && level <= VillagerData.MAX_VILLAGER_LEVEL
            ? Component.translatable("merchant.title", title, Component.translatable("merchant.level." + level)) : title;
    }

    /** How often the player has been here, null if nobody counts that. */
    @Nullable
    private SaleState.Regular regular() {
        return table.sales() == null ? null : table.sales().regular().orElse(null);
    }

    /**
     * What stands behind the name.
     *
     * @param experience where the bar begins, and @param bar how wide it is
     * @param days       where the days of a regular customer begin, and @param width how wide they are; 0 for none
     * @param dots       one for each day, otherwise there is only room for "3/5"
     */
    private record Header(int experience, int bar, int days, int width, boolean dots) {}

    /** The bar moves to the right if the name is long. Before anything of the name is cut off, the days behind it get smaller, and then the bar itself. */
    private Header header() {
        SaleState.Regular regular = regular();
        int wanted = Math.max(8 + font.width(name()) + 6, EXPERIENCE_X), end = headerEnd() - 1;
        if (regular == null) return new Header(Mth.clamp(wanted, EXPERIENCE_X, Math.min(EXPERIENCE_MAX_X, end - EXPERIENCE_WIDTH)), EXPERIENCE_WIDTH, 0, 0, false);
        int dots = regular.needed() * DAY_STEP - (DAY_STEP - DAY_SIZE), small = TinyFont.width(days(regular)), bar = showsExperience() ? EXPERIENCE_WIDTH : 0;
        // Without a bar they stand where they were with it. A long name moves them as well.
        int first = showsExperience() ? wanted : Math.max(wanted, EXPERIENCE_X + EXPERIENCE_WIDTH);
        boolean fits = regular.needed() <= MOST_DOTS && first + bar + DAYS_GAP + dots <= end;
        int width = fits ? dots : small, room = end - width - DAYS_GAP - first;
        if (bar > 0) bar = Math.clamp(room, LEAST_EXPERIENCE_WIDTH, bar);
        int x = Math.max(EXPERIENCE_X, Math.min(first, end - width - DAYS_GAP - bar));
        return new Header(x, bar, Math.min(x + bar + DAYS_GAP, end - width), width, fits);
    }

    private static String days(SaleState.Regular regular) {
        return regular.days() + "/" + regular.needed();
    }

    /** One small diamond for each day, golden if the player has traded on it. */
    private void days(GuiGraphics graphics, Style style, Header header) {
        SaleState.Regular regular = regular();
        if (!header.dots) {
            TinyFont.draw(graphics, days(regular), header.days, EXPERIENCE_Y, style.color(StyleColor.STOCK));
            return;
        }
        for (int day = 0; day < regular.needed(); day++) {
            int x = header.days + day * DAY_STEP, edge = style.color(day < regular.days() ? StyleColor.REGULAR_EDGE : StyleColor.REGULAR_OPEN_EDGE), inside = style.color(day < regular.days() ? StyleColor.REGULAR : StyleColor.REGULAR_OPEN);
            for (int row = 0; row < DAY_SIZE; row++) {
                int half = DAY_SIZE / 2 - Math.abs(row - DAY_SIZE / 2), middle = x + DAY_SIZE / 2, y = EXPERIENCE_Y + row;
                graphics.fill(middle - half, y, middle + half + 1, y + 1, edge);
                if (half > 0) graphics.fill(middle - half + 1, y, middle + half, y + 1, inside);
            }
        }
    }

    private void header(GuiGraphics graphics, Style style) {
        Header header = header();
        int x = header.experience;
        label(graphics, style, name(), 8, 8, (showsExperience() ? x - 4 : header.width > 0 ? header.days - 4 : Math.min(HEADER_X - 4, headerEnd() - 1)) - 8);
        if (header.width > 0) days(graphics, style, header);
        if (!showsExperience()) return;
        int from = VillagerData.getMinXpPerLevel(menu.getTraderLevel()), needed = VillagerData.getMaxXpPerLevel(menu.getTraderLevel()) - from;
        int width = header.bar, now = Mth.clamp(width * (menu.getTraderXp() - from) / needed, 0, width);
        int then = Mth.clamp(width * (menu.getTraderXp() + table.experience() - from) / needed, now, width);
        experience(graphics, style.sprite(StyleSprite.EXPERIENCE_BACKGROUND), x, width, 0, width);
        experience(graphics, style.sprite(StyleSprite.EXPERIENCE), x, width, 0, now);
        experience(graphics, style.sprite(StyleSprite.EXPERIENCE_GAIN), x, width, now, then);
    }

    /** A part of the bar. In a shorter one some pixels in front of its right end are missing, so both ends stay as they are. */
    private static void experience(GuiGraphics graphics, ResourceLocation sprite, int x, int width, int from, int to) {
        int end = width - EXPERIENCE_END, left = Math.min(to, end), right = Math.max(from, end), missing = EXPERIENCE_WIDTH - width;
        if (left > from) graphics.blitSprite(sprite, EXPERIENCE_WIDTH, EXPERIENCE_HEIGHT, from, 0, x + from, EXPERIENCE_Y, left - from, EXPERIENCE_HEIGHT);
        if (to > right) graphics.blitSprite(sprite, EXPERIENCE_WIDTH, EXPERIENCE_HEIGHT, right + missing, 0, x + right, EXPERIENCE_Y, to - right, EXPERIENCE_HEIGHT);
    }

    private void offers(GuiGraphics graphics, Style style) {
        label(graphics, style, text(list.startsWithGoods() ? "screen.buy" : "screen.wants"), 8, HEADING_Y + offsets.headings(), 38);
        graphics.enableScissor(left + OfferList.X, top + OfferList.Y, left + OfferList.X + OfferList.WIDTH, top + OfferList.Y + list.visible());
        graphics.pose().pushPose();
        graphics.pose().translate(0, -list.scroll(), 0);
        List<OfferList.Row> rows = list.rows().stream().filter(row -> row.y() - list.scroll() <= OfferList.Y + list.visible() && row.y() - list.scroll() + OfferRow.HEIGHT >= OfferList.Y).toList();
        for (OfferList.Row row : rows) if (pointedOffers.contains(row.offer()) || (row.offer() == TradeTable.FOUND ? showsFound() : row.offer() == shownWanted())) OfferRow.mark(graphics, style, OfferList.ROW_X, row.y());
        ResourceLocation place = style.sprite(StyleSprite.SLOT_LIST);
        if (place != null) Bundle.pictures(graphics, together -> rows.forEach(row -> together.blitSprite(place, OfferList.ROW_X, row.y(), 18, 18)));
        Bundle bundle = new Bundle();
        for (OfferList.Row row : rows) {
            if (row.offer() == TradeTable.FOUND) OfferRow.drawFound(this, graphics, bundle, style, table.foundPicture(), table.foundWanted(), OfferList.ROW_X, row.y(), hoverTarget instanceof Target.Found);
            else OfferRow.of(table, row.offer()).draw(this, graphics, bundle, style, OfferList.ROW_X, row.y(), hoverTarget instanceof Target.Offer offer && offer.index() == row.offer());
        }
        bundle.draw(graphics);
        if (list.divider() >= 0) {
            graphics.fill(8, list.divider(), 94, list.divider() + 1, style.color(StyleColor.LINE_DARK));
            graphics.fill(8, list.divider() + 1, 94, list.divider() + 2, style.color(StyleColor.LINE_LIGHT));
            label(graphics, style, text("screen.wants"), 8, list.divider() + 4, 86);
        }
        graphics.pose().popPose();
        graphics.disableScissor();
        int offset = list.maxScroll() == 0 ? 0 : (scrollTrack() - SCROLLER_HEIGHT) * list.scroll() / list.maxScroll();
        graphics.blitSprite(style.sprite(list.maxScroll() == 0 ? StyleSprite.SCROLLER_DISABLED : StyleSprite.SCROLLER), SCROLLER_X, SCROLLER_Y + offset, SCROLLER_WIDTH, SCROLLER_HEIGHT);
    }

    private void table(GuiGraphics graphics, Style style, boolean given) {
        int tableX = given ? GIVE_X : GET_X;
        label(graphics, style, text(given ? "screen.give" : "screen.get"), tableX + 1, HEADING_Y + offsets.headings(), 71);
        slots(graphics, style, StyleSprite.SLOT, tableX, TABLE_Y, TABLE_COLUMNS, TABLE_PLACES / TABLE_COLUMNS);
        List<Entry> all = entries(given), shown = shown(all, given);
        TradePlan plan = table.plan();
        for (int i = 0; i < TABLE_PLACES; i++) {
            int x = tableX + i % TABLE_COLUMNS * 18, y = TABLE_Y + i / TABLE_COLUMNS * 18;
            if (i < shown.size()) {
                Entry entry = shown.get(i);
                boolean problem = entry.line() == plan.culprit() || !given && plan.reason() == TradeReason.INVENTORY_FULL;
                item(graphics, entry.stack(), entry.count(), problem ? ChatFormatting.RED : null, x + 1, y + 1);
            } else if (i == TABLE_PLACES - 1 && all.size() > TABLE_PLACES) {
                String more = "+" + (all.size() - shown.size());
                graphics.drawString(font, more, x + 9 - font.width(more) / 2, y + 5, style.color(StyleColor.FIELD_TEXT));
            }
        }
        if (hoverTarget instanceof Target.OnTable onTable && shown.contains(onTable.entry()) && onTable.entry().given() == given) {
            int i = shown.indexOf(onTable.entry());
            highlight(graphics, tableX + 1 + i % TABLE_COLUMNS * 18, TABLE_Y + 1 + i / TABLE_COLUMNS * 18);
        } else if (hoverTarget instanceof Target.More more && more.given() == given) {
            highlight(graphics, tableX + 1 + (TABLE_COLUMNS - 1) * 18, TABLE_Y + 19);
        }
    }

    private void settlement(GuiGraphics graphics, Style style) {
        TradePlan plan = table.plan();
        int bought = table.usual().boughtPercent(plan), sold = table.usual().soldPercent(plan);
        amount(graphics, style, "screen.bought", plan.bought(), BOUGHT_Y, StyleColor.FIELD_COST, bought, bought < 0, bought < 0 && table.hasSale());
        amount(graphics, style, "screen.sold", plan.sold(), SOLD_Y, StyleColor.FIELD_GAIN, sold, sold > 0, false);
        boolean pays = plan.balance().signum() < 0;
        amount(graphics, style, pays ? "screen.pay" : "screen.receive", pays ? plan.balance().negate() : plan.balance(), BALANCE_Y,
            plan.reason() == TradeReason.NOT_ENOUGH_MONEY || plan.reason() == TradeReason.FOUND_TOO_LITTLE || plan.isShort() && plan.balance().signum() == 0 ? StyleColor.FIELD_PROBLEM : plan.isShort() ? StyleColor.FIELD_SHORT : pays ? StyleColor.FIELD_TEXT : StyleColor.FIELD_PAYOUT, 0, false, false);
    }

    /** What stands before the last amount. If it is so high that there is no room for that, a shorter word. */
    private String balanceName(boolean pays, int room) {
        String key = pays ? "screen.pay.short" : "screen.receive.short";
        return font.width(text(key)) - 1 <= room ? key : "screen.total"; // the last column of a word is empty
    }

    /** The words for buying and selling, both short as soon as one of them has no room beside its amount. */
    private String sumName(String key) {
        for (String one : new String[] {"screen.bought", "screen.sold"}) {
            boolean cost = one.equals("screen.bought");
            if (font.width(text(one)) - 1 > SUM_WIDTH - 10 - Money.width(font, coins(cost ? table.plan().bought() : table.plan().sold(), cost))) return key + ".short";
        }
        return key;
    }

    /** In the sums nothing is rounded yet. The player never reads less to pay or more to get than it is. */
    private List<Money.Part> coins(Fraction value, boolean cost) {
        Currency currency = table.currency();
        return Money.parts(currency, currency.units(cost ? currency.roundedUp(value) : currency.roundedDown(value)));
    }

    /** One row; the percentage gets a sign behind the name if there is room, the hint explains it either way. */
    private void amount(GuiGraphics graphics, Style style, String key, Fraction value, int y, StyleColor color, int percent, boolean good, boolean sale) {
        if (table.currency().hasPurse()) {
            // The whole amount, whatever room it takes
            List<Money.Part> parts = coins(value, y == BOUGHT_Y);
            int x = SUM_X + 4, right = SUM_X + SUM_WIDTH - 4, room = right - Money.width(font, parts) - x;
            String name = fit(text(y == BALANCE_Y ? balanceName(key.equals("screen.pay"), room - 2) : sumName(key)), x, y, room - 1);
            boolean tight = room - font.width(name) < 3;
            int left = tight ? Money.rightTight(graphics, font, parts, right, y, style.color(color)) : Money.right(graphics, font, parts, right, y, style.color(color));
            graphics.drawString(font, name, x, y, style.color(StyleColor.FIELD_TEXT));
            badge(graphics, style, x + font.width(name) + 2, left, y, percent, good, sale);
            return;
        }
        String amount = Hints.worth(value);
        int right = SUM_X + SUM_WIDTH - 12, left = right - font.width(amount), x = SUM_X + 4;
        smallItem(graphics, EMERALD, right + 1, y - 1);
        graphics.drawString(font, amount, left, y, style.color(color));
        String name = fit(text(key), x, y, left - 2 - x);
        graphics.drawString(font, name, x, y, style.color(StyleColor.FIELD_TEXT));
        badge(graphics, style, x + font.width(name) + 2, left, y, percent, good, sale);
    }

    private static void badge(GuiGraphics graphics, Style style, int badge, int left, int y, int percent, boolean good, boolean sale) {
        if (percent == 0 || badge + Badge.width(percent) + 2 > left) return;
        if (sale) Badge.drawSale(graphics, style, badge, y, percent);
        else Badge.draw(graphics, style, badge, y, percent, good);
    }

    /** Does the small window of the purse lie at this place of the screen? */
    boolean isPurseAt(double mouseX, double mouseY) {
        return purse != null && purse.covers(mouseX, mouseY); // the game asks while the window is still being made
    }

    private boolean onBag(double x, double y) {
        return table.currency().hasPurse() && inside(x, y, BAG_X - 1, BAG_Y - 1, 18, 18);
    }

    /** The own money with coins: the purse that opens with a click, and what matters of the amount. The hint has all of it. */
    private void purse(GuiGraphics graphics, Style style, int y) {
        int right = MONEY_X + MONEY_WIDTH - 4;
        PurseWindow.bag(graphics, style, BAG_X, BAG_Y, purse.isOpen() || hoversBag);
        Money.right(graphics, font, Money.brief(font, table.currency(), table.currency().units(table.money()), right - BAG_X - 16), right, y, style.color(StyleColor.FIELD_TEXT));
    }

    private void money(GuiGraphics graphics, Style style) {
        if (table.currency().hasPurse()) {
            purse(graphics, style, MONEY_Y + (table.funds() == null ? 8 : 4));
            if (table.funds() != null) funds(graphics, style, table.funds());
            return;
        }
        long money = table.money().floor();
        String amount = font.width("" + money) <= MONEY_WIDTH - 25 ? "" + money : number(money);
        graphics.renderItem(EMERALD, MONEY_X + 3, MONEY_Y + 3);
        graphics.drawString(font, amount, MONEY_X + MONEY_WIDTH - 4 - font.width(amount), MONEY_Y + (table.funds() == null ? 7 : 4), style.color(StyleColor.FIELD_TEXT));
        if (table.funds() != null) funds(graphics, style, table.funds());
    }

    /** The money of the merchant, small below the own one. As soon as it is too little it is a sign. */
    private void funds(GuiGraphics graphics, Style style, Funds funds) {
        Component text = fundsText(funds);
        int right = MONEY_X + MONEY_WIDTH - 3, y = MONEY_Y + 14;
        boolean low = !funds.isEmpty() && table.plan().isShort();
        if (table.currency().hasPurse() && !funds.isEmpty() && TinyFont.canWrite(text("funds.label", "0").getString())) {
            coinFunds(graphics, style, funds, right, y, low);
            return;
        }
        if (funds.isEmpty() || low) {
            Badge.draw(graphics, font, style, right - Badge.width(font, text) + 1, y, text, low ? StyleColor.FUNDS_LOW : StyleColor.FUNDS_EMPTY, low ? StyleColor.FUNDS_LOW_TEXT : StyleColor.FUNDS_EMPTY_TEXT);
        } else if (TinyFont.canWrite(text.getString())) TinyFont.draw(graphics, text.getString(), right - 1 - TinyFont.width(text.getString()), y + 1, style.color(StyleColor.FUNDS_TEXT));
        else graphics.drawString(font, text, right - 1 - font.width(text), y, style.color(StyleColor.FUNDS_TEXT), false);
    }

    /** Only what is left, with coins as small as the font. The word goes first if there is no room for both. */
    private void coinFunds(GuiGraphics graphics, Style style, Funds funds, int right, int y, boolean low) {
        Currency currency = table.currency();
        List<Money.Part> parts = Money.parts(currency, currency.units(currency.roundedDown(funds.money())));
        String label = text("funds.label", "").getString().strip();
        int room = right - BAG_X - 17, width = Money.tinyWidth(parts), all = TinyFont.width(label) + 3 + width;
        if (all > room) {
            label = "";
            all = width;
        }
        int x = right - 1 - all;
        boolean sign = low && style.color(StyleColor.FUNDS_LOW) >>> 24 != 0;
        if (sign) {
            graphics.fill(x - 2, y - 1, right + 1, y + 8, style.color(StyleColor.BADGE_BORDER));
            graphics.fill(x - 1, y, right, y + 7, style.color(StyleColor.FUNDS_LOW));
        }
        int color = style.color(low ? StyleColor.FUNDS_LOW_TEXT : StyleColor.FUNDS_TEXT);
        if (!label.isEmpty()) TinyFont.draw(graphics, label, x, y + 1, color);
        Money.tiny(graphics, parts, right - 1 - width, y + 1, color);
    }

    /** "Funds 60/64", or only the first number if both have no room. */
    private Component fundsText(Funds funds) {
        if (funds.isNone()) return text("funds.label.none");
        if (funds.isEmpty()) return text("funds.label.empty");
        String now = number(funds.money().floor());
        Component both = text("funds.label", now + "/" + number(funds.full().floor()));
        return Badge.width(font, both) <= FUNDS_WIDTH ? both : text("funds.label", now);
    }

    /** What lies on the table is pale, of a part of a stack the rest is shown. Other mods draw their own slots with this too (Trash Slot). */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.x == HIDDEN) return;
        int i = slot.container == minecraft.player.getInventory() ? slot.getContainerSlot() : -1;
        Demand demand = i >= 0 && i < demands.length ? demands[i] : null;
        if (demand == null || !slot.hasItem()) {
            super.renderSlot(graphics, slot);
            return;
        }
        ItemStack left = table.left(i);
        boolean large = isLarge(slot);
        if (left.isEmpty()) {
            super.renderSlot(graphics, slot);
            offered(graphics, Styles.active(), slot.x, slot.y, large);
            return;
        }
        renderSlot(graphics, slot, left.getCount());
        boolean hovered = large || hoverTarget instanceof Target.Stack stack && stack.slot() == slot; // whatever the mouse is on can be seen well
        if (isFramed(i, demand) && !large) frame(graphics, Styles.active(), slot.x, slot.y);
        if (isLockedBox(i)) {
            if (large) lock(graphics, Styles.active(), slot.x, slot.y);
            else locked(graphics, Styles.active(), slot.x, slot.y);
        } else if (shownWanted() >= 0) {
            if (!hovered && !isFramed(i, demand)) dim(graphics, Styles.active(), slot.x, slot.y);
        } else if (showsFound() && demand.found()) worth(graphics, Styles.active(), table.worth(left), slot.x, slot.y);
        else if (!hovered && (showsFound() || demand.isEmpty() && table.currency().coin(left) == null && !ClientMystery.isFresh(i, left))) dim(graphics, Styles.active(), slot.x, slot.y);
        if (picked != null && picked.slot() == i && !large) highlight(graphics, slot.x, slot.y);
    }

    /** Fits the row the player looks at, or is worth something as a found item. */
    private boolean isFramed(int slot, Demand demand) {
        return !isLockedBox(slot) && (shownWanted() >= 0 ? demand.offers().contains(shownWanted()) : showsFound() && demand.found());
    }

    @Override
    void frameBehind(GuiGraphics graphics, Slot slot) {
        int i = slot.container == minecraft.player.getInventory() ? slot.getContainerSlot() : -1;
        if (i >= 0 && i < demands.length && demands[i] != null && !table.left(i).isEmpty() && isFramed(i, demands[i])) graphics.renderOutline(slot.x - 1, slot.y - 1, 18, 18, Styles.active().color(StyleColor.VALUE_FRAME));
    }

    /** What one piece brings, in place of the number of pieces. Below one emerald with a decimal, never more than it really is. */
    private void worth(GuiGraphics graphics, Style style, Worth worth, int x, int y) {
        Fraction value = worth.value();
        if (table.currency().hasPurse()) {
            coinWorth(graphics, style, worth, x, y);
            return;
        }
        int color = style.color(worth.more() ? StyleColor.BADGE_SALE : StyleColor.VALUE_TEXT);
        String number = value.compareTo(Fraction.of(1)) >= 0 ? number(value.floor()) : text("money.decimal", 0, value.times(10).floor()).getString();
        boolean small = font.width(number) > 16;
        int width = small ? TinyFont.width(number) + 1 : font.width(number);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 350); // over the number of the game
        Bundle.areas(graphics, () -> {
            graphics.fill(x + 15 - width, y + (small ? 9 : 7), x + 16, y + 16, style.color(StyleColor.VALUE_BACK));
            if (small) TinyFont.draw(graphics, number, x + 16 - width, y + 10, color);
            else graphics.drawString(font, number, x + 16 - width, y + 8, color, false);
        });
        graphics.pose().popPose();
    }

    /** With coins: how many of the largest one, the tooltip has all of it. */
    private void coinWorth(GuiGraphics graphics, Style style, Worth worth, int x, int y) {
        Currency currency = table.currency();
        List<Money.Part> parts = Money.parts(currency, currency.units(currency.roundedDown(worth.value()))).subList(0, 1);
        int width = Money.tinyWidth(parts) + 1;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 350); // over the number of the game
        Bundle.areas(graphics, () -> {
            graphics.fill(x + 15 - width, y + 9, x + 16, y + 16, style.color(StyleColor.VALUE_BACK));
            Money.tiny(graphics, parts, x + 16 - width, y + 10, style.color(worth.more() ? StyleColor.BADGE_SALE : StyleColor.VALUE_TEXT));
        });
        graphics.pose().popPose();
    }

    // ---------------------------------------------------------------- tooltips

    private void tooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (scrolling) return;
        int x = mouseX - left, y = mouseY - top;
        if (purse.covers(mouseX, mouseY)) {
            purse.drawHint(graphics, mouseX, mouseY);
            return;
        }
        if (clickProblem != null) {
            hint(graphics, List.of(bad(clickProblem)), mouseX, mouseY);
            return;
        }
        switch (hoverTarget) {
            case Target.Stack stack -> renderTooltip(graphics, mouseX, mouseY); // the one of the game
            case Target.Offer offer when table.isWanted(offer.index()) -> wantedHint(graphics, offer.index(), mouseX, mouseY);
            case Target.Offer offer when !onItem(x) -> priceTag(graphics, offerTag(offer.index()), mouseX, mouseY, height);
            case Target.Offer offer -> itemTooltip(graphics, displaySlot, shownItemAt(mouseX, mouseY).orElse(null), mouseX, mouseY);
            case Target.OnTable onTable -> itemTooltip(graphics, displaySlot, shownItemAt(mouseX, mouseY).orElse(null), mouseX, mouseY);
            case Target.More more -> hint(graphics, Hints.more(more.hidden()), mouseX, mouseY);
            case Target.Found found -> foundHint(graphics, mouseX, mouseY);
            case null -> {
                if (tagAt(x, y) instanceof PriceTag amount) priceTag(graphics, amount, mouseX, mouseY, height);
                else hint(graphics, fieldHint(x, y, mouseX, mouseY), mouseX, mouseY);
            }
        }
    }

    /** Above the inventory, there the player sees which items fit. */
    private void wantedHint(GuiGraphics graphics, int offer, int mouseX, int mouseY) {
        priceTag(graphics, offerTag(offer), mouseX, mouseY, Math.min(mouseY - 12, top + INVENTORY_Y - 14));
    }

    /** Only made anew if anything on it could be different. */
    private PriceTag offerTag(int offer) {
        return tag(Arrays.asList(offer, table.version(), hoverAttempt, priceReasons(), wantedPinned == offer, table.refill(), table.sales(), table.trader(), Language.getInstance()),
            () -> OfferTag.of(this, table, offer, hoverAttempt, priceReasons(), wantedPinned == offer));
    }

    @Nullable
    private PriceTag tag(List<Object> about, Supplier<PriceTag> made) {
        if (!about.equals(tagAbout)) {
            tag = made.get();
            tagAbout = about;
        }
        return tag;
    }

    /** At the two amounts of the settlement that can be higher or lower than usual. */
    @Nullable
    @Override
    PriceTag tagAt(int x, int y) {
        for (boolean buying : new boolean[] {true, false}) {
            if (inside(x, y, SUM_X, (buying ? BOUGHT_Y : SOLD_Y) - 2, SUM_WIDTH, 12)) return tag(Arrays.asList(buying, table.version(), priceReasons(), Language.getInstance()), () -> OfferTag.change(this, table, buying, priceReasons()));
        }
        return null;
    }

    private void foundHint(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>(Hints.wantedToday(table.foundWanted()));
        if (lines.isEmpty()) lines.add(text("screen.found"));
        lines.addAll(List.of(muted(text("hint.found")), muted(text(pickedFor(TradeTable.FOUND) != null ? "hint.click" : foundPinned ? "hint.found.hide" : "hint.found.show"))));
        aboveInventory(graphics, lines, mouseX, mouseY);
    }

    /** Above the row and the inventory: the items there are what the player wants to see. */
    private void aboveInventory(GuiGraphics graphics, List<Component> text, int mouseX, int mouseY) {
        List<Component> lines = Hints.wrap(text, mouseX, width);
        int bottom = top + INVENTORY_Y - 14, height = lines.size() * 10 + 2;
        graphics.renderComponentTooltip(font, lines, mouseX, Math.min(mouseY - 12, bottom) - height + 12);
    }

    /** The item tooltip of the game. What the merchant pays for a found item stands below it, only here and nowhere else, and own lines of a trader file for these goods. */
    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = super.getTooltipFromContainerItem(stack);
        boolean own = hoveredSlot != null && (hoveredSlot == displaySlot ? hoverTarget instanceof Target.OnTable onTable && onTable.entry().given() : hoveredSlot.container == minecraft.player.getInventory());
        Worth worth = own ? table.worth(stack) : null;
        if (worth != null) {
            lines = new ArrayList<>(lines);
            lines.add(text("tooltip.value", Hints.worthEmeralds(worth.value())).withColor(worth.more() ? SALE_COLOR : VALUE_COLOR));
        }
        int offer = hoveredSlot != displaySlot ? -1 : hoverTarget instanceof Target.Offer row ? row.index() : hoverTarget instanceof Target.OnTable onTable ? onTable.entry().offer() : -1;
        if (offer < 0 || table.info(offer).lines().isEmpty()) return lines;
        lines = new ArrayList<>(lines);
        lines.addAll(table.info(offer).lines());
        return lines;
    }

    private Set<PriceReason> priceReasons() {
        return state == null ? Set.of() : state.prices();
    }

    /** The mouse is still on the button of the trade that was just made: that the table is empty now is no news, and the hint would cover the list. */
    private boolean isResting() {
        if (restingAt == null) return false;
        if (table.isEmpty() && Math.hypot(ItemLists.mouseX() - restingAt[0], ItemLists.mouseY() - restingAt[1]) < 1) return true;
        restingAt = null;
        return false;
    }

    /** Buttons, amounts and names, null if there is nothing to say. */
    @Nullable
    private List<Component> fieldHint(int x, int y, int mouseX, int mouseY) {
        if (inside(x, y, TRADE_X, BUTTON_Y, TRADE_WIDTH, BUTTON_HEIGHT)) {
            if (refusal != null) return List.of(bad(Hints.message(table, refusal)));
            if (waitingTicks > WAITING_TICKS) return List.of(muted(text(table.isStall() ? "shop.hint.waiting" : "hint.waiting")));
            if (isResting()) return null;
            if (!table.plan().reason().ok()) return Hints.blocked(table);
            if (!hand.isEmpty()) return List.of(bad(TradeReason.ITEM_AT_MOUSE.message()));
            return Hints.trade(table, isAsked());
        }
        if (inside(x, y, CLEAR_X, BUTTON_Y, CLEAR_WIDTH, BUTTON_HEIGHT)) {
            return table.isEmpty() ? List.of(clear.getMessage(), muted(text("hint.table_empty"))) : List.of(clear.getMessage());
        }
        for (HeaderButton which : places) {
            StyledButton button = button(which);
            if (!button.visible || !inside(x, y, button.getX() - left, HEADER_Y, HEADER_SIZE, HEADER_SIZE)) continue;
            return List.of(button.getMessage(), muted(text(switch (which) {
                case STALL -> table.isStall() ? "shop.hint.keep" : "shop.hint.keep_worker";
                case REROLL -> "hint.reroll";
                case EDIT -> "editor.open.hint";
            })));
        }
        if (inside(x, y, SUM_X, BALANCE_Y - 2, SUM_WIDTH, 12) && table.plan().reason().ok() && !table.foundUses().isEmpty() && table.plan().sold().denominator() != 1) return List.of(muted(text("hint.found_rounded")));
        if (onBag(x, y)) return Hints.bag();
        if (isOnGiven(x, y)) return List.of(muted(text(hand.isEmpty() ? "hint.give" : "hint.give.all")), muted(text(hand.isEmpty() ? "hint.give.drop" : "hint.give.step")));
        if (inside(x, y, MONEY_X, MONEY_Y, MONEY_WIDTH, MONEY_HEIGHT)) return Hints.money(table);
        Header header = header();
        if (header.width > 0 && inside(x, y, header.days - 2, EXPERIENCE_Y - 2, header.width + 4, EXPERIENCE_HEIGHT + 4)) return Hints.regular(regular());
        if (showsExperience() && inside(x, y, header.experience, EXPERIENCE_Y - 1, header.bar, EXPERIENCE_HEIGHT + 2)) {
            int from = VillagerData.getMinXpPerLevel(menu.getTraderLevel());
            Component experience = text("hint.experience", menu.getTraderXp() - from, VillagerData.getMaxXpPerLevel(menu.getTraderLevel()) - from);
            return table.experience() > 0 ? List.of(experience, muted(text("hint.experience_gain", table.experience()))) : List.of(experience);
        }
        if (!menu.showProgressBar() && state != null && state.level() > 0 && inside(x, y, 8, 7, Math.min(font.width(name()), headerEnd() - 9), 10)) return List.of(name(), muted(text("hint.learns_in_shop")));
        Skin skin = ClientStall.skin(menu).map(Skins::get).orElse(null);
        if (skin != null && inside(x, y, 8, 7, Math.min(font.width(name()), headerEnd() - 9), 10)) {
            boolean everybody = skin.done().equals(text("skin.hint.always"));
            return List.of(name(), muted(everybody ? text("skin.item", skin.name()) : text("skin.of_shop", skin.name(), skin.done())));
        }
        if (search.isMouseOver(mouseX, mouseY) && list.rows().isEmpty() && !search.getValue().isBlank()) return List.of(bad(text("hint.nothing_found")));
        return shortenedAt(x, y);
    }
}
