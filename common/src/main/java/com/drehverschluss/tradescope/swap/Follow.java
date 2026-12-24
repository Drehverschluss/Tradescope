package com.drehverschluss.tradescope.swap;

import com.drehverschluss.tradescope.trade.SlotUse;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Finds the offered items in the inventory as it is now. They stay there until the swap, so they can be moved, used up or changed at
 * any time, by the player, by other mods, or by themselves.
 *
 * @param offer   what is still there, with the slots it is in now
 * @param changed things that have other data now than before, for example a backpack that is collecting something
 */
record Follow(List<SlotUse> offer, List<Changed> changed) {
    /** The same thing before and after it has changed by itself. */
    record Changed(ItemStack before, ItemStack now) {}

    /** @param before the inventory at the last look: an item can only have changed itself if it was not somewhere else before */
    static Follow follow(List<SlotUse> offer, List<ItemStack> inventory, List<ItemStack> before) {
        int[] free = inventory.stream().mapToInt(ItemStack::getCount).toArray();
        int[] open = offer.stream().mapToInt(SlotUse::count).toArray();
        List<List<SlotUse>> found = new ArrayList<>();
        for (int i = 0; i < open.length; i++) {
            found.add(new ArrayList<>());
            open[i] -= take(offer.get(i), offer.get(i).slot(), open[i], inventory, free, found.get(i));
        }
        for (int i = 0; i < open.length; i++) {
            // Like everywhere: nothing comes out of the hotbar that was not clicked there.
            for (int slot = offer.get(i).slot() < Inventory.getSelectionSize() ? 0 : Inventory.getSelectionSize(); slot < free.length && open[i] > 0; slot++) {
                open[i] -= take(offer.get(i), slot, open[i], inventory, free, found.get(i));
            }
        }
        List<Changed> changed = new ArrayList<>();
        for (int i = 0; i < open.length; i++) {
            SlotUse use = offer.get(i);
            ItemStack now = inventory.get(use.slot());
            if (open[i] <= 0 || free[use.slot()] <= 0 || !now.is(use.item().getItem()) || isIn(inventory, use.item()) || isIn(before, now)) continue;
            SlotUse other = new SlotUse(use.slot(), use.count(), now.copyWithCount(1));
            take(other, use.slot(), open[i], inventory, free, found.get(i));
            changed.add(new Changed(use.item(), other.item()));
        }
        List<SlotUse> all = new ArrayList<>();
        for (List<SlotUse> uses : found) for (SlotUse use : uses) Places.add(all, use);
        return new Follow(List.copyOf(all), changed);
    }

    private static boolean isIn(List<ItemStack> inventory, ItemStack item) {
        return inventory.stream().anyMatch(stack -> ItemStack.isSameItemSameComponents(stack, item));
    }

    private static int take(SlotUse use, int slot, int most, List<ItemStack> inventory, int[] free, List<SlotUse> found) {
        int count = Math.min(most, free[slot]);
        if (count <= 0 || !ItemStack.isSameItemSameComponents(inventory.get(slot), use.item())) return 0;
        free[slot] -= count;
        found.add(new SlotUse(slot, count, use.item()));
        return count;
    }
}
