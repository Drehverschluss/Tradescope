package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.trader.TraderFiles;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.trader.RollOrders;
import com.drehverschluss.tradescope.trader.Rolled;
import com.drehverschluss.tradescope.trader.TraderOffers;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractVillager.class)
abstract class AbstractVillagerMixin implements Rolled {
    @Shadow
    @Nullable
    protected MerchantOffers offers;

    /** Which version of the trader files the offers were last checked with. */
    @Unique
    private int tradescope$checked;
    /** Its level at that time. */
    @Unique
    private int tradescope$level;
    @Unique
    private long tradescope$rolled;

    /** Whoever asks for the offers gets them with the prices and limits of the present files. */
    @Inject(method = "getOffers", at = @At("HEAD"))
    private void tradescope$refresh(CallbackInfoReturnable<MerchantOffers> info) {
        AbstractVillager self = (AbstractVillager) (Object) this;
        if (self.level().isClientSide) return;
        int level = Traders.levelOf(self);
        if (offers == null) tradescope$checked = -1; // new ones are looked at again
        else if (tradescope$checked != TraderFiles.revision() || tradescope$level != level) {
            offers = TraderOffers.standing(self, offers);
            tradescope$level = level;
        }
        RollOrders.check(self, this, offers != null);
        if (offers != null) tradescope$checked = TraderOffers.refresh(self, offers, tradescope$checked);
    }

    /** Here, so it is also in every item other mods carry a villager in. Without an order nothing is written. */
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void tradescope$save(CompoundTag tag, CallbackInfo info) {
        if (tradescope$rolled > 0) tag.putLong(KEY, tradescope$rolled);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void tradescope$load(CompoundTag tag, CallbackInfo info) {
        tradescope$rolled = tag.getLong(KEY);
    }

    @Override
    public long tradescope$rolled() {
        return tradescope$rolled;
    }

    @Override
    public void tradescope$rolled(long number) {
        tradescope$rolled = number;
    }

    /** Merchants of other mods that are built like the ones of the game. Those of the game have their own mixins, and own traders ask themselves. */
    @WrapOperation(method = "getOffers", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/npc/AbstractVillager;updateTrades()V"))
    private void tradescope$useFiles(AbstractVillager self, Operation<Void> normal) {
        if (self instanceof Villager || self instanceof WanderingTrader || self instanceof Gambler) normal.call(self);
        else TraderOffers.roll(self, () -> normal.call(self));
    }
}
