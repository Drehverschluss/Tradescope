package com.drehverschluss.tradescope.api;

import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/**
 * The purse of the players, for other mods and for scripts, see docs/coins.md. Names and methods stay as they are. All amounts are in the smallest coin: with the usual coins 1 gold 2 silver 3 bronze
 * are 123. Call it on the server thread; only the methods that say so also work on a client.
 */
public final class TradescopeMoney {
    private static BooleanSupplier drawnElsewhere = () -> false;

    private TradescopeMoney() {}

    /** One kind of coin and what it is worth. */
    public record CoinValue(Item item, long value) {}

    /** Are there coins and purses at the moment? Also on a client. An operator can change it at any time. */
    public static boolean isAvailable() {
        return Currency.current().hasPurse();
    }

    /** What is in the purse, without coins in the inventory. Also on a client, but only for its own player: nobody gets to know the money of others. 0 without coins. */
    public static long balance(Player player) {
        return Purses.money(player);
    }

    /** Is there at least this much in the purse? */
    public static boolean has(ServerPlayer player, long amount) {
        return amount >= 0 && isAvailable() && Purses.money(player) >= amount;
    }

    /** Puts money into the purse. Returns how much of it went in: less than the amount if the purse is full, 0 without coins. */
    public static long give(ServerPlayer player, long amount) {
        return Purses.give(player, amount);
    }

    /** Takes money out of the purse, all of it or nothing. False if there is too little. */
    public static boolean take(ServerPlayer player, long amount) {
        return Purses.take(player, amount);
    }

    /** The coins in use, the most valuable first. Empty without coins. Also on a client. */
    public static List<CoinValue> coins() {
        return isAvailable() ? Currency.current().coins().stream().map(coin -> new CoinValue(coin.item(), coin.value())).toList() : List.of();
    }

    /** What one emerald in the offers of the traders costs, in the smallest coin. 0 without coins. Also on a client. */
    public static long emeraldValue() {
        return isAvailable() ? Currency.current().emeraldValue() : 0;
    }

    /** For a mod that shows the purse in its own window: as long as this says yes, there is no button in the inventory of the game. Client only. */
    public static void showElsewhere(BooleanSupplier shown) {
        drawnElsewhere = shown;
    }

    public static boolean isShownElsewhere() {
        return drawnElsewhere.getAsBoolean();
    }
}
