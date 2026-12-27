package com.drehverschluss.tradescope.sale;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What a client shows about goods that are on sale. The price itself stands in the offer.
 *
 * @param regular a sale only for this player
 * @param percent how much the sale alone takes off
 * @param without the first price without the sale, with every other discount
 */
public record SaleInfo(boolean regular, int percent, int without) {
    public static final StreamCodec<ByteBuf, SaleInfo> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, SaleInfo::regular, ByteBufCodecs.VAR_INT, SaleInfo::percent, ByteBufCodecs.VAR_INT, SaleInfo::without, SaleInfo::new);
}
