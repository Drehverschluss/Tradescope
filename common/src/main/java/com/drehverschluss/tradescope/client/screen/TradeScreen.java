package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientTrading;
import com.drehverschluss.tradescope.client.TradeTable.Attempt;
import com.drehverschluss.tradescope.client.TradeTable.Demand;
import com.drehverschluss.tradescope.client.TradeTable.Entry;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.network.TraderState;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trade.PriceComparison;
import com.drehverschluss.tradescope.trade.PriceReason;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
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
 * The trade window: buy on the left, sell below, the table on the right. It uses the vanilla menu but never moves an item
 * itself, everything on the table is only a note until the server settles the trade. Item tooltips are those of the game,
 * the {@link Hints} of Tradescope only appear where no item is. All places are relative to the window and the same in every
 * style. A style may put a frame around the window: for the game and other mods the frame is a part of the window
 * ({@code leftPos}, {@code imageWidth}), so nothing covers it and a click on it is no click outside.
 */
public class TradeScreen extends AbstractContainerScreen<MerchantMenu> {
    static final int WIDTH = 280, HEIGHT = 186;
    /** Ticks without an answer of the server before a hint mentions it. */
    private static final int WAITING_TICKS = 10;
    /** Ticks on an item of the inventory before the list moves to its offer. */
    private static final int POINTING_TICKS = 6;
    /** Ticks an item on the table may be missing: when another mod sorts, the slots arrive one by one. */
    private static final int MISSING_TICKS = 10;
    /** How long the notice above the window stays. */
    private static final int NOTICE_TICKS = 80;
    static final int GIVE_X = 110, GET_X = 200, TABLE_Y = 32, TABLE_COLUMNS = 4, TABLE_PLACES = 8;
    private static final int SUM_X = 110, SUM_Y = 71, SUM_WIDTH = 94, BOUGHT_Y = SUM_Y + 4, SOLD_Y = SUM_Y + 16, BALANCE_Y = SUM_Y + 32;
    static final int TRADE_X = 206, CLEAR_X = 255, BUTTON_Y = 71, TRADE_WIDTH = 47, CLEAR_WIDTH = 17, BUTTON_HEIGHT = 18;
    private static final int REROLL_X = 258, REROLL_Y = 5, REROLL_SIZE = 14;
    static final int INVENTORY_X = 110, INVENTORY_Y = 126;
    private static final int MONEY_X = 206, MONEY_Y = 91, MONEY_WIDTH = 66, MONEY_HEIGHT = 23;
    private static final int EXPERIENCE_X = 104, EXPERIENCE_MAX_X = 152, EXPERIENCE_Y = 9, EXPERIENCE_WIDTH = 102, EXPERIENCE_HEIGHT = 5;
    static final int SEARCH_X = 47, SEARCH_Y = 20, SEARCH_WIDTH = 53, SEARCH_HEIGHT = 12, HEADING_Y = 22;
    static final int SCROLLER_X = 97, SCROLLER_Y = 35, SCROLLER_WIDTH = 6, SCROLLER_HEIGHT = 27, SCROLL_TRACK = 143;
    private static final int LOCK_WIDTH = 8, LOCK_HEIGHT = 9;
    private static final int HIDDEN = -10000;
    private static final ItemStack EMERALD = new ItemStack(Items.EMERALD);

    /** What the mouse is on. */
    private sealed interface Target {
        record Offer(int index) implements Target {}
        record OnTable(Entry entry) implements Target {}
        /** The last place of a table with more items than places: turns the page. */
        record More(boolean given, List<Entry> hidden) implements Target {}
        record Stack(Slot slot) implements Target {}
    }

    private final TradeTable table = new TradeTable();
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
    /** A short message above the window, for example that an item on the table is gone. */
    @Nullable
    private Component notice;
    private int noticeTicks, missingTicks;

    private Target hoverTarget;
    /** What a simple click on an offer would do. Holding a key changes nothing, other mods use Shift, Ctrl and Alt for their tooltips. */
    @Nullable
    private Attempt hoverAttempt;
    private int hoverVersion;
    /** Why the last click did nothing. It replaces the item tooltip until the mouse leaves the place. */
    @Nullable
    private Component clickProblem;
    /** Offers that take the item of the inventory under the mouse. */
    private Set<Integer> pointedOffers = Set.of();
    private int pointingTicks;
    /** Goods and items on the table are in no real slot. This one stands for them, but only while their tooltip is drawn. */
    @Nullable
    private Slot displaySlot;
    private boolean scrolling;
    /** Names that did not fit; the hint shows them in full. */
    private final List<Shortened> shortened = new ArrayList<>();

    private record Shortened(int x, int y, int width, Component full) {}

    /** The upper left corner of the window inside the frame, on the screen. */
    private int left, top;
    private int margin;
    private Style.Offsets offsets;
    private SearchBox search;
    private StyledButton trade, clear, reroll;

    public TradeScreen(MerchantMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        margin = Styles.active().background().margin();
        offsets = Styles.active().offsets();
        imageWidth = WIDTH + 2 * margin;
        imageHeight = HEIGHT + 2 * margin;
        super.init();
        left = leftPos + margin;
        top = topPos + margin;
        for (Slot slot : menu.slots) {
            int i = slot.container == minecraft.player.getInventory() ? slot.getContainerSlot() - Inventory.getSelectionSize() : -1;
            slot.x = i < 0 ? HIDDEN : margin + INVENTORY_X + 1 + i % 9 * 18;
            slot.y = i < 0 ? HIDDEN : margin + INVENTORY_Y + 1 + i / 9 * 18;
        }
        search = addRenderableWidget(new SearchBox(font, left + SEARCH_X, top + SEARCH_Y + offsets.search(), SEARCH_WIDTH, SEARCH_HEIGHT, search));
        search.setResponder(value -> {
            list.search(value);
            list.scrollTo(0);
            showNothingFound();
        });
        showNothingFound();
        trade = addRenderableWidget(new StyledButton(left + TRADE_X, top + BUTTON_Y, TRADE_WIDTH, BUTTON_HEIGHT, text("screen.trade"), null, 0, this::trade));
        clear = addRenderableWidget(new StyledButton(left + CLEAR_X, top + BUTTON_Y, CLEAR_WIDTH, BUTTON_HEIGHT, text("screen.clear"), StyleSprite.ICON_CLEAR, 6, table::clear));
        reroll = addRenderableWidget(new StyledButton(left + REROLL_X, top + REROLL_Y, REROLL_SIZE, REROLL_SIZE, text("screen.reroll"), StyleSprite.ICON_REROLL, 8, () -> ClientTrading.reroll(menu)));
        sync();
    }

    private void showNothingFound() {
        search.setNothingFound(list.rows().isEmpty() && !search.getValue().isBlank());
    }

    /** Another style can have another frame. Everything is placed again like after a change of the window size, also what other mods added. */
    private void followStyle() {
        Style style = Styles.active();
        if (style.background().margin() != margin || !style.offsets().equals(offsets)) resize(minecraft, width, height);
    }

    // ---------------------------------------------------------------- state

    private void trade() {
        if (!table.isComplete() || !table.plan().reason().ok() || ClientTrading.isWaiting(menu)) return;
        refusal = null;
        ClientTrading.trade(menu, table.lines());
    }

    /** Takes over what the server sent and what changed in the inventory. Must run before anything uses an offer. */
    private void sync() {
        TraderState answer = ClientTrading.state(menu).orElse(null);
        if (answer != state) {
            boolean settled = answer != null && answer.revision() > (state == null ? 0 : state.revision());
            state = answer;
            if (settled) table.clear();
            if (answer != null && !answer.reason().ok()) refuse(answer.reason());
            else if (answer != null && !answer.update()) refusal = null;
        }
        MerchantOffers before = table.offers();
        if (!table.update(menu.getOffers(), state == null ? Map.of() : state.infos(), minecraft.player.getInventory().items, minecraft.player.registryAccess()) && refusal == null) refuse(TradeReason.OFFERS_CHANGED);
        if (table.offers() != before) {
            if (refusal != null && table.isEmpty()) refusalVersion = -1; // the new offers can come twice, the reason has to stay
            hoverTarget = null; // the same place may be another offer now
            list.offersChanged(search.getValue());
            showNothingFound();
        }
        if (demandsVersion != table.version()) {
            demandsVersion = table.version();
            for (int i = Inventory.getSelectionSize(); i < demands.length; i++) demands[i] = table.demand(i);
        }
        if (refusal != null && refusalVersion < 0) refusalVersion = table.version();
        if (refusalVersion != table.version()) refusal = null;

        boolean waiting = ClientTrading.isWaiting(menu);
        trade.active = !waiting && table.isComplete() && table.plan().reason().ok();
        clear.active = !table.isEmpty();
        TradeReason mayReroll = state == null ? TradeReason.REROLL_DISABLED : state.reroll();
        reroll.visible = switch (mayReroll) {
            case REROLL_DISABLED, REROLL_EXCLUDED, REROLL_NOT_VILLAGER, MENU_CLOSED -> false; // never possible with this merchant
            default -> true;
        };
        reroll.active = !waiting && mayReroll.ok();
    }

    private void refuse(TradeReason reason) {
        refusal = reason;
        refusalVersion = -1; // the version the table has after this update
        play(SoundEvents.VILLAGER_NO);
    }

    private void play(SoundEvent sound) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        sync();
        waitingTicks = ClientTrading.isWaiting(menu) ? waitingTicks + 1 : 0;
        // After a trade the slots arrive before the answer, that is no reason to clear anything.
        missingTicks = table.isComplete() || waitingTicks > 0 ? 0 : missingTicks + 1;
        if (missingTicks >= MISSING_TICKS) {
            notice = text("hint.gone", table.dropMissing().getHoverName());
            noticeTicks = NOTICE_TICKS;
            sync();
        }
        if (noticeTicks > 0 && --noticeTicks == 0) notice = null;
        if (hoverTarget instanceof Target.Stack && !pointedOffers.isEmpty() && ++pointingTicks == POINTING_TICKS && !list.anyInSight(pointedOffers)) list.glideTo(pointedOffers);
    }

    // ---------------------------------------------------------------- mouse and keys

    private static boolean inside(double x, double y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    /** Coordinates relative to the window. */
    @Nullable
    private Target targetAt(double x, double y) {
        Optional<OfferList.Row> row = list.rowAt(x, y);
        if (row.isPresent()) return new Target.Offer(row.get().offer());
        for (boolean given : new boolean[] {true, false}) {
            int tableX = given ? GIVE_X : GET_X;
            if (!inside(x, y, tableX, TABLE_Y, TABLE_COLUMNS * 18, 36)) continue;
            int place = (int) (x - tableX) / 18 + (int) (y - TABLE_Y) / 18 * TABLE_COLUMNS;
            List<Entry> all = entries(given), shown = shown(all, given);
            if (place < shown.size()) return new Target.OnTable(shown.get(place));
            return all.size() > TABLE_PLACES && place == TABLE_PLACES - 1 ? new Target.More(given, all.stream().filter(entry -> !shown.contains(entry)).toList()) : null;
        }
        for (Slot slot : menu.slots) {
            if (inside(x, y, slot.x - margin - 1, slot.y - margin - 1, 18, 18)) return table.left(slot.getContainerSlot()).isEmpty() ? null : new Target.Stack(slot);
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

    private Attempt attempt(Target target, boolean most) {
        return switch (target) {
            case Target.Offer offer -> most ? table.most(offer.index(), null) : table.one(offer.index(), null);
            case Target.Stack stack -> table.use(stack.slot().getContainerSlot(), demands[stack.slot().getContainerSlot()], most);
            default -> null;
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        sync();
        if (getFocused() != null && !getFocused().isMouseOver(mouseX, mouseY)) setFocused(null);
        double x = mouseX - left, y = mouseY - top;
        if (button == 0 && list.maxScroll() > 0 && inside(x, y, SCROLLER_X, SCROLLER_Y, SCROLLER_WIDTH, SCROLL_TRACK)) {
            scrolling = true;
            dragScroller(y);
            return true;
        }
        Target target = targetAt(x, y);
        if (target != null) {
            if (button == 0) click(target);
            return true;
        }
        super.mouseClicked(mouseX, mouseY, button);
        if (getFocused() != search) setFocused(null); // or Enter would press the button again
        return true;
    }

    private void click(Target target) {
        switch (target) {
            case Target.OnTable onTable -> table.takeBack(onTable.entry(), hasShiftDown());
            case Target.More more -> page[more.given() ? 0 : 1]++;
            default -> {
                hover(target);
                Attempt attempt = attempt(target, hasShiftDown());
                clickProblem = attempt != null && attempt.reason().ok() ? null : attempt != null ? Hints.refused(table, attempt) : noUse(((Target.Stack) target).slot().getContainerSlot());
                if (clickProblem != null) return;
                table.put(attempt);
            }
        }
        play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    /** Why a click on this item of the inventory has nothing to do. */
    private Component noUse(int slot) {
        if (table.currency().isMoney(table.left(slot))) return text("hint.is_money");
        if (demands[slot].isEmpty()) {
            return demands[slot].closed().isEmpty() ? text("hint.not_wanted")
                : demands[slot].closed().stream().flatMap(offer -> table.info(offer).lock().stream()).findFirst().orElse(TradeReason.SOLD_OUT.message());
        }
        return text("hint.choose");
    }

    private void dragScroller(double y) {
        double share = (y - SCROLLER_Y - SCROLLER_HEIGHT / 2.0) / (SCROLL_TRACK - SCROLLER_HEIGHT);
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
        if (inside(mouseX - left, mouseY - top, 0, 0, SCROLLER_X + SCROLLER_WIDTH + 1, HEIGHT)) list.scrollBy(scrollY);
        return true;
    }

    /** Clicks, dragging, number keys, the drop key and other mods all end up here. This window never moves an item. */
    @Override
    protected void slotClicked(Slot slot, int slotId, int mouseButton, ClickType type) {}

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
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
        super.render(graphics, mouseX, mouseY, partialTick);
        if (notice != null) graphics.drawCenteredString(font, notice.copy().withStyle(ChatFormatting.RED), width / 2, topPos - 12, 0xFFFFFFFF);
        tooltip(graphics, mouseX, mouseY);
    }

    private void hover(@Nullable Target target) {
        boolean same = Objects.equals(target, hoverTarget);
        if (same && hoverVersion == table.version()) return;
        if (!same) {
            clickProblem = null;
            pointingTicks = 0;
            displaySlot = switch (target) {
                case Target.Offer offer -> new DisplaySlot(OfferRow.of(table, offer.index()).item(), HIDDEN, HIDDEN);
                case Target.OnTable onTable -> new DisplaySlot(onTable.entry().stack(), HIDDEN, HIDDEN);
                case null, default -> null;
            };
        }
        hoverTarget = target;
        hoverVersion = table.version();
        hoverAttempt = target instanceof Target.Offer ? attempt(target, false) : null;
        pointedOffers = target instanceof Target.Stack stack ? demands[stack.slot().getContainerSlot()].offers() : Set.of();
    }

    /** An item and its place, relative to the upper left corner of the frame like the places of slots. */
    public record ShownItem(ItemStack stack, int x, int y) {}

    /** Goods or an item on the table at this place of the screen. The items of the inventory are in real slots. */
    public Optional<ShownItem> shownItemAt(double mouseX, double mouseY) {
        double x = mouseX - left, y = mouseY - top;
        return switch (targetAt(x, y)) {
            case Target.Offer offer when onItem(x) -> list.rowAt(x, y).map(row -> new ShownItem(OfferRow.of(table, offer.index()).item(), margin + OfferList.ROW_X + 1, margin + row.y() + 1 - list.scroll()));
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
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        Style style = Styles.active();
        shortened.clear();
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        background(graphics, style, style.background().linear());
        header(graphics, style);
        offers(graphics, style);
        table(graphics, style, true);
        table(graphics, style, false);
        settlement(graphics, style);
        money(graphics, style);
        label(graphics, style, text("screen.sell"), INVENTORY_X + 1, INVENTORY_Y - 9 + offsets.headings(), 160);
        slots(graphics, style, StyleSprite.SLOT, INVENTORY_X, INVENTORY_Y, 9, 3);
        graphics.pose().popPose();
    }

    /** The picture of the style with its frame. The origin is the corner of the window inside the frame. */
    static void background(GuiGraphics graphics, Style style, boolean smooth) {
        Style.Picture picture = style.background();
        Minecraft.getInstance().getTextureManager().getTexture(picture.texture()).setFilter(smooth, false);
        graphics.blit(picture.texture(), -picture.margin(), -picture.margin(), WIDTH + 2 * picture.margin(), HEIGHT + 2 * picture.margin(), 0, 0, 1, 1, 1, 1);
    }

    /** Empty places; nothing if the background of the style already shows them. */
    static void slots(GuiGraphics graphics, Style style, StyleSprite part, int x, int y, int columns, int rows) {
        ResourceLocation sprite = style.sprite(part);
        if (sprite == null) return;
        for (int i = 0; i < columns * rows; i++) graphics.blitSprite(sprite, x + i % columns * 18, y + i / columns * 18, 18, 18);
    }

    /** Text that is shortened if it does not fit; the whole text is in the hint then. */
    private void label(GuiGraphics graphics, Style style, Component text, int x, int y, int width) {
        graphics.drawString(font, fit(text, x, y, width), x, y, style.color(StyleColor.TEXT), style.textShadow());
    }

    private String fit(Component text, int x, int y, int width) {
        String whole = text.getString();
        if (font.width(whole) <= width) return whole;
        shortened.add(new Shortened(x, y, width, text));
        return font.plainSubstrByWidth(whole, width - font.width("...")) + "...";
    }

    private boolean showsExperience() {
        return menu.showProgressBar() && VillagerData.canLevelUp(menu.getTraderLevel());
    }

    private Component name() {
        int level = menu.getTraderLevel();
        return menu.showProgressBar() && level >= VillagerData.MIN_VILLAGER_LEVEL && level <= VillagerData.MAX_VILLAGER_LEVEL
            ? Component.translatable("merchant.title", title, Component.translatable("merchant.level." + level)) : title;
    }

    /** Next to the name, further right if the name is long. */
    private int experienceX() {
        return Mth.clamp(8 + font.width(name()) + 6, EXPERIENCE_X, EXPERIENCE_MAX_X);
    }

    private void header(GuiGraphics graphics, Style style) {
        int x = experienceX();
        label(graphics, style, name(), 8, 8, (showsExperience() ? x : REROLL_X) - 4 - 8);
        if (!showsExperience()) return;
        int from = VillagerData.getMinXpPerLevel(menu.getTraderLevel()), needed = VillagerData.getMaxXpPerLevel(menu.getTraderLevel()) - from;
        int now = Mth.clamp(EXPERIENCE_WIDTH * (menu.getTraderXp() - from) / needed, 0, EXPERIENCE_WIDTH);
        int then = Mth.clamp(EXPERIENCE_WIDTH * (menu.getTraderXp() + table.experience() - from) / needed, now, EXPERIENCE_WIDTH);
        graphics.blitSprite(style.sprite(StyleSprite.EXPERIENCE_BACKGROUND), x, EXPERIENCE_Y, EXPERIENCE_WIDTH, EXPERIENCE_HEIGHT);
        experience(graphics, style.sprite(StyleSprite.EXPERIENCE), x, 0, now);
        experience(graphics, style.sprite(StyleSprite.EXPERIENCE_GAIN), x, now, then);
    }

    private static void experience(GuiGraphics graphics, ResourceLocation sprite, int x, int from, int to) {
        if (to > from) graphics.blitSprite(sprite, EXPERIENCE_WIDTH, EXPERIENCE_HEIGHT, from, 0, x + from, EXPERIENCE_Y, to - from, EXPERIENCE_HEIGHT);
    }

    private void offers(GuiGraphics graphics, Style style) {
        label(graphics, style, text(list.startsWithGoods() ? "screen.buy" : "screen.wants"), 8, HEADING_Y + offsets.headings(), 38);
        graphics.enableScissor(left + OfferList.X, top + OfferList.Y, left + OfferList.X + OfferList.WIDTH, top + OfferList.Y + OfferList.HEIGHT);
        graphics.pose().pushPose();
        graphics.pose().translate(0, -list.scroll(), 0);
        for (OfferList.Row row : list.rows()) {
            int y = row.y() - list.scroll();
            if (y > OfferList.Y + OfferList.HEIGHT || y + OfferRow.HEIGHT < OfferList.Y) continue;
            boolean hovered = hoverTarget instanceof Target.Offer offer && offer.index() == row.offer();
            OfferRow.of(table, row.offer()).draw(this, graphics, style, OfferList.ROW_X, row.y(), pointedOffers.contains(row.offer()), hovered);
        }
        if (list.divider() >= 0) {
            graphics.fill(8, list.divider(), 94, list.divider() + 1, style.color(StyleColor.LINE_DARK));
            graphics.fill(8, list.divider() + 1, 94, list.divider() + 2, style.color(StyleColor.LINE_LIGHT));
            label(graphics, style, text("screen.wants"), 8, list.divider() + 4, 86);
        }
        graphics.pose().popPose();
        graphics.disableScissor();
        int offset = list.maxScroll() == 0 ? 0 : (SCROLL_TRACK - SCROLLER_HEIGHT) * list.scroll() / list.maxScroll();
        graphics.blitSprite(style.sprite(list.maxScroll() == 0 ? StyleSprite.SCROLLER_DISABLED : StyleSprite.SCROLLER), SCROLLER_X, SCROLLER_Y + offset, SCROLLER_WIDTH, SCROLLER_HEIGHT);
    }

    /** Item with half its size, without number and without what other mods draw behind items in slots. */
    static void smallItem(GuiGraphics graphics, ItemStack stack, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(0.5F, 0.5F, 1);
        graphics.renderItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    /**
     * The one place that draws items with 16 x 16 pixels. The game itself does it, in the same way as for the slots of every
     * inventory, so whatever other mods draw there (the rarity colors of RarityCore) looks the same here.
     *
     * @param color color of the number, null for the usual one
     */
    void item(GuiGraphics graphics, ItemStack stack, long count, @Nullable ChatFormatting color, int x, int y) {
        boolean ownNumber = color != null || count >= 1000;
        super.renderSlot(graphics, new DisplaySlot(stack.copyWithCount(ownNumber ? 1 : (int) count), x, y));
        if (!ownNumber) return;
        String number = (color == null ? "" : color.toString()) + number(count);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300); // like the number of the game
        graphics.drawString(font, number, x + 17 - font.width(number), y + 9, 0xFFFFFFFF);
        graphics.pose().popPose();
    }

    /** In the lower left corner of a dimmed item, so the item and its number stay visible. */
    static void lock(GuiGraphics graphics, Style style, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 350);
        graphics.blitSprite(style.sprite(StyleSprite.ICON_LOCK), x, y + 16 - LOCK_HEIGHT, LOCK_WIDTH, LOCK_HEIGHT);
        graphics.pose().popPose();
    }

    static void highlight(GuiGraphics graphics, int x, int y) {
        renderSlotHighlight(graphics, x, y, 0);
    }

    /** Also over the number, which lies in front of the item. */
    static void dim(GuiGraphics graphics, Style style, int x, int y) {
        graphics.fill(RenderType.guiOverlay(), x, y, x + 16, y + 16, style.color(StyleColor.DIM));
    }

    /** Short enough for a slot or a row. */
    static String number(long value) {
        return value < 1000 ? "" + value : value < 1_000_000 ? value / 1000 + "k" : value / 1_000_000 + "M";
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
            renderSlotHighlight(graphics, tableX + 1 + i % TABLE_COLUMNS * 18, TABLE_Y + 1 + i / TABLE_COLUMNS * 18, 0);
        } else if (hoverTarget instanceof Target.More more && more.given() == given) {
            renderSlotHighlight(graphics, tableX + 1 + (TABLE_COLUMNS - 1) * 18, TABLE_Y + 19, 0);
        }
    }

    private void settlement(GuiGraphics graphics, Style style) {
        TradePlan plan = table.plan();
        int bought = table.usual().boughtPercent(plan), sold = table.usual().soldPercent(plan);
        amount(graphics, style, "screen.bought", plan.bought(), BOUGHT_Y, StyleColor.FIELD_COST, bought, bought < 0);
        amount(graphics, style, "screen.sold", plan.sold(), SOLD_Y, StyleColor.FIELD_GAIN, sold, sold > 0);
        boolean pays = plan.balance().signum() < 0;
        amount(graphics, style, pays ? "screen.pay" : "screen.receive", pays ? plan.balance().negate() : plan.balance(), BALANCE_Y,
            plan.reason() == TradeReason.NOT_ENOUGH_MONEY ? StyleColor.FIELD_PROBLEM : pays ? StyleColor.FIELD_TEXT : StyleColor.FIELD_PAYOUT, 0, false);
    }

    /** One row; the percentage gets a sign behind the name if there is room, the hint explains it either way. */
    private void amount(GuiGraphics graphics, Style style, String key, Fraction value, int y, StyleColor color, int percent, boolean good) {
        String amount = value.toString();
        int right = SUM_X + SUM_WIDTH - 12, left = right - font.width(amount), x = SUM_X + 4;
        smallItem(graphics, EMERALD, right + 1, y - 1);
        graphics.drawString(font, amount, left, y, style.color(color));
        String name = fit(text(key), x, y, left - 2 - x);
        graphics.drawString(font, name, x, y, style.color(StyleColor.FIELD_TEXT));
        int badge = x + font.width(name) + 2;
        if (percent != 0 && badge + Badge.width(percent) + 2 <= left) Badge.draw(graphics, style, badge, y, percent, good);
    }

    private void money(GuiGraphics graphics, Style style) {
        long money = table.money().floor();
        String amount = font.width("" + money) <= MONEY_WIDTH - 25 ? "" + money : number(money);
        graphics.renderItem(EMERALD, MONEY_X + 3, MONEY_Y + 3);
        graphics.drawString(font, amount, MONEY_X + MONEY_WIDTH - 4 - font.width(amount), MONEY_Y + 7, style.color(StyleColor.FIELD_TEXT));
    }

    /** The inventory shows what is left without the items on the table. Other mods draw their own slots with this too (Trash Slot). */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.x == HIDDEN) return;
        Demand demand = slot.container == minecraft.player.getInventory() && slot.getContainerSlot() < demands.length ? demands[slot.getContainerSlot()] : null;
        if (demand == null) {
            super.renderSlot(graphics, slot);
            return;
        }
        ItemStack left = table.left(slot.getContainerSlot());
        if (left.isEmpty()) return;
        if (left.getCount() == slot.getItem().getCount()) super.renderSlot(graphics, slot);
        else item(graphics, left, left.getCount(), null, slot.x, slot.y);
        if (demand.isEmpty()) dim(graphics, Styles.active(), slot.x, slot.y);
    }

    // ---------------------------------------------------------------- tooltips

    private void tooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (scrolling) return;
        int x = mouseX - left, y = mouseY - top;
        if (clickProblem != null) {
            hint(graphics, List.of(bad(clickProblem)), mouseX, mouseY);
            return;
        }
        switch (hoverTarget) {
            case Target.Stack stack -> renderTooltip(graphics, mouseX, mouseY); // the one of the game
            case Target.Offer offer when !onItem(x) -> hint(graphics, Hints.offer(table, hoverAttempt, priceReasons()), mouseX, mouseY);
            case Target.Offer offer -> itemTooltip(graphics, mouseX, mouseY);
            case Target.OnTable onTable -> itemTooltip(graphics, mouseX, mouseY);
            case Target.More more -> hint(graphics, Hints.more(more.hidden()), mouseX, mouseY);
            case null -> hint(graphics, fieldHint(x, y, mouseX, mouseY), mouseX, mouseY);
        }
    }

    /**
     * The tooltip of an item that is in no real slot, drawn by the game like in every inventory. The slot that stands for it
     * exists only here: before and after, and so for every click and key, other mods find no slot under the mouse and cannot
     * send its number to the server.
     */
    private void itemTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        ShownItem shown = shownItemAt(mouseX, mouseY).orElse(null);
        if (shown == null || displaySlot == null) return;
        displaySlot.x = shown.x();
        displaySlot.y = shown.y();
        hoveredSlot = displaySlot;
        try {
            renderTooltip(graphics, mouseX, mouseY);
        } finally {
            hoveredSlot = null;
        }
    }

    /** The item tooltip of the game. Only if a trader file has own lines for these goods, they stand below it. */
    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = super.getTooltipFromContainerItem(stack);
        int offer = hoveredSlot != displaySlot ? -1 : hoverTarget instanceof Target.Offer row ? row.index() : hoverTarget instanceof Target.OnTable onTable ? onTable.entry().offer() : -1;
        if (offer < 0 || table.info(offer).lines().isEmpty()) return lines;
        lines = new ArrayList<>(lines);
        lines.addAll(table.info(offer).lines());
        return lines;
    }

    /** Plain text without an item. */
    private void hint(GuiGraphics graphics, @Nullable List<Component> lines, int mouseX, int mouseY) {
        if (lines != null && !lines.isEmpty()) graphics.renderComponentTooltip(font, Hints.wrap(lines), mouseX, mouseY);
    }

    private Set<PriceReason> priceReasons() {
        return state == null ? Set.of() : state.prices();
    }

    /** Buttons, amounts and names, null if there is nothing to say. */
    @Nullable
    private List<Component> fieldHint(int x, int y, int mouseX, int mouseY) {
        if (inside(x, y, TRADE_X, BUTTON_Y, TRADE_WIDTH, BUTTON_HEIGHT)) {
            if (refusal != null) return List.of(bad(refusal.message()));
            if (waitingTicks > WAITING_TICKS) return List.of(muted(text("hint.waiting")));
            return table.plan().reason().ok() ? null : Hints.blocked(table);
        }
        if (inside(x, y, CLEAR_X, BUTTON_Y, CLEAR_WIDTH, BUTTON_HEIGHT)) {
            return table.isEmpty() ? List.of(clear.getMessage(), muted(text("hint.table_empty"))) : List.of(clear.getMessage());
        }
        if (reroll.visible && inside(x, y, REROLL_X, REROLL_Y, REROLL_SIZE, REROLL_SIZE)) {
            return List.of(reroll.getMessage(), state.reroll().ok() ? muted(text("hint.reroll")) : bad(state.reroll().message()));
        }
        if (inside(x, y, SUM_X, BOUGHT_Y - 2, SUM_WIDTH, 12)) return Hints.change(table, true, priceReasons());
        if (inside(x, y, SUM_X, SOLD_Y - 2, SUM_WIDTH, 12)) return Hints.change(table, false, priceReasons());
        if (inside(x, y, MONEY_X, MONEY_Y, MONEY_WIDTH, MONEY_HEIGHT)) return List.of(Hints.emeralds(table.money()), muted(text("hint.money")));
        if (showsExperience() && inside(x, y, experienceX(), EXPERIENCE_Y - 1, EXPERIENCE_WIDTH, EXPERIENCE_HEIGHT + 2)) {
            int from = VillagerData.getMinXpPerLevel(menu.getTraderLevel());
            Component experience = text("hint.experience", menu.getTraderXp() - from, VillagerData.getMaxXpPerLevel(menu.getTraderLevel()) - from);
            return table.experience() > 0 ? List.of(experience, muted(text("hint.experience_gain", table.experience()))) : List.of(experience);
        }
        if (search.isMouseOver(mouseX, mouseY) && list.rows().isEmpty() && !search.getValue().isBlank()) return List.of(bad(text("hint.nothing_found")));
        return shortened.stream().filter(label -> inside(x, y, label.x(), label.y() - 1, label.width(), 10)).findFirst().map(label -> List.of(label.full())).orElse(null);
    }
}
