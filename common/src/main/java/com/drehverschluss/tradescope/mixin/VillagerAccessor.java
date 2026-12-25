package com.drehverschluss.tradescope.mixin;

import javax.annotation.Nullable;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What a villager does for itself every tick. One behind the counter of a stall is not in the world, so the stall has to do it, see StallWorker. */
@Mixin(Villager.class)
public interface VillagerAccessor {
    @Accessor("updateMerchantTimer")
    int tradescope$levelTimer();

    @Accessor("updateMerchantTimer")
    void tradescope$levelTimer(int ticks);

    @Accessor("increaseProfessionLevelOnUpdate")
    boolean tradescope$levelsUp();

    @Accessor("increaseProfessionLevelOnUpdate")
    void tradescope$levelsUp(boolean soon);

    @Nullable
    @Accessor("lastTradedPlayer")
    Player tradescope$customer();

    @Accessor("lastTradedPlayer")
    void tradescope$customer(@Nullable Player player);

    @Invoker("increaseMerchantCareer")
    void tradescope$levelUp();

    @Invoker("maybeDecayGossip")
    void tradescope$decayGossip();
}
