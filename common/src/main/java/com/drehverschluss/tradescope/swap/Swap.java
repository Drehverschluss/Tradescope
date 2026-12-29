package com.drehverschluss.tradescope.swap;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.network.swap.OfferedItem;
import com.drehverschluss.tradescope.network.swap.SwapEnded;
import com.drehverschluss.tradescope.network.swap.SwapInventory;
import com.drehverschluss.tradescope.network.swap.SwapOpened;
import com.drehverschluss.tradescope.network.swap.SwapSay;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import com.drehverschluss.tradescope.network.swap.SwapTalk.Kind;
import com.drehverschluss.tradescope.network.swap.SwapView;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.PlayerFile;
import com.drehverschluss.tradescope.stall.StallStatistics;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.SlotUse;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.TextFilter;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.ItemStack;

/**
 * A trade between two players, on the server. Both only note what they offer. After every change, whoever made it, some seconds have to
 * pass in which nothing changes, then both have to agree to the very same state. The time only runs while everything is fine: both have
 * room, and no offered item is changing by itself. Everything is exchanged in one step or nothing is.
 */
public final class Swap {
    /** Ticks between two updates nobody has asked for: a backpack can change in every single tick. */
    private static final int UPDATE = 4;
    /** Ticks an item has to keep still after it has changed by itself, only then the time begins to run. */
    static final int CALM = 2 * 20;
    static final int MAX_BREATH = 6;
    /** Ticks until a player may send one more line. */
    private static final int BREATH = 20;

    final int id;
    private final SwapSide a, b;
    private int state;
    /** From this tick on both can agree. As long as something is in the way it stays the whole time ahead. */
    private long quietFrom;
    private boolean blocked;
    /** The time has just stopped or begun to run: the players should see that at once. */
    private boolean urgent;
    private boolean over;
    /** The offered money is an amount in it. */
    private Currency currency = Currency.current();

    Swap(int id, ServerPlayer a, ServerPlayer b) {
        this.id = id;
        this.a = new SwapSide(a);
        this.b = new SwapSide(b);
        this.a.agreed = Swaps.settings(a).agrees();
        this.b.agreed = Swaps.settings(b).agrees();
    }

    void open() {
        send(a, new SwapOpened(id, b.player.getUUID(), b.player.getName().getString()));
        send(b, new SwapOpened(id, a.player.getUUID(), a.player.getName().getString()));
        update(true);
    }

    @Nullable
    SwapSide side(ServerPlayer player) {
        return a.player == player ? a : b.player == player ? b : null;
    }

    private SwapSide other(SwapSide side) {
        return side == a ? b : a;
    }

    ServerPlayer partner(ServerPlayer player) {
        return a.player == player ? b.player : a.player;
    }

    boolean isOver() {
        return over;
    }

    private static void send(SwapSide side, CustomPacketPayload packet) {
        Services.NETWORK.sendToPlayer(side.player, packet);
    }

    // ---------------------------------------------------------------- the end

    /** Why this player cannot go on, null if everything is fine. */
    @Nullable
    private SwapEnd problem(SwapSide side) {
        ServerPlayer player = side.player;
        if (player.hasDisconnected()) return SwapEnd.GONE;
        if (!player.isAlive()) return SwapEnd.DIED;
        if (player.isSpectator()) return SwapEnd.UNABLE;
        if (player.isRemoved()) return SwapEnd.GONE;
        return player.containerMenu != player.inventoryMenu ? SwapEnd.OTHER_WINDOW : null;
    }

    /** Must be asked before everything else: things may have happened since the last tick. */
    private boolean goesOn() {
        if (over) return false;
        if (!Services.CONFIG.swapsEnabled()) {
            end(null, SwapEnd.TURNED_OFF);
            return false;
        }
        for (SwapSide side : new SwapSide[] {a, b}) {
            SwapEnd problem = problem(side);
            if (problem == null) continue;
            end(side, problem);
            return false;
        }
        if (Swaps.areClose(a.player, b.player)) return true;
        end(null, SwapEnd.TOO_FAR);
        return false;
    }

    /** @param because the player who is the reason, null if it is nobody or both */
    void end(@Nullable SwapSide because, SwapEnd reason) {
        if (over) return;
        over = true;
        for (SwapSide side : new SwapSide[] {a, b}) {
            side.putDown();
            if (!side.player.hasDisconnected()) send(side, new SwapEnded(id, reason, side == because));
        }
        Swaps.forget(this);
    }

    // ---------------------------------------------------------------- offers

    void tick() {
        if (!goesOn()) return;
        look();
        check();
        if (Swaps.now() % BREATH == 0) for (SwapSide side : new SwapSide[] {a, b}) {
            side.breath = Math.min(MAX_BREATH, side.breath + 1);
            side.turns = Math.min(MAX_BREATH, side.turns + 1);
        }
        // The clients count the seconds themselves. When it is time they get the word of the server.
        if (urgent || Swaps.now() == quietFrom) update(true);
        else if (Swaps.now() % UPDATE == 0) update(false);
    }

    /** Is everything as it has to be for a trade? If not, the time stands still and nobody has agreed to anything. */
    private void check() {
        boolean news = a.check(b, Swaps.now()) | b.check(a, Swaps.now());
        for (SwapSide side : new SwapSide[] {a, b}) if (side.ready && side.isHolding()) { // only this one, it is no change of the trade
            side.ready = false;
            news = urgent = true;
        }
        boolean before = blocked;
        blocked = !isEmpty() && (a.trouble != SwapTrouble.NONE || b.trouble != SwapTrouble.NONE);
        if (blocked || before) quietFrom = Swaps.now() + Services.CONFIG.swapQuietTicks(); // the whole time is still ahead when it begins to run
        if (blocked) {
            news |= a.ready || b.ready;
            a.ready = b.ready = false;
        }
        if (news) a.outdated = b.outdated = true;
        urgent |= before != blocked;
    }

    /** Finds out what has happened to the offered items. */
    private void look() {
        for (SwapSide side : new SwapSide[] {a, b}) {
            Follow now = side.follow();
            change(side, now.offer(), now.changed());
        }
        if (!currency.equals(Currency.current())) { // another amount than both have seen
            for (SwapSide side : new SwapSide[] {a, b}) if (side.money > 0) {
                side.money = 0;
                tellMoney(side, Kind.REMOVED, SwapTalk.ALL_MONEY); // the old amount means nothing any more
            }
            currency = Currency.current();
            changed();
        }
        // The other one only reads that it is gone. Why is nobody's business.
        for (SwapSide side : new SwapSide[] {a, b}) if (side.money > 0 && side.money > side.affordable()) changeMoney(side, 0);
    }

    private void changed() {
        state++;
        a.ready = b.ready = false;
        a.outdated = b.outdated = true;
        quietFrom = Swaps.now() + Services.CONFIG.swapQuietTicks();
    }

    /** The same as {@link #change} for the money, and the only place where it changes. */
    private void changeMoney(SwapSide side, long money) {
        long by = money - side.money;
        if (by == 0) return;
        side.money = money;
        changed();
        tellMoney(side, by > 0 ? Kind.ADDED : Kind.REMOVED, Math.abs(by));
    }

    private void tellMoney(SwapSide who, Kind kind, long money) {
        for (SwapSide side : new SwapSide[] {a, b}) send(side, new SwapTalk(id, kind, side == who, "", ItemStack.EMPTY, 0, -1, money));
    }

    /** The only place where an offer changes. If it is really another one, nobody has agreed to it yet. */
    private void change(SwapSide side, List<SlotUse> offer, List<Follow.Changed> byItself) {
        List<Places.Change> changes = Places.changes(side.offer, offer);
        if (changes.isEmpty()) {
            if (!sameSlots(side.offer, offer)) { // moved, that starts nothing again
                side.outdated = true;
                other(side).outdated |= isShown();
            }
            side.offer = offer;
            return;
        }
        side.offer = offer;
        changed();
        for (Follow.Changed changed : byItself) if (side.hasChanged(changed, Swaps.now())) tell(side, Kind.CHANGED, changed.now(), 1);
        for (Places.Change change : changes) {
            boolean itself = byItself.stream().anyMatch(changed -> ItemStack.isSameItemSameComponents(change.by() > 0 ? changed.now() : changed.before(), change.item()));
            if (!itself) tell(side, change.by() > 0 ? Kind.ADDED : Kind.REMOVED, change.item(), Math.abs(change.by()));
        }
    }

    private static boolean sameSlots(List<SlotUse> one, List<SlotUse> other) {
        if (one.size() != other.size()) return false;
        for (int i = 0; i < one.size(); i++) if (one.get(i).slot() != other.get(i).slot() || one.get(i).count() != other.get(i).count()) return false;
        return true;
    }

    void offer(SwapSide side, int number, List<OfferedItem> items, List<Chosen> coins) {
        if (!goesOn()) return;
        look();
        List<SlotUse> wanted = side.wanted(items);
        side.number = number;
        if (wanted != null) change(side, wanted, List.of());
        long money = Purses.written(coins);
        if (money >= 0 && money <= side.affordable()) changeMoney(side, money);
        else look(); // the coins of it may lie on the table now
        check();
        side.outdated = true; // also if nothing has come of it: the client waits for the answer
        update(true);
    }

    private long waiting() {
        return isEmpty() ? 0 : Math.max(0, quietFrom - Swaps.now());
    }

    private boolean isEmpty() {
        return a.offer.isEmpty() && b.offer.isEmpty() && a.money == 0 && b.money == 0;
    }

    /** After every click on a slot. The next tick would be too late: the item may be put down again by then. */
    void clicked(SwapSide side) {
        if (!side.ready || !side.isHolding() || !goesOn()) return;
        look();
        check();
        update(true);
    }

    void confirm(SwapSide side, int seen, boolean ready) {
        if (!goesOn()) return;
        look();
        check();
        side.outdated = true;
        if (!ready) {
            if (side.ready) other(side).outdated = true;
            side.ready = false;
        } else if (seen == state && !isEmpty() && !blocked && waiting() == 0 && !side.isHolding()) {
            side.ready = true;
            other(side).outdated = true;
            if (other(side).ready) exchange();
        }
        update(true);
    }

    /** Both have agreed to this state, it is quiet, and there is room. */
    private void exchange() {
        if (a.isHolding() || b.isHolding()) return; // nobody has agreed like that, see check(). But then there might be no slot left for it
        SwapSide.After forA = a.after(b), forB = b.after(a);
        if (forA == null || forB == null) return;
        List<ItemStack> oldA = a.copyOfInventory(), oldB = b.copyOfInventory();
        try {
            forA.slots().writeTo(a.player.getInventory());
            forB.slots().writeTo(b.player.getInventory());
        } catch (RuntimeException | LinkageError e) { // another mod that looks after inventories
            a.restore(oldA);
            b.restore(oldB);
            Constants.LOG.error("The trade between {} and {} failed, both have their items back", a.player.getScoreboardName(), b.player.getScoreboardName(), e);
            end(null, SwapEnd.FAILED);
            return;
        }
        if (a.money > 0 || b.money > 0) { // nothing can go wrong with a number
            Purses.traded(a.player, forA.wallet());
            Purses.traded(b.player, forB.wallet());
        }
        if (Services.CONFIG.logsSwaps()) Constants.LOG.info("{} and {} have traded: {} for {}", a.player.getScoreboardName(), b.player.getScoreboardName(), text(a), text(b));
        for (SwapSide side : new SwapSide[] {a, b}) {
            side.offer = List.of();
            side.money = 0;
            side.ready = false;
            side.follow(); // from here on it is another inventory
            side.outdated = true;
            side.player.inventoryMenu.broadcastChanges();
            StallStatistics.swapped(side.player);
            send(side, new SwapTalk(id, Kind.DONE, true, "", ItemStack.EMPTY, 0, -1));
        }
        state++;
        check();
        for (SwapSide side : new SwapSide[] {a, b}) PlayerFile.save(side.player); // both right now, or one of them could have everything after a crash. Between the two files are some milliseconds
    }

    private static String text(SwapSide side) {
        return Stream.concat(Places.kinds(side.offer).stream().map(ItemStack::toString), side.money > 0 ? Stream.of(Coins.log(side.money)) : Stream.empty()).collect(Collectors.joining(", ", "[", "]"));
    }

    // ---------------------------------------------------------------- what the players see

    /** @param all also what can wait: the slots of the other inventory */
    private void update(boolean all) {
        for (SwapSide side : new SwapSide[] {a, b}) {
            side.tellLocked();
            SwapSide other = other(side);
            boolean shown = isShown();
            if (shown) {
                Map<Integer, ItemStack> news = side.news(other);
                if (!news.isEmpty()) send(side, new SwapInventory(id, news));
            }
            if (!all && !side.outdated) continue;
            List<SlotUse> theirs = shown ? other.offer : Places.of(other.offer).stream().map(place -> new SlotUse(-1, place.getCount(), place.copyWithCount(1))).toList(); // not even in how many slots it lies
            send(side, new SwapView(id, side.number, state, side.offer, theirs, side.ready, other.ready, (int) waiting(), !blocked, side.trouble, other.trouble, side.restless, other.restless, side.locked, other.locked, side.agreed, other.agreed, side.money, other.money));
            side.outdated = false;
        }
        urgent = false;
    }

    /** Only as long as both want it. Until then nothing about the other inventory leaves the server. */
    private boolean isShown() {
        return a.agreed && b.agreed;
    }

    /** That is no change of the trade: who has agreed to it still does, and the time runs on. */
    void show(SwapSide side, boolean agreed) {
        if (!goesOn()) return;
        side.outdated = true; // also if it was too often: then the tick jumps back
        if (side.agreed != agreed && (side.turns > 0 || !agreed)) { // hiding always works
            side.turns = Math.max(0, side.turns - 1);
            side.agreed = agreed;
            for (SwapSide each : new SwapSide[] {a, b}) {
                each.seesNothing();
                each.outdated = true;
            }
        }
        update(true);
    }

    private void tell(SwapSide who, Kind kind, ItemStack item, int count) {
        for (SwapSide side : new SwapSide[] {a, b}) send(side, new SwapTalk(id, kind, side == who, "", item, count, -1));
    }

    private boolean outOfBreath(SwapSide side) {
        if (side.breath-- > 0) return false;
        side.breath = 0;
        send(side, new SwapTalk(id, Kind.TOO_FAST, true, "", ItemStack.EMPTY, 0, -1));
        return true;
    }

    /**
     * Hands something on to the other player. It exists only on the way: nothing of it is kept, logged or put into the public chat, and it
     * is never a command. A server with a text filter does not get this chat: unfiltered it would break the rules there, and the filter
     * writes texts it cannot check into the log.
     */
    void say(SwapSide side, String raw) {
        if (!goesOn()) return;
        String text = StringUtil.filterText(raw).strip(); // no control characters, no color codes
        if (text.isEmpty() || text.length() > SwapSay.MAX_LENGTH || side.player.getChatVisibility() == ChatVisiblity.HIDDEN || outOfBreath(side)) return;
        SwapSide other = other(side);
        boolean heard = Services.CONFIG.swapChat() && side.player.getTextFilter() == TextFilter.DUMMY && other.player.getTextFilter() == TextFilter.DUMMY && other.player.getChatVisibility() == ChatVisiblity.FULL;
        if (heard) for (SwapSide each : new SwapSide[] {a, b}) send(each, new SwapTalk(id, Kind.SAID, each == side, text, ItemStack.EMPTY, 0, -1));
        else send(side, new SwapTalk(id, Kind.NOT_HEARD, true, "", ItemStack.EMPTY, 0, -1));
    }

    /** The client only names a slot, what is in it says the server. */
    void point(SwapSide side, boolean own, int slot) {
        if (!goesOn()) return;
        SwapSide where = own ? side : other(side);
        if (!own && !isShown() || slot < 0 || slot >= where.inventory().size()) return;
        ItemStack stack = where.inventory().get(slot).copy();
        if (stack.isEmpty() || outOfBreath(side)) return;
        for (SwapSide each : new SwapSide[] {a, b}) send(each, new SwapTalk(id, own ? Kind.SHOWN : Kind.POINTED, each == side, "", stack, stack.getCount(), each == where || isShown() ? slot : -1));
    }
}
