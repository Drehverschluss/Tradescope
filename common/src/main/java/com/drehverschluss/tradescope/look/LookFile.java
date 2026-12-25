package com.drehverschluss.tradescope.look;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

/** One file: data/&lt;namespace&gt;/tradescope/stall_looks/&lt;name&gt;.json. Every text in it is a translation key or stays as it is. */
record LookFile(Look look, Unlock unlock) {
    private static final Set<String> WORDS = Set.of("name", "hint", "done", "order", "unlock", "hidden", "enabled", "requires");

    /** @param title of an advancement, null if there is none with this id. Throws with a text that says what is wrong. */
    static LookFile read(ResourceLocation id, JsonObject json, Function<ResourceLocation, Component> title) {
        for (String word : json.keySet()) if (!WORDS.contains(word) && !word.startsWith("_")) Constants.LOG.warn("The look {}: \"{}\" is unknown and does nothing", id, word);
        Unlock unlock = json.has("unlock") ? Unlock.read(json.get("unlock")) : Unlock.ALWAYS;
        for (Unlock.Need need : unlock.needs()) for (ResourceLocation advancement : need.advancements()) if (title.apply(advancement) == null) Constants.LOG.warn("The look {}: there is no advancement {}", id, advancement);
        Component hint = json.has("hint") ? text(json, "hint") : usualHint(unlock, title);
        boolean there = GsonHelper.getAsBoolean(json, "enabled", true) && (!json.has("requires") || texts(json.get("requires"), "requires").stream().allMatch(Services.PLATFORM::isModLoaded));
        return new LookFile(new Look(id, json.has("name") ? text(json, "name") : Component.literal(id.getPath()), hint, json.has("done") ? text(json, "done") : hint,
            GsonHelper.getAsInt(json, "order", 100), GsonHelper.getAsBoolean(json, "hidden", false), there), unlock);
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
        if (unlock.ways().contains(Unlock.Way.ALWAYS)) return Component.translatable("tradescope.look.hint.always");
        return ComponentUtils.formatList(unlock.ways().stream().map(way -> way == Unlock.Way.ADVANCEMENT ? advancements(unlock, title) : Component.translatable("tradescope.look.hint." + way.key())).toList(), Component.literal(" / "), way -> way);
    }

    private static Component advancements(Unlock unlock, Function<ResourceLocation, Component> title) {
        List<Component> titles = unlock.needs().stream().flatMap(need -> need.advancements().stream()).map(title).toList();
        return titles.contains(null) || titles.contains(Component.empty()) ? Component.translatable("tradescope.look.hint.command") : Component.translatable("tradescope.look.hint.advancement", ComponentUtils.formatList(titles, Component.literal(", "), one -> one));
    }

    /** What the game says about it, empty if it is a secret. */
    @Nullable
    static Component title(net.minecraft.server.MinecraftServer server, ResourceLocation id) {
        var advancement = server.getAdvancements().get(id);
        if (advancement == null) return null;
        return advancement.value().display().filter(display -> !display.isHidden()).map(display -> display.getTitle()).orElse(Component.empty());
    }
}
