package com.drehverschluss.tradescope.look;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

/** How a player gets a look. Every way in here is enough on its own. */
public record Unlock(Set<Way> ways, List<Need> needs) {
    public enum Way {
        /** Everybody has it, nothing is remembered. */
        ALWAYS,
        ADVANCEMENT,
        /** Only {@code /tradescope look unlock}. It works for every look, this says that there is no other way. */
        COMMAND,
        /** Sold by the vendor of looks, and out of the pot of the gambler. Both do not exist yet: until then nobody gets it like that. */
        VENDOR, LUCK;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Way byName(String name) {
            for (Way way : values()) if (way != ADVANCEMENT && way.key().equals(name)) return way;
            throw new JsonSyntaxException("unlock: \"" + name + "\" is none of " + Stream.of(values()).filter(way -> way != ADVANCEMENT).map(Way::key).collect(Collectors.joining(", ")));
        }
    }

    /** All of these advancements, or one of them. */
    public record Need(List<ResourceLocation> advancements, boolean any) {
        boolean isMet(Predicate<ResourceLocation> done) {
            return any ? advancements.stream().anyMatch(done) : advancements.stream().allMatch(done);
        }
    }

    static final Unlock ALWAYS = new Unlock(EnumSet.of(Way.ALWAYS), List.of());

    /** A word, an object with advancements, or a list of both. Says what is wrong. */
    static Unlock read(JsonElement json) {
        Set<Way> ways = EnumSet.noneOf(Way.class);
        List<Need> needs = new ArrayList<>();
        for (JsonElement one : json.isJsonArray() ? json.getAsJsonArray().asList() : List.of(json)) {
            if (one.isJsonObject()) {
                needs.add(need(one.getAsJsonObject()));
                ways.add(Way.ADVANCEMENT);
            } else ways.add(Way.byName(GsonHelper.convertToString(one, "unlock")));
        }
        if (ways.isEmpty()) throw new JsonSyntaxException("unlock: the list is empty");
        return new Unlock(ways, List.copyOf(needs));
    }

    private static Need need(JsonObject json) {
        for (String key : json.keySet()) if (!key.equals("advancement") && !key.equals("any")) throw new JsonSyntaxException("unlock: unknown word \"" + key + "\", only \"advancement\" and \"any\" are possible");
        if (!json.has("advancement")) throw new JsonSyntaxException("unlock: \"advancement\" is missing");
        List<ResourceLocation> advancements = LookFile.texts(json.get("advancement"), "advancement").stream().map(text -> {
            ResourceLocation id = ResourceLocation.tryParse(text);
            if (id == null) throw new JsonSyntaxException("unlock: \"" + text + "\" is no id of an advancement");
            return id;
        }).toList();
        if (advancements.isEmpty()) throw new JsonSyntaxException("unlock: \"advancement\" is empty");
        return new Need(advancements, GsonHelper.getAsBoolean(json, "any", false));
    }
}
