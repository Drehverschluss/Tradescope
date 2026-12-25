package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.stall.StallSign;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallView;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallText;
import com.drehverschluss.tradescope.stall.StallText.Line;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import org.lwjgl.glfw.GLFW;

/** The text above the stall, line by line with the colors of a sign, besides light, turning and taking down. */
final class StallSetupPage extends StallPage {
    private static final int FIELD_X = 8, FIELD_Y = 31, FIELD_WIDTH = 100, FIELD_HEIGHT = 16, STEP = 18, COLOR_X = 111, COLOR_SIZE = 16;
    private static final int PALETTE_X = 134, PALETTE_Y = 32, PALETTE_STEP = 14, PALETTE_SIZE = 11, COLUMNS = 4;
    private static final int BOLD_Y = 88, BOLD_SIZE = 20, ITALIC_X = PALETTE_X + 28, LOOK_Y = 67, RESET_Y = 85, SAVE_Y = 138, BACK_Y = 159;
    private static final int PREVIEW_X = 8, PREVIEW_Y = 128, PREVIEW_WIDTH = 188, PREVIEW_HEIGHT = 51, PREVIEW_HEADING = 118, USE_X = 108, USE_Y = 111, USE_WIDTH = 88, USE_HEIGHT = 14;
    private static final DyeColor[] PALETTE = {DyeColor.WHITE, DyeColor.LIGHT_GRAY, DyeColor.GRAY, DyeColor.BLACK, DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.LIME,
        DyeColor.GREEN, DyeColor.CYAN, DyeColor.LIGHT_BLUE, DyeColor.BLUE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK, DyeColor.BROWN};

    /** What is written now, null as long as nothing was changed. */
    @Nullable
    private List<Line> draft;
    private int selected, sent;
    /** Color and letters were clicked: the line goes on where it was. */
    private boolean goesOn;
    private final StallTextField[] fields = new StallTextField[StallText.LINES];
    private final StyledButton[] colors = new StyledButton[StallText.LINES];
    private StyledButton bold, italic, reset, save, use;

    StallSetupPage(StallScreen window) {
        super(window);
    }

    @Override
    String picture() {
        return "stall_setup";
    }

    private Line line(int index) {
        return draft != null ? draft.get(index) : window.view.data().text().line(index);
    }

    private StallText written() {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < StallText.LINES; i++) lines.add(line(i));
        return new StallText(lines);
    }

    private void set(int index, Line line) {
        List<Line> lines = new ArrayList<>(written().lines());
        lines.set(index, line);
        draft = lines;
        if (!isChanged()) draft = null;
    }

    /** Colors of lines without letters do not matter. */
    @Override
    boolean isChanged() {
        if (draft == null) return false;
        StallText saved = window.view.data().text();
        for (int i = 0; i < StallText.LINES; i++) if (!draft.get(i).equals(saved.line(i)) && !(draft.get(i).text().isBlank() && saved.line(i).text().isEmpty())) return true;
        return false;
    }

    @Override
    void init() {
        window.stallButtons();
        Font font = Minecraft.getInstance().font;
        for (int i = 0; i < StallText.LINES; i++) {
            int index = i;
            fields[i] = window.add(new StallTextField(font, window.left + FIELD_X, window.top + FIELD_Y + i * STEP, FIELD_WIDTH, FIELD_HEIGHT, () -> line(index), window::style));
            fields[i].setValue(line(i).text());
            fields[i].setResponder(typed -> { if (!typed.equals(line(index).text())) set(index, line(index).withText(typed)); });
            colors[i] = window.button(COLOR_X, FIELD_Y + i * STEP, COLOR_SIZE, COLOR_SIZE, Component.empty(), () -> { selected = index; goesOn = true; });
        }
        if (written().isEmpty()) fields[0].hint = text("stall.name", window.view.data().ownerName());
        bold = window.button(PALETTE_X, BOLD_Y, BOLD_SIZE, BOLD_SIZE, text("stall.window.bold"), () -> style(new Line(line(selected).text(), line(selected).color(), !line(selected).bold(), line(selected).italic())));
        italic = window.button(ITALIC_X, BOLD_Y, BOLD_SIZE, BOLD_SIZE, text("stall.window.italic"), () -> style(new Line(line(selected).text(), line(selected).color(), line(selected).bold(), !line(selected).italic())));
        window.button(StallScreen.SIDE_X, LOOK_Y, StallScreen.SIDE_WIDTH, FIELD_HEIGHT, text("look.window"), window::showLooks);
        reset = window.button(StallScreen.SIDE_X, RESET_Y, StallScreen.SIDE_WIDTH, FIELD_HEIGHT, text("stall.window.text_reset"), () -> {
            draft = new ArrayList<>(Collections.nCopies(StallText.LINES, Line.EMPTY));
            for (StallTextField field : fields) field.setValue("");
            if (!isChanged()) draft = null;
        });
        use = window.button(USE_X, USE_Y, USE_WIDTH, USE_HEIGHT, Component.empty(), () -> ClientStall.ask(window.getMenu(), window.view.data().use() == StallData.Use.EVERYBODY ? Action.USE_OWNER : Action.USE_EVERYBODY, 0));
        save = window.button(StallScreen.SIDE_X, SAVE_Y, StallScreen.SIDE_WIDTH, FIELD_HEIGHT, text("editor.save"), this::save);
        window.button(StallScreen.SIDE_X, BACK_Y, StallScreen.SIDE_WIDTH, FIELD_HEIGHT, text("editor.back"), () -> window.show(false));
    }

    /** Bold letters are wider: what does not fit any more is left out. */
    private void style(Line line) {
        String text = line.text();
        while (!text.isEmpty() && !StallSign.fits(line.withText(text))) text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
        set(selected, line.withText(text));
        fields[selected].setValue(text);
        goesOn = true;
    }

    @Override
    void update() {
        for (int i = 0; i < StallText.LINES; i++) {
            if (fields[i].isFocused()) selected = i;
            colors[i].selected = selected == i;
        }
        fields[0].hint = written().isEmpty() ? text("stall.name", window.view.data().ownerName()) : null;
        bold.selected = line(selected).bold();
        italic.selected = line(selected).italic();
        reset.active = !written().isEmpty();
        use.visible = hasControls();
        use.setMessage(text("stall.use." + window.view.data().use().getSerializedName()));
        boolean changed = isChanged();
        save.active = !window.isBusy();
        save.color = changed ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_GAIN;
        save.setMessage(text(changed ? "editor.save" : "editor.saved"));
    }

    /** Only then there is something to set: right now, with this look on this level. */
    private boolean hasControls() {
        return !StallForm.tier(Minecraft.getInstance().level.registryAccess(), window.view.data()).controls().isEmpty();
    }

    @Override
    void save() {
        if (isChanged()) sent = ClientStall.write(window.getMenu(), new StallText(written().lines()));
    }

    @Override
    void answered(StallView view) {
        if (sent == 0 || view.answered() != sent) return;
        sent = 0;
        if (view.problem().isPresent()) return;
        draft = null;
        if (fields[0] != null) for (int i = 0; i < StallText.LINES; i++) fields[i].setValue(line(i).text()); // the server may have left something out
        window.saved();
    }

    @Override
    boolean isWriting() {
        for (StallTextField field : fields) if (field != null && field.isFocused()) return true;
        return false;
    }

    private int colorAt(double x, double y) {
        int column = (int) Math.floor((x - PALETTE_X) / PALETTE_STEP), row = (int) Math.floor((y - PALETTE_Y) / PALETTE_STEP);
        return column >= 0 && column < COLUMNS && row >= 0 && row < PALETTE.length / COLUMNS && x - PALETTE_X - column * PALETTE_STEP < PALETTE_SIZE && y - PALETTE_Y - row * PALETTE_STEP < PALETTE_SIZE ? row * COLUMNS + column : -1;
    }

    @Override
    void click(double x, double y, int button) {
        int color = colorAt(x, y);
        if (color < 0 || button != 0 || window.isBusy()) return;
        Line line = line(selected);
        set(selected, new Line(line.text(), PALETTE[color], line.bold(), line.italic()));
        window.click();
        goesOn = true;
    }

    @Override
    void clicked() {
        if (goesOn) focus(selected);
        goesOn = false;
    }

    @Override
    boolean key(int keyCode, int scanCode, int modifiers) {
        if (!isWriting()) return false;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) window.setFocused(null);
        else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_TAB || keyCode == GLFW.GLFW_KEY_DOWN) focus(selected + 1);
        else if (keyCode == GLFW.GLFW_KEY_UP) focus(selected - 1);
        else fields[selected].keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    private void focus(int line) {
        selected = Math.floorMod(line, StallText.LINES);
        window.setFocused(fields[selected]);
    }

    // ---------------------------------------------------------------- drawing

    private static int shown(DyeColor color) {
        return 0xFF000000 | color.getTextColor();
    }

    @Override
    void draw(GuiGraphics graphics, Style style, int headings, int x, int y) {
        Font font = Minecraft.getInstance().font;
        window.label(graphics, style, window.view.own() ? text("stall.window.set_up_title") : window.name(""), 8, 8, 170);
        window.stalls(graphics, style);
        window.label(graphics, style, text("stall.window.text"), 9, headings, 60);
        String place = selected + 1 + " / " + StallText.LINES;
        graphics.drawString(font, place, FIELD_X + FIELD_WIDTH - 1 - font.width(place), headings, style.color(StyleColor.STOCK), style.textShadow());
        window.label(graphics, style, text("stall.window.color"), PALETTE_X, headings, 60);
        window.stallLabels(graphics, style, headings);
        for (int i = 0; i < PALETTE.length; i++) {
            int left = PALETTE_X + i % COLUMNS * PALETTE_STEP, top = PALETTE_Y + i / COLUMNS * PALETTE_STEP;
            boolean marked = PALETTE[i] == line(selected).color() || colorAt(x, y) == i;
            graphics.fill(left - 1, top - 1, left + PALETTE_SIZE + 1, top + PALETTE_SIZE + 1, marked ? 0xFFFFFFFF : 0);
            graphics.fill(left, top, left + PALETTE_SIZE, top + PALETTE_SIZE, 0xFF000000);
            graphics.fill(left + 1, top + 1, left + PALETTE_SIZE - 1, top + PALETTE_SIZE - 1, shown(PALETTE[i]));
        }
        window.label(graphics, style, text("stall.window.preview"), 9, PREVIEW_HEADING + window.offsets.headings(), USE_X - 12);
        preview(graphics, font);
    }

    /** Exactly what stands above the stall. */
    private void preview(GuiGraphics graphics, Font font) {
        List<FormattedCharSequence> lines = StallSign.lines(written().clean(), window.view.data().ownerName());
        int height = PREVIEW_HEIGHT + MerchantWindow.extraHeight(), top = PREVIEW_Y + (height - lines.size() * 10) / 2 + 1;
        for (int i = 0; i < lines.size(); i++) {
            int width = font.width(lines.get(i)), left = PREVIEW_X + (PREVIEW_WIDTH - width) / 2;
            if (width > 0) graphics.fill(left - 1, top + i * 10 - 1, left + width, top + i * 10 + 9, 0x40000000);
            graphics.drawString(font, lines.get(i), left, top + i * 10, 0xFFFFFFFF, false);
        }
    }

    @Override
    void drawFront(GuiGraphics graphics, Style style, int x, int y) {
        for (int i = 0; i < StallText.LINES; i++) graphics.fill(COLOR_X + 4, FIELD_Y + i * STEP + 4, COLOR_X + 12, FIELD_Y + i * STEP + 12, shown(line(i).color()));
    }

    @Nullable
    @Override
    List<Component> hint(int x, int y) {
        if (ItemWindow.inside(x, y, COLOR_X, FIELD_Y, COLOR_SIZE, STEP * StallText.LINES - 2) || colorAt(x, y) >= 0) return List.of(text("stall.window.hint.color", selected + 1));
        if (ItemWindow.inside(x, y, PALETTE_X, BOLD_Y, BOLD_SIZE, BOLD_SIZE)) return List.of(text("stall.window.hint.bold"));
        if (ItemWindow.inside(x, y, ITALIC_X, BOLD_Y, BOLD_SIZE, BOLD_SIZE)) return List.of(text("stall.window.hint.italic"));
        if (ItemWindow.inside(x, y, StallScreen.SIDE_X, LOOK_Y, StallScreen.SIDE_WIDTH, FIELD_HEIGHT)) return List.of(text("look.window.hint.open"));
        if (ItemWindow.inside(x, y, StallScreen.SIDE_X, RESET_Y, StallScreen.SIDE_WIDTH, FIELD_HEIGHT)) return List.of(text("stall.window.hint.text_reset", window.view.data().ownerName()));
        if (ItemWindow.inside(x, y, FIELD_X, FIELD_Y - 12, FIELD_WIDTH, 11)) return List.of(text("stall.window.hint.text"), muted(text("stall.window.hint.text_name")));
        if (use.visible && ItemWindow.inside(x, y, USE_X, USE_Y, USE_WIDTH, USE_HEIGHT)) return List.of(text("stall.window.hint.use." + window.view.data().use().getSerializedName()), muted(text("stall.window.hint.light")));
        return window.stallHint(x, y);
    }
}
