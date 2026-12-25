package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.look.Requires;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import java.io.IOException;
import java.io.Reader;
import java.util.Map;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.renderer.texture.atlas.SpriteSources;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * The pictures looks of packs need that are not in the atlas for blocks by themselves, one file each: assets/&lt;namespace&gt;/tradescope/stall_pictures/&lt;look&gt;.json, written
 * like a file for an atlas. In one folder for everything, like that of KubeJS, there can only be one file for the atlas itself, so looks would replace the pictures of each other.
 */
public record LookPictures() implements SpriteSource {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_pictures");
    /** Registered by the loader. */
    public static final SpriteSourceType TYPE = new SpriteSourceType(MapCodec.unit(new LookPictures()));
    private static final FileToIdConverter FILES = FileToIdConverter.json("tradescope/stall_pictures");

    @Override
    public void run(ResourceManager packs, Output output) {
        for (Map.Entry<ResourceLocation, Resource> file : FILES.listMatchingResources(packs).entrySet()) {
            try (Reader reader = file.getValue().openAsReader()) {
                JsonElement json = JsonParser.parseReader(reader);
                if (json.isJsonObject() && !Requires.areThere(json.getAsJsonObject())) continue;
                for (SpriteSource source : SpriteSources.FILE_CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(JsonParseException::new)) if (!(source instanceof LookPictures)) source.run(packs, output);
            } catch (IOException | RuntimeException e) { // a mistake in one file must not take the pictures of all blocks away
                Constants.LOG.error("The pictures {} from {} are left out: {}", file.getKey(), file.getValue().sourcePackId(), e.getMessage());
            }
        }
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }
}
