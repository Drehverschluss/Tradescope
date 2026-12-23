package com.drehverschluss.tradescope.trade;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Items out of one inventory slot (0 to 35, the first nine are the hotbar).
 *
 * @param special the player saw something special in this slot (name, enchantment, content) and chose it by hand. Without
 *                this mark the server refuses such an item: the slot may have changed since the click.
 */
public record SlotUse(int slot, int count, boolean special) {
    public static final StreamCodec<ByteBuf, SlotUse> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SlotUse::slot, ByteBufCodecs.VAR_INT, SlotUse::count, ByteBufCodecs.BOOL, SlotUse::special, SlotUse::new);
}
