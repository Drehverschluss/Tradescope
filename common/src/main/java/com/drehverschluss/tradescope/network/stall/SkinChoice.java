package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: the stall shall look like this from now on. The server checks whether the player has this skin. @param number as in {@link StallRequest} */
public record SkinChoice(int containerId, int number, ResourceLocation skin) implements CustomPacketPayload {
    public static final Type<SkinChoice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "skin_choice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SkinChoice> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SkinChoice::containerId, ByteBufCodecs.VAR_INT, SkinChoice::number, ResourceLocation.STREAM_CODEC, SkinChoice::skin, SkinChoice::new);

    @Override
    public Type<SkinChoice> type() {
        return TYPE;
    }
}
