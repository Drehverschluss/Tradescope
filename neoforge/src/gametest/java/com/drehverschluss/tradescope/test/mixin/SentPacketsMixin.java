package com.drehverschluss.tradescope.test.mixin;

import com.drehverschluss.tradescope.test.ClientInput;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Notes every packet of the client that could move items. */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class SentPacketsMixin {
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"))
    private void tradescope_tests$note(Packet<?> packet, CallbackInfo callback) {
        ClientInput.sent(packet);
    }
}
