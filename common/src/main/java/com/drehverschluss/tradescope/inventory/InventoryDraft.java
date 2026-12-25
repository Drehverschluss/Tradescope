package com.drehverschluss.tradescope.inventory;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * A working copy of inventory slots: take items out, put items in, and write the result back only once everything fits.
 * Until {@link #writeTo} the real inventory is untouched, so throwing the draft away undoes everything. Knows nothing
 * about merchants.
 */
public final class InventoryDraft {
    private final ItemStack[] slots;
    private final int fillFrom;

    public InventoryDraft(List<ItemStack> source) {
        this(source, 0);
    }

    /** @param fillFrom new items go into the slots from this one on; the slots before it are only used when those are full */
    public InventoryDraft(List<ItemStack> source, int fillFrom) {
        slots = source.stream().map(ItemStack::copy).toArray(ItemStack[]::new);
        this.fillFrom = fillFrom;
    }

    public int size() {
        return slots.length;
    }

    /** What is left in a slot; for reading only. */
    public ItemStack get(int slot) {
        return slots[slot];
    }

    /** Number of matching items. */
    public long count(Predicate<ItemStack> which) {
        long count = 0;
        for (ItemStack stack : slots) if (!stack.isEmpty() && which.test(stack)) count += stack.getCount();
        return count;
    }

    /** Takes items from one slot; false (and no change) if it does not hold that many. */
    public boolean take(int slot, int count) {
        if (count < 0 || count > slots[slot].getCount()) return false;
        slots[slot].shrink(count);
        return true;
    }

    /** Takes matching items, small stacks first because that frees slots; false (and no change) if there are too few. */
    public boolean take(Predicate<ItemStack> which, long count) {
        if (count < 0 || count(which) < count) return false;
        int[] order = IntStream.range(0, slots.length).filter(i -> !slots[i].isEmpty() && which.test(slots[i])).boxed()
            .sorted((a, b) -> Integer.compare(slots[a].getCount(), slots[b].getCount())).mapToInt(Integer::intValue).toArray();
        for (int i : order) {
            int n = (int) Math.min(count, slots[i].getCount());
            slots[i].shrink(n);
            count -= n;
        }
        return true;
    }

    /** Puts items in, first onto matching stacks, then into empty slots. False if not everything fits: discard the draft then. */
    public boolean insert(ItemStack what, long count) {
        return insertSome(what, count) == 0;
    }

    /** The same, but what fits stays in. Returns how many did not fit. */
    public long insertSome(ItemStack what, long count) {
        if (what.isEmpty() || count <= 0) return 0;
        return insert(what, insert(what, count, fillFrom, slots.length), 0, fillFrom);
    }

    /** What is in the slots now. */
    public List<ItemStack> contents() {
        return Stream.of(slots).map(ItemStack::copy).toList();
    }

    /** Returns what did not fit into this range. */
    private long insert(ItemStack what, long count, int from, int to) {
        int max = what.getMaxStackSize();
        for (int i = from; i < to && count > 0; i++) {
            ItemStack stack = slots[i];
            if (stack.isEmpty() || stack.getCount() >= max || !ItemStack.isSameItemSameComponents(stack, what)) continue;
            int n = (int) Math.min(count, max - stack.getCount());
            stack.grow(n);
            count -= n;
        }
        for (int i = from; i < to && count > 0; i++) {
            if (!slots[i].isEmpty()) continue;
            int n = (int) Math.min(count, max);
            slots[i] = what.copyWithCount(n);
            count -= n;
        }
        return count;
    }

    /** Writes the changed slots back. Slot numbers are those of the list the draft was made from. */
    public void writeTo(Container inventory) {
        for (int i = 0; i < slots.length; i++) {
            if (!ItemStack.matches(slots[i], inventory.getItem(i))) inventory.setItem(i, slots[i].copy());
        }
        inventory.setChanged();
    }
}
