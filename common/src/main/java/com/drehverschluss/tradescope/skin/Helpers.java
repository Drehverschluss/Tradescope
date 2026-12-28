package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.platform.Services;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The game counts a defeated creature only for the one who strikes last. Everybody else who has hurt it has helped, and that is counted here, never twice for the same death. Only
 * for creatures some skin asks for. Who has hurt one is saved with it, everything else is put together at the end of the tick. Server thread only.
 */
public final class Helpers {
    private static final String KEY = "tradescope_fought";
    /** Owners of owners, no further than this. */
    private static final int DEEPEST = 8;
    /** Ticks in which a creature is still falling apart after somebody got it. */
    private static final int LATE = 1200;

    private record Kill(UUID player, EntityType<?> type) {}

    private static final class Late {
        int times, until;
    }

    private static volatile Set<EntityType<?>> watched = Set.of();
    /** During this tick: creatures that died and which these players have hurt, and what the game has counted for them. */
    private static final Map<Kill, Integer> DIED = new HashMap<>(), COUNTED = new HashMap<>();
    /** The game has counted something before the creature was gone. */
    private static final Map<Kill, Late> EARLY = new HashMap<>();

    private Helpers() {}

    static void watch(Set<EntityType<?>> types) {
        watched = Set.copyOf(types);
    }

    static void clear() {
        DIED.clear();
        COUNTED.clear();
        EARLY.clear();
    }

    /** Whoever did it, with a sword, an arrow, a spell, a wolf or something that was summoned. Null: no player. */
    @Nullable
    private static ServerPlayer player(@Nullable Entity entity) {
        for (int i = 0; entity != null && i < DEEPEST; i++) {
            if (entity instanceof Player) return entity instanceof ServerPlayer player && !Services.PLATFORM.isMachine(player) ? player : null;
            Entity owner = entity instanceof OwnableEntity owned ? owned.getOwner() : entity instanceof TraceableEntity traced ? traced.getOwner() : null;
            if (owner == entity) return null;
            entity = owner;
        }
        return null;
    }

    /** Something has really lost health. */
    public static void hurt(LivingEntity victim, DamageSource source) {
        if (!watched.contains(victim.getType())) return;
        ServerPlayer player = player(source.getEntity());
        if (player == null) player = player(source.getDirectEntity());
        if (player == null || player == victim) return;
        CompoundTag data = Services.PLATFORM.persistentData(victim);
        int[] known = data.getIntArray(KEY), own = UUIDUtil.uuidToIntArray(player.getUUID());
        for (int i = 0; i + 3 < known.length; i += 4) if (known[i] == own[0] && known[i + 1] == own[1] && known[i + 2] == own[2] && known[i + 3] == own[3]) return;
        int[] now = java.util.Arrays.copyOf(known, known.length + 4);
        System.arraycopy(own, 0, now, known.length, 4);
        data.putIntArray(KEY, now);
    }

    /** It dies, and nobody has forbidden it. */
    public static void died(LivingEntity victim) {
        died(victim, false);
    }

    /** Some creatures of mods do not die like others, they are only gone. @param defeated not if its chunk is unloaded or it was simply taken away */
    public static void gone(Entity entity, boolean defeated) {
        if (defeated && entity instanceof LivingEntity victim) died(victim, true);
    }

    private static void died(LivingEntity victim, boolean late) {
        if (watched.isEmpty() || !watched.contains(victim.getType()) || victim.getServer() == null) return;
        CompoundTag data = Services.PLATFORM.persistentData(victim);
        if (!data.contains(KEY, Tag.TAG_INT_ARRAY)) return;
        int[] known = data.getIntArray(KEY);
        data.remove(KEY); // every death counts once
        for (int i = 0; i + 3 < known.length; i += 4) {
            UUID id = UUIDUtil.uuidFromIntArray(new int[] {known[i], known[i + 1], known[i + 2], known[i + 3]});
            if (victim.getServer().getPlayerList().getPlayer(id) == null) continue;
            Kill kill = new Kill(id, victim.getType());
            Late early = late ? EARLY.get(kill) : null;
            if (early != null && early.times > 0) early.times--;
            else DIED.merge(kill, 1, Integer::sum);
        }
    }

    /** It is something else from now on, like a zombie that drowns. */
    public static void converted(LivingEntity from, LivingEntity to) {
        if (from.level().isClientSide || !Services.PLATFORM.persistentData(from).contains(KEY, Tag.TAG_INT_ARRAY)) return;
        Services.PLATFORM.persistentData(to).putIntArray(KEY, Services.PLATFORM.persistentData(from).getIntArray(KEY));
        Services.PLATFORM.persistentData(from).remove(KEY);
    }

    /** The game is about to count something. @param now what the statistic says then */
    public static void counted(ServerPlayer player, Stat<?> stat, int now) {
        if (watched.isEmpty() || stat.getType() != Stats.ENTITY_KILLED || !(stat.getValue() instanceof EntityType<?> type) || !watched.contains(type)) return;
        int times = now - player.getStats().getValue(stat);
        if (times <= 0) return;
        COUNTED.merge(new Kill(player.getUUID(), type), times, Integer::sum);
        if (!Services.PLATFORM.isMachine(player)) SkinUnlocks.changed(player);
    }

    static void tick(MinecraftServer server) {
        if (DIED.isEmpty() && COUNTED.isEmpty() && EARLY.isEmpty()) return;
        DIED.forEach((kill, times) -> {
            int helped = times - COUNTED.getOrDefault(kill, 0);
            if (helped > 0 && server.getPlayerList().getPlayer(kill.player) instanceof ServerPlayer player) SkinUnlocks.help(player, kill.type, helped);
        });
        COUNTED.forEach((kill, times) -> {
            int more = times - DIED.getOrDefault(kill, 0);
            if (more <= 0) return;
            Late late = EARLY.computeIfAbsent(kill, key -> new Late());
            late.times += more;
            late.until = server.getTickCount() + LATE;
        });
        DIED.clear();
        COUNTED.clear();
        EARLY.values().removeIf(late -> late.times <= 0 || late.until < server.getTickCount());
    }
}
