package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Deals.*;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.RerollRequest;
import com.drehverschluss.tradescope.network.TradeRequest;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

/** A: when things happen. */
final class TimingTests {
    private TimingTests() {}

    static void register() {
        for (int times : new int[] {2, 5, 100}) TestList.add("a1_same_request_" + times + "_times", scene -> sameRequest(scene, times));
        TestList.add("a1_new_requests_before_the_answer", TimingTests::beforeTheAnswer);
        events().forEach((name, event) -> {
            TestList.add("a2_" + name + "_then_trade", scene -> eventThenTrade(scene, event));
            TestList.add("a2_trade_then_" + name, scene -> tradeThenEvent(scene, event));
        });
        TestList.add("a2_disconnect_then_trade", TimingTests::disconnectThenTrade);
        TestList.add("a3_disconnect_before_the_answer", TimingTests::disconnectBeforeAnswer);
        TestList.add("a3_disconnect_with_items_in_the_vanilla_slots", TimingTests::disconnectWithPayment);
    }

    private static void sameRequest(Scene scene, int times) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20)), line(bot, BUY_BREAD, 2)));
        scene.step("sent " + times + " times in one tick", () -> { for (int i = 0; i < times; i++) bot.send(request); });
        same(bot.offers().get(SELL_WHEAT).getUses(), 1, "sold once");
        for (int i = 0; i < 3; i++) scene.expect("again in a later tick", bot, request, TradeReason.OUTDATED);
        scene.trade("the next trade works", bot, TradeReason.OK, line(bot, SELL_WHEAT, 1, use(bot, 9, 20)));
        same(bot.offers().get(BUY_BREAD).getUses(), 2, "bought once");
    }

    /** Different requests, all sent before the client has seen the first answer. */
    private static void beforeTheAnswer(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest first = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        TradeRequest second = bot.request(List.of(line(bot, BUY_CAKE, 1)));
        RerollRequest reroll = new RerollRequest(bot.containerId(), bot.revision());
        scene.step("three requests with the same number", () -> { bot.send(first); bot.send(second); bot.send(reroll); });
        same(bot.offers().get(SELL_WHEAT).getUses() + " " + bot.offers().get(BUY_CAKE).getUses(), "1 0", "only the first one counts");
    }

    private static Map<String, Consumer<Bot>> events() {
        Map<String, Consumer<Bot>> events = new LinkedHashMap<>();
        events.put("close", Bot::close);
        events.put("die", bot -> {
            // Graves of other mods are not counted, so the player keeps the items if there is such a mod.
            bot.player().level().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(Mods.loaded("tombstone") || Mods.loaded("quark"), null);
            bot.die();
        });
        events.put("change_dimension", bot -> {
            ServerLevel nether = bot.player().getServer().getLevel(Level.NETHER);
            bot.player().changeDimension(new DimensionTransition(nether, new Vec3(0.5, 100, 0.5), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
        });
        events.put("teleport", bot -> bot.player().teleportTo(bot.player().serverLevel(), bot.player().getX() + 40, bot.player().getY(), bot.player().getZ(), 0, 0));
        events.put("become_spectator", bot -> bot.player().setGameMode(GameType.SPECTATOR));
        return events;
    }

    private static void eventThenTrade(Scene scene, Consumer<Bot> event) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20)), line(bot, BUY_BREAD, 1)));
        RerollRequest reroll = new RerollRequest(bot.containerId(), bot.revision());
        scene.step("event and trade in one tick", () -> { event.accept(bot); bot.send(request); bot.send(reroll); });
        same(((net.minecraft.world.item.trading.Merchant) scene.merchants.getFirst()).getOffers().get(SELL_WHEAT).getUses(), 0, "refused, booked");
        check(bot.client.answers.stream().skip(1).noneMatch(answer -> answer.reason().ok()), "nothing was allowed");
    }

    private static void tradeThenEvent(Scene scene, Consumer<Bot> event) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20)), line(bot, BUY_BREAD, 1)));
        scene.step("trade and event in one tick", () -> { bot.send(request); event.accept(bot); });
        same(((net.minecraft.world.item.trading.Merchant) scene.merchants.getFirst()).getOffers().get(SELL_WHEAT).getUses(), 1, "booked, answers " + bot.client.answers.stream().map(answer -> answer.reason()).toList() + ", offers " + ((net.minecraft.world.item.trading.Merchant) scene.merchants.getFirst()).getOffers().stream().map(offer -> Deals.text(offer) + " " + offer.getUses()).toList());
        scene.step("and again", () -> bot.send(request));
        same(((net.minecraft.world.item.trading.Merchant) scene.merchants.getFirst()).getOffers().get(SELL_WHEAT).getUses(), 1, "booked once");
    }

    /** The packet was on its way when the connection ended: the player object is no longer in the game. */
    private static void disconnectThenTrade(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 1, use(bot, 9, 20))));
        scene.step("leave, late packet, come back", () -> { bot.disconnect(); bot.send(request); bot.join(); });
        same(scene.merchants.getFirst().getOffers().get(SELL_WHEAT).getUses(), 0, "booked");
        check(scene.merchants.getFirst().getTradingPlayer() == null, "the merchant is free again");
    }

    private static void disconnectBeforeAnswer(Scene scene) {
        Bot bot = scene.customer();
        TradeRequest request = bot.request(List.of(line(bot, SELL_WHEAT, 2, use(bot, 9, 40)), line(bot, BUY_CAKE, 1)));
        scene.step("trade, connection lost, come back", () -> { bot.send(request); bot.disconnect(); bot.join(); });
        same(Ledger.of(bot.player()).count(Items.CAKE), 1L, "cakes after coming back");
        same(scene.merchants.getFirst().getOffers().get(SELL_WHEAT).getUses(), 2, "booked");
    }

    private static void disconnectWithPayment(Scene scene) {
        Bot bot = scene.customer();
        scene.step("vanilla picks an offer", () -> bot.selectOffer(SELL_WHEAT));
        TradeRequest request = bot.request(List.of(line(bot, COBBLE_TO_CLAY, 1, use(bot, 14, 10))));
        scene.step("trade, connection lost, come back", () -> { bot.send(request); bot.disconnect(); bot.join(); });
    }
}
