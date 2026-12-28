package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.trade.TradeReason;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;

/** Trading with the merchant behind the counter. For clients it is the menu of every villager, only the server knows that this one belongs to a stall. */
public final class StallWorkerMenu extends MerchantMenu {
    private final StallEntity stall;
    private final AbstractVillager merchant;

    StallWorkerMenu(int containerId, Inventory inventory, StallEntity stall, AbstractVillager merchant) {
        super(containerId, inventory, merchant);
        this.stall = stall;
        this.merchant = merchant;
    }

    public StallEntity stall() {
        return stall;
    }

    /** OK as long as the stall stands there, with this very villager. */
    public TradeReason reason(Player player) {
        TradeReason reason = Stalls.reason(player, stall);
        return !reason.ok() || isBehindCounter() && merchant.getTradingPlayer() == player ? reason : TradeReason.TRADER_GONE;
    }

    private boolean isBehindCounter() {
        return stall.worker() != null && stall.worker().works() && stall.worker().merchant() == merchant;
    }

    @Override
    public boolean stillValid(Player player) {
        return reason(player).ok();
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (stall.isRemoved() || !isBehindCounter()) return;
        stall.worker().goToCounter();
        stall.setChanged();
    }
}
