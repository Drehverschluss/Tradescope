package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.trader.MapSearch;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Some mods do not ask the world but the generator behind it, like /locate does. */
@Mixin(ChunkGenerator.class)
abstract class StructureSearchMixin {
    @Inject(method = "findNearestMapStructure", at = @At("HEAD"), cancellable = true)
    private void tradescope$nothingWhileTryingOut(ServerLevel level, HolderSet<Structure> structures, BlockPos from, int radius, boolean unknownOnly, CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> callback) {
        if (MapSearch.isRefused()) callback.setReturnValue(null);
    }
}
