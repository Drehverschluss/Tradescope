package com.drehverschluss.tradescope.limit;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * How much of one offer a player can still trade. The server works it out for every trade, the client only shows it.
 *
 * @param most   trades a day, or for the whole stay of a merchant that leaves again
 * @param pieces that are left, in pieces and not in trades: two farmers with bundles of another size share them
 * @param bundle pieces for one trade, without discounts
 * @param pool   offers with the same number are about the same goods and share what is left
 */
public record Limit(int most, long pieces, int bundle, int pool) {
    public static final StreamCodec<ByteBuf, Limit> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Limit::most, ByteBufCodecs.VAR_LONG, Limit::pieces,
        ByteBufCodecs.VAR_INT, Limit::bundle, ByteBufCodecs.VAR_INT, Limit::pool, Limit::new);

    /** Trades that are left. */
    public int left() {
        return (int) Math.min(Integer.MAX_VALUE, pieces / bundle);
    }
}
