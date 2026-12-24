package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.RerollRequest;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.network.connection.ConnectionType;

/** C: requests no honest client would send. */
final class ForgeryTests {
    private ForgeryTests() {}

    static void register() {
        TestList.add("c1_amounts", ForgeryTests::amounts);
        TestList.add("c2_slots", ForgeryTests::slots);
        TestList.add("c2_same_slot_in_two_lines", ForgeryTests::sharedSlot);
        TestList.add("c2_hotbar_armor_offhand", ForgeryTests::otherSlots);
        TestList.add("c3_offers", ForgeryTests::offers);
        TestList.add("c3_prices_and_goods", ForgeryTests::prices);
        TestList.add("c4_no_menu", ForgeryTests::noMenu);
        TestList.add("c4_player_unable", ForgeryTests::unable);
        TestList.add("c4_too_far", ForgeryTests::tooFar);
        TestList.add("c5_many_lines", ForgeryTests::manyLines);
        TestList.add("c5_broken_packets", ForgeryTests::brokenPackets);
        TestList.add("c5_huge_stock", ForgeryTests::hugeStock);
    }

    private static TradeLine pieces(Bot bot, int offer, int pieces, SlotUse... slots) {
        TradeLine line = line(bot, offer, 1, slots);
        return new TradeLine(offer, pieces, line.costA(), line.costB(), line.result(), line.slots());
    }

    private static void refused(Scene scene, String what, Bot bot, TradeLine... lines) {
        TradeReason reason = scene.trade(what, bot, bot.request(List.of(lines)));
        check(!reason.ok(), what + " was allowed");
    }

    private static void amounts(Scene scene) {
        Bot bot = scene.customer();
        for (int pieces : new int[] {0, -1, -6, -20, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE - 1, 2_147_483_640, 6 * 17, 5, 7}) {
            refused(scene, "bread x " + pieces, bot, pieces(bot, BUY_BREAD, pieces));
            refused(scene, "wheat x " + pieces, bot, pieces(bot, SELL_WHEAT, pieces, use(bot, 9, 20)));
            refused(scene, "bread x " + pieces + " with an honest line", bot, line(bot, SELL_WHEAT, 1, use(bot, 9, 20)), pieces(bot, BUY_BREAD, pieces));
        }
        for (int count : new int[] {0, -1, -20, 19, 21, 64, 65, Integer.MIN_VALUE, Integer.MAX_VALUE}) refused(scene, "20 wheat, but " + count + " from the slot", bot, pieces(bot, SELL_WHEAT, 20, use(bot, 9, count)));
        refused(scene, "sum overflows", bot, pieces(bot, SELL_WHEAT, 20, use(bot, 9, Integer.MAX_VALUE), use(bot, 9, Integer.MAX_VALUE), use(bot, 9, 22)));
        refused(scene, "more and less", bot, pieces(bot, SELL_WHEAT, 20, use(bot, 9, 40), use(bot, 9, -20)));
    }

    private static void slots(Scene scene) {
        Bot bot = scene.customer();
        SlotUse wheat = use(bot, 9, 20);
        for (int slot : new int[] {-1, -9, 36, 37, 40, 41, 100, Integer.MIN_VALUE, Integer.MAX_VALUE}) refused(scene, "slot " + slot, bot, line(bot, SELL_WHEAT, 1, new SlotUse(slot, 20, wheat.item())));
        refused(scene, "empty slot", bot, line(bot, SELL_WHEAT, 1, new SlotUse(30, 20, wheat.item())));
        refused(scene, "other item", bot, line(bot, SELL_WHEAT, 1, use(bot, 14, 20)));
        refused(scene, "other item with a wrong name", bot, line(bot, SELL_WHEAT, 1, new SlotUse(14, 20, wheat.item())));
        refused(scene, "no item named", bot, line(bot, SELL_WHEAT, 1, new SlotUse(9, 20, ItemStack.EMPTY)));
        refused(scene, "no slots at all", bot, line(bot, SELL_WHEAT, 1));
        refused(scene, "slot for an offer that needs none", bot, line(bot, BUY_BREAD, 1, use(bot, 11, 1)));
        refused(scene, "twice the same slot, too much together", bot, line(bot, SELL_WHEAT, 4, use(bot, 9, 40), use(bot, 9, 40)));
        scene.trade("twice the same slot, enough together", bot, TradeReason.OK, line(bot, SELL_WHEAT, 3, use(bot, 9, 30), use(bot, 9, 30)));
        refused(scene, "second item missing", bot, line(bot, TWO_ITEMS, 1, use(bot, 10, 5)));
        refused(scene, "second item twice", bot, line(bot, TWO_ITEMS, 1, use(bot, 10, 5), use(bot, 14, 3), use(bot, 14, 3)));
        scene.trade("both items", bot, TradeReason.OK, line(bot, TWO_ITEMS, 1, use(bot, 10, 5), use(bot, 14, 3)));
    }

    /** The same wheat for two different offers. */
    private static void sharedSlot(Scene scene) {
        Bot bot = scene.customer();
        refused(scene, "64 wheat for 65", bot, line(bot, SELL_WHEAT, 3, use(bot, 9, 60)), line(bot, TWO_ITEMS, 1, use(bot, 9, 5), use(bot, 14, 3)));
        scene.trade("64 wheat for 45", bot, TradeReason.OK, line(bot, SELL_WHEAT, 2, use(bot, 9, 40)), line(bot, TWO_ITEMS, 1, use(bot, 9, 5), use(bot, 14, 3)));
        scene.trade("emerald as money and as item, too few", bot, TradeReason.NOT_ENOUGH_MONEY, line(bot, EMERALDS_TO_BLOCK, 2, use(bot, 11, 18)), line(bot, BUY_CAKE, 15));
    }

    private static void otherSlots(Scene scene) {
        Bot bot = scene.customer();
        refused(scene, "hotbar, but another item than named", bot, line(bot, SELL_WHEAT, 1, new SlotUse(0, 20, new ItemStack(Items.COBBLESTONE))));
        refused(scene, "hotbar, more than there is", bot, line(bot, SELL_WHEAT, 3, use(bot, 0, 60)));
        scene.trade("wheat from the hotbar, clicked there", bot, TradeReason.OK, line(bot, SELL_WHEAT, 1, use(bot, 0, 20)));
        same(bot.item(0).getCount() + " " + bot.item(9).getCount(), "20 64", "taken from the named slot only");
        bot.set(38, box(new ItemStack(Items.DIRT))).set(40, new ItemStack(Items.WHEAT, 64));
        refused(scene, "armor", bot, line(bot, SELL_BOX, 1, use(bot, 38, 1)));
        refused(scene, "offhand", bot, line(bot, SELL_WHEAT, 1, use(bot, 40, 20)));
        scene.trade("emeralds from the hotbar are money", bot, TradeReason.OK, line(bot, BUY_BREAD, 3));
    }

    private static void offers(Scene scene) {
        Bot bot = scene.customer();
        TradeLine honest = line(bot, BUY_BREAD, 1);
        refused(scene, "the same offer twice", bot, honest, honest);
        for (int index : new int[] {-1, bot.offers().size(), 1000, Integer.MAX_VALUE, Integer.MIN_VALUE}) refused(scene, "offer " + index, bot, new TradeLine(index, 6, honest.costA(), honest.costB(), honest.result(), List.of()));
        for (int number : new int[] {-1, 1, 5, Integer.MAX_VALUE}) scene.expect("request number " + number, bot, new TradeRequest(bot.containerId(), number, List.of(honest)), TradeReason.OUTDATED);
        scene.expect("nothing", bot, bot.request(List.of()), TradeReason.NOTHING_ON_TABLE);
    }

    private static void prices(Scene scene) {
        Bot bot = scene.customer();
        TradeLine honest = line(bot, BUY_CAKE, 1);
        refused(scene, "lower price", bot, new TradeLine(BUY_CAKE, 1, new ItemStack(Items.EMERALD), ItemStack.EMPTY, honest.result(), List.of()));
        refused(scene, "no price", bot, new TradeLine(BUY_CAKE, 1, ItemStack.EMPTY, ItemStack.EMPTY, honest.result(), List.of()));
        refused(scene, "other goods", bot, new TradeLine(BUY_CAKE, 1, honest.costA(), ItemStack.EMPTY, new ItemStack(Items.NETHERITE_BLOCK), List.of()));
        refused(scene, "more goods", bot, new TradeLine(BUY_CAKE, 1, honest.costA(), ItemStack.EMPTY, new ItemStack(Items.CAKE, 64), List.of()));
        refused(scene, "second price made up", bot, new TradeLine(BUY_CAKE, 1, honest.costA(), new ItemStack(Items.DIRT), honest.result(), List.of()));
        TradeRequest request = bot.request(List.of(honest));
        bot.offers().get(BUY_CAKE).addToSpecialPriceDiff(3);
        scene.expect("the price has changed", bot, request, TradeReason.OFFERS_CHANGED);
        scene.trade("with the new price", bot, TradeReason.OK, line(bot, BUY_CAKE, 1));
    }

    private static void noMenu(Scene scene) {
        Bot bot = scene.customer(), other = scene.bot();
        Scene.stock(other);
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        scene.expect("menu of somebody else", other, request, TradeReason.MENU_CLOSED);
        scene.expect("own inventory", other, new TradeRequest(other.containerId(), 0, request.lines()), TradeReason.MENU_CLOSED);
        check(!other.open((Entity) scene.merchants.getFirst()), "the second player got the merchant too");
        for (int id : new int[] {-1, 0, bot.containerId() + 1, Integer.MAX_VALUE}) scene.expect("menu " + id, bot, new TradeRequest(id, 0, request.lines()), TradeReason.MENU_CLOSED);
        scene.step("close", bot::close);
        scene.expect("after closing", bot, request, TradeReason.MENU_CLOSED);
        scene.step("reroll after closing", () -> bot.send(new RerollRequest(request.containerId(), 0)));
    }

    private static void unable(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        bot.player().setGameMode(GameType.SPECTATOR);
        check(!scene.trade("spectator", bot, request).ok(), "spectator traded");
        bot.player().setGameMode(GameType.SURVIVAL);
        bot.player().setHealth(0);
        check(!scene.trade("dead", bot, request).ok(), "dead player traded");
        bot.player().setHealth(20);
    }

    private static void tooFar(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        bot.player().teleportTo(scene.level, scene.origin.getX() + 0.5, scene.origin.getY(), scene.origin.getZ() - 7, 0, 0);
        scene.expect("9 blocks away", bot, request, TradeReason.TOO_FAR);
        same(bot.reroll(), TradeReason.TOO_FAR, "reroll 9 blocks away");
        bot.goHome();
        scene.expect("back again", bot, request, TradeReason.OK);
    }

    private static void manyLines(Scene scene) {
        Bot bot = scene.bot();
        bot.set(1, new ItemStack(Items.EMERALD_BLOCK, 64));
        var list = Deals.of();
        for (int i = 0; i < 70; i++) list.add(offer(Items.EMERALD, 1, new ItemStack(Items.APPLE)));
        scene.villager("minecraft:farmer", 1, list);
        scene.open(bot);
        List<TradeLine> lines = new ArrayList<>();
        for (int i = 0; i < 70; i++) lines.add(line(bot, i, 1));
        scene.expect("64 offers in one trade", bot, bot.request(lines.subList(0, TradeRequest.MAX_LINES)), TradeReason.OK);
        try {
            bot.send(bot.request(lines));
            Scene.fail("70 lines went through");
        } catch (io.netty.handler.codec.EncoderException | DecoderException expected) {
            // the packet does not even get to the server thread
        }
    }

    /** Whatever arrives: reading it either works or fails cleanly, and never eats all memory. */
    private static void brokenPackets(Scene scene) {
        Bot bot = scene.customer();
        RegistryFriendlyByteBuf whole = buffer(scene);
        TradeRequest.STREAM_CODEC.encode(whole, bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20)), line(bot, PICKAXE_TO_DIAMONDS, 1, use(bot, 13, 1)))));
        for (int length = 0; length < whole.readableBytes(); length++) {
            RegistryFriendlyByteBuf part = buffer(scene);
            part.writeBytes(whole, 0, length);
            try {
                TradeRequest.STREAM_CODEC.decode(part);
                Scene.fail("a packet cut after " + length + " bytes was read");
            } catch (DecoderException | IndexOutOfBoundsException expected) {
                // fine: the connection drops it
            }
        }
        for (int count : new int[] {TradeRequest.MAX_LINES + 1, 1_000_000, Integer.MAX_VALUE, -1}) {
            RegistryFriendlyByteBuf huge = buffer(scene);
            huge.writeVarInt(1).writeVarInt(0).writeVarInt(count);
            try {
                TradeRequest.STREAM_CODEC.decode(huge);
                Scene.fail(count + " lines were read");
            } catch (DecoderException | IndexOutOfBoundsException | IllegalArgumentException expected) {
                // fine
            }
        }
        java.util.Random random = new java.util.Random(1);
        for (int i = 0; i < 20_000; i++) {
            RegistryFriendlyByteBuf noise = buffer(scene);
            noise.writeBytes(whole, 0, whole.readableBytes());
            for (int n = 1 + random.nextInt(4); n > 0; n--) noise.setByte(random.nextInt(noise.readableBytes()), random.nextInt(256));
            TradeRequest request;
            try {
                request = TradeRequest.STREAM_CODEC.decode(noise);
            } catch (RuntimeException expected) {
                continue;
            }
            scene.trade("changed bytes, attempt " + i, bot, request);
            if (i % 50 == 0) Scene.stock(bot);
        }
        scene.step("the menu still works", () -> bot.selectOffer(0));
    }

    private static RegistryFriendlyByteBuf buffer(Scene scene) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess(), ConnectionType.NEOFORGE);
    }

    /** A merchant that never runs out: the amount is only limited by the inventory, and the server must not hang. */
    private static void hugeStock(Scene scene) {
        Bot bot = scene.bot();
        for (int i = 0; i < 36; i++) bot.set(i, new ItemStack(Items.EMERALD_BLOCK, 64));
        scene.villager("minecraft:farmer", 1, of(offer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD), null, new ItemStack(Items.APPLE), Integer.MAX_VALUE, 0),
            offer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD_BLOCK), null, new ItemStack(Items.EMERALD), Integer.MAX_VALUE, 0)));
        scene.open(bot);
        refused(scene, "as many as an int can hold", bot, pieces(bot, 0, Integer.MAX_VALUE));
        refused(scene, "a million", bot, pieces(bot, 0, 1_000_000));
        refused(scene, "72 full slots of the same", bot, line(bot, 1, 72 * 64, Collections.nCopies(72, use(bot, 9, 64)).toArray(SlotUse[]::new)));
        for (int i = 9; i < 36; i++) bot.set(i, ItemStack.EMPTY);
        scene.trade("27 stacks at once", bot, TradeReason.OK, line(bot, 0, 27 * 64 - 64));
    }
}
