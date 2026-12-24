package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the player has closed the window.
 */
public record SwapLeave(int swap) implements CustomPacketPayload {
    public static final Type<SwapLeave> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_leave"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapLeave> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, SwapLeave::swap, SwapLeave::new);

    @Override
    public Type<SwapLeave> type() {
        return TYPE;
    }
}
