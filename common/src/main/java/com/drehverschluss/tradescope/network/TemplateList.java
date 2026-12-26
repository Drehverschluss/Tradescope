package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.wanted.Template;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: all templates for conditions, right before the editor opens and whenever somebody has changed one of them. */
public record TemplateList(List<Template> templates) implements CustomPacketPayload {
    public static final Type<TemplateList> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "template_list"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TemplateList> STREAM_CODEC = StreamCodec.composite(Template.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list()), TemplateList::templates, TemplateList::new);

    @Override
    public Type<TemplateList> type() {
        return TYPE;
    }
}
