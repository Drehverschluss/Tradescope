package com.drehverschluss.tradescope.trade;

import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.sale.OfferSale;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * What one trade costs or brings if that is something between whole emeralds: a price in a trader file, or a sale. Only with coins. The offer itself always has whole emeralds, rounded
 * in favor of the merchant, so everybody else can still work with it.
 *
 * @param now   emeralds for one trade with everything that counts
 * @param usual the same without special prices for this player and without a sale
 * @param base  the normal price, without demand as well
 */
public record ExactPrice(Fraction now, Fraction usual, Fraction base) {
    /** Implemented by every offer. */
    public interface Holder {
        /** Only for a look at an offer: what somebody else has worked out. */
        @Nullable
        ExactPrice tradescope$exact();

        void tradescope$exact(@Nullable ExactPrice price);

        /** Pieces of the first price as the game and other mods work it out, without the rules of Tradescope. */
        int tradescope$normal();
    }

    /** Null if the items in the offer say it already. */
    @Nullable
    public static ExactPrice of(MerchantOffer offer) {
        Currency currency = Currency.current();
        if (!currency.hasPurse()) return null;
        ExactPrice known = ((Holder) offer).tradescope$exact();
        return known != null ? known : calculate(currency, offer);
    }

    public static void set(MerchantOffer offer, @Nullable ExactPrice price) {
        ((Holder) offer).tradescope$exact(price);
    }

    /** Another look at the same offer. */
    public static void copy(MerchantOffer from, MerchantOffer to) {
        set(to, of(from));
    }

    /** The offer without special prices and without a sale. Demand stays in, it is the same for everybody. */
    static MerchantOffer usual(MerchantOffer offer) {
        ExactPrice price = of(offer);
        MerchantOffer usual = offer.copy();
        usual.resetSpecialPriceDiff();
        set(usual, price == null ? null : new ExactPrice(price.usual, price.usual, price.base));
        return usual;
    }

    @Nullable
    private static ExactPrice calculate(Currency currency, MerchantOffer offer) {
        WantedOffers.Data data = WantedOffers.data(offer);
        if (data != null) return data.price() == null ? null : same(data.price());
        OfferMark mark = OfferMark.of(offer);
        Fraction written = mark == null ? null : mark.price();
        OfferSale sale = OfferSale.of(offer);
        if (written == null && sale == null) return null;
        ItemStack first = offer.getBaseCostA();
        if (!currency.isMoney(first)) return written == null ? null : same(written);
        Fraction one = currency.worth(first.copyWithCount(1)), second = currency.worth(offer.getCostB()), all = one.times(first.getCount()).plus(second);
        Fraction rounded = written == null ? Fraction.ZERO : all.minus(written); // so much too much stands in the offer
        Fraction now = PriceRules.exact(offer).times(one).plus(second).minus(rounded), usual = one.times(PriceRules.withoutSpecial(offer)).plus(second).minus(rounded);
        if (written != null) now = PriceRules.atLeast(now, written);
        return new ExactPrice(now, usual, all.minus(rounded));
    }

    private static ExactPrice same(Fraction price) {
        return new ExactPrice(price, price, price);
    }

    /** How much more emeralds stand in the offer than it really costs. */
    public static Fraction rounded(MerchantOffer offer) {
        OfferMark mark = OfferMark.of(offer);
        Currency currency = Currency.current();
        return !currency.hasPurse() || mark == null || mark.price() == null || !currency.isMoney(offer.getBaseCostA()) ? Fraction.ZERO : currency.worth(offer.getBaseCostA()).plus(currency.worth(offer.getCostB())).minus(mark.price());
    }

    /** Emeralds a merchant pays for one trade, zero if it pays with something else. */
    public static Fraction paid(MerchantOffer offer) {
        Fraction worth = Currency.current().worth(offer.getResult());
        if (worth.signum() == 0 || Currency.current().isMoney(offer.getBaseCostA())) return worth;
        ExactPrice price = of(offer);
        return price == null ? worth : price.now;
    }

    static void write(FriendlyByteBuf buffer, @Nullable ExactPrice price) {
        buffer.writeBoolean(price != null);
        if (price != null) for (Fraction part : new Fraction[] {price.now, price.usual, price.base}) buffer.writeVarLong(part.numerator()).writeVarLong(part.denominator());
    }

    @Nullable
    static ExactPrice read(FriendlyByteBuf buffer) {
        return buffer.readBoolean() ? new ExactPrice(part(buffer), part(buffer), part(buffer)) : null;
    }

    private static Fraction part(FriendlyByteBuf buffer) {
        return new Fraction(buffer.readVarLong(), buffer.readVarLong());
    }
}
