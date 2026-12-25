package com.drehverschluss.tradescope.client.stall;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

/**
 * Fire and lava of a stall that is drawn outside of a chunk. The game moves all pictures of the atlas, but mods like Sodium only those that somebody uses, and they find that
 * out by who asks the atlas for them. So whoever draws faces that were made before asks again in every frame.
 */
public final class MovingPictures {
    private MovingPictures() {}

    public static Set<ResourceLocation> of(List<BakedQuad> quads) {
        return ofSprites(quads.stream().map(BakedQuad::getSprite));
    }

    static Set<ResourceLocation> ofSprites(Stream<TextureAtlasSprite> sprites) {
        return sprites.map(TextureAtlasSprite::contents).distinct().filter(contents -> contents.getUniqueFrames().limit(2).count() > 1).map(contents -> contents.name()).collect(Collectors.toSet());
    }

    /** In every frame they are seen. */
    public static void keepMoving(Set<ResourceLocation> pictures) {
        if (pictures.isEmpty()) return;
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        for (ResourceLocation picture : pictures) atlas.apply(picture);
    }
}
