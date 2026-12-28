package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trader.OriginalOffers.Original;
import com.drehverschluss.tradescope.wanted.Wanted;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.Vec3;

/** Everything the merchants can sell or want, with and without trader files. Nothing is changed and no merchant enters the world. Treasure maps are left out, they would search it. */
public final class AllOffers {
    /** Often enough for every villager type twice. */
    private static final int ROUNDS = 2;
    /** Milliseconds for one entry, some mods take very long. */
    private static final int PATIENCE = 200;

    private AllOffers() {}

    /**
     * @param pool     level or group
     * @param replaced a trader file has other offers instead. Merchants who have it already keep it.
     */
    public record Known(ResourceLocation trader, String pool, MerchantOffer offer, boolean replaced) {
        /**
         * The first price with the largest discount there can be. A villager who likes the player goes down to a single piece. Nobody else has a memory for that, but
         * things like the hat of Reliquified Artifacts still take off up to three quarters.
         */
        public Fraction least() {
            return least(offer, leastPrice());
        }

        /** @param whole the least without a sale */
        public static Fraction least(MerchantOffer offer, int whole) {
            Fraction usual = Fraction.of(offer.getBaseCostA().getCount()), least = Fraction.of(whole);
            // With coins a sale also takes off parts of an emerald. Whatever a trader pays with stays as it is.
            if (!Currency.current().hasPurse() || !Currency.current().isMoney(offer.getBaseCostA()) || !Services.CONFIG.hasSales() && !Services.CONFIG.hasRegularSales()) return least;
            return least.min(Services.CONFIG.limitsDiscounts() ? usual.times(100 - Services.CONFIG.mostDiscount()).dividedBy(100) : Fraction.ZERO);
        }

        /** The same without the parts of an emerald a sale can take off with coins. */
        public int leastPrice() {
            int usual = offer.getBaseCostA().getCount();
            if (Traders.isProfession(trader)) return 1;
            // A sale comes on top of the hat, and only the limit for all discounts together stops both.
            if (Services.CONFIG.hasSales() || Services.CONFIG.hasRegularSales()) return Services.CONFIG.limitsDiscounts() ? Math.max(1, Math.min(usual / 4, Mth.positiveCeilDiv(usual * (100 - Services.CONFIG.mostDiscount()), 100))) : 1;
            return Math.max(1, usual / 4);
        }
    }

    /** Something a trader file buys because of its properties. That is no single item, so it is not among the offers. */
    public record Asked(ResourceLocation trader, Wanted wanted, int count, Fraction price, List<ItemCost> extra) {}

    public static List<Asked> asked() {
        List<Asked> all = new ArrayList<>();
        for (ResourceLocation trader : TraderFiles.traders().stream().sorted().toList()) for (TraderEntry entry : TraderFiles.file(trader).entries().values()) {
            for (Wanted wanted : entry.asked()) all.add(new Asked(trader, wanted, entry.count(), entry.price(), entry.extra()));
        }
        return all;
    }

    public static List<Known> collect(MinecraftServer server) {
        ServerLevel level = server.overworld();
        Vec3 place = Vec3.atBottomCenterOf(level.getSharedSpawnPos());
        RandomSource random = RandomSource.create();
        Map<String, Known> all = new LinkedHashMap<>();
        Set<ResourceLocation> traders = new HashSet<>(Traders.known());
        traders.addAll(TraderFiles.traders());
        for (ResourceLocation trader : traders.stream().sorted().toList()) {
            TraderFile file = TraderFiles.file(trader);
            OriginalOffers.pools(trader, level.enabledFeatures()).forEach((pool, originals) -> {
                boolean replaced = file != null && !file.add() && (file.pools().containsKey(pool) || !Traders.isProfession(trader));
                originals.all().forEach(original -> sample(level, place, trader, pool, original, random).forEach(offer -> add(all, new Known(trader, pool, offer, replaced))));
            });
            if (file != null) fromFile(level, place, trader, file, random, all);
        }
        return List.copyOf(all.values());
    }

    /** Only what trader files say, that is done quickly. */
    public static List<Known> fromFiles(MinecraftServer server) {
        ServerLevel level = server.overworld();
        Map<String, Known> all = new LinkedHashMap<>();
        for (ResourceLocation trader : TraderFiles.traders().stream().sorted().toList())
            fromFile(level, Vec3.atBottomCenterOf(level.getSharedSpawnPos()), trader, TraderFiles.file(trader), RandomSource.create(), all);
        return List.copyOf(all.values());
    }

    private static void fromFile(ServerLevel level, Vec3 place, ResourceLocation trader, TraderFile file, RandomSource random, Map<String, Known> all) {
        file.pools().forEach((pool, entries) -> {
            for (TraderEntry entry : entries.all()) {
                List<MerchantOffer> offers = entry.goods() instanceof TraderEntry.Goods.Original original
                    ? OriginalOffers.find(trader, level.enabledFeatures(), original.key()).map(found -> sample(level, place, trader, pool, found, random)).orElse(List.of()).stream().map(entry::asWritten).toList()
                    : entry.possible();
                offers.forEach(offer -> add(all, new Known(trader, pool, offer, false)));
            }
        });
        file.standing().forEach((pool, entries) -> entries.stream().flatMap(entry -> entry.possible().stream()).forEach(offer -> add(all, new Known(trader, pool, offer, false))));
    }

    /** The same offer is only kept once. */
    private static void add(Map<String, Known> all, Known known) {
        MerchantOffer offer = known.offer();
        all.putIfAbsent(known.trader() + " " + known.pool() + " " + known.replaced() + " " + text(offer.getBaseCostA()) + text(offer.getCostB()) + text(offer.getResult()) + (ExactPrice.of(offer) instanceof ExactPrice price ? price.base() : ""), known);
    }

    private static String text(ItemStack stack) {
        return stack.getCount() + "x" + BuiltInRegistries.ITEM.getKey(stack.getItem()) + (stack.getComponentsPatch().isEmpty() ? " " : stack.getComponentsPatch().hashCode() + " ");
    }

    private static List<MerchantOffer> sample(ServerLevel level, Vec3 place, ResourceLocation trader, String pool, Original original, RandomSource random) {
        if (MapSearch.isMap(original)) return List.of();
        List<VillagerType> types = BuiltInRegistries.VILLAGER_TYPE.stream().toList();
        List<MerchantOffer> offers = new ArrayList<>();
        long end = System.nanoTime() + PATIENCE * 1_000_000L;
        boolean map;
        MapSearch.begin();
        try {
            for (int i = 0; i < ROUNDS * types.size() && System.nanoTime() < end; i++) {
                Merchant merchant = TraderExport.merchant(level, place, trader, Traders.isProfession(trader) ? Integer.parseInt(pool) : 1, types.get(i % types.size()));
                MerchantOffer offer = merchant == null ? null : original.create(merchant, random);
                if (offer != null) offers.add(offer); // some only exist for one kind of village
            }
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.debug("The original offer {} of {} failed: {}", original.key(), trader, e.toString());
        } finally {
            map = MapSearch.end(original);
        }
        return map ? List.of() : offers;
    }
}
