package com.drehverschluss.tradescope.mystery;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * A copy of everything the server knows about what mystery goods are made of. It only goes to somebody who may change them, so the window can work it out in the same way.
 *
 * @param kinds   the items of each kind
 * @param tiers   how good each item is, without those nobody has said anything about
 * @param never   items that never come out of anything
 * @param books   the enchantments of each kind of books
 * @param parents goods the ones in the window are made of, as they are written down
 * @param starts  what Tradescope or a data pack makes out of a kind: without wooden swords, for example
 */
public record MysteryTables(Map<ResourceLocation, List<Item>> kinds, Map<Item, Integer> tiers, Set<Item> never, Map<ResourceLocation, List<ResourceLocation>> books, Map<ResourceLocation, String> parents, Map<ResourceLocation, String> starts) {
    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);
    public static final StreamCodec<RegistryFriendlyByteBuf, MysteryTables> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ITEM.apply(ByteBufCodecs.list())), MysteryTables::kinds, ByteBufCodecs.map(HashMap::new, ITEM, ByteBufCodecs.VAR_INT), MysteryTables::tiers,
        ITEM.apply(ByteBufCodecs.<RegistryFriendlyByteBuf, Item, Set<Item>>collection(HashSet::new)), MysteryTables::never, ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list())), MysteryTables::books,
        ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.STRING_UTF8), MysteryTables::parents, ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.STRING_UTF8), MysteryTables::starts, MysteryTables::new);

    /** @param json the goods the window is about, null for new ones */
    static MysteryTables of(HolderLookup.Provider registries, @Nullable JsonObject json) {
        Map<ResourceLocation, List<Item>> kinds = new TreeMap<>();
        Map<Item, Integer> tiers = new HashMap<>();
        Set<Item> never = new HashSet<>();
        BuiltInRegistries.ITEM.getTags().forEach(tag -> {
            ResourceLocation id = tag.getFirst().location();
            if (!MysterySource.isSecret(id)) return;
            List<Item> items = MysteryFiles.SERVER.items(id);
            if (id.equals(MysterySource.NEVER)) never.addAll(items);
            else if (id.getPath().startsWith(MysterySource.KINDS)) kinds.put(id, items);
            for (Item item : items) if (MysteryFiles.SERVER.tier(item) > 0) tiers.put(item, MysteryFiles.SERVER.tier(item));
        });
        Map<ResourceLocation, List<ResourceLocation>> books = new TreeMap<>();
        registries.lookupOrThrow(Registries.ENCHANTMENT).listTagIds().map(tag -> tag.location()).filter(id -> MysterySource.isSecret(id) && id.getPath().startsWith(MysterySource.KINDS))
            .forEach(id -> books.put(id, MysteryFiles.SERVER.enchantments(id, registries).stream().map(one -> ResourceLocation.parse(one.getRegisteredName())).toList()));
        Map<ResourceLocation, String> parents = new HashMap<>(), starts = new HashMap<>();
        for (JsonObject at = json; at != null && at.get("template") instanceof JsonPrimitive name && ResourceLocation.tryParse(name.getAsString()) instanceof ResourceLocation id && !parents.containsKey(id); at = MysteryFiles.written(id)) {
            if (MysteryFiles.written(id) == null) break;
            parents.put(id, MysteryFiles.written(id).toString());
        }
        new TreeMap<>(MysteryFiles.shipped()).values().forEach(one -> {
            for (String key : List.of("kind", "enchantments")) {
                ResourceLocation kind = one.get(key) instanceof JsonPrimitive name ? ResourceLocation.tryParse(name.getAsString().replaceFirst("^#", "")) : null;
                if (kind == null) continue;
                JsonObject start = new JsonObject();
                for (String part : List.of(key, "add", "remove")) if (one.has(part)) start.add(part, one.get(part));
                starts.putIfAbsent(kind, start.toString());
            }
        });
        return new MysteryTables(kinds, tiers, never, books, parents, starts);
    }

    /** The same answers the server would get. @param odds for everybody, as they are in the window */
    public MysterySource source(HolderLookup.Provider registries, java.util.function.Supplier<Odds> odds) {
        return new MysterySource() {
            private final List<ResourceLocation> open = new ArrayList<>();

            @Override
            public List<Item> items(ResourceLocation tag) {
                return kinds.containsKey(tag) ? kinds.get(tag) : MysterySource.super.items(tag);
            }

            @Override
            public int tier(Item item) {
                return tiers.getOrDefault(item, 0);
            }

            @Override
            public boolean isNever(net.minecraft.world.item.ItemStack stack) {
                return stack.isEmpty() || Mystery.isMystery(stack) || never.contains(stack.getItem());
            }

            @Override
            public List<Holder<Enchantment>> enchantments(ResourceLocation tag, HolderLookup.Provider registries) {
                if (!books.containsKey(tag)) return MysterySource.super.enchantments(tag, registries);
                var all = registries.lookupOrThrow(Registries.ENCHANTMENT);
                return books.get(tag).stream().flatMap(name -> all.get(ResourceKey.create(Registries.ENCHANTMENT, name)).stream()).<Holder<Enchantment>>map(one -> one).toList();
            }

            @Override
            public MysteryGoods template(ResourceLocation id) {
                if (!parents.containsKey(id) || open.contains(id)) return null;
                open.add(id);
                try {
                    return MysteryGoods.read(JsonParser.parseString(parents.get(id)).getAsJsonObject(), registries, this, true, (place, problem) -> {});
                } catch (MysteryGoods.Refused e) {
                    return null;
                } finally {
                    open.remove(id);
                }
            }

            @Override
            public Odds odds() {
                return odds.get();
            }
        };
    }
}
