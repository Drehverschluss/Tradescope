package com.drehverschluss.tradescope.mixin.iris;

import com.drehverschluss.tradescope.client.stall.StallLight;
import com.drehverschluss.tradescope.stall.Stalls;
import javax.annotation.Nullable;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.frapi.mesh.MutableQuadViewImpl;
import net.caffeinemc.mods.sodium.client.render.frapi.render.AbstractBlockRenderContext;
import net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder;
import net.irisshaders.iris.vertices.sodium.terrain.VertexEncoderInterface;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Iris tells the shader for every face how strong its block shines. At a stall that would be the pillar beside the lantern as well, and everything white in that block glowed. Here only the lamp
 * itself shines, every one as the real block it is, and everything else has the light from {@link StallLight}. Only applied with Iris, which needs Sodium, and only used while a shader pack is on.
 */
@Mixin(value = BlockRenderer.class, remap = false)
abstract class BlockRendererMixin extends AbstractBlockRenderContext implements StallLight.Chunks {
    /** Null: no stall, or no shader. */
    @Unique
    @Nullable
    private StallLight tradescope$light;
    @Shadow
    private ChunkBuildBuffers buffers;

    @Inject(method = "renderModel", at = @At("HEAD"), require = 0)
    private void tradescope$begin(BakedModel model, BlockState state, BlockPos pos, BlockPos origin, CallbackInfo info) {
        tradescope$light = state.is(Stalls.block) ? StallLight.ofPart(level, pos) : null;
    }

    @Inject(method = "processQuad", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderer;bufferQuad"), require = 0)
    private void tradescope$light(MutableQuadViewImpl quad, CallbackInfo info) {
        if (tradescope$light == null) return;
        BlockState lamp = StallLight.lamp(quad.colorIndex());
        if (lamp != null || quad.hasShade()) // all that glows by itself has no shade, see StallGeometry
            for (int i = 0; i < 4; i++) quad.lightmap(i, tradescope$light.at(quad.lightmap(i), pos, quad.x(i), quad.y(i), quad.z(i), lamp));
        int block = StallLight.id(lamp);
        byte shines = (byte) (lamp == null ? 0 : lamp.getLightEmission());
        // First away with what Iris has found out for this side of the block. The casts only fit to one of the versions of Iris, see ShaderBlocks
        if (StallLight.doBuffersListen()) {
            BlockSensitiveBufferBuilder shader = (BlockSensitiveBufferBuilder) buffers;
            shader.restoreBlock();
            shader.beginBlock(block, (byte) 0, shines, pos.getX(), pos.getY(), pos.getZ());
        } else {
            VertexEncoderInterface shader = (VertexEncoderInterface) this;
            shader.restoreBlock();
            shader.beginBlock(block, (byte) 0, shines, pos.getX(), pos.getY(), pos.getZ());
        }
    }
}
