package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.Refill;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.network.FoundValues;
import com.drehverschluss.tradescope.network.FoundValues.Worth;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.value.Demand;
import com.drehverschluss.tradescope.value.FoundItems;
import com.drehverschluss.tradescope.value.Values;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;

/** Tells the client of an open merchant window what this merchant pays for the items of its own inventory, and again with every change. Nothing at all while nobody buys found items. */
final class FoundWatch {
    /** The one behind the inventory is the item at the mouse. */
    private static final int SLOTS = Inventory.INVENTORY_SIZE + 1;
    private final ItemStack[] seen = new ItemStack[SLOTS];
    private final Worth[] worth = new Worth[SLOTS];
    private ItemStack sent = ItemStack.EMPTY;
    @Nullable
    private ResourceLocation trader;
    private int version;
    @Nullable
    private Demand demand;
    @Nullable
    private Refill until;

    void update(ServerPlayer player, MerchantMenu menu) {
        ResourceLocation now = Traders.idOf(menu.trader);
        ItemStack picture = FoundItems.picture(now);
        if (picture.isEmpty()) {
            if (sent.isEmpty()) return;
            sent = ItemStack.EMPTY; // turned off, or the villager has another job now
            Services.NETWORK.sendToPlayer(player, new FoundValues(menu.containerId, ItemStack.EMPTY, List.of(), Optional.empty()));
            return;
        }
        Demand wanted = Sales.demand(menu.trader);
        Refill end = wanted == null ? null : Limits.isVisitor(menu.trader) ? Refill.NEVER : TradeDay.of(player.server).next(player.server);
        boolean all = sent.isEmpty() || !now.equals(trader) || version != Values.version() || !Objects.equals(demand, wanted), changed = all || !Objects.equals(until, end);
        demand = wanted;
        until = end;
        sent = picture;
        trader = now;
        version = Values.version();
        List<ItemStack> inventory = player.getInventory().items;
        for (int slot = 0; slot < seen.length; slot++) {
            ItemStack stack = slot < inventory.size() ? inventory.get(slot) : menu.getCarried();
            if (!all && ItemStack.isSameItemSameComponents(seen[slot], stack)) continue;
            seen[slot] = stack.copy();
            Worth before = worth[slot];
            worth[slot] = worth(slot, stack);
            changed |= before != null || worth[slot] != null;
        }
        if (!changed) return;
        menu.broadcastChanges();
        Services.NETWORK.sendToPlayer(player, new FoundValues(menu.containerId, picture.copy(), Arrays.stream(worth).filter(Objects::nonNull).toList(), demand == null ? Optional.empty() : Optional.of(new FoundValues.Wanted(demand.kind(), demand.percent(), until))));
    }

    @Nullable
    private Worth worth(int slot, ItemStack stack) {
        Fraction value = FoundItems.value(trader, stack, demand);
        return value == null ? null : new Worth(slot, stack.copyWithCount(1), value.times(1000).floor(), FoundItems.isSpecial(stack), Values.hasGems(stack), FoundItems.isInDemand(stack, demand));
    }
}
