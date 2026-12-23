package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.network.RerollRequest;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;

/** Rolls new offers for a villager nobody has traded with yet. */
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
}
