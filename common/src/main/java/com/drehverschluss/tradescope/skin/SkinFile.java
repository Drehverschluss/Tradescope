package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.Constants;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

/** One file: data/&lt;namespace&gt;/tradescope/stall_skins/&lt;name&gt;.json. Every text in it is a translation key or stays as it is. */
record SkinFile(Skin skin, Unlock unlock, boolean missesMod, @Nullable String sale) {
    private static final Set<String> WORDS = Set.of("name", "hint", "done", "order", "unlock", "hidden", "enabled", "requires", "sale");

    /** @param every the advancements of a namespace, those the game shows or those it keeps secret, @param title of an advancement, null if there is none with this id. Throws with a text that says what is wrong.
     * @param instead what an operator has set, it counts more than the file. Null if there is nothing */
    static SkinFile read(ResourceLocation id, JsonObject json, @Nullable Unlock instead, Function<ResourceLocation, Component> title, BiFunction<String, Boolean, List<ResourceLocation>> every) {
        for (String word : json.keySet()) if (!WORDS.contains(word) && !word.startsWith("_")) Constants.LOG.warn("The skin {}: \"{}\" is unknown and does nothing", id, word);
        Unlock written = json.has("unlock") ? Unlock.read(json.get("unlock")).with(every) : Unlock.ALWAYS, unlock = instead == null ? written : instead.with(every);
        boolean fits = unlock.equals(written); // otherwise the texts in the file are about something else
        boolean mods = Requires.areThere(json);
        if (mods) for (Unlock.Need need : unlock.needs()) for (ResourceLocation advancement : need.advancements()) if (title.apply(advancement) == null) Constants.LOG.warn("The skin {}: there is no advancement {}", id, advancement);
        if (mods) for (Unlock.Need need : unlock.needs()) if (need.advancements().isEmpty()) Constants.LOG.warn("The skin {}: there is no {}advancement {}:*, so nobody gets it like that", id, need.hidden() ? "hidden " : "", need.every());
        if (mods) for (Goal.Group group : unlock.counted()) for (Goal goal : group.goals()) if (goal.stats().isEmpty()) Constants.LOG.warn("The skin {}: there is no {} \"{}\", so nobody gets it like that", id, goal.kind(), goal.what());
        Component hint = fits && json.has("hint") ? text(json, "hint") : usualHint(unlock, title);
        boolean there = GsonHelper.getAsBoolean(json, "enabled", true) && mods;
        return new SkinFile(new Skin(id, json.has("name") ? text(json, "name") : Component.literal(id.getPath()), hint, fits && json.has("done") ? text(json, "done") : hint,
            GsonHelper.getAsInt(json, "order", 100), GsonHelper.getAsBoolean(json, "hidden", false), there), unlock, !mods, json.has("sale") ? GsonHelper.getAsString(json, "sale") : null);
    }

    private static Component text(JsonObject json, String name) {
        return Component.translatable(GsonHelper.getAsString(json, name));
    }

    /** One text or a list of them. */
    static List<String> texts(JsonElement json, String name) {
        return json.isJsonArray() ? json.getAsJsonArray().asList().stream().map(one -> GsonHelper.convertToString(one, name)).toList() : List.of(GsonHelper.convertToString(json, name));
    }

    /** If the file does not say how to get it: every way it knows. */
    private static Component usualHint(Unlock unlock, Function<ResourceLocation, Component> title) {
        if (unlock.ways().contains(Unlock.Way.ALWAYS)) return Component.translatable("tradescope.skin.hint.always");
        return ComponentUtils.formatList(unlock.ways().stream().map(way -> switch (way) {
            case ADVANCEMENT -> advancements(unlock, title);
            case STATISTIC -> ComponentUtils.formatList(unlock.counted().stream().map(Goal.Group::hint).toList(), Component.literal(" / "), one -> one);
            default -> Component.translatable("tradescope.skin.hint." + way.key());
        }).toList(), Component.literal(" / "), way -> way);
    }

    private static Component advancements(Unlock unlock, Function<ResourceLocation, Component> title) {
        // Never a list of a hundred titles, and nothing about the secret ones
        for (Unlock.Need need : unlock.needs()) if (need.every() != null) return Component.translatable(need.hidden() ? "tradescope.skin.hint.every_hidden" : "tradescope.skin.hint.every", need.every());
        List<Component> titles = unlock.needs().stream().flatMap(need -> need.advancements().stream()).map(title).toList();
        return titles.contains(null) || titles.contains(Component.empty()) ? Component.translatable("tradescope.skin.hint.command") : Component.translatable("tradescope.skin.hint.advancement", ComponentUtils.formatList(titles, Component.literal(", "), one -> one));
    }

    /** Recipes have advancements too, but nothing to show, so they are none of them. */
    static List<ResourceLocation> every(net.minecraft.server.MinecraftServer server, String namespace, boolean hidden) {
        return server.getAdvancements().getAllAdvancements().stream().filter(one -> one.id().getNamespace().equals(namespace) && one.value().display().filter(display -> display.isHidden() == hidden).isPresent()).map(one -> one.id()).sorted().toList();
    }

    /** What the game says about it, empty if it is a secret. */
    @Nullable
    static Component title(net.minecraft.server.MinecraftServer server, ResourceLocation id) {
        var advancement = server.getAdvancements().get(id);
        if (advancement == null) return null;
        return advancement.value().display().filter(display -> !display.isHidden()).map(display -> display.getTitle()).orElse(Component.empty());
    }
}
