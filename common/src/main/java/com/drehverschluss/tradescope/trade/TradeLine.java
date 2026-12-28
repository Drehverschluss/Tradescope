package com.drehverschluss.tradescope.trade;

import io.netty.buffer.ByteBuf;
import java.util.Optional;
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
 * @param price  with coins the exact price as the client saw it, 0 if the items say it; empty if nobody has said it
 * @param slots  where the items come from: first cost, then second cost. Money is not listed, the server collects it.
 */
public record TradeLine(int offer, int pieces, ItemStack costA, ItemStack costB, ItemStack result, Optional<Fraction> price, List<SlotUse> slots) {
    /** Both costs may use every slot. */
    private static final int MAX_SLOTS = Inventory.INVENTORY_SIZE * 2;

    private static final StreamCodec<RegistryFriendlyByteBuf, List<SlotUse>> SLOTS = SlotUse.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_SLOTS));
    private static final StreamCodec<ByteBuf, Optional<Fraction>> PRICE = ByteBufCodecs.optional(Fraction.STREAM_CODEC);
    public static final StreamCodec<RegistryFriendlyByteBuf, TradeLine> STREAM_CODEC = StreamCodec.ofMember(TradeLine::write, TradeLine::read);

    public TradeLine(int offer, int pieces, ItemStack costA, ItemStack costB, ItemStack result, List<SlotUse> slots) {
        this(offer, pieces, costA, costB, result, Optional.empty(), slots);
    }

    private static TradeLine read(RegistryFriendlyByteBuf buffer) {
        return new TradeLine(buffer.readVarInt(), buffer.readVarInt(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer),
            PRICE.decode(buffer), SLOTS.decode(buffer));
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(offer).writeVarInt(pieces);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, costA);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, costB);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, result);
        PRICE.encode(buffer, price);
        SLOTS.encode(buffer, slots);
    }

    private static Optional<Fraction> price(MerchantOffer offer) {
        return !Currency.current().hasPurse() ? Optional.empty() : Optional.of(ExactPrice.of(offer) instanceof ExactPrice exact ? exact.now() : Fraction.ZERO);
    }

    /** A line for an offer as it is now. */
    public static TradeLine of(int index, MerchantOffer offer, int pieces, List<SlotUse> slots) {
        return new TradeLine(index, pieces, offer.getCostA(), offer.getCostB().copy(), offer.getResult().copy(), price(offer), List.copyOf(slots));
    }

    /** Is the offer still the one the client saw? */
    public boolean matches(MerchantOffer now, RegistryAccess registries) {
        if (price.isPresent() && !price.equals(price(now))) return false;
        return same(costA, now.getCostA(), registries) && same(costB, now.getCostB(), registries) && same(result, now.getResult(), registries);
    }

    /** Some mods have components that are not equal to themselves after a trip over the network: compare what is sent then. */
    static boolean same(ItemStack seen, ItemStack now, RegistryAccess registries) {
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
