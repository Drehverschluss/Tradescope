package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;

/** Decides whether the trade window of Tradescope opens. */
public final class TradeScreens {
    private TradeScreens() {}

    /**
     * The screen to show instead of the one that is about to open, or the same one. Only the vanilla window itself is
     * replaced: a mod with a window of its own keeps it. Without Tradescope on the server the vanilla window stays.
     */
    public static Screen replace(Screen opening) {
        if (opening == null || opening.getClass() != MerchantScreen.class || !ClientServices.CLIENT.screenEnabled() || !Services.NETWORK.serverHasTradescope()) return opening;
        return new TradeScreen(((MerchantScreen) opening).getMenu(), Minecraft.getInstance().player.getInventory(), opening.getTitle());
    }
}
