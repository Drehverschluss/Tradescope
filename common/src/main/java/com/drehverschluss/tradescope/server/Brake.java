package com.drehverschluss.tradescope.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** Everybody can send conditions and templates, and reading them is work. A player with a normal client never gets here, whoever sends them without a break has to wait. */
public final class Brake {
    /** So many at once, and one more every few ticks. A stall has 10 rows, all of them can be saved with one click. */
    private static final int MOST = 40, TICKS = 4;

    private record State(int tick, int left) {}

    private static final Map<UUID, State> STATES = new HashMap<>();

    private Brake() {}

    public static boolean allows(ServerPlayer player) {
        int now = player.server.getTickCount();
        State state = STATES.getOrDefault(player.getUUID(), new State(now, MOST));
        int more = Math.max(0, now - state.tick) / TICKS, left = Math.min(MOST, state.left + more);
        if (left == MOST) state = new State(now, MOST);
        else state = new State(state.tick + more * TICKS, left);
        STATES.put(player.getUUID(), left > 0 ? new State(state.tick, left - 1) : state);
        return left > 0;
    }

    public static void clear() {
        STATES.clear();
    }
}
