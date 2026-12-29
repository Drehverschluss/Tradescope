package com.drehverschluss.tradescope.mixin.client;

import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.screen.InventoryPurse;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.spongepowered.asm.mixin.Mixin;

/** Around the whole method: Tooltip Overhaul draws hints at its very beginning, and then there is no event for them. */
@Mixin(GuiGraphics.class)
abstract class GuiGraphicsMixin {
    @WrapMethod(method = "renderTooltipInternal")
    private void tradescope$noneBelowPurse(Font font, List<ClientTooltipComponent> lines, int mouseX, int mouseY, ClientTooltipPositioner positioner, Operation<Void> draw) {
        if (!InventoryPurse.hidesHint(Minecraft.getInstance().screen, ItemLists.mouseX(), ItemLists.mouseY())) draw.call(font, lines, mouseX, mouseY, positioner);
    }
}
