package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.util.UUID;

/** Parties of FTB Teams. Only by reflection, so it stays optional; if a version is not known, nobody is in a party with anybody. */
public final class FtbTeams {
    private static final String API = "dev.ftb.mods.ftbteams.api.";
    private static boolean broken;

    private FtbTeams() {}

    /** Server only. Also for players who are offline. Everybody without a party is a team alone. */
    public static boolean areTogether(UUID one, UUID other) {
        if (broken || !Services.PLATFORM.isModLoaded("ftbteams")) return false;
        try {
            Object api = Class.forName(API + "FTBTeamsAPI").getMethod("api").invoke(null);
            Class<?> type = Class.forName(API + "FTBTeamsAPI$API");
            if (!(boolean) type.getMethod("isManagerLoaded").invoke(api)) return false;
            return (boolean) Class.forName(API + "TeamManager").getMethod("arePlayersInSameTeam", UUID.class, UUID.class).invoke(type.getMethod("getManager").invoke(api), one, other);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            broken = true;
            Constants.LOG.warn("This version of FTB Teams is not known, members of a party bring experience to each other's stalls: {}", e.toString());
            return false;
        }
    }
}
