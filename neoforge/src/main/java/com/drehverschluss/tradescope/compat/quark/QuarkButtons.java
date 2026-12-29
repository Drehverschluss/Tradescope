package com.drehverschluss.tradescope.compat.quark;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Beside an inventory in a window Quark has a button that sorts it, and others that move everything into the chest above. Without a chest there is only something to sort. Quark does not say which button
 * is which, so that is read from inside; if another version has changed there, none of them stays.
 */
public final class QuarkButtons {
    private static final String BUTTON = "org.violetmoon.quark.content.management.client.screen.widgets.MiniInventoryButton";
    /** The picture of the button that sorts. */
    private static final int SORTS = 0;
    private static boolean failed;

    private QuarkButtons() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ScreenEvent.Init.Post.class, event -> {
            if (!(event.getScreen() instanceof TradeScreen) && !(event.getScreen() instanceof SwapScreen)) return;
            for (GuiEventListener button : List.copyOf(event.getListenersList())) if (button.getClass().getName().equals(BUTTON) && !sorts(button)) event.removeListener(button);
        });
    }

    private static boolean sorts(GuiEventListener button) {
        if (failed) return false;
        try {
            Field picture = button.getClass().getDeclaredField("spriteType");
            picture.setAccessible(true);
            return picture.getInt(button) == SORTS;
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            Constants.LOG.warn("The button of Quark for sorting does not work in the trade window with this version: {}", e.toString());
            return false;
        }
    }
}
