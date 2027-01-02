package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.Percent;
import com.drehverschluss.tradescope.client.config.CardRow;
import com.drehverschluss.tradescope.client.config.ChoiceRow;
import com.drehverschluss.tradescope.client.config.NoteRow;
import com.drehverschluss.tradescope.client.config.Row;
import com.drehverschluss.tradescope.client.config.Section;
import com.drehverschluss.tradescope.client.config.Setting;
import com.drehverschluss.tradescope.client.config.SettingsScreen;
import com.drehverschluss.tradescope.client.config.SliderRow;
import com.drehverschluss.tradescope.client.config.TextRow;
import com.drehverschluss.tradescope.client.screen.StallToasts;
import com.drehverschluss.tradescope.client.screen.StylePreview;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.config.ServerConfig.Money;
import com.drehverschluss.tradescope.config.ServerConfig.Preset;
import com.drehverschluss.tradescope.platform.Services;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.EnumValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

/**
 * All settings of Tradescope, those of the player first. The rows are made out of the two config files, so nothing that is added there can be missing here. Those of the server can only be
 * changed in an own world that is not open to others.
 */
public final class TradescopeSettings extends SettingsScreen {
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/icon.png");
    private static final String NAMES = "tradescope.configuration.";
    /** On a slider with more steps nobody finds a number again, there it is a field. */
    private static final int MOST_STEPS = 128;
    private static final Set<String> PERCENT = Set.of("purseLossOnDeath", "mostDiscount", "leastSale", "mostSale", "gamblerChance", "gamblerChanceStep", "gamblerMostChance", "shopMessageHeight", "shopBoxHeight");
    /** 0 stands for never. */
    private static final Set<String> NEVER = Set.of("saleSignDistance", "shopNameDistance", "shopMotionDistance");
    private static final Runnable SAVE_CLIENT = ClientConfig.SPEC::save, SAVE_SERVER = ServerConfig.SPEC::save;

    private final Screen parent;
    private final List<Style> styles = Styles.all();
    /** By the key in the file. */
    private final Map<String, Setting<?>> settings;

    public TradescopeSettings(Screen parent) {
        this(parent, new LinkedHashMap<>());
    }

    private TradescopeSettings(Screen parent, Map<String, Setting<?>> settings) {
        super(text("title"), ICON, text("defaults"), sections(settings));
        this.parent = parent;
        this.settings = settings;
    }

    @Override
    protected void returnToParent() {
        minecraft.setScreen(parent);
    }

    /** Resource packs were reloaded, the cards are others now. Everything that was changed is saved already. */
    @Override
    public void tick() {
        if (!Styles.all().equals(styles)) minecraft.setScreen(new TradescopeSettings(parent));
        else super.tick();
    }

    /** The two settings that wait for the next start: somebody who has changed one of them wants to know that, and can do it at once. */
    @Override
    protected void done() {
        boolean waits = canChangeServer() && (settings.get("preset").isChanged() || settings.get("currency").isChanged()) && (Services.CONFIG.presetChangesNext() || Services.CONFIG.usesCoinsNext() != Services.CONFIG.usesCoins());
        if (waits) minecraft.setScreen(new ConfirmScreen(leaves -> { if (leaves) leaveWorld(); else returnToParent(); }, text("restart.title"), text("restart.message"), text("restart.now"), text("restart.later")));
        else super.done();
    }

    /** Like the button in the menu of the game. */
    private static void leaveWorld() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.level.disconnect();
        minecraft.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
        minecraft.setScreen(new TitleScreen());
    }

    // ---------------------------------------------------------------- sections

    private static List<Section> sections(Map<String, Setting<?>> settings) {
        Component you = text("you"), server = text("server");
        List<Section> sections = new ArrayList<>(List.of(
            new Section(you, text("style"), List.of(style(settings))),
            own(settings, you, "window", "screen"), own(settings, you, "traders", "traders", "mystery"), own(settings, you, "players", "players"), own(settings, you, "shops", "shops"), own(settings, you, "messages", "shop_messages")));
        String[][] pages = {{"extras", "extras"}, {"money", "money"}, {"daily_limit", "dailyLimit"}, {"funds", "funds"}, {"discounts", "discounts"}, {"sales", "sales"}, {"mystery", "mystery", "gamblers"}, {"windows", "windows", "reroll", "editor", "busy"},
            {"player_trades", "players"}, {"own_shops", "shopTrading"}, {"places", "ftbChunks", "marketplaces"}};
        for (String[] page : pages) {
            List<Row> rows = new ArrayList<>(List.of(new NoteRow(TradescopeSettings::whyNotServer)));
            for (int i = 1; i < page.length; i++) rows.addAll(rows(settings, ServerConfig.SPEC, page[i]));
            sections.add(new Section(server, text(page[0]), rows));
        }
        return sections;
    }

    private static Section own(Map<String, Setting<?>> settings, Component group, String name, String... parts) {
        return new Section(group, text(name), Arrays.stream(parts).flatMap(part -> rows(settings, ClientConfig.SPEC, part).stream()).toList());
    }

    /** One row for every value in this section of the file, in the same order. */
    private static List<Row> rows(Map<String, Setting<?>> settings, ModConfigSpec file, String section) {
        List<Row> rows = new ArrayList<>();
        for (UnmodifiableConfig.Entry entry : file.getValues().<UnmodifiableConfig>get(section).entrySet()) {
            if (entry.getRawValue() instanceof ConfigValue<?> value && value != ClientConfig.STYLE) rows.add(row(settings, file, value));
        }
        return rows;
    }

    private static Row style(Map<String, Setting<?>> settings) {
        List<CardRow.Card<String>> cards = Styles.all().stream().map(style -> new CardRow.Card<>(style.id().toString(), style.name(), style.description(), (graphics, x, y, width, height) -> {
            int fitting = Math.min(width, width * height / StylePreview.height(style, width));
            StylePreview.draw(graphics, style, x + (width - fitting) / 2, y + (height - StylePreview.height(style, fitting)) / 2, fitting);
        })).toList();
        return new CardRow<>(setting(settings, ClientConfig.SPEC, ClientConfig.STYLE), cards, chosen -> Styles.active().id().toString());
    }

    // ---------------------------------------------------------------- rows

    private static String key(ConfigValue<?> value) {
        return value.getPath().getLast();
    }

    private static <T> Setting<T> setting(Map<String, Setting<?>> settings, ModConfigSpec file, ConfigValue<T> value) {
        return setting(settings, file, value, one -> one, one -> one);
    }

    /** @param shown what the control works with, and @param stored the way back into the config */
    private static <T, S> Setting<S> setting(Map<String, Setting<?>> settings, ModConfigSpec file, ConfigValue<T> value, Function<T, S> shown, Function<S, T> stored) {
        String key = key(value), name = NAMES + key;
        boolean server = file == ServerConfig.SPEC;
        Setting<S> setting = new Setting<>(Component.translatable(name), Component.translatable(name + ".summary"), Component.translatable(name + ".tooltip"), () -> shown.apply(file.isLoaded() ? value.getRaw() : value.getDefault()), one -> value.set(stored.apply(one)),
            server ? SAVE_SERVER : SAVE_CLIENT, shown.apply(value.getDefault())).lockedWhile(() -> file.isLoaded() ? whyNoEffect(key) : null);
        if (server) setting.deniedWhile(TradescopeSettings::whyNotServer);
        if (value == ServerConfig.PRESET) setting.noteWhile(() -> canChangeServer() && Services.CONFIG.presetChangesNext() ? text("waits", name(presetNow())) : null);
        if (value == ServerConfig.CURRENCY) setting.noteWhile(() -> canChangeServer() && Services.CONFIG.usesCoinsNext() != Services.CONFIG.usesCoins() ? text("waits", name(Services.CONFIG.usesCoins() ? Money.COINS : Money.EMERALDS)) : null);
        settings.put(key, setting);
        return setting;
    }

    @SuppressWarnings("unchecked")
    private static Row row(Map<String, Setting<?>> settings, ModConfigSpec file, ConfigValue<?> value) {
        return switch (value) {
            case BooleanValue one -> new ChoiceRow<>(setting(settings, file, one), List.of(true, false), on -> shown(file, text(on ? "value.on" : "value.off")));
            case EnumValue<?> one -> choice(settings, file, one);
            case IntValue one -> number(settings, file, one);
            case DoubleValue one -> TextRow.field(setting(settings, file, one), number -> file.isLoaded() ? BigDecimal.valueOf(number).stripTrailingZeros().toPlainString() : "", text -> decimal(one, text));
            default -> {
                if (!(value.getDefault() instanceof List<?> list)) {
                    ConfigValue<String> one = (ConfigValue<String>) value;
                    yield TextRow.wide(setting(settings, file, one), text -> file.isLoaded() ? text : "", text -> text, text -> null);
                }
                if (!list.isEmpty()) {
                    ConfigValue<List<Integer>> one = (ConfigValue<List<Integer>>) value;
                    yield TextRow.field(setting(settings, file, one, List::copyOf, values -> values), numbers -> file.isLoaded() ? join(numbers) : "", text -> numbers(one, text));
                }
                ConfigValue<List<String>> one = (ConfigValue<List<String>>) value;
                yield TextRow.wide(setting(settings, file, one, List::copyOf, values -> values), entries -> file.isLoaded() ? join(entries) : "", text -> entries(one, text), entries -> null);
            }
        };
    }

    private static <E extends Enum<E>> Row choice(Map<String, Setting<?>> settings, ModConfigSpec file, EnumValue<E> value) {
        return new ChoiceRow<>(setting(settings, file, value), List.of(value.getDefault().getDeclaringClass().getEnumConstants()), one -> shown(file, one == Extra.AUTOMATIC ? text("value.automatic.now", text(Extra.AUTOMATIC.isOn(presetNow()) ? "value.on" : "value.off"))
            : one == Money.AUTOMATIC ? text("value.automatic.now", name(Money.AUTOMATIC.hasCoins(presetNow()) ? Money.COINS : Money.EMERALDS)) : name(one)));
    }

    private static Row number(Map<String, Setting<?>> settings, ModConfigSpec file, IntValue value) {
        String key = key(value);
        ModConfigSpec.Range<Integer> range = value.getSpec().getRange();
        if (range.getMax() - range.getMin() > MOST_STEPS) return TextRow.field(setting(settings, file, value), number -> file.isLoaded() ? "" + number : "", text -> whole(value, text));
        return new SliderRow(setting(settings, file, value, Integer::doubleValue, number -> (int) Math.round(number)), range.getMin(), range.getMax(), 1, number -> {
            int whole = (int) Math.round(number);
            return shown(file, PERCENT.contains(key) ? Percent.of(whole) : whole == 0 && NEVER.contains(key) ? text("never") : Component.literal("" + whole));
        });
    }

    /** Without a world nobody knows the values of the server. */
    private static Component shown(ModConfigSpec file, Component value) {
        return file.isLoaded() ? value : Component.literal("-");
    }

    private static Component name(Enum<?> value) {
        return text("value." + value.name().toLowerCase(Locale.ROOT));
    }

    // ---------------------------------------------------------------- what can be changed, and what it does

    /** Null if this player can change the settings of the server right now. */
    @Nullable
    private static Component whyNotServer() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !ServerConfig.SPEC.isLoaded()) return text("locked.no_world");
        if (!minecraft.hasSingleplayerServer()) return text("locked.server");
        return minecraft.getSingleplayerServer().isPublished() ? text("locked.lan") : null;
    }

    private static boolean canChangeServer() {
        return whyNotServer() == null;
    }

    /** Since the world was opened. */
    private static Preset presetNow() {
        if (!ServerConfig.SPEC.isLoaded()) return ServerConfig.PRESET.getDefault();
        Preset next = ServerConfig.PRESET.getRaw();
        return !Services.CONFIG.presetChangesNext() ? next : next == Preset.RPG ? Preset.VANILLA : Preset.RPG;
    }

    /** Now or after the next start: then somebody can already choose what it does. */
    private static boolean isOn(EnumValue<Extra> extra) {
        return extra.getRaw().isOn(ServerConfig.PRESET.getRaw()) || extra.getRaw().isOn(presetNow());
    }

    @Nullable
    private static Component whyNoEffect(String key) {
        return switch (key) {
            case "buyPerDay", "sellPerDay" -> off(isOn(ServerConfig.DAILY_LIMIT), ServerConfig.DAILY_LIMIT);
            case "fundsByLevel", "fundsWithoutLevel", "villagesPerDay" -> off(isOn(ServerConfig.FUNDS), ServerConfig.FUNDS);
            case "mostDiscount", "mostBonus" -> off(isOn(ServerConfig.DISCOUNT_LIMIT), ServerConfig.DISCOUNT_LIMIT);
            case "saleChance" -> off(isOn(ServerConfig.SALES), ServerConfig.SALES);
            case "leastSale", "mostSale", "saleGoods" -> off(isOn(ServerConfig.SALES) || isOn(ServerConfig.REGULAR_SALES), ServerConfig.SALES);
            case "regularDays" -> off(isOn(ServerConfig.REGULAR_SALES), ServerConfig.REGULAR_SALES);
            case "demand" -> off(isOn(ServerConfig.BUY_FOUND_ITEMS), ServerConfig.BUY_FOUND_ITEMS);
            case "demandChance", "demandBonus" -> off(isOn(ServerConfig.DEMAND), ServerConfig.DEMAND);
            case "gamblerPause", "gamblerDistance", "gamblerChance", "gamblerChanceStep", "gamblerMostChance" -> off(isOn(ServerConfig.GAMBLER), ServerConfig.GAMBLER);
            case "purseLimit", "purseLossOnDeath" -> Services.CONFIG.usesCoins() || Services.CONFIG.usesCoinsNext() ? null : text("locked.emeralds");
            case "tradeDistance", "declinePause", "quietSeconds", "damageEndsTrade", "tradeChat", "logTrades" -> off(ServerConfig.PLAYER_TRADING.getRaw(), ServerConfig.PLAYER_TRADING);
            case "groupLevel", "everythingLevel" -> off(ServerConfig.STALL_FILTER_LEVELS.getRaw(), ServerConfig.STALL_FILTER_LEVELS);
            case "useFtbChunks" -> Services.PLATFORM.isModLoaded("ftbchunks") ? null : text("locked.no_ftb");
            case "onlyOnOwnClaim", "partyClaims" -> Services.PLATFORM.isModLoaded("ftbchunks") ? off(ServerConfig.USE_FTB_CHUNKS.getRaw(), ServerConfig.USE_FTB_CHUNKS) : text("locked.no_ftb");
            case "shopMessageSound", "shopMessageHeight", "shopBoxHeight" -> off(ClientConfig.STALL_MESSAGES.getRaw() != StallToasts.Mode.OFF, ClientConfig.STALL_MESSAGES);
            default -> null;
        };
    }

    @Nullable
    private static Component off(boolean on, ConfigValue<?> what) {
        return on ? null : text("locked.off", Component.translatable(NAMES + key(what)));
    }

    // ---------------------------------------------------------------- reading what was typed

    private static int whole(IntValue value, String text) throws TextRow.InvalidTextException {
        ModConfigSpec.Range<Integer> range = value.getSpec().getRange();
        try {
            int number = Integer.parseInt(text.trim());
            if (value.getSpec().test(number)) return number;
        } catch (NumberFormatException e) {
            // the same answer
        }
        throw new TextRow.InvalidTextException(text("invalid.number", "" + range.getMin(), "" + range.getMax()));
    }

    /** With a comma as well, like it is written in German. */
    private static double decimal(DoubleValue value, String text) throws TextRow.InvalidTextException {
        ModConfigSpec.Range<Double> range = value.getSpec().getRange();
        try {
            double number = new BigDecimal(text.trim().replace(',', '.')).doubleValue();
            if (value.getSpec().test(number)) return number;
        } catch (NumberFormatException e) {
            // the same answer
        }
        throw new TextRow.InvalidTextException(text("invalid.number", BigDecimal.valueOf(range.getMin()).stripTrailingZeros().toPlainString(), BigDecimal.valueOf(range.getMax()).stripTrailingZeros().toPlainString()));
    }

    private static List<Integer> numbers(ConfigValue<List<Integer>> value, String text) throws TextRow.InvalidTextException {
        try {
            List<Integer> numbers = split(text).stream().map(Integer::parseInt).toList();
            if (!numbers.isEmpty() && value.getSpec().test(numbers)) return numbers;
        } catch (NumberFormatException e) {
            // the same answer
        }
        throw new TextRow.InvalidTextException(text("invalid.list", join(value.getDefault())));
    }

    private static List<String> entries(ConfigValue<List<String>> value, String text) throws TextRow.InvalidTextException {
        List<String> entries = split(text);
        for (String entry : entries) if (!value.getSpec().test(List.of(entry))) throw new TextRow.InvalidTextException(text("invalid.entry", entry));
        return entries;
    }

    private static List<String> split(String text) {
        return Arrays.stream(text.split(",")).map(String::trim).filter(part -> !part.isEmpty()).toList();
    }

    private static String join(List<?> values) {
        return values.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("tradescope.config." + key, values);
    }
}
