package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.network.SomebodyWaits;
import com.drehverschluss.tradescope.platform.Services;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.Merchant;

/**
 * Only one player can trade with a merchant, everybody else gets no reaction from the game. This tells both of them: who clicks the
 * merchant reads in the chat who is trading, and that player sees once in a while in the trade window who is waiting. Nothing else changes.
 */
public final class BusyMerchants {
    /** Between two messages about the same waiting player, in ticks. */
    public static final int PAUSE = 60 * 20;

    private record Pair(UUID trading, UUID waiting) {}

    private static final Map<Pair, Long> TOLD = new HashMap<>();
    private static long now;

    private BusyMerchants() {}

    public static void tick() {
        now++;
        if (now % PAUSE == 0) TOLD.values().removeIf(time -> now - time >= PAUSE);
    }

    public static void clear() {
        TOLD.clear();
    }

    /** A player has clicked this merchant, in the world or inside a block. */
    public static void clicked(ServerPlayer player, Merchant merchant) {
        Player trading = merchant.getTradingPlayer();
        if (trading == null || trading == player || player.isSpectator() || player.isSecondaryUseActive()) return;
        if (Services.CONFIG.tellsWhoTrades()) {
            ChatNotes.tell(player, "busy " + trading.getUUID(), Component.translatableWithFallback("tradescope.busy.trading", "%s is trading here right now.", trading.getName()).withStyle(ChatFormatting.YELLOW));
        }
        if (!Services.CONFIG.tellsWhoWaits() || !(trading instanceof ServerPlayer other)) return;
        Pair pair = new Pair(other.getUUID(), player.getUUID());
        Long told = TOLD.get(pair);
        if (told != null && now - told < PAUSE) return;
        TOLD.put(pair, now);
        if (!Services.NETWORK.sendToPlayer(other, new SomebodyWaits(player.getName().getString()))) {
            other.sendSystemMessage(Component.translatableWithFallback("tradescope.busy.waiting", "%s is waiting", player.getName()).withStyle(ChatFormatting.GRAY)); // the window of the game has no place for it
        }
    }
}
