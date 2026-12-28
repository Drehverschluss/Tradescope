package com.drehverschluss.tradescope.value;

import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trader.AllOffers;
import com.drehverschluss.tradescope.trader.AllOffers.Asked;
import com.drehverschluss.tradescope.trader.AllOffers.Known;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.value.Materials.Made;
import com.drehverschluss.tradescope.value.Materials.Need;
import com.drehverschluss.tradescope.value.Materials.Way;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * The most anybody can get for an item from any merchant: sold as it is, or after making something else of it. A sale never goes below that, so buying on sale and selling again never
 * makes money. It works like {@link Materials}, only backwards: from what merchants pay to everything their goods are made of. Found items need no place in here, they are always worth
 * less than the lowest price with the largest discount. Server thread only.
 */
public final class Resale {
    private static final int MOST_ROUNDS = 60;
    /** Less than this is only rounding, otherwise making blocks of ingots and ingots of blocks would never end. Millionths of an emerald. */
    private static final long STEP = 20;
    private static final long TOO_MUCH = Materials.EMERALD * 1_000_000L;

    /** Somebody pays for an item only if it has certain data. @param each millionths for one piece */
    private record Buyer(ItemCost cost, long each) {}

    /**
     * What becomes of an item until somebody buys it. Nothing may come up twice on the way: if a circle makes more out of less, everybody has as much of it as they like
     * without any sale, and if it does not, going round once more never pays.
     */
    private record Path(Item item, String way, @Nullable Path next) {
        private boolean has(Item other) {
            for (Path one = this; one != null; one = one.next) if (one.item == other) return true;
            return false;
        }
    }

    private record State(PriceRules rules, List<Known> offers, List<Way> recipes, List<Made> made, Materials values, Materials least, Materials usual, Map<Item, Long> direct, Map<Item, Long> worth, List<Buyer> buyers, Map<Item, Path> paths) {}

    @Nullable
    private static State state;
    /** What merchants pay whose offers nobody can know in advance, for one piece. Only until the server stops. */
    private static final Map<Item, Long> SEEN = new HashMap<>();
    private static boolean seenMore;
    /** What the files say since somebody saved one in the editor. What they said before counts until the next /reload as well, because merchants keep their offers. */
    private static List<Known> written = List.of();
    private static int revision;
    private static int version;

    private Resale() {}

    private static boolean isNeeded() {
        return Services.CONFIG.hasSales() || Services.CONFIG.hasRegularSales();
    }

    public static boolean isReady() {
        return state != null;
    }

    /** Another number: the lowest prices may be others now. */
    public static int version() {
        return version;
    }

    /** Every tick, after {@link Values#tick}. Not earlier, because some mods add their offers late. */
    public static void tick(MinecraftServer server) {
        if (!isNeeded()) {
            if (state != null) clear();
            return;
        }
        if (state == null) {
            written = List.of();
            revision = TraderFiles.revision();
            List<Known> offers = AllOffers.collect(server);
            List<Made> made = new ArrayList<>();
            List<Way> recipes = Materials.recipes(server, made);
            use(offers, recipes, made, ValueList.create(offers, recipes, new ValueFile("none"), Currency.current().hasPurse(), item -> false).materials());
        } else if (seenMore || revision != TraderFiles.revision() || !Objects.equals(state.rules, PriceRules.current())) {
            if (revision != TraderFiles.revision()) written = AllOffers.fromFiles(server);
            revision = TraderFiles.revision();
            state = create(state.offers, state.recipes, state.made, state.values);
            version++;
        }
        seenMore = false;
    }

    /** After /reload, and when the server stops. */
    public static void clear() {
        state = null;
        version++;
    }

    public static void stopped() {
        SEEN.clear();
        clear();
    }

    private static void use(List<Known> offers, List<Way> recipes, List<Made> made, Materials values) {
        long start = System.nanoTime();
        state = create(offers, recipes, made, values);
        version++;
        Constants.LOG.info("Sales: {} items that traders buy, directly or after a recipe, in {} ms", state.worth.size(), (System.nanoTime() - start) / 1_000_000);
    }

    // ---------------------------------------------------------------- the calculation

    /** Pieces for the first price if the player has every discount there is. */
    private static Fraction least(Known known) {
        Fraction least = known.least();
        return least.compareTo(Fraction.of(known.leastPrice())) < 0 ? least : Fraction.of(leastPieces(known, false));
    }

    private static int leastPieces(Known known, boolean payout) {
        PriceRules rules = PriceRules.current();
        int usual = known.offer().getBaseCostA().getCount(), least = known.leastPrice();
        if (rules == null) return least;
        if (payout) return rules.bonus() < 0 ? least : Math.max(least, Mth.positiveCeilDiv(usual * 100, 100 + rules.bonus()));
        return Math.max(least, Mth.positiveCeilDiv(usual * (100 - rules.discount()), 100));
    }

    private static State create(List<Known> collected, List<Way> recipes, List<Made> made, Materials values) {
        List<Known> offers = Stream.concat(collected.stream(), written.stream()).toList();
        Currency currency = Currency.current();
        // What everything else costs that goes into a recipe, as cheap as it can ever be.
        Materials least = new Materials();
        ValueList.fixMoney(least);
        for (Item item : values.known()) if (least.cost(item) == null) least.begin(item, values.cost(item));
        List<Way> ways = new ArrayList<>(recipes.stream().filter(Way::plain).toList());
        for (Known known : offers) {
            Way way = ValueList.way(known.trader().toString(), known.offer(), least(known));
            if (way != null && way.plain()) ways.add(way);
        }
        least.settle(ways);
        // What everything costs without any discount if every part of it is paid with money. Found things do not count: it could be cheap only for somebody who looks for it.
        Materials usual = new Materials();
        ValueList.fixMoney(usual);
        List<Way> usualWays = new ArrayList<>(recipes.stream().filter(Way::plain).toList());
        for (Known known : offers) {
            Way way = known.replaced() ? null : ValueList.way(known.trader().toString(), known.offer(), Fraction.of(known.offer().getBaseCostA().getCount()));
            if (way != null && way.plain()) usualWays.add(way);
        }
        usual.settle(usualWays);

        Map<Item, Long> worth = new HashMap<>(SEEN);
        List<Buyer> buyers = new ArrayList<>();
        for (Known known : offers) {
            MerchantOffer offer = known.offer();
            Fraction pays = ExactPrice.paid(offer);
            if (pays.signum() == 0 || currency.isMoney(offer.getBaseCostA()) && (offer.getCostB().isEmpty() || currency.isMoney(offer.getCostB()))) continue;
            // An offer with two things: the other one has to be paid for as well.
            int first = leastPieces(known, true), second = offer.getCostB().getCount();
            long all = Materials.of(pays), costFirst = cost(least, offer.getBaseCostA(), first), costSecond = cost(least, offer.getCostB(), second);
            buyer(offer.getItemCostA(), all - costSecond, first, worth, buyers);
            offer.getItemCostB().ifPresent(cost -> buyer(cost, all - costFirst, second, worth, buyers));
        }
        for (Asked asked : AllOffers.asked()) {
            long each = each(asked, least);
            if (each > 0) asked.wanted().items().filter(item -> asked.wanted().isBought(new ItemStack(item))).toList().forEach(item -> worth.merge(item, each, Math::max));
        }
        State now = new State(PriceRules.current(), collected, recipes, made, values, least, usual, Map.copyOf(worth), worth, buyers, new HashMap<>());
        Map<Item, Path> paths = now.paths;
        Materials returned = currency.hasPurse() ? usual : least; // prices in parts of an emerald are close enough to each other that a cheap bottle would make a difference
        for (Made one : made) spread(one.way(), withData(now, one.stack()), least, returned, worth, paths); // nothing goes on from there
        for (int round = 0; round < MOST_ROUNDS; round++) {
            boolean more = false;
            for (Way way : ways) {
                Long out = worth.get(way.out());
                if (out != null) more |= spread(way, Math.min(out, elsewhere(usual, way.out())), least, returned, worth, paths);
            }
            if (!more) break;
        }
        return now;
    }

    /**
     * What it costs to buy it at the usual prices, or to make it only out of what somebody sells. Having it saves no more than that, however much a trader pays for what becomes of
     * it: a gold nugget is no treasure only because it goes into a sword. Without a way to buy it there is no such limit.
     */
    private static long elsewhere(Materials usual, Item item) {
        return Objects.requireNonNullElse(usual.cost(item), Long.MAX_VALUE);
    }

    private static long each(Asked asked, Materials least) {
        long all = Materials.of(asked.price());
        for (ItemCost extra : asked.extra()) all -= cost(least, extra.itemStack(), extra.count());
        return Math.ceilDiv(all, asked.count());
    }

    /** What nobody knows a price for counts as free, that is the careful way. */
    private static long cost(Materials least, ItemStack stack, int count) {
        if (Currency.current().hasPurse() && Currency.current().isMoney(stack)) return Materials.of(Currency.current().worth(stack.copyWithCount(count)));
        Long one = stack.isEmpty() ? null : least.cost(stack.getItem());
        return one == null ? 0 : one * count;
    }

    private static void buyer(ItemCost cost, long pays, int count, Map<Item, Long> worth, List<Buyer> buyers) {
        if (pays <= 0 || Currency.current().isMoney(cost.itemStack())) return;
        long each = Math.ceilDiv(pays, count);
        if (cost.components().asPatch().isEmpty()) worth.merge(cost.item().value(), each, Math::max);
        else buyers.add(new Buyer(cost, each));
    }

    /**
     * What the things are worth that go into this, if so much comes out of it. True if any of them is worth more than before.
     *
     * @param returned what an empty bucket is worth that comes back
     */
    private static boolean spread(Way way, long out, Materials least, Materials returned, Map<Item, Long> worth, Map<Item, Path> paths) {
        if (out <= 0 || out > TOO_MUCH) return false;
        long all = out * way.count();
        Path path = way.plain() && paths.containsKey(way.out()) ? paths.get(way.out()) : new Path(way.out(), "", null);
        boolean more = false;
        for (Need need : way.needs()) {
            long rest = all;
            for (Need other : way.needs()) {
                if (other == need) continue;
                Long one = least.cost(least.cheapest(other));
                if (one == null) rest = 0; // nobody can get it
                else rest -= one * other.count();
            }
            rest += way.off();
            if (rest <= 0) continue;
            for (Item item : need.any()) {
                if (Currency.current().hasPurse() ? item == ValueList.MONEY : Currency.current().isMoney(new ItemStack(item))) continue;
                Item back = way.trade() ? null : item.getCraftingRemainingItem(); // the bucket comes back
                long each = Math.ceilDiv(rest, need.count()) + (back == null ? 0 : Objects.requireNonNullElseGet(returned.cost(back), () -> Objects.requireNonNullElse(least.cost(back), 0L)));
                if (each <= worth.getOrDefault(item, 0L) + STEP || path.has(item)) continue;
                worth.put(item, each);
                paths.put(item, new Path(item, way.name(), path));
                more = true;
            }
        }
        return more;
    }

    // ---------------------------------------------------------------- questions

    /** What somebody pays for exactly this stack because of what is on it, millionths for one piece. */
    private static long withData(State state, ItemStack goods) {
        long best = 0;
        for (Buyer buyer : state.buyers) if (buyer.cost.test(goods)) best = Math.max(best, buyer.each);
        if (!Boxes.isLocked(goods)) for (Asked asked : AllOffers.asked()) if (asked.wanted().isBought(goods)) best = Math.max(best, each(asked, state.least));
        return best;
    }

    /** The lowest first price at which nobody can make money with these goods, in whole pieces. Can be more than they cost now. */
    public static int floor(MerchantOffer offer) {
        return (int) Math.clamp(least(offer).ceil(), 1, Integer.MAX_VALUE);
    }

    /** The same exactly, with coins it can be between whole emeralds. */
    public static Fraction least(MerchantOffer offer) {
        Currency currency = Currency.current();
        ItemStack goods = offer.getResult();
        long made = Math.min(state.worth.getOrDefault(goods.getItem(), 0L), elsewhere(state.usual, goods.getItem()));
        // What somebody pays for the very same thing always counts.
        long each = Math.max(made, Math.max(state.direct.getOrDefault(goods.getItem(), 0L), withData(state, goods))), unit = Materials.of(currency.worth(offer.getBaseCostA().copyWithCount(1)));
        boolean coins = currency.hasPurse();
        if (each == 0 || unit <= 0) return Fraction.of(coins ? 0 : 1);
        if (each >= TOO_MUCH) return Fraction.of(Integer.MAX_VALUE);
        long needed = each * goods.getCount() - cost(state.least, offer.getCostB(), offer.getCostB().getCount());
        return coins ? new Fraction(Math.max(0, needed), unit) : Fraction.of(Math.clamp(Math.ceilDiv(needed, unit), 1, Integer.MAX_VALUE));
    }

    /** What becomes of it until somebody pays that much, for tests. */
    static String how(Item item) {
        StringBuilder out = new StringBuilder().append(state.worth.getOrDefault(item, 0L) / 1000 / 1000F);
        for (Path one = state.paths.get(item); one != null; one = one.next) out.append(" > ").append(ValueFile.id(one.item)).append(one.way.isEmpty() ? "" : " (" + one.way + " " + state.worth.getOrDefault(one.item, 0L) / 1000 / 1000F + ")");
        return out.toString();
    }

    /** Not every mod shows in advance what its merchants want. What lies in an open window is looked at, and counts from then on. */
    public static void noticed(Merchant merchant) {
        if (state == null) return;
        Currency currency = Currency.current();
        for (MerchantOffer offer : merchant.getOffers()) {
            ItemStack wants = offer.getBaseCostA();
            Fraction pays = ExactPrice.paid(offer);
            if (pays.signum() == 0 || wants.isEmpty() || currency.isMoney(wants) || !offer.getCostB().isEmpty() || !offer.getItemCostA().components().asPatch().isEmpty()) continue;
            PriceRules rules = PriceRules.current();
            int count = rules == null || rules.bonus() < 0 ? 1 : Mth.positiveCeilDiv(wants.getCount() * 100, 100 + rules.bonus());
            long each = Math.ceilDiv(Materials.of(pays), count);
            if (each <= state.direct.getOrDefault(wants.getItem(), 0L)) continue;
            SEEN.merge(wants.getItem(), each, Math::max);
            seenMore = true;
        }
    }
}
