package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.skin.motion.Motion;
import com.drehverschluss.tradescope.skin.motion.Places;
import com.drehverschluss.tradescope.stall.Shine;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Whole stalls in a window, drawn from their real models. A model goes to the graphics card once, when it is seen for the first time, so many of them cost next to nothing. Call
 * {@link #close} with the window.
 */
public final class StallPictures implements AutoCloseable {
    /** Degrees from which somebody looks down on it. */
    private static final float PITCH = 20;
    /** In pixels of the model: from corner to corner, and a low stall is not drawn larger than with the head of its owner. */
    private static final float ACROSS = Mth.sqrt(48 * 48 + 32 * 32) + 2, LOWEST = 44;
    private static final Set<String> REPORTED = new HashSet<>();

    private record Key(ResourceLocation form, int tier) {}

    /** @param buffer everything that stands still, @param rest what can move, as it stands without an animation, null if there is nothing, @param geometry after a reload of the resource packs there is another one */
    private record Mesh(VertexBuffer buffer, @Nullable VertexBuffer rest, StallGeometry geometry, Set<ResourceLocation> moving) {
        void close() {
            buffer.close();
            if (rest != null) rest.close();
        }
    }

    private static final int[] NO_LIGHTS = new int[StallSpace.PARTS];
    /** The large one: seconds until "sometimes" comes for the first time, and from one to the next. Longer ones have a second of rest after them. */
    private static final double FIRST = 2, AGAIN = 6;

    private final Map<Key, Mesh> meshes = new HashMap<>();
    /** Filled again in every frame with what moves. */
    @Nullable
    private VertexBuffer now;
    private final OwnerFigure owner = new OwnerFigure(Minecraft.getInstance().getEntityModels());

    /**
     * Stands at the bottom of this place, seen from the front. Without a model it is the market stall, like in the world.
     *
     * @param wanted     with the owner behind the counter
     * @param turned     degrees around itself
     * @param brightness 1 for the real colors
     * @param seconds    so long it has been moving, less than 0 if it stands still
     */
    public void draw(GuiGraphics graphics, StallData wanted, int x, int y, int width, int height, float turned, float brightness, double seconds) {
        boolean missing = StallGeometry.isMissing(wanted);
        if (missing) {
            ResourceLocation form = wanted.visible().form();
            if (REPORTED.add(form.toString())) Constants.LOG.warn("The pictures of the skin {} are missing or cannot be read, there is no assets/{}/tradescope/stalls/{}_{}.json and no assets/{}/tradescope/stall_skins/{}.json. Its stalls look like market stalls", form, form.getNamespace(), form.getPath(), wanted.tier(), form.getNamespace(), form.getPath());
        }
        StallData data = missing ? wanted.shownAs(StallData.MARKET) : wanted;
        Mesh mesh = mesh(data);
        if (mesh == null) return;
        MovingPictures.keepMoving(mesh.moving);
        double pitch = Math.toRadians(PITCH);
        float below = (float) (ACROSS / 2 * Math.sin(pitch)), size = Math.min(width / ACROSS, (float) (height / (Math.max(mesh.geometry.top(data), LOWEST) * Math.cos(pitch) + 2 * below)));
        graphics.flush();
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x + width / 2F, y + height - below * size, 150);
        pose.scale(size, -size, size);
        pose.mulPose(Axis.XP.rotationDegrees(PITCH));
        pose.mulPose(Axis.YP.rotationDegrees(180 + turned));
        // The model
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).setFilter(false, false);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.setShaderColor(brightness, brightness, brightness, 1);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        Matrix4f seen = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        VertexBuffer moving = mesh.rest == null || seconds < 0 || ClientServices.CLIENT.stallMotionDistance() == 0 ? mesh.rest : moving(mesh.geometry.moving(), data, seconds);
        for (VertexBuffer buffer : new VertexBuffer[] {mesh.buffer, moving}) {
            if (buffer == null) continue;
            buffer.bind();
            buffer.drawWithShader(seen, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
        }
        VertexBuffer.unbind();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        // Its owner
        StallForm.tier(Minecraft.getInstance().level.registryAccess(), data).keeper().ifPresent(place -> data.owner().ifPresent(profile -> {
            pose.translate(place.x, place.y, place.z);
            pose.scale(16, 16, 16);
            Lighting.setupForEntityInInventory();
            int gray = Mth.clamp((int) (brightness * 255), 0, 255);
            owner.draw(profile, pose, graphics.bufferSource(), LightTexture.FULL_BRIGHT, FastColor.ARGB32.color(255, gray, gray, gray));
            graphics.flush();
            Lighting.setupFor3DItems();
        }));
        pose.popPose();
    }

    /** What moves at this second. */
    @Nullable
    private VertexBuffer moving(MovingParts parts, StallData data, double seconds) {
        parts.pose().rest();
        for (Motion.Animation always : parts.motion.always()) parts.pose().add(always, seconds);
        List<Motion.Animation> now = new ArrayList<>();
        now.add(parts.motion.animation(Motion.SOMETIMES));
        for (Motion.Control control : parts.motion.controls().values()) now.add(control.rare());
        for (Motion.Animation rare : now) if (rare != null && seconds >= FIRST) {
            double since = (seconds - FIRST) % Math.max(AGAIN, rare.length() + 1);
            if (since < rare.length()) parts.pose().add(rare, since);
        }
        parts.pose().finish();
        MeshData built = faces(parts, data);
        if (built == null) return null;
        if (this.now == null) this.now = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        this.now.bind();
        this.now.upload(built);
        return this.now;
    }

    /** As the parts stand right now, in pixels. Null if there is nothing to see. */
    @Nullable
    private static MeshData faces(MovingParts parts, StallData data) {
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        parts.draw(builder, builder, Places.NOWHERE_ELSE, null, MovingParts.Shades.of(Minecraft.getInstance().level, Direction.NORTH), data.keeper() == StallData.Keeper.MERCHANT, Shine.of(data.light(), false), NO_LIGHTS);
        return builder.build();
    }

    private static VertexBuffer buffer(MeshData built) {
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(built);
        VertexBuffer.unbind();
        return buffer;
    }

    @Nullable
    private Mesh mesh(StallData data) {
        StallData visible = data.visible();
        Key key = new Key(visible.form(), visible.tier());
        StallGeometry geometry = StallGeometry.exactly(data);
        Mesh known = meshes.get(key);
        if (known != null && known.geometry == geometry) return known;
        if (known != null) known.close();
        meshes.remove(key);
        if (geometry == null) {
            if (REPORTED.add(key.toString())) Constants.LOG.warn("There is no model for the stall {} on level {}, assets/{}/tradescope/stalls/{}_{}.json", key.form, key.tier, key.form.getNamespace(), key.form.getPath(), key.tier);
            return null;
        }
        List<BakedQuad> all = new ArrayList<>();
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        List<List<BakedQuad>> parts = ClientServices.CLIENT.stallQuads(data, Direction.NORTH, false);
        for (int part = 0; part < parts.size(); part++) {
            BlockPos offset = StallSpace.offset(Direction.NORTH, part);
            for (BakedQuad quad : parts.get(part)) {
                add(builder, quad, offset);
                all.add(quad);
            }
        }
        var data_ = builder.build();
        if (data_ == null) return null; // a model without a single face
        VertexBuffer buffer = buffer(data_), rest = null;
        Set<ResourceLocation> moving = new HashSet<>(MovingPictures.of(all));
        if (geometry.moving() != null) {
            geometry.moving().pose().rest().finish();
            MeshData still = faces(geometry.moving(), data);
            if (still != null) rest = buffer(still);
            moving.addAll(geometry.moving().pictures());
        }
        Mesh mesh = new Mesh(buffer, rest, geometry, moving);
        meshes.put(key, mesh);
        return mesh;
    }

    /** In pixels around the middle of the stall, like the files count. Shaded like in the world. */
    private static void add(BufferBuilder builder, BakedQuad quad, BlockPos offset) {
        int[] vertices = quad.getVertices();
        float shade = Minecraft.getInstance().level.getShade(quad.getDirection(), quad.isShade());
        for (int vertex = 0; vertex < 4; vertex++) {
            int at = vertex * vertices.length / 4;
            builder.addVertex((Float.intBitsToFloat(vertices[at]) + offset.getX() - 0.5F) * 16, (Float.intBitsToFloat(vertices[at + 1]) + offset.getY()) * 16, (Float.intBitsToFloat(vertices[at + 2]) + offset.getZ() - 1) * 16)
                .setUv(Float.intBitsToFloat(vertices[at + 4]), Float.intBitsToFloat(vertices[at + 5])).setColor(shade, shade, shade, 1);
        }
    }

    @Override
    public void close() {
        for (Mesh mesh : meshes.values()) mesh.close();
        meshes.clear();
        if (now != null) now.close();
        now = null;
    }
}
