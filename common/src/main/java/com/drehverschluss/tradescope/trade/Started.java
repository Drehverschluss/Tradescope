package com.drehverschluss.tradescope.trade;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * With coins players can trade single pieces. The game only counts whole trades, so what has been traded of the next one is remembered at the offer, as a part of a trade below 1:
 * five of six loaves are 5/6. Stock, experience, reputation and all events follow when it is full, so many small trades never bring more than a large one.
 */
public final class Started {
    private static final String KEY = "tradescope_started";
    /** Only many different discounts on the same offer lead to larger ones. Rounded down then: never experience for something that was not traded. */
    private static final long FINEST = 1_000_000_000;

    private Started() {}

    /** Implemented by every offer. */
    public interface Holder {
        /** Null for nothing. */
        Fraction tradescope$started();

        void tradescope$started(Fraction part);
    }

    public static Fraction of(MerchantOffer offer) {
        Fraction part = ((Holder) offer).tradescope$started();
        return part == null ? Fraction.ZERO : part;
    }

    public static void set(MerchantOffer offer, Fraction part) {
        ((Holder) offer).tradescope$started(part.signum() <= 0 ? null : part);
    }

    /** Another look at the same offer. */
    public static void copy(MerchantOffer from, MerchantOffer to) {
        ((Holder) to).tradescope$started(((Holder) from).tradescope$started());
    }

    static Fraction plus(Fraction part, Fraction more) {
        Fraction sum = part.plus(more);
        return sum.denominator() <= FINEST ? sum : new Fraction(sum.times(FINEST).floor(), FINEST);
    }

    // ---------------------------------------------------------------- saving, beside the values of the game

    public static <T> DataResult<T> save(MerchantOffer offer, DynamicOps<T> ops, DataResult<T> saved) {
        Fraction part = of(offer);
        return part.signum() == 0 ? saved : saved.flatMap(map -> ops.mergeToMap(map, ops.createString(KEY), ops.createString(part.toString())));
    }

    public static <T> void load(MerchantOffer offer, DynamicOps<T> ops, T input) {
        new Dynamic<>(ops, input).get(KEY).asString().result().ifPresent(text -> {
            Fraction part = Fraction.parse(text); // null if somebody has changed the file: as if nothing was started
            if (part != null && part.signum() > 0 && part.compareTo(Fraction.of(1)) < 0) set(offer, part);
        });
    }
}
