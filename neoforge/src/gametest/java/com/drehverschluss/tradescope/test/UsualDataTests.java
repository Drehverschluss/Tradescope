package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.inventory.InventoryDraft;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.ExactOffer;
import com.drehverschluss.tradescope.trade.ItemPicker;
import com.drehverschluss.tradescope.trade.OfferTerms;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;

/** F5 and R16: data that other mods write into every item does not make it special, everything else still does. */
final class UsualDataTests {
    /** What a pack with Dungeon Difficulty would write into its config: level 1 is what every item has. */
    static final List<String> LEVEL_ONE = List.of("dd.rsf=1", "dungeon_difficulty_addition.formula_revision");

    private UsualDataTests() {}

    static void register() {
        TestList.add("f5_level_one_is_nothing_special", scene -> with(LEVEL_ONE, () -> levels(scene)));
        TestList.add("f5_only_what_is_in_the_list", UsualDataTests::list);
        TestList.addWith("quark", "f5_compass_with_data_of_quark", UsualDataTests::compass);
        TestList.addWith("apotheosis", "f5_apotheosis_is_always_special", scene -> with(LEVEL_ONE, () -> apotheosis(scene)));
        stall("r16_wanted_and_paid_with_usual_data", UsualDataTests::wanted);
        stall("r16_a_stall_hands_out_what_lies_there", UsualDataTests::realItems);
        stall("r16_the_list_changes_meanwhile", UsualDataTests::listChanges);
        stall("r18_two_parts_of_a_price_become_one", UsualDataTests::twoBecomeOne);
        stall("r17_two_rings_of_a_kind_are_two_goods", market -> rings(market, ring(5, 0.7878, 11), ring(5, -0.3127, 9), ring(1, 0.7878, 0), ring(1, -0.3127, 0)));
        if (Mods.loaded("apotheosis")) stall("r17_goods_with_affixes", market -> rings(market, affixes(market, "sockets=1,apotheosis:rarity=\"apotheosis:mythic\"", 5), affixes(market, "sockets=1,apotheosis:rarity=\"apotheosis:epic\"", 5),
            affixes(market, "affixes={\"apotheosis:sword/attribute/violent\":0.5f}", 5), affixes(market, "affixes={\"apotheosis:sword/attribute/violent\":0.6f}", 5)));
        else TestMod.LOG.warn("[SKIPPED] r17_goods_with_affixes: apotheosis is not there");
        stall("r19_closed_before_the_answer", UsualDataTests::closedEarly);
        if (Mods.loaded("quark")) stall("r16_a_carried_compass_for_a_pattern_from_a_list", UsualDataTests::wantedCompass);
        else TestMod.LOG.warn("[SKIPPED] r16_a_carried_compass_for_a_pattern_from_a_list: quark is not there");
    }

    private static void stall(String name, Consumer<Market> test) {
        TestList.add(name, scene -> with(LEVEL_ONE, () -> {
            Market market = new Market(scene, 3);
            try {
                test.accept(market);
                market.rules("at the end");
            } finally {
                market.end();
            }
        }));
    }

    static void with(List<String> list, Runnable test) {
        ServerConfig.USUAL_CUSTOM_DATA.set(list);
        try {
            test.run();
        } finally {
            ServerConfig.USUAL_CUSTOM_DATA.set(List.of());
        }
    }

    /** As Dungeon Difficulty writes it. */
    static ItemStack level(ItemStack stack, int level) {
        CompoundTag data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        data.putInt("dd.rsf", level);
        data.putInt("dungeon_difficulty_addition.formula_revision", 1);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }

    private static ItemStack level(Item item, int level) {
        return level(new ItemStack(item), level);
    }

    /** Would the window take it by itself for a merchant who buys this item? */
    private static TradeReason byItself(ItemStack stack) {
        MerchantOffer offer = Deals.offer(stack.getItem(), 1, new ItemStack(Items.EMERALD, 5));
        InventoryDraft inventory = new InventoryDraft(java.util.stream.IntStream.range(0, 36).mapToObj(i -> i == 12 ? stack.copy() : ItemStack.EMPTY).toList(), 9);
        return ItemPicker.pick(Currency.current(), OfferTerms.of(Currency.current(), offer), 1, inventory, null).reason();
    }

    private static void special(ItemStack stack, String why) {
        same(byItself(stack), TradeReason.SPECIAL_ITEM, why);
    }

    private static void usual(ItemStack stack, String why) {
        same(byItself(stack), TradeReason.OK, why);
    }

    private static Map<String, ItemStack> withSomethingElse(Scene scene) {
        Map<String, ItemStack> all = new LinkedHashMap<>();
        for (int level : new int[] {0, 2, 5, 6, 11}) all.put("level " + level, level(Items.DIAMOND_SWORD, level));
        ItemStack named = level(Items.DIAMOND_SWORD, 1), enchanted = level(Items.DIAMOND_SWORD, 1), lore = level(Items.DIAMOND_SWORD, 1), changed = level(Items.DIAMOND_CHESTPLATE, 1), without = level(Items.DIAMOND_SWORD, 1);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Biter"));
        enchanted.enchant(scene.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS), 1);
        lore.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("A gift"))));
        changed.set(DataComponents.ATTRIBUTE_MODIFIERS, armor(9));
        without.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        all.put("a name", named);
        all.put("an enchantment", enchanted);
        all.put("a text", lore);
        all.put("other attributes", changed);
        all.put("no attributes any more", without);
        ItemStack box = level(Items.SHULKER_BOX, 1);
        box.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND))));
        all.put("a content", box);
        for (String key : new String[] {"dungeon_difficulty_addition.manual_level", "dungeon_difficulty_addition.fixed_level", "dungeon_difficulty_addition.anvil_level", "dungeon_difficulty_addition.curios_roll", "owner"}) {
            ItemStack stack = level(Items.DIAMOND_SWORD, 1);
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(key, 1));
            all.put(key, stack);
        }
        return all;
    }

    private static ItemAttributeModifiers armor(int points) {
        return ItemAttributeModifiers.builder().add(Attributes.ARMOR, new AttributeModifier(net.minecraft.resources.ResourceLocation.withDefaultNamespace("armor.chestplate"), points, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.CHEST).build();
    }

    // ---------------------------------------------------------------- F5

    private static void levels(Scene scene) {
        usual(new ItemStack(Items.DIAMOND_SWORD), "a new sword");
        usual(level(Items.DIAMOND_SWORD, 1), "level 1");
        ItemStack worn = level(Items.DIAMOND_SWORD, 1), armor = level(Items.DIAMOND_CHESTPLATE, 1);
        worn.setDamageValue(77);
        usual(worn, "level 1 and worn");
        armor.set(DataComponents.ATTRIBUTE_MODIFIERS, Items.DIAMOND_CHESTPLATE.getDefaultAttributeModifiers());
        check(armor.getComponentsPatch().size() == 2, "the values of armor are not in the data: " + armor.getComponentsPatch());
        usual(armor, "level 1 armor with its own values written down");
        withSomethingElse(scene).forEach((why, stack) -> special(stack, why));

        // Really sold, and the special one beside it stays.
        Bot bot = scene.bot();
        scene.villager("minecraft:farmer", 1, Deals.of(Deals.offer(Items.DIAMOND_SWORD, 1, new ItemStack(Items.EMERALD, 5))));
        bot.set(20, level(Items.DIAMOND_SWORD, 6)).set(21, level(Items.DIAMOND_SWORD, 1));
        scene.open(bot);
        var pick = ItemPicker.pick(Currency.current(), OfferTerms.of(Currency.current(), bot.offers().getFirst()), 1, new InventoryDraft(bot.player().getInventory().items, 9), null);
        same(pick.uses().stream().map(use -> use.slot()).toList(), List.of(21), "the slots");
        scene.trade("sell level 1", bot, TradeReason.OK, Deals.line(bot, 0, 1, Deals.use(bot, 21, 1)));
        same(bot.item(20).get(DataComponents.CUSTOM_DATA).copyTag().getInt("dd.rsf"), 6, "level 6 is still there");
    }

    private static void list(Scene scene) {
        special(level(Items.DIAMOND_SWORD, 1), "nothing in the list");
        with(List.of("dd.rsf=1"), () -> special(level(Items.DIAMOND_SWORD, 1), "the other key is not in the list"));
        ItemStack text = new ItemStack(Items.STICK), number = new ItemStack(Items.STICK), nothing = new ItemStack(Items.STICK);
        CustomData.update(DataComponents.CUSTOM_DATA, text, tag -> tag.putString("a.b", "x=y"));
        CustomData.update(DataComponents.CUSTOM_DATA, number, tag -> tag.putDouble("a.b", 1));
        nothing.set(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        special(text, "a text without the list");
        usual(nothing, "nothing in the data");
        with(List.of("a.b = x=y"), () -> { usual(text, "a text"); special(number, "a number instead of a text"); });
        with(List.of("a.b=1"), () -> { usual(number, "a number of another type"); special(text, "a text instead of a number"); });
        with(List.of("a.b"), () -> { usual(number, "any value"); usual(text, "any value"); });
        with(List.of("a.*", "a"), () -> special(number, "there are no wildcards"));
    }

    /** Whatever Quark writes into a compass somebody carries. */
    private static ItemStack carried(Bot bot, Item item) {
        bot.set(13, new ItemStack(item));
        for (int i = 0; i < 3; i++) bot.player().doTick(); // the whole tick of the game, Quark waits for it
        check(!bot.item(13).getComponentsPatch().isEmpty(), "Quark has written nothing into " + bot.item(13));
        return bot.item(13).copy();
    }

    private static void compass(Scene scene) {
        Bot bot = scene.bot();
        for (Item item : new Item[] {Items.COMPASS, Items.CLOCK}) usual(carried(bot, item), "" + item);
        ItemStack named = carried(bot, Items.COMPASS), lodestone = carried(bot, Items.COMPASS);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Home"));
        lodestone.set(DataComponents.LODESTONE_TRACKER, new net.minecraft.world.item.component.LodestoneTracker(java.util.Optional.empty(), true));
        special(named, "a compass with a name");
        special(lodestone, "a compass for a lodestone");
    }

    private static void apotheosis(Scene scene) {
        Bot bot = scene.bot();
        for (String data : new String[] {"apotheosis:sockets=1", "apotheosis:rarity=\"apotheosis:mythic\"", "apotheosis:sockets=2,apotheosis:rarity=\"apotheosis:common\"",
            "apotheosis:affixes={\"apotheosis:sword/attribute/violent\":0.5f}"}) {
            bot.player().getServer().getCommands().performPrefixedCommand(bot.player().createCommandSourceStack().withPermission(4), "item replace entity @s inventory.5 with diamond_sword[" + data + "]");
            check(!bot.item(14).getComponentsPatch().isEmpty(), "no sword with " + data);
            special(level(bot.item(14).copy(), 1), data);
        }
    }

    // ---------------------------------------------------------------- R16

    private static Bot customer(Market market) {
        Bot bot = market.scene.bot();
        bot.openStall(market.stall());
        return bot;
    }

    private static boolean has(List<ItemStack> stacks, ItemStack like, int count) {
        return stacks.stream().filter(stack -> ItemStack.isSameItemSameComponents(stack, like)).mapToInt(ItemStack::getCount).sum() == count;
    }

    private static void wanted(Market market) {
        // The pattern comes from a list of items or from the inventory: with the data and without it.
        for (ItemStack pattern : new ItemStack[] {new ItemStack(Items.DIAMOND_SWORD), level(Items.DIAMOND_SWORD, 1)}) {
            market.owner.player().getInventory().clearContent();
            Row row = market.buy(pattern, List.of(new ItemStack(Items.EMERALD, 2)), new ItemStack(Items.EMERALD, 64));
            Row sells = market.sell(new ItemStack(Items.BREAD, 20), 1, pattern.copy());
            Bot bot = customer(market);
            withSomethingElse(market.scene).forEach((why, stack) -> {
                bot.set(9, stack.copy());
                if (stack.has(DataComponents.CONTAINER)) return; // no full box goes to another player, see BoxTests
                same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.WRONG_ITEM, "selling " + why);
                same(market.trade(bot, line(sells, 1, 9, 1)), TradeReason.WRONG_ITEM, "paying with " + why);
            });
            for (ItemStack given : new ItemStack[] {new ItemStack(Items.DIAMOND_SWORD), level(Items.DIAMOND_SWORD, 1)}) {
                done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
                var picked = ItemPicker.pick(Currency.STALL, OfferTerms.of(Currency.STALL, ExactOffer.wants(1, pattern, List.of(new ItemStack(Items.EMERALD)), 5)), 1, new InventoryDraft(List.of(given.copy()), 0), new ItemPicker.Clicked(0, given));
                same(picked.reason(), TradeReason.OK, "the window takes it");
                bot.set(9, given.copy()).set(10, given.copy());
                same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.OK, "selling " + given);
                check(has(market.shop().earnings(), given, 1), "not the real sword in the earnings: " + market.shop().earnings());
                same(market.trade(bot, line(sells, 1, 10, 1)), TradeReason.OK, "paying with " + given);
                check(has(market.shop().earnings(), given, 2), "not both real swords in the earnings: " + market.shop().earnings());
            }
            bot.disconnect();
            for (Row one : List.copyOf(market.shop().rows())) {
                market.owner.player().getInventory().clearContent();
                done(market.owner.stall(Action.TAKE_OUT, one.id(), -1, 0), "taking out");
                done(market.owner.stall(Action.REMOVE, one.id(), -1, 0), "removing");
            }
        }
        // Money stays money: an emerald with data is none.
        Row bread = market.sell(new ItemStack(Items.BREAD, 20), 1, new ItemStack(Items.EMERALD));
        Bot bot = customer(market);
        bot.set(9, level(new ItemStack(Items.EMERALD, 5), 1));
        same(market.trade(bot, line(bread, 1)), TradeReason.NOT_ENOUGH_MONEY, "emeralds with data");
        check(ExactOffer.fits(new ItemStack(Items.EMERALD), new ItemStack(Items.EMERALD)) && !ExactOffer.fits(bot.item(9), new ItemStack(Items.EMERALD)) && !ExactOffer.fits(new ItemStack(Items.EMERALD), bot.item(9)), "emeralds");
    }

    /** Payment and goods in two parts, one with data and one without: nobody gets a copy of a pattern. */
    private static void realItems(Market market) {
        ItemStack plain = new ItemStack(Items.GOLD_INGOT, 5), marked = level(new ItemStack(Items.GOLD_INGOT, 6), 1), other = level(new ItemStack(Items.GOLD_INGOT, 3), 2);
        Row wheat = market.buy(new ItemStack(Items.WHEAT, 2), List.of(new ItemStack(Items.GOLD_INGOT, 3)), plain.copy(), marked.copy(), other.copy());
        same(wheat.count(), 11, "gold paid in");
        same(wheat.uses(), 3, "how often");
        check(has(wheat.held(), plain, 5) && has(wheat.held(), marked, 6), "not the real gold: " + wheat.held());
        Bot bot = customer(market);
        bot.set(9, new ItemStack(Items.WHEAT, 64));
        same(market.trade(bot, line(wheat, 2, 9, 4)), TradeReason.OK, "gold for wheat");
        check(has(bot.player().getInventory().items, plain, 5) && has(bot.player().getInventory().items, marked, 1), "not the gold that lay there: " + bot.player().getInventory().items);
        same(market.shop().row(wheat.id()).held().stream().map(ItemStack::getCount).toList(), List.of(5), "what is left");

        market.owner.player().getInventory().clearContent();
        Row gold = market.sell(plain.copy(), 4, new ItemStack(Items.EMERALD));
        market.owner.set(9, marked.copy()).set(10, other.copy());
        market.step("filling up", () -> done(market.owner.stall(Action.FILL, gold.id(), -1, 0), "filling up"));
        same(market.shop().row(gold.id()).count(), 11, "goods");
        same(market.owner.item(10).getCount(), 3, "gold with level 2 stays with the owner");
        bot.player().getInventory().clearContent();
        bot.set(9, new ItemStack(Items.EMERALD, 9));
        same(market.trade(bot, line(gold, 2)), TradeReason.OK, "gold for emeralds");
        check(has(bot.player().getInventory().items, plain, 5) && has(bot.player().getInventory().items, marked, 3), "not the goods that lay there: " + bot.player().getInventory().items);
        // Saved and loaded it is still the same.
        Map<Ledger.Kind, Long> before = Market.of(market.stall());
        CompoundTag saved = (CompoundTag) Mods.call(market.shop(), "save", market.scene.level.registryAccess());
        Mods.call(market.shop(), "load", saved, market.scene.level.registryAccess());
        Market.compare(Market.of(market.stall()), before, "after loading");
        // A sold out row takes the same thing again and keeps its price.
        done(market.owner.stall(Action.TAKE_OUT, gold.id(), -1, 0), "taking out");
        market.owner.player().getInventory().clearContent();
        market.owner.set(9, marked.copy());
        done(market.owner.stall(Action.PUT, gold.id(), 9, 6), "new goods");
        same(market.shop().row(gold.id()).price().size(), 1, "the price is still there");
        // Twice the same thing in one price would be counted twice.
        check(market.owner.stallSave(gold.id(), market.shop().row(gold.id()).mark(), ItemStack.EMPTY, 1, new ItemStack(Items.STICK), level(new ItemStack(Items.STICK), 1)) != null, "a price with twice the same thing");
    }

    /** An operator changes the config while the stall stands there with goods. */
    private static void listChanges(Market market) {
        ServerConfig.USUAL_CUSTOM_DATA.set(List.of());
        ItemStack plain = new ItemStack(Items.GOLD_INGOT, 5), marked = level(new ItemStack(Items.GOLD_INGOT, 6), 1);
        Row wheat = market.buy(new ItemStack(Items.WHEAT, 2), List.of(plain.copyWithCount(2), marked.copyWithCount(1)), plain.copy(), marked.copy());
        same(wheat.uses(), 2, "two different things");
        Bot bot = customer(market);
        bot.set(9, new ItemStack(Items.WHEAT, 64));
        for (List<String> list : List.of(LEVEL_ONE, List.<String>of(), LEVEL_ONE)) {
            ServerConfig.USUAL_CUSTOM_DATA.set(list);
            Row now = market.shop().row(wheat.id());
            market.stall().setChanged();
            Map<Ledger.Kind, Long> before = market.total();
            if (now.uses() > 0) bot.stallTrade(line(now, now.uses(), 9, 2 * now.uses()));
            Market.compare(market.total(), before, "with " + list);
            market.rules("with " + list);
            done(market.owner.stall(Action.TAKE_OUT, wheat.id(), -1, 0), "taking out");
            market.owner.stall(Action.FILL, wheat.id(), -1, 0);
            Market.compare(market.total(), before, "filled with " + list);
        }
    }

    /** Found by the random sequences: both parts of a price were different things once. Each of them was filled up on its own, so up to 128 lay in one stack, and the game saves at most 99. */
    private static void twoBecomeOne(Market market) {
        ServerConfig.USUAL_CUSTOM_DATA.set(List.of());
        Row wheat = market.buy(new ItemStack(Items.WHEAT, 2), List.of(new ItemStack(Items.GOLD_INGOT, 1), level(new ItemStack(Items.GOLD_INGOT, 3), 1)));
        ServerConfig.USUAL_CUSTOM_DATA.set(LEVEL_ONE);
        for (int i = 9; i < 13; i++) market.owner.set(i, new ItemStack(Items.GOLD_INGOT, 64));
        market.step("filling up", () -> done(market.owner.stall(Action.FILL, wheat.id(), -1, 0), "filling up"));
        same(market.shop().row(wheat.id()).count(), 64, "one stack");
        check(market.owner.stall(Action.FILL, wheat.id(), 10, 64) != null, "it is full");
        market.step("the world is closed and opened again", () -> StallWishTests.replace(market, CopyTests.saved(market.stall())));
        Row now = market.shop().row(wheat.id());
        same(now.count() + " " + now.uses(), "64 16", "everything is still there");
        Bot bot = customer(market);
        bot.set(9, new ItemStack(Items.WHEAT, 64));
        market.step("trading", () -> same(bot.stallTrade(line(now, 16, 9, 32)), TradeReason.OK, "all of it"));
        same(market.shop().row(wheat.id()).count(), 0, "nothing is left");
    }

    /** Found by two real clients with a slow connection: the game throws away what it hears about slots of a window that is closed already, and the owner saw goods that lay in the shop. */
    private static void closedEarly(Market market) {
        Bot owner = market.owner;
        owner.set(9, new ItemStack(Items.ARROW, 64));
        market.step("goods put in", () -> owner.stallAndClose(Action.PUT, 0, 9, 64));
        Row arrows = market.shop().rows().getLast();
        same(arrows.count() + " " + owner.item(9).getCount(), "64 0", "they lie in the shop");
        owner.openStall(market.stall());
        market.step("taken out", () -> owner.stallAndClose(Action.TAKE_OUT, arrows.id(), -1, 0));
        same(market.shop().row(arrows.id()).count(), 0, "they are back");
        owner.openStall(market.stall());
        market.step("filled up", () -> owner.stallAndClose(Action.FILL, arrows.id(), -1, 0));
        same(market.shop().row(arrows.id()).count(), 64, "in the shop again");
        owner.openStall(market.stall());
    }

    /** Jewelry as Dungeon Difficulty makes it: the level, a hidden roll, and other values on the item. */
    private static ItemStack ring(int level, double roll, int points) {
        ItemStack ring = level(new ItemStack(Mods.loaded("jewelry") ? Mods.item("jewelry:ruby_ring") : Items.TOTEM_OF_UNDYING), level);
        CustomData.update(DataComponents.CUSTOM_DATA, ring, tag -> { tag.putDouble("dungeon_difficulty_addition.curios_roll", roll); tag.putInt("dungeon_difficulty_addition.manual_level", level); });
        if (points > 0) ring.set(DataComponents.ATTRIBUTE_MODIFIERS, armor(points));
        return ring;
    }

    private static ItemStack affixes(Market market, String data, int level) {
        Bot bot = market.owner;
        bot.player().getServer().getCommands().performPrefixedCommand(bot.player().createCommandSourceStack().withPermission(4), "item replace entity @s inventory.20 with diamond_sword[apotheosis:" + data + "]");
        ItemStack stack = bot.item(29).copy();
        bot.set(29, ItemStack.EMPTY);
        check(!stack.getComponentsPatch().isEmpty(), "no sword with " + data);
        return level(stack, level);
    }

    /** Everything can be sold. Things of the same kind with other data lie in places of their own, the customer sees which is which and gets exactly that one. */
    private static void rings(Market market, ItemStack... goods) {
        java.util.List<Row> rows = new java.util.ArrayList<>();
        for (int i = 0; i < goods.length; i++) rows.add(market.sell(goods[i].copy(), 1, new ItemStack(Items.EMERALD, i + 1)));
        same(market.shop().rows().size(), goods.length, "places");
        // None of them fills up the place of another one
        market.owner.player().getInventory().clearContent();
        for (int i = 0; i < goods.length; i++) market.owner.set(9 + i, goods[i].copy());
        for (Row row : rows) market.owner.stall(Action.FILL, row.id(), -1, 0);
        for (int i = 0; i < goods.length; i++) check(ItemStack.matches(market.owner.item(9 + i), goods[i]), "it was laid on the pile of another one: " + goods[i].getComponentsPatch());
        // Also after the world was saved and opened
        CompoundTag saved = (CompoundTag) Mods.call(market.shop(), "save", market.scene.level.registryAccess());
        Mods.call(market.shop(), "load", saved, market.scene.level.registryAccess());
        rows = market.shop().rows();
        Bot bot = customer(market);
        bot.set(9, new ItemStack(Items.EMERALD, 64));
        for (int i = goods.length - 1; i >= 0; i--) {
            Row row = rows.get(i);
            check(ItemStack.isSameItemSameComponents(bot.client.stallItems.get(row.mark()), goods[i]), "the window shows another one: " + bot.client.stallItems.get(row.mark()).getComponentsPatch());
            same(market.trade(bot, line(row, 1)), TradeReason.OK, "buying " + goods[i]);
            check(has(bot.player().getInventory().items, goods[i], 1), "not exactly this one has arrived: " + goods[i].getComponentsPatch());
            for (int other = 0; other < i; other++) check(has(bot.player().getInventory().items, goods[other], 0), "another one has arrived as well");
        }
        same(bot.player().getInventory().countItem(Items.EMERALD), 64 - goods.length * (goods.length + 1) / 2, "paid");
    }

    private static void wantedCompass(Market market) {
        Bot bot = customer(market);
        ItemStack carried = carried(bot, Items.COMPASS);
        Row row = market.buy(new ItemStack(Items.COMPASS), List.of(new ItemStack(Items.EMERALD, 2)), new ItemStack(Items.EMERALD, 64));
        Row sells = market.sell(new ItemStack(Items.BREAD, 20), 1, new ItemStack(Items.COMPASS));
        bot.set(13, carried.copyWithCount(2));
        same(market.trade(bot, line(row, 1, 13, 1)), TradeReason.OK, "selling a compass");
        same(market.trade(bot, line(sells, 1, 13, 1)), TradeReason.OK, "paying with a compass");
        check(has(market.shop().earnings(), carried, 2), "not the real compass: " + market.shop().earnings());
    }
}
