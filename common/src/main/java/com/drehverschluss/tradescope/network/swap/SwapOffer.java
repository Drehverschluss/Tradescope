package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * Client to server: everything the player offers now. The whole offer and not the last click, so nothing can get out of step.
 *
 * @param number counts the offers of this client, the server names the last one it knows
 */
public record SwapOffer(int swap, int number, List<OfferedItem> items) implements CustomPacketPayload {
    public static final Type<SwapOffer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_offer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapOffer> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SwapOffer::swap, ByteBufCodecs.VAR_INT, SwapOffer::number, OfferedItem.STREAM_CODEC.apply(ByteBufCodecs.list(Inventory.INVENTORY_SIZE)), SwapOffer::items, SwapOffer::new);

    @Override
    public Type<SwapOffer> type() {
        return TYPE;
    }
}
