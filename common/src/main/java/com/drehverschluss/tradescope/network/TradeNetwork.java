package com.drehverschluss.tradescope.network;

import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Reroll;
import com.drehverschluss.tradescope.server.TradeExecutor;
import com.drehverschluss.tradescope.trade.TradeReason;
import net.minecraft.server.level.ServerPlayer;

/** Requests of the clients, handled on the server thread one after the other. Every request gets an answer. */
public final class TradeNetwork {
    /** Raise it when a packet changes. */
    public static final String VERSION = "1";

    private TradeNetwork() {}

    public static void onTrade(ServerPlayer player, TradeRequest request) {
        answer(player, request.containerId(), TradeExecutor.execute(player, request));
    }

    public static void onReroll(ServerPlayer player, RerollRequest request) {
        answer(player, request.containerId(), Reroll.execute(player, request));
    }

    private static void answer(ServerPlayer player, int containerId, TradeReason reason) {
        Services.NETWORK.sendToPlayer(player, TraderState.of(player, containerId, reason));
    }
}
