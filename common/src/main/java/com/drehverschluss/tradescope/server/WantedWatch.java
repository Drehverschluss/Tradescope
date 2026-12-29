package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.network.WantedItems;
import com.drehverschluss.tradescope.network.WantedItems.Fitting;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.value.FoundItems;
import com.drehverschluss.tradescope.value.Values;
import com.drehverschluss.tradescope.wanted.ItemReading;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Tells the client of an open merchant window which of its own items fit the offers for everything with certain properties. An item is only looked at again if it has
 * changed, and everything if the offers are others. Nothing at all while the merchant has no such offer.
 */
public final class WantedWatch {
    /** One such offer: how the client knows it, and what it asks for right now. */
    public record Row(long offer, Wanted wanted) {}

    /** The one behind the inventory is the item at the mouse. */
    private static final int SLOTS = Inventory.INVENTORY_SIZE + 1;
    private final ItemStack[] seen = new ItemStack[SLOTS];
    private final Fitting[] fitting = new Fitting[SLOTS];
    private List<Row> rows = List.of();
    /** Not the shop of a player, where everybody can sell everything. */
    private boolean trader;
    private int version;

    void update(ServerPlayer player, MerchantMenu menu) {
        trader = true;
        update(player, menu, rows(menu.trader.getOffers()));
    }

    public void update(ServerPlayer player, MerchantMenu menu, List<Row> now) {
        if (now.isEmpty() && rows.isEmpty()) return;
        Values.prepare(player.server);
        boolean all = version != Values.version() || !isSame(now), changed = all;
        rows = now;
        version = Values.version();
        List<ItemStack> inventory = player.getInventory().items;
        for (int slot = 0; slot < seen.length; slot++) {
            ItemStack stack = slot < inventory.size() ? inventory.get(slot) : menu.getCarried();
            if (!all && ItemStack.isSameItemSameComponents(seen[slot], stack)) continue;
            seen[slot] = stack.copy();
            Fitting before = fitting[slot];
            fitting[slot] = look(slot, stack);
            changed |= !Objects.equals(before, fitting[slot]) || before != null; // the client has to know that the item in there is another one
        }
        if (!changed) return;
        menu.broadcastChanges();
        Services.NETWORK.sendToPlayer(player, new WantedItems(menu.containerId, Arrays.stream(fitting).filter(Objects::nonNull).toList()));
    }

    /** What the offers mean is only worked out once and stays the same object until the files are read again. */
    private boolean isSame(List<Row> now) {
        if (now.size() != rows.size()) return false;
        for (int i = 0; i < now.size(); i++) if (now.get(i).offer != rows.get(i).offer || now.get(i).wanted != rows.get(i).wanted) return false;
        return true;
    }

    private static List<Row> rows(MerchantOffers offers) {
        List<Row> rows = null;
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            WantedOffers.Data data = WantedOffers.data(offer);
            Wanted wanted = data == null ? null : WantedOffers.wanted(data);
            if (wanted == null) continue;
            if (rows == null) rows = new ArrayList<>();
            rows.add(new Row(i, wanted));
        }
        return rows == null ? List.of() : rows;
    }

    @Nullable
    private Fitting look(int slot, ItemStack stack) {
        if (stack.isEmpty() || trader && Mystery.isRefused(stack)) return null;
        ItemReading reading = new ItemReading(stack);
        List<Long> offers = rows.stream().filter(row -> row.wanted.isBought(reading)).map(Row::offer).toList();
        return offers.isEmpty() ? null : new Fitting(slot, stack.copyWithCount(1), offers, FoundItems.isSpecial(stack), Values.hasGems(stack), Boxes.isLocked(stack));
    }
}
