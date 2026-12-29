package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.client.stall.StallIcon;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.mixin.client.ToastComponentAccessor;
import com.drehverschluss.tradescope.network.stall.StallMessages;
import com.drehverschluss.tradescope.network.stall.StallMessages.Kind;
import com.drehverschluss.tradescope.network.stall.StallMessages.Problem;
import com.drehverschluss.tradescope.network.stall.StallMessagesSeen;
import com.drehverschluss.tradescope.network.stall.StallSale;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Currency;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.opengl.GL11;

/**
 * What the owner of a stall reads about it, at the edge of the screen and above every window with an inventory. A sale slides in and out again. What the owner should do something about
 * becomes a small box after some seconds and stays until it is clicked away in a window, or until it is over. There is always only one message. It has nothing to do with the toasts
 * of the game, those come as always.
 */
public final class StallToasts {
    public static final int WIDTH = 172, HEIGHT = 32, SMALL = 24;
    private static final int EDGE = 2, SLIDE = 250, SHOWN = 5000, TEXT_X = 34, CROSS = 12, TABS = 28, GAP = 3, GAME_TOAST = 32;
    /** Life, hunger and everything other mods put there. */
    private static final int ABOVE_HOTBAR = 62;
    private static final int GOLD = 0xFFFFCE5A, WHITE = 0xFFFFFFFF, RED = 0xFFD8302C;

    /** Who wants to read what. */
    public enum Mode { ALL, SUMMARY, OFF }

    /** Something that slides in, stays and slides out. */
    private static final class Slide {
        /** Milliseconds; 0: nobody has seen it yet. */
        private long from, until;
        private boolean on;

        void show() {
            if (!isOn()) from = 0;
            until = 0;
            on = true;
        }

        void hide() {
            on = false;
        }

        boolean isOn() {
            return on && (until == 0 || Util.getMillis() < until);
        }

        /** Called while it is drawn: the time only runs when somebody can see it. 1: all of it is there. */
        float shown() {
            long now = Util.getMillis();
            if (from == 0) from = now;
            if (until == 0) until = Math.max(now, from + SLIDE) + SHOWN + SLIDE;
            float in = Math.min(1, (now - from) / (float) SLIDE), out = Math.min(1, (until - now) / (float) SLIDE);
            float both = Math.max(0, Math.min(in, out));
            return 1 - (1 - both) * (1 - both);
        }
    }

    @Nullable
    private static StallSale sale;
    @Nullable
    private static StallMessages message;
    private static final Slide SALE = new Slide(), LARGE = new Slide();
    /** The small box was opened with the mouse. */
    private static boolean opened;
    /** A click was for the message, so letting go is as well. */
    private static boolean pressed;

    private StallToasts() {}

    // ---------------------------------------------------------------- news

    public static void clear() {
        sale = null;
        message = null;
        SALE.hide();
        LARGE.hide();
        opened = false;
    }

    private static Mode mode() {
        return ClientServices.CLIENT.stallMessages();
    }

    public static void receive(StallSale news) {
        if (mode() != Mode.ALL) return;
        boolean isNew = sale == null || sale.number() != news.number() || !SALE.isOn();
        sale = news;
        SALE.show();
        if (isNew) play();
    }

    public static void receive(StallMessages news) {
        StallMessages before = message;
        message = news.isEmpty() ? null : news;
        if (message == null) {
            LARGE.hide();
            return;
        }
        boolean away = news.away().isPresent() && (before == null || before.away().isEmpty());
        List<Problem> added = new ArrayList<>(news.problems());
        if (before != null) added.removeAll(before.problems());
        if (!isVisible() || !away && added.isEmpty()) return;
        // The message about the sale has said it already.
        if (!away && sale != null && sale.empty() && SALE.isOn() && added.stream().allMatch(one -> one.kind() == Kind.SOLD_OUT || one.kind() == Kind.PAYMENT_GONE)) return;
        LARGE.show();
        play();
    }

    private static void play() {
        if (ClientServices.CLIENT.stallMessageSound()) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 1.6F, 0.12F));
    }

    private static boolean isVisible() {
        return message != null && (mode() == Mode.ALL || mode() == Mode.SUMMARY && message.away().isPresent());
    }

    private static boolean hasSale() {
        return sale != null && SALE.isOn() && mode() == Mode.ALL;
    }

    /** Known since the last time it was drawn, for tests as well. */
    public static String state() {
        return hasSale() ? "sale" : !isVisible() ? "nothing" : LARGE.isOn() ? "large" : "small";
    }

    // ---------------------------------------------------------------- without a window

    /** At the edge of the screen. A window with an inventory shows it itself. */
    public static void hud(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen() || minecraft.screen instanceof AbstractContainerScreen<?>) return;
        if (!hasSale() && !isVisible()) return;
        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // in front of everything the other mods have drawn, however high that is
        int right = graphics.guiWidth() - EDGE, most = graphics.guiHeight() - HEIGHT - ABOVE_HOTBAR;
        int y = Mth.clamp(EDGE + (graphics.guiHeight() - HEIGHT - 2 * EDGE) * ClientServices.CLIENT.stallMessageHeight() / 100, belowToasts(minecraft), Math.max(EDGE, most));
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 100);
        if (hasSale()) toast(graphics, right - WIDTH + Math.round((1 - SALE.shown()) * (WIDTH + EDGE)), y, saleText(), false, false);
        else if (LARGE.isOn()) toast(graphics, right - WIDTH + Math.round((1 - LARGE.shown()) * (WIDTH + EDGE)), y, messageText(), false, false);
        else small(graphics, right - SMALL, EDGE + (graphics.guiHeight() - SMALL - 2 * EDGE) * ClientServices.CLIENT.stallBoxHeight() / 100, null);
        graphics.pose().popPose();
    }

    /** Where the toasts of the game end right now. */
    private static int belowToasts(Minecraft minecraft) {
        return EDGE + ((ToastComponentAccessor) minecraft.getToasts()).tradescope$occupiedSlots().length() * GAME_TOAST;
    }

    // ---------------------------------------------------------------- above a window

    /** @param large false: there is only room for the small box */
    private record Place(int x, int y, boolean large) {
        Rect2i area() {
            return new Rect2i(x, y, large ? WIDTH : SMALL, large ? HEIGHT : SMALL);
        }
    }

    /** Above the window in the middle, or beside it at the top, always beside the lists of other mods: they are told to make room for it. */
    private static Place place(AbstractContainerScreen<?> screen, Rect2i window) {
        int top = window.getY() - (screen instanceof CreativeModeInventoryScreen ? TABS : 0), end = window.getX() + window.getWidth();
        boolean taken = screen instanceof ItemWindow<?> own && own.hasNotice();
        if (!taken && top >= HEIGHT + GAP + EDGE) return new Place(Mth.clamp(window.getX() + (window.getWidth() - WIDTH) / 2, EDGE, Math.max(EDGE, screen.width - WIDTH - EDGE)), top - HEIGHT - GAP, true);
        if (screen.width - end >= WIDTH + 2 * EDGE) return new Place(screen.width - WIDTH - EDGE, EDGE, true);
        return new Place(screen.width - SMALL - EDGE, EDGE, false);
    }

    /** What other mods must not cover, empty if there is no message. @param window without what other mods add to it */
    public static Optional<Rect2i> area(AbstractContainerScreen<?> screen, Rect2i window) {
        return hasSale() || isVisible() ? Optional.of(place(screen, window).area()) : Optional.empty();
    }

    /** The small box has opened, the rest of the message lies over the window as long as the mouse is on it. */
    private static Place now(AbstractContainerScreen<?> screen, Rect2i window, double mouseX, double mouseY) {
        Place place = place(screen, window);
        if (place.large) return place;
        Place large = new Place(screen.width - WIDTH - EDGE, EDGE, true);
        opened = isIn((opened ? large : place).area(), mouseX, mouseY);
        return opened ? large : place;
    }

    private static boolean isIn(Rect2i area, double x, double y) {
        return x >= area.getX() && x < area.getX() + area.getWidth() && y >= area.getY() && y < area.getY() + area.getHeight();
    }

    private static boolean isOnCross(Place place, double x, double y) {
        return place.large && ItemWindow.inside(x, y, place.x + WIDTH - CROSS - 4, place.y + 4, CROSS, CROSS);
    }

    public static void window(GuiGraphics graphics, AbstractContainerScreen<?> screen, Rect2i window, int mouseX, int mouseY) {
        if (!hasSale() && !isVisible()) return;
        Place place = now(screen, window, mouseX, mouseY);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 350); // the tooltips are in front of it
        boolean sold = hasSale();
        if (sold) SALE.shown();
        else if (LARGE.isOn()) LARGE.shown();
        if (place.large) toast(graphics, place.x, place.y, sold ? saleText() : messageText(), !sold, isOnCross(place, mouseX, mouseY));
        else small(graphics, place.x, place.y, sold ? sale : null);
        graphics.pose().popPose();
        // Below the message, it must not be covered.
        if (!sold && place.large && isIn(place.area(), mouseX, mouseY) && screen.getMenu().getCarried().isEmpty()) graphics.renderComponentTooltip(Minecraft.getInstance().font, isOnCross(place, mouseX, mouseY) ? List.of(text("shop.toast.close")) : hint(), isOnCross(place, mouseX, mouseY) ? mouseX : place.x - 8, place.y + HEIGHT + 16);
    }

    /** Before any other mod hears of the click. True: it was for the message. */
    public static boolean click(AbstractContainerScreen<?> screen, Rect2i window, double mouseX, double mouseY, int button) {
        if (!hasSale() && !isVisible()) return false;
        Place place = now(screen, window, mouseX, mouseY);
        if (!isIn(place.area(), mouseX, mouseY)) return false;
        pressed = true;
        if (button == 0 && !hasSale() && isOnCross(place, mouseX, mouseY)) close();
        return true;
    }

    /** True: this belongs to a click on the message. */
    public static boolean release() {
        boolean was = pressed;
        pressed = false;
        return was;
    }

    private static void close() {
        Services.NETWORK.sendToServer(new StallMessagesSeen(message.number()));
        message = null;
        opened = false;
        LARGE.hide();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    // ---------------------------------------------------------------- what it says

    /** @param item empty: the picture of a stall, @param count behind the item, @param money in the second line, before the rest, @param coins the same as an amount in the smallest coin,
     * @param rest what else it says, and shorter ways to say it */
    private record Text(ItemStack item, int count, Component title, boolean gold, List<StallSale.Money> money, long coins, List<Component> rest, boolean goldRest) {}

    /** The second line with coins, as it fits. @param amount null if there is no money, @param gap behind it, @param items so many of the other things that were paid */
    private record Line(@Nullable Money.Written amount, int gap, int items, String rest) {}

    /** With coins the words are never cut off. First the amount gets shorter, it is only a summary. Then there are fewer words, and only then something is left out. */
    private static Line line(Font font, Text text, int room) {
        List<Money.Written> amounts = text.coins == 0 ? java.util.Collections.singletonList(null) : Money.shorter(font, Currency.current(), Math.abs(text.coins));
        for (int items = text.money.size(); items >= 0; items--) {
            int taken = text.money.subList(0, items).stream().mapToInt(money -> 14 + font.width(signed(money.count()))).sum();
            for (Component rest : text.rest) for (int gap : new int[] {4, 2}) for (Money.Written amount : amounts) {
                if (taken + (amount == null ? 0 : signWidth(font) + amount.width() + gap) + font.width(rest) <= room) return new Line(amount, gap, items, rest.getString());
            }
        }
        return new Line(amounts.getLast(), 0, 0, "");
    }

    private static int signWidth(Font font) {
        return font.width("+") + 1;
    }

    private static Component name(String key, Component item, int room) {
        Font font = Minecraft.getInstance().font;
        String name = item.getString();
        Component whole = text(key, name);
        while (font.width(whole) > room && name.length() > 1) {
            name = name.substring(0, name.length() - 1).stripTrailing();
            whole = text(key, name + "...");
        }
        return whole;
    }

    private static Component number(String key, int number) {
        return text(number == 1 ? key + ".one" : key, number);
    }

    /** Nobody can write it as long as there are no coins. */
    private static long coins(long units) {
        return Currency.current().hasPurse() ? units : 0;
    }

    private static String sign(long number) {
        return number > 0 ? "+" : "-";
    }

    /** The same in one number, for a place that is too narrow. */
    private static Component trades(int sold, int bought) {
        return number("shop.toast.trades", sold + bought);
    }

    private static Component deals(int sold, int bought) {
        if (bought == 0) return number("shop.toast.sales", sold);
        return sold == 0 ? number("shop.toast.purchases", bought) : number("shop.toast.sales", sold).copy().append(", ").append(number("shop.toast.purchases", bought));
    }

    private static Text saleText() {
        int deals = sale.sold() + sale.bought();
        Component title = deals == 1 ? name(sale.sold() == 1 ? "shop.toast.sold" : "shop.toast.bought", sale.count() > 1 ? text("hint.amount", sale.count(), sale.item().getHoverName()) : sale.item().getHoverName(), WIDTH - TEXT_X - 5) : deals(sale.sold(), sale.bought());
        if (deals > 1 && Currency.current().hasPurse() && Minecraft.getInstance().font.width(title) > WIDTH - TEXT_X - 5) title = trades(sale.sold(), sale.bought());
        Component who = sale.empty() ? text(sale.sold() > 0 ? "shop.toast.sold_out" : "shop.toast.payment_gone")
            : sale.customers() > 1 ? text(sale.bought() == 0 ? "shop.toast.to_players" : sale.sold() == 0 ? "shop.toast.from_players" : "shop.toast.with_players", sale.customers())
            : text(sale.bought() == 0 ? "shop.toast.to" : sale.sold() == 0 ? "shop.toast.from" : "shop.toast.with", sale.customer());
        return new Text(sale.empty() ? ItemStack.EMPTY : sale.item(), deals == 1 || !sale.same() ? 1 : sale.count(), title, false, sale.money(), coins(sale.coins()), sale.empty() || sale.customers() > 1 ? List.of(who) : List.of(who, Component.literal(sale.customer())), sale.empty());
    }

    private static Text messageText() {
        List<Problem> problems = message.problems();
        if (message.away().isPresent()) {
            StallMessages.Away away = message.away().get();
            Component deals = deals(away.sold(), away.bought()), rest = away.empty() == 0 ? deals : deals.copy().append(", ").append(text("shop.toast.empty", away.empty()));
            return new Text(ItemStack.EMPTY, 1, text("shop.toast.away"), true, away.emeralds() == 0 ? List.of() : List.of(new StallSale.Money(new ItemStack(net.minecraft.world.item.Items.EMERALD), away.emeralds())), coins(away.coins()), List.of(rest, deals, trades(away.sold(), away.bought())), false);
        }
        List<Kind> kinds = problems.stream().map(Problem::kind).distinct().toList();
        String names = problems.stream().map(one -> one.item().getString()).filter(name -> !name.isEmpty()).distinct().collect(Collectors.joining(", "));
        Component title = kinds.size() > 1 ? text("shop.toast.several", problems.size()) : number(key(kinds.getFirst()), problems.size());
        Component rest = names.isEmpty() ? text("shop.toast.full.do") : Component.literal(names);
        return new Text(ItemStack.EMPTY, 1, title, true, List.of(), 0, List.of(rest), false);
    }

    private static String key(Kind kind) {
        return "shop.toast.problem." + kind.name().toLowerCase(java.util.Locale.ROOT).replace("stall", "shop");
    }

    /** All of it, with the place if it is about more than one stall. */
    private static List<Component> hint() {
        List<Component> lines = new ArrayList<>();
        message.away().ifPresent(away -> {
            lines.add(text("shop.toast.away").withStyle(ChatFormatting.GOLD));
            lines.add(deals(away.sold(), away.bought()).copy().append(away.emeralds() == 0 ? Component.empty() : Component.literal(", ").append(text("shop.toast.emeralds", signed(away.emeralds())))).append(coins(away.coins()) == 0 ? Component.empty() : Component.literal(", " + sign(away.coins())).append(Coins.text(Currency.current(), Math.abs(away.coins())))));
        });
        for (Problem problem : message.problems().subList(0, Math.min(8, message.problems().size()))) {
            MutableComponent line = text(key(problem.kind()) + ".line", problem.item());
            if (message.stalls() > 1) line.append(Component.literal(" (" + problem.place() + ")").withStyle(ChatFormatting.GRAY));
            lines.add(line);
        }
        if (message.problems().size() > 8) lines.add(text("hint.and_more", message.problems().size() - 8).withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private static String signed(long number) {
        return (number > 0 ? "+" : "") + number;
    }

    // ---------------------------------------------------------------- drawing

    private static void toast(GuiGraphics graphics, int x, int y, Text text, boolean closes, boolean onCross) {
        Font font = Minecraft.getInstance().font;
        Style style = Styles.active();
        graphics.blitSprite(style.sprite(StyleSprite.TOAST), x, y, WIDTH, HEIGHT);
        if (text.item.isEmpty()) StallIcon.draw(graphics, x + 4, y + 3, 26);
        else {
            graphics.renderItem(text.item, x + 9, y + 8);
            // Without anything behind it: with renderItemDecorations other mods color the place, like RarityCore. So the number is written here.
            if (text.count > 1) {
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, 200);
                graphics.drawString(font, "" + text.count, x + 26 - font.width("" + text.count), y + 17, WHITE);
                graphics.pose().popPose();
            }
        }
        int end = x + WIDTH - 5 - (closes ? CROSS + 2 : 0);
        graphics.drawString(font, fit(text.title.getString(), end - x - TEXT_X), x + TEXT_X, y + 7, text.gold ? GOLD : WHITE);
        end = x + WIDTH - 5; // the button is only as high as the first line
        int at = x + TEXT_X;
        // The names of goods in a message about a problem can be as long as they like, all of them stand in the hint.
        Line line = Currency.current().hasPurse() && (text.coins != 0 || !text.money.isEmpty() || text.rest.size() > 1) ? line(font, text, end - at) : new Line(null, 0, text.money.size(), text.rest.getFirst().getString());
        if (line.amount != null) {
            int color = style.color(text.coins > 0 ? StyleColor.FIELD_GAIN : StyleColor.FIELD_COST), sign = signWidth(font);
            graphics.drawString(font, sign(text.coins), at, y + 18, color);
            Money.right(graphics, font, line.amount, at + sign + line.amount.width(), y + 18, color);
            at += sign + line.amount.width() + line.gap;
        }
        for (StallSale.Money money : text.money.subList(0, line.items)) {
            String amount = signed(money.count());
            if (at + 10 + font.width(amount) > end) break;
            ItemWindow.smallItem(graphics, money.item(), at, y + 17);
            graphics.drawString(font, amount, at + 10, y + 18, style.color(money.count() > 0 ? StyleColor.FIELD_GAIN : StyleColor.FIELD_COST));
            at += 14 + font.width(amount);
        }
        graphics.drawString(font, fit(line.rest, end - at), at, y + 18, text.goldRest ? GOLD : FastColor.ARGB32.lerp(0.5F, style.color(StyleColor.FIELD_TEXT), style.color(StyleColor.FIELD_MUTED)));
        if (!closes) return;
        int left = x + WIDTH - CROSS - 4;
        graphics.blitSprite(style.sprite(onCross ? StyleSprite.BUTTON_HOVER : StyleSprite.BUTTON), left, y + 4, CROSS, CROSS);
        for (int i = 0; i < 6; i++) {
            graphics.fill(left + 3 + i, y + 7 + i, left + 4 + i, y + 8 + i, style.color(StyleColor.BUTTON_TEXT));
            graphics.fill(left + 8 - i, y + 7 + i, left + 9 - i, y + 8 + i, style.color(StyleColor.BUTTON_TEXT));
        }
    }

    private static String fit(String text, int room) {
        Font font = Minecraft.getInstance().font;
        return font.width(text) <= room ? text : font.plainSubstrByWidth(text, room - font.width("...")).stripTrailing() + "...";
    }

    /** @param sale what was sold, null for the message that stays */
    private static void small(GuiGraphics graphics, int x, int y, @Nullable StallSale sale) {
        graphics.blitSprite(Styles.active().sprite(StyleSprite.TOAST), x, y, SMALL, SMALL);
        if (sale != null && !sale.empty()) {
            graphics.renderItem(sale.item(), x + 4, y + 4);
            return;
        }
        StallIcon.draw(graphics, x + 2, y + 2, SMALL - 4);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 160);
        graphics.fill(x + SMALL - 8, y - 2, x + SMALL + 1, y + 8, 0xFF1A0505);
        graphics.fill(x + SMALL - 7, y - 1, x + SMALL, y + 7, RED);
        graphics.fill(x + SMALL - 4, y, x + SMALL - 3, y + 4, WHITE);
        graphics.fill(x + SMALL - 4, y + 5, x + SMALL - 3, y + 6, WHITE);
        graphics.pose().popPose();
    }
}
