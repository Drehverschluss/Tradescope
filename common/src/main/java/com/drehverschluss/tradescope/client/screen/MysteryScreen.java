package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.bad;
import static com.drehverschluss.tradescope.client.screen.Hints.muted;
import static com.drehverschluss.tradescope.client.screen.Hints.text;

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
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * What mystery goods look like, what can come out of them and how likely that is. It opens with a right click in creative mode, or out of the editor for traders. Everything is a {@link MysteryDraft} until the
 * server has saved it. Items are only patterns: the inventory never changes, and no slot of the menu is reachable.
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

    private enum Page { MAIN, ODDS, MORE, TRY }

    /** One line with a share. @param set null: it is the rest, or cannot be changed */
    private record Row(Component name, int color, Fraction share, @Nullable BiFunction<Odds, Fraction, Odds> set, List<Component> hint) {}

    private static WeakReference<MysteryScreen> last = new WeakReference<>(null);

    @Nullable
    private final EditorScreen parent;
    /** Is told what the goods are called now, if others were made of them. */
    private final Consumer<String> becomes;
    private final boolean hand;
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
    /** The name new goods were sent with. */
    private String named = "";
    private boolean leaveWhenSaved, leaving, scrolling, told;
    private int scroll;
    private StyledButton oddsPage, more, tryOut, again, remove, saveNew, usual, save, back;
    private SearchBox name, tooltip, table;
    /** Open while a number is typed in. */
    @Nullable
    private SearchBox number;
    private int numberRow;
    @Nullable
    private MysteryAnswer missed;
    @Nullable
    private Slot displaySlot;

    /** @param parent the editor it was opened from, null for the item in the hand */
    public MysteryScreen(@Nullable EditorScreen parent, MysteryView view, Consumer<String> becomes) {
        super(parent != null ? parent.getMenu() : new InventoryMenu(Minecraft.getInstance().player.getInventory(), false, Minecraft.getInstance().player), Minecraft.getInstance().player.getInventory(), text("mystery.window.title"));
        this.parent = parent;
        this.becomes = becomes;
        hand = parent == null;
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
        for (Slot slot : menu.slots) slot.x = slot.y = HIDDEN;
        pointer.init();
        number = null;
        oddsPage = button(VALUES_X, ODDS_Y, WIDE, LINE, text("mystery.window.odds"), () -> show(Page.ODDS));
        more = button(VALUES_X, MORE_Y, WIDE, LINE, text("mystery.window.more"), () -> show(Page.MORE));
        tryOut = button(VALUES_X, TRY_Y, WIDE, LINE, text("mystery.window.try"), this::tryOut);
        again = button(VALUES_X, TRY_Y, WIDE, LINE, text("mystery.window.again"), this::tryOut);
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
        return waiting != null;
    }

    /** Everything that depends on the draft. */
    private void update() {
        boolean busy = isBusy(), main = page == Page.MAIN, changed = draft.isChanged();
        oddsPage.visible = more.visible = tryOut.visible = name.visible = main;
        name.active = tooltip.active = table.active = !busy;
        tooltip.visible = table.visible = page == Page.MORE;
        again.visible = page == Page.TRY;
        oddsPage.active = !busy && draft.way() != Way.TABLE && draft.way() != Way.NOTHING;
        oddsPage.setMessage(text(draft.hasOwnOdds() ? "mystery.window.odds.own" : "mystery.window.odds"));
        tryOut.active = again.active = !busy && draft.problem() == null;
        remove.visible = page == Page.MORE && (draft.view.origin() == Origin.OWN || draft.view.origin() == Origin.CHANGED);
        remove.setMessage(text(draft.view.origin() == Origin.OWN ? "editor.delete" : "mystery.window.restore"));
        remove.active = !busy;
        usual.visible = page == Page.ODDS && !draft.hasOwnOdds();
        usual.active = !busy && !draft.isUsualOdds();
        saveNew.visible = !usual.visible;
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
        if (!Services.NETWORK.sendToServer(new MysteryRequest(action, draft.view.id(), hand, name, json, odds, draft.base()))) return false;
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
        boolean own = draft.view.origin() == Origin.OWN;
        int sold = draft.view.sold().size();
        Component more = !own ? text("mystery.window.ask.restore") : sold == 0 ? text("mystery.window.ask.delete") : text(sold == 1 ? "mystery.window.ask.delete_sold_one" : "mystery.window.ask.delete_sold", sold);
        ask(text("editor.roll.sure").withStyle(ChatFormatting.BOLD).append(Component.literal("\n").append(more).withStyle(style -> style.withBold(false))),
            new Choice(text(own ? "editor.delete" : "mystery.window.restore"), () -> { closeDialog(); ask(Action.DELETE, ""); }), new Choice(text("editor.cancel"), this::closeDialog));
    }

    /** An answer that comes while recipes are in front of the window. */
    public static boolean receiveBehind(MysteryAnswer answer) {
        MysteryScreen window = last.get();
        if (window == null || !window.isBehind() || window.waiting == null) return false;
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
        if (page != Page.MAIN) show(Page.MAIN);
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
        if (parent != null) minecraft.setScreen(parent);
        else super.onClose();
    }

    @Override
    public void onClose() {
        if (dialog == null) back();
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
            else refuse(text("mystery.window.plus"));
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
                ClientMysteries.all().forEach(one -> options.add(new Dropdown.Option(one.item().goods(), one.item().name(), "", List.of(muted(Component.literal(one.item().goods()))), false)));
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
                for (int i = 0; i < all.size(); i++) options.add(new Dropdown.Option("" + i, all.get(i).name(), "", all.get(i).id() == null ? List.of(muted(text("mystery.kind.own.hint"))) : List.of(), false, false, i > 0 && i == all.size() - 1));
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
        if (draft.way() == Way.NOTHING) draft.choose(new Kind(null, false, Component.empty()));
        Component why = draft.add(stack);
        trial = null;
        if (why != null) refuse(why);
        else play(SoundEvents.UI_BUTTON_CLICK.value());
    }

    /** A click with Shift: first the picture, then the content. */
    private void quick(ItemStack stack) {
        if (page == Page.MAIN && draft.way() == Way.NOTHING) picture(stack);
        else add(stack);
    }

    @Override
    public boolean isHolding() {
        return !pointer.isEmpty();
    }

    @Override
    public void hold(ItemStack stack, double mouseX, double mouseY, int button) {
        if (isBusy() || dialog != null || naming != null) return;
        open = null;
        pointer.hold(stack, mouseX - left, mouseY - top, button);
    }

    // ---------------------------------------------------------------- odds

    private static int color(int tier) {
        return TIERS[Math.clamp(tier, 1, TIERS.length) - 1];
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
        for (int tier : draft.tiers()) {
            boolean rest = tier == odds.rest();
            List<Component> hint = new ArrayList<>(List.of(rest ? text("mystery.window.rest") : text("mystery.window.odds.tier", tier)));
            if (draft.isEmpty(tier)) hint.add(text("mystery.window.odds.empty").withStyle(ChatFormatting.YELLOW));
            if (!rest) hint.add(steps);
            rows.add(new Row(text("mystery.window.tier", tier), color(tier), odds.share(tier), rest ? null : (all, share) -> all.with(tier, share), hint));
        }
        rows.add(new Row(text("mystery.window.enchanted.short"), plain, odds.enchanted(), Odds::withEnchanted, List.of(text("mystery.window.enchanted.hint", odds.from(), odds.to()), steps)));
        return rows;
    }

    private int rowHeight(int rows) {
        return Math.min(MOST_ROW, (FIELD_HEIGHT - 1) / rows);
    }

    private int rowAt(double x, double y) {
        if (page != Page.ODDS || !inside(x, y, VALUES_X, FIELD_Y + 1, WIDE, FIELD_HEIGHT)) return -1;
        int row = (int) (y - FIELD_Y - 1) / rowHeight(rows().size());
        return row < rows().size() ? row : -1;
    }

    private void change(Row row, Fraction share) {
        if (row.set == null || share == null) return;
        boolean everybody = !draft.hasOwnOdds();
        Odds before = draft.odds();
        draft.change(odds -> row.set.apply(odds, share));
        trial = null;
        if (everybody && !told && !draft.odds().equals(before)) {
            told = true;
            showNotice(text("mystery.window.odds.all.notice"), ChatFormatting.YELLOW);
        }
    }

    private void clickRow(int index, double x) {
        Row row = rows().get(index);
        if (row.set == null || isBusy()) return;
        int by = hasShiftDown() ? LARGE_STEP : 1;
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
        numberRow = row;
        number = addRenderableWidget(new SearchBox(font, left + NUMBER_X - 12, top + FIELD_Y + 1 + row * height, PLUS_X - NUMBER_X + 24, Math.min(STEP, height), null));
        number.style = this::style;
        number.setMaxLength(12);
        number.setFilter(typed -> typed.matches("[\\d.,:% ]*"));
        number.setValue(share(rows().get(row).share));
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
        if (!use || numberRow >= rows().size() || box.getValue().equals(share(rows().get(numberRow).share))) return;
        Fraction typed = Odds.typed(box.getValue());
        if (typed == null) refuse(text("mystery.window.odds.typed"));
        else change(rows().get(numberRow), typed);
    }

    /** "8", "0,5" or "1:1000", in the way of the language and without a sign for percent. */
    static String share(Fraction share) {
        String text = Odds.text(share).replace(" %", "");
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
            return true;
        }
        if (naming != null) {
            NameBox before = naming;
            if (!before.click(x, y) && naming == before) naming = null;
            return true;
        }
        if (open != null) {
            Dropdown before = open;
            boolean stays = before.click(x, y, hasShiftDown());
            if (!stays && open == before) open = null;
            if (stays || before.contains(x, y) || before.isOnAnchor(x, y)) return true;
        }
        update();
        if (number != null) {
            if (number.isMouseOver(mouseX, mouseY)) return super.mouseClicked(mouseX, mouseY, button);
            closeNumber(true);
        }
        GuiEventListener widget = children().stream().filter(child -> child.isMouseOver(mouseX, mouseY)).findFirst().orElse(null);
        if (getFocused() == table && widget != table) useTable();
        if (widget != null && pointer.isEmpty()) super.mouseClicked(mouseX, mouseY, button);
        else if (!isBusy() && (button == 0 || button == 1)) clickPlace(x, y, mouseX, mouseY, button);
        if (!(getFocused() instanceof SearchBox box) || !box.isMouseOver(mouseX, mouseY) && box != number) setFocused(null); // or Enter would press the button again
        return true;
    }

    private void clickPlace(double x, double y, double mouseX, double mouseY, int button) {
        if (pointer.click(mouseX, mouseY, button, itemTargets(), this::quick)) return;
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
        if (open != null) open.drag(mouseY - top);
        else if (scrolling) dragScroller(mouseY - top);
        else if (getFocused() instanceof SearchBox box) box.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        scrolling = false;
        if (open != null) open.release();
        pointer.release(mouseX, mouseY, button, itemTargets());
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (dialog != null || naming != null || isBusy() || scrollY == 0) return true;
        double x = mouseX - left, y = mouseY - top;
        int by = scrollY > 0 ? 1 : -1, cell = cellAt(x, y);
        if (open != null) open.wheel(x, y, by, hasShiftDown());
        else if (hasShiftDown() && cell >= 0 && !isPlus(cell) && !draft.isBook() && !showsTrial()) tier(draft.items().get(cell), by);
        else if (inside(x, y, 0, 0, TradeScreen.SCROLLER_X + TradeScreen.SCROLLER_WIDTH + 1, windowHeight())) scrollTo(scroll - by * 18);
        else if (rowAt(x, y) >= 0 && number == null && rows().get(rowAt(x, y)).set != null) change(rows().get(rowAt(x, y)), Odds.step(rows().get(rowAt(x, y)).share, hasShiftDown() ? by * LARGE_STEP : by));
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
        for (int i = 0; i < 9 && !isBusy(); i++) if (minecraft.options.keyHotbarSlots[i].matches(keyCode, scanCode)) {
            pointer.takeHotbar(i);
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
        else if (ItemLists.isDragging()) displaySlot = null; // no text over what is on its way
        else if (pointer.isEmpty()) tooltip(graphics, mouseX, mouseY);
        else pointer.drawHeld(graphics, mouseX, mouseY);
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
        slots(graphics, style, StyleSprite.SLOT_LIST, VALUES_X, PICTURE_Y, 1, 1);
        if (draft.way() == Way.NOTHING && !draft.hasPicture()) EditorList.plus(graphics, style, VALUES_X, PICTURE_Y);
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
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int rowY = FIELD_Y + 1 + i * height, textY = rowY + (height > 10 ? 2 : 1);
            graphics.drawString(font, fit(row.name, VALUES_X, textY, MINUS_X - VALUES_X - 2), VALUES_X, textY, row.color);
            if (row.set != null && height > 10) {
                FieldParts.small(graphics, style, StyleSprite.ICON_MINUS, MINUS_X, rowY, hovered == i && x >= MINUS_X && x < MINUS_X + STEP);
                FieldParts.small(graphics, style, StyleSprite.ICON_PLUS, PLUS_X, rowY, hovered == i && x >= PLUS_X && x < PLUS_X + STEP);
            } else if (row.set != null) {
                graphics.drawString(font, "-", MINUS_X + 3, textY, style.color(StyleColor.FIELD_TEXT));
                graphics.drawString(font, "+", PLUS_X + 3, textY, style.color(StyleColor.FIELD_TEXT));
            }
            if (number == null || numberRow != i) number(graphics, share(row.share), NUMBER_MIDDLE, textY, NUMBER_WIDTH, style.color(row.set == null ? StyleColor.FIELD_MUTED : StyleColor.FIELD_TEXT));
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
        int height = Math.min(MOST_ROW, (TRY_Y - FIELD_Y - 2) / Math.max(1, rows.size()));
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int y = FIELD_Y + 2 + i * height;
            String times = "" + row.share.numerator();
            graphics.drawString(font, fit(row.name, VALUES_X, y, WIDE - font.width(times) - 3), VALUES_X, y, row.color);
            graphics.drawString(font, times, VALUES_X + WIDE - font.width(times), y, style.color(StyleColor.FIELD_TEXT));
        }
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
            if (possible || trial.tiers().containsKey(tier)) rows.add(new Row(text("mystery.window.tier", tier), color(tier), Fraction.of(trial.tiers().getOrDefault(tier, 0)), null, possible ? List.of(text("mystery.window.set", share(draft.share(tier)))) : List.of()));
        }
        rows.add(new Row(text("mystery.window.enchanted"), plain, Fraction.of(trial.enchanted()), null, List.of()));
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
            List<FormattedCharSequence> lines = font.split(way == Way.NOTHING ? text("mystery.window.empty") : text("mystery.window.from_table", draft.table().replace("/", "/\u200b")), LIST_WIDTH - 4);
            for (int i = 0; i < lines.size(); i++) graphics.drawString(font, lines.get(i), LIST_X + 2, LIST_Y + 3 + i * 10, style.color(StyleColor.STOCK), style.textShadow());
        }
        graphics.enableScissor(left + LIST_X, top + LIST_Y, left + LIST_X + LIST_WIDTH, top + LIST_Y + listHeight());
        int hovered = cellAt(x, y);
        if (book) spells(graphics, style, hovered);
        else for (int cell = 0; cell < cells(); cell++) {
            int cellX = FIRST + cell % COLUMNS * 18, cellY = LIST_Y + cell / COLUMNS * 18 - scroll;
            if (cellY + 18 <= LIST_Y || cellY >= LIST_Y + listHeight()) continue;
            slots(graphics, style, StyleSprite.SLOT_LIST, cellX, cellY, 1, 1);
            if (isPlus(cell)) EditorList.plus(graphics, style, cellX, cellY);
            else cell(graphics, style, cell, cellX + 1, cellY + 1);
            if (cell == hovered) highlight(graphics, cellX + 1, cellY + 1);
        }
        graphics.disableScissor();
        int offset = mostScroll() == 0 ? 0 : (scrollTrack() - TradeScreen.SCROLLER_HEIGHT) * scroll / mostScroll();
        graphics.blitSprite(style.sprite(mostScroll() == 0 ? StyleSprite.SCROLLER_DISABLED : StyleSprite.SCROLLER), TradeScreen.SCROLLER_X, TradeScreen.SCROLLER_Y + offset, TradeScreen.SCROLLER_WIDTH, TradeScreen.SCROLLER_HEIGHT);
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
        if (pointer.isEmpty() && !ItemLists.isDragging()) return;
        graphics.pose().pushPose();
        graphics.pose().translate(-leftPos, -topPos, 300);
        ItemTarget.glow(graphics, itemTargets(), mouseX, mouseY);
        graphics.pose().popPose();
    }

    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.x != HIDDEN) super.renderSlot(graphics, slot); // another mod draws one of its own
    }

    // ---------------------------------------------------------------- tooltips

    @Override
    public Optional<ShownItem> shownItemAt(double mouseX, double mouseY) {
        double x = mouseX - left, y = mouseY - top;
        return dialog != null || naming != null || scrolling || open != null && open.contains(x, y) ? Optional.empty() : Optional.ofNullable(pointer.itemAt(x, y));
    }

    private void tooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (scrolling) return;
        ShownItem shown = shownItemAt(mouseX, mouseY).orElse(null);
        if (shown == null) {
            displaySlot = null;
            hint(graphics, fieldHint(mouseX - left, mouseY - top), mouseX, mouseY);
            return;
        }
        // The same slot as long as the mouse stays on the same item: other mods measure the time with it.
        if (displaySlot == null || displaySlot.x != shown.x() || displaySlot.y != shown.y() || !ItemStack.matches(displaySlot.getItem(), shown.stack())) displaySlot = new DisplaySlot(shown.stack(), shown.x(), shown.y());
        itemTooltip(graphics, displaySlot, shown, mouseX, mouseY);
    }

    private static boolean isOver(StyledButton button, int x, int y, ItemWindow<?> window) {
        return button.visible && inside(x, y, button.getX() - window.left, button.getY() - window.top, button.getWidth(), button.getHeight());
    }

    /** What a place is for, null if there is nothing to say. */
    @Nullable
    private List<Component> fieldHint(int x, int y) {
        if (open != null) return open.contains(x, y) ? open.hint(x, y) : null;
        int cell = cellAt(x, y), row = rowAt(x, y);
        if (cell >= 0) return cellHint(cell);
        if (row >= 0) return x >= MINUS_X || !draft.isBook() ? rows().get(row).hint : List.of(rows().get(row).name, muted(rows().get(row).hint.getFirst()));
        if (page == Page.TRY && trial != null && inside(x, y, VALUES_X, FIELD_Y + 1, WIDE, TRY_Y - FIELD_Y - 2)) {
            List<Row> rows = tried();
            int index = (y - FIELD_Y - 1) / Math.min(MOST_ROW, (TRY_Y - FIELD_Y - 2) / rows.size());
            return index < rows.size() && !rows.get(index).hint.isEmpty() ? rows.get(index).hint : shortenedAt(x, y);
        }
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

    private List<Component> cellHint(int cell) {
        if (isPlus(cell)) return List.of(text(draft.isBook() ? "mystery.window.add_spell.hint" : "mystery.window.plus"));
        if (showsTrial()) return List.of(trial.items().get(cell).item().getDescription(), muted(text("mystery.window.times", trial.items().get(cell).times())));
        if (draft.isBook()) {
            Spell spell = draft.spells().get(cell);
            return List.of(spell.enchantment().value().description(), muted(text(spell.on() ? "mystery.window.switch_off" : "mystery.window.switch_on")));
        }
        Item item = draft.items().get(cell);
        int tier = item.choice().tier();
        List<Component> lines = new ArrayList<>(List.of(item.choice().thing().stack().getHoverName(), text("mystery.window.tier", tier).withColor(color(tier) & 0xFFFFFF)));
        if (item.choice().exact()) lines.add(text("mystery.window.exact"));
        lines.add(muted(text(item.on() ? "mystery.window.switch_off" : "mystery.window.switch_on")));
        if (item.on()) lines.add(muted(text("mystery.window.switch_tier")));
        return lines;
    }
}
