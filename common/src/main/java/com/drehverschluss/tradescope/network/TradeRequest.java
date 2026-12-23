package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trade.TradeLine;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the whole table, to be settled in one trade.
 *
 * @param revision the last {@link TraderState#revision} the client got for this menu, 0 before the first one
 */
public record TradeRequest(int containerId, int revision, List<TradeLine> lines) implements CustomPacketPayload {
    /** Different offers in one trade. */
    public static final int MAX_LINES = 64;

    public static final Type<TradeRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "trade"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TradeRequest> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, TradeRequest::containerId, ByteBufCodecs.VAR_INT, TradeRequest::revision,
        TradeLine.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_LINES)), TradeRequest::lines, TradeRequest::new);

    @Override
    public Type<TradeRequest> type() {
        return TYPE;
    }
}
