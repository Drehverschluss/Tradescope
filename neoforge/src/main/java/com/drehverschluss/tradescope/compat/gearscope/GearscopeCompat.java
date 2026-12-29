package com.drehverschluss.tradescope.compat.gearscope;

import com.drehverschluss.gearscope.core.GearscopeLayout;
import com.drehverschluss.gearscope.core.GearscopeServices;
import com.drehverschluss.gearscope.menu.GearscopeMenu;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.coin.Purses;

/** The purse also works in the menu of Gearscope. Only loaded if that mod is there, on both sides. */
public final class GearscopeCompat {
    private static boolean supported;

    private GearscopeCompat() {}

    /** Gearscope has a place for a purse since 0.6.0. Without it everything stays as it is. */
    public static void init() {
        try {
            int size = GearscopeLayout.current().purseButtonSize;
            GearscopeServices.coinPurse();
            Purses.alsoIn = GearscopeMenu.class::isInstance;
            supported = size > 0;
        } catch (LinkageError | RuntimeException e) {
            Constants.LOG.warn("The purse is not shown in the window of Gearscope, that needs Gearscope 0.6.0 or newer ({})", e.toString());
        }
    }

    public static boolean isSupported() {
        return supported;
    }
}
