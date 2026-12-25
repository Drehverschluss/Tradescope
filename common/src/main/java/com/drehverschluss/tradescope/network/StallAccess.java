package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.world.entity.player.Player;

/** Is there a way from the trade window to the page of the stall? Operators have it in creative mode, and that can change while the window is open. */
public enum StallAccess {
    NONE, IN_CREATIVE, ALWAYS;

    public static final StreamCodec<ByteBuf, StallAccess> STREAM_CODEC = ByteBufCodecs.idMapper(ByIdMap.continuous(StallAccess::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), StallAccess::ordinal);

    static StallAccess of(Player player, StallEntity stall) {
        StallData data = stall.look().data();
        return data.isOwner(player.getUUID()) ? ALWAYS : Stalls.isOperator(player) ? IN_CREATIVE : NONE;
    }

    public boolean isOpen(Player player) {
        return this == ALWAYS || this == IN_CREATIVE && player.isCreative();
    }
}
