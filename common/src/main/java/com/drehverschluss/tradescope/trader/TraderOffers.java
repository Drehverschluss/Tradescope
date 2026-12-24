package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.trader.TraderFile.Pick;
import com.drehverschluss.tradescope.trader.TraderFile.Pool;
import java.util.ArrayList;
import java.util.List;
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
    private TraderOffers() {}

    /**
     * Called instead of the method in which a merchant gets its offers (for a villager: those of its present level).
     *
     * @param normal does what the game or another mod would do
     */
    public static void roll(Merchant merchant, Runnable normal) {
        ResourceLocation trader = Traders.idOf(merchant);
        TraderFile file = TraderFiles.file(trader);
        List<Pool> pools = file == null ? List.of() : file.poolsFor(merchant);
        if (pools.isEmpty() || file.add()) normal.run();
        if (pools.isEmpty()) return;
        RandomSource random = ((LivingEntity) merchant).getRandom();
        MerchantOffers offers = merchant.getOffers();
        for (Pool pool : pools) {
            if (pool.chance() < 1 && random.nextDouble() >= pool.chance()) continue;
            if (pool.pick() != null) {
                offers.addAll(draw(trader, merchant, Stream.concat(pool.sells().stream(), pool.buys().stream()).toList(), pool.pick(), random));
            } else {
                offers.addAll(draw(trader, merchant, pool.sells(), pool.pickSells(), random));
                offers.addAll(draw(trader, merchant, pool.buys(), pool.pickBuys(), random));
            }
        }
    }

    /** Draws entries one after the other, each at most once. One that has nothing to offer at the moment does not count. */
    private static List<MerchantOffer> draw(ResourceLocation trader, Merchant merchant, List<TraderEntry> entries, @Nullable Pick pick, RandomSource random) {
        List<MerchantOffer> offers = new ArrayList<>();
        if (pick == null) {
            for (TraderEntry entry : entries) offers.addAll(entry.roll(trader, merchant, random));
            return offers;
        }
        List<TraderEntry> left = new ArrayList<>(entries);
        for (int open = pick.roll(random); open > 0 && !left.isEmpty(); ) {
            int number = random.nextInt(left.stream().mapToInt(TraderEntry::weight).sum()), i = 0;
            while (number >= left.get(i).weight()) number -= left.get(i++).weight();
            List<MerchantOffer> drawn = left.remove(i).roll(trader, merchant, random);
            offers.addAll(drawn);
            if (!drawn.isEmpty()) open--;
        }
        return offers;
    }

    /** Call when offers are used, with the revision they were last checked with. Returns the present one. */
    public static int refresh(Merchant merchant, MerchantOffers offers, int checked) {
        int now = TraderFiles.revision();
        if (checked == now) return now;
        for (int i = 0; i < offers.size(); i++) {
            OfferMark mark = OfferMark.of(offers.get(i));
            TraderEntry entry = mark == null ? null : TraderFiles.entry(merchant, mark);
            if (mark != null && entry == null && mark.gated() && !TraderFiles.isDamaged(merchant)) OfferMark.set(offers.get(i), new OfferMark(mark.entry(), false)); // taken out of the file on purpose
            MerchantOffer renewed = entry == null ? null : entry.renewed(offers.get(i), merchant);
            if (renewed != null) offers.set(i, renewed); // no change of the size: someone may be walking through the list
        }
        return now;
    }
}
