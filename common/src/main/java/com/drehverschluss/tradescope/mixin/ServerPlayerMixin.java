package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.network.TradeNetwork;
import com.drehverschluss.tradescope.stall.Handed;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trader.OfferLocks;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin implements Handed {
    @Unique
    private Mark tradescope$handed;

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void tradescope$save(CompoundTag tag, CallbackInfo info) {
        Mark.save(tradescope$handed, tag);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void tradescope$load(CompoundTag tag, CallbackInfo info) {
        tradescope$handed = Mark.load(tag);
    }

    /** After dying the player is another object. */
    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void tradescope$keep(ServerPlayer old, boolean everything, CallbackInfo info) {
        tradescope$handed = ((Handed) old).tradescope$handed();
    }

    @Override
    public Mark tradescope$handed() {
        return tradescope$handed;
    }

    @Override
    public void tradescope$handed(Mark mark) {
        tradescope$handed = mark;
    }

    /** The vanilla window gets locked offers as used up ones. A client with Tradescope gets the real ones and the reasons right behind. */
    @WrapMethod(method = "sendMerchantOffers")
    private void tradescope$showLocks(int containerId, MerchantOffers offers, int level, int xp, boolean showProgress, boolean canRestock, Operation<Void> send) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        Map<Integer, OfferInfo> infos = self.containerMenu instanceof MerchantMenu menu && menu.containerId == containerId ? OfferLocks.infos(self, menu.trader, offers) : Map.of();
        send.call(containerId, OfferInfo.forVanilla(offers, infos), level, xp, showProgress, canRestock);
        if (offers.stream().anyMatch(offer -> OfferMark.of(offer) != null)) TradeNetwork.sendUpdate(self); // also if the last lock is gone
    }
}
