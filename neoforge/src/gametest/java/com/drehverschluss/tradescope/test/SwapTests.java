package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.swap.OfferedItem;
import com.drehverschluss.tradescope.network.swap.SwapConfirm;
import com.drehverschluss.tradescope.network.swap.SwapOffer;
import com.drehverschluss.tradescope.network.swap.SwapSay;
import com.drehverschluss.tradescope.network.swap.SwapTalk;
import com.drehverschluss.tradescope.network.swap.SwapTalk.Kind;
import com.drehverschluss.tradescope.swap.Places;
import com.drehverschluss.tradescope.swap.SwapEnd;
import com.drehverschluss.tradescope.swap.SwapTrouble;
import com.drehverschluss.tradescope.trade.SlotUse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

/** J: two players trade with each other. Every step is counted by {@link Scene#step}. */
final class SwapTests {
    /** The seconds in which nothing may change, in ticks. */
    static final int QUIET = 5 * 20;

    private SwapTests() {}

    static void register() {
        TestList.add("j1_both_confirm_in_one_tick", SwapTests::bothConfirm);
        TestList.add("j1_change_between_the_confirmations", SwapTests::changeBetween);
        TestList.add("j1_leave_between_the_confirmations", SwapTests::leaveBetween);
        events().forEach((name, event) -> {
            TestList.add("j2_" + name + "_before_the_last_confirmation", scene -> eventBefore(scene, name, event, false));
            TestList.add("j2_" + name + "_in_the_tick_of_the_last_confirmation", scene -> eventBefore(scene, name, event, true));
            TestList.add("j2_" + name + "_after_the_swap", scene -> eventAfter(scene, name, event));
        });
        TestList.add("j3_two_trades_at_once", SwapTests::twoAtOnce);
        TestList.add("j4_no_room", SwapTests::noRoom);
        TestList.add("j4_room_vanishes_after_a_confirmation", SwapTests::roomVanishes);
        TestList.add("j4_no_room_on_both_sides", SwapTests::noRoomForBoth);
        TestList.add("j4_full_inventories", SwapTests::fullInventories);
        TestList.add("j5_five_quiet_seconds", SwapTests::quiet);
        TestList.add("j5_what_does_not_start_the_time_again", SwapTests::whatIsHarmless);
        TestList.add("j5_used_up_or_moved", SwapTests::usedUp);
        TestList.add("j6_forged_offers", SwapTests::forgedOffers);
        TestList.add("j6_forged_confirmations", SwapTests::forgedConfirmations);
        TestList.add("j6_pointing", SwapTests::pointing);
        for (int every : new int[] {1, 20, 60}) TestList.add("j7_item_that_changes_every_" + every + "_ticks", scene -> restless(scene, every));
        TestList.add("j7_when_it_rests", SwapTests::calm);
        TestList.add("j7_another_item_in_its_place", SwapTests::anotherItem);
        TestList.add("j8_special_items", SwapTests::specialItems);
        TestList.add("j8_box_too_large_for_a_packet", SwapTests::hugeBox);
        TestList.add("j9_nothing_and_gifts", SwapTests::gifts);
        TestList.add("j10_hidden_inventory", SwapTests::hidden);
        TestList.add("j10_ticks_change_nothing", SwapTests::harmlessTicks);
        TestList.add("j10_showing_an_item", SwapTests::showing);
        TestList.add("j11_chat", SwapTests::chat);
        TestList.add("j11_chat_leaves_no_trace", SwapTests::noTrace);
        TestList.add("j15_hotbar", SwapTests::hotbar);
    }

    /** Two players with different things, close to each other, in the middle of a trade. */
    static Bot[] trading(Scene scene) {
        Bot a = scene.bot(), b = scene.bot();
        for (Bot bot : new Bot[] {a, b}) {
            bot.player().getInventory().clearContent();
            bot.settings(true, true);
        }
        a.set(0, new ItemStack(Items.DIAMOND_SWORD)).set(9, new ItemStack(Items.DIAMOND, 20)).set(10, new ItemStack(Items.WHEAT, 64)).set(11, new ItemStack(Items.WHEAT, 10)).set(12, InventoryTests.named("A"));
        b.set(0, new ItemStack(Items.BREAD, 30)).set(9, new ItemStack(Items.EMERALD, 40)).set(10, new ItemStack(Items.IRON_INGOT, 50)).set(20, InventoryTests.named("B"));
        open(scene, a, b);
        return new Bot[] {a, b};
    }

    static void open(Scene scene, Bot a, Bot b) {
        scene.pass(40);
        scene.step("ask and accept", () -> { a.ask(b); b.ask(a); });
        check(a.client.swap != null && b.client.swap != null, "the trade has begun: " + a.client.chat + " " + b.client.chat);
        same(a.client.swap.swap(), b.client.swap.swap(), "the same trade");
        same(a.client.swap.name() + " " + b.client.swap.name(), b.player().getScoreboardName() + " " + a.player().getScoreboardName(), "names");
    }

    static boolean traded(Bot bot) {
        bot.read();
        return bot.client.talk.stream().anyMatch(line -> line.kind() == Kind.DONE);
    }

    private static void trades(Bot[] bots, int times, String what) {
        for (Bot bot : bots) {
            bot.read();
            same(bot.client.talk.stream().filter(line -> line.kind() == Kind.DONE).count(), (long) times, what + ": finished trades");
        }
    }

    private static String owned(Bot bot) {
        Ledger ledger = Ledger.of(bot.player());
        return ledger.money() + " " + ledger;
    }

    /** The usual deal: 5 diamonds for 12 emeralds, quiet for long enough. */
    private static Bot[] agreed(Scene scene) {
        Bot[] bots = trading(scene);
        scene.step("offers", () -> { bots[0].offer(9, 5); bots[1].offer(9, 12); });
        scene.pass(QUIET);
        return bots;
    }

    // ---------------------------------------------------------------- J1

    private static void bothConfirm(Scene scene) {
        Bot[] bots = agreed(scene);
        scene.step("both in one tick", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 1, "both");
        same(bots[0].player().getInventory().countItem(Items.EMERALD) + " " + bots[1].player().getInventory().countItem(Items.DIAMOND), "12 5", "exchanged");
        scene.step("again in the same tick", () -> { for (int i = 0; i < 5; i++) for (Bot bot : bots) bot.confirm(); });
        trades(bots, 1, "sent again");
        same(bots[0].client.view.own().size() + " " + bots[0].client.view.theirs().size() + " " + bots[0].client.view.quiet(), "0 0 0", "the window is empty for the next trade");
        scene.step("the next trade", () -> { bots[0].offer(10, 64); bots[1].offer(0, 30); });
        scene.pass(QUIET);
        scene.step("both", () -> { bots[1].confirm(); bots[0].confirm(); });
        trades(bots, 2, "a second trade in the same window");
    }

    private static void changeBetween(Scene scene) {
        Bot[] bots = agreed(scene);
        int seen = bots[1].client.view.state();
        scene.step("one confirms, changes, the other one confirms what was there before", () -> { bots[0].confirm(); bots[0].offer(9, 1); bots[1].confirm(seen, true); });
        trades(bots, 0, "old state");
        for (Bot bot : bots) check(!bot.client.view.ready() && !bot.client.view.theyReady() && bot.client.view.quiet() == QUIET, "both confirmations are gone and the time starts again: " + bot.client.view);
        scene.pass(QUIET);
        scene.step("confirm, then the other one changes in the same tick", () -> { bots[0].confirm(); bots[1].offer(9, 11); bots[1].confirm(); });
        trades(bots, 0, "changed by the second one");
        scene.pass(QUIET);
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 1, "the last state");
        same(bots[0].player().getInventory().countItem(Items.EMERALD) + " " + bots[1].player().getInventory().countItem(Items.DIAMOND), "11 1", "exactly the last offers");
    }

    private static void leaveBetween(Scene scene) {
        Bot[] bots = agreed(scene);
        int id = bots[0].swapId(), state = bots[0].client.view.state();
        String a = owned(bots[0]), b = owned(bots[1]);
        scene.step("one confirms and leaves, the other one confirms", () -> { bots[0].confirm(); bots[0].leave(); bots[1].packet(SwapConfirm.STREAM_CODEC, new SwapConfirm(id, state, true)); });
        same(owned(bots[0]) + owned(bots[1]), a + b, "nothing has moved");
        same(bots[1].client.ended.reason() + " " + bots[1].client.ended.own() + " " + bots[0].client.ended.own(), "LEFT false true", "reason");
        scene.step("late packets", () -> { for (Bot bot : bots) { bot.packet(SwapConfirm.STREAM_CODEC, new SwapConfirm(id, state, true)); bot.packet(SwapOffer.STREAM_CODEC, new SwapOffer(id, 99, List.of())); } });
        same(owned(bots[0]) + owned(bots[1]), a + b, "nothing has moved after late packets");
    }

    // ---------------------------------------------------------------- J2

    private static Map<String, Consumer<Bot>> events() {
        Map<String, Consumer<Bot>> events = new LinkedHashMap<>();
        events.put("disconnect", Bot::disconnect);
        events.put("die", bot -> {
            bot.player().level().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
            bot.die();
        });
        events.put("change_dimension", bot -> {
            ServerLevel nether = bot.player().getServer().getLevel(Level.NETHER);
            bot.player().changeDimension(new DimensionTransition(nether, new Vec3(0.5, 100, 0.5), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
        });
        events.put("walk_away", bot -> bot.player().teleportTo(bot.player().serverLevel(), bot.player().getX() + 10, bot.player().getY(), bot.player().getZ(), 0, 0));
        events.put("become_spectator", bot -> bot.player().setGameMode(GameType.SPECTATOR));
        events.put("open_a_chest", bot -> bot.player().openMenu(chest()));
        events.put("take_damage", bot -> { Mods.set(bot.player(), net.minecraft.server.level.ServerPlayer.class, "spawnInvulnerableTime", 0); bot.player().invulnerableTime = 0; bot.player().hurt(bot.player().damageSources().generic(), 2); });
        return events;
    }

    private static MenuProvider chest() {
        return new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory), Component.literal("chest"));
    }

    private static void eventBefore(Scene scene, String name, Consumer<Bot> event, boolean sameTick) {
        Bot[] bots = agreed(scene);
        int id = bots[0].swapId(), state = bots[0].client.view.state();
        long diamonds = bots[1].player().getInventory().countItem(Items.DIAMOND);
        scene.step("the first one confirms", bots[0]::confirm);
        Bot leaving = bots[name.length() % 2], other = bots[1 - name.length() % 2];
        if (name.equals("disconnect")) event.accept(leaving); // nobody counts the items of a player who is gone
        else scene.step(name, () -> { event.accept(leaving); if (sameTick) bots[1].packet(SwapConfirm.STREAM_CODEC, new SwapConfirm(id, state, true)); });
        scene.pass(1);
        if (other.online()) {
            other.read();
            check(other.client.ended != null, name + " ends the trade");
            check(!other.client.ended.own(), name + ": the other one is the reason");
        }
        Runnable late = () -> bots[1].packet(SwapConfirm.STREAM_CODEC, new SwapConfirm(id, state, true));
        if (name.equals("disconnect")) late.run();
        else scene.step("the second one confirms too late", late);
        for (Bot bot : bots) check(bot.client.talk.stream().noneMatch(line -> line.kind() == Kind.DONE), name + ": nothing was exchanged");
        same((long) bots[1].player().getInventory().countItem(Items.DIAMOND), diamonds, name + ": diamonds of the second one");
        if (name.equals("disconnect")) {
            leaving.join();
            same(leaving.player().getInventory().countItem(Items.DIAMOND) + leaving.player().getInventory().countItem(Items.EMERALD) > 0, true, "everything is still there after coming back");
        }
    }

    private static void eventAfter(Scene scene, String name, Consumer<Bot> event) {
        Bot[] bots = agreed(scene);
        Runnable all = () -> { bots[0].confirm(); bots[1].confirm(); event.accept(bots[0]); };
        if (name.equals("disconnect")) {
            all.run();
            bots[0].join();
        } else scene.step("confirm and " + name + " in one tick", all);
        check(bots[1].client.talk.stream().anyMatch(line -> line.kind() == Kind.DONE) || traded(bots[1]), "exchanged before that");
        same(bots[0].player().getInventory().countItem(Items.EMERALD) + " " + bots[1].player().getInventory().countItem(Items.DIAMOND), "12 5", name + ": both have what they agreed to");
        same(bots[0].player().getInventory().countItem(Items.DIAMOND) + " " + bots[1].player().getInventory().countItem(Items.EMERALD), "15 28", name + ": and only the rest of their own");
    }

    // ---------------------------------------------------------------- J3 and J4

    private static void twoAtOnce(Scene scene) {
        Bot[] bots = trading(scene);
        Bot third = scene.bot();
        third.settings(true, true);
        third.set(9, new ItemStack(Items.GOLD_INGOT, 7));
        int id = bots[0].swapId();
        scene.pass(40);
        scene.step("a third player asks", () -> { third.ask(bots[0]); bots[0].ask(third); });
        check(third.client.swap == null && bots[0].swapId() == id, "nobody is in two trades: " + third.client.chat);
        scene.step("offers", () -> { bots[0].offer(9, 5); bots[1].offer(9, 12); });
        scene.pass(QUIET);
        int state = bots[0].client.view.state();
        String before = owned(third);
        scene.step("the third player uses the number of the others", () -> {
            third.packet(SwapOffer.STREAM_CODEC, new SwapOffer(id, 1, OfferedItem.of(List.of(new SlotUse(9, 7, new ItemStack(Items.GOLD_INGOT))), scene.level.registryAccess())));
            for (int i = 0; i < 3; i++) third.packet(SwapConfirm.STREAM_CODEC, new SwapConfirm(id, state, true));
            third.packet(SwapSay.STREAM_CODEC, new SwapSay(id, "hello"));
        });
        same(owned(third), before, "the third player has the same as before");
        check(bots[0].client.view.state() == state && !bots[0].client.view.theyReady() && bots[0].client.talk.stream().noneMatch(line -> line.kind() == Kind.SAID), "and has changed nothing");
        scene.step("wrong number of a trade", () -> { for (int wrong : new int[] {-1, 0, id + 1, Integer.MAX_VALUE}) for (Bot bot : bots) bot.packet(SwapConfirm.STREAM_CODEC, new SwapConfirm(wrong, state, true)); });
        trades(bots, 0, "wrong number");
    }

    /** The signs of both players and whether the time runs, as this one sees it. */
    private static String signs(Bot bot) {
        bot.read();
        return bot.client.view.trouble() + " " + bot.client.view.theirTrouble() + " " + (bot.client.view.running() ? "runs" : "stands at " + bot.client.view.quiet());
    }

    private static void noRoom(Scene scene) {
        Bot[] bots = trading(scene);
        bots[1].fill(new ItemStack(Items.DIRT));
        scene.step("offers", () -> { bots[0].offer(12, 1); bots[1].offer(9, 3); });
        same(signs(bots[0]) + ", " + signs(bots[1]), "NONE NO_ROOM stands at 100, NO_ROOM NONE stands at 100", "both see who has no room, from the first moment");
        scene.pass(3 * QUIET);
        same(signs(bots[0]) + ", " + signs(bots[1]), "NONE NO_ROOM stands at 100, NO_ROOM NONE stands at 100", "the time stands still");
        scene.step("both confirm anyway", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 0, "no room");
        scene.step("a whole stack makes room", () -> bots[1].offer(9, 40));
        same(signs(bots[0]), "NONE NONE runs", "now it runs");
        scene.pass(QUIET - 1);
        scene.step("too early", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 0, "the whole time is needed");
        scene.pass(1);
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 1, "the place of the own items counts");
    }

    private static void noRoomForBoth(Scene scene) {
        Bot[] bots = trading(scene);
        for (Bot bot : bots) bot.fill(new ItemStack(Items.DIRT));
        scene.step("two swords for some of a stack", () -> { bots[0].offer(9, 1); bots[1].offer(9, 1); });
        same(signs(bots[0]), "NO_ROOM NO_ROOM stands at 100", "no room on both sides");
        bots[0].set(30, ItemStack.EMPTY);
        scene.pass(4);
        same(signs(bots[1]), "NO_ROOM NONE stands at 100", "one of them has made room");
        bots[1].set(30, ItemStack.EMPTY);
        scene.pass(4);
        same(signs(bots[1]), "NONE NONE runs", "both have");
        scene.pass(QUIET);
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 1, "room for both");
    }

    private static void roomVanishes(Scene scene) {
        Bot[] bots = trading(scene);
        scene.step("offers", () -> { bots[0].offer(12, 1); bots[1].offer(9, 3); });
        scene.pass(QUIET);
        scene.step("the first one confirms", bots[1]::confirm);
        bots[1].fill(new ItemStack(Items.DIRT));
        scene.step("no room any more", bots[0]::confirm);
        trades(bots, 0, "no room any more");
        same(signs(bots[0]) + " " + bots[0].client.view.theyReady(), "NONE NO_ROOM stands at 100 false", "back to five, and nobody has agreed any more");
        bots[1].set(30, ItemStack.EMPTY);
        scene.pass(4);
        same(signs(bots[0]), "NONE NONE runs", "room again");
        scene.step("too early", () -> { bots[1].confirm(); bots[0].confirm(); });
        trades(bots, 0, "the time starts from the beginning");
        scene.pass(QUIET);
        scene.step("both", () -> { bots[1].confirm(); bots[0].confirm(); });
        trades(bots, 1, "room again");
    }

    private static void fullInventories(Scene scene) {
        Bot[] bots = trading(scene);
        bots[0].fill(new ItemStack(Items.DIRT));
        bots[1].fill(new ItemStack(Items.STONE));
        scene.step("sword for sword", () -> { bots[0].offer(12, 1); bots[1].offer(20, 1); });
        scene.pass(QUIET);
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 1, "both inventories full");
        same(bots[0].item(12).getHoverName().getString() + bots[1].item(20).getHoverName().getString(), "BA", "exchanged");
    }

    // ---------------------------------------------------------------- J5

    private static void quiet(Scene scene) {
        Bot[] bots = trading(scene);
        scene.step("offers", () -> { bots[0].offer(9, 5); bots[1].offer(9, 12); });
        same(bots[0].client.view.quiet(), QUIET, "the whole time");
        scene.pass(QUIET - 1);
        scene.step("one tick too early", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 0, "too early");
        check(!bots[0].client.view.ready(), "too early does not count later either");
        scene.step("a change in the last tick", () -> bots[1].offer(9, 11));
        scene.pass(QUIET - 1);
        scene.step("still too early", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 0, "the time has started again");
        scene.pass(1);
        scene.step("now", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 1, "after exactly five seconds");
    }

    private static void whatIsHarmless(Scene scene) {
        Bot[] bots = agreed(scene);
        int state = bots[0].client.view.state();
        scene.step("confirm", bots[0]::confirm);
        check(bots[1].client.view.theyReady() && !bots[1].client.view.ready() && bots[1].client.view.quiet() == 0 && bots[0].client.view.ready() && !bots[0].client.view.theyReady(), "one waits, for the other one a click is enough");
        scene.step("take it back", () -> bots[0].confirm(state, false));
        check(!bots[1].client.view.theyReady() && bots[0].client.view.quiet() == 0, "taken back, the time does not start again");
        scene.step("confirm", bots[0]::confirm);
        scene.step("chat, moving things around, the same offer again", () -> {
            bots[1].say("ok?");
            ItemStack diamonds = bots[0].item(9);
            bots[0].set(9, bots[0].item(11)).set(11, diamonds);
            bots[0].set(25, bots[0].item(12)).set(12, ItemStack.EMPTY);
        });
        scene.pass(4);
        check(bots[0].client.view.ready() && bots[0].client.view.state() == state && bots[0].client.view.quiet() == 0, "still confirmed: " + bots[0].client.view);
        same(bots[0].client.view.own().getFirst().slot(), 11, "the offer follows the moved item");
        same(bots[1].client.view.theirs().getFirst().slot(), 11, "also for the other one");
        scene.step("the other one", bots[1]::confirm);
        trades(bots, 1, "harmless things");
    }

    private static void usedUp(Scene scene) {
        Bot[] bots = agreed(scene);
        scene.step("confirm", bots[0]::confirm);
        bots[0].item(9).shrink(17); // three are left of five
        scene.foreign(new ItemStack(Items.DIAMOND), 0);
        scene.pass(4);
        check(!bots[0].client.view.ready() && bots[0].client.view.quiet() > QUIET - 4, "used up: a change");
        same(Places.of(bots[1].client.view.theirs()).toString(), "[3 minecraft:diamond]", "what is left");
        same(bots[1].client.talk.getLast().kind() + " " + bots[1].client.talk.getLast().count() + " " + bots[1].client.talk.getLast().own(), "REMOVED 2 false", "it is said");
        scene.pass(QUIET);
        scene.step("thrown away in the tick of the confirmation", () -> {
            bots[1].confirm();
            bots[0].player().drop(bots[0].player().getInventory().removeItem(9, 3), false);
            bots[0].confirm();
        });
        trades(bots, 0, "thrown away");
        check(bots[1].client.view.theirs().isEmpty(), "nothing of it is offered any more");
    }

    // ---------------------------------------------------------------- J6

    private static void forgedOffers(Scene scene) {
        Bot[] bots = trading(scene);
        ItemStack diamond = new ItemStack(Items.DIAMOND);
        for (int slot : new int[] {-1, -9, 36, 38, 40, 41, 1000, Integer.MIN_VALUE, Integer.MAX_VALUE}) refused(scene, bots, "slot " + slot, new SlotUse(slot, 1, diamond));
        for (int count : new int[] {0, -1, -64, Integer.MIN_VALUE}) refused(scene, bots, "count " + count, new SlotUse(9, count, diamond));
        refused(scene, bots, "no item", new SlotUse(9, 1, ItemStack.EMPTY));
        for (Object[] one : new Object[][] {{"another item", new SlotUse(9, 5, new ItemStack(Items.NETHER_STAR)), "[]"}, {"an empty slot", new SlotUse(30, 5, diamond), "[5 minecraft:diamond]"}, {"more than there is", new SlotUse(9, 64, diamond), "[20 minecraft:diamond]"},
            {"far too much", new SlotUse(9, Integer.MAX_VALUE, diamond), "[20 minecraft:diamond]"}, {"another name", new SlotUse(12, 1, InventoryTests.named("X")), "[]"}}) {
            scene.step((String) one[0], () -> bots[0].offer(List.of((SlotUse) one[1])));
            same(Places.of(bots[1].client.view.theirs()).toString(), one[2], one[0] + ": only what is really there");
        }
        scene.step("the same slot many times", () -> bots[0].offer(List.of(new SlotUse(9, 20, diamond), new SlotUse(9, 20, diamond), new SlotUse(9, Integer.MAX_VALUE, diamond))));
        same(Places.of(bots[1].client.view.theirs()).toString(), "[20 minecraft:diamond]", "counted once");
        for (int i = 13; i < 30; i++) bots[0].set(i, InventoryTests.named("N" + i));
        int state = bots[1].client.view.state();
        scene.step("eleven places", () -> bots[0].offer(java.util.stream.IntStream.range(13, 24).mapToObj(i -> new SlotUse(i, 1, bots[0].item(i).copyWithCount(1))).toList()));
        same(bots[1].client.view.state(), state, "eleven places are not allowed");
        scene.step("ten places", () -> bots[0].offer(java.util.stream.IntStream.range(13, 23).mapToObj(i -> new SlotUse(i, 1, bots[0].item(i).copyWithCount(1))).toList()));
        same(bots[1].client.view.theirs().size(), 10, "ten places are");
        scene.pass(QUIET);
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 1, "after all that");
    }

    private static void refused(Scene scene, Bot[] bots, String what, SlotUse use) {
        int state = bots[1].client.view.state();
        scene.step(what, () -> bots[0].packet(SwapOffer.STREAM_CODEC, new SwapOffer(bots[0].swapId(), 7, List.of(new OfferedItem(use, true)))));
        same(bots[1].client.view.state() + " " + bots[1].client.view.theirs(), state + " []", what + " changes nothing");
        same(bots[0].client.view.number(), 7, what + " is answered");
    }

    private static void forgedConfirmations(Scene scene) {
        Bot[] bots = agreed(scene);
        int state = bots[0].client.view.state();
        scene.step("wrong states", () -> { for (int wrong : new int[] {state - 1, state + 1, 0, -1, Integer.MAX_VALUE, Integer.MIN_VALUE}) for (Bot bot : bots) bot.confirm(wrong, true); });
        trades(bots, 0, "wrong state");
        check(!bots[0].client.view.ready() && !bots[1].client.view.ready(), "nobody is ready");
        scene.step("one of them for both", () -> { for (int i = 0; i < 5; i++) bots[0].confirm(state, true); });
        trades(bots, 0, "one is not two");
        scene.step("the other one", () -> bots[1].confirm(state, true));
        trades(bots, 1, "now");
    }

    private static void pointing(Scene scene) {
        Bot[] bots = trading(scene);
        same(bots[0].client.theirs[20].getHoverName().getString(), "B", "the other inventory is there");
        scene.step("point", () -> bots[0].point(20));
        SwapTalk own = bots[0].client.talk.getLast(), other = bots[1].client.talk.getLast();
        same(own.kind() + " " + own.own() + " " + own.item().getHoverName().getString() + " " + other.own() + " " + other.slot(), "POINTED true B false 20", "both see the item, the server has named it");
        int lines = bots[1].client.talk.size();
        scene.step("slots that are not there or empty", () -> { for (int slot : new int[] {-1, 36, 38, 40, 41, 100, Integer.MIN_VALUE, Integer.MAX_VALUE, 30}) bots[0].point(slot); });
        same(bots[1].client.talk.size(), lines, "nothing");
        String before = owned(bots[0]) + owned(bots[1]);
        scene.step("point at everything", () -> { for (int slot = 0; slot < 108; slot++) bots[0].point(slot % 36); });
        same(owned(bots[0]) + owned(bots[1]), before, "pointing moves nothing");
        check(bots[1].client.talk.stream().filter(line -> line.kind() == Kind.POINTED).count() <= 6 && bots[0].client.talk.getLast().kind() == Kind.TOO_FAST, "and not too often");
    }

    // ---------------------------------------------------------------- J7 and J8

    /** A backpack that collects something, or an item that is charging. */
    private static void charge(Bot bot, int slot, int value) {
        bot.item(slot).setDamageValue(value);
    }

    /** What the button shows between two packets: the client counts itself. */
    private static int seconds(Bot bot, int since) {
        return Math.max(0, Math.ceilDiv(bot.client.view.running() ? bot.client.view.quiet() - since : bot.client.view.quiet(), 20)); // stricter than the button, which leaves a little room
    }

    private static void restless(Scene scene, int every) {
        Bot[] bots = trading(scene);
        scene.step("offers", () -> { bots[0].offer(9, 2, 0, 1); bots[1].offer(9, 12); });
        charge(bots[0], 0, 1);
        scene.pass(4);
        int[] since = new int[2];
        for (int i = 5; i <= 600; i++) { // four ticks have passed since the first change
            if (i % every == 0) charge(bots[0], 0, 1 + i / every);
            Object[] before = {bots[0].client.view, bots[1].client.view};
            scene.pass(1);
            for (int n = 0; n < 2; n++) {
                since[n] = bots[n].client.view == before[n] ? since[n] + 1 : 0;
                if (seconds(bots[n], since[n]) != 5) Scene.fail("the number jumps to " + seconds(bots[n], since[n]) + " after " + i + " ticks: " + bots[n].client.view);
            }
            if (i % 25 == 0) for (Bot bot : bots) bot.confirm();
        }
        trades(bots, 0, "never quiet");
        for (Bot bot : bots) {
            int places = bot == bots[0] ? bot.client.view.restless() : bot.client.view.theirRestless();
            if (every < 40) same(signs(bot) + " " + places, (bot == bots[0] ? "CHANGING NONE" : "NONE CHANGING") + " stands at 100 2", "the sign, and only the place of the sword lights up");
            same(Places.of(bot == bots[0] ? bot.client.view.own() : bot.client.view.theirs()).size(), 2, "it is still offered");
            check(bot.client.talk.stream().noneMatch(line -> line.kind() == Kind.REMOVED), "it was never taken away");
            same(bot.client.talk.stream().filter(line -> line.kind() == Kind.CHANGED).count(), 1L, "it is said once, not again and again");
        }
    }

    private static void calm(Scene scene) {
        Bot[] bots = trading(scene);
        scene.step("offers", () -> { bots[0].offer(0, 1); bots[1].offer(9, 12); });
        charge(bots[0], 0, 7);
        scene.pass(1);
        scene.step("a player changes something meanwhile", () -> bots[1].offer(9, 13));
        same(signs(bots[1]), "NONE CHANGING stands at 100", "that does not help");
        scene.pass(38);
        same(signs(bots[1]), "NONE CHANGING stands at 100", "two seconds are needed");
        scene.pass(2);
        same(signs(bots[1]) + " " + bots[1].client.view.theirRestless(), "NONE NONE runs 0", "then the time runs, and nothing lights up");
        scene.pass(QUIET - 2);
        scene.step("too early", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 0, "two and five seconds");
        scene.pass(2);
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 1, "it rests");
        check(java.util.stream.IntStream.range(0, 36).anyMatch(i -> bots[1].item(i).getDamageValue() == 7), "with its last data");
        // taken out of the offer: nothing to wait for
        scene.step("offers", () -> { bots[0].offer(12, 1); bots[1].offer(20, 1); });
        charge(bots[0], 12, 5);
        scene.pass(4);
        same(signs(bots[1]), "NONE CHANGING stands at 100", "another item");
        scene.step("something else instead", () -> bots[0].offer(9, 1));
        same(signs(bots[1]), "NONE NONE runs", "the time runs at once");
        long said = bots[1].client.talk.stream().filter(line -> line.kind() == Kind.CHANGED).count();
        same(said, 2L, "one line for each of the two items");
    }

    /** Sorting puts another item of the same kind into the slot: that is not the offered one. */
    private static void anotherItem(Scene scene) {
        Bot[] bots = trading(scene);
        bots[0].set(13, InventoryTests.named("Precious"));
        scene.step("offer", () -> bots[0].offer(12, 1));
        ItemStack gone = bots[0].item(12).copy();
        bots[0].set(12, bots[0].item(13)).set(13, ItemStack.EMPTY);
        scene.pass(4);
        check(bots[1].client.view.theirs().isEmpty(), "the other sword is not offered instead: " + bots[1].client.view.theirs());
        bots[0].set(13, gone);
        // changed on the client only afterwards: the old picture of it is still the same thing
        scene.step("offer", () -> bots[0].offer(13, 1));
        ItemStack old = bots[0].item(13).copy();
        charge(bots[0], 13, 3);
        scene.step("the client does not know yet", () -> bots[0].offer(List.of(new SlotUse(13, 1, old), new SlotUse(9, 1, new ItemStack(Items.DIAMOND)))));
        same(bots[1].client.view.theirs().size(), 2, "both are offered");
    }

    private static void specialItems(Scene scene) {
        ServerConfig.TRADE_FULL_BOXES.set(true); // here it is about the data of the items
        Bot[] bots = trading(scene);
        ItemStack box = Deals.box(new ItemStack(Items.DIAMOND, 7)), worn = new ItemStack(Items.IRON_PICKAXE);
        box.set(DataComponents.CUSTOM_NAME, Component.literal("Box"));
        worn.setDamageValue(100);
        bots[0].set(13, box.copy()).set(14, worn.copy());
        bots[1].set(13, Deals.box(new ItemStack(Items.EMERALD, 3)));
        scene.step("offers", () -> { bots[0].offer(13, 1, 14, 1, 10, 64, 11, 6); bots[1].offer(13, 1, 20, 1); });
        same(Places.of(bots[1].client.view.theirs()).stream().map(ItemStack::getCount).toList(), List.of(1, 1, 64, 6), "places");
        scene.pass(QUIET);
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 1, "special items");
        for (ItemStack wanted : new ItemStack[] {box, worn}) check(bots[1].player().getInventory().items.stream().anyMatch(stack -> ItemStack.matches(stack, wanted)), "with all data: " + wanted);
    }

    private static void hugeBox(Scene scene) {
        ServerConfig.TRADE_FULL_BOXES.set(true); // here it is about the data of the items
        Bot[] bots = trading(scene);
        ItemStack book = new ItemStack(Items.WRITABLE_BOOK);
        List<ItemStack> books = new ArrayList<>();
        for (int i = 0; i < 27; i++) {
            ItemStack one = book.copy();
            one.set(DataComponents.CUSTOM_NAME, Component.literal(("Book " + i + " ").repeat(300)));
            books.add(one);
        }
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(books));
        bots[0].set(13, box.copy());
        List<OfferedItem> items = OfferedItem.of(List.of(new SlotUse(13, 1, box.copy()), new SlotUse(9, 1, new ItemStack(Items.DIAMOND))), scene.level.registryAccess());
        same(items.get(0).exact() + " " + items.get(1).exact(), "false true", "only the large one is named by its type");
        scene.step("offer", () -> bots[0].offer(13, 1));
        check(ItemStack.matches(Places.of(bots[1].client.view.theirs()).getFirst(), box), "the other one sees the whole box");
        scene.pass(QUIET);
        scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
        check(bots[1].player().getInventory().items.stream().anyMatch(stack -> ItemStack.matches(stack, box)), "complete");
    }

    // ---------------------------------------------------------------- J9 to J11, J15

    private static void gifts(Scene scene) {
        Bot[] bots = trading(scene);
        same(bots[0].client.view.isEmpty() + " " + bots[0].client.view.quiet(), "true 0", "nothing offered, no countdown");
        scene.step("both confirm nothing", () -> { bots[0].confirm(); bots[1].confirm(); });
        trades(bots, 0, "nothing");
        scene.step("something and back", () -> { bots[0].offer(9, 1); bots[0].offer(); });
        same(bots[0].client.view.isEmpty() + " " + bots[0].client.view.quiet(), "true 0", "nothing again, no countdown");
        scene.step("a gift", () -> bots[0].offer(9, 5));
        scene.pass(QUIET);
        scene.step("only the giver", bots[0]::confirm);
        trades(bots, 0, "the other one has to agree as well");
        scene.step("the other one", bots[1]::confirm);
        trades(bots, 1, "gift");
        same(bots[1].player().getInventory().countItem(Items.DIAMOND), 5, "given");
    }

    /** Nothing about the other inventory arrives before both want it: no items, no slots, not even in how many slots an offer lies. */
    private static void secret(Bot reader, int packets, String what) {
        reader.read();
        same(reader.client.inventoryPackets + " " + reader.client.view.shown(), packets + " false", what + ": the other inventory");
        check(reader.client.view.theirs().stream().allMatch(use -> use.slot() == -1), what + ": slots of the offer: " + reader.client.view.theirs());
        check(reader.client.talk.stream().allMatch(line -> line.slot() == -1 || line.kind() == Kind.SHOWN && line.own()), what + ": a slot in the chat");
    }

    private static void both(Bot a, Bot b) {
        a.read();
        b.read();
    }

    private static void hidden(Scene scene) {
        Bot a = scene.bot(), b = scene.bot();
        for (Bot bot : new Bot[] {a, b}) bot.settings(true, false);
        b.set(9, new ItemStack(Items.EMERALD, 40)).set(10, new ItemStack(Items.EMERALD, 9)).set(11, new ItemStack(Items.EMERALD, 5)).set(20, InventoryTests.named("B"));
        a.set(30, new ItemStack(Items.BREAD, 2));
        open(scene, a, b);
        b.set(21, new ItemStack(Items.DIAMOND, 3));
        scene.pass(40);
        secret(a, 0, "at the beginning");
        scene.step("offer", () -> b.offer(List.of(new SlotUse(9, 40, new ItemStack(Items.EMERALD)), new SlotUse(10, 9, new ItemStack(Items.EMERALD)), new SlotUse(11, 5, new ItemStack(Items.EMERALD)), new SlotUse(20, 1, b.item(20).copyWithCount(1)))));
        same(a.client.view.theirs().size() + " " + a.client.view.theirs().getFirst().count(), "2 54", "the offer, not in how many slots it lies");
        same(Places.of(a.client.view.theirs()).getLast().getHoverName().getString(), "B", "with everything about the items");
        int views = a.client.swapViews;
        b.set(22, b.item(9));
        b.set(9, ItemStack.EMPTY);
        scene.pass(1);
        a.read();
        same(a.client.swapViews, views, "moving something inside of the inventory is not told");
        scene.step("point into the dark", () -> { for (int i = 0; i < 36; i++) a.point(i); });
        check(a.client.talk.stream().noneMatch(line -> line.kind() == Kind.POINTED), "no way to find out what is there");
        a.agree(true);
        both(a, b);
        scene.pass(20);
        secret(a, 0, "only the one who is curious");
        secret(b, 0, "only one tick");
        same(b.client.view.agreed() + " " + b.client.view.theyAgreed() + " " + a.client.view.agreed(), "false true true", "both know who wants it");
        b.agree(true);
        both(a, b);
        for (Bot bot : new Bot[] {a, b}) check(bot.client.inventoryPackets == 1 && bot.client.view.shown(), "both see it at once");
        same(a.client.theirs[21].getCount(), 3, "with what is in it");
        check(a.client.view.theirs().stream().allMatch(use -> use.slot() >= 0), "and where the offer lies");
        a.agree(false);
        both(a, b);
        int[] packets = {a.client.inventoryPackets, b.client.inventoryPackets};
        b.set(23, new ItemStack(Items.NETHER_STAR));
        a.set(23, new ItemStack(Items.NETHER_STAR));
        scene.pass(20);
        same(a.client.inventoryPackets + " " + a.client.view.shown() + " " + b.client.inventoryPackets + " " + b.client.view.shown(), packets[0] + " false " + packets[1] + " false", "one tick less hides both");
        // Again and again: hiding always works, showing not too often.
        scene.step("on and off", () -> { for (int i = 0; i < 200; i++) a.agree(i % 2 == 0); });
        check(a.client.inventoryPackets - packets[0] <= 6 && !a.client.view.shown(), "too many packets: " + (a.client.inventoryPackets - packets[0]));
        // The setting counts for the next trade, and that one begins without the ticks of the last one.
        b.agree(true);
        both(a, b);
        scene.pass(200);
        a.settings(true, true);
        same(a.client.view.agreed(), false, "the setting changes nothing in a trade that is running");
        a.leave();
        scene.pass(40);
        int before = a.client.inventoryPackets;
        open(scene, a, b);
        same(a.client.view.agreed() + " " + a.client.view.theyAgreed() + " " + (a.client.inventoryPackets - before), "true false 0", "the next trade");
        // a client that has not said anything yet: nothing is shown
        Bot c = scene.bot(), d = scene.bot();
        d.set(9, new ItemStack(Items.EMERALD, 4));
        a.leave();
        scene.pass(40);
        scene.step("ask and accept", () -> { c.ask(d); d.ask(c); });
        same(c.client.inventoryPackets, 0, "not before the client has said that it is fine");
    }

    /** The ticks and showing an item are no change of the trade. A changed offer still is one. */
    private static void harmlessTicks(Scene scene) {
        Bot a = scene.bot(), b = scene.bot();
        for (Bot bot : new Bot[] {a, b}) bot.settings(true, false);
        a.set(9, new ItemStack(Items.DIAMOND, 20)).set(0, new ItemStack(Items.DIAMOND_SWORD));
        b.set(9, new ItemStack(Items.EMERALD, 40));
        open(scene, a, b);
        scene.step("offers", () -> { a.offer(9, 5); b.offer(9, 7); });
        scene.pass(QUIET / 2);
        int quiet = a.client.view.quiet(), state = a.client.view.state();
        a.agree(true);
        b.agree(true);
        a.show(0);
        both(a, b);
        scene.pass(QUIET / 2 + 1);
        a.read();
        same(a.client.view.quiet() + " " + a.client.view.state(), "0 " + state, "the time runs on, it was " + quiet);
        b.confirm();
        both(a, b);
        for (int i = 0; i < 4; i++) {
            a.agree(i % 2 == 1);
            a.show(9);
            b.show(9);
            both(a, b);
        }
        a.read();
        check(a.client.view.theyReady() && b.client.view.ready(), "the confirmation is gone");
        scene.step("the other one confirms", a::confirm);
        check(traded(a) && traded(b), "traded");
        same(a.client.view.agreed() + " " + b.client.view.agreed(), "true true", "the ticks stay for more in the same window");
        scene.step("one more offer", () -> a.offer(9, 1));
        scene.pass(QUIET);
        b.confirm();
        both(a, b);
        scene.step("a changed offer", () -> a.offer(9, 2));
        same(b.client.view.ready() + " " + (b.client.view.quiet() > QUIET - 3), "false true", "a change still starts everything again");
    }

    /** Ctrl + click: both read what it is, nothing is offered. The client only names a slot. */
    private static void showing(Scene scene) {
        Bot a = scene.bot(), b = scene.bot();
        for (Bot bot : new Bot[] {a, b}) bot.settings(true, false);
        a.set(0, InventoryTests.named("Hotbar")).set(9, InventoryTests.named("Mine")).set(10, Deals.box(new ItemStack(Items.DIAMOND, 7))).set(11, new ItemStack(Items.BREAD, 3));
        open(scene, a, b);
        String before = owned(a) + owned(b);
        a.show(9);
        both(a, b);
        SwapTalk own = a.client.talk.getLast(), other = b.client.talk.getLast();
        same(own.kind() + " " + own.own() + " " + own.item().getHoverName().getString() + " " + own.slot(), "SHOWN true Mine 9", "who shows it");
        same(other.kind() + " " + other.own() + " " + other.item().getHoverName().getString() + " " + other.slot(), "SHOWN false Mine -1", "the other one, without the slot");
        check(ItemStack.matches(other.item(), a.item(9)), "with everything about it");
        a.show(0);
        both(a, b);
        same(b.client.talk.getLast().item().getHoverName().getString(), "Hotbar", "from the hotbar");
        a.show(10);
        both(a, b);
        check(ItemStack.matches(b.client.talk.getLast().item(), a.item(10)), "a full box can be shown");
        check(a.client.view.isEmpty() && b.client.view.isEmpty(), "nothing is offered");
        scene.pass(200);
        int lines = b.client.talk.size();
        for (int slot : new int[] {-1, 12, 36, 38, 40, 41, 100, Integer.MIN_VALUE, Integer.MAX_VALUE}) a.show(slot);
        b.read();
        same(b.client.talk.size(), lines, "slots that are empty or not there");
        a.set(11, ItemStack.EMPTY); // in the same tick
        a.show(11);
        both(a, b);
        b.read();
        same(b.client.talk.size(), lines, "gone before the click arrives");
        a.set(11, InventoryTests.named("Another"));
        a.show(11);
        both(a, b);
        b.read();
        same(b.client.talk.getLast().item().getHoverName().getString(), "Another", "what is really there");
        a.set(11, ItemStack.EMPTY);
        a.agree(true);
        b.agree(true);
        a.show(9);
        both(a, b);
        b.read();
        same(b.client.talk.getLast().slot(), 9, "with the slot as soon as the inventory can be seen");
        scene.step("everything all the time", () -> { for (int i = 0; i < 300; i++) a.show(i % 36); });
        check(b.client.talk.size() - lines <= 8 && a.client.talk.getLast().kind() == Kind.TOO_FAST, "not too often");
        a.set(9, a.item(9));
        check(!before.isEmpty(), "something to count");
        // Without a trade nothing happens.
        int swap = a.swapId();
        a.leave();
        lines = b.client.talk.size();
        a.packet(com.drehverschluss.tradescope.network.swap.SwapPoint.STREAM_CODEC, new com.drehverschluss.tradescope.network.swap.SwapPoint(swap, true, 9));
        a.packet(com.drehverschluss.tradescope.network.swap.SwapShow.STREAM_CODEC, new com.drehverschluss.tradescope.network.swap.SwapShow(swap, true));
        b.read();
        same(b.client.talk.size(), lines, "after the end");
    }

    private static List<String> said(Bot bot) {
        bot.read();
        return bot.client.talk.stream().filter(line -> line.kind() == Kind.SAID).map(line -> (line.own() ? "me: " : "other: ") + line.text()).toList();
    }

    private static void chat(Scene scene) {
        Bot[] bots = trading(scene);
        scene.step("talk", () -> { bots[0].say("  Hi! "); bots[1].say("/kill @a"); bots[0].say("\u00a7cred\u00a7r\n\u0007"); });
        same(said(bots[1]), List.of("other: Hi!", "me: /kill @a", "other: credr"), "plain text for the other one");
        same(said(bots[0]), List.of("me: Hi!", "other: /kill @a", "me: credr"), "and for oneself");
        check(bots[0].player().isAlive(), "a slash is no command");
        scene.step("nothing", () -> { bots[0].say(""); bots[0].say("   "); });
        same(said(bots[1]).size(), 3, "empty lines are not sent");
        String longest = "x".repeat(SwapSay.MAX_LENGTH);
        scene.pass(100);
        scene.step("long", () -> bots[0].say(longest));
        same(said(bots[1]).getLast(), "other: " + longest, "the longest line");
        try {
            bots[0].say(longest + "x");
            Scene.fail("a line that is too long can be sent");
        } catch (RuntimeException expected) { /* the packet cannot even be written */ }
        int before = said(bots[1]).size();
        scene.step("spam", () -> { for (int i = 0; i < 50; i++) bots[0].say("spam " + i); });
        check(said(bots[1]).size() - before <= 6, "not more than a few lines at once: " + (said(bots[1]).size() - before));
        same(bots[0].client.talk.getLast().kind(), Kind.TOO_FAST, "and it says why");
        scene.pass(200);
        ClientInformation info = bots[1].player().clientInformation();
        for (ChatVisiblity visibility : new ChatVisiblity[] {ChatVisiblity.SYSTEM, ChatVisiblity.HIDDEN}) {
            bots[1].player().updateOptions(new ClientInformation(info.language(), info.viewDistance(), visibility, info.chatColors(), info.modelCustomisation(), HumanoidArm.RIGHT, false, info.allowsListing()));
            int lines = said(bots[1]).size();
            scene.step("to somebody without a chat", () -> bots[0].say("hello?"));
            same(said(bots[1]).size() + " " + bots[0].client.talk.getLast().kind(), lines + " NOT_HEARD", "chat " + visibility + ": not sent, and the other one knows");
        }
        int lines = said(bots[0]).size();
        scene.step("and it cannot write", () -> bots[1].say("hello"));
        same(said(bots[0]).size(), lines, "who has no chat writes nothing");
    }

    private static void noTrace(Scene scene) {
        String secret = "topsecret" + System.nanoTime();
        List<String> logged = java.util.Collections.synchronizedList(new ArrayList<>());
        var root = (org.apache.logging.log4j.core.Logger) org.apache.logging.log4j.LogManager.getRootLogger();
        var appender = new org.apache.logging.log4j.core.appender.AbstractAppender("tradescope_tests", null, null, true, null) {
            @Override
            public void append(org.apache.logging.log4j.core.LogEvent event) {
                logged.add(event.getMessage().getFormattedMessage() + event.getThrown());
            }
        };
        appender.start();
        root.addAppender(appender);
        try {
            Bot[] bots = trading(scene);
            scene.step("talk and trade", () -> { bots[0].say(secret); bots[1].say(secret); bots[0].offer(9, 5); });
            scene.pass(QUIET);
            scene.step("both", () -> { bots[0].confirm(); bots[1].confirm(); });
            trades(bots, 1, "trade");
            for (Bot bot : bots) check(bot.client.chat.stream().noneMatch(line -> line.contains(secret)) && bot.client.aboveHotbar.isEmpty(), "nothing in the normal chat");
            check(!new SwapSay(1, secret).toString().contains(secret) && !new SwapTalk(1, Kind.SAID, true, secret, ItemStack.EMPTY, 0, -1).toString().contains(secret), "a packet that fails does not give it away in the log");
            scene.step("leave", bots[0]::leave);
            scene.pass(80);
            open(scene, bots[0], bots[1]);
            check(bots[0].client.talk.isEmpty() && bots[1].client.talk.isEmpty(), "the next trade begins empty");
            check(logged.stream().noneMatch(line -> line.contains(secret)), "nothing in the log");
            check(logged.stream().anyMatch(line -> line.contains("have traded")), "but the log was watched");
        } finally {
            root.removeAppender(appender);
        }
    }

    /** What was not clicked in the hotbar is never taken from there. */
    private static void hotbar(Scene scene) {
        Bot[] bots = trading(scene);
        bots[0].set(3, new ItemStack(Items.WHEAT, 40));
        scene.step("offer", () -> bots[0].offer(10, 64, 0, 1));
        scene.step("the wheat is thrown away, the same is in the hotbar", () -> { bots[0].player().drop(bots[0].player().getInventory().removeItem(10, 64), false); scene.pass(4); });
        same(Places.of(bots[1].client.view.theirs()).toString(), "[10 minecraft:wheat, 1 minecraft:diamond_sword]", "only from the inventory");
        ItemStack sword = bots[0].item(0);
        bots[0].set(0, ItemStack.EMPTY).set(5, sword);
        scene.pass(4);
        same(Places.of(bots[1].client.view.theirs()).size(), 2, "what was clicked in the hotbar is found there");
    }

    static SwapEnd end(Bot bot) {
        bot.read();
        return bot.client.ended == null ? null : bot.client.ended.reason();
    }
}
