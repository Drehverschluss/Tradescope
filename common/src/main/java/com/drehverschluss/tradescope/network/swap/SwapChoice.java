package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the settings of the player for trades with others. Sent after joining and whenever they change.
 */
public record SwapChoice(boolean requests, boolean showInventory) implements CustomPacketPayload {
    public static final Type<SwapChoice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_settings"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapChoice> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, SwapChoice::requests, ByteBufCodecs.BOOL, SwapChoice::showInventory, SwapChoice::new);

    @Override
    public Type<SwapChoice> type() {
        return TYPE;
    }
}
