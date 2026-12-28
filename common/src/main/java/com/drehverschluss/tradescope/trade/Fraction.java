package com.drehverschluss.tradescope.trade;

import javax.annotation.Nullable;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import io.netty.buffer.ByteBuf;
import java.math.BigInteger;

/**
 * An exact amount of money, never a float. Always reduced, the denominator is positive. Every operation throws an
 * {@link ArithmeticException} instead of overflowing; {@link TradePlan} turns that into a refusal.
 */
public record Fraction(long numerator, long denominator) implements Comparable<Fraction> {
    public static final Fraction ZERO = new Fraction(0, 1);

    public static final StreamCodec<ByteBuf, Fraction> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Fraction::numerator, ByteBufCodecs.VAR_LONG, Fraction::denominator, Fraction::new);

    public Fraction {
        if (denominator <= 0) throw new ArithmeticException("denominator must be positive: " + denominator);
        long gcd = BigInteger.valueOf(numerator).gcd(BigInteger.valueOf(denominator)).longValueExact();
        numerator /= gcd;
        denominator /= gcd;
    }

    /** What {@link #toString} has written, null for anything else. */
    @Nullable
    public static Fraction parse(String text) {
        String[] parts = text.split("/");
        try {
            return new Fraction(Long.parseLong(parts[0]), parts.length == 2 ? Long.parseLong(parts[1]) : 1);
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
    }

    public static Fraction of(long whole) {
        return new Fraction(whole, 1);
    }

    private static Fraction of(BigInteger numerator, BigInteger denominator) {
        BigInteger gcd = numerator.gcd(denominator);
        return new Fraction(numerator.divide(gcd).longValueExact(), denominator.divide(gcd).longValueExact());
    }

    public Fraction plus(Fraction other) {
        BigInteger a = BigInteger.valueOf(numerator).multiply(BigInteger.valueOf(other.denominator));
        BigInteger b = BigInteger.valueOf(other.numerator).multiply(BigInteger.valueOf(denominator));
        return of(a.add(b), BigInteger.valueOf(denominator).multiply(BigInteger.valueOf(other.denominator)));
    }

    public Fraction minus(Fraction other) {
        return plus(other.negate());
    }

    public Fraction negate() {
        return new Fraction(Math.negateExact(numerator), denominator);
    }

    public Fraction times(long factor) {
        return of(BigInteger.valueOf(numerator).multiply(BigInteger.valueOf(factor)), BigInteger.valueOf(denominator));
    }

    public Fraction times(Fraction factor) {
        return of(BigInteger.valueOf(numerator).multiply(BigInteger.valueOf(factor.numerator)), BigInteger.valueOf(denominator).multiply(BigInteger.valueOf(factor.denominator)));
    }

    public Fraction max(Fraction other) {
        return compareTo(other) >= 0 ? this : other;
    }

    public Fraction min(Fraction other) {
        return compareTo(other) <= 0 ? this : other;
    }

    public Fraction dividedBy(long divisor) {
        if (divisor <= 0) throw new ArithmeticException("divisor must be positive: " + divisor);
        return of(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator).multiply(BigInteger.valueOf(divisor)));
    }

    /** @param divisor must be positive */
    public Fraction dividedBy(Fraction divisor) {
        if (divisor.signum() <= 0) throw new ArithmeticException("divisor must be positive: " + divisor);
        return of(BigInteger.valueOf(numerator).multiply(BigInteger.valueOf(divisor.denominator)), BigInteger.valueOf(denominator).multiply(BigInteger.valueOf(divisor.numerator)));
    }

    /** The nearest whole number. */
    public long rounded() {
        return plus(new Fraction(1, 2)).floor();
    }

    public int signum() {
        return Long.signum(numerator);
    }

    public long floor() {
        return Math.floorDiv(numerator, denominator);
    }

    public long ceil() {
        return Math.ceilDiv(numerator, denominator);
    }

    @Override
    public int compareTo(Fraction other) {
        return BigInteger.valueOf(numerator).multiply(BigInteger.valueOf(other.denominator))
            .compareTo(BigInteger.valueOf(other.numerator).multiply(BigInteger.valueOf(denominator)));
    }

    @Override
    public String toString() {
        return denominator == 1 ? Long.toString(numerator) : numerator + "/" + denominator;
    }
}
