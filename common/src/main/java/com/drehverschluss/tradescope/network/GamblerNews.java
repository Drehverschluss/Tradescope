package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: whether the gambler turns up here. As long as he does not, nobody finds his egg or his shop in a list of items.
 *
 * @param alone no recipes follow, so the lists of other mods have to be told
 */
public record GamblerNews(boolean comes, boolean alone) implements CustomPacketPayload {
    public static final Type<GamblerNews> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "gambler"));
    public static final StreamCodec<ByteBuf, GamblerNews> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, GamblerNews::comes, ByteBufCodecs.BOOL, GamblerNews::alone, GamblerNews::new);

    @Override
    public Type<GamblerNews> type() {
        return TYPE;
    }
}
