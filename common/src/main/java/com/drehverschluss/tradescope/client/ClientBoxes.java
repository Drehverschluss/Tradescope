package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.network.LockedSlots;
import net.minecraft.client.Minecraft;

/** Which items of the own inventory are locked in the open window. Only the server knows, the client shows it. */
public final class ClientBoxes {
    private static LockedSlots locked = new LockedSlots(0, 0);

    private ClientBoxes() {}

    static void receive(LockedSlots now) {
        locked = now;
    }

    /** @param slot of the inventory, the one behind the last is the item at the mouse, everything beyond is free */
    public static boolean isLocked(int slot) {
        var player = Minecraft.getInstance().player;
        return player != null && slot >= 0 && slot < Long.SIZE && player.containerMenu.containerId == locked.containerId() && (locked.slots() >> slot & 1) != 0;
    }

    /** A new trade between players uses the same menu as the last one. */
    static void clear() {
        locked = new LockedSlots(0, 0);
    }
}
