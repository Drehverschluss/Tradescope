package com.drehverschluss.tradescope.client.style;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.trade.Currency;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * The loaded styles and the one in use: the one chosen in the client config and nothing else, at first the vanilla style. An unknown id, for example of a resource pack that is
 * switched off, shows the vanilla style and is reported once. The config keeps the id, so the style comes back with its pack.
 */
public final class Styles {
    private static volatile Map<ResourceLocation, Style> loaded = Map.of();
    private static volatile boolean reloading = true;
    /** Stands in config files from the time before the first release and means the vanilla style. */
    private static final String AUTOMATIC = "automatic";
    private static final Set<String> REPORTED = new HashSet<>();

    private Styles() {}

    /** Until the reload is done the vanilla style is shown: textures of a pack that was just removed are gone already. */
    static void beginReload() {
        reloading = true;
    }

    static void finishReload(Map<ResourceLocation, Style> styles) {
        loaded = Map.copyOf(styles);
        REPORTED.clear();
        reloading = false;
    }

    /** All styles in the order of a selection. */
    public static List<Style> all() {
        if (reloading) return List.of(Style.VANILLA);
        return loaded.values().stream().sorted(Comparator.comparingInt(Style::order).thenComparing(Style::id)).toList();
    }

    /** Uses and saves a style. An open trade window takes it over at once. */
    public static void select(Style style) {
        ClientServices.CLIENT.setStyle(style.id().toString());
    }

    /** Do the trade window and the editor show the hotbar? Both or none of them, so nothing jumps between the two. */
    public static boolean showsHotbar() {
        return ClientServices.CLIENT.hotbarShown() && active().background().hotbar() != null;
    }

    /** The style in use, or the vanilla one if that has no window for the editor. */
    public static Style forEditor() {
        Style style = active();
        return (showsHotbar() ? style.background().editorHotbar() : style.background().editor()) != null ? style : loaded.getOrDefault(Style.VANILLA.id(), Style.VANILLA);
    }

    /** The style in use, or the vanilla one if that has no window for trading with other players. */
    public static Style forPlayers() {
        Style style = active();
        return style.background().players() != null && (!Currency.current().hasPurse() || style.background().playersMoney() != null) ? style : loaded.getOrDefault(Style.VANILLA.id(), Style.VANILLA);
    }

    /** The style in use, or the vanilla one if that has no window for the own market stall. */
    public static Style forStall() {
        Style style = active();
        return style.background().hasStalls() ? style : loaded.getOrDefault(Style.VANILLA.id(), Style.VANILLA);
    }

    public static Style active() {
        if (reloading) return Style.VANILLA;
        String wanted = ClientServices.CLIENT.style();
        ResourceLocation id = ResourceLocation.tryParse(wanted);
        Style style = id == null ? null : loaded.get(id);
        if (style != null) return style;
        if (!wanted.equals(AUTOMATIC) && REPORTED.add(wanted)) Constants.LOG.warn("The style \"{}\" from the client config does not exist, showing the vanilla style. Available: {}", wanted, loaded.keySet());
        return loaded.getOrDefault(Style.VANILLA.id(), Style.VANILLA);
    }
}
