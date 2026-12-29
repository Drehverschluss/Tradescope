package com.drehverschluss.tradescope.swap;

import com.drehverschluss.tradescope.coin.Purses;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.network.swap.OfferedItem;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.BoxWatch;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.Wallet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** One of the two players of a {@link Swap}. The offer is only a note, all items stay in the inventory until the swap. */
final class SwapSide {
    final ServerPlayer player;
    /** Every item in here is a copy that never changes. */
    List<SlotUse> offer = List.of();
    /** In the smallest coin, always 0 without coins. */
    long money;
    boolean ready;
    /** Has ticked that both see the inventory of the other one. Only for this trade. */
    boolean agreed;
    /** How often the tick can still change at once; one comes back after a while. */
    int turns = Swap.MAX_BREATH;
    /** The last offer of the client that was looked at. */
    int number;
    /** Something the client does not know yet. */
    boolean outdated = true;
    SwapTrouble trouble = SwapTrouble.NONE;
    /** The places of the offer with something in it that is changing by itself, one bit for each. */
    int restless;
    /** The places of the offer with a box that is not empty, one bit for each. */
    int locked;
    private final BoxWatch boxes = new BoxWatch();
    /** What has changed by itself, as it is now, and when it did so the last time. */
    private final List<Unrest> unrest = new ArrayList<>();
    /** Lines the player may still send at once; one comes back after a while. */
    int breath = Swap.MAX_BREATH;
    private List<ItemStack> before;
    /** What this player already sees of the other inventory, null as long as it is nothing. */
    @Nullable
    private List<ItemStack> seen;

    private record Unrest(ItemStack item, long last) {}

    SwapSide(ServerPlayer player) {
        this.player = player;
        remember();
    }

    List<ItemStack> inventory() {
        return player.getInventory().items;
    }

    /** With the item at the mouse: if it is put down where something was offered, that has not changed by itself. */
    private void remember() {
        before = Stream.concat(inventory().stream(), Stream.of(player.inventoryMenu.getCarried())).map(ItemStack::copy).toList();
    }

    /** What hangs at the mouse is in no slot, so nobody can say whether there is room for everything. Whoever holds something has not agreed. */
    boolean isHolding() {
        return !player.inventoryMenu.getCarried().isEmpty();
    }

    /** The window has gone without a word of the client: like in every window of the game, what hung at the mouse goes back into the inventory. */
    void putDown() {
        if (!player.hasDisconnected() && player.isAlive() && isHolding()) player.inventoryMenu.removed(player); // otherwise the game does it
    }

    private static List<ItemStack> copy(List<ItemStack> inventory) {
        return inventory.stream().map(ItemStack::copy).toList();
    }

    /** The offer with the items where they are now. */
    Follow follow() {
        Follow now = Follow.follow(offer, inventory(), before);
        remember();
        return now;
    }

    /** @return false if this thing has been changing all the time, so everybody knows already */
    boolean hasChanged(Follow.Changed changed, long now) {
        boolean known = unrest.removeIf(one -> ItemStack.isSameItemSameComponents(one.item(), changed.before()));
        unrest.add(new Unrest(changed.now(), now));
        return !known;
    }

    /** Looks at the offer as it is now: is there room, and does everything in it keep still? True if the answer is another one than before. */
    boolean check(SwapSide other, long now) {
        // As long as nobody could agree in between, it still counts as one change.
        unrest.removeIf(one -> now - one.last() >= Swap.CALM + Services.CONFIG.swapQuietTicks() || offer.stream().noneMatch(use -> ItemStack.isSameItemSameComponents(use.item(), one.item())));
        List<ItemStack> places = Places.of(offer);
        int restlessNow = 0, lockedNow = 0;
        for (int i = 0; i < places.size(); i++) {
            ItemStack place = places.get(i);
            if (unrest.stream().anyMatch(one -> now - one.last() < Swap.CALM && ItemStack.isSameItemSameComponents(one.item(), place))) restlessNow |= 1 << i;
            if (Boxes.isLocked(place)) lockedNow |= 1 << i; // in every tick: a backpack can be filled without the item changing
        }
        SwapTrouble troubleNow = after(other) == null ? SwapTrouble.NO_ROOM : lockedNow != 0 ? SwapTrouble.FULL_BOX : restlessNow != 0 ? SwapTrouble.CHANGING : SwapTrouble.NONE;
        boolean same = troubleNow == trouble && restlessNow == restless && lockedNow == locked;
        trouble = troubleNow;
        restless = restlessNow;
        locked = lockedNow;
        return !same;
    }

    /** What a client wants to offer, as far as it is there; null if no honest client would ask for it. */
    @Nullable
    List<SlotUse> wanted(List<OfferedItem> items) {
        List<SlotUse> uses = new ArrayList<>();
        for (OfferedItem item : items) {
            SlotUse use = item.use();
            if (use.slot() < 0 || use.slot() >= inventory().size() || use.count() < 1 || use.item().isEmpty()) return null;
            ItemStack now = inventory().get(use.slot());
            boolean same = item.exact() ? use.matches(now, player.registryAccess()) : now.is(use.item().getItem());
            // The very thing that is offered already, only the client does not know yet how it has changed.
            SlotUse known = offer.stream().filter(one -> one.slot() == use.slot() && one.item().is(use.item().getItem())).findFirst().orElse(null);
            // The client shows such a box as locked. One that was offered while it was empty stays, and the time stands still.
            if (known == null && Boxes.isLocked(now)) continue;
            uses.add(new SlotUse(use.slot(), Math.min(use.count(), Inventory.INVENTORY_SIZE * 99), same ? now.copyWithCount(1) : known != null ? known.item() : use.item().copyWithCount(1)));
        }
        List<SlotUse> there = Follow.follow(uses, inventory(), inventory()).offer();
        return Places.of(there).size() > Places.MAX ? null : there;
    }

    /** @param wallet the same as before without coins */
    record After(InventoryDraft slots, Wallet wallet) {}

    /** The inventory without what is offered, null if something of it is gone. */
    @Nullable
    private InventoryDraft withoutOffer() {
        InventoryDraft draft = new InventoryDraft(inventory(), Inventory.getSelectionSize());
        for (SlotUse use : offer) if (!draft.take(use.slot(), use.count())) return null;
        return draft;
    }

    /** As much money as this player can offer: coins that lie on the table as items are not there a second time. */
    long affordable() {
        InventoryDraft draft = withoutOffer();
        return draft == null || !Currency.current().hasPurse() ? 0 : Currency.current().units(draft, Purses.wallet(player));
    }

    /** What this player has after the swap, null if there is no room for it. */
    @Nullable
    After after(SwapSide other) {
        InventoryDraft draft = withoutOffer();
        if (draft == null) return null;
        Wallet before = Purses.wallet(player), after = before;
        if (money > 0) {
            if (money > affordable()) return null;
            after = Currency.current().pay(draft, before, money);
        }
        for (ItemStack kind : Places.kinds(other.offer)) if (!draft.insert(kind.copyWithCount(1), kind.getCount())) return null;
        if (other.money > 0) after = after.with(after.money() + other.money);
        return before.overflowsWith(after) ? null : new After(draft, after);
    }

    /** Slots of the other inventory that have changed since the last time. */
    Map<Integer, ItemStack> news(SwapSide other) {
        List<ItemStack> now = other.inventory();
        Map<Integer, ItemStack> news = new HashMap<>();
        for (int i = 0; i < now.size(); i++) if (seen == null ? !now.get(i).isEmpty() : !ItemStack.matches(seen.get(i), now.get(i))) news.put(i, now.get(i).copy());
        if (seen == null || !news.isEmpty()) seen = copy(now);
        return news;
    }

    void tellLocked() {
        boxes.update(player, player.inventoryMenu.containerId);
    }

    /** The client has forgotten the other inventory. */
    void seesNothing() {
        seen = null;
    }

    /** Back to these stacks, if something went wrong in the middle. */
    void restore(List<ItemStack> inventory) {
        IntStream.range(0, inventory.size()).forEach(i -> player.getInventory().items.set(i, inventory.get(i)));
    }

    List<ItemStack> copyOfInventory() {
        return copy(inventory());
    }
}
