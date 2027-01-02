package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Currency.Coin;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Amounts with small pictures of the coins beside the numbers. A picture that is small enough is drawn as it is, pixel by pixel; an item that fills its whole place (a coin of another
 * mod) with half its size. Everything here is measured, a pack can have other coins and other steps between them.
 */
final class Money {
    /** Up to here a picture is a small coin. */
    private static final int LARGEST = 10, LINE = 8, GAP = 2;
    private static final Map<Item, Picture> PICTURES = new HashMap<>();

    /** The part of an item that is not empty, and its two main colors for the smallest pictures of all. */
    private record Picture(TextureAtlasSprite sprite, boolean whole, int x, int y, int width, int height, int light, int dark) {}

    /** One coin and how many there are of it. */
    record Part(Coin coin, String number) {}

    private Money() {}

    /** Another resource pack can have other pictures. */
    static void clear() {
        PICTURES.clear();
    }

    private static Picture picture(Coin coin) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getItemRenderer().getModel(new ItemStack(coin.item()), null, null, 0).getParticleIcon();
        Picture known = PICTURES.get(coin.item());
        if (known == null || known.sprite != sprite) PICTURES.put(coin.item(), known = measure(sprite));
        return known;
    }

    private static Picture measure(TextureAtlasSprite sprite) {
        SpriteContents contents = sprite.contents();
        int size = contents.width(), left = size, top = size, right = -1, bottom = -1;
        for (int x = 0; x < size; x++) for (int y = 0; y < contents.height(); y++) {
            if (contents.isTransparent(0, x, y)) continue;
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x);
            bottom = Math.max(bottom, y);
        }
        int[] colors = PictureColors.of(sprite);
        // Of a finer picture still whole pixels of the window.
        int scale = Math.max(1, size / 16), x = left / scale, y = top / scale, width = right / scale + 1 - x, height = bottom / scale + 1 - y;
        boolean small = right >= 0 && width <= LARGEST && height <= LARGEST;
        return small ? new Picture(sprite, false, x, y, width, height, colors[0], colors[1]) : new Picture(sprite, true, 0, 0, 8, 8, colors[0], colors[1]);
    }

    static int width(Coin coin) {
        return picture(coin).width;
    }

    static int height(Coin coin) {
        return picture(coin).height;
    }

    /** @param y of the text beside it, the picture stands in the middle of that line */
    static void coin(GuiGraphics graphics, Coin coin, int x, int y) {
        Picture picture = picture(coin);
        int top = y + Math.floorDiv(LINE - picture.height, 2);
        if (picture.whole) flat(graphics, new ItemStack(coin.item()), x, top);
        else graphics.blit(x - picture.x, top - picture.y, 0, 16, 16, picture.sprite);
    }

    /** Any item with half its size and nearly without depth, or it would stick out in front of the hints. */
    static void flat(GuiGraphics graphics, ItemStack stack, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(0.5F, 0.5F, 0.02F);
        graphics.renderItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    // ---------------------------------------------------------------- what is written

    /** The whole amount, without coins there are none of. */
    static List<Part> parts(Currency currency, long units) {
        long[] counts = currency.split(units);
        List<Part> parts = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) if (counts[i] > 0 || i == counts.length - 1 && parts.isEmpty()) parts.add(new Part(currency.coins().get(i), "" + counts[i]));
        return parts;
    }

    /** A price as it is written somewhere, rounded like in a trade. */
    static List<Part> price(Fraction emeralds, boolean paidOut) {
        Currency currency = Currency.current();
        return parts(currency, currency.units(paidOut ? currency.roundedDown(emeralds) : currency.roundedUp(emeralds)));
    }

    /** The picture beside a number of whole emeralds: with coins the one that is worth just as much, if there is one. */
    static ItemStack emerald() {
        Currency currency = Currency.current();
        return !currency.hasPurse() ? MerchantWindow.EMERALD : currency.coins().stream().filter(coin -> coin.value() == currency.emeraldValue()).findFirst().map(coin -> new ItemStack(coin.item())).orElse(MerchantWindow.EMERALD);
    }

    /**
     * Only for the own money: what matters at this amount, never more than there is. Below 10 of the largest coin everything, from there on without the smallest one, and from 1000 on only
     * the largest. If that is still too wide, the smallest one that is shown goes first.
     */
    static List<Part> brief(Font font, Currency currency, long units, int room) {
        long most = units / currency.coins().getFirst().value();
        if (most >= 1000) return List.of(new Part(currency.coins().getFirst(), thousands(most)));
        long[] counts = currency.split(units);
        for (int shown = most >= 10 ? Math.min(2, counts.length) : counts.length; ; shown--) {
            List<Part> parts = new ArrayList<>();
            for (int i = 0; i < shown; i++) if (counts[i] > 0) parts.add(new Part(currency.coins().get(i), "" + counts[i]));
            if (parts.isEmpty()) parts.add(new Part(currency.coins().get(shown - 1), "0"));
            if (shown == 1 || width(font, parts) <= room) return parts;
        }
    }

    /**
     * For a summary that tells more than the amount, from all of it to the shortest: without the smallest coin, without the next one, and in the end "1.2k". Never more than there is.
     */
    static List<Written> shorter(Font font, Currency currency, long units) {
        List<Written> all = new ArrayList<>();
        for (List<Part> parts = parts(currency, units); !parts.isEmpty(); parts = parts.subList(0, parts.size() - 1)) all.add(new Written(parts, false, GAP, width(font, parts)));
        long most = units / currency.coins().getFirst().value();
        if (most < 1000) return all;
        List<Part> brief = List.of(new Part(currency.coins().getFirst(), thousands(most)));
        all.add(new Written(brief, false, GAP, width(font, brief)));
        return all;
    }

    /**
     * An amount in a place that is only so wide.
     *
     * @param tiny in the small letters, with the number in front of the coin
     * @param gap  between two coins
     */
    record Written(List<Part> parts, boolean tiny, int gap, int width) {}

    /** All of it if there is any way to write it: in the usual letters, or in the small ones. Otherwise only what matters, the hint has all of it then. */
    static Written written(Font font, Currency currency, long units, int room) {
        List<Part> parts = parts(currency, units);
        for (int gap : new int[] {GAP, GAP - 1}) {
            int width = width(font, parts) - (GAP - gap) * (parts.size() - 1);
            if (width <= room) return new Written(parts, false, gap, width);
        }
        if (tinyWidth(parts) <= room) return new Written(parts, true, GAP, tinyWidth(parts));
        parts = brief(font, currency, units, room);
        return new Written(parts, false, GAP, width(font, parts));
    }

    /** At the right edge of its place. */
    static void right(GuiGraphics graphics, Font font, Written amount, int right, int y, int color) {
        if (amount.tiny) tiny(graphics, amount.parts, right - amount.width, y + 2, color);
        else right(graphics, font, amount.parts, right, y, color, amount.gap);
    }

    /** In a list, like every other price there. Returns where it ends. */
    static int left(GuiGraphics graphics, @Nullable Bundle bundle, Font font, Written amount, int x, int y, int color, boolean shadow) {
        if (!amount.tiny) return left(graphics, bundle, font, amount.parts, x, y, color, shadow, amount.gap);
        if (bundle == null) tiny(graphics, amount.parts, x, y + 2, color);
        else bundle.area(() -> tiny(graphics, amount.parts, x, y + 2, color));
        return x + amount.width;
    }

    /** "1k", "1.2k", "99.9k" */
    static String thousands(long count) {
        String unit = count < 1_000_000 ? "k" : "M";
        long tenths = count / (count < 1_000_000 ? 100 : 100_000);
        return tenths / 10 + (tenths % 10 == 0 ? "" : "." + tenths % 10) + unit;
    }

    static int width(Font font, List<Part> parts) {
        return parts.stream().mapToInt(part -> width(part.coin) + font.width(part.number)).sum() + GAP * (parts.size() - 1);
    }

    /** First the number, then the coin: for amounts at the right edge. Returns where they begin. */
    static int right(GuiGraphics graphics, Font font, List<Part> parts, int right, int y, int color) {
        return right(graphics, font, parts, right, y, color, GAP);
    }

    /** The same with one pixel less between the coins, for a long word in front of it. */
    static int rightTight(GuiGraphics graphics, Font font, List<Part> parts, int right, int y, int color) {
        return right(graphics, font, parts, right, y, color, GAP - 1);
    }

    private static int right(GuiGraphics graphics, Font font, List<Part> parts, int right, int y, int color, int gap) {
        int start = right - width(font, parts) + (GAP - gap) * (parts.size() - 1), x = start;
        for (Part part : parts) {
            graphics.drawString(font, part.number, x, y, color);
            x += font.width(part.number);
            coin(graphics, part.coin, x, y);
            x += width(part.coin) + gap;
        }
        return start;
    }

    /** First the coin, then the number: for prices in a list. Returns where they end. */
    static int left(GuiGraphics graphics, @Nullable Bundle bundle, Font font, List<Part> parts, int x, int y, int color, boolean shadow) {
        return left(graphics, bundle, font, parts, x, y, color, shadow, GAP);
    }

    /** @param bundle draws it later together with other rows, null: at once */
    private static int left(GuiGraphics graphics, @Nullable Bundle bundle, Font font, List<Part> parts, int x, int y, int color, boolean shadow, int gap) {
        for (Part part : parts) {
            int start = x;
            if (bundle == null || picture(part.coin).whole) coin(graphics, part.coin, x, y);
            else bundle.picture(together -> coin(together, part.coin, start, y));
            x += width(part.coin) + 1;
            if (bundle == null) graphics.drawString(font, part.number, x, y, color, shadow);
            else bundle.text(graphics, font, part.number, x, y, color, shadow);
            x += font.width(part.number) - 1 + gap;
        }
        return x - gap;
    }

    static int leftWidth(Font font, List<Part> parts) {
        return parts.stream().mapToInt(part -> width(part.coin) + font.width(part.number)).sum() + GAP * (parts.size() - 1);
    }

    // ---------------------------------------------------------------- beside the small font

    static int tinyWidth(List<Part> parts) {
        return parts.stream().mapToInt(part -> TinyFont.width(part.number) + 4).sum() + GAP * (parts.size() - 1);
    }

    /** Numbers of 5 pixels height, and coins of 3 x 5 that only have the color of the real ones. */
    static void tiny(GuiGraphics graphics, List<Part> parts, int x, int y, int color) {
        Bundle.areas(graphics, () -> {
            int left = x;
            for (Part part : parts) {
                TinyFont.draw(graphics, part.number, left, y, color);
                left += TinyFont.width(part.number) + 1;
                Picture picture = picture(part.coin);
                graphics.fill(left, y, left + 3, y + 5, picture.dark);
                graphics.fill(left, y + 1, left + 2, y + 4, picture.light);
                graphics.fill(left + 1, y, left + 2, y + 4, picture.light);
                left += 3 + GAP;
            }
        });
    }
}
