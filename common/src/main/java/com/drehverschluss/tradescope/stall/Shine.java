package com.drehverschluss.tradescope.stall;

/** What shines at a stall right now, the same for its lamps, its glowing pictures and the light around it. */
public enum Shine {
    /** The owner has turned it off. */
    OFF,
    /** Only what always burns, like most lanterns. */
    DAY,
    /** Also what is lit in the evening, like candles and soul lanterns. */
    NIGHT;

    /** @param candles is it dark or raining? */
    public static Shine of(StallData.Light light, boolean candles) {
        return switch (light) {
            case OFF -> OFF;
            case ON -> NIGHT;
            case AUTO -> candles ? NIGHT : DAY;
        };
    }

    public boolean lights(boolean onlyAtNight) {
        return this == NIGHT || this == DAY && !onlyAtNight;
    }
}
