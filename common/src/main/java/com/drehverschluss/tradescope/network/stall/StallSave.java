package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.stall.StallShop;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Client to server: amount, price and wanted item of one row. All items in here are patterns, the server never makes a real one out of them.
 *
 * @param id   of the row, 0 for a new one that buys something
 * @param mark what the player has changed, so nobody overwrites something without having seen it
 * @param item what the stall wants; empty for goods, those are what really lies there
 */
public record StallSave(int containerId, int number, int id, long mark, ItemStack item, int amount, List<ItemStack> price) implements CustomPacketPayload {
    /** The largest pattern in bytes: three of them have to fit into a packet to the server. */
    public static final int MOST_DATA = 9_000;

    public static final Type<StallSave> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_save"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallSave> STREAM_CODEC = StreamCodec.ofMember(StallSave::write, StallSave::read);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ItemStack>> PRICE = ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(StallShop.PRICES));

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(containerId).writeVarInt(number).writeVarInt(id).writeVarLong(mark).writeVarInt(amount);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, item);
        PRICE.encode(buffer, price);
    }

    private static StallSave read(RegistryFriendlyByteBuf buffer) {
        int containerId = buffer.readVarInt(), number = buffer.readVarInt(), id = buffer.readVarInt();
        long mark = buffer.readVarLong();
        int amount = buffer.readVarInt();
        return new StallSave(containerId, number, id, mark, ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer), amount, PRICE.decode(buffer));
    }

    @Override
    public Type<StallSave> type() {
        return TYPE;
    }
}
