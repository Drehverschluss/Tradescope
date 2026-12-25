package com.drehverschluss.tradescope.stall;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Why a stall cannot be placed, turned or taken down, and the place it is about. */
public record StallTrouble(Reason reason, BlockPos pos, Component what) {
    public enum Reason {
        HEIGHT, BORDER, UNLOADED, BLOCK, FLUID, ENTITY, YOU, GROUND, GONE, NOT_YOURS, FORBIDDEN, NOT_EMPTY, INVENTORY_FULL, DISMISS_FIRST, BUSY, NO_PLACE, BROKEN, WAIT;

        public String key() {
            return "tradescope.stall.trouble." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    StallTrouble(Reason reason, BlockPos pos) {
        this(reason, pos, Component.empty());
    }

    public Component text() {
        return Component.translatable(reason.key(), what);
    }
}
