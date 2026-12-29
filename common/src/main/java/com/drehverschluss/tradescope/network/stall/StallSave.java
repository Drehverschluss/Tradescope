package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.network.PurseRequest.Chosen;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Wish;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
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
 * @param money the price as an amount, named by the coins; there are no things then. Empty: none
 * @param sameMoney the price in money stays as it is, also if there are no coins right now that could name it
 * @param wish everything with certain properties instead, the item is only an example then, see {@link Wish}
 */
public record StallSave(int containerId, int number, int id, long mark, ItemStack item, int amount, List<ItemStack> price, Optional<String> wish, List<Chosen> money, boolean sameMoney) implements CustomPacketPayload {
    /** The largest pattern in bytes: three of them and a wish have to fit into a packet to the server. */
    public static final int MOST_DATA = 9_000;

    public static final Type<StallSave> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_save"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallSave> STREAM_CODEC = StreamCodec.ofMember(StallSave::write, StallSave::read);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ItemStack>> PRICE = ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(StallShop.PRICES));

    private static final StreamCodec<ByteBuf, Optional<String>> WISH = ByteBufCodecs.optional(ByteBufCodecs.stringUtf8(Wish.MOST_LETTERS));

    /** Without money. */
    public StallSave(int containerId, int number, int id, long mark, ItemStack item, int amount, List<ItemStack> price, Optional<String> wish) {
        this(containerId, number, id, mark, item, amount, price, wish, List.of(), false);
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(containerId).writeVarInt(number).writeVarInt(id).writeVarLong(mark).writeVarInt(amount);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, item);
        PRICE.encode(buffer, price);
        WISH.encode(buffer, wish);
        Chosen.AMOUNT.encode(buffer, money);
        buffer.writeBoolean(sameMoney);
    }

    private static StallSave read(RegistryFriendlyByteBuf buffer) {
        int containerId = buffer.readVarInt(), number = buffer.readVarInt(), id = buffer.readVarInt();
        long mark = buffer.readVarLong();
        int amount = buffer.readVarInt();
        return new StallSave(containerId, number, id, mark, ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer), amount, PRICE.decode(buffer), WISH.decode(buffer), Chosen.AMOUNT.decode(buffer), buffer.readBoolean());
    }

    @Override
    public Type<StallSave> type() {
        return TYPE;
    }
}
