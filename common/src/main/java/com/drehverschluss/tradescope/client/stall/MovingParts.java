package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.motion.Motion;
import com.drehverschluss.tradescope.skin.motion.Motion.Animation;
import com.drehverschluss.tradescope.skin.motion.MotionClock;
import com.drehverschluss.tradescope.skin.motion.Places;
import com.drehverschluss.tradescope.skin.motion.Pose;
import com.drehverschluss.tradescope.stall.Shine;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The parts of a stall that move: never part of the chunk, always drawn by themselves, so nothing ever changes from one to the other. Shaded like the chunk, but by the way every
 * face looks right now and without steps, so a wing is as bright as the dragon beside it and changes smoothly.
 */
public final class MovingParts {
    /** @param at corners, @param uv on the atlas, @param darkUv the same while it does not shine, @param side where it looks, all as long as its group stands at rest, in pixels. @param place where its light comes from, see {@link #places} */
    private record Face(int part, float[] at, float[] uv, float[] darkUv, float[] side, TextureAtlasSprite sprite, TextureAtlasSprite dark, boolean cutout, boolean figure, boolean glow, boolean night, boolean flame, int place) {
        boolean shines(Shine shine) {
            return glow && shine.lights(night);
        }
    }

    /** How bright faces are that look along an axis of the stall, as the world says. {@code still}: those that shine. */
    public record Shades(float x, float up, float down, float z, float still) {
        public static Shades of(BlockAndTintGetter level, Direction facing) {
            boolean across = facing.getAxis() == Direction.Axis.Z;
            return new Shades(level.getShade(across ? Direction.EAST : Direction.SOUTH, true), level.getShade(Direction.UP, true), level.getShade(Direction.DOWN, true), level.getShade(across ? Direction.SOUTH : Direction.EAST, true), level.getShade(Direction.UP, false));
        }

        /** Those of the game, also while Iris says there are none. */
        static Shades ofGame(ClientLevel level) {
            boolean dim = level.effects().constantAmbientLight();
            return new Shades(0.6F, dim ? 0.9F : 1, dim ? 0.9F : 0.5F, 0.8F, 1);
        }

        /** Like the loader does it for faces that look along no axis. */
        float of(float x, float y, float z) {
            return Math.min(x * x * this.x + y * y * (up * (1 + y) + down * (1 - y)) / 2 + z * z * this.z, 1);
        }
    }

    private static final FaceBakery BAKERY = new FaceBakery();
    /** At most so many moments are looked at to find out how far everything reaches. */
    private static final int MOMENTS = 4000;
    public final Motion motion;
    /** Parts of the stall in which something moves, for the light. */
    public final int[] places;
    private final List<Face> faces = new ArrayList<>();
    private final Set<ResourceLocation> moving;
    private final Pose pose;
    private MotionClock.Pause pause = MotionClock.Pause.USUAL;
    /** Lowest and highest corner during all animations. */
    private final double[] low = {1e9, 1e9, 1e9}, high = {-1e9, -1e9, -1e9};
    /** The same for every place of the stall, seen from above. */
    final Skyline skyline = new Skyline();
    private double top, topWithFigure, restTop, restTopWithFigure;
    /** For every part the number of the outermost group it lies in, and the middle of these groups at rest in pixels. */
    private final int[] groups;
    private final double[][] middles;
    // Used again for every face. Only on the thread that draws.
    private final double[] whole = new double[Places.SIZE], outer = new double[Places.SIZE], grown = new double[Places.SIZE], normals = new double[9], eyes = new double[3];
    /** Blocks the eye may be away from where it is said to be: it swings while somebody walks. */
    private static final double EYE = 0.25;

    /** While a stall is built its outermost groups grow and shrink as a whole. @param size 1 as in the model, 0 not there, @param lift in pixels */
    public record Growth(double[] size, double[] lift) {}

    /** Throws if something is wrong with the groups or faces. If only the animations are wrong, everything stands still and the log says why. */
    MovingParts(ResourceLocation name, JsonObject json, Map<String, TextureAtlasSprite> textures, Map<String, TextureAtlasSprite> dark) {
        Motion parts = Motion.parts(GsonHelper.getAsJsonArray(json, "moving"));
        try {
            parts = parts.with(GsonHelper.getAsJsonArray(json, "animations", new JsonArray()));
        } catch (RuntimeException e) { // whatever is wrong in there: the stall is more important
            Constants.LOG.error("The shop {} stands still, its animations are left out: {}", name, e.getMessage() == null ? e.toString() : e.getMessage());
        }
        motion = parts;
        pose = new Pose(motion).rest().finish();
        List<Integer> found = new ArrayList<>();
        for (int part = 0; part < motion.parts.size(); part++) for (JsonElement element : motion.parts.get(part).elements()) read(part, GsonHelper.convertToJsonObject(element, "element"), textures, dark, found);
        places = found.stream().mapToInt(place -> place).toArray();
        moving = MovingPictures.ofSprites(faces.stream().map(Face::sprite));
        groups = new int[motion.parts.size()];
        int count = 0;
        for (int part = 0; part < groups.length; part++) groups[part] = motion.parts.get(part).outer() < 0 ? count++ : groups[motion.parts.get(part).outer()];
        middles = new double[count][4];
        for (Face face : faces) for (int vertex = 0; vertex < 4; vertex++) {
            double[] at = pose.of(face.part, face.at[vertex * 3], face.at[vertex * 3 + 1], face.at[vertex * 3 + 2]), middle = middles[groups[face.part]];
            for (int axis = 0; axis < 3; axis++) middle[axis] += at[axis];
            middle[3]++;
        }
        for (double[] middle : middles) for (int axis = 0; axis < 3; axis++) middle[axis] /= Math.max(1, middle[3]);
        measure();
    }

    private void read(int part, JsonObject json, Map<String, TextureAtlasSprite> textures, Map<String, TextureAtlasSprite> darkTextures, List<Integer> found) {
        Vector3f from = StallGeometry.vector(json, "from"), to = StallGeometry.vector(json, "to");
        double[] turn = Places.NOWHERE_ELSE;
        if (json.has("rotation")) {
            Vector3f origin = StallGeometry.vector(GsonHelper.getAsJsonObject(json, "rotation"), "origin"), angles = StallGeometry.vector(GsonHelper.getAsJsonObject(json, "rotation"), "angles");
            turn = Places.turned(Places.NOWHERE_ELSE, new double[] {origin.x, origin.y, origin.z}, new double[] {angles.x, angles.y, angles.z});
        }
        double[] middle = Places.of(turn, 0, (from.x + to.x) / 2, (from.y + to.y) / 2, (from.z + to.z) / 2);
        middle = pose.of(part, middle[0], middle[1], middle[2]);
        int place = StallSpace.partAt(middle[0], middle[1], middle[2]);
        if (!found.contains(place)) found.add(place);
        for (Map.Entry<String, JsonElement> entry : GsonHelper.getAsJsonObject(json, "faces").entrySet()) {
            Direction side = Direction.byName(entry.getKey());
            JsonObject shown = entry.getValue().getAsJsonObject();
            TextureAtlasSprite sprite = textures.get(GsonHelper.getAsString(shown, "texture")), dark = darkTextures.get(GsonHelper.getAsString(shown, "texture"));
            if (side == null || sprite == null) throw new JsonSyntaxException("unknown side or texture: " + entry);
            // The game itself lays the picture on the face, as for all other parts
            BakedQuad quad = BAKERY.bakeQuad(StallGeometry.centered(from), StallGeometry.centered(to), new BlockElementFace(null, -1, "", StallGeometry.uv(shown)), sprite, side, BlockModelRotation.X0_Y0, null, true);
            float[] at = new float[12], uv = new float[8], darkUv = uv;
            for (int vertex = 0; vertex < 4; vertex++) {
                int i = vertex * 8;
                double[] point = Places.of(turn, 0, Float.intBitsToFloat(quad.getVertices()[i]) * 16 - 8, Float.intBitsToFloat(quad.getVertices()[i + 1]) * 16, Float.intBitsToFloat(quad.getVertices()[i + 2]) * 16 - 8);
                for (int axis = 0; axis < 3; axis++) at[vertex * 3 + axis] = (float) point[axis];
                uv[vertex * 2] = Float.intBitsToFloat(quad.getVertices()[i + 4]);
                uv[vertex * 2 + 1] = Float.intBitsToFloat(quad.getVertices()[i + 5]);
            }
            if (dark != sprite) {
                darkUv = new float[8];
                for (int i = 0; i < 8; i++) darkUv[i] = i % 2 == 0 ? dark.getU(sprite.getUOffset(uv[i])) : dark.getV(sprite.getVOffset(uv[i]));
            }
            float[] looks = new float[3];
            for (int row = 0; row < 3; row++) looks[row] = (float) (turn[row * 4] * side.getStepX() + turn[row * 4 + 1] * side.getStepY() + turn[row * 4 + 2] * side.getStepZ());
            faces.add(new Face(part, at, uv, darkUv, looks, sprite, dark, GsonHelper.getAsBoolean(json, "cutout", false), GsonHelper.getAsBoolean(json, "figure", false), GsonHelper.getAsBoolean(json, "glow", false), GsonHelper.getAsBoolean(json, "night", false), GsonHelper.getAsBoolean(json, "flame", false), found.indexOf(place)));
        }
    }

    // ---------------------------------------------------------------- how far everything reaches

    /** Everything else may come at every moment of what runs all the time, so both are looked at together. */
    private void measure() {
        reach(true);
        measure(motion.animation(Motion.SOMETIMES), motion.always());
        for (Motion.Control control : motion.controls().values()) for (Animation one : new Animation[] {control.on(), control.off(), control.rare()}) if (one != null) measure(one, control.run() == null ? List.of() : List.of(control.run()));
    }

    private void measure(@Nullable Animation rare, List<Animation> always) {
        int second = rare == null ? 0 : Math.clamp((long) (rare.length() * 20), 1, 80), first = always.isEmpty() ? 1 : Math.clamp((long) (always.getFirst().length() * 10), 1, MOMENTS / (second + 1));
        for (int i = 0; i < first; i++) for (int k = -1; k < second; k++) {
            pose.rest();
            for (Animation one : always) pose.add(one, one.length() * i / first);
            if (k >= 0) pose.add(rare, rare.length() * k / second);
            pose.finish();
            reach(false);
        }
    }

    private void reach(boolean rest) {
        double[] point = new double[3];
        for (Face face : faces) for (int vertex = 0; vertex < 4; vertex++) {
            int m = face.part * Places.SIZE;
            for (int axis = 0; axis < 3; axis++) {
                double at = pose.places[m + axis * 4] * face.at[vertex * 3] + pose.places[m + axis * 4 + 1] * face.at[vertex * 3 + 1] + pose.places[m + axis * 4 + 2] * face.at[vertex * 3 + 2] + pose.places[m + axis * 4 + 3];
                low[axis] = Math.min(low[axis], at);
                high[axis] = Math.max(high[axis], at);
                point[axis] = at;
                if (axis != 1) continue;
                topWithFigure = Math.max(topWithFigure, at);
                if (rest) restTopWithFigure = Math.max(restTopWithFigure, at);
                if (face.figure) continue;
                top = Math.max(top, at);
                if (rest) restTop = Math.max(restTop, at);
            }
            skyline.add(point[0], point[1], point[2]);
        }
    }

    /** The highest point in pixels, of all movements or only at rest. */
    double top(boolean figure, boolean rest) {
        return rest ? figure ? restTopWithFigure : restTop : figure ? topWithFigure : top;
    }

    /** Everything that ever moves, seen from the corner of the main part. */
    AABB room(Direction facing) {
        if (faces.isEmpty()) return new AABB(BlockPos.ZERO);
        return new AABB(StallSpace.toWorld(facing, low[0], low[1], low[2]), StallSpace.toWorld(facing, high[0], high[1], high[2]));
    }

    // ---------------------------------------------------------------- one moment

    void setPause(MotionClock.Pause pause) {
        this.pause = pause;
    }

    public MotionClock.Pause pause() {
        return pause;
    }

    /** The heights of the middles of all outermost groups at rest, in pixels. */
    double[] heights() {
        return Arrays.stream(middles).mapToDouble(middle -> middle[1]).toArray();
    }

    /** To fill it for the next {@link #draw}. */
    public Pose pose() {
        return pose;
    }

    /** Pictures in them that have several frames, like lava. */
    Set<ResourceLocation> pictures() {
        return moving;
    }

    /** Fire and lava in them. In every frame they are seen. */
    public void keepMoving() {
        MovingPictures.keepMoving(moving);
    }

    /** From pixels of a stall to blocks, seen from the corner of its main part. */
    static double[] toWorld(Direction facing) {
        Vec3 zero = StallSpace.toWorld(facing, 0, 0, 0), x = StallSpace.toWorld(facing, 1, 0, 0).subtract(zero), y = StallSpace.toWorld(facing, 0, 1, 0).subtract(zero), z = StallSpace.toWorld(facing, 0, 0, 1).subtract(zero);
        return new double[] {x.x, y.x, z.x, zero.x, x.y, y.y, z.y, zero.y, x.z, y.z, z.z, zero.z};
    }

    /**
     * All faces as {@link #pose} says.
     *
     * @param to     from pixels of the stall to where it is drawn, the same in all directions
     * @param after  comes after that, null for nothing
     * @param solid  gets faces without clear pixels, @param cutout all others. May be the same
     * @param figure is the merchant of the model there? @param shine what glows, without any light no fire burns either
     * @param lights for every one of the {@link #places}
     */
    public void draw(VertexConsumer solid, VertexConsumer cutout, double[] to, Matrix4f after, Shades shades, boolean figure, Shine shine, int[] lights) {
        draw(solid, cutout, to, after, shades, figure, shine, lights, null, false);
    }

    /** @param growth null: everything is as large as it is, @param fromEye everything is counted from the eye: then faces nobody can see are left out, more than half of them */
    void draw(VertexConsumer solid, VertexConsumer cutout, double[] to, Matrix4f after, Shades shades, boolean figure, Shine shine, int[] lights, @Nullable Growth growth, boolean fromEye) {
        double[] m = whole;
        System.arraycopy(to, 0, outer, 0, Places.SIZE);
        if (after != null) {
            double[] last = m; // used below again
            last[0] = after.m00(); last[1] = after.m10(); last[2] = after.m20(); last[3] = after.m30();
            last[4] = after.m01(); last[5] = after.m11(); last[6] = after.m21(); last[7] = after.m31();
            last[8] = after.m02(); last[9] = after.m12(); last[10] = after.m22(); last[11] = after.m32();
            Places.inside(last, 0, to, 0, outer, 0);
        }
        double scale = Math.cbrt(Math.abs(Places.volume(outer, 0)));
        int part = -1;
        double volume = 0, behind = 0;
        double[] p = pose.places, n = normals, eye = eyes;
        for (int number = 0, count = faces.size(); number < count; number++) {
            Face face = faces.get(number);
            int own = face.part * Places.SIZE;
            if (face.part != part) {
                part = face.part;
                volume = Places.volume(p, own);
                if (growth == null) Places.inside(outer, 0, p, own, m, 0);
                else {
                    double size = growth.size[groups[part]], lift = growth.lift[groups[part]];
                    if (size <= 0) volume = 0;
                    for (int row = 0; row < 3; row++) {
                        for (int column = 0; column < 4; column++) grown[row * 4 + column] = p[own + row * 4 + column] * size;
                        grown[row * 4 + 3] += middles[groups[part]][row] * (1 - size) + (row == 1 ? lift : 0);
                    }
                    Places.inside(outer, 0, grown, 0, m, 0);
                }
                Places.normals(p, own, n);
                double size = fromEye && Math.abs(volume) >= 1e-9 ? Places.origin(m, 0, eye) : 0;
                behind = size > 0 ? EYE / size : Double.MAX_VALUE;
            }
            if (Math.abs(volume) < 1e-9 || face.figure && !figure || face.flame && shine == Shine.OFF) continue; // as large as nothing: not there
            // Where the face looks now, also if its group is larger in one direction than in another
            double a = face.side[0], b = face.side[1], c = face.side[2];
            if ((face.at[0] - eye[0]) * a + (face.at[1] - eye[1]) * b + (face.at[2] - eye[2]) * c > behind) continue; // it looks away
            double x = n[0] * a + n[1] * b + n[2] * c, y = n[3] * a + n[4] * b + n[5] * c, z = n[6] * a + n[7] * b + n[8] * c;
            double length = Math.sqrt(x * x + y * y + z * z);
            if (!(length > 0)) continue;
            if (volume < 0) length = -length; // mirrored
            x /= length;
            y /= length;
            z /= length;
            boolean glows = face.shines(shine);
            float[] uv = face.glow && !glows ? face.darkUv : face.uv;
            int gray = (int) ((glows ? shades.still : shades.of((float) x, (float) y, (float) z)) * 255), color = FastColor.ARGB32.color(255, gray, gray, gray), light = glows ? LightTexture.FULL_BRIGHT : lights[face.place];
            float nx = (float) ((outer[0] * x + outer[1] * y + outer[2] * z) / scale), ny = (float) ((outer[4] * x + outer[5] * y + outer[6] * z) / scale), nz = (float) ((outer[8] * x + outer[9] * y + outer[10] * z) / scale);
            VertexConsumer consumer = face.cutout ? cutout : solid;
            for (int i = 0; i < 4; i++) {
                int vertex = volume < 0 ? 3 - i : i;
                float u = face.at[vertex * 3], v = face.at[vertex * 3 + 1], w = face.at[vertex * 3 + 2];
                consumer.addVertex((float) (m[0] * u + m[1] * v + m[2] * w + m[3]), (float) (m[4] * u + m[5] * v + m[6] * w + m[7]), (float) (m[8] * u + m[9] * v + m[10] * w + m[11]), color, uv[vertex * 2], uv[vertex * 2 + 1], OverlayTexture.NO_OVERLAY, light, nx, ny, nz);
            }
        }
    }

    // ---------------------------------------------------------------- standing still, where faces of a block are needed

    /** Everything at rest that lies in one part of the stall, seen from the corner of that part: for the item and for the preview of a stall in the hand. */
    List<BakedQuad> still(Direction facing, int place, boolean figure, Shine shine) {
        int wanted = -1;
        for (int i = 0; i < places.length; i++) if (places[i] == place) wanted = i;
        if (wanted < 0) return List.of();
        List<BakedQuad> quads = new ArrayList<>();
        double[] to = toWorld(facing);
        BlockPos offset = StallSpace.offset(facing, place);
        pose.rest().finish();
        for (Face face : faces) {
            if (face.place != wanted || face.figure && !figure || face.flame && shine == Shine.OFF) continue;
            double[] m = new double[Places.SIZE];
            Places.inside(to, 0, pose.places, face.part * Places.SIZE, m, 0);
            boolean glows = face.shines(shine), dark = face.glow && !glows;
            float[] uv = dark ? face.darkUv : face.uv;
            int[] vertices = new int[32];
            for (int vertex = 0; vertex < 4; vertex++) {
                double[] at = Places.of(m, 0, face.at[vertex * 3], face.at[vertex * 3 + 1], face.at[vertex * 3 + 2]);
                int i = vertex * 8;
                vertices[i] = Float.floatToRawIntBits((float) (at[0] - offset.getX()));
                vertices[i + 1] = Float.floatToRawIntBits((float) (at[1] - offset.getY()));
                vertices[i + 2] = Float.floatToRawIntBits((float) (at[2] - offset.getZ()));
                vertices[i + 3] = -1;
                vertices[i + 4] = Float.floatToRawIntBits(uv[vertex * 2]);
                vertices[i + 5] = Float.floatToRawIntBits(uv[vertex * 2 + 1]);
                if (glows) vertices[i + 6] = LightTexture.FULL_BRIGHT;
            }
            Vector3f looks = new Vector3f((float) (m[0] * face.side[0] + m[1] * face.side[1] + m[2] * face.side[2]), (float) (m[4] * face.side[0] + m[5] * face.side[1] + m[6] * face.side[2]), (float) (m[8] * face.side[0] + m[9] * face.side[1] + m[10] * face.side[2]));
            quads.add(new BakedQuad(vertices, -1, Direction.getNearest(looks.x, looks.y, looks.z), dark ? face.dark : face.sprite, !glows));
        }
        return quads;
    }

    @Override
    public String toString() {
        return faces.size() + " faces, places " + Arrays.toString(places) + ", from " + Arrays.toString(low) + " to " + Arrays.toString(high);
    }
}
