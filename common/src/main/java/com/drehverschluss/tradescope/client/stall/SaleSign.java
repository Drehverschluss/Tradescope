package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientSales;
import com.drehverschluss.tradescope.client.ClientServices;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The small golden sign above the head of a merchant who has something on sale. It hangs where names hang, so it is gone as soon as there is a name. Drawn like the ground behind a
 * name, so shaders treat both the same, and nothing of it shines through a wall.
 */
public final class SaleSign {
    private static final int GOLD = 0xFFFFC428, EDGE = 0xFF3C2208;
    /** From top to bottom, the last two rows are the tip. */
    private static final String[] PICTURE = {
        "###########",
        "#.........#",
        "#.##...#..#",
        "#.##..#...#",
        "#....#....#",
        "#...#..##.#",
        "#..#...##.#",
        "#.........#",
        "###########",
        "    ###    ",
        "     #     "};
    /** Blocks per pixel, and what it needs in the world. */
    private static final float PIXEL = 0.045F;
    static final double SIZE = PICTURE.length * PIXEL;
    /** Up to 75 degrees away from the front of a stall. */
    private static final double SIDE = 0.26;

    /** Pixels from the middle of the lower edge, y upwards. None of them lie on each other, so nothing flickers. */
    private record Part(float left, float bottom, float right, float top, int color) {}

    private static final List<Part> PARTS = parts();
    /** Merchants with a name above them in this very picture. */
    private static final IntSet NAMED = new IntOpenHashSet();

    private SaleSign() {}

    private static List<Part> parts() {
        List<Part> parts = new ArrayList<>();
        int height = PICTURE.length;
        for (int row = 0; row < height; row++) for (int from = 0, to; from < PICTURE[row].length(); from = to) {
            char pixel = PICTURE[row].charAt(from);
            for (to = from; to < PICTURE[row].length() && PICTURE[row].charAt(to) == pixel; ) to++;
            if (pixel != ' ') parts.add(new Part(from - 5.5F, height - row - 1, to - 5.5F, height - row, pixel == '#' ? EDGE : GOLD));
        }
        return List.copyOf(parts);
    }

    /** The game draws the name of this entity right now. */
    public static void named(Entity entity) {
        NAMED.add(entity.getId());
    }

    /** Can anybody see such signs right now? Like names they are gone without the rest of the screen. */
    static double distance() {
        return Minecraft.renderNames() ? ClientServices.CLIENT.saleSignDistance() : 0;
    }

    /** The middle of its lower edge is where the pose is. @param size 1: as large as usual */
    static void draw(PoseStack pose, MultiBufferSource buffers, float size) {
        if (ShaderBlocks.mayBeShadow()) return;
        pose.pushPose();
        pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        pose.scale(PIXEL * size, PIXEL * size, PIXEL * size);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer buffer = buffers.getBuffer(RenderType.textBackground());
        for (Part part : PARTS) {
            corner(buffer, matrix, part.left, part.bottom, part.color);
            corner(buffer, matrix, part.right, part.bottom, part.color);
            corner(buffer, matrix, part.right, part.top, part.color);
            corner(buffer, matrix, part.left, part.top, part.color);
        }
        pose.popPose();
    }

    private static void corner(VertexConsumer buffer, Matrix4f matrix, float x, float y, int color) {
        buffer.addVertex(matrix, x, y, 0).setColor(color).setLight(LightTexture.FULL_BRIGHT);
    }

    /** All of them except those at stalls, right after the entities. */
    public static void drawAll(Vec3 eye, Frustum frustum, float partialTick, MultiBufferSource.BufferSource buffers) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        double distance = distance();
        if (level != null && minecraft.player != null && distance > 0 && (!ClientSales.merchants().isEmpty() || !ClientSales.blocks().isEmpty())) {
            for (int number : ClientSales.merchants()) {
                Entity merchant = level.getEntity(number);
                if (merchant == null || !merchant.isAlive() || NAMED.contains(number) || merchant.isInvisibleTo(minecraft.player) || merchant.isVehicle() || merchant == minecraft.getCameraEntity()) continue;
                Vec3 name = merchant.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, merchant.getViewYRot(partialTick));
                if (name != null) draw(merchant.getPosition(partialTick).add(name).add(0, 0.25, 0), eye, distance, frustum, buffers);
            }
            for (BlockPos block : ClientSales.blocks()) if (!level.getBlockState(block).isAir()) draw(Vec3.atBottomCenterOf(block).add(0, 1.1, 0), eye, distance, frustum, buffers);
            buffers.endBatch(RenderType.textBackground());
        }
        NAMED.clear();
    }

    private static void draw(Vec3 place, Vec3 eye, double distance, Frustum frustum, MultiBufferSource buffers) {
        if (!place.closerThan(eye, distance) || !frustum.isVisible(new AABB(place, place).inflate(SIZE / 2, 0, SIZE / 2).expandTowards(0, SIZE, 0))) return;
        PoseStack pose = new PoseStack();
        pose.translate(place.x - eye.x, place.y - eye.y, place.z - eye.z);
        draw(pose, buffers, 1);
    }

    /** Seen from the side or from behind a stall is only a wall. */
    static boolean isInFront(Vec3 eye, Vec3 merchant, float yaw) {
        double x = eye.x - merchant.x, z = eye.z - merchant.z;
        return x * -Mth.sin(yaw * Mth.DEG_TO_RAD) + z * Mth.cos(yaw * Mth.DEG_TO_RAD) > SIDE * Math.hypot(x, z);
    }
}
