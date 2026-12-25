package com.drehverschluss.tradescope.market;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/** "Really?" in the chat, with a word to click. Only the latest question of each operator counts, and only for a minute. */
final class Questions {
    private static final int TICKS = 60 * 20;
    private static final SecureRandom NUMBERS = new SecureRandom();

    private record Question(long number, int until, Runnable action) {}

    private static final Map<UUID, Question> OPEN = new HashMap<>();

    private Questions() {}

    static void ask(ServerPlayer player, Component text, String button, Runnable action) {
        Question question = new Question(NUMBERS.nextLong(1, Long.MAX_VALUE), player.server.getTickCount() + TICKS, action);
        OPEN.put(player.getUUID(), question);
        player.sendSystemMessage(text.copy().append(" ").append(button(button, "/tradescope market confirm " + question.number)));
    }

    /** A word that runs a command. */
    static MutableComponent button(String key, String command) {
        return Component.translatable(key).withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable(key + ".hint"))));
    }

    static boolean answer(ServerPlayer player, long number) {
        Question question = OPEN.get(player.getUUID());
        if (question == null || question.number != number || question.until < player.server.getTickCount()) return false;
        OPEN.remove(player.getUUID());
        question.action.run();
        return true;
    }

    static void forget(UUID player) {
        OPEN.remove(player);
    }

    static void clear() {
        OPEN.clear();
    }
}
