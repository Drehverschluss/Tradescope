package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/**
 * /tradescope shops release all: before somebody takes Tradescope out of a world, every merchant goes out of its stall, also where nobody is. One stall after the other, each of
 * them on the way of the button "Dismiss" ({@link StallStaff#release}), so wherever the server dies nobody is gone or there twice. What lies in stalls stays there, it belongs to
 * their owners: at the end stands where. Server thread only.
 */
public final class StallRelease {
    static final String COMMAND = "/tradescope shops release all confirm";
    /** Never saved: after a crash no chunk stays loaded for good. */
    private static final TicketType<ChunkPos> TICKET = TicketType.create(Constants.MOD_ID + "_release", Comparator.comparingLong(ChunkPos::toLong));
    /** Entities are there up to this many chunks around a stall. */
    private static final int DISTANCE = 2;
    /** Stalls whose chunks are being loaded at the same time, ticks to wait for them, and for a stall in a chunk that is there: some mods bring blocks with data a little later. */
    private static final int AT_ONCE = 8, LOADING = 1200, APPEARING = 40;
    /** So often the chunks are asked for again: mods against loaded chunks without players (Limited Chunks) take away every ticket they do not know. */
    private static final int RENEW = 10;
    /** Places in the chat, all of them are in the log. */
    private static final int SHOWN = 10;

    /** @param why the last part of a translation key */
    private record Left(GlobalPos place, String why, Component who) {}

    private static final class Open {
        private final GlobalPos place;
        private int waited, there;

        private Open(GlobalPos place) {
            this.place = place;
        }

        private ChunkPos chunk() {
            return new ChunkPos(place.pos());
        }
    }

    @Nullable
    private static StallRelease running;

    private final CommandSourceStack source;
    private final Deque<GlobalPos> waiting;
    private final List<Open> open = new ArrayList<>();
    private final List<Left> left = new ArrayList<>(), full = new ArrayList<>();
    private int freed;

    private StallRelease(CommandSourceStack source, Set<GlobalPos> places) {
        this.source = source;
        waiting = new ArrayDeque<>(places);
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("tradescope.shop.release." + key, args);
    }

    // ---------------------------------------------------------------- the command

    /** Only says what would happen. Returns how many merchants there are. */
    static int count(CommandSourceStack source) {
        StallList list = StallList.of(source.getServer());
        int merchants = list.staffed(source.getServer()).size(), selling = list.selling().size();
        source.sendSuccess(() -> text(merchants == 0 ? "count.none" : merchants == 1 ? "count.one" : "count", merchants).append(" ").append(text("count.selling", selling)), false);
        if (merchants > 0) source.sendSuccess(() -> text("count.gambler", Services.CONFIG.gamblerStayTicks() / 1200).withStyle(ChatFormatting.YELLOW), false);
        if (merchants + selling > 0) source.sendSuccess(() -> text("count.how", Component.literal(COMMAND)
            .withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, COMMAND)))), false);
        return merchants;
    }

    /** Returns how many merchants will go out, the rest happens over the next ticks. */
    static int start(CommandSourceStack source) {
        if (running != null) {
            source.sendFailure(text("running"));
            return 0;
        }
        StallList list = StallList.of(source.getServer());
        Set<GlobalPos> places = new LinkedHashSet<>(list.staffed(source.getServer()));
        int merchants = places.size();
        places.addAll(list.selling());
        source.sendSuccess(() -> text("start", merchants), true);
        running = new StallRelease(source, places);
        return merchants;
    }

    public static boolean isRunning() {
        return running != null;
    }

    public static void stopped() {
        running = null;
    }

    /** At the end of every tick. */
    public static void tick() {
        if (running == null || !running.work()) return;
        StallRelease done = running;
        running = null;
        done.report();
    }

    // ---------------------------------------------------------------- one stall after the other

    /** True as soon as nothing is left to do. */
    private boolean work() {
        MinecraftServer server = source.getServer();
        while (open.size() < AT_ONCE && !waiting.isEmpty()) {
            Open next = new Open(waiting.poll());
            ServerLevel level = server.getLevel(next.place.dimension());
            if (level == null) {
                left.add(new Left(next.place, "unreachable", Component.empty()));
                continue;
            }
            hold(level, next.chunk());
            open.add(next);
        }
        for (Iterator<Open> all = open.iterator(); all.hasNext(); ) {
            Open one = all.next();
            ServerLevel level = server.getLevel(one.place.dimension());
            boolean done;
            try {
                done = level == null || visit(level, one);
            } catch (RuntimeException | LinkageError e) { // another mod: the others still get out
                Constants.LOG.error("The shop at {} cannot be emptied", shown(one.place), e);
                left.add(new Left(one.place, "failed", Component.empty()));
                done = true;
            }
            if (!done) continue;
            all.remove();
            // Two stalls can stand in the same chunk, and tickets for the same one are only counted once.
            if (level != null && open.stream().noneMatch(other -> other.place.dimension().equals(one.place.dimension()) && other.chunk().equals(one.chunk()))) level.getChunkSource().removeRegionTicket(TICKET, one.chunk(), DISTANCE, one.chunk());
        }
        return open.isEmpty() && waiting.isEmpty();
    }

    /** Asks for the chunks around a stall. Asking again for the same ones changes nothing. */
    private static void hold(ServerLevel level, ChunkPos chunk) {
        level.getChunkSource().addRegionTicket(TICKET, chunk, DISTANCE, chunk);
    }

    /** False as long as something is not there yet. */
    private boolean visit(ServerLevel level, Open one) {
        one.waited++;
        ChunkPos chunk = one.chunk();
        boolean there = true;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) there &= level.getChunkSource().getChunkNow(chunk.x + x, chunk.z + z) != null && level.areEntitiesLoaded(ChunkPos.asLong(chunk.x + x, chunk.z + z));
        if (!there) {
            if (one.waited % RENEW == 0) hold(level, chunk);
            if (one.waited < LOADING) return false;
            left.add(new Left(one.place, "unreachable", Component.empty()));
            return true;
        }
        one.there++;
        if (!(level.getBlockEntity(one.place.pos()) instanceof StallEntity stall) || stall.isStale()) {
            if (one.there < APPEARING) return false;
            StallList.of(level.getServer()).gone(one.place);
            return true;
        }
        StallWorker worker = stall.worker();
        if (worker != null && worker.works() && stall.isPausing()) return false; // somebody has just come in
        if (worker != null) {
            StallStaff.sendCustomerAway(stall);
            if (worker.missing() != null) left.add(new Left(one.place, "missing", Component.literal(worker.missing().getNamespace())));
            else if (!worker.works()) left.add(new Left(one.place, "broken", Component.empty()));
            else if (StallStaff.release(stall)) freed++;
            else left.add(new Left(one.place, "no_place", Component.empty()));
        }
        if (!stall.isEmpty()) full.add(new Left(one.place, "", stall.look().data().ownerName()));
        return true;
    }

    // ---------------------------------------------------------------- how it went

    private static String shown(GlobalPos place) {
        return place.pos().toShortString() + " (" + place.dimension().location() + ")";
    }

    private void report() {
        say(text(freed == 1 ? "done.one" : "done", freed).withStyle(ChatFormatting.GREEN), "Traders that have left their shops: " + freed);
        list("left", "still at their shops", left, one -> Component.literal(shown(one.place) + ": ").append(text("left." + one.why, one.who)));
        list("full", full.size() == 1 ? "shop that is not empty" : "shops that are not empty", full, one -> Component.literal(shown(one.place) + ": ").append(one.who));
        int kept = KeptStalls.waiting(source.getServer());
        if (kept > 0) say(text("kept", kept).withStyle(ChatFormatting.YELLOW), "Players who have not collected their cleared shops: " + kept);
        if (left.isEmpty() && full.isEmpty() && kept == 0) say(text("clean"), "Nothing is left in any shop");
    }

    private void list(String key, String log, List<Left> places, java.util.function.Function<Left, Component> line) {
        if (places.isEmpty()) return;
        say(text(key, places.size()).withStyle(ChatFormatting.YELLOW), places.size() + " " + log);
        for (int i = 0; i < places.size(); i++) {
            Component text = line.apply(places.get(i));
            Constants.LOG.info("- {}", text.getString());
            if (i < SHOWN) source.sendSystemMessage(Component.literal("- ").append(text).withStyle(ChatFormatting.GRAY));
        }
        if (places.size() > SHOWN) source.sendSystemMessage(text("more", places.size() - SHOWN).withStyle(ChatFormatting.GRAY));
    }

    private void say(Component text, String log) {
        Constants.LOG.info("{}", log);
        source.sendSuccess(() -> text, false);
    }
}
