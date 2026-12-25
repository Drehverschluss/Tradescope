package com.drehverschluss.tradescope.client.style;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * The parts of the trade window that are sprites (files below {@code textures/gui/sprites}), with their key in a style file
 * and the sprite of the vanilla style. What the game has is loaded from the game, so it also follows resource packs.
 */
public enum StyleSprite {
    /** The places of the table and the inventory. A style whose background already shows them says "none". */
    SLOT("container/slot"),
    /** The place of an item in the list on the left; without it the list uses "slot". */
    SLOT_LIST("container/slot"),
    BUTTON("widget/button"),
    BUTTON_HOVER("widget/button_highlighted"),
    BUTTON_DISABLED("widget/button_disabled"),
    SEARCH("widget/text_field"),
    SEARCH_FOCUSED("widget/text_field_highlighted"),
    /** The larger fields for the text above a market stall, 100 x 16 pixels; without them those of the search are used. */
    TEXT_FIELD("widget/text_field"),
    TEXT_FIELD_FOCUSED("widget/text_field_highlighted"),
    SCROLLER("container/villager/scroller"),
    SCROLLER_DISABLED("container/villager/scroller_disabled"),
    EXPERIENCE_BACKGROUND("container/villager/experience_bar_background"),
    EXPERIENCE("container/villager/experience_bar_current"),
    EXPERIENCE_GAIN("container/villager/experience_bar_result"),
    /** Icons are white, the style colors "icon" and "icon_disabled" tint them. */
    ICON_REROLL("tradescope:icon/reroll"),
    ICON_CLEAR("tradescope:icon/clear"),
    /** On goods that are not unlocked yet. Drawn with its own colors, 8 x 9 pixels. */
    ICON_LOCK("tradescope:icon/lock"),
    /** The editor: the button that opens it, and those that change a number. */
    ICON_EDIT("tradescope:icon/edit"),
    /** The way from the trade window to the page of the stall. */
    ICON_STALL("tradescope:icon/stall"),
    /** Through the forms of a stall. */
    ICON_PREVIOUS("tradescope:icon/previous"),
    ICON_NEXT("tradescope:icon/next"),
    ICON_PLUS("tradescope:icon/plus"),
    ICON_MINUS("tradescope:icon/minus"),
    /** Behind a question of the editor. It lies over the window, its text has the color "field_text". */
    PANEL("popup/background");

    private final ResourceLocation vanilla;

    StyleSprite(String vanilla) {
        this.vanilla = ResourceLocation.parse(vanilla);
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    private StyleSprite similar() {
        return switch (this) {
            case SLOT_LIST -> SLOT;
            case TEXT_FIELD -> SEARCH;
            case TEXT_FIELD_FOCUSED -> SEARCH_FOCUSED;
            default -> this;
        };
    }

    /**
     * Fills the gaps with the vanilla style, or with a similar part of the same style.
     *
     * @param sprites null as a value stands for a part that is not drawn, it is left out of the result
     */
    static Map<StyleSprite, ResourceLocation> withDefaults(Map<StyleSprite, ResourceLocation> sprites) {
        Map<StyleSprite, ResourceLocation> all = new EnumMap<>(StyleSprite.class);
        for (StyleSprite sprite : values()) {
            StyleSprite from = sprites.containsKey(sprite) ? sprite : sprite.similar();
            ResourceLocation location = sprites.containsKey(from) ? sprites.get(from) : from.vanilla;
            if (location != null) all.put(sprite, location);
        }
        return all;
    }
}
