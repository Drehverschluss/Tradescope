package com.drehverschluss.tradescope.network.market;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: may I place the stall in my hand here? Only for the color of the preview, a click is checked again. */
public record PlaceQuestion(BlockPos main, Direction facing) implements CustomPacketPayload {
    public static final Type<PlaceQuestion> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_place_question"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlaceQuestion> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, PlaceQuestion::main, StreamCodec.of((buffer, facing) -> buffer.writeByte(facing.get2DDataValue()),
        buffer -> Direction.from2DDataValue(buffer.readByte())), PlaceQuestion::facing, PlaceQuestion::new);

    @Override
    public Type<PlaceQuestion> type() {
        return TYPE;
    }
}
