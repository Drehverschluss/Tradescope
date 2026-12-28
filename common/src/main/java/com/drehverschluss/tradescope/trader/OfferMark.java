package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.Started;
import com.drehverschluss.tradescope.wanted.WantedOffers;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import javax.annotation.Nullable;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Remembers which entry of a trader file an offer came from. It is a part of the offer and saved with it, so it survives
 * everything that keeps offers: the world, zombies, villagers carried as an item, lists sorted by other mods.
 *
 * @param entry id of the entry in the file of this trader
 * @param gated the entry had a requirement; keeps the lock shut while the file cannot be read
 * @param price emeralds as they were written, null for whole ones: those stand in the offer. Only counts with coins
 * @param pool  level or group it was drawn for, so it is still known when the entry is gone. Null if nobody has written it down
 */
public record OfferMark(String entry, boolean gated, @Nullable String pool, @Nullable Fraction price) {
    private static final String ENTRY = "tradescope_entry", GATED = "tradescope_gated", POOL = "tradescope_pool", PRICE = "tradescope_price";
    /** Instead of a level: every merchant of this kind has it, as long as it stands in a file. */
    static final String STANDING = "*";

    public OfferMark(String entry, boolean gated, @Nullable String pool) {
        this(entry, gated, pool, null);
    }

    OfferMark at(String pool) {
        return new OfferMark(entry, gated, pool, price);
    }

    static boolean isStanding(MerchantOffer offer) {
        OfferMark mark = of(offer);
        return mark != null && STANDING.equals(mark.pool);
    }

    /** Implemented by every offer. */
    public interface Holder {
        @Nullable
        OfferMark tradescope$mark();

        void tradescope$mark(@Nullable OfferMark mark);
    }

    /** Null for offers that did not come from a file. An offer for everything with certain properties knows its entry itself, so it is still there after a time without Tradescope. */
    @Nullable
    public static OfferMark of(MerchantOffer offer) {
        OfferMark mark = ((Holder) offer).tradescope$mark();
        if (mark != null) return mark;
        WantedOffers.Data data = WantedOffers.data(offer);
        return data == null ? null : new OfferMark(data.entry(), data.gated(), null);
    }

    static void set(MerchantOffer offer, OfferMark mark) {
        ((Holder) offer).tradescope$mark(mark);
    }

    /** The codec of the game with the mark next to its own values. Offers without a mark are saved exactly as before. */
    public static Codec<MerchantOffer> saved(Codec<MerchantOffer> plain) {
        return new Codec<>() {
            @Override
            public <T> DataResult<T> encode(MerchantOffer offer, DynamicOps<T> ops, T prefix) {
                OfferMark mark = of(offer);
                DataResult<T> saved = Started.save(offer, ops, plain.encode(offer, ops, prefix));
                if (mark == null) return saved;
                saved = saved.flatMap(map -> ops.mergeToMap(map, ops.createString(ENTRY), ops.createString(mark.entry)));
                if (mark.pool != null) saved = saved.flatMap(map -> ops.mergeToMap(map, ops.createString(POOL), ops.createString(mark.pool)));
                if (mark.price != null) saved = saved.flatMap(map -> ops.mergeToMap(map, ops.createString(PRICE), ops.createString(mark.price.toString())));
                return mark.gated ? saved.flatMap(map -> ops.mergeToMap(map, ops.createString(GATED), ops.createBoolean(true))) : saved;
            }

            @Override
            public <T> DataResult<Pair<MerchantOffer, T>> decode(DynamicOps<T> ops, T input) {
                return plain.decode(ops, input).map(read -> {
                    Started.load(read.getFirst(), ops, input);
                    ops.get(input, ENTRY).flatMap(ops::getStringValue).result()
                        .ifPresent(entry -> set(read.getFirst(), new OfferMark(entry, ops.get(input, GATED).flatMap(ops::getBooleanValue).result().orElse(false), ops.get(input, POOL).flatMap(ops::getStringValue).result().orElse(null),
                            ops.get(input, PRICE).flatMap(ops::getStringValue).result().map(Fraction::parse).filter(price -> price.signum() > 0).orElse(null))));
                    return read;
                });
            }

            @Override
            public String toString() {
                return plain + "[tradescope]";
            }
        };
    }
}
