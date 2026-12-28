package com.drehverschluss.tradescope.skin.model;

import java.util.Map;
import java.util.Set;

/** What the groups of a model mean, by their names. English or German, both go on working. Every other group is simply a part of the stall. */
final class Groups {
    static final String COUNTER = "theke", POSTS = "pfosten", LANTERNS = "laternen_echt", CANDLES = "kerzen_echt", FIGURE = "vorschau_besitzer", OWN_FIGURE = "eigene_figur", SMOKE = "rauch_im_spiel_partikel", FLAMES = "flammen_im_spiel_partikel", FIRE = "feuer", FRAME = "rahmen_nur_ansicht";
    private static final Map<String, String> ENGLISH = Map.ofEntries(Map.entry("counter", COUNTER), Map.entry("posts", POSTS), Map.entry("lanterns", LANTERNS), Map.entry("candles", CANDLES), Map.entry("figure", FIGURE),
        Map.entry("vorschau_haendler", FIGURE), Map.entry("haendler", FIGURE), Map.entry("own_figure", OWN_FIGURE), Map.entry("smoke", SMOKE), Map.entry("flames", FLAMES), Map.entry("fire", FIRE), Map.entry("frame", FRAME));
    /** Only to look at in Blockbench, or drawn in another way in the game. */
    private static final Set<String> NOT_DRAWN = Set.of(FIGURE, SMOKE, FLAMES, FRAME);
    /** What hangs, waves or lies small on the counter stops nobody. Something of it that stands on the ground does. */
    private static final Set<String> LOOSE = Set.of("deko", "teller", "wimpel", "fahne", "banner", "maiskette", "trocknen", "wuerste", "schinken_klein", "netz", "seile", "schnur", "leder", "garn", "rollen", "pfeile", "helm", "hackbeil", "waage",
        "lesezeichen", "umhang", "grubenlampen", "glocke", "braustand", "wappen", "schild", "behang", "himmelstuch", "endstab", "kristall", "chorus", "rosen", "klingen", "kleine_lauten", "schluessel", "blumenkasten", "wandarm", "steckbrief",
        "deco", "flags", "garlands", "signs", "hanging", "emblem", "plants");
    /** Where somebody can click the part whose name comes behind it. */
    private static final Set<String> CLICK = Set.of("klick_", "click_");
    private static final Set<String> MOVING = Set.of("bewegt_", "animated_");

    private Groups() {}

    /** The one name for a group in both languages. */
    static String meaning(String name) {
        return ENGLISH.getOrDefault(name, name);
    }

    static boolean isDrawn(String group) {
        String meaning = meaning(group);
        return !NOT_DRAWN.contains(meaning) && !isLamp(group);
    }

    static boolean isLamp(String group) {
        String meaning = meaning(group);
        return meaning.equals(LANTERNS) || meaning.equals(CANDLES);
    }

    static boolean isLoose(String group) {
        return LOOSE.contains(group);
    }

    /** Everything in it may move, also its inner groups. */
    static boolean isMoving(String group) {
        return MOVING.stream().anyMatch(group::startsWith);
    }

    /** Nothing in it is ever drawn, and it stops nobody. */
    static boolean isClick(String group) {
        return CLICK.stream().anyMatch(group::startsWith);
    }
}
