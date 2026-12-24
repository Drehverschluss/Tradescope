package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.trade.SlotUse;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * Items out of one slot, as the client names them.
 *
 * @param use   the slot, the number and the item the player has seen there
 * @param exact false if the item has too much data for a packet to the server (a box full of books): then only its type is named. The
 *              player sees what the server makes of it before anything can be confirmed.
 */
public record OfferedItem(SlotUse use, boolean exact) {
    public static final StreamCodec<RegistryFriendlyByteBuf, OfferedItem> STREAM_CODEC = StreamCodec.composite(SlotUse.STREAM_CODEC, OfferedItem::use, ByteBufCodecs.BOOL, OfferedItem::exact, OfferedItem::new);

    /** Packets to the server may have 32 KiB. */
    private static final int MOST_DATA = 24_000;

    @SuppressWarnings("deprecation") // NeoForge deprecates the vanilla constructor, common has no other
    public static List<OfferedItem> of(List<SlotUse> offer, RegistryAccess registries) {
        List<OfferedItem> items = new ArrayList<>();
        int size = 0;
        for (SlotUse use : offer) {
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
            SlotUse.STREAM_CODEC.encode(buffer, use);
            boolean fits = size + buffer.readableBytes() <= MOST_DATA;
            if (fits) size += buffer.readableBytes();
            items.add(fits ? new OfferedItem(use, true) : new OfferedItem(new SlotUse(use.slot(), use.count(), new ItemStack(use.item().getItem())), false));
            buffer.release();
        }
        return items;
    }
}
