package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.swap.Swaps;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
    @Shadow
    public ServerPlayer player;

    /** Whoever takes an item into the hand has not agreed to the trade with another player any more. */
    @Inject(method = "handleContainerClick", at = @At("RETURN"))
    private void tradescope$somethingInTheHand(ServerboundContainerClickPacket packet, CallbackInfo info) {
        Swaps.clickedSlot(player);
    }

    /** The protection of the spawn stops every click before anybody else hears of it. Trading at a stall works there too, and so does placing one on a marketplace. */
    @WrapOperation(method = "handleUseItemOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;mayInteract(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean tradescope$stallsAtSpawn(ServerLevel level, Player player, BlockPos pos, Operation<Boolean> usual, ServerboundUseItemOnPacket packet) {
        return usual.call(level, player, pos) || level.getWorldBorder().isWithinBounds(pos) && Stalls.worksAtSpawn(player, level, packet.getHand(), packet.getHitResult());
    }
}
