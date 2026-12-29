package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.rebuild.Construction;
import com.drehverschluss.tradescope.stall.Shine;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockElementRotation;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.joml.Vector3f;

/**
 * The look of one tier of one form: the cubes of a file in assets/&lt;namespace&gt;/tradescope/shops, written like the elements of a block model.
 * The cubes are spread over the parts of the stall by their middle, so every one is lit and culled where it stands. Baked by the game itself, once per direction
 * and only when somebody sees it.
 */
public final class StallGeometry {
    /** The quads of one part. {@code cutout}: with clear pixels, drawn in that layer. {@code particle}: what flies off when it breaks. */
    public record Part(List<BakedQuad> solid, List<BakedQuad> cutout, @Nullable TextureAtlasSprite particle) {
        public List<BakedQuad> quads() {
            List<BakedQuad> quads = new ArrayList<>(solid);
            quads.addAll(cutout);
            return quads;
        }
    }

    /** The faces of one cube, the same ones as in its {@link Part}. @param number of the cube, see {@link #things} */
    public record Piece(int number, int part, List<BakedQuad> quads, boolean cutout) {}

    /** One look at all of it, by part and by cube. */
    private record Baked(List<Part> parts, List<Piece> pieces) {}

    /** @param dark what it shows while it does not shine, the same picture for most of them */
    private record Face(BlockFaceUV uv, TextureAtlasSprite sprite, TextureAtlasSprite dark) {}

    private record Cube(Vector3f from, Vector3f to, @Nullable BlockElementRotation rotation, Map<Direction, Face> faces, boolean cutout, boolean figure, boolean glow, boolean night, boolean flame, int part, Vector3f middle) {}

    private static final FaceBakery BAKERY = new FaceBakery();
    /** Where the light stands among the numbers of a vertex, see DefaultVertexFormat.BLOCK. */
    private static final int LIGHT = 6;
    /** All of the current resource packs, by form and tier. They are read beside the game while it loads: whoever needs one before that waits. */
    private static volatile CompletableFuture<Map<ResourceLocation, StallGeometry>> all = CompletableFuture.completedFuture(Map.of());
    /** Counts how often all of them were read again: pictures lie somewhere else on the atlas then. */
    private static volatile int version;
    private final List<Cube> cubes = new ArrayList<>();
    private final List<Construction.Thing> things;
    private float top, topWithFigure;
    private final Skyline skyline = new Skyline();
    private final double[][] skylines = new double[4][];
    /** With or without the figure that belongs to the model, and what shines: without any light no fire burns either. */
    private record Side(Direction facing, boolean figure, Shine shine) {}

    private final Map<Side, Baked> baked = new ConcurrentHashMap<>();
    private boolean hasFigure, glows, glowsAtNight;
    /** What moves is no part of the chunk. Null for most stalls: nothing does. */
    @Nullable
    private final MovingParts moving;

    /** Those that were read before do not count any more, even if they are not there yet. */
    public static void setAll(CompletableFuture<Map<ResourceLocation, StallGeometry>> stalls) {
        all = stalls;
        version++;
    }

    static Map<ResourceLocation, StallGeometry> all() {
        return all.join();
    }

    /** Is this still what the current resource packs say? */
    public static boolean isCurrent(int version) {
        return StallGeometry.version == version;
    }

    public static int version() {
        return version;
    }

    /** The look of a stall, null if there is no file for it. */
    @Nullable
    public static StallGeometry own(Map<ResourceLocation, StallGeometry> stalls, StallData data) {
        return stalls.get(data.visible().form().withSuffix("_" + data.tier()));
    }

    /** The look of a stall, the market if it has none. */
    @Nullable
    public static StallGeometry of(StallData data) {
        StallGeometry own = own(all(), data);
        return own != null ? own : own(all(), data.shownAs(StallData.MARKET));
    }

    /** Only its own, null if there is no file for it. */
    @Nullable
    public static StallGeometry exactly(StallData data) {
        return own(all(), data);
    }

    /** The server has a skin whose pictures this client does not have, or cannot read. It sees a market stall then. */
    public static boolean isMissing(StallData data) {
        return !data.visible().form().equals(StallData.MARKET) && exactly(data) == null;
    }

    /** Throws if the file is wrong, the caller says so in the log. */
    public StallGeometry(ResourceLocation name, JsonObject json, Function<ResourceLocation, TextureAtlasSprite> sprites) {
        Map<String, TextureAtlasSprite> textures = new HashMap<>();
        for (Map.Entry<String, JsonElement> texture : GsonHelper.getAsJsonObject(json, "textures").entrySet()) textures.put(texture.getKey(), sprites.apply(ResourceLocation.parse(texture.getValue().getAsString())));
        Map<String, TextureAtlasSprite> dark = dark(json, textures);
        Set<String> away = away(name, json, textures);
        for (JsonElement element : GsonHelper.getAsJsonArray(json, "elements")) cubes.add(cube(element.getAsJsonObject(), textures, dark, away));
        Map<String, String> pictures = new HashMap<>();
        textures.forEach((key, sprite) -> pictures.put(key, sprite.contents().name().toString()));
        things = List.copyOf(Construction.things(GsonHelper.getAsJsonArray(json, "elements"), pictures));
        moving = json.has("moving") ? new MovingParts(name, json, textures, dark) : null;
        hasFigure = cubes.stream().anyMatch(Cube::figure);
        glows = cubes.stream().anyMatch(cube -> cube.glow || cube.flame);
        glowsAtNight = cubes.stream().anyMatch(cube -> cube.glow && cube.night);
        top = highest(false);
        topWithFigure = highest(true);
        if (moving != null) skyline.add(moving.skyline);
        for (Direction facing : Direction.Plane.HORIZONTAL) skylines[facing.get2DDataValue()] = skyline.points(facing);
    }

    /** Every picture by its name in the file, as it is while it does not shine: "dark" names those that look different then. */
    private static Map<String, TextureAtlasSprite> dark(JsonObject json, Map<String, TextureAtlasSprite> textures) {
        Map<String, TextureAtlasSprite> dark = new HashMap<>(textures);
        for (Map.Entry<String, JsonElement> one : GsonHelper.getAsJsonObject(json, "dark", new JsonObject()).entrySet()) {
            TextureAtlasSprite sprite = textures.get(one.getValue().getAsString());
            if (sprite == null) throw new IllegalArgumentException("unknown texture: " + one);
            dark.put(one.getKey(), sprite);
        }
        return dark;
    }

    /** Pictures of other mods that are not there, for example because a pack has taken them out: nothing is shown in their place. A mistake in a skin of its own still can be seen. */
    private static Set<String> away(ResourceLocation name, JsonObject json, Map<String, TextureAtlasSprite> textures) {
        Set<String> away = new HashSet<>();
        for (Map.Entry<String, JsonElement> one : GsonHelper.getAsJsonObject(json, "textures").entrySet()) {
            String from = ResourceLocation.parse(one.getValue().getAsString()).getNamespace();
            boolean own = from.equals(ResourceLocation.DEFAULT_NAMESPACE) || from.equals(Constants.MOD_ID) || from.equals(name.getNamespace());
            if (!own && textures.get(one.getKey()).contents().name().equals(MissingTextureAtlasSprite.getLocation())) away.add(one.getKey());
        }
        return away;
    }

    /** What could be in front of the sign: x, y and z of the highest points in blocks, seen from the corner of the main part. */
    double[] skyline(Direction facing) {
        return skylines[facing.get2DDataValue()];
    }

    private float highest(boolean figure) {
        float highest = 0;
        for (int part = 0; part < StallSpace.PARTS; part++) for (BakedQuad quad : baked(Direction.NORTH, figure, Shine.DAY).parts.get(part).quads()) for (int vertex = 0; vertex < 4; vertex++) {
            BlockPos offset = StallSpace.offset(Direction.NORTH, part);
            Vector3f corner = corner(quad.getVertices(), vertex);
            float height = (corner.y + offset.getY()) * 16;
            highest = Math.max(highest, height);
            skyline.add((corner.x + offset.getX() - 0.5) * 16, height, (corner.z + offset.getZ() - 1) * 16);
        }
        return highest;
    }

    /** The highest point in pixels, also of everything that moves. */
    public float top(StallData data) {
        return top(data, false);
    }

    /** @param rest only as long as nothing moves */
    public float top(StallData data, boolean rest) {
        boolean figure = data.keeper() == StallData.Keeper.MERCHANT;
        float standing = figure ? topWithFigure : top;
        return moving == null ? standing : Math.max(standing, (float) moving.top(figure, rest));
    }

    @Nullable
    public MovingParts moving() {
        return moving;
    }

    /** What moves in this part of the stall, as it stands at rest, for whatever draws a whole stall without moving it. */
    public List<BakedQuad> still(StallData data, Direction facing, int part) {
        return moving == null ? List.of() : moving.still(facing, part, data.keeper() == StallData.Keeper.MERCHANT, Shine.of(data.light(), false));
    }

    private static Cube cube(JsonObject json, Map<String, TextureAtlasSprite> textures, Map<String, TextureAtlasSprite> dark, Set<String> away) {
        Vector3f from = vector(json, "from"), to = vector(json, "to");
        BlockElementRotation rotation = null;
        Vector3f middle = Construction.middle(json);
        if (json.has("rotation")) {
            JsonObject turn = GsonHelper.getAsJsonObject(json, "rotation");
            Vector3f origin = vector(turn, "origin");
            Direction.Axis axis = Direction.Axis.byName(GsonHelper.getAsString(turn, "axis"));
            rotation = new BlockElementRotation(centered(origin).div(16), axis, GsonHelper.getAsFloat(turn, "angle"), false);
        }
        Map<Direction, Face> faces = new EnumMap<>(Direction.class);
        for (Map.Entry<String, JsonElement> face : GsonHelper.getAsJsonObject(json, "faces").entrySet()) {
            Direction side = Direction.byName(face.getKey());
            JsonObject shown = face.getValue().getAsJsonObject();
            String texture = GsonHelper.getAsString(shown, "texture");
            TextureAtlasSprite sprite = textures.get(texture);
            if (side == null || sprite == null) throw new IllegalArgumentException("unknown side or texture: " + face);
            if (!away.contains(texture)) faces.put(side, new Face(uv(shown), sprite, dark.get(texture)));
        }
        return new Cube(centered(from), centered(to), rotation, faces, GsonHelper.getAsBoolean(json, "cutout", false), GsonHelper.getAsBoolean(json, "figure", false),
            GsonHelper.getAsBoolean(json, "glow", false), GsonHelper.getAsBoolean(json, "night", false), GsonHelper.getAsBoolean(json, "flame", false), StallSpace.partAt(middle.x, middle.y, middle.z), middle);
    }

    static BlockFaceUV uv(JsonObject face) {
        JsonArray uv = GsonHelper.getAsJsonArray(face, "uv");
        return new BlockFaceUV(new float[] {uv.get(0).getAsFloat(), uv.get(1).getAsFloat(), uv.get(2).getAsFloat(), uv.get(3).getAsFloat()}, GsonHelper.getAsInt(face, "rotation", 0));
    }

    static Vector3f vector(JsonObject json, String name) {
        JsonArray values = GsonHelper.getAsJsonArray(json, name);
        return new Vector3f(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
    }

    /** The game turns models around the middle of a block, the files count from the middle of the stall. */
    static Vector3f centered(Vector3f point) {
        return new Vector3f(point).add(8, 0, 8);
    }

    /** The figure of the model is only there while the merchant is. */
    public Part part(StallEntity.Look look, Direction facing, int part) {
        return baked(look, facing).parts.get(part);
    }

    /** What stands still, cube by cube. */
    List<Piece> pieces(StallEntity.Look look, Direction facing) {
        return baked(look, facing).pieces;
    }

    /** All cubes in the order of the file. */
    List<Construction.Thing> things() {
        return things;
    }

    /** Of a cube, in pixels. */
    Vector3f middle(int number) {
        return cubes.get(number).middle;
    }

    /** The lowest point of the figure of the model, NaN without one. */
    float floor() {
        return hasFigure ? (float) cubes.stream().filter(Cube::figure).mapToDouble(cube -> Math.min(cube.from.y, cube.to.y)).min().orElse(0) : Float.NaN;
    }

    private Baked baked(StallEntity.Look look, Direction facing) {
        return baked(facing, look.data().keeper() == StallData.Keeper.MERCHANT, look.shine());
    }

    /** Most stalls look the same whatever shines. */
    private Baked baked(Direction facing, boolean figure, Shine shine) {
        Shine different = !glows || shine == Shine.NIGHT && !glowsAtNight ? Shine.DAY : shine;
        return baked.computeIfAbsent(new Side(facing, figure && hasFigure, different), side -> bake(side.facing, side.figure, side.shine));
    }

    private Baked bake(Direction facing, boolean figure, Shine shine) {
        List<Part> parts = new ArrayList<>();
        List<Piece> pieces = new ArrayList<>();
        for (int part = 0; part < StallSpace.PARTS; part++) {
            List<BakedQuad> solid = new ArrayList<>(), cutout = new ArrayList<>();
            TextureAtlasSprite particle = null;
            Vector3f move = shift(facing, part);
            for (int number = 0; number < cubes.size(); number++) {
                Cube cube = cubes.get(number);
                if (cube.part != part || cube.figure && !figure || cube.flame && shine == Shine.OFF) continue;
                boolean shines = cube.glow && shine.lights(cube.night);
                List<BakedQuad> own = new ArrayList<>(cube.faces.size());
                for (Map.Entry<Direction, Face> face : cube.faces.entrySet()) {
                    Face shown = face.getValue();
                    TextureAtlasSprite sprite = cube.glow && !shines ? shown.dark : shown.sprite;
                    // The bakery changes the numbers of the texture for a moment, two threads must not share them.
                    BlockFaceUV uv = new BlockFaceUV(shown.uv.uvs.clone(), shown.uv.rotation);
                    BakedQuad quad = BAKERY.bakeQuad(cube.from, cube.to, new BlockElementFace(null, -1, "", uv), sprite, face.getKey(), rotation(facing), cube.rotation, true);
                    if (cube.rotation != null) quad = evenly(quad);
                    if (shines) quad = shining(quad);
                    move(quad.getVertices(), move);
                    // A new one: Sodium looks up only once whether a face lies on the edge of its block, and takes the light from the block beside it then
                    quad = new BakedQuad(quad.getVertices(), quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade());
                    (cube.cutout ? cutout : solid).add(quad);
                    own.add(quad);
                    if (particle == null) particle = sprite;
                }
                pieces.add(new Piece(number, part, List.copyOf(own), cube.cutout));
            }
            parts.add(new Part(List.copyOf(solid), List.copyOf(cutout), particle));
        }
        return new Baked(parts, List.copyOf(pieces));
    }

    /**
     * The game shades a face by the direction it looks to the most. At exactly 45 degrees that is a matter of rounding, so the boards of one roof were bright and dark by
     * chance. Here up and down win, then north and south.
     */
    private static BakedQuad evenly(BakedQuad quad) {
        int[] vertices = quad.getVertices();
        Vector3f middle = corner(vertices, 1), normal = corner(vertices, 2).sub(middle).cross(corner(vertices, 0).sub(middle)).normalize();
        if (!normal.isFinite()) return quad;
        Direction direction = quad.getDirection();
        float most = 0;
        for (Direction one : Direction.values()) { // down, up, north, south, west, east
            float much = normal.dot(one.step());
            if (much <= most + 0.001F) continue;
            most = much;
            direction = one;
        }
        return direction == quad.getDirection() ? quad : new BakedQuad(vertices, quad.getTintIndex(), direction, quad.getSprite(), quad.isShade());
    }

    /** As bright as in full light, whatever is around it, and from every side. The loader takes the light of a vertex if it is brighter than the one of the world. */
    private static BakedQuad shining(BakedQuad quad) {
        int[] vertices = quad.getVertices();
        for (int vertex = 0; vertex < 4; vertex++) vertices[vertex * vertices.length / 4 + LIGHT] = LightTexture.FULL_BRIGHT;
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), false);
    }

    private static Vector3f corner(int[] vertices, int vertex) {
        int at = vertex * vertices.length / 4;
        return new Vector3f(Float.intBitsToFloat(vertices[at]), Float.intBitsToFloat(vertices[at + 1]), Float.intBitsToFloat(vertices[at + 2]));
    }

    public static BlockModelRotation rotation(Direction facing) {
        return BlockModelRotation.by(0, (int) facing.toYRot() + 180);
    }

    /** From a stall turned around the middle of the block at its origin to the corner of one of its parts. */
    private static Vector3f shift(Direction facing, int part) {
        BlockPos offset = StallSpace.offset(facing, part);
        return StallSpace.toWorld(facing, 0, 0, 0).add(-0.5 - offset.getX(), -offset.getY(), -0.5 - offset.getZ()).toVector3f();
    }

    public static void move(int[] vertices, Vector3f by) {
        for (int vertex = 0; vertex < 4; vertex++) {
            int at = vertex * vertices.length / 4;
            vertices[at] = Float.floatToRawIntBits(Float.intBitsToFloat(vertices[at]) + by.x);
            vertices[at + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(vertices[at + 1]) + by.y);
            vertices[at + 2] = Float.floatToRawIntBits(Float.intBitsToFloat(vertices[at + 2]) + by.z);
        }
    }
}
