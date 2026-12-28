package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.limit.LimitedOffer;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.trade.TradePlan.Booking;
import com.drehverschluss.tradescope.trade.WantedOffer;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Books finished trades with the merchant: stock, experience, statistics, advancement and events. Each bundle goes through
 * the real vanilla result slot, so everything other mods attach there works as usual. No items move here, the inventory of
 * the player is already done.
 */
final class TradeBooking {
    private TradeBooking() {}

    /** The offer the merchant has, not the look at it a plan was made with. */
    static MerchantOffer source(Booking booking) {
        return booking.offer() instanceof WantedOffer wanted ? wanted.source() : booking.offer() instanceof LimitedOffer limited ? limited.source() : booking.offer();
    }

    /** Whatever limits these trades has counted them already. */
    static void book(ServerPlayer player, Merchant trader, List<Booking> bookings) {
        Limits.booking(() -> bookAll(player, trader, bookings));
    }

    private static void bookAll(ServerPlayer player, Merchant trader, List<Booking> bookings) {
        int failed = 0;
        Throwable first = null;
        for (Booking booking : bookings) {
            MerchantOffer offer = source(booking);
            for (int i = 0; i < booking.bundles(); i++) {
                if (i >= booking.bundles() - booking.unpaid()) { // nothing came back for it: no experience for anybody, and no other mod hears of it
                    offer.increaseUses();
                    Limits.booked(trader, offer);
                    continue;
                }
                int uses = offer.getUses();
                try {
                    Mystery.whileBuying(player, offer, () -> {
                        MerchantFunds.withExtra(player, trader, offer, () -> {
                            if (!(booking.offer() instanceof WantedOffer)) bookBundle(player, trader, booking, offer);
                            else bookWithoutSlot(player, trader, offer);
                        });
                        return true;
                    });
                } catch (Exception | LinkageError e) {
                    // A listener of another mod failed. The player has paid and has the goods, so the trade stands.
                    if (offer.getUses() == uses) offer.increaseUses();
                    if (failed++ == 0) first = e;
                }
                Limits.booked(trader, offer);
            }
        }
        if (failed > 0) {
            Constants.LOG.warn("Another mod failed while {} traded with {} ({} of the bundles affected), the trade was completed: {}",
                player.getScoreboardName(), trader, failed, first.toString());
            Constants.LOG.debug("First failure", first);
        }
    }

    private static void bookBundle(ServerPlayer player, Merchant trader, Booking booking, MerchantOffer offer) {
        PaymentContainer container = new PaymentContainer(trader);
        MerchantResultSlot slot = new MerchantResultSlot(player, trader, container, 2, 0, 0);
        int index = indexOf(trader.getOffers(), offer); // the bundle before may have sorted the list or added offers
        if (index >= 0) container.offer(index, payment(booking.paidA(), offer.getCostA()), payment(booking.paidB(), offer.getCostB()));
        if (index >= 0 && container.getActiveOffer() == offer && slot.hasItem()) {
            slot.onTake(player, slot.remove(slot.getItem().getCount()));
        } else { // the offer is gone or was blocked in the middle of the trade: book it without the slot
            bookWithoutSlot(player, trader, offer);
        }
    }

    /** Everything the slot does, for offers it would never accept: those for everything with certain properties have no stock in the eyes of the game. */
    private static void bookWithoutSlot(ServerPlayer player, Merchant trader, MerchantOffer offer) {
        ItemStack result = offer.assemble();
        result.onCraftedBy(player.level(), player, result.getCount());
        trader.notifyTrade(offer);
        player.awardStat(Stats.TRADED_WITH_VILLAGER);
    }

    private static int indexOf(MerchantOffers offers, MerchantOffer offer) {
        for (int i = 0; i < offers.size(); i++) if (offers.get(i) == offer) return i;
        return -1;
    }

    private static ItemStack payment(ItemStack paid, ItemStack cost) {
        return paid.isEmpty() ? cost.copy() : paid.copyWithCount(cost.getCount());
    }

    /** Calculates only once both payments are in. Otherwise the merchant would grumble about the half filled slots. */
    private static final class PaymentContainer extends MerchantContainer {
        private boolean complete;

        private PaymentContainer(Merchant trader) {
            super(trader);
        }

        private void offer(int index, ItemStack a, ItemStack b) {
            setItem(0, a);
            setItem(1, b);
            complete = true;
            setSelectionHint(index);
        }

        @Override
        public void updateSellItem() {
            if (complete) super.updateSellItem();
        }
    }
}
