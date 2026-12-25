package com.drehverschluss.tradescope.network.market;

import com.drehverschluss.tradescope.Constants;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: the answer to {@link PlaceQuestion}. @param problem why not, empty if it is allowed */
public record PlaceAnswer(BlockPos main, Direction facing, Optional<Component> problem) implements CustomPacketPayload {
    public static final Type<PlaceAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_place_answer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlaceAnswer> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, PlaceAnswer::main, Direction.STREAM_CODEC, PlaceAnswer::facing,
        ComponentSerialization.OPTIONAL_STREAM_CODEC, PlaceAnswer::problem, PlaceAnswer::new);

    @Override
    public Type<PlaceAnswer> type() {
        return TYPE;
    }
}
