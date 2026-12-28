package com.drehverschluss.tradescope.mixin;

import com.drehverschluss.tradescope.mystery.MysterySource;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagNetworkSerialization;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The game sends every tag to every client. Those that say what mystery goods can become stay on the server, otherwise any list of items in a window would show them. */
@Mixin(TagNetworkSerialization.class)
abstract class TagNetworkSerializationMixin {
    @WrapOperation(method = "serializeToNetwork", at = @At(value = "NEW", target = "(Ljava/util/Map;)Lnet/minecraft/tags/TagNetworkSerialization$NetworkPayload;"))
    private static TagNetworkSerialization.NetworkPayload tradescope$keepSecret(Map<ResourceLocation, ?> tags, Operation<TagNetworkSerialization.NetworkPayload> payload) {
        tags.keySet().removeIf(MysterySource::isSecret);
        return payload.call(tags);
    }
}
