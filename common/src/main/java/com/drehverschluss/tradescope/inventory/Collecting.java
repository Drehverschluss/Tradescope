package com.drehverschluss.tradescope.inventory;

import java.util.function.Predicate;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;

/**
 * A double click collects all items of a kind, in every window but that of a merchant: the game forbids it there for every slot, because of the result. In the windows of Tradescope there is no such
 * slot, so it works with the inventory. In the window of the game nothing changes: its client never asks for it.
 */
public final class Collecting {
    /** Whether the client shows this menu in a window of its own. */
    public static Predicate<MerchantMenu> inOwnWindow = menu -> false;

    private Collecting() {}

    /** On the server every slot of the inventory will do, whatever window the client has. */
    public static boolean isPossible(MerchantMenu menu, boolean onClient, Slot slot) {
        return slot.container instanceof Inventory && (!onClient || inOwnWindow.test(menu));
    }
}
