package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the player has set or removed the tick for showing the inventories. Both see the other one only as long as both ticks are there.
 */
public record SwapShow(int swap, boolean agreed) implements CustomPacketPayload {
    public static final Type<SwapShow> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_show"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapShow> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, SwapShow::swap, ByteBufCodecs.BOOL, SwapShow::agreed, SwapShow::new);

    @Override
    public Type<SwapShow> type() {
        return TYPE;
    }
}
