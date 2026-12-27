package com.drehverschluss.tradescope.value;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Kinds of found items that can be in demand: every item tag in a folder "demand", whoever has made it. Server thread only. */
public final class DemandKinds {
    private static final String FOLDER = "demand/";
    private static final Map<ResourceLocation, List<ResourceLocation>> KNOWN = new HashMap<>();
    private static int version = -1;

    private DemandKinds() {}

    /** Those with anything in them this merchant buys, by name. None if there is no mod that gives items a rarity: more for the rarity would be nothing then. */
    public static List<ResourceLocation> of(@Nullable ResourceLocation trader) {
        if (trader == null || !Values.isReady()) return List.of();
        if (version != Values.version()) KNOWN.clear();
        version = Values.version();
        return KNOWN.computeIfAbsent(trader, DemandKinds::find);
    }

    private static List<ResourceLocation> find(ResourceLocation trader) {
        List<TagKey<Item>> bought = Values.kinds(trader);
        if (bought.isEmpty() || !Values.knowsRarities()) return List.of();
        return BuiltInRegistries.ITEM.getTags().filter(tag -> tag.getFirst().location().getPath().startsWith(FOLDER))
            .filter(tag -> tag.getSecond().stream().map(Holder::value).map(ItemStack::new).anyMatch(stack -> bought.stream().anyMatch(stack::is) && FoundItems.price(stack) != null))
            .map(tag -> tag.getFirst().location()).sorted().toList();
    }
}
