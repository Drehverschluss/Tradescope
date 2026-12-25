package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client: the item of one row, before the first list that names its mark. A box full of books can be large, so every item has a packet of its own and is only sent
 * once to each open window, however often the stock changes.
 */
public record StallItem(int containerId, long mark, ItemStack item) implements CustomPacketPayload {
    public static final Type<StallItem> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_item"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallItem> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, StallItem::containerId, ByteBufCodecs.VAR_LONG, StallItem::mark, ItemStack.STREAM_CODEC, StallItem::item, StallItem::new);

    @Override
    public Type<StallItem> type() {
        return TYPE;
    }
}
