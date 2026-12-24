package com.drehverschluss.tradescope.platform.services;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Sends packets. The other side may not have Tradescope, then nothing is sent and the result is false. */
public interface INetworkHelper {
    boolean sendToPlayer(ServerPlayer player, CustomPacketPayload packet);

    boolean playerHasTradescope(ServerPlayer player);

    /** Client only: does the server have Tradescope? */
    boolean serverHasTradescope();

    /** Client only. */
    boolean sendToServer(CustomPacketPayload packet);
}
