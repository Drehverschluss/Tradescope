package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * Client to server: the whole table, to be settled in one trade.
 *
 * @param revision the last {@link TraderState#revision} the client got for this menu, 0 before the first one
 * @param found    found items, only which ones: what they are worth is the business of the server
 */
public record TradeRequest(int containerId, int revision, List<TradeLine> lines, List<SlotUse> found) implements CustomPacketPayload {
    /** Different offers in one trade. */
    public static final int MAX_LINES = 64;

    public static final Type<TradeRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "trade"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TradeRequest> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, TradeRequest::containerId, ByteBufCodecs.VAR_INT, TradeRequest::revision,
        TradeLine.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_LINES)), TradeRequest::lines, SlotUse.STREAM_CODEC.apply(ByteBufCodecs.list(Inventory.INVENTORY_SIZE)), TradeRequest::found, TradeRequest::new);

    /** Without found items. */
    public TradeRequest(int containerId, int revision, List<TradeLine> lines) {
        this(containerId, revision, lines, List.of());
    }

    @Override
    public Type<TradeRequest> type() {
        return TYPE;
    }
}
