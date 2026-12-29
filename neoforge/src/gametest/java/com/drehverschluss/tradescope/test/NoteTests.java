package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.MysteryDraft;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryEditing;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.network.MysteryAnswer;
import com.drehverschluss.tradescope.network.MysteryRequest;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;

/**
 * Something hangs at the mouse of a player who changes a trader or mystery goods. The inventory is the one of the game then, and whatever is saved is only a note: no request may ever take
 * anything out of the hand or put anything in, and however the window ends, the item is there exactly once.
 */
final class NoteTests {
    private static final int TRADER = 3 - 9; // slot 9 of the inventory is slot 3 of a trader, and slot 9 of the menu of the inventory

    private NoteTests() {}

    static void register() {
        TestList.add("note1_saving_takes_nothing", NoteTests::saving);
        TestList.add("note2_forged_requests", NoteTests::forged);
        for (boolean byHand : new boolean[] {false, true}) endings().forEach((name, end) -> TestList.add("note3_" + (byHand ? "goods_" : "editor_") + name, scene -> ends(scene, byHand, name, end)));
        TestList.add("note4_goods_at_the_mouse", NoteTests::goodsAtTheMouse);
        TestList.add("note5_window_by_hand", NoteTests::byHand);
        TestList.add("note6_random", NoteTests::random);
    }

    private static ItemStack held(Bot bot) {
        return bot.player().containerMenu.getCarried();
    }

    /** Everything of the player and what lies around. */
    private static Ledger all(Scene scene, Bot bot) {
        Ledger ledger = Ledger.of(List.of(bot), scene.ground(), false);
        return ledger;
    }

    private static void complete(Scene scene, Bot bot, Ledger before, String what) {
        String difference = Ledger.compare(before, all(scene, bot), List.of(), null);
        check(difference == null, what + ": " + difference);
    }

    private static Bot editor(Scene scene) {
        Bot bot = EditorTests.editor(scene);
        for (int i = 0; i < 36; i++) bot.set(i, ItemStack.EMPTY);
        bot.set(9, new ItemStack(Items.DIAMOND, 5)).set(10, InventoryTests.named("A")).set(20, new ItemStack(Items.WHEAT, 40));
        bot.tick();
        return bot;
    }

    /** Opened with a right click on the item, so there is no menu but the one of the inventory. */
    private static Bot goods(Scene scene) {
        Bot bot = MysteryEditTests.creative(scene);
        bot.set(0, MysteryTests.closed("weapon")).set(9, new ItemStack(Items.DIAMOND, 5)).set(10, InventoryTests.named("A")).set(20, new ItemStack(Items.WHEAT, 40));
        bot.player().getInventory().selected = 0;
        bot.player().getMainHandItem().use(scene.level, bot.player(), InteractionHand.MAIN_HAND);
        bot.tick();
        return bot;
    }

    private static void saving(Scene scene) {
        Bot bot = editor(scene);
        bot.click(TRADER + 9, 0, ClickType.PICKUP);
        ItemStack hand = held(bot).copy();
        same(hand.toString(), "5 minecraft:diamond", "in the hand");
        Ledger before = all(scene, bot);
        Draft draft = EditorTests.draft(scene, bot);
        for (int i = 0; i < 3; i++) draft.pools().getFirst().add(false, held(bot).copyWithCount(64)).setPrice(3);
        EditorTests.saved(bot, draft);
        complete(scene, bot, before, "saved");
        check(ItemStack.matches(hand, held(bot)), "the hand after saving: " + held(bot));
        for (var action : List.of(com.drehverschluss.tradescope.network.EditorRequest.Action.ROLL_CHANGED, com.drehverschluss.tradescope.network.EditorRequest.Action.ROLL)) {
            bot.editor(action, "");
            complete(scene, bot, before, "" + action);
            check(ItemStack.matches(hand, held(bot)), "the hand after " + action + ": " + held(bot));
        }
        bot.editor(com.drehverschluss.tradescope.network.EditorRequest.Action.RESTORE, EditorTests.draft(scene, bot).base());
        complete(scene, bot, before, "restored");
        bot.close();
        complete(scene, bot, before, "closed");
        same(bot.player().getInventory().countItem(Items.DIAMOND), 5, "back in the inventory");
        Files.clear(scene);
    }

    /** Whoever may not edit gets nothing for it either, with the item in the hand in every one of these moments. */
    private static void forged(Scene scene) {
        Bot bot = editor(scene);
        Draft draft = EditorTests.draft(scene, bot);
        draft.pools().getFirst().add(false, new ItemStack(Items.NETHERITE_BLOCK, 64)).setPrice(1);
        bot.click(TRADER + 9, 0, ClickType.PICKUP);
        ItemStack hand = held(bot).copy();
        Ledger before = all(scene, bot);
        bot.player().setGameMode(GameType.SURVIVAL);
        same(bot.save(draft.base(), false, draft.write().toString()).kind(), Kind.REFUSED, "in survival mode");
        same(bot.mystery(MysteryRequest.open("tradescope:weapon")).kind(), MysteryAnswer.Kind.REFUSED, "mystery goods in survival mode");
        check(ItemStack.matches(hand, held(bot)), "the hand after refused requests: " + held(bot));
        // Clicks for menus that are not open, on slots that do not exist, and on those of the trader nobody sees
        for (int[] click : new int[][] {{bot.containerId() + 1, 10}, {0, 9}, {bot.containerId(), 2}, {bot.containerId(), 500}, {bot.containerId(), -5}}) for (ClickType type : ClickType.values()) {
            bot.click(click[0], click[1], 0, type);
            complete(scene, bot, before, "click on " + click[1] + " of " + click[0] + ", " + type);
        }
        bot.close();
        complete(scene, bot, before, "closed");
        Files.clear(scene);
    }

    private static Map<String, Consumer<Bot>> endings() {
        Map<String, Consumer<Bot>> all = new LinkedHashMap<>();
        all.put("closed", Bot::close);
        all.put("another_window", bot -> { bot.player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory), Component.literal("Chest"))); bot.read(); });
        all.put("disconnected", Bot::disconnect);
        all.put("dead", Bot::die);
        all.put("survival", bot -> { bot.player().setGameMode(GameType.SURVIVAL); bot.tick(); bot.close(); });
        return all;
    }

    private static void ends(Scene scene, boolean byHand, String name, Consumer<Bot> end) {
        if (name.equals("dead") && (Mods.loaded("tombstone") || Mods.loaded("quark"))) return; // a grave takes it
        GameRules.BooleanValue keep = scene.level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean kept = keep.get();
        try {
            for (boolean full : new boolean[] {false, true}) {
                keep.set(false, scene.level.getServer());
                scene.clearGround();
                Bot bot = byHand ? goods(scene) : editor(scene);
                if (full) for (int i = byHand ? 1 : 0; i < 36; i++) if (i != 9) bot.set(i, InventoryTests.named("" + i));
                bot.tick();
                bot.click((byHand ? 0 : TRADER) + 9, 0, ClickType.PICKUP);
                same(held(bot).toString(), "5 minecraft:diamond", "in the hand");
                if (full) bot.set(9, InventoryTests.named("9"));
                Mods.set(bot.player(), net.minecraft.server.level.ServerPlayer.class, "spawnInvulnerableTime", 0);
                end.accept(bot);
                if (name.equals("dead")) { // the game lets go of what hangs at the mouse once the player is there again
                    scene.pass(2);
                    bot.respawn();
                    scene.pass(2);
                }
                long own = bot.online() || name.equals("disconnected") ? bot.player().getInventory().countItem(Items.DIAMOND) : 0;
                long hand = (held(bot).is(Items.DIAMOND) ? held(bot).getCount() : 0) + (bot.player().containerMenu != bot.player().inventoryMenu && bot.player().inventoryMenu.getCarried().is(Items.DIAMOND) ? bot.player().inventoryMenu.getCarried().getCount() : 0);
                long ground = scene.ground().stream().filter(one -> one.getItem().is(Items.DIAMOND)).mapToInt(one -> one.getItem().getCount()).sum();
                same(own + hand + ground, 5L, name + (full ? " without any room" : "") + ": " + own + " in the inventory, " + hand + " in the hand, " + ground + " on the ground");
                same(hand, 0L, "nothing is left at the mouse");
                if (!full && (name.equals("closed") || name.equals("another_window") || name.equals("survival"))) same(own, 5L, "back in the inventory");
                if (bot.online()) bot.close();
                scene.clearGround();
            }
        } finally {
            keep.set(kept, scene.level.getServer());
            Files.clear(scene);
        }
    }

    /** The goods the window belongs to hang at the mouse themselves while they are saved, once under their own name and once as new ones. */
    private static void goodsAtTheMouse(Scene scene) {
        try {
            Bot bot = goods(scene);
            bot.click(36, 0, ClickType.PICKUP);
            check(Mystery.isMystery(held(bot)) && bot.item(0).isEmpty(), "in the hand: " + held(bot));
            MysteryDraft draft = MysteryEditTests.open(scene, bot, "tradescope:weapon");
            draft.setName("Other name");
            same(MysteryEditTests.ask(bot, MysteryRequest.Action.SAVE, draft, true, "").kind(), MysteryAnswer.Kind.SAVED, "saved");
            same(held(bot).getCount() + " " + held(bot).getHoverName().getString(), "1 Other name", "new at once, also at the mouse");
            MysteryDraft next = MysteryEditTests.open(scene, bot, "tradescope:weapon");
            same(MysteryEditTests.ask(bot, MysteryRequest.Action.SAVE_NEW, next, true, "Mine").kind(), MysteryAnswer.Kind.SAVED, "saved as new ones");
            long there = bot.player().getInventory().items.stream().filter(Mystery::isMystery).mapToInt(ItemStack::getCount).sum() + (Mystery.isMystery(held(bot)) ? held(bot).getCount() : 0);
            same(there, 1L, "the goods are there once");
            bot.close();
            same(bot.player().getInventory().items.stream().filter(Mystery::isMystery).mapToInt(ItemStack::getCount).sum(), 1, "closed");
        } finally {
            MysteryTests.own(scene, Map.of());
        }
    }

    /** The server knows that this window is open, for as long as it is. */
    private static void byHand(Scene scene) {
        Bot bot = goods(scene);
        check(MysteryEditing.isInWindow(bot.player()), "it is open");
        bot.close();
        check(!MysteryEditing.isInWindow(bot.player()), "closed");
        bot.player().getMainHandItem().use(scene.level, bot.player(), InteractionHand.MAIN_HAND);
        bot.player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory), Component.literal("Chest")));
        check(!MysteryEditing.isInWindow(bot.player()), "another window is open");
        bot.close();
        check(!MysteryEditing.isInWindow(bot.player()), "and closed as well");
        bot.player().setGameMode(GameType.SURVIVAL);
        bot.player().getMainHandItem().use(scene.level, bot.player(), InteractionHand.MAIN_HAND);
        check(!MysteryEditing.isInWindow(bot.player()), "it never opens in survival mode");
        Bot other = MysteryEditTests.creative(scene);
        same(MysteryEditTests.ask(other, MysteryRequest.open("tradescope:weapon")).kind(), MysteryAnswer.Kind.OPENED, "asked without the item");
        check(!MysteryEditing.isInWindow(other.player()), "out of the editor there is the menu of the trader");
        check(MysteryFiles.find("tradescope:weapon") != null, "the goods");
    }

    /** Clicks of the game and everything the two windows can ask for, in any order. */
    private static void random(Scene scene) {
        for (int seed = 0; seed < 60; seed++) {
            Random random = new Random(20261229 + seed);
            boolean byHand = random.nextBoolean();
            scene.clearGround();
            Bot bot = byHand ? goods(scene) : editor(scene);
            Ledger before = all(scene, bot);
            StringBuilder log = new StringBuilder(byHand ? "goods" : "editor");
            for (int step = 0; step < 40; step++) {
                int slot = (byHand ? 0 : TRADER) + 9 + random.nextInt(36);
                switch (random.nextInt(9)) {
                    case 0, 1, 2 -> { log.append(" click ").append(slot); bot.click(slot, random.nextInt(2), ClickType.PICKUP); }
                    case 3 -> { log.append(" swap ").append(slot); bot.click(slot, random.nextInt(9), ClickType.SWAP); }
                    case 4 -> { log.append(" collect ").append(slot); bot.click(slot, 0, ClickType.PICKUP_ALL); }
                    case 5 -> { log.append(" outside"); bot.click(-999, random.nextInt(2), ClickType.PICKUP); }
                    case 6 -> {
                        log.append(" save");
                        if (byHand) {
                            MysteryDraft draft = MysteryEditTests.open(scene, bot, "tradescope:tool");
                            draft.setName("Name " + step);
                            MysteryEditTests.ask(bot, MysteryRequest.Action.SAVE, draft, true, "");
                        } else {
                            Draft draft = EditorTests.draft(scene, bot);
                            draft.pools().getFirst().add(false, held(bot).isEmpty() ? new ItemStack(Items.BREAD) : held(bot).copy());
                            draft.pools().getFirst().entries(false).getLast().setPrice(1 + random.nextInt(9));
                            if (draft.unfinished() == null) EditorTests.save(bot, draft);
                        }
                    }
                    case 7 -> { log.append(" try"); com.drehverschluss.tradescope.server.Brake.clear(); bot.mystery(MysteryRequest.open("tradescope:weapon")); }
                    default -> { log.append(" tick"); bot.tick(); }
                }
                com.drehverschluss.tradescope.server.Brake.clear();
                String difference = Ledger.compare(before, all(scene, bot), List.of(), null);
                if (difference != null) check(false, "seed " + seed + ", " + log + ": " + difference);
            }
            bot.close();
            complete(scene, bot, before, "seed " + seed + " closed");
            bot.disconnect();
        }
        Files.clear(scene);
        MysteryTests.own(scene, Map.of());
        scene.clearGround();
    }
}
