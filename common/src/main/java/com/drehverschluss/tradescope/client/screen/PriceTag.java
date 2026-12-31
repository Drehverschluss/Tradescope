package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.WantedIcon;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2i;

/**
 * A hint that looks like a price tag: a name, a line with pictures and the price, and below it words on the left with their values on the right. One part of a tooltip of the game, so frame and
 * colors of other mods still count. It is built once and only drawn after that, see {@link OfferTag}.
 */
final class PriceTag implements ClientTooltipComponent {
    /** All tags are equally wide, only a very long price makes one wider: words are broken, a price never. */
    static final int WIDTH = 176;
    private static final int LINE = 10, ITEM = 16, EDGE = 4, NAME_LINES = 2, BADGE_HEIGHT = 13, BETWEEN = 6;
    private static final int WHITE = 0xFFFFFFFF, GRAY = 0xFFAAAAAA, STRIKE = 0xFFD7D7D7, RULE = 0x806434CC;
    /** So pale are the coins of the usual price. */
    private static final float PALE = 0.45F;
    /** No slot of any window is there. Mods that remember slots always see the same few. */
    private static final int NOWHERE = -1000;

    // ---------------------------------------------------------------- the parts of a price

    sealed interface Part permits Words, Picture, Amount, Arrow {}

    record Words(Component text) implements Part {}

    record Picture(WantedIcon icon) implements Part {
        static Picture of(ItemStack stack) {
            return new Picture(new WantedIcon(WantedIcon.Style.FIXED, List.of(stack)));
        }
    }

    /** @param old crossed out, what it is without anything special */
    record Amount(List<Piece> pieces, boolean old) implements Part {
        static Amount of(long count) {
            return new Amount(List.of(new Piece("" + count, null, ItemStack.EMPTY)), false);
        }

        static Amount of(List<Money.Part> coins) {
            return new Amount(coins.stream().map(coin -> new Piece(coin.number(), coin.coin(), ItemStack.EMPTY)).toList(), false);
        }

        Amount crossedOut() {
            return new Amount(pieces, true);
        }
    }

    /** What the player gives turns into something. */
    record Arrow() implements Part {}

    /**
     * A number and what it counts.
     *
     * @param coin null for none
     * @param item money that is no coin, empty for none
     */
    record Piece(String number, @Nullable Currency.Coin coin, ItemStack item) {}

    /** The sign with the discount, like in the list. */
    record Sign(int percent, boolean good, boolean sale) {}

    private sealed interface Row permits Text, Price, Pair, Rule {}

    private record Text(FormattedCharSequence line, String plain, int height) implements Row {}

    private record Price(List<Part> parts, @Nullable Sign sign) implements Row {}

    private record Pair(FormattedCharSequence left, String plain, List<Part> right) implements Row {}

    private record Rule() implements Row {}

    // ---------------------------------------------------------------- building

    private final ItemWindow<?> window;
    private final Font font = Minecraft.getInstance().font;
    private final List<Row> rows = new ArrayList<>();
    private boolean section;

    PriceTag(ItemWindow<?> window) {
        this.window = window;
    }

    private void add(Row row) {
        if (section && !rows.isEmpty()) rows.add(new Rule());
        section = false;
        rows.add(row);
    }

    /** A line before whatever comes next, if anything does. */
    PriceTag section() {
        section = true;
        return this;
    }

    /** Two lines at most. */
    PriceTag name(Component name) {
        lines(name, NAME_LINES, true);
        return this;
    }

    PriceTag line(Component text) {
        lines(text, Integer.MAX_VALUE, false);
        return this;
    }

    PriceTag lines(List<Component> texts) {
        texts.forEach(this::line);
        return this;
    }

    /** Two lines at most, the price below says how much of it. */
    PriceTag shortLine(Component text) {
        lines(text, NAME_LINES, false);
        return this;
    }

    private void lines(Component text, int most, boolean name) {
        List<FormattedText> lines = font.getSplitter().splitLines(text, WIDTH, Style.EMPTY);
        for (int i = 0; i < Math.min(most, lines.size()); i++) {
            FormattedText line = lines.get(i);
            boolean last = i == Math.min(most, lines.size()) - 1;
            if (last && lines.size() > most) line = cut(line, WIDTH);
            add(new Text(Language.getInstance().getVisualOrder(line), line.getString(), LINE + (last && name ? 1 : 0)));
        }
    }

    /** With dots at the end, also if all of it would have room. */
    private FormattedText cut(FormattedText text, int width) {
        Style[] style = {Style.EMPTY};
        text.visit((one, part) -> { style[0] = one; return java.util.Optional.empty(); }, Style.EMPTY);
        return FormattedText.composite(font.substrByWidth(text, width - font.width("...")), FormattedText.of("...", style[0]));
    }

    PriceTag price(List<Part> parts, @Nullable Sign sign) {
        add(new Price(List.copyOf(parts), sign));
        return this;
    }

    /** Is there room for more behind this price? */
    boolean fits(List<Part> parts, @Nullable Sign sign) {
        return width(new Price(parts, sign)) <= WIDTH;
    }

    /** A long word on the left is cut, never the value. */
    PriceTag pair(Component left, List<Part> right) {
        int room = WIDTH - width(right) - BETWEEN;
        FormattedText word = font.width(left) <= room ? left : cut(left, room);
        add(new Pair(Language.getInstance().getVisualOrder(word), word.getString(), List.copyOf(right)));
        return this;
    }

    PriceTag pair(Component left, Component right) {
        return pair(left, List.of(new Words(right)));
    }

    // ---------------------------------------------------------------- measuring

    private int width(Part part) {
        return switch (part) {
            case Words words -> font.width(words.text) - 1;
            case Picture picture -> ITEM;
            case Amount amount -> amount.pieces.stream().mapToInt(this::width).sum() + 2 * (amount.pieces.size() - 1);
            case Arrow arrow -> 8;
        };
    }

    /** Without the empty column behind the last letter. */
    private int width(Piece piece) {
        return piece.coin != null ? font.width(piece.number) + Money.width(piece.coin) : piece.item.isEmpty() ? font.width(piece.number) - 1 : font.width(piece.number) + 8;
    }

    /** Between this part and the next one. */
    private static int gap(Part part, Part next) {
        return next instanceof Amount amount && amount.old ? part instanceof Amount before && before.pieces.getFirst().coin == null && before.pieces.getFirst().item.isEmpty() ? 5 : 7 : 4;
    }

    private int width(List<Part> parts) {
        int width = 0;
        for (int i = 0; i < parts.size(); i++) width += width(parts.get(i)) + (i + 1 < parts.size() ? gap(parts.get(i), parts.get(i + 1)) : 0);
        return width;
    }

    private int width(Sign sign) {
        return font.width(Badge.text(sign.percent)) + 5;
    }

    private int width(Row row) {
        return switch (row) {
            case Price price -> width(price.parts) + (price.sign == null ? 0 : BETWEEN + width(price.sign));
            case Pair pair -> font.width(pair.left) + BETWEEN + width(pair.right);
            case Text text -> font.width(text.line);
            case Rule rule -> 0;
        };
    }

    @Override
    public int getWidth(Font font) {
        return Math.max(WIDTH, rows.stream().mapToInt(this::width).max().orElse(0));
    }

    private static int height(Row row) {
        return switch (row) {
            case Text text -> text.height;
            case Price price -> 19;
            case Pair pair -> LINE;
            case Rule rule -> 5;
        };
    }

    /** The game takes two pixels away from a tooltip with a single part, they are the empty ones below the last line. */
    @Override
    public int getHeight() {
        return rows.stream().mapToInt(PriceTag::height).sum();
    }

    // ---------------------------------------------------------------- drawing

    /**
     * Beside the mouse like every tooltip, but never outside of the screen.
     *
     * @param bottom it ends there at the latest, so it does not cover what is below. Only the edge of the screen is more important
     */
    ClientTooltipPositioner place(int bottom) {
        return (screenWidth, screenHeight, mouseX, mouseY, width, height) -> {
            Vector2i place = new Vector2i(DefaultTooltipPositioner.INSTANCE.positionTooltip(screenWidth, screenHeight, mouseX, mouseY, width, height));
            place.x = Math.max(EDGE, Math.min(place.x, screenWidth - width - EDGE));
            place.y = Math.max(EDGE, Math.min(place.y, Math.min(bottom, screenHeight - EDGE) - height));
            return place;
        };
    }

    @Override
    public void renderImage(Font font, int x, int y, GuiGraphics graphics) {
        int width = getWidth(font), pictures = 0;
        for (Row row : rows) {
            switch (row) {
                case Text text -> graphics.drawString(font, text.line, x, y, WHITE);
                case Rule rule -> graphics.fill(x, y + 1, x + width, y + 2, RULE);
                case Pair pair -> {
                    graphics.drawString(font, pair.left, x, y, GRAY);
                    parts(graphics, pair.right, x + width - width(pair.right), y, 0);
                }
                case Price price -> {
                    parts(graphics, price.parts, x, y + 5, pictures);
                    if (price.sign != null) sign(graphics, price.sign, x + width, y + 5);
                    pictures += (int) price.parts.stream().filter(Picture.class::isInstance).count();
                }
            }
            y += height(row);
        }
    }

    private void parts(GuiGraphics graphics, List<Part> parts, int x, int y, int pictures) {
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            switch (part) {
                case Words words -> graphics.drawString(font, words.text, x, y, WHITE);
                case Picture picture -> picture(graphics, picture.icon, x, y - 4, pictures++);
                case Amount amount -> amount(graphics, amount, x, y);
                case Arrow arrow -> {
                    graphics.fill(x, y + 3, x + 8, y + 4, GRAY);
                    for (int back = 1; back <= 2; back++) for (int side = -1; side <= 1; side += 2) graphics.fill(x + 7 - back, y + 3 + side * back, x + 8 - back, y + 4 + side * back, GRAY);
                }
            }
            x += width(part) + (i + 1 < parts.size() ? gap(part, parts.get(i + 1)) : 0);
        }
    }

    /** Like in a slot, so the colors of the rarity are there as well. The slot stays where it is, everything else moves. */
    private void picture(GuiGraphics graphics, WantedIcon icon, int x, int y, int number) {
        int slotX = NOWHERE + number * 20;
        graphics.pose().pushPose();
        graphics.pose().translate(x - slotX, y - NOWHERE, 0);
        window.icon(graphics, icon, 1, slotX, NOWHERE);
        graphics.pose().popPose();
    }

    private void amount(GuiGraphics graphics, Amount amount, int x, int y) {
        int start = x;
        for (Piece piece : amount.pieces) {
            graphics.drawString(font, piece.number, x, y, amount.old ? GRAY : WHITE);
            if (amount.old) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                graphics.setColor(1, 1, 1, PALE);
            }
            if (piece.coin != null) Money.coin(graphics, piece.coin, x + font.width(piece.number), y);
            else if (!piece.item.isEmpty()) Money.flat(graphics, piece.item, x + font.width(piece.number), y - 1);
            if (amount.old) graphics.setColor(1, 1, 1, 1);
            x += width(piece) + 2;
        }
        if (!amount.old) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 10); // in front of the coins
        graphics.fill(start - 1, y + 3, x - 1, y + 4, STRIKE);
        graphics.pose().popPose();
    }

    private void sign(GuiGraphics graphics, Sign sign, int right, int y) {
        com.drehverschluss.tradescope.client.style.Style style = Styles.active();
        StyleColor ground = sign.sale ? StyleColor.BADGE_SALE : sign.good ? StyleColor.BADGE_GOOD : StyleColor.BADGE_BAD, text = sign.sale ? StyleColor.BADGE_SALE_TEXT : sign.good ? StyleColor.BADGE_GOOD_TEXT : StyleColor.BADGE_BAD_TEXT;
        int left = right - width(sign);
        graphics.fill(left, y - 3, right, y - 3 + BADGE_HEIGHT, style.color(ground));
        graphics.drawString(font, Badge.text(sign.percent), left + 3, y, style.color(text), false); // dark letters on a light ground
    }

    // ---------------------------------------------------------------- in words

    private static String plain(Part part) {
        return switch (part) {
            case Words words -> words.text.getString();
            case Picture picture -> "[" + picture.icon.now().getItem() + "]";
            case Amount amount -> (amount.old ? "~" : "") + amount.pieces.stream().map(piece -> piece.number + (piece.coin != null ? " " + piece.coin.item() : piece.item.isEmpty() ? "" : " " + piece.item.getItem())).collect(Collectors.joining(" ")) + (amount.old ? "~" : "");
            case Arrow arrow -> "->";
        };
    }

    private static String plain(List<Part> parts) {
        return parts.stream().map(PriceTag::plain).collect(Collectors.joining(" "));
    }

    /** All of it as text, line by line. For tests. */
    @Override
    public String toString() {
        return rows.stream().filter(row -> !(row instanceof Rule)).map(row -> switch (row) {
            case Text text -> text.plain;
            case Price price -> plain(price.parts) + (price.sign == null ? "" : " (" + (price.sign.sale ? "sale " : price.sign.good ? "good " : "bad ") + Badge.text(price.sign.percent) + ")");
            case Pair pair -> pair.plain + ": " + plain(pair.right);
            case Rule rule -> "";
        }).collect(Collectors.joining(" | "));
    }
}
