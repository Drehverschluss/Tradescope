package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTarget;
import com.drehverschluss.tradescope.client.items.ItemTargetScreen;
import com.drehverschluss.tradescope.client.screen.EditorDialog.Choice;
import com.drehverschluss.tradescope.client.stall.StallGeometry;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * The owner looks after the stall: an empty one, selling and buying, and setting it up. The inventory on the page for selling is the one of the game, see {@link ItemWindow#slotClicked}. What lies
 * in the stall is in no slot, it only moves when the server says so, and everything else is a note until it is saved. The other pages show no inventory, and no slot can be reached there.
 */
public final class StallScreen extends ItemWindow<OwnStallMenu> implements ItemTargetScreen {
    /** The column with the buttons of the stall itself, on two of the pages. */
    static final int SIDE_X = 200, SIDE_WIDTH = 76;
    /** Half of the item at the mouse. */
    private static final int HAND = 8;
    private static final int LIGHT_Y = 31, TURN_Y = 49, TAKE_DOWN_Y = 103, REASON_Y = 121, SIDE_HEIGHT = 16, RIGHT = 276;

    final StallEmptyPage empty = new StallEmptyPage(this);
    final StallSellPage sell = new StallSellPage(this);
    final StallSetupPage setup = new StallSetupPage(this);
    final StallWorkerPage worker = new StallWorkerPage(this);
    final StallSkinPage skin = new StallSkinPage(this);
    /** Null until the first answer of the server. */
    @Nullable
    StallView view;
    private StallPage page = empty;
    /** What the owner sees while selling: the goods, or one of the two pages behind them. */
    private boolean settingUp, choosingSkin;
    @Nullable
    private EditorDialog dialog;
    /** Close the window as soon as everything is saved. */
    private boolean leaveWhenSaved, leaving;
    private StyledButton light, turn, takeDown;
    @Nullable
    private Slot displaySlot;

    public StallScreen(OwnStallMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        view = ClientStall.view(menu);
    }

    @Override
    Style style() {
        return Styles.forStall();
    }

    static boolean showsHotbar() {
        return MerchantWindow.showsHotbar();
    }

    @Override
    int windowHeight() {
        return MerchantWindow.HEIGHT + MerchantWindow.extraHeight();
    }

    @Override
    protected void init() {
        super.init();
        ClientStall.shown(this);
        ItemLists.opened(this);
        StallPage before = page;
        light = turn = takeDown = null;
        page = view != null && view.worker().isPresent() ? worker : view == null || view.data().keeper() != StallData.Keeper.OWNER ? empty : choosingSkin ? skin : settingUp ? setup : sell;
        if (before == sell && page != sell && !hand.isEmpty()) hand.put(hand.places(hand.held().getCount()), this::clickSlot); // there is no place for it on the other pages
        if (view != null) page.init();
        placeSlots();
        if (dialog != null) dialog.layout(font, width, height, this::style);
        update();
    }

    /** Where the page shows the inventory. All other slots are out of reach. */
    void placeSlots() {
        for (Slot slot : menu.slots) {
            int i = hasInventory() ? slot.getContainerSlot() : -1;
            boolean shown = i >= 0 && sell.shows(i);
            slot.x = shown ? margin + StallSellPage.slotX(i) + 1 : HIDDEN;
            slot.y = shown ? margin + StallSellPage.slotY(i) + 1 : HIDDEN;
        }
    }

    @Override
    public boolean hasInventory() {
        return view != null && page == sell;
    }

    @Override
    void offerStack(Slot slot) {
        sell.send(slot.getContainerSlot());
    }

    /** Another page, or the same one from the beginning. */
    void show(boolean settingUp) {
        this.settingUp = settingUp;
        choosingSkin = false;
        rebuildWidgets();
    }

    void showSetup() {
        show(true);
    }

    /** What is not saved on the page before stays there. */
    void showSkins() {
        choosingSkin = true;
        skin.open();
        rebuildWidgets();
    }

    /** Also when recipes come in front of it: the pictures are made again then. */
    @Override
    public void removed() {
        super.removed();
        skin.close();
    }

    /** Nobody else would say why the own stall looks like a market stall. */
    @Nullable
    @Override
    Component standingNotice() {
        return page == setup && view != null && StallGeometry.isMissing(view.data()) ? text("skin.window.no_pictures").copy().withStyle(ChatFormatting.RED) : null;
    }

    // ---------------------------------------------------------------- widgets for the pages

    <W extends AbstractWidget> W add(W widget) {
        return addRenderableWidget(widget);
    }

    StyledButton button(int x, int y, int width, int height, Component name, Runnable action) {
        return button(x, y, width, height, name, null, 0, action);
    }

    StyledButton button(int x, int y, int width, int height, Component name, @Nullable StyleSprite icon, int iconSize, Runnable action) {
        StyledButton button = addRenderableWidget(new StyledButton(left + x, top + y, width, height, name, icon, iconSize, () -> { if (!isBusy()) action.run(); }));
        button.style = this::style;
        return button;
    }

    /** What two pages have in common: light, turning and taking down. All of it works at once. */
    void stallButtons() {
        light = button(SIDE_X, LIGHT_Y, SIDE_WIDTH, SIDE_HEIGHT, Component.empty(), () -> ClientStall.ask(menu, switch (view.data().light()) {
            case AUTO -> Action.LIGHT_ON;
            case ON -> Action.LIGHT_OFF;
            case OFF -> Action.LIGHT_AUTO;
        }, 0));
        turn = button(SIDE_X, TURN_Y, SIDE_WIDTH, SIDE_HEIGHT, text("shop.window.turn"), () -> ClientStall.ask(menu, Action.TURN, 0));
        takeDown = button(SIDE_X, TAKE_DOWN_Y, SIDE_WIDTH, SIDE_HEIGHT, text("shop.window.take_down"), () -> ask(text("shop.window.ask.take_down"),
            new Choice(text("shop.window.take_down"), () -> { closeDialog(); ClientStall.ask(menu, Action.TAKE_DOWN, 0); }), new Choice(text("editor.cancel"), this::closeDialog)));
    }

    /** Does the small window for an amount of money lie at this place of the screen? */
    boolean isPurseAt(double mouseX, double mouseY) {
        return page == sell && sell.isSmallAt(mouseX, mouseY);
    }

    boolean isBusy() {
        return view == null || ClientStall.isWaiting(menu);
    }

    /** Why the stall cannot be taken down now: a word below the button and the way out as a hint. Null if it can. */
    @Nullable
    private String inTheWay() {
        if (view.worker().isPresent()) return view.worker().get().away() ? "missing" : "dismiss_first";
        if (!view.empty()) return "not_empty";
        return minecraft.player.getInventory().items.stream().noneMatch(ItemStack::isEmpty) ? "no_room" : null;
    }

    private void update() {
        if (view == null) return;
        page.update();
        if (light == null) return;
        light.setMessage(text("shop.light." + view.data().light().getSerializedName()));
        takeDown.active = inTheWay() == null;
        turn.active = !isTraderBusy();
    }

    /** Merchants out of nothing are only for operators in creative mode. The server checks it again. */
    boolean mayHire() {
        return view.operator() && minecraft.player.isCreative();
    }

    private boolean isTraderBusy() {
        return view.worker().map(StallView.Worker::busy).orElse(false);
    }

    // ---------------------------------------------------------------- answers

    /** Every answer in its order, also while recipes are in front. */
    public void receive(StallView now) {
        StallView before = view;
        boolean answer = before == null || now.answered() != before.answered();
        view = now;
        if (answer) {
            sell.answered(now);
            setup.answered(now);
            now.problem().ifPresent(problem -> {
                leaveWhenSaved = false;
                showNotice(problem);
                play(SoundEvents.VILLAGER_NO);
            });
        }
        if (minecraft == null || minecraft.screen != this) return;
        if (before == null || before.data().keeper() != now.data().keeper() || before.worker().isPresent() != now.worker().isPresent()) {
            if (before != null && now.data().keeper() == StallData.Keeper.OWNER) play(SoundEvents.VILLAGER_YES);
            show(false);
        }
        if (leaveWhenSaved && !isBusy() && !isChanged()) leave();
    }

    /** The button says it, above the window there are only problems. */
    void saved() {
        play(SoundEvents.VILLAGER_YES);
    }

    void refuse(Component why) {
        showNotice(why);
        play(SoundEvents.VILLAGER_NO);
    }

    void click() {
        play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    private boolean isChanged() {
        return sell.isChanged() || setup.isChanged();
    }

    // ---------------------------------------------------------------- patterns from a list of all items

    @Override
    public List<ItemTarget> itemTargets() {
        if (dialog != null || isBusy()) return List.of();
        return page.patternPlaces().stream().map(place -> new ItemTarget(left + place.x(), top + place.y(), place.width(), place.height(), place.filled(), place.acceptor())).toList();
    }

    @Override
    public boolean isHolding() {
        return page.isHolding();
    }

    @Override
    public boolean hasItemInHand() {
        return !hand.isEmpty();
    }

    @Override
    public void hold(ItemStack stack, double mouseX, double mouseY, int button) {
        ownClick(button); // or letting go of it beside the window would throw away what is in the hand
        if (dialog == null && !isBusy() && hand.isEmpty()) page.hold(stack, mouseX - left, mouseY - top, button);
    }

    /** The menu is only gone once this window was closed. */
    @Override
    public boolean isBehind() {
        return !leaving && minecraft != null && minecraft.screen != this && minecraft.player != null && minecraft.player.containerMenu == menu;
    }

    private void leave() {
        leaving = true;
        super.onClose();
    }

    // ---------------------------------------------------------------- questions and leaving

    void ask(Component text, Choice... choices) {
        dialog = new EditorDialog(text, choices);
        dialog.layout(font, width, height, this::style);
    }

    void closeDialog() {
        dialog = null;
    }

    /** Escape, the inventory key and other mods. */
    @Override
    public void onClose() {
        if (dialog != null) return;
        if (view == null || !isChanged()) {
            leave();
            return;
        }
        ask(text("shop.window.ask.unsaved"), new Choice(text("editor.save"), () -> {
            closeDialog();
            leaveWhenSaved = true;
            sell.save();
            setup.save();
        }), new Choice(text("editor.discard"), this::leave), new Choice(text("editor.stay"), this::closeDialog));
    }

    // ---------------------------------------------------------------- mouse and keys

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (dialog != null) {
            dialog.click(mouseX, mouseY, button);
            return ownClick(button);
        }
        if (view == null) return ownClick(button);
        update();
        if (getFocused() != null && !getFocused().isMouseOver(mouseX, mouseY)) setFocused(null);
        double x = mouseX - left, y = mouseY - top;
        boolean covered = page.covers(x, y), overWidget = !covered && children().stream().anyMatch(child -> child.isMouseOver(mouseX, mouseY));
        if (!overWidget && !covered && page.leavesToGame(x, y)) super.mouseClicked(mouseX, mouseY, button); // the slots, and everything outside of the window
        else {
            if (overWidget) super.mouseClicked(mouseX, mouseY, button);
            else page.click(x, y, button);
            ownClick(button);
        }
        page.clicked();
        if (!page.isWriting()) setFocused(null); // or Enter would press the button again
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dialog != null || view == null || page.drag(mouseX - left, mouseY - top)) return true;
        if (page.isWriting() && getFocused() != null) getFocused().mouseDragged(mouseX, mouseY, button, dragX, dragY);
        else super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (view != null) page.release(mouseX - left, mouseY - top, button);
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (dialog == null && view != null && scrollY != 0) page.wheel(mouseX - left, mouseY - top, scrollY);
        return true;
    }

    /** While somebody writes, every key is a letter. */
    public boolean isWriting() {
        return dialog == null && page.isWriting();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dialog != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) dialog.dismiss();
            return true;
        }
        if (view != null && page.key(keyCode, scanCode, modifiers)) return true;
        if (keyCode == GLFW.GLFW_KEY_TAB || keyCode >= GLFW.GLFW_KEY_RIGHT && keyCode <= GLFW.GLFW_KEY_UP) return true; // no button has the focus here
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char letter, int modifiers) {
        return dialog == null && view != null && page.type(letter, modifiers) || super.charTyped(letter, modifiers);
    }

    /** Values of items have other names now, or a row stands still because of it. */
    public void propertiesChanged() {
        if (view != null) sell.propertiesChanged();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (view != null) page.tick();
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        followStyle();
        update();
        boolean covered = dialog != null;
        int x = covered ? HIDDEN : mouseX, y = covered ? HIDDEN : mouseY;
        boolean below = view != null && page.covers(x - left, y - top); // an open list: nothing under it may light up
        super.render(graphics, below ? HIDDEN : x, below ? HIDDEN : y, partialTick);
        if (view != null) {
            graphics.pose().pushPose();
            graphics.pose().translate(left, top, 0);
            page.drawOpen(graphics, x - left, y - top);
            graphics.pose().popPose();
        }
        notice(graphics);
        if (covered) dialog.render(graphics, font, style(), mouseX, mouseY, partialTick);
        else if (view != null && !page.drawPointer(graphics, mouseX, mouseY)) tooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        Style style = style();
        shortened.clear();
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        ResourceLocation other = page.background(style);
        background(graphics, style, other != null ? other : style.background().stalls().get(page.picture() + (showsHotbar() ? "_hotbar" : "")), windowHeight(), style.background().linear());
        if (view != null) page.draw(graphics, style, headings(), mouseX - left, mouseY - top);
        graphics.pose().popPose();
    }

    /** In front of the buttons. */
    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        if (view == null) return;
        graphics.pose().pushPose();
        graphics.pose().translate(margin, margin, 300);
        page.drawFront(graphics, style(), mouseX - left, mouseY - top);
        graphics.pose().popPose();
    }

    int headings() {
        return TradeScreen.HEADING_Y + offsets.headings();
    }

    /** Whose stall it is stands in the header if it is not the own one. */
    Component name(String key) {
        return view.own() ? text(key) : text("shop.name", view.data().ownerName());
    }

    /** At how many stalls the owner sells, on the right of the header. */
    void stalls(GuiGraphics graphics, Style style) {
        Component stalls = stallsText();
        graphics.drawString(font, stalls, RIGHT - font.width(stalls), 8, style.color(StyleColor.STOCK), style.textShadow());
    }

    private Component stallsText() {
        return view.stalls().most() < 0 ? text("shop.window.shops_unlimited", view.stalls().now()) : text("shop.window.shops", view.stalls().now(), view.stalls().most());
    }

    /** What belongs to {@link #stallButtons}. */
    void stallLabels(GuiGraphics graphics, Style style, int headings) {
        label(graphics, style, text("shop.window.light"), SIDE_X + 1, headings, SIDE_WIDTH);
        String reason = inTheWay();
        if (reason == null) return;
        Component word = text("shop.window.take_down." + reason);
        graphics.drawString(font, word, SIDE_X + (SIDE_WIDTH - font.width(word) + 1) / 2, REASON_Y, style.color(StyleColor.PRICE_WORSE), style.textShadow());
    }

    @Nullable
    List<Component> stallHint(int x, int y) {
        if (view.worker().isEmpty() && !mayHire() && !view.data().form().equals(Gambler.ID) && inside(x, y, RIGHT - font.width(stallsText()), 6, font.width(stallsText()), 11)) return List.of(text("shop.window.hint.shops"));
        if (inside(x, y, SIDE_X, LIGHT_Y, SIDE_WIDTH, SIDE_HEIGHT)) return List.of(text("shop.window.hint.light." + view.data().light().getSerializedName()), muted(text("shop.window.hint.light")));
        if (inside(x, y, SIDE_X, TURN_Y, SIDE_WIDTH, SIDE_HEIGHT)) return List.of(isTraderBusy() ? bad(text("shop.trouble.busy")) : text("shop.window.hint.turn"));
        if (!inside(x, y, SIDE_X, TAKE_DOWN_Y, SIDE_WIDTH, SIDE_HEIGHT + 12)) return null;
        String reason = inTheWay();
        if (reason == null) return List.of(text("shop.window.hint.take_down"));
        boolean lost = reason.equals("not_empty") && (view.lost() > 0 || view.rows().stream().anyMatch(row -> row.lost() > 0));
        boolean he = reason.equals("dismiss_first") && view.worker().filter(worker -> worker.shown().own().isPresent()).isPresent();
        boolean noCoins = reason.equals("not_empty") && !Currency.current().hasPurse() && (view.income() > 0 || view.rows().stream().anyMatch(row -> row.paid() > 0));
        Component why = bad(text(he ? "shop.window.hint.gambler.take_down" : "shop.window.hint.take_down." + reason));
        if (noCoins) return List.of(why, muted(text("shop.answer.no_coins")));
        return lost ? List.of(why, muted(text("shop.hint.lost")), muted(text("shop.hint.lost.throw"))) : List.of(why);
    }

    static void slot(GuiGraphics graphics, Style style, int x, int y) {
        slots(graphics, style, StyleSprite.SLOT_LIST, x, y, 1, 1);
    }

    /** The place of a price or of a wanted item: only a note, nothing real lies in it. */
    static void tag(GuiGraphics graphics, Style style, int x, int y, boolean filled) {
        slots(graphics, style, filled ? StyleSprite.TAG : StyleSprite.TAG_EMPTY, x, y, 1, 1);
    }

    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.x == HIDDEN) return;
        super.renderSlot(graphics, slot); // also those that another mod draws
        if (isOwn(slot)) sell.drawOn(graphics, style(), slot, isLarge(slot));
    }

    boolean isHovered(Slot slot) {
        return hoveredSlot == slot;
    }

    @Override
    void frameBehind(GuiGraphics graphics, Slot slot) {
        if (isOwn(slot) && sell.isFramed(slot.getContainerSlot())) graphics.renderOutline(slot.x - 1, slot.y - 1, 18, 18, style().color(StyleColor.VALUE_FRAME));
    }

    private boolean isOwn(Slot slot) {
        return hasInventory() && slot.container == minecraft.player.getInventory() && slot.getContainerSlot() < Inventory.INVENTORY_SIZE && slot.hasItem();
    }

    // ---------------------------------------------------------------- tooltips

    /** What lies in the stall and what is only a note: none of it is in a real slot. */
    @Override
    public Optional<ShownItem> shownItemAt(double mouseX, double mouseY) {
        if (dialog != null || view == null) return Optional.empty();
        ShownItem item = page.itemAt((int) Math.floor(mouseX) - left, (int) Math.floor(mouseY) - top);
        return item == null || item.stack().isEmpty() ? Optional.empty() : Optional.of(new ShownItem(item.stack(), margin + item.x() + 1, margin + item.y() + 1));
    }

    private void tooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (ItemLists.isDragging()) return; // no text over what is on its way
        if (hoveredSlot != null && hoveredSlot.hasItem()) {
            displaySlot = null;
            renderTooltip(graphics, mouseX, mouseY); // the one of the game
            return;
        }
        ShownItem shown = shownItemAt(mouseX, mouseY).orElse(null);
        if (shown == null) {
            displaySlot = null;
            int x = mouseX - left, y = mouseY - top;
            if (!hand.isEmpty()) { // only what helps to put it down, and not under the item
                hint(graphics, page.hintInHand(x, y), mouseX + HAND, mouseY);
                return;
            }
            List<Component> hint = page.hint(x, y);
            hint(graphics, hint != null ? hint : page.covers(x, y) ? null : shortenedAt(x, y), mouseX, mouseY);
            return;
        }
        // The same slot as long as the mouse stays on the same item: other mods measure the time with it.
        if (displaySlot == null || displaySlot.x != shown.x() || displaySlot.y != shown.y() || !ItemStack.matches(displaySlot.getItem(), shown.stack())) displaySlot = new DisplaySlot(shown.stack(), shown.x(), shown.y());
        itemTooltip(graphics, displaySlot, shown, mouseX, mouseY);
    }
}
