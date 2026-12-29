package com.drehverschluss.tradescope.client.screen;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;

/**
 * The own inventory with other places for its slots, for a window that has no menu of its own on the server. Every click goes to the menu of the player, so the item at the mouse is the one there.
 */
final class PlayerMenu extends InventoryMenu {
    private final Player player;

    PlayerMenu(Player player) {
        super(player.getInventory(), false, player);
        this.player = player;
    }

    @Override
    public ItemStack getCarried() {
        return player == null ? ItemStack.EMPTY : player.inventoryMenu.getCarried(); // the menu asks while it is still being made
    }

    @Override
    public void setCarried(ItemStack stack) {
        player.inventoryMenu.setCarried(stack);
    }
}
