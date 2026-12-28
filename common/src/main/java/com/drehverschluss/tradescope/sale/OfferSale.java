package com.drehverschluss.tradescope.sale;

import com.drehverschluss.tradescope.trade.Fraction;
import java.lang.ref.WeakReference;
import javax.annotation.Nullable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * An offer that costs less right now, for the one player who trades with the merchant. It is no special price of the game on purpose: that one is saved with the offer and only
 * villagers ever take it back. This one is never saved, and it is over in the moment the player stops trading, whatever happens to the merchant.
 *
 * @param less    pieces of the first price, taken off the normal one. With coins also parts of a piece
 * @param floor   the first price never gets lower than this because of the sale, or somebody else would pay more for the goods
 * @param regular only for this player, who has often been here
 */
public record OfferSale(WeakReference<Merchant> merchant, WeakReference<Player> player, Fraction less, Fraction floor, boolean regular) {
    /** Implemented by every offer. */
    public interface Holder {
        @Nullable
        OfferSale tradescope$sale();

        void tradescope$sale(@Nullable OfferSale sale);
    }

    OfferSale(Merchant merchant, Player player, Fraction less, Fraction floor, boolean regular) {
        this(new WeakReference<>(merchant), new WeakReference<>(player), less, floor, regular);
    }

    /** The sale that counts right now, null if there is none. */
    @Nullable
    public static OfferSale of(MerchantOffer offer) {
        OfferSale sale = ((Holder) offer).tradescope$sale();
        if (sale == null) return null;
        Merchant merchant = sale.merchant.get();
        Player player = sale.player.get();
        return merchant != null && player != null && merchant.getTradingPlayer() == player ? sale : null;
    }

    /** @return whether that has changed anything */
    static boolean set(MerchantOffer offer, @Nullable OfferSale sale) {
        OfferSale before = ((Holder) offer).tradescope$sale();
        if (before == null ? sale == null : sale != null && before.isLike(sale)) return false;
        ((Holder) offer).tradescope$sale(sale);
        return true;
    }

    private boolean isLike(OfferSale other) {
        return merchant.get() == other.merchant.get() && player.get() == other.player.get() && less.equals(other.less) && floor.equals(other.floor) && regular == other.regular;
    }
}
