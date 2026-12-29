package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: which items of the own inventory cannot go to another player, because they are boxes with something in them. What is in them is not said.
 *
 * @param containerId the open menu, 0 for a trade between players
 * @param slots       one bit for each of the 36 slots, and one behind them for the item at the mouse
 */
public record LockedSlots(int containerId, long slots) implements CustomPacketPayload {
    public static final Type<LockedSlots> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "locked_slots"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LockedSlots> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, LockedSlots::containerId, ByteBufCodecs.VAR_LONG, LockedSlots::slots, LockedSlots::new);

    @Override
    public Type<LockedSlots> type() {
        return TYPE;
    }
}
