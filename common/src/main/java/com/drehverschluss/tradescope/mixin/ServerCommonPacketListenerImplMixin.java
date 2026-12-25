package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.server.Land;
import javax.annotation.Nullable;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
abstract class ServerCommonPacketListenerImplMixin {
    /** The preview of a stall asks other mods whether the player may build. They say no with a message, but nobody has clicked anything. */
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V", at = @At("HEAD"), cancellable = true)
    private void tradescope$onlyAsking(Packet<?> packet, @Nullable PacketSendListener listener, CallbackInfo info) {
        if ((packet instanceof ClientboundSystemChatPacket || packet instanceof ClientboundSetActionBarTextPacket) && (Object) this instanceof ServerGamePacketListenerImpl self && Land.isMuted(self.player)) info.cancel();
    }
}
