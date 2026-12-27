package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the player means the item in this slot. Which one that is, only the server says.
 *
 * @param own in the own inventory: shows it to the other player. Otherwise in the other inventory, if it can be seen
 */
public record SwapPoint(int swap, boolean own, int slot) implements CustomPacketPayload {
    public static final Type<SwapPoint> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_point"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapPoint> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, SwapPoint::swap, ByteBufCodecs.BOOL, SwapPoint::own, ByteBufCodecs.VAR_INT, SwapPoint::slot, SwapPoint::new);

    @Override
    public Type<SwapPoint> type() {
        return TYPE;
    }
}
