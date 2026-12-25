package com.drehverschluss.tradescope.stall;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;

/**
 * Added to villagers. One without experience loses its profession, and its offers with it, as soon as it has no workstation. Whoever comes from a stall has none, so it
 * keeps both until it has found one again.
 */
public interface KeepsProfession {
    boolean tradescope$keepsProfession();

    void tradescope$keepsProfession(boolean keeps);

    /** Around the behavior that takes the profession away. */
    record Until(BehaviorControl<Villager> reset) implements BehaviorControl<Villager> {
        @Override
        public Behavior.Status getStatus() {
            return reset.getStatus();
        }

        @Override
        public boolean tryStart(ServerLevel level, Villager villager, long time) {
            KeepsProfession mark = (KeepsProfession) villager;
            if (!mark.tradescope$keepsProfession()) return reset.tryStart(level, villager, time);
            if (villager.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE)) mark.tradescope$keepsProfession(false); // from now on it is like every other one
            return false;
        }

        @Override
        public void tickOrStop(ServerLevel level, Villager villager, long time) {
            reset.tickOrStop(level, villager, time);
        }

        @Override
        public void doStop(ServerLevel level, Villager villager, long time) {
            reset.doStop(level, villager, time);
        }

        @Override
        public String debugString() {
            return reset.debugString();
        }
    }
}
