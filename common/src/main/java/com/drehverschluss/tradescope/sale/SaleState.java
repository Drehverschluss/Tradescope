package com.drehverschluss.tradescope.sale;

import com.drehverschluss.tradescope.limit.Refill;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.function.IntFunction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/**
 * What a client knows about the sales of a merchant besides the goods.
 *
 * @param until   when everything changes again
 * @param regular how often this player has been here, empty if this merchant does not count it
 */
public record SaleState(Refill until, Optional<Regular> regular) {
    /**
     * @param days   on which the player has traded here since the last own sale
     * @param needed so many of them for the next one
     * @param today  this day counts already
     */
    public record Regular(int days, int needed, boolean today, Phase phase) {
        private static final IntFunction<Phase> PHASE = ByIdMap.continuous(Phase::ordinal, Phase.values(), ByIdMap.OutOfBoundsStrategy.ZERO);
        static final StreamCodec<ByteBuf, Regular> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Regular::days, ByteBufCodecs.VAR_INT, Regular::needed, ByteBufCodecs.BOOL, Regular::today,
            ByteBufCodecs.idMapper(PHASE, Phase::ordinal), Regular::phase, Regular::new);
    }

    public enum Phase {
        COUNTING,
        /** All days are there, the sale begins with the next one. */
        TOMORROW,
        /** It is there, right here. */
        SALE,
        /** It is there, but this merchant has nothing for it. */
        ELSEWHERE
    }

    public static final StreamCodec<ByteBuf, SaleState> STREAM_CODEC = StreamCodec.composite(Refill.STREAM_CODEC, SaleState::until, ByteBufCodecs.optional(Regular.STREAM_CODEC), SaleState::regular, SaleState::new);
}
