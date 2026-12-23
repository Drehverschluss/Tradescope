package com.drehverschluss.tradescope.compat.jei;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import java.util.Optional;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IClickableIngredient;
import net.minecraft.resources.ResourceLocation;

/**
 * Only loaded by JEI itself. Tells JEI which goods or which item on the table is under the mouse, for the recipe keys. They
 * are in no slot, so JEI cannot find them alone.
 */
@JeiPlugin
public class TradescopeJeiPlugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "jei_plugin");
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiContainerHandler(TradeScreen.class, new IGuiContainerHandler<TradeScreen>() {
            @Override
            public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(IClickableIngredientFactory factory, TradeScreen screen, double mouseX, double mouseY) {
                return screen.shownItemAt(mouseX, mouseY)
                    .flatMap(shown -> factory.createBuilder(shown.stack()).buildWithArea(screen.getGuiLeft() + shown.x(), screen.getGuiTop() + shown.y(), 16, 16));
            }
        });
    }
}
