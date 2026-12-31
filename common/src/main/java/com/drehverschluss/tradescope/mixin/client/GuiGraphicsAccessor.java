package com.drehverschluss.tradescope.mixin.client;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The place where the game draws every tooltip, whatever is in it. So other mods still decide about frame and colors. */
@Mixin(GuiGraphics.class)
public interface GuiGraphicsAccessor {
    @Invoker("renderTooltipInternal")
    void tradescope$tooltip(Font font, List<ClientTooltipComponent> parts, int mouseX, int mouseY, ClientTooltipPositioner place);
}
