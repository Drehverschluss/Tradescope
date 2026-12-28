package com.drehverschluss.tradescope.client.screen;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.FastColor;

/** The two colors a picture is mostly made of, a light and a dark one: for pictures so small that nothing else of them is left. */
final class PictureColors {
    private static final int[] UNKNOWN = {0xFFD0D0D0, 0xFF606060};

    private PictureColors() {}

    /** Reads the file again: what lies on the graphics card cannot be asked. */
    static int[] of(TextureAtlasSprite sprite) {
        var file = Minecraft.getInstance().getResourceManager().getResource(sprite.contents().name().withPath(path -> "textures/" + path + ".png"));
        if (file.isEmpty()) return UNKNOWN;
        List<Integer> colors = new ArrayList<>();
        try (InputStream in = file.get().open(); NativeImage image = NativeImage.read(in)) {
            for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < Math.min(image.getHeight(), image.getWidth()); y++) {
                int color = image.getPixelRGBA(x, y); // in the order of the graphics card: blue before red
                if (FastColor.ABGR32.alpha(color) > 128) colors.add(FastColor.ARGB32.color(255, FastColor.ABGR32.red(color), FastColor.ABGR32.green(color), FastColor.ABGR32.blue(color)));
            }
        } catch (IOException e) {
            return UNKNOWN;
        }
        if (colors.isEmpty()) return UNKNOWN;
        colors.sort(Comparator.comparingInt(PictureColors::brightness));
        // Neither the outline nor the brightest spot.
        return new int[] {colors.get(colors.size() * 3 / 4), colors.get(colors.size() / 4)};
    }

    private static int brightness(int color) {
        return 3 * FastColor.ARGB32.red(color) + 6 * FastColor.ARGB32.green(color) + FastColor.ARGB32.blue(color);
    }
}
