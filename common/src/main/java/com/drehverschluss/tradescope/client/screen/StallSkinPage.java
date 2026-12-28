package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientSkins;
import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.stall.StallGeometry;
import com.drehverschluss.tradescope.client.stall.StallPictures;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.skin.Skin;
import com.drehverschluss.tradescope.network.stall.SkinProgress;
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

/** How the own stall looks: all skins as small stalls, the one that was clicked large beside them. Places from Tradescope-Marktstand-Mockup-Aussehen. */
final class StallSkinPage extends StallPage {
    private static final int FIELD_X = 8, FIELD_Y = 28, FIELD_WIDTH = 188, CELLS_X = 11, CELLS_Y = 31, CELL_WIDTH = 44, CELL_HEIGHT = 64, COLUMNS = 4, ROWS = 2, NAME_LINE = 9;
    private static final int SCROLLER_X = 189, SCROLLER_WIDTH = 6, SCROLLER_HEIGHT = 27;
    private static final int TIER_Y = 161, TIER_X = 108, TIER_STEP = 16, TIER_SIZE = 14, WORD_X = 13;
    private static final int LARGE_X = 200, LARGE_Y = 28, LARGE_WIDTH = 76, LARGE_HEIGHT = 86, NAME_Y = 117, HINT_Y = 128, LINE = 10, TAKE_Y = 146, BACK_Y = 164, BUTTON_HEIGHT = 16, RIGHT = 276;
    /** Degrees: the small ones all stand the same way, the large one turns around once in 24 seconds. */
    private static final float SMALL_TURN = -24;
    private static final long ROUND = 24_000;
    /** Of a skin somebody does not have yet. */
    private static final float DARK = 0.3F;
    private static final String[] CHECK = {"......#", "......#", ".....##", "#...##.", "##.##..", ".###...", "..#...."};

    private final List<StyledButton> tiers = new ArrayList<>();
    private StyledButton take;
    /** The one on the right. Null: what the stall looks like now. */
    @Nullable
    private ResourceLocation chosen;
    /** When the large one began to turn. It starts from the front like the small ones, and another level lets it go on. */
    private long turning;
    /** When the large one began to move: anew with every other skin and level, so its best part is soon to be seen. */
    private long moving;
    /** What the pictures show, 0 before the page was opened. */
    private int tier, scroll;
    @Nullable
    private StallPictures pictures;

    StallSkinPage(StallScreen window) {
        super(window);
    }

    @Override
    String picture() {
        return "stall_skin";
    }

    /** Opened with the button: it begins with what the stall looks like now. */
    void open() {
        tier = window.view.data().tier();
        chosen = null;
        moving = turning = Util.getMillis();
        scroll = Math.max(0, skins().indexOf(shown()) / COLUMNS - ROWS + 1);
    }

    void close() {
        if (pictures != null) pictures.close();
        pictures = null;
    }

    private static List<Skin> skins() {
        return ClientSkins.shown();
    }

    /** What the stall in the world has. */
    private ResourceLocation used() {
        StallData data = window.view.data();
        return data.showsSkin() ? data.skin().get() : StallData.MARKET;
    }

    private Skin shown() {
        ResourceLocation wanted = chosen == null ? used() : chosen;
        List<Skin> skins = skins();
        return skins.stream().filter(skin -> skin.id().equals(wanted)).findFirst().orElse(skins.getFirst());
    }

    private static int extra() {
        return MerchantWindow.extraHeight();
    }

    /** Names in two lines take some of the picture above them, in all places alike. On a window with the hotbar there is room for most of it. */
    private static int longer(List<Skin> skins) {
        Font font = Minecraft.getInstance().font;
        return skins.stream().anyMatch(skin -> SkinNames.isLong(skin.name().getString(), CELL_WIDTH, font::width)) ? NAME_LINE : 0;
    }

    private static int cellHeight() {
        return CELL_HEIGHT + Math.min(longer(skins()), step() - CELL_HEIGHT);
    }

    private static int step() {
        return CELL_HEIGHT + (extra() > 0 ? 7 : 0);
    }

    private int rows() {
        return Mth.positiveCeilDiv(skins().size(), COLUMNS);
    }

    /** The skin at this place of the window, null if there is none. */
    @Nullable
    private Skin at(double x, double y) {
        for (int place = 0; place < COLUMNS * ROWS; place++) {
            int index = place + scroll * COLUMNS;
            if (index < skins().size() && ItemWindow.inside(x, y, cellX(place), cellY(place), CELL_WIDTH, cellHeight())) return skins().get(index);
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
        take = window.button(LARGE_X, TAKE_Y + extra(), LARGE_WIDTH, BUTTON_HEIGHT, text("skin.window.take"), this::take);
        window.button(LARGE_X, BACK_Y + extra(), LARGE_WIDTH, BUTTON_HEIGHT, text("editor.back"), window::showSetup);
    }

    private void take() {
        ClientStall.chooseSkin(window.getMenu(), shown().id());
        window.play(SoundEvents.VILLAGER_YES);
    }

    @Override
    void update() {
        scroll = Mth.clamp(scroll, 0, Math.max(0, rows() - ROWS));
        for (int i = 0; i < tiers.size(); i++) tiers.get(i).selected = tier == i + 1;
        boolean used = shown().id().equals(used());
        take.active = !used && ClientSkins.mayTake(shown().id()) && !window.isBusy();
        take.setMessage(text(used ? "skin.window.taken" : "skin.window.take"));
    }

    @Override
    void wheel(double x, double y, double notches) {
        if (ItemWindow.inside(x, y, FIELD_X, FIELD_Y, FIELD_WIDTH, ROWS * step())) scroll -= (int) Math.signum(notches); // update() keeps it in its limits
    }

    @Override
    void click(double x, double y, int button) {
        Skin skin = button == 0 ? at(x, y) : null;
        if (skin == null) return;
        if (skin != shown()) moving = turning = Util.getMillis();
        chosen = skin.id();
        window.click();
    }

    // ---------------------------------------------------------------- drawing

    /** The own stall on another level and with another skin. In the pictures every light burns. */
    private StallData like(Skin skin) {
        return window.view.data().shownAs(StallData.MARKET).withSkin(Optional.of(skin.id())).withTier(tier).withKeeper(StallData.Keeper.OWNER).withLight(StallData.Light.ON);
    }

    @Override
    void draw(GuiGraphics graphics, Style style, int headings, int x, int y) {
        Font font = Minecraft.getInstance().font;
        if (pictures == null) pictures = new StallPictures();
        window.label(graphics, style, text("skin.window"), 8, 8, 120);
        List<Skin> skins = skins();
        Component count = count(skins);
        graphics.drawString(font, count, RIGHT - font.width(count), 8, style.color(StyleColor.STOCK), style.textShadow());
        int height = cellHeight(), picture = 48 - (longer(skins) - (height - CELL_HEIGHT));
        for (int place = 0; place < COLUMNS * ROWS; place++) if (place + scroll * COLUMNS < skins.size()) cell(graphics, style, skins.get(place + scroll * COLUMNS), cellX(place), cellY(place), height, picture, x, y);
        for (int row = 0; row < ROWS; row++) names(graphics, style, font, skins, row, cellY(row * COLUMNS) + 5 + picture);
        if (rows() > ROWS) graphics.blitSprite(style.sprite(StyleSprite.SCROLLER), SCROLLER_X, CELLS_Y + (ROWS * step() - SCROLLER_HEIGHT) * scroll / (rows() - ROWS), SCROLLER_WIDTH, SCROLLER_HEIGHT);
        graphics.drawString(font, window.fit(text("skin.window.as_tier"), WORD_X, TIER_Y + extra() + 3, TIER_X - WORD_X - 3), WORD_X, TIER_Y + extra() + 3, style.color(StyleColor.FIELD_MUTED));
        large(graphics, style, font);
    }

    private static Component count(List<Skin> skins) {
        return text("skin.window.count", skins.stream().filter(skin -> ClientSkins.has(skin.id())).count(), skins.size());
    }

    private void cell(GuiGraphics graphics, Style style, Skin skin, int left, int top, int height, int picture, int x, int y) {
        boolean open = ClientSkins.mayTake(skin.id());
        if (skin == shown()) {
            graphics.fill(left, top, left + CELL_WIDTH, top + height, style.color(StyleColor.FIELD_TEXT));
            graphics.fill(left + 1, top + 1, left + CELL_WIDTH - 1, top + height - 1, 0xFF000000 | style.color(StyleColor.FIELD_CHOSEN));
        } else if (ItemWindow.inside(x, y, left, top, CELL_WIDTH, height)) graphics.fill(left + 1, top + 1, left + CELL_WIDTH - 1, top + height - 1, style.color(StyleColor.FIELD_ROW));
        pictures.draw(graphics, like(skin), left + 3, top + 3, CELL_WIDTH - 6, picture, SMALL_TURN, open ? 1 : DARK, -1);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 250); // in front of the stall
        if (skin.id().equals(used())) check(graphics, style, left + CELL_WIDTH - 10, top + 3);
        else if (!open) graphics.blitSprite(style.sprite(StyleSprite.ICON_LOCK), left + CELL_WIDTH - 10, top + 2, 8, 9);
        graphics.pose().popPose();
    }

    /** After all places of the row, so the ground of one never covers a letter of the name beside it. */
    private void names(GuiGraphics graphics, Style style, Font font, List<Skin> skins, int row, int top) {
        int first = (row + scroll) * COLUMNS;
        if (first >= skins.size()) return;
        List<Skin> shown = skins.subList(first, Math.min(first + COLUMNS, skins.size()));
        int right = rows() > ROWS ? SCROLLER_X - 1 : FIELD_X + FIELD_WIDTH - 2;
        List<SkinNames.Name> names = SkinNames.row(shown.stream().map(skin -> skin.name().getString()).toList(), CELLS_X, CELL_WIDTH, FIELD_X + 2, right, font::width);
        for (int i = 0; i < names.size(); i++) {
            List<SkinNames.Line> lines = names.get(i).lines();
            for (int line = 0; line < lines.size(); line++) graphics.drawString(font, lines.get(line).text(), lines.get(line).x(), top + line * NAME_LINE, style.color(ClientSkins.mayTake(shown.get(i).id()) ? StyleColor.FIELD_TEXT : StyleColor.FIELD_MUTED));
            if (names.get(i).cut()) window.shortened.add(new ItemWindow.Shortened(CELLS_X + i * CELL_WIDTH, top, CELL_WIDTH, shown.get(i).name()));
        }
    }

    private static void check(GuiGraphics graphics, Style style, int left, int top) {
        for (int pass = 0; pass < 2; pass++) for (int row = 0; row < CHECK.length; row++) for (int column = 0; column < CHECK[row].length(); column++) {
            if (CHECK[row].charAt(column) != '#') continue;
            if (pass == 0) graphics.fill(left + column - 1, top + row - 1, left + column + 2, top + row + 2, 0xFF101010); // a dark edge, so it is seen on every roof
            else graphics.fill(left + column, top + row, left + column + 1, top + row + 1, style.color(StyleColor.FIELD_GAIN));
        }
    }

    private void large(GuiGraphics graphics, Style style, Font font) {
        Skin skin = shown();
        // Always bright: whoever cannot have it yet shall want it
        pictures.draw(graphics, like(skin), LARGE_X + 3, LARGE_Y + 3, LARGE_WIDTH - 6, LARGE_HEIGHT - 6, SMALL_TURN + (Util.getMillis() - turning) % ROUND * 360F / ROUND, 1, (Util.getMillis() - moving) / 1000.0);
        if (!ClientSkins.mayTake(skin.id())) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 250); // in front of the stall
            graphics.blitSprite(style.sprite(StyleSprite.ICON_LOCK), LARGE_X + LARGE_WIDTH - 12, LARGE_Y + 4, 8, 9);
            graphics.pose().popPose();
        }
        int middle = LARGE_X + LARGE_WIDTH / 2;
        Component done = progress(skin);
        // Large numbers take two lines: "15,000 /" and "1,000,000"
        List<FormattedCharSequence> numbers = done == null ? List.of() : font.split(done, LARGE_WIDTH - 5);
        if (StallGeometry.isMissing(like(skin))) missing(graphics, font, middle, numbers.size());
        if (done != null) { // on a dark ground in the lower edge of the picture: there it is seen in every style, whatever stands behind it
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 250);
            int width = numbers.stream().mapToInt(font::width).max().orElse(0), top = LARGE_Y + LARGE_HEIGHT - 5 - 9 * numbers.size();
            graphics.fill(middle - width / 2 - 3, top, middle - width / 2 + width + 2, top + 2 + 9 * numbers.size(), 0xC0101010);
            for (int i = 0; i < numbers.size(); i++) graphics.drawString(font, numbers.get(i), middle - font.width(numbers.get(i)) / 2, top + 2 + i * 9, 0xFFFFFFFF, false);
            graphics.pose().popPose();
        }
        String name = window.fit(skin.name(), LARGE_X, NAME_Y, LARGE_WIDTH);
        graphics.drawString(font, name, middle - font.width(name) / 2, NAME_Y, style.color(StyleColor.TEXT), style.textShadow());
        boolean has = ClientSkins.has(skin.id());
        List<FormattedCharSequence> lines = lines(font, skin);
        int most = mostLines();
        for (int i = 0; i < Math.min(most, lines.size()); i++) {
            FormattedCharSequence line = i == most - 1 && lines.size() > most ? FormattedCharSequence.composite(lines.get(i), FormattedCharSequence.forward("...", net.minecraft.network.chat.Style.EMPTY)) : lines.get(i);
            graphics.drawString(font, line, middle - font.width(line) / 2, HINT_Y + i * LINE, style.color(has ? StyleColor.STOCK : StyleColor.PRICE_WORSE), style.textShadow());
        }
    }

    /** Like the number below: on a dark ground it is seen in every style. Below the lock and above the number. */
    private static void missing(GuiGraphics graphics, Font font, int middle, int numbers) {
        List<FormattedCharSequence> lines = font.split(text("skin.window.no_pictures"), LARGE_WIDTH - 6);
        int bottom = LARGE_Y + LARGE_HEIGHT - 7 - 9 * Math.max(1, numbers), top = Math.max(LARGE_Y + 3, bottom - lines.size() * 9 - 3);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 250);
        graphics.fill(LARGE_X + 2, top, LARGE_X + LARGE_WIDTH - 2, bottom, 0xD0101010);
        for (int i = 0; i < lines.size(); i++) graphics.drawString(font, lines.get(i), middle - font.width(lines.get(i)) / 2, top + 2 + i * 9, 0xFFFFD37A, false);
        graphics.pose().popPose();
    }

    /** "62 / 85": without it nobody knows how far it still is. */
    @Nullable
    private static Component progress(Skin skin) {
        SkinProgress.One one = ClientSkins.progress(skin.id());
        return one == null ? null : one.text();
    }

    private static List<FormattedCharSequence> lines(Font font, Skin skin) {
        return font.split(ClientSkins.has(skin.id()) ? skin.done() : skin.hint(), LARGE_WIDTH);
    }

    private static int mostLines() {
        return (TAKE_Y + extra() - HINT_Y + 1) / LINE;
    }

    @Nullable
    @Override
    List<Component> hint(int x, int y) {
        if (ItemWindow.inside(x, y, LARGE_X, TAKE_Y + extra(), LARGE_WIDTH, BUTTON_HEIGHT)) return takeHint();
        if (ItemWindow.inside(x, y, WORD_X, TIER_Y + extra(), TIER_X + TIER_STEP * StallData.TIERS - WORD_X, TIER_SIZE)) return List.of(text("skin.window.hint.tier"));
        Skin skin = shown();
        if (ItemWindow.inside(x, y, LARGE_X, HINT_Y, LARGE_WIDTH, mostLines() * LINE) && lines(Minecraft.getInstance().font, skin).size() > mostLines()) return List.of(ClientSkins.has(skin.id()) ? skin.done() : bad(skin.hint()));
        skin = at(x, y);
        if (skin == null) return null;
        Component done = progress(skin);
        return done == null ? List.of(skin.name(), ClientSkins.has(skin.id()) ? muted(skin.done()) : bad(skin.hint())) : List.of(skin.name(), bad(skin.hint()), muted(done));
    }

    private List<Component> takeHint() {
        ResourceLocation skin = shown().id();
        if (skin.equals(used())) return List.of(text("skin.window.hint.taken"));
        if (!ClientSkins.mayTake(skin)) return List.of(bad(shown().hint()));
        return ClientSkins.has(skin) ? List.of(text("skin.window.hint.take")) : List.of(text("skin.window.hint.take"), muted(text("skin.window.hint.operator")));
    }
}
