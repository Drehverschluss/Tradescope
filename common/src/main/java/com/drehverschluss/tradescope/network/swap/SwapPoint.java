package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the player means the item in this slot of the other inventory. Which one that is, only the server says.
 */
public record SwapPoint(int swap, int slot) implements CustomPacketPayload {
    public static final Type<SwapPoint> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_point"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapPoint> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, SwapPoint::swap, ByteBufCodecs.VAR_INT, SwapPoint::slot, SwapPoint::new);

    @Override
    public Type<SwapPoint> type() {
        return TYPE;
    }
}
