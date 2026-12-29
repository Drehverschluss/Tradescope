package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client, only to the owner: somebody has traded at one of the own stalls. What comes shortly after another one belongs together, the server has added it up already.
 *
 * @param number    the same as before: the last message has only grown
 * @param sold      how many times somebody has bought here
 * @param bought    how many times the stall has bought something
 * @param item      the last one, one piece of it
 * @param count     pieces of it, as long as there is nothing else
 * @param same      it was always this item
 * @param money     what came in, and with less than 0 what went out
 * @param coins     the same for amounts of money, in the smallest coin
 * @param customer  the last one
 * @param customers how many different ones
 * @param empty     nothing is left of the last one, or of what the stall pays with
 */
public record StallSale(int number, int sold, int bought, ItemStack item, int count, boolean same, List<Money> money, String customer, int customers, boolean empty, long coins) implements CustomPacketPayload {
    public record Money(ItemStack item, long count) {
        static final StreamCodec<RegistryFriendlyByteBuf, Money> STREAM_CODEC = StreamCodec.composite(ItemStack.STREAM_CODEC, Money::item, ByteBufCodecs.VAR_LONG, Money::count, Money::new);
    }

    /** Without coins. */
    public StallSale(int number, int sold, int bought, ItemStack item, int count, boolean same, List<Money> money, String customer, int customers, boolean empty) {
        this(number, sold, bought, item, count, same, money, customer, customers, empty, 0);
    }

    public static final Type<StallSale> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_sale"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallSale> STREAM_CODEC = StreamCodec.ofMember(StallSale::write, StallSale::read);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Money>> MONEY = Money.STREAM_CODEC.apply(ByteBufCodecs.list());

    private static StallSale read(RegistryFriendlyByteBuf buffer) {
        return new StallSale(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), ItemStack.STREAM_CODEC.decode(buffer), buffer.readVarInt(), buffer.readBoolean(), MONEY.decode(buffer), buffer.readUtf(), buffer.readVarInt(), buffer.readBoolean(), buffer.readVarLong());
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(number).writeVarInt(sold).writeVarInt(bought);
        ItemStack.STREAM_CODEC.encode(buffer, item);
        buffer.writeVarInt(count).writeBoolean(same);
        MONEY.encode(buffer, money);
        buffer.writeUtf(customer).writeVarInt(customers).writeBoolean(empty).writeVarLong(coins);
    }

    @Override
    public Type<StallSale> type() {
        return TYPE;
    }
}
