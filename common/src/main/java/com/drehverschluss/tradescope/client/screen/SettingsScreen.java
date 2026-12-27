package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.Styles;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The client settings of Tradescope: the style of the trade window and whether it is used at all. Everything applies and is saved at once. */
public final class SettingsScreen extends Screen {
    private static final int LIST_TOP = 32, ROW = 22, FOOTER_HEIGHT = 4 * ROW + 8, MAX_ROW_WIDTH = 340, CARD_HEIGHT = 72, PREVIEW_WIDTH = 96;
    private static final int BUTTON_WIDTH = 152, GAP = 4, MESSAGES_WIDTH = 228, SIGNS_WIDTH = 120, DONE_WIDTH = 60, MAX_LINES = 4;
    /** In blocks, 0 for none. */
    private static final int[] SIGN_DISTANCES = {0, 8, 16, 24, 32, 48, 64};

    private final Screen parent;
    private List<Style> styles = List.of();
    private StyleList list;

    public SettingsScreen(Screen parent) {
        super(Component.translatable("tradescope.settings.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        styles = Styles.all();
        list = addRenderableWidget(new StyleList());
        int y = height - FOOTER_HEIGHT + 6;
        addSwitch(0, y, "screen", ClientServices.CLIENT.screenEnabled(), ClientServices.CLIENT::setScreenEnabled);
        addSwitch(1, y, "hotbar", ClientServices.CLIENT.hotbarShown(), ClientServices.CLIENT::setHotbarShown);
        addSwitch(0, y + ROW, "requests", ClientServices.CLIENT.tradeRequests(), ClientServices.CLIENT::setTradeRequests);
        addSwitch(1, y + ROW, "inventory", ClientServices.CLIENT.agreesAtOnce(), ClientServices.CLIENT::setAgreesAtOnce);
        // The words for the messages need more room than one half.
        addRenderableWidget(CycleButton.<StallToasts.Mode>builder(mode -> Component.translatable(key(mode))).withValues(StallToasts.Mode.values()).withInitialValue(ClientServices.CLIENT.stallMessages())
            .withTooltip(mode -> Tooltip.create(Component.translatable(key(mode) + ".hint")))
            .create(column(0), y + 2 * ROW, MESSAGES_WIDTH, 20, Component.translatable("tradescope.settings.messages"), (button, mode) -> ClientServices.CLIENT.setStallMessages(mode)));
        addSwitch(column(0) + MESSAGES_WIDTH + GAP, y + 2 * ROW, 2 * BUTTON_WIDTH - MESSAGES_WIDTH, "sound", ClientServices.CLIENT.stallMessageSound(), ClientServices.CLIENT::setStallMessageSound);
        // The distance somebody has written into the file is one of them as well.
        int signs = ClientServices.CLIENT.saleSignDistance();
        addRenderableWidget(CycleButton.<Integer>builder(blocks -> blocks == 0 ? CommonComponents.OPTION_OFF : Component.literal("" + blocks)).withValues(IntStream.concat(IntStream.of(SIGN_DISTANCES), IntStream.of(signs)).distinct().sorted().boxed().toList())
            .withInitialValue(signs).withTooltip(blocks -> Tooltip.create(Component.translatable("tradescope.settings.signs.hint")))
            .create(column(0), y + 3 * ROW, SIGNS_WIDTH, 20, Component.translatable("tradescope.settings.signs"), (button, blocks) -> ClientServices.CLIENT.setSaleSignDistance(blocks)));
        int all = column(0) + SIGNS_WIDTH + GAP, done = column(1) + BUTTON_WIDTH - DONE_WIDTH;
        addRenderableWidget(Button.builder(Component.translatable("tradescope.settings.all"), button -> minecraft.setScreen(ClientServices.CLIENT.allSettings(this)))
            .tooltip(Tooltip.create(Component.translatable("tradescope.settings.all.hint"))).bounds(all, y + 3 * ROW, done - GAP - all, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).bounds(done, y + 3 * ROW, DONE_WIDTH, 20).build());
    }

    private int column(int column) {
        return width / 2 + (column == 0 ? -BUTTON_WIDTH - GAP / 2 : GAP / 2);
    }

    private static String key(StallToasts.Mode mode) {
        return "tradescope.settings.messages." + mode.name().toLowerCase(java.util.Locale.ROOT);
    }

    private void addSwitch(int column, int y, String name, boolean on, Consumer<Boolean> change) {
        addSwitch(column(column), y, BUTTON_WIDTH, name, on, change);
    }

    private void addSwitch(int x, int y, int width, String name, boolean on, Consumer<Boolean> change) {
        Tooltip hint = Tooltip.create(Component.translatable("tradescope.settings." + name + ".hint"));
        addRenderableWidget(CycleButton.onOffBuilder(on).withTooltip(now -> hint)
            .create(x, y, width, 20, Component.translatable("tradescope.settings." + name), (button, now) -> change.accept(now)));
    }

    /** Resource packs were reloaded or the config file has changed. */
    @Override
    public void tick() {
        if (!Styles.all().equals(styles) || list.getSelected() == null || !list.getSelected().isActive()) rebuildWidgets();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFFFF);
        graphics.drawCenteredString(font, Component.translatable("tradescope.settings.style").withStyle(ChatFormatting.GRAY), width / 2, 19, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    /** One card for each style, the active one is selected. */
    private final class StyleList extends ObjectSelectionList<StyleList.Card> {
        StyleList() {
            super(SettingsScreen.this.minecraft, SettingsScreen.this.width, SettingsScreen.this.height - LIST_TOP - FOOTER_HEIGHT, LIST_TOP, CARD_HEIGHT);
            for (Style style : styles) addEntry(new Card(style));
            children().stream().filter(Card::isActive).findFirst().ifPresent(super::setSelected);
            if (getSelected() != null) centerScrollOn(getSelected());
        }

        /** The arrow keys end up here. */
        @Override
        public void setSelected(Card card) {
            super.setSelected(card);
            if (card != null && !card.isActive()) card.choose();
        }

        @Override
        public int getRowWidth() {
            return Math.min(MAX_ROW_WIDTH, width - 24);
        }

        @Override
        protected void renderSelection(GuiGraphics graphics, int top, int width, int height, int outerColor, int innerColor) {
            super.renderSelection(graphics, top, width, height, 0xFFFFFFFF, innerColor); // white even without the focus
        }

        private final class Card extends ObjectSelectionList.Entry<Card> {
            private final Style style;

            Card(Style style) {
                this.style = style;
            }

            private boolean isActive() {
                return style.equals(Styles.active());
            }

            private void choose() {
                Styles.select(style);
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX, int mouseY, boolean hovering, float partialTick) {
                StylePreview.draw(graphics, style, left + 2, top + (height - StylePreview.height(style, PREVIEW_WIDTH)) / 2, PREVIEW_WIDTH);
                int x = left + PREVIEW_WIDTH + 10, y = top + 5;
                graphics.drawString(font, style.name(), x, y, 0xFFFFFFFF);
                if (style.description() == null) return;
                List<FormattedCharSequence> lines = font.split(style.description(), left + width - 6 - x);
                for (FormattedCharSequence line : lines.subList(0, Math.min(MAX_LINES, lines.size()))) graphics.drawString(font, line, x, y += y == top + 5 ? 13 : 10, 0xFFA0A0A0);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                choose(); // also if it is shown only because the chosen one does not exist
                return true;
            }

            @Override
            public Component getNarration() {
                return Component.translatable("narrator.select", style.name());
            }
        }
    }
}
