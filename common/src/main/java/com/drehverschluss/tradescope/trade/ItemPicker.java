package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.inventory.InventoryDraft;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;

/**
 * Chooses the items for an offer: only items with nothing special on them, the most worn one first, then small stacks, the
 * hotbar last. Special items are only used if the player clicked them.
 */
public final class ItemPicker {
    /** No slot clicked: choose automatically. */
    public static final int AUTOMATIC = -1;

    private ItemPicker() {}

    /**
     * Picks the items for some bundles and takes them out of the draft, so the next line only sees what is left.
     *
     * @param clicked slot the player clicked, or {@link #AUTOMATIC}. It is used first, then only identical items. It counts
     *                for the first cost that comes from the inventory.
     * @return empty (and the draft unchanged) if there are not enough suitable items
     */
    public static Optional<List<SlotUse>> pick(OfferTerms terms, int bundles, InventoryDraft left, int clicked) {
        List<SlotUse> uses = new ArrayList<>();
        int[] planned = new int[left.size()];
        boolean clickA = terms.itemsA() > 0;
        if (!pick(terms, true, terms.offer().getItemCostA(), (long) terms.itemsA() * bundles, left, planned, clickA ? clicked : AUTOMATIC, uses)) return Optional.empty();
        if (terms.itemsB() > 0 && !pick(terms, false, terms.offer().getItemCostB().orElseThrow(), (long) terms.itemsB() * bundles, left, planned,
            clickA ? AUTOMATIC : clicked, uses)) return Optional.empty();
        uses.forEach(use -> left.take(use.slot(), use.count()));
        return Optional.of(uses);
    }

    private static boolean pick(OfferTerms terms, boolean first, ItemCost cost, long needed, InventoryDraft left, int[] planned, int clicked, List<SlotUse> uses) {
        if (needed == 0) return true;
        ItemStack wanted = clicked == AUTOMATIC ? ItemStack.EMPTY : left.get(clicked);
        List<Integer> slots = IntStream.range(0, left.size()).filter(i -> {
            ItemStack stack = left.get(i);
            if (stack.getCount() <= planned[i] || !(clicked == AUTOMATIC ? isPlain(stack, cost) : ItemStack.isSameItemSameComponents(stack, wanted))) return false;
            return terms.accepts(first, stack);
        }).boxed().sorted(Comparator.<Integer>comparingInt(i -> i == clicked ? 0 : 1).thenComparingInt(i -> -left.get(i).getDamageValue())
            .thenComparingInt(i -> left.get(i).getCount()).thenComparingInt(i -> i < 9 ? 1 : 0)).toList();
        for (int i : slots) {
            int count = (int) Math.min(needed, left.get(i).getCount() - planned[i]);
            uses.add(new SlotUse(i, count, !isPlain(left.get(i), cost)));
            planned[i] += count;
            needed -= count;
            if (needed == 0) return true;
        }
        return false;
    }

    /** Nothing on the item except wear and what the offer itself asks for: no name, no enchantment, no content. */
    public static boolean isPlain(ItemStack stack, ItemCost cost) {
        DataComponentPatch asked = cost.components().asPatch();
        for (Map.Entry<DataComponentType<?>, Optional<?>> entry : stack.getComponentsPatch().entrySet()) {
            if (entry.getKey() != DataComponents.DAMAGE && !entry.getValue().equals(asked.get(entry.getKey()))) return false;
        }
        return true;
    }
}
