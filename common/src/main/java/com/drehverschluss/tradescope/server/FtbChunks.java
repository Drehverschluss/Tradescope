package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.util.Collection;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/** Claims of FTB Chunks. Only by reflection, so it stays optional; if a version is not known, everything is as without it. It never makes FTB Chunks say anything to the player. */
public final class FtbChunks {
    /** Whose chunk is it, as far as placing stalls goes. PARTY: of the own party, but not for this player. */
    public enum Claim { NOBODY, OWN, PARTY, OTHERS }

    private static final String API = "dev.ftb.mods.ftbchunks.api.", TEAM = "dev.ftb.mods.ftbteams.api.Team";
    private static boolean broken, withoutOrigin;

    private FtbChunks() {}

    /** Is it there, and turned on in the settings? */
    public static boolean isUsed() {
        return !broken && Services.PLATFORM.isModLoaded("ftbchunks") && Services.CONFIG.usesFtbChunks();
    }

    /** Server only. */
    public static Claim claim(UUID player, ResourceKey<Level> dimension, ChunkPos pos) {
        try {
            Object api = Class.forName(API + "FTBChunksAPI").getMethod("api").invoke(null);
            Class<?> apiType = Class.forName(API + "FTBChunksAPI$API"), place = Class.forName("dev.ftb.mods.ftblibrary.math.ChunkDimPos"), data = Class.forName(API + "ChunkTeamData"), team = Class.forName(TEAM);
            if (!(boolean) apiType.getMethod("isManagerLoaded").invoke(api)) return Claim.NOBODY;
            Object manager = apiType.getMethod("getManager").invoke(api);
            Object chunk = Class.forName(API + "ClaimedChunkManager").getMethod("getChunk", place).invoke(manager, place.getConstructor(ResourceKey.class, int.class, int.class).newInstance(dimension, pos.x, pos.z));
            if (chunk == null) return Claim.NOBODY;
            Object land = Class.forName(API + "ClaimedChunk").getMethod("getTeamData").invoke(chunk), owner = data.getMethod("getTeam").invoke(land);
            if (!(boolean) data.getMethod("isTeamMember", UUID.class).invoke(land, player)) return Claim.OTHERS;
            if (!(boolean) team.getMethod("isPartyTeam").invoke(owner) || player.equals(team.getMethod("getOwner").invoke(owner))) return Claim.OWN;
            return switch (Services.CONFIG.partyClaims()) {
                case EVERYONE -> Claim.OWN;
                case PARTY_OWNER -> Claim.PARTY;
                case OWN_CHUNKS -> hasBrought(land, player, chunk) ? Claim.OWN : Claim.PARTY;
            };
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            broken = true;
            Constants.LOG.warn("This version of FTB Chunks is not known, stalls can be placed wherever players may build: {}", e.toString());
            return Claim.OWN; // the caller still asks whether the player may build there
        }
    }

    /** Not part of the API: which chunks of the party this player had before joining, and gets back when leaving. */
    private static boolean hasBrought(Object land, UUID player, Object chunk) {
        if (withoutOrigin) return false;
        try {
            return ((Collection<?>) land.getClass().getMethod("getOriginalClaims", UUID.class).invoke(land, player)).contains(chunk);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            withoutOrigin = true;
            Constants.LOG.warn("This version of FTB Chunks does not tell who has brought a chunk into a party, so only the owner of a party can place stalls on its claims: {}", e.toString());
            return false;
        }
    }
}
