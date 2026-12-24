package com.drehverschluss.tradescope.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Short answers to a click, in the normal chat. Never above the hotbar: hearts, hunger and the displays of other mods are there. A
 * player who keeps clicking reads the same answer only once.
 */
public final class ChatNotes {
    /** Ticks without this click before the answer is given again. */
    public static final int PAUSE = 3 * 20;

    private record Note(UUID player, String about) {}

    private static final Map<Note, Long> TOLD = new HashMap<>();
    private static long now;

    private ChatNotes() {}

    public static void tick() {
        now++;
        if (now % 200 == 0) TOLD.values().removeIf(time -> now - time >= PAUSE);
    }

    public static void clear() {
        TOLD.clear();
    }

    /** @param about what the answer is about; numbers in it that go down do not make it another one */
    public static void tell(ServerPlayer player, String about, Component text) {
        Long last = TOLD.put(new Note(player.getUUID(), about), now);
        if (last == null || now - last >= PAUSE) player.sendSystemMessage(text);
    }
}
