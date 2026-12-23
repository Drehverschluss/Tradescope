package com.drehverschluss.tradescope.trade;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * Items out of one inventory slot (0 to 35, the first nine are the hotbar).
 *
 * @param item one of the items the player saw in this slot. The slot may have changed since the click (other mods sort the
 *             inventory), the server only takes exactly this item.
 */
public record SlotUse(int slot, int count, ItemStack item) {
    public static final StreamCodec<RegistryFriendlyByteBuf, SlotUse> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SlotUse::slot, ByteBufCodecs.VAR_INT, SlotUse::count, ItemStack.OPTIONAL_STREAM_CODEC, SlotUse::item, SlotUse::new);

    /** Does the slot still hold the item the player saw? */
    public boolean matches(ItemStack now, RegistryAccess registries) {
        return !item.isEmpty() && !now.isEmpty() && TradeLine.same(item.copyWithCount(1), now.copyWithCount(1), registries);
    }
}
