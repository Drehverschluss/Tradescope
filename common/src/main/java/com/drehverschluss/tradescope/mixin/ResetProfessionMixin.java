package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.stall.KeepsProfession;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.ResetProfession;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The game takes the profession away in here. */
@Mixin(ResetProfession.class)
abstract class ResetProfessionMixin {
    @ModifyReturnValue(method = "create", at = @At("RETURN"))
    private static BehaviorControl<Villager> tradescope$keepProfession(BehaviorControl<Villager> reset) {
        return new KeepsProfession.Until(reset);
    }
}
