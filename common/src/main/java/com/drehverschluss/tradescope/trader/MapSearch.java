package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.trader.OriginalOffers.Original;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Treasure maps of any mod: making one searches the world for a structure, and in a large pack that can stop the server for minutes. While offers are only tried out nothing is
 * searched, and whoever asks for it is a map. The game itself says so, no list of mods and no names of classes are needed.
 */
public final class MapSearch {
    /** Entries that have asked. The same objects as long as the tables of the game stay the same, see {@link OriginalOffers#named}. */
    private static final Set<Original> FOUND = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    /** The thread that tries something out right now, null if nobody does. */
    private static volatile Thread trying;
    private static boolean asked;

    private MapSearch() {}

    static boolean isMap(Original original) {
        return original.map() || FOUND.contains(original);
    }

    static void begin() {
        asked = false;
        trying = Thread.currentThread();
    }

    /** Has this entry asked for a structure since {@link #begin}? */
    static boolean end(Original original) {
        trying = null;
        if (asked) FOUND.add(original);
        return asked;
    }

    /** The world is asked for the nearest structure. True: nobody searches, there is none. Only for the thread that tries out offers. */
    public static boolean isRefused() {
        if (trying != Thread.currentThread()) return false;
        asked = true;
        return true;
    }
}
