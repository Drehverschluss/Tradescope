package com.drehverschluss.tradescope.client.style;

import com.drehverschluss.tradescope.Constants;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One look of the trade window, read from {@code assets/<namespace>/tradescope/styles/<name>.json}. The layout is the same
 * for all styles.
 *
 * @param id          namespace:name of the file
 * @param name        shown name (translation key or plain text)
 * @param description shown below the name, or null
 * @param order       position in a selection, lower first
 * @param background  the whole window with everything that never changes
 */
public record Style(ResourceLocation id, Component name, @Nullable Component description, int order, Picture background,
                    Map<StyleSprite, ResourceLocation> sprites, Map<StyleColor, Integer> colors) {
    /**
     * A picture in any resolution.
     *
     * @param linear smooth it when it is scaled (paintings), or keep hard pixels (pixel art)
     */
    public record Picture(ResourceLocation texture, boolean linear) {}

    /** Used if not even the file of the vanilla style can be read. Its values also fill the gaps in other style files. */
    static final Style VANILLA = new Style(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "vanilla"), Component.translatable("tradescope.style.vanilla"), null, 10,
        new Picture(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/styles/vanilla/background.png"), false), Map.of(), Map.of());

    public Style {
        Map<StyleSprite, ResourceLocation> allSprites = new EnumMap<>(StyleSprite.class);
        for (StyleSprite sprite : StyleSprite.values()) allSprites.put(sprite, sprites.getOrDefault(sprite, sprite.vanilla()));
        Map<StyleColor, Integer> allColors = new EnumMap<>(StyleColor.class);
        for (StyleColor color : StyleColor.values()) allColors.put(color, colors.getOrDefault(color, color.vanilla()));
        sprites = allSprites;
        colors = allColors;
    }

    public ResourceLocation sprite(StyleSprite sprite) {
        return sprites.get(sprite);
    }

    public int color(StyleColor color) {
        return colors.get(color);
    }
}
