package com.drehverschluss.tradescope.trader;

import java.util.Arrays;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * What is wrong with a trader file: English for the log and the chat, in the language of the player for the editor.
 *
 * @param key     below "tradescope.file."
 * @param english only with %s
 * @param args    texts, numbers or other messages
 */
record Message(String key, String english, Object... args) {
    private static final int MAX_LENGTH = 120;

    @Override
    public String toString() {
        return String.format(english, args);
    }

    MutableComponent component() {
        return Component.translatableWithFallback("tradescope.file." + key, english, Arrays.stream(args).map(arg -> {
            if (arg instanceof Message message) return message.component();
            String text = String.valueOf(arg);
            return text.length() <= MAX_LENGTH ? text : text.substring(0, MAX_LENGTH) + "...";
        }).toArray());
    }
}
