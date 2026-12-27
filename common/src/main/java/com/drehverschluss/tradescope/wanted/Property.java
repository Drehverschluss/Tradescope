package com.drehverschluss.tradescope.wanted;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Something items can be asked about, see docs/properties.md. It comes from a small file, so nothing here knows any mod. Without a file the name of a data component does as
 * well.
 *
 * @param key        the name of the file, or the one of the component
 * @param components where it stands, everything that is there counts together
 * @param path       the way to the value inside of the component. A list and not one text, because a name can have a dot in it
 * @param builtIn    does not stand in a component, null for all others
 * @param known      every name there is, sorted; empty if nobody knows
 * @param text       pattern for the translation key of a name: %s is all of it, %n the mod, %p the rest with dots; null: there is none
 * @param names      single names of its own
 * @param numbers    do the numbers behind the names mean anything?
 * @param several    an item can have more than one of the names
 * @param shortNames the names come from files in data packs, the last part is enough to say which ones are meant
 * @param name       what it is called, text or translation key
 * @param hint       one more sentence about it, text or translation key
 * @param kinds      items it fits, empty: all of them
 * @param order      smaller numbers come first in a window
 * @param stallLevel the levels a market stall needs for it
 */
public record Property(String key, List<ResourceLocation> components, List<String> path, @Nullable BuiltIn builtIn, List<String> known, @Nullable String text, Map<String, String> names, boolean numbers, boolean several, boolean shortNames,
                       @Nullable String name, @Nullable String hint, List<String> kinds, int order, StallLevel stallLevel) {
    static final int USUAL_ORDER = 100;
    public enum BuiltIn {
        /** What is left in percent. */
        DURABILITY,
        /** What RarityCore shows for this very item, without it the rarity of Apotheosis. */
        RARITY,
        /** Attack damage, armor and all other attributes. */
        ATTRIBUTES,
        /** A smart filter of FTB Filter System. It looks at the whole item and not at a value. */
        FTB_FILTER
    }

    private static final StreamCodec<io.netty.buffer.ByteBuf, Map<String, String>> NAMES = ByteBufCodecs.map(java.util.HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8);
    public static final StreamCodec<FriendlyByteBuf, Property> STREAM_CODEC = StreamCodec.of((buffer, one) -> {
        buffer.writeUtf(one.key).writeCollection(one.components, FriendlyByteBuf::writeResourceLocation);
        buffer.writeCollection(one.path, FriendlyByteBuf::writeUtf);
        buffer.writeVarInt(one.builtIn == null ? 0 : one.builtIn.ordinal() + 1).writeCollection(one.known, FriendlyByteBuf::writeUtf);
        buffer.writeNullable(one.text, FriendlyByteBuf::writeUtf);
        NAMES.encode(buffer, one.names);
        buffer.writeBoolean(one.numbers).writeBoolean(one.several).writeBoolean(one.shortNames);
        buffer.writeNullable(one.name, FriendlyByteBuf::writeUtf);
        buffer.writeNullable(one.hint, FriendlyByteBuf::writeUtf);
        buffer.writeCollection(one.kinds, FriendlyByteBuf::writeUtf);
        buffer.writeVarInt(one.order);
        StallLevel.STREAM_CODEC.encode(buffer, one.stallLevel);
    }, buffer -> new Property(buffer.readUtf(), buffer.readList(FriendlyByteBuf::readResourceLocation), buffer.readList(FriendlyByteBuf::readUtf), builtIn(buffer.readVarInt()), buffer.readList(FriendlyByteBuf::readUtf), buffer.readNullable(FriendlyByteBuf::readUtf),
        NAMES.decode(buffer), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readNullable(FriendlyByteBuf::readUtf), buffer.readNullable(FriendlyByteBuf::readUtf), buffer.readList(FriendlyByteBuf::readUtf), buffer.readVarInt(), StallLevel.STREAM_CODEC.decode(buffer)));

    @Nullable
    private static BuiltIn builtIn(int number) {
        return number < 1 || number > BuiltIn.values().length ? null : BuiltIn.values()[number - 1];
    }

    /** Only the name of a data component. */
    static Property raw(ResourceLocation component) {
        return new Property(component.toString(), List.of(component), List.of(), null, List.of(), null, Map.of(), true, false, false, null, null, List.of(), USUAL_ORDER, StallLevel.FIRST);
    }

    /** The same with everything that can be chosen, for a window. */
    public Property withNames(List<String> known, @Nullable String text, Map<String, String> names) {
        return new Property(key, components, path, builtIn, known, text, names, numbers, several, false, name, hint, kinds, order, stallLevel);
    }

    public boolean isDurability() {
        return builtIn == BuiltIn.DURABILITY;
    }

    public boolean isFilter() {
        return builtIn == BuiltIn.FTB_FILTER;
    }

    /** Just the name of a component, nobody has written a file for it. */
    public boolean isRaw() {
        return name == null && builtIn == null && key.indexOf(':') >= 0;
    }

    /** The last part of a name: "vampiric" of "apotheosis:melee/attribute/vampiric". */
    public static String shortName(String entry) {
        return entry.substring(Math.max(entry.lastIndexOf(':'), entry.lastIndexOf('/')) + 1);
    }

    /** What somebody can choose from, by the name that is written down, and everything each of them stands for. */
    public Map<String, List<String>> entries() {
        Map<String, List<String>> entries = new java.util.TreeMap<>();
        for (String one : known) entries.computeIfAbsent(shortNames ? shortName(one) : one, all -> new java.util.ArrayList<>()).add(one);
        return entries;
    }

    @Nullable
    public Value read(ItemStack stack, PropertySet set) {
        if (builtIn == BuiltIn.DURABILITY) return new Value.Num(durability(stack));
        if (builtIn == BuiltIn.RARITY) return rarity(stack, set);
        if (builtIn == BuiltIn.ATTRIBUTES) return AttributeValues.of(stack);
        if (builtIn == BuiltIn.FTB_FILTER) return null;
        List<Value> found = components.stream().map(id -> read(stack, BuiltInRegistries.DATA_COMPONENT_TYPE.get(id), set)).filter(Objects::nonNull).toList();
        Value value = Value.merged(found);
        return value == null || numbers ? value : value.withoutNumbers();
    }

    @Nullable
    private Value read(ItemStack stack, @Nullable DataComponentType<?> type, PropertySet set) {
        return type == null ? null : Value.of(stack, type, path, set.ops());
    }

    /** Whole percent, rounded down. 0 only means broken and 100 only means nothing is missing. What cannot wear out is always as good as new. */
    static int durability(ItemStack stack) {
        if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) return 100;
        int left = Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
        return left == 0 ? 0 : Math.max(1, (int) (left * 100L / stack.getMaxDamage()));
    }

    @Nullable
    private static Value rarity(ItemStack stack, PropertySet set) {
        String name = Rarities.of(stack, set);
        return name == null ? null : new Value.Names(List.of(new Value.Name(name, null)));
    }

    // ---------------------------------------------------------------- texts

    /** Also readable for clients that do not have the text. */
    public Component title() {
        return name == null ? Component.literal(key) : Component.translatable(name);
    }

    public Component nameOf(String entry) {
        if (builtIn == BuiltIn.ATTRIBUTES) return AttributeValues.name(entry);
        String own = names.get(entry);
        if (own != null) return Component.translatable(own);
        if (builtIn == BuiltIn.RARITY) return Rarities.name(entry);
        if (text == null) return Component.literal(shortNames ? readable(entry) : entry);
        ResourceLocation id = ResourceLocation.tryParse(entry);
        String from = id == null ? "" : id.getNamespace(), rest = id == null ? entry : id.getPath().replace('/', '.');
        return Component.translatableWithFallback(text.replace("%s", entry).replace("%n", from).replace("%p", rest), readable(entry));
    }

    /** "minecraft:strong_healing" becomes "Strong Healing". */
    static String readable(String entry) {
        String last = shortName(entry);
        StringBuilder out = new StringBuilder();
        for (String word : last.split("_")) if (!word.isEmpty()) out.append(out.isEmpty() ? "" : " ").append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        return out.toString();
    }
}
