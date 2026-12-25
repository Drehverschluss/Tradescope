package com.drehverschluss.tradescope.stall;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;

/**
 * Added to players and villagers. A mark that is saved with them in the same moment as what they have got out of the storage of the server ({@link KeptStalls}). After a crash it
 * tells which of the two files is right.
 */
public interface Handed {
    /** @param owner whose storage it was */
    record Mark(UUID owner, UUID number) {
        private static final String OWNER = "tradescope_handed_owner", NUMBER = "tradescope_handed_number";

        public static void save(@Nullable Mark mark, CompoundTag tag) {
            if (mark == null) return;
            tag.putUUID(OWNER, mark.owner);
            tag.putUUID(NUMBER, mark.number);
        }

        @Nullable
        public static Mark load(CompoundTag tag) {
            return tag.hasUUID(OWNER) && tag.hasUUID(NUMBER) ? new Mark(tag.getUUID(OWNER), tag.getUUID(NUMBER)) : null;
        }
    }

    @Nullable
    Mark tradescope$handed();

    void tradescope$handed(@Nullable Mark mark);
}
