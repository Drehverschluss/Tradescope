package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.Requires;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.skin.motion.MotionClock;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The simple way to a skin: the market stall made of other things, assets/&lt;namespace&gt;/tradescope/shop_skins/&lt;name&gt;.json. Every material is a picture for blocks, of the game
 * or of any mod or pack. What the file does not name stays like at the market stall. Levels with a model of their own are left alone.
 */
public final class StallMaterials {
    private static final FileToIdConverter FILES = FileToIdConverter.json("tradescope/shop_skins");
    private static final ResourceLocation PARTS = own("tradescope/shop_materials/market.json");
    /** "counter_master" is the counter on the last level. */
    private static final String LANTERN = "lantern", MASTER = "counter_master", LEVELS = "levels", PAUSE = "pause";
    private static final Set<String> MATERIALS = Set.of("counter", "posts", "cloth", "cloth_2", "trim", "emblem", "side");
    /** These shine at night as they do on the stalls of Tradescope. */
    private static final Set<String> GLOWING = Set.of("block/lava_still", "block/lava_flow", "block/magma", "block/nether_portal", "block/fire_0", "block/fire_1", "block/soul_fire_0", "block/soul_fire_1", "block/end_rod",
        "block/shroomlight", "block/sea_lantern", "block/redstone_lamp_on");
    /** Not what shines but what it looks like as long as the light of the stall is off. */
    private static final Map<String, String> DARK = Map.of("block/redstone_lamp_on", "minecraft:block/redstone_lamp");
    /** Lanterns that hang in the stall instead of the usual ones, by skin and level. */
    private static volatile Map<ResourceLocation, BlockState> lanterns = Map.of();

    private StallMaterials() {}

    private static ResourceLocation own(String path) {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, path);
    }

    /** With every reload of the resource packs. Whatever is wrong is in the log, and the stall looks like a market stall there. */
    public static void bake(ResourceManager packs, Function<ResourceLocation, TextureAtlasSprite> sprites, Map<ResourceLocation, StallGeometry> stalls) {
        Map<ResourceLocation, BlockState> hanging = new HashMap<>();
        if (!Skins.OLD_FILES.listMatchingResources(packs).isEmpty()) Constants.LOG.warn("There are files in assets/.../tradescope/stall_skins. This folder is called shop_skins now, nothing is read from the old one");
        for (Map.Entry<ResourceLocation, Resource> found : FILES.listMatchingResources(packs).entrySet()) {
            ResourceLocation skin = FILES.fileToId(found.getKey());
            try {
                JsonObject file = read(found.getValue());
                if (!Requires.areThere(file)) continue;
                JsonObject parts = read(packs.getResourceOrThrow(PARTS));
                pause(skin, file, stalls);
                for (int tier = 1; tier <= StallData.TIERS; tier++) {
                    ResourceLocation id = skin.withSuffix("_" + tier);
                    Map<String, String> materials = materials(skin, file, tier);
                    BlockState lantern = lantern(skin, materials.remove(LANTERN));
                    if (lantern != null) hanging.put(id, lantern);
                    if (stalls.containsKey(id)) continue;
                    JsonObject market = read(packs.getResourceOrThrow(own("tradescope/shops/market_" + tier + ".json")));
                    exchange(skin, market, GsonHelper.getAsJsonArray(parts, "tiers").get(tier - 1).getAsJsonObject(), materials, sprites);
                    stalls.put(id, new StallGeometry(id, market, sprites));
                }
            } catch (Exception e) { // a word is enough for a mistake in the file
                Constants.LOG.error("The materials of the skin {} from {} are left out: {}", skin, found.getValue().sourcePackId(), e.getMessage() == null ? e.toString() : e.getMessage());
            }
        }
        lanterns = Map.copyOf(hanging);
    }

    /** "pause": [8, 20] is how long a stall waits before "sometimes" comes again, in seconds. Of all levels with a model that moves. */
    private static void pause(ResourceLocation skin, JsonObject file, Map<ResourceLocation, StallGeometry> stalls) {
        if (!file.has(PAUSE)) return;
        try {
            JsonArray numbers = GsonHelper.getAsJsonArray(file, PAUSE);
            if (numbers.size() != 2) throw new IllegalArgumentException("two numbers are needed");
            MotionClock.Pause pause = new MotionClock.Pause(numbers.get(0).getAsDouble(), numbers.get(1).getAsDouble());
            for (int tier = 1; tier <= StallData.TIERS; tier++) {
                StallGeometry stall = stalls.get(skin.withSuffix("_" + tier));
                if (stall != null && stall.moving() != null) stall.moving().setPause(pause);
            }
        } catch (RuntimeException e) { // the usual pause is as good
            Constants.LOG.warn("The skin {}: \"pause\" is left out: {}", skin, e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private static JsonObject read(Resource file) throws IOException {
        try (Reader reader = file.openAsReader()) {
            return GsonHelper.parse(reader);
        }
    }

    /** What the file says for this level. The part for single levels wins. */
    private static Map<String, String> materials(ResourceLocation skin, JsonObject file, int tier) {
        Map<String, String> materials = new HashMap<>();
        add(skin, file, materials, tier);
        if (file.has(LEVELS)) {
            JsonObject levels = GsonHelper.getAsJsonObject(file, LEVELS);
            if (levels.has("" + tier)) add(skin, GsonHelper.getAsJsonObject(levels, "" + tier), materials, tier);
        }
        return materials;
    }

    private static void add(ResourceLocation skin, JsonObject json, Map<String, String> materials, int tier) {
        for (Map.Entry<String, JsonElement> one : json.entrySet()) {
            String name = one.getKey();
            if (name.equals(LEVELS) || name.equals(MASTER) || name.equals(PAUSE) || name.equals(Requires.WORD) || name.startsWith("_")) continue;
            if (MATERIALS.contains(name) || name.equals(LANTERN)) materials.put(name, GsonHelper.convertToString(one.getValue(), name));
            else if (tier == 1) Constants.LOG.warn("The materials of the skin {}: \"{}\" is unknown and does nothing", skin, name);
        }
        if (json.has(MASTER) && tier == StallData.TIERS) materials.put("counter", GsonHelper.getAsString(json, MASTER));
    }

    @Nullable
    private static BlockState lantern(ResourceLocation skin, @Nullable String name) {
        if (name == null) return null;
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) throw new JsonSyntaxException("lantern: there is no block \"" + name + "\"");
        BlockState state = BuiltInRegistries.BLOCK.get(id).defaultBlockState();
        if (!state.hasProperty(BlockStateProperties.HANGING)) throw new JsonSyntaxException("lantern: \"" + name + "\" is no lantern that can hang");
        return state.setValue(BlockStateProperties.HANGING, true);
    }

    private static void exchange(ResourceLocation skin, JsonObject model, JsonObject parts, Map<String, String> materials, Function<ResourceLocation, TextureAtlasSprite> sprites) {
        JsonObject textures = GsonHelper.getAsJsonObject(model, "textures");
        JsonArray elements = GsonHelper.getAsJsonArray(model, "elements");
        for (Map.Entry<String, String> one : materials.entrySet()) {
            ResourceLocation picture = ResourceLocation.tryParse(one.getValue());
            if (picture == null) throw new JsonSyntaxException(one.getKey() + ": \"" + one.getValue() + "\" is no name of a picture");
            SpriteContents contents = sprites.apply(picture).contents();
            if (contents.name().equals(MissingTextureAtlasSprite.getLocation())) {
                Constants.LOG.warn("The materials of the skin {}: {}: there is no picture {} for blocks, the one of the Market skin stays", skin, one.getKey(), picture);
                continue;
            }
            String key = "material_" + one.getKey();
            boolean clear = isClear(contents), glows = picture.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) && GLOWING.contains(picture.getPath());
            for (JsonElement number : GsonHelper.getAsJsonArray(parts, one.getKey(), new JsonArray())) {
                JsonObject element = elements.get(number.getAsInt()).getAsJsonObject();
                if (clear) element.addProperty("cutout", true);
                if (glows) element.addProperty("glow", true);
                for (Map.Entry<String, JsonElement> face : GsonHelper.getAsJsonObject(element, "faces").entrySet()) {
                    JsonObject shown = face.getValue().getAsJsonObject();
                    // Small things of the market stall show a single color out of a picture with many. Another picture is laid on as large as the face is.
                    if (textures.get(GsonHelper.getAsString(shown, "texture")).getAsString().equals("tradescope:block/shop/parts")) shown.add("uv", wholePixels(element, face.getKey()));
                    shown.addProperty("texture", key);
                }
            }
            textures.addProperty(key, picture.toString());
            if (!glows || !DARK.containsKey(picture.getPath())) continue;
            if (!model.has("dark")) model.add("dark", new JsonObject());
            textures.addProperty(key + "_dark", DARK.get(picture.getPath()));
            model.getAsJsonObject("dark").addProperty(key, key + "_dark");
        }
    }

    private static JsonArray wholePixels(JsonObject element, String side) {
        JsonArray from = GsonHelper.getAsJsonArray(element, "from"), to = GsonHelper.getAsJsonArray(element, "to");
        int across = side.equals("east") || side.equals("west") ? 2 : 0, down = side.equals("up") || side.equals("down") ? 2 : 1;
        JsonArray uv = new JsonArray();
        uv.add(0);
        uv.add(0);
        for (int axis : new int[] {across, down}) uv.add(Math.min(16, Math.max(0.5, to.get(axis).getAsDouble() - from.get(axis).getAsDouble())));
        return uv;
    }

    private static boolean isClear(SpriteContents contents) {
        for (int x = 0; x < contents.width(); x++) for (int y = 0; y < contents.height(); y++) if (contents.isTransparent(0, x, y)) return true;
        return false;
    }

    /** The lanterns this skin has, as bright as the usual ones. */
    public static List<StallForm.Lamp> lamps(StallData shown, List<StallForm.Lamp> lamps) {
        StallGeometry.all(); // the lanterns come with them
        BlockState lantern = lanterns.get(shown.visible().form().withSuffix("_" + shown.tier()));
        return lantern == null ? lamps : lamps.stream().map(lamp -> lamp.block().hasProperty(BlockStateProperties.HANGING) ? new StallForm.Lamp(lantern, lamp.at()) : lamp).toList();
    }
}
