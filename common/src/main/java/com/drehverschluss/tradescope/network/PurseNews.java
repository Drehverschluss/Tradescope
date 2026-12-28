package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the own money. It never goes to anybody else.
 *
 * @param money   in the smallest unit
 * @param most    what fits in
 * @param problem why the last click did not do everything
 */
public record PurseNews(long money, long most, Optional<Component> problem) implements CustomPacketPayload {
    public static final Type<PurseNews> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "purse"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PurseNews> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, PurseNews::money, ByteBufCodecs.VAR_LONG, PurseNews::most,
        ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC), PurseNews::problem, PurseNews::new);

    /** Nobody reads it in a log either. */
    @Override
    public String toString() {
        return "PurseNews";
    }

    @Override
    public Type<PurseNews> type() {
        return TYPE;
    }
}
