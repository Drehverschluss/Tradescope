package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trade.Fraction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;

/**
 * The cheapest way to get every item: repeats all recipes until nothing gets cheaper. An offer of a merchant is only another recipe, emeralds in and goods out. Counted in
 * millionths of an emerald and always rounded up, so a circle (ingot, block, ingot) never makes anything cheaper and ends by itself.
 */
final class Materials {
    static final long EMERALD = 1_000_000;
    private static final int MOST_ROUNDS = 60;
    /** More is not worth anything here, and no sum can get too large. */
    private static final long TOO_MUCH = EMERALD * 1_000_000_000L;

    /** One of these items, so many times. */
    record Need(List<Item> any, int count) {}

    /**
     * @param name  the recipe or the merchant
     * @param plain nothing special is on the item that comes out
     * @param trade a merchant and no recipe
     * @param off   so much less than all of that together, because a price with coins can be between whole emeralds
     */
    record Way(String name, List<Need> needs, Item out, int count, boolean plain, boolean trade, long off) {
        Way(String name, List<Need> needs, Item out, int count, boolean plain, boolean trade) {
            this(name, needs, out, count, plain, trade, 0);
        }
    }

    private final Map<Item, Long> costs = new HashMap<>();
    private final Map<Item, Way> ways = new HashMap<>();
    private final Map<Item, Long> bought = new HashMap<>();
    private final Map<Item, Way> boughtWays = new HashMap<>();
    /** What does not come from a recipe, it stays as it is. */
    private final Set<Item> fixed = new HashSet<>();

    void fix(Item item, long cost) {
        costs.put(item, cost);
        fixed.add(item);
        ways.remove(item);
    }

    /** Everything that is paid with it is bought. */
    void money(Item item, long worth) {
        fix(item, worth);
        bought.put(item, worth);
    }

    /** What it is worth as long as nothing makes it cheaper. */
    void begin(Item item, long cost) {
        costs.put(item, cost);
    }

    /** Null if there is no way to get it. */
    @Nullable
    Long cost(Item item) {
        return costs.get(item);
    }

    /** How to get it that cheaply, null if the value was given. */
    @Nullable
    Way way(Item item) {
        return ways.get(item);
    }

    /** Somebody has seen a merchant sell it for this. */
    void offer(Item item, long cost) {
        if (!fixed.contains(item)) buy(new Way("a trader", List.of(), item, 1, true, true), cost);
    }

    /**
     * The least it costs if at least a part of it is paid with money. Everything else is only good work with found material, also bartering it, and nobody can repeat that
     * forever. Null if there is no such way.
     */
    @Nullable
    Long bought(Item item) {
        return bought.get(item);
    }

    /** How to buy it that cheaply. */
    @Nullable
    Way boughtWay(Item item) {
        return boughtWays.get(item);
    }

    /** The one of the ingredients that is bought. */
    @Nullable
    Need boughtNeed(Way way) {
        return way.needs.stream().filter(need -> cost(way, need, bought) >= 0).min(Comparator.comparingLong(need -> (cost(way, need, bought) - cost(way, need, costs)) * need.count)).orElse(null);
    }

    Item cheapestBought(Need need) {
        return need.any.stream().filter(bought::containsKey).min(Comparator.comparingLong(bought::get)).orElseThrow();
    }

    /** The item that is used. */
    Item cheapest(Need need) {
        return need.any.stream().filter(costs::containsKey).min(Comparator.comparingLong(costs::get)).orElse(need.any.getFirst());
    }

    private boolean buy(Way way, long cost) {
        if (bought.getOrDefault(way.out, Long.MAX_VALUE) <= cost) return false;
        bought.put(way.out, cost);
        boughtWays.put(way.out, way);
        if (costs.getOrDefault(way.out, Long.MAX_VALUE) > cost) {
            costs.put(way.out, cost);
            ways.put(way.out, way);
        }
        return true;
    }

    Set<Item> known() {
        return costs.keySet();
    }

    static long of(Fraction emeralds) {
        return emeralds.times(EMERALD).ceil();
    }

    /** At most three decimals, cut off. */
    static Fraction emeralds(long cost) {
        return new Fraction(cost / (EMERALD / 1000), 1000);
    }

    void settle(List<Way> recipes) {
        for (int round = 1; round <= MOST_ROUNDS; round++) {
            Item cheaper = null;
            for (Way recipe : recipes) {
                if (fixed.contains(recipe.out)) continue;
                long all = cost(recipe);
                if (all < 0) continue;
                long withTrade = costBought(recipe, all);
                if (withTrade >= 0 && buy(recipe, Math.ceilDiv(withTrade, recipe.count))) cheaper = recipe.out;
                long one = Math.ceilDiv(all, recipe.count);
                Long before = costs.get(recipe.out);
                if (before != null && before <= one) continue;
                costs.put(recipe.out, one);
                ways.put(recipe.out, recipe);
                cheaper = recipe.out;
            }
            if (cheaper == null) return;
            if (round == MOST_ROUNDS) Constants.LOG.warn("Some recipes make more out of less, again and again. The value of {} and others may be too low.", ValueFile.id(cheaper));
        }
    }

    /** Everything that goes in, -1 if something cannot be had. */
    long cost(Way recipe) {
        long sum = 0;
        for (Need need : recipe.needs) {
            long best = cost(recipe, need, costs);
            if (best < 0) return -1;
            sum += best * need.count;
            if (sum >= TOO_MUCH) return -1;
        }
        return recipe.off == 0 ? sum : Math.max(1, sum - recipe.off);
    }

    /** The same with one of the ingredients bought, -1 if none of them can be. */
    long costBought(Way recipe, long all) {
        long least = Long.MAX_VALUE;
        for (Need need : recipe.needs) {
            long from = cost(recipe, need, bought);
            if (from >= 0) least = Math.min(least, all + (from - cost(recipe, need, costs)) * need.count);
        }
        return least == Long.MAX_VALUE ? -1 : least;
    }

    private long cost(Way recipe, Need need, Map<Item, Long> from) {
        long best = -1;
        for (Item item : need.any) {
            Long cost = from.get(item);
            if (cost == null) continue;
            // A bucket comes back. Not at a merchant.
            Item rest = recipe.trade ? null : item.getCraftingRemainingItem();
            if (rest != null) cost = Math.max(0, cost - costs.getOrDefault(rest, 0L));
            if (best < 0 || cost < best) best = cost;
        }
        return best >= TOO_MUCH ? -1 : best;
    }

    /** Something with data on it that a recipe makes. The usual list only knows that there is some. */
    record Made(ItemStack stack, Way way) {}

    /** All recipes of the game's own kinds. What the machines of other mods do is not known: they have fluids and luck in them. */
    static List<Way> recipes(MinecraftServer server) {
        return recipes(server, new ArrayList<>());
    }

    /** @param made gets what has data on it */
    static List<Way> recipes(MinecraftServer server, List<Made> made) {
        List<Way> recipes = new ArrayList<>();
        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
            Recipe<?> recipe = holder.value();
            if (!(recipe instanceof CraftingRecipe || recipe instanceof AbstractCookingRecipe || recipe instanceof StonecutterRecipe || recipe instanceof SmithingTransformRecipe)) continue;
            try {
                if (recipe.isSpecial()) continue;
                Stream<Ingredient> used = recipe instanceof SmithingTransformRecipe smithing ? Stream.of(smithing.template, smithing.base, smithing.addition) : recipe.getIngredients().stream();
                Map<List<Item>, Integer> counts = new HashMap<>();
                used.filter(ingredient -> !ingredient.isEmpty()).forEach(ingredient -> counts.merge(items(ingredient), 1, Integer::sum));
                ItemStack out = recipe.getResultItem(server.registryAccess());
                if (counts.isEmpty() || out.isEmpty()) continue;
                Way way = new Way(holder.id().toString(), counts.entrySet().stream().map(entry -> new Need(entry.getKey(), entry.getValue())).toList(), out.getItem(), out.getCount(), out.getComponentsPatch().isEmpty(), false);
                recipes.add(way);
                if (!way.plain) made.add(new Made(out.copyWithCount(1), way));
            } catch (RuntimeException | LinkageError e) {
                Constants.LOG.debug("The recipe {} cannot be read: {}", holder.id(), e.toString());
            }
        }
        return recipes;
    }

    /** Items that need certain data do not count, a usual one would be too cheap. None left: the recipe is not used. */
    private static List<Item> items(Ingredient ingredient) {
        return Arrays.stream(ingredient.getItems()).filter(stack -> stack.getComponentsPatch().isEmpty()).map(ItemStack::getItem).distinct().sorted((a, b) -> Integer.compare(BuiltInRegistries.ITEM.getId(a), BuiltInRegistries.ITEM.getId(b))).toList();
    }
}
