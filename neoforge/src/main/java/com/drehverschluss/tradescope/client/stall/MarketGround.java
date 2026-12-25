package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientMarkets;
import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.market.Area;
import com.drehverschluss.tradescope.market.MarketRules;
import com.drehverschluss.tradescope.network.market.MarketView;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

/**
 * The areas of marketplaces on the ground: green for whoever holds a stall, golden for an operator who marks. Distances count from the camera and not from the player, so a camera
 * that flies around shows them as well. Nothing is seen through walls.
 */
final class MarketGround {
    static final int GREEN = 0x55FF6E, GOLD = 0xFFC038, WHITE = 0xF2F8FF, RED = 0xFF5040;
    /** Blocks, on the map: from high above everything below is near. From the first one on it fades away. */
    private static final double FADES = 24, FAR = 32;
    private static final int LOOK = 10;
    private static final float LIFT = 0.012F, EDGE = 0.07F, GLOW = 0.06F;
    /** How strong the glow above an edge is, from the bottom up. In steps: shaders give every surface a single color, a gradient turns into triangles there. */
    private static final float[] GLOWS = {0.42F, 0.33F, 0.24F, 0.16F, 0.09F, 0.04F};

    /** One block of ground. @param edges a bit for each side that is an edge of the area, by {@link Direction#get2DDataValue()} */
    private record Cell(int x, float y, int z, int edges, int color) {}

    /** @param y above the ground */
    private record Name(Component text, double x, double y, double z) {}

    private static final Direction[] SIDES = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
    private static List<Cell> cells = List.of();
    private static List<Name> names = List.of();
    private static int seen = -1, sinceLook;

    private MarketGround() {}

    /** The ground does not change often, so it is looked at twice a second. */
    static void tick(boolean holdsStall) {
        Minecraft minecraft = Minecraft.getInstance();
        MarketView view = ClientMarkets.view();
        boolean marks = view.marking().isPresent();
        if (minecraft.level == null || view.areas().isEmpty() && !marks || !marks && !(holdsStall && ClientServices.CLIENT.marketAreas())) {
            cells = List.of();
            names = List.of();
            seen = -1;
            return;
        }
        if (seen == ClientMarkets.version() && ++sinceLook < LOOK) return;
        seen = ClientMarkets.version();
        sinceLook = 0;
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
        List<Cell> found = new ArrayList<>();
        List<Name> above = new ArrayList<>();
        for (MarketView.Shown shown : view.areas()) {
            Area area = shown.area();
            if (!area.dimension().equals(minecraft.level.dimension()) || !marks && !shown.open() || area.distance(eye.x, eye.z) > FAR) continue;
            for (int x = Math.max(area.minX(), Mth.floor(eye.x - FAR)); x <= Math.min(area.maxX(), Mth.floor(eye.x + FAR)); x++)
                for (int z = Math.max(area.minZ(), Mth.floor(eye.z - FAR)); z <= Math.min(area.maxZ(), Mth.floor(eye.z + FAR)); z++) {
                    float y = ground(minecraft.level, area, x, z);
                    if (Float.isNaN(y)) continue;
                    int edges = 0;
                    for (Direction side : SIDES) if (!isIn(area, x + side.getStepX(), z + side.getStepZ())) edges |= 1 << side.get2DDataValue();
                    found.add(new Cell(x, y, z, edges, marks ? GOLD : GREEN));
                }
            if (!marks) continue;
            double middleX = (area.minX() + area.maxX() + 1) / 2.0, middleZ = (area.minZ() + area.maxZ() + 1) / 2.0;
            above.add(new Name(Component.literal(shown.market()), middleX, area.high() + (area.isPlot() && !MarketRules.isTaken(minecraft.level, area) ? 3 : 7.5), middleZ));
        }
        view.marking().flatMap(MarketView.Marking::corner).ifPresent(corner -> found.add(new Cell(corner.getX(), corner.getY() + 1, corner.getZ(), 15, WHITE)));
        cells = found;
        names = above;
    }

    private static boolean isIn(Area area, int x, int z) {
        return x >= area.minX() && x <= area.maxX() && z >= area.minZ() && z <= area.maxZ();
    }

    /** What somebody walks on in this column, as near as possible to the height that was marked. Stalls stand on it. */
    private static float ground(Level level, Area area, int x, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int away = 0; away <= Area.UNEVEN; away++) for (int end = 0; end < 2; end++)
            for (int y = end == 0 ? area.high() + away : area.low() - away, last = away > 0 ? y : area.low(); y >= last; y--) {
                pos.set(x, y, z);
                BlockState state = level.getBlockState(pos);
                VoxelShape shape = state.is(Stalls.block) ? net.minecraft.world.phys.shapes.Shapes.empty() : state.getCollisionShape(level, pos);
                if (shape.isEmpty()) continue;
                pos.move(Direction.UP);
                BlockState over = level.getBlockState(pos);
                VoxelShape carpet = over.is(Stalls.block) ? net.minecraft.world.phys.shapes.Shapes.empty() : over.getCollisionShape(level, pos);
                if (carpet.isEmpty()) return (float) (y + shape.max(Direction.Axis.Y));
                if (carpet.max(Direction.Axis.Y) <= 0.5) return (float) (y + 1 + carpet.max(Direction.Axis.Y));
            }
        return Float.NaN;
    }

    // ---------------------------------------------------------------- drawing

    /** @param pose moved by the camera already */
    static void draw(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 eye) {
        if (cells.isEmpty() && names.isEmpty()) return;
        Matrix4f place = pose.last().pose();
        VertexConsumer consumer = buffers.getBuffer(FLAT);
        for (Cell cell : cells) {
            double away = Math.hypot(cell.x + 0.5 - eye.x, cell.z + 0.5 - eye.z);
            float strength = (float) Mth.clamp((FAR - away) / (FAR - FADES), 0, 1);
            if (strength <= 0) continue;
            float x = cell.x, y = cell.y + LIFT, z = cell.z;
            flat(consumer, place, x, z, x + 1, z + 1, y, cell.color, 0.24F * strength);
            for (Direction side : SIDES) if ((cell.edges & 1 << side.get2DDataValue()) != 0) edge(consumer, place, cell, side, y, strength);
        }
        buffers.endBatch(FLAT);
        Font font = Minecraft.getInstance().font;
        for (Name name : names) {
            pose.pushPose();
            pose.translate(name.x, name.y, name.z);
            pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
            float size = 0.025F * (float) Mth.clamp(Math.sqrt(eye.distanceToSqr(name.x, name.y, name.z)) / 8, 1.6, 5);
            pose.scale(size, -size, -size);
            font.drawInBatch(name.text, -font.width(name.text) / 2F, 0, 0xFF000000 | GOLD, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0x60000000, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        buffers.endBatch();
    }

    /** A line on the ground and a glow that fades upwards. */
    private static void edge(VertexConsumer consumer, Matrix4f place, Cell cell, Direction side, float y, float strength) {
        float x = cell.x, z = cell.z, line = y + 0.006F;
        boolean alongX = side.getAxis() == Direction.Axis.Z;
        float at = switch (side) { case NORTH -> z; case SOUTH -> z + 1; case WEST -> x; default -> x + 1; };
        float inside = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? at - EDGE : at + EDGE;
        if (alongX) flat(consumer, place, x, Math.min(at, inside), x + 1, Math.max(at, inside), line, cell.color, 0.95F * strength);
        else flat(consumer, place, Math.min(at, inside), z, Math.max(at, inside), z + 1, line, cell.color, 0.95F * strength);
        float fromX = alongX ? x : at, toX = alongX ? x + 1 : at, fromZ = alongX ? at : z, toZ = alongX ? at : z + 1;
        for (int step = 0; step < GLOWS.length; step++) {
            float low = y + step * GLOW, high = low + GLOW, alpha = GLOWS[step] * strength;
            vertex(consumer, place, fromX, low, fromZ, cell.color, alpha);
            vertex(consumer, place, toX, low, toZ, cell.color, alpha);
            vertex(consumer, place, toX, high, toZ, cell.color, alpha);
            vertex(consumer, place, fromX, high, fromZ, cell.color, alpha);
        }
    }

    /** What stays free around a stall, without the stall itself. */
    static void way(PoseStack pose, MultiBufferSource.BufferSource buffers, Stalls.Spot spot, int free, int color) {
        MarketRules.Rectangle way = MarketRules.way(spot, free), stall = MarketRules.footprint(spot);
        VertexConsumer consumer = buffers.getBuffer(FLAT);
        Matrix4f place = pose.last().pose();
        float y = spot.main().getY() + 0.03F;
        for (int x = way.minX(); x <= way.maxX(); x++) for (int z = way.minZ(); z <= way.maxZ(); z++) {
            if (stall.contains(x, z)) continue;
            flat(consumer, place, x, z, x + 1, z + 1, y, color, 0.38F);
            for (Direction side : SIDES) {
                int besideX = x + side.getStepX(), besideZ = z + side.getStepZ();
                if (way.contains(besideX, besideZ) && !stall.contains(besideX, besideZ)) continue;
                float minX = side == Direction.EAST ? x + 1 - EDGE : x, maxX = side == Direction.WEST ? x + EDGE : x + 1, minZ = side == Direction.SOUTH ? z + 1 - EDGE : z, maxZ = side == Direction.NORTH ? z + EDGE : z + 1;
                flat(consumer, place, minX, minZ, maxX, maxZ, y + 0.006F, color, 0.95F);
            }
        }
        buffers.endBatch(FLAT);
    }

    private static void flat(VertexConsumer consumer, Matrix4f place, float minX, float minZ, float maxX, float maxZ, float y, int color, float alpha) {
        vertex(consumer, place, minX, y, minZ, color, alpha);
        vertex(consumer, place, minX, y, maxZ, color, alpha);
        vertex(consumer, place, maxX, y, maxZ, color, alpha);
        vertex(consumer, place, maxX, y, minZ, color, alpha);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f place, float x, float y, float z, int color, float alpha) {
        consumer.addVertex(place, x, y, z).setColor(color >> 16 & 255, color >> 8 & 255, color & 255, (int) (alpha * 255));
    }

    private static final RenderType FLAT = Layers.flat();

    private static final class Layers extends RenderType {
        /** Hidden by everything in front of it, and it hides nothing itself. */
        static RenderType flat() {
            return create("tradescope_market_ground", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 262_144, false, false, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).setLayeringState(VIEW_OFFSET_Z_LAYERING).createCompositeState(false));
        }

        private Layers() {
            super("", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        }
    }
}
