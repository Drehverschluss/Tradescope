package com.drehverschluss.tradescope.swap;

import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** Why a window for a swap was closed. Nobody has given or got anything by it. */
public enum SwapEnd {
    LEFT,
    GONE,
    DIED,
    HURT,
    TOO_FAR,
    UNABLE,
    OTHER_WINDOW,
    TURNED_OFF,
    FAILED;

    public static final StreamCodec<ByteBuf, SwapEnd> STREAM_CODEC = ByteBufCodecs.idMapper(ByIdMap.continuous(SwapEnd::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), SwapEnd::ordinal);

    /** @param own the player who reads it is the reason */
    public String key(boolean own) {
        return "tradescope.swap.end." + name().toLowerCase(Locale.ROOT) + (own ? ".you" : ".other");
    }
}
