package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.network.stall.StallNetwork;
import com.drehverschluss.tradescope.server.BoxWatch;
import com.drehverschluss.tradescope.server.WantedWatch;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.StallFilters;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Somebody looks at the stall of another player. For the trade window it is a merchant menu like every other one, but on the server nobody with an offer stands
 * behind it: whatever a client does with the slots of the game, there is never anything to take. Trading only works through {@link StallTrading}.
 */
public final class StallMenu extends MerchantMenu {
    /** Set by the loader while it registers it. */
    public static MenuType<StallMenu> type;

    /** Null on the client. */
    @Nullable
    private final StallEntity stall;
    /** Items by the mark of their row: on the client what it has got, on the server what it has sent (the values are not used there). */
    public final Map<Long, ItemStack> known = new HashMap<>();
    private int revision, sentVersion = -1, sentProperties = -1;
    @Nullable
    private StallFilters sentFilters;
    /** The prices are amounts in it. */
    private Currency sentCurrency = Currency.EMERALDS;
    private final BoxWatch boxes = new BoxWatch();
    private final WantedWatch wanted = new WantedWatch();

    public StallMenu(int containerId, Inventory inventory) {
        super(containerId, inventory);
        stall = null;
    }

    StallMenu(int containerId, Inventory inventory, StallEntity stall) {
        super(containerId, inventory, new Nobody(inventory.player));
        this.stall = stall;
    }

    @Override
    public MenuType<?> getType() {
        return type;
    }

    public StallEntity stall() {
        return stall;
    }

    /** Counts the trades in this window. A request names the number it knows, so nothing is ever booked twice. */
    public int revision() {
        return revision;
    }

    /** Has the customer seen the prices in the coins that count now? */
    boolean knowsCurrency() {
        return sentCurrency.equals(Currency.current());
    }

    void advance() {
        revision++;
    }

    @Override
    public boolean stillValid(Player player) {
        return stall == null || Stalls.reason(player, stall) == TradeReason.OK && stall.seller() != null;
    }

    /** Every tick: somebody has bought something, or the owner has changed something. */
    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (stall == null || !(trader.getTradingPlayer() instanceof ServerPlayer player) || player.containerMenu != this) return;
        boxes.update(player, containerId);
        if (sentVersion != stall.version() || sentProperties != PropertyFiles.version() || !stall.filters(false).equals(sentFilters) || !knowsCurrency()) StallNetwork.update(player, this);
        wanted.update(player, this, StallTrading.wanted(stall));
    }

    public void sent() {
        sentVersion = stall.version();
        sentProperties = PropertyFiles.version();
        sentFilters = stall.filters(false);
        sentCurrency = Currency.current();
    }

    /** It has nothing to offer. */
    private static final class Nobody implements Merchant {
        @Nullable
        private Player player;

        private Nobody(Player player) {
            this.player = player;
        }

        @Override
        public void setTradingPlayer(@Nullable Player player) {
            this.player = player;
        }

        @Nullable
        @Override
        public Player getTradingPlayer() {
            return player;
        }

        /** A new list each time, so nobody can put anything into it. */
        @Override
        public MerchantOffers getOffers() {
            return new MerchantOffers();
        }

        @Override
        public void overrideOffers(MerchantOffers offers) {}

        @Override
        public void notifyTrade(MerchantOffer offer) {}

        @Override
        public void notifyTradeUpdated(ItemStack stack) {}

        @Override
        public int getVillagerXp() {
            return 0;
        }

        @Override
        public void overrideXp(int xp) {}

        @Override
        public boolean showProgressBar() {
            return false;
        }

        @Override
        public SoundEvent getNotifyTradeSound() {
            return SoundEvents.VILLAGER_YES;
        }

        @Override
        public boolean isClientSide() {
            return false;
        }
    }
}
