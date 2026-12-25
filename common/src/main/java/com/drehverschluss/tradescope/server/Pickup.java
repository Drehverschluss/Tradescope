package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.swap.Swaps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.inventory.MerchantMenu;

/**
 * While somebody trades, nothing comes into the inventory from the ground: the items stay there and come by themselves once the window is closed. So nobody can fill the
 * inventory of a player who is trading with rubbish. Other players pick the same items up like always, and experience comes as usual.
 */
public final class Pickup {
    private Pickup() {}

    /** Asked before the game and other mods hear about it: some of them put an item away even if picking it up was forbidden. */
    public static boolean isRefused(Player player, Entity touched) {
        return (touched instanceof ItemEntity || touched instanceof AbstractArrow) && player instanceof ServerPlayer trading && hasWindow(trading) && Services.CONFIG.leavesItemsOnGround();
    }

    /** The menu on the server counts, whatever the client shows. A trade between players has no menu of its own. */
    private static boolean hasWindow(ServerPlayer player) {
        return player.containerMenu instanceof MerchantMenu || player.containerMenu instanceof OwnStallMenu || Swaps.isTrading(player);
    }
}
