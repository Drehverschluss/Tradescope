package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.commands.CloneCommands;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * /clone ... move first copies everything and then takes away the old blocks. Only there a stall must not fall to the ground with its goods, or everything would exist
 * twice. The first call puts the barriers at the old place, all later ones are about the new one. Without "move" it makes a copy, and a copy never has goods in it.
 */
@Mixin(CloneCommands.class)
abstract class CloneCommandsMixin {
    @Unique
    private static final String CLONE = "clone(Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/server/commands/CloneCommands$DimensionAndPosition;Lnet/minecraft/server/commands/CloneCommands$DimensionAndPosition;Lnet/minecraft/server/commands/CloneCommands$DimensionAndPosition;Ljava/util/function/Predicate;Lnet/minecraft/server/commands/CloneCommands$Mode;)I";

    @WrapOperation(method = CLONE, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z", ordinal = 0))
    private static boolean tradescope$takeStallsAlong(ServerLevel level, BlockPos pos, BlockState state, int flags, Operation<Boolean> setBlock, @Local Deque<BlockPos> blocks) {
        return Stalls.whileMoving(blocks, () -> setBlock.call(level, pos, state, flags));
    }

    @WrapOperation(method = CLONE, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntity;saveCustomOnly(Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/nbt/CompoundTag;"))
    private static CompoundTag tradescope$copyStall(BlockEntity entity, HolderLookup.Provider registries, Operation<CompoundTag> save, @Local(argsOnly = true) CloneCommands.Mode mode) {
        return entity instanceof StallEntity stall ? stall.saveForClone(mode == CloneCommands.Mode.MOVE, registries) : save.call(entity, registries);
    }

    @WrapOperation(method = CLONE, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntity;loadCustomOnly(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/HolderLookup$Provider;)V"))
    private static void tradescope$placeStall(BlockEntity entity, CompoundTag tag, HolderLookup.Provider registries, Operation<Void> load) {
        if (entity instanceof StallEntity stall) stall.loadFromClone(tag, registries);
        else load.call(entity, tag, registries);
    }
}
