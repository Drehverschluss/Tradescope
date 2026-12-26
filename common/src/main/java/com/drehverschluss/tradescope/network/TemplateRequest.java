package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.wanted.Template;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: changes the templates for conditions, out of the editor of the open menu.
 *
 * @param name what it is called, or the id of the one to delete
 * @param with the conditions as JSON, empty for {@link Action#DELETE}
 */
public record TemplateRequest(int containerId, Action action, String name, String with) implements CustomPacketPayload {
    public enum Action {
        SAVE,
        /** The player knows that there is one with this name. */
        OVERWRITE,
        DELETE
    }

    public static final Type<TemplateRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "template"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TemplateRequest> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, TemplateRequest::containerId,
        ByteBufCodecs.idMapper(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), TemplateRequest::action,
        ByteBufCodecs.stringUtf8(256), TemplateRequest::name, ByteBufCodecs.stringUtf8(Template.MOST_LETTERS), TemplateRequest::with, TemplateRequest::new);

    @Override
    public Type<TemplateRequest> type() {
        return TYPE;
    }
}
