package com.drehverschluss.tradescope.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The item at the mouse pointer in a window in which something can be offered. It is the one of the game, this class only knows where it came from. What the player puts on the table goes
 * back into the inventory with the usual clicks of the game and is only noted down there: so nothing ever lies anywhere else, whatever happens to the window, the player or the server.
 */
final class Hand {
    /** So many of the items at the mouse go into this slot. */
    record Place(Slot slot, int count) {}

    private final AbstractContainerMenu menu;
    private final Inventory inventory;
    /** Which slots the player can see. */
    private final Predicate<Slot> visible;
    @Nullable
    private Slot home;

    Hand(AbstractContainerMenu menu, Inventory inventory, Predicate<Slot> visible) {
        this.menu = menu;
        this.inventory = inventory;
        this.visible = visible;
    }

    ItemStack held() {
        return menu.getCarried();
    }

    boolean isEmpty() {
        return held().isEmpty();
    }

    /** Carries out a click of the game and remembers which slot the item comes from. */
    void click(@Nullable Slot slot, Runnable click) {
        ItemStack before = held().copy();
        click.run();
        if (slot != null && !isEmpty() && !ItemStack.isSameItemSameComponents(before, held())) home = slot;
    }

    private boolean isOwn(Slot slot) {
        return slot.container == inventory && slot.getContainerSlot() < Inventory.INVENTORY_SIZE && visible.test(slot);
    }

    private int room(Slot slot) {
        ItemStack there = slot.getItem(), held = held();
        if (!slot.mayPlace(held) || !there.isEmpty() && !ItemStack.isSameItemSameComponents(there, held)) return 0;
        return Math.max(0, Math.min(held.getMaxStackSize(), slot.getMaxStackSize(held)) - there.getCount());
    }

    /**
     * Where this many of the items would go: to where they came from, otherwise into the next free slot, the inventory before the hotbar, and at last to others of their kind.
     *
     * @return empty if there is no room for all of them
     */
    List<Place> places(int count) {
        List<Slot> order = new ArrayList<>();
        if (home != null && isOwn(home)) order.add(home);
        List<Slot> own = menu.slots.stream().filter(this::isOwn).sorted((a, b) -> Boolean.compare(isHotbar(a), isHotbar(b))).toList(); // stable, so otherwise as they lie there
        own.stream().filter(slot -> !slot.hasItem()).forEach(order::add);
        own.stream().filter(Slot::hasItem).forEach(order::add);
        List<Place> places = new ArrayList<>();
        for (Slot slot : order.stream().distinct().toList()) {
            int here = Math.min(count, room(slot));
            if (here <= 0) continue;
            places.add(new Place(slot, here));
            if ((count -= here) == 0) return places;
        }
        return List.of();
    }

    private static boolean isHotbar(Slot slot) {
        return Inventory.isHotbarSlot(slot.getContainerSlot());
    }

    /** The inventory as it would be with the items in these places. */
    List<ItemStack> with(List<Place> places) {
        List<ItemStack> all = new ArrayList<>(inventory.items.stream().map(ItemStack::copy).toList());
        for (Place place : places) all.set(place.slot().getContainerSlot(), held().copyWithCount(place.slot().getItem().getCount() + place.count()));
        return all;
    }

    /**
     * Puts them there, with the clicks a player would make: one with the left button for all that is left, or one with the right button for each piece.
     *
     * @param click a click of the game on a slot with a button
     */
    void put(List<Place> places, BiConsumer<Slot, Integer> click) {
        for (Place place : places) {
            if (place.count() == held().getCount() || place.count() == room(place.slot())) {
                click.accept(place.slot(), 0);
                continue;
            }
            for (int i = 0; i < place.count() && !isEmpty(); i++) click.accept(place.slot(), 1);
        }
    }
}
