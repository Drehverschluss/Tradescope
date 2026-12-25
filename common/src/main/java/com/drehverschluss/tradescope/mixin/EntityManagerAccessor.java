package com.drehverschluss.tradescope.mixin;

import java.util.function.Consumer;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PersistentEntitySectionManager.class)
public interface EntityManagerAccessor {
    /** Writes the entities of one chunk, like the game does every five minutes. */
    @Invoker("storeChunkSections")
    boolean tradescope$save(long chunk, Consumer<?> then);
}
