package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.trader.TraderFile.Pick;
import com.drehverschluss.tradescope.trader.TraderFile.Pool;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/** Rolls the offers of a trader from its file, and keeps offers rolled earlier up to date. */
public final class TraderOffers {
    /** Merchants that are only made to be looked at are asked for what they offer without a file. Only in this thread: villagers of new villages roll their offers in others. */
    @Nullable
    private static volatile Thread plain;

    private TraderOffers() {}

    /** What the game and other mods do on their own. */
    static void withoutFiles(Runnable run) {
        plain = Thread.currentThread();
        try {
            run.run();
        } finally {
            plain = null;
        }
    }

    /**
     * Called instead of the method in which a merchant gets its offers (for a villager: those of its present level).
     *
     * @param normal does what the game or another mod would do
     */
    public static void roll(Merchant merchant, Runnable normal) {
        ResourceLocation trader = Traders.idOf(merchant);
        TraderFile file = plain == Thread.currentThread() ? null : TraderFiles.file(trader);
        Map<String, Pool> pools = file == null ? Map.of() : file.poolsFor(merchant);
        if (pools.isEmpty() || file.add()) normal.run();
        if (pools.isEmpty()) return;
        RandomSource random = ((LivingEntity) merchant).getRandom();
        MerchantOffers offers = merchant.getOffers();
        pools.forEach((name, pool) -> {
            List<Drawn> drawn = new ArrayList<>();
            for (Pool part : pool.parts()) {
                if (part.chance() < 1 && random.nextDouble() >= part.chance()) continue;
                if (part.pick() != null) {
                    draw(trader, merchant, Stream.concat(part.sells().stream(), part.buys().stream()).toList(), part.pick(), random, drawn);
                } else {
                    draw(trader, merchant, part.sells(), part.pickSells(), random, drawn);
                    draw(trader, merchant, part.buys(), part.pickBuys(), random, drawn);
                }
            }
            if (pool.most() != null && drawn.size() > pool.most()) drawn = keep(drawn, pool.most(), random);
            for (Drawn one : drawn) {
                OfferMark mark = OfferMark.of(one.offer);
                OfferMark.set(one.offer, new OfferMark(mark.entry(), mark.gated(), name));
                offers.add(one.offer);
            }
        });
    }

    /** @param weight the one of its entry */
    private record Drawn(MerchantOffer offer, int weight) {}

    /** Too many offers have come out: what is drawn more often is also more likely to stay. The order stays. */
    private static List<Drawn> keep(List<Drawn> drawn, int most, RandomSource random) {
        List<Drawn> left = new ArrayList<>(drawn);
        Set<Drawn> kept = Collections.newSetFromMap(new IdentityHashMap<>());
        while (kept.size() < most) kept.add(left.remove(choose(left.stream().mapToInt(Drawn::weight).toArray(), random)));
        return drawn.stream().filter(kept::contains).toList();
    }

    /** The number of one of them, a larger weight is more likely. */
    private static int choose(int[] weights, RandomSource random) {
        long all = 0;
        for (int weight : weights) all += weight;
        long number = all <= Integer.MAX_VALUE ? random.nextInt((int) all) : Math.min(all - 1, (long) (random.nextDouble() * all));
        int i = 0;
        while (number >= weights[i]) number -= weights[i++];
        return i;
    }

    /** Draws entries one after the other, each at most once. One that has nothing to offer at the moment does not count. */
    private static void draw(ResourceLocation trader, Merchant merchant, List<TraderEntry> entries, @Nullable Pick pick, RandomSource random, List<Drawn> into) {
        List<TraderEntry> left = new ArrayList<>(entries.stream().filter(entry -> entry.kinds().fits(merchant)).toList());
        if (pick == null) {
            for (TraderEntry entry : left) for (MerchantOffer offer : entry.roll(trader, merchant, random)) into.add(new Drawn(offer, entry.weight()));
            return;
        }
        for (int open = pick.roll(random); open > 0 && !left.isEmpty(); ) {
            TraderEntry entry = left.remove(choose(left.stream().mapToInt(TraderEntry::weight).toArray(), random));
            List<MerchantOffer> drawn = entry.roll(trader, merchant, random);
            for (MerchantOffer offer : drawn) into.add(new Drawn(offer, entry.weight()));
            if (!drawn.isEmpty()) open--;
        }
    }

    /** Call when offers are used, with the revision they were last checked with. Returns the present one. */
    public static int refresh(Merchant merchant, MerchantOffers offers, int checked) {
        int now = TraderFiles.revision();
        if (checked == now) return now;
        for (int i = 0; i < offers.size(); i++) {
            OfferMark mark = OfferMark.of(offers.get(i));
            TraderEntry entry = mark == null ? null : TraderFiles.entry(merchant, mark);
            if (mark != null && entry == null && mark.gated() && !TraderFiles.isUnknown(merchant)) OfferMark.set(offers.get(i), new OfferMark(mark.entry(), false, mark.pool())); // taken out of the file on purpose
            MerchantOffer renewed = entry == null ? null : entry.renewed(offers.get(i), merchant);
            if (renewed != null) offers.set(i, renewed); // no change of the size: someone may be walking through the list
        }
        return now;
    }
}
