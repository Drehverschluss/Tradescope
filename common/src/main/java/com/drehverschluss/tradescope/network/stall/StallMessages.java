package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;

/**
 * Server to client, only to the owner: everything about the own stalls that stays until somebody has clicked it away or it is over. Always all of it, empty if there is nothing.
 *
 * @param number goes up with every change, the answer names it, see {@link StallMessagesSeen}
 * @param stalls how many different ones the problems are about
 */
public record StallMessages(int number, Optional<Away> away, List<Problem> problems, int stalls) implements CustomPacketPayload {
    public enum Kind {
        SOLD_OUT, PAYMENT_GONE, STALL_FULL, ROW_HALTED;

        static final StreamCodec<io.netty.buffer.ByteBuf, Kind> STREAM_CODEC = ByteBufCodecs.idMapper(ByIdMap.continuous(Kind::ordinal, values(), ByIdMap.OutOfBoundsStrategy.CLAMP), Kind::ordinal);
    }

    /**
     * While the owner was not on the server.
     *
     * @param emeralds what came in without what went out
     * @param coins    the same for amounts of money, in the smallest coin
     * @param empty    rows that have nothing left since then
     */
    public record Away(int sold, int bought, long emeralds, int empty, long coins) {
        static final StreamCodec<io.netty.buffer.ByteBuf, Away> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Away::sold, ByteBufCodecs.VAR_INT, Away::bought, ByteBufCodecs.VAR_LONG, Away::emeralds,
            ByteBufCodecs.VAR_INT, Away::empty, ByteBufCodecs.VAR_LONG, Away::coins, Away::new);

        /** Without coins. */
        public Away(int sold, int bought, long emeralds, int empty) {
            this(sold, bought, emeralds, empty, 0);
        }
    }

    /** @param item what the row is about, @param place where the stall is */
    public record Problem(Kind kind, Component item, String place) {
        static final StreamCodec<RegistryFriendlyByteBuf, Problem> STREAM_CODEC = StreamCodec.composite(Kind.STREAM_CODEC, Problem::kind, ComponentSerialization.STREAM_CODEC, Problem::item, ByteBufCodecs.STRING_UTF8, Problem::place, Problem::new);
    }

    public static final Type<StallMessages> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_messages"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallMessages> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, StallMessages::number, ByteBufCodecs.optional(Away.STREAM_CODEC), StallMessages::away,
        Problem.STREAM_CODEC.apply(ByteBufCodecs.list()), StallMessages::problems, ByteBufCodecs.VAR_INT, StallMessages::stalls, StallMessages::new);

    public boolean isEmpty() {
        return away.isEmpty() && problems.isEmpty();
    }

    @Override
    public Type<StallMessages> type() {
        return TYPE;
    }
}
