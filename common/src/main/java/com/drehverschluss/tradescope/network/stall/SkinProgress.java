package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client, when the window of the own stall opens: how far this player is with skins that need several advancements or a lot of something. "3 / 10", never which are missing. */
public record SkinProgress(List<One> skins) implements CustomPacketPayload {
    public record One(ResourceLocation skin, Component text) {
        static final StreamCodec<RegistryFriendlyByteBuf, One> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, One::skin, ComponentSerialization.STREAM_CODEC, One::text, One::new);
    }

    public static final Type<SkinProgress> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "skin_progress"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SkinProgress> STREAM_CODEC = One.STREAM_CODEC.apply(ByteBufCodecs.list()).map(SkinProgress::new, SkinProgress::skins);

    @Override
    public Type<SkinProgress> type() {
        return TYPE;
    }
}
