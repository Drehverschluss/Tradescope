package com.drehverschluss.tradescope.coin;

import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.network.CurrencyNews;
import com.drehverschluss.tradescope.network.PurseNews;
import com.drehverschluss.tradescope.network.PurseRequest;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.ChatNotes;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.swap.Swaps;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Currency.Coin;
import com.drehverschluss.tradescope.trade.Wallet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;

/**
 * Everything that changes the money of a player, besides trading. Only the player ever hears how much it is. Server thread only.
 */
public final class Purses {
    /** What this client knows about the own purse. Set by the client. */
    public static LongSupplier onClient = () -> 0;

    /** The one menu of another mod that shows the purse as well, see its part in compat. */
    public static Predicate<AbstractContainerMenu> alsoIn = menu -> false;

    /** What a client knows. */
    private record Told(Currency currency, long money, long most) {}

    private static final Map<ServerPlayer, Told> TOLD = new WeakHashMap<>();

    private Purses() {}

    // ---------------------------------------------------------------- reading

    /** So much fits into a purse, with all smaller coins on top: 99999 gold 9 silver 9 bronze. */
    static long most(Currency currency) {
        return Math.addExact(Services.CONFIG.purseLimit(), 1L) * currency.coins().getFirst().value() - currency.step();
    }

    /** The same for the money in the stall of a player. 0 without coins. */
    public static long most() {
        Currency currency = Currency.current();
        return currency.hasPurse() ? most(currency) : 0;
    }

    /** For one calculation. Without coins there is none, whatever is in the purse stays there. */
    public static Wallet wallet(ServerPlayer player) {
        Currency currency = Currency.current();
        return currency.hasPurse() ? new Wallet(Purse.of(player).money(), most(currency)) : Wallet.NONE;
    }

    /** Also on the client, but there only for the own player. */
    public static long money(Player player) {
        if (!Currency.current().hasPurse()) return 0;
        return player instanceof ServerPlayer own ? Purse.of(own).money() : player.isLocalPlayer() ? onClient.getAsLong() : 0;
    }

    // ---------------------------------------------------------------- changing

    /** After a trade. Call it in the same moment in which the inventory changes. */
    public static void traded(ServerPlayer player, Wallet after) {
        if (Currency.current().hasPurse()) Purse.of(player).set(after.money());
    }

    /** Returns how much of it has really gone in. */
    public static long give(ServerPlayer player, long units) {
        long more = Math.clamp(units, 0, wallet(player).room());
        Purse.of(player).set(Purse.of(player).money() + more);
        return more;
    }

    /** Money that is there already in any case: what has no room in the purse comes as coins, and those fall to the ground if there is no room for them either. */
    public static void earned(ServerPlayer player, long units) {
        for (ItemStack stack : asCoins(units - give(player, units))) player.getInventory().placeItemBackInInventory(stack);
    }

    /** As items, stack by stack. What is less than the smallest coin is not in there. */
    public static List<ItemStack> asCoins(long units) {
        List<ItemStack> stacks = new ArrayList<>();
        long[] counts = Currency.current().split(units);
        for (int i = 0; i < counts.length; i++) for (long open = counts[i]; open > 0; ) {
            ItemStack stack = new ItemStack(Currency.current().coins().get(i).item());
            stack.setCount((int) Math.min(open, stack.getMaxStackSize()));
            open -= stack.getCount();
            stacks.add(stack);
        }
        return stacks;
    }

    /** What a player has written in the small window, named by the coins: the currency may be another one by now. 0 for no coins at all, below 0 if nobody can write that. */
    public static long written(List<PurseRequest.Chosen> coins) {
        Currency currency = Currency.current();
        if (coins.isEmpty()) return 0;
        long all = 0;
        for (PurseRequest.Chosen chosen : coins) {
            Coin coin = currency.coin(new ItemStack(chosen.item()));
            if (coin == null || chosen.count() < 0 || chosen.count() > currency.mostWritten() / coin.value()) return -1;
            all += coin.value() * chosen.count();
        }
        return currency.isWritten(all) ? all : -1;
    }

    /** All of it or nothing. */
    public static boolean take(ServerPlayer player, long units) {
        Purse purse = Purse.of(player);
        if (units < 0 || !Currency.current().hasPurse() || units > purse.money()) return false;
        purse.set(purse.money() - units);
        return true;
    }

    /** For operators. Never more than fits in. Returns what is in it then. */
    static long set(ServerPlayer player, long units) {
        long now = Math.clamp(units, 0, Math.max(0, wallet(player).most()));
        Purse.of(player).set(now);
        return now;
    }

    /** Puts coins of this stack into the purse, as many as fit. True if there were any. */
    private static boolean store(ServerPlayer player, ItemStack stack) {
        Coin coin = Currency.current().coin(stack);
        if (coin == null) return false;
        int count = (int) Math.min(stack.getCount(), wallet(player).room() / coin.value());
        if (count == 0) return false;
        stack.shrink(count);
        give(player, count * coin.value());
        return true;
    }

    private static boolean hasCoins(ServerPlayer player) {
        return player.getInventory().items.stream().anyMatch(stack -> Currency.current().coin(stack) != null) || Currency.current().coin(player.getOffhandItem()) != null;
    }

    /** Everything in the inventory. The largest coins first: if not all of them fit, as few as possible stay outside. */
    private static boolean storeAll(ServerPlayer player) {
        boolean stored = false;
        for (Coin coin : Currency.current().coins()) {
            for (ItemStack stack : player.getInventory().items) if (stack.is(coin.item())) stored |= store(player, stack);
            if (player.getOffhandItem().is(coin.item())) stored |= store(player, player.getOffhandItem());
        }
        return stored;
    }

    private static void stored(ServerPlayer player, boolean stored) {
        if (stored) player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.5F, 1.6F);
        player.getInventory().setChanged();
    }

    /** Would a right click with this item put it into the purse? Asked on both sides. */
    public static boolean isCoin(ItemStack stack) {
        return Currency.current().coin(stack) != null;
    }

    /** A right click with coins in the hand: this stack, or all of them while sneaking. */
    public static void clicked(ServerPlayer player, InteractionHand hand) {
        if (!isFree(player)) return;
        boolean stored = player.isSecondaryUseActive() ? storeAll(player) : store(player, player.getItemInHand(hand));
        stored(player, stored);
        if (player.isSecondaryUseActive() ? hasCoins(player) : isCoin(player.getItemInHand(hand))) ChatNotes.tell(player, "purse", full());
        tell(player, null);
    }

    private static Component full() {
        return Component.translatable("tradescope.purse.full");
    }

    /** While two players trade the slots are part of their trade, and other menus may have rules of their own. */
    private static boolean isFree(ServerPlayer player) {
        return !Swaps.isTrading(player) && isInWindow(player);
    }

    private static boolean isInWindow(ServerPlayer player) {
        return (player.containerMenu == player.inventoryMenu || player.containerMenu instanceof MerchantMenu || alsoIn.test(player.containerMenu));
    }

    /** Out of the small window of the purse, or a click on coins in a trade window. */
    public static void onRequest(ServerPlayer player, PurseRequest request) {
        boolean possible = Currency.current().hasPurse() && player.isAlive() && !player.isSpectator() && (isFree(player) || request.action() == PurseRequest.Action.STORE && (isInWindow(player) || player.containerMenu instanceof OwnStallMenu)); // one stack out of a slot is fine in every trade and in the own shop: it is still the same money
        Component problem = null;
        if (possible) {
            switch (request.action()) {
                case TAKE -> problem = takeOut(player, request);
                case STORE -> {
                    if (request.slot() < 0 || request.slot() >= player.getInventory().items.size()) break;
                    ItemStack stack = player.getInventory().items.get(request.slot());
                    stored(player, store(player, stack));
                    if (isCoin(stack)) problem = full();
                }
                case STORE_ALL -> {
                    stored(player, storeAll(player));
                    if (hasCoins(player)) problem = full();
                }
            }
            player.containerMenu.broadcastChanges();
        }
        TOLD.remove(player); // whatever has happened, this client asked and gets an answer
        tell(player, problem);
    }

    /** Exactly the chosen coins. What has no room stays in the purse, nothing ever falls to the ground. */
    @Nullable
    private static Component takeOut(ServerPlayer player, PurseRequest request) {
        long all = 0;
        for (PurseRequest.Chosen chosen : request.coins()) {
            Coin coin = Currency.current().coin(new ItemStack(chosen.item()));
            if (coin == null || chosen.count() < 0 || chosen.count() > PurseRequest.MOST) return null; // another currency by now, or no honest client
            all += coin.value() * chosen.count();
        }
        Purse purse = Purse.of(player);
        if (all <= 0 || all > purse.money()) return null;
        InventoryDraft slots = new InventoryDraft(player.getInventory().items, Inventory.getSelectionSize());
        long out = 0;
        for (PurseRequest.Chosen chosen : request.coins()) {
            Coin coin = Currency.current().coin(new ItemStack(chosen.item()));
            out += (chosen.count() - slots.insertSome(new ItemStack(coin.item()), chosen.count())) * coin.value();
        }
        purse.set(purse.money() - out);
        slots.writeTo(player.getInventory());
        return out == all ? null : Component.translatable(out == 0 ? "tradescope.purse.no_room" : "tradescope.purse.little_room");
    }

    /** The rest of the inventory is just about to fall to the ground. Usually the purse is safe. */
    public static void died(ServerPlayer player) {
        Currency currency = Currency.current();
        int percent = Services.CONFIG.purseLossOnDeath();
        if (!currency.hasPurse() || percent <= 0) return;
        Purse purse = Purse.of(player);
        long lost = purse.money() / 100 * percent + purse.money() % 100 * percent / 100;
        long[] counts = currency.split(lost);
        for (int i = 0; i < counts.length; i++) {
            Coin coin = currency.coins().get(i);
            for (long open = counts[i]; open > 0; ) {
                ItemStack stack = new ItemStack(coin.item());
                stack.setCount((int) Math.min(open, stack.getMaxStackSize()));
                open -= stack.getCount();
                purse.set(purse.money() - coin.value() * stack.getCount());
                player.drop(stack, true, false);
            }
        }
    }

    // ---------------------------------------------------------------- what the clients know

    /** At the end of every tick: whatever has changed, the player sees it at once. Without coins nobody hears anything. */
    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) tell(player, null);
    }

    public static void stopped() {
        TOLD.clear();
    }

    /** Before the answer to a trade, so a window never shows the old money together with the new offers. */
    public static void tell(ServerPlayer player, @Nullable Component problem) {
        Currency currency = Currency.current();
        Told before = TOLD.get(player);
        if (!currency.hasPurse()) {
            if (before != null && Services.NETWORK.sendToPlayer(player, CurrencyNews.of(currency))) TOLD.remove(player);
            return;
        }
        Told now = new Told(currency, Purse.of(player).money(), most(currency));
        if (now.equals(before) && problem == null) return;
        if ((before == null || !before.currency.equals(currency)) && !Services.NETWORK.sendToPlayer(player, CurrencyNews.of(currency))) return;
        if (Services.NETWORK.sendToPlayer(player, new PurseNews(now.money, now.most, java.util.Optional.ofNullable(problem)))) TOLD.put(player, now);
    }
}
