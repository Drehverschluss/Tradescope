package com.drehverschluss.tradescope.wanted;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * From which level of a market stall on a player can ask for a property there.
 *
 * @param any     whether there is something at all, no matter what
 * @param one     a single entry, or a number
 * @param several more than one entry at once
 */
public record StallLevel(int any, int one, int several) {
    /** Levels of a market stall. */
    static final int MOST = 5;
    static final StallLevel FIRST = all(1);

    static final StreamCodec<FriendlyByteBuf, StallLevel> STREAM_CODEC = StreamCodec.of((buffer, level) -> buffer.writeVarInt(level.any).writeVarInt(level.one).writeVarInt(level.several),
        buffer -> new StallLevel(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));

    static StallLevel all(int level) {
        return new StallLevel(level, level, level);
    }

    /** The first level on which anything can be asked about it. */
    public int first() {
        return Math.min(any, Math.min(one, several));
    }

    /** What this condition needs. */
    int of(Condition condition) {
        return switch (condition) {
            case Condition.None none -> any;
            case Condition.Is is -> any;
            case Condition.Exactly exactly -> one;
            case Condition.Filter filter -> one;
            case Condition.AtLeast least when least.of().isEmpty() -> least.min() == 1 ? any : several;
            case Condition.AtLeast least when least.of().size() == 1 -> of(least.of().getFirst());
            case Condition.AtLeast least -> several;
            case Condition.Parts parts -> parts.all().size() == 1 ? one : several;
        };
    }
}
