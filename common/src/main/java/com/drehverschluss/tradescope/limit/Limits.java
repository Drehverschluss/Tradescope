package com.drehverschluss.tradescope.limit;

import com.drehverschluss.tradescope.trade.Started;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.sale.OfferSale;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.WantedOffer;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Every player has an own amount of all goods for each day, in each village and for each profession together. The stock of the merchants does not matter then. Merchants that leave
 * again have one amount for each player. Trades without a player do not count, and neither do the stalls of players. Server thread only.
 */
public final class Limits {
    /** Instead of the number of a village: own traders count together wherever they are, on their way and in any number of shops. */
    static final String EVERYWHERE = "*";
    private static final int MOST = 1_000_000_000;
    /** What is booked right now was counted before. */
    private static boolean booking;

    private Limits() {}

    /** @param visitor it leaves again, so it counts for itself and for as long as it is there */
    public record Place(boolean visitor, String name) {}

    /** Without a body nobody could tell one merchant from another, those keep their own stock. */
    public static boolean applies(Merchant merchant) {
        return Services.CONFIG.limitsTrades() && merchant instanceof Entity entity && !entity.level().isClientSide();
    }

    /** Does anything begin again with every day? */
    public static boolean countsDays() {
        return Services.CONFIG.limitsTrades() || Services.CONFIG.hasFunds() || Sales.countsDays();
    }

    /** Nobody of a village. The stock is the amount for each player. */
    public static boolean isVisitor(Merchant merchant) {
        return !(merchant instanceof Villager);
    }

    /** What a merchant counts for. @param trading see {@link Villages#of} */
    public static Place place(Merchant merchant, boolean trading) {
        if (merchant instanceof Gambler gambler) return new Place(false, EVERYWHERE + "/" + gambler.kind());
        if (merchant instanceof Villager villager) return new Place(false, Villages.of(villager, trading) + "/" + Traders.idOf(merchant));
        return new Place(true, ((Entity) merchant).getStringUUID());
    }

    public static Bought bought(ServerPlayer player) {
        Bought bought = ((Bought.Holder) player).tradescope$bought();
        bought.update(player.server, player.getUUID());
        return bought;
    }

    /** An own trader on his way has a fixed stock for everybody together, on top of what each player can have. Otherwise it would be worth it to keep him without a shop. */
    private static boolean hasStock(Merchant merchant) {
        return merchant instanceof Gambler gambler && gambler.hasStock();
    }

    private static int stock(MerchantOffer offer) {
        WantedOffers.Data wanted = WantedOffers.data(offer);
        return Math.max(0, (wanted != null ? wanted.limit() : offer.getMaxUses()) - offer.getUses());
    }

    /** Trades of this offer for one player, a day or a whole stay. */
    private static int most(Merchant merchant, MerchantOffer offer, Goods goods) {
        Integer own = TraderFiles.perDay(merchant, offer);
        if (own != null) return own;
        WantedOffers.Data wanted = WantedOffers.data(offer);
        int stock = wanted != null ? wanted.limit() : offer.getMaxUses();
        return isVisitor(merchant) ? Math.max(0, stock) : perDay(stock, goods.sold() ? Services.CONFIG.sellPerDay() : Services.CONFIG.buyPerDay());
    }

    /** @param stock what a merchant has until it restocks, @param factor see the settings */
    public static int perDay(int stock, double factor) {
        return stock <= 0 ? 0 : (int) Math.clamp(Math.round(stock * factor), 1, MOST);
    }

    /** What is left for this player, by position; empty if nothing is limited here. */
    public static Map<Integer, Limit> of(ServerPlayer player, Merchant merchant, MerchantOffers offers) {
        if (!applies(merchant)) return Map.of();
        Bought bought = bought(player);
        Place place = place(merchant, false);
        Map<Integer, Limit> limits = new HashMap<>();
        Map<String, Integer> pools = new HashMap<>();
        for (int i = 0; i < offers.size(); i++) {
            Goods goods = Goods.of(offers.get(i), player.registryAccess());
            int most = most(merchant, offers.get(i), goods), pool = i;
            Fraction left = Fraction.of((long) most * goods.bundle()).minus(bought.exact(place.visitor, place.name, goods.key())).max(Fraction.ZERO);
            if (hasStock(merchant)) left = left.min(Fraction.of(stock(offers.get(i))).minus(Started.of(offers.get(i))).times(goods.bundle())).max(Fraction.ZERO);
            limits.put(i, new Limit(most, left.floor(), goods.bundle(), pools.computeIfAbsent(goods.key(), key -> pool), left.minus(Fraction.of(left.floor()))));
        }
        return limits;
    }

    /** Has the player who is trading had enough of it, or can the merchant not pay for it? In the window of the game nothing comes out then. */
    public static boolean isUsedUp(Merchant merchant, MerchantOffer offer, Supplier<Boolean> normal) {
        return isLimitReached(merchant, offer, normal) || !booking && merchant.getTradingPlayer() instanceof ServerPlayer player && MerchantFunds.isShort(player, merchant, offer);
    }

    /** With limits the stock of the merchant is no reason any more. */
    private static boolean isLimitReached(Merchant merchant, MerchantOffer offer, Supplier<Boolean> normal) {
        if (!(merchant.getTradingPlayer() instanceof ServerPlayer player) || !applies(merchant)) return normal.get();
        if (offer.getMaxUses() <= 0 || hasStock(merchant) && stock(offer) <= 0) return true;
        if (booking) return false;
        Goods goods = Goods.of(offer, player.registryAccess());
        Place place = place(merchant, false);
        return Fraction.of((long) most(merchant, offer, goods) * goods.bundle()).minus(bought(player).exact(place.visitor, place.name, goods.key())).compareTo(Fraction.of(goods.bundle())) < 0;
    }

    /** Call in the same moment in which the items change hands. The merchant knows its village from now on. */
    public static void count(ServerPlayer player, Merchant merchant, MerchantOffer offer, Fraction trades) {
        if (!applies(merchant)) return;
        Goods goods = Goods.of(offer, player.registryAccess());
        Place place = place(merchant, true);
        bought(player).add(place.visitor, place.name, goods.key(), trades.times(goods.bundle()));
    }

    /** Runs the result slot of the game for trades that are counted already. */
    public static void booking(Runnable run) {
        boolean before = booking;
        booking = true;
        try {
            run.run();
        } finally {
            booking = before;
        }
    }

    /** The window of the game only knows its own offer. If another one is about the same goods, the player has to see that there is less of it as well. */
    public static void countedInGame(ServerPlayer player, Merchant merchant, MerchantOffer offer) {
        if (!applies(merchant)) return;
        MerchantOffers offers = merchant.getOffers();
        Map<Integer, Limit> limits = of(player, merchant, offers);
        for (int i = 0; i < offers.size(); i++) {
            if (offers.get(i) != offer) continue;
            int pool = limits.get(i).pool();
            if (limits.values().stream().filter(limit -> limit.pool() == pool).count() > 1 && player.containerMenu instanceof MerchantMenu menu) OfferLocks.send(player, menu);
        }
    }

    public static boolean isBooking() {
        return booking;
    }

    /** After the game has counted a trade on its own: the stock stays full, or it would be used up once nothing is limited any more. */
    public static void booked(Merchant merchant, MerchantOffer offer) {
        if (!applies(merchant) || hasStock(merchant)) return;
        if (Services.CONFIG.steadyPrices() || isVisitor(merchant)) offer.resetUses();
        else if (offer.getUses() > offer.getMaxUses()) offer.setToOutOfStock(); // the demand still needs to know about it, but not more than in the game
    }

    /** Somebody has traded with this villager since it counts for a village. */
    public static boolean hasTraded(Villager villager) {
        return applies(villager) && ((Settled) villager).tradescope$home() != null;
    }

    /** Null if nothing is limited here. */
    @Nullable
    public static Refill refill(MinecraftServer server, Merchant merchant) {
        return !applies(merchant) ? null : isVisitor(merchant) && (!(merchant instanceof Gambler) || hasStock(merchant)) ? Refill.NEVER : TradeDay.of(server).next(server);
    }

    // ---------------------------------------------------------------- what the players see

    /**
     * The offers as Tradescope trades with them for this player, at the same positions: with what is left for the player and the final price. The very same list if nothing is
     * different here.
     */
    public static MerchantOffers view(MerchantOffers own, Map<Integer, Limit> limits) {
        MerchantOffers offers = WantedOffers.view(own);
        if (limits.isEmpty()) return offers;
        MerchantOffers view = new MerchantOffers();
        for (int i = 0; i < offers.size(); i++) {
            int left = limits.get(i).left();
            view.add(offers.get(i) instanceof WantedOffer wanted ? wanted.withStock(left) : new LimitedOffer(own.get(i), left));
        }
        return view;
    }

    /** The same for a client, which knows nothing about limits and price rules: usual offers with the numbers the player should see. The very same list if nothing is different. */
    public static MerchantOffers shown(MerchantOffers own, Map<Integer, Limit> limits) {
        PriceRules rules = PriceRules.current();
        if (limits.isEmpty() && rules == null && own.stream().noneMatch(offer -> OfferSale.of(offer) != null)) return own;
        MerchantOffers shown = new MerchantOffers();
        for (int i = 0; i < own.size(); i++) {
            MerchantOffer offer = own.get(i);
            if (WantedOffers.data(offer) != null) {
                shown.add(offer);
                continue;
            }
            int uses = limits.isEmpty() ? offer.getUses() : 0, most = limits.isEmpty() ? offer.getMaxUses() : limits.get(i).left();
            // Whatever moves the price, the client only gets the result. With a demand that still counts it keeps that number, to name the reason.
            boolean steady = rules == null || rules.steady();
            MerchantOffer copy = new MerchantOffer(offer.getItemCostA(), offer.getItemCostB(), offer.getResult().copy(), uses, most, offer.getXp(), offer.getPriceMultiplier(), steady && rules != null ? 0 : offer.getDemand());
            copy.setSpecialPriceDiff(offer.getCostA().getCount() - copy.getCostA().getCount());
            if (limits.isEmpty() && offer.isOutOfStock()) copy.setToOutOfStock();
            shown.add(copy);
        }
        return shown;
    }

    /** A new day, or an operator has changed something: whoever has a window open sees it at once. */
    public static void refresh(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) if (player.containerMenu instanceof MerchantMenu menu && !(menu instanceof StallMenu) && isShown(menu.trader)) OfferLocks.refresh(player, menu);
    }

    /** Whether offers of this merchant look different for each player, so a client with Tradescope has to know more than the game tells it. */
    public static boolean isShown(Merchant merchant) {
        return applies(merchant) || MerchantFunds.applies(merchant) || Sales.applies(merchant) || PriceRules.current() != null;
    }
}
