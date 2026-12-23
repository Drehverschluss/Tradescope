package com.drehverschluss.tradescope.trade;

import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * One offer on the table.
 *
 * @param offer  position in the list of the merchant
 * @param pieces amount in pieces, not in bundles (see {@link OfferTerms#bundle})
 * @param costA  first price as the client saw it
 * @param costB  second price as the client saw it, may be empty
 * @param result goods as the client saw them
 * @param slots  where the items come from: first cost, then second cost. Money is not listed, the server collects it.
 */
public record TradeLine(int offer, int pieces, ItemStack costA, ItemStack costB, ItemStack result, List<SlotUse> slots) {
    /** Both costs may use every slot. */
    private static final int MAX_SLOTS = Inventory.INVENTORY_SIZE * 2;

    public static final StreamCodec<RegistryFriendlyByteBuf, TradeLine> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, TradeLine::offer, ByteBufCodecs.VAR_INT, TradeLine::pieces,
        ItemStack.OPTIONAL_STREAM_CODEC, TradeLine::costA, ItemStack.OPTIONAL_STREAM_CODEC, TradeLine::costB, ItemStack.OPTIONAL_STREAM_CODEC, TradeLine::result,
        SlotUse.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_SLOTS)), TradeLine::slots, TradeLine::new);

    /** A line for an offer as it is now. */
    public static TradeLine of(int index, MerchantOffer offer, int pieces, List<SlotUse> slots) {
        return new TradeLine(index, pieces, offer.getCostA(), offer.getCostB().copy(), offer.getResult().copy(), List.copyOf(slots));
    }

    /** Is the offer still the one the client saw? */
    public boolean matches(MerchantOffer now, RegistryAccess registries) {
        return same(costA, now.getCostA(), registries) && same(costB, now.getCostB(), registries) && same(result, now.getResult(), registries);
    }

    /** Some mods have components that are not equal to themselves after a trip over the network: compare what is sent then. */
    private static boolean same(ItemStack seen, ItemStack now, RegistryAccess registries) {
        if (ItemStack.matches(seen, now)) return true;
        return ItemStack.isSameItem(seen, now) && seen.getCount() == now.getCount() && encode(seen, registries).equals(encode(now, registries));
    }

    @SuppressWarnings("deprecation") // NeoForge deprecates the vanilla constructor, common has no other
    private static RegistryFriendlyByteBuf encode(ItemStack stack, RegistryAccess registries) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, stack);
        return buffer;
    }
}
