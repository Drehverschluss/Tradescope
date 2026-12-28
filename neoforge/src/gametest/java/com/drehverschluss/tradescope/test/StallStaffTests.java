package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.fail;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.KeepsProfession;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.StallStaff;
import com.drehverschluss.tradescope.stall.StallWorker;
import com.drehverschluss.tradescope.stall.StallWorkerMenu;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.SlotUse;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.behavior.ResetProfession;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/** V: villagers behind the counter. There is always exactly one of them, and nothing about it changes that it has not learned there itself. */
final class StallStaffTests {
    /** What may be different afterwards: where it is, how it moves, and what it knows about its bed and workstation. */
    private static final List<String> PLACE = List.of("Pos", "Motion", "Rotation", "FallDistance", "OnGround");
    private static final List<String> GIVEN_UP = List.of("minecraft:home", "minecraft:job_site", "minecraft:potential_job_site");

    private StallStaffTests() {}

    static void register() {
        add("v1_same_villager_before_and_after", StallStaffTests::sameVillager);
        add("v1_every_profession", StallStaffTests::everyProfession);
        add("v2_trading_like_with_every_villager", StallStaffTests::trading);
        add("v2_next_level", StallStaffTests::nextLevel);
        add("v2_refills_like_at_a_workstation", StallStaffTests::refills);
        add("v2_gossip_fades", StallStaffTests::gossipFades);
        add("v3_keeps_its_profession", StallStaffTests::keepsProfession);
        add("v4_who_can_come_in", StallStaffTests::refusals);
        add("v4_walls_and_glass", StallStaffTests::walls);
        add("v4_forged_requests", StallStaffTests::forged);
        add("v5_twice_in_the_same_tick", StallStaffTests::sameTick);
        add("v5_once_a_second", StallStaffTests::pause);
        add("v6_somebody_is_trading", StallStaffTests::busy);
        for (String command : new String[] {"setblock %s stone", "setblock %s air destroy", "fill %s %s stone", "fill -8 0 -8 8 6 8 stone"}) add("v7_stall_is_gone_" + command.replaceAll("[^a-z]+", "_"), stand -> gone(stand, command));
        add("v7_clone_and_move", StallStaffTests::cloned);
        add("v7_only_empty_stalls_are_taken_down", StallStaffTests::takenDown);
        add("v8_number_is_taken", StallStaffTests::numberTaken);
        add("v8_twice_after_a_crash", StallStaffTests::twice);
        add("v8_world_refuses_it", StallStaffTests::worldRefuses);
        add("v8_cannot_be_saved", StallStaffTests::notSaved);
        TestList.add("v8_saved_at_once_with_a_slow_mod", StallStaffTests::savedByASlowMod);
        add("v9_place_beside_the_stall", StallStaffTests::places);
        add("v10_copies_have_no_villager", StallStaffTests::copies);
        add("v11_boat_bed_and_workstation", StallStaffTests::leavesBehind);
        add("v12_level_of_the_owner_waits", StallStaffTests::ownLevel);
        add("v12_does_not_count_as_selling", StallStaffTests::unlimited);
        add("v13_hired_by_an_operator", StallStaffTests::hired);
        add("v13_another_merchant", StallStaffTests::another);
        add("v13_form_and_level", StallStaffTests::rebuilt);
        TestList.addWith("easy_villagers", "v14_out_of_an_item", scene -> with(scene, StallStaffTests::outOfItem));
        TestList.addWith("easy_villagers", "v14_saved_at_once", scene -> with(scene, StallStaffTests::itemSaved));
        TestList.addWith("easy_villagers", "v14_copied_item", scene -> with(scene, StallStaffTests::copiedItem));
        TestList.addWith("easy_villagers", "v14_refused_items", scene -> with(scene, StallStaffTests::refusedItems));
    }

    // ---------------------------------------------------------------- helpers

    /** An empty stall of its owner, who has its window open. */
    static final class Stand {
        final Scene scene;
        final ServerLevel level;
        final BlockPos main;
        final Bot owner;

        Stand(Scene scene) {
            this.scene = scene;
            level = scene.level;
            main = StallTests.floor(level, scene.origin);
            owner = scene.bot();
            Stalls.place(level, main, Direction.NORTH, StallData.NEW.withLight(StallData.Light.ON).withOwner(owner.player().getGameProfile()));
        }

        @Nullable
        StallEntity stall() {
            for (BlockPos pos : BlockPos.betweenClosed(main.offset(-7, -1, -7), main.offset(7, 7, 7))) if (level.getBlockEntity(pos) instanceof StallEntity stall) return stall;
            return null;
        }

        Villager worker() {
            return stall().worker() == null ? null : stall().worker().villager();
        }

        List<Villager> outside() {
            return level.getEntitiesOfClass(Villager.class, new AABB(main).inflate(24), Entity::isAlive);
        }

        /** Beside the stall, where everybody sees it. */
        Villager villager(VillagerProfession profession, int merchantLevel) {
            Villager villager = EntityType.VILLAGER.create(level);
            villager.setVillagerData(new VillagerData(VillagerType.SAVANNA, profession, merchantLevel));
            villager.setVillagerXp(VillagerData.getMinXpPerLevel(merchantLevel));
            if (profession != VillagerProfession.NONE && profession != VillagerProfession.NITWIT) roll(villager);
            put(villager, 3, 0);
            return villager;
        }

        void put(Entity entity, double x, double z) {
            if (entity instanceof Villager villager) villager.setNoAi(false);
            entity.moveTo(main.getX() + x + 0.5, main.getY(), main.getZ() + z + 0.5, 90, 0);
            if (entity.level().getEntity(entity.getId()) != entity) level.addFreshEntity(entity);
        }

        void open(Bot bot) {
            bot.openStall(stall());
        }

        /** The page of the stall, also through the trade window. */
        void openPage(Bot bot) {
            open(bot);
            if (bot.player().containerMenu instanceof StallWorkerMenu) bot.stall(Action.KEEP, 0, -1, 0);
            check(bot.player().containerMenu instanceof OwnStallMenu, "the page of the stall does not open: " + bot.player().containerMenu.getClass());
        }

        Component takeIn(Bot bot, Entity villager) {
            return rested(bot).stall(Action.TAKE_IN, villager.getId(), -1, 0);
        }

        /** Nobody can come and go more than once a second. Everything here happens in one tick, so that second passes by hand. */
        Bot rested(Bot bot) {
            if (stall() != null) Mods.set(stall(), StallEntity.class, "movedAt", Long.MIN_VALUE / 2);
            return bot;
        }

        void takesIn(Villager villager) {
            openPage(owner);
            done(takeIn(owner, villager), "taking in");
            check(worker() != null && villager.isRemoved() && outside().stream().noneMatch(one -> one.getUUID().equals(villager.getUUID())), "it is still outside");
        }

        Villager dismisses() {
            openPage(owner);
            Villager inside = worker();
            done(rested(owner).stall(Action.DISMISS, 0, -1, 0), "dismissing");
            check(stall().worker() == null, "it is still behind the counter");
            List<Villager> out = outside().stream().filter(one -> one.getUUID().equals(inside.getUUID())).toList();
            same(out.size(), 1, "villagers outside");
            return out.getFirst();
        }

        /** What the server does for the stall every tick. */
        void tick(int ticks) {
            for (int i = 0; i < ticks; i++) Mods.call(stall().worker(), "tick", level);
        }

        /** Exactly one, wherever it is. */
        void one(String what) {
            same((stall() != null && stall().worker() != null ? 1 : 0) + outside().size(), 1, what + ": villagers");
        }

        void end() {
            for (Bot bot : scene.bots) if (bot.online()) bot.close();
            level.getEntitiesOfClass(Entity.class, new AABB(main).inflate(24), entity -> !(entity instanceof net.minecraft.world.entity.player.Player)).forEach(Entity::discard);
            for (int i = 0; i < 3 && stall() != null; i++) StallTests.sweep(level, main);
            StallTests.sweep(level, main);
            level.getEntitiesOfClass(Villager.class, new AABB(main).inflate(24)).forEach(Entity::discard);
            StallStaff.tick();
        }
    }

    private static void add(String name, Consumer<Stand> test) {
        TestList.add(name, scene -> with(scene, test));
    }

    static void with(Scene scene, Consumer<Stand> test) {
        Stand stand = new Stand(scene);
        AwayTests.around(stand.level, stand.main); // nobody finds a villager behind the border of a chunk that is still on its way
        stand.outside().forEach(Entity::discard); // left over from the test beside this one
        try {
            test.accept(stand);
        } finally {
            stand.end();
        }
    }

    /** Offers of all its levels, like it has learned them. */
    private static void roll(Villager villager) {
        VillagerData reached = villager.getVillagerData();
        villager.setOffers(new net.minecraft.world.item.trading.MerchantOffers());
        for (int level = 1; level <= reached.getLevel(); level++) {
            villager.setVillagerData(reached.setLevel(level));
            ((com.drehverschluss.tradescope.mixin.AbstractVillagerAccessor) villager).tradescope$updateTrades();
        }
        villager.setVillagerData(reached);
    }

    /** Nothing about it is the default, so whatever gets lost would show. */
    static Villager rich(Stand stand, UUID friend) {
        Villager villager = stand.villager(VillagerProfession.MASON, 3);
        villager.setVillagerXp(101);
        villager.setCustomName(Component.literal("Käthe").withStyle(net.minecraft.ChatFormatting.GOLD));
        villager.setCustomNameVisible(true);
        villager.getGossips().add(friend, GossipType.MAJOR_POSITIVE, 20);
        villager.getGossips().add(friend, GossipType.TRADING, 7);
        villager.getGossips().add(UUID.randomUUID(), GossipType.MINOR_NEGATIVE, 30);
        villager.getInventory().addItem(new ItemStack(Items.BREAD, 5));
        villager.getInventory().addItem(new ItemStack(Items.WHEAT_SEEDS, 11));
        villager.setHealth(13);
        villager.addTag("somemod.tag");
        villager.getPersistentData().putString("somemod", "data of another mod");
        villager.addEffect(new MobEffectInstance(MobEffects.GLOWING, 5000, 1));
        villager.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.CLOCK));
        villager.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(26);
        villager.getBrain().setMemory(MemoryModuleType.MEETING_POINT, GlobalPos.of(stand.level.dimension(), stand.main.offset(7, 0, 7)));
        villager.getBrain().setMemory(MemoryModuleType.LAST_WORKED_AT_POI, 1234L);
        villager.setAge(777);
        ((com.drehverschluss.tradescope.mixin.VillagerAccessor) villager).tradescope$decayGossip(); // it was in the world for a while, its clock runs
        int use = 1;
        for (MerchantOffer offer : villager.getOffers()) {
            for (int i = 0; i < use; i++) offer.increaseUses();
            if (use++ % 2 == 0) offer.updateDemand();
        }
        return villager;
    }

    static CompoundTag data(Entity villager) {
        CompoundTag tag = villager.saveWithoutId(new CompoundTag());
        PLACE.forEach(tag::remove);
        CompoundTag memories = tag.getCompound("Brain").getCompound("memories");
        GIVEN_UP.forEach(memories::remove);
        // They come out of a map, so their order is none.
        net.minecraft.nbt.ListTag gossips = new net.minecraft.nbt.ListTag();
        tag.getList("Gossips", 10).stream().sorted(java.util.Comparator.comparing(Object::toString)).forEach(gossips::add);
        tag.put("Gossips", gossips);
        net.minecraft.nbt.ListTag attributes = new net.minecraft.nbt.ListTag(); // with many mods there are enough of them to change places
        tag.getList("attributes", 10).stream().sorted(java.util.Comparator.comparing(Object::toString)).forEach(attributes::add);
        tag.put("attributes", attributes);
        return tag;
    }

    /** Names what is different. */
    static void sameData(CompoundTag now, CompoundTag before, String what) {
        List<String> wrong = new ArrayList<>();
        for (String key : now.getAllKeys()) if (!now.get(key).equals(before.get(key))) wrong.add(key + ": " + before.get(key) + " -> " + now.get(key));
        for (String key : before.getAllKeys()) if (!now.contains(key)) wrong.add(key + " is gone: " + before.get(key));
        if (!wrong.isEmpty()) fail(what + ": " + wrong);
    }

    /** The world stops and starts again: the stall is written into its chunk and read from there. */
    static void restart(Stand stand) {
        StallEntity stall = stand.stall();
        CompoundTag tag = CopyTests.saved(stall);
        var chunk = stand.level.getChunkAt(stall.getBlockPos());
        StallEntity again = CopyTests.loaded(stall, tag);
        chunk.removeBlockEntity(stall.getBlockPos());
        chunk.setBlockEntity(again);
        check(stand.stall() == again, "the loaded stall is not there");
        same(CopyTests.saved(again), tag, "saved again without having done anything");
    }

    // ---------------------------------------------------------------- V1

    private static void sameVillager(Stand stand) {
        Villager villager = rich(stand, UUID.randomUUID());
        CompoundTag before = data(villager);
        check(before.size() > 30 && before.contains("Offers") && before.getList("Gossips", 10).size() > 2, "too little to compare: " + before.getAllKeys());
        stand.takesIn(villager);
        StallData data = stand.stall().look().data();
        same(data.form(), ResourceLocation.parse("tradescope:mason"), "form");
        same(data.tier(), 3, "level it shows");
        sameData(data(stand.worker()), before, "behind the counter");
        sameData(data(stand.dismisses()), before, "after going out at once");

        Villager again = stand.outside().getFirst();
        stand.takesIn(again);
        for (int i = 0; i < 3; i++) {
            stand.openPage(stand.owner);
            done(stand.owner.stall(Action.TURN, 0, -1, 0), "turning");
            sameData(data(stand.worker()), before, "turned");
            restart(stand);
            sameData(data(stand.worker()), before, "after a restart");
        }
        long time = stand.level.getDayTime();
        stand.level.setDayTime(18_000); // by day it could restock in these ticks, once in a while
        stand.tick(100);
        stand.level.setDayTime(time);
        sameData(data(stand.dismisses()), before, "after turning, restarts and some time");
        same(stand.stall().look().data(), StallData.NEW.withLight(StallData.Light.ON).withOwner(stand.owner.player().getGameProfile()), "the stall is as it was before");
        TestMod.LOG.info("[INFO] v1: {} entries of the villager are the same: {}", before.size(), before.getAllKeys());
    }

    private static void everyProfession(Stand stand) {
        int own = 0;
        for (VillagerProfession profession : BuiltInRegistries.VILLAGER_PROFESSION) {
            if (profession == VillagerProfession.NONE || profession == VillagerProfession.NITWIT) continue;
            ResourceLocation id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
            int merchantLevel = 1 + own % 5;
            Villager villager = stand.villager(profession, merchantLevel);
            if (villager.getOffers().isEmpty()) { // a mod without offers, or one that needs a player for them
                villager.discard();
                continue;
            }
            CompoundTag before = data(villager);
            stand.takesIn(villager);
            StallData data = stand.stall().look().data();
            boolean vanilla = id.getNamespace().equals("minecraft");
            same(data.form().toString(), ProfessionTests.LIGHTS.containsKey(id) ? id.toString() : !vanilla ? "tradescope:market" : id.getPath().equals("fisherman") ? "tradescope:fisher" : "tradescope:" + id.getPath(), "form of " + id);
            check(StallForm.get(stand.level.registryAccess(), data.form()) != null, "no form for " + id);
            same(data.tier(), merchantLevel, "level of " + id);
            stand.open(stand.owner);
            check(stand.owner.player().containerMenu instanceof StallWorkerMenu, id + " does not trade");
            stand.owner.close();
            Villager out = stand.dismisses();
            CompoundTag after = data(out);
            after.remove("tradescope_keeps_profession");
            sameData(after, before, id.toString());
            out.discard();
            if (vanilla) own++;
        }
        same(own, 13, "professions of the game");
    }

    // ---------------------------------------------------------------- V2

    private static Villager trader(Stand stand, int merchantLevel) {
        Villager villager = stand.villager(VillagerProfession.FARMER, merchantLevel);
        villager.setOffers(Deals.all());
        villager.setVillagerXp(VillagerData.getMinXpPerLevel(merchantLevel));
        stand.takesIn(villager);
        return villager;
    }

    /** Buys the first thing that costs only emeralds. */
    private static TradeReason buy(Bot bot, int bundles) {
        for (int i = 0; i < bot.offers().size(); i++) {
            MerchantOffer offer = bot.offers().get(i);
            if (!offer.getCostA().is(Items.EMERALD) || !offer.getCostB().isEmpty() || offer.getResult().is(Items.EMERALD) || offer.isOutOfStock()) continue;
            bot.set(9, new ItemStack(Items.EMERALD, 64)).set(10, new ItemStack(Items.EMERALD, 64));
            return bot.trade(TradeLine.of(i, offer, bundles * offer.getResult().getCount(), List.<SlotUse>of()));
        }
        throw new IllegalStateException("nothing to buy");
    }

    private static void trading(Stand stand) {
        trader(stand, 2);
        Bot customer = stand.scene.bot();
        stand.open(customer);
        check(customer.player().containerMenu instanceof StallWorkerMenu menu && menu.getType() == net.minecraft.world.inventory.MenuType.MERCHANT, "not the usual trade window");
        same(customer.client.state.stall(), com.drehverschluss.tradescope.network.StallAccess.NONE, "a customer sees the gear");
        int experience = stand.worker().getVillagerXp();
        Ledger before = stand.scene.count(false);
        same(buy(customer, 2), TradeReason.OK, "buying");
        check(stand.worker().getVillagerXp() > experience, "no experience");
        check(stand.worker().getOffers().stream().anyMatch(offer -> offer.getUses() == 2), "no stock was used");
        customer.close();
        check(stand.worker().getTradingPlayer() == null, "the window is closed, but it still trades");
        stand.tick(1);
        same(stand.worker().getGossips().getReputation(customer.player().getUUID(), type -> type == GossipType.TRADING), 2, "it remembers the customer");
        // The owner trades there like everybody else and has the way to the stall.
        stand.open(stand.owner);
        same(stand.owner.client.state.stall(), com.drehverschluss.tradescope.network.StallAccess.ALWAYS, "the owner has no gear");
        same(buy(stand.owner, 1), TradeReason.OK, "the owner buys");
        Bot operator = operator(stand);
        stand.owner.close();
        stand.open(operator);
        same(operator.client.state.stall(), com.drehverschluss.tradescope.network.StallAccess.IN_CREATIVE, "an operator has it in creative mode");
        check(stand.stall().isEmpty(), "goods of the villager lie in the stall");
    }

    private static Bot operator(Stand stand) {
        Bot bot = stand.scene.bot();
        var players = stand.level.getServer().getPlayerList();
        players.getOps().add(new net.minecraft.server.players.ServerOpListEntry(bot.player().getGameProfile(), 4, false));
        check(bot.player().hasPermissions(2), "no operator");
        return bot;
    }

    private static void noOperator(Stand stand, Bot bot) {
        stand.level.getServer().getPlayerList().getOps().remove(bot.player().getGameProfile());
    }

    private static void nextLevel(Stand stand) {
        trader(stand, 1);
        stand.worker().setVillagerXp(9);
        stand.open(stand.owner);
        same(buy(stand.owner, 3), TradeReason.OK, "buying");
        stand.tick(100);
        same(stand.worker().getVillagerData().getLevel(), 1, "it learns while somebody trades");
        int offers = stand.worker().getOffers().size();
        stand.owner.close();
        stand.tick(39);
        same(stand.worker().getVillagerData().getLevel(), 1, "too early");
        stand.tick(1);
        same(stand.worker().getVillagerData().getLevel(), 2, "level");
        check(stand.worker().getOffers().size() > offers, "no new offers");
        same(stand.stall().look().data().tier(), 2, "the stall has not grown");
        same(stand.stall().look().worker().orElseThrow().data().getLevel(), 2, "the badge");
        check(stand.worker().getActiveEffects().isEmpty(), "an effect that would never end: " + stand.worker().getActiveEffects());
        // It has enough experience for the next one and goes out at once: it takes that along.
        stand.worker().setVillagerXp(69);
        stand.open(stand.owner);
        same(buy(stand.owner, 1), TradeReason.OK, "buying once more");
        Villager out = stand.dismisses();
        same(out.getVillagerData().getLevel(), 3, "the level it had just reached");
        check(out.getGossips().getReputation(stand.owner.player().getUUID(), type -> true) > 0, "it has forgotten the last customer");
        same(stand.stall().look().data().tier(), 1, "the level of the owner");
    }

    /** With the clock of the world set by hand. Everything happens in one tick, so nobody else notices. */
    private static void refills(Stand stand) {
        Villager same = stand.villager(VillagerProfession.FARMER, 1);
        same.setOffers(Deals.all());
        stand.takesIn(same);
        ServerLevelData time = (ServerLevelData) stand.level.getServer().getWorldData().overworldData();
        long game = time.getGameTime(), day = time.getDayTime();
        try {
            int refilled = 0;
            List<Long> when = new ArrayList<>();
            for (long now = 0; now < 72_000; now++) {
                time.setGameTime(1_000_000 + now);
                time.setDayTime(24_000 * 50 + now);
                if (now % 50 == 0) stand.worker().getOffers().getFirst().setToOutOfStock();
                stand.tick(1);
                if (!stand.worker().getOffers().getFirst().isOutOfStock()) {
                    refilled++;
                    when.add(now);
                    stand.worker().getOffers().getFirst().setToOutOfStock();
                }
            }
            check(refilled >= 4 && refilled <= 7, "refilled " + refilled + " times in three days: " + when);
            check(when.stream().allMatch(now -> now % 24_000 >= 2000 && now % 24_000 < 9000), "outside of the working hours: " + when);
            TestMod.LOG.info("[INFO] v2: refilled in three days at {}", when);
        } finally {
            time.setGameTime(game);
            time.setDayTime(day);
        }
    }

    private static void gossipFades(Stand stand) {
        trader(stand, 2);
        UUID friend = UUID.randomUUID();
        stand.worker().getGossips().add(friend, GossipType.TRADING, 20);
        ServerLevelData time = (ServerLevelData) stand.level.getServer().getWorldData().overworldData();
        long game = time.getGameTime();
        try {
            time.setGameTime(1_000_000);
            stand.tick(1);
            int before = stand.worker().getGossips().getReputation(friend, type -> true);
            time.setGameTime(1_000_000 + 48_000);
            stand.tick(1);
            check(stand.worker().getGossips().getReputation(friend, type -> true) < before, "discounts at a stall stay forever");
        } finally {
            time.setGameTime(game);
        }
    }

    // ---------------------------------------------------------------- V3

    private static boolean losesProfession(Stand stand, Villager villager) {
        ResetProfession.create().tryStart(stand.level, villager, stand.level.getGameTime());
        return villager.getVillagerData().getProfession() == VillagerProfession.NONE;
    }

    private static void keepsProfession(Stand stand) {
        Villager usual = stand.villager(VillagerProfession.CLERIC, 1);
        CompoundTag clean = usual.saveWithoutId(new CompoundTag());
        check(clean.getAllKeys().stream().noneMatch(key -> key.contains("tradescope")), "a usual villager has a mark");
        check(losesProfession(stand, usual), "the game has changed: a villager without a workstation keeps its profession");
        usual.discard();

        stand.takesIn(stand.villager(VillagerProfession.CLERIC, 1));
        Villager out = stand.dismisses();
        check(!losesProfession(stand, out), "it loses its profession after the stall");
        // Easy Villagers and the files of the world
        CompoundTag item = new CompoundTag();
        out.addAdditionalSaveData(item);
        Villager carried = EntityType.VILLAGER.create(stand.level);
        carried.readAdditionalSaveData(item);
        check(!losesProfession(stand, carried), "it loses its profession after it was carried in an item");
        // With a workstation it is like every other one again.
        out.getBrain().setMemory(MemoryModuleType.JOB_SITE, GlobalPos.of(stand.level.dimension(), stand.main));
        check(!losesProfession(stand, out) && !((KeepsProfession) out).tradescope$keepsProfession(), "the mark stays although it has a workstation");
        out.getBrain().eraseMemory(MemoryModuleType.JOB_SITE);
        check(losesProfession(stand, out), "the mark works forever");
        out.discard();

        stand.takesIn(stand.villager(VillagerProfession.CLERIC, 2));
        check(!((KeepsProfession) stand.dismisses()).tradescope$keepsProfession(), "a mark nobody needs");
    }

    // ---------------------------------------------------------------- V4

    private static void refusedVillager(Object answer, String why, String what) {
        refused(answer, "villager.hint." + why, what);
    }

    private static String shown(Stand stand, Entity villager) {
        stand.openPage(stand.owner);
        return stand.owner.client.stall.nearby().stream().filter(one -> one.entity() == villager.getId()).findFirst().map(one -> one.refusal().orElse("open")).orElse("not there");
    }

    private static void refusals(Stand stand) {
        Villager child = stand.villager(VillagerProfession.FARMER, 1), nitwit = stand.villager(VillagerProfession.NITWIT, 1), none = stand.villager(VillagerProfession.NONE, 1), good = stand.villager(VillagerProfession.FARMER, 2);
        child.setBaby(true);
        same(shown(stand, child), "child", "a child");
        same(stand.owner.client.stall.nearby().stream().filter(one -> one.entity() == child.getId()).findFirst().orElseThrow().shown().data().getProfession(), VillagerProfession.NONE, "a child in the clothes of a profession");
        same(shown(stand, nitwit), "nitwit", "a nitwit");
        same(shown(stand, none), "no_profession", "without a profession");
        same(shown(stand, good), "open", "a merchant");
        refusedVillager(stand.takeIn(stand.owner, child), "child", "a child");
        refusedVillager(stand.takeIn(stand.owner, nitwit), "nitwit", "a nitwit");
        refusedVillager(stand.takeIn(stand.owner, none), "no_profession", "without a profession");
        Bot customer = stand.scene.bot();
        customer.player().teleportTo(stand.level, good.getX(), good.getY(), good.getZ() - 2, 0, 0);
        check(customer.open(good), "the customer cannot trade");
        same(shown(stand, good), "trading", "somebody trades with it");
        refusedVillager(stand.takeIn(stand.owner, good), "trading", "somebody trades with it");
        customer.close();
        for (String type : new String[] {"minecraft:wandering_trader", "minecraft:zombie_villager", "minecraft:pig"}) {
            Entity other = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(type)).create(stand.level);
            stand.put(other, -3, 0);
            same(shown(stand, other), "not there", type);
            refused(stand.takeIn(stand.owner, other), "answer.villager_gone", type);
        }
        stand.put(good, 4.7, 0);
        same(shown(stand, good), "open", "three blocks away");
        stand.put(good, 5.6, 0);
        same(shown(stand, good), "not there", "too far away");
        refused(stand.takeIn(stand.owner, good), "answer.villager_gone", "too far away");
        // Land of somebody else, only there
        stand.put(good, 3, 0);
        Consumer<BlockEvent.EntityPlaceEvent> land = event -> { if (event.getPos().equals(good.blockPosition())) event.setCanceled(true); };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, BlockEvent.EntityPlaceEvent.class, land);
        try {
            stand.owner.close();
            same(shown(stand, good), "land", "on foreign land");
            refusedVillager(stand.takeIn(stand.owner, good), "land", "on foreign land");
        } finally {
            NeoForge.EVENT_BUS.unregister(land);
        }
        // A stall for a merchant of its own
        done(stand.takeIn(stand.owner, good), "the merchant");
        Villager out = stand.dismisses();
        stand.stall().setData(stand.stall().look().data().withForm(ResourceLocation.parse("tradescope:gambler")));
        same(shown(stand, out), "not there", "at the stall of the gambler");
        refused(stand.takeIn(stand.owner, out), "answer.own_figure", "at the stall of the gambler");
    }

    private static void walls(Stand stand) {
        Villager villager = stand.villager(VillagerProfession.FARMER, 2);
        stand.put(villager, 4, 1);
        same(shown(stand, villager), "open", "in free sight");
        for (var wall : new net.minecraft.world.level.block.state.BlockState[] {Blocks.STONE.defaultBlockState(), Blocks.GLASS.defaultBlockState(), Blocks.GLASS_PANE.defaultBlockState().setValue(net.minecraft.world.level.block.IronBarsBlock.NORTH, true).setValue(net.minecraft.world.level.block.IronBarsBlock.SOUTH, true)}) {
            List<BlockPos> places = new ArrayList<>();
            for (int z = -6; z <= 6; z++) for (int y = 0; y < 4; y++) places.add(stand.main.offset(2, y, z));
            for (BlockPos pos : places) if (!stand.level.getBlockState(pos).is(Stalls.block)) stand.level.setBlock(pos, wall, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            same(shown(stand, villager), "not there", "behind " + wall.getBlock());
            refused(stand.takeIn(stand.owner, villager), "answer.villager_hidden", "behind " + wall.getBlock());
            for (BlockPos pos : places) if (!stand.level.getBlockState(pos).is(Stalls.block)) stand.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        stand.put(villager, 0, 3); // behind the stall: that is no wall
        same(shown(stand, villager), "open", "behind the stall");
    }

    private static void forged(Stand stand) {
        Villager villager = stand.villager(VillagerProfession.FARMER, 2);
        CompoundTag before = data(villager);
        Bot stranger = stand.scene.bot();
        stand.open(stranger);
        stand.openPage(stand.owner);
        int window = stand.owner.containerId();
        for (Action action : new Action[] {Action.TAKE_IN, Action.DISMISS, Action.TRADE, Action.KEEP}) {
            stranger.stall(window, action, villager.getId(), -1, 0, ItemStack.EMPTY);
            stranger.stall(action, villager.getId(), -1, 0);
        }
        same(stand.stall().look().data().keeper(), StallData.Keeper.NOBODY, "a stranger took it in");
        for (int wrong : new int[] {0, -1, Integer.MAX_VALUE, Integer.MIN_VALUE, stand.owner.player().getId()}) refused(stand.rested(stand.owner).stall(Action.TAKE_IN, wrong, -1, 0), "answer.villager_gone", "number " + wrong);
        refused(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "answer.no_villager", "nobody is there");
        stand.owner.player().teleportTo(stand.level, stand.main.getX(), stand.main.getY(), stand.main.getZ() - 14, 0, 0);
        stand.takeIn(stand.owner, villager);
        check(stand.stall().worker() == null, "taken in from far away");
        stand.owner.close();
        stand.owner.stall(window, Action.TAKE_IN, villager.getId(), -1, 0, ItemStack.EMPTY);
        check(stand.stall().worker() == null, "taken in without a window");

        stand.takesIn(villager);
        stand.owner.close();
        stand.open(stranger);
        for (Action action : Action.values()) if (action != Action.LIGHT_AUTO) stranger.stall(action, 0, -1, 0);
        check(stand.stall().worker() != null && stranger.player().containerMenu instanceof StallWorkerMenu, "a customer has changed the stall");
        // An operator needs creative mode.
        Bot operator = operator(stand);
        try {
            stranger.close();
            stand.open(operator);
            operator.stall(Action.KEEP, 0, -1, 0);
            check(operator.player().containerMenu instanceof StallWorkerMenu, "an operator in survival mode looks after the stall");
            operator.player().setGameMode(GameType.CREATIVE);
            operator.stall(Action.KEEP, 0, -1, 0);
            check(operator.player().containerMenu instanceof OwnStallMenu, "an operator in creative mode does not get in");
            operator.player().setGameMode(GameType.SURVIVAL);
            stand.rested(operator).stall(Action.DISMISS, 0, -1, 0);
            check(stand.stall().worker() != null, "dismissed in survival mode");
        } finally {
            noOperator(stand, operator);
        }
        operator.close();
        sameData(data(stand.dismisses()), before, "after all of this");
        stand.one("after all of this");
    }

    // ---------------------------------------------------------------- V5, V6

    private static void sameTick(Stand stand) {
        Villager villager = rich(stand, UUID.randomUUID());
        CompoundTag before = data(villager);
        Bot operator = operator(stand);
        try {
            operator.player().setGameMode(GameType.CREATIVE);
            stand.openPage(stand.owner);
            stand.openPage(operator);
            done(stand.takeIn(stand.owner, villager), "the first one");
            refused(stand.takeIn(stand.owner, villager), "answer.not_empty", "the same request again");
            refused(stand.takeIn(operator, villager), "answer.not_empty", "somebody else in the same tick");
            stand.one("taken in several times");
            done(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "dismissing");
            refused(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "answer.no_villager", "dismissing again");
            refused(stand.rested(operator).stall(Action.DISMISS, 0, -1, 0), "answer.no_villager", "somebody else in the same tick");
            stand.one("dismissed several times");
            for (int i = 0; i < 10; i++) {
                Bot who = i % 2 == 0 ? stand.owner : operator, other = i % 2 == 0 ? operator : stand.owner;
                done(stand.takeIn(who, stand.outside().getFirst()), "in and out");
                stand.one("inside");
                done(stand.rested(other).stall(Action.DISMISS, 0, -1, 0), "out by the other one");
                stand.one("outside");
            }
            // Two stalls want the same one.
            sameData(data(stand.outside().getFirst()), before, "after ten times in and out");
        } finally {
            noOperator(stand, operator);
        }
    }

    private static void busy(Stand stand) {
        trader(stand, 2);
        stand.openPage(stand.owner);
        Bot customer = stand.scene.bot();
        stand.open(customer);
        check(customer.player().containerMenu instanceof StallWorkerMenu, "no trade while the owner looks after the stall");
        refused(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "trouble.busy", "dismissing");
        refused(stand.owner.stall(Action.TURN, 0, -1, 0), "trouble.busy", "turning");
        refused(stand.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "trouble.dismiss_first", "taking down");
        stand.owner.stall(Action.TRADE, 0, -1, 0);
        check(!(stand.owner.player().containerMenu instanceof MerchantMenu), "two customers at once");
        check(stand.owner.client.chat.stream().anyMatch(line -> line.contains(customer.player().getScoreboardName()) || line.contains("trading here")), "nobody says who is trading: " + stand.owner.client.chat);
        same(buy(customer, 1), TradeReason.OK, "the customer goes on");
        done(stand.owner.stall(Action.LIGHT_OFF, 0, -1, 0), "the light");
        same(buy(customer, 1), TradeReason.OK, "after the light has changed");
        customer.disconnect();
        check(stand.worker().getTradingPlayer() == null, "the customer is gone, but it still trades");
        done(stand.owner.stall(Action.TURN, 0, -1, 0), "turning afterwards");
        check(stand.owner.player().containerMenu instanceof OwnStallMenu, "the window has not followed");
        stand.dismisses();
    }

    // ---------------------------------------------------------------- V7

    private static void gone(Stand stand, String command) {
        Villager villager = rich(stand, UUID.randomUUID());
        CompoundTag before = data(villager);
        stand.takesIn(villager);
        Bot customer = stand.scene.bot();
        stand.open(customer);
        customer.set(9, new ItemStack(Items.EMERALD, 64));
        BlockPos main = stand.main;
        if (command.contains("-8")) command = "fill " + at(main.offset(-8, 0, -8)) + " " + at(main.offset(8, 6, 8)) + " stone";
        else if (command.startsWith("fill")) command = command.formatted(at(main.offset(-1, 0, 0)), at(main.offset(1, 4, 1)));
        else command = command.formatted(at(main.offset(1, 3, 1)));
        stand.level.getServer().getCommands().performPrefixedCommand(stand.level.getServer().createCommandSourceStack().withLevel(stand.level).withSuppressedOutput(), command);
        check(stand.stall() == null, "the stall is still there");
        stand.one(command);
        same(customer.player().containerMenu, customer.player().inventoryMenu, "the customer still trades");
        StallStaff.tick();
        Villager out = stand.outside().getFirst();
        check(stand.level.noCollision(out), command + ": it is stuck at " + out.position());
        check(out.getTradingPlayer() == null, "it still trades");
        sameData(data(out), before, command);
        List<ItemStack> items = StallTests.dropped(stand.level, main);
        same(items.size(), 1, "stalls on the ground");
        same(com.drehverschluss.tradescope.stall.StallItem.data(items.getFirst()), StallData.NEW.withLight(StallData.Light.ON).withOwner(stand.owner.player().getGameProfile()), "the item is the stall from before");
    }

    private static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static void run(Stand stand, String command) {
        stand.level.getServer().getCommands().performPrefixedCommand(stand.level.getServer().createCommandSourceStack().withLevel(stand.level).withSuppressedOutput(), command);
    }

    private static void cloned(Stand stand) {
        Villager villager = rich(stand, UUID.randomUUID());
        CompoundTag before = data(villager);
        stand.takesIn(villager);
        stand.owner.close();
        BlockPos from = stand.main.offset(-1, 0, 0), to = stand.main.offset(1, 4, 1), copy = stand.main.offset(-1, 0, 4);
        run(stand, "clone " + at(from) + " " + at(to) + " " + at(copy));
        StallEntity other = (StallEntity) stand.level.getBlockEntity(stand.main.offset(0, 0, 4));
        check(other != null && other.worker() == null && other.look().data().keeper() == StallData.Keeper.NOBODY && other.look().worker().isEmpty(), "a copy has a villager");
        check(stand.worker() != null && stand.outside().isEmpty(), "copying has changed the first one");
        run(stand, "fill " + at(copy) + " " + at(copy.offset(2, 4, 1)) + " air");
        stand.one("the copy is gone");
        run(stand, "clone " + at(from) + " " + at(to) + " " + at(copy) + " replace move");
        other = (StallEntity) stand.level.getBlockEntity(stand.main.offset(0, 0, 4));
        check(other != null && other.worker() != null && !(stand.level.getBlockEntity(stand.main) instanceof StallEntity) && stand.outside().isEmpty(), "it has not moved along");
        sameData(data(other.worker().villager()), before, "moved by command");
        long time = stand.level.getDayTime();
        stand.level.setDayTime(18_000); // by day it could restock in this very tick, once in a while
        Mods.call(other.worker(), "tick", stand.level);
        stand.level.setDayTime(time);
        // Something else is cloned over it.
        run(stand, "clone " + at(from.offset(0, 0, -6)) + " " + at(to.offset(0, 0, -6)) + " " + at(copy));
        stand.one("cloned over");
        sameData(data(stand.outside().getFirst()), before, "cloned over");
    }

    private static void takenDown(Stand stand) {
        trader(stand, 2);
        Bot operator = operator(stand);
        try {
            for (String command : new String[] {"tradescope shop remove ", "tradescope shop tier 4 ", "tradescope shop form tradescope:fisher ", "tradescope shop keeper nobody ", "tradescope shop keeper owner "}) {
                operator.run(command + at(stand.main));
                check(stand.stall() != null && stand.worker() != null, command + "has taken it away");
                same(stand.stall().look().data().tier(), 2, command);
                same(stand.stall().look().data().form(), ResourceLocation.parse("tradescope:farmer"), command);
            }
            operator.run("tradescope shop light off " + at(stand.main));
            same(stand.stall().look().data().light(), StallData.Light.OFF, "the light by command");
            operator.run("tradescope shop turn right " + at(stand.main));
            check(stand.worker() != null && stand.stall().facing() == Direction.EAST, "turning by command");
        } finally {
            noOperator(stand, operator);
        }
        stand.dismisses();
        stand.openPage(stand.owner);
        done(stand.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down the empty one");
        check(stand.stall() == null, "the stall is still there");
        stand.one("taken down");
    }

    // ---------------------------------------------------------------- V8

    private static Villager double_(Stand stand, UUID number) {
        Villager other = EntityType.VILLAGER.create(stand.level);
        other.setUUID(number);
        other.setVillagerData(new VillagerData(VillagerType.SNOW, VillagerProfession.LIBRARIAN, 1));
        stand.put(other, -3, 1);
        return other;
    }

    /** Copied in creative mode: both are real then, and nobody disappears. */
    private static void numberTaken(Stand stand) {
        Villager villager = rich(stand, UUID.randomUUID());
        CompoundTag before = data(villager);
        UUID number = villager.getUUID();
        stand.takesIn(villager);
        Villager other = double_(stand, number);
        stand.openPage(stand.owner);
        done(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "dismissing");
        same(stand.outside().size(), 2, "villagers");
        Villager out = stand.outside().stream().filter(one -> one != other).findFirst().orElseThrow();
        check(!out.getUUID().equals(number), "two with the same number");
        CompoundTag after = data(out);
        after.putUUID("UUID", number);
        sameData(after, before, "with another number");
    }

    private static void twice(Stand stand) {
        Villager villager = rich(stand, UUID.randomUUID());
        UUID number = villager.getUUID();
        stand.takesIn(villager);
        check(StallWorker.isAtStall(stand.level, number), "one that is loaded later comes in as well");
        check(!StallWorker.isAtStall(stand.level, UUID.randomUUID()), "somebody else is left out");
        restart(stand);
        Villager loadedBefore = double_(stand, number);
        check(StallWorker.isAtStall(stand.level, number), "not known after a restart");
        stand.tick(1);
        check(loadedBefore.isRemoved(), "both are there");
        stand.one("after a crash");
        double_(stand, number);
        stand.tick(200);
        same(stand.outside().size(), 1, "one that was made while the stall stood there is taken away");
        stand.outside().forEach(Entity::discard);
        stand.dismisses();
        check(!StallWorker.isAtStall(stand.level, number), "it has gone out, and cannot be loaded any more");
    }

    private static void worldRefuses(Stand stand) {
        Villager villager = stand.villager(VillagerProfession.FARMER, 1);
        villager.setVillagerXp(0);
        stand.takesIn(villager);
        CompoundTag before = data(stand.worker());
        Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> no = event -> { if (event.getEntity() instanceof Villager) event.setCanceled(true); };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, no);
        try {
            stand.openPage(stand.owner);
            refused(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "answer.failed", "another mod is against it");
        } finally {
            NeoForge.EVENT_BUS.unregister(no);
        }
        check(stand.worker() != null && stand.outside().isEmpty(), "it is gone");
        sameData(data(stand.worker()), before, "still behind the counter");
        stand.dismisses();
    }

    /** Something in it that no file can take. The chunk is saved all the same, with the villager as it was before. */
    private static void notSaved(Stand stand) {
        Villager villager = rich(stand, UUID.randomUUID());
        CompoundTag before = data(villager);
        stand.takesIn(villager);
        MerchantOffer broken = new MerchantOffer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD), new ItemStack(Items.STONE, 1000), 5, 1, 0.05F);
        stand.worker().getOffers().add(broken);
        try {
            stand.worker().saveWithoutId(new CompoundTag());
            fail("this can be saved, it proves nothing");
        } catch (RuntimeException e) {
            // expected
        }
        CompoundTag chunk = CopyTests.saved(stand.stall());
        Villager again = EntityType.VILLAGER.create(stand.level);
        again.load(chunk.getCompound("worker").getCompound("villager"));
        sameData(data(again), before, "as it was the last time");
        stand.worker().getOffers().remove(broken);
        sameData(data(stand.dismisses()), before, "afterwards");
    }

    // ---------------------------------------------------------------- V9 to V12

    private static void places(Stand stand) {
        trader(stand, 2);
        for (Direction facing : new Direction[] {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH}) {
            check(Stalls.turn(stand.stall(), facing) == null, "it does not turn");
            Villager out = stand.dismisses();
            check(stand.level.noCollision(out), "stuck at " + out.position());
            check(!stand.level.noCollision(out, out.getBoundingBox().move(0, -0.1, 0)), "in the air at " + out.position());
            same(stand.owner.client.stall.nearby().stream().filter(one -> one.entity() == out.getId() && one.refusal().isEmpty()).count(), 1L, "it is in the list again, facing " + facing);
            done(stand.takeIn(stand.owner, out), "in again");
        }
        stand.owner.close();
        // Nothing to stand on: lava, a deep hole, and at last one single block.
        BlockPos main = stand.main;
        List<BlockPos> around = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-7, -1, -7), main.offset(7, -1, 7))) if (Math.abs(pos.getX() - main.getX()) > 1 || pos.getZ() < main.getZ() || pos.getZ() > main.getZ() + 1) around.add(pos.immutable());
        for (Block ground : new Block[] {Blocks.LAVA, Blocks.AIR, Blocks.MAGMA_BLOCK, Blocks.WATER}) {
            for (BlockPos pos : around) stand.level.setBlock(pos, ground.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            stand.openPage(stand.owner);
            check(stand.owner.client.stall.worker().orElseThrow().refusal().isPresent(), "the button is open, on " + ground);
            refused(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "trouble.no_place", "on " + ground);
            stand.owner.close();
        }
        for (BlockPos pos : around) stand.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        BlockPos only = main.offset(2, -1, 1);
        stand.level.setBlock(only, Blocks.STONE_BRICK_SLAB.defaultBlockState(), Block.UPDATE_CLIENTS);
        stand.owner.openStall(stand.stall());
        Villager out = stand.dismisses();
        same(out.blockPosition(), only, "on the only slab");
        same(out.getY(), only.getY() + 0.5, "height");
    }

    private static void copies(Stand stand) {
        Villager villager = rich(stand, UUID.randomUUID());
        String number = villager.getStringUUID(), friend = villager.getGossips().getGossipEntries().keySet().iterator().next().toString();
        stand.takesIn(villager);
        StallEntity stall = stand.stall();
        var registries = stand.level.registryAccess();
        ItemStack item = new ItemStack(Stalls.item);
        stall.saveToItem(item, registries);
        List<CompoundTag> ways = new ArrayList<>(List.of(stall.saveWithFullMetadata(registries), stall.saveWithoutMetadata(registries), stall.saveCustomOnly(registries), stall.saveCustomAndMetadata(registries),
            stall.saveForClone(false, registries), (CompoundTag) item.save(registries), (CompoundTag) Stalls.block.getCloneItemStack(stand.level, stand.main, stall.getBlockState()).save(registries)));
        for (CompoundTag way : ways) for (String secret : new String[] {"Offers", "Gossips", "worker", "shown", "Käthe", "villager"}) check(!way.toString().contains(secret), secret + " is in a copy: " + way);
        CompoundTag seen = stall.getUpdateTag(registries);
        same(seen.getAllKeys(), java.util.Set.of("stall", "candles", "shown"), "what everybody nearby gets");
        same(seen.getCompound("shown").getAllKeys(), java.util.Set.of("id", "data", "name"), "what everybody nearby knows about it");
        check(seen.getCompound("shown").getUUID("id").toString().equals(number), "resource packs choose its skin by the number, it is another one");
        for (String secret : new String[] {"Offers", "Gossips", friend}) check(!seen.toString().contains(secret), secret + " goes to everybody nearby");
        // Whoever hands data to a standing stall changes nothing.
        CompoundTag forged = CopyTests.saved(stall);
        StallEntity other = Stalls.place(stand.level, stand.main.offset(0, 0, 5), Direction.NORTH, StallData.NEW);
        other.loadWithComponents(forged, registries);
        check(other.worker() == null && other.look().data().keeper() == StallData.Keeper.NOBODY, "a villager out of forged data");
        // Data that say somebody is there without anybody
        CompoundTag nobody = forged.copy();
        nobody.remove("worker");
        StallEntity loaded = CopyTests.loaded(stall, nobody);
        same(loaded.look().data().keeper(), StallData.Keeper.NOBODY, "a villager that does not exist");
    }

    private static void leavesBehind(Stand stand) {
        ServerLevel level = stand.level;
        Villager villager = stand.villager(VillagerProfession.FARMER, 2);
        BlockPos work = stand.main.offset(5, 0, 5), bed = stand.main.offset(5, 0, 3);
        level.setBlock(work, Blocks.COMPOSTER.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(bed, Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), Block.UPDATE_CLIENTS);
        PoiManager places = level.getPoiManager();
        // The game notes new places at the end of the tick, here it is needed at once.
        for (BlockPos pos : new BlockPos[] {work, bed}) if (places.getType(pos).isEmpty()) PoiTypes.forState(level.getBlockState(pos)).ifPresent(type -> places.add(pos, type));
        check(places.take(type -> type.is(PoiTypes.FARMER), (type, pos) -> pos.equals(work), work, 1).isPresent(), "the workstation is not free");
        check(places.take(type -> type.is(PoiTypes.HOME), (type, pos) -> pos.equals(bed), bed, 1).isPresent(), "the bed is not free");
        villager.getBrain().setMemory(MemoryModuleType.JOB_SITE, GlobalPos.of(level.dimension(), work));
        villager.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed));
        Boat boat = new Boat(level, 0, 0, 0);
        stand.put(boat, 3, 0);
        check(villager.startRiding(boat, true), "it does not sit in the boat");
        Entity hen = EntityType.CHICKEN.create(level);
        stand.put(hen, 3, 0);
        check(hen.startRiding(villager, true), "nobody sits on it");
        same(places.getFreeTickets(work), 0, "the workstation is taken");

        stand.takesIn(villager);
        check(boat.isAlive() && boat.getPassengers().isEmpty(), "the boat");
        check(hen.isAlive() && !hen.isPassenger(), "who sat on it");
        same(places.getFreeTickets(work), 1, "the workstation is free");
        same(places.getFreeTickets(bed), 1, "the bed is free");
        same(stand.worker().getPassengers().size(), 0, "it has brought somebody along");
        check(!stand.worker().getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE) && !stand.worker().getBrain().hasMemoryValue(MemoryModuleType.HOME), "it still thinks they are its own");
        same(level.getEntitiesOfClass(net.minecraft.world.entity.animal.Chicken.class, new AABB(stand.main).inflate(20)).size(), 1, "chickens");
    }

    private static void ownLevel(Stand stand) {
        StallProgress own = new StallProgress(2, 44, List.of(new StallProgress.Customer(UUID.randomUUID(), 5, 2)));
        stand.stall().setData(stand.stall().look().data().withTier(2));
        Mods.call(stand.stall(), "setProgress", own);
        StallData before = stand.stall().look().data();
        trader(stand, 4);
        same(stand.stall().look().data().tier(), 4, "it shows the level of the villager");
        same(stand.stall().progress(), own, "what the owner has reached");
        restart(stand);
        same(stand.stall().progress(), own, "after a restart");
        stand.openPage(stand.owner);
        done(stand.owner.stall(Action.LIGHT_OFF, 0, -1, 0), "the light");
        stand.dismisses();
        same(stand.stall().look().data(), before.withLight(StallData.Light.OFF), "the stall of before");
        same(stand.stall().progress(), own, "what the owner has reached, afterwards");
        done(stand.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down");
        same(stand.owner.player().getInventory().items.stream().filter(stack -> stack.is(Stalls.item)).findFirst().orElseThrow().get(StallProgress.COMPONENT), own, "in the item");
    }

    private static void unlimited(Stand stand) {
        var server = stand.level.getServer();
        trader(stand, 2);
        same(com.drehverschluss.tradescope.stall.StallList.of(server).count(server, stand.owner.player().getUUID()), 0, "stalls where the owner sells");
        check(stand.stall().seller() == null, "the owner sells there as well");
    }

    private static void pause(Stand stand) {
        Villager villager = stand.villager(VillagerProfession.FARMER, 2);
        stand.takesIn(villager);
        stand.openPage(stand.owner);
        check(stand.owner.client.stall.pausing(), "the button is not grey");
        refused(stand.owner.stall(Action.DISMISS, 0, -1, 0), "trouble.wait", "out in the same second");
        Villager out = stand.dismisses();
        refused(stand.owner.stall(Action.TAKE_IN, out.getId(), -1, 0), "answer.wait", "in again in the same second");
        check(Stalls.turn(stand.stall(), Direction.SOUTH) == null, "it does not turn");
        stand.openPage(stand.owner);
        refused(stand.owner.stall(Action.TAKE_IN, out.getId(), -1, 0), "answer.wait", "turning in between");
        stand.one("after a second");
    }

    // ---------------------------------------------------------------- V13: hired by an operator

    private static Bot creative(Stand stand) {
        Bot operator = operator(stand);
        operator.player().setGameMode(GameType.CREATIVE);
        stand.openPage(operator);
        return operator;
    }

    private static Component ask(Stand stand, Bot bot, Action action, int row) {
        return stand.rested(bot).stall(action, row, -1, 0);
    }

    private static void hired(Stand stand) {
        Bot operator = operator(stand);
        try {
            stand.openPage(stand.owner);
            for (Action action : new Action[] {Action.HIRE, Action.ANOTHER, Action.FORM_AFTER, Action.FORM_BEFORE, Action.TIER}) refused(ask(stand, stand.owner, action, 3), "answer.operators_only", "the owner without rights: " + action);
            stand.owner.player().setGameMode(GameType.CREATIVE);
            for (Action action : new Action[] {Action.HIRE, Action.ANOTHER, Action.FORM_AFTER, Action.TIER}) refused(ask(stand, stand.owner, action, 3), "answer.operators_only", "in creative mode without rights: " + action);
            stand.owner.player().setGameMode(GameType.SURVIVAL);
            stand.owner.close();
            stand.open(operator);
            for (Action action : new Action[] {Action.HIRE, Action.TIER}) operator.stall(action, 3, -1, 0);
            check(stand.stall().worker() == null && stand.stall().look().data().tier() == 1, "an operator in survival mode");
            operator.player().setGameMode(GameType.CREATIVE);
            stand.openPage(operator);
            java.util.Set<VillagerProfession> seen = new java.util.HashSet<>();
            for (int round = 0; round < 40; round++) {
                int tier = 1 + round % 5;
                done(ask(stand, operator, Action.TIER, tier), "level " + tier);
                same(stand.stall().look().data().tier(), tier, "the stall changes at once");
                done(ask(stand, operator, Action.HIRE, 0), "hiring");
                Villager villager = stand.worker();
                seen.add(villager.getVillagerData().getProfession());
                same(villager.getVillagerData().getLevel(), tier, "level of the merchant");
                same(villager.getVillagerXp(), VillagerData.getMinXpPerLevel(tier), "experience it begins with");
                int offers = villager.getOffers().size();
                check(offers >= tier && offers <= tier * 2, offers + " offers on level " + tier + " of " + villager.getVillagerData().getProfession());
                check(villager.getOffers().stream().allMatch(offer -> offer.getSpecialPriceDiff() == 0 && offer.getUses() == 0), "discounts or used offers at the beginning");
                same(stand.stall().look().data().form(), StallForm.of(stand.level.registryAccess(), villager.getVillagerData().getProfession()), "the stall is the one of its profession");
                same(stand.stall().look().data().tier(), tier, "level of the stall");
                done(ask(stand, operator, Action.DISMISS, 0), "dismissing");
                same(stand.stall().look().data().form(), StallData.MARKET, "a market stall again");
                stand.outside().forEach(Entity::discard);
            }
            check(seen.size() >= 8 && seen.stream().allMatch(one -> BuiltInRegistries.VILLAGER_PROFESSION.getKey(one).getNamespace().equals("minecraft")), "not all kinds of merchants: " + seen);
            // Every stall of a profession has its own.
            for (ResourceLocation form : StallForm.all(stand.level.registryAccess())) {
                stand.stall().setData(stand.stall().look().data().withForm(form));
                Component problem = ask(stand, operator, Action.HIRE, 0);
                if (form.getPath().equals("gambler")) { // since phase 9f the gambler himself comes, everything else about it is in GamblerTests
                    done(problem, "hiring the gambler");
                    check(stand.stall().worker().merchant() instanceof com.drehverschluss.tradescope.gambler.Gambler, "a villager stands in his shop");
                    done(ask(stand, operator, Action.DISMISS, 0), "dismissing the gambler");
                    stand.level.getEntitiesOfClass(com.drehverschluss.tradescope.gambler.Gambler.class, new AABB(stand.main).inflate(24)).forEach(Entity::discard);
                    continue;
                }
                done(problem, "hiring for " + form);
                if (!form.equals(StallData.MARKET)) same(stand.stall().look().data().form(), form, "form");
                done(ask(stand, operator, Action.DISMISS, 0), "dismissing");
                stand.outside().forEach(Entity::discard);
            }
        } finally {
            noOperator(stand, operator);
        }
    }

    private static void another(Stand stand) {
        Bot operator = creative(stand);
        try {
            done(ask(stand, operator, Action.TIER, 3), "level");
            done(ask(stand, operator, Action.HIRE, 0), "hiring");
            java.util.Set<UUID> numbers = new java.util.HashSet<>();
            for (int i = 0; i < 20; i++) {
                VillagerProfession before = stand.worker().getVillagerData().getProfession();
                check(numbers.add(stand.worker().getUUID()), "the same villager again");
                check(operator.client.stall.worker().orElseThrow().replaceable(), "the button is missing");
                done(ask(stand, operator, Action.ANOTHER, 0), "another one");
                check(stand.worker().getVillagerData().getProfession() != before, "the same profession twice");
                same(stand.worker().getVillagerData().getLevel(), 3, "level");
                stand.one("replaced");
                check(stand.outside().isEmpty(), "the old one stands outside");
            }
            refused(operator.stall(Action.ANOTHER, 0, -1, 0), "answer.wait", "in the same second");
            restart(stand);
            stand.openPage(operator);
            check(operator.client.stall.worker().orElseThrow().replaceable(), "forgotten by a restart");
            UUID now = stand.worker().getUUID();
            ask(stand, stand.owner, Action.ANOTHER, 0);
            same(stand.worker().getUUID(), now, "without the window");
            // Somebody has traded with it.
            stand.worker().getOffers().getFirst().increaseUses();
            refused(ask(stand, operator, Action.ANOTHER, 0), "answer.not_replaceable", "an offer was used");
            stand.worker().getOffers().getFirst().resetUses();
            stand.worker().setVillagerXp(stand.worker().getVillagerXp() + 1);
            refused(ask(stand, operator, Action.ANOTHER, 0), "answer.not_replaceable", "it has experience");
            stand.worker().setVillagerXp(stand.worker().getVillagerXp() - 1);
            done(ask(stand, operator, Action.ANOTHER, 0), "nobody has traded any more");
            // Brought by somebody, even if it was hired before
            done(ask(stand, operator, Action.DISMISS, 0), "dismissing");
            Villager out = stand.outside().getFirst();
            CompoundTag before = data(out);
            done(stand.takeIn(operator, out), "in again");
            refused(ask(stand, operator, Action.ANOTHER, 0), "answer.not_replaceable", "somebody has brought it");
            sameData(data(stand.worker()), before, "the hired one");
        } finally {
            noOperator(stand, operator);
        }
    }

    private static void rebuilt(Stand stand) {
        Bot operator = creative(stand);
        try {
            List<ResourceLocation> all = StallForm.all(stand.level.registryAccess());
            same(all.getFirst(), StallData.MARKET, "the first form");
            for (int i = 1; i <= all.size(); i++) {
                done(ask(stand, operator, Action.FORM_AFTER, 0), "next form");
                same(stand.stall().look().data().form(), all.get(i % all.size()), "form " + i);
            }
            done(ask(stand, operator, Action.FORM_BEFORE, 0), "form before");
            same(stand.stall().look().data().form(), all.getLast(), "backwards");
            for (int wrong : new int[] {0, -1, 6, Integer.MAX_VALUE, Integer.MIN_VALUE}) refused(ask(stand, operator, Action.TIER, wrong), "answer.bad_pattern", "level " + wrong);
            done(ask(stand, operator, Action.TIER, 5), "level 5");
            StallTests.standing(stand.level, stand.main, "after all forms");
            stand.stall().setData(stand.stall().look().data().withForm(StallData.MARKET).withKeeper(StallData.Keeper.OWNER));
            for (Action action : new Action[] {Action.FORM_AFTER, Action.FORM_BEFORE, Action.TIER, Action.HIRE}) refused(ask(stand, operator, action, 2), "answer.not_empty", "somebody sells there: " + action);
        } finally {
            noOperator(stand, operator);
        }
    }

    // ---------------------------------------------------------------- V14: Easy Villagers

    static ItemStack packed(Villager villager) {
        ItemStack item = new ItemStack(Mods.item("easy_villagers:villager"));
        Mods.call(Mods.type("de.maxhenkel.easyvillagers.datacomponents.VillagerData"), "applyToItem", item, villager);
        villager.discard();
        return item;
    }

    /** What the item keeps of a villager. */
    private static CompoundTag kept(Villager villager) {
        CompoundTag tag = new CompoundTag();
        villager.addAdditionalSaveData(tag);
        CompoundTag brain = tag.getCompound("Brain").getCompound("memories");
        GIVEN_UP.forEach(brain::remove);
        net.minecraft.nbt.ListTag gossips = new net.minecraft.nbt.ListTag();
        tag.getList("Gossips", 10).stream().sorted(java.util.Comparator.comparing(Object::toString)).forEach(gossips::add);
        tag.put("Gossips", gossips);
        net.minecraft.nbt.ListTag attributes = new net.minecraft.nbt.ListTag(); // with many mods there are enough of them to change places
        tag.getList("attributes", 10).stream().sorted(java.util.Comparator.comparing(Object::toString)).forEach(attributes::add);
        tag.put("attributes", attributes);
        return tag;
    }

    /** Holds it in the hand and clicks the stall. */
    private static void click(Stand stand, Bot bot, ItemStack item) {
        if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
        bot.player().getInventory().selected = 0;
        bot.set(0, item);
        stand.rested(bot).openStall(stand.stall());
    }

    private static void outOfItem(Stand stand) {
        for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            Villager villager = rich(stand, UUID.randomUUID());
            CompoundTag before = kept(villager);
            stand.owner.player().setGameMode(mode);
            click(stand, stand.owner, packed(villager));
            check(stand.worker() != null, "it is not at the stall, " + mode + ": " + stand.owner.client.chat);
            check(stand.owner.item(0).isEmpty(), "the item is still there, " + mode);
            sameData(kept(stand.worker()), before, "out of the item, " + mode);
            same(stand.worker().getCustomName().getString(), "Käthe", "name");
            stand.one("out of the item");
            Villager out = stand.dismisses();
            sameData(kept(out), before, "and out of the stall");
            out.discard();
            stand.owner.close();
        }
        // Without experience it has lost its workstation twice by now.
        stand.owner.player().setGameMode(GameType.SURVIVAL);
        click(stand, stand.owner, packed(stand.villager(VillagerProfession.CLERIC, 1)));
        Villager out = stand.dismisses();
        check(!losesProfession(stand, out), "it loses its profession");
        click(stand, stand.owner, packed(out));
        check(!losesProfession(stand, stand.dismisses()), "it loses its profession after another ride in an item");
    }

    /** If the server dies right after it, the villager is at the stall and the item is gone: both files know it at once, not only after the next autosave. */
    private static void itemSaved(Stand stand) {
        ServerPlayer owner = stand.owner.player();
        for (int round = 0; round < 2; round++) {
            Mods.call(StallStaff.class, "save", owner);
            click(stand, stand.owner, packed(stand.villager(VillagerProfession.MASON, 3)));
            check(stand.worker() != null, "it is not at the stall");
            check(!inventoryFile(owner).contains("easy_villagers"), "the item is still in the file of the player: " + inventoryFile(owner));
            String number = stand.worker().getUUID().toString();
            stand.level.getChunkSource().chunkMap.flushWorker();
            CompoundTag chunk = stand.level.getChunkSource().chunkMap.read(new net.minecraft.world.level.ChunkPos(stand.main)).join().orElseThrow();
            boolean there = chunk.getList("block_entities", 10).stream().map(CompoundTag.class::cast)
                .anyMatch(tag -> tag.contains("worker") && tag.getCompound("worker").getCompound("villager").getUUID("UUID").toString().equals(number));
            check(there, "it is not in the file of the chunk");
            stand.dismisses().discard();
            stand.owner.close();
            // Somebody has the item again in the file, so that the second time proves the same.
            stand.owner.set(0, new ItemStack(Mods.item("easy_villagers:villager")));
            Mods.call(StallStaff.class, "save", owner);
            check(inventoryFile(owner).contains("easy_villagers"), "the file never knows the item, this proves nothing");
        }
    }

    /** Fast Async World Save writes players on a thread of its own and comes back at once. What is saved after the player must not be on the disk before. */
    private static void savedByASlowMod(Scene scene) {
        Bot bot = scene.bot();
        var server = scene.level.getServer();
        Object usual = Mods.get(server.getPlayerList(), "playerIo");
        var writer = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            Mods.set(server.getPlayerList(), net.minecraft.server.players.PlayerList.class, "playerIo", new net.minecraft.world.level.storage.PlayerDataStorage((net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess) Mods.get(server, "storageSource"), server.getFixerUpper()) {
                @Override
                public void save(net.minecraft.world.entity.player.Player player) {
                    CompoundTag now = player.saveWithoutId(new CompoundTag());
                    java.nio.file.Path file = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat");
                    writer.submit(() -> {
                        Thread.sleep(60);
                        net.minecraft.nbt.NbtIo.writeCompressed(now, file);
                        return null;
                    });
                }
            });
            for (int round = 1; round <= 3; round++) {
                bot.set(20, new ItemStack(Items.NETHER_STAR, round));
                Mods.call(StallStaff.class, "save", bot.player());
                String file = inventoryFile(bot.player());
                check(file.equals(bot.player().getInventory().save(new net.minecraft.nbt.ListTag()).toString()), "round " + round + ": the file does not know it yet: " + file);
            }
        } finally {
            Mods.set(server.getPlayerList(), net.minecraft.server.players.PlayerList.class, "playerIo", usual);
            writer.shutdown();
        }
    }

    private static String inventoryFile(ServerPlayer player) {
        try {
            return net.minecraft.nbt.NbtIo.readCompressed(player.server.getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat"), net.minecraft.nbt.NbtAccounter.unlimitedHeap()).get("Inventory").toString();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The same item several times: every villager is one of its own, and no check after a crash takes one of them away. */
    private static void copiedItem(Stand stand) {
        ItemStack item = packed(rich(stand, UUID.randomUUID()));
        java.util.Set<UUID> numbers = new java.util.HashSet<>();
        for (int i = 0; i < 4; i++) {
            click(stand, stand.owner, item.copy());
            check(numbers.add(stand.worker().getUUID()), "two with the same number");
            check(stand.level.getEntity(stand.worker().getUUID()) == null, "somebody in the world has its number");
            restart(stand);
            stand.tick(1);
            same(stand.outside().size(), i, "somebody outside was taken for a copy");
            stand.dismisses();
            stand.owner.close();
        }
        same(stand.outside().size(), 4, "villagers");
    }

    private static void refusedItems(Stand stand) {
        Villager child = stand.villager(VillagerProfession.FARMER, 1);
        child.setBaby(true);
        ItemStack[] items = {packed(child), packed(stand.villager(VillagerProfession.NITWIT, 1)), packed(stand.villager(VillagerProfession.NONE, 1)), new ItemStack(Mods.item("easy_villagers:villager"))};
        for (ItemStack item : items) {
            click(stand, stand.owner, item.copy());
            check(stand.stall().worker() == null && ItemStack.matches(stand.owner.item(0), item), "taken in or lost: " + item);
        }
        ItemStack good = packed(stand.villager(VillagerProfession.FARMER, 2));
        Bot stranger = stand.scene.bot();
        click(stand, stranger, good.copy());
        check(stand.stall().worker() == null && stranger.item(0).getCount() == 1, "at the stall of somebody else");
        same(stand.outside().size(), 0, "the other mod has placed it");
        click(stand, stand.owner, good.copy());
        stand.owner.close();
        click(stand, stand.owner, good.copy());
        check(stand.owner.item(0).getCount() == 1 && stand.owner.player().containerMenu instanceof StallWorkerMenu, "somebody stands there already");
        stand.dismisses();
        stand.outside().forEach(Entity::discard);
        // Twice in the same second
        stand.owner.close();
        stand.owner.openStall(stand.stall());
        check(stand.stall().worker() == null && stand.owner.item(0).getCount() == 1, "in the same second");
    }
}
