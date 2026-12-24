package com.drehverschluss.tradescope.network.swap;

import com.drehverschluss.tradescope.Constants;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client: slots of the other inventory that have changed. Only for looking at, and only if the other player shows it.
 */
public record SwapInventory(int swap, Map<Integer, ItemStack> slots) implements CustomPacketPayload {
    public static final Type<SwapInventory> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "swap_inventory"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwapInventory> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SwapInventory::swap, ByteBufCodecs.map(HashMap::new, ByteBufCodecs.VAR_INT, ItemStack.OPTIONAL_STREAM_CODEC, Inventory.INVENTORY_SIZE), SwapInventory::slots, SwapInventory::new);

    @Override
    public Type<SwapInventory> type() {
        return TYPE;
    }
}
