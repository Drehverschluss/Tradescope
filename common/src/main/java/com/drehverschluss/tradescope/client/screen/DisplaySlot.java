package com.drehverschluss.tradescope.client.screen;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Stands for an item that is in no real slot, so the game and other mods draw it and its tooltip like in every inventory. It
 * is in no menu and never handed to anything but drawing.
 */
final class DisplaySlot extends Slot {
    private ItemStack stack;

    DisplaySlot(ItemStack stack, int x, int y) {
        super(new SimpleContainer(1), 0, x, y);
        this.stack = stack;
    }

    /** The same place shows something else now. */
    void show(ItemStack stack) {
        this.stack = stack;
    }

    @Override
    public ItemStack getItem() {
        return stack;
    }
}
