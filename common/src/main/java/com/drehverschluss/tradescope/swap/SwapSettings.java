package com.drehverschluss.tradescope.swap;

/**
 * What a player has set for trades with others.
 *
 * @param requests      others may ask
 * @param showInventory the other one sees the inventory during a trade
 */
public record SwapSettings(boolean requests, boolean showInventory) {
    /** Until the client has said something: nothing is shown that the player may want to hide. */
    public static final SwapSettings UNKNOWN = new SwapSettings(true, false);
}
