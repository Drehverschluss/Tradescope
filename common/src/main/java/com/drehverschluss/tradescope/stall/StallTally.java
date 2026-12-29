package com.drehverschluss.tradescope.stall;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/**
 * Everything one stall has ever sold for one owner. It is saved in the same file as the goods, so after a crash both say the same. {@link StallTotals} adds them up.
 *
 * @param coins amounts of money, in the smallest coin
 * @param id another one as soon as somebody else sells here
 */
record StallTally(UUID id, UUID owner, long sales, long emeralds, long coins) {
    static final Codec<StallTally> CODEC = RecordCodecBuilder.create(tally -> tally.group(UUIDUtil.CODEC.fieldOf("id").forGetter(StallTally::id), UUIDUtil.CODEC.fieldOf("owner").forGetter(StallTally::owner),
        Codec.LONG.fieldOf("sales").forGetter(StallTally::sales), Codec.LONG.fieldOf("emeralds").forGetter(StallTally::emeralds), Codec.LONG.optionalFieldOf("coins", 0L).forGetter(StallTally::coins)).apply(tally, StallTally::new));

    StallTally with(long sales, long emeralds, long coins) {
        return new StallTally(id, owner, this.sales + sales, this.emeralds + emeralds, this.coins + coins);
    }
}
