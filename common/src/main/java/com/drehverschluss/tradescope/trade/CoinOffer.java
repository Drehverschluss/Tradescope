package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.trade.Currency.Coin;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * An offer for the windows and blocks of the game and other mods while players pay with coins: instead of every emerald it asks for the coin that is worth one, or pays with it. They only
 * know items, so prices are whole emeralds there and there is no purse. The offer of the merchant stays as it is, this is only a look at it.
 */
public final class CoinOffer extends MerchantOffer {
    private final MerchantOffer source;
    /** No coins fit into the two places the game has. */
    private final boolean unusable;

    private CoinOffer(MerchantOffer source, ItemCost first, Optional<ItemCost> second, ItemStack result, int special, boolean unusable) {
        super(first, second, result, 0, 1, source.getXp(), source.getPriceMultiplier(), 0);
        this.source = source;
        this.unusable = unusable;
        setSpecialPriceDiff(special);
    }

    /** Is there anything to replace? Not while Tradescope books a trade of its own, there the emerald still stands for the price. */
    public static boolean isNeeded() {
        return Currency.current().hasPurse() && !Limits.isBooking();
    }

    /** The very same offer if there is no price in it. */
    public static MerchantOffer of(MerchantOffer offer) {
        Currency currency = Currency.current();
        if (!currency.hasPurse() || offer instanceof CoinOffer || WantedOffers.data(offer) != null) return offer;
        ItemStack first = offer.getCostA(), second = offer.getCostB(), result = offer.getResult();
        boolean moneyA = currency.isMoney(first), moneyB = currency.isMoney(second), pays = currency.isMoney(result);
        if (!currency.isEmeralds(first) && !currency.isEmeralds(second) && !currency.isEmeralds(result)) return offer;
        if (pays && moneyA && (moneyB || second.isEmpty())) return offer; // emeralds for a block of them: here they are goods

        ItemCost costA = offer.getItemCostA();
        Optional<ItemCost> costB = offer.getItemCostB();
        int special = first.getCount() - costA.count();
        boolean unusable = false;
        Coin one = currency.coins().stream().filter(coin -> coin.value() == currency.emeraldValue()).findFirst().orElse(null);
        if ((moneyA || moneyB) && one != null && (!moneyA || fits(one, offer.getBaseCostA()) && fits(one, first)) && (!moneyB || fits(one, second))) { // one for one, so a discount still looks like one
            if (moneyA) costA = new ItemCost(one.item(), costA.count());
            if (moneyB) costB = Optional.of(new ItemCost(one.item(), second.getCount()));
        } else if (moneyA || moneyB) {
            List<ItemStack> coins = coins(currency, currency.worth(first).plus(currency.worth(second)), moneyA && (moneyB || second.isEmpty()) ? 2 : 1);
            if (coins == null) unusable = true;
            else if (moneyA) {
                costA = new ItemCost(coins.getFirst().getItem(), coins.getFirst().getCount());
                special = 0;
                if (moneyB || second.isEmpty()) costB = coins.size() < 2 ? Optional.empty() : Optional.of(new ItemCost(coins.get(1).getItem(), coins.get(1).getCount()));
            } else costB = Optional.of(new ItemCost(coins.getFirst().getItem(), coins.getFirst().getCount()));
        }
        ItemStack goods = result;
        if (pays) {
            List<ItemStack> coins = coins(currency, currency.worth(result), 1);
            if (coins == null) unusable = true;
            else goods = coins.getFirst();
        }
        if (unusable) {
            goods = result.copy();
            goods.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("tradescope.coins.window").withStyle(ChatFormatting.RED))));
        }
        return new CoinOffer(offer, costA, costB, goods, special, unusable);
    }

    private static boolean fits(Coin one, ItemStack price) {
        return Currency.current().worth(price.copyWithCount(1)).equals(Fraction.of(1)) && price.getCount() <= one.item().getDefaultMaxStackSize();
    }

    /** This amount in so many stacks, null if that is not possible. The coin that is worth an emerald comes first, then the largest ones. */
    @Nullable
    private static List<ItemStack> coins(Currency currency, Fraction emeralds, int stacks) {
        long units = currency.units(emeralds);
        List<Coin> all = new ArrayList<>(currency.coins());
        all.sort(java.util.Comparator.comparing(coin -> coin.value() != currency.emeraldValue()));
        for (Coin coin : all) if (units % coin.value() == 0 && units / coin.value() <= coin.item().getDefaultMaxStackSize()) return List.of(new ItemStack(coin.item(), (int) (units / coin.value())));
        if (stacks == 2) for (Coin first : all) {
            long most = Math.min(units / first.value(), first.item().getDefaultMaxStackSize()), rest = units - most * first.value();
            if (most == 0) continue;
            for (Coin second : all) if (rest % second.value() == 0 && rest / second.value() <= second.item().getDefaultMaxStackSize())
                return List.of(new ItemStack(first.item(), (int) most), new ItemStack(second.item(), (int) (rest / second.value())));
        }
        return null;
    }

    /** All of them; the very same list if nothing is different. */
    public static MerchantOffers all(MerchantOffers offers) {
        if (!Currency.current().hasPurse() || offers.stream().allMatch(offer -> of(offer) == offer)) return offers;
        MerchantOffers all = new MerchantOffers();
        offers.forEach(offer -> all.add(of(offer)));
        return all;
    }

    /** What the game does, with the coins in mind: the offer of the merchant that these two stacks pay for. */
    @Nullable
    public static MerchantOffer find(MerchantOffers offers, ItemStack a, ItemStack b, int chosen) {
        if (chosen > 0 && chosen < offers.size()) return of(offers.get(chosen)).satisfiedBy(a, b) ? offers.get(chosen) : null;
        for (MerchantOffer offer : offers) if (of(offer).satisfiedBy(a, b)) return offer;
        return null;
    }

    /** Whatever the merchant takes besides the money it decides itself. */
    @Override
    public boolean satisfiedBy(ItemStack a, ItemStack b) {
        Currency currency = Currency.current();
        ItemStack first = getCostA(), second = getCostB();
        boolean coinsA = currency.pays(first), coinsB = currency.pays(second);
        if (unusable || coinsA && !isPaid(currency, first, a) || coinsB && !isPaid(currency, second, b)) return false;
        ItemStack forSource = coinsB || currency.isMoney(source.getCostB()) ? source.getCostB().copy() : b;
        return source.satisfiedBy(coinsA ? source.getCostA().copy() : a, forSource);
    }

    private static boolean isPaid(Currency currency, ItemStack price, ItemStack given) {
        return currency.pays(given) && given.is(price.getItem()) && given.getCount() >= price.getCount();
    }

    @Override
    public boolean take(ItemStack a, ItemStack b) {
        if (!satisfiedBy(a, b)) return false;
        a.shrink(getCostA().getCount());
        if (!getCostB().isEmpty()) b.shrink(getCostB().getCount());
        return true;
    }

    @Override
    public ItemStack assemble() {
        return Currency.current().isMoney(source.getResult()) ? getResult().copy() : source.assemble();
    }

    // ---------------------------------------------------------------- everything else is up to the offer of the merchant

    @Override
    public int getUses() {
        return source.getUses();
    }

    @Override
    public int getMaxUses() {
        return source.getMaxUses();
    }

    @Override
    public void increaseUses() {
        source.increaseUses();
    }

    @Override
    public boolean isOutOfStock() {
        return unusable || source.isOutOfStock();
    }

    @Override
    public boolean needsRestock() {
        return source.needsRestock();
    }

    @Override
    public MerchantOffer copy() {
        return of(source.copy());
    }
}
