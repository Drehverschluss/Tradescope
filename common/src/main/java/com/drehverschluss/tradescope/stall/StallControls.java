package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.look.Looks;
import com.drehverschluss.tradescope.network.stall.ControlMoved;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallForm.Control;
import com.drehverschluss.tradescope.trade.TradeReason;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;

/**
 * Levers, cranks and whistles of a stall. Only something to look at and to listen to: no redstone, no event of the game a sensor could hear, nothing for the trade. So nobody who
 * protects land is asked either.
 */
public final class StallControls {
    private StallControls() {}

    /** The same on both sides: whoever may not sees no outline, and a click does nothing. */
    public static boolean mayUse(Player player, StallEntity stall) {
        if (player.isSpectator() || Services.PLATFORM.isMachine(player)) return false;
        StallData data = stall.look().data();
        return data.use() == StallData.Use.EVERYBODY || data.owner().isEmpty() || data.isOwner(player.getUUID()) || player.isCreative() && player.hasPermissions(2);
    }

    /** Server only. The chunk stays as it is: what moves is no part of it, so everybody nearby only hears about this one part. */
    static void click(ServerPlayer player, StallEntity stall, String name) {
        Control control = stall.tier().controls().get(name);
        if (control == null || !mayUse(player, stall) || Stalls.reason(player, stall) != TradeReason.OK) return;
        move(player.serverLevel(), stall, name, control);
    }

    /**
     * Somebody has bought or sold something here. A look can say which of its parts moves then, for everybody and whoever may click it. While it still moves nothing happens, so
     * twenty quick trades are not twenty whistles. A switch would stay as it is then, so only what goes back by itself counts. The trade is done already: whatever goes wrong here
     * must not touch it.
     */
    static void sold(StallEntity stall) {
        try {
            StallData data = stall.look().data();
            String name = data.showsLook() ? Looks.sale(data.look().get()) : null;
            Control control = name == null ? null : stall.tier().controls().get(name);
            if (control != null && !control.isSwitch()) move((ServerLevel) stall.getLevel(), stall, name, control);
        } catch (RuntimeException e) {
            Constants.LOG.error("The stall at {} cannot show that something was sold", stall.getBlockPos(), e);
        }
    }

    private static void move(ServerLevel level, StallEntity stall, String name, Control control) {
        if (!stall.controls().click(name, control, level.getGameTime())) return;
        if (control.isSwitch()) stall.setChanged();
        ControlMoved news = new ControlMoved(stall.getBlockPos(), name, !control.isSwitch() || stall.controls().isOn(name));
        for (ServerPlayer near : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(stall.getBlockPos()), false)) Services.NETWORK.sendToPlayer(near, news);
    }
}
