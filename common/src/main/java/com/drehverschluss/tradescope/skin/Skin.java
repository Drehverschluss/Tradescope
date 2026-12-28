package com.drehverschluss.tradescope.skin;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * A skin an owner can choose for the own stall, as both sides know it. It only changes how a stall looks. How to get it is in {@link Unlock}, that is only known to the server.
 *
 * @param hint   how to get it
 * @param done   the same for somebody who has it
 * @param hidden players only see it once they have it
 * @param there  false: turned off, or a mod it needs is missing. Then nobody can choose it, and stalls that have it look like market stalls
 */
public record Skin(ResourceLocation id, Component name, Component hint, Component done, int order, boolean hidden, boolean there) {
    public static final StreamCodec<RegistryFriendlyByteBuf, Skin> STREAM_CODEC = StreamCodec.of((buffer, skin) -> {
        buffer.writeResourceLocation(skin.id);
        ComponentSerialization.STREAM_CODEC.encode(buffer, skin.name);
        ComponentSerialization.STREAM_CODEC.encode(buffer, skin.hint);
        ComponentSerialization.STREAM_CODEC.encode(buffer, skin.done);
        buffer.writeVarInt(skin.order).writeBoolean(skin.hidden).writeBoolean(skin.there);
    }, buffer -> new Skin(buffer.readResourceLocation(), ComponentSerialization.STREAM_CODEC.decode(buffer), ComponentSerialization.STREAM_CODEC.decode(buffer),
        ComponentSerialization.STREAM_CODEC.decode(buffer), buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean()));
}
