package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.skin.rebuild.Construction;
import com.drehverschluss.tradescope.skin.rebuild.Construction.Kind;
import com.drehverschluss.tradescope.skin.rebuild.Construction.Thing;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Everything of a stall that is part of the chunk, thing by thing, so it can be drawn while it is built: the same faces, as bright and as lit as the chunk shows them. Made once
 * for a rebuild, on any thread.
 */
final class StallShape {
    /** What happens to the things in one part of the stall. */
    static final byte PLAN = 0, WHOLE = 1, NOT = 2;
    /** The six directions and faces that are not shaded. */
    private static final int SHADES = 7, EDGES = 7;
    /** Sodium shades a face that is turned by where it really looks, the game by the nearest direction. */
    private static final boolean BY_LOOK = Services.PLATFORM.isModLoaded("sodium");
    /** All cubes of the file, then the lamps, then the groups that move. Only what is there has faces. */
    final List<Thing> things;
    /** Where the groups begin. */
    final int firstGroup;
    private final Direction facing;
    private final int count;
    /** For every face: its thing, its part, how it is shaded, the part and edge its light comes from, the light it has by itself. */
    private final int[] thing, part, shade, place, shines;
    private final boolean[] cutout;
    /** The real blocks among the things that shine, null for everything else. */
    private final BlockState[] blocks;
    /** Corners in blocks from the corner of the main part, pictures on the atlas, where it looks. */
    private final float[] at, uv, normal;
    /** Where it really looks, exactly: what looks away from the eye is left out. */
    private final float[] front;
    /** Of every thing, in blocks. */
    private final float[] middles;
    private final Set<ResourceLocation> moving;
    private final int[] places, lights = new int[StallSpace.PARTS * EDGES];
    /** Of every corner, null without shaders. */
    @Nullable
    private int[] soft;

    private record Found(int thing, int part, boolean cutout, BakedQuad quad) {}

    /** @param lamps those that hang in this model */
    StallShape(StallGeometry geometry, StallEntity.Look look, List<StallForm.Lamp> lamps, Direction facing) {
        this.facing = facing;
        List<Found> found = new ArrayList<>();
        List<Thing> all = new ArrayList<>(geometry.things());
        for (StallGeometry.Piece piece : geometry.pieces(look, facing)) for (BakedQuad quad : piece.quads()) found.add(new Found(piece.number(), piece.part(), piece.cutout(), quad));
        List<Vector3f> centers = new ArrayList<>();
        List<BlockState> real = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) centers.add(StallSpace.toWorld(facing, geometry.middle(i).x, geometry.middle(i).y, geometry.middle(i).z).toVector3f());
        for (StallForm.Lamp lamp : lamps) {
            List<BakedQuad> quads = ClientServices.CLIENT.lampQuads(lamp, look.burns(lamp), facing);
            BlockPos offset = StallSpace.offset(facing, lamp.part());
            Vector3f low = new Vector3f(1e9F), high = new Vector3f(-1e9F);
            for (BakedQuad quad : quads) for (int vertex = 0; vertex < 4; vertex++) {
                Vector3f corner = corner(quad, vertex).add(offset.getX(), offset.getY(), offset.getZ());
                low.min(corner);
                high.max(corner);
            }
            if (quads.isEmpty()) continue;
            // In the layer of the chunk: for colored light a shader knows only one lamp a block, the one that was drawn last. Candles are solid and come before lanterns
            boolean clear = ItemBlockRenderTypes.getChunkRenderType(lamp.block()) != RenderType.solid();
            for (BakedQuad quad : quads) found.add(new Found(all.size(), lamp.part(), clear, quad));
            centers.add(low.add(high).mul(0.5F));
            real.add(look.burns(lamp) ? lamp.shown(true) : null);
            all.add(new Thing(lamp.block().hashCode() * 31L + lamp.at().hashCode(), centers.getLast().y * 16, Kind.THING));
        }
        firstGroup = all.size();
        if (geometry.moving() != null) for (double height : geometry.moving().heights()) all.add(new Thing(0, (float) height, Kind.GROUP));
        things = List.copyOf(all);
        blocks = new BlockState[all.size()];
        for (int i = 0; i < real.size(); i++) blocks[firstGroup - real.size() + i] = real.get(i);
        middles = new float[centers.size() * 3];
        for (int i = 0; i < centers.size(); i++) for (int axis = 0; axis < 3; axis++) middles[i * 3 + axis] = centers.get(i).get(axis);
        count = found.size();
        thing = new int[count];
        part = new int[count];
        shade = new int[count];
        place = new int[count];
        shines = new int[count];
        cutout = new boolean[count];
        at = new float[count * 12];
        uv = new float[count * 8];
        normal = new float[count * 3];
        front = new float[count * 3];
        for (int i = 0; i < count; i++) add(i, found.get(i));
        places = Arrays.stream(place).distinct().toArray();
        moving = MovingPictures.ofSprites(found.stream().map(one -> one.quad.getSprite()));
    }

    private static Vector3f corner(BakedQuad quad, int vertex) {
        int[] all = quad.getVertices();
        return new Vector3f(Float.intBitsToFloat(all[vertex * 8]), Float.intBitsToFloat(all[vertex * 8 + 1]), Float.intBitsToFloat(all[vertex * 8 + 2]));
    }

    private void add(int i, Found found) {
        BakedQuad quad = found.quad;
        BlockPos offset = StallSpace.offset(facing, found.part);
        thing[i] = found.thing;
        part[i] = found.part;
        cutout[i] = found.cutout;
        shade[i] = quad.isShade() ? quad.getDirection().get3DDataValue() : SHADES - 1;
        int[] all = quad.getVertices();
        shines[i] = all[6];
        int packed = all[7];
        Vector3f looks = (packed & 0xFFFFFF) == 0 ? quad.getDirection().step() : new Vector3f((byte) packed / 127F, (byte) (packed >> 8) / 127F, (byte) (packed >> 16) / 127F);
        for (int axis = 0; axis < 3; axis++) normal[i * 3 + axis] = looks.get(axis);
        int across = quad.getDirection().getAxis().ordinal();
        float low = 1e9F, high = -1e9F;
        for (int vertex = 0; vertex < 4; vertex++) {
            Vector3f corner = corner(quad, vertex);
            low = Math.min(low, corner.get(across));
            high = Math.max(high, corner.get(across));
            at[i * 12 + vertex * 3] = corner.x + offset.getX();
            at[i * 12 + vertex * 3 + 1] = corner.y + offset.getY();
            at[i * 12 + vertex * 3 + 2] = corner.z + offset.getZ();
            uv[i * 8 + vertex * 2] = Float.intBitsToFloat(all[vertex * 8 + 4]);
            uv[i * 8 + vertex * 2 + 1] = Float.intBitsToFloat(all[vertex * 8 + 5]);
        }
        Vector3f exact = corner(quad, 1).sub(corner(quad, 0)).cross(corner(quad, 2).sub(corner(quad, 0)));
        for (int axis = 0; axis < 3; axis++) front[i * 3 + axis] = exact.get(axis);
        // Like the game does it for blocks: a face that lies on the edge of its block gets the light from the other side of the edge
        boolean edge = low == high && (quad.getDirection().getAxisDirection() == Direction.AxisDirection.POSITIVE ? high > 0.9999F : low < 1.0E-4F);
        place[i] = found.part * EDGES + (edge ? 1 + quad.getDirection().get3DDataValue() : 0);
    }

    /** Once a tick is enough. */
    void lookUpLight(Level level, BlockPos main) {
        for (int one : places) {
            BlockPos pos = main.offset(StallSpace.offset(facing, one / EDGES));
            BlockState state = level.getBlockState(pos);
            lights[one] = LevelRenderer.getLightColor(level, state, one % EDGES == 0 ? pos : pos.relative(Direction.from3DDataValue(one % EDGES - 1)));
        }
        StallLight mix = StallLight.ofStall(level, main);
        if (mix == null) soft = null;
        else if (soft == null) soft = new int[count * 4];
        if (mix != null) for (int i = 0; i < count; i++) {
            BlockPos offset = StallSpace.offset(facing, part[i]), pos = main.offset(offset);
            for (int vertex = 0; vertex < 4; vertex++) {
                int from = i * 12 + vertex * 3;
                soft[i * 4 + vertex] = mix.at(lights[place[i]], pos, at[from] - offset.getX(), at[from + 1] - offset.getY(), at[from + 2] - offset.getZ(), blocks[thing[i]]);
            }
        }
    }

    /**
     * @param corner of the main part, seen from the origin of the picture, @param eye the same for the eye, null: nobody misses what looks away from it, but a light does
     * @param scale  of everything, @param modes for every part {@link #PLAN}, {@link #WHOLE} or {@link #NOT}
     * @param figure how much higher the figure of the model stands, in pixels
     */
    void draw(VertexConsumer solid, VertexConsumer clear, BlockPos main, BlockPos corner, @Nullable Vec3 eye, float scale, Level level, Construction plan, boolean isNew, double time, byte[] modes, double figure) {
        MovingPictures.keepMoving(moving);
        int[] colors = new int[SHADES];
        for (int i = 0; i < SHADES; i++) colors[i] = gray(i == SHADES - 1 ? level.getShade(Direction.UP, false) : level.getShade(Direction.from3DDataValue(i), true));
        boolean shaders = ShaderBlocks.isLightOurs(), apart = ShaderBlocks.isShadeApart();
        MovingParts.Shades looks = shaders ? MovingParts.Shades.ofGame((ClientLevel) level) : MovingParts.Shades.of(level, Direction.NORTH);
        int right = corner.getX(), up = corner.getY(), back = corner.getZ(), last = -1, lastPart = -1;
        boolean lastGlows = false;
        float eyeX = eye == null ? 0 : (float) eye.x, eyeY = eye == null ? 0 : (float) eye.y, eyeZ = eye == null ? 0 : (float) eye.z;
        boolean named = ShaderBlocks.areUsed();
        float size = 0, lift = 0, x = 0, y = 0, z = 0;
        for (int i = 0; i < count; i++) {
            int number = thing[i];
            boolean glows = shines[i] != 0;
            if (named && (number != last || part[i] != lastPart || glows != lastGlows)) {
                lastPart = part[i];
                lastGlows = glows;
                BlockPos in = StallSpace.offset(facing, lastPart);
                int block = blocks[number] != null ? ShaderBlocks.of(blocks[number], level) : glows || soft == null && level.getBlockState(main.offset(in)).getLightEmission() > 0 ? ShaderBlocks.SHINING : ShaderBlocks.PLAIN;
                for (VertexConsumer buffer : List.of(solid, clear)) ShaderBlocks.begin(buffer, block, right + in.getX(), up + in.getY(), back + in.getZ());
            }
            if (number != last) {
                last = number;
                byte mode = modes[part[i]];
                size = mode == NOT ? 0 : mode == WHOLE ? 1 : (float) plan.size(isNew, number, time);
                lift = mode != PLAN ? 0 : (float) (plan.lift(isNew, number, time) + (things.get(number).kind() == Kind.FIGURE ? figure : 0)) / 16;
                x = middles[number * 3] * (1 - size) + right;
                y = middles[number * 3 + 1] * (1 - size) + lift + up;
                z = middles[number * 3 + 2] * (1 - size) + back;
            }
            if (size <= 0) continue;
            if (eye != null && front[i * 3] * (at[i * 12] * size + x - eyeX) + front[i * 3 + 1] * (at[i * 12 + 1] * size + y - eyeY) + front[i * 3 + 2] * (at[i * 12 + 2] * size + z - eyeZ) > 0) continue;
            VertexConsumer consumer = cutout[i] ? clear : solid;
            int light = brighter(lights[place[i]], shines[i]), color = colors[shade[i]];
            // With shaders Iris turns these shades off, but not for faces within their block
            if (BY_LOOK && shade[i] < SHADES - 1 && !(shaders && place[i] % EDGES != 0)) color = gray(looks.of(normal[i * 3], normal[i * 3 + 1], normal[i * 3 + 2]));
            if (apart) color = color << 24 | 0xFFFFFF;
            for (int vertex = 0; vertex < 4; vertex++) {
                int from = i * 12 + vertex * 3;
                consumer.addVertex((at[from] * size + x) * scale, (at[from + 1] * size + y) * scale, (at[from + 2] * size + z) * scale,
                    color, uv[i * 8 + vertex * 2], uv[i * 8 + vertex * 2 + 1], OverlayTexture.NO_OVERLAY, soft == null ? light : brighter(soft[i * 4 + vertex], shines[i]), normal[i * 3], normal[i * 3 + 1], normal[i * 3 + 2]);
            }
        }
    }

    private static int gray(float shade) {
        int gray = (int) (shade * 255);
        return FastColor.ARGB32.color(255, gray, gray, gray);
    }

    /** Each kind of light for itself. */
    private static int brighter(int one, int other) {
        return Math.max(one & 0xFFFF, other & 0xFFFF) | Math.max(one >>> 16, other >>> 16) << 16;
    }
}
