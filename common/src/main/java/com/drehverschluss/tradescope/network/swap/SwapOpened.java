package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: a trade with another player begins.
 */
public record SwapOpened(int swap, UUID partner, String name) implements CustomPacketPayload {
    public static final Type<SwapOpened> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_opened"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapOpened> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SwapOpened::swap, UUIDUtil.STREAM_CODEC, SwapOpened::partner, ByteBufCodecs.STRING_UTF8, SwapOpened::name, SwapOpened::new);

    @Override
    public Type<SwapOpened> type() {
        return TYPE;
    }
}
