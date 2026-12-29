package com.drehverschluss.tradescope.mixin.client;

import com.drehverschluss.tradescope.stall.StallStatistics;
import net.minecraft.client.gui.screens.achievement.StatsScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.Stat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** With coins nobody has earned emeralds, so the line of the own shops has another name. */
@Mixin(StatsScreen.class)
abstract class StatsScreenMixin {
    @Inject(method = "getTranslationKey", at = @At("HEAD"), cancellable = true)
    private static void tradescope$name(Stat<ResourceLocation> stat, CallbackInfoReturnable<String> info) {
        if (StallStatistics.EMERALDS.equals(stat.getValue())) info.setReturnValue(StallStatistics.nameOf(stat.getValue()));
    }
}
