package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.BUY_BREAD;
import static com.drehverschluss.tradescope.test.Deals.SELL_WHEAT;
import static com.drehverschluss.tradescope.test.Deals.line;
import static com.drehverschluss.tradescope.test.Deals.offer;
import static com.drehverschluss.tradescope.test.Deals.use;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.config.ServerConfig.Preset;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.Fraction;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.value.FoundItems;
import com.drehverschluss.tradescope.value.PriceCheck;
import com.drehverschluss.tradescope.value.Values;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

/** Found items: what they are worth, who buys them, and that nobody can make money out of nothing with them. */
final class FoundTests {
    /** For the random sequences. Something with this repair cost is rare, whatever other mods there are. */
    static final String RULES = "{'values': {'minecraft:diamond_sword': 5, 'minecraft:iron_pickaxe': 0.137}, 'surcharges': {'minecraft:repair_cost': {'3': 2.5}}}";
    /** Without the experiments of the game, as in a usual world. */
    private static void usualOffers(Scene scene, boolean usual) {
        var world = scene.level.getServer().getWorldData();
        var now = world.getDataConfiguration();
        world.setDataConfiguration(new net.minecraft.world.level.WorldDataConfiguration(now.dataPacks(), usual ? FeatureFlags.DEFAULT_FLAGS : FeatureFlags.REGISTRY.allFlags()));
    }

    static final String RARE = "'surcharges': {'minecraft:repair_cost': {'1': 1, '2': 2, '3': 5, '4': 10, '5': 20}}, 'from_merchants': ['minecraft:lore']";
    private static final String[] BUYERS = {"weaponsmith", "armorer", "toolsmith", "fletcher", "cleric"};

    private FoundTests() {}

    static void register() {
        add("found1_every_source", FoundTests::sources);
        add("found2_every_rarity", FoundTests::rarities);
        add("found2_what_does_not_count", FoundTests::ignored);
        add("found3_wear", FoundTests::wear);
        add("found4_from_a_merchant", FoundTests::marked);
        add("found5_cheap_goods", FoundTests::cheap);
        add("found5_merchants_nobody_knows", FoundTests::noticed);
        add("found5_nothing_pays_off", FoundTests::loops);
        add("found6_rounded_once", FoundTests::rounding);
        add("found7_who_buys_what", FoundTests::buyers);
        add("found7_off", FoundTests::turnedOff);
        add("found8_forged", FoundTests::forged);
        add("found9_against_goods", FoundTests::againstGoods);
        add("found9_no_room", FoundTests::noRoom);
        add("found10_files", FoundTests::files);
        add("found11_commands", FoundTests::commands);
        add("found13_values_for_the_window", FoundTests::shown);
        add("found13_everybody_sees_only_their_own", FoundTests::ownValues);
        add("found13_nothing_is_sent_while_off", FoundTests::nothingSent);
        add("found14_levels_of_raritycore", FoundTests::levels);
        add("found14_silent_gear", FoundTests::silentGear);
        add("found15_gems_and_special_items", FoundTests::special);
        add("found17_who_is_asked", FoundTests::asked);
        add("found17_conditions_for_items", FoundTests::conditions);
        add("found18_asked_with_other_mods", FoundTests::askedWithMods);
        if (Mods.loaded("easy_villagers")) add("found16_trader_block", FoundTests::traderBlock);
        else TestMod.LOG.warn("[SKIPPED] found16_trader_block: easy_villagers is not there");
        if (Mods.loaded("apotheosis")) add("found12_apotheosis", FoundTests::apotheosis);
        else TestMod.LOG.warn("[SKIPPED] found12_apotheosis: apotheosis is not there");
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, scene -> {
            usualOffers(scene, true);
            try {
                test.accept(scene);
            } finally {
                usualOffers(scene, false);
                off();
            }
        });
    }

    /** Turns it on like the setting does, with these rules in custom.json (single quotes for double ones). */
    static List<String> on(Scene scene, String custom) {
        return on(scene.level.getServer(), custom);
    }

    static List<String> on(net.minecraft.server.MinecraftServer server, String custom) {
        off();
        write("custom.json", custom);
        ServerConfig.PRESET.set(Preset.RPG);
        for (var one : List.of(ServerConfig.SALES, ServerConfig.REGULAR_SALES, ServerConfig.DEMAND)) one.set(Extra.OFF); // some days would have other prices and values, see SaleTests
        return Values.apply(server, false);
    }

    static void off() {
        ServerConfig.PRESET.set(Preset.VANILLA);
        ServerConfig.BUY_FOUND_ITEMS.set(Extra.AUTOMATIC);
        for (var one : List.of(ServerConfig.SALES, ServerConfig.REGULAR_SALES, ServerConfig.DEMAND)) one.set(Extra.AUTOMATIC);
        Values.clear();
        try {
            for (String name : new String[] {"custom.json", "generated.json"}) Files.deleteIfExists(Values.folder().resolve(name));
            Files.deleteIfExists(Values.folder());
            Files.deleteIfExists(Values.folder().resolveSibling("check.txt"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void write(String name, String text) {
        try {
            Files.createDirectories(Values.folder());
            Files.writeString(Values.folder().resolve(name), text.replace('\'', '"'));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(String name) {
        try {
            return Files.readString(Values.folder().resolve(name));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ResourceLocation id(String merchant) {
        return ResourceLocation.withDefaultNamespace(merchant);
    }

    /** What the merchant pays, as text, "-" if it does not buy it. */
    private static String value(String merchant, ItemStack stack) {
        Fraction value = FoundItems.value(id(merchant), stack);
        return value == null ? "-" : new java.math.BigDecimal(value.numerator()).divide(new java.math.BigDecimal(value.denominator()), 6, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String value(String merchant, Item item) {
        return value(merchant, new ItemStack(item));
    }

    private static ItemStack rare(Item item, int level) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.REPAIR_COST, level);
        return stack;
    }

    /**
     * What an item brings in the random sequences, worked out here and not with the code of Tradescope. A diamond sword counts 0.2997 and not 5, because the
     * villager of the tests sells three of them at once, and with enough discount for a single emerald.
     */
    static int thousandths(AbstractContainerMenu menu, ItemStack stack) {
        if (!(menu instanceof MerchantMenu merchant) || !(merchant.trader instanceof Villager villager)) return 0;
        String job = villager.getVillagerData().getProfession().name();
        boolean sword = stack.is(Items.DIAMOND_SWORD) && job.endsWith("weaponsmith"), pickaxe = stack.is(Items.IRON_PICKAXE) && job.endsWith("toolsmith");
        if (stack.is(Items.MACE) && job.endsWith("weaponsmith")) return 10_000; // only in found9_no_room
        if (!sword && !pickaxe) return 0;
        boolean rare = stack.getOrDefault(DataComponents.REPAIR_COST, 0) == 3;
        // On some days half as much again, only for the rarity.
        var demand = rare ? com.drehverschluss.tradescope.sale.Sales.demand(villager) : null;
        boolean wanted = demand != null && demand.kind().getPath().equals(sword ? "demand/swords" : "demand/pickaxes");
        long whole = (rare ? wanted ? 37500 : 25000 : 0) + (sword ? 2997 : 1370); // nine tenths of a third of an emerald, which counts as 0.333
        return (int) (whole * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage() / 10);
    }

    // ---------------------------------------------------------------- what things are worth

    private static JsonObject generated(String item) {
        return JsonParser.parseString(read("generated.json")).getAsJsonObject().getAsJsonObject("values").getAsJsonObject("minecraft:" + item);
    }

    private static void listed(String item, String value, String source) {
        JsonObject entry = generated(item);
        check(entry != null, item + " is not in the list");
        same(entry.get("value").getAsBigDecimal().stripTrailingZeros().toPlainString() + " " + entry.get("source").getAsString(), value + " " + source, item);
    }

    /** The exact numbers are those of the game. Other mods sell iron for less. */
    private static boolean hasOtherMerchants() {
        return Mods.loaded("morevillagers") || Mods.loaded("goblintraders");
    }

    private static String ironSword() {
        return hasOtherMerchants() ? value("weaponsmith", Items.IRON_SWORD) : "0.425";
    }

    private static String ironSword(int rarity) {
        return new java.math.BigDecimal(ironSword()).add(java.math.BigDecimal.valueOf(rarity)).toPlainString();
    }

    private static void sources(Scene scene) {
        List<String> problems = on(scene, "{'values': {'minecraft:trident': 6, '#minecraft:shovels': 0.2, 'minecraft:mace': 4, 'minecraft:bow': 0}}");
        same(problems, List.of(), "problems");
        if (hasOtherMerchants()) return;
        check(generated("trident") == null, "an own entry is not in the written list");
        same(value("toolsmith", Items.IRON_SHOVEL), "0.2", "own entry for a tag");
        same(value("weaponsmith", Items.MACE), "4", "the own entry comes before the one of a data pack");
        same(value("toolsmith", Items.WOODEN_HOE), "0.123", "a tag in a data pack");
        same(value("fletcher", Items.BOW), "-", "0 means never");
        listed("iron_ingot", "0.25", "trader buys");
        listed("coal", "0.066", "trader buys");
        listed("iron_sword", "0.425", "recipe");
        listed("diamond_sword", "1.625", "recipe");
        listed("iron_block", "1.8", "recipe");
        listed("chainmail_chestplate", generated("chainmail_chestplate").get("value").getAsString(), "estimated");
        check(generated("chainmail_chestplate").get("check").getAsBoolean(), "a guess has to be checked");
        listed("bell", "18", "trader sells");
        check(generated("bell").get("check").getAsBoolean(), "what merchants only sell has to be checked");
        check(generated("dirt") == null && generated("bedrock") == null, "no value out of nothing");
        same(value("weaponsmith", Items.IRON_SWORD), "0.425", "iron sword");
        // A list from before the word was changed still says that nobody buys it.
        write("generated.json", read("generated.json").replace("trader sells", "merchant sells"));
        check(read("generated.json").contains("merchant sells"), "an old list");
        Values.apply(scene.level.getServer(), false);
        same(Mods.call(Mods.call(Values.class, "entry", Items.BELL), "source"), "trader sells", "in an old list");
    }

    private static void rarities(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 1.5}, " + RARE + "}");
        String[] expected = {"1.5", "2.5", "3.5", "6.5", "11.5", "21.5", "1.5"};
        for (int level = 0; level < expected.length; level++) same(value("weaponsmith", level == 0 ? new ItemStack(Items.MACE) : rare(Items.MACE, level)), expected[level], "rarity " + level);
        same(value("weaponsmith", rare(Items.IRON_SWORD, 4)), ironSword(10), "iron sword");
        same(value("cleric", rare(Items.MACE, 5)), "-", "a rarity does not change who buys it");
        same(value("weaponsmith", rare(Items.STICK, 5)), "-", "a rarity does not make everything a found item");
    }

    private static void ignored(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 1.5}, " + RARE + "}");
        ItemStack stack = rare(Items.MACE, 3);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Fork"));
        stack.enchant(scene.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.DENSITY), 3);
        UsualDataTests.level(stack, 9);
        same(value("weaponsmith", stack), "6.5", "a name, enchantments and a level");
        same(value("armorer", Items.SHULKER_BOX), "-", "a box");
        same(value("cleric", Items.TOTEM_OF_UNDYING), "-", "a totem");
        ItemStack holding = rare(Items.MACE, 3);
        holding.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND))));
        same(value("weaponsmith", holding), "-", "something is in it");
    }

    private static void wear(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 1.5, 'minecraft:wooden_sword': 0.05}, " + RARE + "}");
        ItemStack stack = rare(Items.MACE, 3);
        int all = stack.getMaxDamage();
        for (int damage : new int[] {1, all / 2, all - 1}) {
            stack.setDamageValue(damage);
            same(value("weaponsmith", stack), java.math.BigDecimal.valueOf(6500L * (all - damage) / all, 3).stripTrailingZeros().toPlainString(), "damage " + damage);
        }
        ItemStack worthless = new ItemStack(Items.WOODEN_SWORD);
        worthless.setDamageValue(worthless.getMaxDamage() - 1);
        same(value("weaponsmith", worthless), "-", "nothing is left of it");
        stack.setDamageValue(all / 2);
        stack.set(DataComponents.UNBREAKABLE, new net.minecraft.world.item.component.Unbreakable(true));
        same(value("weaponsmith", stack), "6.5", "unbreakable");
        ItemStack none = rare(Items.MACE, 3);
        none.applyComponents(net.minecraft.core.component.DataComponentPatch.builder().set(DataComponents.MAX_DAMAGE, 1).build());
        Mods.call(none.getComponents(), "set", DataComponents.MAX_DAMAGE, 0); // some mods have such items before they are finished
        same(value("weaponsmith", none), "6.5", "a durability of 0");
    }

    private static void marked(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 1.5}, " + RARE + "}");
        ItemStack stack = rare(Items.MACE, 5);
        same(value("weaponsmith", stack), "21.5", "found");
        stack.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("Bought"))));
        same(value("weaponsmith", stack), "0.9", "bought");
        ItemStack cheap = rare(Items.IRON_SWORD, 5);
        cheap.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("Bought"))));
        same(value("weaponsmith", cheap), ironSword(), "bought and worth less");
    }

    // ---------------------------------------------------------------- no money out of nothing

    private static void cheap(Scene scene) {
        on(scene, "{'values': {'minecraft:diamond_chestplate': 50}, " + RARE + "}");
        same(value("armorer", Items.DIAMOND_CHESTPLATE), "0.9", "armorers sell it, for a single emerald with enough discount");
        same(value("armorer", rare(Items.DIAMOND_CHESTPLATE, 3)), "5.9", "found with a rarity, the material still counts no more");
        com.drehverschluss.tradescope.test.Files.use(scene, "smith", "{'trader': 'minecraft:mason', 'levels': {'1': {'sells': [{'item': 'minecraft:diamond', 'count': 64, 'price': 40}, "
            + "{'item': 'minecraft:iron_sword', 'components': {'minecraft:repair_cost': 4}, 'price': 30}, {'item': 'minecraft:stick', 'count': 64, 'price': 1},"
            + "{'item': 'minecraft:trident', 'extra': {'item': 'minecraft:stick', 'count': 40}}]}}}");
        Values.apply(scene.level.getServer(), true);
        // Two diamonds and a stick for 3/64 emeralds, nine tenths of it.
        same(value("weaponsmith", Items.DIAMOND_SWORD), "0.042", "made of cheap diamonds");
        same(value("weaponsmith", rare(Items.IRON_SWORD, 4)), "0.9", "sold with this rarity, without a mark");
        same(value("weaponsmith", rare(Items.IRON_SWORD, 5)), ironSword(20), "sold with another rarity");
        same(value("weaponsmith", Items.TRIDENT), "0.014", "bartered for a stick, 64 of them for an emerald");
        same(PriceCheck.run(scene.level.getServer()).found(), List.of(), "found items that pay off");
    }

    private static void noticed(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 8}, " + RARE + "}");
        same(value("weaponsmith", Items.MACE) + " " + value("weaponsmith", rare(Items.IRON_SWORD, 4)), "8 " + ironSword(10), "nobody sells them");
        Bot bot = scene.bot();
        scene.villager("minecraft:weaponsmith", 1, Deals.of(offer(Items.EMERALD, 20, new ItemStack(Items.MACE)), offer(Items.EMERALD, 20, rare(Items.IRON_SWORD, 4))));
        scene.open(bot);
        for (int i = 0; i < 2; i++) {
            same(value("weaponsmith", Items.MACE) + " " + value("weaponsmith", rare(Items.IRON_SWORD, 4)) + " " + value("weaponsmith", rare(Items.MACE, 4)), "0.9 0.9 10.9", i == 0 ? "seen in a window" : "after a restart");
            Values.clear();
            Values.apply(scene.level.getServer(), i == 1);
        }
    }

    /** Every item and every offer there is, with the mods of this run. */
    private static void loops(Scene scene) {
        on(scene, "{}");
        PriceCheck.Result result = PriceCheck.run(scene.level.getServer());
        TestMod.LOG.info("[INFO] price check: {} usual, {} with discount, found {}", result.usual().size(), result.discounted().size(), result.found());
        same(result.found(), List.of(), "found items that pay off");
        check(result.written() && Files.exists(Values.folder().resolveSibling("check.txt")), "no file");
    }

    // ---------------------------------------------------------------- trading

    private static TradeRequest request(Bot bot, List<TradeLine> lines, SlotUse... found) {
        return new TradeRequest(bot.containerId(), bot.revision(), lines, List.of(found));
    }

    private static Bot smith(Scene scene) {
        Bot bot = scene.bot();
        scene.villager("minecraft:weaponsmith", 1, Deals.all());
        scene.open(bot);
        return bot;
    }

    private static void rounding(Scene scene) {
        on(scene, RULES);
        Bot bot = scene.bot();
        scene.villager("minecraft:toolsmith", 3, Deals.of(offer(Items.WHEAT, 20, new ItemStack(Items.EMERALD))));
        for (int i = 9; i < 19; i++) bot.set(i, new ItemStack(Items.IRON_PICKAXE));
        scene.open(bot);
        scene.expect("one alone would be given away", bot, request(bot, List.of(), use(bot, 9, 1)), TradeReason.FOUND_TOO_LITTLE);
        SlotUse[] nine = java.util.stream.IntStream.range(10, 19).mapToObj(i -> use(bot, i, 1)).toArray(SlotUse[]::new);
        scene.expect("nine together", bot, request(bot, List.of(), nine), TradeReason.OK); // 1.233
        same(bot.player().getInventory().countItem(Items.EMERALD), 1, "emeralds");
        same(((Villager) scene.merchants.getLast()).getVillagerXp(), 0, "experience");
        // Many different kinds of wear do not make the sum too fine.
        for (int i = 0; i < 27; i++) {
            ItemStack worn = new ItemStack(i % 2 == 0 ? Items.IRON_PICKAXE : Items.DIAMOND_PICKAXE);
            worn.setDamageValue(7 * i + 1);
            bot.set(i + 9, i == 26 ? ItemStack.EMPTY : worn);
        }
        SlotUse[] many = java.util.stream.IntStream.range(9, 35).filter(i -> i % 2 == 1).mapToObj(i -> use(bot, i, 1)).toArray(SlotUse[]::new);
        scene.expect("many", bot, request(bot, List.of(), many), TradeReason.OK);
    }

    private static void buyers(Scene scene) {
        on(scene, "{'values': {'#minecraft:axes': 0.6, 'minecraft:amethyst_shard': 0.8, 'minecraft:diamond_sword': 5}, 'surcharges': {'minecraft:repair_cost': {'3': 2.5}}}");
        Map<Item, String> wanted = Map.of(Items.IRON_SWORD, "weaponsmith", Items.IRON_AXE, "weaponsmith toolsmith", Items.IRON_BOOTS, "armorer", Items.SHIELD, "armorer", Items.IRON_PICKAXE, "toolsmith",
            Items.BOW, "fletcher", Items.WHEAT, "", Items.BOOK, "", Items.DIAMOND, "");
        wanted.forEach((item, who) -> {
            List<String> all = new ArrayList<>();
            for (var profession : BuiltInRegistries.VILLAGER_PROFESSION) {
                ResourceLocation trader = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
                if (FoundItems.value(trader, new ItemStack(item)) != null) all.add(trader.getPath());
            }
            for (String buyer : who.isEmpty() ? new String[0] : who.split(" ")) check(all.remove(buyer), buyer + " does not buy " + item);
            same(all, List.of(), "somebody else buys " + item);
        });
        check(FoundItems.value(ResourceLocation.withDefaultNamespace("wandering_trader"), new ItemStack(Items.IRON_SWORD)) == null && FoundItems.value(null, new ItemStack(Items.IRON_SWORD)) == null, "a merchant without a job");
        // On every level, and a pack can change who buys what.
        for (int level = 1; level <= 5; level++) {
            Bot bot = scene.bot();
            scene.villager("minecraft:weaponsmith", level, Deals.all());
            bot.set(9, rare(Items.DIAMOND_SWORD, 3)).set(10, rare(Items.DIAMOND_SWORD, 3)).set(11, new ItemStack(Items.IRON_BOOTS));
            scene.open(bot);
            same(scene.trade("wrong merchant", bot, request(bot, List.of(), use(bot, 11, 1))), TradeReason.FOUND_NOT_BOUGHT, "wrong merchant");
            scene.expect("level " + level, bot, request(bot, List.of(), use(bot, 9, 1), use(bot, 10, 1)), TradeReason.OK);
            bot.close();
            scene.removeMerchants();
        }
        on(scene, "{'values': {'minecraft:heavy_core': 0.8}, 'buyers': {'minecraft:cleric': [], 'minecraft:mason': ['#tradescope_tests:cores', '#minecraft:swords']}}");
        same(value("mason", Items.HEAVY_CORE) + " " + value("mason", Items.IRON_SWORD) + " " + value("weaponsmith", Items.IRON_SWORD), "0.8 " + ironSword() + " " + ironSword(), "own buyers");
    }

    private static void turnedOff(Scene scene) {
        off();
        ServerConfig.BUY_FOUND_ITEMS.set(Extra.ON);
        Values.tick(scene.level.getServer());
        check(Values.isReady(), "turned on alone");
        ServerConfig.PRESET.set(Preset.RPG);
        ServerConfig.BUY_FOUND_ITEMS.set(Extra.OFF);
        Values.tick(scene.level.getServer());
        check(!Values.isReady(), "turned off although the preset has it");
        off();
        Values.tick(scene.level.getServer());
        Values.reload(scene.level.getServer());
        check(!Values.isReady() && !Files.exists(Values.folder()), "there is something although it is off");
        same(value("weaponsmith", Items.IRON_SWORD), "-", "off");
        Bot bot = smith(scene);
        bot.set(9, new ItemStack(Items.DIAMOND_SWORD));
        scene.expect("off", bot, request(bot, List.of(), use(bot, 9, 1)), TradeReason.FOUND_NOT_BOUGHT);
    }

    private static void forged(Scene scene) {
        on(scene, RULES);
        Bot bot = smith(scene);
        ItemStack rare = rare(Items.DIAMOND_SWORD, 3), worn = new ItemStack(Items.DIAMOND_SWORD);
        worn.setDamageValue(1000);
        bot.set(0, new ItemStack(Items.DIAMOND_SWORD)).set(9, rare).set(10, worn).set(11, new ItemStack(Items.WHEAT, 64)).set(40, rare.copy()).set(12, new ItemStack(Items.EMERALD, 5));
        bot.read();
        for (int slot : new int[] {-1, 36, 40, 41, 1000, Integer.MIN_VALUE, Integer.MAX_VALUE}) refused(scene, "slot " + slot, bot, new SlotUse(slot, 1, rare.copy()));
        for (int count : new int[] {0, -1, 2, 64, Integer.MIN_VALUE, Integer.MAX_VALUE}) refused(scene, count + " pieces", bot, new SlotUse(9, count, rare.copy()));
        refused(scene, "an empty slot", bot, new SlotUse(20, 1, rare.copy()));
        refused(scene, "no item named", bot, new SlotUse(9, 1, ItemStack.EMPTY));
        refused(scene, "a better item than there is", bot, new SlotUse(10, 1, rare.copy()));
        refused(scene, "the same item without its wear", bot, new SlotUse(10, 1, new ItemStack(Items.DIAMOND_SWORD)));
        refused(scene, "twice the same slot", bot, use(bot, 9, 1), use(bot, 9, 1));
        refused(scene, "money", bot, use(bot, 12, 1));
        refused(scene, "something nobody finds", bot, use(bot, 11, 20));
        same(scene.trade("the same item as goods and as a found item", bot, request(bot, List.of(line(bot, Deals.SWORD_TO_BOW, 1, use(bot, 9, 1))), use(bot, 9, 1))).ok(), false, "used twice");
        scene.expect("an old number", bot, new TradeRequest(bot.containerId(), bot.revision() + 1, List.of(), List.of(use(bot, 9, 1))), TradeReason.OUTDATED);
        TradeRequest request = request(bot, List.of(), use(bot, 9, 1));
        scene.step("moved", () -> { bot.set(9, bot.item(10)); bot.set(10, rare.copy()); });
        scene.expect("the slot has something else now", bot, request, TradeReason.ITEMS_MOVED);
        TradeRequest honest = request(bot, List.of(), use(bot, 10, 1), use(bot, 0, 1));
        scene.expect("honest, also from the hotbar", bot, honest, TradeReason.OK);
        scene.expect("sent again", bot, honest, TradeReason.OUTDATED);
    }

    private static void refused(Scene scene, String what, Bot bot, SlotUse... found) {
        check(!scene.trade(what, bot, request(bot, List.of(), found)).ok(), what + " was allowed");
        bot.set(13, new ItemStack(Items.WHEAT, 20));
        check(!scene.trade(what + " beside an honest line", bot, request(bot, List.of(line(bot, SELL_WHEAT, 1, use(bot, 13, 20))), found)).ok(), what + " was allowed beside an honest line");
    }

    private static void againstGoods(Scene scene) {
        on(scene, RULES);
        Bot bot = smith(scene); // a rare sword is 2.8
        for (int i = 9; i < 14; i++) bot.set(i, rare(Items.DIAMOND_SWORD, 3));
        bot.set(14, new ItemStack(Items.EMERALD, 2)).set(15, new ItemStack(Items.WHEAT, 20));
        scene.expect("5.6 and 1 for 5", bot, request(bot, List.of(line(bot, BUY_BREAD, 5), line(bot, SELL_WHEAT, 1, use(bot, 15, 20))), use(bot, 9, 1), use(bot, 10, 1)), TradeReason.OK);
        same(bot.player().getInventory().countItem(Items.EMERALD) + " " + bot.player().getInventory().countItem(Items.BREAD), "3 30", "after 5.6 + 1 - 5");
        scene.expect("too much", bot, request(bot, List.of(line(bot, BUY_BREAD, 8)), use(bot, 11, 1)), TradeReason.NOT_ENOUGH_MONEY);
        scene.expect("pays with both", bot, request(bot, List.of(line(bot, BUY_BREAD, 4)), use(bot, 11, 1)), TradeReason.OK);
        same(bot.player().getInventory().countItem(Items.EMERALD) + " " + bot.player().getInventory().countItem(Items.BREAD), "1 54", "after 2.8 - 4, rounded for the merchant");
        same(((Villager) scene.merchants.getLast()).getVillagerXp(), 2 * (5 + 1 + 4), "experience only for the offers");
    }

    private static void noRoom(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 10}}");
        Bot bot = smith(scene);
        bot.fill(new ItemStack(Items.COBBLESTONE));
        bot.set(9, new ItemStack(Items.MACE));
        scene.expect("two kinds of goods for one slot", bot, request(bot, List.of(line(bot, BUY_BREAD, 1), line(bot, Deals.BUY_CAKE, 1)), use(bot, 9, 1)), TradeReason.INVENTORY_FULL);
        scene.expect("the slot is free for the emeralds", bot, request(bot, List.of(), use(bot, 9, 1)), TradeReason.OK);
    }

    // ---------------------------------------------------------------- what the window shows

    private static void tick(Scene scene, Bot bot) {
        bot.tick();
        com.drehverschluss.tradescope.server.MerchantSession.tick(scene.level.getServer());
        bot.read();
    }

    /** What this client was told about its slots: "9:2.8 10:0.3!" with ! for special items and * for gems. */
    private static String told(Bot bot) {
        var last = bot.client.found.getLast();
        same(last.containerId(), bot.containerId(), "the open window");
        return last.items().stream().map(worth -> worth.slot() + ":" + new java.math.BigDecimal(worth.thousandths()).movePointLeft(3).stripTrailingZeros().toPlainString() + (worth.special() ? "!" : "") + (worth.gems() ? "*" : ""))
            .collect(java.util.stream.Collectors.joining(" "));
    }

    private static void shown(Scene scene) {
        on(scene, RULES);
        Bot bot = scene.bot();
        scene.villager("minecraft:weaponsmith", 1, Deals.all());
        bot.set(9, rare(Items.DIAMOND_SWORD, 3)).set(10, new ItemStack(Items.WHEAT, 20)).set(2, new ItemStack(Items.DIAMOND_SWORD)).set(11, new ItemStack(Items.IRON_BOOTS)).set(40, rare(Items.DIAMOND_SWORD, 3));
        scene.open(bot);
        same(told(bot), "2:0.299 9:2.799", "right after opening, without the other hand");
        check(bot.client.found.getLast().picture().is(Items.IRON_SWORD), "picture " + bot.client.found.getLast().picture());
        int messages = bot.client.found.size();
        for (int i = 0; i < 5; i++) tick(scene, bot);
        bot.set(20, new ItemStack(Items.DIRT, 3)).set(10, new ItemStack(Items.WHEAT, 5));
        tick(scene, bot);
        same(bot.client.found.size(), messages, "messages when nothing about it has changed");
        ItemStack worn = rare(Items.DIAMOND_SWORD, 3);
        worn.setDamageValue(worn.getMaxDamage() / 2);
        bot.set(9, worn).set(12, rare(Items.DIAMOND_SWORD, 3));
        tick(scene, bot);
        same(told(bot), "2:0.299 9:1.4 12:2.799", "worn, and a new one");
        scene.expect("sold", bot, request(bot, List.of(), use(bot, 12, 1)), TradeReason.OK);
        tick(scene, bot);
        same(told(bot), "2:0.299 9:1.4", "after a trade");
        write("custom.json", "{'values': {'minecraft:diamond_sword': 0.2}}");
        Values.reload(scene.level.getServer());
        tick(scene, bot);
        same(told(bot), "2:0.2 9:0.1", "after /reload");
        ServerConfig.BUY_FOUND_ITEMS.set(Extra.OFF);
        Values.tick(scene.level.getServer());
        tick(scene, bot);
        check(bot.client.found.getLast().picture().isEmpty() && bot.client.found.getLast().items().isEmpty(), "turned off while the window is open");
        messages = bot.client.found.size();
        tick(scene, bot);
        same(bot.client.found.size(), messages, "told once");
        // The numbers the client gets are those the server pays, whatever is in the slots.
        on(scene, "{" + RARE + "}");
        java.util.Random random = new java.util.Random(5);
        for (int round = 0; round < 200; round++) {
            Item item = BuiltInRegistries.ITEM.byId(random.nextInt(BuiltInRegistries.ITEM.size()));
            ItemStack stack = random.nextInt(4) == 0 ? new ItemStack(item) : rare(item, 1 + random.nextInt(5));
            if (stack.isEmpty()) continue;
            if (stack.isDamageableItem()) stack.setDamageValue(random.nextInt(stack.getMaxDamage()));
            bot.set(random.nextInt(36), stack);
            tick(scene, bot);
            for (int slot = 0; slot < 36; slot++) {
                int i = slot;
                String told = bot.client.found.getLast().items().stream().filter(worth -> worth.slot() == i).map(worth -> worth.value().toString()).findFirst().orElse("-");
                Fraction pays = FoundItems.value(id("weaponsmith"), bot.item(slot));
                same(told, pays == null ? "-" : pays.toString(), "slot " + slot + " with " + bot.item(slot));
            }
        }
    }

    private static void ownValues(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 1.5, 'minecraft:shears': 0.4}, " + RARE + "}");
        Bot smith = scene.bot(), tools = scene.bot(), farmer = scene.bot();
        for (Bot bot : List.of(smith, tools, farmer)) bot.set(9, new ItemStack(Items.SHEARS)).set(10, new ItemStack(Items.MACE));
        smith.set(20, rare(Items.MACE, 5));
        scene.villager("minecraft:weaponsmith", 1, Deals.all());
        scene.open(smith);
        scene.villager("minecraft:toolsmith", 1, Deals.all());
        scene.open(tools);
        scene.villager("minecraft:farmer", 1, Deals.all());
        scene.open(farmer);
        for (Bot bot : List.of(smith, tools, farmer)) tick(scene, bot);
        same(told(smith).replace("!", ""), "10:1.5 20:21.5", "weaponsmith"); // with RarityCore every mace is special
        same(told(tools), "9:0.4", "toolsmith");
        same(farmer.client.found, List.of(), "farmers do not buy any");
        tools.set(11, new ItemStack(Items.SHEARS));
        int messages = smith.client.found.size();
        for (Bot bot : List.of(smith, tools, farmer)) tick(scene, bot);
        same(told(tools) + ", " + (smith.client.found.size() - messages), "9:0.4 11:0.4, 0", "only the one whose inventory has changed");
        scene.step("close", smith::close);
        messages = smith.client.found.size();
        smith.set(21, new ItemStack(Items.MACE));
        tick(scene, smith);
        same(smith.client.found.size(), messages, "nothing without a window");
    }

    private static void nothingSent(Scene scene) {
        off();
        Bot bot = smith(scene);
        bot.set(9, new ItemStack(Items.DIAMOND_SWORD));
        tick(scene, bot);
        same(bot.client.found, List.of(), "messages while it is off");
    }

    private static void levels(Scene scene) {
        StringBuilder usual = new StringBuilder(), crafted = new StringBuilder();
        for (int level = 1; level <= 7; level++) {
            usual.append(level == 1 ? "" : ", ").append("'").append(level).append("': ").append(100 + level);
            if (level != 3) crafted.append(level == 1 ? "" : ", ").append("'").append(level).append("': ").append(200 + level);
        }
        List<String> problems = on(scene, "{'raritycore_levels': {" + usual + ", '0': 1, 'x': 2}, 'raritycore_levels_with_recipe': {" + crafted + ", '5': 'y'}}");
        // The last one of two equal keys counts.
        same(problems.size(), 3, "problems " + problems);
        for (String place : new String[] {"raritycore_levels, 0", "raritycore_levels, x", "raritycore_levels_with_recipe, 5"}) check(problems.stream().anyMatch(problem -> problem.contains(place + ":")), "no message about " + place + ": " + problems);
        int found = 0;
        for (var entry : JsonParser.parseString(read("generated.json")).getAsJsonObject().getAsJsonObject("values").entrySet()) {
            String from = entry.getValue().getAsJsonObject().has("from") ? entry.getValue().getAsJsonObject().get("from").getAsString() : "";
            if (!from.startsWith("RarityCore level ")) continue;
            int level = from.charAt("RarityCore level ".length()) - '0', expected = (from.endsWith(", has a recipe") && level != 3 && level != 5 ? 200 : 100) + level;
            same(entry.getValue().getAsJsonObject().get("value").getAsInt(), expected, entry.getKey() + ", " + from);
            found++;
        }
        TestMod.LOG.info("[INFO] {} values by the level of RarityCore", found);
        check(found > 0 == Mods.loaded("raritycore"), found + " values by the level of RarityCore");
    }

    /** The mod is not there in these tests, its names must not break the tag. */
    private static void silentGear(Scene scene) {
        on(scene, "{'values': {'minecraft:totem_of_undying': 5}, 'buyers': {'minecraft:cleric': ['#tradescope:found/never']}}");
        same(value("cleric", Items.TOTEM_OF_UNDYING), "-", "never");
        check(new ItemStack(Items.TOTEM_OF_UNDYING).is(net.minecraft.tags.TagKey.create(Registries.ITEM, ResourceLocation.parse("tradescope:found/never"))), "the tag is there");
    }

    private static void special(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 10}, 'ask_first': ['minecraft:custom_name'], 'gems': ['minecraft:lore']}");
        Bot bot = scene.bot();
        scene.villager("minecraft:weaponsmith", 1, Deals.all());
        ItemStack named = new ItemStack(Items.MACE), gem = new ItemStack(Items.MACE), empty = new ItemStack(Items.MACE), both = new ItemStack(Items.MACE);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Fork"));
        both.set(DataComponents.CUSTOM_NAME, Component.literal("Fork"));
        for (ItemStack stack : List.of(gem, both)) stack.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("Ruby"))));
        empty.set(DataComponents.LORE, net.minecraft.world.item.component.ItemLore.EMPTY);
        bot.set(9, new ItemStack(Items.MACE)).set(10, named).set(11, gem).set(12, both).set(13, empty);
        scene.open(bot);
        String mace = FoundItems.isSpecial(new ItemStack(Items.MACE)) ? "!" : ""; // with RarityCore every mace is
        same(told(bot), "9:10" + mace + " 10:10! 11:10" + mace + "* 12:10!* 13:10" + mace, "special items and gems");
        List<String> problems = on(scene, "{'ask_first_values': {'minecraft:custom_name': 'x', 'minecraft:rarity': [1]}}");
        same(problems.size(), 2, "problems " + problems);
        on(scene, "{'values': {'minecraft:mace': 10}, 'ask_first_values': {'minecraft:rarity': ['epic']}}");
        ItemStack epic = new ItemStack(Items.IRON_SWORD), rare = epic.copy();
        epic.set(DataComponents.RARITY, net.minecraft.world.item.Rarity.EPIC);
        rare.set(DataComponents.RARITY, net.minecraft.world.item.Rarity.RARE);
        check(FoundItems.isSpecial(epic) && !FoundItems.isSpecial(rare), "a single value of a component");
        scene.expect("the question is only for the window", bot, request(bot, List.of(), use(bot, 12, 1)), TradeReason.OK);
    }

    private static void asks(String what, ItemStack stack, boolean expected) {
        same(FoundItems.isSpecial(stack), expected, "asks about " + what);
    }

    private static ItemStack named(Item item) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Fork"));
        return stack;
    }

    private static ItemStack data(Item item, String nbt) {
        ItemStack stack = new ItemStack(item);
        try {
            stack.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(net.minecraft.nbt.TagParser.parseTag(nbt)));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
        return stack;
    }

    /** Parts of a set, then the tag that says never, then the tag that says always and the level. The tags of these tests have some hoes in them. */
    private static void asked(Scene scene) {
        boolean levels = Mods.loaded("raritycore");
        on(scene, "{}");
        asks("a sword", new ItemStack(Items.IRON_SWORD), false);
        asks("an item in the tag", new ItemStack(Items.WOODEN_HOE), true);
        asks("an item in both tags", new ItemStack(Items.STONE_HOE), false);
        asks("a legendary item", new ItemStack(Items.NETHERITE_SWORD), levels);
        asks("a legendary item in ask_never", new ItemStack(Items.NETHERITE_HOE), false);
        on(scene, "{'ask_first': ['minecraft:custom_name'], 'ask_never_items': [{'match': 'minecraft:bow'}]}");
        asks("a part of a set in ask_never", named(Items.STONE_HOE), true);
        asks("a part of a set in the list", named(Items.BOW), true);
        on(scene, "{'ask_first_level': 6}");
        asks("a legendary item, from mythical on", new ItemStack(Items.NETHERITE_SWORD), false);
        asks("a mythical item", new ItemStack(Items.MACE), levels);
        on(scene, "{'ask_first_level': 0}");
        asks("a mythical item without the level", new ItemStack(Items.MACE), false);
        asks("the tag without the level", new ItemStack(Items.WOODEN_HOE), true);
        for (String wrong : new String[] {"10", "-1", "4.5", "'5'"}) {
            List<String> problems = on(scene, "{'ask_first_level': " + wrong + "}");
            check(problems.size() == 1 && problems.getFirst().contains("custom.json, ask_first_level:"), wrong + ": " + problems);
            asks("a mythical item, the level is " + wrong, new ItemStack(Items.MACE), levels);
        }
    }

    private static void conditions(Scene scene) {
        String rules = "'ask_first_level': 0, 'ask_first_items': [{'match': ['minecraft:bow', 'minecraft:iron_axe'], 'with': {'minecraft:repair_cost': 3}}, {'match': '*', 'with': {'minecraft:custom_data': {'some.level': 5}}},"
            + "{'match': '#minecraft:shovels', 'with': {'minecraft:custom_data': {'exact': '7+'}}}]";
        same(on(scene, "{" + rules + "}"), List.of(), "problems");
        asks("item and component", rare(Items.BOW, 3), true);
        asks("the same item without it", new ItemStack(Items.BOW), false);
        asks("another item with it", rare(Items.IRON_SWORD, 3), false);
        asks("an int", data(Items.IRON_SWORD, "{'some.level': 5, other: 1}"), true);
        asks("a byte", data(Items.IRON_SWORD, "{'some.level': 5b}"), true);
        asks("another number", data(Items.IRON_SWORD, "{'some.level': 4}"), false);
        asks("a range", data(Items.IRON_SHOVEL, "{exact: 8L}"), true);
        asks("another item with this data", data(Items.IRON_SWORD, "{exact: 7L}"), false);
        ItemStack broken = rare(Items.BOW, 3);
        broken.setDamageValue(broken.getMaxDamage());
        asks("something broken", broken, true);

        on(scene, "{" + rules + ", 'ask_first_values': {'minecraft:repair_cost': ['3']}, 'ask_never_items': [{'match': 'minecraft:bow'}, {'match': 'minecraft:wooden_hoe'}, {'match': '*', 'with': {'minecraft:custom_data': {'calm': 1}}}]}");
        asks("never beats the lists", rare(Items.BOW, 3), false);
        asks("never beats the tag", new ItemStack(Items.WOODEN_HOE), false);
        asks("never by its data", data(Items.IRON_SWORD, "{'some.level': 5, calm: 1}"), false);
        asks("everything else stays", rare(Items.IRON_SWORD, 3), true);

        // Mods that are not there make no noise, everything else says where it is wrong, and the rest still counts.
        List<String> problems = on(scene, "{'ask_first_level': 0, 'ask_first_items': [{'match': 'not_there:sword'}, {'match': '#not_there:swords'}, {'match': '*', 'with': {'not_there:rarity': 'epic'}}, {'match': 'minecraft:bow'}]}");
        same(problems, List.of(), "problems with mods that are not there");
        asks("the entry after them", new ItemStack(Items.BOW), true);
        asks("something else", new ItemStack(Items.IRON_SWORD), false);
        problems = on(scene, "{'ask_first_level': 0, 'ask_first_items': [{'match': 'minecraft:bowl_of_nothing'}, {'items': 'minecraft:bow'}, {}, 'minecraft:bow', {'match': '*'}, {'match': 'minecraft:bow'}], 'ask_never_items': {}}");
        same(problems.size(), 6, "problems " + problems);
        for (String place : new String[] {"items, entry 1", "items, entry 2", "items, entry 3", "items, entry 4", "items, entry 5"}) check(problems.stream().anyMatch(problem -> problem.contains("custom.json, ask_first_" + place + ":")), "no message about " + place + ": " + problems);
        check(problems.stream().anyMatch(problem -> problem.contains("custom.json, ask_never_items:")), "no message about the list: " + problems);
        TestMod.LOG.info("[INFO] {}", problems);
        asks("the entry after them", new ItemStack(Items.BOW), true);
        asks("something else", new ItemStack(Items.IRON_SWORD), false);
    }

    /** The two examples of docs/values.md, with everything that is there. In the whole pack all of it is. */
    private static void askedWithMods(Scene scene) {
        String examples = "'ask_first_items': [{'match': '#tradescope:found/jewelry', 'with': {'rarity': 'epic'}}, {'match': '*', 'with': {'power_level': 5}}]";
        same(on(scene, "{" + examples + "}"), List.of(), "problems with the examples");
        boolean levels = Mods.loaded("raritycore"), rarities = Mods.loaded("apotheosis");
        List<String> done = new java.util.ArrayList<>();
        if (rarities) {
            // The higher one of both levels counts: a low rarity never hides that the item itself is legendary, mythical or unique.
            List<Item> high = new java.util.ArrayList<>(List.of(Items.NETHERITE_SWORD, Items.MACE));
            if (levels) BuiltInRegistries.ITEM.stream().filter(item -> (int) Mods.call(Mods.type("org.yanbwe.raritycore.api.RarityCoreAPI"), "getRarity", new ItemStack(item)) == 7)
                .max(java.util.Comparator.comparing((Item item) -> new ItemStack(item).isDamageableItem())).ifPresent(item -> {
                high.add(item);
                done.add("unique " + item);
            });
            for (String name : new String[] {"common", "uncommon", "rare", "epic", "mythic"}) {
                String rarity = "\"apotheosis:" + name + "\"";
                asks("a diamond sword, " + name, with(scene, new ItemStack(Items.DIAMOND_SWORD), "apotheosis:rarity", rarity), name.equals("mythic"));
                for (Item item : high) asks(item + ", " + name, with(scene, new ItemStack(item), "apotheosis:rarity", rarity), levels || name.equals("mythic"));
            }
            done.add("apotheosis");
            var jewelry = BuiltInRegistries.ITEM.getOrCreateTag(net.minecraft.tags.TagKey.create(Registries.ITEM, ResourceLocation.parse("tradescope:found/jewelry"))).stream()
                .map(holder -> new ItemStack(holder.value())).filter(stack -> !FoundItems.isSpecial(stack)).findFirst();
            if (jewelry.isPresent()) {
                asks("epic jewelry, " + jewelry.get(), with(scene, jewelry.get().copy(), "apotheosis:rarity", "\"apotheosis:epic\""), true);
                asks("rare jewelry, " + jewelry.get(), with(scene, jewelry.get().copy(), "apotheosis:rarity", "\"apotheosis:rare\""), false);
                done.add("jewelry " + jewelry.get().getItem());
            }
        }
        if (Mods.loaded("dungeon_difficulty")) {
            for (int level : new int[] {1, 4, 5, 6}) {
                ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
                Mods.call(Mods.type("net.dungeon_difficulty.logic.ItemScaling"), "markAsScaled", sword, level);
                asks("power level " + level + ", " + sword.get(DataComponents.CUSTOM_DATA), sword, level == 5);
            }
            done.add("dungeon_difficulty");
        }
        if (levels) {
            asks("netherite", new ItemStack(Items.NETHERITE_SWORD), true);
            done.add("raritycore");
        }
        DataComponentType<?> set = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse("spell_engine:equipment_set"));
        Item part = set == null ? null : BuiltInRegistries.ITEM.stream().filter(item -> new ItemStack(item).has(set)).findFirst().orElse(null);
        if (part != null) {
            on(scene, "{'ask_first_level': 0, 'ask_never_items': [{'match': '" + BuiltInRegistries.ITEM.getKey(part) + "'}]}");
            asks("a part of a set, " + part, new ItemStack(part), true);
            done.add("set " + part);
        }
        TestMod.LOG.info("[INFO] asked with {}", done);
    }

    /** A villager that is not in the world but in a block of Easy Villagers. */
    private static void traderBlock(Scene scene) {
        on(scene, RULES);
        net.minecraft.core.BlockPos pos = scene.origin.offset(0, 0, 2);
        var block = Mods.traderBlock(scene, pos, scene.villager("minecraft:weaponsmith", 2, Deals.all()));
        Bot bot = scene.bot();
        bot.set(9, rare(Items.DIAMOND_SWORD, 3)).set(10, rare(Items.DIAMOND_SWORD, 3)).set(11, new ItemStack(Items.IRON_BOOTS)).set(12, new ItemStack(Items.WHEAT, 20));
        check(Mods.open(block, bot), "opened");
        same(told(bot), "9:2.799 10:2.799", "values at the block");
        scene.expect("not everything", bot, request(bot, List.of(), use(bot, 11, 1)), TradeReason.FOUND_NOT_BOUGHT);
        scene.expect("found items and goods in one trade", bot, request(bot, List.of(line(bot, BUY_BREAD, 2), line(bot, SELL_WHEAT, 1, use(bot, 12, 20))), use(bot, 9, 1), use(bot, 10, 1)), TradeReason.OK);
        same(bot.player().getInventory().countItem(Items.EMERALD) + " " + bot.player().getInventory().countItem(Items.BREAD), "4 12", "after 5.6 + 1 - 2");
        bot.set(9, rare(Items.DIAMOND_SWORD, 3));
        tick(scene, bot);
        same(told(bot), "9:2.799", "a new one");
        TradeRequest request = request(bot, List.of(), use(bot, 9, 1));
        scene.level.destroyBlock(pos, false);
        check(!scene.trade("without the block", bot, request).ok(), "sold to a block that is gone");
        scene.clearGround();
    }

    // ---------------------------------------------------------------- files and commands

    private static void files(Scene scene) {
        List<String> problems = on(scene, "{'values': {'minecraft:nothing_like_this': 1, 'no_such_mod:thing': 1, 'minecraft:trident': 'many', 'minecraft:bow': -1, 'minecraft:mace': {'value': 2.5}, 'BAD ID': 1},"
            + "'surcharges': {'minecraft:repair_cost': {'3': 'x', '4': 10}, 'minecraft:lore': 5}, 'buyers': {'minecraft:mason': ['minecraft:swords']}, 'from_merchants': 'x'}");
        for (String place : new String[] {"values, minecraft:nothing_like_this", "values, minecraft:trident", "values, minecraft:bow", "values, BAD ID", "surcharges, minecraft:repair_cost, 3", "surcharges, minecraft:lore", "buyers, minecraft:mason", "from_merchants"})
            check(problems.stream().anyMatch(problem -> problem.startsWith("config/tradescope/values/custom.json, " + place + ": ")), "no message about " + place + ": " + problems);
        same(problems.size(), 8, "problems " + problems);
        same(value("weaponsmith", Items.MACE) + " " + value("weaponsmith", rare(Items.MACE, 4)), "2.5 12.5", "the rest counts");
        // The written list stays, new items are added, and nothing of the own file is lost.
        String list = read("generated.json"), changed = list.replaceAll("\"minecraft:iron_sword\": \\{ \"value\": 0\\.\\d+", "\"minecraft:iron_sword\": { \"value\": 0.021").replaceAll("    \"minecraft:iron_axe\".*\n", "");
        check(!list.equals(changed), "nothing changed in the test");
        write("generated.json", changed.replace('\'', '"'));
        write("custom.json", "not json");
        List<String> broken = Values.apply(scene.level.getServer(), false);
        same(broken.size(), 1, "problems " + broken);
        check(broken.getFirst().contains("custom.json: is no valid JSON"), broken.getFirst());
        same(read("custom.json"), "not json", "the own file");
        same(value("weaponsmith", Items.IRON_SWORD), "0.021", "what was in the list stays");
        check(generated("iron_axe") != null, "new items are added");
        Values.apply(scene.level.getServer(), true);
        same(value("weaponsmith", Items.IRON_SWORD), ironSword(), "made again");
        write("generated.json", "{ broken");
        same(Values.apply(scene.level.getServer(), false).size(), 1, "only the own file is a problem");
        same(value("weaponsmith", Items.IRON_SWORD), ironSword(), "a broken list is made again");
        write("custom.json", "{'values': {'minecraft:iron_sword': 0.03}}");
        Values.reload(scene.level.getServer());
        same(value("weaponsmith", Items.IRON_SWORD), "0.03", "after /reload");
    }

    private static List<String> run(Bot bot, String command) {
        bot.read();
        bot.client.messages.clear();
        bot.run(command);
        bot.read();
        return bot.client.messages.stream().map(Component::getString).filter(line -> !line.startsWith("[Round") && !line.startsWith("Round ")).toList(); // other mods talk to everybody
    }

    private static void commands(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 1.5}, " + RARE + "}");
        Bot bot = scene.bot();
        bot.player().getInventory().selected = 0;
        bot.set(0, rare(Items.MACE, 3));
        check(run(bot, "tradescope values show").stream().noneMatch(line -> line.contains("6.5")) && run(bot, "tradescope check").stream().noneMatch(line -> line.contains("check.txt")), "without permission");
        var profile = bot.player().getGameProfile();
        var operators = scene.level.getServer().getPlayerList().getOps();
        operators.add(new net.minecraft.server.players.ServerOpListEntry(profile, 2, false));
        try {
            List<String> shown = run(bot, "tradescope values show");
            check(shown.size() == 4 && shown.get(0).contains("6.5") && shown.get(1).contains("weaponsmith") && shown.get(2).contains("1.5 (config/tradescope/values/custom.json)") && shown.get(3).contains("+5"), "show: " + shown);
            bot.set(0, new ItemStack(Items.DIAMOND_CHESTPLATE));
            shown = run(bot, "tradescope values show");
            check(shown.get(0).contains("0.9") && shown.get(3).contains("0.9") && shown.get(3).contains("minecraft:armorer"), "show: " + shown);
            for (Item item : new Item[] {Items.DIRT, Items.EMERALD, Items.BELL, Items.AIR}) {
                bot.set(0, new ItemStack(item));
                TestMod.LOG.info("[INFO] show {}: {}", item, run(bot, "tradescope values show"));
            }
            List<String> made = run(bot, "tradescope values generate");
            check(made.getFirst().contains("generated.json"), "generate: " + made);
            List<String> found = run(bot, "tradescope check");
            check(found.getLast().contains("config/tradescope/check.txt"), "check: " + found);
            off();
            check(run(bot, "tradescope values show").getFirst().contains("preset"), "off");
            check(run(bot, "tradescope check").getLast().contains("check.txt"), "check works without found items");
            check(!Files.exists(Values.folder()), "a list although it is off");
        } finally {
            operators.remove(profile);
        }
    }

    // ---------------------------------------------------------------- Apotheosis

    @SuppressWarnings("unchecked")
    private static ItemStack with(Scene scene, ItemStack stack, String component, String value) {
        DataComponentType<Object> type = (DataComponentType<Object>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse(component));
        var json = JsonParser.parseString(value);
        stack.set(type, type.codecOrThrow().parse(scene.level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), json).getOrThrow());
        return stack;
    }

    private static void apotheosis(Scene scene) {
        on(scene, "{'values': {'minecraft:mace': 1.5}}");
        String[] names = {"common", "uncommon", "rare", "epic", "mythic"}, expected = {"2.5", "3.5", "6.5", "11.5", "21.5"};
        for (int i = 0; i < names.length; i++) {
            ItemStack stack = with(scene, new ItemStack(Items.MACE), "apotheosis:rarity", "\"apotheosis:" + names[i] + "\"");
            same(value("weaponsmith", stack), expected[i], names[i]);
            same(value("weaponsmith", with(scene, stack, "apotheosis:from_trader", "true")), "0.9", names[i] + " from a merchant");
        }
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        for (String name : names) {
            ItemStack stack = with(scene, sword.copy(), "apotheosis:rarity", "\"apotheosis:" + name + "\"");
            same(FoundItems.isSpecial(stack), name.equals("mythic"), "asks about " + name);
        }
        check(!FoundItems.isSpecial(sword), "a sword without a rarity is nothing special");
        check(!Values.hasGems(sword) && !Values.hasGems(with(scene, sword.copy(), "apotheosis:socketed_gems", "[]")), "no gem in it");
        check(Values.hasGems(with(scene, sword.copy(), "apotheosis:socketed_gems", "[{'slot': 0, 'item': {'id': 'minecraft:diamond', 'count': 1}}]".replace('\'', '"'))), "a gem in it");
        ItemStack epic = with(scene, sword.copy(), "apotheosis:rarity", "\"apotheosis:epic\""), mythic = with(scene, sword.copy(), "apotheosis:rarity", "\"apotheosis:mythic\"");
        on(scene, "{'ask_first_level': 0, 'ask_first_values': {'apotheosis:rarity': ['apotheosis:epic']}}");
        check(FoundItems.isSpecial(epic) && !FoundItems.isSpecial(mythic), "the own file replaces the rarities");
        on(scene, "{'ask_first_level': 0, 'ask_first_values': {'apotheosis:rarity': []}}");
        check(!FoundItems.isSpecial(epic) && !FoundItems.isSpecial(mythic), "the own file turns it off");
    }
}
