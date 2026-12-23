package com.drehverschluss.tradescope.network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client only, kept apart so that a dedicated server never loads it. */
public final class ClientSender {
    private ClientSender() {}

    public static boolean send(CustomPacketPayload packet) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null || !connection.hasChannel(packet)) return false;
        connection.send(packet);
        return true;
    }
}
