package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: something for the other player to read. It is only text, also with a slash in front.
 */
public record SwapSay(int swap, String text) implements CustomPacketPayload {
    public static final int MAX_LENGTH = 128;

    public static final Type<SwapSay> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_say"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapSay> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SwapSay::swap, ByteBufCodecs.stringUtf8(MAX_LENGTH), SwapSay::text, SwapSay::new);

    @Override
    public Type<SwapSay> type() {
        return TYPE;
    }

    /** Without the text: the game logs packets that fail, and what players say here must never get into a log. */
    @Override
    public String toString() {
        return "SwapSay[swap=" + swap + "]";
    }
}
