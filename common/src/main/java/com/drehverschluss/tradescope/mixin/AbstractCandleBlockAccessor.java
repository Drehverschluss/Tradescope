package com.drehverschluss.tradescope.mixin;

import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Where the flames of a candle are, also for candles of other mods. */
@Mixin(AbstractCandleBlock.class)
public interface AbstractCandleBlockAccessor {
    @Invoker("getParticleOffsets")
    Iterable<Vec3> tradescope$getParticleOffsets(BlockState state);
}
