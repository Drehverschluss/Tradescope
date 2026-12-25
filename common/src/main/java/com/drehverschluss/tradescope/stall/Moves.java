package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Changes the inventory of a player together with a stall: completely, or not at all. */
final class Moves {
    private Moves() {}

    static InventoryDraft draft(ServerPlayer player) {
        return new InventoryDraft(player.getInventory().items, Inventory.getSelectionSize()); // new items go into the hotbar last
    }

    /** False if another mod that looks after inventories has failed; the player has the same items as before then. */
    static boolean write(ServerPlayer player, InventoryDraft draft) {
        Inventory inventory = player.getInventory();
        List<ItemStack> before = inventory.items.stream().map(ItemStack::copy).toList();
        try {
            draft.writeTo(inventory);
            return true;
        } catch (RuntimeException | LinkageError e) {
            for (int i = 0; i < before.size(); i++) inventory.items.set(i, before.get(i));
            Constants.LOG.error("The inventory of {} could not be changed, nothing has moved", player.getScoreboardName(), e);
            return false;
        }
    }
}
