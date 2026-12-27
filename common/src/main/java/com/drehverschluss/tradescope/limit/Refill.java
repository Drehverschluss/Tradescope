package com.drehverschluss.tradescope.limit;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/**
 * When a merchant trades something again that a player has had enough of.
 *
 * @param minutes only if the sun stands still
 */
public record Refill(Kind kind, int minutes) {
    public enum Kind {
        SUNRISE,
        /** The next sunrise comes too early, too little of the day was spent awake. */
        SECOND_SUNRISE,
        MINUTES,
        /** This merchant leaves again and never restocks. */
        NEVER
    }

    public static final Refill NEVER = new Refill(Kind.NEVER, 0);
    public static final StreamCodec<ByteBuf, Refill> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.idMapper(ByIdMap.continuous(Kind::ordinal, Kind.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal), Refill::kind, ByteBufCodecs.VAR_INT, Refill::minutes, Refill::new);

    /** Also readable for clients without Tradescope: the window of the game shows it below the goods. */
    public MutableComponent message() {
        return switch (kind) {
            case SUNRISE -> Component.translatableWithFallback("tradescope.limit.sunrise", "Enough of this for today. Again after sunrise.");
            case SECOND_SUNRISE -> Component.translatableWithFallback("tradescope.limit.second_sunrise", "Enough of this for today. Again after the sunrise after next.");
            case MINUTES -> Component.translatableWithFallback("tradescope.limit.minutes", "Enough of this for now. Again in about %s minutes.", minutes);
            case NEVER -> Component.translatableWithFallback("tradescope.limit.never", "This trader has no more of it for you.");
        };
    }

    /** The same about the money of a merchant. */
    public MutableComponent full() {
        return switch (kind) {
            case SUNRISE -> Component.translatableWithFallback("tradescope.funds.sunrise", "There is new money after sunrise.");
            case SECOND_SUNRISE -> Component.translatableWithFallback("tradescope.funds.second_sunrise", "There is new money after the sunrise after next.");
            case MINUTES -> Component.translatableWithFallback("tradescope.funds.minutes", "There is new money in about %s minutes.", minutes);
            case NEVER -> Component.translatableWithFallback("tradescope.funds.never", "There will be no more from this one.");
        };
    }
}
