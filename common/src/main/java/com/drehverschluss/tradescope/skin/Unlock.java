package com.drehverschluss.tradescope.skin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

/** How a player gets a skin. Every way in here is enough on its own. @param needs advancements, @param counted what the statistics of the game say */
public record Unlock(Set<Way> ways, List<Need> needs, List<Goal.Group> counted) {
    public enum Way {
        /** Everybody has it, nothing is remembered. */
        ALWAYS,
        ADVANCEMENT,
        /** The statistics of the game have counted enough. */
        STATISTIC,
        /** Only {@code /tradescope skin unlock}. It works for every skin, this says that there is no other way. */
        COMMAND,
        /** Sold by the vendor of skins, and out of the pot of the gambler. Both do not exist yet: until then nobody gets it like that. */
        VENDOR, LUCK;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** By playing. These are no single words in a file, and they never bring back what an operator has taken away. */
        boolean isEarned() {
            return this == ADVANCEMENT || this == STATISTIC;
        }

        static Way byName(String name) {
            for (Way way : values()) if (!way.isEarned() && way.key().equals(name)) return way;
            throw new JsonSyntaxException("unlock: \"" + name + "\" is none of " + Stream.of(values()).filter(way -> !way.isEarned()).map(Way::key).collect(Collectors.joining(", ")));
        }
    }

    /**
     * All of these advancements, or one of them.
     *
     * @param every  null: the list is what the file says. Otherwise it is found with every reload: all advancements of this namespace the game shows, so no recipes
     * @param hidden only with {@code every}: those the game keeps secret, instead of all others
     */
    public record Need(List<ResourceLocation> advancements, boolean any, @Nullable String every, boolean hidden) {
        /** Nothing in the list is never enough: its mod may be another version, or a pack has turned everything off. */
        boolean isMet(Predicate<ResourceLocation> done) {
            if (advancements.isEmpty()) return false;
            return any ? advancements.stream().anyMatch(done) : advancements.stream().allMatch(done);
        }
    }

    private static final String EVERY = ":*";
    static final Unlock ALWAYS = new Unlock(EnumSet.of(Way.ALWAYS), List.of(), List.of());
    static final Unlock COMMAND = new Unlock(EnumSet.of(Way.COMMAND), List.of(), List.of());

    /** With the advancements there are right now. */
    Unlock with(BiFunction<String, Boolean, List<ResourceLocation>> every) {
        return new Unlock(ways, needs.stream().map(need -> need.every == null ? need : new Need(List.copyOf(every.apply(need.every, need.hidden)), need.any, need.every, need.hidden)).toList(), counted);
    }

    /** A word, an object with advancements or with something the game counts, or a list of all of them. Says what is wrong. */
    static Unlock read(JsonElement json) {
        Set<Way> ways = EnumSet.noneOf(Way.class);
        List<Need> needs = new ArrayList<>();
        List<Goal.Group> counted = new ArrayList<>();
        for (JsonElement one : json.isJsonArray() ? json.getAsJsonArray().asList() : List.of(json)) {
            if (one.isJsonObject() && !one.getAsJsonObject().has("advancement") && !one.getAsJsonObject().keySet().stream().allMatch(key -> key.equals("any") || key.equals("hidden"))) {
                counted.add(Goal.read(one.getAsJsonObject()));
                ways.add(Way.STATISTIC);
            } else if (one.isJsonObject()) {
                needs.add(need(one.getAsJsonObject()));
                ways.add(Way.ADVANCEMENT);
            } else ways.add(Way.byName(GsonHelper.convertToString(one, "unlock")));
        }
        if (ways.isEmpty()) throw new JsonSyntaxException("unlock: the list is empty");
        return new Unlock(ways, List.copyOf(needs), List.copyOf(counted));
    }

    private static Need need(JsonObject json) {
        for (String key : json.keySet()) if (!key.equals("advancement") && !key.equals("any") && !key.equals("hidden")) throw new JsonSyntaxException("unlock: unknown word \"" + key + "\", only \"advancement\", \"any\" and \"hidden\" are possible");
        if (!json.has("advancement")) throw new JsonSyntaxException("unlock: \"advancement\" is missing");
        boolean any = GsonHelper.getAsBoolean(json, "any", false), hidden = GsonHelper.getAsBoolean(json, "hidden", false);
        List<String> texts = SkinFile.texts(json.get("advancement"), "advancement");
        if (texts.stream().anyMatch(text -> text.endsWith(EVERY))) {
            String namespace = texts.getFirst().replace(EVERY, "");
            if (texts.size() > 1 || !ResourceLocation.isValidNamespace(namespace) || namespace.isEmpty()) throw new JsonSyntaxException("unlock: \"" + String.join(", ", texts) + "\": every advancement of a mod is written like \"create:*\", with nothing else beside it");
            return new Need(List.of(), any, namespace, hidden);
        }
        if (json.has("hidden")) throw new JsonSyntaxException("unlock: \"hidden\" is only possible with every advancement of a mod, like \"create:*\"");
        List<ResourceLocation> advancements = texts.stream().map(text -> {
            ResourceLocation id = ResourceLocation.tryParse(text);
            if (id == null) throw new JsonSyntaxException("unlock: \"" + text + "\" is no id of an advancement");
            return id;
        }).toList();
        if (advancements.isEmpty()) throw new JsonSyntaxException("unlock: \"advancement\" is empty");
        return new Need(advancements, any, null, false);
    }
}
