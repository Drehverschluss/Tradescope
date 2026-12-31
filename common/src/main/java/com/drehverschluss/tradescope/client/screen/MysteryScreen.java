package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.good;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.Percent;
import com.drehverschluss.tradescope.client.ClientMysteries;
import com.drehverschluss.tradescope.client.editor.MysteryDraft;
import com.drehverschluss.tradescope.client.editor.MysteryDraft.Item;
import com.drehverschluss.tradescope.client.editor.MysteryDraft.Kind;
import com.drehverschluss.tradescope.client.editor.MysteryDraft.Spell;
import com.drehverschluss.tradescope.client.editor.MysteryDraft.Way;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTarget;
import com.drehverschluss.tradescope.client.items.ItemTargetScreen;
import com.drehverschluss.tradescope.client.screen.EditorDialog.Choice;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.mystery.MysteryTrial;
import com.drehverschluss.tradescope.mystery.MysteryView;
import com.drehverschluss.tradescope.mystery.MysteryView.Origin;
import com.drehverschluss.tradescope.mystery.Odds;
import com.drehverschluss.tradescope.mystery.Power;
import com.drehverschluss.tradescope.mystery.Power.Mode;
import com.drehverschluss.tradescope.network.MysteryAnswer;
import com.drehverschluss.tradescope.network.MysteryRequest;
import com.drehverschluss.tradescope.network.MysteryRequest.Action;
import com.drehverschluss.tradescope.platform.SafeFiles;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.Fraction;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * What mystery goods look like, what can come out of them and how likely that is. It opens with a right click in creative mode, or out of the editor for traders. Everything is a {@link MysteryDraft} until the
 * server has saved it. The inventory is the one of the game, see {@link ItemWindow#slotClicked}. Every other place is only a note: whatever is put on it stays in the hand.
 */
public final class MysteryScreen extends ItemWindow<AbstractContainerMenu> implements ItemTargetScreen {
    /** The list on the left: items next to each other, or the enchantments of books below each other. */
    private static final int LIST_X = OfferList.ROW_X, LIST_Y = OfferList.Y + 1, LIST_WIDTH = OfferRow.WIDTH, COLUMNS = 4, SPELL = 12, FIRST = LIST_X + (LIST_WIDTH - COLUMNS * 18) / 2;
    /** The field in the middle. */
    private static final int FIELD_X = 110, FIELD_WIDTH = 94, VALUES_X = 113, WIDE = 88, PICTURE_Y = 34, KIND_X = 134, KIND_Y = 37, NAME_Y = 56, LINE = 12, ODDS_Y = 71, MORE_Y = 85, TRY_Y = 99, FIELD_Y = 33, FIELD_HEIGHT = 80;
    private static final int MINUS_X = 154, PLUS_X = 190, STEP = 11, NUMBER_X = 165, NUMBER_WIDTH = 25, NUMBER_MIDDLE = 178, MOST_ROW = 13;
    private static final int RIGHT_X = 206, RIGHT_WIDTH = 66, STATE_Y = 38, NEW_Y = 57, SAVE_Y = 76, BACK_Y = 97, BUTTON_HEIGHT = 16;
    /** All mystery goods there are, in the header. */
    private static final int ALL_X = 92, ALL_Y = 6, ALL_WIDTH = 180;
    private static final int LARGE_STEP = 10, MOST_TEXT = 200;
    /** By tier, the last ones for whatever a pack has beyond the game. */
    private static final int[] TIERS = {0xFFB8B8B8, 0xFF55E05A, 0xFF55D8F0, 0xFFE07AF5, 0xFFFFC428, 0xFFFF7A66, 0xFFFF4040};

    /** The page for the power level: what kind of level, one below the other, and then the two ends. */
    private static final int MODES_Y = FIELD_Y + 3, MODE = 12, EXAMPLE_TIER = 3, ENDS_Y = MODES_Y + 3 * MODE + 2, END = 13, EXAMPLE_Y = ENDS_Y + 2 * END + 4, MOST_LEVELS = 10;

    private enum Page { MAIN, ODDS, /** Belongs to the one before. */ POWER, MORE, TRY }

    /** One line with a share. @param set null: it is the rest, or cannot be changed. @param shown instead of the share */
    private record Row(Component name, int color, Fraction share, @Nullable BiFunction<Odds, Fraction, Odds> set, List<Component> hint, @Nullable String shown) {
        Row(Component name, int color, Fraction share, @Nullable BiFunction<Odds, Fraction, Odds> set, List<Component> hint) {
            this(name, color, share, set, hint, null);
        }
    }

    private static WeakReference<MysteryScreen> last = new WeakReference<>(null);

    @Nullable
    private final EditorScreen parent;
    /** Is told what the goods are called now, if others were made of them. */
    private final Consumer<String> becomes;
    private final boolean fromHand;
    private final PatternHand pointer = new PatternHand(this);
    private MysteryDraft draft;
    private Page page = Page.MAIN;
    @Nullable
    private EditorDialog dialog;
    @Nullable
    private NameBox naming;
    @Nullable
    private Dropdown open;
    @Nullable
    private MysteryTrial trial;
    /** The server has not answered yet, and what it was asked for. */
    @Nullable
    private Action waiting;
    /** Other goods that somebody wants to delete out of the list. */
    @Nullable
    private MysteryRemoval removal;
    /** The name new goods were sent with. */
    private String named = "";
    private boolean leaveWhenSaved, leaving, scrolling, told;
    private int scroll, triedScroll;
    private StyledButton oddsPage, more, tryOut, again, remove, saveNew, usual, save, back;
    private SearchBox name, tooltip, table;
    /** Open while a number is typed in. */
    @Nullable
    private SearchBox number;
    private int numberRow;
    /** What was chosen before for the two kinds of levels, so nothing is lost when somebody looks at the other one. */
    private Power fixed = new Power(Mode.FIXED, 1, 5), world = Power.LIKE_THE_WORLD;
    @Nullable
    private MysteryAnswer missed;

    /** @param parent the editor it was opened from, null for the item in the hand */
    public MysteryScreen(@Nullable EditorScreen parent, MysteryView view, Consumer<String> becomes) {
        super(parent != null ? parent.getMenu() : new PlayerMenu(Minecraft.getInstance().player), Minecraft.getInstance().player.getInventory(), text("mystery.window.title"));
        this.parent = parent;
        this.becomes = becomes;
        fromHand = parent == null;
        load(view);
    }

    private void load(MysteryView view) {
        draft = new MysteryDraft(view, Minecraft.getInstance().level.registryAccess());
        trial = null;
        if (page == Page.TRY) page = Page.MAIN;
    }

    @Override
    Style style() {
        return Styles.forEditor();
    }

    @Override
    int windowHeight() {
        return MerchantWindow.HEIGHT + MerchantWindow.extraHeight();
    }

    @Override
    public boolean hasInventory() {
        return true;
    }

    /** For tests. */
    MysteryDraft draft() {
        return draft;
    }

    // ---------------------------------------------------------------- widgets

    @Override
    protected void init() {
        super.init();
        last = new WeakReference<>(this);
        ItemLists.opened(this);
        pointer.init();
        number = null;
        oddsPage = button(VALUES_X, ODDS_Y, WIDE, LINE, text("mystery.window.odds"), () -> show(Page.ODDS));
        more = button(VALUES_X, MORE_Y, WIDE, LINE, text("mystery.window.more"), () -> show(Page.MORE));
        tryOut = button(VALUES_X, TRY_Y, WIDE, LINE, text("mystery.window.try"), this::tryOut);
        again = button(RIGHT_X, NEW_Y, RIGHT_WIDTH, BUTTON_HEIGHT, text("mystery.window.again"), this::tryOut);
        remove = button(VALUES_X, TRY_Y, WIDE, LINE, text("editor.delete"), this::askDelete);
        saveNew = button(RIGHT_X, NEW_Y, RIGHT_WIDTH, BUTTON_HEIGHT, text("mystery.window.save_new"), this::askName);
        usual = button(RIGHT_X, NEW_Y, RIGHT_WIDTH, BUTTON_HEIGHT, text("mystery.window.odds.default"), () -> {
            draft.resetOdds();
            trial = null;
        });
        save = button(RIGHT_X, SAVE_Y, RIGHT_WIDTH, BUTTON_HEIGHT, text("editor.save"), this::save);
        back = button(RIGHT_X, BACK_Y, RIGHT_WIDTH, BUTTON_HEIGHT + 1, text("editor.back"), this::back);
        name = field(NAME_Y, "mystery.window.name", SafeFiles.LONGEST_NAME, draft.hasName() || !draft.isNew() ? draft.name().getString() : "", typed -> draft.setName(typed));
        tooltip = field(FIELD_Y + 11, "mystery.window.tooltip.usual", MOST_TEXT, draft.tooltip(), typed -> draft.setTooltip(typed));
        table = field(FIELD_Y + 40, "mystery.window.table.none", MOST_TEXT, draft.table(), typed -> {});
        if (dialog != null) dialog.layout(font, width, height, this::style);
        update();
    }

    private StyledButton button(int x, int y, int width, int height, Component name, Runnable action) {
        StyledButton button = addRenderableWidget(new StyledButton(left + x, top + y, width, height, name, null, 0, action));
        button.style = this::style;
        return button;
    }

    private SearchBox field(int y, String hint, int most, String now, Consumer<String> use) {
        SearchBox field = addRenderableWidget(new SearchBox(font, left + VALUES_X, top + y, WIDE, LINE, null));
        field.style = this::style;
        field.setMessage(text(hint));
        field.setMaxLength(Math.max(most, now.length()));
        field.setValue(now);
        field.moveCursorToStart(false);
        field.setResponder(use);
        return field;
    }

    private boolean isBusy() {
        return waiting != null || removal != null && removal.isWaiting();
    }

    /** Everything that depends on the draft. */
    private void update() {
        boolean busy = isBusy(), main = page == Page.MAIN, changed = draft.isChanged();
        oddsPage.visible = more.visible = tryOut.visible = name.visible = main;
        name.active = tooltip.active = table.active = !busy;
        tooltip.visible = table.visible = page == Page.MORE;
        again.visible = page == Page.TRY;
        oddsPage.active = !busy && draft.way() != Way.NOTHING;
        oddsPage.setMessage(text(draft.hasOwnOdds() ? "mystery.window.odds.own" : "mystery.window.odds"));
        tryOut.active = again.active = !busy && draft.problem() == null;
        remove.visible = page == Page.MORE && (draft.view.origin() == Origin.OWN || draft.view.origin() == Origin.CHANGED);
        remove.setMessage(text(draft.view.origin() == Origin.OWN ? "editor.delete" : "mystery.window.restore"));
        remove.active = !busy;
        usual.visible = (page == Page.ODDS || page == Page.POWER) && !draft.hasOwnOdds();
        usual.active = !busy && !draft.isUsualOdds();
        saveNew.visible = !usual.visible && !again.visible;
        saveNew.active = !busy && draft.problem() == null && !draft.isNew();
        save.active = !busy && (!changed || draft.problem() == null);
        save.color = changed ? StyleColor.FIELD_PROBLEM : StyleColor.FIELD_GAIN;
        boolean saving = waiting == Action.SAVE || waiting == Action.SAVE_NEW;
        save.setMessage(text(saving ? "editor.saving" : changed || draft.isNew() ? "editor.save" : "editor.saved"));
        if (draft.isNew() && !changed) save.active = false;
        scrollTo(scroll);
    }

    private void show(Page page) {
        closeNumber(true);
        useTable();
        this.page = page;
        setFocused(null);
    }

    // ---------------------------------------------------------------- the server

    private boolean ask(Action action, String name) {
        named = name;
        String json = action == Action.DELETE ? "" : draft.json().toString(), odds = action == Action.DELETE ? "" : draft.oddsText();
        if (json.length() > MysteryView.MOST_LETTERS || odds.length() > MysteryView.MOST_ODDS) {
            refuse(text("mystery.window.too_large"));
            return false;
        }
        if (!Services.NETWORK.sendToServer(new MysteryRequest(action, draft.view.id(), fromHand, name, json, odds, draft.base()))) return false;
        waiting = action;
        return true;
    }

    private void tryOut() {
        useTable();
        if (draft.problem() == null) ask(Action.TRY, "");
    }

    private void save() {
        useTable();
        if (isBusy() || !draft.isChanged() || draft.problem() != null) return;
        if (!draft.isNew()) ask(Action.SAVE, "");
        else if (SafeFiles.shownName(name.getValue()) != null) ask(Action.SAVE_NEW, name.getValue());
        else askName();
    }

    /** Others are made of it, so they need another name. */
    private void askName() {
        useTable();
        if (draft.problem() != null) return;
        naming = new NameBox(text("mystery.window.name_new"), draft.isNew() ? "" : draft.name().getString(), List.of(text("mystery.window.name_new.one"), text("mystery.window.name_new.two")), this::style, FIELD_X, 31, 162, name -> false, (name, again) -> {
            if (!ask(Action.SAVE_NEW, name)) leaveWhenSaved = false;
        });
    }

    private void askDelete() {
        ask(MysteryRemoval.question(draft.view), new Choice(text(draft.view.origin() == Origin.OWN ? "editor.delete" : "mystery.window.restore"), () -> { closeDialog(); ask(Action.DELETE, ""); }), new Choice(text("editor.cancel"), this::closeDialog));
    }

    /** The cross in the list. What this window is about has its own way, it closes then. */
    private void remove(String id) {
        if (isBusy()) return;
        if (id.equals(draft.view.id())) askDelete();
        else removal = new MysteryRemoval(id, this, this::ask, this::closeDialog);
    }

    /** An answer that comes while recipes are in front of the window. */
    public static boolean receiveBehind(MysteryAnswer answer) {
        MysteryScreen window = last.get();
        if (window == null || !window.isBehind() || !window.isBusy()) return false;
        window.missed = answer;
        return true;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (missed == null) return;
        MysteryAnswer answer = missed;
        missed = null;
        receive(answer);
    }

    public void receive(MysteryAnswer answer) {
        if (removal != null && removal.receive(answer)) return;
        Action before = waiting;
        waiting = null;
        switch (answer.kind()) {
            case OPENED -> {
                page = Page.MAIN;
                scroll = 0;
                answer.view().ifPresent(this::load);
                rebuildWidgets();
            }
            case TRIED -> {
                trial = answer.trial().orElse(null);
                page = Page.TRY;
                play(SoundEvents.UI_BUTTON_CLICK.value());
            }
            case SAVED, RESTORED -> {
                String id = answer.view().map(MysteryView::id).orElse("");
                if (before == Action.SAVE_NEW) becomes.accept(id);
                answer.view().ifPresent(this::load);
                page = Page.MAIN;
                rebuildWidgets();
                play(SoundEvents.VILLAGER_YES);
                if (leaveWhenSaved) close();
                else showNotice(text(answer.kind() == MysteryAnswer.Kind.SAVED ? "editor.answer.saved" : "editor.answer.restored"), ChatFormatting.GREEN);
            }
            case DELETED -> {
                play(SoundEvents.VILLAGER_YES);
                close();
            }
            case CHANGED -> {
                leaveWhenSaved = false;
                play(SoundEvents.VILLAGER_NO);
                ask(text("mystery.window.ask.changed"), new Choice(text("editor.overwrite"), () -> {
                    closeDialog();
                    answer.view().ifPresent(now -> draft.replaces(now.base()));
                    if (before == Action.DELETE) ask(Action.DELETE, "");
                    else if (before != null) ask(before, before == Action.SAVE_NEW ? named : "");
                }), new Choice(text("editor.reload"), () -> {
                    closeDialog();
                    answer.view().ifPresent(this::load);
                    rebuildWidgets();
                }), new Choice(text("editor.stay"), this::closeDialog));
            }
            case REFUSED -> {
                leaveWhenSaved = false;
                play(SoundEvents.VILLAGER_NO);
                ask(answer.message().orElse(Component.empty()), new Choice(text("editor.ok"), this::closeDialog));
            }
        }
    }

    // ---------------------------------------------------------------- questions and leaving

    private void ask(Component text, Choice... choices) {
        dialog = new EditorDialog(text, choices);
        if (minecraft != null) dialog.layout(font, width, height, this::style);
    }

    private void closeDialog() {
        dialog = null;
    }

    /** From another page to the first one, and from there out of the window. */
    private void back() {
        if (page != Page.MAIN) show(page == Page.POWER ? Page.ODDS : Page.MAIN);
        else leave();
    }

    private void leave() {
        closeNumber(true);
        useTable();
        if (!draft.isChanged()) {
            close();
            return;
        }
        Choice discard = new Choice(text("editor.discard"), this::close), stay = new Choice(text("editor.stay"), this::closeDialog);
        if (draft.problem() != null) ask(text("editor.ask.unfinished", draft.problem()), discard, stay);
        else ask(text("editor.ask.unsaved"), new Choice(text("editor.save"), () -> { closeDialog(); leaveWhenSaved = true; save(); }), discard, stay);
    }

    private void close() {
        leaving = true;
        putBackHand();
        if (parent != null) minecraft.setScreen(parent);
        else {
            super.onClose();
            menu.setCarried(ItemStack.EMPTY); // there was no room for it: the server drops it, and the next window must not show it any more
        }
    }

    @Override
    public void onClose() {
        if (dialog == null) back();
    }

    /** The server has opened another window: it puts back what was at the mouse. */
    @Override
    public void removed() {
        super.removed();
        if (parent == null && minecraft.player != null && minecraft.player.containerMenu != minecraft.player.inventoryMenu) menu.setCarried(ItemStack.EMPTY);
    }

    @Override
    public boolean isBehind() {
        return !leaving && minecraft != null && minecraft.screen != this && minecraft.player != null && (parent == null ? minecraft.player.containerMenu == minecraft.player.inventoryMenu : minecraft.player.containerMenu == menu);
    }

    private void refuse(Component why) {
        showNotice(why);
        play(SoundEvents.VILLAGER_NO);
    }

    // ---------------------------------------------------------------- the list on the left

    /** After a try the list shows what has come out. Only a loot table has nothing else to show. */
    private boolean showsTrial() {
        return page == Page.TRY && trial != null && draft.way() == Way.TABLE;
    }

    private int listHeight() {
        return OfferList.HEIGHT - 2 + MerchantWindow.extraHeight();
    }

    private int cells() {
        return showsTrial() ? trial.items().size() : draft.way() == Way.NOTHING || draft.way() == Way.TABLE ? 0 : draft.items().size() + 1;
    }

    private int contentHeight() {
        return draft.isBook() ? (draft.spells().size() + 1) * SPELL : Math.ceilDiv(cells(), COLUMNS) * 18;
    }

    private int mostScroll() {
        return Math.max(0, contentHeight() - listHeight());
    }

    private void scrollTo(int to) {
        scroll = Math.clamp(to, 0, mostScroll());
    }

    /** The number of the item or enchantment at this place, the one behind the last is the plus. -1 for nothing. */
    private int cellAt(double x, double y) {
        if (!inside(x, y, LIST_X, LIST_Y, LIST_WIDTH, listHeight())) return -1;
        int row = (int) (y - LIST_Y + scroll);
        if (draft.isBook()) return row / SPELL <= draft.spells().size() ? row / SPELL : -1;
        int column = Math.floorDiv((int) Math.floor(x - FIRST), 18), cell = row / 18 * COLUMNS + column;
        return column >= 0 && column < COLUMNS && cell < cells() ? cell : -1;
    }

    private boolean isPlus(int cell) {
        return !showsTrial() && draft.way() != Way.NOTHING && draft.way() != Way.TABLE && cell == (draft.isBook() ? draft.spells().size() : draft.items().size());
    }

    private void clickCell(int cell) {
        if (showsTrial() || isBusy()) return;
        if (isPlus(cell)) {
            if (draft.isBook()) open = new Dropdown(otherSpells(), this::style, LIST_X, LIST_Y + cell * SPELL - scroll, LIST_WIDTH, 118);
            else refuse(text(draft.way() == Way.FILTER ? "mystery.window.filter.plus" : "mystery.window.plus"));
            return;
        }
        if (draft.isBook()) draft.toggle(draft.spells().get(cell));
        else draft.toggle(draft.items().get(cell));
        trial = null;
        play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    private Dropdown.Choice otherSpells() {
        var all = draft.otherSpells();
        return new Dropdown.Choice() {
            @Override
            public List<Dropdown.Option> options() {
                return all.stream().map(one -> new Dropdown.Option(one.getRegisteredName(), one.value().description())).toList();
            }

            @Override
            public boolean isOn(String id) {
                return false;
            }

            @Override
            public void click(String id) {
                all.stream().filter(one -> one.getRegisteredName().equals(id)).findFirst().ifPresent(draft::add);
                trial = null;
            }
        };
    }

    /** Looking at other goods is also the way to make something like them. */
    private Dropdown.Choice goods() {
        return new Dropdown.Choice() {
            @Override
            public List<Dropdown.Option> options() {
                List<Dropdown.Option> options = new ArrayList<>(List.of(new Dropdown.Option("", text("mystery.new"), "", List.of(), true)));
                ClientMysteries.all().forEach(one -> options.add(new Dropdown.Option(one.item().goods(), one.item().name(), "", Hints.mystery(one), false)));
                return options;
            }

            @Override
            public boolean hasPictures() {
                return true;
            }

            @Override
            public ItemStack picture(String id) {
                return ClientMysteries.picture(id);
            }

            @Override
            public boolean isOn(String id) {
                return id.equals(draft.view.id());
            }

            @Override
            public void click(String id) {
                if (!id.equals(draft.view.id())) look(id);
            }

            @Override
            public boolean canRemove(String id) {
                return MysteryRemoval.isOwn(id);
            }

            @Override
            public boolean asksInList() {
                return false;
            }

            @Override
            public void remove(String id) {
                MysteryScreen.this.remove(id);
            }
        };
    }

    private void look(String id) {
        Runnable go = () -> {
            closeDialog();
            if (Services.NETWORK.sendToServer(MysteryRequest.open(id))) waiting = Action.OPEN;
        };
        if (!draft.isChanged()) go.run();
        else ask(text("editor.ask.unsaved"), new Choice(text("editor.discard"), go), new Choice(text("editor.stay"), this::closeDialog));
    }

    private Dropdown.Choice kinds() {
        List<Kind> all = draft.kinds();
        return new Dropdown.Choice() {
            @Override
            public int rows() {
                return 7;
            }

            @Override
            public List<Dropdown.Option> options() {
                List<Dropdown.Option> options = new ArrayList<>();
                for (int i = 0; i < all.size(); i++) options.add(new Dropdown.Option("" + i, all.get(i).name(), "", all.get(i).filter() ? List.of(muted(text("mystery.kind.filter.hint"))) : all.get(i).id() == null ? List.of(muted(text("mystery.kind.own.hint"))) : List.of(), false, false, i > 0 && i == all.size() - 1));
                return options;
            }

            @Override
            public boolean isOn(String id) {
                return draft.isChosen(all.get(Integer.parseInt(id)));
            }

            @Override
            public void click(String id) {
                draft.choose(all.get(Integer.parseInt(id)));
                table.setValue("");
                trial = null;
                scroll = 0;
                play(SoundEvents.UI_BUTTON_CLICK.value());
            }
        };
    }

    // ---------------------------------------------------------------- patterns

    @Override
    public List<ItemTarget> itemTargets() {
        List<ItemTarget> targets = new ArrayList<>();
        if (isBusy() || dialog != null || naming != null || open != null) return targets;
        if (page == Page.MAIN) targets.add(new ItemTarget(left + VALUES_X, top + PICTURE_Y, 18, 18, draft.hasPicture(), (stack, amount) -> picture(stack)));
        if (!showsTrial() && draft.way() != Way.TABLE) targets.add(new ItemTarget(left + LIST_X, top + LIST_Y - 1, LIST_WIDTH, listHeight() + 2, true, (stack, amount) -> add(stack)));
        return targets;
    }

    private void picture(ItemStack stack) {
        if (com.drehverschluss.tradescope.mystery.Mystery.isMystery(stack)) {
            refuse(text("mystery.window.refuse.mystery"));
            return;
        }
        draft.setPicture(stack);
        trial = null;
        play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    private void add(ItemStack stack) {
        if (draft.way() == Way.NOTHING && !com.drehverschluss.tradescope.wanted.FtbFilter.isFilter(stack)) draft.choose(Kind.OWN);
        Component why = draft.add(stack);
        trial = null;
        if (why != null) refuse(why);
        else {
            play(SoundEvents.UI_BUTTON_CLICK.value());
            if (!com.drehverschluss.tradescope.wanted.FtbFilter.isFilter(stack)) return;
            scroll = 0;
            int stacking = draft.stacking();
            showNotice(stacking == 0 ? text("mystery.window.filter.found", draft.items().size()) : text("mystery.window.filter.found_stacking", draft.items().size(), stacking), ChatFormatting.GREEN);
        }
    }

    /** A click with Shift in the inventory: first the picture, then the content. */
    @Override
    void offerStack(Slot slot, int button) {
        if (isBusy() || dialog != null || naming != null) return;
        if (page == Page.MAIN && draft.way() == Way.NOTHING) picture(slot.getItem().copy());
        else add(slot.getItem().copy());
    }

    /** What lies on the table of the trade window behind the editor follows. */
    @Override
    void inventoryMoved() {
        if (parent != null) parent.inventoryMoved();
    }

    @Override
    public boolean isHolding() {
        return !pointer.isEmpty();
    }

    @Override
    public boolean hasItemInHand() {
        return !hand.isEmpty();
    }

    @Override
    public void hold(ItemStack stack, double mouseX, double mouseY, int button) {
        ownClick(button); // or letting go of it beside the window would throw away what is in the hand
        if (isBusy() || dialog != null || naming != null) return;
        open = null;
        pointer.hold(stack, mouseX, mouseY, button);
    }

    // ---------------------------------------------------------------- odds

    /** With RarityCore its own colors. */
    private int color(int tier) {
        return draft.mods().rarity() && com.drehverschluss.tradescope.value.Rarity.isThere() ? com.drehverschluss.tradescope.value.Rarity.color(tier) | 0xFF000000 : TIERS[Math.clamp(tier, 1, TIERS.length) - 1];
    }

    private Component tierName(int tier) {
        return draft.mods().rarity() ? Component.literal(com.drehverschluss.tradescope.wanted.Rarities.level(tier).getString()) : text("mystery.window.tier", tier);
    }

    private List<Row> rows() {
        Odds odds = draft.odds();
        List<Row> rows = new ArrayList<>();
        Component steps = muted(text("mystery.window.odds.steps"));
        int plain = style().color(StyleColor.FIELD_TEXT);
        if (draft.isBook()) {
            rows.add(new Row(text("mystery.window.book.three"), plain, odds.three(), (all, share) -> all.withBooks(all.two(), share), List.of(text("mystery.window.book.three.hint"), steps)));
            rows.add(new Row(text("mystery.window.book.two"), plain, odds.two(), (all, share) -> all.withBooks(share, all.three()), List.of(text("mystery.window.book.two.hint"), steps)));
            rows.add(new Row(text("mystery.window.book.one"), plain, Fraction.of(1).minus(odds.two()).minus(odds.three()), null, List.of(text("mystery.window.rest"))));
            return rows;
        }
        if (draft.way() != Way.TABLE) for (int tier : draft.tiers()) {
            boolean rest = tier == odds.rest();
            List<Component> hint = new ArrayList<>(List.of(rest ? text("mystery.window.rest") : draft.mods().rarity() ? text("mystery.window.odds.level", tierName(tier)) : text("mystery.window.odds.tier", tier)));
            if (draft.isEmpty(tier)) hint.add(text("mystery.window.odds.empty").withStyle(ChatFormatting.YELLOW));
            if (!rest) hint.add(steps);
            rows.add(new Row(tierName(tier), color(tier), odds.share(tier), rest ? null : (all, share) -> all.with(tier, share), hint));
        }
        if (draft.mods().affixes()) rows.add(new Row(text("mystery.window.affixes"), plain, odds.affixes(), Odds::withAffixes, List.of(text("mystery.window.affixes.hint"), muted(text("mystery.window.affixes.world_tier")), steps)));
        else rows.add(new Row(text("mystery.window.enchanted.short"), plain, odds.enchanted(), Odds::withEnchanted, List.of(text("mystery.window.enchanted.hint", odds.from(), odds.to()), steps)));
        if (draft.mods().power()) rows.add(new Row(text("mystery.window.power"), plain, Fraction.ZERO, null, powerHint(), range(power())));
        return rows;
    }

    // ---------------------------------------------------------------- power levels

    private Power power() {
        return draft.odds().power().with(draft.mods());
    }

    /** "1–5", or "+0–2" on top of the world tier. */
    private static String range(Power power) {
        String ends = power.from() + (power.from() == power.to() ? "" : "\u2013" + power.to());
        return power.mode() == Mode.OFF ? text("mystery.window.power.off").getString() : power.mode() == Mode.WORLD_TIER ? "+" + ends : ends;
    }

    private List<Component> powerHint() {
        Power power = power();
        List<Component> lines = new ArrayList<>(List.of(switch (power.mode()) {
            case OFF -> text("mystery.window.power.off.hint");
            case FIXED -> power.from() == power.to() ? text("mystery.window.power.fixed.one", power.from()) : text("mystery.window.power.fixed.range", power.from(), power.to());
            case WORLD_TIER -> power.to() == 0 ? text("mystery.window.power.world.same") : power.from() == power.to() ? text("mystery.window.power.world.one", power.from()) : text("mystery.window.power.world.range", power.from(), power.to());
        }));
        if (power.from() != power.to()) lines.add(muted(text("mystery.window.power.half")));
        lines.add(muted(text("mystery.window.power.click")));
        return lines;
    }

    private List<Mode> modes() {
        return draft.mods().affixes() ? List.of(Mode.OFF, Mode.FIXED, Mode.WORLD_TIER) : List.of(Mode.OFF, Mode.FIXED);
    }

    private static Component modeName(Mode mode) {
        return text("mystery.window.power." + (mode == Mode.OFF ? "off" : mode == Mode.FIXED ? "fixed" : "world"));
    }

    private int modeAt(double x, double y) {
        return page == Page.POWER && inside(x, y, VALUES_X, MODES_Y, WIDE, modes().size() * MODE) ? (int) (y - MODES_Y) / MODE : -1;
    }

    /** 0 for the lowest level and 1 for the highest one. */
    private int endAt(double x, double y) {
        return page == Page.POWER && power().mode() != Mode.OFF && inside(x, y, VALUES_X, ENDS_Y, WIDE, 2 * END) ? (int) (y - ENDS_Y) / END : -1;
    }

    private void setPower(Power power) {
        if (power.mode() == Mode.FIXED) fixed = power;
        else if (power.mode() == Mode.WORLD_TIER) world = power;
        change(odds -> odds.withPower(power));
    }

    private void choose(Mode mode) {
        Power now = power();
        if (now.mode() == Mode.FIXED) fixed = now;
        else if (now.mode() == Mode.WORLD_TIER) world = now;
        setPower(mode == Mode.OFF ? Power.OFF : mode == Mode.FIXED ? fixed : world);
        play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    /** The other end follows, so the lowest level is never above the highest one. */
    private void setEnd(int end, long level) {
        Power now = power();
        int to = (int) Math.clamp(level, now.mode() == Mode.FIXED ? 1 : 0, Power.MOST);
        setPower(new Power(now.mode(), end == 0 ? to : Math.min(now.from(), to), end == 0 ? Math.max(now.to(), to) : to));
    }

    private int end(int end) {
        return end == 0 ? power().from() : power().to();
    }

    private void clickEnd(int end, double x) {
        int by = hasShiftDown() ? LARGE_STEP : 1;
        if (x >= MINUS_X && x < MINUS_X + STEP || x >= PLUS_X && x < PLUS_X + STEP) {
            setEnd(end, end(end) + (x >= PLUS_X ? by : -by));
            play(SoundEvents.UI_BUTTON_CLICK.value());
        } else if (x >= NUMBER_X && x < PLUS_X) openBox(end, NUMBER_X - 12, ENDS_Y + end * END, STEP, "\\d*", "" + end(end));
    }

    private void powerPage(GuiGraphics graphics, Style style, int headings, int x, int y) {
        label(graphics, style, text("mystery.window.power"), FIELD_X + 1, headings, FIELD_WIDTH);
        Power power = power();
        List<Mode> modes = modes();
        for (int i = 0; i < modes.size(); i++) {
            boolean on = modes.get(i) == power.mode();
            FieldParts.check(graphics, style, VALUES_X, MODES_Y + i * MODE, on, modeAt(x, y) == i);
            graphics.drawString(font, fit(modeName(modes.get(i)), VALUES_X + 14, MODES_Y + 1 + i * MODE, WIDE - 14), VALUES_X + 14, MODES_Y + 1 + i * MODE, style.color(on ? StyleColor.FIELD_TEXT : StyleColor.FIELD_MUTED));
        }
        if (power.mode() == Mode.OFF) return;
        for (int end = 0; end < 2; end++) {
            int rowY = ENDS_Y + end * END;
            boolean hovered = endAt(x, y) == end;
            graphics.drawString(font, fit(text(end == 0 ? "mystery.window.power.from" : "mystery.window.power.to"), VALUES_X, rowY + 2, MINUS_X - VALUES_X - 2), VALUES_X, rowY + 2, style.color(StyleColor.FIELD_TEXT));
            FieldParts.small(graphics, style, StyleSprite.ICON_MINUS, MINUS_X, rowY, hovered && x >= MINUS_X && x < MINUS_X + STEP);
            FieldParts.small(graphics, style, StyleSprite.ICON_PLUS, PLUS_X, rowY, hovered && x >= PLUS_X && x < PLUS_X + STEP);
            if (number == null || numberRow != end) number(graphics, (power.mode() == Mode.WORLD_TIER ? "+" : "") + end(end), NUMBER_MIDDLE, rowY + 2, NUMBER_WIDTH, style.color(StyleColor.FIELD_TEXT));
        }
        String example = power.mode() == Mode.WORLD_TIER ? text("mystery.window.power.example.world", range(new Power(Mode.FIXED, power.least(EXAMPLE_TIER), power.least(EXAMPLE_TIER) + power.to() - power.from()))).getString()
            : text("mystery.window.power.example.fixed", power.to(), rounded(power.share(power.to() - power.from()))).getString();
        graphics.drawString(font, fit(Component.literal(example), VALUES_X, EXAMPLE_Y, WIDE), VALUES_X, EXAMPLE_Y, style.color(StyleColor.FIELD_MUTED));
    }

    /** "3.2%", or "1:127" for something very rare. */
    private static String rounded(Fraction share) {
        return share.numerator() == 1 && share.denominator() >= 100 ? share(share) : Percent.of(share(new Fraction(share.times(1000).plus(new Fraction(1, 2)).floor(), 1000))).getString();
    }

    /** What came out of a try, one line for each level. */
    private List<Component> levelsHint() {
        List<Component> lines = new ArrayList<>(List.of(text("mystery.window.power")));
        List<Integer> levels = trial.levels().keySet().stream().filter(level -> level > 0).sorted().toList();
        levels.stream().limit(MOST_LEVELS).forEach(level -> lines.add(muted(text("mystery.window.power.level", level, trial.levels().get(level)))));
        if (levels.size() > MOST_LEVELS) lines.add(muted(text("mystery.window.power.more", levels.size() - MOST_LEVELS)));
        if (trial.levels().getOrDefault(0, 0) > 0) lines.add(muted(text("mystery.window.power.without", trial.levels().get(0))));
        return lines;
    }

    /** Seven names of RarityCore need the room of the two small buttons. Wheel and typing do the same. */
    private boolean hasButtons(List<Row> rows) {
        return rows.stream().allMatch(row -> row.shown != null || font.width(row.name) <= MINUS_X - VALUES_X - 2) && rowHeight(rows.size()) > 8;
    }

    private int numberMiddle(boolean buttons, String number) {
        return buttons ? NUMBER_MIDDLE : VALUES_X + WIDE - (font.width(number) <= NUMBER_WIDTH || !TinyFont.canWrite(number) ? font.width(number) : TinyFont.width(number)) / 2 - 1;
    }

    private int rowHeight(int rows) {
        return Math.min(MOST_ROW, (FIELD_HEIGHT - 1) / rows);
    }

    /** Where a line begins below the edge of the field. Many of them share all the room there is. */
    private static int rowTop(int row, int rows, int height) {
        return Math.min(row * MOST_ROW, row * height / rows);
    }

    private static int rowAt(double y, int rows, int height) {
        for (int row = rows - 1; row >= 0; row--) if (y >= rowTop(row, rows, height)) return row;
        return -1;
    }

    private int rowAt(double x, double y) {
        if (page != Page.ODDS || !inside(x, y, VALUES_X, FIELD_Y + 1, WIDE, FIELD_HEIGHT)) return -1;
        int rows = rows().size(), row = rowAt(y - FIELD_Y - 1, rows, FIELD_HEIGHT - 1);
        return y - FIELD_Y - 1 < rowTop(row, rows, FIELD_HEIGHT - 1) + MOST_ROW ? row : -1;
    }

    private void change(Row row, Fraction share) {
        if (row.set != null && share != null) change(odds -> row.set.apply(odds, share));
    }

    private void change(java.util.function.UnaryOperator<Odds> change) {
        Odds before = draft.odds();
        draft.change(change);
        boolean everybody = !draft.hasOwnOdds();
        trial = null;
        if (everybody && !told && !draft.odds().equals(before)) {
            told = true;
            showNotice(text("mystery.window.odds.all.notice"), ChatFormatting.YELLOW);
        }
    }

    private void clickRow(int index, double x) {
        Row row = rows().get(index);
        if (row.shown != null) {
            show(Page.POWER);
            play(SoundEvents.UI_BUTTON_CLICK.value());
        }
        if (row.set == null || isBusy()) return;
        int by = hasShiftDown() ? LARGE_STEP : 1;
        if (!hasButtons(rows())) {
            openNumber(index);
            return;
        }
        if (x >= MINUS_X && x < MINUS_X + STEP) step(row, -by);
        else if (x >= PLUS_X && x < PLUS_X + STEP) step(row, by);
        else if (x >= NUMBER_X && x < PLUS_X) openNumber(index);
    }

    private void step(Row row, int by) {
        change(row, Odds.step(row.share, by));
        play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    private void openNumber(int row) {
        closeNumber(true);
        int height = rowHeight(rows().size());
        openBox(row, NUMBER_X - 12, FIELD_Y + 1 + rowTop(row, rows().size(), FIELD_HEIGHT - 1) - (hasButtons(rows()) ? 0 : 1), hasButtons(rows()) ? Math.min(STEP, height) : STEP, "[\\d.,:% ]*", share(rows().get(row).share));
    }

    private void openBox(int row, int x, int y, int height, String letters, String now) {
        closeNumber(true);
        numberRow = row;
        number = addRenderableWidget(new SearchBox(font, left + x, top + y, PLUS_X - NUMBER_X + 24, height, null));
        number.style = this::style;
        number.setMaxLength(12);
        number.setFilter(typed -> typed.matches(letters));
        number.setValue(now);
        number.moveCursorToEnd(false);
        number.setHighlightPos(0);
        setFocused(number);
    }

    private void closeNumber(boolean use) {
        if (number == null) return;
        SearchBox box = number;
        number = null;
        removeWidget(box);
        setFocused(null);
        if (page == Page.POWER) {
            if (use && !box.getValue().isBlank()) setEnd(numberRow, Long.parseLong(box.getValue()));
            return;
        }
        if (!use || numberRow >= rows().size() || box.getValue().equals(share(rows().get(numberRow).share))) return;
        Fraction typed = Odds.typed(box.getValue());
        if (typed == null) refuse(text("mystery.window.odds.typed"));
        else change(rows().get(numberRow), typed);
    }

    /** "8", "0,5" or "1:1000", in the way of the language and without a sign for percent. */
    static String share(Fraction share) {
        String text = Odds.number(share);
        int point = text.indexOf('.');
        return point < 0 ? text : Component.translatable("tradescope.number.tenths", text.substring(0, point), text.substring(point + 1)).getString();
    }

    // ---------------------------------------------------------------- mouse and keys

    /** Also with the tabs above the field. */
    private int tabAt(double x, double y) {
        if (page != Page.ODDS || !inside(x, y, FIELD_X, tabY(), FIELD_WIDTH, LINE)) return -1;
        return x < FIELD_X + tabWidth(0) ? 0 : 1;
    }

    private int tabY() {
        return TradeScreen.HEADING_Y + offsets.headings() - 3;
    }

    private int tabWidth(int tab) {
        int first = font.width(text("mystery.window.odds.all")), second = font.width(text("mystery.window.odds.only")), left = (FIELD_WIDTH - 1 + first - second) / 2;
        return tab == 0 ? left : FIELD_WIDTH - 1 - left;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double x = mouseX - left, y = mouseY - top;
        if (dialog != null) {
            dialog.click(mouseX, mouseY, button);
            return ownClick(button);
        }
        if (naming != null) {
            NameBox before = naming;
            if (!before.click(x, y) && naming == before) naming = null;
            return ownClick(button);
        }
        if (open != null) {
            Dropdown before = open;
            boolean stays = before.click(x, y, hasShiftDown());
            if (!stays && open == before) open = null;
            if (stays || before.contains(x, y) || before.isOnAnchor(x, y)) return ownClick(button);
        }
        update();
        if (number != null) {
            if (number.isMouseOver(mouseX, mouseY)) {
                super.mouseClicked(mouseX, mouseY, button);
                return ownClick(button);
            }
            closeNumber(true);
        }
        GuiEventListener widget = children().stream().filter(child -> child.isMouseOver(mouseX, mouseY)).findFirst().orElse(null);
        if (getFocused() == table && widget != table) useTable();
        if (widget == null && pointer.leavesToGame(x, y)) {
            boolean notes = hasShiftDown() && hand.isEmpty();
            super.mouseClicked(mouseX, mouseY, button);
            if (notes) ownClick(button); // in a chest a double click with Shift takes all of a kind, here it would note all of them down
        } else {
            if (widget != null && pointer.isEmpty()) super.mouseClicked(mouseX, mouseY, button);
            else if (!isBusy() && (button == 0 || button == 1)) clickPlace(x, y, mouseX, mouseY, button);
            ownClick(button);
        }
        if (!(getFocused() instanceof SearchBox box) || !box.isMouseOver(mouseX, mouseY) && box != number) setFocused(null); // or Enter would press the button again
        return true;
    }

    private void clickPlace(double x, double y, double mouseX, double mouseY, int button) {
        if (pointer.clickTab(x, y) || pointer.click(mouseX, mouseY, button, itemTargets())) return;
        if (button == 0 && mostScroll() > 0 && inside(x, y, TradeScreen.SCROLLER_X, TradeScreen.SCROLLER_Y, TradeScreen.SCROLLER_WIDTH, scrollTrack())) {
            scrolling = true;
            dragScroller(y);
        } else if (inside(x, y, ALL_X, ALL_Y, ALL_WIDTH, LINE)) open = new Dropdown(goods(), this::style, ALL_X, ALL_Y, ALL_WIDTH, ALL_WIDTH);
        else if (cellAt(x, y) >= 0) clickCell(cellAt(x, y));
        else if (page == Page.MAIN && inside(x, y, KIND_X, KIND_Y, VALUES_X + WIDE - KIND_X, LINE)) open = new Dropdown(kinds(), this::style, KIND_X, KIND_Y, VALUES_X + WIDE - KIND_X, 96);
        else if (page == Page.MAIN && draft.hasPicture() && inside(x, y, VALUES_X, PICTURE_Y, 18, 18)) {
            draft.removePicture();
            play(SoundEvents.UI_BUTTON_CLICK.value());
        } else if (tabAt(x, y) >= 0) {
            draft.setOwnOdds(tabAt(x, y) == 1);
            trial = null;
            play(SoundEvents.UI_BUTTON_CLICK.value());
        } else if (rowAt(x, y) >= 0) clickRow(rowAt(x, y), x);
        else if (modeAt(x, y) >= 0) choose(modes().get(modeAt(x, y)));
        else if (endAt(x, y) >= 0) clickEnd(endAt(x, y), x);
    }

    private int scrollTrack() {
        return TradeScreen.SCROLL_TRACK + MerchantWindow.extraHeight();
    }

    private void dragScroller(double y) {
        scrollTo((int) Math.round((y - TradeScreen.SCROLLER_Y - TradeScreen.SCROLLER_HEIGHT / 2.0) / (scrollTrack() - TradeScreen.SCROLLER_HEIGHT) * mostScroll()));
    }

    /** The name of a loot table counts as soon as the field is left. */
    private void useTable() {
        if (page != Page.MORE || table.getValue().equals(draft.table())) return;
        draft.setTable(table.getValue());
        trial = null;
        if (!table.getValue().isBlank() && draft.way() != Way.TABLE) refuse(text("mystery.window.table.wrong"));
        table.setValue(draft.table());
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dialog != null || naming != null) return true;
        if (open != null) open.drag(mouseY - top);
        else if (scrolling) dragScroller(mouseY - top);
        else if (getFocused() instanceof SearchBox box) box.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        else super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        scrolling = false;
        if (open != null) open.release();
        pointer.release(mouseX, mouseY, button, itemTargets());
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (dialog != null || naming != null || isBusy() || scrollY == 0) return true;
        double x = mouseX - left, y = mouseY - top;
        int by = scrollY > 0 ? 1 : -1, cell = cellAt(x, y);
        if (open != null) open.wheel(x, y, by, hasShiftDown());
        else if (hasShiftDown() && cell >= 0 && !isPlus(cell) && !draft.isBook() && !showsTrial() && draft.mods().rarity()) refuse(text("mystery.window.rarity_core"));
        else if (page == Page.TRY && inside(x, y, FIELD_X, FIELD_Y, FIELD_WIDTH, FIELD_HEIGHT)) triedScroll -= by;
        else if (hasShiftDown() && cell >= 0 && !isPlus(cell) && !draft.isBook() && !showsTrial()) tier(draft.items().get(cell), by);
        else if (inside(x, y, 0, 0, TradeScreen.SCROLLER_X + TradeScreen.SCROLLER_WIDTH + 1, windowHeight())) scrollTo(scroll - by * 18);
        else if (rowAt(x, y) >= 0 && number == null && rows().get(rowAt(x, y)).set != null) change(rows().get(rowAt(x, y)), Odds.step(rows().get(rowAt(x, y)).share, hasShiftDown() ? by * LARGE_STEP : by));
        else if (endAt(x, y) >= 0 && number == null) setEnd(endAt(x, y), end(endAt(x, y)) + (hasShiftDown() ? by * LARGE_STEP : by));
        return true;
    }

    /** The list is sorted by tier, so the item goes to another place. */
    private void tier(Item item, int by) {
        draft.setTier(item, item.choice().tier() + by);
        trial = null;
    }

    /** Every key is a letter then, other mods do not get to see it. */
    public boolean isWriting() {
        return dialog == null && (naming != null || open != null && open.isWriting() || getFocused() instanceof SearchBox);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean escape = keyCode == GLFW.GLFW_KEY_ESCAPE, enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
        if (dialog != null) {
            if (escape) dialog.dismiss();
            else if (enter) dialog.confirm();
            return true;
        }
        if (naming != null) {
            NameBox before = naming;
            if (!before.key(keyCode, scanCode, modifiers) && naming == before) {
                naming = null;
                if (escape) leaveWhenSaved = false;
            }
            return true;
        }
        if (open != null) {
            Dropdown before = open;
            if ((escape || !before.key(keyCode, scanCode, modifiers)) && open == before) open = null;
            return true;
        }
        if (number != null) {
            if (escape) closeNumber(false);
            else if (enter || keyCode == GLFW.GLFW_KEY_TAB) closeNumber(true);
            else number.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (getFocused() instanceof SearchBox box) {
            if (escape || enter || keyCode == GLFW.GLFW_KEY_TAB) {
                useTable();
                setFocused(null);
            } else box.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (escape && !pointer.isEmpty()) {
            pointer.putBack();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_TAB || keyCode >= GLFW.GLFW_KEY_RIGHT && keyCode <= GLFW.GLFW_KEY_UP) return true; // no button has the focus here
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char letter, int modifiers) {
        if (dialog != null) return true;
        if (naming != null) naming.type(letter, modifiers);
        else if (open != null) open.type(letter, modifiers);
        else return super.charTyped(letter, modifiers);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        followStyle();
        update();
        boolean covered = dialog != null || naming != null;
        int x = covered ? HIDDEN : mouseX, y = covered ? HIDDEN : mouseY;
        boolean below = open != null && open.contains(x - left, y - top); // nothing under an open list may light up
        super.render(graphics, below ? HIDDEN : x, below ? HIDDEN : y, partialTick);
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        if (open != null) open.draw(graphics, x - left, y - top, left, top);
        if (naming != null) naming.draw(graphics, mouseX - left, mouseY - top);
        graphics.pose().popPose();
        notice(graphics);
        if (dialog != null) dialog.render(graphics, font, style(), mouseX, mouseY, partialTick);
        else if (naming != null) hint(graphics, naming.hint(mouseX - left, mouseY - top), mouseX, mouseY);
        else if (!pointer.isEmpty()) pointer.drawPattern(graphics, mouseX, mouseY);
        else if (!scrolling) showTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        Style style = style();
        shortened.clear();
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        background(graphics, style, MerchantWindow.showsHotbar() ? style.background().editorHotbar() : style.background().editor(), windowHeight(), style.background().linear());
        int headings = TradeScreen.HEADING_Y + offsets.headings(), x = mouseX - left, y = mouseY - top;
        label(graphics, style, text("mystery.window.title"), 8, 8, ALL_X - 12);
        FieldParts.closed(graphics, style, fit(draft.isNew() ? text("mystery.new") : draft.name(), ALL_X + 3, ALL_Y + 2, FieldParts.room(ALL_WIDTH)), ALL_X, ALL_Y, ALL_WIDTH, inside(x, y, ALL_X, ALL_Y, ALL_WIDTH, LINE), true);
        list(graphics, style, headings, x, y);
        switch (page) {
            case MAIN -> main(graphics, style, headings, x, y);
            case ODDS -> odds(graphics, style, x, y);
            case POWER -> powerPage(graphics, style, headings, x, y);
            case MORE -> {
                label(graphics, style, text("mystery.window.more"), FIELD_X + 1, headings, FIELD_WIDTH);
                fieldLabel(graphics, style, text("mystery.window.tooltip"), FIELD_Y + 1);
                fieldLabel(graphics, style, text("mystery.window.table"), FIELD_Y + 30);
            }
            case TRY -> trial(graphics, style, headings);
        }
        label(graphics, style, text("mystery.window.state"), RIGHT_X + 1, headings, RIGHT_WIDTH);
        String state = fit(text("mystery.window.state." + draft.view.origin().name().toLowerCase(java.util.Locale.ROOT)), RIGHT_X + 2, STATE_Y, RIGHT_WIDTH - 4);
        graphics.drawString(font, state, RIGHT_X + (RIGHT_WIDTH - font.width(state) + 1) / 2, STATE_Y, style.color(StyleColor.FIELD_TEXT));
        pointer.draw(graphics, style, x, y);
        graphics.pose().popPose();
    }

    private void fieldLabel(GuiGraphics graphics, Style style, Component text, int y) {
        graphics.drawString(font, fit(text, VALUES_X, y, WIDE), VALUES_X, y, style.color(StyleColor.FIELD_TEXT));
    }

    private void main(GuiGraphics graphics, Style style, int headings, int x, int y) {
        label(graphics, style, text("mystery.window.picture"), FIELD_X + 1, headings, KIND_X - FIELD_X - 1);
        label(graphics, style, text("mystery.window.content"), KIND_X + 1, headings, FIELD_X + FIELD_WIDTH - KIND_X);
        boolean nothing = (draft.way() == Way.NOTHING || draft.way() == Way.FILTER && draft.items().isEmpty()) && !draft.hasPicture();
        tag(graphics, style, VALUES_X, PICTURE_Y, !nothing);
        if (nothing) EditorList.plus(graphics, style, VALUES_X, PICTURE_Y);
        else item(graphics, draft.closed(), 1, null, VALUES_X + 1, PICTURE_Y + 1);
        if (inside(x, y, VALUES_X, PICTURE_Y, 18, 18)) highlight(graphics, VALUES_X + 1, PICTURE_Y + 1);
        int width = VALUES_X + WIDE - KIND_X;
        FieldParts.closed(graphics, style, fit(draft.kindName(), KIND_X + 3, KIND_Y + 2, FieldParts.room(width)), KIND_X, KIND_Y, width, inside(x, y, KIND_X, KIND_Y, width, LINE), draft.way() != Way.NOTHING);
    }

    private void odds(GuiGraphics graphics, Style style, int x, int y) {
        for (int tab = 0; tab < 2; tab++) {
            boolean chosen = draft.hasOwnOdds() == (tab == 1);
            FieldParts.button(graphics, style, text(tab == 0 ? "mystery.window.odds.all" : "mystery.window.odds.only").getString(), tab == 0 ? FIELD_X : FIELD_X + tabWidth(0) + 1, tabY(), tabWidth(tab), LINE, chosen || tabAt(x, y) == tab, true);
            if (chosen) graphics.fill(tab == 0 ? FIELD_X + 2 : FIELD_X + tabWidth(0) + 3, tabY() + LINE - 2, FIELD_X + (tab == 0 ? 0 : tabWidth(0) + 1) + tabWidth(tab) - 2, tabY() + LINE - 1, style.color(StyleColor.FIELD_GAIN));
        }
        List<Row> rows = rows();
        int height = rowHeight(rows.size()), hovered = rowAt(x, y);
        boolean buttons = hasButtons(rows);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int rowY = FIELD_Y + 1 + rowTop(i, rows.size(), FIELD_HEIGHT - 1), textY = rowY + (height > 10 ? 2 : 1);
            if ((!buttons || row.shown != null) && hovered == i && (row.set != null || row.shown != null)) graphics.fill(VALUES_X - 2, rowY, VALUES_X + WIDE + 1, rowY + height, 0x30FFFFFF);
            String shown = row.shown != null ? row.shown : share(row.share);
            if (row.shown != null) {
                graphics.drawString(font, fit(row.name, VALUES_X, textY, 2 * numberMiddle(false, shown) - VALUES_X - WIDE - VALUES_X), VALUES_X, textY, row.color);
                number(graphics, shown, numberMiddle(false, shown), textY, NUMBER_WIDTH, style.color(StyleColor.FIELD_TEXT));
                continue;
            }
            graphics.drawString(font, fit(row.name, VALUES_X, textY, (buttons ? MINUS_X : 2 * numberMiddle(false, shown) - VALUES_X - WIDE) - VALUES_X - 2), VALUES_X, textY, row.color);
            if (!buttons) {
                if (number == null || numberRow != i) number(graphics, shown, numberMiddle(false, shown), textY, NUMBER_WIDTH, style.color(row.set == null ? StyleColor.FIELD_MUTED : StyleColor.FIELD_TEXT));
                continue;
            }
            if (row.set != null && height > 10) {
                FieldParts.small(graphics, style, StyleSprite.ICON_MINUS, MINUS_X, rowY, hovered == i && x >= MINUS_X && x < MINUS_X + STEP);
                FieldParts.small(graphics, style, StyleSprite.ICON_PLUS, PLUS_X, rowY, hovered == i && x >= PLUS_X && x < PLUS_X + STEP);
            } else if (row.set != null) {
                graphics.drawString(font, "-", MINUS_X + 3, textY, style.color(StyleColor.FIELD_TEXT));
                graphics.drawString(font, "+", PLUS_X + 3, textY, style.color(StyleColor.FIELD_TEXT));
            }
            if (number == null || numberRow != i) number(graphics, shown, NUMBER_MIDDLE, textY, NUMBER_WIDTH, style.color(row.set == null ? StyleColor.FIELD_MUTED : StyleColor.FIELD_TEXT));
        }
    }

    private void number(GuiGraphics graphics, String text, int middle, int y, int width, int color) {
        if (font.width(text) <= width || !TinyFont.canWrite(text)) graphics.drawString(font, text, middle - font.width(text) / 2, y, color);
        else TinyFont.draw(graphics, text, middle - TinyFont.width(text) / 2, y + 1, color);
    }

    /** What came out of a try, and beside it in small letters what is set. */
    private void trial(GuiGraphics graphics, Style style, int headings) {
        if (trial == null) return;
        label(graphics, style, text("mystery.window.tries", trial.tries()), FIELD_X + 1, headings, FIELD_WIDTH);
        List<Row> rows = tried();
        int height = triedHeight(rows.size()), most = (FIELD_HEIGHT - 2) / height;
        triedScroll = Math.clamp(triedScroll, 0, Math.max(0, rows.size() - most));
        for (int i = 0; i < Math.min(most, rows.size()); i++) {
            Row row = rows.get(i + triedScroll);
            int y = FIELD_Y + 2 + (rows.size() > most ? i * height : rowTop(i, rows.size(), FIELD_HEIGHT - 2));
            String times = row.shown != null ? row.shown : "" + row.share.numerator();
            graphics.drawString(font, fit(row.name, VALUES_X, y, WIDE - font.width(times) - 3), VALUES_X, y, row.color);
            graphics.drawString(font, times, VALUES_X + WIDE - font.width(times), y, style.color(StyleColor.FIELD_TEXT));
        }
    }

    /** Never so narrow that lines touch each other, then the wheel shows the rest. */
    private static int triedHeight(int rows) {
        return Math.clamp((FIELD_HEIGHT - 2) / Math.max(1, rows), 8, MOST_ROW);
    }

    /** One line for each thing that was counted, the number is the share here. */
    private List<Row> tried() {
        List<Row> rows = new ArrayList<>();
        int plain = style().color(StyleColor.FIELD_TEXT);
        if (!trial.books().isEmpty()) {
            Odds odds = draft.odds();
            List<Fraction> set = List.of(Fraction.of(1).minus(odds.two()).minus(odds.three()), odds.two(), odds.three());
            for (int i = 2; i >= 0; i--) rows.add(new Row(text("mystery.window.book." + List.of("one", "two", "three").get(i)), plain, Fraction.of(trial.books().get(i)), null, List.of(text("mystery.window.set", share(set.get(i))))));
            rows.add(new Row(text("mystery.window.book.matching"), color(4), Fraction.of(trial.matching()), null, List.of(text("mystery.window.book.matching.hint"))));
            rows.add(new Row(text("mystery.window.book.perfect"), color(5), Fraction.of(trial.perfect()), null, List.of(text("mystery.window.book.perfect.hint"))));
            return rows;
        }
        for (int tier = Odds.MOST_TIERS; tier > 0; tier--) {
            boolean possible = draft.way() != Way.TABLE && draft.share(tier).signum() > 0;
            if (possible && draft.mods().rarity() && tier >= com.drehverschluss.tradescope.mystery.MysteryMods.MYTHICAL) {
                rows.add(new Row(tierName(tier), color(tier), Fraction.ZERO, null, List.of(text("mystery.window.calculated", trial.tries()), muted(text("mystery.window.calculated.times", trial.tiers().getOrDefault(tier, 0)))), share(draft.share(tier))));
                continue;
            }
            if (possible || trial.tiers().containsKey(tier)) rows.add(new Row(tierName(tier), color(tier), Fraction.of(trial.tiers().getOrDefault(tier, 0)), null, possible ? List.of(text("mystery.window.set", share(draft.share(tier)))) : List.of()));
        }
        rows.add(new Row(text(draft.mods().affixes() ? "mystery.window.affixes" : "mystery.window.enchanted"), plain, Fraction.of(trial.enchanted()), null, draft.mods().affixes() ? List.of(text("mystery.window.set", share(draft.odds().affixes()))) : List.of()));
        List<Integer> levels = trial.levels().keySet().stream().filter(level -> level > 0).sorted().toList();
        if (!trial.levels().isEmpty()) rows.add(new Row(text("mystery.window.power"), plain, Fraction.ZERO, null, levelsHint(), levels.isEmpty() ? "-" : range(new Power(Mode.FIXED, levels.getFirst(), levels.getLast()))));
        if (trial.nothing() > 0) rows.add(new Row(text("mystery.window.tried_nothing"), style().color(StyleColor.FIELD_PROBLEM), Fraction.of(trial.nothing()), null, List.of(text("mystery.window.tried_nothing.hint"))));
        return rows;
    }

    private void list(GuiGraphics graphics, Style style, int headings, int x, int y) {
        Way way = draft.way();
        boolean book = draft.isBook();
        int all = book ? draft.spells().size() : draft.items().size(), on = book ? (int) draft.spells().stream().filter(Spell::on).count() : (int) draft.items().stream().filter(Item::on).count();
        String count = way == Way.NOTHING || way == Way.TABLE ? "" : on == all ? "" + on : on + " / " + all;
        label(graphics, style, text("mystery.window.inside"), 8, headings, LIST_WIDTH - font.width(count));
        graphics.drawString(font, count, 103 - font.width(count), headings, style.color(StyleColor.STOCK), style.textShadow());
        if (way == Way.NOTHING || way == Way.TABLE && !showsTrial()) {
            List<FormattedCharSequence> lines = new ArrayList<>(font.split(text(way == Way.NOTHING ? "mystery.window.empty" : "mystery.window.from_table"), LIST_WIDTH - 4));
            if (way == Way.TABLE) path(draft.table()).forEach(line -> lines.add(FormattedCharSequence.forward(line, net.minecraft.network.chat.Style.EMPTY)));
            for (int i = 0; i < lines.size(); i++) graphics.drawString(font, lines.get(i), LIST_X + 2, LIST_Y + 3 + i * 10, style.color(StyleColor.STOCK), style.textShadow());
        }
        if (way == Way.FILTER && draft.items().isEmpty()) {
            List<FormattedCharSequence> lines = font.split(text("mystery.window.filter.put"), LIST_WIDTH - 4);
            for (int i = 0; i < lines.size(); i++) graphics.drawString(font, lines.get(i), LIST_X + 2, LIST_Y + 21 + i * 10, style.color(StyleColor.STOCK), style.textShadow());
        }
        graphics.enableScissor(left + LIST_X, top + LIST_Y, left + LIST_X + LIST_WIDTH, top + LIST_Y + listHeight());
        int hovered = cellAt(x, y);
        if (book) spells(graphics, style, hovered);
        else for (int cell = 0; cell < cells(); cell++) {
            int cellX = FIRST + cell % COLUMNS * 18, cellY = LIST_Y + cell / COLUMNS * 18 - scroll;
            if (cellY + 18 <= LIST_Y || cellY >= LIST_Y + listHeight()) continue;
            if (isPlus(cell)) {
                tag(graphics, style, cellX, cellY, false);
                EditorList.plus(graphics, style, cellX, cellY);
            } else {
                slots(graphics, style, StyleSprite.SLOT_LIST, cellX, cellY, 1, 1);
                cell(graphics, style, cell, cellX + 1, cellY + 1);
            }
            if (cell == hovered) highlight(graphics, cellX + 1, cellY + 1);
        }
        graphics.disableScissor();
        int offset = mostScroll() == 0 ? 0 : (scrollTrack() - TradeScreen.SCROLLER_HEIGHT) * scroll / mostScroll();
        graphics.blitSprite(style.sprite(mostScroll() == 0 ? StyleSprite.SCROLLER_DISABLED : StyleSprite.SCROLLER), TradeScreen.SCROLLER_X, TradeScreen.SCROLLER_Y + offset, TradeScreen.SCROLLER_WIDTH, TradeScreen.SCROLLER_HEIGHT);
    }

    /** The name of a loot table in lines that end behind a colon or a slash. */
    private List<String> path(String name) {
        List<String> lines = new ArrayList<>(List.of(""));
        for (String part : name.split("(?<=[:/])")) {
            String longer = lines.getLast() + part;
            if (font.width(longer) <= LIST_WIDTH - 4 || lines.getLast().isEmpty()) lines.set(lines.size() - 1, longer);
            else lines.add(part);
        }
        return lines.stream().flatMap(line -> font.getSplitter().splitLines(line, LIST_WIDTH - 4, net.minecraft.network.chat.Style.EMPTY).stream()).map(net.minecraft.network.chat.FormattedText::getString).toList();
    }

    /** The color of the tier below the item, and after a try how often it came. */
    private void cell(GuiGraphics graphics, Style style, int cell, int x, int y) {
        if (showsTrial()) {
            item(graphics, new ItemStack(trial.items().get(cell).item()), 1, null, x, y);
            times(graphics, trial.items().get(cell).times(), x, y);
            return;
        }
        Item shown = draft.items().get(cell);
        int color = color(shown.choice().tier());
        if (shown.on()) graphics.fill(x, y, x + 16, y + 16, color & 0xFFFFFF | 0x48000000);
        item(graphics, shown.choice().thing().stack(), 1, null, x, y);
        if (!shown.on()) dim(graphics, style, x, y);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 340);
        graphics.fill(x, y + 15, x + 16, y + 16, shown.on() ? color : 0xFF606060);
        graphics.pose().popPose();
        if (page == Page.TRY && trial != null && shown.on() && !shown.choice().exact()) times(graphics, trial.items().stream().filter(hit -> hit.item() == shown.choice().thing().item().value()).mapToInt(MysteryTrial.Hit::times).sum(), x, y);
    }

    private void times(GuiGraphics graphics, int times, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 350);
        String text = "" + times;
        graphics.fill(x + 15 - TinyFont.width(text), y + 9, x + 16, y + 16, 0xC0000000);
        TinyFont.draw(graphics, text, x + 16 - TinyFont.width(text), y + 10, times == 0 ? 0xFFA0A0A0 : 0xFFFFFFFF);
        graphics.pose().popPose();
    }

    private void spells(GuiGraphics graphics, Style style, int hovered) {
        for (int i = 0; i <= draft.spells().size(); i++) {
            int y = LIST_Y + i * SPELL - scroll;
            if (y + SPELL <= LIST_Y || y >= LIST_Y + listHeight()) continue;
            if (i == hovered) graphics.fill(LIST_X, y, LIST_X + LIST_WIDTH, y + SPELL, style.color(StyleColor.ROW_POINTED));
            boolean plus = i == draft.spells().size(), on = !plus && draft.spells().get(i).on();
            if (plus) graphics.drawString(font, "+", LIST_X + 3, y + 2, style.color(StyleColor.STOCK), style.textShadow());
            else FieldParts.check(graphics, style, LIST_X + 1, y + 1, on, i == hovered);
            graphics.drawString(font, fit(plus ? text("mystery.window.add_spell") : draft.spells().get(i).enchantment().value().description(), LIST_X + 13, y + 2, LIST_WIDTH - 14), LIST_X + 13, y + 2, style.color(on ? StyleColor.TEXT : StyleColor.STOCK), style.textShadow());
        }
    }

    /** The places the item at the pointer fits into. */
    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        pointer.glow(graphics, itemTargets(), mouseX, mouseY);
    }

    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.x != HIDDEN) super.renderSlot(graphics, slot); // another mod draws one of its own
    }

    // ---------------------------------------------------------------- tooltips

    /** Nothing outside of the inventory has the tooltip of an item, the hints say more. */
    @Override
    public Optional<ShownItem> shownItemAt(double mouseX, double mouseY) {
        return Optional.empty();
    }

    private static boolean isOver(StyledButton button, int x, int y, ItemWindow<?> window) {
        return button.visible && inside(x, y, button.getX() - window.left, button.getY() - window.top, button.getWidth(), button.getHeight());
    }

    /** What becomes of the item at the mouse. */
    @Nullable
    @Override
    List<Component> hintInHand(int x, int y) {
        return itemTargets().stream().anyMatch(target -> target.contains(x + left, y + top)) ? List.of(text("editor.hint.keep")) : null;
    }

    @Nullable
    @Override
    Dropdown openList() {
        return open;
    }

    @Nullable
    @Override
    List<Component> hintAt(int x, int y) {
        if (open != null) return open.contains(x, y) ? open.hint(x, y) : null;
        int cell = cellAt(x, y), row = rowAt(x, y);
        if (cell >= 0) return cellHint(cell);
        if (row >= 0) return x >= MINUS_X || !draft.isBook() || !hasButtons(rows()) ? rows().get(row).hint : List.of(rows().get(row).name, muted(rows().get(row).hint.getFirst()));
        if (page == Page.TRY && trial != null && inside(x, y, VALUES_X, FIELD_Y + 1, WIDE, FIELD_HEIGHT - 2)) {
            List<Row> rows = tried();
            int height = triedHeight(rows.size()), index = rows.size() > (FIELD_HEIGHT - 2) / height ? (y - FIELD_Y - 1) / height + triedScroll : Math.max(0, rowAt(y - FIELD_Y - 1, rows.size(), FIELD_HEIGHT - 2));
            return index < rows.size() && !rows.get(index).hint.isEmpty() ? rows.get(index).hint : shortenedAt(x, y);
        }
        if (modeAt(x, y) >= 0) {
            Mode mode = modes().get(modeAt(x, y));
            return List.of(text(mode == Mode.OFF ? "mystery.window.power.off.hint" : mode == Mode.FIXED ? "mystery.window.power.fixed.hint" : "mystery.window.power.world.hint"));
        }
        if (endAt(x, y) >= 0) return List.of(text(power().mode() == Mode.FIXED ? endAt(x, y) == 0 ? "mystery.window.power.from.hint" : "mystery.window.power.to.hint" : endAt(x, y) == 0 ? "mystery.window.power.from.world" : "mystery.window.power.to.world"), muted(text("mystery.window.power.half")), muted(text("mystery.window.power.steps")));
        if (tabAt(x, y) >= 0) return List.of(text(tabAt(x, y) == 0 ? "mystery.window.odds.all" : "mystery.window.odds.only"), muted(text(tabAt(x, y) == 0 ? "mystery.window.odds.all.hint" : "mystery.window.odds.only.hint")));
        if (isOver(save, x, y, this)) {
            if (isBusy() || !draft.isChanged()) return null;
            return draft.problem() != null ? List.of(bad(draft.problem())) : List.of(text(draft.isNew() ? "mystery.window.save.first" : draft.isGoodsChanged() ? "mystery.window.save.hint" : "mystery.window.save.odds"));
        }
        if (inside(x, y, ALL_X, ALL_Y, ALL_WIDTH, LINE)) return List.of(text("mystery.window.all"), muted(text("mystery.window.all.hint")));
        if (isOver(usual, x, y, this)) return List.of(text("mystery.window.odds.restore"));
        if (isOver(saveNew, x, y, this)) return List.of(text(draft.isNew() ? "mystery.window.save.first" : "mystery.window.save_new.hint"));
        if (isOver(oddsPage, x, y, this)) return List.of(text(draft.way() == Way.TABLE ? "mystery.window.odds.table" : draft.hasOwnOdds() ? "mystery.window.odds.own.hint" : "mystery.window.odds.hint"));
        if (isOver(tryOut, x, y, this) || isOver(again, x, y, this)) return draft.problem() != null ? List.of(bad(draft.problem())) : List.of(text("mystery.window.try.hint"));
        if (isOver(more, x, y, this)) return List.of(text("mystery.window.more.hint"));
        if (inside(x, y, RIGHT_X, 30, RIGHT_WIDTH, 24)) return stateHint();
        if (page == Page.MAIN && inside(x, y, VALUES_X, PICTURE_Y, 18, 18)) return List.of(text("mystery.window.picture"), muted(text("mystery.window.picture.put")), muted(text(draft.hasPicture() ? "mystery.window.picture.remove" : "mystery.window.picture.changes")));
        if (page == Page.MAIN && inside(x, y, KIND_X, KIND_Y, VALUES_X + WIDE - KIND_X, LINE)) return List.of(text("mystery.window.content.hint"));
        if (page == Page.MAIN && inside(x, y, VALUES_X, NAME_Y, WIDE, LINE) && !name.isFocused()) return List.of(draft.name(), muted(text("mystery.window.name.hint")));
        if (page == Page.MORE && inside(x, y, VALUES_X, FIELD_Y, WIDE, 24) && !tooltip.isFocused()) return List.of(text("mystery.window.tooltip.hint"), muted(text("mystery.window.tooltip.lines")));
        if (page == Page.MORE && inside(x, y, VALUES_X, FIELD_Y + 29, WIDE, 24) && !table.isFocused()) return List.of(text("mystery.window.table.hint"), muted(text("mystery.window.table.example")));
        return pointer.hint(x, y) != null ? pointer.hint(x, y) : shortenedAt(x, y);
    }

    private List<Component> stateHint() {
        MysteryView view = draft.view;
        if (view.origin() == Origin.NEW) return List.of(text("mystery.window.state.new.hint"));
        List<Component> lines = new ArrayList<>(List.of(text("mystery.window.save.hint"), muted(Component.literal(view.id()))));
        if (view.sold().isEmpty()) lines.add(muted(text("mystery.window.sold_by_nobody")));
        else {
            lines.add(muted(text("mystery.window.sold_by")));
            view.sold().stream().limit(6).forEach(trader -> lines.add(muted(Component.literal("- " + trader))));
            if (view.sold().size() > 6) lines.add(muted(text("hint.and_more", view.sold().size() - 6)));
        }
        return lines;
    }

    private static Component isPicked(boolean on) {
        return on ? good(text("mystery.window.on")) : bad(text("mystery.window.off"));
    }

    private List<Component> cellHint(int cell) {
        if (isPlus(cell)) return List.of(text(draft.isBook() ? "mystery.window.add_spell.hint" : draft.way() == Way.FILTER ? "mystery.window.filter.plus" : "mystery.window.plus"));
        if (showsTrial()) return List.of(trial.items().get(cell).item().getDescription(), muted(text("mystery.window.times", trial.items().get(cell).times())));
        if (draft.isBook()) {
            Spell spell = draft.spells().get(cell);
            return List.of(spell.enchantment().value().description(), isPicked(spell.on()), muted(text(spell.on() ? "mystery.window.on.click" : "mystery.window.off.click")));
        }
        Item item = draft.items().get(cell);
        int tier = item.choice().tier();
        List<Component> lines = new ArrayList<>(List.of(item.choice().thing().stack().getHoverName(), tierName(tier).copy().withColor(color(tier) & 0xFFFFFF)));
        if (item.choice().exact()) lines.add(text("mystery.window.exact"));
        lines.add(isPicked(item.on()));
        lines.add(muted(text(item.on() ? "mystery.window.on.click" : "mystery.window.off.click")));
        if (item.on()) lines.add(muted(text(draft.mods().rarity() ? "mystery.window.rarity_core" : "mystery.window.switch_tier")));
        return lines;
    }
}
