package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.line;
import static com.drehverschluss.tradescope.test.Deals.use;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.network.WantedItems;
import com.drehverschluss.tradescope.server.MerchantSession;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.Report;
import com.drehverschluss.tradescope.value.PriceCheck;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;

/** Merchants that buy everything with certain properties: the way of writing it, that only what fits is taken, and that nobody else can ever use such an offer. */
final class WantedTests {
    private WantedTests() {}

    static void register() {
        TestList.add("with1_numbers", WantedTests::numbers);
        TestList.add("with1_names", WantedTests::names);
        TestList.add("with1_single_names", WantedTests::singleNames);
        TestList.add("with1_without_a_file", WantedTests::rawComponents);
        TestList.add("with2_durability", WantedTests::durability);
        TestList.add("with3_groups", WantedTests::groups);
        TestList.add("with4_mistakes", WantedTests::mistakes);
        TestList.add("with4_property_files", WantedTests::propertyFiles);
        TestList.add("with5_trade", WantedTests::trade);
        TestList.add("with5_stock_and_discounts", WantedTests::stock);
        TestList.add("with5_with_something_else", WantedTests::extra);
        TestList.add("with6_forged", WantedTests::forged);
        TestList.add("with6_item_changes", WantedTests::changedItem);
        TestList.add("with7_vanilla_window", WantedTests::vanilla);
        TestList.add("with7_without_tradescope", WantedTests::withoutTradescope);
        TestList.add("with8_other_files", WantedTests::otherFiles);
        TestList.add("with8_locked", WantedTests::locked);
        TestList.add("with8_every_merchant", WantedTests::merchants);
        TestList.add("with9_what_the_client_gets", WantedTests::client);
        TestList.add("with9_speed", WantedTests::speed);
        TestList.add("with10_price_check", WantedTests::priceCheck);
        TestList.add("with11_table", WantedTests::table);
        TestList.addWith("easy_villagers", "with7_auto_trader", WantedTests::autoTrader);
        TestList.addWith("easy_villagers", "with8_trader_block", WantedTests::traderBlock);
        TestList.add("with12_raritycore_and_apotheosis", WantedTests::rarities);
        TestList.addWith("raritycore", "with12_one_strange_item", WantedTests::strangeItem);
        TestList.add("with13_values", WantedTests::values);
        TestList.add("with14_icon", WantedTests::icon);
        TestList.add("with15_only_what_is_loaded", WantedTests::loaded);
        TestList.add("with15_lists", WantedTests::lists);
        TestList.add("with16_to_the_client", WantedTests::toClient);
        TestList.add("with18_page_changes_nothing", WantedTests::pageKeeps);
        TestList.add("with18_page_rows", WantedTests::pageRows);
        TestList.add("with18_page_groups", WantedTests::pageGroups);
        TestList.add("with17_filter_without_the_mod", WantedTests::filterMissing);
        TestList.addWith("ftbfiltersystem", "with17_ftb_filter", WantedTests::filter);
    }

    // ---------------------------------------------------------------- the page of the editor

    private static MatchDraft page(Scene scene, String entry, ItemStack sample) {
        return new MatchDraft(scene.level.registryAccess(), JsonParser.parseString(entry.replace('\'', '"')).getAsJsonObject(), sample, ItemStack.EMPTY, null);
    }

    private static String written(MatchDraft page) {
        JsonObject out = JsonParser.parseString("{\"item\": \"minecraft:stick\", \"price\": 3}").getAsJsonObject();
        page.write(out);
        out.remove("price");
        return out.toString().replace('"', '\'');
    }

    private static String says(String entry) {
        return wanted(entry).conditions().stream().map(line -> line.name().getString() + " " + line.value().getString()).toList().toString();
    }

    private static MatchDraft.Row row(MatchDraft page, String where) {
        return page.rows().stream().filter(row -> row.where().equals(where)).findFirst().orElseThrow(() -> new IllegalStateException(where + " is not in " + page.rows().stream().map(MatchDraft.Row::where).toList()));
    }

    /** Everything a file can say comes out as it was, also what the page has no fields for. */
    private static void pageKeeps(Scene scene) {
        for (String with : new String[] {"'durability':'50+'", "'durability':'0-25'", "'durability':100", "'enchantments':'none'", "'enchantments':'mending'", "'enchantments':{'min':3}", "'enchantments':{'all':[{'power':'4+'},'flame']}", "'enchantments':{'any':['mending','minecraft:flame']}",
            "'enchantments':{'min':2,'of':['mending','flame',{'power':'1-3'}]}", "'enchantments':{'sharpness':3}", "'potion':'healing'", "'minecraft:custom_data':{'some.mod':{'level':'4-7'}}", "'minecraft:custom_data':true", "'minecraft:custom_name':false", "'values':{'generic.attack_damage':'8+'}", "'test_level':'4-7'"}) {
            String entry = "{'match':'#minecraft:swords','with':{" + with + "}}";
            wanted(entry); // it is right
            MatchDraft page = page(scene, entry, new ItemStack(Items.DIAMOND_SWORD));
            same(written(page), entry, "untouched");
            check(page.problem() == null && page.rows().stream().filter(MatchDraft.Row::isOn).count() == 1, with + ": " + page.problem());
            check(page.rows().stream().filter(MatchDraft.Row::isOn).noneMatch(row -> row.asked instanceof MatchDraft.Other), "no fields for " + with);
            // Off and on again is the same.
            MatchDraft.Row row = page.rows().stream().filter(MatchDraft.Row::isOn).findFirst().orElseThrow();
            page.toggle(row);
            same(written(page), "{'match':'#minecraft:swords'}", "off");
            page.toggle(row);
            same(written(page), entry, "on again");
            // Written by the page itself it still means the same.
            page.changed(row);
            same(says(written(page)), says(entry), "written anew: " + written(page));
        }
        same(written(page(scene, "{'match':['minecraft:bow','#minecraft:axes']}", ItemStack.EMPTY)), "{'match':['minecraft:bow','#minecraft:axes']}", "several groups");
    }

    /** A row for each property of the example, with its values and without a tick. */
    private static void pageRows(Scene scene) {
        ItemStack sword = enchanted(scene, Items.DIAMOND_SWORD, 3, Enchantments.SHARPNESS, Enchantments.LOOTING);
        sword.setDamageValue(sword.getMaxDamage() / 2);
        sword.set(DataComponents.CUSTOM_DATA, data(Items.STICK, "{'some.mod': {'a.level': 5}, other: {x: 1b}}").get(DataComponents.CUSTOM_DATA));
        MatchDraft page = page(scene, "{}", sword);
        same(written(page), "{'match':'minecraft:diamond_sword'}", "nothing is ticked");
        check(page.rows().stream().noneMatch(MatchDraft.Row::isOn), "a tick");
        check(row(page, "durability").asked instanceof MatchDraft.Numbers left && left.from == 50 && left.to == null, "durability");
        check(row(page, "test_level").asked instanceof MatchDraft.Numbers level && level.from == 5 && level.to == 5, "the level of another mod");
        check(page.rows().stream().noneMatch(row -> row.isRaw() && row.where().contains("some.mod")), "a file knows it already");
        check(row(page, "minecraft:custom_data > other > x").isRaw(), "without a file");
        check(page.rows().stream().noneMatch(row -> row.property.key().equals("potion")) && page.addable().stream().noneMatch(one -> one.key().equals("potion")), "a potion is no question for a sword");
        same(page.onItem(row(page, "enchantments").property), java.util.Map.of("minecraft:sharpness", 3.0, "minecraft:looting", 3.0), "enchantments on the item");

        page.toggle(row(page, "test_level"));
        same(written(page), "{'match':'minecraft:diamond_sword','with':{'test_level':5}}", "ticked");
        MatchDraft.Numbers level = (MatchDraft.Numbers) row(page, "test_level").asked;
        level.from = 4;
        level.to = 7.0;
        page.changed(row(page, "test_level"));
        same(written(page), "{'match':'minecraft:diamond_sword','with':{'test_level':'4-7'}}", "a range");
        level.to = null;
        page.changed(row(page, "test_level"));
        same(written(page), "{'match':'minecraft:diamond_sword','with':{'test_level':'4+'}}", "no end");
        page.toggle(row(page, "test_level"));

        MatchDraft.Row enchantments = row(page, "enchantments");
        page.toggle(enchantments);
        same(says(written(page)), says("{'match': 'minecraft:diamond_sword', 'with': {'enchantments': {'all': [{'looting': '3+'}, {'sharpness': '3+'}]}}}"), "both of them: " + written(page));
        check(page.fits(sword) && !page.fits(new ItemStack(Items.DIAMOND_SWORD)), "the example always fits");
        MatchDraft.Names names = (MatchDraft.Names) enchantments.asked;
        names.min = 1;
        page.changed(enchantments);
        check(written(page).contains("'any':["), "one of them is enough: " + written(page));
        names.toggle("minecraft:mending", null);
        same(names.min, 1, "a number somebody has chosen stays");
        names.min = 2;
        page.changed(enchantments);
        check(written(page).contains("'min':2,'of':["), "two of three: " + written(page));
        for (String name : List.copyOf(names.chosen.keySet())) names.toggle(name, null);
        page.changed(enchantments);
        check(written(page).contains("'enchantments':{'min':1}"), "any: " + written(page));
        names.none = true;
        page.changed(enchantments);
        check(written(page).contains("'enchantments':'none'") && !page.fits(sword) && page.fits(new ItemStack(Items.DIAMOND_SWORD)), "none: " + written(page));
        names.toggle("minecraft:mending", null);
        check(!names.none, "none excludes everything else");

        // Something the example does not have.
        MatchDraft plain = page(scene, "{}", new ItemStack(Items.IRON_SWORD));
        check(plain.rows().stream().noneMatch(row -> row.property.key().equals("enchantments")), "a row for nothing");
        plain.add(plain.addable().stream().filter(one -> one.key().equals("enchantments")).findFirst().orElseThrow());
        same(written(plain), "{'match':'minecraft:iron_sword','with':{'enchantments':{'min':1}}}", "added: any of them");
        check(plain.addable().stream().noneMatch(one -> one.key().equals("enchantments")), "it can be added twice");
        // Another example: what is ticked stays.
        plain.setSample(sword);
        same(written(plain), "{'match':'minecraft:diamond_sword','with':{'enchantments':{'min':1}}}", "another example");
    }

    /** From the item to everything, and everything needs a condition. */
    private static void pageGroups(Scene scene) {
        MatchDraft page = page(scene, "{}", new ItemStack(Items.IRON_SWORD));
        List<String> groups = page.groups().stream().map(MatchDraft.Group::match).toList();
        same(groups.getFirst() + " " + groups.getLast(), "minecraft:iron_sword *", "from narrow to wide");
        check(groups.contains("#tradescope:groups/swords") && groups.contains("#tradescope:found/weapons") && groups.indexOf("#tradescope:groups/swords") < groups.indexOf("#tradescope:found/weapons"), "swords come before weapons: " + groups);
        check(!groups.contains("#tradescope:found/armor") && !groups.contains("#tradescope:groups/axes"), "only groups the item belongs to: " + groups);
        check(page.tags().stream().anyMatch(tag -> tag.match().equals("#minecraft:swords")), "all tags of the item");
        page.choose(page.groups().stream().filter(group -> group.match().equals("#tradescope:found/weapons")).findFirst().orElseThrow());
        check(page.fits(new ItemStack(Items.DIAMOND_AXE)) && !page.fits(new ItemStack(Items.BREAD)), "weapons");
        page.choose(page.groups().getLast());
        check(page.isUnfinished() && page.problem() != null && page.wanted() == null, "everything without a condition");
        page.toggle(row(page, "durability"));
        check(!page.isUnfinished() && page.problem() == null && page.fits(new ItemStack(Items.IRON_PICKAXE)), "with one");
        same(page.style() + "", "CYCLING", "the picture");
        page.setPicture(new ItemStack(Items.EMERALD));
        same(page.style() + " " + written(page), "FIXED {'match':'*','with':{'durability':'100+'},'icon':{'item':'minecraft:emerald','style':'fixed'}}", "another picture changes only that");
        page.setStyle(com.drehverschluss.tradescope.trade.WantedIcon.Style.VEILED);
        check(written(page).endsWith("'style':'veiled'}}"), "veiled");
    }

    // ---------------------------------------------------------------- helpers

    static Wanted wanted(String text) {
        try {
            return Wanted.read(JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject(), PropertyFiles.current());
        } catch (WantedException e) {
            throw new IllegalStateException(text + ": " + e.getMessage());
        }
    }

    private static void fits(String with, ItemStack stack, boolean expected) {
        String text = with.startsWith("{'match'") ? with : "{'match': '*', 'with': " + with + "}";
        same(wanted(text).isBought(stack), expected, text + " and " + stack + " " + stack.getComponentsPatch());
    }

    static ItemStack data(Item item, String data) {
        ItemStack stack = new ItemStack(item);
        try {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(TagParser.parseTag(data.replace('\'', '"'))));
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException(data, e);
        }
        return stack;
    }

    static Holder<Enchantment> enchantment(Scene scene, ResourceKey<Enchantment> key) {
        return scene.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key);
    }

    @SafeVarargs
    static ItemStack enchanted(Scene scene, Item item, int level, ResourceKey<Enchantment>... keys) {
        ItemStack stack = new ItemStack(item);
        for (ResourceKey<Enchantment> key : keys) stack.enchant(enchantment(scene, key), level);
        return stack;
    }

    static ItemStack worn(Item item, int left) {
        ItemStack stack = new ItemStack(item);
        stack.setDamageValue(stack.getMaxDamage() - left);
        return stack;
    }

    /** A component of another mod, written like in a file. */
    static <V> ItemStack with(Scene scene, ItemStack stack, String component, String json) {
        @SuppressWarnings("unchecked") DataComponentType<V> type = (DataComponentType<V>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse(component));
        ItemStack copy = stack.copy();
        copy.set(type, type.codecOrThrow().parse(scene.level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), JsonParser.parseString(json.replace('\'', '"'))).getOrThrow());
        return copy;
    }

    private static Report file(Scene scene, String buys) {
        return Files.use(scene, "smith", "{'trader': 'minecraft:weaponsmith', 'levels': {'1': {'buys': [" + buys + "]}}}");
    }

    private static void good(Scene scene, String buys) {
        same(file(scene, buys).problems(), List.of(), "problems with " + buys);
    }

    private static final String LEVELS = "{'id': 'power', 'match': '#minecraft:swords', 'with': {'minecraft:custom_data': {'dd.rsf': '4-7'}}, 'price': 10, 'limit': 3, 'xp': 4}";

    private static ItemStack sword(Item item, int level) {
        return data(item, "{'dd.rsf': " + level + "}");
    }

    /** One player with swords from level 3 on in the slots from 9 on. */
    private static Bot customer(Scene scene, String buys) {
        good(scene, buys);
        Bot bot = scene.bot();
        bot.player().getInventory().clearContent();
        Item[] swords = {Items.IRON_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.STONE_SWORD, Items.GOLDEN_SWORD, Items.WOODEN_SWORD};
        for (int i = 0; i < swords.length; i++) bot.set(9 + i, sword(swords[i], 3 + i));
        scene.villager("minecraft:weaponsmith", 1, null);
        scene.open(bot);
        return bot;
    }

    private static MerchantOffer offer(Bot bot) {
        return bot.offers().getFirst();
    }

    // ---------------------------------------------------------------- the way of writing it

    private static void numbers(Scene scene) {
        for (String kind : new String[] {"5b", "5s", "5", "5L", "5.0f", "5.0d"}) {
            ItemStack stack = data(Items.STICK, "{a: " + kind + "}");
            for (String fitting : new String[] {"5", "'5'", "'4-7'", "'5-7'", "'4-5'", "'5+'", "'4+'", "'5-5'", "'4.5-5.5'", "' 4 - 7 '", "'-3-5'", "{'any': [4, 5]}", "{'any': ['1-2', '5+']}", "{'min': 1}", "true"}) fits("{'minecraft:custom_data': {'a': " + fitting + "}}", stack, true);
            for (String other : new String[] {"4", "'6+'", "'6-7'", "'1-4'", "'5.1+'", "'epic'", "'none'", "{'any': [4, 6]}", "{'all': ['4+', '6+']}", "{'min': 2}", "false"}) fits("{'minecraft:custom_data': {'a': " + other + "}}", stack, false);
        }
        fits("{'minecraft:custom_data': {'a': 0.35}}", data(Items.STICK, "{a: 0.35f}"), true);
        fits("{'minecraft:custom_data': {'a': '0.35+'}}", data(Items.STICK, "{a: 0.349f}"), false);
        fits("{'minecraft:custom_data': {'a': '-5--2'}}", data(Items.STICK, "{a: -3}"), true);
        fits("{'minecraft:custom_data': {'a': '-5--2'}}", data(Items.STICK, "{a: 3}"), false);
        fits("{'minecraft:custom_data': {'a': '5'}}", data(Items.STICK, "{a: '5'}"), true);
        fits("{'minecraft:custom_data': {'a': '4+'}}", data(Items.STICK, "{b: 5}"), false);
        fits("{'minecraft:custom_data': {'a': 'none'}}", data(Items.STICK, "{b: 5}"), true);
        fits("{'minecraft:custom_data': {'a': '4+', 'b': '6+'}}", data(Items.STICK, "{a: 5, b: 5}"), false);
        fits("{'minecraft:custom_data': {'a': '4+', 'b': '5+'}}", data(Items.STICK, "{a: 5, b: 5}"), true);
        // Values inside of others, and a name with a dot in it.
        fits("{'minecraft:custom_data': {'mod': {'some.level': '4-7', 'name': 'fork'}}}", data(Items.STICK, "{mod: {'some.level': 7, name: 'fork', other: [1, 2]}}"), true);
        fits("{'minecraft:custom_data': {'mod': {'some.level': '4-7', 'name': 'spoon'}}}", data(Items.STICK, "{mod: {'some.level': 7, name: 'fork'}}"), false);
        fits("{'minecraft:custom_data': {'mod': {'list': {'all': ['a', 'b']}}}}", data(Items.STICK, "{mod: {list: ['a', 'c', 'b'], n: 'x'}}"), true);
        fits("{'minecraft:custom_data': {'mod': {'list': {'all': ['a', 'b']}}}}", data(Items.STICK, "{mod: {list: ['a', 'c'], n: 'x'}}"), false);
    }

    private static void names(Scene scene) {
        ItemStack plain = new ItemStack(Items.IRON_SWORD), one = enchanted(scene, Items.IRON_SWORD, 3, Enchantments.SHARPNESS), two = enchanted(scene, Items.IRON_SWORD, 2, Enchantments.SHARPNESS, Enchantments.LOOTING),
            three = enchanted(scene, Items.IRON_SWORD, 1, Enchantments.SHARPNESS, Enchantments.LOOTING, Enchantments.UNBREAKING);
        Object[][] cases = { // which of the four fit
            {"'sharpness'", false, true, true, true}, {"'minecraft:looting'", false, false, true, true}, {"'none'", true, false, false, false}, {"{'min': 1}", false, true, true, true}, {"{'min': 3}", false, false, false, true},
            {"{'any': ['looting', 'mending']}", false, false, true, true}, {"{'all': ['sharpness', 'looting']}", false, false, true, true}, {"{'all': ['sharpness', 'mending']}", false, false, false, false},
            {"{'min': 2, 'of': ['sharpness', 'looting', 'unbreaking']}", false, false, true, true}, {"{'min': 2, 'of': ['sharpness', 'mending', 'unbreaking']}", false, false, false, true}, {"{'min': 1, 'of': ['mending', 'looting']}", false, false, true, true},
            {"{'sharpness': '2+'}", false, true, true, false}, {"{'minecraft:sharpness': '3'}", false, true, false, false}, {"{'sharpness': '2+', 'looting': '1+'}", false, false, true, false}, {"{'mending': 'none', 'sharpness': '1+'}", false, true, true, true},
            {"{'any': [{'sharpness': '3+'}, 'unbreaking']}", false, true, false, true}, {"{'all': [{'sharpness': '1-2'}, 'looting']}", false, false, true, true}, {"true", false, true, true, true}, {"false", true, false, false, false}};
        ItemStack[] stacks = {plain, one, two, three};
        for (Object[] c : cases) for (int i = 0; i < 4; i++) fits("{'enchantments': " + c[0] + "}", stacks[i], (boolean) c[i + 1]);
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        fits("{'enchantments': 'none'}", book, true);
        book.enchant(enchantment(scene, Enchantments.MENDING), 1);
        fits("{'enchantments': 'mending'}", book, true);
        fits("{'enchantments': 'none'}", book, false);
        fits("{'enchantments': 'unbreaking'}", book, false);
    }

    private static void singleNames(Scene scene) {
        ItemStack healing = PotionContents.createItemStack(Items.POTION, Potions.HEALING), arrow = PotionContents.createItemStack(Items.TIPPED_ARROW, Potions.HEALING), strong = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.STRONG_HEALING);
        fits("{'potion': 'healing'}", healing, true);
        fits("{'potion': 'minecraft:healing'}", arrow, true);
        fits("{'potion': 'healing'}", strong, false);
        fits("{'potion': {'any': ['healing', 'strong_healing']}}", strong, true);
        fits("{'potion': 'healing'}", new ItemStack(Items.POTION), false);
        fits("{'potion': 'none'}", new ItemStack(Items.STICK), true);
        ItemStack trimmed = with(scene, new ItemStack(Items.DIAMOND_CHESTPLATE), "minecraft:trim", "{'pattern': 'minecraft:coast', 'material': 'minecraft:gold'}");
        fits("{'trim_pattern': 'coast', 'trim_material': 'gold'}", trimmed, true);
        fits("{'trim_pattern': 'coast', 'trim_material': 'iron'}", trimmed, false);
        fits("{'trim_pattern': {'min': 1}}", trimmed, true);
        fits("{'trim_pattern': {'min': 1}}", new ItemStack(Items.DIAMOND_CHESTPLATE), false);
        ItemStack horn = with(scene, new ItemStack(Items.GOAT_HORN), "minecraft:instrument", "'minecraft:sing_goat_horn'");
        fits("{'goat_horn': 'sing_goat_horn'}", horn, true);
        fits("{'goat_horn': 'ponder_goat_horn'}", horn, false);
    }

    /** By the name of the component alone, also what every item of its kind has. */
    private static void rawComponents(Scene scene) {
        ItemStack named = new ItemStack(Items.IRON_SWORD), hard = new ItemStack(Items.IRON_SWORD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Fork"));
        hard.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        fits("{'minecraft:custom_name': true}", named, true);
        fits("{'minecraft:custom_name': true}", hard, false);
        fits("{'minecraft:unbreakable': true}", hard, true);
        fits("{'minecraft:unbreakable': false}", hard, false);
        fits("{'minecraft:unbreakable': 'none'}", named, true);
        fits("{'minecraft:repair_cost': '1+'}", with(scene, named, "minecraft:repair_cost", "3"), true);
        fits("{'minecraft:repair_cost': 0}", named, true);
        fits("{'minecraft:rarity': 'epic'}", new ItemStack(Items.MACE), true);
        fits("{'minecraft:rarity': 'epic'}", named, false);
        fits("{'minecraft:food': {'nutrition': '5+'}}", new ItemStack(Items.BREAD), true);
        fits("{'minecraft:food': {'nutrition': '6+'}}", new ItemStack(Items.BREAD), false);
        fits("{'minecraft:enchantments': {'levels': {'minecraft:sharpness': '3+'}}}", enchanted(scene, Items.IRON_SWORD, 3, Enchantments.SHARPNESS), true);
        fits("{'minecraft:enchantments': {'levels': {'minecraft:sharpness': '4+'}}}", enchanted(scene, Items.IRON_SWORD, 3, Enchantments.SHARPNESS), false);
    }

    private static void durability(Scene scene) {
        int all = new ItemStack(Items.DIAMOND_SWORD).getMaxDamage();
        Object[][] cases = { // left, then: not mentioned, "0+", "50+", "100", "0", "1-50"
            {all, true, true, true, true, false, false}, {all - 1, true, true, true, false, false, false}, {all / 2 + 1, true, true, true, false, false, true}, {all / 2 - 20, true, true, false, false, false, true},
            {1, true, true, false, false, false, true}, {0, false, true, false, false, true, false}};
        String[] conditions = {"", "'0+'", "'50+'", "100", "0", "'1-50'"};
        for (Object[] c : cases) for (int i = 0; i < conditions.length; i++) {
            fits("{'match': 'minecraft:diamond_sword'" + (i == 0 ? "" : ", 'with': {'durability': " + conditions[i] + "}") + "}", worn(Items.DIAMOND_SWORD, (int) c[0]), (boolean) c[i + 1]);
        }
        fits("{'match': '*', 'with': {'durability': '50+'}}", new ItemStack(Items.STICK), true); // it can never break
        ItemStack hard = worn(Items.DIAMOND_SWORD, 1);
        hard.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        fits("{'match': '*', 'with': {'durability': 100}}", hard, true);
    }

    private static void groups(Scene scene) {
        ItemStack bow = new ItemStack(Items.BOW), sword = new ItemStack(Items.IRON_SWORD);
        fits("{'match': 'minecraft:bow'}", bow, true);
        fits("{'match': 'bow'}", bow, true);
        fits("{'match': 'minecraft:bow'}", sword, false);
        fits("{'match': '#minecraft:swords'}", sword, true);
        fits("{'match': ['minecraft:bow', '#minecraft:swords']}", sword, true);
        fits("{'match': ['minecraft:bow', '#minecraft:swords']}", bow, true);
        fits("{'match': ['minecraft:bow', 'not_there:sword', '#not_there:swords']}", bow, true);
        fits("{'match': ['minecraft:bow', '#minecraft:swords']}", new ItemStack(Items.STICK), false);
        fits("{'match': '#tradescope:found/weapons', 'with': {'enchantments': 'none'}}", sword, true);
        // Money is never meant, and nothing is not an item.
        for (Item money : new Item[] {Items.EMERALD, Items.EMERALD_BLOCK}) fits("{'match': '*', 'with': {'enchantments': 'none'}}", new ItemStack(money), false);
        fits("{'match': 'minecraft:emerald'}", new ItemStack(Items.EMERALD), false);
        fits("{'match': '*', 'with': {'enchantments': 'none'}}", ItemStack.EMPTY, false);
    }

    // ---------------------------------------------------------------- mistakes

    private static void mistakes(Scene scene) {
        String[][] wrong = {
            {"'match': '*'", "every item without any condition"}, {"'match': '*', 'with': {}", "every item without any condition"}, {"'match': '*', 'with': {'durability': '0+'}", "every item without any condition"},
            {"'match': 'minecraft:nothing_like_that'", "item minecraft:nothing_like_that doesn't exist"}, {"'match': '#minecraft:nothing_like_that'", "item tag minecraft:nothing_like_that doesn't exist"}, {"'match': 5", "expected an item like"}, {"'match': []", "expected an item like"},
            {"'match': 'minecraft:bow', 'with': 'epic'", "expected { \"property\": value }"}, {"'match': 'minecraft:bow', 'with': {'power': 4}", "property or data component \"power\" doesn't exist"}, {"'match': 'minecraft:bow', 'with': {'minecraft:power': 4}", "\"minecraft:power\""},
            {"'match': 'minecraft:bow', 'with': {'enchantments': 'sharpnes'}", "\"sharpnes\" doesn't exist"}, {"'match': 'minecraft:bow', 'with': {'enchantments': '4+'}", "\"4+\" doesn't exist"}, {"'match': 'minecraft:bow', 'with': {'enchantments': {'sharp': 4}}", "\"sharp\" doesn't exist"},
            {"'match': 'minecraft:bow', 'with': {'enchantments': {'any': []}}", "a list with something in it"}, {"'match': 'minecraft:bow', 'with': {'enchantments': {'any': 'power'}}", "a list with something in it"}, {"'match': 'minecraft:bow', 'with': {'enchantments': {'min': 3, 'of': ['power', 'flame']}}", "from 1 to 2"},
            {"'match': 'minecraft:bow', 'with': {'enchantments': {'min': 0}}", "from 1 to"}, {"'match': 'minecraft:bow', 'with': {'enchantments': {'min': 1.5}}", "from 1 to"}, {"'match': 'minecraft:bow', 'with': {'enchantments': {'any': ['power'], 'all': ['flame']}}", "expected only one of"},
            {"'match': 'minecraft:bow', 'with': {'enchantments': {'min': 2, 'any': ['power']}}", "expected only one of"}, {"'match': 'minecraft:bow', 'with': {'enchantments': {'all': ['power', 'minecraft:power']}}", "in the list twice"}, {"'match': 'minecraft:bow', 'with': {'enchantments': {'all': ['power', 'none']}}", "a list can only have"},
            {"'match': 'minecraft:bow', 'with': {'enchantments': {'all': [{'any': ['power']}]}}", "a list can only have"}, {"'match': 'minecraft:bow', 'with': {'enchantments': []}", "expected a value like"}, {"'match': 'minecraft:bow', 'with': {'enchantments': {}}", "expected a value like"},
            {"'match': 'minecraft:bow', 'with': {'durability': '70-30'}", "has to be the smaller one"}, {"'match': 'minecraft:bow', 'with': {'durability': 'good'}", "expected percent"}, {"'match': 'minecraft:bow', 'with': {'durability': {'min': 5}}", "expected percent"},
            {"'item': 'minecraft:bow', 'with': {'durability': 100}", "only works together with \"match\""}, {"'item': 'minecraft:bow', 'match': 'minecraft:bow'", "exactly one of"}, {"'match': 'minecraft:bow', 'count': 65", "from 1 to 64"}};
        for (String[] one : wrong) {
            List<String> problems = file(scene, "{" + one[0] + ", 'price': 1}, {'match': 'minecraft:bow', 'price': 2}").problems();
            check(problems.size() == 1 && problems.getFirst().contains("smith.json, levels.1.buys[1]") && problems.getFirst().contains(one[1]), one[0] + " says " + problems);
            same(scene.villager("minecraft:weaponsmith", 1, null).getOffers().size(), 1, "the rest counts, " + one[0]);
            scene.removeMerchants();
        }
        same(file(scene, "{'match': 'minecraft:bow'}, {'match': 'minecraft:bow', 'price': 2}").problems().size(), 1, "no price");
        List<String> problems = file(scene, "{'match': 'minecraft:bow', 'price': 2, 'price_multiplier': 0.2, 'components': {}}").problems();
        check(problems.size() == 2 && problems.stream().allMatch(problem -> problem.contains("not possible together with \"match\"")), "not used: " + problems);
        problems = Files.use(scene, "smith", "{'trader': 'minecraft:weaponsmith', 'levels': {'1': {'sells': [{'match': 'minecraft:bow', 'price': 1}, {'item': 'minecraft:bow', 'extra': {'match': 'minecraft:bow'}}, {'item': 'minecraft:bow', 'price': 1}]}}}").problems();
        check(problems.size() == 2 && problems.getFirst().contains("only possible in \"buys\"") && problems.getLast().contains("conditions are only possible for what a trader buys"), "sells: " + problems);
        // Mods that are not there make no noise.
        for (String missing : new String[] {"'match': 'not_there:sword'", "'match': '#not_there:swords'", "'match': 'minecraft:bow', 'with': {'not_there:level': 5}", "'match': 'minecraft:bow', 'with': {'enchantments': 'not_there:cut'}"}) {
            good(scene, "{" + missing + ", 'price': 1}, {'match': 'minecraft:bow', 'price': 2}");
            same(scene.villager("minecraft:weaponsmith", 1, null).getOffers().size(), 1, "the rest counts, " + missing);
            scene.removeMerchants();
        }
        if (!Mods.loaded("dungeon_difficulty")) good(scene, "{'match': 'minecraft:bow', 'with': {'power_level': 5}, 'price': 1}, {'match': 'minecraft:bow', 'price': 2}");
        if (!Mods.loaded("apotheosis")) good(scene, "{'match': 'minecraft:bow', 'with': {'affixes': {'min': 1}}, 'price': 1}, {'match': 'minecraft:bow', 'price': 2}");
        if (!Mods.loaded("raritycore")) good(scene, "{'match': 'minecraft:bow', 'with': {'rarity': 'unique'}, 'price': 1}, {'match': 'minecraft:bow', 'price': 2}");
    }

    /** Files of a pack: own ones, ones that replace those of Tradescope, broken ones. They stand in the data of the test mod. */
    private static void propertyFiles(Scene scene) {
        List<String> problems = PropertyFiles.apply(scene.level.getServer());
        TestMod.LOG.info("[INFO] {}", problems);
        for (String wrong : new String[] {"broken.json: can't be read", "no_component.json, component: there's no data component minecraft:nothing", "no_list.json, list: there's nothing in the folder", "no_list.json, extra: unknown setting", "no_built_in.json, built_in: expected"}) check(problems.stream().anyMatch(problem -> problem.contains(wrong)), "no message " + wrong + " in " + problems);
        check(problems.stream().noneMatch(problem -> problem.contains("not_there")), "noise about a mod that is not there: " + problems);
        ItemStack stack = data(Items.STICK, "{'some.mod': {'a.level': 6, tags: ['test:one', 'test:deep/two']}}");
        fits("{'test_level': '4-7'}", stack, true);
        fits("{'test_level': '7+'}", stack, false);
        fits("{'test_tags': {'all': ['one', 'two']}}", stack, true); // the last part of a name is enough
        fits("{'test_tags': 'three'}", stack, false);
        // More of them end like that: every one is meant. With a number behind it nobody could say which one.
        for (String folder : new String[] {"a", "b"}) fits("{'test_tags': {'all': ['one', 'same']}}", data(Items.STICK, "{'some.mod': {tags: ['test:one', 'tradescope_tests:" + folder + "/same']}}"), true);
        fits("{'test_tags': {'all': ['one', 'same']}}", stack, false);
        List<String> several = file(scene, "{'match': '*', 'with': {'test_tags': {'same': '2+'}}, 'price': 1}").problems();
        check(several.size() == 2 && several.getFirst().contains("can mean several things") && several.getFirst().contains("tradescope_tests:a/same, tradescope_tests:b/same"), "several: " + several);
        same(wanted("{'match': '*', 'with': {'test_level': 5}}").conditions().getFirst().name().getString(), "Test Level", "own name");
    }

    // ---------------------------------------------------------------- trading

    private static void trade(Scene scene) {
        Bot bot = customer(scene, LEVELS);
        Villager villager = (Villager) scene.merchants.getLast();
        scene.trade("too low", bot, TradeReason.WRONG_ITEM, line(bot, 0, 1, use(bot, 9, 1)));
        scene.trade("too high", bot, TradeReason.WRONG_ITEM, line(bot, 0, 1, use(bot, 14, 1)));
        scene.trade("one that fits and one that does not", bot, TradeReason.WRONG_ITEM, line(bot, 0, 2, use(bot, 10, 1), use(bot, 9, 1)));
        scene.trade("nothing named", bot, TradeReason.ITEMS_MISSING, line(bot, 0, 1));
        scene.trade("two different ones at once", bot, TradeReason.OK, line(bot, 0, 2, use(bot, 10, 1), use(bot, 12, 1)));
        same(offer(bot).getUses() + " " + villager.getVillagerXp() + " " + bot.player().getInventory().countItem(Items.EMERALD), "2 8 20", "used, experience and emeralds");
        same(bot.client.state.infos().get(0).wanted().orElseThrow().left(), 1, "left for the client");
        scene.trade("more than there is stock", bot, TradeReason.NOT_ENOUGH_STOCK, line(bot, 0, 2, use(bot, 11, 1), use(bot, 13, 1)));
        scene.trade("the last one", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 13, 1)));
        scene.trade("used up", bot, TradeReason.SOLD_OUT, line(bot, 0, 1, use(bot, 11, 1)));

        // Three pieces for one trade, all different, and together with other goods.
        Bot other = customer(scene, "{'match': ['#minecraft:swords', 'minecraft:arrow'], 'count': 3, 'price': 2}, {'item': 'minecraft:stick', 'count': 4, 'price': 1}");
        other.set(20, new ItemStack(Items.ARROW, 10)).set(21, new ItemStack(Items.STICK, 8)).set(22, worn(Items.IRON_SWORD, 0)).set(23, Deals.box(new ItemStack(Items.DIAMOND)));
        scene.trade("two of three", other, TradeReason.WHOLE_BUNDLES, new TradeLine(0, 2, offer(other).getBaseCostA(), ItemStack.EMPTY, offer(other).getResult().copy(), List.of(use(other, 9, 1), use(other, 10, 1))));
        scene.trade("something broken", other, TradeReason.WRONG_ITEM, line(other, 0, 1, use(other, 9, 1), use(other, 10, 1), use(other, 22, 1)));
        scene.trade("three different things and sticks", other, TradeReason.OK, line(other, 0, 1, use(other, 9, 1), use(other, 11, 1), use(other, 20, 1)), line(other, 1, 2, use(other, 21, 8)));
        same(other.player().getInventory().countItem(Items.EMERALD), 4, "emeralds");
        scene.trade("many of one stack", other, TradeReason.OK, line(other, 0, 3, use(other, 20, 9)));

        // Boxes: empty ones like everything else, never one with something in it.
        Bot packer = customer(scene, "{'match': 'minecraft:shulker_box', 'price': 5}");
        packer.set(20, Deals.box(new ItemStack(Items.DIAMOND))).set(21, new ItemStack(Items.SHULKER_BOX));
        scene.trade("a full box", packer, TradeReason.BOX_LOCKED, line(packer, 0, 1, use(packer, 20, 1)));
        scene.trade("an empty box", packer, TradeReason.OK, line(packer, 0, 1, use(packer, 21, 1)));
        // No room for the emeralds.
        Bot full = customer(scene, "{'match': 'minecraft:arrow', 'price': 64, 'count': 2}");
        full.set(20, new ItemStack(Items.ARROW, 64)).fill(new ItemStack(Items.COBBLESTONE));
        scene.trade("no room", full, TradeReason.INVENTORY_FULL, line(full, 0, 1, use(full, 20, 2)));
    }

    /** The game counts how often it was used and fills it up again. No discount and no demand ever changes the price. */
    private static void stock(Scene scene) {
        good(scene, "{'match': 'minecraft:arrow', 'count': 4, 'price': 3, 'limit': 5}");
        Bot bot = scene.bot();
        bot.set(9, new ItemStack(Items.ARROW, 64)).set(10, new ItemStack(Items.ARROW, 64));
        Villager villager = scene.villager("minecraft:weaponsmith", 1, null);
        bot.player().addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 2000, 4));
        scene.open(bot);
        check(villager.getOffers().getFirst().getSpecialPriceDiff() != 0, "the game knows a discount");
        for (int round = 0; round < 3; round++) {
            scene.trade("all of it", bot, TradeReason.OK, line(bot, 0, 5, use(bot, 9 + round / 2, 20)));
            same(offer(bot).getUses(), 5, "used");
            scene.trade("used up", bot, TradeReason.SOLD_OUT, line(bot, 0, 1, use(bot, 9 + round / 2, 4)));
            check((boolean) Mods.call(villager, "needsToRestock"), "the villager sees that something is missing");
            villager.restock();
            same(offer(bot).getUses(), 0, "after the restock");
            if (round == 0) bot.set(9, new ItemStack(Items.ARROW, 64));
        }
        same(bot.player().getInventory().countItem(Items.EMERALD), 45, "always the same price");
    }

    private static void extra(Scene scene) {
        Bot bot = customer(scene, "{'match': '#minecraft:swords', 'with': {'minecraft:custom_data': {'dd.rsf': '4+'}}, 'price': 6, 'extra': {'item': 'minecraft:book', 'count': 2}}");
        bot.set(20, new ItemStack(Items.BOOK, 5));
        scene.trade("without the books", bot, TradeReason.ITEMS_MISSING, line(bot, 0, 1, use(bot, 10, 1)));
        scene.trade("the books first", bot, TradeReason.INVALID_REQUEST, line(bot, 0, 1, use(bot, 20, 2), use(bot, 10, 1)));
        scene.trade("both", bot, TradeReason.OK, line(bot, 0, 2, use(bot, 10, 1), use(bot, 11, 1), use(bot, 20, 4)));
    }

    // ---------------------------------------------------------------- somebody cheats

    private static void forged(Scene scene) {
        Bot bot = customer(scene, LEVELS + ", {'match': 'minecraft:arrow', 'price': 1}, {'item': 'minecraft:stick', 'price': 1}");
        bot.set(20, new ItemStack(Items.ARROW, 5));
        MerchantOffer offer = offer(bot);
        ItemStack sign = offer.getBaseCostA(), pays = offer.getResult().copy();
        SlotUse low = use(bot, 9, 1), fine = use(bot, 10, 1);
        Object[][] cases = {
            {TradeReason.ITEMS_MOVED, new TradeLine(0, 1, sign, ItemStack.EMPTY, pays, List.of(new SlotUse(9, 1, fine.item())))}, // names an item that fits, another one is there
            {TradeReason.INVALID_REQUEST, new TradeLine(0, 1, sign, ItemStack.EMPTY, pays, List.of(new SlotUse(10, 2, fine.item())))},
            {TradeReason.ITEMS_MISSING, new TradeLine(0, 2, sign, ItemStack.EMPTY, pays, List.of(fine, fine))}, // the same one twice
            {TradeReason.INVALID_REQUEST, new TradeLine(0, 1, sign, ItemStack.EMPTY, pays, List.of(new SlotUse(-1, 1, fine.item())))},
            {TradeReason.INVALID_REQUEST, new TradeLine(0, 1, sign, ItemStack.EMPTY, pays, List.of(new SlotUse(40, 1, fine.item())))},
            {TradeReason.BAD_AMOUNT, new TradeLine(0, 0, sign, ItemStack.EMPTY, pays, List.of())}, {TradeReason.BAD_AMOUNT, new TradeLine(0, -1, sign, ItemStack.EMPTY, pays, List.of(fine))},
            {TradeReason.OFFERS_CHANGED, new TradeLine(0, 1, sign, ItemStack.EMPTY, new ItemStack(Items.EMERALD, 64), List.of(fine))}, // another price
            {TradeReason.OFFERS_CHANGED, new TradeLine(1, 1, sign, ItemStack.EMPTY, pays, List.of(fine))}, // the conditions of another offer
            {TradeReason.OFFERS_CHANGED, new TradeLine(0, 1, new ItemStack(Items.BARRIER), ItemStack.EMPTY, pays, List.of(fine))}, {TradeReason.OFFERS_CHANGED, new TradeLine(2, 1, sign, ItemStack.EMPTY, pays, List.of(fine))},
            {TradeReason.WRONG_ITEM, new TradeLine(0, 1, sign, ItemStack.EMPTY, pays, List.of(low))}, {TradeReason.WRONG_ITEM, new TradeLine(0, 1, sign, ItemStack.EMPTY, pays, List.of(use(bot, 20, 1)))},
            {TradeReason.INVALID_REQUEST, new TradeLine(7, 1, sign, ItemStack.EMPTY, pays, List.of(fine))}, {TradeReason.INVALID_REQUEST, new TradeLine(-1, 1, sign, ItemStack.EMPTY, pays, List.of(fine))}};
        for (int i = 0; i < cases.length; i++) scene.trade("forged " + i, bot, (TradeReason) cases[i][0], (TradeLine) cases[i][1]);
        TradeLine good = line(bot, 0, 1, fine);
        scene.trade("the same offer twice", bot, TradeReason.INVALID_REQUEST, good, line(bot, 0, 1, use(bot, 11, 1)));
        scene.expect("the same item as found item", bot, new TradeRequest(bot.containerId(), bot.revision(), List.of(good), List.of(fine)), TradeReason.FOUND_NOT_BOUGHT);
        TradeRequest request = bot.request(List.of(good));
        scene.expect("first", bot, request, TradeReason.OK);
        scene.expect("sent twice", bot, request, TradeReason.OUTDATED);
        // Barriers with everything on them that stands in the offer: only operators can have them, and even they get nothing.
        bot.set(25, sign.copyWithCount(1));
        scene.trade("the sign itself", bot, TradeReason.WRONG_ITEM, line(bot, 0, 1, use(bot, 25, 1)));
    }

    private static void changedItem(Scene scene) {
        Bot bot = customer(scene, "{'id': 'power', 'match': '#minecraft:swords', 'with': {'minecraft:custom_data': {'dd.rsf': '4-7'}, 'durability': '50+'}, 'price': 10}");
        TradeRequest request = bot.request(List.of(line(bot, 0, 1, use(bot, 10, 1))));
        bot.item(10).setDamageValue(bot.item(10).getMaxDamage() - 1);
        scene.expect("it has worn out since", bot, request, TradeReason.ITEMS_MOVED);
        scene.trade("as it is now", bot, TradeReason.WRONG_ITEM, line(bot, 0, 1, use(bot, 10, 1)));
        request = bot.request(List.of(line(bot, 0, 1, use(bot, 11, 1))));
        ItemStack moved = bot.item(11).copy();
        bot.set(11, bot.item(9).copy()).set(9, moved);
        scene.expect("something else is there after sorting", bot, request, TradeReason.ITEMS_MOVED);
        scene.trade("at its new place", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 9, 1)));
        // Another mod changes the next item in the middle of the trade: what was paid for is gone already.
        TestMod.onTrade = event -> bot.item(13).setDamageValue(3);
        TradeRequest two = bot.request(List.of(line(bot, 0, 2, use(bot, 12, 1), use(bot, 13, 1))));
        scene.expect("another mod listens", bot, two, TradeReason.OK);
        TestMod.onTrade = event -> {};
    }

    // ---------------------------------------------------------------- nobody else can use it

    private static void vanilla(Scene scene) {
        Bot bot = customer(scene, LEVELS + ", {'match': '*', 'with': {'enchantments': 'none'}, 'price': 64}, {'match': 'minecraft:arrow', 'price': 1}");
        bot.set(20, new ItemStack(Items.ARROW, 64)).set(21, new ItemStack(Items.BARRIER, 64)).set(22, new ItemStack(Items.DIAMOND, 64)).set(23, offer(bot).getBaseCostA()).set(24, new ItemStack(Items.PAPER, 64)).set(25, bot.offers().get(1).getBaseCostA().copyWithCount(64));
        for (int offer = 0; offer < 3; offer++) for (int slot : new int[] {9, 10, 11, 20, 21, 22, 23, 24, 25}) {
            int index = offer;
            scene.vanillaStep("pick", () -> bot.selectOffer(index));
            scene.vanillaStep("put in", () -> bot.click(slot >= 27 ? slot : slot - 6, 0, ClickType.PICKUP));
            scene.vanillaStep("first place", () -> bot.click(0, 0, ClickType.PICKUP));
            check(bot.player().containerMenu.getSlot(2).getItem().isEmpty(), "the vanilla window gives something for " + bot.player().containerMenu.getSlot(0).getItem());
            scene.vanillaStep("take", () -> bot.click(2, 0, ClickType.QUICK_MOVE));
            scene.vanillaStep("back", () -> bot.click(0, 0, ClickType.QUICK_MOVE));
        }
        for (MerchantOffer offer : bot.offers()) same(offer.getUses(), 0, "used");
        // Also not if another mod fills up every offer again and again, or lets it look full.
        for (MerchantOffer offer : bot.offers()) for (int slot = 9; slot < 26; slot++) if (!bot.item(slot).is(Items.BARRIER) || bot.item(slot).getComponentsPatch().isEmpty()) check(!offer.getItemCostA().test(bot.item(slot)) && !offer.satisfiedBy(bot.item(slot).copyWithCount(64), ItemStack.EMPTY), "fits " + bot.item(slot));
        check(bot.client.vanilla.stream().allMatch(MerchantOffer::isOutOfStock), "looks open in the vanilla window");
    }

    private static CompoundTag saved(Villager villager) {
        CompoundTag tag = new CompoundTag();
        villager.addAdditionalSaveData(tag);
        return Files.throughBytes(tag);
    }

    /** What the game keeps of an offer without Tradescope: only its own values. */
    private static void forget(CompoundTag saved) {
        for (var offer : saved.getCompound("Offers").getList("Recipes", 10)) for (String key : List.copyOf(((CompoundTag) offer).getAllKeys())) if (key.startsWith("tradescope")) ((CompoundTag) offer).remove(key);
    }

    private static void withoutTradescope(Scene scene) {
        Bot bot = customer(scene, LEVELS);
        scene.trade("before", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 10, 1)));
        scene.step("close", bot::close);
        CompoundTag saved = saved((Villager) scene.merchants.getLast());
        CompoundTag offer = (CompoundTag) saved.getCompound("Offers").getList("Recipes", 10).getFirst();
        same(offer.getCompound("buy").getString("id") + " " + offer.getInt("maxUses") + " " + offer.getInt("uses"), "minecraft:barrier 0 1", "saved offer");
        check(!offer.toString().contains("\"tradescope:"), "an id of Tradescope would stop the game from reading it: " + offer);
        forget(saved);
        scene.removeMerchants();
        Villager loaded = EntityType.VILLAGER.create(scene.level);
        loaded.readAdditionalSaveData(saved);
        same(saved(loaded).getCompound("Offers").getList("Recipes", 10).size(), 1, "offers after a time without Tradescope");
        scene.place(loaded);
        same(OfferMark.of(loaded.getOffers().getFirst()).entry(), "power", "it knows its entry again");
        scene.open(bot);
        same(offer(bot).getUses(), 1, "what was used stays used");
        scene.trade("after a time without Tradescope", bot, TradeReason.OK, line(bot, 0, 2, use(bot, 11, 1), use(bot, 12, 1)));
        scene.trade("used up", bot, TradeReason.SOLD_OUT, line(bot, 0, 1, use(bot, 13, 1)));
    }

    private static void autoTrader(Scene scene) {
        good(scene, "{'match': '*', 'with': {'enchantments': 'none'}, 'price': 5}, {'item': 'minecraft:stick', 'price': 1}");
        var pos = scene.origin.offset(0, 0, 2);
        ItemStack item = new ItemStack(Mods.item("easy_villagers:villager"));
        Villager villager = scene.villager("minecraft:weaponsmith", 1, null);
        same(villager.getOffers().size(), 2, "offers");
        MerchantOffer raw = villager.getOffers().getFirst();
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", item, villager);
        scene.level.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("easy_villagers:auto_trader")).defaultBlockState(), 3);
        var block = scene.level.getBlockEntity(pos);
        Mods.call(block, "setVillager", item);
        Mods.call(block, "setTradeIndex", 0);
        check(Mods.call(block, "getOffer") == null, "nothing for a block without a player");
        // Without Tradescope the block would see the offer itself. It looks at the stock and compares the items with all their data.
        var input = (net.minecraft.world.Container) Mods.call(block, "getInputInventory");
        for (ItemStack stack : new ItemStack[] {new ItemStack(Items.BARRIER, 64), new ItemStack(Items.ARROW, 64), new ItemStack(Items.IRON_SWORD)}) {
            input.setItem(0, stack);
            check(raw.isOutOfStock() && !(boolean) Mods.call(block, "hasEnoughItems", raw.getCostA(), false), "the auto trader takes " + stack);
        }
        input.setItem(0, ItemStack.EMPTY);
        Mods.call(block, "setTradeIndex", 1);
        check(Mods.call(block, "getOffer") != null, "a usual offer works");
        scene.level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        scene.clearGround();
    }

    private static void traderBlock(Scene scene) {
        Bot bot = customer(scene, LEVELS);
        scene.step("close", bot::close);
        Villager villager = (Villager) scene.merchants.getLast();
        var pos = scene.origin.offset(0, 0, 2);
        var block = Mods.traderBlock(scene, pos, villager);
        check(Mods.open(block, bot), "the block did not open");
        bot.tick();
        scene.trade("in a trader block", bot, TradeReason.OK, line(bot, 0, 2, use(bot, 10, 1), use(bot, 11, 1)));
        scene.trade("wrong item", bot, TradeReason.WRONG_ITEM, line(bot, 0, 1, use(bot, 9, 1)));
        scene.step("close", bot::close);
        scene.level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        scene.clearGround();
    }

    // ---------------------------------------------------------------- the file changes

    private static void otherFiles(Scene scene) {
        Bot bot = customer(scene, LEVELS);
        scene.trade("before", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 10, 1)));
        TradeRequest table = bot.request(List.of(line(bot, 0, 1, use(bot, 11, 1))));
        good(scene, LEVELS.replace("4-7", "3-4").replace("'price': 10", "'price': 7").replace("'limit': 3", "'limit': 2"));
        scene.expect("the old table", bot, table, TradeReason.OFFERS_CHANGED);
        scene.trade("fitted before", bot, TradeReason.WRONG_ITEM, line(bot, 0, 1, use(bot, 11, 1)));
        scene.trade("too many for the new limit", bot, TradeReason.NOT_ENOUGH_STOCK, line(bot, 0, 2, use(bot, 9, 1), use(bot, 11, 1)));
        scene.trade("fits now", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 9, 1)));
        same(bot.player().getInventory().countItem(Items.EMERALD), 17, "old and new price");
        // Taken out of the file, or no file at all: what the villager has stays until it rolls again.
        good(scene, LEVELS.replace("3", "9"));
        good(scene, "{'item': 'minecraft:stick', 'price': 1}");
        scene.trade("not in the file any more", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 11, 1)));
        Files.use(scene);
        scene.trade("without any file", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 12, 1)));
        // Without an id other conditions are another entry.
        String nameless = LEVELS.replace("'id': 'power', ", "");
        good(scene, nameless + ", " + nameless.replace("4-7", "8+").replace("10", "20"));
        same(scene.villager("minecraft:weaponsmith", 1, null).getOffers().stream().map(offer -> OfferMark.of(offer).entry()).distinct().count(), 2L, "two entries");
        // An order in the file never matters, and neither does the way it is written.
        String before = OfferMark.of(((Villager) scene.merchants.getLast()).getOffers().getFirst()).entry();
        good(scene, "{'price': 10, 'with': {'minecraft:custom_data': {'dd.rsf': '4-7'}}, 'xp': 4, 'limit': 3, 'match': '#minecraft:swords'}");
        same(OfferMark.of(scene.villager("minecraft:weaponsmith", 1, null).getOffers().getFirst()).entry(), before, "the same entry");
    }

    private static void locked(Scene scene) {
        Bot bot = customer(scene, LEVELS.replace("'limit'", "'requires': '" + Files.ADVANCEMENT + "', 'limit'").replace("'power'", "'locked_power'"));
        Files.unlock(bot, false);
        scene.trade("locked", bot, TradeReason.LOCKED, line(bot, 0, 1, use(bot, 10, 1)));
        file(scene, "{'id': 'locked_power', 'match': 'minecraft:oops', 'price': 1}, {'item': 'minecraft:stick', 'price': 1}");
        scene.trade("a mistake in the file opens nothing", bot, TradeReason.LOCKED, line(bot, 0, 1, use(bot, 10, 1)));
        CompoundTag saved = saved((Villager) scene.merchants.getLast());
        forget(saved);
        Villager loaded = EntityType.VILLAGER.create(scene.level);
        loaded.readAdditionalSaveData(saved);
        check(OfferMark.of(loaded.getOffers().getFirst()).gated(), "the lock is remembered without Tradescope");
        Files.unlock(bot, true);
        good(scene, LEVELS.replace("'limit'", "'requires': '" + Files.ADVANCEMENT + "', 'limit'").replace("'power'", "'locked_power'"));
        scene.trade("open", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 10, 1)));
    }

    private static void merchants(Scene scene) {
        for (String trader : new String[] {"minecraft:wandering_trader", "goblintraders:goblin_trader"}) {
            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse(trader))) continue;
            same(Files.use(scene, "trader", "{'trader': '" + trader + "', 'buys': [{'match': '#minecraft:swords', 'with': {'enchantments': {'min': 2}}, 'price': 9, 'limit': 2}]}").problems(), List.of(), "problems");
            Bot bot = scene.bot();
            bot.set(9, enchanted(scene, Items.IRON_SWORD, 1, Enchantments.SHARPNESS, Enchantments.LOOTING)).set(10, enchanted(scene, Items.IRON_SWORD, 1, Enchantments.SHARPNESS)).set(11, enchanted(scene, Items.STONE_SWORD, 2, Enchantments.SMITE, Enchantments.LOOTING));
            var mob = scene.mob(trader);
            scene.open(bot);
            scene.trade(trader + ", only one", bot, TradeReason.WRONG_ITEM, line(bot, 0, 1, use(bot, 10, 1)));
            scene.trade(trader, bot, TradeReason.OK, line(bot, 0, 1, use(bot, 9, 1)));
            scene.step("close", bot::close);
            CompoundTag saved = new CompoundTag();
            mob.addAdditionalSaveData(saved);
            saved = Files.throughBytes(saved);
            scene.removeMerchants();
            var loaded = (net.minecraft.world.entity.Mob) mob.getType().create(scene.level);
            loaded.readAdditionalSaveData(saved);
            scene.place(loaded);
            scene.open(bot);
            scene.trade(trader + " after loading", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 11, 1)));
            scene.trade(trader + ", used up", bot, TradeReason.SOLD_OUT, line(bot, 0, 1, use(bot, 10, 1)));
            scene.step("close", bot::close);
        }
    }

    // ---------------------------------------------------------------- what the client gets

    private static String shown(WantedItems items) {
        return items.items().stream().map(one -> one.slot() + "" + one.offers() + (one.special() ? "!" : "") + (one.gems() ? "*" : "") + (one.box() ? "#" : "")).toList().toString();
    }

    private static void client(Scene scene) {
        Bot bot = customer(scene, LEVELS + ", {'match': ['minecraft:diamond_sword', 'minecraft:shulker_box', 'minecraft:wooden_hoe'], 'price': 2}");
        same(shown(bot.client.wanted.getLast()), "[10[0], 11[0, 1], 12[0], 13[0]]", "at once");
        var info = bot.client.state.infos().get(0).wanted().orElseThrow();
        same(info.left() + " " + info.conditions().size() + " " + info.icon().pictures().stream().anyMatch(picture -> picture.is(Items.IRON_SWORD)), "3 1 true", "about the offer");
        int count = bot.client.wanted.size();
        for (int i = 0; i < 20; i++) update(bot);
        same(bot.client.wanted.size(), count, "nothing has changed");
        bot.set(20, Deals.box(new ItemStack(Items.DIAMOND))).set(21, new ItemStack(Items.WOODEN_HOE)).set(10, ItemStack.EMPTY); // the hoe is in the tag ask_first of the tests
        update(bot);
        String box = com.drehverschluss.tradescope.value.FoundItems.isSpecial(bot.item(20)) ? "!" : ""; // with RarityCore
        same(shown(bot.client.wanted.getLast()), "[11[0, 1], 12[0], 13[0], 20[1]" + box + "#, 21[1]!]", "after a change");
        same(bot.client.wanted.size(), count + 1, "one message");
        good(scene, "{'item': 'minecraft:stick', 'price': 1}");
        update(bot);
        same(bot.client.wanted.size(), count + 1, "the villager still has them");
        scene.step("close", bot::close);
        // A merchant without such offers never says anything.
        Files.use(scene);
        bot.client.wanted.clear();
        scene.villager("minecraft:weaponsmith", 1, null);
        scene.open(bot);
        for (int i = 0; i < 5; i++) update(bot);
        same(bot.client.wanted.size(), 0, "messages without such offers");
    }

    private static void update(Bot bot) {
        MerchantSession.of(bot.player(), (MerchantMenu) bot.player().containerMenu).showItems(bot.player(), (MerchantMenu) bot.player().containerMenu);
        bot.read();
    }

    private static void speed(Scene scene) {
        List<String> buys = new ArrayList<>();
        for (int i = 0; i < 10; i++) buys.add("{'match': '#tradescope:found/weapons', 'with': {'minecraft:custom_data': {'dd.rsf': '" + i + "+'}, 'enchantments': {'min': 1, 'of': ['sharpness', {'looting': '2+'}, 'mending']}, 'durability': '" + i + "+'}, 'price': 2}");
        good(scene, String.join(", ", buys));
        Bot bot = scene.bot();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = sword(Items.IRON_SWORD, slot % 12);
            stack.enchant(enchantment(scene, Enchantments.SHARPNESS), 1 + slot % 5);
            stack.enchant(enchantment(scene, Enchantments.UNBREAKING), 2);
            bot.set(slot, stack);
        }
        scene.villager("minecraft:weaponsmith", 1, null);
        scene.open(bot);
        MerchantMenu menu = (MerchantMenu) bot.player().containerMenu;
        MerchantSession session = MerchantSession.of(bot.player(), menu);
        int before = bot.client.wanted.size(), rounds = 500;
        double still = time(rounds, i -> session.showItems(bot.player(), menu)), one = time(rounds, i -> {
            bot.item(9).setDamageValue(i % 200);
            session.showItems(bot.player(), menu);
        }), all = time(rounds, i -> {
            for (int slot = 0; slot < 36; slot++) bot.item(slot).setDamageValue(i % 200);
            session.showItems(bot.player(), menu);
        });
        bot.read();
        TestMod.LOG.info("[INFO] 36 full slots, 10 offers with 3 conditions: a tick without a change {} ms, one other item {} ms, all others {} ms; {} messages for {} changes", still, one, all, bot.client.wanted.size() - before, 4 * rounds);
        check(still < 0.5 && one < 1 && all < 10, "too slow");
    }

    private static double time(int rounds, java.util.function.IntConsumer action) {
        for (int i = 0; i < rounds; i++) action.accept(i);
        long start = System.nanoTime();
        for (int i = 0; i < rounds; i++) action.accept(i + 1);
        return Math.round((System.nanoTime() - start) / 1e3 / rounds) / 1e3;
    }

    // ---------------------------------------------------------------- does it pay off?

    private static void priceCheck(Scene scene) {
        Files.use(scene, "smith", "{'trader': 'minecraft:weaponsmith', 'levels': {'1': {'buys': [{'match': '#minecraft:swords', 'price': 60}, {'match': '#minecraft:swords', 'with': {'enchantments': {'min': 1}}, 'price': 50},"
            + "{'match': 'minecraft:bedrock', 'price': 60}, {'match': '#minecraft:swords', 'with': {'enchantments': 'mending'}, 'price': 40}, {'match': '#minecraft:swords', 'with': {'minecraft:repair_cost': 77}, 'price': 30}]}}}",
            "mason", "{'trader': 'minecraft:mason', 'levels': {'1': {'sells': [{'item': 'minecraft:stone_sword', 'components': {'minecraft:repair_cost': 77}, 'price': 12}, {'item': 'minecraft:golden_sword', 'price': 9}]}}}");
        List<PriceCheck.Finding> found = new ArrayList<>();
        PriceCheck.Result result = PriceCheck.run(scene.level.getServer());
        found.addAll(result.usual());
        found.addAll(result.discounted());
        found.removeIf(finding -> !finding.buyer().contains("match"));
        TestMod.LOG.info("[INFO] {}", found);
        same(found.stream().filter(finding -> finding.buyer().contains("77")).map(finding -> finding.item() + " " + finding.costs()).toList().toString(), "[minecraft:stone_sword (with data) " + com.drehverschluss.tradescope.trade.Fraction.of(12) + "]", "sold with data on it");
        same(found.stream().filter(finding -> finding.buyer().endsWith("{\"match\":\"#minecraft:swords\"}")).count(), 1L, "any sword");
        FoundTests.off(); // the file with the report
        check(found.stream().noneMatch(finding -> finding.buyer().contains("bedrock") || finding.buyer().contains("mending")), "nobody can buy that");
    }

    // ---------------------------------------------------------------- with RarityCore and Apotheosis

    private static void rarities(Scene scene) {
        boolean levels = Mods.loaded("raritycore"), affixes = Mods.loaded("apotheosis");
        if (!levels && !affixes) return;
        ItemStack iron = new ItemStack(Items.IRON_SWORD), netherite = new ItemStack(Items.NETHERITE_SWORD);
        if (levels) {
            for (Item item : new Item[] {Items.IRON_SWORD, Items.NETHERITE_SWORD, Items.MACE, Items.STICK, Items.DIAMOND_SWORD}) {
                int level = (int) Mods.call(Mods.type("org.yanbwe.raritycore.api.RarityCoreAPI"), "getRarity", new ItemStack(item));
                String[] names = {"common", "uncommon", "rare", "epic", "legendary", "mythical", "unique"};
                for (int i = 0; i < names.length; i++) fits("{'match': '*', 'with': {'rarity': '" + names[i] + "'}}", new ItemStack(item), i == level - 1);
            }
            fits("{'match': '*', 'with': {'rarity': 'mythic'}}", netherite, true);
        } else fits("{'match': '*', 'with': {'rarity': 'none'}}", netherite, true);
        if (!affixes) return;
        String[] rolled = {"common", "uncommon", "rare", "epic", "mythic"};
        for (String name : rolled) {
            ItemStack stack = with(scene, netherite, "apotheosis:rarity", "'apotheosis:" + name + "'");
            for (String asked : rolled) fits("{'match': '*', 'with': {'rarity': '" + asked + "'}}", stack, asked.equals(name));
            fits("{'match': '*', 'with': {'rarity': 'legendary'}}", stack, name.equals("mythic"));
        }
        String vampiric = "'apotheosis:melee/attribute/vampiric': 0.5", glacial = "'apotheosis:melee/attribute/glacial': 0.2", piercing = "'apotheosis:melee/attribute/piercing': 1.0";
        ItemStack two = with(scene, iron, "apotheosis:affixes", "{" + vampiric + ", " + glacial + "}"), three = with(scene, iron, "apotheosis:affixes", "{" + vampiric + ", " + glacial + ", " + piercing + "}");
        fits("{'affixes': 'none'}", iron, true);
        fits("{'affixes': 'none'}", two, false);
        fits("{'affixes': {'min': 1}}", iron, false);
        fits("{'affixes': {'min': 1}}", two, true);
        fits("{'affixes': {'min': 3}}", two, false);
        fits("{'affixes': {'min': 3}}", three, true);
        fits("{'affixes': {'all': ['vampiric', 'glacial']}}", two, true);
        fits("{'affixes': {'all': ['vampiric', 'piercing']}}", two, false);
        fits("{'affixes': {'min': 2, 'of': ['vampiric', 'glacial', 'apotheosis:melee/attribute/piercing']}}", two, true);
        fits("{'affixes': {'min': 2, 'of': ['vampiric', 'piercing', 'infernal']}}", two, false);
        fits("{'affixes': 'none'}", with(scene, iron, "apotheosis:affixes", "{}"), true);
        fits("{'sockets': '2+'}", with(scene, iron, "apotheosis:sockets", "3"), true);
        fits("{'sockets': '2+'}", with(scene, iron, "apotheosis:sockets", "1"), false);
        ItemStack gems = with(scene, iron, "apotheosis:socketed_gems", "[{'slot': 0, 'item': {'id': 'apotheosis:gem', 'count': 1, 'components': {'apotheosis:gem': 'apotheosis:core/ballast', 'apotheosis:purity': 'normal'}}}]");
        fits("{'gems': 'core/ballast'}", gems, true);
        fits("{'gems': 'ballast'}", gems, true);
        fits("{'gems': 'core/solar'}", gems, false);
        fits("{'gems': 'none'}", gems, false);
        fits("{'gems': 'none'}", iron, true);
        // Selling one: the sign for "are you sure" and the gems, although nobody buys found items here.
        good(scene, "{'match': '#minecraft:swords', 'with': {'rarity': {'any': ['epic', 'legendary']}}, 'price': 10}");
        Bot bot = scene.bot();
        bot.set(9, with(scene, gems, "apotheosis:rarity", "'apotheosis:epic'")).set(10, with(scene, iron, "apotheosis:rarity", "'apotheosis:mythic'")).set(11, with(scene, netherite, "apotheosis:rarity", "'apotheosis:common'"));
        scene.villager("minecraft:weaponsmith", 1, null);
        scene.open(bot);
        same(shown(bot.client.wanted.getLast()), "[9[0]*, 10[0]!]", "what the client gets");
        scene.trade("a netherite sword that is common now", bot, TradeReason.WRONG_ITEM, line(bot, 0, 1, use(bot, 11, 1)));
        scene.trade("epic and mythic", bot, TradeReason.OK, line(bot, 0, 2, use(bot, 9, 1), use(bot, 10, 1)));
    }

    /** Another mod fails for one single item: that one has no rarity, everything else goes on. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void strangeItem(Scene scene) {
        Class type = Mods.type("org.yanbwe.raritycore.event.RarityQueryEvent");
        java.util.function.Consumer listener = event -> { if (((ItemStack) Mods.call(event, "getItemStack")).is(Items.STICK)) throw new IllegalStateException("a strange item"); };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false, type, listener);
        try {
            ItemStack strange = data(Items.STICK, "{strange: 1}");
            boolean fails = false;
            try {
                com.drehverschluss.tradescope.value.Rarity.shown(strange);
                Mods.call(Mods.type("org.yanbwe.raritycore.api.RarityCoreAPI"), "getRarity", data(Items.STICK, "{strange: 2}"));
            } catch (RuntimeException e) {
                fails = true;
            }
            check(fails, "the test needs a RarityCore that fails");
            fits("{'rarity': 'none'}", data(Items.STICK, "{strange: 3}"), true);
            fits("{'rarity': 'legendary'}", data(Items.NETHERITE_SWORD, "{strange: 4}"), true);
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    /** The same numbers as in the tooltip of the game. */
    private static void values(Scene scene) {
        fits("{'values': {'generic.attack_damage': '7'}}", new ItemStack(Items.DIAMOND_SWORD), true);
        fits("{'values': {'generic.attack_damage': '7+'}}", new ItemStack(Items.IRON_SWORD), false);
        fits("{'values': {'minecraft:generic.attack_damage': '6+'}}", new ItemStack(Items.IRON_SWORD), true);
        fits("{'values': {'generic.attack_speed': '1.6'}}", new ItemStack(Items.IRON_SWORD), true);
        fits("{'values': {'generic.armor': '6+'}}", new ItemStack(Items.IRON_CHESTPLATE), true);
        fits("{'values': {'generic.armor': '6+'}}", new ItemStack(Items.IRON_LEGGINGS), false);
        fits("{'values': {'generic.armor': '8+', 'generic.armor_toughness': '2+'}}", new ItemStack(Items.DIAMOND_CHESTPLATE), true);
        fits("{'values': {'generic.armor': '8+', 'generic.knockback_resistance': '1'}}", new ItemStack(Items.NETHERITE_CHESTPLATE), true);
        fits("{'values': {'generic.armor': 'none'}}", new ItemStack(Items.BREAD), true);
        ItemStack fast = with(scene, new ItemStack(Items.GOLDEN_BOOTS), "minecraft:attribute_modifiers", "{'modifiers': [{'type': 'minecraft:generic.movement_speed', 'id': 'test:a', 'amount': 0.15, 'operation': 'add_multiplied_base', 'slot': 'feet'}, {'type': 'minecraft:generic.max_health', 'id': 'test:b', 'amount': 4, 'operation': 'add_value', 'slot': 'feet'}]}");
        fits("{'values': {'generic.movement_speed%': '15+', 'generic.max_health': '4'}}", fast, true);
        fits("{'values': {'generic.movement_speed': '0+'}}", fast, false); // in percent it is something else
        java.util.function.Consumer<net.neoforged.neoforge.event.ItemAttributeModifierEvent> more = event -> { if (event.getItemStack().is(Items.WOODEN_SHOVEL)) event.addModifier(net.minecraft.world.entity.ai.attributes.Attributes.LUCK, new net.minecraft.world.entity.ai.attributes.AttributeModifier(ResourceLocation.parse("test:luck"), 3, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE), net.minecraft.world.entity.EquipmentSlotGroup.ANY); };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false, net.neoforged.neoforge.event.ItemAttributeModifierEvent.class, more);
        try {
            fits("{'values': {'generic.luck': '3+'}}", new ItemStack(Items.WOODEN_SHOVEL), true); // what another mod adds
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(more);
        }
        same(wanted("{'match': '*', 'with': {'values': {'generic.armor': '6+'}}}").conditions().getFirst().value().getString(), "Armor 6 or more", "text");
    }

    private static com.drehverschluss.tradescope.trade.WantedIcon icon(Scene scene, String entry) {
        good(scene, entry);
        Bot bot = scene.bot();
        scene.villager("minecraft:weaponsmith", 1, null);
        scene.open(bot);
        var icon = bot.client.state.infos().get(0).wanted().orElseThrow().icon();
        scene.step("close", bot::close);
        scene.removeMerchants();
        return icon;
    }

    private static void icon(Scene scene) {
        String swords = "{'match': '#minecraft:swords', 'price': 1", end = "}";
        var usual = icon(scene, swords + end);
        same(usual.style() + " " + (usual.pictures().size() > 5), "CYCLING true", "many items");
        same(icon(scene, "{'match': 'minecraft:bow', 'price': 1}").style() + "", "FIXED", "a single item");
        var veiled = icon(scene, swords + ", 'icon': {'item': 'minecraft:diamond_sword', 'style': 'veiled'}" + end);
        same(veiled.style() + " " + veiled.pictures(), "VEILED [1 minecraft:diamond_sword]", "veiled");
        same(icon(scene, swords + ", 'icon': {'style': 'fixed'}" + end).pictures().size(), 1, "fixed without an item");
        same(icon(scene, swords + ", 'icon': {'item': 'minecraft:stick'}" + end).style() + "", "CYCLING", "without a style the usual one");
        for (String wrong : new String[] {"'veiled'", "{'style': 'pink'}", "{'item': 'minecraft:oops'}", "{'colour': 1}"}) same(file(scene, swords + ", 'icon': " + wrong + end).problems().size(), 2, "problems with " + wrong); // and nothing is left of the file
        same(file(scene, "{'item': 'minecraft:bow', 'price': 1, 'icon': {'style': 'veiled'}}").problems().size(), 1, "an icon for a usual item");
    }

    /** Packs have files for mods that are not there, the game leaves them out by their conditions. */
    private static void loaded(Scene scene) {
        var known = PropertyFiles.current().find("test_tags").entries();
        same(known.keySet().toString(), "[one, same, there, three, two]", "entries");
        same(known.get("same").size(), 2, "both that end like that");
        same(file(scene, "{'match': '*', 'with': {'test_tags': 'gone'}, 'price': 1}").problems().size(), 2, "an entry nobody can have");
        if (!Mods.loaded("apotheosis")) return;
        var affixes = PropertyFiles.current().find("affixes");
        TestMod.LOG.info("[INFO] affixes {} with {} names, gems {}", affixes.known().size(), affixes.entries().size(), PropertyFiles.current().find("gems").known().size());
    }

    private static java.nio.file.Path listFile(String name) {
        return Files.folder().resolve("lists").resolve(name + ".json");
    }

    private static String read(String name) {
        try {
            return java.nio.file.Files.readString(listFile(name));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void write(String name, String text) {
        try {
            java.nio.file.Files.createDirectories(listFile(name).getParent());
            java.nio.file.Files.writeString(listFile(name), text.replace('\'', '"'));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void lists(Scene scene) {
        var server = scene.level.getServer();
        Files.deleteLists();
        try {
            check(PropertyFiles.current().hidden().isEmpty() && !java.nio.file.Files.exists(listFile("test_tags")), "no file and nothing hidden");
            Bot bot = scene.bot();
            bot.run("tradescope lists scan");
            check(!java.nio.file.Files.exists(listFile("test_tags")), "without permission");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tradescope lists scan");
            same(read("test_tags"), "{\n  \"one\": true,\n  \"same\": true,\n  \"there\": true,\n  \"three\": true,\n  \"two\": true\n}\n", "everything there is, sorted");
            check(read("enchantments").contains("\"minecraft:mending\": true"), "the whole name for what the game has a registry for");
            check(!java.nio.file.Files.exists(listFile("durability")) && !java.nio.file.Files.exists(listFile("test_level")), "nothing to choose from");
            // Own settings stay, also of what is not there right now. New entries are added.
            write("test_tags", "{'one': false, 'not_there_any_more': false, 'two': true}");
            var scan = com.drehverschluss.tradescope.wanted.ListFiles.scan(PropertyFiles.current()).stream().filter(one -> one.property().key().equals("test_tags")).findFirst().orElseThrow();
            same(scan.added() + " " + scan.there() + " " + scan.hidden() + " " + scan.gone(), "3 5 1 1", "new, there, hidden, gone");
            check(read("test_tags").contains("\"one\": false") && read("test_tags").contains("\"not_there_any_more\": false") && read("test_tags").contains("\"same\": true"), read("test_tags"));
            PropertyFiles.apply(server);
            same(PropertyFiles.current().hidden(), java.util.Map.of("test_tags", java.util.Set.of("one", "not_there_any_more")), "hidden");
            fits("{'test_tags': 'one'}", data(Items.STICK, "{'some.mod': {tags: ['test:one']}}"), true); // only nobody can choose it any more
            // A broken file hides nothing and is never touched.
            for (String broken : new String[] {"{'one': false", "{'one': 'no'}", "[]"}) {
                write("test_tags", broken);
                check(PropertyFiles.apply(server).stream().anyMatch(problem -> problem.contains("config/tradescope/lists/test_tags.json")), "no message about " + broken);
                same(PropertyFiles.current().hidden(), java.util.Map.of(), "hidden with " + broken);
                check(com.drehverschluss.tradescope.wanted.ListFiles.scan(PropertyFiles.current()).stream().anyMatch(one -> one.problem() != null), "the scan says nothing");
                same(read("test_tags"), broken.replace('\'', '"'), "untouched");
            }
        } finally {
            Files.deleteLists();
            PropertyFiles.apply(server);
        }
    }

    /** What a client on another computer gets is the same as what the server has. */
    private static void toClient(Scene scene) {
        var set = PropertyFiles.current();
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), scene.level.registryAccess(), net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
        var list = com.drehverschluss.tradescope.network.PropertyList.of(set);
        com.drehverschluss.tradescope.network.PropertyList.STREAM_CODEC.encode(buffer, list);
        int size = buffer.readableBytes();
        same(com.drehverschluss.tradescope.network.PropertyList.STREAM_CODEC.decode(buffer), list, "over the wire");
        TestMod.LOG.info("[INFO] {} properties are {} bytes", list.properties().size(), size);
    }

    private static final String FILTER = "ftbfiltersystem:item_tag(minecraft:swords)";

    private static void filterMissing(Scene scene) {
        if (Mods.loaded("ftbfiltersystem")) return;
        good(scene, "{'match': '*', 'with': {'ftb_filter': '" + FILTER + "'}, 'price': 1}, {'match': 'minecraft:bow', 'price': 2}");
        same(scene.villager("minecraft:weaponsmith", 1, null).getOffers().size(), 1, "the rest counts");
    }

    private static void filter(Scene scene) {
        ItemStack sword = sword(Items.IRON_SWORD, 5), low = sword(Items.IRON_SWORD, 2), stick = new ItemStack(Items.STICK);
        String only = "{'match': '*', 'with': {'ftb_filter': '%s'}}";
        Object[][] cases = {{FILTER, true, false}, {"ftbfiltersystem:not(" + FILTER + ")", false, true}, {"ftbfiltersystem:mod(minecraft)", true, true}, {"ftbfiltersystem:mod(somewhere_else)", false, false}, {"ftbfiltersystem:item(minecraft:stick)", false, true},
            {"ftbfiltersystem:or(" + FILTER + "ftbfiltersystem:item(minecraft:stick))", true, true}, {FILTER + "ftbfiltersystem:item(minecraft:iron_sword)", true, false}};
        for (Object[] c : cases) {
            fits(String.format(only, c[0]), sword, (boolean) c[1]);
            fits(String.format(only, c[0]), stick, (boolean) c[2]);
        }
        fits("{'match': '*', 'with': {'ftb_filter': '" + FILTER + "', 'minecraft:custom_data': {'dd.rsf': '4-7'}}}", sword, true);
        fits("{'match': '*', 'with': {'ftb_filter': '" + FILTER + "', 'minecraft:custom_data': {'dd.rsf': '4-7'}}}", low, false);
        for (String wrong : new String[] {"", "ftbfiltersystem:not()", "ftbfiltersystem:or()", "ftbfiltersystem:nothing_like_that(1)", "not a filter", "ftbfiltersystem:item("}) {
            List<String> problems = file(scene, "{'match': '*', 'with': {'ftb_filter': '" + wrong + "'}, 'price': 1}, {'match': 'minecraft:bow', 'price': 2}").problems();
            check(problems.size() == 1 && problems.getFirst().contains("levels.1.buys[1]") && problems.getFirst().contains("the filter"), "\"" + wrong + "\" says " + problems);
        }
        ItemStack item = new ItemStack(Mods.item("ftbfiltersystem:smart_filter"));
        check(com.drehverschluss.tradescope.wanted.FtbFilter.isFilter(item) && !com.drehverschluss.tradescope.wanted.FtbFilter.isFilter(stick), "is it a filter");
        same(com.drehverschluss.tradescope.wanted.FtbFilter.textOf(item), "", "a new one is empty");
        var line = wanted("{'match': '*', 'with': {'ftb_filter': {'filter': '" + FILTER + "', 'name': 'Melee'}}}").conditions().getFirst();
        same(line.value().getString() + " " + line.more().size(), "Melee 2", "name and content " + line.more().stream().map(Component::getString).toList());
        Bot bot = customer(scene, "{'match': '*', 'with': {'ftb_filter': '" + FILTER + "', 'minecraft:custom_data': {'dd.rsf': '4-7'}}, 'price': 5}");
        same(shown(bot.client.wanted.getLast()), "[10[0], 11[0], 12[0], 13[0]]", "what fits");
        same(bot.client.state.infos().get(0).wanted().orElseThrow().icon().style() + "", "VEILED", "nobody knows from the outside what fits");
        scene.trade("too low", bot, TradeReason.WRONG_ITEM, line(bot, 0, 1, use(bot, 9, 1)));
        scene.trade("fits", bot, TradeReason.OK, line(bot, 0, 1, use(bot, 10, 1)));
    }

    // ---------------------------------------------------------------- for the report

    /** Which real items fit six usual conditions of the game without any other mod. */
    private static void table(Scene scene) {
        ItemStack mending = new ItemStack(Items.ENCHANTED_BOOK), both = new ItemStack(Items.ENCHANTED_BOOK), sharp = new ItemStack(Items.ENCHANTED_BOOK), power4 = new ItemStack(Items.BOW), power5 = new ItemStack(Items.BOW), power3 = new ItemStack(Items.BOW), noFlame = new ItemStack(Items.BOW);
        mending.enchant(enchantment(scene, Enchantments.MENDING), 1);
        both.enchant(enchantment(scene, Enchantments.MENDING), 1);
        both.enchant(enchantment(scene, Enchantments.UNBREAKING), 3);
        sharp.enchant(enchantment(scene, Enchantments.SHARPNESS), 5);
        Object[][] bows = {{power3, 3}, {power4, 4}, {power5, 5}, {noFlame, 5}};
        for (Object[] bow : bows) ((ItemStack) bow[0]).enchant(enchantment(scene, Enchantments.POWER), (int) bow[1]);
        for (ItemStack bow : List.of(power3, power4, power5)) bow.enchant(enchantment(scene, Enchantments.FLAME), 1);
        ItemStack cracked = new ItemStack(Items.DIAMOND_CHESTPLATE), noble = enchanted(scene, Items.DIAMOND_LEGGINGS, 4, Enchantments.PROTECTION);
        cracked.setDamageValue(1);
        ItemStack three = enchanted(scene, Items.GOLDEN_SWORD, 1, Enchantments.SHARPNESS, Enchantments.LOOTING, Enchantments.UNBREAKING), four = enchanted(scene, Items.IRON_SWORD, 3, Enchantments.SHARPNESS, Enchantments.LOOTING, Enchantments.UNBREAKING, Enchantments.MENDING), two = enchanted(scene, Items.DIAMOND_SWORD, 5, Enchantments.SHARPNESS, Enchantments.LOOTING), axe = enchanted(scene, Items.IRON_AXE, 1, Enchantments.SHARPNESS, Enchantments.LOOTING, Enchantments.UNBREAKING);
        Object[][] rows = {
            {"Buch mit Reparatur", "{'match': 'minecraft:enchanted_book', 'with': {'enchantments': 'mending'}}", List.of(mending, both), List.of(sharp, new ItemStack(Items.BOOK), enchanted(scene, Items.IRON_SWORD, 1, Enchantments.MENDING))},
            {"Bogen mit Stärke ab 4 und Flamme", "{'match': 'minecraft:bow', 'with': {'enchantments': {'all': [{'power': '4+'}, 'flame']}}}", List.of(power4, power5), List.of(power3, noFlame, new ItemStack(Items.BOW))},
            {"Trank der Heilung", "{'match': 'minecraft:potion', 'with': {'potion': 'healing'}}", List.of(PotionContents.createItemStack(Items.POTION, Potions.HEALING)), List.of(PotionContents.createItemStack(Items.POTION, Potions.STRONG_HEALING), PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HEALING), new ItemStack(Items.POTION))},
            {"Heile Diamantrüstung", "{'match': ['minecraft:diamond_helmet', 'minecraft:diamond_chestplate', 'minecraft:diamond_leggings', 'minecraft:diamond_boots'], 'with': {'durability': 100}}", List.of(new ItemStack(Items.DIAMOND_CHESTPLATE), noble), List.of(cracked, new ItemStack(Items.IRON_CHESTPLATE))},
            {"Alle Schwerter mit mindestens 3 Verzauberungen", "{'match': '#minecraft:swords', 'with': {'enchantments': {'min': 3}}}", List.of(three, four), List.of(two, axe, new ItemStack(Items.NETHERITE_SWORD))},
            {"Alte Werkzeuge ohne Verzauberung, auch zerbrochen", "{'match': '#minecraft:pickaxes', 'with': {'durability': '0-25', 'enchantments': 'none'}}", List.of(worn(Items.IRON_PICKAXE, 40), worn(Items.DIAMOND_PICKAXE, 0)), List.of(new ItemStack(Items.IRON_PICKAXE), worn(Items.IRON_PICKAXE, 200), worn(Items.IRON_SHOVEL, 5))}};
        for (Object[] row : rows) {
            same(file(scene, ((String) row[1]).replaceAll("}$", ", 'price': 5}")).problems(), List.of(), "problems with " + row[0]);
            Wanted wanted = wanted((String) row[1]);
            List<String> fitting = new ArrayList<>(), others = new ArrayList<>();
            for (Object stack : (List<?>) row[2]) { check(wanted.isBought((ItemStack) stack), row[0] + " does not take " + text(stack)); fitting.add(text(stack)); }
            for (Object stack : (List<?>) row[3]) { check(!wanted.isBought((ItemStack) stack), row[0] + " takes " + text(stack)); others.add(text(stack)); }
            TestMod.LOG.info("[INFO] {} | fits {} | does not fit {} | {} {}", row[0], fitting, others, wanted.group().getString(), wanted.conditions().stream().map(line -> line.value().getString()).toList());
        }
    }

    static String text(Object item) {
        ItemStack stack = (ItemStack) item;
        List<String> parts = new ArrayList<>();
        for (var type : List.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS)) stack.getOrDefault(type, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY).entrySet().forEach(one -> parts.add(one.getKey().getRegisteredName().replace("minecraft:", "") + " " + one.getIntValue()));
        if (stack.has(DataComponents.POTION_CONTENTS) && stack.get(DataComponents.POTION_CONTENTS).potion().isPresent()) parts.add(stack.get(DataComponents.POTION_CONTENTS).potion().get().getRegisteredName());
        if (stack.isDamageableItem()) parts.add(100 * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage() + " %");
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath() + (parts.isEmpty() ? "" : " " + parts);
    }
}
