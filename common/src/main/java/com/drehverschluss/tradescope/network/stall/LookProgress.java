package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client, when the window of the own stall opens: how many advancements this player has for looks that need several of them. Only how many, never which. */
public record LookProgress(List<One> looks) implements CustomPacketPayload {
    public record One(ResourceLocation look, int done, int all) {
        static final StreamCodec<ByteBuf, One> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, One::look, ByteBufCodecs.VAR_INT, One::done, ByteBufCodecs.VAR_INT, One::all, One::new);
    }

    public static final Type<LookProgress> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "look_progress"));
    public static final StreamCodec<ByteBuf, LookProgress> STREAM_CODEC = One.STREAM_CODEC.apply(ByteBufCodecs.list()).map(LookProgress::new, LookProgress::looks);

    @Override
    public Type<LookProgress> type() {
        return TYPE;
    }
}
