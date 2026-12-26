package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.trader.MapSearch;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A treasure map searches here. In a world without structures the game does not go any further, so it is noticed at this point. */
@Mixin(ServerLevel.class)
abstract class MapSearchMixin {
    @Inject(method = "findNearestMapStructure", at = @At("HEAD"), cancellable = true)
    private void tradescope$nothingWhileTryingOut(TagKey<Structure> structures, BlockPos from, int radius, boolean unknownOnly, CallbackInfoReturnable<BlockPos> callback) {
        if (MapSearch.isRefused()) callback.setReturnValue(null);
    }
}
