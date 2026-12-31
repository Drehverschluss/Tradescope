package com.drehverschluss.tradescope;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** A number with a sign for percent. English has no space between them, German has one, and the server can write to players of both: so the language file says it. */
public final class Percent {
    private Percent() {}

    public static MutableComponent of(Object number) {
        return Component.translatableWithFallback("tradescope.percent", "%s%%", number);
    }
}
