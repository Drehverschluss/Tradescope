package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trade.OfferTerms;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.trading.MerchantOffer;

/** The left side: what the merchant sells and what the merchant wants, one below the other. Search, order and scrolling. */
final class OfferList {
    /** The visible part, relative to the window. */
    static final int X = 7, Y = 34, WIDTH = 89, HEIGHT = 145;
    /** The visible height, more than HEIGHT if the window is higher. */
    private int visible = HEIGHT;
    /** Left edge of the rows. */
    static final int ROW_X = X + 1;

    /** One row, {@link TradeTable#FOUND} for the one of all found items; the position is relative to the window and not scrolled. */
    record Row(int offer, int y) {}

    private final TradeTable table;
    private List<String> texts = List.of();
    /** What the search finds the row of the found items by, null if this merchant does not buy any. */
    @Nullable
    private String foundText;
    private List<Row> rows = List.of();
    private int height;
    private double scroll;
    /** Where the list is gliding to, -1 if it stands still. */
    private int glideTo = -1;
    private long glideTime;
    /** Where the line between both sections is, -1 if there is only one section. */
    private int divider;
    private boolean sells;

    OfferList(TradeTable table) {
        this.table = table;
    }

    /** @param extra how much higher the window is than usual */
    void stretch(int extra) {
        visible = HEIGHT + extra;
        scrollTo(scroll());
    }

    int visible() {
        return visible;
    }

    /** Call when the offers have changed. */
    void offersChanged(String search) {
        texts = IntStream.range(0, table.offers().size()).mapToObj(i -> searchText(table.offers().get(i), table.info(i))).toList();
        foundText = table.foundPicture().isEmpty() ? null : (Hints.text("screen.found").getString() + '\n' + Hints.text("screen.found.each").getString()).toLowerCase(Locale.ROOT);
        search(search);
    }

    private static String searchText(MerchantOffer offer, OfferInfo info) {
        Minecraft minecraft = Minecraft.getInstance();
        StringBuilder text = new StringBuilder();
        info.wanted().ifPresent(wanted -> {
            text.append(TagNames.of(wanted.group()).getString()).append('\n');
            wanted.conditions().forEach(line -> text.append(line.name().getString()).append(' ').append(line.value().getString()).append('\n'));
        });
        for (ItemStack stack : Stream.concat(Stream.of(info.wanted().filter(wanted -> !wanted.plain()).isPresent() ? ItemStack.EMPTY : offer.getCostA(), offer.getCostB()), ExactOffer.resultsOf(offer).stream()).toList()) {
            if (stack.isEmpty()) continue;
            // The whole tooltip, so that a book is found by its enchantment.
            stack.getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL).forEach(line -> text.append(line.getString()).append('\n'));
        }
        info.lines().forEach(line -> text.append(line.getString()).append('\n'));
        return text.toString().toLowerCase(Locale.ROOT);
    }

    void search(String search) {
        String wanted = search.trim().toLowerCase(Locale.ROOT);
        List<Integer> goods = new ArrayList<>(), wants = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            if (!table.info(i).gone() && texts.get(i).contains(wanted)) (table.terms(i).kind() == OfferTerms.Kind.SELL ? wants : goods).add(i);
        }
        if (foundText != null && foundText.contains(wanted)) wants.addFirst(TradeTable.FOUND);
        List<Row> placed = new ArrayList<>();
        int y = place(goods, Y + 1, placed);
        divider = -1;
        if (!goods.isEmpty() && !wants.isEmpty()) {
            divider = y + 1;
            y += 15;
        }
        height = place(wants, y, placed) - Y;
        rows = placed;
        sells = !goods.isEmpty() || wants.isEmpty();
        scrollTo(scroll());
    }

    private static int place(List<Integer> offers, int y, List<Row> placed) {
        for (int offer : offers) {
            placed.add(new Row(offer, y));
            y += OfferRow.HEIGHT;
        }
        return y;
    }

    /** Is the first section what the merchant sells? */
    boolean startsWithGoods() {
        return sells;
    }

    List<Row> rows() {
        return rows;
    }

    int divider() {
        return divider;
    }

    int scroll() {
        return (int) Math.round(scroll);
    }

    int maxScroll() {
        return Math.max(0, height - visible);
    }

    void scrollTo(int to) {
        scroll = Mth.clamp(to, 0, maxScroll());
        glideTo = -1;
    }

    /** One notch of the mouse wheel moves one row. */
    void scrollBy(double notches) {
        scrollTo(scroll() - (int) Math.round(notches * OfferRow.HEIGHT));
    }

    /** Is one of these offers completely in sight, or in the list at all? */
    boolean anyInSight(Set<Integer> offers) {
        return rows.stream().anyMatch(row -> offers.contains(row.offer()) && row.y() - scroll() >= Y && row.y() - scroll() + OfferRow.HEIGHT <= Y + visible);
    }

    /** Moves the first of these offers gently into the middle. Offers the search has filtered out stay hidden. */
    void glideTo(Set<Integer> offers) {
        rows.stream().filter(row -> offers.contains(row.offer())).findFirst().ifPresent(row -> {
            glideTo = Mth.clamp(row.y() - Y - (visible - OfferRow.HEIGHT) / 2, 0, maxScroll());
            glideTime = Util.getMillis();
        });
    }

    /** Call once per frame. */
    void glide() {
        if (glideTo < 0) return;
        long now = Util.getMillis();
        scroll = glideTo + (scroll - glideTo) * Math.exp(-(now - glideTime) / 90.0);
        glideTime = now;
        if (Math.abs(scroll - glideTo) < 0.5) scrollTo(glideTo);
    }

    /** The row at a place of the window. */
    Optional<Row> rowAt(double x, double y) {
        if (x < ROW_X || x >= ROW_X + OfferRow.WIDTH || y < Y || y >= Y + visible) return Optional.empty();
        return rows.stream().filter(row -> y + scroll() >= row.y() && y + scroll() < row.y() + OfferRow.HEIGHT).findFirst();
    }
}
