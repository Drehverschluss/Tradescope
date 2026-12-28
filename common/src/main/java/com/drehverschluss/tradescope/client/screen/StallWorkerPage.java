package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.stall.VillagerFigures;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.platform.Services;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.VillagerData;

/** A villager stands behind the counter. Trading with it has its own window, here it can go again. */
final class StallWorkerPage extends StallPage {
    static final int FIELD_X = 8, FIELD_WIDTH = 188, MIDDLE = FIELD_X + FIELD_WIDTH / 2, WIDE = FIELD_WIDTH - 16;
    private static final int FACE_X = 24, FACE_Y = 44, FACE_SIZE = 3, TEXT_X = 62, NAME_Y = 45, LEVEL_Y = 57, BAR_Y = 70, BAR_WIDTH = 102, BAR_HEIGHT = 5, LINE_Y = 87, TAKES_Y = 96, ALL_Y = 109;
    private static final int BUTTON_Y = 136, BUTTON_WIDTH = 110, BUTTON_HEIGHT = 20, BELOW_Y = 166, BACK_Y = 159, BACK_HEIGHT = 16;
    /** For operators: a merchant that was made here, and nobody has traded with. Its button stands where the text is otherwise. */
    private static final int ANOTHER_Y = 104;
    /** The reason why nobody is there, in the middle of the page. */
    private static final int AWAY_Y = 50;
    private StyledButton dismiss, another, back;

    StallWorkerPage(StallScreen window) {
        super(window);
    }

    @Override
    String picture() {
        return "shop_empty";
    }

    private StallView.Worker worker() {
        return window.view.worker().orElseThrow();
    }

    @Override
    void init() {
        window.stallButtons();
        dismiss = window.button(MIDDLE - BUTTON_WIDTH / 2, BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT, text("shop.window.dismiss"), () -> ClientStall.ask(window.getMenu(), Action.DISMISS, 0));
        another = window.button(MIDDLE - BUTTON_WIDTH / 2, ANOTHER_Y, BUTTON_WIDTH, BUTTON_HEIGHT, text("shop.window.another"), () -> ClientStall.ask(window.getMenu(), Action.ANOTHER, 0));
        back = window.button(StallScreen.SIDE_X, BACK_Y, StallScreen.SIDE_WIDTH, BACK_HEIGHT, text("editor.back"), () -> ClientStall.ask(window.getMenu(), Action.TRADE, 0));
    }

    @Override
    void update() {
        dismiss.active = worker().refusal().isEmpty() && !window.view.pausing();
        another.visible = isReplaceable();
        another.active = !window.view.pausing();
        back.visible = !worker().away();
    }

    private boolean isReplaceable() {
        return worker().replaceable() && window.mayHire();
    }

    /** Somebody who moves on, and no villager. */
    private boolean isOwn() {
        return worker().shown().own().isPresent();
    }

    /** What everybody has to know before he is let go. */
    private Component leaves() {
        int minutes = worker().stays();
        return (minutes == 1 ? text("shop.window.hint.gambler.dismiss.one") : text("shop.window.hint.gambler.dismiss", minutes)).append(" ").append(text("shop.window.hint.gambler.boat"));
    }

    /** Only a moment too early is no problem to write about. */
    private boolean hasProblem() {
        return worker().refusal().isPresent() && !window.view.pausing();
    }

    @Override
    void draw(GuiGraphics graphics, Style style, int headings, int x, int y) {
        Font font = Minecraft.getInstance().font;
        VillagerData villager = worker().shown().data();
        window.label(graphics, style, window.name("shop.window.title"), 8, 8, 170);
        window.label(graphics, style, text("shop.window.worker"), 9, headings, FIELD_WIDTH);
        window.stallLabels(graphics, style, headings);
        if (worker().away()) {
            middle(graphics, font, text("shop.window.away"), AWAY_Y, 1, WIDE, style.color(StyleColor.FIELD_TEXT));
            worker().refusal().ifPresent(why -> middle(graphics, font, why, AWAY_Y + 16, 5, WIDE, style.color(StyleColor.FIELD_PROBLEM)));
            return;
        }
        VillagerHead.draw(graphics, VillagerFigures.of(worker().shown()), window.left, window.top, FACE_X, FACE_Y, FACE_SIZE, 0);
        graphics.drawString(font, window.fit(worker().shown().title(), TEXT_X, NAME_Y, FIELD_X + FIELD_WIDTH - 6 - TEXT_X), TEXT_X, NAME_Y, style.color(StyleColor.FIELD_TEXT));
        graphics.drawString(font, level(villager), TEXT_X, LEVEL_Y, style.color(StyleColor.FIELD_MUTED));
        if (VillagerData.canLevelUp(villager.getLevel())) {
            int from = VillagerData.getMinXpPerLevel(villager.getLevel()), to = VillagerData.getMaxXpPerLevel(villager.getLevel());
            int filled = Mth.clamp(BAR_WIDTH * (worker().experience() - from) / (to - from), 0, BAR_WIDTH);
            graphics.blitSprite(style.sprite(StyleSprite.EXPERIENCE_BACKGROUND), TEXT_X, BAR_Y, BAR_WIDTH, BAR_HEIGHT);
            if (filled > 0) graphics.blitSprite(style.sprite(StyleSprite.EXPERIENCE), BAR_WIDTH, BAR_HEIGHT, 0, 0, TEXT_X, BAR_Y, filled, BAR_HEIGHT);
        }
        line(graphics, style, LINE_Y);
        if (!isReplaceable()) middle(graphics, font, text(isOwn() ? "shop.window.gambler.takes" : "shop.window.takes_along"), TAKES_Y, 1, WIDE, style.color(StyleColor.FIELD_TEXT));
        if (!isReplaceable()) middle(graphics, font, text(isOwn() ? "shop.window.gambler.takes_along" : "shop.window.takes_along.all"), ALL_Y, 2, 138, style.color(StyleColor.FIELD_MUTED));
        if (hasProblem()) middle(graphics, font, worker().refusal().get(), BELOW_Y - 5, 2, WIDE, style.color(StyleColor.FIELD_PROBLEM));
        else middle(graphics, font, text(isOwn() ? "shop.window.gambler.dismissed_where" : "shop.window.dismissed_where"), BELOW_Y, 2, WIDE, style.color(StyleColor.FIELD_MUTED));
    }

    /** Like the game names it, "Expert". */
    static Component level(VillagerData villager) {
        return Component.translatable("merchant.level." + Mth.clamp(villager.getLevel(), VillagerData.MIN_VILLAGER_LEVEL, VillagerData.MAX_VILLAGER_LEVEL));
    }

    static void line(GuiGraphics graphics, Style style, int y) {
        graphics.fill(FIELD_X + 6, y, FIELD_X + FIELD_WIDTH - 6, y + 1, style.color(StyleColor.LINE_LIGHT));
    }

    /** Whole words, one below the other, at most so many lines. */
    static void middle(GuiGraphics graphics, Font font, Component text, int y, int most, int width, int color) {
        List<FormattedCharSequence> lines = font.split(text, width);
        for (int i = 0; i < Math.min(most, lines.size()); i++) graphics.drawString(font, lines.get(i), MIDDLE - font.width(lines.get(i)) / 2, y + i * 11, color);
    }

    @Nullable
    @Override
    List<Component> hint(int x, int y) {
        if (ItemWindow.inside(x, y, MIDDLE - BUTTON_WIDTH / 2, BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT))
            return worker().refusal().filter(problem -> hasProblem()).map(problem -> List.of((Component) bad(problem))).orElseGet(() -> List.of(isOwn() ? leaves() : text("shop.window.hint.dismiss")));
        if (another.visible && ItemWindow.inside(x, y, MIDDLE - BUTTON_WIDTH / 2, ANOTHER_Y, BUTTON_WIDTH, BUTTON_HEIGHT)) return List.of(text("shop.window.hint.another"), muted(text("shop.window.creative_only")));
        if (worker().away()) return window.stallHint(x, y);
        VillagerData villager = worker().shown().data();
        if (VillagerData.canLevelUp(villager.getLevel()) && ItemWindow.inside(x, y, TEXT_X, BAR_Y - 1, BAR_WIDTH, BAR_HEIGHT + 2)) {
            int from = VillagerData.getMinXpPerLevel(villager.getLevel());
            return List.of(text("hint.experience", worker().experience() - from, VillagerData.getMaxXpPerLevel(villager.getLevel()) - from));
        }
        if (ItemWindow.inside(x, y, StallScreen.SIDE_X, BACK_Y, StallScreen.SIDE_WIDTH, BACK_HEIGHT)) return List.of(muted(text("shop.window.hint.back_to_trade")));
        return window.stallHint(x, y);
    }
}
