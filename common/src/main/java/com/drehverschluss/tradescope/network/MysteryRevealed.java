package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: mystery goods in the own inventory have just become something. The slots are always sent before. */
public record MysteryRevealed(List<Shown> items) implements CustomPacketPayload {
    /**
     * @param slot  of the inventory
     * @param grade 0 for an ordinary find, 1 for a good one, 2 for the best: only for the light and the sound
     */
    public record Shown(int slot, int grade) {
        private static final StreamCodec<io.netty.buffer.ByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shown::slot, ByteBufCodecs.VAR_INT, Shown::grade, Shown::new);
    }

    public static final Type<MysteryRevealed> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "mystery_revealed"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MysteryRevealed> STREAM_CODEC = StreamCodec.composite(Shown.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list()), MysteryRevealed::items, MysteryRevealed::new);

    @Override
    public Type<MysteryRevealed> type() {
        return TYPE;
    }
}
