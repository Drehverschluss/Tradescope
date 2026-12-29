package com.drehverschluss.tradescope.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/**
 * The server dies while something hangs at the mouse, again and again in the same world: one player is in the editor, one in the window for mystery goods, and one at a chest, and all of them do the
 * same clicks in their inventory. After every start nobody may have more than there ever was, and each of them what was saved of them last.
 */
final class NoteSaves {
    private static final String[] NAMES = {"Editor", "Goods", "Chest"};
    private static final int[] FIRST = {3 - 9, 0, 27 - 9};
    private static final int ALL = 64 + 7;
    private static final BlockPos CHEST = new BlockPos(8, -60, 8);
    private static int tick, checks, failures, clicks, saves;

    private NoteSaves() {}

    private static int iron(Bot bot) {
        return bot.player().getInventory().countItem(Items.IRON_INGOT);
    }

    private static ItemStack held(Bot bot) {
        return bot.player().containerMenu.getCarried();
    }

    private static String slots(Bot bot) {
        StringBuilder text = new StringBuilder();
        for (int i = 9; i < 36; i++) text.append(bot.item(i).getCount()).append(' ');
        return text.toString();
    }

    private static void check(String what, boolean fine) {
        checks++;
        if (!fine && failures++ < 20) TestMod.LOG.error("[FAIL] {}", what);
    }

    static void tick(MinecraftServer server) {
        if (++tick != 40) return;
        ServerLevel level = server.overworld();
        Path marker = Path.of("begun.txt");
        boolean first = !Files.exists(marker);
        Bot[] bots = new Bot[3];
        for (int i = 0; i < 3; i++) {
            bots[i] = new Bot(level, NAMES[i], CHEST.north(3).east(3 * i).getBottomCenter(), true);
            bots[i].player().setGameMode(GameType.CREATIVE);
        }
        if (first) {
            StallTests.floor(level, CHEST);
            level.setBlock(CHEST.east(6), Blocks.CHEST.defaultBlockState(), 3);
        } else for (Bot bot : bots) {
            TestMod.LOG.info("[INFO] note: {} has {} of {} after the start", bot.player().getGameProfile().getName(), iron(bot), ALL);
            check(bot.player().getGameProfile().getName() + " has " + iron(bot) + ", there never were more than " + ALL, iron(bot) <= ALL);
            check("nothing hangs at the mouse after the start", held(bot).isEmpty());
        }
        Villager farmer = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        farmer.setVillagerData(farmer.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.FARMER));
        farmer.setNoAi(true);
        farmer.moveTo(bots[0].player().getX(), -60, bots[0].player().getZ() + 1);
        level.addFreshEntity(farmer);
        for (Bot bot : bots) {
            bot.player().getInventory().clearContent();
            bot.set(9, new ItemStack(Items.IRON_INGOT, 64)).set(20, new ItemStack(Items.IRON_INGOT, 7)).set(0, MysteryTests.closed("weapon"));
        }
        server.saveEverything(true, true, true);
        try {
            Files.writeString(marker, "");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int wait = 300 + random.nextInt(1500);
        new Thread(() -> {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                // then at once
            }
            TestMod.LOG.info("[RESULT] note: {} checks, {} failures; {} clicks, {} saves of the files, {} at the mouse when it died", checks, failures, clicks, saves, held(bots[0]));
            Runtime.getRuntime().halt(0);
        }).start();
        for (int round = 0; round < 1_000_000; round++) {
            if (bots[0].player().containerMenu == bots[0].player().inventoryMenu) bots[0].open(farmer);
            if (!com.drehverschluss.tradescope.mystery.MysteryEditing.isInWindow(bots[1].player())) bots[1].player().getMainHandItem().use(level, bots[1].player(), InteractionHand.MAIN_HAND);
            if (bots[2].player().containerMenu == bots[2].player().inventoryMenu) bots[2].player().openMenu((net.minecraft.world.MenuProvider) level.getBlockEntity(CHEST.east(6)));
            int slot = 9 + random.nextInt(27), button = random.nextInt(2);
            for (int i = 0; i < 3; i++) bots[i].click(FIRST[i] + slot, button, ClickType.PICKUP);
            clicks++;
            for (int i = 0; i < 2; i++) {
                check(NAMES[i] + ", round " + round + ", the same as at the chest: " + slots(bots[i]) + "/ " + slots(bots[2]), slots(bots[i]).equals(slots(bots[2])) && ItemStack.matches(held(bots[i]), held(bots[2])));
                check(NAMES[i] + ", round " + round + ", all of it: " + iron(bots[i]) + " and " + held(bots[i]), iron(bots[i]) + held(bots[i]).getCount() == ALL);
            }
            if (random.nextInt(40) == 0) { // the files are written with something in the hand
                Mods.call(EditorTests.class, "saveAnything", level, bots[0]);
                saves++;
            }
            if (random.nextInt(4) == 0) server.getPlayerList().saveAll();
            else if (random.nextInt(6) == 0) server.saveEverything(true, random.nextBoolean(), true);
            if (random.nextInt(15) == 0) {
                for (Bot bot : bots) bot.close();
                for (Bot bot : bots) check(bot.player().getGameProfile().getName() + " closed: " + iron(bot), iron(bot) == ALL && held(bot).isEmpty());
                for (Bot bot : bots) for (int i = 0; i < 9; i++) if (bot.item(i).is(Items.IRON_INGOT)) { // the game may put it into the hotbar, there nobody clicks
                    bot.player().getInventory().clearContent();
                    bot.set(9, new ItemStack(Items.IRON_INGOT, 64)).set(20, new ItemStack(Items.IRON_INGOT, 7)).set(0, MysteryTests.closed("weapon"));
                }
                for (int i = 1; i < 36; i++) for (int k = 0; k < 2; k++) bots[k].set(i, bots[2].item(i).copy());
            }
        }
    }
}
