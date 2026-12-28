package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.skin.Skin;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: every skin for stalls, and which of them this player has. When joining, after /reload and when something was unlocked. */
public record SkinList(List<Skin> skins, Set<ResourceLocation> open) implements CustomPacketPayload {
    public static final Type<SkinList> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "skin_list"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SkinList> STREAM_CODEC = StreamCodec.composite(
        Skin.STREAM_CODEC.apply(ByteBufCodecs.list()), SkinList::skins, ByteBufCodecs.<io.netty.buffer.ByteBuf, ResourceLocation, Set<ResourceLocation>>collection(HashSet::new, ResourceLocation.STREAM_CODEC).cast(), SkinList::open, SkinList::new);

    @Override
    public Type<SkinList> type() {
        return TYPE;
    }
}
