package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.server.Pickup;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The same for mods that hand an item to the player without waiting until it is touched. It comes before the event other mods listen to. */
@Mixin({ItemEntity.class, AbstractArrow.class})
abstract class PickedUpMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void tradescope$leaveOnGround(Player player, CallbackInfo callback) {
        if (Pickup.isRefused(player, (Entity) (Object) this)) callback.cancel();
    }
}
