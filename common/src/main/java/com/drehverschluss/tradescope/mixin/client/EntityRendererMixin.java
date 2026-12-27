package com.drehverschluss.tradescope.mixin.client;

import com.drehverschluss.tradescope.client.stall.SaleSign;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Whoever decides that a name is shown, the game or another mod: here it is drawn. */
@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
    @Inject(method = "renderNameTag", at = @At("HEAD"))
    private void tradescope$hasName(Entity entity, net.minecraft.network.chat.Component name, com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light, float partialTick, CallbackInfo info) {
        SaleSign.named(entity);
    }
}
