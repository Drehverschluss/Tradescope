package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Where somebody clicks who wants something from a stall: on whoever stands behind the counter. No client classes here. */
final class Aim {
    private Aim() {}

    /** At the middle of this block, or at the merchant if it is a part of a stall with one. */
    static BlockHitResult at(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        StallEntity stall = state.is(Stalls.block) ? Stalls.find(level, pos, state) : null;
        if (stall == null || !stall.isSomebodyThere()) return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos.immutable(), false);
        Vec3 feet = stall.tier().keeper().orElseThrow();
        for (double front : new double[] {5, 4, 3, 2, 0}) for (double height : new double[] {27, 24, 21, 18, 30, 15}) {
            Vec3 point = StallSpace.toWorld(stall.facing(), feet.x, feet.y + height, feet.z - front).add(Vec3.atLowerCornerOf(stall.getBlockPos()));
            BlockPos part = BlockPos.containing(point);
            if (stall.isMeantAt(point) && level.getBlockState(part).is(Stalls.block)) return new BlockHitResult(point, stall.facing(), part, false);
        }
        throw new IllegalStateException("nobody to click at the stall at " + pos);
    }
}
