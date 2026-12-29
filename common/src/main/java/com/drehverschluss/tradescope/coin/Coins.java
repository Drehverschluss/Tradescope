package com.drehverschluss.tradescope.coin;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Currency.Coin;
import com.drehverschluss.tradescope.trade.Fraction;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** The three coins Tradescope has itself, and amounts in words. A pack can use any other items, see {@link CurrencyFile}. */
public final class Coins {
    public static final ResourceLocation BRONZE = id("bronze_coin"), SILVER = id("silver_coin"), GOLD = id("gold_coin");

    private static volatile List<ItemStack> listed = List.of();

    private Coins() {}

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, name);
    }

    /** What lies in the creative inventory and in lists of items: the coins in use, nothing as long as there are none. */
    public static List<ItemStack> shown() {
        Currency currency = Currency.current();
        List<ItemStack> shown = new ArrayList<>();
        if (currency.hasPurse()) for (Coin coin : currency.coins().reversed()) if (BuiltInRegistries.ITEM.getKey(coin.item()).getNamespace().equals(Constants.MOD_ID)) shown.add(new ItemStack(coin.item()));
        return shown;
    }

    /** The same for whoever puts them into a list right now, see {@link #listed}. */
    public static List<ItemStack> toList() {
        return listed = shown();
    }

    /** What the lists of the client have. In singleplayer the server has changed the currency for both sides before the client hears of it. */
    public static List<ItemStack> listed() {
        return listed;
    }

    /** The lists have heard of it. Only making the tabs anew tells them nothing. */
    public static void listed(List<ItemStack> now) {
        listed = now;
    }

    /** One of the three of Tradescope, whether anybody uses them or not. */
    public static boolean isOwn(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id.equals(BRONZE) || id.equals(SILVER) || id.equals(GOLD);
    }

    public static Component name(Coin coin) {
        return coin.name().isEmpty() ? new ItemStack(coin.item()).getHoverName() : Component.translatable(coin.name());
    }

    /** "3 Gold 2 Silver 4 Bronze", without those there are none of. */
    public static MutableComponent text(Currency currency, long units) {
        MutableComponent text = Component.empty();
        long[] counts = currency.split(units);
        boolean empty = true;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] == 0 && !(empty && i == counts.length - 1)) continue;
            text.append((empty ? "" : " ") + counts[i] + " ").append(name(currency.coins().get(i)));
            empty = false;
        }
        return text;
    }

    /** For the log of the server: "12 tradescope:gold_coin + 5 tradescope:silver_coin". */
    public static String log(long units) {
        Currency currency = Currency.current();
        long[] counts = currency.split(units);
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) if (counts[i] > 0) parts.add(counts[i] + " " + BuiltInRegistries.ITEM.getKey(currency.coins().get(i).item()));
        return String.join(" + ", parts);
    }

    /** @param emeralds never more than it is: rounded down to the smallest coin */
    public static MutableComponent text(Currency currency, Fraction emeralds) {
        return text(currency, currency.units(currency.roundedDown(emeralds)));
    }
}
