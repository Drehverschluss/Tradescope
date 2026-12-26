package com.drehverschluss.tradescope.test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * Counts everything: all slots of all players with armor and offhand, the mouse cursor, the payment slots of the vanilla
 * merchant menu, the crafting slots and the items on the ground. "Before + what the trade should do = after" is calculated
 * here with the simplest possible arithmetic and never with the code of Tradescope, or that code would check itself.
 */
final class Ledger {
    /** An item with all its data. */
    record Kind(Item item, DataComponentPatch data) {
        private static final boolean DUNGEON_DIFFICULTY = Mods.loaded("dungeon_difficulty");

        static Kind of(ItemStack stack) {
            return new Kind(stack.getItem(), withoutLevels(stack).getComponentsPatch());
        }

        /** Dungeon Difficulty writes a few numbers into every weapon and piece of armor as soon as somebody carries it. That is the same item, nobody has made or lost one. */
        private static ItemStack withoutLevels(ItemStack stack) {
            var data = stack.get(DataComponents.CUSTOM_DATA);
            if (!DUNGEON_DIFFICULTY || data == null || !data.contains("dd.rsf")) return stack;
            ItemStack plain = stack.copy();
            var left = data.copyTag();
            for (String key : List.copyOf(left.getAllKeys())) if (key.startsWith("dd.") || key.startsWith("dungeon_difficulty")) left.remove(key);
            if (left.isEmpty()) plain.remove(DataComponents.CUSTOM_DATA);
            else plain.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(left));
            plain.set(DataComponents.ATTRIBUTE_MODIFIERS, plain.getPrototype().get(DataComponents.ATTRIBUTE_MODIFIERS));
            return plain;
        }

        @Override
        public String toString() {
            return item + (data.isEmpty() ? "" : "" + data);
        }
    }

    /** Bundles of an offer that were booked, with the prices at that time. */
    record Booked(ItemStack costA, ItemStack costB, ItemStack result, int bundles) {}

    private final Map<Kind, Long> items = new HashMap<>();
    /** Emeralds, a block counts nine. */
    private long money;
    /** Counts the content of boxes and bundles one by one: other mods can put items in by a click (Quark). */
    private final boolean unpacked;

    Ledger() {
        this(false);
    }

    private Ledger(boolean unpacked) {
        this.unpacked = unpacked;
    }

    static Ledger of(List<Bot> bots, List<ItemEntity> ground, boolean unpacked) {
        Ledger ledger = new Ledger(unpacked);
        for (Bot bot : bots) if (bot.online()) ledger.count(bot.player());
        for (ItemEntity entity : ground) ledger.add(entity.getItem(), 1);
        return ledger;
    }

    static Ledger of(ServerPlayer player) {
        Ledger ledger = new Ledger();
        ledger.count(player);
        return ledger;
    }

    private void count(ServerPlayer player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) add(player.getInventory().getItem(i), 1);
        AbstractContainerMenu menu = player.containerMenu;
        add(menu.getCarried(), 1);
        if (menu != player.inventoryMenu) add(player.inventoryMenu.getCarried(), 1);
        for (int i = 1; i < 5; i++) add(player.inventoryMenu.getSlot(i).getItem(), 1);
        if (menu instanceof MerchantMenu) for (int i = 0; i < 2; i++) add(menu.getSlot(i).getItem(), 1); // the result slot is only a preview
    }

    static long worth(ItemStack stack) {
        if (!stack.getComponentsPatch().isEmpty()) return 0;
        return stack.is(Items.EMERALD) ? stack.getCount() : stack.is(Items.EMERALD_BLOCK) ? 9L * stack.getCount() : 0;
    }

    Ledger add(ItemStack stack, long times) {
        if (stack.isEmpty() || times == 0) return this;
        if (unpacked && (stack.has(DataComponents.CONTAINER) || stack.has(DataComponents.BUNDLE_CONTENTS))) {
            long boxes = stack.getCount() * times;
            stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems().forEach(item -> add(item, boxes));
            stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).items().forEach(item -> add(item, boxes));
            items.merge(new Kind(stack.getItem(), DataComponentPatch.EMPTY), boxes, Long::sum);
            return this;
        }
        long worth = worth(stack);
        if (worth > 0) money += worth * times;
        else items.merge(Kind.of(stack), stack.getCount() * times, Long::sum);
        return this;
    }

    private void addAll(Ledger other, long times) {
        money += other.money * times;
        other.items.forEach((kind, count) -> items.merge(kind, count * times, Long::sum));
    }

    long money() {
        return money;
    }

    long count(Item item) {
        return items.entrySet().stream().filter(e -> e.getKey().item() == item).mapToLong(Map.Entry::getValue).sum();
    }

    /**
     * Compares two counts.
     *
     * @param named the exact items a request offered, null if the vanilla menu chose them: then only their number per item counts
     * @return what is wrong, null if nothing was made or lost
     */
    static String compare(Ledger before, Ledger after, List<Booked> booked, Ledger named) {
        Ledger rest = new Ledger(after.unpacked);
        rest.addAll(after, 1);
        rest.addAll(before, -1);
        Map<Item, Long> paid = new HashMap<>();
        for (Booked trade : booked) {
            rest.add(trade.result(), -trade.bundles());
            for (ItemStack cost : List.of(trade.costA(), trade.costB())) {
                if (cost.isEmpty()) continue;
                if (worth(cost) > 0) rest.money += worth(cost) * trade.bundles();
                else paid.merge(cost.getItem(), (long) cost.getCount() * trade.bundles(), Long::sum);
            }
        }
        if (named != null) {
            for (Map.Entry<Kind, Long> gone : named.items.entrySet()) {
                rest.items.merge(gone.getKey(), gone.getValue(), Long::sum);
                paid.merge(gone.getKey().item(), -gone.getValue(), Long::sum);
            }
        } else {
            for (Map.Entry<Kind, Long> entry : rest.items.entrySet()) {
                long open = paid.getOrDefault(entry.getKey().item(), 0L);
                if (entry.getValue() >= 0 || open <= 0) continue;
                long used = Math.min(open, -entry.getValue());
                paid.put(entry.getKey().item(), open - used);
                entry.setValue(entry.getValue() + used);
            }
        }
        rest.items.values().removeIf(count -> count == 0);
        paid.values().removeIf(count -> count == 0);
        if (rest.money == 0 && rest.items.isEmpty() && paid.isEmpty()) return null;
        return "too much (+) or too little (-): emeralds " + rest.money + ", items " + rest + (paid.isEmpty() ? "" : ", not paid " + paid);
    }

    @Override
    public String toString() {
        Map<String, Long> sorted = new TreeMap<>();
        items.forEach((kind, count) -> { if (count != 0) sorted.merge(kind.toString(), count, Long::sum); });
        return sorted.toString();
    }
}
