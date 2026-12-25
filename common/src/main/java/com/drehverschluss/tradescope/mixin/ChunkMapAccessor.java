package com.drehverschluss.tradescope.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface ChunkMapAccessor {
    /** Writes one chunk, without the usual wait of ten seconds since the last time. */
    @Invoker("save")
    boolean tradescope$save(ChunkAccess chunk);
}
