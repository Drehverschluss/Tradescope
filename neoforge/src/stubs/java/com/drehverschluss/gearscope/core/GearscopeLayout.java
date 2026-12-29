package com.drehverschluss.gearscope.core;

/** Stands in for the class of Gearscope 0.6.0. */
public final class GearscopeLayout {
    public final int purseButtonX, purseButtonY, purseButtonSize;

    private GearscopeLayout(int x, int y, int size) {
        purseButtonX = x;
        purseButtonY = y;
        purseButtonSize = size;
    }

    public static GearscopeLayout current() {
        return new GearscopeLayout(0, 0, 0);
    }
}
