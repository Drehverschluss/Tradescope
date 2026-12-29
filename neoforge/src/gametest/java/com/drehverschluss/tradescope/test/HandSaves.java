package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.Stalls;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/**
 * The server dies while something hangs at the mouse, again and again in the same world: one player takes and puts goods at the own shop, another one does exactly the same at a chest in the same
 * chunk. After every start the shop has to have what the chest has. What was at the mouse is gone then, for both of them: the game does not save it.
 */
final class HandSaves {
    private static final BlockPos MAIN = new BlockPos(8, -60, 8), CHEST = MAIN.east(5);
    private static int tick, checks, failures, taken, put;

    private HandSaves() {}

    private static int iron(Bot bot) {
        return bot.player().getInventory().countItem(Items.IRON_INGOT);
    }

    private static int held(Bot bot) {
        return bot.player().containerMenu.getCarried().getCount();
    }

    private static Row row(ServerLevel level) {
        return ((StallEntity) level.getBlockEntity(MAIN)).shop().rows().getFirst();
    }

    private static ChestBlockEntity chest(ServerLevel level) {
        return (ChestBlockEntity) level.getBlockEntity(CHEST);
    }

    private static void same(String what, int actual, int expected) {
        checks++;
        if (actual != expected && failures++ < 20) TestMod.LOG.error("[FAIL] {}: {} at the shop, {} at the chest", what, actual, expected);
    }

    static void tick(MinecraftServer server) {
        if (++tick != 40) return;
        ServerLevel level = server.overworld();
        Path marker = Path.of("begun.txt");
        boolean first = !Files.exists(marker);
        BlockPos front = MAIN.relative(Direction.NORTH, 2);
        Bot owner = new Bot(level, "Owner", front.getBottomCenter(), true), other = new Bot(level, "Other", front.east(4).getBottomCenter(), true);
        if (first) {
            StallTests.floor(level, MAIN);
            Stalls.place(level, MAIN, Direction.NORTH, StallData.NEW.withTier(5).withOwner(owner.player().getGameProfile()).withKeeper(StallData.Keeper.OWNER));
            Mods.call(((StallEntity) level.getBlockEntity(MAIN)).shop(), "add", false, new ItemStack(Items.IRON_INGOT), 1, List.of(), List.of(new ItemStack(Items.IRON_INGOT, 40)));
            level.setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
            chest(level).setItem(0, new ItemStack(Items.IRON_INGOT, 40));
            for (Bot bot : new Bot[] {owner, other}) bot.player().getInventory().clearContent();
            server.saveEverything(true, true, true);
            try {
                Files.writeString(marker, "");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        same("after the start", row(level).count(), chest(level).getItem(0).getCount());
        TestMod.LOG.info("[INFO] hand: after the start {} in the shop and {} in the chest, {} with its owner and {} with the other one{}", row(level).count(), chest(level).getItem(0).getCount(), iron(owner), iron(other), iron(owner) == iron(other) ? "" : ", died between the two files");
        for (Bot bot : new Bot[] {owner, other}) {
            bot.player().getInventory().clearContent();
            bot.set(9, new ItemStack(Items.IRON_INGOT, 64)).set(10, new ItemStack(Items.IRON_INGOT, 64 - row(level).count()));
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int wait = 300 + random.nextInt(first ? 400 : 1500);
        Thread killer = new Thread(() -> {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                // then at once
            }
            TestMod.LOG.info("[RESULT] hand: {} checks, {} failures; taken {}, put down {}, {} at the mouse when it died", checks, failures, taken, put, held(owner));
            Runtime.getRuntime().halt(0);
        });
        killer.start();
        for (int round = 0; round < 1_000_000; round++) {
            if (!(owner.player().containerMenu instanceof com.drehverschluss.tradescope.stall.OwnStallMenu)) owner.openStall((StallEntity) level.getBlockEntity(MAIN));
            if (other.player().containerMenu == other.player().inventoryMenu) other.player().openMenu(chest(level));
            int button = random.nextInt(2), slot = 9 + random.nextInt(3), id = row(level).id();
            if (random.nextInt(3) == 0) {
                owner.click(slot - 9, button, ClickType.PICKUP);
                other.click(27 + slot - 9, button, ClickType.PICKUP);
            } else if (held(owner) == 0) {
                owner.stall(button == 0 ? Action.TAKE_UP : Action.TAKE_HALF, id, -1, 0);
                other.click(0, button, ClickType.PICKUP);
                taken++;
            } else {
                ShopHandTests.mouse(owner, Action.FILL, id, button == 0 ? 64 : 1);
                other.click(0, button, ClickType.PICKUP);
                put++;
            }
            same("round " + round + ", there", row(level).count(), chest(level).getItem(0).getCount());
            same("round " + round + ", in the hand", held(owner), held(other));
            same("round " + round + ", in the inventory", iron(owner), iron(other));
            if (random.nextInt(4) == 0) server.saveEverything(true, random.nextBoolean(), true);
            else if (random.nextInt(3) == 0) server.getPlayerList().saveAll();
            if (random.nextInt(12) == 0) for (Bot bot : new Bot[] {owner, other}) bot.close();
        }
    }
}
