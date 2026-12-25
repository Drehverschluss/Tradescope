package com.drehverschluss.tradescope.mixin.minecolonies;

import com.drehverschluss.tradescope.stall.StallBlock;
import com.minecolonies.api.entity.ai.workers.util.IBuilderUndestroyable;
import org.spongepowered.asm.mixin.Mixin;

/** Builders and miners of MineColonies break everything in their way, whatever its hardness. A stall belongs to somebody, so they leave it out like the huts. Only applied with MineColonies. */
@Mixin(StallBlock.class)
abstract class StallBlockMixin implements IBuilderUndestroyable {}
