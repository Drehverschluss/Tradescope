package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.OfferLocks;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffers;

/** Carries out a trade on the server: everything or nothing. */
public final class TradeExecutor {
    private TradeExecutor() {}

    public static TradeReason execute(ServerPlayer player, TradeRequest request) {
        TradeReason reason = MerchantSession.check(player, request.containerId(), request.revision());
        if (!reason.ok()) return reason;
        MerchantMenu menu = (MerchantMenu) player.containerMenu;
        MerchantOffers offers = menu.trader.getOffers();
        for (TradeLine line : request.lines()) {
            boolean known = line.offer() >= 0 && line.offer() < offers.size();
            if (known && !line.matches(offers.get(line.offer()), player.registryAccess())) return TradeReason.OFFERS_CHANGED;
        }
        Inventory inventory = player.getInventory();
        for (TradeLine line : request.lines()) {
            for (SlotUse use : line.slots()) {
                boolean known = use.slot() >= 0 && use.slot() < inventory.items.size();
                if (known && !use.matches(inventory.items.get(use.slot()), player.registryAccess())) return TradeReason.ITEMS_MOVED;
            }
        }

        TradePlan plan = TradePlan.create(Currency.current(), offers, locked(menu.trader, offers), inventory.items, request.lines());
        if (!plan.reason().ok()) return plan.reason();

        // The inventory is complete before the first booking: listeners of other mods may add items or change the offers.
        MerchantSession.of(player, menu).advance();
        plan.slots().writeTo(inventory);
        TradeBooking.book(player, menu.trader, plan.bookings());
        refresh(player, menu);
        return TradeReason.OK;
    }

    private static Set<Integer> locked(Merchant trader, MerchantOffers offers) {
        return IntStream.range(0, offers.size()).filter(i -> OfferLocks.isLocked(trader, offers.get(i))).boxed().collect(Collectors.toSet());
    }

    /** Updates the vanilla result slot, so it never offers something from before the change, and sends the slots. */
    static void refresh(ServerPlayer player, MerchantMenu menu) {
        menu.slotsChanged(player.getInventory());
        menu.broadcastChanges();
    }
}
