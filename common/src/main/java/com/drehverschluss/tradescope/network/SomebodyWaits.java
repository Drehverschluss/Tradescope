package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: another player would like to trade with the merchant of the open window. */
public record SomebodyWaits(String name) implements CustomPacketPayload {
    public static final Type<SomebodyWaits> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "somebody_waits"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SomebodyWaits> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, SomebodyWaits::name, SomebodyWaits::new);

    @Override
    public Type<SomebodyWaits> type() {
        return TYPE;
    }
}
