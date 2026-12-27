package com.drehverschluss.tradescope.sale;

import com.drehverschluss.tradescope.network.SaleSigns;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallWorker;
import com.drehverschluss.tradescope.trader.TraderBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.trading.Merchant;

/** Tells every player once a second which merchants nearby have a sale, and only if that has changed. Server thread only. */
public final class SaleWatch {
    /** Further than any client can set, so walking does not make them appear late. */
    static final int DISTANCE = 72;
    private static final int TICKS = 20;
    private static final SaleSigns NOTHING = new SaleSigns(List.of(), List.of(), List.of());

    private record Sent(ServerLevel level, SaleSigns signs) {}

    private static final Map<ServerPlayer, Sent> SENT = new WeakHashMap<>();
    private static int version;

    private SaleWatch() {}

    public static void tick(MinecraftServer server) {
        boolean on = Services.CONFIG.hasSales() || Services.CONFIG.hasRegularSales();
        if (!on && SENT.isEmpty()) return;
        boolean now = version != Sales.version(); // a new day or a command: nobody waits for that
        version = Sales.version();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (!on || now || (server.getTickCount() + player.getId()) % TICKS == 0) look(player, on);
        if (!on) SENT.clear();
    }

    private static void look(ServerPlayer player, boolean on) {
        SaleSigns signs = on ? find(player) : NOTHING;
        Sent before = SENT.get(player);
        // In another world the client has forgotten everything.
        if (signs.equals(before == null || before.level != player.serverLevel() ? NOTHING : before.signs)) {
            if (before != null && before.level != player.serverLevel()) SENT.put(player, new Sent(player.serverLevel(), NOTHING));
            return;
        }
        SENT.put(player, new Sent(player.serverLevel(), signs));
        Services.NETWORK.sendToPlayer(player, signs);
    }

    static SaleSigns find(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        List<Integer> merchants = new ArrayList<>();
        List<BlockPos> stalls = new ArrayList<>(), blocks = new ArrayList<>();
        for (Entity entity : level.getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(DISTANCE), one -> one instanceof Merchant && one.isAlive())) if (Sales.hasAny(player, (Merchant) entity)) merchants.add(entity.getId());
        StallWorker.forEachNear(level, player.position(), DISTANCE, (stall, villager) -> { if (Sales.hasAny(player, villager)) stalls.add(stall.getBlockPos()); });
        if (TraderBlocks.exist()) TraderBlocks.forEachNear(level, player.blockPosition(), DISTANCE, (place, villager) -> { if (Sales.hasAny(player, villager)) blocks.add(place); });
        return new SaleSigns(merchants.stream().sorted().toList(), stalls.stream().sorted().toList(), blocks.stream().sorted().toList());
    }

    public static void stopped() {
        SENT.clear();
    }
}
