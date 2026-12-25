package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.platform.Services;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What the owner has reached by selling at this stall. It is kept apart from the level the stall shows ({@link StallData#tier}): with a merchant behind the counter
 * the stall shows the level of the merchant, and this waits until the owner sells there again. Only the owner needs it, so it is never sent to everybody nearby.
 */
public record StallProgress(int tier, int experience, List<Customer> customers) {
    /** A day of playing time, however long somebody sleeps. */
    public static final int DAY = 24_000;

    /** Trades that have given experience. @param since game time of the first one */
    public record Customer(UUID id, long since, int trades) {
        static final Codec<Customer> CODEC = RecordCodecBuilder.create(customer -> customer.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Customer::id), Codec.LONG.fieldOf("since").forGetter(Customer::since), Codec.INT.fieldOf("trades").forGetter(Customer::trades)).apply(customer, Customer::new));

        /** Also if the stall comes from a world that is older. */
        private boolean isOver(long now) {
            return now - since >= DAY || now < since;
        }
    }

    public static final StallProgress NEW = new StallProgress(1, 0);
    public static final Codec<StallProgress> CODEC = RecordCodecBuilder.create(progress -> progress.group(
        Codec.intRange(1, StallData.TIERS).optionalFieldOf("tier", 1).forGetter(StallProgress::tier),
        Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("experience", 0).forGetter(StallProgress::experience),
        Customer.CODEC.listOf().lenientOptionalFieldOf("customers", List.of()).forGetter(StallProgress::customers)).apply(progress, StallProgress::new));
    /** Without the customers: an item in a hand or on the ground is sent to everybody nearby, and it is nobody's business who has bought there. */
    private static final StreamCodec<ByteBuf, StallProgress> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, StallProgress::tier, ByteBufCodecs.VAR_INT, StallProgress::experience, StallProgress::new);
    /** Registered by the loader as tradescope:stall_progress. Only on items that have more than the start of their level. */
    public static final DataComponentType<StallProgress> COMPONENT = DataComponentType.<StallProgress>builder().persistent(CODEC).networkSynchronized(STREAM_CODEC).build();

    public StallProgress {
        customers = List.copyOf(customers);
    }

    public StallProgress(int tier, int experience) {
        this(tier, experience, List.of());
    }

    /** After a trade of this customer. The same again if it brings nothing: too many trades today, or the highest level. */
    StallProgress after(UUID customer, long now) {
        int most = Services.CONFIG.stallTradesPerCustomer(), more = Services.CONFIG.stallExperiencePerTrade();
        if (tier >= StallData.TIERS || more <= 0) return this;
        List<Customer> today = new ArrayList<>(customers);
        today.removeIf(one -> one.isOver(now));
        Customer known = today.stream().filter(one -> one.id.equals(customer)).findFirst().orElse(new Customer(customer, now, 0));
        if (most >= 0 && known.trades >= most) return this;
        today.remove(known);
        if (most >= 0) today.add(new Customer(customer, known.since, known.trades + 1));
        int reached = tier, sum = (int) Math.min(Integer.MAX_VALUE, (long) experience + more);
        while (reached < StallData.TIERS && sum >= needed(reached + 1)) reached++;
        return new StallProgress(reached, sum, reached == StallData.TIERS ? List.of() : today);
    }

    /** A stall that starts with this level, for example from the creative menu. */
    public static StallProgress start(int tier) {
        return tier <= 1 ? NEW : new StallProgress(tier, needed(tier));
    }

    /** Experience a level begins with. */
    public static int needed(int tier) {
        List<? extends Integer> steps = Services.CONFIG.stallExperience();
        return tier <= 1 || steps.isEmpty() ? 0 : steps.get(Math.min(tier - 2, steps.size() - 1));
    }
}
