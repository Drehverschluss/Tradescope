package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.ClientBoxes;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.trade.WantedIcon;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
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

/**
 * What all windows of Tradescope have in common: frame, texts and how items are drawn. All places are relative to the window and the
 * same in every style. A style may put a frame around the window: for the game and other mods the frame is a part of the window
 * ({@code leftPos}, {@code imageWidth}), so nothing covers it and a click on it is no click outside.
 */
public abstract class ItemWindow<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    static final int WIDTH = 280;
    private static final int LOCK_WIDTH = 8, LOCK_HEIGHT = 9;
    static final int HIDDEN = -10000;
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

    record Shortened(int x, int y, int width, Component full) {}

    ItemWindow(M menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    abstract Style style();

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

    /** Clicks, dragging, number keys, the drop key and other mods all end up here. This window never moves an item. */
    @Override
    protected void slotClicked(Slot slot, int slotId, int mouseButton, ClickType type) {}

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
        for (int i = 0; i < columns * rows; i++) graphics.blitSprite(sprite, x + i % columns * 18, y + i / columns * 18, 18, 18);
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
        super.renderSlot(graphics, new DisplaySlot(stack.copyWithCount(ownNumber ? 1 : (int) count), x, y));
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
        graphics.renderOutline(x - 1, y - 1, 18, 18, style.color(StyleColor.VALUE_FRAME));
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

    /** Plain text without an item. */
    final void hint(GuiGraphics graphics, @Nullable List<Component> lines, int mouseX, int mouseY) {
        if (lines != null && !lines.isEmpty()) graphics.renderComponentTooltip(font, Hints.wrap(lines, mouseX, width), mouseX, mouseY);
    }

    /** The whole name if the mouse is on one that did not fit. */
    @Nullable
    final List<Component> shortenedAt(int x, int y) {
        return shortened.stream().filter(label -> inside(x, y, label.x(), label.y() - 1, label.width(), 10)).findFirst().map(label -> List.of(label.full())).orElse(null);
    }
}
