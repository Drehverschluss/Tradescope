package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.stall.StallText;
import com.drehverschluss.tradescope.stall.StallText.Line;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** What stands above a stall, for the world and for the preview: the own text of the owner, or whose stall it is. */
public final class StallSign {
    private StallSign() {}

    /** From top to bottom. Every own line is cut to the width of a sign: the server knows no fonts and lets more through. The usual text has no limit. */
    public static List<FormattedCharSequence> lines(StallText text, Component owner) {
        if (text.isEmpty()) return List.of(Component.translatable("tradescope.stall.name", owner).getVisualOrderText());
        return text.shown().stream().map(line -> Language.getInstance().getVisualOrder(Minecraft.getInstance().font.substrByWidth(line.component(), StallText.WIDTH))).toList();
    }

    /** Bold letters are wider. */
    public static boolean fits(Line line) {
        return line.text().length() <= StallText.MAX_LENGTH && Minecraft.getInstance().font.width(line.component()) <= StallText.WIDTH;
    }
}
