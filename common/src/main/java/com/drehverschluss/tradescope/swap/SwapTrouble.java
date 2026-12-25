package com.drehverschluss.tradescope.swap;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** What keeps the time from running, on the side of one player. It stands on the sign beside the name. */
public enum SwapTrouble {
    NONE,
    /** Something this player offers is changing by itself. */
    CHANGING,
    /** A box this player offers is not empty any more. */
    FULL_BOX,
    /** What this player would get does not fit into the inventory. */
    NO_ROOM;

    public static final StreamCodec<ByteBuf, SwapTrouble> STREAM_CODEC = ByteBufCodecs.idMapper(ByIdMap.continuous(SwapTrouble::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), SwapTrouble::ordinal);
}
