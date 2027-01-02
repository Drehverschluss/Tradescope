package net.caffeinemc.mods.sodium.client.render.frapi.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;

/** Stand-in for the class of Sodium: where it is while it builds a chunk. */
public abstract class AbstractBlockRenderContext {
    protected BlockAndTintGetter level;
    protected BlockPos pos;
}
