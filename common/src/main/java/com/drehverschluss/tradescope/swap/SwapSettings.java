package com.drehverschluss.tradescope.swap;

/**
 * What a player has set for trades with others.
 *
 * @param requests      others may ask
 * @param agrees        the tick for showing the inventories is there from the beginning of every trade
 */
public record SwapSettings(boolean requests, boolean agrees) {
    /** Until the client has said something: nothing is shown that the player may want to hide. */
    public static final SwapSettings UNKNOWN = new SwapSettings(true, false);
}
