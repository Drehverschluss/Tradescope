package com.drehverschluss.tradescope.trade;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * An offer at the stall of a player. Unlike a merchant it takes only the very same item with the same data (see {@link #fits}), nothing enchanted, named or worn
 * instead of a plain one, and it can pay with two different things. Made on both sides from the same data, it never goes over the network itself.
 */
public final class ExactOffer extends MerchantOffer {
    /** The game wants to see an item on both sides. Nobody can give or get this one. */
    private static final ItemStack NOTHING = new ItemStack(Items.BARRIER);

    private final long mark;
    private final boolean wanted;
    /** With a price in money the side with the price is empty. */
    private final List<ItemStack> costs, results;
    /** The price of one bundle in the smallest coin, 0 if it is one or two things. */
    private final long money;
    /** What really goes to the player in this trade, without money. Null: not known, {@link #results} are only patterns. */
    @Nullable
    private final List<ItemStack> handed;
    /** The stall wants everything with certain properties: does it take this piece? Null: only what is the same as the first cost. */
    @Nullable
    private final Predicate<ItemStack> takes;

    private ExactOffer(long mark, boolean wanted, List<ItemStack> costs, List<ItemStack> results, long money, @Nullable List<ItemStack> handed, @Nullable Predicate<ItemStack> takes, int uses) {
        super(cost(costs.isEmpty() ? NOTHING : costs.getFirst()), costs.size() < 2 ? Optional.empty() : Optional.of(cost(costs.get(1))), results.isEmpty() ? NOTHING : results.getFirst(), uses, 0, 0);
        this.mark = mark;
        this.wanted = wanted;
        this.costs = costs;
        this.results = results;
        this.money = money;
        this.handed = handed;
        this.takes = takes;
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
        return sells(mark, goods, price, 0, uses);
    }

    /** @param money the price in the smallest coin, then there are no things; or 0 */
    public static ExactOffer sells(long mark, ItemStack goods, List<ItemStack> price, long money, int uses) {
        return new ExactOffer(mark, false, copy(price), copy(List.of(goods)), money, null, null, uses);
    }

    public static ExactOffer wants(long mark, ItemStack item, List<ItemStack> pays, int uses) {
        return wants(mark, item, pays, 0, uses);
    }

    /** @param money as in {@link #sells} */
    public static ExactOffer wants(long mark, ItemStack item, List<ItemStack> pays, long money, int uses) {
        return new ExactOffer(mark, true, copy(List.of(item)), copy(pays), money, null, null, uses);
    }

    public long money() {
        return money;
    }

    /** The same for every piece with certain properties. The item of the offer is only an example then, with the right count. */
    public ExactOffer taking(Predicate<ItemStack> takes) {
        return new ExactOffer(mark, wanted, costs, results, money, handed, takes, getMaxUses());
    }

    /** See {@link #taking}. */
    public boolean isMatching() {
        return takes != null;
    }

    /** The same offer for one trade in which exactly these items leave the stall, all of them together. */
    public ExactOffer handing(List<ItemStack> real) {
        return new ExactOffer(mark, wanted, costs, results, money, copy(real), takes, getMaxUses());
    }

    @Nullable
    List<ItemStack> handed() {
        return handed;
    }

    /** Is this what the pattern asks for? Data that other mods write into every item does not count, except on money. */
    public static boolean fits(ItemStack stack, ItemStack pattern) {
        Currency currency = Currency.atStall();
        return ItemStack.isSameItemSameComponents(stack, pattern) || !isMoney(currency, pattern) && !isMoney(currency, stack) && UsualData.isSame(stack, pattern);
    }

    /** Coins that lie in a stall as goods are only worth something without any data on them. */
    private static boolean isMoney(Currency currency, ItemStack stack) {
        return currency.isMoney(stack) || currency.pays(stack);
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

    /** What the player gets, one or two things, or nothing if it is money. Only for reading. */
    List<ItemStack> results() {
        return results;
    }

    /** What the player gets for one bundle of any offer. */
    public static List<ItemStack> resultsOf(MerchantOffer offer) {
        return offer instanceof ExactOffer exact ? exact.results : List.of(offer.getResult());
    }

    @Override
    public ItemStack getBaseCostA() {
        return getCostA();
    }

    @Override
    public ItemStack getCostA() {
        return costs.isEmpty() ? ItemStack.EMPTY : costs.getFirst().copy();
    }

    @Override
    public ItemStack getCostB() {
        return costs.size() < 2 ? ItemStack.EMPTY : costs.get(1).copy();
    }

    @Override
    public boolean satisfiedBy(ItemStack a, ItemStack b) {
        return (takes == null ? enough(a, getCostA()) : a.getCount() >= costs.getFirst().getCount() && takes.test(a)) && enough(b, getCostB());
    }

    private static boolean enough(ItemStack given, ItemStack asked) {
        return asked.isEmpty() ? given.isEmpty() : fits(given, asked) && given.getCount() >= asked.getCount();
    }

    /** Nothing ever goes through the menu of the game. */
    @Override
    public boolean take(ItemStack a, ItemStack b) {
        return false;
    }

    @Override
    public MerchantOffer copy() {
        return new ExactOffer(mark, wanted, costs, results, money, handed, takes, getMaxUses());
    }
}
