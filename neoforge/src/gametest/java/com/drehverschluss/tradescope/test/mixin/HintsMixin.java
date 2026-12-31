package com.drehverschluss.tradescope.test.mixin;

import com.drehverschluss.tradescope.test.ClientInput;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.spongepowered.asm.mixin.Mixin;

/** Counts the hints that are really drawn, whoever draws them. Lower priority: inside of the one that hides some of them. */
@Mixin(value = GuiGraphics.class, priority = 900)
abstract class HintsMixin {
    @WrapMethod(method = "renderTooltipInternal")
    private void count(Font font, List<ClientTooltipComponent> lines, int mouseX, int mouseY, ClientTooltipPositioner positioner, Operation<Void> draw) {
        if (!lines.isEmpty() && !ClientInput.isTipOfTrashSlot(lines)) {
            ClientInput.hints++;
            ClientInput.lastHint = lines;
            int width = lines.stream().mapToInt(line -> line.getWidth(font)).max().orElse(0), height = lines.stream().mapToInt(ClientTooltipComponent::getHeight).sum() - (lines.size() == 1 ? 2 : 0);
            var place = positioner.positionTooltip(((GuiGraphics) (Object) this).guiWidth(), ((GuiGraphics) (Object) this).guiHeight(), mouseX, mouseY, width, height);
            ClientInput.lastBox = new int[] {place.x(), place.y(), width, height};
        }
        draw.call(font, lines, mouseX, mouseY, positioner);
    }
}
