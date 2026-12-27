package com.drehverschluss.tradescope.limit;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * A place where all merchants of a profession count as one. Its middle is where the first one stood somebody has traded with.
 *
 * @param since the {@link TradeDay} it began with, 0 if nobody has written it down
 */
public record Village(int id, ResourceKey<Level> dimension, BlockPos middle, int since) {
    /** How far away, up and down do not count: nobody gets another village by building higher. */
    double distance(BlockPos pos) {
        return Math.hypot(pos.getX() - middle.getX(), pos.getZ() - middle.getZ());
    }

    boolean covers(Level level, BlockPos pos, int radius) {
        return level.dimension() == dimension && distance(pos) <= radius;
    }
}
