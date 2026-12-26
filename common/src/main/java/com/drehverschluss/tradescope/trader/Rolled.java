package com.drehverschluss.tradescope.trader;

/** A merchant that knows which order to roll new offers it has followed last, see {@link RollOrders}. Added by mixins. */
public interface Rolled {
    String KEY = "tradescope_rolled";

    /** 0 as long as there was none. */
    long tradescope$rolled();

    void tradescope$rolled(long number);
}
