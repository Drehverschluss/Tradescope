package com.drehverschluss.tradescope.trader;

/**
 * A merchant of another mod that is no {@code AbstractVillager} and rolls its offers itself as soon as it has none. Added by a mixin
 * in {@code mixin.compat}, so it is missing if the mod has changed and does not fit any more.
 */
public interface Rerollable {
    /** The next time somebody asks for its offers it has new ones. */
    void tradescope$forgetOffers();
}
