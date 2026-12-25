package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.market.Area;
import com.drehverschluss.tradescope.market.MarketRules;
import com.drehverschluss.tradescope.market.Markets;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.StallTrouble;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.stall.Stalls.Spot;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/**
 * May this player have a stall at this place? Whether it fits there is another question, see {@link Stalls#check}. Server only. On a marketplace everybody may, whoever protects the
 * land; everywhere else the claims of FTB Chunks decide, and then every other mod is asked.
 */
public final class Land {
    /** What other mods have answered for the preview. @param until tick up to which it counts */
    private record Known(boolean allowed, long until) {}

    /** So long nobody is asked again about the same block while somebody only looks around. */
    private static final int REMEMBERED = 100;
    private static final Map<UUID, Map<BlockPos, Known>> KNOWN = new HashMap<>();
    /** Everything other mods want to say to this player gets lost right now, because nothing was really placed. */
    @Nullable
    private static ServerPlayer muted;

    private Land() {}

    /** Operators in creative mode build whole towns, no land and no number stops them. */
    public static boolean isFree(ServerPlayer player) {
        return player.isCreative() && Stalls.isOperator(player);
    }

    /** Null if it is allowed. @param old the same stall as it stands now, if it is only turned */
    @Nullable
    public static StallTrouble refusal(ServerPlayer player, Spot spot, @Nullable StallEntity old) {
        return refusal(player, spot, old, pos -> Services.PLATFORM.mayBuild(player, pos));
    }

    /** The same for somebody who only holds a stall. Other mods talk every time they say no, nobody hears that here. */
    @Nullable
    public static StallTrouble quietRefusal(ServerPlayer player, Spot spot) {
        long now = player.serverLevel().getGameTime();
        Map<BlockPos, Known> known = KNOWN.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        known.values().removeIf(one -> one.until < now || one.until > now + REMEMBERED);
        return refusal(player, spot, null, pos -> known.computeIfAbsent(pos, asked -> new Known(quietly(player, asked), now + REMEMBERED)).allowed);
    }

    private static boolean quietly(ServerPlayer player, BlockPos pos) {
        muted = player;
        try {
            return Services.PLATFORM.mayBuild(player, pos);
        } finally {
            muted = null;
        }
    }

    public static boolean isMuted(ServerPlayer player) {
        return muted == player;
    }

    public static void forget(UUID player) {
        KNOWN.remove(player);
    }

    /** Is any part of it on a chunk of FTB Chunks that belongs to somebody else? */
    public static boolean isClaimedByOthers(ServerPlayer player, Spot spot) {
        return FtbChunks.isUsed() && chunks(spot).stream().anyMatch(chunk -> FtbChunks.claim(player.getUUID(), player.level().dimension(), chunk) == FtbChunks.Claim.OTHERS);
    }

    private static Set<ChunkPos> chunks(Spot spot) {
        Set<ChunkPos> chunks = new HashSet<>();
        for (int part = 0; part < StallSpace.WIDTH * StallSpace.DEPTH; part++) chunks.add(new ChunkPos(spot.main().offset(StallSpace.offset(spot.facing(), part))));
        return chunks;
    }

    @Nullable
    private static StallTrouble refusal(ServerPlayer player, Spot spot, @Nullable StallEntity old, Predicate<BlockPos> mayBuild) {
        if (isFree(player)) return null;
        ServerLevel level = player.serverLevel();
        Markets markets = Markets.of(level.getServer());
        Area area = MarketRules.areaOf(markets.areas(level.dimension()), spot);
        if (area != null) {
            String market = markets.nameOf(area);
            int most = Services.CONFIG.stallsPerMarket();
            boolean stays = old != null && market.equals(markets.at(level.dimension(), old.spot()));
            if (stays || most < 0 || markets.count(level.getServer(), market, player.getUUID(), old) < most) return null;
            return new StallTrouble(most == 0 ? Reason.MARKET_CLOSED : most == 1 ? Reason.MARKET_ONE : Reason.MARKET_MOST, spot.main(), Component.literal("" + most));
        }
        if (FtbChunks.isUsed()) {
            for (ChunkPos chunk : chunks(spot)) {
                Reason reason = switch (FtbChunks.claim(player.getUUID(), level.dimension(), chunk)) {
                    case OWN -> null;
                    case NOBODY -> Services.CONFIG.onlyOnOwnClaim() ? Reason.CLAIM_FIRST : null;
                    case PARTY -> Services.CONFIG.partyClaims() == ClaimRule.PARTY_OWNER ? Reason.PARTY_OWNER : Reason.PARTY_CHUNK;
                    case OTHERS -> Reason.CLAIMED;
                };
                if (reason != null) return new StallTrouble(reason, spot.main());
            }
        }
        // Every column: the game and other mods that protect land only look at the main part. Stops at the first no, so the other mod tells it only once.
        for (int part = 0; part < StallSpace.WIDTH * StallSpace.DEPTH; part++) if (!mayBuild.test(spot.main().offset(StallSpace.offset(spot.facing(), part)))) return new StallTrouble(Reason.FORBIDDEN, spot.main());
        return null;
    }
}
