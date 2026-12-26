package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.trader.TraderFileReader.Rejected;
import com.drehverschluss.tradescope.wanted.ClientProperties;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import java.util.IdentityHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Reads what stands in the editor in the same way as the files themselves. Works on both sides; the client does not check advancements. */
public final class DraftReader {
    private DraftReader() {}

    /**
     * @param entries  the usable entries, by the very object they were written in
     * @param rejected why the others are not used, in the same way
     */
    public record Reading(Map<JsonElement, TraderEntry> entries, Map<JsonElement, Component> rejected) {}

    public static Reading read(HolderLookup.Provider registries, JsonObject file) {
        TraderFileReader reader = new TraderFileReader("", registries, ClientProperties.current(), id -> true, new Report());
        TraderFile read = reader.read(file);
        Map<JsonElement, TraderEntry> entries = new IdentityHashMap<>();
        if (read != null) read.entries().values().forEach(entry -> entries.put(entry.raw(), entry));
        Map<JsonElement, Component> rejected = new IdentityHashMap<>();
        for (Rejected one : reader.rejected()) rejected.put(one.json(), one.message().component());
        return new Reading(entries, rejected);
    }

    /** Does the name of the entry come from its price and count, because the same item is in the list twice? */
    public static Reading readEntry(HolderLookup.Provider registries, ResourceLocation trader, JsonElement entry, boolean buys) {
        JsonObject file = new JsonObject(), pools = new JsonObject(), pool = new JsonObject();
        JsonArray list = new JsonArray();
        list.add(entry);
        pool.add(buys ? "buys" : "sells", list);
        pools.add("1", pool);
        file.addProperty("trader", trader.toString());
        file.add(Traders.isProfession(trader) ? "levels" : "groups", pools);
        return read(registries, file);
    }

    public static boolean hasLevels(ResourceLocation trader) {
        return Traders.isProfession(trader);
    }

    /**
     * Writes an item without its count into an entry or an "extra". Data stands there as JSON if that says exactly the same, and
     * otherwise like in /give, which also keeps the kinds of numbers in the data of other mods.
     *
     * @return false if this item cannot be written, then nothing has changed
     */
    public static boolean writeItem(HolderLookup.Provider registries, ItemStack stack, JsonObject into) {
        String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        DataComponentPatch data = stack.getComponentsPatch();
        JsonElement components = null;
        if (!data.isEmpty()) {
            var ops = registries.createSerializationContext(JsonOps.INSTANCE);
            components = DataComponentPatch.CODEC.encodeStart(ops, data).result().filter(json -> DataComponentPatch.CODEC.parse(ops, json).result().filter(data::equals).isPresent()).orElse(null);
            if (components == null) {
                name = new ItemInput(stack.getItemHolder(), data).serialize(registries);
                if (!data.equals(readItem(registries, name))) return false;
            }
        }
        into.remove("components");
        into.addProperty("item", name);
        if (components != null) into.add("components", components);
        return true;
    }

    @Nullable
    private static DataComponentPatch readItem(HolderLookup.Provider registries, String text) {
        try {
            return new net.minecraft.commands.arguments.item.ItemParser(registries).parse(new com.mojang.brigadier.StringReader(text)).components();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return null;
        }
    }

    /** The word for the chance or its number, normal if there is none. */
    public static String chance(JsonObject entry) {
        Integer weight = TraderFileReader.weight(entry.get("chance"));
        return weight == null || !entry.has("chance") ? "normal" : entry.get("chance").getAsJsonPrimitive().isNumber() ? "" + weight : entry.get("chance").getAsString();
    }

    public static int defaultLimit(boolean buys) {
        return TraderFileReader.Defaults.limit(buys);
    }
}
