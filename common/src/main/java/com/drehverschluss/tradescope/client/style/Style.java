package com.drehverschluss.tradescope.client.style;

import com.drehverschluss.tradescope.Constants;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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
     * @param hotbar the higher window that shows the hotbar as well, null if the style has none: then the hotbar is not shown
     * @param editorHotbar the same for the editor
     * @param match  the editor with the page for the properties of items, null if the style has none: then a panel lies over the usual one
     * @param matchHotbar the same with the hotbar
     * @param players the window for trading with another player, with eight rows for the chat; null if the style has none: then the vanilla style is used
     * @param playersMoney the same with a place for the money of both, used with coins; null: then the vanilla style is used there
     * @param stalls the pages of the window for the own market stall, by the names in {@link #STALL_PAGES}; without all of them the vanilla style is used
     * @param linear smooth it when it is scaled (paintings), or keep hard pixels (pixel art)
     * @param margin how far the picture extends beyond the window on every side
     */
    public record Picture(ResourceLocation texture, @Nullable ResourceLocation editor, @Nullable ResourceLocation hotbar, @Nullable ResourceLocation editorHotbar,
                          @Nullable ResourceLocation match, @Nullable ResourceLocation matchHotbar,
                          @Nullable ResourceLocation players, @Nullable ResourceLocation playersMoney, Map<String, ResourceLocation> stalls, boolean linear, int margin) {
        public boolean hasStalls() {
            return stalls.keySet().containsAll(STALL_PAGES);
        }
    }

    /** Keys in a style file: every page without and with the hotbar. */
    public static final List<String> STALL_PAGES = List.of("shop_empty", "shop_empty_hotbar", "shop_sell", "shop_sell_hotbar", "shop_setup", "shop_setup_hotbar", "shop_skin", "shop_skin_hotbar");

    /** Down is positive. The headings are those above the list, the table and the inventory. */
    public record Offsets(int headings, int search) {
        static final Offsets NONE = new Offsets(0, 0);
    }

    /** Used if not even the file of the vanilla style can be read. Its values also fill the gaps in other style files. */
    static final Style VANILLA = new Style(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "vanilla"), Component.translatable("tradescope.style.vanilla"), null, 10,
        new Picture(own("background"), own("editor"), own("hotbar"), own("editor_hotbar"), own("editor_match"), own("editor_match_hotbar"), own("players"), own("players_money"), STALL_PAGES.stream().collect(Collectors.toMap(page -> page, Style::own)), false, 0), false, Offsets.NONE, StyleSprite.withDefaults(Map.of()), Map.of());

    public Style {
        Map<StyleColor, Integer> allColors = new EnumMap<>(StyleColor.class);
        for (StyleColor color : StyleColor.values()) allColors.put(color, colors.getOrDefault(color, color.vanilla()));
        colors = allColors;
    }

    private static ResourceLocation own(String picture) {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/styles/vanilla/" + picture + ".png");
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
