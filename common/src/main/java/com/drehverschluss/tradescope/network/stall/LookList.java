package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.look.Look;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: every look for stalls, and which of them this player has. When joining, after /reload and when something was unlocked. */
public record LookList(List<Look> looks, Set<ResourceLocation> open) implements CustomPacketPayload {
    public static final Type<LookList> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "look_list"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LookList> STREAM_CODEC = StreamCodec.composite(
        Look.STREAM_CODEC.apply(ByteBufCodecs.list()), LookList::looks, ByteBufCodecs.<io.netty.buffer.ByteBuf, ResourceLocation, Set<ResourceLocation>>collection(HashSet::new, ResourceLocation.STREAM_CODEC).cast(), LookList::open, LookList::new);

    @Override
    public Type<LookList> type() {
        return TYPE;
    }
}
