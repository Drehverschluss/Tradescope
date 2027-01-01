package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.Constants;
import com.mojang.serialization.Codec;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Mystery goods: an item nobody knows before it lies in the inventory of a player. What it becomes keeps a mark for ever, and no trader buys anything with that mark, otherwise
 * somebody would find the kind that brings more money than it costs.
 */
public final class Mystery {
    public static final ResourceLocation ITEM_ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "mystery_item"), DATA_ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "mystery"),
        LUCKY_ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "lucky");
    /** Registered by the loader as tradescope:mystery. */
    public static final DataComponentType<MysteryData> DATA = DataComponentType.<MysteryData>builder().persistent(MysteryData.CODEC).networkSynchronized(MysteryData.STREAM_CODEC).cacheEncoding().build();
    /**
     * The key in minecraft:custom_data that says: this very item came out of mystery goods. It lies there and not in a component of its own, because the game takes every component off an item it
     * does not know: after one start without Tradescope the mark would be gone for ever, and traders would buy the item.
     */
    public static final String MARK = Constants.MOD_ID + ":lucky";
    /** Registered by the loader as tradescope:lucky: the same mark in worlds from before the first release. Nothing gets it any more, see {@link #renew}. */
    public static final DataComponentType<Unit> LUCKY = DataComponentType.<Unit>builder().persistent(Codec.unit(Unit.INSTANCE)).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)).build();
    /** Set by the loader. */
    public static Item item;

    /** Whoever trades for mystery goods right now, and what for: another mod may want to hand out the same goods once more. */
    private record Buying(Player player, ItemStack goods) {}

    @Nullable
    private static Buying buying;

    private Mystery() {}

    public static boolean isMystery(ItemStack stack) {
        return item != null && stack.is(item);
    }

    /** Is this offer about something nobody knows yet? Such prices never change, whoever wants to give a discount. */
    public static boolean isSoldBy(MerchantOffer offer) {
        return isMystery(offer.getResult());
    }

    /** No trader takes this, in neither window: neither what came out of mystery goods, nor what is still closed. */
    public static boolean isRefused(ItemStack stack) {
        return isLucky(stack) || isMystery(stack);
    }

    /** Did it come out of mystery goods? */
    public static boolean isLucky(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains(MARK) || stack.has(LUCKY);
    }

    /** From now on this item came out of mystery goods. Whatever else other mods keep in the same place stays. */
    public static void mark(ItemStack stack) {
        if (stack.isEmpty()) return;
        stack.remove(LUCKY);
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(MARK)) CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(MARK, true));
    }

    /** Takes only the mark away. */
    public static void unmark(ItemStack stack) {
        stack.remove(LUCKY);
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null && data.contains(MARK)) CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(MARK));
    }

    /** Puts the mark where it is today if this item still has the old one. */
    public static void renew(ItemStack stack) {
        if (stack.has(LUCKY)) mark(stack);
    }

    /** The same item as if it had come from anywhere else. Only for comparing. */
    public static ItemStack unmarked(ItemStack stack) {
        ItemStack plain = stack.copy();
        unmark(plain);
        return plain;
    }

    /** Two items become one: the mark never gets lost that way. */
    public static ItemStack marked(ItemStack result, ItemStack... from) {
        for (ItemStack one : from) if (isLucky(one)) mark(result);
        return result;
    }

    /** Everybody hears about a trade that is paid already. If it was one for mystery goods, nobody hands out the same goods a second time. */
    public static <T> T whileBuying(Player player, MerchantOffer offer, Supplier<T> run) {
        Buying before = buying;
        buying = isSoldBy(offer) ? new Buying(player, offer.getResult()) : null;
        try {
            return run.get();
        } finally {
            buying = before;
        }
    }

    /** Does another mod double mystery goods right now? */
    public static boolean isDoubled(Player player, ItemStack stack) {
        return buying != null && buying.player == player && isMystery(stack) && ItemStack.isSameItemSameComponents(stack, buying.goods);
    }
}
