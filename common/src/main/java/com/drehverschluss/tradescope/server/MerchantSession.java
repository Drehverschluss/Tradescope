package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.trade.PriceReason;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** What the server remembers about one open merchant menu. Server thread only. */
public final class MerchantSession {
    public static final double MAX_DISTANCE = 8;

    private static final Map<MerchantMenu, MerchantSession> SESSIONS = new WeakHashMap<>();

    private final ResourceKey<Level> openedIn;
    private final Vec3 openedAt;
    private int revision;
    private Set<PriceReason> priceReasons;

    private MerchantSession(ServerPlayer player, MerchantMenu menu) {
        openedIn = player.level().dimension();
        openedAt = player.position();
        pricesCalculated(player, menu);
    }

    /** Call when a merchant menu opens: some merchants have no place in the world, then the player's place counts. */
    public static void opened(ServerPlayer player, MerchantMenu menu) {
        SESSIONS.put(menu, new MerchantSession(player, menu));
    }

    public static MerchantSession of(ServerPlayer player, MerchantMenu menu) {
        return SESSIONS.computeIfAbsent(menu, m -> new MerchantSession(player, menu));
    }

    /**
     * Counts what was carried out in this menu. A request names the number the client knew, so a second request sent before
     * the answer to the first one arrived is refused instead of booked twice.
     */
    public int revision() {
        return revision;
    }

    /** Why the special prices of this menu differ from the normal ones. */
    public Set<PriceReason> priceReasons() {
        return priceReasons;
    }

    /** The merchant sets special prices when the menu opens. Effects and reputation may change later, the prices do not. */
    void pricesCalculated(ServerPlayer player, MerchantMenu menu) {
        priceReasons = PriceReason.find(player, menu.trader);
    }

    void advance() {
        revision++;
    }

    /** May this player deal with the merchant of the open menu right now? */
    static TradeReason check(ServerPlayer player, int containerId, int revision) {
        if (!(player.containerMenu instanceof MerchantMenu menu) || menu.containerId != containerId) return TradeReason.MENU_CLOSED;
        if (!player.isAlive() || player.isSpectator()) return TradeReason.PLAYER_UNABLE;
        MerchantSession session = of(player, menu);
        if (menu.trader instanceof Entity entity && !entity.isAlive() || !menu.stillValid(player)) return TradeReason.TRADER_GONE;
        if (!session.inReach(player, menu.trader)) return TradeReason.TOO_FAR;
        return session.revision == revision ? TradeReason.OK : TradeReason.OUTDATED;
    }

    private boolean inReach(ServerPlayer player, Merchant trader) {
        Vec3 place = openedAt;
        ResourceKey<Level> dimension = openedIn;
        if (trader instanceof Entity entity) {
            if (entity.level().getEntity(entity.getId()) == entity) {
                place = entity.position();
                dimension = entity.level().dimension();
            } else if (entity.position().closerThan(openedAt, MAX_DISTANCE)) {
                place = entity.position(); // a villager inside a block: not in the world, but it may know where it stands
            }
        }
        return player.level().dimension() == dimension && player.position().closerThan(place, MAX_DISTANCE);
    }
}
