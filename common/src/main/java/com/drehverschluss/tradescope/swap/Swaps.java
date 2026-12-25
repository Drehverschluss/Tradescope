package com.drehverschluss.tradescope.swap;

import com.drehverschluss.tradescope.network.swap.SwapChoice;
import com.drehverschluss.tradescope.network.swap.SwapConfirm;
import com.drehverschluss.tradescope.network.swap.SwapLeave;
import com.drehverschluss.tradescope.network.swap.SwapOffer;
import com.drehverschluss.tradescope.network.swap.SwapPoint;
import com.drehverschluss.tradescope.network.swap.SwapSay;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.ChatNotes;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Who has asked whom, and all trades between players that are going on. Server thread only. */
public final class Swaps {
    /** In ticks: how long a request is valid, and how long the two may be too far apart or out of sight before that. */
    public static final int VALID = 30 * 20, APART = 3 * 20;
    /** In ticks, between any two requests of a player. */
    public static final int SHORT_PAUSE = 2 * 20;
    /** The hidden command behind the two words in the chat. */
    public static final String ACCEPT = "accept", DECLINE = "decline";

    /** Somebody has asked somebody else. The number is random and belongs to this request alone, an answer has to name it. */
    private static final class Request {
        private final long number;
        private final ServerPlayer from, to;
        private final long until = now + VALID;
        private int apart;

        private Request(long number, ServerPlayer from, ServerPlayer to) {
            this.number = number;
            this.from = from;
            this.to = to;
        }
    }

    private record Pair(UUID from, UUID to) {}

    private static final SecureRandom NUMBERS = new SecureRandom();
    /** By the player who asks: only one request at a time. */
    private static final Map<UUID, Request> REQUESTS = new HashMap<>();
    /** Until when somebody cannot ask the one who has declined. Leaving the game changes nothing about it. */
    private static final Map<Pair, Long> DECLINED = new HashMap<>();
    private static final Map<UUID, Long> LAST = new HashMap<>();
    /** Players who have been asked since they joined. Nobody else gets to know the command for the answer. */
    private static final Set<UUID> ASKED = new HashSet<>();
    private static final Map<UUID, SwapSettings> SETTINGS = new HashMap<>();
    private static final Map<UUID, Swap> RUNNING = new HashMap<>();
    private static long now;
    private static int lastId;

    private Swaps() {}

    /** Ticks since the start. */
    static long now() {
        return now;
    }

    /** Also readable for players without Tradescope. */
    private static MutableComponent text(String key, String english, Object... args) {
        return Component.translatableWithFallback("tradescope.swap." + key, english, args);
    }

    private static MutableComponent yellow(String key, String english, Object... args) {
        return text(key, english, args).withStyle(ChatFormatting.YELLOW);
    }

    // ---------------------------------------------------------------- near and in sight

    static boolean areClose(ServerPlayer a, ServerPlayer b) {
        return a.level() == b.level() && a.position().closerThan(b.position(), Services.CONFIG.swapDistance());
    }

    /** Is there no wall between the two? Where they look does not matter, and glass is no wall. */
    static boolean seeEachOther(ServerPlayer a, ServerPlayer b) {
        return isFree(a, a.getEyePosition(), b.getEyePosition()) || isFree(a, a.getEyePosition(), b.getBoundingBox().getCenter()) || isFree(b, b.getEyePosition(), a.getBoundingBox().getCenter());
    }

    private static boolean isFree(ServerPlayer who, Vec3 from, Vec3 to) {
        return who.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, who)).getType() == HitResult.Type.MISS;
    }

    // ---------------------------------------------------------------- asking

    /**
     * Is this click meant as a request? Sneaking, with the main hand, on another player. What is used in a fight (a shield, a bow) keeps
     * its click. Client and server have to agree on this.
     */
    public static boolean isRequest(Player player, Entity target, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && target instanceof Player && target != player && player.isSecondaryUseActive() && !player.isSpectator() && !isForFighting(player.getMainHandItem());
    }

    private static boolean isForFighting(ItemStack stack) {
        return switch (stack.getUseAnimation()) {
            case BLOCK, BOW, CROSSBOW, SPEAR -> true;
            default -> false;
        };
    }

    /** Why something does not work. What it is about never changes while a number in the text counts down. */
    private record Refusal(String about, Component text) {
        private static Refusal of(String key, String english, Object... args) {
            return new Refusal(key, yellow("refused." + key, english, args));
        }
    }

    @Nullable
    private static Request open(ServerPlayer from, ServerPlayer to) {
        Request request = REQUESTS.get(from.getUUID());
        return request != null && request.from == from && request.to == to ? request : null;
    }

    /** Why these two cannot trade at this very moment, from the point of view of the first one; null if they can. */
    @Nullable
    private static Refusal refusal(ServerPlayer player, ServerPlayer other) {
        if (!Services.CONFIG.swapsEnabled()) return Refusal.of("disabled", "Trading between players is turned off here.");
        if (player == other) return Refusal.of("self", "You cannot trade with yourself.");
        if (!Services.NETWORK.playerHasTradescope(player)) return Refusal.of("no_mod_you", "You need the mod Tradescope for that.");
        if (!Services.NETWORK.playerHasTradescope(other)) return Refusal.of("no_mod", "%s does not have the mod Tradescope.", other.getName());
        if (!player.isAlive() || player.isSpectator()) return Refusal.of("unable_you", "You cannot trade right now.");
        if (!other.isAlive() || other.isSpectator() || other.hasDisconnected()) return Refusal.of("unable", "%s cannot trade right now.", other.getName());
        if (!areClose(player, other)) return Refusal.of("too_far", "%s is too far away.", other.getName());
        if (!seeEachOther(player, other)) return Refusal.of("no_sight", "There is something between you and %s.", other.getName());
        if (RUNNING.containsKey(player.getUUID())) return Refusal.of("trading_you", "You are trading already.");
        if (RUNNING.containsKey(other.getUUID())) return Refusal.of("trading", "%s is trading with somebody else.", other.getName());
        return null;
    }

    /** Sneaking and a right click: the only way to ask. It also says yes if the other one has asked before. */
    public static void clicked(ServerPlayer player, ServerPlayer target) {
        if (!Services.CONFIG.swapsEnabled() || !Services.NETWORK.playerHasTradescope(player)) return; // without the mod the click meant something else
        Request theirs = open(target, player);
        Refusal refusal = theirs != null ? accept(theirs) : ask(player, target);
        if (refusal != null) ChatNotes.tell(player, refusal.about() + " " + target.getUUID(), refusal.text());
    }

    @Nullable
    private static Refusal ask(ServerPlayer from, ServerPlayer to) {
        Refusal refusal = refusal(from, to);
        if (refusal != null) return refusal;
        if (!settings(to).requests()) return Refusal.of("off", "%s does not want any trade requests.", to.getName());
        if (open(from, to) != null) return Refusal.of("asked", "You have asked %s already.", to.getName());
        long wait = DECLINED.getOrDefault(new Pair(from.getUUID(), to.getUUID()), 0L) - now;
        if (wait > 0) return Refusal.of("declined", "You can ask %s again in %s seconds.", to.getName(), Math.ceilDiv(wait, 20L));
        if (LAST.containsKey(from.getUUID()) && now - LAST.get(from.getUUID()) < SHORT_PAUSE) return Refusal.of("short", "Wait a moment before you ask again.");
        Request request = new Request(NUMBERS.nextLong() >>> 1, from, to);
        REQUESTS.put(from.getUUID(), request);
        LAST.put(from.getUUID(), now);
        ASKED.add(to.getUUID());
        from.sendSystemMessage(yellow("asked", "Request sent to %s.", to.getName()));
        to.sendSystemMessage(yellow("request", "%s would like to trade with you.", from.getName()));
        to.sendSystemMessage(whoSees(to, from));
        to.sendSystemMessage(Component.empty().append(button(ACCEPT, "[Accept]", request, ChatFormatting.GREEN)).append(" ").append(button(DECLINE, "[Decline]", request, ChatFormatting.RED)));
        to.sendSystemMessage(text("request.or", "Or: sneak + right-click %s", from.getName()).withStyle(ChatFormatting.GRAY));
        to.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.4F, 1.2F);
        return null;
    }

    /** Before anyone says yes, it is clear whose inventory will be seen. */
    private static Component whoSees(ServerPlayer reader, ServerPlayer other) {
        boolean own = settings(reader).showInventory(), theirs = settings(other).showInventory();
        MutableComponent text = own && theirs ? text("sees.both", "You will both see each other's inventory.")
            : own ? text("sees.yours", "%s will see your inventory, but does not show theirs.", other.getName())
            : theirs ? text("sees.theirs", "You will see the inventory of %s. Yours stays hidden.", other.getName())
            : text("sees.none", "Neither of you shows the inventory.");
        return text.withStyle(ChatFormatting.GRAY);
    }

    private static MutableComponent button(String key, String english, Request request, ChatFormatting color) {
        return text("request." + key, english).withStyle(style -> style.withColor(color).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tradescope " + key + " " + request.number)));
    }

    // ---------------------------------------------------------------- answering

    /** May this player use the command for the answer? As long as nobody has asked, the client does not even know it. */
    public static boolean wasAsked(@Nullable ServerPlayer player) {
        return player != null && ASKED.contains(player.getUUID());
    }

    /** A click on one of the two words in the chat. Only the player who was asked can answer, and only this one request. */
    public static boolean answer(ServerPlayer player, long number, boolean yes) {
        Request request = REQUESTS.values().stream().filter(one -> one.number == number && one.to == player).findFirst().orElse(null);
        Refusal refusal = request == null ? Refusal.of("expired", "This request has expired.") : yes ? accept(request) : null;
        if (refusal != null) {
            ChatNotes.tell(player, refusal.about(), refusal.text());
            return false;
        }
        if (yes) return true;
        REQUESTS.remove(request.from.getUUID());
        DECLINED.put(new Pair(request.from.getUUID(), player.getUUID()), now + Services.CONFIG.declinePauseTicks());
        player.sendSystemMessage(yellow("declined_you", "You have declined."));
        request.from.sendSystemMessage(yellow("declined", "%s has declined.", player.getName()));
        return true;
    }

    /** Everything has to be right at this very moment. If it is not, the request stays open. */
    @Nullable
    private static Refusal accept(Request request) {
        ServerPlayer player = request.to, from = request.from;
        Refusal refusal = refusal(player, from);
        if (refusal != null) return refusal;
        if (player.containerMenu != player.inventoryMenu) return Refusal.of("busy_you", "Close the other window first.");
        if (from.containerMenu != from.inventoryMenu) return Refusal.of("busy", "%s is busy with something else. Try again in a moment.", from.getName());
        REQUESTS.remove(from.getUUID());
        REQUESTS.remove(player.getUUID());
        from.sendSystemMessage(yellow("accepted", "%s has accepted.", player.getName()));
        // Closes the own inventory if it is open, and puts back what is at the mouse pointer or in the crafting slots.
        from.closeContainer();
        player.closeContainer();
        Swap swap = new Swap(++lastId, from, player);
        RUNNING.put(from.getUUID(), swap);
        RUNNING.put(player.getUUID(), swap);
        swap.open();
        return null;
    }

    /** Is the request still good? It ends at once if one of the two is gone, and after a moment if they are apart. */
    private static void look(Request request) {
        ServerPlayer from = request.from, to = request.to;
        for (ServerPlayer player : new ServerPlayer[] {from, to}) {
            boolean gone = player.hasDisconnected() || player.isRemoved();
            if (!gone && player.isAlive() && !player.isSpectator()) continue;
            cancel(request, player.isAlive() ? yellow("cancelled.gone", "%s is gone, trade cancelled.", player.getName()) : yellow("cancelled.died", "%s has died, trade cancelled.", player.getName()));
            return;
        }
        boolean close = areClose(from, to), sight = close && seeEachOther(from, to);
        request.apart = close && sight ? 0 : request.apart + 1;
        if (from.level() != to.level() || !close && request.apart > APART) cancel(request, yellow("cancelled.far", "Too far away, trade cancelled."));
        else if (request.apart > APART) cancel(request, yellow("cancelled.sight", "Out of sight, trade cancelled."));
        else if (request.until <= now) {
            REQUESTS.remove(from.getUUID());
            from.sendSystemMessage(yellow("no_answer", "%s has not answered.", to.getName()));
        }
    }

    private static void cancel(Request request, Component why) {
        REQUESTS.remove(request.from.getUUID());
        for (ServerPlayer player : new ServerPlayer[] {request.from, request.to}) if (!player.hasDisconnected()) player.sendSystemMessage(why);
    }

    // ---------------------------------------------------------------- requests of the clients

    private static void with(ServerPlayer player, int id, BiConsumer<Swap, SwapSide> action) {
        Swap swap = RUNNING.get(player.getUUID());
        SwapSide side = swap == null || swap.id != id ? null : swap.side(player);
        if (side != null) action.accept(swap, side);
    }

    public static void onOffer(ServerPlayer player, SwapOffer packet) {
        with(player, packet.swap(), (swap, side) -> swap.offer(side, packet.number(), packet.items()));
    }

    public static void onConfirm(ServerPlayer player, SwapConfirm packet) {
        with(player, packet.swap(), (swap, side) -> swap.confirm(side, packet.state(), packet.ready()));
    }

    public static void onSay(ServerPlayer player, SwapSay packet) {
        with(player, packet.swap(), (swap, side) -> swap.say(side, packet.text()));
    }

    public static void onPoint(ServerPlayer player, SwapPoint packet) {
        with(player, packet.swap(), (swap, side) -> swap.point(side, packet.slot()));
    }

    public static void onLeave(ServerPlayer player, SwapLeave packet) {
        with(player, packet.swap(), (swap, side) -> swap.end(side, SwapEnd.LEFT));
    }

    public static void onSettings(ServerPlayer player, SwapChoice packet) {
        boolean shown = settings(player).showInventory();
        SETTINGS.put(player.getUUID(), new SwapSettings(packet.requests(), packet.showInventory()));
        Swap swap = RUNNING.get(player.getUUID());
        if (swap != null && shown != packet.showInventory() && swap.side(player) != null) swap.settingsChanged(swap.side(player));
    }

    static SwapSettings settings(ServerPlayer player) {
        return SETTINGS.getOrDefault(player.getUUID(), SwapSettings.UNKNOWN);
    }

    // ---------------------------------------------------------------- what happens around it

    private static void end(ServerPlayer player, SwapEnd reason) {
        Swap swap = RUNNING.get(player.getUUID());
        if (swap != null && swap.side(player) != null) swap.end(swap.side(player), reason);
    }

    static void forget(Swap swap) {
        RUNNING.values().removeIf(running -> running == swap);
    }

    /** Another window was opened for the player, for example a chest or a backpack. */
    public static void menuOpened(ServerPlayer player) {
        end(player, SwapEnd.OTHER_WINDOW);
    }

    /** Nobody should be beaten up while looking at a window. */
    public static void hurt(ServerPlayer player) {
        if (player.isDeadOrDying()) end(player, SwapEnd.DIED);
        else if (Services.CONFIG.damageEndsSwaps()) end(player, SwapEnd.HURT);
    }

    public static void left(ServerPlayer player) {
        end(player, SwapEnd.GONE);
        for (Request request : List.copyOf(REQUESTS.values())) {
            if (request.from != player && request.to != player) continue;
            REQUESTS.remove(request.from.getUUID());
            (request.from == player ? request.to : request.from).sendSystemMessage(yellow("cancelled.gone", "%s is gone, trade cancelled.", player.getName()));
        }
        ASKED.remove(player.getUUID());
        SETTINGS.remove(player.getUUID());
    }

    /** Is the window for trading with another player open? */
    public static boolean isTrading(ServerPlayer player) {
        return RUNNING.containsKey(player.getUUID());
    }

    public static void tick() {
        now++;
        List.copyOf(REQUESTS.values()).forEach(Swaps::look);
        if (now % 1200 == 0) {
            DECLINED.values().removeIf(until -> until <= now);
            LAST.values().removeIf(last -> now - last >= SHORT_PAUSE);
        }
        for (Swap swap : new ArrayList<>(new HashSet<>(RUNNING.values()))) swap.tick();
    }

    public static void clear() {
        for (Map<?, ?> map : List.of(REQUESTS, DECLINED, LAST, SETTINGS, RUNNING)) map.clear();
        ASKED.clear();
    }
}
