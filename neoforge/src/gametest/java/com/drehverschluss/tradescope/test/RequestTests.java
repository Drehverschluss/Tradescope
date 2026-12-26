package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.swap.SwapEnd;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;

/** J12 to J14: asking another player, answering, and the messages at a busy merchant. */
final class RequestTests {
    private static final String FAR = "Too far away, trade cancelled.", SIGHT = "Out of sight, trade cancelled.", EXPIRED = "This request has expired.";

    private RequestTests() {}

    static void register() {
        TestList.add("j12_ask_and_answer", RequestTests::askAndAnswer);
        TestList.add("j12_only_the_asked_player_answers", RequestTests::numbers);
        TestList.add("j12_no_command_to_ask", RequestTests::commands);
        TestList.add("j12_expires", RequestTests::expires);
        TestList.add("j12_too_far", RequestTests::tooFar);
        TestList.add("j12_out_of_sight", RequestTests::outOfSight);
        TestList.add("j12_gone", RequestTests::gone);
        TestList.add("j12_pause_after_declining", RequestTests::declined);
        TestList.add("j12_refusals", RequestTests::refusals);
        TestList.add("j13_without_the_mod", RequestTests::withoutTheMod);
        TestList.add("j14_busy_merchant", RequestTests::busyMerchant);
        TestList.addWith("goblintraders", "j14_busy_goblin", scene -> busy(scene, scene.mob("goblintraders:goblin_trader")));
        TestList.addWith("easy_villagers", "j14_busy_trader_block", RequestTests::busyBlock);
    }

    /** Two players, three blocks apart. */
    private static Bot[] two(Scene scene) {
        Bot[] bots = {scene.bot(), scene.bot()};
        for (Bot bot : bots) bot.settings(true, true);
        up(bots[0]);
        stand(bots[1], 3);
        scene.pass(100);
        for (Bot bot : bots) bot.client.chat.clear();
        return bots;
    }

    /** So many blocks away from the first player, straight ahead: a click only reaches four blocks. */
    private static void stand(Bot bot, double distance) {
        bot.goHome();
        bot.player().teleportTo(bot.player().serverLevel(), bot.player().getX() + 1, bot.player().getY() + 30, bot.player().getZ() + distance, 0, 0);
    }

    /** High above everything the tests beside this one have built. */
    private static void up(Bot bot) {
        bot.goHome();
        bot.player().teleportTo(bot.player().serverLevel(), bot.player().getX(), bot.player().getY() + 30, bot.player().getZ(), 0, 0);
    }

    private static List<String> chat(Bot bot) {
        bot.read();
        List<String> chat = bot.client.chat.stream().filter(line -> !line.contains(" the game") && !line.contains("advancement")).toList();
        bot.client.chat.clear();
        check(bot.client.aboveHotbar.isEmpty(), "never a text above the hotbar: " + bot.client.aboveHotbar);
        return chat;
    }

    private static void askAndAnswer(Scene scene) {
        Bot[] bots = two(scene);
        scene.step("ask", () -> bots[0].ask(bots[1]));
        same(chat(bots[0]), List.of("Request sent to Bot2."), "who asks");
        same(chat(bots[1]), List.of("Bot1 would like to trade with you.", "You will both see each other's inventory.", "[Accept] [Decline]", "Or: sneak + right-click Bot1"), "who is asked");
        scene.step("a click on accept", () -> bots[1].run(bots[1].command(true)));
        check(bots[0].swapId() > 0 && bots[0].swapId() == bots[1].swapId(), "the trade is open");
        same(chat(bots[0]), List.of("Bot2 has accepted."), "accepted");
        scene.step("the same click again", () -> bots[1].run(bots[1].command(true)));
        same(chat(bots[1]), List.of(EXPIRED), "it says so and does nothing");
        scene.step("leave", bots[0]::leave);
        same(SwapTests.end(bots[1]), SwapEnd.LEFT, "left");
        // with the same click as for asking, and somebody hides the inventory
        bots[0].settings(true, false);
        scene.pass(40);
        chat(bots[1]);
        scene.step("ask", () -> bots[0].ask(bots[1]));
        same(chat(bots[1]).get(1), "Bot1 will see your inventory, but does not show theirs.", "it says whose inventory is seen");
        scene.step("accept in the same way", () -> bots[1].ask(bots[0]));
        check(bots[0].swapId() > 0, "the trade is open");
    }

    private static void numbers(Scene scene) {
        Bot[] bots = two(scene);
        Bot third = scene.bot();
        up(third);
        third.settings(true, true);
        scene.step("ask", () -> { bots[0].ask(bots[1]); });
        String command = bots[1].command(true);
        check(command.matches("tradescope accept \\d+"), "only a number: " + command);
        scene.step("somebody else asks and is asked", () -> { third.ask(bots[0]); bots[0].read(); });
        String forFirst = bots[0].command(true);
        check(!forFirst.equals(command), "every request has its own number");
        scene.step("others use the number", () -> { third.run(command); bots[0].run(command); });
        check(third.client.swap == null && bots[0].client.swap == null && bots[1].client.swap == null, "only the player who was asked can answer");
        scene.step("guessing", () -> { for (String number : new String[] {"0", "1", "-1", "9223372036854775807", "x"}) bots[1].run("tradescope accept " + number); });
        check(bots[1].client.swap == null, "guessed");
        bots[0].read();
        scene.step("decline and accept the same", () -> { bots[1].run(bots[1].command(false)); bots[1].run(command); });
        check(bots[1].client.swap == null, "a number is used up");
        bots[0].read();
        scene.step("the new one replaces the old one", () -> { scene.pass(700); bots[0].ask(bots[1]); });
        String old = bots[1].command(true);
        scene.step("ask somebody else", () -> { scene.pass(50); bots[0].ask(third); bots[1].run(old); });
        check(bots[1].client.swap == null, "only the last request of a player is open");
    }

    private static void commands(Scene scene) {
        Bot[] bots = two(scene);
        var root = scene.level.getServer().getCommands().getDispatcher().getRoot().getChild("tradescope");
        same(root.getChildren().stream().map(child -> child.getName()).sorted().toList(), List.of("accept", "check", "collect", "decline", "export", "lists", "look", "market", "stall", "stalls", "values"), "there is nothing to ask with");
        // Only those who were asked learn the words for the answer, everything else is for operators.
        for (String word : new String[] {"accept", "decline"}) check(!root.getChild(word).canUse(bots[1].player().createCommandSourceStack()), "the client is told nothing about it, so it suggests nothing");
        scene.step("commands that do not exist", () -> { for (String command : new String[] {"tradescope trade Bot2", "tradescope Bot2", "tradescope accept Bot2", "tradescope accept 5"}) bots[0].run(command); });
        check(bots[0].client.swap == null && chat(bots[1]).isEmpty(), "nobody was asked");
        scene.step("ask", () -> bots[0].ask(bots[1]));
        for (String word : new String[] {"accept", "decline"}) check(root.getChild(word).canUse(bots[1].player().createCommandSourceStack()) && !root.getChild(word).canUse(bots[0].player().createCommandSourceStack()), "only who was asked can answer");
        check(!root.getChild("export").canUse(bots[1].player().createCommandSourceStack()), "and nothing else");
        for (String word : new String[] {"stall", "stalls"}) check(!root.getChild(word).canUse(bots[1].player().createCommandSourceStack()), word + " is for operators only");
    }

    private static void expires(Scene scene) {
        Bot[] bots = two(scene);
        scene.step("ask", () -> bots[0].ask(bots[1]));
        chat(bots[0]);
        scene.pass(599);
        same(chat(bots[0]), List.of(), "still open");
        scene.pass(1);
        same(chat(bots[0]), List.of("Bot2 has not answered."), "expired after 30 seconds");
        chat(bots[1]);
        scene.step("too late", () -> bots[1].run(bots[1].command(true)));
        same(chat(bots[1]) + " " + bots[1].swapId(), "[" + EXPIRED + "] -1", "a click on an old request");
        scene.step("no pause", () -> bots[0].ask(bots[1]));
        same(chat(bots[0]), List.of("Request sent to Bot2."), "asking again is fine");
        scene.step("clicking on and on", () -> { for (int i = 0; i < 20; i++) { bots[0].ask(bots[1]); scene.pass(4); } });
        same(chat(bots[0]), List.of("You have asked Bot2 already."), "the answer comes once");
        same(chat(bots[1]).size(), 4, "and the other one is asked once");
    }

    private static void tooFar(Scene scene) {
        Bot[] bots = two(scene);
        stand(bots[1], 8.5);
        scene.step("ask from far away", () -> bots[0].ask(bots[1]));
        check(chat(bots[1]).isEmpty(), "not asked");
        stand(bots[1], 3);
        scene.pass(100);
        chat(bots[0]);
        scene.step("ask", () -> bots[0].ask(bots[1]));
        String command = bots[1].command(true);
        chat(bots[0]);
        stand(bots[1], 9);
        scene.pass(60);
        same(chat(bots[0]), List.of(), "three seconds are fine");
        scene.step("accept from there", () -> bots[1].run(command));
        check(bots[1].client.swap == null, "but not for accepting: " + chat(bots[1]));
        stand(bots[1], 3);
        scene.pass(1);
        stand(bots[1], 9);
        scene.pass(60);
        same(chat(bots[0]), List.of(), "coming back starts the three seconds again");
        scene.pass(1);
        same(chat(bots[0]) + " " + chat(bots[1]).getLast(), "[" + FAR + "] " + FAR, "both read it");
        stand(bots[1], 3);
        scene.step("the old request", () -> bots[1].run(command));
        check(bots[1].client.swap == null, "is over");
        scene.step("ask again at once", () -> bots[0].ask(bots[1]));
        same(chat(bots[0]), List.of("Request sent to Bot2."), "there is no pause for that");
        ServerConfig.TRADE_DISTANCE.set(20);
        try {
            stand(bots[1], 15);
            scene.pass(200);
            same(chat(bots[0]), List.of(), "the distance is a setting");
            scene.step("accept", () -> bots[1].run(bots[1].command(true)));
            check(bots[1].swapId() > 0, "from 15 blocks away");
        } finally {
            ServerConfig.TRADE_DISTANCE.set(8);
        }
        scene.pass(1);
        same(SwapTests.end(bots[1]), SwapEnd.TOO_FAR, "the open trade has the same limit");
    }

    /** A wall between the two players, three blocks wide and high. */
    private static void wall(Scene scene, Bot[] bots, Block block) {
        BlockPos middle = scene.origin.offset(0, 30, 2);
        for (int x = -2; x <= 2; x++) for (int y = 0; y <= 2; y++) scene.level.setBlock(middle.offset(x, y, 0), block.defaultBlockState(), 2);
    }

    private static void outOfSight(Scene scene) {
        Bot[] bots = two(scene);
        stand(bots[1], 4);
        try {
            wall(scene, bots, Blocks.STONE);
            scene.step("ask through a wall", () -> bots[0].ask(bots[1]));
            same(chat(bots[1]) + " " + chat(bots[0]), "[] [There is something between you and Bot2.]", "not asked through a wall");
            wall(scene, bots, Blocks.GLASS);
            scene.pass(100);
            scene.step("ask through glass", () -> bots[0].ask(bots[1]));
            same(chat(bots[1]).size(), 4, "glass is no wall");
            chat(bots[0]);
            String command = bots[1].command(true);
            bots[0].player().setYRot(180); // looks away
            wall(scene, bots, Blocks.STONE);
            scene.pass(60);
            scene.step("accept behind the wall", () -> bots[1].run(command));
            check(bots[1].client.swap == null && chat(bots[1]).equals(List.of("There is something between you and Bot1.")), "it has to be right at that moment");
            wall(scene, bots, Blocks.AIR);
            scene.pass(1);
            wall(scene, bots, Blocks.STONE);
            scene.pass(60);
            same(chat(bots[0]), List.of(), "a tree in the way for a moment does not matter");
            scene.pass(1);
            same(chat(bots[0]) + " " + chat(bots[1]), "[" + SIGHT + "] [" + SIGHT + "]", "both read it");
            wall(scene, bots, Blocks.AIR);
            scene.step("ask again at once", () -> bots[0].ask(bots[1]));
            scene.step("accept", () -> bots[1].run(bots[1].command(true)));
            check(bots[1].swapId() > 0, "where they look does not matter");
            wall(scene, bots, Blocks.STONE);
            scene.pass(100);
            check(bots[1].swapId() > 0, "an open trade needs no sight");
        } finally {
            wall(scene, bots, Blocks.AIR);
        }
    }

    private static void gone(Scene scene) {
        Bot[] bots = two(scene);
        scene.step("ask", () -> bots[0].ask(bots[1]));
        String command = bots[1].command(true);
        chat(bots[1]);
        bots[0].disconnect();
        same(chat(bots[1]), List.of("Bot1 is gone, trade cancelled."), "who has asked is gone");
        bots[0].join();
        up(bots[0]);
        bots[0].settings(true, true);
        scene.step("the old request", () -> bots[1].run(command));
        check(bots[1].client.swap == null, "is over");
        scene.pass(60);
        chat(bots[0]);
        scene.step("ask", () -> bots[0].ask(bots[1]));
        chat(bots[0]);
        bots[1].player().level().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
        scene.step("die", bots[1]::die);
        scene.pass(1);
        check(chat(bots[0]).contains("Bot2 has died, trade cancelled."), "who was asked has died");
        bots[1].respawn();
        scene.step("the old request", () -> bots[1].run(bots[1].command(true)));
        check(bots[0].client.swap == null, "is over after dying");
    }

    private static void declined(Scene scene) {
        Bot[] bots = two(scene);
        Bot third = scene.bot();
        up(third);
        third.settings(true, true);
        scene.step("ask", () -> bots[0].ask(bots[1]));
        chat(bots[0]);
        scene.step("decline", () -> bots[1].run(bots[1].command(false)));
        same(chat(bots[0]), List.of("Bot2 has declined."), "declined");
        chat(bots[1]);
        scene.pass(360);
        scene.step("ask again", () -> bots[0].ask(bots[1]));
        same(chat(bots[0]), List.of("You can ask Bot2 again in 12 seconds."), "with the time that is left");
        same(chat(bots[1]), List.of(), "the other one notices nothing");
        bots[0].disconnect();
        bots[0].join();
        up(bots[0]);
        bots[0].settings(true, true);
        scene.pass(100);
        chat(bots[0]);
        scene.step("after joining again", () -> bots[0].ask(bots[1]));
        same(chat(bots[0]), List.of("You can ask Bot2 again in 7 seconds."), "joining again does not help");
        scene.step("somebody else", () -> bots[0].ask(third));
        same(chat(bots[0]), List.of("Request sent to Bot3."), "other players can be asked");
        scene.step("the other way round", () -> bots[1].ask(bots[0]));
        same(chat(bots[1]), List.of("Request sent to Bot1."), "who has declined can ask");
        scene.step("and that can be accepted", () -> bots[0].ask(bots[1]));
        check(bots[0].swapId() > 0, "accepted during the pause");
        scene.step("leave", bots[0]::leave);
        scene.pass(139);
        chat(bots[0]);
        scene.step("one tick too early", () -> bots[0].ask(bots[1]));
        same(chat(bots[0]), List.of("You can ask Bot2 again in 1 seconds."), "until the last tick");
        scene.pass(1);
        chat(bots[1]);
        scene.step("after 30 seconds", () -> bots[0].ask(bots[1]));
        same(chat(bots[1]).size(), 4, "asked again");
    }

    private static void refusals(Scene scene) {
        Bot[] bots = two(scene);
        bots[1].settings(false, true);
        scene.step("requests are off", () -> bots[0].ask(bots[1]));
        same(chat(bots[0]) + " " + chat(bots[1]), "[Bot2 does not want any trade requests.] []", "requests are off");
        scene.step("but asking is still possible", () -> { bots[1].ask(bots[0]); bots[0].ask(bots[1]); });
        check(bots[0].swapId() > 0, "and the other one can accept");
        scene.step("leave", bots[0]::leave);
        scene.step("with oneself", () -> bots[0].ask(bots[0]));
        check(bots[0].client.swap == null, "nobody trades with oneself");
        bots[1].settings(true, true);
        scene.pass(60);
        bots[0].set(0, new ItemStack(Items.BOW));
        bots[0].player().getInventory().selected = 0;
        chat(bots[0]);
        chat(bots[1]);
        scene.step("a bow in the hand", () -> bots[0].ask(bots[1]));
        same(chat(bots[1]), List.of(), "what is used in a fight keeps its click");
        bots[0].set(0, new ItemStack(Items.BREAD, 3));
        scene.step("food", () -> bots[0].ask(bots[1]));
        same(chat(bots[1]).size(), 4, "food does not");
        bots[0].player().openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, player) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory), net.minecraft.network.chat.Component.literal("chest")));
        bots[1].run(bots[1].command(true));
        check(bots[1].client.swap == null && chat(bots[1]).getFirst().startsWith("Bot1 is busy"), "nobody is torn out of a chest");
        bots[0].close();
        bots[1].player().inventoryMenu.setCarried(new ItemStack(Items.DIAMOND, 5));
        scene.step("with an item at the cursor", () -> bots[1].run(bots[1].command(true)));
        check(bots[1].swapId() > 0 && bots[1].player().getInventory().countItem(Items.DIAMOND) == 5, "it goes back into the inventory");
        ServerConfig.PLAYER_TRADING.set(false);
        try {
            scene.pass(1);
            same(SwapTests.end(bots[0]), SwapEnd.TURNED_OFF, "turned off on the server");
            chat(bots[1]);
            scene.pass(60);
            scene.step("ask", () -> bots[0].ask(bots[1]));
            same(chat(bots[1]), List.of(), "and nobody can ask");
        } finally {
            ServerConfig.PLAYER_TRADING.set(true);
        }
    }

    private static void withoutTheMod(Scene scene) {
        Bot[] bots = two(scene);
        bots[1].withoutTradescope();
        scene.step("ask", () -> bots[0].ask(bots[1]));
        same(chat(bots[0]) + " " + chat(bots[1]), "[Bot2 does not have the mod Tradescope.] []", "the other one does not have the mod");
        scene.step("a player without the mod clicks", () -> bots[1].ask(bots[0]));
        same(chat(bots[0]) + " " + chat(bots[1]), "[] []", "it means something else");
    }

    // ---------------------------------------------------------------- J14

    private static void busyMerchant(Scene scene) {
        Villager villager = scene.villager();
        busy(scene, villager);
        ServerConfig.BUSY_MESSAGE.set(false);
        ServerConfig.WAITING_MESSAGE.set(false);
        try {
            Bot first = scene.bots.get(0), second = scene.bots.get(1);
            scene.pass(1300);
            scene.step("both messages off", () -> second.open(villager));
            check(chat(second).isEmpty() && first.client.waiting.size() == 2, "both can be turned off");
        } finally {
            ServerConfig.BUSY_MESSAGE.set(true);
            ServerConfig.WAITING_MESSAGE.set(true);
        }
    }

    private static void busy(Scene scene, Mob merchant) {
        Bot first = scene.bot(), second = scene.bot();
        scene.step("the first one trades", () -> first.open(merchant));
        messages(scene, first, second, () -> second.open(merchant));
    }

    private static void messages(Scene scene, Bot first, Bot second, Runnable click) {
        chat(first);
        chat(second);
        scene.step("the second one clicks and clicks", () -> { for (int i = 0; i < 10; i++) { click.run(); scene.pass(4); } });
        same(chat(second), List.of("Bot1 is trading here right now."), "once in the chat");
        same(first.client.waiting + " " + chat(first), "[Bot2] []", "once in the window");
        scene.pass(400);
        scene.step("later", click);
        same(chat(second), List.of("Bot1 is trading here right now."), "said again to who clicks");
        same(first.client.waiting.size(), 1, "but not to who trades");
        scene.pass(1200);
        scene.step("a minute later", click);
        same(first.client.waiting.size(), 2, "once a minute");
        chat(second);
    }

    private static void busyBlock(Scene scene) {
        Bot first = scene.bot(), second = scene.bot();
        BlockPos place = scene.origin.offset(0, 0, 3);
        BlockEntity block = Mods.traderBlock(scene, place, scene.villager());
        try {
            check(Mods.open(block, first), "open");
            messages(scene, first, second, () -> second.use(place));
        } finally {
            scene.level.setBlock(place, Blocks.AIR.defaultBlockState(), 2);
        }
    }
}
