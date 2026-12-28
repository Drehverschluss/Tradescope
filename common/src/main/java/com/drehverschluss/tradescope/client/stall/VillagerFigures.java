package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.stall.StallWorker;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.Level;

/**
 * Villagers that only exist for drawing and are in no world. They have the number and the name of the real one: resource packs choose the skin by them, so it looks the same at the
 * stall, in the window and outside. The game draws them itself, with the models and animations of every resource pack and mod.
 */
public final class VillagerFigures {
    private static final Map<UUID, AbstractVillager> KNOWN = new HashMap<>();
    /** More than anybody ever sees at once. Then all of them are made again. */
    private static final int MOST = 500;
    @Nullable
    private static Level level;

    private VillagerFigures() {}

    @Nullable
    public static AbstractVillager of(StallWorker.Shown shown) {
        Level now = Minecraft.getInstance().level;
        if (now == null) return null;
        if (level != now || KNOWN.size() > MOST) {
            KNOWN.clear();
            level = now;
        }
        AbstractVillager figure = KNOWN.computeIfAbsent(shown.id(), id -> {
            AbstractVillager made = (shown.own().isPresent() ? Gambler.type : EntityType.VILLAGER).create(now);
            if (made != null) made.setUUID(id);
            return made;
        });
        if (figure == null) return null;
        if (figure instanceof Villager villager && !villager.getVillagerData().equals(shown.data())) villager.setVillagerData(shown.data());
        if (figure instanceof Gambler gambler) shown.own().ifPresent(gambler::look);
        if (!java.util.Objects.equals(figure.getCustomName(), shown.name().orElse(null))) figure.setCustomName(shown.name().orElse(null));
        // Animations go by this. Everybody has a time of his own, otherwise a whole market would blink at the same moment.
        figure.tickCount = (int) Math.floorMod(now.getGameTime() + shown.id().getLeastSignificantBits() % 100_000, 1_000_000L);
        return figure;
    }

    /** The player has left the world. */
    public static void clear() {
        KNOWN.clear();
        level = null;
    }
}
