package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;
import static com.drehverschluss.tradescope.client.screen.StallWorkerPage.FIELD_WIDTH;
import static com.drehverschluss.tradescope.client.screen.StallWorkerPage.FIELD_X;
import static com.drehverschluss.tradescope.client.screen.StallWorkerPage.MIDDLE;

import com.drehverschluss.tradescope.client.ClientStall;
import com.drehverschluss.tradescope.client.stall.VillagerFigures;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallItem;
import com.drehverschluss.tradescope.stall.StallStaff.Nearby;
import com.drehverschluss.tradescope.stall.StallWorker;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;

/** Nobody stands in the stall yet: the owner can sell here, or take in a villager that stands beside it. */
final class StallEmptyPage extends StallPage {
    private static final int BUTTON_Y = 42, BUTTON_WIDTH = 110, BUTTON_HEIGHT = 20, LINE_Y = 72, HEADING_Y = 79, NOBODY_Y = 108, HOW_Y = 126;
    /** The list. Four villagers always have room; without the hotbar they stand closer together then. */
    private static final int LIST_X = 12, LIST_Y = 92, LIST_WIDTH = 180, ROW_HEIGHT = 26, ROW_STEP = 28, CLOSE_STEP = 22, MOST = 4, FACE_X = 17, FACE_SIZE = 2, NAME_X = 42, TAKE_X = 126, TAKE_WIDTH = 62, TAKE_HEIGHT = 16;
    private static final int SCROLLER_X = 189, SCROLLER_WIDTH = 6, SCROLLER_HEIGHT = 27;
    /** What the pencil of an operator opens, instead of the list. */
    private static final int PENCIL_X = 258, PENCIL_Y = 5, PENCIL_SIZE = 14, HIRE_Y = 68, HIRE_LINE_Y = 98, FORM_Y = 106, TIER_Y = 129, WORD_X = 20, BEFORE_X = 73, AFTER_X = 171, STEP_SIZE = 14, TIER_X = 73, TIER_STEP = 23, TIER_WIDTH = 19, TIER_HEIGHT = 15, ONLY_Y = 160;
    private StyledButton pencil, hire, before, after;
    private final List<StyledButton> tiers = new ArrayList<>();
    /** Stays open while the stall changes. */
    private boolean hiring;
    private StyledButton sell;
    /** One for each place of the list. */
    private final List<StyledButton> take = new ArrayList<>();
    private int scroll;

    StallEmptyPage(StallScreen window) {
        super(window);
    }

    @Override
    String picture() {
        return "shop_empty";
    }

    private List<Nearby> nearby() {
        return window.view.nearby();
    }

    private int step() {
        return nearby().size() >= MOST && MerchantWindow.extraHeight() == 0 ? CLOSE_STEP : ROW_STEP;
    }

    private int rowHeight() {
        return Math.min(ROW_HEIGHT, step());
    }

    private int buttonY(int place) {
        return LIST_Y + place * step() + (rowHeight() - TAKE_HEIGHT) / 2;
    }

    /** The villager in this place of the list, null if there is none. */
    @Nullable
    private Nearby at(int place) {
        return place + scroll < nearby().size() ? nearby().get(place + scroll) : null;
    }

    @Override
    void init() {
        window.stallButtons();
        sell = window.button(MIDDLE - BUTTON_WIDTH / 2, BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT, text("shop.window.sell_myself"), () -> ClientStall.ask(window.getMenu(), Action.SELL_MYSELF, 0));
        take.clear();
        for (int i = 0; i < MOST; i++) {
            int place = i;
            take.add(window.button(TAKE_X, buttonY(i), TAKE_WIDTH, TAKE_HEIGHT, text("shop.window.take_in"), () -> { if (at(place) != null) ClientStall.ask(window.getMenu(), Action.TAKE_IN, at(place).entity()); }));
        }
        pencil = window.button(PENCIL_X, PENCIL_Y, PENCIL_SIZE, PENCIL_SIZE, text("editor.open"), StyleSprite.ICON_EDIT, 8, () -> hiring = !hiring);
        hire = window.button(MIDDLE - BUTTON_WIDTH / 2, HIRE_Y, BUTTON_WIDTH, BUTTON_HEIGHT, text("shop.window.hire"), () -> ClientStall.ask(window.getMenu(), Action.HIRE, 0));
        before = window.button(BEFORE_X, FORM_Y, STEP_SIZE, STEP_SIZE, text("shop.window.form_before"), StyleSprite.ICON_PREVIOUS, 7, () -> ClientStall.ask(window.getMenu(), Action.FORM_BEFORE, 0));
        after = window.button(AFTER_X, FORM_Y, STEP_SIZE, STEP_SIZE, text("shop.window.form_after"), StyleSprite.ICON_NEXT, 7, () -> ClientStall.ask(window.getMenu(), Action.FORM_AFTER, 0));
        tiers.clear();
        for (int i = 1; i <= StallData.TIERS; i++) {
            int tier = i;
            tiers.add(window.button(TIER_X + (i - 1) * TIER_STEP, TIER_Y, TIER_WIDTH, TIER_HEIGHT, Component.literal("" + i), () -> ClientStall.ask(window.getMenu(), Action.TIER, tier)));
        }
        update();
    }

    /** The shop of the gambler: only he works there. */
    private boolean isForGambler() {
        return window.view.data().form().equals(Gambler.ID);
    }

    private boolean isHiring() {
        return hiring && window.mayHire();
    }

    /** The name of the profession, or of the form if it stands for none or for all of them. */
    private Component formName() {
        StallData data = window.view.data();
        List<VillagerProfession> professions = data.form().equals(StallData.MARKET) ? List.of() : StallForm.professions(Minecraft.getInstance().level.registryAccess(), data.form());
        return professions.size() == 1 ? new StallWorker.Shown(Util.NIL_UUID, new VillagerData(VillagerType.PLAINS, professions.getFirst(), 1), Optional.empty()).title() : StallItem.formName(data);
    }

    @Override
    void update() {
        if (sell == null) return;
        pencil.visible = window.mayHire();
        pencil.selected = isHiring();
        hire.visible = before.visible = after.visible = isHiring();
        hire.active = window.view.hires() && !window.view.pausing();
        for (int i = 0; i < tiers.size(); i++) {
            tiers.get(i).visible = isHiring();
            tiers.get(i).selected = window.view.data().tier() == i + 1;
        }
        sell.visible = !isForGambler();
        sell.active = window.view.stalls().refusal().isEmpty();
        scroll = Mth.clamp(scroll, 0, Math.max(0, nearby().size() - MOST));
        for (int i = 0; i < take.size(); i++) {
            Nearby villager = isHiring() ? null : at(i);
            take.get(i).visible = villager != null;
            take.get(i).active = villager != null && villager.refusal().isEmpty() && !window.view.pausing();
            take.get(i).setX(window.left + TAKE_X - (nearby().size() > MOST ? 6 : 0));
            take.get(i).setY(window.top + buttonY(i));
        }
    }

    @Override
    void wheel(double x, double y, double notches) {
        if (ItemWindow.inside(x, y, FIELD_X, LIST_Y, FIELD_WIDTH, MOST * step())) scroll -= (int) Math.signum(notches); // update() keeps it in its limits
    }

    @Override
    void draw(GuiGraphics graphics, Style style, int headings, int x, int y) {
        Font font = Minecraft.getInstance().font;
        window.label(graphics, style, window.name("shop.window.title"), 8, 8, 170);
        if (!window.mayHire() && !isForGambler()) window.stalls(graphics, style); // the pencil is there, and nobody sells in his shop
        window.label(graphics, style, text("shop.window.empty"), 9, headings, FIELD_WIDTH);
        window.stallLabels(graphics, style, headings);
        if (isHiring()) {
            StallWorkerPage.line(graphics, style, HIRE_LINE_Y);
            graphics.drawString(font, text("shop.window.form"), WORD_X, FORM_Y + 3, style.color(StyleColor.FIELD_TEXT));
            graphics.drawString(font, text("shop.window.tier_word"), WORD_X, TIER_Y + 4, style.color(StyleColor.FIELD_TEXT));
            int from = BEFORE_X + STEP_SIZE + 2, room = AFTER_X - 2 - from;
            String form = window.fit(formName(), from, FORM_Y + 3, room);
            graphics.drawString(font, form, from + (room - font.width(form)) / 2, FORM_Y + 3, style.color(StyleColor.FIELD_TEXT));
            StallWorkerPage.middle(graphics, font, text("shop.window.creative_only"), ONLY_Y, 1, StallWorkerPage.WIDE, style.color(StyleColor.FIELD_MUTED));
            return;
        }
        if (!window.view.takesIn()) return; // a stall for a merchant of its own
        if (sell.visible) StallWorkerPage.line(graphics, style, LINE_Y);
        if (window.view.forOwners()) {
            StallWorkerPage.middle(graphics, font, text("shop.answer.on_market"), NOBODY_Y, 4, 150, style.color(StyleColor.FIELD_TEXT));
            return;
        }
        graphics.drawString(font, text("shop.window.nearby"), FIELD_X + 7, HEADING_Y, style.color(StyleColor.FIELD_TEXT));
        if (nearby().isEmpty()) {
            StallWorkerPage.middle(graphics, font, text(isForGambler() ? "shop.window.gambler.nobody_near" : "shop.window.nobody_near"), NOBODY_Y, 1, StallWorkerPage.WIDE, style.color(StyleColor.FIELD_TEXT));
            StallWorkerPage.middle(graphics, font, text(isForGambler() ? "shop.window.gambler.nobody_near.how" : "shop.window.nobody_near.how"), HOW_Y, 3, 150, style.color(StyleColor.FIELD_MUTED));
            return;
        }
        for (int i = 0; i < MOST && at(i) != null; i++) row(graphics, style, font, at(i), LIST_Y + i * step(), x, y);
        if (nearby().size() > MOST) {
            int way = MOST * step() - SCROLLER_HEIGHT;
            graphics.blitSprite(style.sprite(StyleSprite.SCROLLER), SCROLLER_X, LIST_Y + way * scroll / (nearby().size() - MOST), SCROLLER_WIDTH, SCROLLER_HEIGHT);
        }
    }

    private void row(GuiGraphics graphics, Style style, Font font, Nearby villager, int top, int x, int y) {
        boolean open = villager.refusal().isEmpty();
        int width = LIST_WIDTH - (nearby().size() > MOST ? 6 : 0), middle = top + rowHeight() / 2;
        if (open && ItemWindow.inside(x, y, LIST_X, top, width, rowHeight())) graphics.fill(LIST_X, top, LIST_X + width, top + rowHeight(), style.color(StyleColor.FIELD_ROW));
        VillagerHead.draw(graphics, real(villager), window.left, window.top, FACE_X, middle - 9, FACE_SIZE, open ? 0 : style.color(StyleColor.DIM));
        int room = TAKE_X - 8 - NAME_X;
        graphics.drawString(font, window.fit(villager.shown().title(), NAME_X, middle - 9, room), NAME_X, middle - 9, style.color(open ? StyleColor.FIELD_TEXT : StyleColor.FIELD_MUTED));
        Component below = open ? villager.shown().own().isPresent() ? text("shop.window.gambler.left", villager.minutes()) : StallWorkerPage.level(villager.shown().data()) : text("shop.villager." + villager.refusal().get());
        graphics.drawString(font, window.fit(below, NAME_X, middle + 1, room), NAME_X, middle + 1, style.color(StyleColor.FIELD_MUTED));
    }

    /** The one that really stands there. Somebody who sleeps lies on the side, so a figure takes its place, like for one this client does not know. */
    @Nullable
    private static AbstractVillager real(Nearby villager) {
        if (Minecraft.getInstance().level.getEntity(villager.entity()) instanceof AbstractVillager there && !there.isSleeping()) return there;
        AbstractVillager figure = VillagerFigures.of(villager.shown());
        if (figure instanceof Villager) figure.setBaby(villager.refusal().filter("child"::equals).isPresent());
        return figure;
    }

    @Nullable
    @Override
    List<Component> hint(int x, int y) {
        if (sell.visible && ItemWindow.inside(x, y, MIDDLE - BUTTON_WIDTH / 2, BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT)) return List.of(window.view.stalls().refusal().map(problem -> (Component) bad(problem)).orElseGet(() -> text("shop.window.hint.sell_myself")));
        if (pencil.visible && ItemWindow.inside(x, y, PENCIL_X, PENCIL_Y, PENCIL_SIZE, PENCIL_SIZE)) return List.of(pencil.getMessage(), muted(text("shop.window.hint.pencil")));
        if (isHiring()) {
            if (ItemWindow.inside(x, y, MIDDLE - BUTTON_WIDTH / 2, HIRE_Y, BUTTON_WIDTH, BUTTON_HEIGHT)) return List.of(window.view.hires() ? text("shop.window.hint.hire") : bad(text("shop.answer.nobody_to_hire")));
            if (ItemWindow.inside(x, y, BEFORE_X, FORM_Y, STEP_SIZE, STEP_SIZE)) return List.of(before.getMessage());
            if (ItemWindow.inside(x, y, AFTER_X, FORM_Y, STEP_SIZE, STEP_SIZE)) return List.of(after.getMessage());
            if (ItemWindow.inside(x, y, TIER_X, TIER_Y, TIER_STEP * StallData.TIERS, TIER_HEIGHT)) return List.of(text("shop.window.hint.tier_choice"));
            return window.stallHint(x, y);
        }
        for (int i = 0; i < MOST; i++) {
            Nearby villager = at(i);
            if (villager == null) break;
            boolean overButton = take.get(i).visible && ItemWindow.inside(x, y, take.get(i).getX() - window.left, buttonY(i), TAKE_WIDTH, TAKE_HEIGHT);
            if (villager.refusal().isPresent() && ItemWindow.inside(x, y, LIST_X, LIST_Y + i * step(), LIST_WIDTH, rowHeight())) return List.of(bad(text("shop.villager.hint." + villager.refusal().get())));
            if (villager.shown().own().isPresent() && (overButton || ItemWindow.inside(x, y, LIST_X, LIST_Y + i * step(), LIST_WIDTH, rowHeight())))
                return List.of(StallWorkerPage.level(villager.shown().data()), text(villager.minutes() == 1 ? "shop.window.hint.gambler.take_in.one" : "shop.window.hint.gambler.take_in", villager.minutes()).append(" ").append(text("shop.window.hint.gambler.boat")).append(" ").append(text("shop.window.hint.gambler.shop")));
            if (overButton) return List.of(text("shop.window.hint.take_in"));
        }
        return window.stallHint(x, y);
    }
}
