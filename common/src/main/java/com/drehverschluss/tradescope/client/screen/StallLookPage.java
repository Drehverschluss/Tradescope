package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientLooks;
import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.stall.StallPictures;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.look.Look;
import com.drehverschluss.tradescope.network.stall.LookProgress;
import com.drehverschluss.tradescope.stall.StallData;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/** How the own stall looks: all looks as small stalls, the one that was clicked large beside them. Places from Tradescope-Marktstand-Mockup-Aussehen. */
final class StallLookPage extends StallPage {
    private static final int FIELD_X = 8, FIELD_Y = 28, FIELD_WIDTH = 188, CELLS_X = 11, CELLS_Y = 31, CELL_WIDTH = 44, CELL_HEIGHT = 64, COLUMNS = 4, ROWS = 2;
    private static final int SCROLLER_X = 189, SCROLLER_WIDTH = 6, SCROLLER_HEIGHT = 27;
    private static final int TIER_Y = 161, TIER_X = 108, TIER_STEP = 16, TIER_SIZE = 14, WORD_X = 13;
    private static final int LARGE_X = 200, LARGE_Y = 28, LARGE_WIDTH = 76, LARGE_HEIGHT = 86, NAME_Y = 117, HINT_Y = 128, LINE = 10, TAKE_Y = 146, BACK_Y = 164, BUTTON_HEIGHT = 16, RIGHT = 276;
    /** Degrees: the small ones all stand the same way, the large one turns around once in 24 seconds. */
    private static final float SMALL_TURN = -24;
    private static final long ROUND = 24_000;
    /** Of a look somebody does not have yet. */
    private static final float DARK = 0.3F;
    private static final String[] CHECK = {"......#", "......#", ".....##", "#...##.", "##.##..", ".###...", "..#...."};

    private final List<StyledButton> tiers = new ArrayList<>();
    private StyledButton take;
    /** The one on the right. Null: what the stall looks like now. */
    @Nullable
    private ResourceLocation chosen;
    /** When the large one began to turn. It starts from the front like the small ones, and another level lets it go on. */
    private long turning;
    /** When the large one began to move: anew with every other look and level, so its best part is soon to be seen. */
    private long moving;
    /** What the pictures show, 0 before the page was opened. */
    private int tier, scroll;
    @Nullable
    private StallPictures pictures;

    StallLookPage(StallScreen window) {
        super(window);
    }

    @Override
    String picture() {
        return "stall_look";
    }

    /** Opened with the button: it begins with what the stall looks like now. */
    void open() {
        tier = window.view.data().tier();
        chosen = null;
        moving = turning = Util.getMillis();
        scroll = Math.max(0, looks().indexOf(shown()) / COLUMNS - ROWS + 1);
    }

    void close() {
        if (pictures != null) pictures.close();
        pictures = null;
    }

    private static List<Look> looks() {
        return ClientLooks.shown();
    }

    /** What the stall in the world has. */
    private ResourceLocation used() {
        StallData data = window.view.data();
        return data.showsLook() ? data.look().get() : StallData.MARKET;
    }

    private Look shown() {
        ResourceLocation wanted = chosen == null ? used() : chosen;
        List<Look> looks = looks();
        return looks.stream().filter(look -> look.id().equals(wanted)).findFirst().orElse(looks.getFirst());
    }

    private static int extra() {
        return MerchantWindow.extraHeight();
    }

    private static int step() {
        return CELL_HEIGHT + (extra() > 0 ? 7 : 0);
    }

    private int rows() {
        return Mth.positiveCeilDiv(looks().size(), COLUMNS);
    }

    /** The look at this place of the window, null if there is none. */
    @Nullable
    private Look at(double x, double y) {
        for (int place = 0; place < COLUMNS * ROWS; place++) {
            int index = place + scroll * COLUMNS;
            if (index < looks().size() && ItemWindow.inside(x, y, cellX(place), cellY(place), CELL_WIDTH, CELL_HEIGHT)) return looks().get(index);
        }
        return null;
    }

    private static int cellX(int place) {
        return CELLS_X + place % COLUMNS * CELL_WIDTH;
    }

    private static int cellY(int place) {
        return CELLS_Y + (extra() > 0 ? 3 : 0) + place / COLUMNS * step();
    }

    @Override
    void init() {
        tiers.clear();
        if (tier == 0) open();
        for (int i = 1; i <= StallData.TIERS; i++) {
            int one = i;
            tiers.add(window.button(TIER_X + (i - 1) * TIER_STEP, TIER_Y + extra(), TIER_SIZE, TIER_SIZE, Component.literal("" + i), () -> {
                if (tier != one) moving = Util.getMillis();
                tier = one;
            }));
        }
        take = window.button(LARGE_X, TAKE_Y + extra(), LARGE_WIDTH, BUTTON_HEIGHT, text("look.window.take"), this::take);
        window.button(LARGE_X, BACK_Y + extra(), LARGE_WIDTH, BUTTON_HEIGHT, text("editor.back"), window::showSetup);
    }

    private void take() {
        ClientStall.chooseLook(window.getMenu(), shown().id());
        window.play(SoundEvents.VILLAGER_YES);
    }

    @Override
    void update() {
        scroll = Mth.clamp(scroll, 0, Math.max(0, rows() - ROWS));
        for (int i = 0; i < tiers.size(); i++) tiers.get(i).selected = tier == i + 1;
        boolean used = shown().id().equals(used());
        take.active = !used && ClientLooks.mayTake(shown().id()) && !window.isBusy();
        take.setMessage(text(used ? "look.window.taken" : "look.window.take"));
    }

    @Override
    void wheel(double x, double y, double notches) {
        if (ItemWindow.inside(x, y, FIELD_X, FIELD_Y, FIELD_WIDTH, ROWS * step())) scroll -= (int) Math.signum(notches); // update() keeps it in its limits
    }

    @Override
    void click(double x, double y, int button) {
        Look look = button == 0 ? at(x, y) : null;
        if (look == null) return;
        if (look != shown()) moving = turning = Util.getMillis();
        chosen = look.id();
        window.click();
    }

    // ---------------------------------------------------------------- drawing

    /** The own stall on another level and with another look. In the pictures every light burns. */
    private StallData like(Look look) {
        return window.view.data().shownAs(StallData.MARKET).withLook(Optional.of(look.id())).withTier(tier).withKeeper(StallData.Keeper.OWNER).withLight(StallData.Light.ON);
    }

    @Override
    void draw(GuiGraphics graphics, Style style, int headings, int x, int y) {
        Font font = Minecraft.getInstance().font;
        if (pictures == null) pictures = new StallPictures();
        window.label(graphics, style, text("look.window"), 8, 8, 120);
        List<Look> looks = looks();
        Component count = count(looks);
        graphics.drawString(font, count, RIGHT - font.width(count), 8, style.color(StyleColor.STOCK), style.textShadow());
        for (int place = 0; place < COLUMNS * ROWS; place++) if (place + scroll * COLUMNS < looks.size()) cell(graphics, style, font, looks.get(place + scroll * COLUMNS), cellX(place), cellY(place), x, y);
        if (rows() > ROWS) graphics.blitSprite(style.sprite(StyleSprite.SCROLLER), SCROLLER_X, CELLS_Y + (ROWS * step() - SCROLLER_HEIGHT) * scroll / (rows() - ROWS), SCROLLER_WIDTH, SCROLLER_HEIGHT);
        graphics.drawString(font, window.fit(text("look.window.as_tier"), WORD_X, TIER_Y + extra() + 3, TIER_X - WORD_X - 3), WORD_X, TIER_Y + extra() + 3, style.color(StyleColor.FIELD_MUTED));
        large(graphics, style, font);
    }

    private static Component count(List<Look> looks) {
        return text("look.window.count", looks.stream().filter(look -> ClientLooks.has(look.id())).count(), looks.size());
    }

    private void cell(GuiGraphics graphics, Style style, Font font, Look look, int left, int top, int x, int y) {
        boolean open = ClientLooks.mayTake(look.id());
        if (look == shown()) {
            graphics.fill(left, top, left + CELL_WIDTH, top + CELL_HEIGHT, style.color(StyleColor.FIELD_TEXT));
            graphics.fill(left + 1, top + 1, left + CELL_WIDTH - 1, top + CELL_HEIGHT - 1, 0xFF000000 | style.color(StyleColor.FIELD_CHOSEN));
        } else if (ItemWindow.inside(x, y, left, top, CELL_WIDTH, CELL_HEIGHT)) graphics.fill(left + 1, top + 1, left + CELL_WIDTH - 1, top + CELL_HEIGHT - 1, style.color(StyleColor.FIELD_ROW));
        pictures.draw(graphics, like(look), left + 3, top + 3, CELL_WIDTH - 6, 48, SMALL_TURN, open ? 1 : DARK, -1);
        String name = window.fit(look.name(), left + 1, top + 53, CELL_WIDTH - 2);
        graphics.drawString(font, name, left + (CELL_WIDTH - font.width(name) + 1) / 2, top + 53, style.color(open ? StyleColor.FIELD_TEXT : StyleColor.FIELD_MUTED));
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 250); // in front of the stall
        if (look.id().equals(used())) check(graphics, style, left + CELL_WIDTH - 10, top + 3);
        else if (!open) graphics.blitSprite(style.sprite(StyleSprite.ICON_LOCK), left + CELL_WIDTH - 10, top + 2, 8, 9);
        graphics.pose().popPose();
    }

    private static void check(GuiGraphics graphics, Style style, int left, int top) {
        for (int pass = 0; pass < 2; pass++) for (int row = 0; row < CHECK.length; row++) for (int column = 0; column < CHECK[row].length(); column++) {
            if (CHECK[row].charAt(column) != '#') continue;
            if (pass == 0) graphics.fill(left + column - 1, top + row - 1, left + column + 2, top + row + 2, 0xFF101010); // a dark edge, so it is seen on every roof
            else graphics.fill(left + column, top + row, left + column + 1, top + row + 1, style.color(StyleColor.FIELD_GAIN));
        }
    }

    private void large(GuiGraphics graphics, Style style, Font font) {
        Look look = shown();
        // Always bright: whoever cannot have it yet shall want it
        pictures.draw(graphics, like(look), LARGE_X + 3, LARGE_Y + 3, LARGE_WIDTH - 6, LARGE_HEIGHT - 6, SMALL_TURN + (Util.getMillis() - turning) % ROUND * 360F / ROUND, 1, (Util.getMillis() - moving) / 1000.0);
        if (!ClientLooks.mayTake(look.id())) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 250); // in front of the stall
            graphics.blitSprite(style.sprite(StyleSprite.ICON_LOCK), LARGE_X + LARGE_WIDTH - 12, LARGE_Y + 4, 8, 9);
            graphics.pose().popPose();
        }
        int middle = LARGE_X + LARGE_WIDTH / 2;
        Component done = progress(look);
        if (done != null) { // on a dark ground in the lower edge of the picture: there it is seen in every style, whatever stands behind it
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 250);
            int width = font.width(done), top = LARGE_Y + LARGE_HEIGHT - 14;
            graphics.fill(middle - width / 2 - 3, top, middle - width / 2 + width + 2, top + 11, 0xC0101010);
            graphics.drawString(font, done, middle - width / 2, top + 2, 0xFFFFFFFF, false);
            graphics.pose().popPose();
        }
        String name = window.fit(look.name(), LARGE_X, NAME_Y, LARGE_WIDTH);
        graphics.drawString(font, name, middle - font.width(name) / 2, NAME_Y, style.color(StyleColor.TEXT), style.textShadow());
        boolean has = ClientLooks.has(look.id());
        List<FormattedCharSequence> lines = lines(font, look);
        int most = mostLines();
        for (int i = 0; i < Math.min(most, lines.size()); i++) {
            FormattedCharSequence line = i == most - 1 && lines.size() > most ? FormattedCharSequence.composite(lines.get(i), FormattedCharSequence.forward("...", net.minecraft.network.chat.Style.EMPTY)) : lines.get(i);
            graphics.drawString(font, line, middle - font.width(line) / 2, HINT_Y + i * LINE, style.color(has ? StyleColor.STOCK : StyleColor.PRICE_WORSE), style.textShadow());
        }
    }

    /** "62 / 85": without it nobody knows how far it still is. */
    @Nullable
    private static Component progress(Look look) {
        LookProgress.One one = ClientLooks.progress(look.id());
        return one == null ? null : text("look.window.progress", one.done(), one.all());
    }

    private static List<FormattedCharSequence> lines(Font font, Look look) {
        return font.split(ClientLooks.has(look.id()) ? look.done() : look.hint(), LARGE_WIDTH);
    }

    private static int mostLines() {
        return (TAKE_Y + extra() - HINT_Y + 1) / LINE;
    }

    @Nullable
    @Override
    List<Component> hint(int x, int y) {
        if (ItemWindow.inside(x, y, LARGE_X, TAKE_Y + extra(), LARGE_WIDTH, BUTTON_HEIGHT)) return takeHint();
        if (ItemWindow.inside(x, y, WORD_X, TIER_Y + extra(), TIER_X + TIER_STEP * StallData.TIERS - WORD_X, TIER_SIZE)) return List.of(text("look.window.hint.tier"));
        Look look = shown();
        if (ItemWindow.inside(x, y, LARGE_X, HINT_Y, LARGE_WIDTH, mostLines() * LINE) && lines(Minecraft.getInstance().font, look).size() > mostLines()) return List.of(ClientLooks.has(look.id()) ? look.done() : bad(look.hint()));
        look = at(x, y);
        if (look == null) return null;
        Component done = progress(look);
        return done == null ? List.of(look.name(), ClientLooks.has(look.id()) ? muted(look.done()) : bad(look.hint())) : List.of(look.name(), bad(look.hint()), muted(done));
    }

    private List<Component> takeHint() {
        ResourceLocation look = shown().id();
        if (look.equals(used())) return List.of(text("look.window.hint.taken"));
        if (!ClientLooks.mayTake(look)) return List.of(bad(shown().hint()));
        return ClientLooks.has(look) ? List.of(text("look.window.hint.take")) : List.of(text("look.window.hint.take"), muted(text("look.window.hint.operator")));
    }
}
