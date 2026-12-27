package com.drehverschluss.tradescope.limit;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;

/** A villager that knows which village it belongs to. Added by a mixin. */
public interface Settled {
    String KEY = "tradescope_village";

    /**
     * @param village number of the village
     * @param day     the last {@link TradeDay} it was looked at: until the next one it stays, wherever it is carried
     */
    record Home(int village, int day) {
        public static void save(@Nullable Home home, CompoundTag tag) {
            if (home != null) tag.putIntArray(KEY, new int[] {home.village, home.day});
        }

        @Nullable
        public static Home load(CompoundTag tag) {
            int[] saved = tag.getIntArray(KEY);
            return saved.length == 2 ? new Home(saved[0], saved[1]) : null;
        }
    }

    @Nullable
    Home tradescope$home();

    void tradescope$home(@Nullable Home home);
}
