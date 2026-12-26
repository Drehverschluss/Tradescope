package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: gives a value of a mod a name, out of the editor of the open menu.
 *
 * @param path    where it stands inside of the component
 * @param text    pattern for the names of its entries, found in the language file of the player
 * @param several an item can have more than one of them
 */
public record PropertyRequest(int containerId, ResourceLocation component, List<String> path, String name, Optional<String> text, boolean several) implements CustomPacketPayload {
    public static final Type<PropertyRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "property"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PropertyRequest> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, PropertyRequest::containerId, ResourceLocation.STREAM_CODEC, PropertyRequest::component,
        ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(16)), PropertyRequest::path, ByteBufCodecs.stringUtf8(256), PropertyRequest::name, ByteBufCodecs.optional(ByteBufCodecs.stringUtf8(256)), PropertyRequest::text,
        ByteBufCodecs.BOOL, PropertyRequest::several, PropertyRequest::new);

    @Override
    public Type<PropertyRequest> type() {
        return TYPE;
    }
}
