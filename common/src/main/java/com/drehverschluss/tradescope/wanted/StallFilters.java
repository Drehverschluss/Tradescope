package com.drehverschluss.tradescope.wanted;

import com.google.gson.JsonElement;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * What a player can ask for at a market stall. The same on both sides.
 *
 * @param on         false: every level can do everything, by a setting of the server or for operators in creative mode
 * @param level      of the stall
 * @param groups     the level that is needed for groups of items
 * @param everything the one for all items
 */
public record StallFilters(boolean on, int level, int groups, int everything) {
    private static final String GROUPS = "groups/", FOUND = "found/";
    /** Tags in the same folder that are no groups. */
    private static final Set<String> NO_GROUPS = Set.of("found/never", "found/ask_first", "found/ask_never");

    public static final StreamCodec<FriendlyByteBuf, StallFilters> STREAM_CODEC = StreamCodec.of((buffer, one) -> buffer.writeBoolean(one.on).writeVarInt(one.level).writeVarInt(one.groups).writeVarInt(one.everything),
        buffer -> new StallFilters(buffer.readBoolean(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));

    /** Is this item tag a group somebody can choose? */
    public static boolean isGroup(ResourceLocation tag) {
        return tag.getNamespace().equals("tradescope") && (tag.getPath().startsWith(GROUPS) || tag.getPath().startsWith(FOUND)) && !NO_GROUPS.contains(tag.getPath());
    }

    /** Only what somebody has given a name: a player cannot do anything with the names files have for mods. */
    public static boolean isForPlayers(Property property) {
        return property.name() != null;
    }

    public boolean isOpen(int needed) {
        return !on || needed <= level;
    }

    /** @param match as it is written */
    public int needed(String match) {
        return match.equals(Wanted.EVERYTHING) ? everything : match.startsWith("#") ? groups : 1;
    }

    public static int needed(Property property, Condition condition) {
        return property.stallLevel().of(condition);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("tradescope.stall.wish." + key, args);
    }

    /** Why this stall cannot ask for it yet, null if it can. */
    @Nullable
    public Component tooHigh(Wanted wanted) {
        if (!isOpen(needed(wanted.match()))) return text("level", wanted.group(), needed(wanted.match()));
        for (Wanted.Asked one : wanted.asked()) if (!isOpen(needed(one.property(), one.condition()))) return text("level", one.property().title(), needed(one.property(), one.condition()));
        return null;
    }

    /** Something this server has taken out of its lists. Merchants go on asking for it, players cannot. Null if there is nothing of that. */
    @Nullable
    public static Component hidden(Wanted wanted, PropertySet set) {
        for (Wanted.Asked one : wanted.asked()) {
            Component name = hidden(one.property(), one.condition(), set);
            if (name != null) return name;
        }
        return null;
    }

    @Nullable
    public static Component hidden(Property property, Condition condition, PropertySet set) {
        Set<String> hidden = set.hidden().getOrDefault(property.key(), Set.of());
        if (hidden.isEmpty()) return null;
        return names(condition).filter(name -> hidden.contains(property.shortNames() ? Property.shortName(name) : property.builtIn() == Property.BuiltIn.ATTRIBUTES ? AttributeValues.attribute(name) : name)).findFirst().map(name -> text("hidden", Rarities.withoutBrackets(property.nameOf(name)))).orElse(null);
    }

    /** The level a single condition needs, as it is written. 1 if it cannot be read. */
    public static int needed(String key, JsonElement written, PropertySet set) {
        Property property = set.find(key);
        try {
            return property == null ? 1 : needed(property, Condition.read(written, key, property, set));
        } catch (WantedException e) {
            return 1;
        }
    }

    @Nullable
    public static Component hidden(String key, JsonElement written, PropertySet set) {
        Property property = set.find(key);
        try {
            return property == null ? null : hidden(property, Condition.read(written, key, property, set), set);
        } catch (WantedException e) {
            return null;
        }
    }

    /** Every entry a condition mentions. */
    private static Stream<String> names(Condition condition) {
        return switch (condition) {
            case Condition.Exactly exactly -> exactly.names().stream();
            case Condition.AtLeast least -> least.of().stream().flatMap(StallFilters::names);
            case Condition.Parts parts -> parts.all().entrySet().stream().map(Map.Entry::getKey);
            case Condition.None none -> Stream.empty();
            case Condition.Is is -> Stream.empty();
            case Condition.Filter filter -> Stream.empty();
        };
    }
}
