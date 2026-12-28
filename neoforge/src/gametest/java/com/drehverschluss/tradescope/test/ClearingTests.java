package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.market.Area;
import com.drehverschluss.tradescope.market.Markets;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.Clearing;
import com.drehverschluss.tradescope.stall.Handed;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.test.StallStaffTests.Stand;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;

/** X: a stall is cleared away, and its owner collects everything. Nothing is made or lost, whenever the server dies. */
final class ClearingTests {
    private static final Class<?> KEPT = Mods.type("com.drehverschluss.tradescope.stall.KeptStalls"), BUNDLE = Mods.type("com.drehverschluss.tradescope.stall.KeptStalls$Bundle");

    private ClearingTests() {}

    static void register() {
        add("x1_everything_comes_back", ClearingTests::everything);
        add("x1_villager_is_the_same", ClearingTests::villager);
        add("x1_full_inventory", ClearingTests::fullInventory);
        add("x1_no_place_for_the_villager", ClearingTests::noPlace);
        add("x2_twice_in_the_same_tick", ClearingTests::twice);
        add("x2_windows_that_are_open", ClearingTests::openWindows);
        add("x2_only_when_nothing_else_is_open", ClearingTests::notNow);
        add("x2_command_asks_first", ClearingTests::command);
        add("x3_owner_is_offline_and_the_server_starts_again", ClearingTests::offline);
        add("x3_crash_while_clearing", ClearingTests::crashClearing);
        add("x3_crash_while_collecting", ClearingTests::crashCollecting);
        add("x3_cannot_be_written", ClearingTests::notWritten);
        add("x4_abandoned", ClearingTests::abandoned);
        add("i_random_clearing", ClearingTests::random);
    }

    // ---------------------------------------------------------------- helpers

    private static Path folder(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("tradescope_kept_stalls");
    }

    /** As if nothing had ever been cleared away. */
    static void forgetAll(MinecraftServer server) {
        Mods.call(KEPT, "clear");
        if (!Files.isDirectory(folder(server))) return;
        try (Stream<Path> files = Files.list(folder(server))) {
            for (Path file : files.toList()) if (Files.isRegularFile(file)) Files.delete(file); else Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void add(String name, Consumer<Stand> test) {
        TestList.add(name, scene -> StallStaffTests.with(scene, stand -> {
            MinecraftServer server = stand.level.getServer();
            Markets markets = Markets.of(server);
            List.copyOf(markets.all().keySet()).forEach(markets::remove);
            forgetAll(server);
            // Everything happens in one tick here, but the villagers of a chunk come from the disk some moments after it.
            for (int i = 0; i < 400 && !stand.level.areEntitiesLoaded(new net.minecraft.world.level.ChunkPos(stand.main).toLong()); i++) {
                Mods.call(Mods.get(stand.level, "entityManager"), "tick");
                java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
            }
            check(stand.level.areEntitiesLoaded(new net.minecraft.world.level.ChunkPos(stand.main).toLong()), "the villagers of this chunk are not loaded");
            try {
                test.accept(stand);
            } finally {
                forgetAll(server);
                List.copyOf(markets.all().keySet()).forEach(markets::remove);
                ServerConfig.CLEAR_AFTER_DAYS.set(0);
            }
        }));
    }

    /** The server stops and starts: only what is in the files is still known. */
    private static void readAgain() {
        Mods.call(KEPT, "clear");
    }

    private static List<?> bundles(Bot owner) {
        Object kept = Mods.call(KEPT, "find", owner.player().getServer(), owner.player().getUUID());
        return kept == null ? List.of() : (List<?>) Mods.call(kept, "bundles");
    }

    private static List<CompoundTag> part(Object bundle, String part) {
        List<CompoundTag> tags = new ArrayList<>();
        for (Object tag : (List<?>) Mods.call(bundle, part)) tags.add((CompoundTag) tag);
        return tags;
    }

    /** A mod is gone or back: everything that waits for this owner is written with other names. */
    static void rename(Bot owner, java.util.function.UnaryOperator<CompoundTag> change) {
        Path file = folder(owner.player().getServer()).resolve(owner.player().getUUID() + ".dat");
        try {
            CompoundTag tag = net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            net.minecraft.nbt.NbtIo.writeCompressed(change.apply(tag), file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        readAgain();
    }

    private static int villagersKept(Bot owner) {
        return bundles(owner).stream().mapToInt(bundle -> part(bundle, "villagers").size()).sum();
    }

    /** Everything there is, the stalls as well: with the players, on the ground, in the stall that stands, and in the storage. */
    private static Map<Ledger.Kind, Long> total(Stand stand) {
        Map<Ledger.Kind, Long> count = new HashMap<>();
        StallEntity stall = stand.stall();
        if (stall != null) {
            Market.of(stall).forEach((kind, number) -> count.merge(kind, number, Long::sum));
            Market.add(count, (ItemStack) Mods.call(Stalls.class, "toItem", stall), 1);
        }
        for (Bot bot : stand.scene.bots) Market.of(bot).forEach((kind, number) -> count.merge(kind, number, Long::sum));
        for (var entity : stand.scene.ground()) Market.add(count, entity.getItem(), entity.getItem().getCount());
        for (Object bundle : bundles(stand.owner)) for (CompoundTag tag : part(bundle, "items")) {
            ItemStack stack = ItemStack.CODEC.parse(stand.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag).getOrThrow();
            Market.add(count, stack, stack.getCount());
        }
        return count;
    }

    /** Villagers, wherever they are. */
    private static int villagers(Stand stand) {
        return (stand.stall() != null && stand.stall().worker() != null ? 1 : 0) + stand.outside().size() + villagersKept(stand.owner);
    }

    /** Goods, something to buy, earnings and a level that is not the first one. */
    private static void fill(Stand stand) {
        StallEntity stall = stand.stall();
        stall.setData(stall.look().data().withKeeper(StallData.Keeper.OWNER).withTier(3));
        Mods.call(stall, "setProgress", new StallProgress(3, 87));
        Bot owner = stand.owner;
        owner.close();
        stand.openPage(owner);
        ItemStack special = InventoryTests.named("Special");
        for (ItemStack goods : new ItemStack[] {new ItemStack(Items.BREAD, 20), special}) {
            owner.set(9, goods.copy());
            done(owner.stall(Action.PUT, 0, 9, goods.getCount()), "goods");
        }
        done(owner.stallSave(0, 0, new ItemStack(Items.DIAMOND), 1, new ItemStack(Items.EMERALD, 7)), "wanting");
        owner.set(9, new ItemStack(Items.EMERALD, 40));
        done(owner.stall(Action.FILL, stall.shop().rows().getLast().id(), -1, 0), "paying in");
        Mods.call(stall.shop(), "setEarnings", List.of(new ItemStack(Items.GOLD_INGOT, 33), new ItemStack(Items.STICK, 2)));
        owner.close();
        owner.player().getInventory().clearContent();
        owner.read();
    }

    private static void cleared(StallEntity stall) {
        done(Clearing.clear(stall), "clearing");
    }

    // ---------------------------------------------------------------- X1

    private static void everything(Stand stand) {
        fill(stand);
        Map<Ledger.Kind, Long> before = total(stand);
        check(before.size() > 5, "too little to count: " + before);
        cleared(stand.stall());
        same(StallTests.parts(stand.level, stand.main), 0, "parts");
        check(stand.scene.ground().isEmpty(), "something lies on the ground");
        Market.compare(total(stand), before, "after clearing");
        check(MarketTests.read(stand.owner, "tradescope.stall.kept.cleared"), "the owner is not told");
        stand.owner.run(MarketTests.button(stand.owner));
        Market.compare(Market.of(stand.owner), before, "with the owner");
        check(bundles(stand.owner).isEmpty() && !Clearing.hasSomething(stand.owner.player()), "something is still waiting");
        Market.mirror(stand.owner, "after collecting");
        // The stall is the same as before.
        ItemStack item = stand.owner.player().getInventory().items.stream().filter(stack -> stack.is(Stalls.item)).findFirst().orElseThrow();
        same(item.get(StallData.COMPONENT).tier(), 3, "level");
        same(item.get(StallProgress.COMPONENT), new StallProgress(3, 87), "experience");
        stand.owner.run("tradescope collect");
        Market.compare(Market.of(stand.owner), before, "after asking again");
    }

    private static void villager(Stand stand) {
        Villager villager = StallStaffTests.rich(stand, UUID.randomUUID());
        CompoundTag before = StallStaffTests.data(villager);
        stand.takesIn(villager);
        stand.owner.close();
        cleared(stand.stall());
        same(stand.outside().size(), 0, "villagers in the world after clearing");
        same(villagersKept(stand.owner), 1, "villagers in the storage");
        readAgain();
        // Far away from where the stall was
        stand.owner.player().teleportTo(stand.level, stand.main.getX() + 6.5, stand.main.getY(), stand.main.getZ() - 5.5, 0, 0);
        stand.owner.run("tradescope collect");
        same(stand.outside().size(), 1, "villagers in the world");
        Villager now = stand.outside().getFirst();
        StallStaffTests.sameData(StallStaffTests.data(now), before, "after collecting");
        check(now.distanceTo(stand.owner.player()) < 5, "it stands somewhere else");
        check(((Handed) now).tradescope$handed() == null, "a mark stays on the villager");
        same(villagers(stand), 1, "villagers");
        ItemStack item = stand.owner.player().getInventory().items.stream().filter(stack -> stack.is(Stalls.item)).findFirst().orElseThrow();
        same(item.get(StallData.COMPONENT).form(), StallData.MARKET, "form of the stall without its villager");
    }

    private static void fullInventory(Stand stand) {
        fill(stand);
        Villager villager = StallStaffTests.rich(stand, UUID.randomUUID());
        Map<Ledger.Kind, Long> before = total(stand);
        cleared(stand.stall());
        villager.discard();
        Bot owner = stand.owner;
        owner.fill(new ItemStack(Items.COBBLESTONE));
        owner.set(20, new ItemStack(Items.BREAD, 60));
        Market.add(before, new ItemStack(Items.COBBLESTONE), 35 * 64);
        Market.add(before, new ItemStack(Items.BREAD), 60);
        owner.run("tradescope collect");
        same(owner.item(20).getCount(), 64, "bread that has room");
        Market.compare(total(stand), before, "a little had room");
        owner.run("tradescope collect");
        check(MarketTests.read(owner, "tradescope.stall.kept.inventory_full"), "nothing about the full inventory");
        for (int slot = 9; slot < 14; slot++) {
            Market.add(before, owner.item(slot), -owner.item(slot).getCount());
            owner.set(slot, ItemStack.EMPTY);
            readAgain();
            owner.run("tradescope collect");
            Market.compare(total(stand), before, "one more place");
            Market.mirror(owner, "one more place");
        }
        for (int slot = 0; slot < 36; slot++) if (owner.item(slot).is(Items.COBBLESTONE)) { Market.add(before, owner.item(slot), -64); owner.set(slot, ItemStack.EMPTY); }
        owner.run("tradescope collect");
        Market.compare(Market.of(owner), before, "all of it");
        check(bundles(owner).isEmpty(), "something is still waiting");
    }

    private static void noPlace(Stand stand) {
        stand.takesIn(StallStaffTests.rich(stand, UUID.randomUUID()));
        stand.owner.close();
        cleared(stand.stall());
        ServerWalls walls = new ServerWalls(stand);
        walls.build();
        stand.owner.run("tradescope collect");
        same(stand.outside().size(), 0, "villagers in the wall");
        same(villagersKept(stand.owner), 1, "villagers that wait");
        check(stand.owner.player().getInventory().items.stream().anyMatch(stack -> stack.is(Stalls.item)), "the stall has room");
        stand.owner.run("tradescope collect");
        check(MarketTests.read(stand.owner, "tradescope.stall.kept.no_place"), "nothing about the place");
        walls.remove();
        stand.owner.run("tradescope collect");
        same(villagers(stand), 1, "villagers");
        same(stand.outside().size(), 1, "villagers in the world");
    }

    /** Around the owner, nobody else has room in there. */
    private record ServerWalls(Stand stand) {
        void build() {
            BlockPos feet = stand.main.offset(0, 0, -5);
            stand.owner.player().teleportTo(stand.level, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, 0, 0);
            set(feet, Blocks.STONE);
        }

        void remove() {
            set(stand.main.offset(0, 0, -5), Blocks.AIR);
        }

        private void set(BlockPos feet, Block block) {
            for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 2, 1)))
                if (!pos.equals(feet) && !pos.equals(feet.above())) stand.level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ---------------------------------------------------------------- X2

    private static void twice(Stand stand) {
        fill(stand);
        Villager villager = StallStaffTests.rich(stand, UUID.randomUUID());
        villager.discard();
        StallEntity stall = stand.stall();
        Map<Ledger.Kind, Long> before = total(stand);
        cleared(stall);
        check(Clearing.clear(stall) != null, "cleared away twice");
        Market.compare(total(stand), before, "cleared twice");
        String command = MarketTests.button(stand.owner);
        for (int i = 0; i < 3; i++) stand.owner.run(command);
        Market.compare(total(stand), before, "collected three times");
        readAgain();
        stand.owner.run(command);
        Market.compare(total(stand), before, "and again after a restart");
        // Somebody else gets nothing.
        stand.scene.bot().run("tradescope collect");
        Market.compare(total(stand), before, "somebody else asks");
    }

    private static void openWindows(Stand stand) {
        fill(stand);
        StallEntity stall = stand.stall();
        var bread = stall.shop().rows().getFirst();
        stand.openPage(stand.owner);
        done(stand.owner.stallSave(bread.id(), bread.mark(), ItemStack.EMPTY, 1, new ItemStack(Items.STICK)), "the price");
        Bot customer = stand.scene.bot();
        customer.set(9, new ItemStack(Items.STICK, 10));
        stand.open(customer);
        customer.read();
        var line = Market.line(stall.shop().rows().getFirst(), 3, 9, 3);
        Map<Ledger.Kind, Long> before = total(stand);
        cleared(stall);
        // Everything that was on its way arrives in the same tick.
        same(customer.stallTrade(line), TradeReason.TRADER_GONE, "trading after clearing");
        for (Action action : new Action[] {Action.TAKE_OUT, Action.COLLECT, Action.TAKE_DOWN, Action.TURN}) check(stand.owner.stall(action, bread.id(), -1, 0) != null, action + " after clearing");
        Market.compare(total(stand), before, "after late requests");
        customer.player().tick();
        stand.owner.close();
        customer.close();
        // With a villager somebody trades with, it waits.
        Stalls.place(stand.level, stand.main, Direction.NORTH, StallData.NEW.withOwner(stand.owner.player().getGameProfile()));
        stand.takesIn(stand.villager(VillagerProfession.FARMER, 2));
        stand.owner.close();
        stand.open(customer);
        check(Clearing.clear(stand.stall()) != null && stand.stall().worker() != null, "cleared away while somebody trades");
        customer.close();
        cleared(stand.stall());
        same(villagers(stand), 1, "villagers");
    }

    private static void notNow(Stand stand) {
        fill(stand);
        cleared(stand.stall());
        Map<Ledger.Kind, Long> before = total(stand);
        Bot owner = stand.owner;
        Stalls.place(stand.level, stand.main, Direction.NORTH, StallData.NEW.withOwner(owner.player().getGameProfile()));
        owner.openStall(stand.stall());
        owner.run("tradescope collect");
        same(bundles(owner).size(), 1, "waiting while a window is open");
        owner.close();
        owner.player().setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        owner.run("tradescope collect");
        same(bundles(owner).size(), 1, "waiting for a spectator");
        owner.player().setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Mods.call(Stalls.class, "vanish", stand.stall());
        Market.compare(total(stand), before, "refused");
        owner.run("tradescope collect");
        Market.compare(Market.of(owner), before, "collected");
    }

    private static void command(Stand stand) {
        fill(stand);
        Bot bot = stand.scene.bot();
        BlockPos before = stand.main.offset(0, 0, -3);
        bot.player().teleportTo(stand.level, before.getX() + 0.5, before.getY(), before.getZ() + 0.5, 0, 10);
        bot.player().setYHeadRot(0); // a new player looks a few degrees to the side, a real one turns the head with the next tick
        bot.run("tradescope market evict");
        check(stand.stall() != null, "somebody who is no operator clears a stall away");
        StallTests.op(bot);
        try {
            bot.run("tradescope market evict");
            check(stand.stall() != null, "cleared away without asking");
            String yes = MarketTests.button(bot);
            stand.owner.run(yes);
            check(stand.stall() != null, "the owner answers for the operator");
            bot.run(yes);
            bot.read();
            check(stand.stall() == null && bundles(stand.owner).size() == 1, "it still stands: " + bot.client.chat);
            bot.run(yes);
            same(bundles(stand.owner).size(), 1, "answered twice");
        } finally {
            StallTests.deop(bot);
        }
    }

    // ---------------------------------------------------------------- X3

    private static void offline(Stand stand) {
        fill(stand);
        Map<Ledger.Kind, Long> before = total(stand);
        stand.owner.disconnect();
        cleared(stand.stall());
        readAgain();
        stand.owner.join();
        check(MarketTests.read(stand.owner, "tradescope.stall.kept.cleared"), "nothing in the chat after joining");
        stand.owner.run("tradescope collect");
        Market.compare(Market.of(stand.owner), before, "after a restart");
        stand.owner.disconnect();
        stand.owner.join();
        Market.compare(Market.of(stand.owner), before, "saved with the player");
        check(!MarketTests.read(stand.owner, "tradescope.stall.kept.cleared"), "told again");
    }

    /** Only the storage was written: the old file of the world still has the stall. */
    private static void crashClearing(Stand stand) {
        fill(stand);
        for (boolean old : new boolean[] {false, true}) {
            StallEntity stall = stand.stall();
            if (old) Mods.set(stall, StallEntity.class, "id", null); // built before there were numbers, and never saved since
            CompoundTag tag = CopyTests.saved(stall);
            check(old != tag.hasUUID("number"), "the number is " + (old ? "" : "not ") + "saved");
            Map<Ledger.Kind, Long> before = total(stand);
            cleared(stall);
            readAgain();
            // The world comes back as it was.
            Stalls.place(stand.level, stand.main, Direction.NORTH, StallData.NEW);
            StallEntity again = CopyTests.loaded(stand.stall(), tag);
            var chunk = stand.level.getChunkAt(stand.main);
            chunk.removeBlockEntity(stand.main);
            chunk.setBlockEntity(again);
            Bot customer = stand.scene.bot();
            customer.openStall(again);
            check(customer.player().containerMenu == customer.player().inventoryMenu, "a stall that is not real opens");
            check(Stalls.takeDown(stand.owner.player(), again) != null, "it can be taken down");
            check(Clearing.clear(again) != null, "it can be cleared away again");
            stand.level.setBlock(stand.main.above(2), Blocks.AIR.defaultBlockState(), 3);
            check(stand.scene.ground().isEmpty(), "it leaves something behind: " + stand.scene.ground());
            Stalls.place(stand.level, stand.main, Direction.NORTH, StallData.NEW);
            again = CopyTests.loaded(stand.stall(), tag);
            chunk.removeBlockEntity(stand.main);
            chunk.setBlockEntity(again);
            Mods.call(StallEntity.class, "tick", stand.level, stand.main, again.getBlockState(), again);
            same(StallTests.parts(stand.level, stand.main), 0, "parts after the first tick");
            Market.compare(total(stand), before, "after a crash");
            stand.owner.run("tradescope collect");
            Market.compare(total(stand), before, "collected after a crash");
            if (old) return;
            // Placed again it is a new stall, and stays.
            stand.owner.player().getInventory().clearContent();
            Stalls.place(stand.level, stand.main, Direction.NORTH, StallData.NEW.withOwner(stand.owner.player().getGameProfile()));
            Mods.call(StallEntity.class, "tick", stand.level, stand.main, stand.stall().getBlockState(), stand.stall());
            check(stand.stall() != null, "a new stall at the same place disappears");
            fill(stand);
        }
    }

    /** Every moment between two files, played through by hand. */
    private static void crashCollecting(Stand stand) {
        stand.takesIn(StallStaffTests.rich(stand, UUID.randomUUID()));
        stand.owner.close();
        cleared(stand.stall());
        Bot owner = stand.owner;
        List<?> all = List.copyOf(bundles(owner));
        Object kept = Mods.call(KEPT, "find", owner.player().getServer(), owner.player().getUUID());
        Object withoutItems = Mods.create(BUNDLE.getName(), "", List.of(), part(all.getFirst(), "villagers"));
        UUID number = UUID.randomUUID(), token = UUID.randomUUID();
        check((Boolean) Mods.call(kept, "begin", number, List.of(withoutItems), Set.of(token)), "not written");

        // 1. The player was not saved with the items.
        readAgain();
        ((Handed) owner.player()).tradescope$handed(new Handed.Mark(owner.player().getUUID(), UUID.randomUUID())); // from another time
        Clearing.joined(owner.player());
        same(bundles(owner), all, "everything is still there");
        // 2. The player was saved with them.
        readAgain();
        ((Handed) owner.player()).tradescope$handed(new Handed.Mark(owner.player().getUUID(), number));
        CompoundTag tag = owner.player().saveWithoutId(new CompoundTag());
        ((Handed) owner.player()).tradescope$handed(null);
        owner.player().readAdditionalSaveData(tag);
        Clearing.joined(owner.player());
        same(bundles(owner), List.of(withoutItems), "only the villager is still there");
        // Another stall that comes before the owner is back is there in both cases.
        readAgain();
        Stalls.place(stand.level, stand.main, Direction.NORTH, StallData.NEW.withOwner(owner.player().getGameProfile()));
        cleared(stand.stall());
        readAgain();
        Clearing.joined(owner.player());
        same(bundles(owner).size(), 2, "with a stall that was cleared meanwhile");
        same(part(bundles(owner).getFirst(), "items").size(), 0, "items that have arrived already");
        // 3. The villager was saved in the world, but the storage has not let it go.
        CompoundTag saved = part(withoutItems, "villagers").getFirst();
        Villager outside = EntityType.VILLAGER.create(stand.level);
        outside.load(saved.copy());
        check(Clearing.isStale(stand.level, outside), "its number is not known");
        outside.setUUID(UUID.randomUUID());
        check(!Clearing.isStale(stand.level, outside), "any villager is refused");
        ((Handed) outside).tradescope$handed(new Handed.Mark(owner.player().getUUID(), token));
        CompoundTag again = outside.saveWithoutId(new CompoundTag());
        Villager loaded = EntityType.VILLAGER.create(stand.level);
        loaded.load(again);
        check(Clearing.isStale(stand.level, loaded), "the mark is not known");
        // 4. Everything has arrived: the same villager is good.
        owner.player().getInventory().clearContent();
        owner.run("tradescope collect");
        same(villagers(stand), 1, "villagers");
        same(stand.outside().size(), 1, "villagers in the world");
        readAgain();
        check(!Clearing.isStale(stand.level, stand.outside().getFirst()), "it is refused after it has arrived");
    }

    /** A folder stands where the file should be. */
    private static void notWritten(Stand stand) {
        fill(stand);
        Map<Ledger.Kind, Long> before = total(stand);
        Path file = folder(stand.level.getServer()).resolve(stand.owner.player().getUUID() + ".dat");
        try {
            Files.createDirectories(file.resolveSibling(file.getFileName() + ".tmp"));
            check(Clearing.clear(stand.stall()) != null, "cleared away without a file");
            check(stand.stall() != null && bundles(stand.owner).isEmpty(), "the stall is gone");
            Market.compare(total(stand), before, "not cleared");
            Files.delete(file.resolveSibling(file.getFileName() + ".tmp"));
            cleared(stand.stall());
            Files.createDirectories(file.resolveSibling(file.getFileName() + ".tmp"));
            stand.owner.run("tradescope collect");
            Market.compare(total(stand), before, "not collected");
            same(bundles(stand.owner).size(), 1, "waiting");
            Files.delete(file.resolveSibling(file.getFileName() + ".tmp"));
            // A file nobody can read is never replaced.
            byte[] good = Files.readAllBytes(file);
            Files.write(file, new byte[] {1, 2, 3});
            readAgain();
            Stalls.place(stand.level, stand.main, Direction.NORTH, StallData.NEW.withOwner(stand.owner.player().getGameProfile()));
            check(Clearing.clear(stand.stall()) != null, "cleared into a broken file");
            same(Files.readAllBytes(file).length, 3, "size of the broken file");
            Files.write(file, good);
            readAgain();
            Mods.call(Stalls.class, "vanish", stand.stall());
            stand.owner.run("tradescope collect");
            Market.compare(Market.of(stand.owner), before, "collected in the end");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---------------------------------------------------------------- X4

    private static void abandoned(Stand stand) {
        fill(stand);
        Markets markets = Markets.of(stand.level.getServer());
        MinecraftServer server = stand.level.getServer();
        long[] today = {1000};
        var clock = Markets.today;
        Markets.today = () -> today[0];
        try {
            Area area = Area.of(stand.level.dimension(), stand.main.offset(-3, -1, -3), stand.main.offset(3, -1, 3));
            markets.add(MarketTests.NAME, area);
            markets.look(server);
            Markets.note(stand.stall());
            stand.owner.disconnect();
            Runnable tick = () -> { markets.look(server); Mods.call(Clearing.class, "look", stand.stall()); Clearing.tick(); };
            today[0] += 400; // the server was off for a year
            tick.run();
            ServerConfig.CLEAR_AFTER_DAYS.set(2);
            tick.run();
            check(stand.stall() != null, "days on which the server was off count");
            today[0]++;
            tick.run();
            check(stand.stall() != null, "too early");
            markets.remove(MarketTests.NAME);
            for (int i = 0; i < 5; i++) { today[0]++; tick.run(); }
            check(stand.stall() != null, "cleared away outside of a marketplace");
            markets.add(MarketTests.NAME, area);
            Markets.note(stand.stall());
            // An operator has built it.
            StallTests.op(stand.owner);
            for (int i = 0; i < 5; i++) { today[0]++; tick.run(); }
            StallTests.deop(stand.owner);
            check(stand.stall() != null, "the stall of an operator is cleared away");
            // Somebody who comes by now and then keeps it.
            stand.owner.join();
            markets.look(server);
            stand.owner.disconnect();
            for (int day = 1; day <= 3; day++) {
                check(stand.stall() != null, "gone on day " + day);
                today[0]++;
                tick.run();
            }
            check(stand.stall() == null, "it still stands after two full days");
            stand.owner.join();
            check(MarketTests.read(stand.owner, "tradescope.stall.kept.cleared.market"), "the marketplace has no name in the chat");
            stand.owner.run("tradescope collect");
            check(bundles(stand.owner).isEmpty(), "something is still waiting");
        } finally {
            Markets.today = clock;
        }
    }

    // ---------------------------------------------------------------- everything at random

    private static void random(Stand stand) {
        int sequences = Integer.getInteger("tradescope.sequences", 5000) / 5;
        long first = Long.getLong("tradescope.seed", System.nanoTime());
        int cleared = 0, collected = 0, partly = 0;
        Bot owner = stand.owner;
        AwayTests.around(stand.level, stand.main); // a villager that comes out may stand in the next chunk, and nobody finds it before that one is ready
        for (int i = 0; i < sequences; i++) {
            Random random = new Random(first + i);
            List<String> log = new ArrayList<>();
            stand.scene.clearGround();
            stand.outside().forEach(Entity::discard);
            if (stand.stall() != null) Mods.call(Stalls.class, "vanish", stand.stall());
            owner.close();
            owner.player().getInventory().clearContent();
            forgetAll(stand.level.getServer());
            int filled = random.nextInt(37);
            for (int slot = 0; slot < filled; slot++) owner.set(random.nextInt(36), new ItemStack(random.nextBoolean() ? Items.COBBLESTONE : Items.BREAD, 1 + random.nextInt(64)));
            Map<Ledger.Kind, Long> before = total(stand);
            int villagers = 0;
            for (int step = 0; step < 14; step++) {
                String what;
                int choice = random.nextInt(100);
                if (stand.stall() == null && choice < 45) {
                    what = "a new stall";
                    Stalls.place(stand.level, stand.main, Direction.from2DDataValue(random.nextInt(4)), StallData.NEW.withTier(1 + random.nextInt(5)).withOwner(owner.player().getGameProfile()));
                    if (random.nextInt(3) > 0) {
                        stand.stall().setData(stand.stall().look().data().withKeeper(StallData.Keeper.OWNER));
                        List<ItemStack> earnings = new ArrayList<>();
                        for (int n = random.nextInt(28); n > 0; n--) earnings.add(random.nextInt(5) == 0 ? InventoryTests.named("N" + random.nextInt(3)) : new ItemStack(random.nextBoolean() ? Items.BREAD : Items.EMERALD, 1 + random.nextInt(64)));
                        Mods.call(stand.stall().shop(), "setEarnings", earnings);
                    } else {
                        Villager villager = EntityType.VILLAGER.create(stand.level);
                        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.MASON).setLevel(1 + random.nextInt(5)));
                        Mods.call(stand.stall(), "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stand.stall(), villager.saveWithoutId(new CompoundTag()), StallData.MARKET, false));
                        villagers++;
                    }
                    before = total(stand);
                } else if (choice < 55) {
                    what = "clearing";
                    if (stand.stall() != null && Clearing.clear(stand.stall()) == null) cleared++;
                } else if (choice < 80) {
                    what = "collecting";
                    int waiting = bundles(owner).size();
                    owner.run("tradescope collect");
                    if (random.nextInt(4) == 0) owner.run("tradescope collect");
                    if (waiting > 0 && bundles(owner).isEmpty()) collected++;
                    else if (waiting > 0) partly++;
                } else if (choice < 90) {
                    what = "throwing away";
                    for (int n = random.nextInt(12); n > 0; n--) owner.set(random.nextInt(36), ItemStack.EMPTY);
                    before = total(stand);
                } else if (choice < 95) {
                    what = "a restart";
                    readAgain();
                } else {
                    what = "leaving and joining";
                    owner.disconnect();
                    owner.join();
                }
                log.add(what);
                String where = "seed " + (first + i) + ", step " + step + " " + log;
                Market.compare(total(stand), before, where);
                same(villagers(stand), villagers, where + ": villagers");
                Market.mirror(owner, where);
            }
        }
        check(cleared > sequences && collected > sequences / 4 && partly > sequences / 10, "too little has happened: " + cleared + ", " + collected + ", " + partly);
        TestMod.LOG.info("[INFO] {} random sequences, {} stalls cleared away, {} times everything was collected and {} times a part, first seed {}", sequences, cleared, collected, partly, first);
    }
}
