package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.network.LockedSlots;
import com.drehverschluss.tradescope.platform.Services;
import java.util.Arrays;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Tells the client of an open window which items of its inventory are locked because something is in them. */
public final class BoxWatch {
    /** Ticks between two looks at items that have not changed: some mods keep the content of a box somewhere else. */
    private static final int PAUSE = 10;
    private static final long NOTHING_SENT = -1;
    /** The one behind the inventory is the item at the mouse. */
    private final ItemStack[] seen = new ItemStack[Inventory.INVENTORY_SIZE + 1];
    private long locked, sent = NOTHING_SENT;

    public BoxWatch() {
        Arrays.fill(seen, ItemStack.EMPTY);
    }

    public void update(ServerPlayer player, int containerId) {
        List<ItemStack> inventory = player.getInventory().items;
        boolean lookAgain = sent == NOTHING_SENT || player.server.getTickCount() % PAUSE == 0;
        for (int slot = 0; slot < seen.length; slot++) {
            ItemStack now = slot < inventory.size() ? inventory.get(slot) : player.containerMenu.getCarried();
            boolean same = ItemStack.isSameItemSameComponents(seen[slot], now);
            if (same && (!lookAgain || now.getComponentsPatch().isEmpty())) continue;
            if (!same) seen[slot] = now.copy();
            locked = Boxes.isLocked(now) ? locked | 1L << slot : locked & ~(1L << slot);
        }
        if (locked == sent) return;
        sent = locked;
        Services.NETWORK.sendToPlayer(player, new LockedSlots(containerId, locked));
    }
}
