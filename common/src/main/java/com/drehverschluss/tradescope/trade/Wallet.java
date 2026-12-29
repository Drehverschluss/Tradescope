package com.drehverschluss.tradescope.trade;

/**
 * The purse of a player during one calculation: only a number, in the smallest unit of the {@link Currency}.
 *
 * @param most so much fits in. It can hold more than that if the limit was higher before, then nothing is added until there is room again
 */
public record Wallet(long money, long most) {
    /** Without coins there is no purse. */
    public static final Wallet NONE = new Wallet(0, 0);

    /** What still fits in. */
    public long room() {
        return Math.max(0, most - money);
    }

    public Wallet with(long money) {
        return new Wallet(money, most);
    }

    /** Would this trade put more into it than fits? Paying always works, also out of a purse that is too full. */
    public boolean overflowsWith(Wallet after) {
        return after.money > money && after.money > most;
    }
}
