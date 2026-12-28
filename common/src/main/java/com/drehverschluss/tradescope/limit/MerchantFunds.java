package com.drehverschluss.tradescope.limit;

import com.drehverschluss.tradescope.trade.ExactPrice;
import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.limit.Funds.Town;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Merchants only have so much money for each player and day, in each village and for each profession together. What is settled with goods costs them nothing. The money that was paid
 * stands beside the goods in {@link Bought}, and with that also in how many villages it was. Server thread only.
 */
public final class MerchantFunds {
    /** Stands for money where the goods stand otherwise, see {@link Goods#key}. */
    static final String MONEY = "money";
    /** Whoever trades right now: another mod may add money to what the merchant pays. */
    @Nullable
    private static Extra extra;

    /**
     * @param funds there is an end to the money of the merchant
     * @param share how much of what stands in the offer it really pays, 1 except for prices that are not whole
     */
    private record Extra(ServerPlayer player, Merchant merchant, boolean funds, Fraction share) {}

    private MerchantFunds() {}

    /** Without a body nobody could tell one merchant from another. The stalls of players have no funds. */
    public static boolean applies(Merchant merchant) {
        return Services.CONFIG.hasFunds() && merchant instanceof Entity entity && !entity.level().isClientSide() && !(merchant instanceof Gambler gambler && buysNothing(gambler));
    }

    /** He only sells, as long as no file says anything else. Funds would only be a number nobody can use. */
    private static boolean buysNothing(Gambler gambler) {
        return gambler.getOffers().stream().allMatch(offer -> WantedOffers.data(offer) == null && payout(offer).signum() == 0);
    }

    /** What the merchant has for this player, null if there is no end to it. */
    @Nullable
    public static Funds of(ServerPlayer player, Merchant merchant) {
        if (!applies(merchant)) return null;
        Limits.Place place = Limits.place(merchant, false);
        Bought bought = Limits.bought(player);
        int level = Traders.levelOf(merchant);
        boolean everywhere = merchant instanceof Gambler;
        long most = most(merchant, level), paid = bought.count(place.visitor(), place.name(), MONEY);
        boolean grows = false;
        for (int more = level + 1; level > 0 && more <= VillagerData.MAX_VILLAGER_LEVEL; more++) grows |= most(merchant, more) > most;
        int towns = place.visitor() || everywhere ? 0 : Services.CONFIG.fundsVillages();
        return new Funds(most * Funds.UNITS, paid, grows, towns == 0 ? Town.FINE : town(bought, place.name(), paid, towns), towns, place.visitor() ? Refill.NEVER : TradeDay.of(player.server).next(player.server));
    }

    /** Whole emeralds. */
    private static long most(Merchant merchant, int level) {
        Integer own = TraderFiles.funds(merchant, level);
        return own != null ? own : usual(level);
    }

    /** @param level 0 for merchants without levels */
    public static int usual(int level) {
        List<? extends Integer> levels = Services.CONFIG.fundsByLevel();
        return level <= 0 || levels.isEmpty() ? Services.CONFIG.fundsWithoutLevel() : levels.get(Math.min(level, levels.size()) - 1);
    }

    private static Town town(Bought bought, String here, long paid, int most) {
        String kind = here.substring(here.indexOf('/'));
        long others = towns(bought).entrySet().stream().filter(one -> !one.getKey().equals(here) && one.getKey().substring(one.getKey().indexOf('/')).equals(kind)).count();
        if (paid > 0) return others + 1 >= most ? Town.LAST : Town.FINE;
        return others >= most ? Town.CLOSED : others + 1 == most ? Town.LAST_UNUSED : Town.FINE;
    }

    /** Where the player got money today, and how much: by village and profession. */
    static Map<String, Long> towns(Bought bought) {
        Map<String, Long> towns = new LinkedHashMap<>();
        bought.all(false).forEach((place, goods) -> { if (!place.startsWith(Limits.EVERYWHERE) && goods.getOrDefault(MONEY, 0L) > 0) towns.put(place, goods.get(MONEY)); });
        return towns;
    }

    /** Call in the same moment in which the money changes hands. */
    public static void pay(ServerPlayer player, Merchant merchant, Fraction emeralds) {
        if (emeralds.signum() <= 0 || !applies(merchant)) return;
        Limits.Place place = Limits.place(merchant, true);
        Limits.bought(player).add(place.visitor(), place.name(), MONEY, Funds.units(emeralds));
    }

    // ---------------------------------------------------------------- the window of the game, which settles nothing

    /** The money for one trade of an offer, zero if it is about something else. */
    public static Fraction payout(MerchantOffer offer) {
        if (WantedOffers.data(offer) != null) return Fraction.ZERO; // nobody can use it there
        OfferTerms terms = OfferTerms.of(Currency.current(), offer);
        return terms.kind() == OfferTerms.Kind.SELL ? Currency.current().worth(offer.getResult()).min(terms.balance()) : Fraction.ZERO; // only whole emeralds there
    }

    /** Is there too little left for one trade? Nobody can be asked there. */
    static boolean isShort(ServerPlayer player, Merchant merchant, MerchantOffer offer) {
        Fraction payout = payout(offer);
        return payout.signum() > 0 && of(player, merchant) instanceof Funds funds && funds.money().compareTo(payout) < 0;
    }

    /**
     * A trade in the window of the game. The money for it is in the hands of the player already.
     *
     * @param notify tells the merchant and all other mods about it
     * @return false if the merchant had nothing to give for it
     */
    public static boolean inGame(ServerPlayer player, Merchant merchant, MerchantOffer offer, Runnable notify) {
        Funds funds = of(player, merchant);
        Fraction payout = payout(offer);
        if (funds == null || payout.signum() == 0) {
            withExtra(player, merchant, offer, notify);
            return true;
        }
        boolean paid = funds.money().signum() > 0;
        pay(player, merchant, funds.money().compareTo(payout) < 0 ? funds.money() : payout);
        if (paid) withExtra(player, merchant, offer, notify);
        else offer.increaseUses(); // only if another mod has put the result there: nobody learns anything from a trade the merchant has not paid for
        return paid;
    }

    // ---------------------------------------------------------------- money other mods add

    /** The merchant and all other mods hear about a trade that is paid already. If it was one for money, whatever comes on top has to come out of the funds as well. */
    public static void withExtra(ServerPlayer player, Merchant merchant, MerchantOffer offer, Runnable run) {
        Extra before = extra;
        Fraction paid = Currency.current().worth(offer.getResult());
        boolean funds = applies(merchant), coins = Currency.current().hasPurse() && OfferTerms.of(Currency.current(), offer).kind() == OfferTerms.Kind.SELL; // emeralds for a block of them are goods for goods
        extra = paid.signum() > 0 && (funds && !Currency.current().hasPurse() || coins) ? new Extra(player, merchant, funds, ExactPrice.paid(offer).dividedBy(paid)) : null;
        try {
            run.run();
        } finally {
            extra = before;
        }
    }

    /**
     * With coins nobody gets emeralds for a trade, whoever hands them out: the same amount goes into the purse, as far as the merchant has it. What has no room there comes as coins.
     *
     * @return false if it has nothing to do with that. Otherwise nothing is left of the stack
     */
    public static boolean isPaidInCoins(Player player, ItemStack stack) {
        Currency currency = Currency.current();
        if (extra == null || extra.player != player || !currency.hasPurse() || !currency.isMoney(stack)) return false;
        Extra now = extra;
        Fraction amount = currency.worth(stack).times(now.share);
        if (now.funds) amount = amount.min(of(now.player, now.merchant).money());
        long units = currency.units(currency.roundedDown(amount));
        stack.setCount(0);
        pay(now.player, now.merchant, currency.inEmeralds(units));
        extra = null; // the coins themselves are no money that comes on top
        try {
            Purses.earned(now.player, units);
        } finally {
            extra = now;
        }
        return true;
    }

    /** How many of these the merchant can still pay on top, below 0 if they have nothing to do with a trade. */
    public static int payable(Player player, ItemStack stack) {
        if (extra == null || !extra.funds || extra.player != player || !Currency.current().isMoney(stack)) return -1;
        Fraction one = Currency.current().worth(stack.copyWithCount(1));
        return (int) Math.min(stack.getCount(), of(extra.player, extra.merchant).money().dividedBy(one).floor());
    }

    /** They have arrived. */
    public static void added(ItemStack kind, int count) {
        if (count > 0 && extra != null) pay(extra.player, extra.merchant, Currency.current().worth(kind.copyWithCount(count)));
    }
}
