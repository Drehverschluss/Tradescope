package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: the stall shall look like this from now on. The server checks whether the player has this look. @param number as in {@link StallRequest} */
public record LookChoice(int containerId, int number, ResourceLocation look) implements CustomPacketPayload {
    public static final Type<LookChoice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "look_choice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LookChoice> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, LookChoice::containerId, ByteBufCodecs.VAR_INT, LookChoice::number, ResourceLocation.STREAM_CODEC, LookChoice::look, LookChoice::new);

    @Override
    public Type<LookChoice> type() {
        return TYPE;
    }
}
