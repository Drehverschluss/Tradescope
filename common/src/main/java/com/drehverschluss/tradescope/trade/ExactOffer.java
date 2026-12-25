package com.drehverschluss.tradescope.trade;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * An offer at the stall of a player. Unlike a merchant it takes only the very same item with the same data, nothing enchanted, named or worn instead of a
 * plain one, and it can pay with two different things. Made on both sides from the same data, it never goes over the network itself.
 */
public final class ExactOffer extends MerchantOffer {
    private final long mark;
    private final boolean wanted;
    private final List<ItemStack> costs, results;

    private ExactOffer(long mark, boolean wanted, List<ItemStack> costs, List<ItemStack> results, int uses) {
        super(cost(costs.getFirst()), costs.size() < 2 ? Optional.empty() : Optional.of(cost(costs.get(1))), results.getFirst(), uses, 0, 0);
        this.mark = mark;
        this.wanted = wanted;
        this.costs = costs;
        this.results = results;
    }

    /** Only so the game has something to look at, what counts is {@link #satisfiedBy}. */
    private static ItemCost cost(ItemStack stack) {
        return new ItemCost(stack.getItemHolder(), stack.getCount(), DataComponentPredicate.EMPTY);
    }

    /**
     * @param mark  number of exactly this item, amount and price, see StallShop.Row
     * @param price one or two different things
     * @param uses  how often it can be bought right now
     */
    public static ExactOffer sells(long mark, ItemStack goods, List<ItemStack> price, int uses) {
        return new ExactOffer(mark, false, copy(price), copy(List.of(goods)), uses);
    }

    public static ExactOffer wants(long mark, ItemStack item, List<ItemStack> pays, int uses) {
        return new ExactOffer(mark, true, copy(List.of(item)), copy(pays), uses);
    }

    private static List<ItemStack> copy(List<ItemStack> stacks) {
        return stacks.stream().map(ItemStack::copy).toList();
    }

    public long mark() {
        return mark;
    }

    /** Does the stall want something and pay for it? */
    public boolean isWanted() {
        return wanted;
    }

    /** What the player gets, one or two things. Only for reading. */
    List<ItemStack> results() {
        return results;
    }

    /** What the player gets for one bundle of any offer. */
    public static List<ItemStack> resultsOf(MerchantOffer offer) {
        return offer instanceof ExactOffer exact ? exact.results : List.of(offer.getResult());
    }

    @Override
    public ItemStack getBaseCostA() {
        return costs.getFirst().copy();
    }

    @Override
    public ItemStack getCostA() {
        return costs.getFirst().copy();
    }

    @Override
    public ItemStack getCostB() {
        return costs.size() < 2 ? ItemStack.EMPTY : costs.get(1).copy();
    }

    @Override
    public boolean satisfiedBy(ItemStack a, ItemStack b) {
        return enough(a, getCostA()) && enough(b, getCostB());
    }

    private static boolean enough(ItemStack given, ItemStack asked) {
        return asked.isEmpty() ? given.isEmpty() : ItemStack.isSameItemSameComponents(given, asked) && given.getCount() >= asked.getCount();
    }

    /** Nothing ever goes through the menu of the game. */
    @Override
    public boolean take(ItemStack a, ItemStack b) {
        return false;
    }

    @Override
    public MerchantOffer copy() {
        return new ExactOffer(mark, wanted, costs, results, getMaxUses());
    }
}
