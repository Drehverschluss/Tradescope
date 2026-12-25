package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.stall.Stalls;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.server.commands.CloneCommands;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * /clone ... move first copies everything and then takes away the old blocks. Only there a stall must not fall to the ground with its goods, or everything would exist
 * twice. The first call puts the barriers at the old place, all later ones are about the new one.
 */
@Mixin(CloneCommands.class)
abstract class CloneCommandsMixin {
    @WrapOperation(method = "clone(Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/server/commands/CloneCommands$DimensionAndPosition;Lnet/minecraft/server/commands/CloneCommands$DimensionAndPosition;Lnet/minecraft/server/commands/CloneCommands$DimensionAndPosition;Ljava/util/function/Predicate;Lnet/minecraft/server/commands/CloneCommands$Mode;)I",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z", ordinal = 0))
    private static boolean tradescope$takeStallsAlong(ServerLevel level, BlockPos pos, BlockState state, int flags, Operation<Boolean> setBlock, @Local Deque<BlockPos> blocks) {
        return Stalls.whileMoving(blocks, () -> setBlock.call(level, pos, state, flags));
    }
}
