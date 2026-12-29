package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.compare;
import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.stall.StallGoods;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.network.stall.StallTemplate;
import com.drehverschluss.tradescope.network.stall.StallTrade;
import com.drehverschluss.tradescope.server.Brake;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallTemplates;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.StallFilters;
import com.drehverschluss.tradescope.wanted.Template;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;

/** Buying with conditions at the stall of a player: every piece is another item, any player can send conditions, and what is possible depends on the level of the stall. */
final class StallWishTests {
    private static final String BOWS = "{'match':'#tradescope:groups/bows','with':{'durability':100}}", PICKS = "{'match':'#tradescope:groups/pickaxes'}", LEVELED = "{'match':'#tradescope:groups/swords'}";

    private StallWishTests() {}

    static void register() {
        add("ask1_trade", 3, StallWishTests::trade);
        add("ask1_three_different_ones_for_one_thing", 3, StallWishTests::three);
        add("ask1_exact_rows_stay_as_they_are", 3, StallWishTests::exact);
        add("ask2_new_number_for_every_change", 5, StallWishTests::marks);
        add("ask2_owner_changes_while_somebody_trades", 5, StallWishTests::changing);
        add("ask3_every_piece_is_checked", 3, StallWishTests::pieces);
        add("ask3_last_payment_for_two", 3, StallWishTests::lastPayment);
        add("ask3_boxes_and_money", 5, StallWishTests::boxes);
        add("ask4_room", 3, StallWishTests::room);
        add("ask5_mod_is_gone", 5, StallWishTests::gone);
        add("ask5_every_kind_of_row", 5, StallWishTests::everyRow);
        add("ask5_earnings", 5, StallWishTests::lostEarnings);
        add("ask5_lost_things_move", 5, StallWishTests::lostMoves);
        add("ask5_turn_clone_take_down", 3, StallWishTests::moving);
        add("ask7_durability", 3, StallWishTests::durability);
        add("ask9_what_the_client_gets", 3, StallWishTests::client);
        add("ask10_forged_conditions", 5, StallWishTests::forged);
        add("ask10_brake", 5, StallWishTests::brake);
        add("ask11_levels", 1, StallWishTests::levels);
        add("ask11_level_in_a_file", 1, StallWishTests::levelFiles);
        add("ask11_operators", 1, StallWishTests::operators);
        add("ask12_hidden_with_an_open_window", 5, StallWishTests::hidden);
        add("ask12_level_goes_up_later", 2, StallWishTests::raised);
        add("ask13_templates", 1, StallWishTests::templates);
        add("ask13_templates_are_kept", 3, StallWishTests::templatesStay);
        add("ask14_page", 5, StallWishTests::page);
        add("ask14_only_what_is_possible", 5, StallWishTests::possible);
        add("ask14_what_goes_together", 5, StallWishTests::together);
        TestList.addWith("apotheosis", "ask14_possible_affixes", scene -> with(scene, 5, StallWishTests::possibleAffixes));
        add("ask14_page_with_locks", 2, StallWishTests::pageLocks);
        TestList.addWith("apotheosis", "ask15_affixes", scene -> with(scene, 5, StallWishTests::affixes));
        TestList.addWith("ftbfiltersystem", "ask15_ftb_filter", scene -> with(scene, 5, StallWishTests::filter));
    }

    private static void add(String name, int tier, Consumer<Market> test) {
        TestList.add(name, scene -> with(scene, tier, test));
    }

    private static void with(Scene scene, int tier, Consumer<Market> test) {
        Market market = new Market(scene, tier);
        try {
            test.accept(market);
            if (market.stall() != null) market.rules("at the end");
        } finally {
            Files.deleteLists();
            for (String name : List.of("ask_test", "enchantments", "test_level")) property(name, null);
            PropertyFiles.apply(scene.level.getServer());
            ServerConfig.STALL_FILTER_LEVELS.set(true);
            ServerConfig.STALL_GROUP_LEVEL.set(3);
            ServerConfig.STALL_EVERYTHING_LEVEL.set(5);
            market.end();
        }
    }

    // ---------------------------------------------------------------- helpers

    private static ItemStack of(Item item, int count) {
        return new ItemStack(item, count);
    }

    private static int count(Bot bot, Item item) {
        return bot.player().getInventory().countItem(item);
    }

    private static ItemStack emeralds(int count) {
        return of(Items.EMERALD, count);
    }

    /** With the level the property "test_level" of these tests reads. */
    private static ItemStack leveled(Item item, int level) {
        return WantedTests.data(item, "{'some.mod': {'a.level': " + level + "}}");
    }

    private static Bot customer(Market market) {
        Bot bot = market.scene.bot();
        bot.openStall(market.stall());
        return bot;
    }

    private static String key(Component text) {
        return text == null ? "" : ((TranslatableContents) text.getContents()).getKey().replace("tradescope.", "");
    }

    private static void property(String name, String text) {
        write("properties", name, text);
    }

    private static void write(String folder, String name, String text) {
        var file = Files.folder().resolve(folder).resolve(name + ".json");
        try {
            java.nio.file.Files.createDirectories(file.getParent());
            if (text == null) java.nio.file.Files.deleteIfExists(file);
            else java.nio.file.Files.writeString(file, text.replace('\'', '"'));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void reload(Market market) {
        PropertyFiles.apply(market.scene.level.getServer());
        for (Bot bot : market.scene.bots) if (bot.online()) {
            bot.player().containerMenu.broadcastChanges();
            bot.read();
        }
    }

    private static void level(Market market, int tier) {
        Mods.call(market.stall(), "setProgress", new StallProgress(tier, StallProgress.needed(tier)));
        market.owner.player().containerMenu.broadcastChanges();
        market.owner.read();
    }

    /** What the owner reads about a row that stands still, empty if it works. */
    private static String trouble(Market market, Row row) {
        market.owner.player().containerMenu.broadcastChanges();
        market.owner.read();
        return market.owner.client.stall.rows().stream().filter(one -> one.id() == row.id()).findFirst().orElseThrow().trouble().map(StallWishTests::key).orElse("");
    }

    private static Component wish(Market market, String wish, ItemStack example) {
        return market.owner.stallWish(0, 0, example, 1, wish, emeralds(1));
    }

    private static StallGoods.Shown shown(Bot bot) {
        bot.player().containerMenu.broadcastChanges();
        bot.read();
        return bot.client.goods.rows().getFirst();
    }

    // ---------------------------------------------------------------- trading

    private static void trade(Market market) {
        Row row = market.wish(BOWS, of(Items.BOW, 1), 1, List.of(emeralds(20)), emeralds(50));
        Bot bot = customer(market);
        ItemStack named = InventoryTests.named("x").getItem() == Items.BOW ? null : WantedTests.enchanted(market.scene, Items.BOW, 3, Enchantments.POWER);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Old friend"));
        bot.set(9, of(Items.BOW, 1)).set(10, named).set(11, WantedTests.worn(Items.BOW, 5)).set(12, of(Items.CROSSBOW, 1));
        same(shown(bot).uses(), 2, "50 emeralds are enough for two");
        same(shown(bot).closed(), TradeReason.OK, "open");
        same(market.trade(bot, line(row, 1, 11, 1)), TradeReason.WRONG_ITEM, "a worn one");
        same(market.trade(bot, line(row, 1, 12, 1)), TradeReason.WRONG_ITEM, "a crossbow");
        ItemStack gives = named.copy();
        same(market.trade(bot, line(row, 1, 10, 1)), TradeReason.OK, "an enchanted one");
        ItemStack got = market.shop().earnings().stream().filter(stack -> stack.is(Items.BOW)).findFirst().orElseThrow();
        check(ItemStack.matches(got, gives), "it did not come as it was: " + got.getComponentsPatch());
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.OK, "a plain one");
        same(market.trade(bot, line(row, 1, 11, 1)), TradeReason.SOLD_OUT, "ten emeralds are not enough");
        same(market.shop().earnings().stream().filter(stack -> stack.is(Items.BOW)).count(), 2L, "two different bows");
        done(market.owner.stall(Action.TAKE_OUT, row.id(), -1, 0), "the rest");
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
        check(market.stall().isEmpty(), "something is left");
        same(IntStream.range(0, 36).filter(slot -> ItemStack.matches(market.owner.item(slot), gives)).count(), 1L, "the owner has exactly this bow");
    }

    /** Things that do not stack, and something else than emeralds as the payment, even two things. */
    private static void three(Market market) {
        Row row = market.wish(PICKS, of(Items.IRON_PICKAXE, 1), 3, List.of(of(Items.DIAMOND, 1), of(Items.GOLD_INGOT, 2)), of(Items.DIAMOND, 2), of(Items.GOLD_INGOT, 4));
        same(row.amount(), 3, "three of something that does not stack");
        Bot bot = customer(market);
        bot.set(9, of(Items.IRON_PICKAXE, 1)).set(10, WantedTests.worn(Items.STONE_PICKAXE, 3)).set(11, WantedTests.enchanted(market.scene, Items.DIAMOND_PICKAXE, 1, Enchantments.MENDING)).set(12, of(Items.IRON_PICKAXE, 1));
        same(market.trade(bot, line(row, 1, 9, 1, 10, 1)), TradeReason.ITEMS_MISSING, "only two");
        same(market.trade(bot, line(row, 1, 9, 1, 10, 1, 10, 1)), TradeReason.ITEMS_MISSING, "one of them twice");
        same(market.trade(bot, line(row, 1, 9, 1, 10, 1, 11, 1, 12, 1)), TradeReason.INVALID_REQUEST, "four");
        same(market.trade(bot, line(row, 1, 9, 1, 10, 1, 11, 1)), TradeReason.OK, "three different ones");
        same(Market.of(bot).entrySet().stream().filter(one -> one.getKey().item() == Items.DIAMOND || one.getKey().item() == Items.GOLD_INGOT).mapToLong(java.util.Map.Entry::getValue).sum(), 3L, "a diamond and two gold");
        refused(market.owner.stallWish(0, 0, of(Items.IRON_PICKAXE, 1), 28, PICKS, emeralds(1)), "answer.bad_pattern", "more than the stall has places");
        done(market.owner.stallWish(0, 0, of(Items.IRON_PICKAXE, 1), 27, PICKS, emeralds(1)), "as many as it has places");
        refused(market.owner.stallSave(0, 0, of(Items.IRON_PICKAXE, 1), 2, emeralds(1)), "answer.bad_pattern", "exactly this item: no more than a stack, as before");
    }

    /** Whoever does not use conditions finds everything as it was, letter by letter in the world. */
    private static void exact(Market market) {
        market.sell(of(Items.IRON_INGOT, 48), 3, emeralds(2));
        Row wheat = market.buy(of(Items.WHEAT, 20), List.of(emeralds(1)), emeralds(5));
        Row sword = market.buy(leveled(Items.IRON_SWORD, 5).copyWithCount(1), List.of(emeralds(9)), emeralds(20));
        CompoundTag shop = CopyTests.saved(market.stall()).getCompound("shop");
        same(new TreeSet<>(shop.getAllKeys()).toString(), "[earnings, last_id, rows]", "what is saved");
        for (Tag row : shop.getList("rows", Tag.TAG_COMPOUND)) same(new TreeSet<>(((CompoundTag) row).getAllKeys()).toString(), "[amount, buys, held, id, item, price, price_parts]", "a row");
        Bot bot = customer(market);
        check(bot.client.goods.rows().stream().allMatch(row -> row.wanted().isEmpty()) && bot.client.wanted.isEmpty(), "a word about conditions");
        bot.set(9, leveled(Items.IRON_SWORD, 5)).set(10, leveled(Items.IRON_SWORD, 6)).set(11, of(Items.WHEAT, 64));
        same(market.trade(bot, line(sword, 1, 10, 1)), TradeReason.WRONG_ITEM, "another level");
        same(market.trade(bot, line(sword, 1, 9, 1), line(wheat, 2, 11, 40)), TradeReason.OK, "the very same ones");
    }

    private static void marks(Market market) {
        Row row = market.wish(BOWS, of(Items.BOW, 1), 1, List.of(emeralds(2)), emeralds(20));
        Set<Long> marks = new TreeSet<>(Set.of(row.mark()));
        String[] wishes = {"{'match':'#tradescope:groups/bows','with':{'durability':'50+'}}", "{'match':'minecraft:bow','with':{'durability':'50+'}}", "{'match':'minecraft:bow'}", "{'match':'minecraft:bow','with':{'enchantments':'none'}}", "{'match':'minecraft:bow','with':{'enchantments':'none'},'icon':{'style':'veiled'}}"};
        for (String wish : wishes) {
            done(market.owner.stallWish(row.id(), market.row(0).mark(), of(Items.BOW, 1), 1, wish, emeralds(2)), wish);
            check(marks.add(market.row(0).mark()), "the same number after " + wish);
        }
        String last = wishes[wishes.length - 1];
        done(market.owner.stallWish(row.id(), market.row(0).mark(), of(Items.BOW, 1), 2, last, emeralds(2)), "amount");
        check(marks.add(market.row(0).mark()), "the same number with another amount");
        done(market.owner.stallWish(row.id(), market.row(0).mark(), of(Items.BOW, 1), 2, last, emeralds(3)), "price");
        check(marks.add(market.row(0).mark()), "the same number for another price");
        long mark = market.row(0).mark();
        // The same in another order is the same.
        done(market.owner.stallWish(row.id(), mark, of(Items.BOW, 1), 2, "{'icon':{'style':'veiled'},'with':{'enchantments':'none'},'match':'minecraft:bow'}", emeralds(3)), "nothing new");
        same(market.row(0).mark(), mark, "nothing has changed");
        refused(market.owner.stallWish(row.id(), mark - 1, of(Items.BOW, 1), 1, BOWS, emeralds(2)), "answer.changed", "somebody else was faster");
        done(market.owner.stallSave(row.id(), mark, of(Items.BOW, 1), 1, emeralds(3)), "exactly a bow again");
        check(market.row(0).wish() == null && market.row(0).mark() != mark, "still conditions");
        same(market.row(0).count(), 20, "what was paid in stays all the time");
    }

    /** Nobody ever sells for something else than what the window has shown. */
    private static void changing(Market market) {
        Row row = market.wish(BOWS, of(Items.BOW, 1), 1, List.of(emeralds(2)), emeralds(20));
        Bot bot = customer(market);
        bot.set(9, of(Items.BOW, 1));
        StallTrade request = new StallTrade(bot.containerId(), bot.client.goods.revision(), List.of(line(row, 1, 9, 1)));
        for (Runnable change : List.<Runnable>of(
            () -> done(market.owner.stallWish(row.id(), market.row(0).mark(), of(Items.BOW, 1), 1, "{'match':'*','with':{'durability':100}}", emeralds(2)), "group"),
            () -> done(market.owner.stallWish(row.id(), market.row(0).mark(), of(Items.BOW, 1), 1, "{'match':'*','with':{'durability':100}}", emeralds(1)), "price"),
            () -> done(market.owner.stall(Action.TAKE_OUT, row.id(), -1, 0), "payment"))) {
            market.step("in the same tick", () -> {
                change.run();
                same(bot.stallTrade(request), TradeReason.OFFERS_CHANGED, "with what was there before");
            });
        }
    }

    private static void pieces(Market market) {
        Row row = market.wish("{'match':'#tradescope:groups/swords','with':{'test_level':'4-7'}}", leveled(Items.IRON_SWORD, 5), 2, List.of(emeralds(3)), emeralds(60));
        Bot bot = customer(market);
        bot.set(9, leveled(Items.IRON_SWORD, 4)).set(10, leveled(Items.STONE_SWORD, 7)).set(11, leveled(Items.GOLDEN_SWORD, 8)).set(12, leveled(Items.STICK, 5)).set(13, leveled(Items.DIAMOND_SWORD, 6));
        same(market.trade(bot, line(row, 1, 9, 1, 11, 1)), TradeReason.WRONG_ITEM, "the second one is too good");
        same(market.trade(bot, line(row, 1, 12, 1, 9, 1)), TradeReason.WRONG_ITEM, "the first one is a stick");
        same(market.trade(bot, line(row, 2, 9, 1, 10, 1, 13, 1, 11, 1)), TradeReason.WRONG_ITEM, "the last one of four");
        // The item is another one in the tick in which the server takes it.
        bot.read();
        StallTrade request = new StallTrade(bot.containerId(), bot.client.goods.revision(), List.of(line(row, 1, 9, 1, 10, 1)));
        market.step("another item", () -> {
            ItemStack before = bot.item(10).copy();
            bot.player().getInventory().setItem(10, leveled(Items.STONE_SWORD, 1));
            same(bot.stallTrade(request), TradeReason.WRONG_ITEM, "the server looks at what is there now");
            bot.player().getInventory().setItem(10, before);
        });
        same(market.trade(bot, line(row, 1, 9, 1, 10, 1)), TradeReason.OK, "both fit");
        // Two rows that want the same piece.
        Row other = market.wish("{'match':'minecraft:diamond_sword'}", of(Items.DIAMOND_SWORD, 1), 1, List.of(of(Items.GOLD_INGOT, 1)), of(Items.GOLD_INGOT, 5));
        bot.player().containerMenu.broadcastChanges();
        bot.set(9, leveled(Items.IRON_SWORD, 4));
        same(market.trade(bot, line(row, 1, 9, 1, 13, 1), line(other, 1, 13, 1)), TradeReason.ITEMS_MISSING, "one sword for two rows");
    }

    private static void lastPayment(Market market) {
        Row row = market.wish(BOWS, of(Items.BOW, 1), 1, List.of(emeralds(5)), emeralds(9));
        Bot first = customer(market), second = customer(market);
        first.set(9, of(Items.BOW, 1));
        second.set(9, of(Items.BOW, 1));
        market.step("both at once", () -> {
            same(first.stallTrade(line(row, 1, 9, 1)), TradeReason.OK, "the first");
            same(second.stallTrade(line(row, 1, 9, 1)), TradeReason.SOLD_OUT, "the second");
        });
        check(second.item(9).is(Items.BOW), "the bow is gone");
    }

    /** "All items" is never money, and never a box with something in it. */
    private static void boxes(Market market) {
        Row row = market.wish("{'match':'*','with':{'durability':'0+','enchantments':'none'}}", of(Items.BOW, 1), 1, List.of(of(Items.GOLD_INGOT, 1)), of(Items.GOLD_INGOT, 20));
        Bot bot = customer(market);
        bot.set(9, emeralds(5)).set(10, of(Items.EMERALD_BLOCK, 5)).set(11, Deals.box(of(Items.DIAMOND, 1))).set(12, BoxTests.emptyBox()).set(13, WantedTests.worn(Items.IRON_SWORD, 0));
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.WRONG_ITEM, "an emerald");
        same(market.trade(bot, line(row, 1, 10, 1)), TradeReason.WRONG_ITEM, "a block of them");
        same(market.trade(bot, line(row, 1, 11, 1)), TradeReason.BOX_LOCKED, "a full box");
        same(market.trade(bot, line(row, 1, 12, 1)), TradeReason.OK, "an empty box");
        same(market.trade(bot, line(row, 1, 13, 1)), TradeReason.OK, "completely broken, that was asked for");
    }

    private static void room(Market market) {
        Row row = market.wish(PICKS, of(Items.IRON_PICKAXE, 1), 2, List.of(emeralds(1)), emeralds(30));
        Bot bot = customer(market);
        same(shown(bot).uses(), 13, "27 places for two pieces each");
        for (int free : new int[] {5, 2, 1}) {
            Mods.call(market.shop(), "setEarnings", IntStream.range(0, 27 - free).mapToObj(i -> of(Items.COBBLESTONE, 64)).toList());
            same(shown(bot).uses() + " " + shown(bot).closed(), free / 2 + " " + (free < 2 ? "STALL_FULL" : "OK"), free + " places are free");
        }
        bot.set(9, of(Items.IRON_PICKAXE, 1)).set(10, WantedTests.worn(Items.IRON_PICKAXE, 9));
        same(market.trade(bot, line(row, 1, 9, 1, 10, 1)), TradeReason.STALL_FULL, "one place for two");
        Mods.call(market.shop(), "setEarnings", IntStream.range(0, 25).mapToObj(i -> of(Items.COBBLESTONE, 64)).toList());
        same(market.trade(bot, line(row, 1, 9, 1, 10, 1)), TradeReason.OK, "just enough");
        same(shown(bot).closed(), TradeReason.STALL_FULL, "and now it is full");
        // A single kind lies together, that is no reason to refuse it.
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
        Mods.call(market.shop(), "setEarnings", IntStream.range(0, 26).mapToObj(i -> of(Items.COBBLESTONE, 64)).toList());
        Row arrows = market.wish("{'match':'minecraft:arrow'}", of(Items.ARROW, 1), 32, List.of(emeralds(1)), emeralds(4));
        bot.player().containerMenu.broadcastChanges();
        bot.read();
        same(Market.shown(bot, arrows.mark()).uses(), 2, "one place for 64 arrows");
        ItemStack odd = of(Items.ARROW, 32);
        odd.set(DataComponents.CUSTOM_NAME, Component.literal("Odd"));
        bot.set(9, of(Items.ARROW, 32)).set(10, odd);
        same(market.trade(bot, line(arrows, 2, 9, 32, 10, 32)), TradeReason.STALL_FULL, "two kinds need two places: refused, nothing is lost");
        same(market.trade(bot, line(arrows, 1, 10, 32)), TradeReason.OK, "one of them");
    }

    // ---------------------------------------------------------------- loading

    private static ListTag list(CompoundTag saved, int row, String key) {
        return saved.getCompound("shop").getList("rows", Tag.TAG_COMPOUND).getCompound(row).getList(key, Tag.TAG_COMPOUND);
    }

    /** Puts a stall that was just loaded into the place of the one that stands there. */
    static void replace(Market market, CompoundTag tag) {
        StallEntity stall = market.stall();
        var chunk = market.scene.level.getChunkAt(stall.getBlockPos());
        StallEntity again = CopyTests.loaded(stall, tag);
        chunk.removeBlockEntity(stall.getBlockPos());
        chunk.setBlockEntity(again);
        market.owner.openStall(again);
    }

    /** The mod of the example, of the price, of what was paid in or of a property is not there: the row stands still, and nothing about it changes until it is back. */
    private static void gone(Market market) {
        market.wish("{'match':'#tradescope:groups/bows','with':{'enchantments':'none'}}", leveled(Items.BOW, 5), 2, List.of(emeralds(3), of(Items.GOLD_INGOT, 1)), emeralds(30), of(Items.GOLD_INGOT, 10));
        CompoundTag fine = CopyTests.saved(market.stall());
        String wish = market.row(0).wish().toString();
        List<Consumer<CompoundTag>> losses = List.of(
            tag -> list(tag, 0, "item").getCompound(0).putString("id", "gone:bow"),
            tag -> list(tag, 0, "item").getCompound(0).getCompound("components").put("gone:affixes", new CompoundTag()),
            tag -> list(tag, 0, "price").getCompound(1).putString("id", "gone:coin"),
            tag -> { list(tag, 0, "price").getCompound(1).putString("id", "gone:coin"); list(tag, 0, "held").getCompound(1).putString("id", "gone:coin"); });
        for (Consumer<CompoundTag> loss : losses) {
            CompoundTag without = fine.copy();
            loss.accept(without);
            replace(market, without.copy());
            Row row = market.row(0);
            check(row.wish() != null && row.wish().toString().equals(wish) && row.amount() == 2, "the conditions are not the same any more: " + row);
            check(trouble(market, row).startsWith("shop.wish.missing_"), "it goes on: " + trouble(market, row));
            same(CopyTests.saved(market.stall()).getCompound("shop"), without.getCompound("shop"), "saved again without the mod");
            Bot bot = customer(market);
            bot.set(9, of(Items.BOW, 1)).set(10, of(Items.BOW, 1));
            if (!bot.client.goods.rows().isEmpty()) {
                same(bot.client.goods.rows().getFirst().closed(), TradeReason.STALL_HALTED, "for customers");
                same(market.trade(bot, line(row, 1, 9, 1, 10, 1)), TradeReason.STALL_HALTED, "a trade");
            }
            // Saving what cannot be read is not possible, whoever wants to go on chooses something else.
            Component why = market.owner.stallWish(row.id(), row.mark(), row.item(), 2, wish, row.price().toArray(ItemStack[]::new));
            check(key(why).startsWith("shop.wish.missing_"), "saved with what is missing: " + why);
            bot.disconnect();
            market.scene.bots.remove(bot);
            // The mod is back.
            replace(market, fine.copy());
            same(trouble(market, market.row(0)), "", "it goes on by itself");
            same(CopyTests.saved(market.stall()).getCompound("shop"), fine.getCompound("shop"), "as before");
        }
        // What was paid in and cannot be read: the stall cannot be taken down with it, only the owner can throw it away.
        CompoundTag lost = fine.copy();
        list(lost, 0, "held").getCompound(1).putString("id", "gone:coin");
        replace(market, lost);
        done(market.owner.stall(Action.TAKE_OUT, market.row(0).id(), -1, 0), "taking out the rest");
        check(market.row(0).held().isEmpty() && market.row(0).hasLost() && !market.stall().isEmpty(), "it was forgotten");
        refused(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "trouble.not_empty", "taking it down");
        done(market.owner.stallWish(market.row(0).id(), market.row(0).mark(), of(Items.BOW, 1), 1, BOWS, emeralds(1)), "a new price");
        check(market.row(0).hasLost(), "a new price throws it away");
        done(market.owner.stall(Action.REMOVE, market.row(0).id(), -1, 0), "removing the row");
        check(market.stall().isEmpty(), "still something in it");

        // A property is gone. Its condition is never left out.
        property("ask_test", "{'component':'minecraft:custom_data','path':['some.mod','a.level'],'name':'Ask'}");
        reload(market);
        Row row = market.wish("{'match':'minecraft:iron_sword','with':{'ask_test':'4+'}}", leveled(Items.IRON_SWORD, 5), 1, List.of(emeralds(1)), emeralds(9));
        same(trouble(market, row), "", "it works");
        property("ask_test", "{'requires':'not_there','component':'minecraft:custom_data','name':'Ask'}");
        reload(market);
        same(trouble(market, row), "shop.wish.missing_mod", "its mod is not there");
        property("ask_test", null);
        reload(market);
        same(trouble(market, row), "shop.wish.gone", "the file is gone");
        Bot bot = customer(market);
        bot.set(9, of(Items.IRON_SWORD, 1));
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.STALL_HALTED, "any sword");
        property("ask_test", "{'component':'minecraft:custom_data','path':['some.mod','a.level'],'name':'Ask'}");
        reload(market);
        same(trouble(market, row), "", "back again");
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.WRONG_ITEM, "with its condition");
    }

    /** What is left of the names of items and components when a mod is not there, and the way back. */
    static CompoundTag renamed(CompoundTag tag, String... fromTo) {
        String text = tag.toString();
        for (int i = 0; i < fromTo.length; i += 2) text = text.replace('"' + fromTo[i] + '"', '"' + fromTo[i + 1] + '"');
        try {
            return net.minecraft.nbt.TagParser.parseTag(text);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final String[] GONE = {"minecraft:gold_ingot", "gone:coin", "minecraft:custom_data", "gone:data"}, BACK = {"gone:coin", "minecraft:gold_ingot", "gone:data", "minecraft:custom_data"};

    /** Without the data of a mod a special sword is an ordinary one: no row trades with that, whether it buys or sells and whatever is missing. */
    private static void everyRow(Market market) {
        ItemStack special = leveled(Items.IRON_SWORD, 5);
        market.buy(special, List.of(emeralds(9)), emeralds(18)); // wants exactly this
        market.buy(of(Items.BREAD, 4), List.of(of(Items.GOLD_INGOT, 2)), of(Items.GOLD_INGOT, 10)); // pays with something that is gone
        market.sell(leveled(Items.STONE_SWORD, 5), 1, emeralds(1)); // goods
        market.sell(of(Items.DIAMOND, 5), 1, special); // the price
        market.sell(of(Items.APPLE, 5), 1, emeralds(2), of(Items.GOLD_INGOT, 1)); // a part of the price
        market.sell(of(Items.CARROT, 9), 3, emeralds(1)); // everything is there
        CompoundTag fine = CopyTests.saved(market.stall());
        var before = Market.of(market.stall());
        CompoundTag without = renamed(fine, GONE);
        check(!without.equals(fine), "nothing is missing");
        for (int round = 0; round < 3; round++) {
            replace(market, without.copy());
            same(CopyTests.saved(market.stall()).getCompound("shop"), without.getCompound("shop"), "saved again without the mod");
            Bot bot = customer(market);
            bot.set(9, of(Items.IRON_SWORD, 1)).set(10, of(Items.BREAD, 8)).set(11, emeralds(64)).set(12, of(Items.STONE_SWORD, 1));
            for (int i = 0; i < 6; i++) {
                Row row = market.row(i);
                check(i == 5 ? trouble(market, row).isEmpty() : trouble(market, row).startsWith("shop.wish.missing_"), "row " + i + ": " + trouble(market, row));
                int[] slots = i == 0 ? new int[] {9, 1} : i == 1 ? new int[] {10, 4} : i == 3 ? new int[] {9, 1} : new int[0];
                TradeReason reason = market.trade(bot, line(row, 1, slots));
                if (i == 5) same(reason, TradeReason.OK, "a row with everything");
                else check(!reason.ok(), "row " + i + " trades without its mod");
                if (i != 5) check(Market.shown(bot, row.mark()) == null || Market.shown(bot, row.mark()).closed() == TradeReason.STALL_HALTED, "row " + i + " looks open");
            }
            bot.disconnect();
            market.scene.bots.remove(bot);
            // The mod comes back, and nothing that happened meanwhile is lost.
            CompoundTag now = renamed(CopyTests.saved(market.stall()), BACK);
            replace(market, now);
            for (int i = 0; i < 6; i++) same(trouble(market, market.row(i)), "", "row " + i + " goes on by itself");
            market.rules("the mod is back");
            replace(market, fine.copy());
            compare(Market.of(market.stall()), before, "as before");
        }
        // Goods that are gone keep their place: nothing else goes in, taking out is not possible, only throwing them away.
        replace(market, without.copy());
        Row lost = market.row(2);
        same(lost.lost(), 1, "goods of the mod");
        market.owner.set(9, of(Items.STONE_SWORD, 1));
        refused(market.owner.stall(Action.PUT, lost.id(), 9, 1), "answer.lost_inside", "other goods into it");
        refused(market.owner.stall(Action.FILL, lost.id(), 9, 1), "answer.lost_inside", "more into it");
        done(market.owner.stall(Action.TAKE_OUT, lost.id(), -1, 0), "nothing to take out");
        same(market.shop().row(lost.id()).lost(), 1, "still there");
        done(market.owner.stall(Action.REMOVE, lost.id(), -1, 0), "thrown away");
        check(market.shop().row(lost.id()) == null, "the row is still there");
        // Nobody wants to wait for the mod: everything out or away, then the stall comes into the inventory.
        market.owner.player().getInventory().clearContent();
        market.owner.read();
        for (Row row : List.copyOf(market.shop().rows())) {
            refused(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "trouble.not_empty", "with something in it");
            done(market.owner.stall(Action.TAKE_OUT, row.id(), -1, 0), "what can be taken out");
            done(market.owner.stall(Action.REMOVE, row.id(), -1, 0), "the rest of the row");
        }
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
        done(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down");
        check(market.stall() == null && market.owner.player().getInventory().countItem(Stalls.item) == 1, "it still stands");
    }

    /** Earnings of a mod that is not there: they stay, need their places, and come back exactly once. */
    private static void lostEarnings(Market market) {
        List<ItemStack> income = new ArrayList<>(List.of(of(Items.GOLD_INGOT, 5), emeralds(20), leveled(Items.IRON_SWORD, 5), of(Items.BREAD, 7)));
        for (int i = 0; i < 23; i++) income.add(leveled(Items.STONE_SWORD, i + 10));
        Mods.call(market.shop(), "setEarnings", income);
        market.sell(of(Items.CARROT, 9), 1, of(Items.APPLE, 1));
        var all = Market.of(market.stall());
        replace(market, renamed(CopyTests.saved(market.stall()), GONE));
        same(market.shop().earnings().size(), 2, "what can be read");
        market.owner.player().containerMenu.broadcastChanges();
        market.owner.read();
        same(market.owner.client.stall.lost(), 29, "what the owner reads");
        // All 27 places are taken, two of them can be used.
        Bot bot = customer(market);
        bot.set(9, of(Items.APPLE, 2));
        same(market.trade(bot, line(market.row(0), 1, 9, 1)), TradeReason.STALL_FULL, "no place is left");
        bot.set(9, ItemStack.EMPTY);
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting the others");
        check(market.shop().earnings().isEmpty() && !market.stall().isEmpty(), "nothing is left");
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "again");
        refused(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "trouble.not_empty", "taking it down");
        same(count(market.owner, Items.EMERALD), 20, "emeralds");
        bot.set(9, of(Items.APPLE, 1));
        same(market.trade(bot, line(market.row(0), 1, 9, 1)), TradeReason.OK, "there is a place again");
        // The mod is back, twice: each item exactly once.
        for (int round = 0; round < 2; round++) {
            replace(market, renamed(CopyTests.saved(market.stall()), BACK));
            same(market.shop().earnings().size(), 26, "all places");
            replace(market, renamed(CopyTests.saved(market.stall()), GONE));
        }
        replace(market, renamed(CopyTests.saved(market.stall()), BACK));
        market.rules("the mod is back");
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting everything");
        check(market.shop().earnings().isEmpty(), "no room for " + market.shop().earnings());
        var now = Market.of(market.stall());
        Market.of(market.owner).forEach((kind, number) -> now.merge(kind, number, Long::sum));
        Market.of(bot).forEach((kind, number) -> now.merge(kind, number, Long::sum));
        Market.add(all, of(Items.APPLE, 1), 1);
        compare(now, all, "every item once");
        // Thrown away only on request.
        Mods.call(market.shop(), "setEarnings", List.of(of(Items.GOLD_INGOT, 5), emeralds(3)));
        replace(market, renamed(CopyTests.saved(market.stall()), GONE));
        done(market.owner.stall(Action.THROW_AWAY, 0, -1, 0), "throwing away");
        same(market.shop().earnings().size(), 1, "the emeralds stay");
        replace(market, renamed(CopyTests.saved(market.stall()), BACK));
        // Afterwards all places are free again, and the stall can be taken down.
        same(Mods.call(market.shop(), "earningPlaces"), 27, "places for earnings");
        same(count(market.owner, Items.GOLD_INGOT), 5, "gold");
        check(market.shop().earnings().stream().noneMatch(stack -> stack.is(Items.GOLD_INGOT)), "it is still there");
    }

    /** Turned, moved, cleared away or destroyed by a command: what cannot be read goes along or waits for its owner. */
    private static void lostMoves(Market market) {
        market.sell(leveled(Items.STONE_SWORD, 5), 1, emeralds(1));
        market.sell(of(Items.CARROT, 9), 1, of(Items.APPLE, 1));
        Mods.call(market.shop(), "setEarnings", List.of(of(Items.GOLD_INGOT, 5), emeralds(3)));
        var all = Market.of(market.stall());
        CompoundTag without = renamed(CopyTests.saved(market.stall()), GONE);
        replace(market, without.copy());
        CompoundTag before = CopyTests.saved(market.stall()).getCompound("shop");
        done(market.owner.stall(Action.TURN, 0, -1, 0), "turning");
        same(CopyTests.saved(market.stall()).getCompound("shop"), before, "turned");
        var server = market.scene.level.getServer();
        BlockPos low = market.main.offset(-3, -1, -3), high = market.main.offset(3, 5, 3), up = low.above(20);
        for (String command : new String[] {"clone " + at(low) + " " + at(high) + " " + at(up) + " replace move", "clone " + at(up) + " " + at(high.above(20)) + " " + at(low) + " replace move"})
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(market.scene.level).withSuppressedOutput(), command);
        same(CopyTests.saved(market.stall()).getCompound("shop"), before, "moved with /clone");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(market.scene.level).withSuppressedOutput(), "clone " + at(low) + " " + at(high) + " " + at(up));
        check(!(market.scene.level.getBlockEntity(market.stall().getBlockPos().above(20)) instanceof StallEntity copy) || copy.isEmpty(), "a copy has something in it");
        StallTests.sweep(market.scene.level, market.main.above(20));
        for (boolean command : new boolean[] {false, true}) {
            ClearingTests.forgetAll(server);
            StallEntity stall = market.stall();
            market.owner.close();
            market.owner.player().getInventory().clearContent();
            if (command) market.scene.level.setBlock(stall.getBlockPos(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            else done(com.drehverschluss.tradescope.stall.Clearing.clear(stall), "clearing");
            check(market.stall() == null, "it still stands");
            com.drehverschluss.tradescope.stall.Clearing.collect(market.owner.player());
            check(count(market.owner, Items.STONE_SWORD) == 0 && count(market.owner, Items.GOLD_INGOT) == 0, "without its data");
            check(!com.drehverschluss.tradescope.stall.Clearing.collect(market.owner.player()), "collected twice");
            ClearingTests.rename(market.owner, tag -> renamed(tag, BACK));
            check(com.drehverschluss.tradescope.stall.Clearing.collect(market.owner.player()), "the mod is back");
            check(!com.drehverschluss.tradescope.stall.Clearing.collect(market.owner.player()), "and again");
            var now = Market.of(market.owner);
            for (var entity : market.scene.ground()) Market.add(now, entity.getItem(), entity.getItem().getCount());
            now.keySet().removeIf(kind -> kind.item() == Stalls.item);
            compare(now, all, command ? "destroyed by a command" : "cleared away");
            market.scene.clearGround();
            if (command) break;
            market.owner.player().getInventory().clearContent();
            StallTests.sweep(market.scene.level, market.main);
            Stalls.place(market.scene.level, market.main, Direction.NORTH, StallData.NEW.withTier(5).withOwner(market.owner.player().getGameProfile()));
            ClearingTests.forgetAll(server); // or the new one is the old one that was cleared away
            replace(market, without.copy());
        }
        ClearingTests.forgetAll(server);
    }

    /** Turned, cloned, taken down: a row that stands still goes along like any other. */
    private static void moving(Market market) {
        market.wish("{'match':'#tradescope:groups/bows','with':{'enchantments':'none'}}", of(Items.BOW, 1), 1, List.of(emeralds(3)), emeralds(30));
        property("enchantments", "{'component':'minecraft:enchantments','path':['levels'],'list':'minecraft:enchantment','name':'Ench','several':true,'shop_level':5}");
        reload(market);
        same(trouble(market, market.row(0)), "shop.wish.level", "it stands still");
        CompoundTag before = CopyTests.saved(market.stall()).getCompound("shop");
        market.step("turning", () -> done(market.owner.stall(Action.TURN, 0, -1, 0), "turning"));
        same(CopyTests.saved(market.stall()).getCompound("shop"), before, "turned");
        var commands = market.scene.level.getServer();
        BlockPos low = market.main.offset(-3, -1, -3), high = market.main.offset(3, 5, 3), up = low.above(20);
        market.step("/clone ... move", () -> {
            for (String command : new String[] {"clone " + at(low) + " " + at(high) + " " + at(up) + " replace move", "clone " + at(up) + " " + at(high.above(20)) + " " + at(low) + " replace move"})
                commands.getCommands().performPrefixedCommand(commands.createCommandSourceStack().withLevel(market.scene.level).withSuppressedOutput(), command);
        });
        same(CopyTests.saved(market.stall()).getCompound("shop"), before, "moved with /clone");
        market.owner.openStall(market.stall());
        same(trouble(market, market.row(0)), "shop.wish.level", "still");
        refused(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "trouble.not_empty", "with the payment in it");
        market.step("taking out", () -> done(market.owner.stall(Action.TAKE_OUT, market.row(0).id(), -1, 0), "what was paid in comes back"));
        market.step("taking down", () -> done(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down"));
        check(market.stall() == null, "it still stands");
    }

    private static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    // ---------------------------------------------------------------- what counts

    private static void durability(Market market) {
        Row row = market.wish("{'match':'#tradescope:groups/swords'}", of(Items.IRON_SWORD, 1), 1, List.of(emeralds(1)), emeralds(20));
        Bot bot = customer(market);
        bot.set(9, WantedTests.worn(Items.IRON_SWORD, 0)).set(10, WantedTests.worn(Items.IRON_SWORD, 1)).set(11, of(Items.IRON_SWORD, 1));
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.WRONG_ITEM, "completely broken without a word about it");
        same(market.trade(bot, line(row, 1, 10, 1)), TradeReason.OK, "almost broken");
        row = market.shop().row(row.id());
        done(market.owner.stallWish(row.id(), row.mark(), row.item(), 1, "{'match':'#tradescope:groups/swords','with':{'durability':100}}", emeralds(1)), "100");
        bot.set(10, WantedTests.worn(Items.IRON_SWORD, 249));
        bot.player().containerMenu.broadcastChanges();
        same(market.trade(bot, line(market.shop().row(row.id()), 1, 10, 1)), TradeReason.WRONG_ITEM, "used once");
        same(market.trade(bot, line(market.shop().row(row.id()), 1, 11, 1)), TradeReason.OK, "as new");
        row = market.shop().row(row.id());
        done(market.owner.stallWish(row.id(), row.mark(), row.item(), 1, "{'match':'#tradescope:groups/swords','with':{'durability':'0+'}}", emeralds(1)), "really everything");
        bot.player().containerMenu.broadcastChanges();
        same(market.trade(bot, line(market.shop().row(row.id()), 1, 9, 1)), TradeReason.OK, "completely broken");
    }

    /** Only the server knows what fits, and it says so for every item of the customer, also after rows have come and gone. */
    private static void client(Market market) {
        market.sell(of(Items.BREAD, 5), 1, emeralds(1));
        Row row = market.wish("{'match':'#tradescope:groups/swords','with':{'test_level':'4+','durability':100},'icon':{'style':'veiled'}}", leveled(Items.IRON_SWORD, 5), 1, List.of(emeralds(7)), emeralds(50));
        Bot bot = customer(market);
        bot.set(9, leveled(Items.STONE_SWORD, 4)).set(10, leveled(Items.STONE_SWORD, 3)).set(20, Deals.box(emeralds(1)));
        bot.player().containerMenu.broadcastChanges();
        bot.read();
        StallGoods.Shown shown = Market.shown(bot, row.mark());
        var wanted = shown.wanted().orElseThrow();
        same(wanted.conditions().stream().map(one -> one.name().getString() + " " + one.brief().getString()).toList().toString().contains("Test Level 4+"), true, "the conditions: " + wanted.conditions());
        same(wanted.icon().style().key(), "veiled", "the picture");
        same(bot.client.wanted.getLast().items().toString(), "[Fitting[slot=9, item=" + bot.item(9).copyWithCount(1) + ", offers=[" + row.mark() + "], special=false, gems=false, box=false]]", "what fits");
        // The first row goes: the wish is at another place now, but its number is the same.
        done(market.owner.stall(Action.TAKE_OUT, market.row(0).id(), -1, 0), "bread");
        done(market.owner.stall(Action.REMOVE, market.row(0).id(), -1, 0), "the first row");
        bot.player().containerMenu.broadcastChanges();
        bot.read();
        same(bot.client.wanted.getLast().items().getFirst().offers(), List.of(row.mark()), "the same row");
        int before = bot.client.wanted.size();
        for (int i = 0; i < 50; i++) bot.player().containerMenu.broadcastChanges();
        bot.read();
        same(bot.client.wanted.size(), before, "nothing new is said again and again");
        // Nobody else hears about conditions, not even with the block.
        check(!market.stall().getUpdateTag(market.scene.level.registryAccess()).toString().contains("test_level"), "everybody nearby gets the conditions");
    }

    private static void forged(Market market) {
        ItemStack bow = of(Items.BOW, 1);
        String deep = "{'match':'minecraft:bow','with':{'enchantments':" + "[".repeat(2000) + "]".repeat(2000) + "}}", nested = "{'match':'minecraft:bow','with':{'enchantments':" + "{'a':".repeat(700) + "1" + "}".repeat(700) + "}}";
        String[][] bad = {
            {"", "broken"}, {"{}", "broken"}, {"[]", "broken"}, {"null", "broken"}, {"{'match':", "broken"}, {deep, "broken"}, {nested, "broken"},
            {"{'match':'minecraft:bow','with':{'minecraft:custom_data':{'x':1}}}", "gone"}, {"{'match':'minecraft:bow','with':{'minecraft:damage':1}}", "gone"}, {"{'match':'minecraft:bow','with':{'nothing_like_that':1}}", "gone"}, {"{'match':'minecraft:bow','with':{'test_tags':'one'}}", "gone"},
            {"{'match':['minecraft:bow','minecraft:stick']}", "broken"}, {"{'match':'#minecraft:planks'}", "broken"}, {"{'match':'#tradescope:found/never'}", "broken"}, {"{'match':'#:'}", "broken"}, {"{'match':'nothing:at_all'}", "missing_mod"}, {"{'match':'minecraft:nothing'}", "gone"},
            {"{'match':'*'}", "everything"}, {"{'match':'*','with':{'durability':'0+'}}", "everything"}, {"{'match':'*','with':{}}", "everything"},
            {"{'match':'minecraft:bow','with':{'durability':1e999999999}}", "broken"}, {"{'match':'minecraft:bow','with':{'enchantments':{'min':1e2000000000}}}", "broken"}, {"{'match':'minecraft:bow','with':{'durability':" + "9".repeat(60) + "}}", "broken"},
            {"{'match':'minecraft:bow','with':{'enchantments':{'any':[" + "'mending',".repeat(450) + "'flame']}}}", "broken"}, {"{'match':'minecraft:bow','with':{'enchantments':'nothing_like_that'}}", "gone"},
            {"{'match':'minecraft:bow','icon':{'item':'minecraft:nothing'}}", "broken"}, {"{'match':'minecraft:bow','icon':{'item':'minecraft:shulker_box','components':{'minecraft:container':[{'slot':0,'item':{'id':'minecraft:diamond'}}]}}}", "broken"},
            {"{'match':'minecraft:bow','with':{'ftb_filter':'" + "ftbfiltersystem:not(".repeat(90) + ")".repeat(90) + "'}}", "broken"}, {"{'match':'minecraft:bow','with':{'ftb_filter':'" + "x".repeat(2100) + "'}}", "broken"}};
        long start = System.nanoTime();
        for (String[] one : bad) refused(wish(market, one[0], bow), "wish." + one[1], one[0].length() > 150 ? one[0].substring(0, 150) + "..." : one[0]);
        check(System.nanoTime() - start < 2_000_000_000L, "that took " + (System.nanoTime() - start) / 1_000_000 + " ms");
        check(market.shop().rows().isEmpty(), "something was saved");
        // No conditions for goods, and none that do not fit into the packet at all.
        Row bread = market.sell(of(Items.BREAD, 5), 1, emeralds(1));
        refused(market.owner.stallWish(bread.id(), bread.mark(), ItemStack.EMPTY, 1, BOWS, emeralds(1)), "answer.bad_pattern", "goods with conditions");
        try {
            wish(market, "{'match':'minecraft:bow','with':{'x':'" + "x".repeat(6000) + "'}}", bow);
            check(false, "a text without an end");
        } catch (RuntimeException e) {
            // it cannot even be sent
        }
        refused(market.owner.stallWish(0, 0, ItemStack.EMPTY, 1, BOWS, emeralds(1)), "answer.bad_pattern", "without an example");
        Bot stranger = customer(market);
        check(stranger.stallWish(0, 0, bow, 1, BOWS, emeralds(1)) == null && market.shop().rows().size() == 1, "a customer has written something");
    }

    private static void brake(Market market) {
        Brake.clear();
        int accepted = 0;
        for (int i = 0; i < 200; i++) if (Brake.allows(market.owner.player())) accepted++;
        same(accepted, 40, "at once");
        check(Brake.allows(market.scene.bot().player()), "somebody else has to wait too");
        refused(sendWithoutHelp(market), "answer.too_fast", "the 41st");
        Brake.clear();
        done(sendWithoutHelp(market), "after a while");
    }

    private static Component sendWithoutHelp(Market market) {
        return (Component) Mods.call(market.owner, "stallWishNow", BOWS, of(Items.BOW, 1), emeralds(1));
    }

    // ---------------------------------------------------------------- levels

    /** The table of the concept, once for every level. */
    private static void levels(Market market) {
        Object[][] table = {
            {1, "{'match':'minecraft:bow'}"}, {1, "{'match':'minecraft:bow','with':{'durability':100}}"}, {1, "{'match':'minecraft:potion','with':{'potion':'healing'}}"},
            {2, "{'match':'minecraft:bow','with':{'enchantments':{'min':1}}}"}, {2, "{'match':'minecraft:bow','with':{'enchantments':'none'}}"}, {2, "{'match':'minecraft:bow','with':{'enchantments':'flame'}}"}, {2, "{'match':'minecraft:enchanted_book','with':{'enchantments':{'power':'4+'}}}"},
            {2, "{'match':'minecraft:bow','with':{'enchantments':{'any':[{'power':'4+'}]}}}"},
            {3, "{'match':'#tradescope:groups/bows'}"}, {3, "{'match':'#tradescope:found/weapons'}"},
            {4, "{'match':'minecraft:bow','with':{'enchantments':{'min':2}}}"}, {4, "{'match':'minecraft:bow','with':{'enchantments':{'min':2,'of':['flame','punch','power']}}}"}, {4, "{'match':'minecraft:bow','with':{'enchantments':{'any':['flame','punch']}}}"}, {4, "{'match':'minecraft:bow','with':{'enchantments':{'power':1,'flame':1}}}"},
            {4, "{'match':'minecraft:bow','with':{'enchantments':{'any':[{'power':1,'flame':1}]}}}"}, {4, "{'match':'minecraft:iron_sword','with':{'values':{'generic.attack_damage':'6+'}}}"},
            {5, "{'match':'*','with':{'durability':100}}"}};
        for (int tier = 1; tier <= 5; tier++) {
            level(market, tier);
            for (Object[] row : table) {
                Component why = wish(market, (String) row[1], of(Items.BOW, 1));
                if ((int) row[0] > tier) {
                    refused(why, "wish.level", row[1] + " on level " + tier);
                    same(((TranslatableContents) why.getContents()).getArgs()[1], row[0], "the level that is needed for " + row[1]);
                } else {
                    done(why, row[1] + " on level " + tier);
                    done(market.owner.stall(Action.REMOVE, market.shop().rows().getLast().id(), -1, 0), "away with it");
                }
            }
        }
        level(market, 1);
        ServerConfig.STALL_GROUP_LEVEL.set(1);
        done(wish(market, BOWS, of(Items.BOW, 1)), "groups from the first level on");
        ServerConfig.STALL_FILTER_LEVELS.set(false);
        done(wish(market, "{'match':'*','with':{'enchantments':{'min':3}}}", of(Items.BOW, 1)), "without the rule everything is possible");
        ServerConfig.STALL_FILTER_LEVELS.set(true);
        same(trouble(market, market.row(1)), "shop.wish.level", "with it again that one stands still");
        same(trouble(market, market.row(0)), "", "the other one goes on");
    }

    private static void levelFiles(Market market) {
        String file = "{'component':'minecraft:custom_data','path':['some.mod','tags'],'list':'test_tags','several':true,'name':'Ask','shop_level':%s}";
        Object[][] cases = {{"3", 3, 3, 3}, {"{'any':3,'one':5,'several':5}", 3, 5, 5}, {"{'any':2}", 2, 2, 2}, {"{'any':1,'one':2}", 1, 2, 2}, {"{'several':4}", 1, 1, 4}};
        for (Object[] one : cases) {
            property("ask_test", String.format(file, one[0]));
            check(PropertyFiles.apply(market.scene.level.getServer()).stream().noneMatch(problem -> problem.contains("ask_test")), "a problem with " + one[0]);
            var level = PropertyFiles.current().find("ask_test").stallLevel();
            same(level.any() + " " + level.one() + " " + level.several(), one[1] + " " + one[2] + " " + one[3], "" + one[0]);
        }
        for (String wrong : new String[] {"0", "6", "'x'", "{}", "{'any':9}", "{'some':1}", "[1]", "2.5"}) {
            property("ask_test", String.format(file, wrong));
            check(PropertyFiles.apply(market.scene.level.getServer()).stream().anyMatch(problem -> problem.contains("ask_test") && problem.contains("shop_level")), "no problem with " + wrong);
            same(PropertyFiles.current().find("ask_test").stallLevel().first(), 5, "a mistake never opens anything");
        }
    }

    /** Operators in creative mode can do everything here as well, and what they have made stays. A player who changes it is a player again. */
    private static void operators(Market market) {
        String everything = "{'match':'*','with':{'enchantments':{'min':2}}}";
        var ops = market.scene.level.getServer().getPlayerList().getOps();
        ops.add(new ServerOpListEntry(market.owner.player().getGameProfile(), 4, false));
        try {
            refused(wish(market, everything, of(Items.BOW, 1)), "wish.level", "an operator who only plays");
            market.owner.player().setGameMode(GameType.CREATIVE);
            check(!market.owner.client.stall.filters().on() || true, "");
            done(wish(market, everything, of(Items.BOW, 1)), "in creative mode");
            refused(wish(market, "{'match':'*','with':{'minecraft:custom_data':{'x':1}}}", of(Items.BOW, 1)), "wish.gone", "the window has no place for this");
        } finally {
            ops.remove(market.owner.player().getGameProfile());
        }
        market.owner.player().setGameMode(GameType.SURVIVAL);
        Row row = market.row(0);
        same(trouble(market, row), "", "it goes on without the operator");
        CompoundTag saved = CopyTests.saved(market.stall());
        replace(market, saved);
        same(trouble(market, market.row(0)), "", "also after a restart");
        done(market.owner.stallWish(market.row(0).id(), market.row(0).mark(), of(Items.BOW, 1), 1, everything, emeralds(2)), "only another price");
        same(trouble(market, market.row(0)), "", "the price has nothing to do with it");
        refused(market.owner.stallWish(market.row(0).id(), market.row(0).mark(), of(Items.BOW, 1), 1, "{'match':'*','with':{'enchantments':{'min':3}}}", emeralds(2)), "wish.level", "other conditions");
        done(market.owner.stallWish(market.row(0).id(), market.row(0).mark(), of(Items.BOW, 1), 1, "{'match':'minecraft:bow'}", emeralds(2)), "less");
        refused(market.owner.stallWish(market.row(0).id(), market.row(0).mark(), of(Items.BOW, 1), 1, everything, emeralds(2)), "wish.level", "and never back");
    }

    // ---------------------------------------------------------------- standing still

    private static void hidden(Market market) {
        Row row = market.wish("{'match':'minecraft:bow','with':{'enchantments':{'any':['flame','punch']}}}", of(Items.BOW, 1), 1, List.of(emeralds(4)), emeralds(20)), any = market.wish("{'match':'minecraft:bow','with':{'enchantments':{'min':1}}}", of(Items.BOW, 1), 1, List.of(emeralds(1)), emeralds(20));
        Bot bot = customer(market);
        ItemStack flame = WantedTests.enchanted(market.scene, Items.BOW, 1, Enchantments.FLAME), punch = WantedTests.enchanted(market.scene, Items.BOW, 1, Enchantments.PUNCH);
        bot.set(9, flame).set(10, punch).set(11, flame.copy());
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.OK, "before");
        StallTrade request = new StallTrade(bot.containerId(), bot.client.goods.revision(), List.of(line(market.shop().row(row.id()), 1, 10, 1)));
        write("lists", "enchantments", "{'minecraft:flame': false}");
        // In the very same tick, the window of the customer does not know anything yet.
        market.step("hidden and traded at once", () -> {
            PropertyFiles.apply(market.scene.level.getServer());
            same(bot.stallTrade(request), TradeReason.STALL_HALTED, "also with the entry that is still allowed");
        });
        reload(market);
        StallGoods.Shown shown = bot.client.goods.rows().getFirst();
        same(shown.uses() + " " + shown.closed(), "0 STALL_HALTED", "what customers see");
        check(shown.wanted().isPresent(), "they still see what it was about");
        check(bot.client.wanted.getLast().items().stream().allMatch(one -> one.offers().equals(List.of(any.mark()))), "something still lights up for it: " + bot.client.wanted.getLast());
        same(trouble(market, row), "shop.wish.hidden", "what the owner sees");
        same(trouble(market, any), "", "\"any\" names nothing that is hidden");
        same(market.trade(bot, line(any, 1, 10, 1)), TradeReason.OK, "the other row goes on");
        row = market.shop().row(row.id());
        refused(market.owner.stallWish(row.id(), row.mark(), row.item(), 1, row.wish().toString(), emeralds(3)), "wish.hidden", "saving it like this");
        refused(wish(market, "{'match':'minecraft:bow','with':{'enchantments':{'flame':1}}}", of(Items.BOW, 1)), "wish.hidden", "a new one");
        int paid = row.count();
        market.step("taking out", () -> done(market.owner.stall(Action.TAKE_OUT, market.row(0).id(), -1, 0), "the payment"));
        market.step("collecting", () -> done(market.owner.stall(Action.COLLECT, 0, -1, 0), "the bows"));
        same(paid, 16, "nothing was used");
        market.step("paying in again", () -> done(market.owner.stall(Action.FILL, market.row(0).id(), -1, 0), "paying in"));
        write("lists", "enchantments", "{'minecraft:flame': true}");
        reload(market);
        same(trouble(market, market.row(0)), "", "allowed again");
        same(market.trade(bot, line(market.row(0), 1, 11, 1)), TradeReason.OK, "it goes on by itself");
    }

    /** A pack wants a higher level for something later. */
    private static void raised(Market market) {
        Row row = market.wish("{'match':'minecraft:bow','with':{'enchantments':'none'}}", of(Items.BOW, 1), 1, List.of(emeralds(1)), emeralds(9));
        String file = "{'component':['minecraft:enchantments','minecraft:stored_enchantments'],'path':['levels'],'list':'minecraft:enchantment','name':'Ench','several':true,'shop_level':%s}";
        property("enchantments", String.format(file, "4"));
        reload(market);
        same(trouble(market, row), "shop.wish.level", "level 2 is not enough any more");
        Bot bot = customer(market);
        bot.set(9, of(Items.BOW, 1));
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.STALL_HALTED, "nobody can sell");
        level(market, 4);
        same(trouble(market, row), "", "with a higher level it goes on");
        bot.player().containerMenu.broadcastChanges();
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.OK, "and somebody can sell");
        same(market.owner.client.stall.filters(), new StallFilters(true, 4, 3, 5), "the open window knows the new level");
    }

    // ---------------------------------------------------------------- templates

    private static List<String> names(Bot bot) {
        return bot.client.templates.stream().map(Template::name).toList();
    }

    private static void templates(Market market) {
        Bot owner = market.owner;
        for (String name : names(owner)) done(owner.stallTemplate(StallTemplate.Action.DELETE, name.toLowerCase(java.util.Locale.ROOT), ""), "from an older run");
        same(owner.client.stall.templates(), 2, "on level 1");
        String with = "{'durability':100,'enchantments':{'min':2}}";
        done(owner.stallTemplate(StallTemplate.Action.SAVE, "Wie neu", with), "the first");
        done(owner.stallTemplate(StallTemplate.Action.SAVE, "Beute", "{'enchantments':{'min':1}}"), "the second");
        same(names(owner), List.of("Beute", "Wie neu"), "by name");
        refused(owner.stallTemplate(StallTemplate.Action.SAVE, "Noch eine", with), "answer.templates_full", "the third");
        same(key(owner.stallTemplate(StallTemplate.Action.SAVE, "beute", with)), "editor.answer.name_taken", "the same name");
        done(owner.stallTemplate(StallTemplate.Action.OVERWRITE, "BEUTE", with), "replacing one always works");
        same(names(owner), List.of("BEUTE", "Wie neu"), "still two");
        level(market, 2);
        same(owner.client.stall.templates(), 4, "on level 2");
        done(owner.stallTemplate(StallTemplate.Action.SAVE, "Noch eine", with), "the third");
        level(market, 1);
        same(names(owner).size(), 3, "nobody loses one at a stall with a lower level");
        refused(owner.stallTemplate(StallTemplate.Action.SAVE, "Zu viel", with), "answer.templates_full", "but there is no new one");
        done(owner.stallTemplate(StallTemplate.Action.OVERWRITE, "Noch eine", "{'durability':'1+'}"), "replacing works with too many as well");
        for (String bad : List.of("", "  ", "x".repeat(33))) same(key(owner.stallTemplate(StallTemplate.Action.OVERWRITE, bad, with)), "editor.answer.name", "the name \"" + bad + "\"");
        for (String bad : List.of("", "{}", "[]", "{'minecraft:custom_data':{'x':1}}", "{'nothing':1}", "{'enchantments':'nothing_like_that'}", "{'enchantments':" + "[".repeat(2000) + "]".repeat(2000) + "}")) same(key(owner.stallTemplate(StallTemplate.Action.OVERWRITE, "Beute", bad)), "editor.answer.no_template", "conditions");
        done(owner.stallTemplate(StallTemplate.Action.DELETE, "beute", ""), "away");
        done(owner.stallTemplate(StallTemplate.Action.DELETE, "../../beute", ""), "what is not there");
        same(names(owner), List.of("Noch eine", "Wie neu"), "one less");
        // Every player has own ones, and nobody can change them from in front of a strange stall.
        Bot other = customer(market);
        check(other.client.templates.isEmpty(), "somebody else sees them");
        other.stallTemplate(StallTemplate.Action.SAVE, "Fremd", with);
        same(StallTemplates.all(market.scene.level.getServer(), other.player().getUUID()), List.of(), "without an own stall");
        check(Files.all().keySet().stream().noneMatch(name -> name.contains("templates")), "a file for a player");
        // Operators in creative mode have no limit here, and see their own ones and not those of the server.
        var ops = market.scene.level.getServer().getPlayerList().getOps();
        ops.add(new ServerOpListEntry(owner.player().getGameProfile(), 4, false));
        owner.player().setGameMode(GameType.CREATIVE);
        try {
            for (int i = 0; i < 12; i++) done(owner.stallTemplate(StallTemplate.Action.SAVE, "Admin " + i, with), "number " + i);
            same(owner.client.stall.templates(), -1, "no limit");
            same(names(owner).size(), 14, "all of them");
        } finally {
            ops.remove(owner.player().getGameProfile());
            owner.player().setGameMode(GameType.SURVIVAL);
        }
        for (String name : names(owner)) done(owner.stallTemplate(StallTemplate.Action.DELETE, name.toLowerCase(java.util.Locale.ROOT), ""), "cleaning up");
    }

    private static void templatesStay(Market market) {
        Bot owner = market.owner;
        for (String name : names(owner)) done(owner.stallTemplate(StallTemplate.Action.DELETE, name.toLowerCase(java.util.Locale.ROOT), ""), "from an older run");
        done(owner.stallTemplate(StallTemplate.Action.SAVE, "Bleibt", "{'durability':'5+'}"), "saving");
        var server = market.scene.level.getServer();
        java.util.UUID id = owner.player().getUUID();
        List<Template> before = StallTemplates.all(server, id);
        // As it is written into the world and read again.
        Object data = Mods.call(StallTemplates.class, "of", server);
        CompoundTag tag = (CompoundTag) Mods.call(data, "save", new CompoundTag(), server.registryAccess());
        Object again = Mods.call(StallTemplates.class, "load", tag, server.registryAccess());
        same(Mods.call(again, "save", new CompoundTag(), server.registryAccess()), tag, "written and read");
        check(tag.toString().contains("Bleibt"), "not in it");
        owner.player().kill();
        owner.read();
        owner.respawn();
        same(StallTemplates.all(server, id), before, "after dying");
        owner.disconnect();
        same(StallTemplates.all(server, id), before, "while nobody is there");
        owner.join();
        owner.openStall(market.stall());
        same(names(owner), List.of("Bleibt"), "after joining again");
        // The same ones at every own stall.
        done(owner.stallTemplate(StallTemplate.Action.DELETE, "bleibt", ""), "cleaning up");
    }

    // ---------------------------------------------------------------- the window

    private static MatchDraft page(Market market, String wish, ItemStack example, int level) {
        return MatchDraft.atStall(market.scene.level.registryAccess(), wish == null ? null : wish.replace('\'', '"'), example, () -> new StallFilters(true, level, 3, 5));
    }

    private static MatchDraft.Row row(MatchDraft page, String key) {
        return page.rows().stream().filter(row -> row.property.key().equals(key)).findFirst().orElseThrow(() -> new IllegalStateException(key + " is not in " + page.rows().stream().map(MatchDraft.Row::where).toList()));
    }

    private static String wish(MatchDraft page) {
        return page.wish() == null ? "exact" : page.wish().replace('"', '\'');
    }

    private static MatchDraft.Group group(MatchDraft page, String match) {
        return page.groups().stream().filter(group -> group.match().equals(match)).findFirst().orElseThrow();
    }

    private static void page(Market market) {
        ItemStack bow = WantedTests.worn(Items.BOW, 3);
        MatchDraft page = page(market, null, bow, 5);
        same(wish(page), "exact", "nothing is chosen yet");
        check(page.fits(bow) && !page.fits(of(Items.BOW, 1)) && page.problem() == null, "exactly this one");
        check(page.rows().stream().noneMatch(MatchDraft.Row::isOn) && page.rows().stream().noneMatch(MatchDraft.Row::isRaw) && page.addable().isEmpty() && page.tags().isEmpty(), "only what has a file, and all of it at once");
        check(page.rows().stream().noneMatch(row -> row.property.key().equals("test_tags")), "a property nobody has given a name");
        check(page.rows().stream().map(row -> row.property.key()).toList().containsAll(List.of("durability", "enchantments", "values")), "what makes sense for a bow: " + page.rows().stream().map(MatchDraft.Row::where).toList());
        page.toggle(row(page, "enchantments"));
        same(wish(page), "{'match':'minecraft:bow','with':{'durability':'100+','enchantments':{'min':1}}}", "the first tick, and nothing that is worn");
        page.toggle(row(page, "enchantments"));
        page.choose(group(page, "#tradescope:found/ranged"));
        same(wish(page), "{'match':'#tradescope:found/ranged','with':{'durability':'100+'}}", "all bows");
        page.toggle(row(page, "durability"));
        same(wish(page), "{'match':'#tradescope:found/ranged'}", "the tick can go away");
        page.choose(page.groups().getFirst());
        same(wish(page), "exact", "and back");
        page.toggle(row(page, "durability"));
        same(wish(page), "{'match':'minecraft:bow','with':{'durability':'100+'}}", "a click on the durability itself");
        page.choose(group(page, "*"));
        page.toggle(row(page, "durability"));
        check(page.problem() != null, "everything there is");
        // The server takes what the page writes, and it comes back letter by letter.
        for (String text : List.of("{'match':'#tradescope:found/ranged','with':{'durability':'100+'}}", "{'icon':{'style':'veiled'},'match':'minecraft:bow','with':{'enchantments':{'any':['minecraft:flame','minecraft:punch']}}}", "{'icon':{'item':'minecraft:arrow','style':'fixed'},'match':'*','with':{'enchantments':'none'}}")) {
            done(wish(market, text, bow), text);
            same(market.shop().rows().getLast().wish().toString().replace('"', '\''), text, "kept");
            same(wish(page(market, text, bow, 5)), text, "opened again");
        }
        // Bread is neither worn nor enchanted.
        same(page(market, null, of(Items.BREAD, 1), 5).rows().stream().map(row -> row.property.key()).filter(key -> !key.equals("rarity") && !key.equals("ftb_filter")).toList(), List.of(), "rows for bread");
        // Something that is not there any more has a row, so nobody loses a condition without a word.
        MatchDraft lost = page(market, "{'match':'minecraft:bow','with':{'gone_property':'4+'}}", bow, 5);
        check(row(lost, "gone_property").isOn() && row(lost, "gone_property").isLost() && lost.problem() != null, "it has vanished");
        lost.toggle(row(lost, "durability"));
        check(wish(lost).contains("gone_property"), "a click somewhere else throws it away");
        lost.toggle(row(lost, "gone_property"));
        check(lost.problem() == null && !wish(lost).contains("gone_property"), "without it");
    }

    private static com.drehverschluss.tradescope.client.editor.Possible possible(Market market, String wish, ItemStack sample, String property) {
        MatchDraft draft = page(market, wish, sample, 5);
        return draft.possible(row(draft, property).property);
    }

    private static void can(com.drehverschluss.tradescope.client.editor.Possible possible, String what, String yes, String no) {
        for (String name : yes.split(" ")) if (!name.isEmpty()) check(possible.canHave(name), what + " cannot have " + name);
        for (String name : no.split(" ")) if (!name.isEmpty()) check(!possible.canHave(name), what + " can have " + name);
    }

    /** No bow will ever have Respiration: the list does not show it, but what is ticked or on the example always stays. */
    private static void possible(Market market) {
        String nothing = "minecraft:respiration minecraft:smite minecraft:density";
        can(possible(market, "{'match':'minecraft:bow','with':{'enchantments':'flame'}}", of(Items.BOW, 1), "enchantments"), "a bow", "minecraft:flame minecraft:mending", nothing + " minecraft:multishot");
        can(possible(market, "{'match':'#tradescope:found/ranged','with':{'enchantments':'flame'}}", of(Items.BOW, 1), "enchantments"), "bows and crossbows", "minecraft:flame minecraft:multishot minecraft:quick_charge", nothing);
        can(possible(market, "{'match':'*','with':{'enchantments':'flame'}}", of(Items.BOW, 1), "enchantments"), "all items", nothing, "");
        can(possible(market, "{'match':'minecraft:enchanted_book','with':{'enchantments':'flame'}}", of(Items.ENCHANTED_BOOK, 1), "enchantments"), "books", nothing, "");
        can(possible(market, "{'match':'minecraft:bread','with':{'enchantments':'flame'}}", of(Items.BREAD, 1), "enchantments"), "bread, never an empty list", nothing, "");
        // Ticked, and then another group: nothing is removed, and the server takes it.
        MatchDraft draft = page(market, "{'match':'#tradescope:found/ranged','with':{'enchantments':{'min':1,'of':['multishot','flame']}}}", of(Items.BOW, 1), 5);
        draft.choose(draft.groups().stream().filter(group -> group.match().equals("minecraft:bow")).findFirst().orElseThrow());
        check(wish(draft).contains("multishot"), "removed: " + wish(draft));
        check(!draft.possible(row(draft, "enchantments").property).canHave("minecraft:multishot"), "a bow with Multishot");
        done(wish(market, wish(draft), of(Items.BOW, 1)), "the server is asked");
    }

    /** Sharpness or Smite makes sense, both at once does not: the game says so, and another mod may say something else. */
    private static void together(Market market) {
        String sharp = "minecraft:sharpness", smite = "minecraft:smite", loot = "minecraft:looting", bane = "minecraft:bane_of_arthropods";
        boolean apart = !Mods.loaded("apothic_enchanting");
        MatchDraft draft = page(market, "{'match':'minecraft:diamond_sword','with':{'enchantments':'sharpness'}}", of(Items.DIAMOND_SWORD, 1), 5);
        MatchDraft.Row row = row(draft, "enchantments");
        MatchDraft.Names names = (MatchDraft.Names) row.asked;
        var possible = draft.possible(row.property);
        TestMod.LOG.info("[RESULT] sharpness and smite together: {}", possible.against(List.of(sharp), smite) == null);
        same("" + possible.against(List.of(loot, sharp), smite), apart ? sharp : "null", "Smite with Looting and Sharpness");
        same("" + possible.against(List.of(sharp), loot), "null", "Looting with Sharpness");
        draft.tick(row, loot, null);
        same(names.min, 2, "both of them");
        draft.tick(row, smite, null);
        same(names.min, apart ? 1 : 3, "one more that does not go with them");
        draft.changed(row);
        same(draft.mostTogether(row), apart ? 2 : 3, "most of the three on one sword");
        same(draft.isImpossible(row), false, "one of them");
        done(wish(market, wish(draft), of(Items.DIAMOND_SWORD, 1)), "saved");
        draft.tick(row, sharp, null);
        draft.tick(row, sharp, null);
        same(names.min, apart ? 1 : 3, "off and on again");
        // What somebody has written stays as it is, only the hint says it.
        String all = "{'match':'minecraft:diamond_sword','with':{'enchantments':{'all':['minecraft:sharpness','minecraft:smite','minecraft:looting']}}}";
        MatchDraft written = page(market, all, of(Items.DIAMOND_SWORD, 1), 5);
        same(written.isImpossible(row(written, "enchantments")), apart, "impossible");
        same(com.google.gson.JsonParser.parseString(wish(written)), com.google.gson.JsonParser.parseString(all.replace('\'', '"')), "not changed");
        done(wish(market, all, of(Items.DIAMOND_SWORD, 1)), "the server takes it");
        // Every one of these goes on some of the items, but no item takes both.
        MatchDraft ranged = page(market, "{'match':'#tradescope:found/ranged','with':{'enchantments':'flame'}}", of(Items.BOW, 1), 5);
        if (apart) same(ranged.possible(row(ranged, "enchantments").property).against(List.of("minecraft:flame"), "minecraft:multishot"), "minecraft:flame", "Flame and Multishot");
        // Everything at once ends soon, also with many of them.
        MatchDraft any = page(market, "{'match':'*','with':{'enchantments':{'min':2}}}", of(Items.DIAMOND_SWORD, 1), 5);
        var everything = any.possible(row(any, "enchantments").property);
        long start = System.nanoTime();
        int most = everything.most(row(any, "enchantments").property.entries().keySet());
        check(most > 5 && System.nanoTime() - start < 2_000_000_000L, most + " after " + (System.nanoTime() - start) / 1_000_000 + " ms");
        same(any.mostTogether(row(any, "enchantments")), 9, "any of them on any item");
    }

    private static void possibleAffixes(Market market) {
        for (Item item : List.of(Items.BOW, Items.DIAMOND_SWORD, Items.DIAMOND_HELMET)) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString();
            MatchDraft draft = page(market, "{'match':'" + id + "','with':{'affixes':{'min':1}}}", of(item, 1), 5);
            var property = row(draft, "affixes").property;
            var possible = draft.possible(property);
            long some = property.entries().keySet().stream().filter(possible::canHave).count();
            check(some > 3 && some < property.entries().size(), item + ": " + some + " of " + property.entries().size());
            TestMod.LOG.info("[RESULT] affixes for {}: {} of {}", item, some, property.entries().size());
        }
        MatchDraft draft = page(market, "{'match':'minecraft:diamond_sword','with':{'affixes':'glacial'}}", of(Items.DIAMOND_SWORD, 1), 5);
        MatchDraft.Row row = row(draft, "affixes");
        same(draft.possible(row.property).against(List.of("glacial"), "infernal"), "glacial", "Glacial and Infernal");
        same(draft.possible(row.property).against(List.of("vampiric"), "berserking"), "vampiric", "Vampiric and Berserking");
        same("" + draft.possible(row.property).against(List.of("glacial"), "vampiric"), "null", "Glacial and Vampiric");
        draft.tick(row, "infernal", null);
        same(((MatchDraft.Names) row.asked).min, 1, "one of them");
    }

    private static void pageLocks(Market market) {
        ItemStack bow = WantedTests.enchanted(market.scene, Items.BOW, 1, Enchantments.FLAME, Enchantments.PUNCH);
        MatchDraft one = page(market, null, bow, 1), two = page(market, null, bow, 2), four = page(market, null, bow, 4);
        same(one.locked(row(one, "enchantments")) + " " + two.locked(row(two, "enchantments")) + " " + one.locked(row(one, "durability")) + " " + one.locked(row(one, "values")), "2 0 0 4", "rows");
        same(one.locked(group(one, "#tradescope:found/ranged")) + " " + one.locked(group(one, "*")) + " " + one.locked(group(one, "minecraft:bow")) + " " + one.locked(one.groups().getFirst()), "3 5 0 0", "groups");
        var level = row(two, "enchantments").property.stallLevel();
        same(two.lockedAt(level.one()) + " " + two.lockedAt(level.several()), "0 4", "one enchantment, not two");
        check(((MatchDraft.Names) row(two, "enchantments").asked).chosen.isEmpty(), "two of them are filled in, although only one is possible");
        same(((MatchDraft.Names) row(four, "enchantments").asked).chosen.size(), 2, "both of the example");
        two.toggle(row(two, "enchantments"));
        check(two.problem() == null, "any enchantment on level 2");
        two.choose(group(two, "#tradescope:found/ranged"));
        same(key(two.problem()), "shop.wish.level", "a group on level 2");
        // Templates: what is not possible here is left out, and the player reads why.
        write("lists", "enchantments", "{'minecraft:flame': false}");
        reload(market);
        com.google.gson.JsonObject template = com.google.gson.JsonParser.parseString("{\"durability\":\"50+\",\"enchantments\":{\"min\":2},\"values\":{\"generic.attack_damage\":\"3+\"},\"gone_property\":1}").getAsJsonObject();
        MatchDraft page = page(market, null, bow, 2);
        MatchDraft.Taken taken = page.use(template);
        same(taken.taken() + " of " + taken.all(), "1 of 4", "taken");
        same(wish(page), "{'match':'minecraft:bow','with':{'durability':'50+'}}", "only that");
        same(taken.left().stream().filter(text -> key(text).equals("shop.match.template.level")).map(text -> ((TranslatableContents) text.getContents()).getArgs()[1]).toList(), List.of(4, 4), "from which level on");
        MatchDraft high = page(market, null, bow, 5);
        taken = high.use(com.google.gson.JsonParser.parseString("{\"enchantments\":\"minecraft:flame\"}").getAsJsonObject());
        same(taken.taken() + " " + key(taken.left().getFirst()), "0 shop.wish.hidden", "hidden here");
        same(wish(high), "exact", "nothing was taken, nothing has changed");
        check(high.isHidden(row(high, "enchantments").property, "minecraft:flame") && !((MatchDraft.Names) row(high, "enchantments").asked).chosen.containsKey("minecraft:flame"), "it is filled in from the example");
    }

    // ---------------------------------------------------------------- other mods

    private static void affixes(Market market) {
        String affix = PropertyFiles.current().find("affixes").entries().keySet().stream().sorted().findFirst().orElseThrow();
        Object[][] table = {{3, "'none'"}, {3, "{'min':1}"}, {4, "{'min':1}"}, {5, "'" + affix + "'"}, {5, "{'min':2}"}};
        for (int tier = 1; tier <= 5; tier++) {
            level(market, tier);
            for (Object[] row : table) {
                Component why = wish(market, "{'match':'minecraft:iron_sword','with':{'affixes':" + row[1] + "}}", of(Items.IRON_SWORD, 1));
                if (tier < ((int) row[0] == 4 ? 3 : (int) row[0])) refused(why, "wish.level", row[1] + " on level " + tier);
                else {
                    done(why, row[1] + " on level " + tier);
                    done(market.owner.stall(Action.REMOVE, market.shop().rows().getLast().id(), -1, 0), "away");
                }
            }
        }
        // A real one: it arrives with everything Apotheosis has written on it.
        ItemStack sword = WantedTests.with(market.scene, of(Items.IRON_SWORD, 1), "apotheosis:affixes", "{'" + PropertyFiles.current().find("affixes").entries().get(affix).getFirst() + "':0.5}");
        Row row = market.wish("{'match':'#tradescope:groups/swords','with':{'affixes':'" + affix + "'}}", of(Items.IRON_SWORD, 1), 1, List.of(emeralds(5)), emeralds(20));
        Bot bot = customer(market);
        bot.set(9, sword).set(10, of(Items.IRON_SWORD, 1));
        same(market.trade(bot, line(row, 1, 10, 1)), TradeReason.WRONG_ITEM, "without it");
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.OK, "with it");
        check(market.shop().earnings().stream().anyMatch(stack -> ItemStack.matches(stack, sword)), "not as it was: " + market.shop().earnings());
        write("lists", "affixes", "{'" + affix + "': false}");
        reload(market);
        same(trouble(market, market.row(0)), "shop.wish.hidden", "taken out of the list");
    }

    private static void filter(Market market) {
        String text = "{'match':'*','with':{'ftb_filter':'ftbfiltersystem:item_tag(minecraft:swords)'}}";
        for (int tier = 1; tier <= 5; tier++) {
            level(market, tier);
            Component why = wish(market, text.replace("'*'", "'minecraft:iron_sword'"), of(Items.IRON_SWORD, 1));
            if (tier < 5) refused(why, "wish.level", "on level " + tier);
            else done(why, "on level 5");
        }
        Row row = market.wish(text, of(Items.IRON_SWORD, 1), 1, List.of(emeralds(1)), emeralds(9));
        Bot bot = customer(market);
        bot.set(9, of(Items.DIAMOND_SWORD, 1)).set(10, of(Items.BOW, 1));
        same(market.trade(bot, line(row, 1, 10, 1)), TradeReason.WRONG_ITEM, "a bow");
        same(market.trade(bot, line(row, 1, 9, 1)), TradeReason.OK, "a sword");
        refused(wish(market, text.replace("ftbfiltersystem:item_tag(minecraft:swords)", ""), of(Items.BOW, 1)), "wish.broken", "an empty filter fits everything");
    }
}
