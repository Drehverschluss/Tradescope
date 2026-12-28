package com.drehverschluss.tradescope.compat.apotheosis;

import com.drehverschluss.tradescope.Constants;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.world.entity.player.Player;

/** The world tier of a player in Apotheosis, only by reflection. */
public final class WorldTiers {
    @Nullable
    private static Method tierOf;
    /** Its method is not there, so nobody has a world tier. */
    private static boolean missing;
    /** Players it has failed for. Each of them is told once, and the next time it is asked again. */
    private static final Set<UUID> WARNED = ConcurrentHashMap.newKeySet();

    private WorldTiers() {}

    /** From 1 for Haven to 5 for Pinnacle, 1 as well if nobody can say it. */
    public static int of(Player player) {
        if (missing) return 1;
        try {
            if (tierOf == null) tierOf = Class.forName("dev.shadowsoffire.apotheosis.tiers.WorldTier").getMethod("getTier", Player.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            missing = true;
            Constants.LOG.warn("This version of Apotheosis is not known, power levels of mystery goods do not follow the world tier: {}", e.toString());
            return 1;
        }
        try {
            return ((Enum<?>) tierOf.invoke(null, player)).ordinal() + 1;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (WARNED.add(player.getUUID())) Constants.LOG.warn("Apotheosis cannot say the world tier of {}, this time it is the first one: {}", player.getScoreboardName(), (e instanceof InvocationTargetException inside ? inside.getCause() : e).toString());
            return 1;
        }
    }
}
