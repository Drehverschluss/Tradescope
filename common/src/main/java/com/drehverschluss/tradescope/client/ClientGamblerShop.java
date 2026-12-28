package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.gambler.ShopRecipe;
import net.minecraft.client.Minecraft;

/** The shop of the gambler lies in the creative inventory, and with it in lists of items, as long as somebody can craft it on this server. */
public final class ClientGamblerShop {
    private static boolean shown;

    private ClientGamblerShop() {}

    public static boolean isThere() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.getRecipeManager().byKey(ShopRecipe.ID).isPresent();
    }

    /** The recipes have come. Lists of items read everything again by themselves then. */
    public static void updated() {
        if (shown == isThere()) return;
        shown = !shown;
        ClientMysteries.rebuildTabs();
    }
}
