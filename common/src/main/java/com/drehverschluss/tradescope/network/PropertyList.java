package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.wanted.Property;
import com.drehverschluss.tradescope.wanted.PropertySet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: everything items can be asked about, with all names there are. Only for somebody who is about to choose something, right before the window opens: the files
 * and lists of the server count, a client has no data packs. The groups of items are tags, the game sends those itself.
 */
public record PropertyList(List<Property> properties, Map<String, String> missing, Map<String, Set<String>> hidden) implements CustomPacketPayload {
    public static final Type<PropertyList> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "property_list"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PropertyList> STREAM_CODEC = StreamCodec.composite(Property.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list()), PropertyList::properties,
        ByteBufCodecs.<RegistryFriendlyByteBuf, String, String, Map<String, String>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8), PropertyList::missing,
        ByteBufCodecs.<RegistryFriendlyByteBuf, String, Set<String>, Map<String, Set<String>>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.collection(HashSet::new, ByteBufCodecs.STRING_UTF8)), PropertyList::hidden, PropertyList::new);

    public static PropertyList of(PropertySet set) {
        return new PropertyList(set.sorted(), set.missing(), set.hidden());
    }

    @Override
    public Type<PropertyList> type() {
        return TYPE;
    }
}
