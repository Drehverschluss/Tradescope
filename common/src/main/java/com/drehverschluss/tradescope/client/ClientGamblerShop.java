package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.gambler.GamblerCommand;
import com.drehverschluss.tradescope.gambler.ShopRecipe;
import com.drehverschluss.tradescope.network.GamblerNews;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

/**
 * The egg of the gambler lies in the creative inventory, and with it in lists of items, as long as he turns up on this server, and his shop as long as somebody can craft it. Commands still
 * give both to operators.
 */
public final class ClientGamblerShop {
    private static boolean shown, comes;

    private ClientGamblerShop() {}

    public static boolean isThere() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.getRecipeManager().byKey(ShopRecipe.ID).isPresent();
    }

    /** Does he turn up here? */
    public static boolean comes() {
        return comes;
    }

    /** The recipes have come. Lists of items read everything again by themselves then. */
    public static void updated() {
        if (shown == isThere()) return;
        shown = !shown;
        ClientMysteries.rebuildTabs();
    }

    static void receive(GamblerNews news) {
        if (comes == news.comes()) return;
        List<ItemStack> egg = List.of(new ItemStack(GamblerCommand.egg));
        comes = news.comes();
        ClientMysteries.rebuildTabs();
        if (news.alone()) ItemLists.changed(comes ? List.of() : egg, comes ? egg : List.of());
    }

    /** Another server may never say anything about him. */
    public static void clear() {
        comes = false;
    }
}
