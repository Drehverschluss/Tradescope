package com.drehverschluss.tradescope.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * The game sends every area, every text and every picture to the graphics card alone, and that takes much longer than drawing them. Here many of them go together. It never looks
 * different: what lies on top of each other has to be drawn in the same order as before, so only things that do not touch each other may change places.
 * <p>
 * An instance collects the parts of a list whose rows all look alike: first all pictures, then all texts, then all areas. Items are drawn in between, one by one: other mods draw with them.
 */
final class Bundle {
    /** The game does not tell whether it is collecting already, and stops at the end of the inner one. */
    private static boolean collecting;

    private final List<Consumer<GuiGraphics>> pictures = new ArrayList<>();
    private final List<Runnable> texts = new ArrayList<>(), areas = new ArrayList<>();

    /** Only areas and texts, and always in the order they are drawn in here. A picture would come before all of them. */
    static void areas(GuiGraphics graphics, Runnable draw) {
        if (collecting) {
            draw.run();
            return;
        }
        collecting = true;
        try {
            graphics.drawManaged(draw);
        } finally {
            collecting = false;
        }
    }

    /** Only pictures, drawn with the graphics given to {@code draw}. Not within {@link #areas}. */
    static void pictures(GuiGraphics graphics, Consumer<GuiGraphics> draw) {
        Pictures together = new Pictures(graphics);
        draw.accept(together);
        together.finish();
    }

    void picture(Consumer<GuiGraphics> draw) {
        pictures.add(draw);
    }

    void text(Runnable draw) {
        texts.add(draw);
    }

    void text(GuiGraphics graphics, Font font, String text, int x, int y, int color, boolean shadow) {
        texts.add(() -> graphics.drawString(font, text, x, y, color, shadow));
    }

    void area(Runnable draw) {
        areas.add(draw);
    }

    /** The same pose as when everything was collected. */
    void draw(GuiGraphics graphics) {
        if (!pictures.isEmpty()) pictures(graphics, together -> pictures.forEach(picture -> picture.accept(together)));
        areas(graphics, () -> {
            texts.forEach(Runnable::run);
            areas.forEach(Runnable::run);
        });
    }

    /** The game still decides how a picture is stretched or put together, only its pieces are collected. */
    private static final class Pictures extends GuiGraphics {
        private static final ByteBufferBuilder MEMORY = new ByteBufferBuilder(16_384);
        @Nullable
        private BufferBuilder builder;
        @Nullable
        private ResourceLocation texture;

        Pictures(GuiGraphics graphics) {
            super(Minecraft.getInstance(), graphics.pose(), graphics.bufferSource());
        }

        @Override
        protected void innerBlit(ResourceLocation texture, int left, int right, int top, int bottom, int z, float minU, float maxU, float minV, float maxV) {
            if (builder == null || !texture.equals(this.texture)) {
                finish();
                this.texture = texture;
                builder = new BufferBuilder(MEMORY, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            }
            Matrix4f pose = pose().last().pose();
            builder.addVertex(pose, left, top, z).setUv(minU, minV);
            builder.addVertex(pose, left, bottom, z).setUv(minU, maxV);
            builder.addVertex(pose, right, bottom, z).setUv(maxU, maxV);
            builder.addVertex(pose, right, top, z).setUv(maxU, minV);
        }

        /** With a color of its own: not together with the others. */
        @Override
        protected void innerBlit(ResourceLocation texture, int left, int right, int top, int bottom, int z, float minU, float maxU, float minV, float maxV, float red, float green, float blue, float alpha) {
            finish();
            super.innerBlit(texture, left, right, top, bottom, z, minU, maxU, minV, maxV, red, green, blue, alpha);
        }

        void finish() {
            if (builder == null) return;
            MeshData mesh = builder.build();
            builder = null;
            if (mesh == null) return;
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            BufferUploader.drawWithShader(mesh);
        }
    }
}
