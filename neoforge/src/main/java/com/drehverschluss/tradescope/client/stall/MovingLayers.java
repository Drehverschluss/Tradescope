package com.drehverschluss.tradescope.client.stall;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.event.RegisterRenderBuffersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Like the layers of the chunk, only for what moves at the stalls. Because they have buffers of their own, all stalls come into the same two and are drawn at once. With the layers of
 * the game itself every stall would be drawn for itself.
 */
public final class MovingLayers extends RenderType {
    static final RenderType[] ALL = {
        create("tradescope_moving_solid", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, SMALL_BUFFER_SIZE, true, false, CompositeState.builder().setLightmapState(LIGHTMAP).setShaderState(RENDERTYPE_SOLID_SHADER).setTextureState(BLOCK_SHEET_MIPPED).createCompositeState(true)),
        create("tradescope_moving_cutout", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, SMALL_BUFFER_SIZE, true, false, CompositeState.builder().setLightmapState(LIGHTMAP).setShaderState(RENDERTYPE_CUTOUT_SHADER).setTextureState(BLOCK_SHEET).createCompositeState(true))};
    public static final RenderType SOLID = ALL[0], CUTOUT = ALL[1];

    private MovingLayers() {
        super("", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
    }

    public static void register(RegisterRenderBuffersEvent event) {
        for (RenderType layer : ALL) event.registerRenderBuffer(layer);
    }

    /** Right after all block entities, like the chests of the game. */
    public static void drawAll(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) for (RenderType layer : ALL) Minecraft.getInstance().renderBuffers().bufferSource().endBatch(layer);
    }
}
