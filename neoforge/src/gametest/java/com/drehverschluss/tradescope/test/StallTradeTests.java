package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.compare;
import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallText;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;

/** R: selling and buying at a stall. Real items of one player lie where others can reach them, so every step is counted from all sides. */
final class StallTradeTests {
    private static final ItemStack NONE = ItemStack.EMPTY;

    private StallTradeTests() {}

    static void register() {
        add("r1_selling_and_buying", 3, StallTradeTests::bothSides);
        add("r1_two_things_as_price_and_as_payment", 3, StallTradeTests::twoThings);
        add("r1_no_blocks_and_no_change", 3, StallTradeTests::noChange);
        add("r2_last_goods_for_two_customers", 1, StallTradeTests::lastGoods);
        add("r2_owner_does_something_in_the_same_tick", 3, StallTradeTests::sameTick);
        add("r2_stall_goes_in_the_same_tick", 3, StallTradeTests::stallGoes);
        add("r3_last_payment_for_two_sellers", 1, StallTradeTests::lastPayment);
        add("r3_earnings_are_full", 3, StallTradeTests::fullEarnings);
        add("r3_price_changes_after_paying_in", 3, StallTradeTests::priceAfterPayingIn);
        add("r4_forged_trades", 2, StallTradeTests::forgedTrades);
        add("r4_forged_work", 2, StallTradeTests::forgedWork);
        add("r4_slots_of_the_game", 2, StallTradeTests::vanillaSlots);
        add("r5_no_room", 3, StallTradeTests::noRoom);
        add("r5_endings", 3, StallTradeTests::endings);
        add("r6_items_with_data", 5, StallTradeTests::itemsWithData);
        add("r6_only_the_very_same_item", 3, StallTradeTests::onlyTheSame);
        add("r7_boxes_full_of_books_everywhere", 5, StallTradeTests::boxesOfBooks);
        add("r8_places_and_rights", 1, StallTradeTests::placesAndRights);
        add("r8_at_most_three_stalls", 1, StallTradeTests::mostStalls);
        add("r9_nothing_goes_into_the_item", 3, StallTradeTests::nothingInTheItem);
        add("r9_no_hopper_no_pipe", 3, StallTradeTests::noAutomation);
        add("r9_saved_and_loaded", 5, StallTradeTests::savedAndLoaded);
        add("r10_level_and_text_stay", 4, StallTradeTests::keepsProgress);
        add("r11_text", 1, StallTradeTests::text);
        add("r12_experience", 1, StallTradeTests::experience);
        add("r12_counter_is_kept_and_secret", 1, StallTradeTests::counter);
        add("r12_level_up_with_open_windows", 1, StallTradeTests::levelUp);
        add("r12_nobody_gets_stuck", 1, StallTradeTests::nobodyStuck);
        add("r13_limit_for_single_players", 1, StallTradeTests::limits);
        add("r13_commands_and_messages", 3, StallTradeTests::commands);
        add("r14_clone_move", 3, market -> clone(market, "replace move"));
        add("r14_clone_move_filtered", 3, market -> clone(market, "filtered tradescope:market_stall move"));
        add("r14_clone_move_over_itself", 3, StallTradeTests::cloneOverItself);
        add("r14_clone_makes_an_empty_copy", 3, StallTradeTests::cloneCopy);
        add("r14_clone_over_another_stall", 3, StallTradeTests::cloneOverAnother);
        add("r14_clone_move_without_the_main_part", 3, StallTradeTests::clonePart);
        add("r14_structure_and_data", 3, StallTradeTests::structure);
        add("r15_item_that_cannot_be_saved", 3, StallTradeTests::notSavable);
    }

    private static void add(String name, int tier, Consumer<Market> test) {
        TestList.add(name, scene -> {
            Market market = new Market(scene, tier);
            try {
                test.accept(market);
                market.rules("at the end");
            } finally {
                market.end();
            }
        });
    }

    private static ItemStack of(net.minecraft.world.level.ItemLike item, int count) {
        return new ItemStack(item, count);
    }

    /** A customer in front of the stall. */
    private static Bot customer(Market market) {
        Bot bot = market.scene.bot();
        bot.openStall(market.stall());
        check(bot.player().containerMenu instanceof StallMenu && bot.client.goods != null, "the stall does not open for a customer");
        return bot;
    }

    private static long count(Map<Ledger.Kind, Long> count, net.minecraft.world.item.Item item) {
        return count.entrySet().stream().filter(entry -> entry.getKey().item() == item).mapToLong(Map.Entry::getValue).sum();
    }

    // ---------------------------------------------------------------- R1

    private static void bothSides(Market market) {
        Row iron = market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
        Row wheat = market.buy(of(Items.WHEAT, 20), List.of(of(Items.EMERALD, 1)), of(Items.EMERALD, 5));
        Row bread = market.sell(of(Items.BREAD, 12), 6, of(Items.EMERALD, 3));
        Bot bot = customer(market);
        same(bot.client.goods.rows().stream().map(row -> row.uses()).toList(), List.of(16, 5, 2), "how often");
        bot.set(9, of(Items.GOLD_INGOT, 9)).set(10, of(Items.WHEAT, 64)).set(11, of(Items.EMERALD, 4));
        same(market.trade(bot, line(iron, 2, 9, 4)), TradeReason.OK, "buying");
        same(market.row(0).count(), 42, "iron in the stall");
        same(count(Market.of(market.stall()), Items.GOLD_INGOT), 4L, "gold in the stall");
        // Buys for three emeralds and sells for two at once: only the difference is paid.
        same(market.trade(bot, line(bread, 1), line(wheat, 2, 10, 40)), TradeReason.OK, "buying and selling at once");
        same(count(Market.of(bot), Items.EMERALD), 3L, "emeralds of the customer");
        same(market.row(1).count(), 3, "emeralds paid in");
        same(market.shop().earnings().stream().filter(stack -> stack.is(Items.EMERALD)).mapToInt(ItemStack::getCount).sum(), 3, "emeralds earned");
        market.step("collecting", () -> done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting"));
        check(market.shop().earnings().isEmpty(), "something is left");
        same(count(Market.of(market.owner), Items.WHEAT), 40L, "wheat of the owner");
        market.step("taking out", () -> done(market.owner.stall(Action.TAKE_OUT, iron.id(), -1, 0), "taking out"));
        same(market.trade(bot, line(market.row(0), 1, 9, 2)), TradeReason.SOLD_OUT, "nothing left");
        market.owner.set(20, of(Items.IRON_INGOT, 40)); // more than there is room for
        market.step("filling up", () -> done(market.owner.stall(Action.FILL, iron.id(), -1, 0), "filling up"));
        same(market.row(0).count(), 64, "at most a stack");
        same(market.row(0).mark(), iron.mark(), "the same item, amount and price have another number");
        same(market.trade(bot, line(iron, 1, 9, 2)), TradeReason.OK, "after filling up");
    }

    private static void twoThings(Market market) {
        Row pearl = market.sell(of(Items.ENDER_PEARL, 16), 1, of(Items.DIAMOND, 2), of(Items.EMERALD, 5));
        Row dirt = market.buy(of(Items.DIRT, 32), List.of(of(Items.EMERALD, 2), of(Items.GOLD_INGOT, 3)), of(Items.EMERALD, 9), of(Items.GOLD_INGOT, 7));
        Bot bot = customer(market);
        same(bot.client.goods.rows().get(1).uses(), 2, "the gold is enough for two");
        bot.set(9, of(Items.DIAMOND, 5)).set(10, of(Items.EMERALD, 7)).set(11, of(Items.DIRT, 64)).set(12, of(Items.DIRT, 64));
        same(market.trade(bot, line(pearl, 2, 9, 4)), TradeReason.NOT_ENOUGH_MONEY, "ten emeralds are missing three");
        same(market.trade(bot, line(pearl, 2, 9, 4), line(dirt, 2, 11, 64)), TradeReason.OK, "the four for the dirt are enough");
        same(count(Market.of(bot), Items.EMERALD), 1L, "7 - 10 + 4 emeralds");
        same(count(Market.of(bot), Items.GOLD_INGOT), 6L, "gold");
        same(market.trade(bot, line(dirt, 1, 12, 32)), TradeReason.SOLD_OUT, "only one gold left");
    }

    private static void noChange(Market market) {
        Row bread = market.sell(of(Items.BREAD, 10), 1, of(Items.EMERALD, 9));
        Row block = market.sell(of(Items.IRON_INGOT, 10), 1, of(Items.EMERALD_BLOCK, 1));
        Bot bot = customer(market);
        bot.set(9, of(Items.EMERALD_BLOCK, 3));
        same(market.trade(bot, line(bread, 1)), TradeReason.NOT_ENOUGH_MONEY, "a block is no money");
        same(market.trade(bot, line(block, 1, 9, 1)), TradeReason.OK, "a block for a block");
        bot.set(9, NONE).set(10, of(Items.EMERALD, 64));
        same(market.trade(bot, line(block, 1, 10, 9)), TradeReason.INVALID_REQUEST, "nine emeralds are no block");
        same(market.trade(bot, line(block, 1, 10, 1)), TradeReason.WRONG_ITEM, "one emerald is no block");
        same(market.trade(bot, line(bread, 7)), TradeReason.OK, "63 emeralds");
    }

    // ---------------------------------------------------------------- R2

    private static void lastGoods(Market market) {
        Row sword = market.sell(of(Items.DIAMOND_SWORD, 1), 1, of(Items.EMERALD, 5));
        Bot first = customer(market), second = customer(market);
        first.set(9, of(Items.EMERALD, 5));
        second.set(9, of(Items.EMERALD, 5));
        market.step("both at once", () -> {
            same(first.stallTrade(line(sword, 1)), TradeReason.OK, "the first");
            same(second.stallTrade(line(sword, 1)), TradeReason.SOLD_OUT, "the second");
            same(first.stallTrade(line(sword, 1)), TradeReason.SOLD_OUT, "the first again");
        });
        same(count(Market.of(first), Items.DIAMOND_SWORD) + count(Market.of(second), Items.DIAMOND_SWORD), 1L, "swords");
        same(second.client.goods.rows().getFirst().uses(), 0, "the second one still sees it");
        // The same request again, sent before the answer to the first one was there.
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
        market.owner.set(9, of(Items.DIAMOND_SWORD, 1));
        done(market.owner.stall(Action.PUT, sword.id(), 9, 1), "a new sword");
        Bot third = customer(market);
        third.set(9, of(Items.EMERALD, 64));
        StallTrade request = new StallTrade(third.containerId(), 0, List.of(line(sword, 1)));
        market.step("the same request again and again", () -> {
            same(third.stallTrade(request), TradeReason.OK, "once");
            for (int i = 0; i < 100; i++) same(third.stallTrade(request), TradeReason.OUTDATED, "again");
        });
        same(count(Market.of(third), Items.EMERALD), 59L, "paid once");
    }

    /** The customer has seen the old stall, the owner is faster. */
    private static void sameTick(Market market) {
        Map<String, Consumer<Row>> actions = new LinkedHashMap<>();
        Bot owner = market.owner;
        actions.put("taking out", row -> done(owner.stall(Action.TAKE_OUT, row.id(), -1, 0), "taking out"));
        actions.put("another price", row -> market.price(row, 3, of(Items.GOLD_INGOT, 3)));
        actions.put("another amount", row -> market.price(row, 2, of(Items.GOLD_INGOT, 2)));
        actions.put("no price", row -> market.price(row, 3));
        actions.put("a row before it is gone", row -> done(owner.stall(Action.REMOVE, market.row(0).id(), -1, 0), "removing"));
        actions.put("collecting", row -> done(owner.stall(Action.COLLECT, 0, -1, 0), "collecting"));
        actions.put("filling up", row -> { owner.set(30, of(Items.IRON_INGOT, 5)); done(owner.stall(Action.FILL, row.id(), -1, 0), "filling"); });
        Bot bot = customer(market);
        actions.forEach((name, action) -> {
            market.owner.player().getInventory().clearContent();
            for (Row row : List.copyOf(market.shop().rows())) {
                owner.stall(Action.TAKE_OUT, row.id(), -1, 0);
                done(owner.stall(Action.REMOVE, row.id(), -1, 0), "clearing");
            }
            market.sell(of(Items.STICK, 1), 1);
            done(owner.stall(Action.TAKE_OUT, market.row(0).id(), -1, 0), "an empty row");
            Row iron = market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
            bot.player().getInventory().clearContent();
            bot.set(9, of(Items.GOLD_INGOT, 40));
            bot.tick();
            StallTrade seen = new StallTrade(bot.containerId(), bot.client.goods.revision(), List.of(line(iron, 1, 9, 2)));
            boolean stays = name.equals("collecting") || name.equals("filling up") || name.startsWith("a row");
            if (name.equals("filling up")) market.owner.set(30, of(Items.IRON_INGOT, 5));
            Map<Ledger.Kind, Long> before = market.total();
            action.accept(iron);
            TradeReason reason = bot.stallTrade(seen);
            compare(market.total(), before, name);
            check(reason.ok() == stays, name + ": " + reason);
            if (!stays) same(reason, name.equals("taking out") ? TradeReason.SOLD_OUT : TradeReason.OFFERS_CHANGED, name);
            // The window shows the new state, and with that the next trade works.
            Row now = market.shop().row(iron.id());
            if (!now.price().isEmpty() && now.uses() > 0) same(market.trade(bot, line(now, 1, 9, now.price().getFirst().getCount())), TradeReason.OK, name + ": trying again");
        });
    }

    private static void stallGoes(Market market) {
        Map<String, Runnable> ways = new LinkedHashMap<>();
        Bot owner = market.owner;
        ways.put("turning", () -> done(owner.stall(Action.TURN, 0, -1, 0), "turning"));
        ways.put("turning by command", () -> check(Stalls.turn(market.stall(), market.stall().facing().getOpposite()) == null, "it does not turn"));
        ways.put("setblock", () -> command(market, "setblock %s stone"));
        ways.put("setblock air", () -> command(market, "setblock %s air"));
        ways.put("setblock destroy", () -> command(market, "setblock %s air destroy"));
        ways.put("fill", () -> command(market, "fill %s ~1 ~4 ~1 stone"));
        ways.forEach((name, way) -> {
            StallTests.floor(market.scene.level, market.scene.origin);
            market.scene.clearGround();
            Stalls.place(market.scene.level, market.main, Direction.NORTH, StallData.NEW.withTier(3).withOwner(owner.player().getGameProfile()));
            owner.player().getInventory().clearContent();
            owner.openStall(market.stall());
            done(owner.stall(Action.SELL_MYSELF, 0, -1, 0), "selling");
            Row iron = market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
            market.buy(of(Items.WHEAT, 20), List.of(of(Items.EMERALD, 1)), of(Items.EMERALD, 5));
            Bot bot = customer(market);
            bot.player().getInventory().clearContent();
            bot.set(9, of(Items.GOLD_INGOT, 40));
            same(market.trade(bot, line(iron, 1, 9, 2)), TradeReason.OK, "before " + name);
            StallTrade seen = new StallTrade(bot.containerId(), bot.client.goods.revision(), List.of(line(iron, 1, 9, 2)));
            Map<Ledger.Kind, Long> before = market.total();
            StallEntity old = market.stall();
            way.run();
            compare(market.total(), before, name);
            check(old.isEmpty() && old.isRemoved(), name + ": the stall that is gone still has something");
            same(bot.stallTrade(seen), TradeReason.TRADER_GONE, name + ": a trade in the same tick");
            compare(market.total(), before, name + " and a trade in the same tick");
            bot.tick();
            check(bot.player().containerMenu == bot.player().inventoryMenu, name + ": the window of the customer stays open");
            boolean turned = name.startsWith("turning");
            owner.tick();
            same(owner.player().containerMenu instanceof OwnStallMenu, name.equals("turning"), name + ": window of the owner");
            if (turned) {
                same(market.stall().shop().rows().stream().map(Row::count).toList(), List.of(45, 5), name + ": what lies in it");
                same(market.stall().shop().earnings().getFirst().getCount(), 2, name + ": earnings");
                check(market.scene.ground().isEmpty(), name + ": something lies on the ground");
            } else {
                check(market.stall() == null, name + ": it still stands there");
                same(StallTests.dropped(market.scene.level, market.main).size(), 1, name + ": stalls on the ground");
            }
            bot.disconnect();
        });
    }

    private static void command(Market market, String command) {
        BlockPos pos = market.main.offset(-1, 0, 0);
        market.scene.level.getServer().getCommands().performPrefixedCommand(market.scene.level.getServer().createCommandSourceStack().withLevel(market.scene.level).withPosition(market.main.getCenter()).withSuppressedOutput(),
            command.formatted(pos.getX() + " " + pos.getY() + " " + pos.getZ()));
    }

    // ---------------------------------------------------------------- R3

    private static void lastPayment(Market market) {
        Row wheat = market.buy(of(Items.WHEAT, 20), List.of(of(Items.EMERALD, 4)), of(Items.EMERALD, 7));
        Bot first = customer(market), second = customer(market);
        first.set(9, of(Items.WHEAT, 40));
        second.set(9, of(Items.WHEAT, 40));
        market.step("both at once", () -> {
            same(first.stallTrade(line(wheat, 1, 9, 20)), TradeReason.OK, "the first");
            same(second.stallTrade(line(wheat, 1, 9, 20)), TradeReason.SOLD_OUT, "the second");
        });
        same(count(Market.of(second), Items.WHEAT), 40L, "wheat of the second");
    }

    private static void fullEarnings(Market market) {
        Row iron = market.sell(of(Items.IRON_INGOT, 64), 1, of(Items.DIAMOND_SWORD, 1));
        Row bread = market.sell(of(Items.BREAD, 64), 1, of(Items.GOLD_INGOT, 60));
        Bot bot = customer(market);
        for (int round = 0; round < 26; round++) {
            bot.set(9, of(Items.DIAMOND_SWORD, 1));
            same(market.trade(bot, line(iron, 1, 9, 1)), TradeReason.OK, "sword " + round);
        }
        same(Market.shown(bot, bread.mark()).uses(), 1, "one stack of gold fits");
        bot.set(9, of(Items.GOLD_INGOT, 64)).set(10, of(Items.GOLD_INGOT, 64));
        same(market.trade(bot, line(bread, 2, 9, 64, 10, 56)), TradeReason.STALL_FULL, "two do not fit");
        same(market.trade(bot, line(bread, 1, 9, 60)), TradeReason.OK, "the last place");
        check(Market.shown(bot, bread.mark()).closed() == TradeReason.STALL_FULL && Market.shown(bot, iron.mark()).closed() == TradeReason.STALL_FULL, "nothing says that it is full");
        same(market.trade(bot, line(iron, 1, 9, 1)), TradeReason.WRONG_ITEM, "gold is no sword");
        bot.set(12, of(Items.DIAMOND_SWORD, 1));
        same(market.trade(bot, line(iron, 1, 12, 1)), TradeReason.STALL_FULL, "no room");
        // Buying needs room as well: what a customer sells lands in the earnings.
        Row wool = market.buy(of(Items.WHITE_WOOL, 4), List.of(of(Items.STICK, 1)), of(Items.STICK, 9));
        bot.set(14, of(Items.WHITE_WOOL, 8));
        same(market.trade(bot, line(wool, 1, 14, 4)), TradeReason.STALL_FULL, "no room for what the stall buys");
        check(Market.shown(bot, wool.mark()).closed() == TradeReason.STALL_FULL, "nothing says that it is full");
        market.owner.player().getInventory().clearContent();
        market.owner.fill(of(Items.STONE, 64));
        market.owner.set(20, NONE).set(4, NONE);
        market.step("collecting what fits", () -> done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting"));
        same(market.shop().earnings().size(), 25, "the rest stays");
        market.owner.fill(of(Items.STONE, 64));
        market.step("no room at all", () -> refused(market.owner.stall(Action.COLLECT, 0, -1, 0), "answer.inventory_full", "collecting"));
        same(market.trade(bot, line(iron, 1, 12, 1)), TradeReason.OK, "there is room again");
        same(market.trade(bot, line(wool, 1, 14, 4)), TradeReason.OK, "also for buying");
    }

    private static void priceAfterPayingIn(Market market) {
        Bot owner = market.owner;
        Row wheat = market.buy(of(Items.WHEAT, 20), List.of(of(Items.EMERALD, 4)), of(Items.EMERALD, 40));
        same(wheat.uses(), 10, "how often");
        Row now = market.price(wheat, 20, of(Items.EMERALD, 8));
        same(now.uses(), 5, "with the higher price");
        same(now.count(), 40, "what was paid in stays");
        now = market.price(now, 20, of(Items.GOLD_INGOT, 1));
        same(now.uses(), 0, "nothing of the new price is there");
        same(now.count(), 40, "the old payment is still real");
        Bot bot = customer(market);
        bot.set(9, of(Items.WHEAT, 64));
        same(market.trade(bot, line(now, 1, 9, 20)), TradeReason.SOLD_OUT, "no gold");
        owner.player().getInventory().clearContent();
        owner.set(9, of(Items.GOLD_INGOT, 10));
        int id = now.id();
        market.step("paying in on top of the old", () -> refused(owner.stall(Action.FILL, id, -1, 0), "answer.take_out_first", "paying in"));
        market.step("removing", () -> refused(owner.stall(Action.REMOVE, id, -1, 0), "answer.take_out_first", "removing"));
        market.step("taking it back", () -> done(owner.stall(Action.TAKE_OUT, id, -1, 0), "taking out"));
        same(count(Market.of(owner), Items.EMERALD), 40L, "all of it is back");
        market.step("paying in gold", () -> done(owner.stall(Action.FILL, id, -1, 0), "paying in"));
        same(market.trade(bot, line(market.shop().row(id), 1, 9, 20)), TradeReason.OK, "for gold");
        market.price(market.shop().row(id), 20);
        market.step("without a price", () -> done(owner.stall(Action.TAKE_OUT, id, -1, 0), "taking out"));
        same(count(Market.of(owner), Items.GOLD_INGOT), 9L, "gold is back");
        done(owner.stall(Action.REMOVE, id, -1, 0), "removing");
        check(market.shop().rows().isEmpty(), "the row is still there");
    }

    // ---------------------------------------------------------------- R4

    private static void forgedTrades(Market market) {
        Row iron = market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
        Row bread = market.sell(of(Items.BREAD, 48), 1, of(Items.EMERALD, 2));
        Row wheat = market.buy(of(Items.WHEAT, 20), List.of(of(Items.EMERALD, 1)), of(Items.EMERALD, 5));
        Row noPrice = market.sell(of(Items.DIAMOND, 5), 1);
        done(run(market, "tradescope stall tier 1"), "one level");
        Bot bot = customer(market);
        bot.set(9, of(Items.GOLD_INGOT, 64)).set(10, of(Items.WHEAT, 64)).set(11, of(Items.EMERALD, 64)).set(0, of(Items.GOLD_INGOT, 7));
        List<StallTrade.Line> lines = new ArrayList<>();
        for (int bundles : new int[] {0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE, 1 << 30, 17, 4000}) {
            lines.add(line(iron, bundles, 9, 2));
            lines.add(line(iron, bundles, 9, 2 * bundles));
            if (bundles != 17) lines.add(line(bread, bundles));
        }
        for (int slot : new int[] {-1, 36, 38, 40, 99, Integer.MAX_VALUE, Integer.MIN_VALUE, 10, 20}) lines.add(line(iron, 1, slot, 2));
        for (int count : new int[] {0, -2, 1, 3, 64, Integer.MAX_VALUE, Integer.MIN_VALUE}) lines.add(line(iron, 1, 9, count));
        lines.add(line(bread, 33)); // two emeralds too few
        lines.add(line(bread, 49)); // one piece too few
        lines.add(line(iron, 1));
        lines.add(line(iron, 1, 9, 1, 9, 1, 9, 1));
        lines.add(line(iron, 40, 9, 64, 9, 16)); // the same slot twice for more than it holds
        for (long mark : new long[] {0, -1, 999, Long.MAX_VALUE, wheat.mark(), noPrice.mark()}) lines.add(line(mark, 1, 9, 2)); // a place that is locked, no price, nothing
        for (StallTrade.Line line : lines) market.step("" + line, () -> check(!bot.stallTrade(line).ok(), "accepted: " + line));
        market.step("twice the same row", () -> check(!bot.stallTrade(line(iron, 8, 9, 16), line(iron, 9, 9, 18)).ok(), "accepted"));
        market.step("no line", () -> same(bot.stallTrade(), TradeReason.NOTHING_ON_TABLE, "no line"));
        int id = bot.containerId();
        for (int revision : new int[] {-1, 1, 5}) market.step("revision", () -> same(bot.stallTrade(new StallTrade(id, revision, List.of(line(bread, 1)))), TradeReason.OUTDATED, "revision"));
        market.step("another menu", () -> { bot.packet(StallTrade.STREAM_CODEC, new StallTrade(id + 1, 0, List.of(line(bread, 1)))); bot.read(); });
        // the packets for merchants
        market.step("as at a merchant", () -> {
            bot.send(new com.drehverschluss.tradescope.network.TradeRequest(id, 0, List.of()));
            bot.send(new com.drehverschluss.tradescope.network.RerollRequest(id, 0));
            bot.selectOffer(0);
        });
        same(market.trade(bot, line(iron, 1, 0, 2)), TradeReason.OK, "a stack in the hotbar somebody has clicked");
        market.step("too far away", () -> {
            var player = bot.player();
            player.teleportTo(player.getX(), player.getY(), player.getZ() - 12);
            same(bot.stallTrade(line(bread, 1)), TradeReason.TOO_FAR, "distance");
        });
        bot.openStall(market.stall());
        market.step("spectator", () -> { bot.player().setGameMode(GameType.SPECTATOR); same(bot.stallTrade(line(bread, 1)), TradeReason.PLAYER_UNABLE, "spectator"); bot.player().setGameMode(GameType.SURVIVAL); });
        market.step("closed", () -> { int open = bot.containerId(); bot.close(); bot.packet(StallTrade.STREAM_CODEC, new StallTrade(open, 0, List.of(line(bread, 1)))); });
    }

    private static Object run(Market market, String command) {
        BlockPos pos = market.stall().getBlockPos();
        market.scene.level.getServer().getCommands().performPrefixedCommand(market.scene.level.getServer().createCommandSourceStack().withLevel(market.scene.level).withSuppressedOutput(), command + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
        return null;
    }

    private static void forgedWork(Market market) {
        Bot owner = market.owner;
        Row iron = market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
        Row wheat = market.buy(of(Items.WHEAT, 20), List.of(of(Items.EMERALD, 1)), of(Items.EMERALD, 5));
        // A customer sends everything the owner can do.
        Bot bot = customer(market);
        bot.set(9, of(Items.IRON_INGOT, 5));
        int id = bot.containerId();
        for (Action action : Action.values()) for (int row : new int[] {0, iron.id(), wheat.id()}) for (int slot : new int[] {-1, 9}) {
            market.step("a stranger: " + action, () -> bot.stall(id, action, row, slot, 5, of(Items.IRON_INGOT, 1)));
        }
        market.step("a stranger saves", () -> bot.stallSave(iron.id(), iron.mark(), NONE, 64, of(Items.DIRT, 1)));
        bot.stallText(new StallText(List.of(new StallText.Line("mine", DyeColor.RED, false, false))));
        check(market.stall().look().data().text().isEmpty() && market.stall().facing() == Direction.NORTH && market.row(0).equals(iron), "a stranger has changed something");
        check(bot.player().containerMenu instanceof StallMenu, "another window has opened");
        // The owner sends nonsense.
        owner.player().getInventory().clearContent();
        owner.set(9, of(Items.IRON_INGOT, 10)).set(10, of(Items.DIAMOND, 3)).set(40, of(Items.SHIELD, 1));
        for (int slot : new int[] {-5, 36, 40, 99, Integer.MAX_VALUE, 20}) for (Action action : new Action[] {Action.PUT, Action.FILL}) for (int row : new int[] {0, iron.id()}) {
            market.step(action + " from slot " + slot, () -> check(owner.stall(owner.containerId(), action, row, slot, 1, of(Items.IRON_INGOT, 1)) != null, "accepted"));
        }
        for (int count : new int[] {0, -1, Integer.MIN_VALUE}) market.step("count " + count, () -> check(owner.stall(Action.FILL, iron.id(), 9, count) != null, "accepted"));
        market.step("another item than the one seen", () -> refused(owner.stall(owner.containerId(), Action.PUT, 0, 10, 1, of(Items.IRON_INGOT, 1)), "answer.item_gone", "another item"));
        market.step("more than there is", () -> done(owner.stall(Action.FILL, iron.id(), 9, Integer.MAX_VALUE), "all of it"));
        same(market.row(0).count(), 58, "ten more");
        market.step("diamonds as iron", () -> refused(owner.stall(Action.FILL, iron.id(), 10, 3), "answer.nothing_to_fill", "diamonds"));
        market.step("other goods into a row that is not empty", () -> refused(owner.stall(Action.PUT, iron.id(), 10, 3), "answer.take_out_first", "diamonds"));
        market.step("goods into a row that buys", () -> refused(owner.stall(Action.PUT, wheat.id(), 10, 3), "answer.take_out_first", "diamonds"));
        market.step("a row that never was", () -> refused(owner.stall(Action.PUT, 77, 10, 3), "answer.row_gone", "row 77"));
        Row now = market.row(0);
        ItemStack tooMany = of(Items.DIAMOND_SWORD, 1);
        tooMany.setCount(5);
        ItemStack large = book(12, 900);
        Object[][] bad = {{0, new ItemStack[] {of(Items.EMERALD, 1)}}, {65, new ItemStack[] {of(Items.EMERALD, 1)}}, {-1, new ItemStack[0]}, {Integer.MAX_VALUE, new ItemStack[0]},
            {1, new ItemStack[] {of(Items.EMERALD, 1), of(Items.EMERALD, 2)}}, {1, new ItemStack[] {tooMany}}, {1, new ItemStack[] {large}}};
        for (Object[] one : bad) market.step("bad pattern", () -> refused(owner.stallSave(now.id(), now.mark(), NONE, (int) one[0], (ItemStack[]) one[1]), "answer.bad_pattern", "pattern " + one[0]));
        market.step("wanting nothing", () -> refused(owner.stallSave(0, 0, NONE, 1), "answer.bad_pattern", "nothing"));
        market.step("goods as a pattern", () -> { done(owner.stallSave(now.id(), now.mark(), of(Items.DIAMOND, 64), 4, of(Items.DIRT, 1)), "saving"); });
        check(market.row(0).item().is(Items.IRON_INGOT) && market.row(0).amount() == 4, "the goods come from the client");
        market.step("an old number", () -> refused(owner.stallSave(now.id(), now.mark(), NONE, 5, of(Items.DIRT, 1)), "answer.changed", "old"));
    }

    /** A changed client uses the slots of the merchant menu behind the window. */
    private static void vanillaSlots(Market market) {
        Row iron = market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.EMERALD, 2));
        Bot bot = customer(market);
        bot.set(9, of(Items.EMERALD, 64)).set(0, of(Items.GOLD_INGOT, 5));
        market.step("paying in the slot of the game", () -> { bot.click(3, 0, ClickType.PICKUP); bot.click(0, 0, ClickType.PICKUP); });
        for (int slot : new int[] {0, 1, 2, 3, 30, -999, 38}) for (ClickType type : ClickType.values()) for (int button = 0; button < 3; button++) {
            int b = button;
            market.step(type + " on " + slot, () -> { bot.selectOffer(0); bot.click(slot, b, type); });
        }
        market.step("closing", () -> { bot.close(); bot.tick(); });
        same(market.row(0).count(), 48, "iron");
        check(iron.equals(market.row(0)), "the row has changed");
    }

    // ---------------------------------------------------------------- R5

    private static void noRoom(Market market) {
        Row iron = market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
        Bot bot = customer(market);
        bot.fill(of(Items.STONE, 64));
        bot.set(9, of(Items.GOLD_INGOT, 3));
        same(market.trade(bot, line(iron, 1, 9, 2)), TradeReason.INVENTORY_FULL, "no room");
        bot.set(9, of(Items.GOLD_INGOT, 2));
        same(market.trade(bot, line(iron, 1, 9, 2)), TradeReason.OK, "the gold makes room");
        Bot owner = market.owner;
        owner.player().getInventory().clearContent();
        owner.fill(of(Items.STONE, 64));
        market.step("no room for the goods", () -> refused(owner.stall(Action.TAKE_OUT, iron.id(), -1, 0), "answer.inventory_full", "taking out"));
        owner.set(9, of(Items.IRON_INGOT, 60));
        market.step("room for some", () -> done(owner.stall(Action.TAKE_OUT, iron.id(), -1, 0), "taking out"));
        same(market.row(0).count(), 41, "the rest stays");
        refused(owner.stall(Action.TAKE_DOWN, 0, -1, 0), "trouble.not_empty", "taking down");
        owner.player().getInventory().clearContent();
        market.step("all of it", () -> done(owner.stall(Action.TAKE_OUT, iron.id(), -1, 0), "taking out"));
        refused(owner.stall(Action.TAKE_DOWN, 0, -1, 0), "trouble.not_empty", "taking down with earnings");
        done(owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
        owner.fill(of(Items.STONE, 64));
        refused(owner.stall(Action.TAKE_DOWN, 0, -1, 0), "trouble.inventory_full", "taking down with a full inventory");
        owner.set(20, NONE);
        done(owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down"); // a row without goods does not matter
        check(market.stall() == null && owner.item(20).is(Stalls.item) && owner.player().containerMenu == owner.player().inventoryMenu, "it is not in the inventory");
    }

    private static void endings(Market market) {
        market.scene.level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY).set(false, null);
        try {
            Row iron = market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
            Map<String, Consumer<Bot>> ways = new LinkedHashMap<>();
            ways.put("closing", Bot::close);
            ways.put("dying", bot -> {
                // Graves of other mods are not counted, so the player keeps the items if there is such a mod.
                var keep = market.scene.level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY);
                keep.set(Mods.loaded("tombstone") || Mods.loaded("quark"), null);
                bot.die();
                keep.set(false, null);
            });
            ways.put("another world", bot -> bot.player().teleportTo(bot.player().getServer().getLevel(net.minecraft.world.level.Level.NETHER), 0, 100, 0, 0, 0));
            ways.put("the menu of something else", bot -> bot.player().openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, player) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory), Component.literal("chest"))));
            ways.forEach((name, way) -> {
                Bot bot = customer(market);
                bot.set(9, of(Items.GOLD_INGOT, 40));
                StallTrade request = new StallTrade(bot.containerId(), 1, List.of(line(iron, 1, 9, 2)));
                same(market.trade(bot, line(iron, 1, 9, 2)), TradeReason.OK, "before " + name);
                market.step(name, () -> way.accept(bot));
                market.step(name + ", then a trade", () -> { bot.packet(StallTrade.STREAM_CODEC, request); bot.read(); });
                if (name.equals("dying")) bot.respawn();
                bot.player().closeContainer();
            });
            Bot gone = customer(market);
            gone.set(9, of(Items.GOLD_INGOT, 40));
            same(market.trade(gone, line(iron, 1, 9, 2)), TradeReason.OK, "before leaving");
            Map<Ledger.Kind, Long> had = Market.of(gone);
            gone.disconnect();
            gone.join();
            compare(Market.of(gone), had, "after joining again");
        } finally {
            market.scene.level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY).set(true, null);
        }
    }

    // ---------------------------------------------------------------- R6

    private static List<ItemStack> special(Market market) {
        var registries = market.scene.level.registryAccess();
        ItemStack bundle = of(Items.BUNDLE, 1), sword = of(Items.DIAMOND_SWORD, 1), pick = of(Items.IRON_PICKAXE, 1), named = of(Items.PAPER, 5);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(of(Items.EMERALD, 7), of(Items.STICK, 3))));
        sword.enchant(registries.registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS), 4);
        pick.setDamageValue(33);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Ticket"));
        return List.of(Deals.box(of(Items.DIAMOND, 9)), bundle, book(3, 40), sword, pick, named);
    }

    private static ItemStack book(int pages, int letters) {
        ItemStack book = of(Items.WRITTEN_BOOK, 1);
        java.util.Random random = new java.util.Random(pages * 1000L + letters);
        List<Filterable<Component>> text = new ArrayList<>();
        for (int i = 0; i < pages; i++) text.add(Filterable.passThrough(Component.literal(random.ints(letters, 'a', 'z' + 1).mapToObj(Character::toString).collect(java.util.stream.Collectors.joining()))));
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Book"), "Alex", 0, text, true));
        return book;
    }

    private static void itemsWithData(Market market) {
        ServerConfig.TRADE_FULL_BOXES.set(true); // here it is about the data of the items
        List<ItemStack> goods = special(market);
        for (ItemStack stack : goods) market.sell(stack.copy(), 1, of(Items.EMERALD, 1));
        Bot bot = customer(market);
        bot.set(9, of(Items.EMERALD, 64));
        for (int i = 0; i < goods.size(); i++) {
            Row row = market.row(i);
            ItemStack seen = bot.client.stallItems.get(row.mark()).copy();
            same(market.trade(bot, line(row, 1)), TradeReason.OK, "" + goods.get(i));
            check(bot.player().getInventory().items.stream().anyMatch(stack -> ItemStack.isSameItemSameComponents(stack, seen)), "not what the window has shown: " + seen);
            check(ItemStack.isSameItemSameComponents(seen, goods.get(i)), "the window has shown something else: " + seen);
        }
        // The other way round: the stall wants exactly these.
        for (Row row : List.copyOf(market.shop().rows())) {
            market.owner.player().getInventory().clearContent();
            done(market.owner.stall(Action.TAKE_OUT, row.id(), -1, 0), "taking out");
            done(market.owner.stall(Action.REMOVE, row.id(), -1, 0), "removing");
        }
        for (ItemStack stack : goods) {
            market.owner.player().getInventory().clearContent();
            Row row = market.buy(stack.copyWithCount(1), List.of(of(Items.EMERALD, 2)), of(Items.EMERALD, 2));
            int slot = java.util.stream.IntStream.range(0, 36).filter(i -> ItemStack.isSameItemSameComponents(bot.item(i), stack)).findFirst().orElseThrow();
            same(market.trade(bot, line(row, 1, slot, 1)), TradeReason.OK, "selling " + stack);
            check(market.shop().earnings().stream().anyMatch(earned -> ItemStack.isSameItemSameComponents(earned, stack)), "it is not in the earnings: " + stack);
        }
    }

    private static void onlyTheSame(Market market) {
        ItemStack plain = of(Items.DIAMOND_SWORD, 1), named = plain.copy(), worn = plain.copy(), enchanted = special(market).get(3);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Biter"));
        worn.setDamageValue(1);
        List<ItemStack> all = List.of(plain, named, worn, enchanted);
        for (ItemStack wanted : all) {
            market.owner.player().getInventory().clearContent();
            Row row = market.buy(wanted, List.of(of(Items.EMERALD, 3)), of(Items.EMERALD, 3));
            Bot bot = customer(market);
            for (ItemStack given : all) {
                if (given == wanted) continue;
                bot.set(9, given.copy());
                same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.WRONG_ITEM, given + " instead of " + wanted);
            }
            bot.set(9, wanted.copy());
            same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.OK, "the wanted one: " + wanted);
            bot.disconnect();
            done(market.owner.stall(Action.REMOVE, row.id(), -1, 0), "removing");
        }
        // Goods with other data never go onto the same pile.
        market.owner.player().getInventory().clearContent();
        ItemStack ticket = of(Items.PAPER, 5);
        ticket.set(DataComponents.CUSTOM_NAME, Component.literal("Ticket"));
        Row paper = market.sell(of(Items.PAPER, 5), 1, of(Items.EMERALD, 1));
        market.owner.set(9, ticket).set(10, of(Items.PAPER, 3));
        market.step("filling up", () -> done(market.owner.stall(Action.FILL, paper.id(), -1, 0), "filling up"));
        same(market.shop().row(paper.id()).count(), 8, "only the plain paper");
        same(market.owner.item(9).getCount(), 5, "tickets");
    }

    // ---------------------------------------------------------------- R7

    private static ItemStack fullBox(int seed) {
        List<ItemStack> books = new ArrayList<>();
        for (int i = 0; i < 27; i++) books.add(book(20 + i % 3, 700 + seed));
        ItemStack box = of(Items.SHULKER_BOX, 1);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(books));
        return box;
    }

    @SuppressWarnings("deprecation")
    private static int size(Market market, ItemStack stack) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), market.scene.level.registryAccess());
        ItemStack.STREAM_CODEC.encode(buffer, stack);
        return buffer.readableBytes();
    }

    private static void boxesOfBooks(Market market) {
        ServerConfig.TRADE_FULL_BOXES.set(true); // here it is about the data of the items
        for (int i = 0; i < 10; i++) market.sell(fullBox(i), 1, of(Items.EMERALD, 1));
        int one = size(market, market.row(0).item());
        check(one > 300_000, "that is no large box: " + one);
        // What everybody nearby gets with the chunk.
        CompoundTag tag = market.stall().getUpdateTag(market.scene.level.registryAccess());
        same(tag.getAllKeys(), java.util.Set.of("stall", "candles"), "what goes to everybody");
        var bytes = new java.io.ByteArrayOutputStream();
        try {
            NbtIo.write(tag, new java.io.DataOutputStream(bytes));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        check(bytes.size() < 4000, "the chunk packet grows: " + bytes.size());
        Bot bot = customer(market);
        same(bot.client.stallItems.size(), 10, "items the client knows");
        bot.set(9, of(Items.EMERALD, 10));
        for (int i = 0; i < 10; i++) same(market.trade(bot, line(market.row(i), 1)), TradeReason.OK, "box " + i);
        // Something that nobody could load any more is not taken.
        List<ItemStack> books = new ArrayList<>();
        for (int i = 0; i < 27; i++) books.add(book(60, 1000));
        ItemStack huge = of(Items.SHULKER_BOX, 1);
        huge.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(books));
        market.owner.set(9, huge);
        Row empty = market.row(0);
        market.step("too much data", () -> refused(market.owner.stall(Action.PUT, empty.id(), 9, 1), "answer.too_much_data", "a huge box"));
    }

    // ---------------------------------------------------------------- R8

    private static void placesAndRights(Market market) {
        Bot owner = market.owner;
        int[] places = {2, 4, 6, 8, 10};
        for (int tier = 1; tier <= 5; tier++) {
            run(market, "tradescope stall tier " + tier);
            while (market.shop().rows().size() < places[tier - 1]) {
                if (market.shop().rows().size() % 2 == 0) market.sell(of(Items.DIRT, 1), 1, of(Items.EMERALD, 1));
                else market.buy(of(Items.WHEAT, 1), List.of(of(Items.EMERALD, 1)));
            }
            owner.set(9, of(Items.DIRT, 1));
            refused(owner.stall(Action.PUT, 0, 9, 1), "answer.no_place", "too many goods on level " + tier);
            refused(owner.stallSave(0, 0, of(Items.WHEAT, 1), 1, of(Items.EMERALD, 1)), "answer.no_place", "too many wishes on level " + tier);
        }
        Bot operator = market.scene.bot(), stranger = market.scene.bot();
        var ops = operator.player().getServer().getPlayerList().getOps();
        ops.add(new ServerOpListEntry(operator.player().getGameProfile(), 4, false));
        try {
            operator.openStall(market.stall());
            check(operator.player().containerMenu instanceof StallMenu && operator.client.goods.mayKeep(), "an operator does not get the trade window");
            operator.stall(Action.KEEP, 0, -1, 0);
            check(operator.player().containerMenu instanceof StallMenu, "an operator in survival looks after the stall");
            operator.player().setGameMode(GameType.CREATIVE);
            operator.stall(Action.KEEP, 0, -1, 0);
            check(operator.player().containerMenu instanceof OwnStallMenu, "an operator in creative mode does not look after the stall");
            done(operator.stall(Action.LIGHT_OFF, 0, -1, 0), "light");
            operator.player().setGameMode(GameType.SURVIVAL);
            check(operator.stall(Action.TAKE_OUT, market.row(0).id(), -1, 0) != null, "still possible in survival");
        } finally {
            ops.remove(operator.player().getGameProfile());
        }
        stranger.openStall(market.stall());
        check(stranger.player().containerMenu instanceof StallMenu && !stranger.client.goods.mayKeep(), "a stranger");
        // Without the earnings, and not a word about rows that have no price.
        same(stranger.client.stall == null, true, "a stranger gets the view of the owner");
        market.stall().setData(market.stall().look().data().withKeeper(StallData.Keeper.NOBODY));
        stranger.tick();
        check(stranger.player().containerMenu == stranger.player().inventoryMenu, "nobody sells here any more");
        stranger.openStall(market.stall());
        check(stranger.player().containerMenu == stranger.player().inventoryMenu && stranger.client.aboveHotbar.isEmpty(), "a window without anybody");
        same(stranger.client.messages.getLast().getString(), Component.translatable("tradescope.stall.nobody_here").getString(), "message");
    }

    private static void mostStalls(Market market) {
        Bot owner = market.owner;
        var level = market.scene.level;
        List<BlockPos> others = List.of(market.main.offset(-5, 0, 0), market.main.offset(5, 0, 0), market.main.offset(0, 0, 5));
        StallData data = StallData.NEW.withOwner(owner.player().getGameProfile());
        try {
            for (BlockPos pos : others) Stalls.place(level, pos, Direction.NORTH, data);
            for (int i = 0; i < 3; i++) {
                StallEntity stall = (StallEntity) level.getBlockEntity(others.get(i));
                owner.openStall(stall);
                same(owner.client.stall.stalls().now(), i + 1, "stalls so far, empty ones do not count");
                if (i < 2) done(owner.stall(Action.SELL_MYSELF, 0, -1, 0), "stall " + (i + 2));
                else {
                    check(owner.client.stall.stalls().refusal().isPresent(), "the button gives no reason");
                    refused(owner.stall(Action.SELL_MYSELF, 0, -1, 0), "answer.too_many", "the fourth stall");
                }
            }
            level.setBlock(others.getFirst(), Blocks.AIR.defaultBlockState(), 3); // however it goes
            done(owner.stall(Action.SELL_MYSELF, 0, -1, 0), "one is gone");
            ServerConfig.STALL_MOST.set(-1);
            Stalls.place(level, others.getFirst(), Direction.NORTH, data);
            owner.openStall((StallEntity) level.getBlockEntity(others.getFirst()));
            done(owner.stall(Action.SELL_MYSELF, 0, -1, 0), "no limit");
        } finally {
            ServerConfig.STALL_MOST.set(3);
            for (BlockPos pos : others) if (level.getBlockEntity(pos) instanceof StallEntity) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    // ---------------------------------------------------------------- R9

    private static void nothingInTheItem(Market market) {
        market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
        market.buy(of(Items.WHEAT, 20), List.of(of(Items.EMERALD, 1)), of(Items.EMERALD, 5));
        StallEntity stall = market.stall();
        ItemStack picked = scenePick(market), withData = picked.copy();
        // What the client does with Ctrl and the middle button. It only knows what it was sent.
        StallEntity client = new StallEntity(stall.getBlockPos(), stall.getBlockState());
        client.loadWithComponents(stall.getUpdateTag(market.scene.level.registryAccess()), market.scene.level.registryAccess());
        client.saveToItem(withData, market.scene.level.registryAccess());
        for (ItemStack stack : new ItemStack[] {picked, withData}) {
            String saved = stack.save(market.scene.level.registryAccess()).toString();
            check(!saved.contains("iron_ingot") && !saved.contains("emerald") && !saved.contains("wheat"), "goods in the item: " + saved);
            check(stack.get(StallData.COMPONENT).keeper() == StallData.Keeper.NOBODY, "somebody stands in the item");
        }
        // Even an item with everything in it does not bring goods into the world.
        ItemStack forged = Stalls.toItem(stall.look().data());
        stall.saveToItem(forged, market.scene.level.registryAccess());
        command(market, "setblock %s air");
        market.scene.clearGround();
        ServerPlayer player = market.owner.player();
        player.teleportTo(market.scene.level, market.main.getX() + 0.5, market.main.getY(), market.main.getZ() - 2.5, 0, 30);
        player.setItemInHand(InteractionHand.MAIN_HAND, forged);
        player.gameMode.useItemOn(player, player.level(), forged, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atBottomCenterOf(market.main), Direction.UP, market.main.below(), false));
        check(market.stall() != null && market.stall().isEmpty() && market.stall().shop().rows().isEmpty(), "goods out of an item");
        same(market.stall().look().data().keeper(), StallData.Keeper.NOBODY, "a new stall is empty");
    }

    private static ItemStack scenePick(Market market) {
        return Stalls.block.getCloneItemStack(market.scene.level, market.main, market.scene.level.getBlockState(market.main));
    }

    private static void noAutomation(Market market) {
        market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
        for (BlockPos pos : BlockPos.betweenClosed(market.main.offset(-1, 0, 0), market.main.offset(1, 4, 1))) {
            for (Direction side : Direction.values()) check(market.scene.level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side) == null, "a pipe finds something at " + pos);
            check(market.scene.level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null) == null, "a pipe finds something at " + pos);
            check(net.minecraft.world.level.block.entity.HopperBlockEntity.getContainerAt(market.scene.level, pos) == null, "a hopper finds something at " + pos);
            check(!market.scene.level.getBlockState(pos).hasAnalogOutputSignal(), "a comparator sees something");
        }
    }

    private static void savedAndLoaded(Market market) {
        ServerConfig.TRADE_FULL_BOXES.set(true); // here it is about the data of the items
        for (ItemStack stack : special(market)) market.sell(stack.copy(), 1, of(Items.EMERALD, 1), of(Items.GOLD_INGOT, 2));
        market.buy(of(Items.WHEAT, 20), List.of(of(Items.EMERALD, 1), of(Items.STICK, 2)), of(Items.EMERALD, 5), of(Items.STICK, 9));
        Bot bot = customer(market);
        bot.set(9, of(Items.EMERALD, 5)).set(10, of(Items.GOLD_INGOT, 9));
        same(market.trade(bot, line(market.row(0), 1, 10, 2)), TradeReason.OK, "a box");
        StallEntity stall = market.stall();
        var registries = market.scene.level.registryAccess();
        CompoundTag tag = CopyTests.saved(stall);
        StallEntity again = (StallEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(stall.getBlockPos(), stall.getBlockState(), tag, registries);
        compare(Market.of(again), Market.of(stall), "loaded again");
        for (int i = 0; i < stall.shop().rows().size(); i++) {
            Row before = stall.shop().rows().get(i), now = again.shop().rows().get(i);
            check(before.id() == now.id() && before.buys() == now.buys() && before.amount() == now.amount() && ItemStack.isSameItemSameComponents(before.item(), now.item()) && ItemStack.listMatches(before.price(), now.price()), "row " + i + ": " + now);
        }
        same(again.look(), stall.look(), "look");
        same(again.progress(), stall.progress(), "progress");
        // A mod is gone: a price that has lost one part is no price any more, nothing is sold too cheap.
        tag.getCompound("shop").getList("rows", 10).getCompound(1).getList("price", 10).getCompound(1).putString("id", "gone:item");
        StallEntity damaged = (StallEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(stall.getBlockPos(), stall.getBlockState(), tag, registries);
        check(damaged.shop().rows().get(1).price().isEmpty() && damaged.shop().rows().get(1).count() == 1, "cheaper than before: " + damaged.shop().rows().get(1));
    }

    // ---------------------------------------------------------------- R10, R11

    private static void keepsProgress(Market market) {
        Bot owner = market.owner;
        StallText text = new StallText(List.of(new StallText.Line("Alex's Waren", DyeColor.YELLOW, true, false), StallText.Line.EMPTY, new StallText.Line("Bis bald!", DyeColor.CYAN, false, true)));
        done(owner.stallText(text), "the text");
        done(owner.stall(Action.LIGHT_ON, 0, -1, 0), "light");
        same(owner.client.stall.data().text(), text, "text");
        Mods.call(market.stall(), "setProgress", new StallProgress(4, 199));
        for (int i = 0; i < 4; i++) done(owner.stall(Action.TURN, 0, -1, 0), "turning");
        same(market.stall().progress(), new StallProgress(4, 199), "after turning");
        done(owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down");
        ItemStack item = owner.player().getInventory().items.stream().filter(stack -> stack.is(Stalls.item)).findFirst().orElseThrow();
        ServerPlayer player = owner.player();
        player.teleportTo(market.scene.level, market.main.getX() + 0.5, market.main.getY(), market.main.getZ() - 2.5, 0, 30);
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        player.gameMode.useItemOn(player, player.level(), item, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atBottomCenterOf(market.main), Direction.UP, market.main.below(), false));
        StallEntity stall = market.stall();
        same(stall.progress(), new StallProgress(4, 199), "experience after placing it again");
        same(stall.look().data(), StallData.NEW.withTier(4).withLight(StallData.Light.ON).withText(text).withOwner(player.getGameProfile()), "look after placing it again");
        // With a merchant behind the counter the stall shows another level, and the own one waits.
        stall.setData(stall.look().data().withKeeper(StallData.Keeper.MERCHANT).withTier(2));
        same(stall.progress(), new StallProgress(4, 199), "with a merchant");
        stall.setData(stall.look().data().withKeeper(StallData.Keeper.NOBODY));
        same(stall.look().data().tier(), 4, "the merchant has left");
        same(stall.progress(), new StallProgress(4, 199), "the merchant has left");
        // From the creative menu or by command: the level begins with its own experience.
        stall.setData(stall.look().data().withTier(3));
        same(stall.progress(), new StallProgress(3, 70), "another level");
    }

    // ---------------------------------------------------------------- R12: experience

    /** Gives the customer what is needed and trades once. */
    private static void tradeOnce(Market market, Bot bot, Row row, int bundles) {
        bot.set(9, of(Items.EMERALD, 64));
        same(market.trade(bot, line(row, bundles)), TradeReason.OK, "a trade");
    }

    private static void experience(Market market) {
        Row dirt = market.sell(of(Items.DIRT, 64), 1, of(Items.EMERALD, 1)), stone = market.sell(of(Items.STONE, 64), 1, of(Items.EMERALD, 1));
        Bot bot = customer(market), other = customer(market);
        tradeOnce(market, bot, dirt, 1);
        same(market.stall().progress().experience(), 2, "one small trade");
        tradeOnce(market, bot, dirt, 30);
        same(market.stall().progress().experience(), 4, "a large one brings the same");
        bot.set(9, of(Items.EMERALD, 64));
        same(market.trade(bot, line(dirt, 1), line(stone, 1)), TradeReason.OK, "two rows at once");
        same(market.stall().progress().experience(), 6, "two rows in one trade are one trade");
        same(market.trade(bot, line(dirt, 60)), TradeReason.NOT_ENOUGH_STOCK, "refused");
        same(market.stall().progress().experience(), 6, "a refused trade brings nothing");
        Mods.call(market.stall(), "traded", market.owner.player());
        same(market.stall().progress().experience(), 6, "the owner never brings any");
        ServerConfig.STALL_EXPERIENCE_PER_TRADE.set(1);
        ServerConfig.STALL_TRADES_PER_CUSTOMER.set(4);
        try {
            tradeOnce(market, bot, dirt, 1);
            tradeOnce(market, bot, dirt, 1);
            same(market.stall().progress().experience(), 7, "only four trades of the same customer");
            tradeOnce(market, other, dirt, 1);
            same(market.stall().progress().experience(), 8, "another customer");
            // The next day
            long now = market.scene.level.getGameTime();
            set(market, new StallProgress(1, 8, List.of(new StallProgress.Customer(bot.player().getUUID(), now - StallProgress.DAY + 1, 4), new StallProgress.Customer(other.player().getUUID(), now - StallProgress.DAY, 4),
                new StallProgress.Customer(java.util.UUID.randomUUID(), now - 90_000, 1), new StallProgress.Customer(java.util.UUID.randomUUID(), now + 50, 1))));
            tradeOnce(market, bot, dirt, 1);
            same(market.stall().progress().experience(), 8, "one tick is missing");
            tradeOnce(market, other, dirt, 1);
            same(market.stall().progress().experience(), 9, "a day later");
            same(market.stall().progress().customers().stream().map(StallProgress.Customer::id).toList(), List.of(bot.player().getUUID(), other.player().getUUID()), "what is over is not kept");
            ServerConfig.STALL_TRADES_PER_CUSTOMER.set(-1);
            tradeOnce(market, bot, dirt, 1);
            same(market.stall().progress(), new StallProgress(2, 10, market.stall().progress().customers()), "without a limit, and the next level");
        } finally {
            ServerConfig.STALL_EXPERIENCE_PER_TRADE.set(2);
            ServerConfig.STALL_TRADES_PER_CUSTOMER.set(5);
        }
        // All thresholds are those of a villager. A level never goes down.
        for (int[] one : new int[][] {{2, 69, 3}, {3, 149, 4}, {4, 249, 5}}) {
            set(market, new StallProgress(one[0], one[1]));
            market.stall().setData(market.stall().look().data().withTier(one[0]));
            set(market, new StallProgress(one[0], one[1]));
            tradeOnce(market, bot, stone, 1);
            same(market.stall().look().data().tier(), one[2], "level after " + one[1]);
        }
        tradeOnce(market, bot, stone, 1);
        check(market.stall().progress().tier() == 5 && market.stall().progress().customers().isEmpty(), "the highest level: " + market.stall().progress());
        ServerConfig.STALL_EXPERIENCE.set(List.of(1000, 2000, 3000, 4000));
        try {
            tradeOnce(market, bot, stone, 1);
            same(market.stall().look().data().tier(), 5, "other settings take no level away");
        } finally {
            ServerConfig.STALL_EXPERIENCE.set(List.of(10, 70, 150, 250));
        }
    }

    private static void set(Market market, StallProgress progress) {
        Mods.call(market.stall(), "setProgress", progress);
    }

    private static void placeAgain(Market market, ItemStack item) {
        ServerPlayer player = market.owner.player();
        player.teleportTo(market.scene.level, market.main.getX() + 0.5, market.main.getY(), market.main.getZ() - 2.5, 0, 30);
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        player.gameMode.useItemOn(player, player.level(), item, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atBottomCenterOf(market.main), Direction.UP, market.main.below(), false));
    }

    /** Taking the stall down and placing it again does not start the day of a customer again, and nobody else gets to know who has bought there. */
    private static void counter(Market market) {
        Row dirt = market.sell(of(Items.DIRT, 64), 1, of(Items.EMERALD, 1));
        Bot bot = customer(market);
        ServerConfig.STALL_EXPERIENCE_PER_TRADE.set(1);
        try {
            for (int i = 0; i < 5; i++) tradeOnce(market, bot, dirt, 1);
            StallProgress full = market.stall().progress();
            same(full.customers().getFirst().trades(), 5, "trades");
            done(market.owner.stall(Action.TURN, 0, -1, 0), "turning");
            same(market.stall().progress(), full, "after turning");
            String id = bot.player().getUUID().toString(), ints = "" + net.minecraft.core.UUIDUtil.uuidToIntArray(bot.player().getUUID())[0];
            var registries = market.scene.level.registryAccess();
            check(CopyTests.saved(market.stall()).toString().contains(ints), "it is not saved at all: " + ints);
            String everybody = market.stall().getUpdateTag(registries).toString();
            check(!everybody.contains(ints) && !everybody.contains(id), "everybody nearby gets to know the customers");
            market.owner.player().getInventory().clearContent();
            done(market.owner.stall(Action.TAKE_OUT, dirt.id(), -1, 0), "taking out");
            done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
            done(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down");
            ItemStack item = market.owner.player().getInventory().items.stream().filter(stack -> stack.is(Stalls.item)).findFirst().orElseThrow();
            same(item.get(StallProgress.COMPONENT), full, "in the item");
            RegistryFriendlyByteBuf buffer = buffer(market);
            ItemStack.STREAM_CODEC.encode(buffer, item);
            ItemStack seen = ItemStack.STREAM_CODEC.decode(buffer);
            same(seen.get(StallProgress.COMPONENT), new StallProgress(full.tier(), full.experience()), "what clients see of an item");
            List<Component> tooltip = new ArrayList<>();
            item.getItem().appendHoverText(item, net.minecraft.world.item.Item.TooltipContext.EMPTY, tooltip, net.minecraft.world.item.TooltipFlag.ADVANCED);
            check(tooltip.stream().noneMatch(text -> text.getString().contains(id) || text.getString().contains(bot.player().getScoreboardName())), "customers in the tooltip: " + tooltip);
            placeAgain(market, item);
            same(market.stall().progress(), full, "placed again");
            market.owner.openStall(market.stall());
            done(market.owner.stall(Action.SELL_MYSELF, 0, -1, 0), "selling again");
            Row again = market.sell(of(Items.DIRT, 64), 1, of(Items.EMERALD, 1));
            bot.openStall(market.stall());
            tradeOnce(market, bot, again, 1);
            same(market.stall().progress().experience(), full.experience(), "the sixth trade of the day");
        } finally {
            ServerConfig.STALL_EXPERIENCE_PER_TRADE.set(2);
        }
    }

    @SuppressWarnings("deprecation")
    private static RegistryFriendlyByteBuf buffer(Market market) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), market.scene.level.registryAccess());
    }

    private static void levelUp(Market market) {
        Row dirt = market.sell(of(Items.DIRT, 64), 1, of(Items.EMERALD, 1)), stone = market.sell(of(Items.STONE, 64), 1, of(Items.EMERALD, 1));
        Bot bot = customer(market), other = customer(market);
        market.owner.set(9, of(Items.GRAVEL, 5));
        refused(market.owner.stall(Action.PUT, 0, 9, 5), "answer.no_place", "a third row on level 1");
        set(market, new StallProgress(1, 8));
        market.owner.tick();
        other.tick();
        int menu = other.containerId();
        StallTrade seen = new StallTrade(menu, 0, List.of(line(stone, 1)));
        tradeOnce(market, bot, dirt, 1);
        same(market.stall().look().data().tier(), 2, "level");
        market.owner.tick();
        other.tick();
        same(market.owner.client.stall.level().tier(), 2, "the owner sees it at once");
        same(market.owner.client.stall.level().places().get(1), 4, "places");
        check(other.player().containerMenu instanceof StallMenu && other.containerId() == menu, "the window of the other customer has closed");
        other.set(9, of(Items.EMERALD, 5));
        same(other.stallTrade(seen), TradeReason.OK, "what was on the table still works");
        done(market.owner.stall(Action.PUT, 0, 9, 5), "a third row");
        market.rules("level 2");
        same(market.stall().shop().rows().size(), 3, "rows");
    }

    /** Whoever stands in the room of the stall on one level stands free on the next one. */
    private static void nobodyStuck(Market market) {
        Bot bot = market.scene.bot();
        var level = market.scene.level;
        var room = com.drehverschluss.tradescope.stall.StallSpace.room(market.main, Direction.NORTH);
        int moved = 0;
        // These tests run millions of blocks away, where a box that only touches another one overlaps by a rounding error.
        for (int tier = 1; tier < 5; tier++) for (double x = room.minX - 0.2; x <= room.maxX + 0.2; x += 0.3) for (double z = room.minZ - 0.2; z <= room.maxZ + 0.2; z += 0.3) for (double y : new double[] {0, 1.05}) {
            int now = tier;
            market.stall().setData(market.stall().look().data().withTier(now));
            ServerPlayer player = bot.player();
            player.teleportTo(level, x, market.main.getY() + y, z, 0, 0);
            if (!level.noCollision(player)) continue; // nobody can stand there
            market.stall().setData(market.stall().look().data().withTier(now + 1));
            if (player.getX() != x || player.getZ() != z) moved++;
            check(level.noCollision(player, player.getBoundingBox().deflate(0.001)), "stuck on level " + (now + 1) + " at " + (x - market.main.getX()) + ", " + y + ", " + (z - market.main.getZ()));
            check(player.position().distanceTo(new net.minecraft.world.phys.Vec3(x, market.main.getY() + y, z)) < 4, "moved too far");
        }
        check(moved > 20, "nobody was in the way, that proves nothing: " + moved);
        // Between walls there is only the way up.
        market.stall().setData(market.stall().look().data().withTier(1));
        for (int x = -2; x <= 2; x++) for (int z = -1; z <= 2; z++) if (x == -2 || x == 2 || z == -1 || z == 2) for (int y = 0; y < 5; y++) level.setBlock(market.main.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2);
        int between = 0;
        for (double x = room.minX + 0.35; x < room.maxX - 0.3; x += 0.2) for (double z = room.minZ + 0.35; z < room.maxZ - 0.3; z += 0.2) for (double y : new double[] {0, 1.05}) {
            market.stall().setData(market.stall().look().data().withTier(1));
            bot.player().teleportTo(level, x, market.main.getY() + y, z, 0, 0);
            if (!level.noCollision(bot.player())) continue;
            between++;
            for (int tier = 2; tier <= 5; tier++) {
                market.stall().setData(market.stall().look().data().withTier(tier));
                check(level.noCollision(bot.player(), bot.player().getBoundingBox().deflate(0.001)), "stuck between walls on level " + tier);
            }
        }
        check(between > 3, "nobody fits between the walls, that proves nothing");
    }

    // ---------------------------------------------------------------- R13: limits, commands

    private static void limits(Market market) {
        var server = market.scene.level.getServer();
        Bot owner = market.owner;
        java.util.UUID id = owner.player().getUUID();
        var list = com.drehverschluss.tradescope.stall.StallList.of(server);
        String name = "@a[name=" + owner.player().getScoreboardName() + "]"; // this server has no list of known names, see StallWireServer for players who are offline
        check(net.neoforged.neoforge.server.permission.PermissionAPI.getRegisteredNodes().stream().anyMatch(node -> node.getNodeName().equals("tradescope.stalls.max")), "the permission is not registered");
        BlockPos second = market.main.offset(5, 0, 0);
        try {
            same(most(market), 3, "the setting");
            ServerConfig.STALL_MOST.set(1);
            Stalls.place(market.scene.level, second, Direction.NORTH, StallData.NEW.withOwner(owner.player().getGameProfile()));
            StallEntity stall = (StallEntity) market.scene.level.getBlockEntity(second);
            owner.openStall(stall);
            refused(owner.stall(Action.SELL_MYSELF, 0, -1, 0), "answer.one_already", "the second one");
            ServerConfig.STALL_LIMIT_HINT.set("More stalls through quests.");
            check(owner.stall(Action.SELL_MYSELF, 0, -1, 0).getString().endsWith(" More stalls through quests."), "the text of the server is missing");
            run(server, "tradescope stalls add " + name + " 2");
            owner.read();
            same(owner.client.stall.stalls().most(), 3, "the open window shows it at once");
            same(most(market), 3, "one and two extra");
            done(owner.stall(Action.SELL_MYSELF, 0, -1, 0), "now it is possible");
            run(server, "tradescope stalls add " + name + " -5");
            same(list.extra(id), 0, "never below none");
            // Both go on, only a third one is not possible.
            Bot bot = customer(market);
            owner.openStall(market.stall());
            Row dirt = market.sell(of(Items.DIRT, 64), 1, of(Items.EMERALD, 1));
            bot.openStall(market.stall());
            tradeOnce(market, bot, dirt, 1);
            run(server, "tradescope stalls set " + name + " 7");
            same(most(market), 8, "set");
            owner.run("tradescope stalls set " + name + " 9");
            same(list.extra(id), 7, "a player without rights");
            var tag = list.save(new CompoundTag(), market.scene.level.registryAccess());
            check(tag.toString().contains("extra:7"), "not saved: " + tag);
            ServerConfig.STALL_MOST.set(-1);
            same(most(market), -1, "without a limit extra ones do not matter");
            run(server, "tradescope stalls reset " + name);
            same(list.extra(id), 0, "reset");
        } finally {
            ServerConfig.STALL_MOST.set(3);
            ServerConfig.STALL_LIMIT_HINT.set("");
            list.setExtra(id, 0);
            if (market.scene.level.getBlockEntity(second) instanceof StallEntity) market.scene.level.setBlock(second, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static int most(Market market) {
        return com.drehverschluss.tradescope.stall.StallList.most(market.scene.level.getServer(), market.owner.player().getUUID());
    }

    private static void run(net.minecraft.server.MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    private static void commands(Market market) {
        Bot operator = market.scene.bot(), stranger = market.scene.bot();
        market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
        done(market.owner.stallText(new StallText(List.of(plain("Rude words")))), "text");
        run(market, "tradescope stall text reset");
        check(market.stall().look().data().text().isEmpty(), "the text is still there");
        // Nothing gets out of reach by a command.
        for (String command : new String[] {"keeper nobody", "keeper merchant", "form tradescope:gambler"}) market.step(command, () -> run(market, "tradescope stall " + command));
        same(market.stall().seller(), market.owner.player().getUUID(), "the owner still sells");
        BlockPos front = market.main;
        var ops = operator.player().getServer().getPlayerList().getOps();
        ops.add(new ServerOpListEntry(operator.player().getGameProfile(), 4, false));
        try {
            market.step("remove", () -> operator.run("tradescope stall remove " + front.getX() + " " + front.getY() + " " + front.getZ()));
            check(market.stall() != null, "a stall with goods is gone");
            Object[][] cases = {{market.owner, "how_to_take_down"}, {operator, "how_to_take_down.operator"}, {stranger, "trouble.not_yours"}};
            for (Object[] one : cases) {
                Bot bot = (Bot) one[0];
                bot.read();
                bot.client.messages.clear();
                Stalls.tellHitter(bot.player(), market.stall());
                bot.read();
                refused(bot.client.messages.getLast(), (String) one[1], "what " + bot.player().getScoreboardName() + " reads after hitting it");
                check(bot.client.aboveHotbar.isEmpty(), "text above the hotbar");
            }
        } finally {
            ops.remove(operator.player().getGameProfile());
        }
    }

    // ---------------------------------------------------------------- R14: /clone and others

    private static final int UP = 8;

    static void fillStall(Market market) {
        ServerConfig.TRADE_FULL_BOXES.set(true); // here it is about the data of the items
        market.sell(of(Items.IRON_INGOT, 48), 3, of(Items.GOLD_INGOT, 2));
        market.sell(special(market).getFirst().copy(), 1, of(Items.EMERALD, 9));
        market.buy(of(Items.WHEAT, 20), List.of(of(Items.EMERALD, 1)), of(Items.EMERALD, 5));
        Bot bot = customer(market);
        bot.set(9, of(Items.GOLD_INGOT, 2));
        same(market.trade(bot, line(market.row(0), 1, 9, 2)), TradeReason.OK, "something earned");
        bot.close();
    }

    private static String box(BlockPos main, int fromY, int toY) {
        return (main.getX() - 1) + " " + (main.getY() + fromY) + " " + main.getZ() + " " + (main.getX() + 1) + " " + (main.getY() + toY) + " " + (main.getZ() + 1);
    }

    private static void cloneTo(Market market, BlockPos to, String how) {
        String command = "clone " + box(market.main, 0, 4) + " " + (to.getX() - 1) + " " + to.getY() + " " + to.getZ() + " " + how;
        market.scene.level.getServer().getCommands().performPrefixedCommand(market.scene.level.getServer().createCommandSourceStack().withLevel(market.scene.level).withSuppressedOutput(), command);
    }

    private static StallEntity at(Market market, BlockPos pos) {
        return market.scene.level.getBlockEntity(pos) instanceof StallEntity stall ? stall : null;
    }

    private static void remove(Market market, BlockPos pos) {
        if (at(market, pos) != null) market.scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        market.scene.clearGround();
    }

    /** At the old place nothing is left, at the new one stands the stall with everything in it, once. */
    private static void clone(Market market, String how) {
        fillStall(market);
        var before = Market.of(market.stall());
        Bot open = customer(market);
        StallTrade seen = new StallTrade(open.containerId(), 0, List.of(line(market.row(0), 1, 9, 2)));
        open.set(9, of(Items.GOLD_INGOT, 2));
        BlockPos to = market.main.above(UP);
        var server = market.scene.level.getServer();
        try {
            cloneTo(market, to, how);
            check(at(market, market.main) == null && StallTests.parts(market.scene.level, market.main.below(4)) == 0, "something is left at the old place");
            check(market.scene.ground().isEmpty(), "something lies on the ground: " + market.scene.ground().stream().map(net.minecraft.world.entity.item.ItemEntity::getItem).toList());
            check(at(market, to) != null, "nothing at the new place");
            compare(Market.of(at(market, to)), before, "what lies in it");
            same(open.stallTrade(seen), TradeReason.TRADER_GONE, "the window of the old place");
            compare(Market.of(at(market, to)), before, "after a trade at the old place");
            same(com.drehverschluss.tradescope.stall.StallList.of(server).count(server, market.owner.player().getUUID()), 1, "stalls of the owner");
            // It works at the new place.
            Bot bot = market.scene.bot();
            bot.player().teleportTo(market.scene.level, to.getX() + 0.5, to.getY(), to.getZ() - 1.5, 0, 0);
            bot.use(to.above());
            check(bot.player().containerMenu instanceof StallMenu, "it does not open");
        } finally {
            remove(market, to);
        }
    }

    private static void cloneOverItself(Market market) {
        fillStall(market);
        var before = Market.of(market.stall());
        BlockPos to = market.main.above(1);
        try {
            cloneTo(market, to, "replace move"); // not allowed without force
            check(market.stall() != null, "gone");
            cloneTo(market, to, "replace force");
            market.scene.clearGround();
        } finally {
            remove(market, to);
            remove(market, market.main);
        }
        check(before.size() > 3, "nothing in it");
    }

    private static void cloneCopy(Market market) {
        fillStall(market);
        var before = Market.of(market.stall());
        BlockPos to = market.main.above(UP);
        var server = market.scene.level.getServer();
        try {
            cloneTo(market, to, "replace normal");
            compare(Market.of(market.stall()), before, "the original");
            StallEntity copy = at(market, to);
            check(copy.isEmpty() && copy.shop().rows().isEmpty(), "the copy has something in it");
            same(copy.look().data(), StallData.NEW.withTier(3), "an operator copies form and level, but no owner");
            same(copy.progress(), StallProgress.start(3), "progress of the copy");
            check(market.scene.ground().isEmpty(), "something lies on the ground");
            same(com.drehverschluss.tradescope.stall.StallList.of(server).count(server, market.owner.player().getUUID()), 1, "the copy belongs to nobody");
        } finally {
            remove(market, to);
        }
        same(com.drehverschluss.tradescope.stall.StallList.of(server).count(server, market.owner.player().getUUID()), 1, "without the copy");
    }

    private static void cloneOverAnother(Market market) {
        fillStall(market);
        var before = Market.of(market.stall());
        for (String how : new String[] {"replace normal", "replace move"}) {
            BlockPos to = market.main.above(UP);
            StallEntity other = Stalls.place(market.scene.level, to, Direction.NORTH, StallData.NEW.withOwner(market.owner.player().getGameProfile()).withKeeper(StallData.Keeper.OWNER));
            Mods.call(other.shop(), "add", false, of(Items.COAL, 1), 1, List.of(of(Items.EMERALD, 1)), List.of(of(Items.COAL, 33)));
            try {
                cloneTo(market, to, how);
                compare(Market.of(at(market, to)), how.endsWith("move") ? before : java.util.Map.of(), how + ": the stall on top");
                same(market.scene.ground().stream().map(entity -> entity.getItem().is(Stalls.item) ? "stall" : entity.getItem().toString()).sorted().toList(), List.of("33 minecraft:coal", "stall"), how + ": what falls down of the other one");
            } finally {
                remove(market, to);
            }
        }
    }

    /** Only the upper half moves: without the main part nothing was copied, so the stall falls down with everything in it. */
    private static void clonePart(Market market) {
        fillStall(market);
        var before = Market.of(market.stall());
        BlockPos to = market.main.above(UP);
        try {
            market.scene.level.getServer().getCommands().performPrefixedCommand(market.scene.level.getServer().createCommandSourceStack().withLevel(market.scene.level).withSuppressedOutput(),
                "clone " + box(market.main, 2, 4) + " " + (to.getX() - 1) + " " + to.getY() + " " + to.getZ() + " replace move");
            check(market.stall() == null, "it still stands");
            java.util.Map<Ledger.Kind, Long> ground = new java.util.HashMap<>();
            market.scene.ground().forEach(entity -> { if (!entity.getItem().is(Stalls.item)) Market.add(ground, entity.getItem(), entity.getItem().getCount()); });
            compare(ground, before, "on the ground");
            same(StallTests.dropped(market.scene.level, market.main).size(), 1, "stalls on the ground");
        } finally {
            for (BlockPos pos : BlockPos.betweenClosed(to.offset(-1, 0, 0), to.offset(1, 4, 1))) market.scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            market.scene.clearGround();
        }
    }

    private static void structure(Market market) {
        fillStall(market);
        var level = market.scene.level;
        var before = Market.of(market.stall());
        market.step("/data", () -> {
            String at = market.main.getX() + " " + market.main.getY() + " " + market.main.getZ();
            level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withLevel(level).withSuppressedOutput(), "data get block " + at);
            level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withLevel(level).withSuppressedOutput(), "data merge block " + at + " {candles:1b}");
        });
        compare(Market.of(market.stall()), before, "after /data");
        var template = new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate();
        template.fillFromWorld(level, market.main.offset(-1, 0, 0), new net.minecraft.core.Vec3i(3, 5, 2), false, null);
        market.scene.clearGround();
        // The structure is an empty copy. What stood there falls down once.
        template.placeInWorld(level, market.main.offset(-1, 0, 0), market.main.offset(-1, 0, 0), new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(), level.getRandom(), 2);
        java.util.Map<Ledger.Kind, Long> ground = new java.util.HashMap<>();
        market.scene.ground().forEach(entity -> { if (!entity.getItem().is(Stalls.item)) Market.add(ground, entity.getItem(), entity.getItem().getCount()); });
        compare(ground, before, "what stood there before");
        check(market.stall().isEmpty(), "the copy has something in it");
    }

    private static void notSavable(Market market) {
        ServerConfig.TRADE_FULL_BOXES.set(true); // here it is about the data of the items
        ItemStack book = of(Items.WRITTEN_BOOK, 1);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Too long"), "Me", 0, List.of(Filterable.passThrough(Component.literal("x".repeat(40_000)))), true));
        check(ItemStack.CODEC.encodeStart(market.scene.level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), book).isError(), "this item can be saved, it proves nothing");
        for (ItemStack bad : List.of(book, Deals.box(book))) {
            market.owner.set(9, bad.copy());
            market.step("an item that cannot be saved", () -> refused(market.owner.stall(Action.PUT, 0, 9, 1), "answer.not_savable", "putting it in"));
            check(ItemStack.isSameItemSameComponents(market.owner.item(9), bad), "it is gone from the inventory");
        }
        check(market.shop().rows().isEmpty(), "it lies in the stall");
    }

    private static StallText.Line plain(String text) {
        return new StallText.Line(text, DyeColor.WHITE, false, false);
    }

    private static void text(Market market) {
        Bot owner = market.owner;
        Object[][] cases = {{"§cRot§r", "cRotr"}, {"a\nb\tc\u0000", "abc"}, {"😀 Hallo", "😀 Hallo"}, {"\u202Eabc\u202C", "abc"}, {"   ", ""}, {"x".repeat(64), "x".repeat(64)}, {"漢字", "漢字"}};
        for (Object[] one : cases) {
            done(owner.stallText(new StallText(List.of(plain("first"), plain((String) one[0])))), "text " + one[0]);
            same(market.stall().look().data().text().line(1).text(), one[1], "text " + one[0]);
        }
        done(owner.stallText(new StallText(List.of(plain("  "), plain("")))), "nothing");
        same(market.stall().look().data().text(), StallText.EMPTY, "without a letter it is the usual text again");
        for (List<StallText.Line> lines : List.of(List.of(plain("x".repeat(65))), java.util.Collections.nCopies(5, plain("x")))) {
            try {
                owner.stallText(new StallText(lines));
                Scene.fail("too much text was accepted");
            } catch (io.netty.handler.codec.EncoderException | io.netty.handler.codec.DecoderException | IllegalArgumentException e) {
                // such a packet never arrives
            }
        }
        check(market.stall().look().data().text().isEmpty(), "too much text");
        same(new StallText(List.of(plain(""), plain("a"), plain(""), plain("b"))).shown().size(), 3, "an empty line in between stays");
    }
}
