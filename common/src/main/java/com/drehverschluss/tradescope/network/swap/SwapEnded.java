package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.swap.SwapEnd;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the trade is over, the window closes.
 *
 * @param own the player who gets this is the reason
 */
public record SwapEnded(int swap, SwapEnd reason, boolean own) implements CustomPacketPayload {
    public static final Type<SwapEnded> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_ended"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapEnded> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SwapEnded::swap, SwapEnd.STREAM_CODEC, SwapEnded::reason, ByteBufCodecs.BOOL, SwapEnded::own, SwapEnded::new);

    @Override
    public Type<SwapEnded> type() {
        return TYPE;
    }
}
