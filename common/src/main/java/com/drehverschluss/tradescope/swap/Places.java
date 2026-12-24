package com.drehverschluss.tradescope.swap;

import com.drehverschluss.tradescope.trade.SlotUse;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/** How an offer lies in its ten places: identical items together, never more than one stack in a place, so every number is exact. */
public final class Places {
    public static final int MAX = 10;

    private Places() {}

    public static List<ItemStack> of(List<SlotUse> offer) {
        List<ItemStack> places = new ArrayList<>();
        for (ItemStack kind : kinds(offer)) {
            for (int left = kind.getCount(), most = Math.max(1, kind.getMaxStackSize()); left > 0; left -= most) places.add(kind.copyWithCount(Math.min(left, most)));
        }
        return places;
    }

    /** Every item once, in the order of the offer, with the whole amount (which may be more than a stack). */
    public static List<ItemStack> kinds(List<SlotUse> offer) {
        List<ItemStack> kinds = new ArrayList<>();
        for (SlotUse use : offer) {
            ItemStack same = kinds.stream().filter(kind -> ItemStack.isSameItemSameComponents(kind, use.item())).findFirst().orElse(null);
            if (same == null) kinds.add(use.item().copyWithCount(use.count()));
            else same.grow(use.count());
        }
        return kinds;
    }

    /** Puts something into an offer: one entry for each slot and item. */
    public static void add(List<SlotUse> offer, SlotUse more) {
        for (int i = 0; i < offer.size(); i++) {
            SlotUse use = offer.get(i);
            if (use.slot() != more.slot() || !ItemStack.isSameItemSameComponents(use.item(), more.item())) continue;
            offer.set(i, new SlotUse(use.slot(), use.count() + more.count(), use.item()));
            return;
        }
        offer.add(more);
    }

    /** Takes some of an item out of an offer, what came last goes first. */
    public static void take(List<SlotUse> offer, ItemStack like, int count) {
        for (int i = offer.size() - 1; i >= 0 && count > 0; i--) {
            SlotUse use = offer.get(i);
            if (!ItemStack.isSameItemSameComponents(use.item(), like)) continue;
            int taken = Math.min(count, use.count());
            count -= taken;
            if (taken == use.count()) offer.remove(i);
            else offer.set(i, new SlotUse(use.slot(), use.count() - taken, use.item()));
        }
    }

    /** How much of an item more (or less, negative) the second offer has. */
    public record Change(ItemStack item, int by) {}

    public static List<Change> changes(List<SlotUse> before, List<SlotUse> after) {
        List<Change> changes = new ArrayList<>();
        List<ItemStack> old = kinds(before), now = kinds(after);
        for (ItemStack kind : old) {
            int by = count(now, kind) - kind.getCount();
            if (by != 0) changes.add(new Change(kind.copyWithCount(1), by));
        }
        for (ItemStack kind : now) if (count(old, kind) == 0) changes.add(new Change(kind.copyWithCount(1), kind.getCount()));
        return changes;
    }

    private static int count(List<ItemStack> kinds, ItemStack like) {
        return kinds.stream().filter(kind -> ItemStack.isSameItemSameComponents(kind, like)).mapToInt(ItemStack::getCount).findFirst().orElse(0);
    }
}
