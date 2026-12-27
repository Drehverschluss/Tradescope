package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the owner has clicked the message away. What has come after it stays.
 *
 * @param number the last {@link StallMessages#number} the player has seen
 */
public record StallMessagesSeen(int number) implements CustomPacketPayload {
    public static final Type<StallMessagesSeen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_messages_seen"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallMessagesSeen> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, StallMessagesSeen::number, StallMessagesSeen::new);

    @Override
    public Type<StallMessagesSeen> type() {
        return TYPE;
    }
}
