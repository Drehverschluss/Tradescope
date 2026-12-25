package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.look.Looks;
import com.drehverschluss.tradescope.network.stall.ControlMoved;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;

/** Z as well: levers, cranks and whistles of a stall. The server decides whether a click counts, everybody nearby hears of it, and nothing else ever changes. */
final class ControlTests {
    /** A stall that is only there for tests: level 1 a lever and a crank, 2 a lever and a bell, 3 a lever that goes back by itself, 4 a lever, 5 nothing. */
    private static final ResourceLocation LEVERS = ResourceLocation.fromNamespaceAndPath(TestMod.ID, "levers");

    private ControlTests() {}

    static void register() {
        TestList.add("z5_hit_from_every_side", ControlTests::sides);
        TestList.add("z5_lever_before_merchant", with(ControlTests::order));
        TestList.add("z6_when_a_click_counts", with(ControlTests::locks));
        TestList.add("z6_who_cannot_click", with(ControlTests::nobody));
        TestList.add("z6_nothing_else_changes", with(ControlTests::nothingElse));
        TestList.add("z7_saved_and_sent", with(ControlTests::saved));
        TestList.add("z7_other_level_look_and_place", with(ControlTests::changes));
        TestList.add("z7_taken_down", with(ControlTests::takenDown));
        TestList.add("z8_only_the_owner", with(ControlTests::onlyOwner));
        TestList.add("z9_whistle_for_every_trade", with(ControlTests::sale));
        TestList.add("z10_sign_in_front_of_the_stall", scene -> sign());
    }

    /** A stall with its owner behind the counter, and a customer in front of the lever. */
    private record Place(Scene scene, Market market, Bot customer) {
        StallEntity stall() {
            return market.stall();
        }

        BlockHitResult at(String control) {
            return hit(stall(), control);
        }

        /** @return has everybody heard of it? */
        boolean click(Bot bot, String control) {
            for (Bot one : List.of(bot, market.owner)) hears(one);
            bot.client.moved.clear();
            market.owner.read();
            market.owner.client.moved.clear();
            bot.use(at(control));
            market.owner.read();
            same(bot.client.moved, market.owner.client.moved, "both hear the same");
            for (ControlMoved moved : bot.client.moved) same(moved.main() + moved.control(), stall().getBlockPos() + control, "what they hear");
            check(bot.client.moved.size() < 2, "it is said twice");
            return !bot.client.moved.isEmpty();
        }

        void later(int ticks) {
            ServerLevelData data = (ServerLevelData) scene.level.getLevelData();
            data.setGameTime(data.getGameTime() + ticks);
        }

        void look(int tier) {
            stall().setData(stall().look().data().withTier(tier).withLook(Optional.of(LEVERS)));
        }
    }

    private static Consumer<Scene> with(Consumer<Place> test) {
        return scene -> {
            Market market = new Market(scene, 1);
            long time = scene.level.getGameTime();
            try {
                Bot customer = scene.bot();
                market.owner.close();
                for (Bot bot : List.of(market.owner, customer)) stand(bot, market.main);
                Mods.set(market.stall(), StallEntity.class, "lookGranted", true); // as an operator gives it
                Place place = new Place(scene, market, customer);
                place.look(1);
                check(market.stall().tier().controls().size() == 2, "the stall for tests is not there");
                test.accept(place);
            } finally {
                ((ServerLevelData) scene.level.getLevelData()).setGameTime(time);
                market.end();
            }
        };
    }

    private static void stand(Bot bot, BlockPos main) {
        bot.player().teleportTo(bot.player().serverLevel(), main.getX() + 0.5, main.getY(), main.getZ() - 1.5, 0, 0);
        bot.player().getInventory().selected = 0;
        bot.set(0, ItemStack.EMPTY);
    }

    /** A bot never says that it has got a chunk. Until then the game counts it as somebody who does not see the stall yet, and gets everything with the chunk. */
    private static void hears(Bot bot) {
        bot.player().serverLevel().getChunkSource().move(bot.player());
        ((java.util.Collection<?>) Mods.get(bot.player().connection.chunkSender, "pendingChunks")).clear();
    }

    /** The middle of the front of its first box. */
    private static BlockHitResult hit(StallEntity stall, String control) {
        List<Double> box = stall.tier().controls().get(control).boxes().getFirst();
        Vec3 point = StallSpace.toWorld(stall.facing(), (box.get(0) + box.get(3)) / 2, (box.get(1) + box.get(4)) / 2, box.get(2)).add(Vec3.atLowerCornerOf(stall.getBlockPos()));
        Vec3 inside = StallSpace.toWorld(stall.facing(), (box.get(0) + box.get(3)) / 2, (box.get(1) + box.get(4)) / 2, box.get(2) + 0.1).add(Vec3.atLowerCornerOf(stall.getBlockPos()));
        return new BlockHitResult(point, stall.facing(), BlockPos.containing(inside), false);
    }

    // ---------------------------------------------------------------- where

    /** With the rays of the game, turned every way: also at the real stalls if their mod is there. */
    private static void sides(Scene scene) {
        BlockPos main = StallTests.floor(scene.level, scene.origin);
        int found = 0;
        try {
            for (ResourceLocation look : Looks.all().stream().map(one -> one.id()).toList()) for (int tier = 1; tier <= StallData.TIERS; tier++) for (Direction facing : Direction.Plane.HORIZONTAL) for (StallData.Keeper keeper : new StallData.Keeper[] {StallData.Keeper.NOBODY, StallData.Keeper.OWNER}) {
                StallData data = StallData.NEW.withTier(tier).withLook(Optional.of(look)).withKeeper(keeper).withOwner(new com.mojang.authlib.GameProfile(new java.util.UUID(1, 2), "Alex"));
                StallForm.Tier size = StallForm.tier(scene.level.registryAccess(), data);
                if (size.controls().isEmpty()) continue;
                StallEntity stall = Stalls.place(scene.level, main, facing, data);
                Vec3 corner = Vec3.atLowerCornerOf(main);
                for (Map.Entry<String, StallForm.Control> control : size.controls().entrySet()) {
                    String what = look + " " + tier + " to the " + facing + ": " + control.getKey();
                    List<Double> box = control.getValue().boxes().getFirst();
                    int hits = 0, tries = 0;
                    for (double[] eye : new double[][] {{0, 25.9, -40}, {-30, 25.9, -34}, {30, 25.9, -34}, {-50, 25.9, 0}, {50, 25.9, 0}}) for (double x : new double[] {0.2, 0.5, 0.8}) for (double y : new double[] {0.2, 0.5, 0.8}) {
                        Vec3 from = StallSpace.toWorld(facing, eye[0], eye[1], eye[2]).add(corner), to = StallSpace.toWorld(facing, box.get(0) + (box.get(3) - box.get(0)) * x, box.get(1) + (box.get(4) - box.get(1)) * y, (box.get(2) + box.get(5)) / 2).add(corner);
                        BlockHitResult hit = scene.level.clip(new ClipContext(from, from.add(to.subtract(from).normalize().scale(4.5)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
                        tries++;
                        if (hit.getType() == HitResult.Type.BLOCK && control.getKey().equals(stall.controlAt(hit.getLocation()))) hits++;
                    }
                    check(hits >= 9, what + ": only " + hits + " of " + tries + " rays find it");
                    found++;
                    // Nobody bumps into it, and it is no part of the lines around the stall
                    var shape = size.controlShape(control.getKey(), facing);
                    check(!shape.isEmpty(), what + " has no lines");
                    for (int part = 0; part < StallSpace.PARTS; part++) {
                        BlockPos offset = StallSpace.offset(facing, part);
                        var own = shape.move(-offset.getX(), -offset.getY(), -offset.getZ());
                        check(!Shapes.joinIsNotEmpty(Shapes.join(own, Shapes.block(), BooleanOp.AND), size.shape(data, facing, part, true), BooleanOp.ONLY_FIRST), what + ": a part of it cannot be hit");
                    }
                    check(!size.whole(data, facing).bounds().equals(size.whole(data, facing).bounds().minmax(shape.bounds())) || look.equals(ResourceLocation.fromNamespaceAndPath("tradescope", "create")), what + " stops somebody");
                    for (AABB line : size.outline(data, facing).toAabbs()) check(shape.toAabbs().stream().noneMatch(line::equals), what + " is in the outline");
                }
                StallTests.sweep(scene.level, main);
                StallTests.floor(scene.level, scene.origin);
            }
        } finally {
            StallTests.sweep(scene.level, main);
        }
        check(found >= 2 * 4 * 6, "only " + found + " parts to click");
        TestMod.LOG.info("[INFO] z5: {} times a part to click was hit", found);
    }

    /** First the lever, then the merchant, then the rest if nobody is there. Whatever is in the hand is not used. */
    private static void order(Place place) {
        for (Bot bot : List.of(place.market.owner, place.customer)) for (ItemStack hand : new ItemStack[] {ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 5), new ItemStack(Items.BREAD, 5), new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.VILLAGER_SPAWN_EGG)}) {
            bot.set(0, hand.copy());
            place.later(100);
            check(place.click(bot, "lever"), "the lever does not move with " + hand);
            check(bot.player().containerMenu == bot.player().inventoryMenu, "a window opens at the lever");
            check(ItemStack.matches(bot.item(0), hand), hand + " was used at the lever: " + bot.item(0));
            StallTests.standing(place.scene.level, place.market.main, "after a click with " + hand);
            bot.set(0, ItemStack.EMPTY);
            bot.use(place.market.main);
            check(bot == place.customer ? bot.player().containerMenu instanceof StallMenu : bot.player().containerMenu instanceof OwnStallMenu, "no window at the merchant");
            bot.close();
        }
        // Nobody there: the whole stall counts, but the lever is still a lever
        place.stall().setData(place.stall().look().data().withKeeper(StallData.Keeper.NOBODY));
        place.later(100);
        check(place.click(place.market.owner, "lever"), "the lever of an empty stall");
        check(place.market.owner.player().containerMenu == place.market.owner.player().inventoryMenu, "a window opens at the lever of an empty stall");
        place.market.owner.use(place.market.main);
        check(place.market.owner.player().containerMenu instanceof OwnStallMenu, "the owner does not get at the empty stall");
        place.market.owner.close();
    }

    // ---------------------------------------------------------------- when

    private static void locks(Place place) {
        Bot bot = place.customer;
        // A switch: 1.5 seconds off, 2 seconds on. Clicks in between do nothing, whoever clicks
        check(place.click(bot, "lever") && !bot.client.moved.getFirst().on(), "switched off");
        check(!place.stall().controls().isOn("lever"), "it is off");
        for (int tick = 0; tick < 30; tick++) {
            check(!place.click(tick % 2 == 0 ? bot : place.market.owner, "lever"), "a click after " + tick + " ticks");
            place.later(1);
        }
        check(place.click(bot, "lever") && bot.client.moved.getFirst().on(), "switched on after 30 ticks");
        place.later(39);
        check(!place.click(bot, "lever"), "39 ticks later");
        place.later(1);
        check(place.click(bot, "lever"), "40 ticks later");
        place.later(100);
        // The crank only changes the speed: again and again, but at most four times a second
        int counted = 0;
        for (int tick = 0; tick < 100; tick++) {
            if (place.click(bot, "crank")) counted++;
            place.later(1);
        }
        same(counted, 20, "clicks on the crank in five seconds");
        check(place.stall().controls().isOn("crank"), "nothing stays of it");
        // A bell moves: not before it is still again. The lever beside it does not care
        place.look(2);
        check(place.click(bot, "bell") && bot.client.moved.getFirst().on(), "the bell");
        check(place.click(bot, "lever"), "the lever while the bell rings");
        place.later(23);
        check(!place.click(bot, "bell"), "the bell still rings");
        place.later(1);
        check(place.click(bot, "bell"), "the bell again");
        // The time of the world went back, by a command or a copy of the world
        place.look(1);
        place.click(bot, "lever");
        place.later(-1_000_000);
        check(place.click(bot, "lever"), "it is locked for a million ticks");
    }

    // ---------------------------------------------------------------- who

    private static void nobody(Place place) {
        Bot bot = place.customer;
        BlockPos main = place.market.main;
        bot.player().setGameMode(GameType.SPECTATOR);
        check(!place.click(bot, "lever"), "a spectator");
        bot.player().setGameMode(GameType.ADVENTURE);
        check(place.click(bot, "lever"), "in adventure mode everybody can");
        bot.player().setGameMode(GameType.SURVIVAL);
        place.later(100);
        var fake = net.neoforged.neoforge.common.util.FakePlayerFactory.get(place.scene.level, place.market.owner.player().getGameProfile());
        fake.moveTo(main.getX() + 0.5, main.getY(), main.getZ() - 1.5, 0, 0);
        boolean on = place.stall().controls().isOn("lever");
        fake.gameMode.useItemOn(fake, place.scene.level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, place.at("lever"));
        same(place.stall().controls().isOn("lever"), on, "a machine with the name of the owner");
        bot.player().teleportTo(place.scene.level, main.getX() + 0.5, main.getY(), main.getZ() - 40, 0, 0);
        bot.use(place.at("lever"));
        same(place.stall().controls().isOn("lever"), on, "from 40 blocks away");
        stand(bot, main);
        // The usual way of the game, with its own check of the reach
        BlockHitResult hit = place.at("lever");
        for (double[] far : new double[][] {{-1.5, 1}, {-8, 0}}) {
            bot.player().teleportTo(place.scene.level, main.getX() + 1.5, main.getY(), main.getZ() + far[0], 0, 0);
            Mods.set(bot.player().connection, net.minecraft.server.network.ServerGamePacketListenerImpl.class, "awaitingPositionFromClient", null);
            hears(bot);
            bot.client.moved.clear();
            bot.player().connection.handleUseItemOn(new net.minecraft.network.protocol.game.ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, 1));
            bot.read();
            same(bot.client.moved.size(), (int) far[1], "by a packet from " + far[0]);
            place.later(100);
        }
        // Sneaking with a block in the hand builds, as everywhere
        stand(bot, main);
        bot.set(0, new ItemStack(Items.COBBLESTONE, 5));
        bot.player().setShiftKeyDown(true);
        check(!place.click(bot, "lever"), "sneaking with a block");
        bot.player().setShiftKeyDown(false);
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-4, 0, -4), main.offset(4, 6, 4))) if (place.scene.level.getBlockState(pos).is(Blocks.COBBLESTONE)) place.scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        bot.set(0, ItemStack.EMPTY);
        // A name the stall does not have, and a wall in between: the ray of the game ends there
        place.scene.level.setBlock(BlockPos.containing(hit.getLocation()).north(), Blocks.STONE.defaultBlockState(), 2);
        Vec3 eye = hit.getLocation().add(0, 0, -2.5);
        BlockHitResult wall = place.scene.level.clip(new ClipContext(eye, hit.getLocation().add(0, 0, 0.2), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
        check(place.scene.level.getBlockState(wall.getBlockPos()).is(Blocks.STONE), "the wall is not in the way");
    }

    /** No block changes, no light, no window, no goods, and no event a sensor could hear. */
    private static void nothingElse(Place place) {
        ServerLevel level = place.scene.level;
        BlockPos main = place.market.main;
        BlockPos sensor = main.offset(3, 0, -2);
        level.setBlock(sensor, Blocks.SCULK_SENSOR.defaultBlockState(), 3);
        BlockState[] before = new BlockState[StallSpace.PARTS];
        for (int part = 0; part < before.length; part++) before[part] = level.getBlockState(main.offset(StallSpace.offset(Direction.NORTH, part)));
        StallEntity.Look look = place.stall().look();
        int version = place.stall().version();
        for (int i = 0; i < 3; i++) {
            check(place.click(place.customer, "lever") && place.click(place.customer, "crank"), "clicks");
            place.later(100);
        }
        for (int part = 0; part < before.length; part++) check(before[part] == level.getBlockState(main.offset(StallSpace.offset(Direction.NORTH, part))), "part " + part + " is another block");
        check(look == place.stall().look() && version == place.stall().version(), "the stall itself has changed");
        var hears = ((net.minecraft.world.level.block.entity.SculkSensorBlockEntity) level.getBlockEntity(sensor)).getVibrationData();
        check(hears.getCurrentVibration() == null && hears.getSelectionStrategy().chosenCandidate(Long.MAX_VALUE).isEmpty(), "a sensor hears it");
        level.setBlock(sensor, Blocks.AIR.defaultBlockState(), 2);
    }

    // ---------------------------------------------------------------- what stays

    private static void saved(Place place) {
        StallEntity stall = place.stall();
        var registries = place.scene.level.registryAccess();
        CompoundTag usual = CopyTests.saved(stall), sent = stall.getUpdateTag(registries);
        check(!usual.contains("off") && !sent.contains("off"), "what is on is written down: " + sent);
        check(place.click(place.customer, "lever") && place.click(place.customer, "crank"), "clicks");
        CompoundTag now = CopyTests.saved(stall);
        same(now.getList("off", 8).toString(), "[\"lever\"]", "only the switch that is off");
        same(stall.getUpdateTag(registries).getList("off", 8).toString(), "[\"lever\"]", "whoever comes later gets it as well");
        now.remove("off");
        same(now, usual, "nothing else is saved");
        check(!CopyTests.loaded(stall, CopyTests.saved(stall)).controls().isOn("lever"), "after a restart it is still off");
        check(CopyTests.loaded(stall, usual).controls().isOn("lever"), "an old stall is on");
        // Nobody else gets it: a copy is a new stall
        check(!stall.saveWithFullMetadata(registries).contains("off") && !stall.saveForClone(false, registries).contains("off") && stall.saveForClone(true, registries).contains("off"), "copies");
        place.later(100);
        check(place.click(place.customer, "lever"), "on again");
        same(CopyTests.saved(stall), usual, "as if nothing had been");
    }

    private static void changes(Place place) {
        Bot bot = place.customer;
        place.click(bot, "lever");
        place.look(2);
        check(!place.stall().controls().isOn("lever"), "the same lever on the next level stays off");
        check(place.click(bot, "lever"), "nothing is locked any more");
        place.later(100);
        place.click(bot, "lever");
        place.look(3);
        check(place.stall().controls().isOn("lever"), "here it is no switch");
        place.look(2);
        check(place.stall().controls().isOn("lever"), "and it does not come back");
        place.click(bot, "lever");
        // Light, owner and who sells there do not matter
        place.stall().setData(place.stall().look().data().withLight(StallData.Light.OFF));
        check(!place.stall().controls().isOn("lever"), "after the light was changed");
        check(Stalls.turn(place.stall(), Direction.EAST) == null, "turned");
        check(!place.stall().controls().isOn("lever"), "after it was turned");
        same(place.stall().controlAt(hit(place.stall(), "lever").getLocation()), "lever", "where the lever is now");
        // Its mod is gone: a market stall without a lever. When it comes back everything is as it was
        List<com.drehverschluss.tradescope.look.Look> all = Looks.all();
        try {
            Looks.receive(all.stream().filter(look -> !look.id().equals(LEVERS)).toList());
            check(place.stall().tier().controls().isEmpty(), "a market stall has no lever");
            CompoundTag tag = CopyTests.saved(place.stall());
            check(!CopyTests.loaded(place.stall(), tag).controls().isOn("lever"), "saved without its mod");
        } finally {
            Looks.apply(place.scene.level.getServer());
        }
        check(place.stall().tier().controls().containsKey("lever") && !place.stall().controls().isOn("lever"), "it is back, and still off");
        // Another look: a new beginning
        place.stall().setData(place.stall().look().data().withLook(Optional.empty()));
        check(place.stall().controlAt(hit(place).getLocation()) == null, "nothing to click at a market stall");
        place.look(2);
        check(place.stall().controls().isOn("lever"), "chosen again");
    }

    private static BlockHitResult hit(Place place) {
        return new BlockHitResult(Vec3.atLowerCornerOf(place.stall().getBlockPos()).add(1.4, 1.1, 0.1), Direction.NORTH, place.stall().getBlockPos(), false);
    }

    // ---------------------------------------------------------------- who may, as the owner wants it

    private static void onlyOwner(Place place) {
        Bot owner = place.market.owner, stranger = place.customer, operator = place.scene.bot();
        stand(operator, place.market.main);
        CompoundTag before = CopyTests.saved(place.stall());
        check(!("" + before).contains("everybody"), "the usual setting is written down: " + before);
        ItemStack usual = Stalls.toItem(place.stall().look().data());
        owner.openStall(place.stall());
        check(owner.stall(Action.USE_OWNER, 0, -1, 0) == null, "the owner sets it");
        same(place.stall().look().data().use(), StallData.Use.OWNER, "the setting");
        owner.close();
        check(!place.click(stranger, "lever") && place.stall().controls().isOn("lever"), "a stranger");
        check(place.click(owner, "lever"), "the owner");
        place.later(100);
        StallTests.op(operator);
        try {
            check(!place.click(operator, "lever"), "an operator in survival mode is a stranger");
            operator.player().setGameMode(GameType.CREATIVE);
            check(place.click(operator, "lever"), "an operator in creative mode");
        } finally {
            StallTests.deop(operator);
        }
        place.later(100);
        check(!place.click(operator, "lever"), "creative mode alone");
        // Buying does not care
        stranger.use(place.market.main);
        check(stranger.player().containerMenu instanceof StallMenu, "a stranger cannot trade any more");
        // Nobody else sets it, also not with a packet somebody has made up
        stranger.stall(Action.USE_EVERYBODY, 0, -1, 0);
        same(place.stall().look().data().use(), StallData.Use.OWNER, "a stranger has changed it");
        stranger.close();
        // It stays with everything: saved, sent, turned, as an item
        same(CopyTests.loaded(place.stall(), CopyTests.saved(place.stall())).look().data().use(), StallData.Use.OWNER, "saved");
        check(("" + place.stall().getUpdateTag(place.scene.level.registryAccess())).contains("use:\"owner\""), "the clients have to know it, for the outline");
        check(Stalls.turn(place.stall(), Direction.EAST) == null && place.stall().look().data().use() == StallData.Use.OWNER, "turned");
        check(Stalls.turn(place.stall(), Direction.NORTH) == null, "turned back");
        same(Stalls.toItem(place.stall().look().data()).get(StallData.COMPONENT).use(), StallData.Use.OWNER, "the item");
        owner.openStall(place.stall());
        check(owner.stall(Action.USE_EVERYBODY, 0, -1, 0) == null, "back");
        owner.close();
        check(ItemStack.isSameItemSameComponents(usual, Stalls.toItem(place.stall().look().data())), "the item is the same as always again");
        place.later(100);
        check(place.click(stranger, "lever"), "a stranger again");
        // Nobody owns it: then nobody could ever change it, so everybody may
        place.stall().setData(place.stall().look().data().withUse(StallData.Use.OWNER));
        StallData data = place.stall().look().data();
        Mods.set(place.stall(), StallEntity.class, "look", new StallEntity.Look(new StallData(data.form(), data.tier(), Optional.empty(), data.light(), StallData.Keeper.NOBODY, data.text(), data.look(), data.use()), false));
        place.later(100);
        check(place.click(stranger, "lever"), "at a stall without an owner");
    }

    /** The look says which part it is. Only a trade that was really done, and never twice at the same time. */
    private static void sale(Place place) {
        Market market = place.market;
        market.owner.openStall(place.stall());
        market.sell(new ItemStack(Items.IRON_INGOT, 40), 1, new ItemStack(Items.EMERALD));
        market.owner.close();
        market.owner.player().teleportTo(place.scene.level, market.main.getX() + 0.5, market.main.getY(), market.main.getZ() - 1.5, 0, 0);
        Bot bot = place.customer;
        place.stall().setData(place.stall().look().data().withUse(StallData.Use.OWNER)); // does not matter here
        same(bought(place, bot, 1, 5), 0, "on a level without this part");
        place.look(2);
        same(bought(place, bot, 1, 5), 1, "the first trade");
        for (int i = 0; i < 20; i++) same(bought(place, bot, 1, 5), 0, "trade " + i + " while it still rings");
        place.later(24);
        same(bought(place, bot, 1, 5), 1, "after 24 ticks");
        place.later(100);
        same(bought(place, bot, 1, 0), 0, "a trade that was refused");
        // A switch would stay as it is then
        Object sales = Mods.get(Looks.class, "sales");
        try {
            Mods.set(null, Looks.class, "sales", Map.of(LEVERS, "lever"));
            same(bought(place, bot, 1, 5), 0, "a switch");
            check(place.stall().controls().isOn("lever"), "a trade has switched it off");
            Mods.set(null, Looks.class, "sales", Map.of(LEVERS, "nobody_has_this"));
            same(bought(place, bot, 1, 5), 0, "a part that is not there");
            Mods.set(null, Looks.class, "sales", null); // whatever goes wrong: the trade is done
            same(bought(place, bot, 1, 5), 0, "something is broken");
        } finally {
            Mods.set(null, Looks.class, "sales", sales);
        }
        same(bought(place, bot, 1, 5), 1, "and again");
        // Its look is not shown: a market stall has no bell
        place.stall().setData(place.stall().look().data().withLook(Optional.empty()));
        place.later(100);
        same(bought(place, bot, 1, 5), 0, "at a market stall");
    }

    /** Buys with emeralds in slot 9 and counts what is heard of the bell. @param emeralds in the inventory */
    private static int bought(Place place, Bot bot, int bundles, int emeralds) {
        bot.close();
        bot.set(9, emeralds == 0 ? ItemStack.EMPTY : new ItemStack(Items.EMERALD, emeralds));
        bot.openStall(place.stall());
        hears(bot);
        bot.client.moved.clear();
        TradeReason reason = place.market.trade(bot, Market.line(place.market.row(0), bundles)); // emeralds are money, so no slot is named
        check(reason.ok() == emeralds > 0, "the trade with " + emeralds + " emeralds, of " + bot.item(9) + " for " + place.market.row(0).price() + ": " + reason);
        bot.read();
        for (ControlMoved moved : bot.client.moved) check(moved.control().equals("bell") && moved.on(), "something else moves: " + moved);
        return bot.client.moved.size();
    }

    /** From everywhere around: no corner of the stall is in front of the lower edge of the sign, it is never nearer than needed, and without a stall in the way it stays. */
    private static void sign() {
        var random = new java.util.SplittableRandom(7);
        int moved = 0;
        for (int i = 0; i < 5000; i++) {
            double[] points = new double[30 * 3];
            double turn = random.nextDouble(Math.PI * 2), far = random.nextDouble(2.2, 30), top = random.nextDouble(-1, 4), toX = Math.sin(turn), toZ = Math.cos(turn), x = toX * far, z = toZ * far;
            for (int k = 0; k < points.length; k += 3) {
                points[k] = x + random.nextDouble(-1.5, 1.5);
                points[k + 1] = top - random.nextDouble(3);
                points[k + 2] = z + random.nextDouble(-1, 1);
            }
            double bottom = top + 0.1, way = com.drehverschluss.tradescope.look.SignPlace.way(points, x, bottom, z, toX, toZ), deep = far * way;
            check(way > 0 && way <= 1, "it goes away from the eye: " + way);
            if (way < 1) moved++;
            boolean touches = false;
            for (int k = 0; k < points.length; k += 3) {
                double near = points[k] * toX + points[k + 2] * toZ;
                if (near <= 0 || near >= deep || points[k + 1] <= 0) continue;
                check(deep <= 1.001 || bottom * near / deep >= points[k + 1] - 1e-9, "something of the stall is in front of it");
            }
            for (int k = 0; k < points.length; k += 3) touches |= points[k + 1] > 0 && Math.abs((points[k] * toX + points[k + 2] * toZ) * bottom / points[k + 1] - deep) < 1e-6;
            check(way == 1 || touches || deep <= 1.001, "it comes nearer than needed");
        }
        check(moved > 500, "it was never moved, this proves nothing");
        same(com.drehverschluss.tradescope.look.SignPlace.way(new double[] {0, 3, 9}, 0, 3.1, 10, 0, 1) < 1, true, "something high in front");
        same(com.drehverschluss.tradescope.look.SignPlace.way(new double[] {0, 3, 11}, 0, 3.1, 10, 0, 1), 1.0, "something high behind it");
        same(com.drehverschluss.tradescope.look.SignPlace.way(new double[] {0, -1, 9}, 0, -0.5, 10, 0, 1), 1.0, "from above");
    }

    private static void takenDown(Place place) {
        StallEntity stall = place.stall();
        ItemStack before = Mods.call(Stalls.class, "toItem", stall) instanceof ItemStack item ? item : ItemStack.EMPTY;
        place.click(place.customer, "lever");
        same(ItemStack.isSameItemSameComponents(before, (ItemStack) Mods.call(Stalls.class, "toItem", stall)), true, "the item is the same as always");
        BlockPos main = stall.getBlockPos();
        check(Stalls.takeDown(place.market.owner.player(), stall) == null, "taken down");
        ItemStack item = place.market.owner.player().getInventory().items.stream().filter(stack -> stack.is(Stalls.item)).findFirst().orElseThrow();
        StallEntity again = Stalls.place(place.scene.level, main, Direction.NORTH, item.get(StallData.COMPONENT));
        check(again.controls().isOn("lever"), "placed again it is on");
        place.market.owner.player().getInventory().clearContent();
    }
}
