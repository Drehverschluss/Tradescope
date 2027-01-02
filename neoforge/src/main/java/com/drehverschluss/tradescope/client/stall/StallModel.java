package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.Requires;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallBlock;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import com.google.gson.JsonObject;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.common.util.TriState;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The model of all parts of all stalls. Which stall it is comes from the main part while the chunk is built, so everything is part of the chunk and nothing is drawn
 * again every frame. Lanterns and candles are the models of the real blocks, asked for every time, so every resource pack fits.
 */
public final class StallModel extends BakedModelWrapper<BakedModel> {
    /** What one part shows. */
    private record Shown(StallGeometry.Part part, List<Lamp> lamps) {}

    /** A real block in this part. {@code move}: from its turned model to its place in the part, {@code burns}: a lantern looks the same without light. */
    private record Lamp(BlockState state, BakedModel model, Vector3f move, boolean burns) {}

    /**
     * With Iris the lamps hang on this side: some versions ask the block for its appearance side by side, and shaders let real lanterns and candles shine. For all others every face is marked. Above a lamp there
     * always is another part of the stall, so this side is never left out. The last side Iris asks for (east) is the stall itself again.
     */
    @Nullable
    private static final Direction LAMPS = Services.PLATFORM.isModLoaded("iris") ? Direction.UP : null;
    private static final ModelProperty<Shown> SHOWN = new ModelProperty<>();
    private static final FileToIdConverter FILES = FileToIdConverter.json("tradescope/shops");
    private final CompletableFuture<Map<ResourceLocation, StallGeometry>> stalls;

    private StallModel(BakedModel original, CompletableFuture<Map<ResourceLocation, StallGeometry>> stalls) {
        super(original);
        this.stalls = stalls;
    }

    /**
     * At the start and with every reload of the resource packs. Nothing in here looks at the models of anybody else. But all shops together are many megabytes, and every other mod waits for this event: so
     * they are read beside it, and are there long before somebody sees one.
     */
    public static void bake(ModelEvent.ModifyBakingResult event) {
        Function<ResourceLocation, TextureAtlasSprite> sprites = texture -> event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS, texture));
        ResourceManager packs = Minecraft.getInstance().getResourceManager();
        int version = StallGeometry.version() + 1;
        CompletableFuture<Map<ResourceLocation, StallGeometry>> stalls = new CompletableFuture<>();
        StallGeometry.setAll(stalls); // before anybody reads: that asks whether it is still the current one
        stalls.completeAsync(() -> read(packs, sprites, version), Util.backgroundExecutor());
        event.getModels().computeIfPresent(ModelResourceLocation.inventory(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, Stalls.NAME)), (id, original) -> new StallItemModel(original));
        StallModel model = null;
        for (BlockState state : Stalls.block.getStateDefinition().getPossibleStates()) {
            if (model == null) model = new StallModel(event.getModels().get(BlockModelShaper.stateToModelLocation(state)), stalls); // only one: ModernFix makes each of them when somebody asks
            event.getModels().put(BlockModelShaper.stateToModelLocation(state), model);
        }
    }

    private static Map<ResourceLocation, StallGeometry> read(ResourceManager packs, Function<ResourceLocation, TextureAtlasSprite> sprites, int version) {
        Map<ResourceLocation, StallGeometry> stalls = new ConcurrentHashMap<>();
        try {
            FILES.listMatchingResources(packs).entrySet().parallelStream().forEach(file -> {
                if (!StallGeometry.isCurrent(version)) return; // the packs are read once more already
                try (Reader reader = file.getValue().openAsReader()) {
                    JsonObject json = GsonHelper.parse(reader);
                    if (Requires.areThere(json)) stalls.put(FILES.fileToId(file.getKey()), new StallGeometry(FILES.fileToId(file.getKey()), json, sprites));
                } catch (Exception e) { // whatever is wrong with the file: only this stall is missing
                    if (StallGeometry.isCurrent(version)) Constants.LOG.error("The model of a shop could not be read: {}", file.getKey(), e);
                }
            });
            if (StallGeometry.isCurrent(version)) StallMaterials.bake(packs, sprites, stalls);
        } catch (RuntimeException | LinkageError e) { // those that were read are better than nothing
            Constants.LOG.error("The models of the shops could not be read", e);
        }
        return Map.copyOf(stalls);
    }

    /** Called on other threads: only {@link StallLooks} is asked, never the main part itself. */
    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        Direction facing = state.getValue(StallBlock.FACING);
        int part = state.getValue(StallBlock.PART);
        StallLooks.Shown stall = StallLooks.at(StallSpace.mainOf(pos, facing, part));
        if (stall == null || stall.hidden() || stall.facing() != facing) return data;
        StallGeometry own = StallGeometry.own(stalls.join(), stall.look().data());
        StallGeometry geometry = own != null ? own : StallGeometry.own(stalls.join(), stall.look().data().shownAs(StallData.MARKET));
        return geometry == null ? data : data.derive().with(SHOWN, new Shown(geometry.part(stall.look(), facing, part), lamps(own != null ? stall.lamps() : stall.market(), stall.look(), facing, part))).build();
    }

    private static List<Lamp> lamps(List<StallForm.Lamp> all, StallEntity.Look look, Direction facing, int part) {
        List<Lamp> lamps = new ArrayList<>();
        for (StallForm.Lamp lamp : all) if (lamp.part() == part) lamps.add(lamp(lamp, look.burns(lamp), facing));
        return lamps;
    }

    private static Lamp lamp(StallForm.Lamp lamp, boolean burns, Direction facing) {
        BlockState shown = lamp.shown(burns);
        Vec3 middle = StallSpace.toWorld(facing, lamp.at().x + 8, lamp.at().y, lamp.at().z + 8).subtract(Vec3.atLowerCornerOf(StallSpace.offset(facing, lamp.part())));
        return new Lamp(shown, Minecraft.getInstance().getBlockRenderer().getBlockModel(shown), middle.subtract(0.5, 0, 0.5).toVector3f(), burns);
    }

    /** One lamp by itself, seen from the corner of its part. */
    public static List<BakedQuad> lampQuads(StallForm.Lamp lamp, boolean burns, Direction facing) {
        List<BakedQuad> quads = new ArrayList<>();
        addAll(quads, lamp(lamp, burns, facing), facing, RandomSource.create(42), null, false);
        return quads;
    }

    /** The whole stall outside of a chunk. @param moving also what moves in the world, standing still */
    public static List<List<BakedQuad>> parts(StallData data, Direction facing, boolean moving) {
        RegistryAccess registries = Minecraft.getInstance().level.registryAccess();
        StallData known = StallForm.shown(registries, data);
        List<StallForm.Lamp> lamps = StallMaterials.lamps(known, StallForm.tier(registries, known).lamps());
        List<List<BakedQuad>> parts = new ArrayList<>();
        for (int part = 0; part < StallSpace.PARTS; part++) parts.add(allQuads(known, lamps, facing, part, moving));
        return parts;
    }

    /** Everything of one part outside of a chunk: for the preview and the item. */
    static List<BakedQuad> allQuads(StallData data, List<StallForm.Lamp> lamps, Direction facing, int part, boolean moving) {
        StallGeometry geometry = StallGeometry.of(data);
        if (geometry == null) return List.of();
        StallEntity.Look look = new StallEntity.Look(data, false);
        List<BakedQuad> quads = geometry.part(look, facing, part).quads();
        if (moving) quads.addAll(geometry.still(data, facing, part));
        RandomSource random = RandomSource.create(42);
        for (Lamp lamp : lamps(lamps, look, facing, part)) addAll(quads, lamp, facing, random, null, false);
        return quads;
    }

    /** @param marked every face says which lamp it belongs to, see {@link StallLight} */
    private static void addAll(List<BakedQuad> quads, Lamp lamp, Direction facing, RandomSource random, @Nullable RenderType layer, boolean marked) {
        for (Direction direction : Direction.values()) add(quads, lamp, lamp.model.getQuads(lamp.state, direction, random, ModelData.EMPTY, layer), facing, marked);
        add(quads, lamp, lamp.model.getQuads(lamp.state, null, random, ModelData.EMPTY, layer), facing, marked);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType layer) {
        Shown shown = data.get(SHOWN);
        if (shown == null || state == null) return List.of();
        List<BakedQuad> quads = new ArrayList<>();
        if (side == LAMPS) addLamps(quads, shown, state, random, layer); // without Iris both are null: together with everything else
        if (side != null) return quads;
        if (layer == null || layer == RenderType.solid()) quads.addAll(shown.part.solid());
        if (layer == null || layer == RenderType.cutout()) quads.addAll(shown.part.cutout());
        return quads;
    }

    private static void addLamps(List<BakedQuad> quads, Shown shown, BlockState state, RandomSource random, @Nullable RenderType layer) {
        for (Lamp lamp : shown.lamps) {
            if (layer != null && !lamp.model.getRenderTypes(lamp.state, random, ModelData.EMPTY).contains(layer)) continue;
            addAll(quads, lamp, state.getValue(StallBlock.FACING), random, layer, LAMPS != null && lamp.burns);
        }
    }

    /** Turns the quads of a real block with the stall and moves them to their place. */
    private static void add(List<BakedQuad> quads, Lamp lamp, List<BakedQuad> originals, Direction facing, boolean marked) {
        var rotation = StallGeometry.rotation(facing).getRotation();
        for (BakedQuad original : originals) {
            int[] vertices = original.getVertices().clone();
            for (int vertex = 0; vertex < 4; vertex++) {
                int at = vertex * vertices.length / 4;
                Vector4f point = new Vector4f(Float.intBitsToFloat(vertices[at]) - 0.5F, Float.intBitsToFloat(vertices[at + 1]), Float.intBitsToFloat(vertices[at + 2]) - 0.5F, 1).mul(rotation.getMatrix());
                vertices[at] = Float.floatToRawIntBits(point.x + 0.5F);
                vertices[at + 1] = Float.floatToRawIntBits(point.y);
                vertices[at + 2] = Float.floatToRawIntBits(point.z + 0.5F);
            }
            StallGeometry.move(vertices, lamp.move);
            Direction direction = Direction.rotate(rotation.getMatrix(), original.getDirection());
            ClientHooks.fillNormal(vertices, direction);
            quads.add(new BakedQuad(vertices, marked ? StallLight.mark(lamp.state) : original.getTintIndex(), direction, original.getSprite(), original.isShade(), original.hasAmbientOcclusion()));
        }
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        Shown shown = data.get(SHOWN);
        if (shown == null) return ChunkRenderTypeSet.none();
        List<ChunkRenderTypeSet> layers = new ArrayList<>();
        if (!shown.part.solid().isEmpty()) layers.add(ChunkRenderTypeSet.of(RenderType.solid()));
        if (!shown.part.cutout().isEmpty()) layers.add(ChunkRenderTypeSet.of(RenderType.cutout()));
        for (Lamp lamp : shown.lamps) layers.add(lamp.model.getRenderTypes(lamp.state, random, ModelData.EMPTY));
        return ChunkRenderTypeSet.union(layers);
    }

    /** Cubes reach over the edge of their part. The smooth light of the game counts on faces inside of the block and gives wrong spots then. */
    @Override
    public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType layer) {
        return TriState.FALSE;
    }

    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        Shown shown = data.get(SHOWN);
        return shown == null || shown.part.particle() == null ? originalModel.getParticleIcon(data) : shown.part.particle();
    }
}
