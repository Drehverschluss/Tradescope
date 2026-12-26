package com.drehverschluss.tradescope.wanted;

import com.mojang.serialization.DynamicOps;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

/**
 * All properties that can be used at the moment. It never changes, after /reload there is another one.
 *
 * @param all     by key
 * @param missing properties of mods that are not there, with the name of the mod: whatever asks about them is left out without a message
 * @param hidden  entries nobody has to choose from, by property: they still count wherever they are written
 * @param ops     for reading and writing data that belongs to the world, like enchantments
 */
public record PropertySet(Map<String, Property> all, Map<String, String> missing, Map<String, Set<String>> hidden, HolderLookup.Provider registries, DynamicOps<Tag> ops) {
    static final PropertySet NOTHING = new PropertySet(Map.of(), Map.of(), Map.of(), RegistryAccess.EMPTY, NbtOps.INSTANCE);

    public static PropertySet of(Map<String, Property> all, Map<String, String> missing, Map<String, Set<String>> hidden, HolderLookup.Provider registries) {
        return new PropertySet(Map.copyOf(all), Map.copyOf(missing), Map.copyOf(hidden), registries, registries.createSerializationContext(NbtOps.INSTANCE));
    }

    public List<Property> sorted() {
        return all.values().stream().sorted(java.util.Comparator.comparing(Property::key)).toList();
    }

    /** By the name of its file, or by the name of a data component. */
    @Nullable
    public Property find(String key) {
        Property property = all.get(key);
        if (property != null) return property;
        ResourceLocation id = key.contains(":") ? ResourceLocation.tryParse(key) : null;
        return id != null && BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(id) ? Property.raw(id) : null;
    }

    Set<String> keys() {
        return all.keySet();
    }
}
