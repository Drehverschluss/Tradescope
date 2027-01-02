package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.ClientBoxes;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.mixin.client.GuiGraphicsAccessor;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.trade.WantedIcon;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector2ic;

/**
 * What all windows of Tradescope have in common: frame, texts and how items are drawn. All places are relative to the window and the
 * same in every style. A style may put a frame around the window: for the game and other mods the frame is a part of the window
 * ({@code leftPos}, {@code imageWidth}), so nothing covers it and a click on it is no click outside.
 */
public abstract class ItemWindow<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    static final int WIDTH = 280;
    private static final int LOCK_WIDTH = 8, LOCK_HEIGHT = 9;
    /** Half of the item at the mouse. */
    private static final int HALF = 8;
    static final int HIDDEN = -10000;
    /** The same color as in the game. */
    private static final int HIGHLIGHT = 0x80FFFFFF, PALE = 0xCC000000;
    /** How far down each column of a tick begins. */
    private static final int[] TICK = {2, 3, 4, 3, 2, 1, 0};
    static final ItemStack EMERALD = new ItemStack(Items.EMERALD);
    /** Keys that open a box out of any inventory window. All others in the pack only work without a window. */
    private static final Set<String> BOX_KEYS = Set.of("key.sophisticatedbackpacks.open_backpack");
    /** How long the notice above the window stays. */
    private static final int NOTICE_TICKS = 80, NOTICE_LINE = 10;

    /** The upper left corner of the window inside the frame, on the screen. */
    int left, top;
    int margin;
    Style.Offsets offsets;
    /** A short message above the window, for example that an item on the table is gone. */
    @Nullable
    private Component notice;
    private int noticeTicks;
    /** Names that did not fit; the hint shows them in full. */
    final List<Shortened> shortened = new ArrayList<>();
    /** Immersive UI draws the item under the mouse larger than its slot, and makes it small again when the mouse is gone. */
    private static final boolean GROWS = Services.PLATFORM.isModLoaded("immersiveui");
    /** So long it takes at most, in milliseconds. */
    private static final int SHRINKS = 250;
    /** In front of everything flat in a slot, and behind the item: the game draws that 150 further in front, and the largest blocks reach 14 back. */
    private static final int BEHIND_ITEM = 100;
    /** Until when the items are larger that were under the mouse a moment ago. */
    private final Map<Slot, Long> large = new HashMap<>();
    /** The slot whose light place lies behind its item already. */
    @Nullable
    private Slot lit;
    /** One for each place that is drawn, see {@link #item}: other mods remember every slot they have drawn once. */
    private final Map<Long, DisplaySlot> drawn = new HashMap<>();
    /** What is at the mouse pointer, only used where {@link #hasInventory}. */
    final Hand hand;
    /** Stands for an item in no real slot while its tooltip is drawn, see {@link #showTooltip}. */
    @Nullable
    private DisplaySlot standIn;
    /** The button that went down on something of this window. The game does not get to see it going up either: it would put down the item at the mouse. */
    private int pressed = -1;

    record Shortened(int x, int y, int width, Component full) {}

    ItemWindow(M menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        hand = new Hand(menu, inventory, slot -> slot.x != HIDDEN);
    }

    abstract Style style();

    /** Is the own inventory in this window the one of the game, with everything the game and other mods can do in it? Otherwise no click ever moves an item. */
    public boolean hasInventory() {
        return false;
    }

    /** Shift and a click on an item of the own inventory, or whatever other mods make of it: the player offers this stack. */
    void offerStack(Slot slot, int button) {}

    /** The player has moved something in the inventory. */
    void inventoryMoved() {}

    /** Without the frame. It may differ from one {@link #init} to the next. */
    abstract int windowHeight();

    @Override
    protected void init() {
        margin = style().background().margin();
        offsets = style().offsets();
        imageWidth = WIDTH + 2 * margin;
        imageHeight = windowHeight() + 2 * margin;
        super.init();
        left = leftPos + margin;
        top = topPos + margin;
    }

    /** Another style can have another frame, and the settings change the height. Everything is placed again like after a change of the window size, also what other mods added. */
    final void followStyle() {
        Style style = style();
        if (style.background().margin() != margin || !style.offsets().equals(offsets) || imageHeight != windowHeight() + 2 * margin) resize(minecraft, width, height);
    }

    final void play(SoundEvent sound) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1));
    }

    public void showNotice(Component text) {
        showNotice(text, ChatFormatting.RED);
    }

    /** Something stands above the window right now. */
    final boolean hasNotice() {
        return notice != null;
    }

    /** Stands above the window as long as nothing else does. Null: nothing. */
    @Nullable
    Component standingNotice() {
        return null;
    }

    public final void showNotice(Component text, ChatFormatting color) {
        notice = text.copy().withStyle(color);
        noticeTicks = width > 0 && noticeLines(notice).size() > 1 ? 2 * NOTICE_TICKS : NOTICE_TICKS; // twice as much to read
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (noticeTicks > 0 && --noticeTicks == 0) notice = null;
    }

    /** Two at most. As wide as the window if there is room for two lines above it, otherwise or if that is not enough as wide as the screen. */
    private List<FormattedCharSequence> noticeLines(Component notice) {
        int screen = width - 8;
        List<FormattedText> lines = font.getSplitter().splitLines(notice, hasRoomForTwo() ? Math.min(imageWidth, screen) : screen, net.minecraft.network.chat.Style.EMPTY);
        if (lines.size() > 2) lines = font.getSplitter().splitLines(notice, screen, net.minecraft.network.chat.Style.EMPTY);
        if (lines.size() > 2) lines = List.of(lines.get(0), FormattedText.composite(font.substrByWidth(lines.get(1), width - 8 - font.width("...")), FormattedText.of("...", notice.getStyle())));
        return net.minecraft.locale.Language.getInstance().getVisualOrder(lines);
    }

    private boolean hasRoomForTwo() {
        return topPos >= 2 * NOTICE_LINE + 1;
    }

    final void notice(GuiGraphics graphics) {
        Component shown = notice != null ? notice : standingNotice();
        if (shown == null) return;
        List<FormattedCharSequence> lines = noticeLines(shown);
        if (lines.size() == 2 && notice == null) { // what stays is easier to read sentence by sentence
            String text = shown.getString();
            int end = text.indexOf(". ") + 1;
            if (end > 0) lines = List.of(Component.literal(text.substring(0, end)).withStyle(shown.getStyle()).getVisualOrderText(), Component.literal(text.substring(end + 1)).withStyle(shown.getStyle()).getVisualOrderText());
        }
        // On a small screen there is only room for one line above the window: then one after the other.
        if (lines.size() == 2 && !hasRoomForTwo()) lines = List.of(lines.get(notice == null ? (int) (net.minecraft.Util.getMillis() / 50 / NOTICE_TICKS % 2) : noticeTicks > NOTICE_TICKS ? 0 : 1));
        for (int i = 0; i < lines.size(); i++) graphics.drawCenteredString(font, lines.get(i), width / 2, Math.max(1, topPos - 2 - (lines.size() - i) * NOTICE_LINE), 0xFFFFFFFF);
    }

    static boolean inside(double x, double y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    /**
     * Clicks, dragging, number keys, the drop key and other mods all end up here. The game does what it does in a chest, only that Shift and a click offer the item: there is no other
     * inventory it could go to. What the player does not see cannot be reached.
     */
    @Override
    protected void slotClicked(@Nullable Slot slot, int slotId, int mouseButton, ClickType type) {
        if (!hasInventory() || slot != null && slot.x == HIDDEN || slot == null && slotId == -1) return;
        if (type != ClickType.QUICK_MOVE) {
            hand.click(slot, () -> super.slotClicked(slot, slotId, mouseButton, type));
            inventoryMoved();
        } else if (slot != null && slot.container == minecraft.player.getInventory() && slot.hasItem()) offerStack(slot, mouseButton);
    }

    /** A click of the game on a slot, as if the player had made it. */
    final void clickSlot(Slot slot, int button) {
        super.slotClicked(slot, slot.index, button, ClickType.PICKUP);
    }

    /**
     * Before another window takes the place of this one, or a page without the inventory: what is at the mouse goes back like when a chest is closed. If there is no room for it, it stays there, and
     * whoever comes next has it at the mouse.
     */
    public final void putBackHand() {
        if (!hand.isEmpty()) hand.put(hand.places(hand.held().getCount()), this::clickSlot);
    }

    /** Remembers that this click was for the window alone. The next one on a slot is no second half of a double click then. */
    final boolean ownClick(int button) {
        pressed = button;
        lastClickTime = 0;
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (pressed != button) return super.mouseReleased(mouseX, mouseY, button);
        pressed = -1;
        return true;
    }

    /**
     * The light place under the mouse, always in front of the item. Other mods change how the game draws it, and then the colors of the rarity can hide it. NeoForge asks this for every slot, so
     * there is no such method to override here.
     */
    protected void renderSlotHighlight(GuiGraphics graphics, Slot slot, int mouseX, int mouseY, float partialTick) {
        if (slot.isHighlightable() && lit != slot) highlight(graphics, slot.x, slot.y);
        lit = null;
    }

    /** Is the item in this slot larger than the slot? Then nothing that has the size of the slot may lie on it, it would look like a second, smaller square. */
    final boolean isLarge(Slot slot) {
        if (!GROWS) return false;
        if (hoveredSlot == slot) large.put(slot, Util.getMillis() + SHRINKS);
        return large.getOrDefault(slot, 0L) > Util.getMillis();
    }

    /**
     * Only with Immersive UI: right after the item in this slot was drawn, while everything still is as large as the item. RarityCore draws its colors before the item and once more after its number.
     * So this comes last, and only its depth puts it between them and the item.
     */
    public final void behindItem(GuiGraphics graphics, Slot slot) {
        if (!hasInventory() || !slot.hasItem() || slot instanceof DisplaySlot || !isLarge(slot)) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, BEHIND_ITEM);
        if (hoveredSlot == slot && slot.isHighlightable()) {
            graphics.fill(RenderType.gui(), slot.x, slot.y, slot.x + 16, slot.y + 16, HIGHLIGHT);
            lit = slot;
        }
        frameBehind(graphics, slot);
        graphics.pose().popPose();
    }

    /** What otherwise frames an item from the front. */
    void frameBehind(GuiGraphics graphics, Slot slot) {}

    /**
     * Other mods open or change a box in the inventory with a click or the wheel (Relics, Quark), some before this window gets to know of it. For the rest of this frame they
     * find no slot under the mouse. This window never uses it for a click.
     */
    public final void hideBox() {
        if (hoveredSlot != null && Boxes.isBox(hoveredSlot.getItem())) hoveredSlot = null;
    }

    /** Does this key open a box out of the inventory? The window of Tradescope would be gone then. */
    public static boolean opensBox(int keyCode, int scanCode) {
        return boxKeys().anyMatch(mapping -> mapping.matches(keyCode, scanCode));
    }

    public static boolean opensBoxWithMouse(int button) {
        return boxKeys().anyMatch(mapping -> mapping.matchesMouse(button));
    }

    private static Stream<KeyMapping> boxKeys() {
        return Arrays.stream(Minecraft.getInstance().options.keyMappings).filter(mapping -> BOX_KEYS.contains(mapping.getName()) && !mapping.isUnbound());
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    // ---------------------------------------------------------------- drawing

    /** The picture of the style with its frame. The origin is the corner of the window inside the frame. */
    static void background(GuiGraphics graphics, Style style, ResourceLocation texture, int height, boolean smooth) {
        Style.Picture picture = style.background();
        Minecraft.getInstance().getTextureManager().getTexture(texture).setFilter(smooth, false);
        graphics.blit(texture, -picture.margin(), -picture.margin(), WIDTH + 2 * picture.margin(), height + 2 * picture.margin(), 0, 0, 1, 1, 1, 1);
    }

    /** Empty places; nothing if the background of the style already shows them. */
    static void slots(GuiGraphics graphics, Style style, StyleSprite part, int x, int y, int columns, int rows) {
        ResourceLocation sprite = style.sprite(part);
        if (sprite == null) return;
        Bundle.pictures(graphics, together -> {
            for (int i = 0; i < columns * rows; i++) together.blitSprite(sprite, x + i % columns * 18, y + i / columns * 18, 18, 18);
        });
    }

    /** A single empty place, nothing if the background of the style already shows it. */
    static void place(GuiGraphics graphics, Style style, StyleSprite part, int x, int y) {
        ResourceLocation sprite = style.sprite(part);
        if (sprite != null) graphics.blitSprite(sprite, x, y, 18, 18);
    }

    /** A place that is only a note, nothing real lies in it: a price, what somebody wants to buy, and everything in the editor. */
    static void tag(GuiGraphics graphics, Style style, int x, int y, boolean filled) {
        slots(graphics, style, filled ? StyleSprite.TAG : StyleSprite.TAG_EMPTY, x, y, 1, 1);
    }

    /** Text that is shortened if it does not fit; the whole text is in the hint then. */
    void label(GuiGraphics graphics, Style style, Component text, int x, int y, int width) {
        graphics.drawString(font, fit(text, x, y, width), x, y, style.color(StyleColor.TEXT), style.textShadow());
    }

    String fit(Component text, int x, int y, int width) {
        String whole = text.getString();
        if (font.width(whole) <= width) return whole;
        shortened.add(new Shortened(x, y, width, text));
        return font.plainSubstrByWidth(whole, width - font.width("...")) + "...";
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
        DisplaySlot slot = drawn.computeIfAbsent((long) x << 32 | y & 0xFFFFFFFFL, place -> new DisplaySlot(ItemStack.EMPTY, x, y));
        slot.show(stack.copyWithCount(ownNumber ? 1 : (int) count));
        super.renderSlot(graphics, slot);
        if (!ownNumber) return;
        String number = (color == null ? "" : color.toString()) + number(count);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300); // like the number of the game
        graphics.drawString(font, number, x + 17 - font.width(number), y + 9, 0xFFFFFFFF);
        graphics.pose().popPose();
    }

    /** The picture of an offer for everything with certain properties, with the number of pieces it asks for. */
    void icon(GuiGraphics graphics, WantedIcon icon, int count, int x, int y) {
        ItemStack stack = icon.now();
        if (stack.isEmpty()) return;
        if (!icon.isVeiled()) {
            item(graphics, stack, count, null, x, y);
            return;
        }
        Veil.draw(graphics, stack, x, y);
        if (count == 1) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 320);
        graphics.drawString(font, "" + count, x + 17 - font.width("" + count), y + 9, 0xFFFFFFFF);
        graphics.pose().popPose();
    }

    /** Around an item that fits, everything else is {@link #dim}. */
    static void frame(GuiGraphics graphics, Style style, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 350);
        Bundle.areas(graphics, () -> graphics.renderOutline(x - 1, y - 1, 18, 18, style.color(StyleColor.VALUE_FRAME)));
        graphics.pose().popPose();
    }

    /** In the lower left corner of a dimmed item, so the item and its number stay visible. */
    static void lock(GuiGraphics graphics, Style style, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 350);
        graphics.blitSprite(style.sprite(StyleSprite.ICON_LOCK), x, y + 16 - LOCK_HEIGHT, LOCK_WIDTH, LOCK_HEIGHT);
        graphics.pose().popPose();
    }

    /** A box of the own inventory that cannot go to another player, see {@link ClientBoxes}. */
    static void locked(GuiGraphics graphics, Style style, int x, int y) {
        dim(graphics, style, x, y);
        lock(graphics, style, x, y);
    }

    static void highlight(GuiGraphics graphics, int x, int y) {
        graphics.fill(RenderType.guiOverlay(), x, y, x + 16, y + 16, HIGHLIGHT);
    }

    /** Lies on the table: the item is still here, only pale and with a small tick, so nobody takes the place for an empty one or the item for one that nobody wants. */
    static void offered(GuiGraphics graphics, Style style, int x, int y, boolean large) {
        Bundle.areas(graphics, () -> {
            if (!large) graphics.fill(RenderType.guiOverlay(), x, y, x + 16, y + 16, style.color(StyleColor.DIM) & 0xFFFFFF | PALE);
            for (int shadow = 1; shadow >= 0; shadow--) for (int i = 0; i < TICK.length; i++) {
                int left = x + 1 + i + shadow, top = y + 9 + TICK[i] + shadow;
                graphics.fill(RenderType.guiOverlay(), left, top, left + 1, top + 2, shadow == 1 ? 0xFF202020 : style.color(StyleColor.READY) | 0xFF000000);
            }
        });
    }

    /** Where a line of the window ends, @param end if nothing is in the way. Other mods may have put a button there (Quark). */
    final int freeUntil(int end, int y) {
        for (GuiEventListener child : children()) {
            var place = child.getRectangle();
            if (child.getClass().getName().startsWith("com.drehverschluss.") || place.top() >= top + y + 9 || place.bottom() <= top + y || place.left() >= left + end || place.right() <= left + end - 60) continue;
            end = place.left() - left - 3;
        }
        return end;
    }

    /** One of the own slots with another number. It is still the real slot, so other mods draw what they always draw. */
    final void renderSlot(GuiGraphics graphics, Slot slot, int count) {
        ItemStack stack = slot.getItem();
        int whole = stack.getCount();
        if (count == whole || isQuickCrafting) {
            super.renderSlot(graphics, slot);
            return;
        }
        stack.setCount(count); // the game takes the number from the item, and only for this moment
        try {
            super.renderSlot(graphics, slot);
        } finally {
            stack.setCount(whole);
        }
    }

    /** Also over the number, which lies in front of the item. */
    static void dim(GuiGraphics graphics, Style style, int x, int y) {
        graphics.fill(RenderType.guiOverlay(), x, y, x + 16, y + 16, style.color(StyleColor.DIM));
    }

    /** Short enough for a slot or a row. */
    static String number(long value) {
        return value < 1000 ? "" + value : value < 1_000_000 ? value / 1000 + "k" : value / 1_000_000 + "M";
    }

    /** An item and its place, relative to the upper left corner of the frame like the places of slots. */
    public record ShownItem(ItemStack stack, int x, int y) {}

    /** An item at this place of the screen that is in no real slot, so other mods cannot find it alone. */
    public abstract Optional<ShownItem> shownItemAt(double mouseX, double mouseY);

    // ---------------------------------------------------------------- tooltips

    /**
     * The tooltip of an item that is in no real slot, drawn by the game like in every inventory. The slot that stands for it
     * exists only here: before and after, and so for every click and key, other mods find no slot under the mouse and cannot
     * send its number to the server.
     */
    final void itemTooltip(GuiGraphics graphics, @Nullable Slot slot, @Nullable ShownItem place, int mouseX, int mouseY) {
        if (place == null || slot == null) return;
        slot.x = place.x();
        slot.y = place.y();
        hoveredSlot = slot;
        try {
            renderTooltip(graphics, mouseX, mouseY);
        } finally {
            hoveredSlot = null;
        }
    }

    /** For a window whose places outside of the inventory are in no real slot: the tooltip of the game for a slot, the same for what {@link #shownItemAt} finds, and otherwise a hint. */
    final void showTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (ItemLists.isDragging()) { // no text over what is on its way
            standIn = null;
            return;
        }
        if (hoveredSlot != null && hoveredSlot.hasItem()) {
            standIn = null;
            renderTooltip(graphics, mouseX, mouseY); // the one of the game
            return;
        }
        ShownItem shown = shownItemAt(mouseX, mouseY).orElse(null);
        if (shown == null) {
            standIn = null;
            if (hand.isEmpty() && tagAt(mouseX - left, mouseY - top) instanceof PriceTag tag) priceTag(graphics, tag, mouseX, mouseY, height);
            else if (hand.isEmpty() && openList() instanceof Dropdown list && list.hasCross(mouseX - left, mouseY - top)) hintBeside(graphics, hintAt(mouseX - left, mouseY - top), mouseX, list);
            else if (hand.isEmpty()) hint(graphics, hintAt(mouseX - left, mouseY - top), mouseX, mouseY);
            else hint(graphics, hintInHand(mouseX - left, mouseY - top), mouseX + HALF, mouseY); // only what helps to put it down, and not under the item
            return;
        }
        // The same slot as long as the mouse stays on the same item: other mods measure the time with it.
        if (standIn == null || standIn.x != shown.x() || standIn.y != shown.y() || !ItemStack.matches(standIn.getItem(), shown.stack())) standIn = new DisplaySlot(shown.stack(), shown.x(), shown.y());
        itemTooltip(graphics, standIn, shown, mouseX, mouseY);
    }

    /** What a place is for, null if there is nothing to say. */
    @Nullable
    List<Component> hintAt(int x, int y) {
        return null;
    }

    /** The same for something with a price, comes first. */
    @Nullable
    PriceTag tagAt(int x, int y) {
        return null;
    }

    /** The same with an item at the mouse. */
    @Nullable
    List<Component> hintInHand(int x, int y) {
        return null;
    }

    /** Plain text without an item. */
    final void hint(GuiGraphics graphics, @Nullable List<Component> lines, int mouseX, int mouseY) {
        if (lines != null && !lines.isEmpty()) graphics.renderComponentTooltip(font, Hints.wrap(lines, mouseX, width), mouseX, mouseY);
    }

    /** The list that lies over this window, null if none is open. */
    @Nullable
    Dropdown openList() {
        return null;
    }

    /** Below the list, or above it if there is no room: beside the mouse it would lie on the cross that belongs to the row. */
    private void hintBeside(GuiGraphics graphics, @Nullable List<Component> lines, int mouseX, Dropdown list) {
        if (lines == null || lines.isEmpty()) return;
        List<Component> text = Hints.wrap(lines, mouseX, width);
        int space = 5, high = text.size() * 10, below = top + list.bottom() + space;
        graphics.renderComponentTooltip(font, text, mouseX, 12 + (below + high + space <= height ? below : Math.max(space, top + list.top() - space - high)));
    }

    /** @param bottom what is below it on the screen stays free */
    final void priceTag(GuiGraphics graphics, PriceTag tag, int mouseX, int mouseY, int bottom) {
        ClientTooltipPositioner place = tag.place(bottom);
        Vector2ic corner = place.positionTooltip(width, height, mouseX, mouseY, tag.getWidth(font), tag.getHeight());
        // As if the mouse were there: Tooltip Overhaul only asks for the mouse and works out the place itself.
        ((GuiGraphicsAccessor) graphics).tradescope$tooltip(font, List.of(tag), corner.x() - 12, corner.y() + 12, place);
    }

    /** The whole name if the mouse is on one that did not fit. */
    @Nullable
    final List<Component> shortenedAt(int x, int y) {
        return shortened.stream().filter(label -> inside(x, y, label.x(), label.y() - 1, label.width(), 10)).findFirst().map(label -> List.of(label.full())).orElse(null);
    }
}
