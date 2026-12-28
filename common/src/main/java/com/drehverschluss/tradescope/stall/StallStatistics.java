package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallShop.Sale;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;

/**
 * What Tradescope counts in the statistics of the game, in the list "General" and for skins. A sale is one bundle, like the game counts trades with villagers and like the messages
 * about the own stall do.
 */
public final class StallStatistics {
    public static final ResourceLocation SALES = id("stall_sales"), EMERALDS = id("stall_emeralds"), PURCHASES = id("stall_purchases"), PLAYER_TRADES = id("player_trades");
    /** In the order the loader registers them. */
    public static final List<ResourceLocation> ALL = List.of(SALES, EMERALDS, PURCHASES, PLAYER_TRADES);

    private StallStatistics() {}

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, name);
    }

    /** In the same step in which goods and money change hands. Whatever goes wrong in here, the trade stays as it is. */
    static void traded(StallEntity stall, ServerPlayer customer, List<Sale> sales) {
        try {
            UUID owner = stall.seller();
            if (owner == null || owner.equals(customer.getUUID())) return;
            int bundles = 0;
            Fraction emeralds = Fraction.ZERO;
            for (Sale sale : sales) {
                Row row = sale.row();
                if (row.buys()) continue;
                bundles += sale.bundles();
                for (ItemStack pay : row.price()) emeralds = emeralds.plus(Currency.STALL.worth(pay).times(sale.bundles()));
            }
            if (bundles == 0) return;
            stall.countSale(owner, bundles, emeralds.floor());
            StallTotals.of(customer.server).note(customer.server, stall);
            count(customer, PURCHASES, bundles);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.error("A trade at the stall at {} is missing in the statistics", stall.getBlockPos().toShortString(), e);
        }
    }

    /** Two players have traded with each other. */
    public static void swapped(ServerPlayer player) {
        try {
            count(player, PLAYER_TRADES, 1);
        } catch (RuntimeException | LinkageError e) { // somebody else listens to it
            Constants.LOG.error("A trade of {} is missing in the statistics", player.getScoreboardName(), e);
        }
    }

    private static void count(ServerPlayer player, ResourceLocation what, int times) {
        if (!Services.PLATFORM.isMachine(player)) player.awardStat(Stats.CUSTOM.get(what), times);
    }
}
