package com.drehverschluss.tradescope.client.style;

import net.minecraft.resources.ResourceLocation;

/**
 * The parts of the trade window that are sprites (files below {@code textures/gui/sprites}), with their key in a style file
 * and the sprite of the vanilla style. What the game has is loaded from the game, so it also follows resource packs.
 */
public enum StyleSprite {
    SLOT("container/slot"),
    BUTTON("widget/button"),
    BUTTON_HOVER("widget/button_highlighted"),
    BUTTON_DISABLED("widget/button_disabled"),
    SEARCH("widget/text_field"),
    SEARCH_FOCUSED("widget/text_field_highlighted"),
    SCROLLER("container/villager/scroller"),
    SCROLLER_DISABLED("container/villager/scroller_disabled"),
    EXPERIENCE_BACKGROUND("container/villager/experience_bar_background"),
    EXPERIENCE("container/villager/experience_bar_current"),
    EXPERIENCE_GAIN("container/villager/experience_bar_result"),
    /** Icons are white, the style colors "icon" and "icon_disabled" tint them. */
    ICON_REROLL("tradescope:icon/reroll"),
    ICON_CLEAR("tradescope:icon/clear");

    private final ResourceLocation vanilla;

    StyleSprite(String vanilla) {
        this.vanilla = ResourceLocation.parse(vanilla);
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    ResourceLocation vanilla() {
        return vanilla;
    }
}
