package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.limit.Settled;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.stall.Handed;
import com.drehverschluss.tradescope.stall.KeepsProfession;
import com.drehverschluss.tradescope.trader.TraderOffers;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
abstract class VillagerMixin implements KeepsProfession, Handed, Settled {
    @Unique
    private static final String tradescope$KEEPS = "tradescope_keeps_profession";
    @Unique
    private boolean tradescope$keepsProfession;
    @Unique
    private Mark tradescope$handed;
    @Unique
    private Home tradescope$home;

    /** Around the whole method and not at its start: Villager API cancels it there for the merchants it has offers for. */
    @WrapMethod(method = "updateTrades")
    private void tradescope$useFiles(Operation<Void> normal) {
        TraderOffers.roll((Villager) (Object) this, normal::call);
    }

    /** Here and not beside the other data: mods that carry villagers in an item (Easy Villagers) only take along what is written here. */
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void tradescope$saveVillager(CompoundTag tag, CallbackInfo info) {
        if (tradescope$keepsProfession) tag.putBoolean(tradescope$KEEPS, true);
        Mark.save(tradescope$handed, tag);
        Home.save(tradescope$home, tag);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void tradescope$loadVillager(CompoundTag tag, CallbackInfo info) {
        tradescope$keepsProfession = tag.getBoolean(tradescope$KEEPS);
        tradescope$handed = Mark.load(tag);
        tradescope$home = Home.load(tag);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void tradescope$lookAtVillage(CallbackInfo info) {
        if (tradescope$home != null) Villages.look((Villager) (Object) this);
    }

    @Override
    public Home tradescope$home() {
        return tradescope$home;
    }

    @Override
    public void tradescope$home(Home home) {
        tradescope$home = home;
    }

    @Override
    public boolean tradescope$keepsProfession() {
        return tradescope$keepsProfession;
    }

    @Override
    public void tradescope$keepsProfession(boolean keeps) {
        tradescope$keepsProfession = keeps;
    }

    @Override
    public Mark tradescope$handed() {
        return tradescope$handed;
    }

    @Override
    public void tradescope$handed(Mark mark) {
        tradescope$handed = mark;
    }
}
