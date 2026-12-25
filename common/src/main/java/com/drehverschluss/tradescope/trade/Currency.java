package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.inventory.InventoryDraft;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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
     */
    public record Coin(Item item, long value, boolean change) {}

    private static final Map<Item, Integer> EMERALD_PRICES = Map.of(Items.EMERALD, 1, Items.EMERALD_BLOCK, 9);

    /** Emeralds and emerald blocks, change in single emeralds like vanilla. */
    public static final Currency EMERALDS = new Currency(1, List.of(new Coin(Items.EMERALD, 1, true), new Coin(Items.EMERALD_BLOCK, 9, false)));

    /** For the stalls of players: an emerald is an emerald. A block is an item like every other one, so nothing is ever changed into something else. */
    public static final Currency STALL = new Currency(1, List.of(new Coin(Items.EMERALD, 1, true)), Map.of(Items.EMERALD, 1));

    private final Map<Item, Integer> prices;
    private final long emeraldValue;
    /** Highest value first. */
    private final List<Coin> coins;
    /** Smallest coin handed out as change: amounts are rounded to it. */
    private final long step;

    public Currency(long emeraldValue, List<Coin> coins) {
        this(emeraldValue, coins, EMERALD_PRICES);
    }

    /** @param prices what the offers ask for and how many emeralds that is */
    private Currency(long emeraldValue, List<Coin> coins, Map<Item, Integer> prices) {
        this.emeraldValue = emeraldValue;
        this.prices = prices;
        this.coins = coins.stream().sorted(Comparator.comparingLong(Coin::value).reversed()).toList();
        this.step = coins.stream().filter(Coin::change).mapToLong(Coin::value).min().orElse(0);
        if (emeraldValue <= 0 || step <= 0) throw new IllegalArgumentException("A currency needs an emerald value and at least one coin for change");
        for (Coin coin : coins) {
            if (coin.value() <= 0 || coin.value() % step != 0) {
                throw new IllegalArgumentException(coin.item() + ": the value must be a multiple of the smallest coin (" + step + ")");
            }
        }
    }

    /** The currency in use. */
    public static Currency current() {
        return EMERALDS;
    }

    private static boolean is(ItemStack stack, Item item) {
        return stack.is(item) && stack.getComponentsPatch().isEmpty(); // a named emerald is a keepsake, not money
    }

    /** Is this part of an offer a price (or a payout) and not an item? */
    public boolean isMoney(ItemStack inOffer) {
        return worth(inOffer).signum() > 0;
    }

    /** Worth of a part of an offer in emeralds, 0 if it is not money. */
    public Fraction worth(ItemStack inOffer) {
        if (inOffer.isEmpty() || !inOffer.getComponentsPatch().isEmpty()) return Fraction.ZERO;
        for (Coin coin : coins) if (is(inOffer, coin.item())) return inEmeralds(coin.value()).times(inOffer.getCount());
        return Fraction.of(prices.getOrDefault(inOffer.getItem(), 0)).times(inOffer.getCount());
    }

    private Fraction inEmeralds(long units) {
        return new Fraction(units, emeraldValue);
    }

    /** All the money in the slots, in emeralds. */
    public Fraction owned(InventoryDraft slots) {
        return inEmeralds(ownedUnits(slots));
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
     * Takes a rounded amount out of the slots, with as few big coins as possible, and puts the change back in.
     * The slots must hold that much money. False if there is no room for the change.
     */
    boolean pay(InventoryDraft slots, Fraction emeralds) {
        long due = emeralds.times(emeraldValue).ceil();
        long smaller = ownedUnits(slots);
        for (Coin coin : coins) {
            long owned = slots.count(s -> is(s, coin.item()));
            smaller -= owned * coin.value();
            long needed = Math.clamp(Math.ceilDiv(due - smaller, coin.value()), 0, owned);
            slots.take(s -> is(s, coin.item()), needed);
            due -= needed * coin.value();
        }
        if (due > 0) throw new IllegalStateException("not enough money");
        return give(slots, -due, Map.of());
    }

    /**
     * Puts a rounded amount into the slots.
     *
     * @param promised how many of a coin the offers themselves pay out, for coins that are not used as change
     */
    public boolean give(InventoryDraft slots, Fraction emeralds, Map<Item, Long> promised) {
        return give(slots, emeralds.times(emeraldValue).floor(), promised);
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
}
