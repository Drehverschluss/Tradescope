package com.drehverschluss.tradescope.market;

import com.drehverschluss.tradescope.network.market.MarketView;
import com.drehverschluss.tradescope.server.Land;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** An operator in creative mode clicks the corners of the areas. Server only, it checks who it is with every click. */
public final class Marking {
    /** @param corner the first of the two, null if the next click is the first one */
    private record State(String market, @Nullable ResourceKey<Level> dimension, @Nullable BlockPos corner) {}

    private static final Map<UUID, State> OPEN = new HashMap<>();

    private Marking() {}

    public static boolean isMarking(ServerPlayer player) {
        return OPEN.containsKey(player.getUUID());
    }

    @Nullable
    static String market(ServerPlayer player) {
        State state = OPEN.get(player.getUUID());
        return state == null ? null : state.market;
    }

    static Optional<MarketView.Marking> shown(ServerPlayer player) {
        State state = OPEN.get(player.getUUID());
        return state == null ? Optional.empty() : Optional.of(new MarketView.Marking(state.market, Optional.ofNullable(state.corner).filter(corner -> player.level().dimension().equals(state.dimension))));
    }

    static void start(ServerPlayer player, String market) {
        stop(player);
        Markets.of(player.server).create(market);
        OPEN.put(player.getUUID(), new State(market, null, null));
    }

    /** A marketplace nobody has marked anything for is gone again. */
    static void stop(ServerPlayer player) {
        State state = OPEN.remove(player.getUUID());
        if (state == null) return;
        Markets markets = Markets.of(player.server);
        if (markets.all().getOrDefault(state.market, List.of()).isEmpty() && OPEN.values().stream().noneMatch(other -> other.market.equals(state.market))) markets.remove(state.market);
    }

    static void removed(String market) {
        OPEN.values().removeIf(state -> state.market.equals(market));
    }

    static void clear() {
        OPEN.clear();
    }

    /** Whoever is no operator in creative mode any more stops. */
    static void look(MinecraftServer server) {
        for (UUID id : List.copyOf(OPEN.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || Land.isFree(player)) continue;
            stop(player);
            tell(player, "stopped");
        }
    }

    private static void tell(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(Component.translatable("tradescope.market." + key, args).withStyle(ChatFormatting.YELLOW));
    }

    /** A right click on any block while somebody marks. A stall counts as the ground it stands on. */
    public static void clicked(ServerPlayer player, BlockPos pos) {
        State state = OPEN.get(player.getUUID());
        if (state == null || !Land.isFree(player)) return;
        ResourceKey<Level> dimension = player.level().dimension();
        BlockState block = player.level().getBlockState(pos);
        StallEntity stall = block.is(Stalls.block) ? Stalls.find(player.level(), pos, block) : null;
        BlockPos ground = stall == null ? pos.immutable() : new BlockPos(pos.getX(), stall.getBlockPos().getY() - 1, pos.getZ());
        Markets markets = Markets.of(player.server);
        if (player.isSecondaryUseActive()) {
            Area there = markets.areas(dimension).stream().filter(area -> area.contains(ground)).findFirst().orElse(null);
            String market = markets.nameOf(there);
            if (there != null && !state.market.equals(market)) tell(player, "belongs_to", market);
            else if (there != null) {
                markets.remove(market, there);
                sound(player, false);
            } else if (state.corner != null) OPEN.put(player.getUUID(), new State(state.market, null, null));
            return;
        }
        if (state.corner == null || !dimension.equals(state.dimension)) {
            OPEN.put(player.getUUID(), new State(state.market, dimension, ground));
            sound(player, true);
            return;
        }
        Area area = Area.of(dimension, state.corner, ground);
        if (!area.isLargeEnough()) {
            tell(player, "too_small", Area.SMALLEST, Area.SMALLEST);
            return; // the first corner stays, so the second one can be tried again
        }
        Area other = markets.areas(dimension).stream().filter(area::overlaps).findFirst().orElse(null);
        OPEN.put(player.getUUID(), new State(state.market, null, null));
        if (other != null) {
            tell(player, "overlaps", markets.nameOf(other));
            return;
        }
        markets.add(state.market, area);
        sound(player, true);
        tell(player, area.isPlot() ? "added_plot" : "added", area.width(), area.depth());
    }

    private static void sound(ServerPlayer player, boolean added) {
        player.playNotifySound(added ? SoundEvents.NOTE_BLOCK_PLING.value() : SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.4F, 1);
    }
}
