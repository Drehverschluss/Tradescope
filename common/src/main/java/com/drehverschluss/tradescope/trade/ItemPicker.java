package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.inventory.InventoryDraft;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;

/**
 * Chooses the items for an offer: only items with nothing special on them, the most worn one first, then small stacks.
 * Special items are only used if the player clicked them. The hotbar is protected: nothing is ever taken from it but money.
 */
public final class ItemPicker {
    private ItemPicker() {}

    /** A slot the player clicked and what was in it. It is used first, then only identical items. */
    public record Clicked(int slot, ItemStack like) {}

    /**
     * @param reason OK, or why there are not enough suitable items
     * @param uses   items for the first cost, then for the second one; empty if refused
     */
    public record Pick(TradeReason reason, List<SlotUse> uses) {}

    /** May this slot not be used for a trade? The hotbar holds weapons and tools, but money counts everywhere. */
    public static boolean isProtected(Currency currency, int slot, ItemStack stack) {
        return slot < Inventory.getSelectionSize() && !currency.isMoney(stack);
    }

    /**
     * Picks the items for some bundles and takes them out of the draft, so the next line only sees what is left. If there
     * are not enough the draft stays unchanged.
     *
     * @param clicked null: choose automatically. It counts for the first cost that takes this item, the other one is chosen automatically.
     */
    public static Pick pick(Currency currency, OfferTerms terms, int bundles, InventoryDraft left, @Nullable Clicked clicked) {
        List<SlotUse> uses = new ArrayList<>();
        int[] planned = new int[left.size()];
        Clicked open = clicked;
        for (boolean first : new boolean[] {true, false}) {
            int perBundle = first ? terms.itemsA() : terms.itemsB();
            if (perBundle == 0) continue;
            ItemCost cost = first ? terms.offer().getItemCostA() : terms.offer().getItemCostB().orElseThrow();
            Clicked here = open != null && terms.accepts(first, open.like()) ? open : null;
            if (here != null) open = null;
            Search search = new Search(currency, terms, first, cost, left, planned, here);
            long needed = (long) perBundle * bundles;
            if (!search.take(needed, uses)) return new Pick(search.whyNot(needed), List.of());
        }
        uses.forEach(use -> left.take(use.slot(), use.count()));
        return new Pick(TradeReason.OK, uses);
    }

    /** Items for one cost. */
    private record Search(Currency currency, OfferTerms terms, boolean first, ItemCost cost, InventoryDraft left, int[] planned, @Nullable Clicked clicked) {
        private int free(int slot) {
            return left.get(slot).getCount() - planned[slot];
        }

        private boolean suits(int slot, boolean special, boolean hotbar) {
            ItemStack stack = left.get(slot);
            if (free(slot) <= 0 || !hotbar && isProtected(currency, slot, stack)) return false;
            return (special || (clicked == null ? isPlain(stack, cost) : ItemStack.isSameItemSameComponents(stack, clicked.like()))) && terms.accepts(first, stack);
        }

        private boolean take(long needed, List<SlotUse> uses) {
            List<Integer> slots = IntStream.range(0, left.size()).filter(i -> suits(i, false, false)).boxed()
                .sorted(Comparator.<Integer>comparingInt(i -> clicked != null && i == clicked.slot() ? 0 : 1).thenComparingInt(i -> -left.get(i).getDamageValue())
                    .thenComparingInt(i -> left.get(i).getCount())).toList();
            if (slots.stream().mapToLong(this::free).sum() < needed) return false;
            for (int i : slots) {
                if (needed == 0) break;
                int count = (int) Math.min(needed, free(i));
                uses.add(new SlotUse(i, count, left.get(i).copyWithCount(1)));
                planned[i] += count;
                needed -= count;
            }
            return true;
        }

        private long count(boolean special, boolean hotbar) {
            return IntStream.range(0, left.size()).filter(i -> suits(i, special, hotbar)).mapToLong(this::free).sum();
        }

        private TradeReason whyNot(long needed) {
            if (count(false, true) >= needed) return TradeReason.ONLY_IN_HOTBAR;
            return clicked == null && count(true, false) >= needed ? TradeReason.SPECIAL_ITEM : TradeReason.ITEMS_MISSING;
        }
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
