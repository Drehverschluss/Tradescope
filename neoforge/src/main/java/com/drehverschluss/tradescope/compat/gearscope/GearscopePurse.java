package com.drehverschluss.tradescope.compat.gearscope;

import com.drehverschluss.gearscope.client.GearscopeScreen;
import com.drehverschluss.gearscope.client.GearscopeStyle;
import com.drehverschluss.gearscope.client.style.StyleColor;
import com.drehverschluss.gearscope.core.CoinPurse;
import com.drehverschluss.gearscope.core.GearscopeLayout;
import com.drehverschluss.gearscope.core.GearscopeServices;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.TradescopeNeoForgeClient;
import com.drehverschluss.tradescope.client.screen.InventoryPurse;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** The purse at the upper right of the window of Gearscope, where that mod shows the one of Numismatic Overhaul. Client only. */
public final class GearscopePurse implements InventoryPurse.Host {
    /** Between two buttons, like in the row of buttons on the other side. */
    private static final int BETWEEN = 2;

    private GearscopePurse() {}

    public static void init() {
        InventoryPurse.host = new GearscopePurse();
        NeoForge.EVENT_BUS.addListener(ContainerScreenEvent.Render.Background.class, event -> {
            AbstractContainerScreen<?> screen = event.getContainerScreen();
            if (InventoryPurse.isHosted(screen)) InventoryPurse.renderButton(event.getGuiGraphics(), screen, TradescopeNeoForgeClient.area(screen), event.getMouseX(), event.getMouseY());
        });
        // Last of all, but the item at the mouse still comes after it.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ContainerScreenEvent.Render.Foreground.class, event -> {
            AbstractContainerScreen<?> screen = event.getContainerScreen();
            if (!InventoryPurse.isHosted(screen)) return;
            GuiGraphics graphics = event.getGuiGraphics();
            graphics.pose().pushPose();
            graphics.pose().translate(-screen.getGuiLeft(), -screen.getGuiTop(), 0); // here everything starts at the corner of the window
            InventoryPurse.renderWindow(graphics, screen, TradescopeNeoForgeClient.area(screen), event.getMouseX(), event.getMouseY(), Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
            graphics.pose().popPose();
        });
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, event -> {
            if (event.getScreen() instanceof AbstractContainerScreen<?> screen && InventoryPurse.isHosted(screen)) InventoryPurse.renderHint(event.getGuiGraphics(), screen, TradescopeNeoForgeClient.area(screen), event.getMouseX(), event.getMouseY());
        });
        // Also if Gearscope opens itself again, for new accessory slots or another style.
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Closing.class, event -> { if (InventoryPurse.isHosted(event.getScreen())) InventoryPurse.replaced(); });
    }

    /** Read again every time: it moves with the style and with resource packs. */
    @Override
    @Nullable
    public InventoryPurse.Button button(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> window)) return null;
        try {
            if (!GearscopeScreen.class.isInstance(screen)) return null;
            GearscopeLayout layout = GearscopeLayout.current();
            int size = layout.purseButtonSize, x = window.getGuiLeft() + layout.purseButtonX;
            CoinPurse other = GearscopeServices.coinPurse();
            if (other != null) x -= size + BETWEEN; // the one of Numismatic Overhaul is there already
            return new InventoryPurse.Button(x, window.getGuiTop() + layout.purseButtonY, size, x + size);
        } catch (LinkageError | RuntimeException e) {
            failed(e);
            return null;
        }
    }

    @Override
    public void draw(GuiGraphics graphics, InventoryPurse.Button button, boolean bright) {
        try {
            int fill = GearscopeStyle.color(bright ? StyleColor.MOD_BUTTON_HOVER_FILL : StyleColor.MOD_BUTTON_FILL), border = GearscopeStyle.color(bright ? StyleColor.MOD_BUTTON_HOVER_BORDER : StyleColor.MOD_BUTTON_BORDER);
            graphics.fill(button.x(), button.y(), button.x() + button.size(), button.y() + button.size(), fill);
            graphics.renderOutline(button.x(), button.y(), button.size(), button.size(), border);
        } catch (LinkageError | RuntimeException e) {
            failed(e);
        }
    }

    /** Another version of Gearscope: from now on without the button. */
    private static void failed(Throwable e) {
        InventoryPurse.host = null;
        Constants.LOG.warn("The purse is no longer shown in the window of Gearscope", e);
    }
}
