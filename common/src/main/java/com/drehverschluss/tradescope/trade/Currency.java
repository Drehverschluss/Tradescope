package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.inventory.InventoryDraft;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What the player pays with. Prices are always emeralds, taken from the offers; the coins are the items that change hands.
 * Both are separate on purpose: with other coins an offer still asks for emeralds, but the player pays in coins.
 */
public final class Currency {
    /**
     * One item to pay with.
     *
     * @param value  worth in the smallest unit of this currency
     * @param change handed out as change; other coins are only accepted, or handed out if an offer itself pays with them
     * @param name   what an amount calls it, a text or a translation key; empty for the name of the item
     */
    public record Coin(Item item, long value, boolean change, String name) {
        public Coin(Item item, long value, boolean change) {
            this(item, value, change, "");
        }
    }

    private static final Map<Item, Integer> EMERALD_PRICES = Map.of(Items.EMERALD, 1, Items.EMERALD_BLOCK, 9);

    /** Emeralds and emerald blocks, change in single emeralds like vanilla. */
    public static final Currency EMERALDS = new Currency(1, List.of(new Coin(Items.EMERALD, 1, true), new Coin(Items.EMERALD_BLOCK, 9, false)));

    /** For the stalls of players: an emerald is an emerald. A block is an item like every other one, so nothing is ever changed into something else. */
    public static final Currency STALL = new Currency(1, List.of(new Coin(Items.EMERALD, 1, true)), Map.of(Items.EMERALD, 1), false);

    /** Also asked by the threads that make new villages. */
    private static volatile Currency current = EMERALDS;

    /** Empty at the stall of a player with coins: there every item is only an item, also an emerald, and the price is an amount. */
    private final Map<Item, Integer> prices;
    private final long emeraldValue;
    /** Highest value first. */
    private final List<Coin> coins;
    /** Money goes into the purse of the player, and single pieces can be traded. */
    private final boolean purse;
    /** Smallest coin handed out as change: amounts are rounded to it. */
    private final long step;
    /** See {@link #atStall}. */
    @Nullable
    private Currency stall;

    public Currency(long emeraldValue, List<Coin> coins) {
        this(emeraldValue, coins, EMERALD_PRICES, false);
    }

    /** @param prices what the offers ask for and how many emeralds that is */
    private Currency(long emeraldValue, List<Coin> coins, Map<Item, Integer> prices, boolean purse) {
        this.emeraldValue = emeraldValue;
        this.prices = prices;
        this.coins = coins.stream().sorted(Comparator.comparingLong(Coin::value).reversed()).toList();
        this.purse = purse;
        this.step = coins.stream().filter(Coin::change).mapToLong(Coin::value).min().orElse(0);
        if (emeraldValue <= 0 || step <= 0) throw new IllegalArgumentException("A currency needs an emerald value and at least one coin for change");
        for (Coin coin : coins) {
            if (coin.value() <= 0 || coin.value() % step != 0) {
                throw new IllegalArgumentException(coin.item() + ": the value must be a multiple of the smallest coin (" + step + ")");
            }
        }
    }

    /**
     * Coins and a purse for them. Emeralds are goods then, only in the offers they still stand for the price.
     *
     * @param emeraldValue what one emerald in an offer is worth, in the unit the values of the coins have
     */
    public static Currency ofCoins(long emeraldValue, List<Coin> coins) {
        return new Currency(emeraldValue, coins, EMERALD_PRICES, true);
    }

    /** The currency in use. On a client the one of its server. */
    public static Currency current() {
        return current;
    }

    /** What counts at the stalls of players: with coins the same ones and the purse, but nothing in an offer is money by itself. The price of a row is an amount or real items. */
    public static Currency atStall() {
        Currency now = current;
        if (!now.purse) return STALL;
        if (now.stall == null) now.stall = new Currency(now.emeraldValue, now.coins, Map.of(), true);
        return now.stall;
    }

    public static void use(Currency currency) {
        if (!currency.equals(current)) current = currency;
    }

    private static boolean is(ItemStack stack, Item item) {
        return stack.is(item) && stack.getComponentsPatch().isEmpty(); // a named emerald is a keepsake, not money
    }

    /** Does the player have a purse? Then the goods can be traded one by one as well. */
    public boolean hasPurse() {
        return purse;
    }

    /** What one emerald in an offer is worth, in the smallest unit. */
    public long emeraldValue() {
        return emeraldValue;
    }

    /** Highest value first. */
    public List<Coin> coins() {
        return coins;
    }

    /** All amounts are a multiple of it. */
    public long step() {
        return step;
    }

    /** Is this part of an offer a price (or a payout) and not an item? */
    public boolean isMoney(ItemStack inOffer) {
        return worth(inOffer).signum() > 0;
    }

    /** Do offers of the game mean a price with it? */
    boolean isEmeralds(ItemStack inOffer) {
        return !inOffer.isEmpty() && inOffer.getComponentsPatch().isEmpty() && prices.containsKey(inOffer.getItem());
    }

    /** Worth of a part of an offer in emeralds, 0 if it is not money. */
    public Fraction worth(ItemStack inOffer) {
        if (inOffer.isEmpty() || prices.isEmpty() || !inOffer.getComponentsPatch().isEmpty()) return Fraction.ZERO;
        Integer price = prices.get(inOffer.getItem());
        if (price != null) return Fraction.of(price).times(inOffer.getCount());
        for (Coin coin : coins) if (is(inOffer, coin.item())) return inEmeralds(coin.value()).times(inOffer.getCount());
        return Fraction.ZERO;
    }

    /** Can the player pay with this? Not everything offers call a price: with coins emeralds are goods. */
    public boolean pays(ItemStack owned) {
        return !owned.isEmpty() && coins.stream().anyMatch(coin -> is(owned, coin.item()));
    }

    /** The coin that goes into the purse with this item, null if it is none. */
    @Nullable
    public Coin coin(ItemStack owned) {
        return !purse || owned.isEmpty() ? null : coins.stream().filter(coin -> is(owned, coin.item())).findFirst().orElse(null);
    }

    public Fraction inEmeralds(long units) {
        return new Fraction(units, emeraldValue);
    }

    /** An amount that is rounded already, in the smallest unit. */
    public long units(Fraction emeralds) {
        return emeralds.times(emeraldValue).floor();
    }

    /** As much as a price or an offer to another player can be: 999 of the largest coin with all smaller ones. */
    public long mostWritten() {
        return coins.getFirst().value() * 1000 - step;
    }

    /** Can somebody have written this amount? It is no more than that and consists of whole coins. */
    public boolean isWritten(long units) {
        return units >= step && units <= mostWritten() && units % step == 0;
    }

    /** An amount from before, maybe in other coins: without what is less than the smallest one. */
    public long inCoins(long units) {
        return units - units % step;
    }

    /** All the money in the slots, in emeralds. */
    public Fraction owned(InventoryDraft slots) {
        return owned(slots, Wallet.NONE);
    }

    /** The same with the purse. */
    public Fraction owned(InventoryDraft slots, Wallet wallet) {
        return inEmeralds(units(slots, wallet));
    }

    /** The same in the smallest unit. */
    public long units(InventoryDraft slots, Wallet wallet) {
        return Math.addExact(wallet.money(), ownedUnits(slots));
    }

    private long ownedUnits(InventoryDraft slots) {
        long sum = 0;
        for (Coin coin : coins) sum = Math.addExact(sum, Math.multiplyExact(coin.value(), slots.count(s -> is(s, coin.item()))));
        return sum;
    }

    /** What the player really pays for this amount of emeralds: rounded up to the smallest coin. */
    public Fraction roundedUp(Fraction emeralds) {
        return inEmeralds(Math.multiplyExact(emeralds.times(emeraldValue).dividedBy(step).ceil(), step));
    }

    /** What the player really gets for this amount of emeralds: rounded down to the smallest coin. */
    public Fraction roundedDown(Fraction emeralds) {
        return inEmeralds(Math.multiplyExact(emeralds.times(emeraldValue).dividedBy(step).floor(), step));
    }

    /**
     * Takes a rounded amount: first out of the purse, then out of the slots, with as few big coins as possible. The change goes back into the purse, or into the slots if there is none.
     * Both together must be enough.
     *
     * @return the purse afterwards, null if there is no room for the change in the slots
     */
    @Nullable
    Wallet pay(InventoryDraft slots, Wallet wallet, Fraction emeralds) {
        return pay(slots, wallet, emeralds.times(emeraldValue).ceil());
    }

    /** The same for an amount in the smallest unit. */
    @Nullable
    public Wallet pay(InventoryDraft slots, Wallet wallet, long units) {
        long due = units, first = Math.min(due, wallet.money()), smaller = ownedUnits(slots);
        due -= first;
        for (Coin coin : coins) {
            long owned = slots.count(s -> is(s, coin.item()));
            smaller -= owned * coin.value();
            long needed = Math.clamp(Math.ceilDiv(due - smaller, coin.value()), 0, owned);
            slots.take(s -> is(s, coin.item()), needed);
            due -= needed * coin.value();
        }
        if (due > 0) throw new IllegalStateException("not enough money");
        if (purse) return wallet.with(wallet.money() - first - due);
        return give(slots, -due, Map.of()) ? wallet : null;
    }

    /**
     * Hands out a rounded amount: into the purse, or into the slots if there is none.
     *
     * @param promised how many of a coin the offers themselves pay out, for coins that are not used as change
     * @return the purse afterwards, null if there is no room in the slots
     */
    @Nullable
    Wallet give(InventoryDraft slots, Wallet wallet, Fraction emeralds, Map<Item, Long> promised) {
        if (purse) return wallet.with(Math.addExact(wallet.money(), units(emeralds)));
        return give(slots, emeralds, promised) ? wallet : null;
    }

    /** Puts a rounded amount into the slots, as items. */
    public boolean give(InventoryDraft slots, Fraction emeralds, Map<Item, Long> promised) {
        return give(slots, units(emeralds), promised);
    }

    private boolean give(InventoryDraft slots, long units, Map<Item, Long> promised) {
        for (Coin coin : coins) {
            long count = units / coin.value();
            if (!coin.change()) count = Math.min(count, promised.getOrDefault(coin.item(), 0L));
            if (!slots.insert(new ItemStack(coin.item()), count)) return false;
            units -= count * coin.value();
        }
        return true;
    }

    /** How many of each coin an amount is, the largest first. What is left is less than the smallest coin. */
    public long[] split(long units) {
        long[] counts = new long[coins.size()];
        for (int i = 0; i < counts.length; i++) {
            counts[i] = units / coins.get(i).value();
            units -= counts[i] * coins.get(i).value();
        }
        return counts;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof Currency that && emeraldValue == that.emeraldValue && purse == that.purse && coins.equals(that.coins) && prices.equals(that.prices);
    }

    @Override
    public int hashCode() {
        return Objects.hash(emeraldValue, purse, coins);
    }
}
