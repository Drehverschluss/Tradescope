package com.drehverschluss.tradescope.network.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.OwnTrader;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallStaff;
import com.drehverschluss.tradescope.stall.StallWorker;
import com.drehverschluss.tradescope.wanted.StallFilters;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.item.ItemStack;

/**
 * Server to client: the whole stall, only for whoever looks after it.
 *
 * @param answered number of the last request the server has dealt with
 * @param problem  why that request was refused
 * @param own      not only an operator
 * @param empty    nothing real is in it
 * @param nearby   villagers beside an empty stall
 * @param takesIn  false: nobody can be taken in here
 * @param forOwners on a marketplace, where players sell themselves
 * @param pausing  somebody has come or gone within the last second
 * @param operator the player could hire somebody in creative mode
 * @param hires    there are merchants for this form
 * @param worker   the villager behind the counter
 * @param lost     items in the earnings that belong to a mod that is not there
 * @param filters  what the stall can ask for on its level
 * @param income  the money in the earnings, in the smallest coin
 * @param room    how much more money the stall can hold
 * @param templates how many templates the player can have here, below 0 without an end
 */
public record StallView(int containerId, int answered, Optional<Component> problem, StallData data, boolean own, boolean empty, Level level, Stalls stalls, List<Shown> rows, List<ItemStack> earnings, int lost,
                        List<StallStaff.Nearby> nearby, boolean takesIn, boolean forOwners, boolean pausing, boolean operator, boolean hires, Optional<Worker> worker,
                        StallFilters filters, int templates, long income, long room)
    implements CustomPacketPayload {
    private static final StreamCodec<RegistryFriendlyByteBuf, StallWorker.Shown> SHOWN = StreamCodec.composite(
        UUIDUtil.STREAM_CODEC, StallWorker.Shown::id, VillagerData.STREAM_CODEC, StallWorker.Shown::data, ComponentSerialization.OPTIONAL_STREAM_CODEC, StallWorker.Shown::name, ByteBufCodecs.optional(ByteBufCodecs.fromCodec(OwnTrader.Look.CODEC)), StallWorker.Shown::own, StallWorker.Shown::new);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<StallStaff.Nearby>> NEARBY = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, StallStaff.Nearby::entity, SHOWN, StallStaff.Nearby::shown, ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), StallStaff.Nearby::refusal, ByteBufCodecs.VAR_INT, StallStaff.Nearby::minutes, StallStaff.Nearby::new).apply(ByteBufCodecs.list());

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

    /** @param busy somebody is trading with it, @param replaceable hired, and nobody has traded with it, @param away the mod of its profession is not there, @param refusal why it cannot go out right now, @param stays minutes an own trader stays outside, 0 for villagers */
    public record Worker(StallWorker.Shown shown, int experience, boolean busy, boolean replaceable, boolean away, Optional<Component> refusal, int stays) {
        static final StreamCodec<RegistryFriendlyByteBuf, Worker> STREAM_CODEC = StreamCodec.of((buffer, worker) -> {
            SHOWN.encode(buffer, worker.shown);
            buffer.writeVarInt(worker.experience);
            buffer.writeBoolean(worker.busy);
            buffer.writeBoolean(worker.replaceable);
            buffer.writeBoolean(worker.away);
            ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buffer, worker.refusal);
            buffer.writeVarInt(worker.stays);
        }, buffer -> new Worker(SHOWN.decode(buffer), buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buffer), buffer.readVarInt()));
    }

    private static final StreamCodec<ByteBuf, Optional<String>> WISH = ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8);

    /** The item came with {@link StallItem}. {@code paidIn}: real items for buying, {@code count}: pieces of the goods, {@code locked}: a box in it is not empty.
     * {@code wish}: buys everything with certain properties, see {@link com.drehverschluss.tradescope.stall.Wish}. {@code trouble}: why the row stands still. {@code lost}: items in
     * it that belong to a mod that is not there. {@code money}: the price in the smallest coin, 0 if it is {@code price}. {@code paid}: what was paid in of it. */
    public record Shown(int id, long mark, boolean buys, int amount, List<ItemStack> price, int count, List<ItemStack> paidIn, boolean locked, Optional<String> wish, Optional<Component> trouble, int lost, long money, long paid) {
        static final StreamCodec<RegistryFriendlyByteBuf, Shown> STREAM_CODEC = StreamCodec.ofMember(Shown::write, Shown::read);

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeVarInt(id).writeVarLong(mark).writeBoolean(buys).writeVarInt(amount).writeVarInt(count).writeBoolean(locked);
            ItemStack.LIST_STREAM_CODEC.encode(buffer, price);
            ItemStack.LIST_STREAM_CODEC.encode(buffer, paidIn);
            WISH.encode(buffer, wish);
            ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buffer, trouble);
            buffer.writeVarInt(lost).writeVarLong(money).writeVarLong(paid);
        }

        private static Shown read(RegistryFriendlyByteBuf buffer) {
            int id = buffer.readVarInt();
            long mark = buffer.readVarLong();
            boolean buys = buffer.readBoolean();
            int amount = buffer.readVarInt(), count = buffer.readVarInt();
            boolean locked = buffer.readBoolean();
            return new Shown(id, mark, buys, amount, ItemStack.LIST_STREAM_CODEC.decode(buffer), count, ItemStack.LIST_STREAM_CODEC.decode(buffer), locked, WISH.decode(buffer), ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buffer), buffer.readVarInt(), buffer.readVarLong(), buffer.readVarLong());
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
        buffer.writeVarInt(lost);
        NEARBY.encode(buffer, nearby);
        buffer.writeBoolean(takesIn).writeBoolean(forOwners).writeBoolean(pausing).writeBoolean(operator).writeBoolean(hires);
        buffer.writeOptional(worker, (to, one) -> Worker.STREAM_CODEC.encode(buffer, one));
        StallFilters.STREAM_CODEC.encode(buffer, filters);
        buffer.writeVarInt(templates).writeVarLong(income).writeVarLong(room);
    }

    private static StallView read(RegistryFriendlyByteBuf buffer) {
        return new StallView(buffer.readVarInt(), buffer.readVarInt(), ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buffer), StallData.STREAM_CODEC.decode(buffer), buffer.readBoolean(), buffer.readBoolean(),
            Level.STREAM_CODEC.decode(buffer), Stalls.STREAM_CODEC.decode(buffer), ROWS.decode(buffer), ItemStack.LIST_STREAM_CODEC.decode(buffer), buffer.readVarInt(),
            NEARBY.decode(buffer), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readOptional(from -> Worker.STREAM_CODEC.decode(buffer)),
            StallFilters.STREAM_CODEC.decode(buffer), buffer.readVarInt(), buffer.readVarLong(), buffer.readVarLong());
    }

    @Override
    public Type<StallView> type() {
        return TYPE;
    }
}
