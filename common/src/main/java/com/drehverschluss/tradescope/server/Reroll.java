package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.mixin.AbstractVillagerAccessor;
import com.drehverschluss.tradescope.network.RerollRequest;
import com.drehverschluss.tradescope.network.TradeNetwork;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.Rerollable;
import com.drehverschluss.tradescope.trader.RollOrders;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/** Rolls new offers: for players only as long as nobody has traded with a villager, for the editor always. */
public final class Reroll {
    private Reroll() {}

    /** May the offers of this merchant be rolled again? */
    public static TradeReason check(Merchant trader) {
        if (!Services.CONFIG.rerollEnabled()) return TradeReason.REROLL_DISABLED;
        if (!(trader instanceof Villager villager)) return TradeReason.REROLL_NOT_VILLAGER;
        VillagerProfession profession = villager.getVillagerData().getProfession();
        if (profession == VillagerProfession.NONE || profession == VillagerProfession.NITWIT) return TradeReason.REROLL_NO_PROFESSION;
        List<? extends String> excluded = Services.CONFIG.rerollExcluded();
        if (excluded.contains(BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession).toString())
            || excluded.contains(BuiltInRegistries.ENTITY_TYPE.getKey(villager.getType()).toString())) return TradeReason.REROLL_EXCLUDED;
        if (villager.getVillagerXp() > 0) return TradeReason.REROLL_HAS_EXPERIENCE;
        if (Limits.hasTraded(villager)) return TradeReason.REROLL_OFFER_USED; // with limits no offer is ever used up
        // With offers that give no experience a villager stays at 0 forever, so a used offer counts as well.
        return villager.getOffers().stream().anyMatch(offer -> offer.getUses() > 0) ? TradeReason.REROLL_OFFER_USED : TradeReason.OK;
    }

    public static TradeReason execute(ServerPlayer player, RerollRequest request) {
        TradeReason reason = MerchantSession.check(player, request.containerId(), request.revision());
        if (!reason.ok()) return reason;
        MerchantMenu menu = (MerchantMenu) player.containerMenu;
        reason = check(menu.trader);
        if (!reason.ok()) return reason;

        Villager villager = (Villager) menu.trader;
        MerchantSession.of(player, menu).advance();
        villager.setOffers(null); // the next getOffers() rolls new ones
        villager.updateSpecialPrices(player);
        MerchantSession.of(player, menu).pricesCalculated(player, menu);
        TradeExecutor.refresh(player, menu);
        return TradeReason.OK;
    }

    /**
     * New offers for the editor, whoever has traded before. A villager gets those of every level it has reached, one level after the
     * other like it has learned them. Level and experience stay, stock and demand start again.
     */
    static void everything(ServerPlayer player, MerchantMenu menu) {
        MerchantSession session = MerchantSession.of(player, menu);
        session.advance();
        if (menu.trader instanceof Rerollable other) {
            other.tradescope$forgetOffers();
            menu.trader.getOffers();
        } else if (menu.trader instanceof AbstractVillager merchant) {
            roll(player, merchant);
        }
        session.pricesCalculated(player, menu);
        session.merchantChanged();
        TradeExecutor.refresh(player, menu);
    }

    private static void roll(ServerPlayer player, AbstractVillager merchant) {
        roll(merchant);
        if (merchant instanceof Villager villager) villager.updateSpecialPrices(player);
    }

    /** New offers, for a villager those of every level it has reached. Without the discounts of a player. */
    public static void roll(AbstractVillager merchant) {
        AbstractVillagerAccessor access = (AbstractVillagerAccessor) merchant;
        access.tradescope$offers(new MerchantOffers());
        if (merchant instanceof Villager villager) {
            VillagerData reached = villager.getVillagerData();
            for (int level = VillagerData.MIN_VILLAGER_LEVEL; level <= reached.getLevel(); level++) {
                villager.setVillagerData(reached.setLevel(level));
                access.tradescope$updateTrades();
            }
            villager.setVillagerData(reached);
        } else if (merchant instanceof Gambler gambler) {
            gambler.rollAgain();
        } else {
            access.tradescope$updateTrades();
        }
        RollOrders.isNew(merchant);
    }

    /** New offers only for what has changed in the file. If nobody can tell which ones that are, the merchant in front of the player gets all of them. */
    static void changed(ServerPlayer player, MerchantMenu menu) {
        if (RollOrders.renew(player, menu.trader)) shown(player, menu);
        else everything(player, menu);
    }

    /** Some offers of the merchant are others now while somebody trades with it: a request from before does not count any more, and the prices are worked out again. */
    public static void shown(ServerPlayer player, MerchantMenu menu) {
        MerchantSession session = MerchantSession.of(player, menu);
        session.advance();
        if (menu.trader instanceof Villager villager) {
            villager.getOffers().forEach(MerchantOffer::resetSpecialPriceDiff);
            villager.updateSpecialPrices(player);
        }
        session.pricesCalculated(player, menu);
        session.merchantChanged();
        OfferLocks.refresh(player, menu);
        TradeNetwork.sendUpdate(player);
    }
}
