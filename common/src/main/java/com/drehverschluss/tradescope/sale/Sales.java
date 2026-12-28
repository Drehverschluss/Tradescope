package com.drehverschluss.tradescope.sale;

import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.limit.Goods;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.limit.Village;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.mixin.AbstractVillagerAccessor;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.sale.RegularDays.Purchase;
import com.drehverschluss.tradescope.sale.SaleEvents.Event;
import com.drehverschluss.tradescope.sale.SaleState.Phase;
import com.drehverschluss.tradescope.sale.SaleState.Regular;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trade.OfferTerms.Kind;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.value.Demand;
import com.drehverschluss.tradescope.value.DemandKinds;
import com.drehverschluss.tradescope.value.Resale;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Which goods of a merchant cost less today. On some days there is a sale for everybody, drawn once for each village and profession, and whoever comes back again and again gets an own
 * one. Everything is worked out and nothing about it is saved, so carrying merchants around or loading the world again changes nothing. Server thread only.
 */
public final class Sales {
    /** Goods that can be on sale: {@code usual} is the first price without anything taken off. All prices are pieces of the first thing it costs, with coins also parts of one. */
    private record Candidate(MerchantOffer offer, String key, Fraction usual, Fraction floor) {}

    /** What was found out about a merchant, until something about its offers or the settings changes. */
    private static final class Known {
        private MerchantOffer[] offers = {};
        private int[] prices = {};
        private int version = -1;
        private List<Candidate> candidates = List.of();
        /** What is on sale stays on sale: a villager may learn new goods on the same day. */
        private String drawn = "";
        private List<String> chosen = new ArrayList<>();
        /** What came out of it, null if anything about the offers has changed since. */
        @Nullable
        private List<Sale> forEverybody;
    }

    /** One thing that costs less for a player. */
    record Sale(MerchantOffer offer, Fraction price, Fraction floor, boolean regular) {}

    private static final Map<Merchant, Known> KNOWN = new WeakHashMap<>();
    /** Goes up whenever anything may be on sale that was not before. */
    private static int version;
    private static Object settings = "";

    private Sales() {}

    // ---------------------------------------------------------------- what is turned on

    /** Does anything in here change with the days? */
    public static boolean countsDays() {
        return Services.CONFIG.hasSales() || Services.CONFIG.hasRegularSales() || Services.CONFIG.hasDemand();
    }

    /** Without a body nobody could tell one merchant from another, and the stalls of players have their own prices. */
    public static boolean applies(Merchant merchant) {
        return countsDays() && merchant instanceof Entity entity && !entity.level().isClientSide() && !(merchant instanceof Gambler); // own traders have the prices of their file
    }

    private static boolean sellsForLess() {
        return Services.CONFIG.hasSales() || Services.CONFIG.hasRegularSales();
    }

    /** Every tick. */
    public static void tick(MinecraftServer server) {
        if (!countsDays()) {
            if (!KNOWN.isEmpty()) KNOWN.clear();
            return;
        }
        Object now = List.of(Services.CONFIG.hasSales(), Services.CONFIG.saleChance(), Services.CONFIG.leastSale(), Services.CONFIG.mostSale(), Services.CONFIG.saleGoods(), Services.CONFIG.saleLevel(),
            Services.CONFIG.hasRegularSales(), Services.CONFIG.regularDays(), Services.CONFIG.hasDemand(), Services.CONFIG.demandChance(), Services.CONFIG.demandBonus(), "" + PriceRules.current(), Resale.version());
        if (now.equals(settings)) return;
        settings = now;
        changed();
    }

    public static void changed() {
        version++;
    }

    static int version() {
        return version;
    }

    public static void stopped() {
        KNOWN.clear();
        settings = "";
        version++;
    }

    // ---------------------------------------------------------------- dice

    /** @param name of what the dice are thrown for, @param day 0 for a merchant that leaves again: once for all of its stay */
    private record Place(String name, int day) {}

    /** Null for a villager without a village: it begins with the first trade, and the dice are thrown from the next day on. Otherwise carrying a villager from place to place would throw them again. */
    @Nullable
    private static Place place(Merchant merchant) {
        if (Limits.isVisitor(merchant)) return new Place("visitor/" + ((Entity) merchant).getStringUUID(), 0);
        MinecraftServer server = ((Entity) merchant).getServer();
        int today = TradeDay.of(server).number();
        Village village = Villages.of(server).get(Villages.of((Villager) merchant, false));
        return village == null || Villages.isToday(village.since(), today) ? null : new Place(village.id() + "/" + Traders.idOf(merchant), today);
    }

    private static long roll(Merchant merchant, String what, Object... more) {
        return SaleDice.roll(SaleEvents.of(((Entity) merchant).getServer()).secret(), Stream.concat(Stream.of(what), Stream.of(more)).toArray());
    }

    /** What the found items a merchant looks for today, null for nothing. */
    @Nullable
    public static Demand demand(Merchant merchant) {
        if (!applies(merchant) || !Services.CONFIG.hasDemand()) return null;
        List<ResourceLocation> kinds = DemandKinds.of(Traders.idOf(merchant));
        Place place = kinds.isEmpty() ? null : place(merchant);
        if (place == null || !SaleDice.hits(Services.CONFIG.demandChance(), roll(merchant, "demand", place.day, place.name))) return null;
        return new Demand(kinds.get(SaleDice.pick(kinds.size(), roll(merchant, "kind", place.day, place.name))), Services.CONFIG.demandBonus());
    }

    // ---------------------------------------------------------------- goods

    /** Null as long as a merchant has no offers: only looking at it from far away must not make any. Except for merchants that leave again, those have them from the beginning. */
    @Nullable
    private static MerchantOffers offers(Merchant merchant) {
        if (!(merchant instanceof AbstractVillager villager) || ((AbstractVillagerAccessor) villager).tradescope$offers() != null) return merchant.getOffers();
        return Limits.isVisitor(merchant) && villager.tickCount > 20 ? merchant.getOffers() : null;
    }

    private static Known known(Merchant merchant, MerchantOffers offers) {
        Known known = KNOWN.computeIfAbsent(merchant, one -> new Known());
        boolean same = known.version == version && known.offers.length == offers.size();
        for (int i = 0; same && i < offers.size(); i++) same = known.offers[i] == offers.get(i) && known.prices[i] == offers.get(i).getItemCostA().count();
        if (same) return known;
        known.version = version;
        known.forEverybody = null;
        known.offers = offers.toArray(MerchantOffer[]::new);
        known.prices = offers.stream().mapToInt(offer -> offer.getItemCostA().count()).toArray();
        List<Candidate> candidates = new ArrayList<>();
        if (isAllowed(merchant)) for (MerchantOffer offer : offers) {
            Candidate candidate = candidate(merchant, offer);
            // The same goods twice: only the first one, or nobody could say what the limit of the sale is about.
            if (candidate != null && candidates.stream().noneMatch(other -> other.key.equals(candidate.key))) candidates.add(candidate);
        }
        known.candidates = List.copyOf(candidates);
        return known;
    }

    private static boolean isAllowed(Merchant merchant) {
        return Resale.isReady() && TraderFiles.canHaveSales(merchant) && (Limits.isVisitor(merchant) || ((Villager) merchant).getVillagerData().getLevel() >= Services.CONFIG.saleLevel());
    }

    /** Null for everything that is no usual sale of goods for money. */
    @Nullable
    private static Candidate candidate(Merchant merchant, MerchantOffer offer) {
        OfferMark mark = OfferMark.of(offer);
        if (WantedOffers.data(offer) != null || Mystery.isSoldBy(offer) || offer.getMaxUses() <= 0 || offer.getResult().isEmpty() || mark != null && mark.gated() || !TraderFiles.canBeOnSale(merchant, offer)) return null;
        Currency currency = Currency.current();
        Kind kind = OfferTerms.of(currency, offer).kind();
        if (kind != Kind.BUY && kind != Kind.BUY_WITH_ITEM || !currency.isMoney(offer.getBaseCostA())) return null;
        Fraction usual = usual(offer), floor = Resale.least(offer);
        return floor.compareTo(usual) >= 0 ? null : new Candidate(offer, Goods.of(offer, ((Entity) merchant).registryAccess()).key(), usual, floor.max(PriceRules.leastWithoutDemand(offer)));
    }

    private static Fraction one(MerchantOffer offer) {
        return Currency.current().worth(offer.getBaseCostA().copyWithCount(1));
    }

    /** Pieces of the first price without anything taken off. Only a price in a trader file can be something between whole ones. */
    static Fraction usual(MerchantOffer offer) {
        Fraction count = Fraction.of(offer.getItemCostA().count()), rounded = ExactPrice.rounded(offer);
        return rounded.signum() == 0 ? count : count.minus(rounded.dividedBy(one(offer)));
    }

    /** What all of it costs with this first price, in emeralds. */
    static Fraction money(MerchantOffer offer, Fraction price) {
        return one(offer).times(price).plus(Currency.current().worth(offer.getCostB()));
    }

    /** How much less it is in percent of everything that is paid with money. */
    private static Fraction percent(Candidate goods, Fraction price) {
        return one(goods.offer).times(goods.usual.minus(price)).times(100).dividedBy(money(goods.offer, goods.usual));
    }

    /** Prices that are possible, the lowest first: whole emeralds, or with coins one of the smallest more every time. */
    private record Prices(Fraction lowest, Fraction step, long count) {
        private static final Prices NONE = new Prices(Fraction.ZERO, Fraction.of(1), 0);

        /** From one price to another one, both are possible if they are a number of steps. */
        static Prices between(Fraction from, Fraction to, Fraction step) {
            long first = from.dividedBy(step).ceil(), last = to.dividedBy(step).floor();
            return last < first ? NONE : new Prices(step.times(first), step, last - first + 1);
        }

        boolean isEmpty() {
            return count == 0;
        }

        Fraction get(int number) {
            return lowest.plus(step.times(number));
        }

        int size() {
            return (int) Math.min(Integer.MAX_VALUE, count);
        }
    }

    /** The smallest difference between two prices, in pieces of the first price. */
    private static Fraction step(MerchantOffer offer) {
        Currency currency = Currency.current();
        return currency.hasPurse() ? currency.inEmeralds(currency.step()).dividedBy(one(offer)) : Fraction.of(1);
    }

    /** @param percent somebody wants just this much, 0 for everything that is usual */
    private static Prices prices(Candidate goods, int percent) {
        Fraction step = step(goods.offer), whole = money(goods.offer, goods.usual).dividedBy(one(goods.offer)).dividedBy(100); // one percent of everything
        Fraction lowest = goods.floor.max(step), highest = goods.usual.dividedBy(step).ceil() > 0 ? step.times(goods.usual.dividedBy(step).ceil() - 1) : Fraction.ZERO; // always less than usual
        if (percent > 0) {
            // The price that comes closest, and nothing at all if it would be far away from what was said.
            Prices all = Prices.between(lowest, highest, step);
            if (all.isEmpty()) return all;
            long wanted = goods.usual.minus(whole.times(percent)).minus(all.lowest).dividedBy(step).floor();
            Fraction low = all.get((int) Math.clamp(wanted, 0, all.size() - 1)), high = all.get((int) Math.clamp(wanted + 1, 0, all.size() - 1));
            Fraction best = distance(goods, high, percent).compareTo(distance(goods, low, percent)) <= 0 ? high : low;
            return distance(goods, best, percent).compareTo(Fraction.of(10)) <= 0 ? new Prices(best, step, 1) : Prices.NONE;
        }
        long least = Math.min(Services.CONFIG.leastSale(), Services.CONFIG.mostSale()), most = Math.max(Services.CONFIG.leastSale(), Services.CONFIG.mostSale());
        return Prices.between(lowest.max(goods.usual.minus(whole.times(most))), highest.min(goods.usual.minus(whole.times(least))), step);
    }

    private static Fraction distance(Candidate goods, Fraction price, int percent) {
        Fraction away = percent(goods, price).minus(Fraction.of(percent));
        return away.signum() < 0 ? away.negate() : away;
    }

    // ---------------------------------------------------------------- the sale for everybody

    private static List<Sale> forEverybody(Merchant merchant, Known known) {
        if (!Services.CONFIG.hasSales() || known.candidates.isEmpty()) return List.of();
        Event event = event(merchant);
        Place place = place(merchant);
        int day = event != null ? TradeDay.of(((Entity) merchant).getServer()).number() : place == null ? 0 : place.day;
        String name = event != null ? "event/" + event.id() + "/" + Traders.idOf(merchant) : place == null ? null : place.name;
        if (event == null && (place == null || !SaleDice.hits(Services.CONFIG.saleChance(), roll(merchant, "sale", day, name)))) return List.of();
        String draw = day + "/" + name;
        if (known.forEverybody != null && draw.equals(known.drawn)) return known.forEverybody;
        int percent = event == null ? 0 : event.percent();
        List<Candidate> possible = known.candidates.stream().filter(goods -> !prices(goods, percent).isEmpty()).toList();
        if (!draw.equals(known.drawn)) known.chosen = new ArrayList<>();
        known.drawn = draw;
        known.chosen.removeIf(key -> possible.stream().noneMatch(goods -> goods.key.equals(key)));
        int count = 1 + SaleDice.pick(Services.CONFIG.saleGoods(), roll(merchant, "count", day, name));
        // By the goods and not by their position: so it is the same at every merchant who has them, and wherever they stand in the list.
        possible.stream().filter(goods -> !known.chosen.contains(goods.key)).sorted(Comparator.comparingLong((Candidate goods) -> roll(merchant, "goods", day, name, goods.key)).thenComparing(Candidate::key))
            .limit(Math.max(0, count - known.chosen.size())).forEach(goods -> known.chosen.add(goods.key));
        return known.forEverybody = possible.stream().filter(goods -> known.chosen.contains(goods.key)).map(goods -> {
            Prices prices = prices(goods, percent);
            return new Sale(goods.offer, prices.get(SaleDice.pick(prices.size(), roll(merchant, "price", day, name, goods.key))), goods.floor, false);
        }).toList();
    }

    @Nullable
    private static Event event(Merchant merchant) {
        Entity entity = (Entity) merchant;
        MinecraftServer server = entity.getServer();
        int village = 0;
        if (merchant instanceof Villager villager) village = Villages.of(villager, false);
        else if (entity.level() instanceof ServerLevel level && Villages.of(server).at(level, entity.blockPosition()) instanceof Village here) village = here.id();
        return SaleEvents.of(server).find(TradeDay.of(server).number(), Traders.idOf(merchant), village);
    }

    // ---------------------------------------------------------------- the sale of a regular customer

    private static boolean countsRegulars(Merchant merchant) {
        return Services.CONFIG.hasRegularSales() && merchant instanceof Villager;
    }

    @Nullable
    private static RegularDays regular(ServerPlayer player, Merchant merchant) {
        return !countsRegulars(merchant) ? null : Limits.bought(player).regular(Limits.place(merchant, false).name(), TradeDay.of(player.server).number());
    }

    /** All days are there, and at least one night has passed since the last one. */
    private static boolean isDue(@Nullable RegularDays regular, int today) {
        return regular != null && (regular.from() != 0 || regular.days() >= Services.CONFIG.regularDays() && !Villages.isToday(regular.counted(), today));
    }

    /** What the player has bought most often of everything that is possible, otherwise drawn like for everybody. */
    @Nullable
    private static Candidate favorite(ServerPlayer player, Merchant merchant, Known known, RegularDays regular) {
        return known.candidates.stream().filter(goods -> !prices(goods, 0).isEmpty()).min(Comparator.comparingInt((Candidate goods) -> -regular.bought(goods.key).times())
            .thenComparingInt(goods -> -regular.bought(goods.key).last()).thenComparingLong(goods -> roll(merchant, "favorite", regular.counted(), Limits.place(merchant, false).name(), player.getUUID(), goods.key))
            .thenComparing(Candidate::key)).orElse(null);
    }

    // ---------------------------------------------------------------- both together

    /** @param begin the player stands in front of the merchant: the day of the own sale begins now, if it has not yet */
    private static List<Sale> sales(ServerPlayer player, Merchant merchant, MerchantOffers offers, boolean begin) {
        Known known = known(merchant, offers);
        List<Sale> sales = new ArrayList<>(forEverybody(merchant, known));
        RegularDays regular = regular(player, merchant);
        int today = TradeDay.of(player.server).number();
        Candidate favorite = isDue(regular, today) ? favorite(player, merchant, known, regular) : null;
        if (favorite == null) return sales;
        if (begin && regular.from() == 0) regular.begin(today);
        Prices prices = prices(favorite, 0);
        Sale own = new Sale(favorite.offer, prices.get(SaleDice.pick(prices.size(), roll(merchant, "own", regular.counted(), Limits.place(merchant, false).name(), player.getUUID(), favorite.key))), favorite.floor, true);
        // Never both on the same goods, the better one counts.
        Sale other = sales.stream().filter(sale -> sale.offer == own.offer).findFirst().orElse(null);
        if (other != null && other.price.compareTo(own.price) < 0) return sales;
        sales.remove(other);
        sales.add(own);
        return sales;
    }

    /** Is there anything on sale for this player? Only for looking from far away, nothing begins with it. */
    static boolean hasAny(ServerPlayer player, Merchant merchant) {
        if (!applies(merchant) || !sellsForLess()) return false;
        // Most merchants on most days: one throw of the dice and no look at the goods.
        boolean mayBe = isDue(regular(player, merchant), TradeDay.of(player.server).number()) || Services.CONFIG.hasSales() && (event(merchant) != null
            || place(merchant) instanceof Place place && SaleDice.hits(Services.CONFIG.saleChance(), roll(merchant, "sale", place.day, place.name)));
        MerchantOffers offers = mayBe ? offers(merchant) : null;
        return offers != null && !sales(player, merchant, offers, false).isEmpty();
    }

    /** For operators: what is on sale at a merchant for everybody, as "goods, usual price, price now". */
    static List<Sale> shown(Merchant merchant) {
        MerchantOffers offers = applies(merchant) ? offers(merchant) : null;
        return offers == null ? List.of() : forEverybody(merchant, known(merchant, offers));
    }

    /**
     * Puts the sales on the offers of a merchant somebody trades with, and takes off what is over. Whoever uses a price calls this before.
     *
     * @return whether any price has changed
     */
    public static boolean apply(ServerPlayer player, Merchant merchant) {
        if (!(merchant instanceof Entity)) return false;
        MerchantOffers offers = merchant.getOffers();
        Map<MerchantOffer, Sale> now = new IdentityHashMap<>();
        if (applies(merchant) && sellsForLess() && merchant.getTradingPlayer() == player) for (Sale sale : sales(player, merchant, offers, true)) now.put(sale.offer, sale);
        boolean changed = false;
        for (MerchantOffer offer : offers) {
            Sale sale = now.get(offer);
            changed |= OfferSale.set(offer, sale == null ? null : new OfferSale(merchant, player, usual(offer).minus(sale.price), sale.floor.plus(Fraction.of(offer.getItemCostA().count()).minus(usual(offer))), sale.regular));
        }
        return changed;
    }

    // ---------------------------------------------------------------- trades

    /**
     * Money or goods have really changed hands. Call it in the same moment.
     *
     * @param trades how often each offer, empty if only found items were sold
     */
    public static void traded(ServerPlayer player, Merchant merchant, Map<MerchantOffer, Integer> trades) {
        if (!applies(merchant) || !(merchant instanceof Villager)) return;
        String place = Limits.place(merchant, true).name(); // the village begins here, also without any limits
        if (!countsRegulars(merchant)) return;
        int today = TradeDay.of(player.server).number();
        RegularDays regular = Limits.bought(player).regularFrom(place, today);
        if (regular.from() != 0) return; // the day of the own sale, after it everything begins again
        if (!Villages.isToday(regular.counted(), today) && regular.days() < Services.CONFIG.regularDays()) regular.count(today);
        trades.forEach((offer, times) -> {
            Goods goods = Goods.of(offer, player.registryAccess());
            if (!goods.sold()) regular.buy(goods.key(), times);
        });
    }

    /** What the window shows besides the prices, null if there is nothing like that here. */
    @Nullable
    public static SaleState state(ServerPlayer player, Merchant merchant) {
        if (!applies(merchant)) return null;
        Refill until = Limits.isVisitor(merchant) ? Refill.NEVER : TradeDay.of(player.server).next(player.server);
        if (!countsRegulars(merchant)) return new SaleState(until, Optional.empty());
        int today = TradeDay.of(player.server).number(), needed = Services.CONFIG.regularDays();
        RegularDays regular = regular(player, merchant);
        if (regular == null) return new SaleState(until, Optional.of(new Regular(0, needed, false, Phase.COUNTING)));
        boolean here = merchant.getOffers().stream().anyMatch(offer -> OfferSale.of(offer) instanceof OfferSale sale && sale.regular());
        boolean due = isDue(regular, today), counted = regular.days() > 0 && Villages.isToday(regular.counted(), today);
        // The own sale can lie below a better one for everybody on the same goods, it is here all the same.
        here |= due && regular.from() != 0 && favorite(player, merchant, known(merchant, merchant.getOffers()), regular) != null;
        Phase phase = due ? here ? Phase.SALE : Phase.ELSEWHERE : regular.days() >= needed ? Phase.TOMORROW : Phase.COUNTING;
        return new SaleState(until, Optional.of(new Regular(due ? needed : Math.min(regular.days(), needed), needed, counted, phase)));
    }

    /** What a client gets to know about an offer that is on sale, null if it is not. */
    @Nullable
    public static SaleInfo info(MerchantOffer offer) {
        OfferSale sale = OfferSale.of(offer);
        if (sale == null) return null;
        Fraction usual = usual(offer);
        long percent = percent(new Candidate(offer, "", usual, Fraction.of(1)), usual.minus(sale.less())).rounded();
        return new SaleInfo(sale.regular(), (int) percent, PriceRules.withoutSale(offer));
    }

    /** For operators. False if the player is no regular of anybody there. */
    static void setRegular(ServerPlayer player, int village, ResourceLocation trader, int days) {
        String place = village + "/" + trader;
        Limits.bought(player).forgetRegular(place);
        if (days > 0) Limits.bought(player).regularFrom(place, TradeDay.of(player.server).number()).set(Math.min(days, Services.CONFIG.regularDays()), TradeDay.of(player.server).number());
    }

    static BlockPos where(Merchant merchant) {
        return ((Entity) merchant).blockPosition();
    }
}
