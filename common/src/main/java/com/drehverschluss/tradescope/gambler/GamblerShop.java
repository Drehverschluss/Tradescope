package com.drehverschluss.tradescope.gambler;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallItem;
import com.drehverschluss.tradescope.stall.Stalls;
import net.minecraft.world.item.ItemStack;

/** The shop only the gambler works in: the usual item with another form. */
public final class GamblerShop {
    private GamblerShop() {}

    public static ItemStack item() {
        return Stalls.toItem(StallData.NEW.withForm(Gambler.ID));
    }

    /** What tells one shop from another in lists of items and in their recipes. Whose it is or how far it has come does not matter there. */
    public static String kind(ItemStack stack) {
        return StallItem.data(stack).form().toString();
    }
}
