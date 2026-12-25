package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.server.Pickup;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
abstract class PlayerMixin {
    /** Everything a player walks over ends up here first. */
    @Inject(method = "touch", at = @At("HEAD"), cancellable = true)
    private void tradescope$leaveOnGround(Entity touched, CallbackInfo callback) {
        if (Pickup.isRefused((Player) (Object) this, touched)) callback.cancel();
    }
}
