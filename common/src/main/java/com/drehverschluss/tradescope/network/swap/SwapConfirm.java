package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the player agrees to exactly this state of both offers, or takes that back.
 *
 * @param state the {@link SwapView#state} the player was looking at
 */
public record SwapConfirm(int swap, int state, boolean ready) implements CustomPacketPayload {
    public static final Type<SwapConfirm> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_confirm"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapConfirm> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SwapConfirm::swap, ByteBufCodecs.VAR_INT, SwapConfirm::state, ByteBufCodecs.BOOL, SwapConfirm::ready, SwapConfirm::new);

    @Override
    public Type<SwapConfirm> type() {
        return TYPE;
    }
}
