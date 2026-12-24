package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.network.ClientSender;
import com.drehverschluss.tradescope.network.swap.SwapOpened;
import com.drehverschluss.tradescope.platform.services.INetworkHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

public class NeoForgeNetworkHelper implements INetworkHelper {
    @Override
    public boolean sendToPlayer(ServerPlayer player, CustomPacketPayload packet) {
        if (player.connection == null || !player.connection.hasChannel(packet)) return false;
        player.connection.send(packet);
        return true;
    }

    @Override
    public boolean playerHasTradescope(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(SwapOpened.TYPE);
    }

    @Override
    public boolean serverHasTradescope() {
        return ClientSender.serverHasTradescope();
    }

    @Override
    public boolean sendToServer(CustomPacketPayload packet) {
        return ClientSender.send(packet);
    }
}
