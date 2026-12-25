package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.stall.Stalls.Spot;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Why a stall cannot be placed, turned or taken down, and the place it is about.
 *
 * @param way the stall whose way would be closed, on a marketplace
 */
public record StallTrouble(Reason reason, BlockPos pos, Component what, @Nullable Spot way) {
    public enum Reason {
        HEIGHT, BORDER, UNLOADED, BLOCK, FLUID, ENTITY, YOU, GROUND, GONE, NOT_YOURS, FORBIDDEN, NOT_EMPTY, INVENTORY_FULL, DISMISS_FIRST, BUSY, NO_PLACE, BROKEN, MISSING, WAIT,
        // marketplaces
        NOT_WHOLE, WAY_OF_OTHER, WAY_OF_THIS, WAY_BESIDE, WAY_BLOCKED, MARKET_CLOSED, MARKET_ONE, MARKET_MOST,
        // claims
        CLAIM_FIRST, CLAIMED, PARTY_CHUNK, PARTY_OWNER;

        public String key() {
            return "tradescope.stall.trouble." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public StallTrouble(Reason reason, BlockPos pos) {
        this(reason, pos, Component.empty());
    }

    public StallTrouble(Reason reason, BlockPos pos, Component what) {
        this(reason, pos, what, null);
    }

    public StallTrouble(Reason reason, BlockPos pos, Spot way) {
        this(reason, pos, Component.empty(), way);
    }

    public Component text() {
        return Component.translatable(reason.key(), what);
    }
}
