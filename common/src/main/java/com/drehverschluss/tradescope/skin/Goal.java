package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.stall.StallStatistics;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatType;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * Something the statistics of the game count, and how much of it: 10,000 zombies, 5 km on a horse. Read straight out of the statistics of the player, so everything from before counts.
 *
 * @param kind  how it is written: "killed", or "somemod:drunk" for a kind of a mod
 * @param what  an id, a tag with # or "monsters"
 * @param stats all of these together. Empty if the game does not know the name, then nobody ever reaches it
 */
public record Goal(String kind, String what, List<Stat<?>> stats, int count) {
    static final String KILLED = "killed", MONSTERS = "monsters", CUSTOM = "custom";
    private static final String KILL = "kill", COUNT = "count", ANY = "any";

    /** All of these goals, or one of them. */
    record Group(List<Goal> goals, boolean any) {
        boolean isMet(ServerPlayer player) {
            return any ? goals.stream().anyMatch(goal -> goal.isMet(player)) : goals.stream().allMatch(goal -> goal.isMet(player));
        }

        /** Everything together if it can be added up, otherwise how many of them are done. With "any" the one that is the furthest. */
        Progress progress(ServerPlayer player) {
            if (any) return goals.stream().map(goal -> new Progress(goal.value(player), goal.count, goal.amount())).max(Progress.ORDER).orElseThrow();
            if (goals.stream().map(Goal::amount).distinct().count() > 1) return new Progress(goals.stream().filter(goal -> goal.isMet(player)).count(), goals.size(), Amount.NUMBER);
            return new Progress(goals.stream().mapToLong(goal -> Math.min(goal.value(player), goal.count)).sum(), goals.stream().mapToLong(Goal::count).sum(), goals.getFirst().amount());
        }

        /** "Defeat Ignis", "Defeat: Zombie (10,000), Skeleton (5,000)". */
        Component hint() {
            if (goals.size() == 1 && goals.getFirst().kind.equals(KILLED) && goals.getFirst().count == 1 && !goals.getFirst().isSeveral()) return Component.translatable("tradescope.skin.hint.killed.one", goals.getFirst().name());
            Map<String, List<Goal>> kinds = goals.stream().collect(Collectors.groupingBy(Goal::kind, LinkedHashMap::new, Collectors.toList()));
            Component between = Component.literal(any ? " / " : ", ");
            List<Component> texts = new ArrayList<>();
            kinds.forEach((kind, all) -> {
                Component names = ComponentUtils.formatList(all.stream().map(Goal::text).toList(), between, one -> one);
                StatType<?> type = type(kind);
                texts.add(kind.equals(CUSTOM) ? names : kind.contains(":") ? Component.translatable("tradescope.skin.hint.other", type == null ? Component.literal(kind) : type.getDisplayName(), names) : Component.translatable("tradescope.skin.hint." + kind, names));
            });
            return ComponentUtils.formatList(texts, any ? between : Component.literal("; "), one -> one);
        }
    }

    /** What the window shows. */
    record Progress(long done, long all, Amount amount) {
        static final java.util.Comparator<Progress> ORDER = java.util.Comparator.comparingDouble(one -> (double) Math.min(one.done, one.all) / one.all);

        Component text() {
            return amount.progress(done, all);
        }
    }

    // ---------------------------------------------------------------- reading

    /** Every kind the game counts: the short name for its own ones, the whole one for those of mods. */
    static List<String> kinds() {
        List<String> kinds = new ArrayList<>();
        kinds.add(KILL);
        for (ResourceLocation id : BuiltInRegistries.STAT_TYPE.keySet()) kinds.add(name(id));
        return kinds;
    }

    private static String name(ResourceLocation id) {
        return id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? id.getPath() : id.toString();
    }

    /** Null: there is no such kind, or its mod is missing. */
    @Nullable
    static StatType<?> type(String kind) {
        ResourceLocation id = ResourceLocation.tryParse(kind.equals(KILL) ? KILLED : kind);
        return id == null ? null : BuiltInRegistries.STAT_TYPE.get(id);
    }

    /** Is this word one for the statistics? A name with a mod in front may be one of a mod that is missing. */
    static boolean isKind(String word) {
        return word.contains(":") || type(word) != null;
    }

    /** { "killed": "minecraft:zombie", "count": 10000 }, a list of them, or { "killed": { "minecraft:zombie": 10000, "minecraft:skeleton": 5000 } }. Throws with what is wrong. */
    static Group read(JsonObject json) {
        List<Goal> goals = new ArrayList<>();
        boolean counted = false;
        for (Map.Entry<String, JsonElement> one : json.entrySet()) {
            String kind = one.getKey();
            if (kind.equals(COUNT) || kind.equals(ANY)) continue;
            if (!isKind(kind)) throw new JsonSyntaxException("unlock: unknown word \"" + kind + "\", possible are advancement, " + String.join(", ", kinds()) + ", count and any");
            if (one.getValue().isJsonObject()) {
                for (Map.Entry<String, JsonElement> number : one.getValue().getAsJsonObject().entrySet()) goals.add(goal(kind, number.getKey(), number.getValue()));
                continue;
            }
            counted = true;
            for (String what : SkinFile.texts(one.getValue(), kind)) goals.add(goal(kind, what, json.get(COUNT)));
        }
        if (goals.isEmpty()) throw new JsonSyntaxException("unlock: there is nothing to count");
        if (json.has(COUNT) && !counted) throw new JsonSyntaxException("unlock: \"count\" does nothing beside numbers of their own");
        return new Group(List.copyOf(goals), GsonHelper.getAsBoolean(json, ANY, false));
    }

    private static Goal goal(String kind, String what, @Nullable JsonElement count) {
        Goal goal = of(kind, what, 1);
        try {
            return count == null ? goal : new Goal(goal.kind, goal.what, goal.stats, goal.amount().read(count));
        } catch (JsonSyntaxException e) {
            // Whether a name nobody knows counts a way or a time cannot be said. The name is what is wrong then, not the number.
            if (goal.stats.isEmpty()) return goal;
            throw new JsonSyntaxException("unlock: " + what + ": " + e.getMessage());
        }
    }

    /** By the names somebody has written. */
    static Goal of(String kind, String what, int count) {
        StatType<?> type = type(kind);
        return new Goal(kind.equals(KILL) ? KILLED : type == null ? kind : name(BuiltInRegistries.STAT_TYPE.getKey(type)), what, type == null ? List.of() : stats(type, what), count);
    }

    private static <T> List<Stat<?>> stats(StatType<T> type, String what) {
        Registry<T> registry = type.getRegistry();
        if (what.equals(MONSTERS) && type == Stats.ENTITY_KILLED) return BuiltInRegistries.ENTITY_TYPE.stream().filter(entity -> entity.getCategory() == MobCategory.MONSTER).<Stat<?>>map(Stats.ENTITY_KILLED::get).toList();
        ResourceLocation id = ResourceLocation.tryParse(what.startsWith("#") ? what.substring(1) : what);
        if (id == null) throw new JsonSyntaxException("unlock: \"" + what + "\" is no id");
        if (what.startsWith("#")) return registry.getTag(TagKey.create(registry.key(), id)).map(tag -> tag.stream().map(Holder::value).<Stat<?>>map(type::get).toList()).orElse(List.of());
        // Not the way with a default: an unknown block would be air, an unknown entity a pig
        return registry.getOptional(id).<List<Stat<?>>>map(value -> List.of(type.get(value))).orElse(List.of());
    }

    // ---------------------------------------------------------------- counting

    Amount amount() {
        return stats.isEmpty() ? Amount.NUMBER : Amount.of(stats.getFirst());
    }

    private boolean isSeveral() {
        return what.equals(MONSTERS) || what.startsWith("#");
    }

    /** What the game has counted, and for defeated creatures also those this player only helped with. */
    long value(ServerPlayer player) {
        long value = 0;
        for (Stat<?> stat : stats) value += player.getStats().getValue(stat);
        if (kind.equals(KILLED)) value += SkinUnlocks.helped(player, stats);
        return value;
    }

    boolean isMet(ServerPlayer player) {
        return !stats.isEmpty() && value(player) >= count;
    }

    // ---------------------------------------------------------------- words

    /** "Zombie (10,000)", only the name if one is enough. */
    private Component text() {
        return count == 1 ? name() : Component.translatable("tradescope.skin.hint.count", name(), amount().text(count));
    }

    /** What the game calls it. */
    Component name() {
        if (what.equals(MONSTERS) && kind.equals(KILLED)) return Component.translatable("tradescope.skin.hint.monsters");
        if (what.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.parse(what.substring(1));
            StatType<?> type = type(kind);
            String of = type == null ? "" : type.getRegistry().key().location().toShortLanguageKey();
            String plain = tag.getPath().substring(tag.getPath().lastIndexOf('/') + 1).replace('_', ' ');
            return Component.translatableWithFallback("tag." + of + "." + tag.toLanguageKey().replace('/', '.'), plain);
        }
        if (stats.isEmpty()) return Component.literal(what);
        return switch (stats.getFirst().getValue()) {
            case EntityType<?> entity -> entity.getDescription();
            case Block block -> block.getName();
            case Item item -> item.getDescription();
            case ResourceLocation custom -> Component.translatable(StallStatistics.nameOf(custom));
            default -> Component.literal(what);
        };
    }
}
