package com.drehverschluss.tradescope.network.market;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.market.Area;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the marketplaces around somebody who holds a stall or marks.
 *
 * @param free blocks that stay free around the stalls of an open market
 */
public record MarketView(List<Shown> areas, int free, Optional<Marking> marking) implements CustomPacketPayload {
    /** @param open this player can place a stall there: nobody stands on the plot, and it is not one too many on this marketplace */
    public record Shown(String market, Area area, boolean open) {
        static final StreamCodec<RegistryFriendlyByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Shown::market, Area.STREAM_CODEC, Shown::area, ByteBufCodecs.BOOL, Shown::open, Shown::new);
    }

    /** @param corner the first of the two that make an area */
    public record Marking(String market, Optional<BlockPos> corner) {
        static final StreamCodec<RegistryFriendlyByteBuf, Marking> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Marking::market, ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Marking::corner, Marking::new);
    }

    public static final MarketView NOTHING = new MarketView(List.of(), 1, Optional.empty());
    public static final Type<MarketView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "market_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MarketView> STREAM_CODEC = StreamCodec.composite(Shown.STREAM_CODEC.apply(ByteBufCodecs.list()), MarketView::areas, ByteBufCodecs.VAR_INT, MarketView::free,
        ByteBufCodecs.optional(Marking.STREAM_CODEC), MarketView::marking, MarketView::new);

    @Override
    public Type<MarketView> type() {
        return TYPE;
    }
}
