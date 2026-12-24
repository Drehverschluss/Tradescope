package com.drehverschluss.tradescope.client.style;

import com.drehverschluss.tradescope.Constants;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One look of the trade window, read from {@code assets/<namespace>/tradescope/styles/<name>.json}. The layout is the same
 * for all styles, only the frame around the window and two small offsets differ.
 *
 * @param id          namespace:name of the file
 * @param name        shown name (translation key or plain text)
 * @param description shown below the name, or null
 * @param order       position in a selection, lower first
 * @param background  the whole window with everything that never changes
 * @param textShadow  shadows for the texts on the background and in the list
 * @param offsets     moves a few parts up or down
 * @param sprites     without an entry for a part that is not drawn at all
 */
public record Style(ResourceLocation id, Component name, @Nullable Component description, int order, Picture background, boolean textShadow,
                    Offsets offsets, Map<StyleSprite, ResourceLocation> sprites, Map<StyleColor, Integer> colors) {
    /**
     * A picture in any resolution.
     *
     * @param editor the same window for the editor, null if the style has none: then the editor uses the vanilla style
     * @param linear smooth it when it is scaled (paintings), or keep hard pixels (pixel art)
     * @param margin how far the picture extends beyond the window on every side
     */
    public record Picture(ResourceLocation texture, @Nullable ResourceLocation editor, boolean linear, int margin) {}

    /** Down is positive. The headings are those above the list, the table and the inventory. */
    public record Offsets(int headings, int search) {
        static final Offsets NONE = new Offsets(0, 0);
    }

    /** Used if not even the file of the vanilla style can be read. Its values also fill the gaps in other style files. */
    static final Style VANILLA = new Style(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "vanilla"), Component.translatable("tradescope.style.vanilla"), null, 10,
        new Picture(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/styles/vanilla/background.png"),
            ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/styles/vanilla/editor.png"), false, 0), false, Offsets.NONE, StyleSprite.withDefaults(Map.of()), Map.of());

    public Style {
        Map<StyleColor, Integer> allColors = new EnumMap<>(StyleColor.class);
        for (StyleColor color : StyleColor.values()) allColors.put(color, colors.getOrDefault(color, color.vanilla()));
        colors = allColors;
    }

    /** Null if this part is already in the background and not drawn. */
    @Nullable
    public ResourceLocation sprite(StyleSprite sprite) {
        return sprites.get(sprite);
    }

    public int color(StyleColor color) {
        return colors.get(color);
    }
}
