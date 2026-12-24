package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.network.TradeNetwork;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    /** The vanilla window gets locked offers as used up ones. A client with Tradescope gets the real ones and the reasons right behind. */
    @WrapMethod(method = "sendMerchantOffers")
    private void tradescope$showLocks(int containerId, MerchantOffers offers, int level, int xp, boolean showProgress, boolean canRestock, Operation<Void> send) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        Map<Integer, OfferInfo> infos = self.containerMenu instanceof MerchantMenu menu && menu.containerId == containerId ? OfferLocks.infos(self, menu.trader, offers) : Map.of();
        send.call(containerId, OfferInfo.forVanilla(offers, infos), level, xp, showProgress, canRestock);
        if (offers.stream().anyMatch(offer -> OfferMark.of(offer) != null)) TradeNetwork.sendUpdate(self); // also if the last lock is gone
    }
}
