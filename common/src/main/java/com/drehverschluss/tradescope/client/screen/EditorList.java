package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.client.editor.DraftEntry;
import com.drehverschluss.tradescope.client.editor.DraftPool;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The left side of the editor: everything one level can offer, sold and wanted, each with an empty place for more at the end. */
final class EditorList {
    /** The place is the one of the list in the trade window. */
    private static final int X = OfferList.X, Y = OfferList.Y, WIDTH = OfferList.WIDTH, ROW_X = OfferList.ROW_X, ROW_WIDTH = OfferRow.WIDTH, ROW_HEIGHT = OfferRow.HEIGHT;
    private static final int TEXT_X = 21, DOT_X = 80, GAP = 4, PENCIL_X = 69, PENCIL = 8;
    private static final ItemStack UNREADABLE = new ItemStack(Items.BARRIER);

    /**
     * One row; the position is relative to the window and not scrolled.
     *
     * @param entry null for the empty place
     */
    record Row(@Nullable DraftEntry entry, boolean buys, int y) {}

    private List<Row> rows = List.of();
    private int divider, height, scroll, visible = OfferList.HEIGHT;

    /** @param extra how much higher the window is than usual */
    void stretch(int extra) {
        visible = OfferList.HEIGHT + extra;
        scrollTo(scroll);
    }

    /** Call before every use, the pool may have changed. */
    void show(DraftPool pool) {
        List<Row> placed = new ArrayList<>();
        int y = Y + 1;
        for (boolean buys : new boolean[] {false, true}) {
            if (buys) {
                divider = y + 1;
                y += 15;
            }
            for (DraftEntry entry : pool.entries(buys)) {
                placed.add(new Row(entry, buys, y));
                y += ROW_HEIGHT;
            }
            placed.add(new Row(null, buys, y));
            y += ROW_HEIGHT;
        }
        rows = placed;
        height = y - Y;
        scrollTo(scroll);
    }

    List<Row> rows() {
        return rows;
    }

    /** Beside mystery goods there is a way to their own window. */
    static boolean isOnPencil(Row row, double x) {
        return row.entry() != null && row.entry().kind() == DraftEntry.Kind.MYSTERY && x >= ROW_X + PENCIL_X - 2 && x < ROW_X + PENCIL_X + PENCIL + 2;
    }

    int scroll() {
        return scroll;
    }

    int maxScroll() {
        return Math.max(0, height - visible);
    }

    void scrollTo(int to) {
        scroll = Mth.clamp(to, 0, maxScroll());
    }

    void scrollBy(double notches) {
        scrollTo(scroll - (int) Math.round(notches * ROW_HEIGHT));
    }

    /** Moves as little as possible until the entry and the empty place below it are in sight. */
    void reveal(DraftEntry entry) {
        rows.stream().filter(row -> row.entry() == entry).findFirst().ifPresent(row -> scrollTo(Mth.clamp(scroll, row.y() + 2 * ROW_HEIGHT - Y - visible, row.y() - Y - 1)));
    }

    /** Is the whole row in sight? */
    boolean isVisible(Row row) {
        return row.y() - scroll >= Y && row.y() - scroll + ROW_HEIGHT <= Y + visible;
    }

    Optional<Row> rowAt(double x, double y) {
        if (x < ROW_X || x >= ROW_X + ROW_WIDTH || y < Y || y >= Y + visible) return Optional.empty();
        return rows.stream().filter(row -> y + scroll >= row.y() && y + scroll < row.y() + ROW_HEIGHT).findFirst();
    }

    // ---------------------------------------------------------------- drawing

    void draw(EditorScreen window, GuiGraphics graphics, Style style, DraftPool pool, @Nullable DraftEntry selected, @Nullable Row hovered, int mouseX) {
        graphics.enableScissor(window.left + X, window.top + Y, window.left + X + WIDTH, window.top + Y + visible);
        graphics.pose().pushPose();
        graphics.pose().translate(0, -scroll, 0);
        for (Row row : rows) {
            if (row.y() - scroll > Y + visible || row.y() - scroll + ROW_HEIGHT < Y) continue;
            if (row.entry() != null && row.entry() == selected) graphics.fill(ROW_X + 18, row.y(), ROW_X + ROW_WIDTH, row.y() + ROW_HEIGHT, style.color(StyleColor.ROW_POINTED));
            TradeScreen.slots(graphics, style, StyleSprite.SLOT_LIST, ROW_X, row.y(), 1, 1);
            if (row.entry() == null) empty(graphics, style, row);
            else entry(window, graphics, style, pool, row, row.equals(hovered) && isOnPencil(row, mouseX));
            if (row.equals(hovered)) TradeScreen.highlight(graphics, ROW_X + 1, row.y() + 1);
        }
        graphics.fill(8, divider, 94, divider + 1, style.color(StyleColor.LINE_DARK));
        graphics.fill(8, divider + 1, 94, divider + 2, style.color(StyleColor.LINE_LIGHT));
        window.label(graphics, style, Hints.text("screen.wants"), 8, divider + 4, 86);
        graphics.pose().popPose();
        graphics.disableScissor();
        int offset = maxScroll() == 0 ? 0 : (window.scrollTrack() - TradeScreen.SCROLLER_HEIGHT) * scroll / maxScroll();
        graphics.blitSprite(style.sprite(maxScroll() == 0 ? StyleSprite.SCROLLER_DISABLED : StyleSprite.SCROLLER), TradeScreen.SCROLLER_X, TradeScreen.SCROLLER_Y + offset, TradeScreen.SCROLLER_WIDTH, TradeScreen.SCROLLER_HEIGHT);
    }

    static void plus(GuiGraphics graphics, Style style, int slotX, int slotY) {
        graphics.fill(slotX + 5, slotY + 8, slotX + 12, slotY + 9, style.color(StyleColor.ICON));
        graphics.fill(slotX + 8, slotY + 5, slotX + 9, slotY + 12, style.color(StyleColor.ICON));
    }

    private static void empty(GuiGraphics graphics, Style style, Row row) {
        plus(graphics, style, ROW_X, row.y());
        graphics.drawString(Minecraft.getInstance().font, Hints.text(row.buys() ? "editor.new_wish" : "editor.new_goods"), ROW_X + TEXT_X, row.y() + 5, style.color(StyleColor.STOCK), style.textShadow());
    }

    private static void entry(EditorScreen window, GuiGraphics graphics, Style style, DraftPool pool, Row row, boolean pencil) {
        Font font = Minecraft.getInstance().font;
        DraftEntry entry = row.entry();
        int x = ROW_X + 1, y = row.y() + 1;
        ItemStack stack = shown(entry);
        if (entry.icon() != null) window.icon(graphics, entry.icon(), entry.count(), x, y);
        else window.item(graphics, stack, stack.getCount(), null, x, y);
        if (entry.isLocked()) TradeScreen.lock(graphics, style, x, y);
        int left = ROW_X + TEXT_X;
        String status;
        if (entry.kind() == DraftEntry.Kind.BROKEN) {
            graphics.drawString(font, "?", left, y + 1, style.color(StyleColor.PRICE_WORSE), style.textShadow());
            status = "editor.tiny.error";
        } else {
            Integer price = entry.price();
            List<ItemStack> extras = entry.extras();
            boolean free = price != null && price == 0;
            if (entry.buys()) for (ItemStack extra : extras) left = amount(graphics, font, style, "+", extra, "" + extra.getCount(), StyleColor.PRICE, left, y);
            if (!free || extras.isEmpty()) {
                String prefix = entry.buys() && !extras.isEmpty() ? "=" : "";
                StyleColor color = entry.missing() != null ? StyleColor.PRICE_WORSE : StyleColor.PRICE;
                if (Currency.current().hasPurse() && entry.money() != null) left = coins(graphics, font, style, prefix, entry, color, left, y);
                else left = amount(graphics, font, style, prefix, Money.emerald(), entry.priceText(), color, left, y);
            }
            if (!entry.buys()) for (ItemStack extra : extras) left = amount(graphics, font, style, "", extra, "" + extra.getCount(), StyleColor.PRICE, left, y);
            status = switch (entry.kind()) {
                case ORIGINAL -> entry.limit() > 0 ? "editor.tiny.random_stock" : "editor.tiny.random"; // nobody knows the stock of a map that was never drawn
                case TAG -> "editor.tiny.tag";
                default -> "editor.tiny.stock";
            };
        }
        String text = entry.wanted() == null ? "" : OfferRow.brief(entry.wanted().conditions(), DOT_X - TEXT_X - 2);
        if (text.isEmpty()) text = Hints.text(status, TradeScreen.number(entry.limit())).getString();
        if (TinyFont.canWrite(text)) TinyFont.draw(graphics, text, ROW_X + TEXT_X, y + 11, style.color(entry.kind() == DraftEntry.Kind.BROKEN ? StyleColor.PRICE_WORSE : StyleColor.STOCK));
        if (entry.kind() == DraftEntry.Kind.MYSTERY) FieldParts.icon(graphics, style, StyleSprite.ICON_EDIT, ROW_X + PENCIL_X, row.y() + 5, PENCIL, pencil ? StyleColor.TEXT : StyleColor.STOCK);
        if (pool.isChanged(entry)) dot(graphics, style, ROW_X + DOT_X, row.y() + 7);
    }

    /** What stands for an entry in a slot. */
    static ItemStack shown(DraftEntry entry) {
        return entry.stack().isEmpty() ? UNREADABLE : entry.stack();
    }

    private static int coins(GuiGraphics graphics, Font font, Style style, String prefix, DraftEntry entry, StyleColor color, int x, int y) {
        if (!prefix.isEmpty()) {
            graphics.drawString(font, prefix, x, y + 1, style.color(StyleColor.PRICE), style.textShadow());
            x += font.width(prefix) + 1;
        }
        return Money.left(graphics, font, Money.price(entry.money(), entry.buys()), x, y + 1, style.color(color), style.textShadow()) + GAP;
    }

    private static int amount(GuiGraphics graphics, Font font, Style style, String prefix, ItemStack icon, String amount, StyleColor color, int x, int y) {
        if (!prefix.isEmpty()) {
            graphics.drawString(font, prefix, x, y + 1, style.color(StyleColor.PRICE), style.textShadow());
            x += font.width(prefix) + 1;
        }
        TradeScreen.smallItem(graphics, icon, x, y);
        graphics.drawString(font, amount, x + 9, y + 1, style.color(color), style.textShadow());
        return x + 9 + font.width(amount) - 1 + GAP;
    }

    /** Something here is not saved yet. */
    static void dot(GuiGraphics graphics, Style style, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 260);
        graphics.fill(x, y, x + 4, y + 4, style.color(StyleColor.BADGE_BORDER));
        graphics.fill(x + 1, y + 1, x + 3, y + 3, style.color(StyleColor.FIELD_PROBLEM));
        graphics.pose().popPose();
    }
}
