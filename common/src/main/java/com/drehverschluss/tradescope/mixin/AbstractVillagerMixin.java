package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.trader.TraderOffers;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import javax.annotation.Nullable;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractVillager.class)
abstract class AbstractVillagerMixin {
    @Shadow
    @Nullable
    protected MerchantOffers offers;

    /** Which version of the trader files the offers were last checked with. */
    @Unique
    private int tradescope$checked;

    /** Whoever asks for the offers gets them with the prices and limits of the present files. */
    @Inject(method = "getOffers", at = @At("HEAD"))
    private void tradescope$refresh(CallbackInfoReturnable<MerchantOffers> info) {
        AbstractVillager self = (AbstractVillager) (Object) this;
        if (offers != null && !self.level().isClientSide) tradescope$checked = TraderOffers.refresh(self, offers, tradescope$checked);
    }

    /** Merchants of other mods that are built like the ones of the game. Those of the game have their own mixins. */
    @WrapOperation(method = "getOffers", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/npc/AbstractVillager;updateTrades()V"))
    private void tradescope$useFiles(AbstractVillager self, Operation<Void> normal) {
        if (self instanceof Villager || self instanceof WanderingTrader) normal.call(self);
        else TraderOffers.roll(self, () -> normal.call(self));
    }
}
