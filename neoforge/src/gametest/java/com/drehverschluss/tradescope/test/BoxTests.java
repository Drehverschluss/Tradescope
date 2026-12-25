package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.server.Boxes;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.swap.Places;
import com.drehverschluss.tradescope.swap.SwapTrouble;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.ItemStackHandler;

/** T: boxes with something in them never go from one player to another, empty ones do. */
final class BoxTests {
    /** Stands for the backpack of another mod: what is in it is not in the item, only its name is. */
    static final Item ELSEWHERE = Items.RECOVERY_COMPASS;
    private static final Map<String, ItemStack> CONTENTS = new HashMap<>();

    private BoxTests() {}

    static void registerCapability(IEventBus modBus) {
        modBus.addListener(RegisterCapabilitiesEvent.class, event -> event.registerItem(Capabilities.ItemHandler.ITEM, (stack, context) -> {
            ItemStackHandler inside = new ItemStackHandler(3);
            inside.setStackInSlot(2, CONTENTS.getOrDefault(stack.getHoverName().getString(), ItemStack.EMPTY).copy());
            return inside;
        }, ELSEWHERE));
    }

    static ItemStack elsewhere(String name) {
        ItemStack stack = new ItemStack(ELSEWHERE);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    static void fill(String name, boolean full) {
        if (full) CONTENTS.put(name, new ItemStack(Items.DIAMOND, 3));
        else CONTENTS.remove(name);
    }

    /** The rule once more, as simple as possible, for the boxes the random tests use. */
    static boolean isFull(ItemStack stack) {
        if (stack.is(ELSEWHERE)) return CONTENTS.containsKey(stack.getHoverName().getString());
        var box = stack.get(DataComponents.CONTAINER);
        return !ServerConfig.TRADE_FULL_BOXES.get() && box != null && box.nonEmptyItems().iterator().hasNext();
    }

    static ItemStack emptyBox() {
        return Deals.box(ItemStack.EMPTY);
    }

    static void register() {
        TestList.add("t1_what_is_full", BoxTests::whatIsFull);
        stall("t2_stall_refuses_full_boxes", BoxTests::stallRefuses);
        stall("t2_stall_sells_empty_boxes", BoxTests::stallSellsEmpty);
        stall("t3_filled_while_it_lies_in_the_stall", BoxTests::filledInStall);
        stall("t3_customer_pays_with_a_full_box", BoxTests::fullPayment);
        stall("t3_full_ones_from_before_come_out", BoxTests::fromBefore);
        TestList.add("t4_swap_refuses_full_boxes", BoxTests::swapRefuses);
        TestList.add("t4_filled_during_a_trade", BoxTests::filledInSwap);
        TestList.add("t4_filled_in_the_tick_of_the_exchange", BoxTests::filledAtTheEnd);
        TestList.add("t5_merchants_take_full_boxes", BoxTests::merchants);
        TestList.addWith("sophisticatedbackpacks", "t6_backpacks", BoxTests::backpacks);
        TestList.addWith("sophisticatedbackpacks", "t6_backpacks_in_a_stall", scene -> inMarket(scene, BoxTests::backpackStall));
        TestList.addWith("sophisticatedstorage", "t6_packed_storage", BoxTests::packedStorage);
    }

    private static void stall(String name, Consumer<Market> test) {
        TestList.add(name, scene -> inMarket(scene, test));
    }

    private static void inMarket(Scene scene, Consumer<Market> test) {
        Market market = new Market(scene, 5);
        try {
            test.accept(market);
        } finally {
            CONTENTS.clear();
            market.end();
        }
    }

    private static Bot customer(Market market) {
        Bot bot = market.scene.bot();
        bot.openStall(market.stall());
        return bot;
    }

    // ---------------------------------------------------------------- T1

    private static void whatIsFull(Scene scene) {
        Map<String, ItemStack> full = new LinkedHashMap<>(), empty = new LinkedHashMap<>();
        ItemStack diamond = new ItemStack(Items.DIAMOND);
        full.put("shulker box", Deals.box(diamond));
        full.put("box with an empty box in it", Deals.box(emptyBox()));
        full.put("bundle", bundle(diamond));
        full.put("box with loot that is not rolled", with(new ItemStack(Items.CHEST), DataComponents.CONTAINER_LOOT, new net.minecraft.world.item.component.SeededContainerLoot(net.minecraft.world.level.storage.loot.BuiltInLootTables.SIMPLE_DUNGEON, 1)));
        CompoundTag data = new CompoundTag();
        ListTag items = new ListTag();
        items.add(diamond.save(scene.level.registryAccess()));
        data.putString("id", "minecraft:chest");
        data.put("Items", items);
        full.put("chest picked in creative mode", with(new ItemStack(Items.CHEST), DataComponents.BLOCK_ENTITY_DATA, CustomData.of(data)));
        full.put("component of another mod", with(new ItemStack(Items.CROSSBOW), DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStack(Items.ARROW))));
        fill("full", true);
        full.put("inventory of another mod", elsewhere("full"));
        full.put("never", new ItemStack(Items.DEBUG_STICK));
        empty.put("nothing", ItemStack.EMPTY);
        empty.put("diamond", diamond);
        empty.put("new box", new ItemStack(Items.SHULKER_BOX));
        empty.put("emptied box", emptyBox());
        empty.put("new bundle", new ItemStack(Items.BUNDLE));
        empty.put("emptied bundle", bundle(ItemStack.EMPTY));
        empty.put("emptied component", with(new ItemStack(Items.CROSSBOW), DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY));
        empty.put("empty inventory of another mod", elsewhere("empty"));
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        book.enchant(scene.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(net.minecraft.world.item.enchantment.Enchantments.MENDING), 1);
        empty.put("enchanted", book);
        try {
            full.forEach((name, stack) -> check(Boxes.isLocked(stack), name + " is not locked"));
            empty.forEach((name, stack) -> check(!Boxes.isLocked(stack), name + " is locked"));
            ServerConfig.TRADE_FULL_BOXES.set(true);
            for (String name : List.of("shulker box", "bundle", "box with an empty box in it")) check(!Boxes.isLocked(full.get(name)), name + " is locked although the setting allows it");
            check(Boxes.isLocked(full.get("inventory of another mod")) && Boxes.isLocked(full.get("never")), "the setting is only about boxes that carry their content");
            check(Boxes.isLocked(Deals.box(elsewhere("full"))) && !Boxes.isLocked(Deals.box(elsewhere("empty"))), "a full backpack hides in a box");
        } finally {
            CONTENTS.clear();
        }
    }

    private static <T> ItemStack with(ItemStack stack, DataComponentType<T> type, T value) {
        stack.set(type, value);
        return stack;
    }

    private static ItemStack bundle(ItemStack content) {
        return with(new ItemStack(Items.BUNDLE), DataComponents.BUNDLE_CONTENTS, content.isEmpty() ? BundleContents.EMPTY : new BundleContents(List.of(content)));
    }

    // ---------------------------------------------------------------- T2, T3: stall

    private static void lockedBox(Object answer, String what) {
        check(answer instanceof Component text && text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents content && content.getKey().startsWith("tradescope.box."), what + ": " + answer);
    }

    private static void stallRefuses(Market market) {
        Bot owner = market.owner;
        fill("full", true);
        Row goods = market.sell(new ItemStack(Items.BREAD, 5), 1, new ItemStack(Items.EMERALD)), wish = market.buy(new ItemStack(Items.WHEAT, 2), List.of(new ItemStack(Items.EMERALD)));
        for (ItemStack box : new ItemStack[] {Deals.box(new ItemStack(Items.DIAMOND)), bundle(new ItemStack(Items.DIAMOND)), elsewhere("full"), new ItemStack(Items.DEBUG_STICK)}) {
            owner.set(9, box.copy());
            market.step("full box " + box, () -> {
                lockedBox(owner.stall(Action.PUT, 0, 9, 1), "as goods");
                lockedBox(owner.stallSave(goods.id(), goods.mark(), ItemStack.EMPTY, 1, box.copy()), "as a price");
                lockedBox(owner.stallSave(0, 0, box.copy(), 1, new ItemStack(Items.EMERALD)), "as something wanted");
                lockedBox(owner.stallSave(wish.id(), wish.mark(), wish.item(), 2, new ItemStack(Items.GOLD_INGOT), box.copy()), "as payment");
                lockedBox(owner.stall(Action.FILL, goods.id(), 9, 1), "filling up with it");
            });
            check(ItemStack.matches(owner.item(9), box) && market.shop().rows().size() == 2, "it has moved");
        }
    }

    private static void stallSellsEmpty(Market market) {
        fill("mine", false);
        Row shulker = market.sell(emptyBox(), 1, new ItemStack(Items.EMERALD)), other = market.sell(elsewhere("mine"), 1, new ItemStack(Items.EMERALD)), bundle = market.sell(new ItemStack(Items.BUNDLE), 1, new ItemStack(Items.SHULKER_BOX));
        Bot bot = customer(market);
        bot.set(9, new ItemStack(Items.EMERALD, 5)).set(10, new ItemStack(Items.SHULKER_BOX));
        same(market.trade(bot, line(shulker, 1), line(other, 1), line(bundle, 1, 10, 1)), TradeReason.OK, "empty boxes");
    }

    private static void filledInStall(Market market) {
        fill("mine", false);
        Row row = market.sell(elsewhere("mine"), 1, new ItemStack(Items.EMERALD));
        Bot bot = customer(market);
        bot.set(9, new ItemStack(Items.EMERALD, 5));
        fill("mine", true);
        same(market.trade(bot, line(row, 1)), TradeReason.STALL_BOX_LOCKED, "filled after the window was opened");
        same(Market.shown(bot, row.mark()).closed() + " " + Market.shown(bot, row.mark()).uses(), "STALL_BOX_LOCKED 0", "what the customer sees");
        market.owner.openStall(market.stall());
        market.owner.read();
        check(market.owner.client.stall.rows().getFirst().locked(), "the owner does not see it");
        done(market.owner.stall(Action.TAKE_OUT, row.id(), -1, 0), "taking it out");
        check(market.owner.player().getInventory().items.stream().anyMatch(stack -> stack.is(ELSEWHERE)), "the owner has it");
        fill("mine", false);
    }

    private static void fullPayment(Market market) {
        Row wish = market.buy(emptyBox(), List.of(new ItemStack(Items.EMERALD, 3)), new ItemStack(Items.EMERALD, 30)), named = market.buy(elsewhere("pay"), List.of(new ItemStack(Items.EMERALD, 3)), new ItemStack(Items.EMERALD, 30));
        Row bread = market.sell(new ItemStack(Items.BREAD, 9), 1, elsewhere("price"));
        Bot bot = customer(market);
        bot.set(9, elsewhere("pay")).set(10, elsewhere("price")).set(11, Deals.box(new ItemStack(Items.DIAMOND))).set(12, emptyBox());
        fill("pay", true);
        fill("price", true);
        same(market.trade(bot, line(named, 1, 9, 1)), TradeReason.STALL_BOX_LOCKED, "the pattern itself is full by now"); // the same name, so the same content
        same(market.trade(bot, line(bread, 1, 10, 1)), TradeReason.BOX_LOCKED, "paying with a full one");
        same(market.trade(bot, line(wish, 1, 11, 1)), TradeReason.BOX_LOCKED, "selling a full one");
        fill("pay", false);
        fill("price", false);
        same(market.trade(bot, line(named, 1, 9, 1), line(bread, 1, 10, 1), line(wish, 1, 12, 1)), TradeReason.OK, "all of them empty");
    }

    private static void fromBefore(Market market) {
        ServerConfig.TRADE_FULL_BOXES.set(true);
        ItemStack box = Deals.box(new ItemStack(Items.DIAMOND, 4));
        Row row = market.sell(box.copy(), 1, new ItemStack(Items.EMERALD));
        Bot bot = customer(market);
        bot.set(9, new ItemStack(Items.EMERALD, 5));
        ServerConfig.TRADE_FULL_BOXES.set(false);
        same(market.trade(bot, line(row, 1)), TradeReason.STALL_BOX_LOCKED, "sold although the setting is off now");
        market.step("taking it out", () -> done(market.owner.stall(Action.TAKE_OUT, row.id(), -1, 0), "taking it out"));
        check(market.owner.player().getInventory().items.stream().anyMatch(stack -> ItemStack.matches(stack, box)), "not all of it came back");
    }

    // ---------------------------------------------------------------- T4: trades between players

    private static void both(Scene scene, Bot[] bots) {
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
    }

    private static boolean traded(Bot[] bots) {
        return SwapTests.traded(bots[0]);
    }

    private static void swapRefuses(Scene scene) {
        Bot[] bots = SwapTests.trading(scene);
        fill("full", true);
        try {
            bots[0].set(13, Deals.box(new ItemStack(Items.DIAMOND))).set(14, elsewhere("full")).set(15, new ItemStack(Items.DEBUG_STICK)).set(16, emptyBox());
            scene.step("three that stay and one that goes", () -> bots[0].offer(13, 1, 14, 1, 15, 1, 16, 1, 9, 2));
            same(Places.of(bots[1].client.view.theirs()).stream().map(ItemStack::getItem).toList(), List.of(Items.SHULKER_BOX, Items.DIAMOND), "what the other one sees");
            check(!isFull(Places.of(bots[1].client.view.theirs()).getFirst()), "it is the full one");
            scene.pass(SwapTests.QUIET);
            both(scene, bots);
            check(traded(bots), "the empty one");
        } finally {
            CONTENTS.clear();
        }
    }

    private static void filledInSwap(Scene scene) {
        Bot[] bots = SwapTests.trading(scene);
        try {
            bots[0].set(13, elsewhere("mine"));
            scene.step("empty", () -> { bots[0].offer(13, 1); bots[1].offer(9, 12); });
            scene.pass(SwapTests.QUIET);
            scene.step("one confirms", bots[1]::confirm);
            fill("mine", true);
            scene.pass(1);
            for (Bot bot : bots) check(!bot.client.view.ready() && !bot.client.view.theyReady() && !bot.client.view.running(), "nobody has agreed to a full one: " + bot.client.view);
            same(bots[1].client.view.theirTrouble() + " " + bots[1].client.view.theirLocked() + " " + bots[0].client.view.trouble() + " " + bots[0].client.view.locked(), SwapTrouble.FULL_BOX + " 1 " + SwapTrouble.FULL_BOX + " 1", "both see why");
            scene.pass(2 * SwapTests.QUIET);
            both(scene, bots);
            check(!traded(bots), "a full one was traded");
            scene.step("something else besides it", () -> bots[0].offer(13, 1, 9, 1));
            same(Places.of(bots[1].client.view.theirs()).size(), 2, "it is still offered");
            fill("mine", false);
            scene.pass(1);
            check(bots[0].client.view.running() && bots[0].client.view.quiet() >= SwapTests.QUIET - 2, "the whole time runs again: " + bots[0].client.view);
            both(scene, bots);
            check(!traded(bots), "too early");
            scene.pass(SwapTests.QUIET);
            both(scene, bots);
            check(traded(bots), "empty again and quiet for long enough");
        } finally {
            CONTENTS.clear();
        }
    }

    private static void filledAtTheEnd(Scene scene) {
        Bot[] bots = SwapTests.trading(scene);
        try {
            bots[0].set(13, elsewhere("mine"));
            scene.step("empty", () -> { bots[0].offer(13, 1); bots[1].offer(9, 12); });
            scene.pass(SwapTests.QUIET);
            scene.step("filled between the two confirmations", () -> { bots[0].confirm(); fill("mine", true); bots[1].confirm(); });
            check(!traded(bots), "a full one was traded");
            fill("mine", false);
            scene.step("emptied in the same tick", () -> bots[1].confirm());
            check(!traded(bots), "traded without waiting");
        } finally {
            CONTENTS.clear();
        }
    }

    private static void merchants(Scene scene) {
        Bot bot = scene.bot();
        bot.set(20, Deals.box(new ItemStack(Items.DIAMOND)));
        scene.villager("minecraft:farmer", 1, Deals.of(Deals.offer(Items.SHULKER_BOX, 1, new ItemStack(Items.EMERALD, 5))));
        scene.open(bot);
        scene.trade("a full box", bot, TradeReason.OK, Deals.line(bot, 0, 1, Deals.use(bot, 20, 1)));
    }

    // ---------------------------------------------------------------- T6: Sophisticated Backpacks and Storage

    private static Object wrapper(ItemStack backpack) {
        return Mods.call(Mods.type("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper"), "fromStack", backpack);
    }

    static void put(ItemStack backpack, ItemStack content) {
        Mods.call(Mods.call(wrapper(backpack), "getInventoryHandler"), "setStackInSlot", 0, content);
    }

    private static ItemStack backpack() {
        return new ItemStack(Mods.item("sophisticatedbackpacks:backpack"));
    }

    @SuppressWarnings("unchecked")
    private static DataComponentType<Object> component(String name) {
        return (DataComponentType<Object>) net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.get(net.minecraft.resources.ResourceLocation.parse("sophisticatedcore:" + name));
    }

    private static void backpacks(Scene scene) {
        ItemStack pack = backpack();
        check(!Boxes.isLocked(pack), "a new one");
        check(pack.getComponentsPatch().isEmpty(), "looking at it has changed it: " + pack.getComponentsPatch());
        ItemStack named = backpack();
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
        check(!Boxes.isLocked(named) && named.get(component("storage_uuid")) == null, "a new one with a name");
        put(pack, new ItemStack(Items.DIAMOND, 5));
        check(pack.get(component("storage_uuid")) != null, "it has no number, this proves nothing");
        check(Boxes.isLocked(pack), "with diamonds in it");
        put(pack, ItemStack.EMPTY);
        check(!Boxes.isLocked(pack), "emptied");
        Mods.call(Mods.call(wrapper(pack), "getUpgradeHandler"), "setStackInSlot", 0, new ItemStack(Mods.item("sophisticatedbackpacks:pickup_upgrade")));
        check(Boxes.isLocked(pack), "with an upgrade in it");
        Mods.call(Mods.call(wrapper(pack), "getUpgradeHandler"), "setStackInSlot", 0, ItemStack.EMPTY);
        check(!Boxes.isLocked(pack), "without the upgrade");
        // A full one in an empty looking place
        ItemStack full = backpack();
        put(full, new ItemStack(Items.DIAMOND));
        ServerConfig.TRADE_FULL_BOXES.set(true);
        check(Boxes.isLocked(full) && Boxes.isLocked(Deals.box(full)) && !Boxes.isLocked(Deals.box(pack)), "with the setting");
        ServerConfig.TRADE_FULL_BOXES.set(false);
        ItemStack linked = backpack();
        linked.set(component("linked_storage_endpoint"), linkedTo());
        check(Boxes.isLocked(linked), "linked and empty");
        linked.set(component("storage_uuid"), UUID.randomUUID()); // now nobody asks the backpack itself, it is only locked because of the link
        check(Boxes.isLocked(linked), "linked, with a number nothing is known about");
        same(Boxes.why(linked).getContents().toString().contains("tradescope.box.linked"), true, "the reason for a linked one");
        check(!ItemStack.isSameItemSameComponents(pack, backpack()) && ItemStack.isSameItemSameComponents(Boxes.asPattern(pack), backpack()), "as a pattern it means a new one");
        // In a trade: filled after it was offered, like the magnet in it does
        Bot[] bots = SwapTests.trading(scene);
        bots[0].set(13, pack);
        scene.step("the empty one", () -> { bots[0].offer(13, 1); bots[1].offer(9, 12); });
        scene.pass(SwapTests.QUIET);
        put(bots[0].item(13), new ItemStack(Items.COBBLESTONE));
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        check(!SwapTests.traded(bots[0]), "a full backpack was traded");
        put(bots[0].item(13), ItemStack.EMPTY);
        scene.pass(2 * SwapTests.QUIET);
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        check(SwapTests.traded(bots[0]), "the empty one was not traded: " + bots[0].client.view);
    }

    private static Object linkedTo() {
        Class<?> type = Mods.type("net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData");
        var constructor = type.getDeclaredConstructors()[0];
        Object[] values = java.util.Arrays.stream(constructor.getParameterTypes()).map(part -> part == UUID.class ? UUID.randomUUID() : part == Optional.class ? Optional.empty() : part == int.class ? (Object) 1 : part == long.class ? (Object) 1L : part == boolean.class ? (Object) false
            : part == String.class ? "x" : part.isEnum() ? part.getEnumConstants()[0] : part == net.minecraft.resources.ResourceLocation.class ? net.minecraft.resources.ResourceLocation.parse("a:b") : null).toArray();
        try {
            constructor.setAccessible(true);
            return constructor.newInstance(values);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(java.util.Arrays.toString(constructor.getParameterTypes()), e);
        }
    }

    /** What a shop for backpacks does. */
    private static void backpackStall(Market market) {
        ItemStack used = backpack();
        put(used, new ItemStack(Items.DIAMOND));
        put(used, ItemStack.EMPTY);
        Row fresh = market.sell(backpack(), 1, new ItemStack(Items.EMERALD)), row = market.sell(used.copy(), 1, new ItemStack(Items.EMERALD));
        Row wanted = market.buy(Boxes.asPattern(used), List.of(new ItemStack(Items.EMERALD)), new ItemStack(Items.EMERALD, 9));
        Bot bot = customer(market);
        bot.set(9, new ItemStack(Items.EMERALD, 9)).set(10, backpack()).set(11, used.copy());
        put(market.shop().row(row.id()).held().getFirst(), new ItemStack(Items.DIAMOND));
        same(market.trade(bot, line(row, 1)), TradeReason.STALL_BOX_LOCKED, "filled in the stall");
        put(market.shop().row(row.id()).held().getFirst(), ItemStack.EMPTY);
        same(market.trade(bot, line(wanted, 1, 11, 1)), TradeReason.WRONG_ITEM, "only unused ones fit what is wanted");
        same(market.trade(bot, line(fresh, 1), line(row, 1), line(wanted, 1, 10, 1)), TradeReason.OK, "empty ones");
    }

    private static void packedStorage(Scene scene) {
        for (String id : new String[] {"sophisticatedstorage:shulker_box", "sophisticatedstorage:barrel", "sophisticatedstorage:chest"}) {
            ItemStack box = new ItemStack(Mods.item(id));
            check(!Boxes.isLocked(box), id + ": a new one");
            UUID content = UUID.randomUUID();
            box.set(component("storage_uuid"), content);
            check(!Boxes.isLocked(box), id + ": nothing is known about it");
            CompoundTag inventory = new CompoundTag(), contents = new CompoundTag(), wrapper = new CompoundTag(), all = new CompoundTag();
            contents.put("inventory", inventory);
            wrapper.put("contents", contents);
            all.put("storageWrapper", wrapper);
            Object storage = Mods.call(Mods.type("net.p3pp3rf1y.sophisticatedstorage.block.ItemContentsStorage"), "get");
            inventory.put("Items", new ListTag());
            Mods.call(storage, "setStorageContents", content, all.copy());
            check(!Boxes.isLocked(box), id + ": empty");
            ListTag items = new ListTag();
            items.add(new ItemStack(Items.DIAMOND).save(scene.level.registryAccess()));
            inventory.put("Items", items);
            Mods.call(storage, "setStorageContents", content, all.copy());
            check(Boxes.isLocked(box), id + ": full");
        }
    }
}
