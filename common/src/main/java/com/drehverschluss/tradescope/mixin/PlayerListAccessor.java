package com.drehverschluss.tradescope.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PlayerList.class)
public interface PlayerListAccessor {
    /** Writes the file of one player, as the game does every few minutes. */
    @Invoker("save")
    void tradescope$save(ServerPlayer player);
}
