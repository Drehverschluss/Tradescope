package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.stall.StallText;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: the text above the stall. */
public record StallWriting(int containerId, int number, StallText text) implements CustomPacketPayload {
    public static final Type<StallWriting> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_writing"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallWriting> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, StallWriting::containerId, ByteBufCodecs.VAR_INT, StallWriting::number, StallText.STREAM_CODEC, StallWriting::text, StallWriting::new);

    @Override
    public Type<StallWriting> type() {
        return TYPE;
    }
}
