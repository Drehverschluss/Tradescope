package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.stall.Stalls;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Client to server: how the stall in the hand is turned, in quarter turns. Only for the next click, the server checks the place itself. */
public record StallTurn(int turns) implements CustomPacketPayload {
    public static final Type<StallTurn> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "stall_turn"));
    public static final StreamCodec<ByteBuf, StallTurn> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(StallTurn::new, StallTurn::turns);

    public static void receive(ServerPlayer player, StallTurn packet) {
        Stalls.setTurns(player.getUUID(), packet.turns);
    }

    @Override
    public Type<StallTurn> type() {
        return TYPE;
    }
}
