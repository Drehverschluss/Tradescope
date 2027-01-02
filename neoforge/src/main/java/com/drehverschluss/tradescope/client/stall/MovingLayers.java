package com.drehverschluss.tradescope.client.stall;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.event.RegisterRenderBuffersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;

/**
 * Like the layers of the chunk, only for what moves at the stalls. Because they have buffers of their own, all stalls come into the same two and are drawn at once. With the layers of
 * the game itself every stall would be drawn for itself.
 */
public final class MovingLayers extends RenderType {
    static final RenderType[] ALL = {
        create("tradescope_moving_solid", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, SMALL_BUFFER_SIZE, true, false, CompositeState.builder().setLightmapState(LIGHTMAP).setShaderState(RENDERTYPE_SOLID_SHADER).setTextureState(BLOCK_SHEET_MIPPED).createCompositeState(true)),
        create("tradescope_moving_cutout", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, SMALL_BUFFER_SIZE, true, false, CompositeState.builder().setLightmapState(LIGHTMAP).setShaderState(RENDERTYPE_CUTOUT_SHADER).setTextureState(BLOCK_SHEET).createCompositeState(true))};
    public static final RenderType SOLID = ALL[0], CUTOUT = ALL[1];

    /** Drawn at once. Iris keeps everything in the buffers of the game until later, the shadows would come into the picture of the player then. */
    private static final MultiBufferSource.BufferSource OWN = MultiBufferSource.immediateWithBuffers(new Object2ObjectLinkedOpenHashMap<>(Map.of(SOLID, new ByteBufferBuilder(SMALL_BUFFER_SIZE), CUTOUT, new ByteBufferBuilder(SMALL_BUFFER_SIZE))), new ByteBufferBuilder(TRANSIENT_BUFFER_SIZE));

    private MovingLayers() {
        super("", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
    }

    public static void register(RegisterRenderBuffersEvent event) {
        for (RenderType layer : ALL) event.registerRenderBuffer(layer);
    }

    public static void drawAll(RenderLevelStageEvent event) {
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS && StallBuilding.size() > 0) asChunk(event);
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) StallBuilding.beforeStalls();
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) { // like the chests of the game
            StallBuilding.drawRest(event.getCamera().getPosition(), event.getFrustum(), partialTick, buffers);
            for (RenderType layer : ALL) buffers.endBatch(layer);
        }
    }

    /**
     * A stall that is just being rebuilt still belongs to the chunk, so it is drawn right after it. With shaders this also comes for the shadows, and there it is lit like
     * the chunk: block entities are brighter in many of them and have no shadow at all.
     */
    private static void asChunk(RenderLevelStageEvent event) {
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.set(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        StallBuilding.drawStill(event.getCamera().getPosition(), event.getModelViewMatrix(), OWN, MovingLayers::flush);
        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    /** Like a section of the chunk: its corners are counted from a block, and the shader hears where that is. */
    private static void flush(Vector3f place) {
        ShaderInstance[] shaders = {GameRenderer.getRendertypeSolidShader(), GameRenderer.getRendertypeCutoutShader()};
        for (ShaderInstance shader : shaders) if (shader != null && shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(place.x, place.y, place.z);
        for (RenderType layer : ALL) OWN.endBatch(layer); // in this order, like the chunk
        for (ShaderInstance shader : shaders) if (shader != null && shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0F, 0F, 0F);
    }
}
