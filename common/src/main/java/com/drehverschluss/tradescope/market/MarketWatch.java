package com.drehverschluss.tradescope.market;

import com.drehverschluss.tradescope.network.market.MarketView;
import com.drehverschluss.tradescope.network.market.PlaceAnswer;
import com.drehverschluss.tradescope.network.market.PlaceQuestion;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.Land;
import com.drehverschluss.tradescope.stall.StallItem;
import com.drehverschluss.tradescope.stall.StallTrouble;
import com.drehverschluss.tradescope.stall.Stalls.Spot;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Tells whoever holds a stall, or marks, about the marketplaces around. Everybody else gets nothing. Server only. */
public final class MarketWatch {
    private static final int EVERY = 5, LOOK = 1200, QUESTION_PAUSE = 2;
    private static final Map<UUID, MarketView> SENT = new HashMap<>();
    private static final Map<UUID, Integer> ASKED = new HashMap<>();

    private MarketWatch() {}

    public static void tick(MinecraftServer server) {
        int tick = server.getTickCount();
        if (tick % LOOK == 0) Markets.of(server).look(server);
        if (tick % EVERY != 0) return;
        Marking.look(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!Marking.isMarking(player) && !holdsStall(player)) {
                if (SENT.remove(player.getUUID()) != null) Services.NETWORK.sendToPlayer(player, MarketView.NOTHING);
                continue;
            }
            MarketView view = view(player);
            if (view.equals(SENT.getOrDefault(player.getUUID(), MarketView.NOTHING))) continue;
            if (Services.NETWORK.sendToPlayer(player, view)) SENT.put(player.getUUID(), view);
        }
    }

    public static boolean holdsStall(ServerPlayer player) {
        return !player.isSpectator() && (player.getMainHandItem().getItem() instanceof StallItem || player.getOffhandItem().getItem() instanceof StallItem);
    }

    /** Everything as far as the client has chunks: a camera can be away from the player. */
    private static MarketView view(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Markets markets = Markets.of(player.server);
        double far = (player.server.getPlayerList().getViewDistance() + 1) * 16;
        Map<String, Boolean> full = new HashMap<>();
        int most = Services.CONFIG.stallsPerMarket();
        List<MarketView.Shown> shown = markets.areas(level.dimension()).stream().filter(area -> area.distance(player.getX(), player.getZ()) <= far).map(area -> {
            String name = markets.nameOf(area);
            boolean closed = most >= 0 && !Land.isFree(player) && full.computeIfAbsent(name, market -> markets.count(player.server, market, player.getUUID(), null) >= most);
            return new MarketView.Shown(name, area, !closed && !(area.isPlot() && MarketRules.isTaken(level, area)));
        }).toList();
        return shown.isEmpty() && !Marking.isMarking(player) ? MarketView.NOTHING : new MarketView(shown, Services.CONFIG.marketFreeBlocks(), Marking.shown(player));
    }

    /** The preview wants to know whether the player may place the stall there. */
    public static void onQuestion(ServerPlayer player, PlaceQuestion question) {
        int now = player.server.getTickCount();
        Integer last = ASKED.get(player.getUUID());
        Spot spot = new Spot(question.main(), question.facing());
        if (last != null && now - last >= 0 && now - last < QUESTION_PAUSE || !holdsStall(player) || !player.canInteractWithBlock(spot.main(), 4) || !player.level().isLoaded(spot.main())) return;
        ASKED.put(player.getUUID(), now);
        Services.NETWORK.sendToPlayer(player, new PlaceAnswer(question.main(), question.facing(), Optional.ofNullable(Land.quietRefusal(player, spot)).map(StallTrouble::text)));
    }

    public static void joined(ServerPlayer player) {
        Markets.of(player.server).saw(player.getUUID());
    }

    public static void left(ServerPlayer player) {
        Markets.of(player.server).saw(player.getUUID());
        Marking.stop(player);
        Questions.forget(player.getUUID());
        Land.forget(player.getUUID());
        SENT.remove(player.getUUID());
        ASKED.remove(player.getUUID());
    }

    public static void clear() {
        Marking.clear();
        Questions.clear();
        SENT.clear();
        ASKED.clear();
    }
}
