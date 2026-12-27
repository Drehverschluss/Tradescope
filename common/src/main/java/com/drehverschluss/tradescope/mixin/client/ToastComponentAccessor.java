package com.drehverschluss.tradescope.mixin.client;

import java.util.BitSet;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which places at the edge of the screen the toasts of the game are using. */
@Mixin(ToastComponent.class)
public interface ToastComponentAccessor {
    @Accessor("occupiedSlots")
    BitSet tradescope$occupiedSlots();
}
