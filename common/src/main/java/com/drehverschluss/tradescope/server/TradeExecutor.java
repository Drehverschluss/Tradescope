package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.Limit;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.Started;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradePlan;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trade.WantedOffer;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.value.Demand;
import com.drehverschluss.tradescope.value.FoundItems;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffers;

/** Carries out a trade on the server: everything or nothing. */
public final class TradeExecutor {
    private TradeExecutor() {}

    public static TradeReason execute(ServerPlayer player, TradeRequest request) {
        TradeReason reason = MerchantSession.check(player, request.containerId(), request.revision());
        if (!reason.ok()) return reason;
        MerchantMenu menu = (MerchantMenu) player.containerMenu;
        if (!menu.getCarried().isEmpty()) return TradeReason.ITEM_AT_MOUSE;
        Sales.apply(player, menu.trader); // a new day or an operator may have changed the prices since the client has seen them
        MerchantOffers own = menu.trader.getOffers();
        Map<Integer, Limit> limits = Limits.of(player, menu.trader, own);
        MerchantOffers offers = Limits.view(own, limits);
        for (TradeLine line : request.lines()) {
            boolean known = line.offer() >= 0 && line.offer() < offers.size();
            if (known && !line.matches(offers.get(line.offer()), player.registryAccess())) return TradeReason.OFFERS_CHANGED;
        }
        Inventory inventory = player.getInventory();
        for (TradeLine line : request.lines()) {
            boolean matching = line.offer() >= 0 && line.offer() < offers.size() && offers.get(line.offer()) instanceof WantedOffer;
            for (SlotUse use : line.slots()) {
                boolean known = use.slot() >= 0 && use.slot() < inventory.items.size();
                if (known && !use.matches(inventory.items.get(use.slot()), player.registryAccess())) return TradeReason.ITEMS_MOVED;
                // An own offer names its item, here nobody would see what goes away with it.
                if (known && matching && Boxes.isLocked(inventory.items.get(use.slot()))) return TradeReason.BOX_LOCKED;
            }
        }
        List<TradePlan.Found> found = new ArrayList<>();
        Demand demand = request.found().isEmpty() ? null : Sales.demand(menu.trader);
        for (SlotUse use : request.found()) {
            if (use.slot() < 0 || use.slot() >= inventory.items.size()) return TradeReason.INVALID_REQUEST;
            ItemStack stack = inventory.items.get(use.slot());
            if (!use.matches(stack, player.registryAccess())) return TradeReason.ITEMS_MOVED;
            Fraction value = FoundItems.value(Traders.idOf(menu.trader), stack, demand);
            if (value == null) return Mystery.isRefused(stack) ? TradeReason.LUCKY_ITEM : TradeReason.FOUND_NOT_BOUGHT;
            found.add(new TradePlan.Found(use, value));
        }
        if (!request.knowsWorth(found)) return TradeReason.OFFERS_CHANGED;

        Funds funds = MerchantFunds.of(player, menu.trader);
        TradePlan plan = TradePlan.create(Currency.current(), offers, locked(menu.trader, own), limits, funds == null ? null : funds.money(), inventory.items, Purses.wallet(player), request.lines(), found);
        if (!plan.reason().ok()) return plan.reason();
        if (!request.agreesTo(plan)) return TradeReason.FUNDS_CHANGED;

        // Found items are no offer: nothing is booked for them, neither side gets experience and no other mod adds anything.
        // The inventory is complete before the first booking: listeners of other mods may add items or change the offers.
        MerchantSession.of(player, menu).advance();
        plan.slots().writeTo(inventory);
        Purses.traded(player, plan.wallet());
        for (TradePlan.Booking booking : plan.bookings()) {
            Limits.count(player, menu.trader, TradeBooking.source(booking), booking.trades());
            if (booking.started() != null) Started.set(TradeBooking.source(booking), booking.started());
        }
        Sales.traded(player, menu.trader, plan.bookings().stream().filter(booking -> booking.trades().compareTo(Fraction.of(booking.unpaid())) > 0)
            .collect(Collectors.toMap(TradeBooking::source, booking -> (int) booking.trades().ceil(), Integer::sum, IdentityHashMap::new)));
        MerchantFunds.pay(player, menu.trader, plan.balance()); // before anything is booked: what other mods add comes out of what is left
        MerchantSession.of(player, menu).merchantChanged();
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
