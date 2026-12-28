package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.value.Rarity;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** What there is to make mystery goods of. The server asks its tags, and whoever edits a trader has got a copy of them: clients never get these tags by themselves. */
public interface MysterySource {
    /** All kinds stand in this folder, for items and for enchantments. */
    String KINDS = "random/";
    ResourceLocation NEVER = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "never_random");

    /** Tags the server keeps to itself. */
    static boolean isSecret(ResourceLocation tag) {
        return tag.getNamespace().equals(Constants.MOD_ID) && (tag.getPath().startsWith("random") || tag.equals(NEVER));
    }

    static boolean isKind(ResourceLocation tag) {
        return tag.getNamespace().equals(Constants.MOD_ID) && tag.getPath().startsWith(KINDS);
    }

    static ResourceLocation tierTag(int tier) {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "random_tier/" + tier);
    }

    /** In a lasting order, empty if there is no such tag. */
    default List<Item> items(ResourceLocation tag) {
        return BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, tag)).map(all -> all.stream().sorted(Comparator.comparing(Holder::getRegisteredName)).map(Holder::value).toList()).orElse(List.of());
    }

    default boolean isIn(ResourceLocation tag, Item item) {
        return item.builtInRegistryHolder().is(TagKey.create(Registries.ITEM, tag));
    }

    /** The same for enchantments. */
    default List<Holder<Enchantment>> enchantments(ResourceLocation tag, HolderLookup.Provider registries) {
        return registries.lookupOrThrow(Registries.ENCHANTMENT).get(TagKey.create(Registries.ENCHANTMENT, tag)).map(all -> all.stream().sorted(Comparator.comparing(Holder::getRegisteredName)).toList()).orElse(List.of());
    }

    /** Null if there is none with this name. */
    @Nullable
    MysteryGoods template(ResourceLocation id);

    /** The mod a template has nothing to offer without, null if that is not why it is not there. */
    @Nullable
    default String missing(ResourceLocation template) {
        return null;
    }

    /** Who has a say on the server. */
    default MysteryMods mods() {
        return MysteryFiles.mods();
    }

    /** How likely everything is for everybody. */
    Odds odds();

    /** What the tags say about how good an item is, 0 if they say nothing. */
    default int known(Item item) {
        for (int tier = Odds.MOST_TIERS; tier > 0; tier--) if (isIn(tierTag(tier), item)) return tier;
        return 0;
    }

    /**
     * How good an item is, from 1 to {@link Odds#MOST_TIERS}: a kind says what something is, never how good. 0 if no tag has said it, then it does not come into anything by itself. With RarityCore only that mod
     * says how good, the tags just that somebody knows the item.
     */
    default int tier(Item item) {
        int known = known(item);
        return known == 0 || !mods().rarity() ? known : level(new ItemStack(item), known);
    }

    /**
     * The same for an item of this kind. Tradescope only takes what somebody has said something about out of the tags of other mods, but what a pack has put into the tag of a kind itself always counts.
     */
    default int tier(ResourceLocation kind, Item item) {
        int tier = tier(item);
        return tier == 0 && MysteryFiles.isChosen(kind, item) ? guessTier(new ItemStack(item)) : tier;
    }

    private static int level(ItemStack stack, int otherwise) {
        int level = Rarity.shown(stack);
        return level < 1 ? otherwise : Math.min(level, Odds.MOST_TIERS);
    }

    /** For something a pack has put in by hand without saying how good it is: the rarity the item has itself. With RarityCore always exactly what it says about this very item. */
    default int guessTier(ItemStack stack) {
        int tier = known(stack.getItem()), usual = tier > 0 ? tier : Math.min(stack.getRarity().ordinal(), 3) + 1;
        return mods().rarity() ? level(stack, usual) : usual;
    }

    /** Never comes out of anything, whoever has put it in. */
    default boolean isNever(ItemStack stack) {
        return stack.isEmpty() || Mystery.isMystery(stack) || isIn(NEVER, stack.getItem());
    }
}
