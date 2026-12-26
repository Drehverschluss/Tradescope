package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.annotation.Nullable;
import javax.imageio.ImageIO;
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
import net.minecraft.server.packs.resources.ResourceMetadata;

/**
 * A picture of the game for one of its atlases, always the one of the game itself, whatever resource packs are on. It has a name of its own, so nobody else gets to see it.
 * For parts of animals on the stalls: packs that move animals paint them without eyes or arrange their pictures in another way, and then such a part shows something else. And
 * for buttons, slots and fields of the vanilla style, which looks the same with every pack.
 *
 * @param resource the picture of the game, @param sprite its name in the atlas, @param width and height as the stalls expect it, 0 for any
 */
public record GamePicture(ResourceLocation resource, ResourceLocation sprite, int width, int height) implements SpriteSource {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "from_game");
    private static final MapCodec<GamePicture> CODEC = RecordCodecBuilder.mapCodec(picture -> picture.group(
        ResourceLocation.CODEC.fieldOf("resource").forGetter(GamePicture::resource), ResourceLocation.CODEC.fieldOf("sprite").forGetter(GamePicture::sprite),
        Codec.INT.optionalFieldOf("width", 0).forGetter(GamePicture::width), Codec.INT.optionalFieldOf("height", 0).forGetter(GamePicture::height)).apply(picture, GamePicture::new));
    /** Registered by the loader. */
    public static final SpriteSourceType TYPE = new SpriteSourceType(CODEC);

    @Override
    public void run(ResourceManager packs, Output output) {
        VanillaPackResources game = Minecraft.getInstance().getVanillaPackResources();
        ResourceLocation path = TEXTURE_ID_CONVERTER.idToFile(resource);
        IoSupplier<InputStream> file = game.getResource(PackType.CLIENT_RESOURCES, path), more = game.getResource(PackType.CLIENT_RESOURCES, path.withSuffix(".mcmeta"));
        if (file == null) Constants.LOG.warn("The game has no picture {}, it is left out", resource);
        // Without its .mcmeta a button would be stretched instead of keeping its edges, and an animated picture would show all of its frames at once.
        else output.add(sprite, loader -> load(loader, new Resource(game, file, more == null ? ResourceMetadata.EMPTY_SUPPLIER : () -> { try (InputStream in = more.get()) { return ResourceMetadata.fromJsonStream(in); } })));
    }

    /** Does the game itself still have this picture? */
    public static boolean isThere(ResourceLocation picture) {
        return Minecraft.getInstance().getVanillaPackResources().getResource(PackType.CLIENT_RESOURCES, TEXTURE_ID_CONVERTER.idToFile(picture)) != null;
    }

    /** Null: it is left out, like a broken picture of the game. A picture of a strange size could spoil all blocks from far away. */
    @Nullable
    private SpriteContents load(SpriteResourceLoader loader, Resource file) {
        SpriteContents contents = loader.loadSprite(sprite, file);
        if (contents == null || width == 0 || contents.width() == width && contents.height() == height) return contents;
        Constants.LOG.warn("The picture {} of the game is {} x {} instead of {} x {}, stalls are drawn without it", resource, contents.width(), contents.height(), width, height);
        contents.close();
        return null;
    }

    /** Exactly the same pixels as in the game, whatever resource packs are on. */
    public static boolean isOriginal(ResourceLocation picture, BufferedImage image) {
        IoSupplier<InputStream> file = Minecraft.getInstance().getVanillaPackResources().getResource(PackType.CLIENT_RESOURCES, TEXTURE_ID_CONVERTER.idToFile(picture));
        if (file == null) return false;
        try (InputStream in = file.get()) {
            BufferedImage game = ImageIO.read(in);
            if (game == null || game.getWidth() != image.getWidth() || game.getHeight() != image.getHeight()) return false;
            for (int x = 0; x < game.getWidth(); x++) for (int y = 0; y < game.getHeight(); y++) if (game.getRGB(x, y) != image.getRGB(x, y)) return false;
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }
}
