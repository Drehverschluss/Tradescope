package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.InputStream;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.VanillaPackResources;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * A picture of the game for the atlas of the blocks, always the one of the game itself, whatever resource packs are on. For parts of animals on the stalls: packs that move
 * animals paint them without eyes or arrange their pictures in another way, and then such a part shows something else. It has a name of its own, so nobody else gets to see it.
 *
 * @param resource the picture of the game, @param sprite its name in the atlas, @param width and height as the stalls expect it
 */
public record GamePicture(ResourceLocation resource, ResourceLocation sprite, int width, int height) implements SpriteSource {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "from_game");
    private static final MapCodec<GamePicture> CODEC = RecordCodecBuilder.mapCodec(picture -> picture.group(
        ResourceLocation.CODEC.fieldOf("resource").forGetter(GamePicture::resource), ResourceLocation.CODEC.fieldOf("sprite").forGetter(GamePicture::sprite),
        Codec.INT.fieldOf("width").forGetter(GamePicture::width), Codec.INT.fieldOf("height").forGetter(GamePicture::height)).apply(picture, GamePicture::new));
    /** Registered by the loader. */
    public static final SpriteSourceType TYPE = new SpriteSourceType(CODEC);

    @Override
    public void run(ResourceManager packs, Output output) {
        VanillaPackResources game = Minecraft.getInstance().getVanillaPackResources();
        IoSupplier<InputStream> file = game.getResource(PackType.CLIENT_RESOURCES, TEXTURE_ID_CONVERTER.idToFile(resource));
        if (file == null) Constants.LOG.warn("The game has no picture {}, stalls are drawn without it", resource);
        else output.add(sprite, loader -> load(loader, new Resource(game, file)));
    }

    /** Null: it is left out, like a broken picture of the game. A picture of a strange size could spoil all blocks from far away. */
    @Nullable
    private SpriteContents load(SpriteResourceLoader loader, Resource file) {
        SpriteContents contents = loader.loadSprite(sprite, file);
        if (contents == null || contents.width() == width && contents.height() == height) return contents;
        Constants.LOG.warn("The picture {} of the game is {} x {} instead of {} x {}, stalls are drawn without it", resource, contents.width(), contents.height(), width, height);
        contents.close();
        return null;
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }
}
