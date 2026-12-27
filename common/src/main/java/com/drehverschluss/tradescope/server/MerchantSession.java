package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.limit.Funds;
import com.drehverschluss.tradescope.limit.Limits;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.network.TradeNetwork;
import com.drehverschluss.tradescope.sale.SaleState;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.stall.StallWorkerMenu;
import com.drehverschluss.tradescope.trade.PriceReason;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.OfferLocks;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** What the server remembers about one open merchant menu. Server thread only. */
public final class MerchantSession {
    public static final double MAX_DISTANCE = 8;

    private static final Map<MerchantMenu, MerchantSession> SESSIONS = new WeakHashMap<>();

    private final ResourceKey<Level> openedIn;
    private final Vec3 openedAt;
    /** The merchant was in the world when the menu opened. */
    private final boolean inWorld;
    /** The block a merchant without a body belongs to (a villager inside a block), if there is one where it stands. */
    @Nullable
    private final BlockEntity home;
    /** What the client knows about the worth of its items here. */
    private final FoundWatch found = new FoundWatch();
    private final WantedWatch wanted = new WantedWatch();
    private int revision;
    private Set<PriceReason> priceReasons;
    /** The money of the merchant as the client knows it. */
    @Nullable
    private Funds funds;
    /** The same for its sales, and how often the player has been here. */
    @Nullable
    private SaleState sales;

    private MerchantSession(ServerPlayer player, MerchantMenu menu) {
        openedIn = player.level().dimension();
        openedAt = player.position();
        inWorld = menu.trader instanceof Entity entity && isInWorld(entity);
        home = menu instanceof StallWorkerMenu stall ? stall.stall() : !inWorld && menu.trader instanceof Entity entity && entity.position().closerThan(openedAt, MAX_DISTANCE) ? homeOf(player.level(), entity.blockPosition()) : null;
        pricesCalculated(player, menu);
    }

    /** Call when a merchant menu opens: some merchants have no place in the world, then the player's place counts. */
    public static void opened(ServerPlayer player, MerchantMenu menu) {
        SESSIONS.put(menu, new MerchantSession(player, menu));
    }

    public static MerchantSession of(ServerPlayer player, MerchantMenu menu) {
        return SESSIONS.computeIfAbsent(menu, m -> new MerchantSession(player, menu));
    }

    /** At the end of every tick, so the slots are on their way already. */
    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.containerMenu instanceof MerchantMenu menu && SESSIONS.get(menu) instanceof MerchantSession session) {
                session.showItems(player, menu);
                session.showFunds(player, menu);
                session.showSales(player, menu);
            }
        }
    }

    /** The day, the settings, a file or another mod: whatever changes the money of the merchant, the window shows it at once. */
    private void showFunds(ServerPlayer player, MerchantMenu menu) {
        if (menu instanceof StallMenu) return;
        Funds now = MerchantFunds.of(player, menu.trader);
        if (Objects.equals(now, funds)) return;
        funds = now;
        OfferLocks.refresh(player, menu);
        if (now == null || menu.trader.getOffers().isEmpty()) TradeNetwork.sendUpdate(player); // nobody else tells it then
    }

    /** The same for sales: a new day, a command, new offers or the first trade of a day. */
    private void showSales(ServerPlayer player, MerchantMenu menu) {
        if (menu instanceof StallMenu) return;
        boolean changed = Sales.apply(player, menu.trader);
        SaleState now = Sales.state(player, menu.trader);
        if (!changed && Objects.equals(now, sales)) return;
        sales = now;
        OfferLocks.refresh(player, menu);
        if (menu.trader.getOffers().isEmpty() || !Limits.isShown(menu.trader)) TradeNetwork.sendUpdate(player); // nobody else tells it then
    }

    /** The client is about to hear this. */
    public void salesShown(@Nullable SaleState now) {
        sales = now;
    }

    /** The client is about to hear this. */
    public void fundsShown(@Nullable Funds now) {
        funds = now;
    }

    /** Tells the client what its items are worth here and which of them the merchant wants. */
    public void showItems(ServerPlayer player, MerchantMenu menu) {
        found.update(player, menu);
        wanted.update(player, menu);
    }

    /** Forgets the menu. True if anything was carried out in it. */
    public static boolean closed(MerchantMenu menu) {
        MerchantSession session = SESSIONS.remove(menu);
        return session != null && session.revision > 0;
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

    /** A merchant inside a block is saved with it, and only if the block says that something has changed. */
    void merchantChanged() {
        if (home != null) home.setChanged();
    }

    /** May this player deal with the merchant of the open menu right now, and does the client know about everything carried out in it? */
    static TradeReason check(ServerPlayer player, int containerId, int revision) {
        TradeReason reason = check(player, containerId);
        return !reason.ok() || of(player, (MerchantMenu) player.containerMenu).revision == revision ? reason : TradeReason.OUTDATED;
    }

    /** May this player deal with the merchant of the open menu right now? */
    static TradeReason check(ServerPlayer player, int containerId) {
        if (!(player.containerMenu instanceof MerchantMenu menu) || menu.containerId != containerId || menu instanceof StallMenu) return TradeReason.MENU_CLOSED;
        if (!player.isAlive() || player.isSpectator()) return TradeReason.PLAYER_UNABLE;
        if (menu instanceof StallWorkerMenu stall) return stall.reason(player);
        MerchantSession session = of(player, menu);
        if (!session.isPresent(menu.trader) || !menu.stillValid(player)) return TradeReason.TRADER_GONE;
        if (!session.inReach(player, menu.trader)) return TradeReason.TOO_FAR;
        return TradeReason.OK;
    }

    private static boolean isInWorld(Entity entity) {
        return entity.level().getEntity(entity.getId()) == entity;
    }

    @Nullable
    private static BlockEntity homeOf(Level level, BlockPos place) {
        BlockEntity here = level.getBlockEntity(place);
        return here != null ? here : level.getBlockEntity(place.below());
    }

    /**
     * Is this still the merchant the player opened? If it was picked up, its block was broken or replaced, or it was unloaded,
     * the menu holds an old copy whose stock exists a second time somewhere else.
     */
    private boolean isPresent(Merchant trader) {
        if (!(trader instanceof Entity entity)) return true;
        if (!entity.isAlive() || inWorld && !isInWorld(entity)) return false;
        return home == null || !home.isRemoved() && home.getLevel() != null && home.getLevel().getBlockEntity(home.getBlockPos()) == home;
    }

    private boolean inReach(ServerPlayer player, Merchant trader) {
        Vec3 place = openedAt;
        ResourceKey<Level> dimension = openedIn;
        if (trader instanceof Entity entity) {
            if (isInWorld(entity)) {
                place = entity.position();
                dimension = entity.level().dimension();
            } else if (entity.position().closerThan(openedAt, MAX_DISTANCE)) {
                place = entity.position(); // a villager inside a block: not in the world, but it may know where it stands
            }
        }
        return player.level().dimension() == dimension && player.position().closerThan(place, MAX_DISTANCE);
    }
}
