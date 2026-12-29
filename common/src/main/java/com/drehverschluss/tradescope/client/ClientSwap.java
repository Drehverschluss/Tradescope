package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.screen.MerchantWindow;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.SomebodyWaits;
import com.drehverschluss.tradescope.network.swap.OfferedItem;
import com.drehverschluss.tradescope.network.swap.SwapChoice;
import com.drehverschluss.tradescope.network.swap.SwapConfirm;
import com.drehverschluss.tradescope.network.swap.SwapEnded;
import com.drehverschluss.tradescope.network.swap.SwapInventory;
import com.drehverschluss.tradescope.network.swap.SwapLeave;
import com.drehverschluss.tradescope.network.swap.SwapOffer;
import com.drehverschluss.tradescope.network.swap.SwapOpened;
import com.drehverschluss.tradescope.network.swap.SwapPoint;
import com.drehverschluss.tradescope.network.swap.SwapSay;
import com.drehverschluss.tradescope.network.swap.SwapShow;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import com.drehverschluss.tradescope.network.swap.SwapView;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.swap.Places;
import com.drehverschluss.tradescope.swap.SwapTrouble;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.SlotUse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A trade with another player as the client knows it. It decides nothing: the own offer is shown at once, but what counts is what the
 * server sends back, and only that can be confirmed.
 */
public final class ClientSwap {
    /** How long a changed place blinks and an item somebody means lights up, in milliseconds. */
    public static final int BLINK = 2400;
    private static final int MAX_LINES = 100;
    /** The number changes this much later, in milliseconds: an item that changes every few seconds must not make it flicker between two packets. */
    private static final int LATE = 250;

    /** Something in one of the places that has just changed. */
    public record Blink(int place, boolean more, long until) {}

    @Nullable
    private static ClientSwap current;
    /** What the server knows about the settings, null if it has to be told. */
    @Nullable
    private static SwapChoice told;

    public final int id;
    public final String partner;
    private final java.util.UUID partnerId;
    private SwapView view;
    /** The own offer with clicks the server does not know yet. */
    private List<SlotUse> own = List.of();
    /** The same for the own money, in the smallest coin. */
    private long money;
    private int number;
    /** Something has hung at the mouse since the server said that this player has agreed. */
    private boolean holds;
    /** What the player has told the server the last time with the button: agreed, or taken back. */
    private boolean asked;
    private long quietUntil;
    private final ItemStack[] theirs = new ItemStack[Inventory.INVENTORY_SIZE];
    private final List<SwapTalk> lines = new ArrayList<>();
    private int linesVersion;
    private List<Blink> ownBlinks = List.of(), theirBlinks = List.of();
    /** The money has just changed, null if it has not. There is only one place for it. */
    @Nullable
    private Blink ownMoneyBlink, theirMoneyBlink;
    /** Slots somebody means, in both inventories: until when they light up. */
    private final long[] ownPointed = new long[Inventory.INVENTORY_SIZE], theirPointed = new long[Inventory.INVENTORY_SIZE];

    private ClientSwap(SwapOpened opened) {
        id = opened.swap();
        partner = opened.name();
        partnerId = opened.partner();
        view = new SwapView(id, 0, 0, List.of(), List.of(), false, false, 0, true, SwapTrouble.NONE, SwapTrouble.NONE, 0, 0, 0, 0, false, false, 0, 0);
        Arrays.fill(theirs, ItemStack.EMPTY);
    }

    // ---------------------------------------------------------------- packets

    public static void receive(SwapOpened opened) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        current = new ClientSwap(opened);
        ClientBoxes.clear();
        minecraft.setScreen(new SwapScreen(current, minecraft.player));
    }

    public static void receive(SwapView view) {
        if (current != null && current.id == view.swap()) current.take(view);
    }

    public static void receive(SwapInventory news) {
        if (current == null || current.id != news.swap()) return;
        news.slots().forEach((slot, stack) -> { if (slot >= 0 && slot < current.theirs.length) current.theirs[slot] = stack; });
    }

    public static void receive(SwapTalk line) {
        if (current != null && current.id == line.swap()) current.hear(line);
    }

    public static void receive(SwapEnded ended) {
        if (current == null || current.id != ended.swap()) return;
        String partner = current.partner;
        current = null;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof SwapScreen) minecraft.setScreen(null);
        if (minecraft.player != null && !(ended.own() && ended.reason() == com.drehverschluss.tradescope.swap.SwapEnd.LEFT)) {
            minecraft.player.displayClientMessage(Component.translatable(ended.reason().key(ended.own()), partner).withStyle(ChatFormatting.YELLOW), false);
        }
    }

    /** Somebody would like to have the merchant. Small in the trade window; the window of the game has no place for it, then it is in the chat. */
    public static void receive(SomebodyWaits waiting) {
        Minecraft minecraft = Minecraft.getInstance();
        Component text = Component.translatable("tradescope.busy.waiting", waiting.name());
        if (minecraft.screen instanceof MerchantWindow window) window.showWaiting(text);
        else if (minecraft.player != null) minecraft.player.displayClientMessage(text.copy().withStyle(ChatFormatting.GRAY), false);
    }

    private void take(SwapView now) {
        holds &= now.ready(); // the server has noticed
        boolean answered = now.number() == number;
        List<ItemStack> theirPlaces = Places.of(view.theirs());
        if (!now.shown() && view.shown()) Arrays.fill(theirs, ItemStack.EMPTY);
        theirBlinks = blinks(theirBlinks, view.theirs(), now.theirs(), theirPlaces);
        theirMoneyBlink = blink(theirMoneyBlink, view.theirMoney(), now.theirMoney());
        if (answered) {
            ownMoneyBlink = blink(ownMoneyBlink, money, now.money());
            money = now.money();
            ownBlinks = blinks(ownBlinks, own, now.own(), Places.of(own)); // only what the player has not done
            own = now.own();
        }
        view = now;
        quietUntil = Util.getMillis() + now.quiet() * 50L;
    }

    @Nullable
    private static Blink blink(@Nullable Blink before, long old, long now) {
        return old == now ? before : new Blink(0, now > old, Util.getMillis() + BLINK);
    }

    /** More of something blinks where it lies, less of it as well; what is gone blinks where it was. */
    private static List<Blink> blinks(List<Blink> before, List<SlotUse> old, List<SlotUse> now, List<ItemStack> oldPlaces) {
        long time = Util.getMillis();
        List<Places.Change> changes = Places.changes(old, now);
        List<Blink> blinks = new ArrayList<>(before.stream().filter(blink -> blink.until() > time).toList());
        if (changes.isEmpty()) return blinks;
        List<ItemStack> places = Places.of(now);
        for (Places.Change change : changes) {
            boolean there = places.stream().anyMatch(place -> ItemStack.isSameItemSameComponents(place, change.item()));
            List<ItemStack> where = there ? places : oldPlaces;
            for (int i = 0; i < where.size(); i++) {
                if (!ItemStack.isSameItemSameComponents(where.get(i), change.item())) continue;
                int place = i;
                blinks.removeIf(blink -> blink.place() == place && (!blink.more() || change.by() < 0)); // red counts more than yellow
                if (blinks.stream().noneMatch(blink -> blink.place() == place) || change.by() < 0) blinks.add(new Blink(place, change.by() > 0, time + BLINK));
            }
        }
        return blinks;
    }

    private void hear(SwapTalk line) {
        if (line.kind() == SwapTalk.Kind.SAID && !line.own() && Minecraft.getInstance().isBlocked(partnerId)) return;
        if (line.kind() == SwapTalk.Kind.POINTED && line.slot() >= 0 && line.slot() < theirPointed.length) (line.own() ? theirPointed : ownPointed)[line.slot()] = Util.getMillis() + BLINK;
        if (line.kind() == SwapTalk.Kind.SHOWN && line.slot() >= 0 && line.slot() < ownPointed.length) (line.own() ? ownPointed : theirPointed)[line.slot()] = Util.getMillis() + BLINK;
        SwapTalk last = lines.isEmpty() ? null : lines.getLast();
        boolean again = last != null && last.kind() == line.kind() && last.own() == line.own();
        // Sixteen clicks on iron are one line.
        if (again && line.money() > 0 && last.money() > 0 && line.money() != SwapTalk.ALL_MONEY && last.money() != SwapTalk.ALL_MONEY) {
            lines.set(lines.size() - 1, new SwapTalk(id, line.kind(), line.own(), "", line.item(), 0, -1, last.money() + line.money()));
        } else if (again && line.money() == 0 && last.money() == 0 && (line.kind() == SwapTalk.Kind.ADDED || line.kind() == SwapTalk.Kind.REMOVED) && ItemStack.isSameItemSameComponents(last.item(), line.item())) {
            lines.set(lines.size() - 1, new SwapTalk(id, line.kind(), line.own(), "", line.item(), last.count() + line.count(), -1));
        } else if (!again || line.kind() != SwapTalk.Kind.TOO_FAST && line.kind() != SwapTalk.Kind.NOT_HEARD) lines.add(line);
        if (lines.size() > MAX_LINES) lines.removeFirst();
        linesVersion++;
    }

    // ---------------------------------------------------------------- reading

    public boolean isOver() {
        return current != this;
    }

    public SwapView view() {
        return view;
    }

    public List<SlotUse> own() {
        return own;
    }

    /** The own money on the table, in the smallest coin. */
    public long money() {
        return money;
    }

    /** What the player can offer: the purse and all coins that do not lie on the table as items. */
    public long affordable() {
        Currency currency = Currency.current();
        if (!currency.hasPurse()) return 0;
        InventoryDraft left = new InventoryDraft(Minecraft.getInstance().player.getInventory().items);
        for (SlotUse use : own) if (ItemStack.isSameItemSameComponents(left.get(use.slot()), use.item())) left.take(use.slot(), Math.min(use.count(), left.get(use.slot()).getCount()));
        return currency.units(left, ClientPurse.wallet());
    }

    @Nullable
    public Blink moneyBlink(boolean own) {
        return own ? ownMoneyBlink : theirMoneyBlink;
    }

    /** Has this player agreed? */
    public boolean isReady() {
        return view.ready() && !holds;
    }

    /**
     * The player has just taken something into the hand, and that is no agreement any more. The server sees that by itself, but not if it has refused the click because it knows of other items than
     * this client. So it is told as well: it must never think that somebody has agreed whose window says something else.
     */
    public void holdsSomething() {
        if (view.ready() && !holds || asked) confirm(false);
        holds = view.ready();
    }

    /** The server has not seen the last click yet. */
    public boolean isWaiting() {
        return view.number() != number;
    }

    public ItemStack theirs(int slot) {
        return theirs[slot];
    }

    /** Seconds until both can confirm, rounded up. They stand still as long as something is in the way. */
    public int seconds() {
        long whole = view.quiet() * 50L, left = view.running() ? quietUntil - Util.getMillis() : whole;
        return left <= 0 ? 0 : (int) Math.min(Math.ceilDiv(whole, 1000L), Math.ceilDiv(left + LATE, 1000L));
    }

    public boolean mayConfirm() {
        return !isWaiting() && !view.isEmpty() && view.running() && seconds() == 0;
    }

    public List<SwapTalk> lines() {
        return lines;
    }

    public int linesVersion() {
        return linesVersion;
    }

    public List<Blink> blinks(boolean own) {
        return own ? ownBlinks : theirBlinks;
    }

    public boolean isPointed(boolean own, int slot) {
        return (own ? ownPointed : theirPointed)[slot] > Util.getMillis();
    }

    /** Players who have turned the chat off get and send nothing here either. */
    public static boolean hasChat() {
        return Minecraft.getInstance().options.chatVisibility().get() != net.minecraft.world.entity.player.ChatVisiblity.HIDDEN;
    }

    // ---------------------------------------------------------------- doing

    /** @return false if there is no place for it */
    public boolean offer(List<SlotUse> offer) {
        if (Places.of(offer).size() > Places.MAX) return false;
        own = List.copyOf(offer);
        send();
        return true;
    }

    /** The player has just moved something: what no longer lies in the slot where it was offered is taken back. Moved by other mods it stays offered, the server follows it. */
    public void release() {
        List<ItemStack> now = Minecraft.getInstance().player.getInventory().items;
        int[] free = now.stream().mapToInt(ItemStack::getCount).toArray();
        List<SlotUse> rest = new ArrayList<>();
        boolean same = true;
        for (SlotUse use : own) {
            int count = ItemStack.isSameItemSameComponents(now.get(use.slot()), use.item()) ? Math.min(use.count(), free[use.slot()]) : 0;
            free[use.slot()] -= count;
            same &= count == use.count();
            if (count > 0) rest.add(new SlotUse(use.slot(), count, use.item()));
        }
        if (!same) offer(rest);
    }

    /** @param money in the smallest coin */
    public void offerMoney(long money) {
        if (money == this.money) return;
        this.money = money;
        send();
    }

    private void send() {
        Services.NETWORK.sendToServer(new SwapOffer(id, ++number, OfferedItem.of(own, Minecraft.getInstance().player.registryAccess()), money == 0 ? List.of() : Chosen.of(Currency.current(), money)));
    }

    public void confirm(boolean ready) {
        asked = ready;
        Services.NETWORK.sendToServer(new SwapConfirm(id, view.state(), ready));
    }

    public void say(String text) {
        Services.NETWORK.sendToServer(new SwapSay(id, text));
    }

    /** Means an item of the other inventory. */
    public void point(int slot) {
        Services.NETWORK.sendToServer(new SwapPoint(id, false, slot));
    }

    /** Shows an item of the own inventory in the chat of the window, without offering it. */
    public void show(int slot) {
        Services.NETWORK.sendToServer(new SwapPoint(id, true, slot));
    }

    /** The own tick for showing the inventories. */
    public void agree(boolean agreed) {
        Services.NETWORK.sendToServer(new SwapShow(id, agreed));
    }

    public void leave() {
        if (isOver()) return;
        current = null;
        Services.NETWORK.sendToServer(new SwapLeave(id));
    }

    // ---------------------------------------------------------------- every tick

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (player == null || minecraft.getConnection() == null) {
            current = null;
            told = null;
            return;
        }
        SwapChoice settings = new SwapChoice(ClientServices.CLIENT.tradeRequests(), ClientServices.CLIENT.agreesAtOnce());
        if (!settings.equals(told) && Services.NETWORK.sendToServer(settings)) told = settings;
        if (current != null && isElsewhere(minecraft)) current.leave();
    }

    /** Recipes may be in front of the window for a while. Every other window means that the player is no longer trading. */
    private static boolean isElsewhere(Minecraft minecraft) {
        return minecraft.screen == null || minecraft.screen instanceof AbstractContainerScreen<?> && !(minecraft.screen instanceof SwapScreen) || minecraft.screen instanceof ChatScreen || minecraft.screen instanceof PauseScreen;
    }
}
