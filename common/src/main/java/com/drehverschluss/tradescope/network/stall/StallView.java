package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.stall.StallData;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client: the whole stall, only for whoever looks after it.
 *
 * @param answered number of the last request the server has dealt with
 * @param problem  why that request was refused
 * @param own      not only an operator
 * @param empty    nothing real is in it
 */
public record StallView(int containerId, int answered, Optional<Component> problem, StallData data, boolean own, boolean empty, Level level, Stalls stalls, List<Shown> rows, List<ItemStack> earnings)
    implements CustomPacketPayload {
    /**
     * @param places rows the stall has on each level
     * @param from   experience the present level began with
     * @param to     experience the next one begins with, 0 if there is none
     */
    public record Level(int tier, int experience, int from, int to, List<Integer> places) {
        static final StreamCodec<RegistryFriendlyByteBuf, Level> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Level::tier, ByteBufCodecs.VAR_INT, Level::experience, ByteBufCodecs.VAR_INT, Level::from, ByteBufCodecs.VAR_INT, Level::to, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(StallData.TIERS)), Level::places, Level::new);
    }

    /**
     * At how many stalls the owner sells, and at how many it is possible (below 0: no limit).
     *
     * @param refusal why nobody can begin to sell here
     */
    public record Stalls(int now, int most, Optional<Component> refusal) {
        static final StreamCodec<RegistryFriendlyByteBuf, Stalls> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Stalls::now, ByteBufCodecs.VAR_INT, Stalls::most, ComponentSerialization.OPTIONAL_STREAM_CODEC, Stalls::refusal, Stalls::new);
    }

    /** The item came with {@link StallItem}. {@code paidIn}: real items for buying, {@code count}: pieces of the goods, {@code locked}: a box in it is not empty. */
    public record Shown(int id, long mark, boolean buys, int amount, List<ItemStack> price, int count, List<ItemStack> paidIn, boolean locked) {
        static final StreamCodec<RegistryFriendlyByteBuf, Shown> STREAM_CODEC = StreamCodec.ofMember(Shown::write, Shown::read);

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeVarInt(id).writeVarLong(mark).writeBoolean(buys).writeVarInt(amount).writeVarInt(count).writeBoolean(locked);
            ItemStack.LIST_STREAM_CODEC.encode(buffer, price);
            ItemStack.LIST_STREAM_CODEC.encode(buffer, paidIn);
        }

        private static Shown read(RegistryFriendlyByteBuf buffer) {
            int id = buffer.readVarInt();
            long mark = buffer.readVarLong();
            boolean buys = buffer.readBoolean();
            int amount = buffer.readVarInt(), count = buffer.readVarInt();
            boolean locked = buffer.readBoolean();
            return new Shown(id, mark, buys, amount, ItemStack.LIST_STREAM_CODEC.decode(buffer), count, ItemStack.LIST_STREAM_CODEC.decode(buffer), locked);
        }
    }

    public static final Type<StallView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StallView> STREAM_CODEC = StreamCodec.ofMember(StallView::write, StallView::read);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Shown>> ROWS = Shown.STREAM_CODEC.apply(ByteBufCodecs.list());

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(containerId).writeVarInt(answered);
        ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buffer, problem);
        StallData.STREAM_CODEC.encode(buffer, data);
        buffer.writeBoolean(own).writeBoolean(empty);
        Level.STREAM_CODEC.encode(buffer, level);
        Stalls.STREAM_CODEC.encode(buffer, stalls);
        ROWS.encode(buffer, rows);
        ItemStack.LIST_STREAM_CODEC.encode(buffer, earnings);
    }

    private static StallView read(RegistryFriendlyByteBuf buffer) {
        return new StallView(buffer.readVarInt(), buffer.readVarInt(), ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buffer), StallData.STREAM_CODEC.decode(buffer), buffer.readBoolean(), buffer.readBoolean(),
            Level.STREAM_CODEC.decode(buffer), Stalls.STREAM_CODEC.decode(buffer), ROWS.decode(buffer), ItemStack.LIST_STREAM_CODEC.decode(buffer));
    }

    @Override
    public Type<StallView> type() {
        return TYPE;
    }
}
