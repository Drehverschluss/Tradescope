package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.Opened;
import com.drehverschluss.tradescope.mystery.Reveals;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Somebody buys and opens mystery goods on a server that dies in the middle of it again and again, see testSaves in neoforge/build.gradle, -Ptradescope.only=mystery. After every start the player has
 * exactly as many finds as were paid, and what was found once is found again: every single find is written down before the server dies.
 */
final class MysterySaves {
    private static final String NAME = "Gambler", GOODS = "tradescope:ranged";
    private static final int PRICE = 8, STACKS = 24, MONEY = STACKS * 64 * 9;
    private static final Path FOUND = Path.of("found.txt");
    private static int tick, checks, failures, again;
    private static List<String> known;
    private static MinecraftServer server;

    private MysterySaves() {}

    static void tick(MinecraftServer running) {
        server = running;
        if (++tick != 40) return;
        ServerLevel level = server.overworld();
        BlockPos place = new BlockPos(8, -60, 8);
        boolean first = !Files.exists(FOUND);
        try {
            if (first) Files.writeString(FOUND, "");
            known = new java.util.ArrayList<>(Files.readAllLines(FOUND));
            Bot bot = new Bot(level, NAME, place.getBottomCenter(), true);
            if (first) {
                bot.player().getInventory().clearContent();
                for (int i = 0; i < STACKS; i++) bot.set(i, new ItemStack(Items.EMERALD_BLOCK, 64));
                server.getPlayerList().saveAll();
            }
            check(bot, "after the start");
            int opened = Opened.of(bot.player()).count(GOODS);
            TestMod.LOG.info("[INFO] {} opened, {} were known before the crash", opened, known.size());
            com.drehverschluss.tradescope.test.Files.use(server, "cleric", MysteryTests.ALL);
            for (int i = 0; i < 400; i++) com.drehverschluss.tradescope.mystery.MysteryFiles.tick(server); // RarityCore needs a moment after the start
            level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(place).inflate(20)).forEach(Villager::discard);
            Villager villager = EntityType.VILLAGER.create(level);
            villager.setVillagerData(new VillagerData(VillagerType.PLAINS, BuiltInRegistries.VILLAGER_PROFESSION.get(ResourceLocation.parse("minecraft:cleric")), 1));
            villager.setNoAi(true);
            villager.moveTo(place.getX() + 0.5, place.getY(), place.getZ() + 2.5);
            level.addFreshEntity(villager);
            bot.open(villager);
            bot.read();
            // The server dies somewhere in here: while buying, between buying and opening, while opening, or in the middle of writing the file.
            int wait = ThreadLocalRandom.current().nextInt(first ? 300 : 900);
            Thread killer = new Thread(() -> {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    // then at once
                }
                TestMod.LOG.info("[RESULT] mystery: {} checks, {} failures, {} found again", checks, failures, again);
                Runtime.getRuntime().halt(0);
            });
            killer.start();
            for (int round = 0; round < 100_000; round++) {
                for (int i = 0; i < 36; i++) if (bot.item(i).has(Mystery.LUCKY)) bot.set(i, ItemStack.EMPTY); // counted by its number already
                villager.restock();
                int count = 1 + round % 3;
                TradeReason reason = bot.trade(Deals.line(bot, 1, count));
                if (!reason.ok()) {
                    failures++;
                    TestMod.LOG.error("[FAIL] buying: {}", reason);
                }
                if (round % 3 == 0) server.getPlayerList().saveAll();
                int before = Opened.of(bot.player()).count(GOODS);
                List<ItemStack> closed = java.util.stream.IntStream.range(0, 36).mapToObj(bot::item).toList();
                Reveals.tick(bot.player());
                int number = before;
                for (int i = 0; i < 36; i++) if (Mystery.isMystery(closed.get(i))) found(number++, bot.item(i));
                if (first && round == 0 && ThreadLocalRandom.current().nextBoolean()) Runtime.getRuntime().halt(0); // the very first one of this world
                if (round % 3 == 1) server.getPlayerList().saveAll();
                check(bot, "round " + round);
                bot.read();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The n-th find: written down at once if it is new, otherwise it has to be the same as before the crash. */
    private static void found(int number, ItemStack stack) throws IOException {
        String text = stack.getItem() + " " + stack.getCount() + " " + com.drehverschluss.tradescope.platform.Services.PLATFORM.powerLevel(stack) + " " + stack.getEnchantments().entrySet().stream().map(one -> one.getKey().getRegisteredName() + " " + one.getIntValue()).sorted().toList() + " " + stack.getComponentsPatch().size() + (MysteryTests.AFFIXES ? " " + MysteryModsTests.sorted(ItemStack.CODEC.encodeStart(server.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), stack).getOrThrow()) : "");
        checks++;
        if (number < known.size()) {
            again++;
            if (known.get(number).equals(text)) return;
            failures++;
            TestMod.LOG.error("[FAIL] find {} was {} and is {}", number, known.get(number), text);
            return;
        }
        if (number > known.size()) {
            failures++;
            TestMod.LOG.error("[FAIL] find {} without the ones before, {} are known", number, known.size());
        }
        known.add(text);
        Files.writeString(FOUND, text + "\n", StandardOpenOption.APPEND, StandardOpenOption.SYNC);
    }

    /** Nothing is free and nothing is lost. */
    private static void check(Bot bot, String what) {
        checks++;
        long closed = java.util.stream.IntStream.range(0, 36).filter(i -> Mystery.isMystery(bot.item(i))).count(), money = Ledger.of(bot.player()).money();
        long paid = (MONEY - money) / PRICE, there = Opened.of(bot.player()).count(GOODS) + closed;
        if (paid == there && (MONEY - money) % PRICE == 0) return;
        failures++;
        TestMod.LOG.error("[FAIL] {}: {} were paid, {} are there ({} of them closed)", what, paid, there, closed);
    }
}
