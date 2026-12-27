package com.drehverschluss.tradescope.limit;

import com.drehverschluss.tradescope.trade.Fraction;
import io.netty.buffer.ByteBuf;
import java.util.function.IntFunction;
import net.minecraft.network.VarInt;
import net.minecraft.network.VarLong;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/**
 * How much money a merchant has for one player. The server works it out for every trade, the client only shows it.
 *
 * @param most   what the merchant has at the beginning, in {@link #UNITS}
 * @param paid   what the player got out of it today, or since the merchant came; merchants of another level count the same money
 * @param grows  merchants with more experience have more
 * @param town   whether another village would be one too many
 * @param towns  in how many villages merchants of this kind pay a player on one day, 0 for all of them
 * @param refill when it is full again
 */
public record Funds(long most, long paid, boolean grows, Town town, int towns, Refill refill) {
    /** Parts of an emerald. Small enough for every kind of coin, and never a decimal number. */
    public static final int UNITS = 1000;

    public enum Town {
        FINE,
        /** The last village of the day in which the player gets money. */
        LAST,
        /** The same, and the player has got nothing here yet. */
        LAST_UNUSED,
        /** The player got money in enough other villages today. */
        CLOSED
    }

    private static final IntFunction<Town> TOWN = ByIdMap.continuous(Town::ordinal, Town.values(), ByIdMap.OutOfBoundsStrategy.ZERO);
    public static final StreamCodec<ByteBuf, Funds> STREAM_CODEC = StreamCodec.of((buffer, funds) -> {
        VarLong.write(buffer, funds.most);
        VarLong.write(buffer, funds.paid);
        buffer.writeBoolean(funds.grows).writeByte(funds.town.ordinal());
        VarInt.write(buffer, funds.towns);
        Refill.STREAM_CODEC.encode(buffer, funds.refill);
    }, buffer -> new Funds(VarLong.read(buffer), VarLong.read(buffer), buffer.readBoolean(), TOWN.apply(buffer.readByte()), VarInt.read(buffer), Refill.STREAM_CODEC.decode(buffer)));

    /** Rounded up: nobody gets anything that is not counted. */
    public static long units(Fraction emeralds) {
        return emeralds.times(UNITS).ceil();
    }

    private long left() {
        return town == Town.CLOSED ? 0 : Math.max(0, most - paid);
    }

    /** What the merchant can still pay, in emeralds. */
    public Fraction money() {
        return new Fraction(left(), UNITS);
    }

    /** When it is full, in emeralds. */
    public Fraction full() {
        return new Fraction(most, UNITS);
    }

    public boolean isEmpty() {
        return left() == 0;
    }

    /** This merchant never pays with money. */
    public boolean isNone() {
        return most == 0;
    }

    /** Why an offer of the merchant is not possible in the window of the game, also readable for clients without Tradescope. */
    public MutableComponent message() {
        if (isNone()) return Component.translatableWithFallback("tradescope.funds.none", "This trader never pays money.");
        MutableComponent when = refill.full();
        if (town == Town.CLOSED) return Component.translatableWithFallback("tradescope.funds.game.closed", "You got money in %s villages today. %s", towns, when);
        return isEmpty() ? Component.translatableWithFallback("tradescope.funds.game.empty", "No money left for you. %s", when)
            : Component.translatableWithFallback("tradescope.funds.game.short", "Only %s left for you. %s", money().floor(), when);
    }
}
