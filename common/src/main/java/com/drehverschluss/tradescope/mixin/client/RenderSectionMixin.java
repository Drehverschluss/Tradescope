package com.drehverschluss.tradescope.mixin.client;

import com.drehverschluss.tradescope.client.stall.SectionWatch;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Counts how often a section was begun to be built and which of them can be seen. Beginning a new one ends the one before, so the last one begun is the one that arrives. */
@Mixin(SectionRenderDispatcher.RenderSection.class)
abstract class RenderSectionMixin implements SectionWatch.Counted {
    @Unique
    private volatile int tradescope$begun, tradescope$shown;

    @Inject(method = "createCompileTask", at = @At("RETURN"))
    private void tradescope$begin(CallbackInfoReturnable<?> info) {
        tradescope$begun++;
    }

    @Inject(method = "setCompiled", at = @At("RETURN"))
    private void tradescope$arrive(CallbackInfo info) {
        tradescope$shown = tradescope$begun;
    }

    @Override
    public int tradescope$begun() {
        return tradescope$begun;
    }

    @Override
    public int tradescope$shown() {
        return tradescope$shown;
    }
}
