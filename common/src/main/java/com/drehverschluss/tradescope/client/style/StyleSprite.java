package com.drehverschluss.tradescope.client.style;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.client.stall.GamePicture;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * The parts of the trade window that are sprites (files below {@code textures/gui/sprites}), with their key in a style file
 * and the sprite of the vanilla style. What starts with {@code tradescope:game/} is the picture of the game itself, never the one of a resource pack, see
 * {@code assets/minecraft/atlases/gui.json}: every style looks the same with every pack.
 */
public enum StyleSprite {
    /** The places of the table and the inventory. A style whose background already shows them says "none". */
    SLOT("tradescope:game/container/slot"),
    /** The place of an item in the list on the left; without it the list uses "slot". */
    SLOT_LIST("tradescope:game/container/slot"),
    /** A place that only holds a note, not a real item: a price, or what somebody wants to buy. It looks like a price tag, with an item in it and without one. */
    TAG("tradescope:tag"),
    TAG_EMPTY("tradescope:tag_empty"),
    BUTTON("tradescope:game/widget/button"),
    BUTTON_HOVER("tradescope:game/widget/button_highlighted"),
    BUTTON_DISABLED("tradescope:game/widget/button_disabled"),
    SEARCH("tradescope:game/widget/text_field"),
    SEARCH_FOCUSED("tradescope:game/widget/text_field_highlighted"),
    /** The larger fields for the text above a market stall, 100 x 16 pixels; without them those of the search are used. */
    TEXT_FIELD("tradescope:game/widget/text_field"),
    TEXT_FIELD_FOCUSED("tradescope:game/widget/text_field_highlighted"),
    SCROLLER("tradescope:game/container/villager/scroller"),
    SCROLLER_DISABLED("tradescope:game/container/villager/scroller_disabled"),
    EXPERIENCE_BACKGROUND("tradescope:game/container/villager/experience_bar_background"),
    EXPERIENCE("tradescope:game/container/villager/experience_bar_current"),
    EXPERIENCE_GAIN("tradescope:game/container/villager/experience_bar_result"),
    /** Icons are white, the style colors "icon" and "icon_disabled" tint them. */
    ICON_REROLL("tradescope:icon/reroll"),
    ICON_CLEAR("tradescope:icon/clear"),
    /** On goods that are not unlocked yet. Drawn with its own colors, 8 x 9 pixels. */
    ICON_LOCK("tradescope:icon/lock"),
    /** The editor: the button that opens it, and those that change a number. */
    ICON_EDIT("tradescope:icon/edit"),
    /** The way from the trade window to the page of the stall. */
    ICON_SHOP("tradescope:icon/shop"),
    /** Through the forms of a stall. */
    ICON_PREVIOUS("tradescope:icon/previous"),
    ICON_NEXT("tradescope:icon/next"),
    ICON_PLUS("tradescope:icon/plus"),
    ICON_MINUS("tradescope:icon/minus"),
    /** Behind a question of the editor. It lies over the window, its text has the color "field_text". */
    PANEL("tradescope:game/popup/background"),
    /** Behind a list that opens out of a field. A style without it uses its "panel". */
    DROPDOWN("tradescope:game/widget/text_field"),
    /** Behind messages about the own stalls, at the edge of the screen. Its text is white, gold and "field_muted". */
    TOAST("tradescope:toast");

    private static final String GAME = "game/";
    private static final java.util.Set<ResourceLocation> REPORTED = new java.util.HashSet<>();

    private final ResourceLocation vanilla;

    StyleSprite(String vanilla) {
        this.vanilla = ResourceLocation.parse(vanilla);
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** One of the pictures the vanilla style takes from the game. No file of this name exists. */
    static boolean isFromGame(ResourceLocation sprite) {
        return sprite.getPath().startsWith(GAME) && java.util.Arrays.stream(values()).anyMatch(one -> one.vanilla.equals(sprite));
    }

    /** If an update of the game has taken the picture away, whatever has its old name now is better than nothing. */
    private static ResourceLocation existing(ResourceLocation sprite) {
        if (!isFromGame(sprite)) return sprite;
        ResourceLocation usual = ResourceLocation.withDefaultNamespace(sprite.getPath().substring(GAME.length()));
        if (GamePicture.isThere(usual.withPrefix("gui/sprites/"))) return sprite;
        if (REPORTED.add(sprite)) Constants.LOG.warn("The game has no picture {} any more, the one of the resource packs is used", usual);
        return usual;
    }

    private StyleSprite similar() {
        return switch (this) {
            case SLOT_LIST -> SLOT;
            case TEXT_FIELD -> SEARCH;
            case TEXT_FIELD_FOCUSED -> SEARCH_FOCUSED;
            case DROPDOWN, TOAST -> PANEL;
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
            ResourceLocation location = sprites.containsKey(from) ? sprites.get(from) : sprite.vanilla;
            if (location != null) all.put(sprite, existing(location));
        }
        return all;
    }
}
