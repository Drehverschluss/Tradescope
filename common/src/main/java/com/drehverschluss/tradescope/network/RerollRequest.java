package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: roll new offers. The revision is the same as in {@link TradeRequest}. */
public record RerollRequest(int containerId, int revision) implements CustomPacketPayload {
    public static final Type<RerollRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "reroll"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RerollRequest> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, RerollRequest::containerId, ByteBufCodecs.VAR_INT, RerollRequest::revision, RerollRequest::new);

    @Override
    public Type<RerollRequest> type() {
        return TYPE;
    }
}
