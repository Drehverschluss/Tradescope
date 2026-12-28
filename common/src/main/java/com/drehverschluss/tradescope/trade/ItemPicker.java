package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.inventory.InventoryDraft;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;

/**
 * Chooses the items for an offer: only items with nothing special on them, the most worn one first, then small stacks.
 * Special items are only used if the player clicked them. The hotbar is protected in the same way: nothing is taken from it but money
 * and the very stack the player clicked there.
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

    /** Is nothing taken from this slot unless the player clicks it? The hotbar holds weapons and tools, but money counts everywhere. */
    public static boolean isProtected(Currency currency, int slot, ItemStack stack) {
        return slot < Inventory.getSelectionSize() && !currency.pays(stack);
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
            Search search = new Search(currency, terms, first, cost, left, planned, here, clicked != null && clicked.slot() < Inventory.getSelectionSize());
            long needed = (long) perBundle * bundles;
            if (!search.take(needed, uses)) return new Pick(search.whyNot(needed), List.of());
        }
        uses.forEach(use -> left.take(use.slot(), use.count()));
        return new Pick(TradeReason.OK, uses);
    }

    /** The same for single pieces of an offer that takes any number of them: as many as there are, but not more than this. */
    public static Pick pickPieces(Currency currency, OfferTerms terms, long atMost, InventoryDraft left, @Nullable Clicked clicked) {
        boolean first = terms.itemsA() > 0;
        ItemCost cost = first ? terms.offer().getItemCostA() : terms.offer().getItemCostB().orElseThrow();
        Clicked here = clicked != null && terms.accepts(first, clicked.like()) ? clicked : null;
        Search search = new Search(currency, terms, first, cost, left, new int[left.size()], here, clicked != null && clicked.slot() < Inventory.getSelectionSize());
        long pieces = Math.min(atMost, search.count(false, false));
        List<SlotUse> uses = new ArrayList<>();
        if (pieces <= 0 || !search.take(pieces, uses)) return new Pick(search.whyNot(1), List.of());
        uses.forEach(use -> left.take(use.slot(), use.count()));
        return new Pick(TradeReason.OK, uses);
    }

    /** Only what has to be given besides the pieces the player has chosen, the draft stays as it is. */
    public static Pick second(Currency currency, OfferTerms terms, int bundles, InventoryDraft left) {
        List<SlotUse> uses = new ArrayList<>();
        Search search = new Search(currency, terms, false, terms.offer().getItemCostB().orElseThrow(), left, new int[left.size()], null, false);
        long needed = (long) terms.itemsB() * bundles;
        return search.take(needed, uses) ? new Pick(TradeReason.OK, uses) : new Pick(search.whyNot(needed), List.of());
    }

    /** Items for one cost. */
    private record Search(Currency currency, OfferTerms terms, boolean first, ItemCost cost, InventoryDraft left, int[] planned, @Nullable Clicked clicked, boolean hotbarUsed) {
        private int free(int slot) {
            return left.get(slot).getCount() - planned[slot];
        }

        private boolean suits(int slot, boolean special, boolean hotbar) {
            ItemStack stack = left.get(slot);
            if (free(slot) <= 0 || !hotbar && !isClicked(slot) && isProtected(currency, slot, stack)) return false;
            return (special || (clicked == null ? terms.isExact() || isPlain(stack, cost) : ItemStack.isSameItemSameComponents(stack, clicked.like()))) && terms.accepts(first, stack);
        }

        private boolean isClicked(int slot) {
            return clicked != null && clicked.slot() == slot;
        }

        private boolean take(long needed, List<SlotUse> uses) {
            List<Integer> slots = IntStream.range(0, left.size()).filter(i -> suits(i, false, false)).boxed()
                .sorted(Comparator.<Integer>comparingInt(i -> isClicked(i) ? 0 : 1).thenComparingInt(i -> -left.get(i).getDamageValue())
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
            if (count(false, true) >= needed) return isEnoughWithOneClick(needed) ? TradeReason.CLICK_IN_HOTBAR : TradeReason.ONLY_IN_HOTBAR;
            if (clicked == null && count(true, false) >= needed) return TradeReason.SPECIAL_ITEM;
            long lucky = IntStream.range(0, left.size()).filter(i -> free(i) > 0 && terms.isRefused(left.get(i)) && terms.wouldAccept(first, left.get(i))).mapToLong(this::free).sum();
            return lucky > 0 && lucky + count(true, true) >= needed ? TradeReason.LUCKY_ITEM : TradeReason.ITEMS_MISSING;
        }

        /** Would it work if the player clicked one stack in the hotbar? Only one stack can be clicked, and one click is used up maybe. */
        private boolean isEnoughWithOneClick(long needed) {
            if (hotbarUsed) return false;
            long open = needed - count(false, false);
            return IntStream.range(0, Inventory.getSelectionSize()).anyMatch(i -> suits(i, false, true) && isProtected(currency, i, left.get(i)) && free(i) >= open);
        }
    }

    /** Nothing on the item except wear, what the offer itself asks for and {@link UsualData}: no name, no enchantment, no content. */
    public static boolean isPlain(ItemStack stack, ItemCost cost) {
        if (stack.getComponentsPatch().isEmpty()) return true;
        Map<DataComponentType<?>, Optional<?>> asked = UsualData.special(stack.getItem(), cost.components().asPatch());
        return UsualData.special(stack.getItem(), stack.getComponentsPatch()).entrySet().stream().allMatch(entry -> entry.getKey() == DataComponents.DAMAGE || entry.getValue().equals(asked.get(entry.getKey())));
    }
}
