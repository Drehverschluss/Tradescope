package com.drehverschluss.tradescope.mixin.compat;

import com.drehverschluss.tradescope.trader.Rerollable;
import com.drehverschluss.tradescope.trader.RollOrders;
import com.drehverschluss.tradescope.trader.Rolled;
import com.drehverschluss.tradescope.trader.TraderOffers;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Goblin Traders: its merchants are no villagers and have a method of their own for their offers. Without the mod nothing happens. */
@Pseudo
@Mixin(targets = "com.mrcrayfish.goblintraders.entity.AbstractGoblinEntity", remap = false)
abstract class GoblinEntityMixin implements Rerollable, Rolled {
    @Shadow
    private MerchantOffers offers;

    @Unique
    private int tradescope$checked;
    @Unique
    private long tradescope$rolled;

    @Override
    public void tradescope$forgetOffers() {
        offers = null;
    }

    @Dynamic
    @Inject(method = "getOffers", at = @At("HEAD"))
    private void tradescope$refresh(CallbackInfoReturnable<MerchantOffers> info) {
        if (((Entity) (Object) this).level().isClientSide) return;
        RollOrders.check((Merchant) this, this, offers != null);
        if (offers != null) tradescope$checked = TraderOffers.refresh((Merchant) this, offers, tradescope$checked);
    }

    @Dynamic
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void tradescope$save(CompoundTag tag, CallbackInfo info) {
        if (tradescope$rolled > 0) tag.putLong(KEY, tradescope$rolled);
    }

    @Dynamic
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

    @Dynamic
    @WrapOperation(method = "getOffers", at = @At(value = "INVOKE", target = "Lcom/mrcrayfish/goblintraders/entity/AbstractGoblinEntity;populateTradeData()V"))
    private void tradescope$useFiles(@Coerce Object self, Operation<Void> normal) {
        TraderOffers.roll((Merchant) self, () -> normal.call(self));
    }
}
