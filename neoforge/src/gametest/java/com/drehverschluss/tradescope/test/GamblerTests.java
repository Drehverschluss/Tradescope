package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.gambler.GamblerShop;
import com.drehverschluss.tradescope.gambler.GamblerSpawner;
import com.drehverschluss.tradescope.gambler.OwnTrader;
import com.drehverschluss.tradescope.gambler.OwnTraders;
import com.drehverschluss.tradescope.gambler.ShopRecipe;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.Clearing;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallList;
import com.drehverschluss.tradescope.stall.StallRelease;
import com.drehverschluss.tradescope.stall.StallStaff;
import com.drehverschluss.tradescope.stall.StallWorker;
import com.drehverschluss.tradescope.stall.StallWorkerMenu;
import com.drehverschluss.tradescope.test.StallStaffTests.Stand;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.TraderFiles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** The gambler: how long he stays, how he gets into his shop and out of it, and when he turns up. There is always exactly one of him. */
final class GamblerTests {
    private static final int MINUTE = 1200, ALL = 40 * MINUTE;

    private GamblerTests() {}

    static void register() {
        add("gambler1_moves_on_after_his_time", GamblerTests::time);
        add("gambler1_boat_cart_and_trading", GamblerTests::waits);
        add("gambler1_saved_and_loaded", GamblerTests::saved);
        add("gambler2_into_his_shop_and_out", GamblerTests::shop);
        add("gambler2_twice_in_the_same_tick", GamblerTests::sameTick);
        add("gambler2_twice_after_a_crash", GamblerTests::crash);
        add("gambler3_which_shop", GamblerTests::whichShop);
        add("gambler4_cleared_and_collected", GamblerTests::cleared);
        add("gambler4_release_all", GamblerTests::released);
        for (String command : new String[] {"setblock %s stone", "fill %s %s stone"}) add("gambler4_shop_is_gone_" + command.split(" ")[0], stand -> gone(stand, command));
        add("gambler5_monsters_and_damage", GamblerTests::monsters);
        add("gambler5_nothing_else_takes_him_away", GamblerTests::despawn);
        add("gambler6_what_he_sells", GamblerTests::goods);
        add("gambler7_never_by_default", GamblerTests::never);
        add("gambler7_how_often", GamblerTests::often);
        add("gambler7_where", GamblerTests::where);
        add("gambler9_none_near_his_shop", GamblerTests::nearShop);
        add("gambler9_two_players", GamblerTests::twoPlayers);
        add("gambler9_shop_counts_no_longer", GamblerTests::noLonger);
        TestList.addSlow("gambler9_shop_that_is_not_loaded", 2400, GamblerTests::unloadedShop);
        add("gambler10_recipe", GamblerTests::recipe);
        add("gambler10_recipe_only_if_he_comes", GamblerTests::recipeSetting);
        add("gambler11_levels", GamblerTests::levels);
        add("gambler11_stock", GamblerTests::stock);
        add("gambler11_hired", GamblerTests::hired);
        add("gambler11_file_changes", GamblerTests::fileChanges);
        TestList.add("gambler12_one_limit_everywhere", LimitTests.with(scene -> StallStaffTests.with(scene, stand -> cleaned(stand, GamblerTests::oneLimit))));
        add("gambler13_own_trader", GamblerTests::ownTrader);
        add("gambler13_file_is_gone", GamblerTests::fileGone);
        add("gambler13_mistakes_in_files", GamblerTests::mistakes);
        add("gambler14_there_in_every_state", GamblerTests::thereInEveryState);
        TestList.addSlow("gambler14_there_although_not_loaded", 2400, GamblerTests::unloadedOne);
        add("gambler15_no_place_to_keep_him", GamblerTests::sitsTooLong);
        TestList.add("gambler15_fixed_stock_on_his_way", LimitTests.with(scene -> StallStaffTests.with(scene, stand -> cleaned(stand, GamblerTests::fixedStock))));
        add("gambler16_never_an_item", GamblerTests::neverAnItem);
        add("gambler17_treasure", GamblerTests::treasure);
        TestList.add("gambler17_editor_and_export", scene -> FileTests.usualFeatures(scene, () -> StallStaffTests.with(scene, stand -> cleaned(stand, GamblerTests::editor))));
        add("gambler7_counts_only_with_players", GamblerTests::counts);
        TestList.addWith("ftbchunks", "gambler7_not_on_claims_of_others", scene -> StallStaffTests.with(scene, stand -> cleaned(stand, GamblerTests::claims)));
        add("gambler8_command", GamblerTests::command);
        add("gambler18_turned_off", GamblerTests::turnedOff);
    }

    private static void add(String name, Consumer<Stand> test) {
        TestList.add(name, scene -> StallStaffTests.with(scene, stand -> cleaned(stand, test)));
    }

    private static void cleaned(Stand stand, Consumer<Stand> test) {
        ClearingTests.forgetAll(stand.level.getServer());
        clearSpawner(stand.level.getServer()); // the settings of an older run may still be in the file
        AwayTests.around(stand.level, stand.main); // otherwise he is sometimes not found right behind the border of a chunk
        try {
            test.accept(stand);
        } finally {
            ServerConfig.GAMBLER.set(ServerConfig.Extra.AUTOMATIC);
            for (Bot bot : stand.scene.bots) if (bot.online()) bot.close();
            for (int i = 0; i < 3 && stand.stall() != null; i++) StallTests.sweep(stand.level, stand.main); // whoever is inside comes out
            StallStaff.tick();
            stand.level.getEntitiesOfClass(Gambler.class, new AABB(stand.main).inflate(100)).forEach(Entity::discard);
            clearSpawner(stand.level.getServer());
            ClearingTests.forgetAll(stand.level.getServer());
        }
    }

    // ---------------------------------------------------------------- helpers

    private static void clearSpawner(MinecraftServer server) {
        for (String name : List.of("places", "states")) ((Map<?, ?>) Mods.get(GamblerSpawner.of(server), name)).clear();
        ServerConfig.GAMBLER_CHANCE.set(10);
        ServerConfig.GAMBLER_PAUSE.set(120);
        ServerConfig.GAMBLER_DISTANCE.set(256);
        ServerConfig.GAMBLER_BOAT.set(180);
    }

    private static OwnTrader him() {
        return OwnTraders.get(Gambler.ID);
    }

    private static Object state(GamblerSpawner spawner) {
        return Mods.call(spawner, "state", Gambler.ID);
    }

    private static int waited(GamblerSpawner spawner) {
        return (int) Mods.get(state(spawner), "waited");
    }

    private static void setState(GamblerSpawner spawner, String name, Object value) {
        Object state = state(spawner);
        Mods.set(state, state.getClass(), name, value);
    }

    /** Around a player of a test only a few chunks are awake, so not every attempt finds a good place in there. */
    private static void tryOften(Stand stand, Bot player) {
        for (int i = 0; i < 60 && everywhere(stand.level).isEmpty(); i++) attempt(stand, player);
    }

    /** Exactly one attempt for these players, right now. */
    private static void attempt(Stand stand, Bot... players) {
        GamblerSpawner spawner = GamblerSpawner.of(stand.level.getServer());
        setState(spawner, "waited", 100_000_000);
        Mods.call(spawner, "count", stand.level, List.of(players).stream().map(Bot::player).toList(), him());
        same(waited(spawner), 0, "there was no attempt");
    }

    private static Gambler gambler(Stand stand) {
        Gambler gambler = Gambler.type.create(stand.level);
        stand.put(gambler, 3, 0);
        gambler.setNoAi(true);
        return gambler;
    }

    /** Nothing about him is the default. */
    private static Gambler master(Stand stand) {
        Gambler gambler = gambler(stand);
        gambler.startAt(5);
        gambler.rollAgain();
        gambler.getOffers().getFirst().increaseUses();
        gambler.setCustomName(Component.literal("Lucky"));
        gambler.setHealth(11);
        gambler.addTag("somemod.tag");
        gambler.getInventory().addItem(new ItemStack(Items.BREAD, 5));
        return gambler;
    }

    private static List<Gambler> outside(Stand stand) {
        return stand.level.getEntitiesOfClass(Gambler.class, new AABB(stand.main).inflate(24), Entity::isAlive);
    }

    private static void one(Stand stand, String what) {
        same((stand.stall() != null && stand.stall().worker() != null ? 1 : 0) + outside(stand).size(), 1, what + ": gamblers");
    }

    private static void ownShop(Stand stand) {
        stand.stall().setData(stand.stall().look().data().withForm(Gambler.ID));
    }

    private static Gambler inside(Stand stand) {
        return (Gambler) stand.stall().worker().merchant();
    }

    private static void takesIn(Stand stand, Gambler gambler) {
        stand.openPage(stand.owner);
        done(stand.takeIn(stand.owner, gambler), "taking in");
        check(gambler.isRemoved() && outside(stand).isEmpty() && stand.stall().worker() != null, "he is still outside");
    }

    private static Gambler dismisses(Stand stand) {
        stand.openPage(stand.owner);
        done(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "dismissing");
        one(stand, "dismissed");
        return outside(stand).getFirst();
    }

    private static void ticks(Gambler gambler, int ticks) {
        for (int i = 0; i < ticks && !gambler.isRemoved(); i++) gambler.tick();
    }

    /** As if so much time had gone by, without walking around for it. */
    private static void left(Gambler gambler, int ticks) {
        Mods.set(gambler, Gambler.class, "left", ticks);
    }

    /** Without his time, that is not the same on purpose. */
    private static CompoundTag data(Entity gambler) {
        CompoundTag tag = StallStaffTests.data(gambler);
        tag.remove("TicksLeft");
        tag.remove("TicksSat");
        tag.remove("SatAt");
        return tag;
    }

    private static void run(ServerLevel level, List<Component> heard, BlockPos at, String command) {
        MinecraftServer server = level.getServer();
        CommandSource source = new CommandSource() {
            @Override
            public void sendSystemMessage(Component text) {
                heard.add(text);
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        server.getCommands().performPrefixedCommand(new CommandSourceStack(source, at.getBottomCenter(), net.minecraft.world.phys.Vec2.ZERO, level, 4, "test", Component.literal("test"), server, null), command);
    }

    // ---------------------------------------------------------------- 1: his time

    private static void time(Stand stand) {
        Gambler gambler = gambler(stand);
        same(gambler.minutesLeft(), 40, "minutes at the beginning");
        ticks(gambler, 1);
        same(gambler.ticksLeft(), ALL - 1, "after a tick");
        ServerConfig.GAMBLER_STAY.set(3);
        try {
            same(gambler.ticksLeft(), ALL - 1, "another setting does not change who is there already");
            Gambler other = gambler(stand);
            ticks(other, 3 * MINUTE - 1);
            check(!other.isRemoved(), "too early");
            ticks(other, 1);
            check(other.isRemoved(), "he does not move on");
        } finally {
            ServerConfig.GAMBLER_STAY.set(40);
        }
        left(gambler, 2);
        ticks(gambler, 1);
        check(!gambler.isRemoved() && gambler.minutesLeft() == 1, "one tick too early");
        ticks(gambler, 1);
        check(gambler.isRemoved() && outside(stand).isEmpty(), "he is still there");
        check(StallTests.dropped(stand.level, stand.main).isEmpty(), "he left something behind");
        check(((Map<?, ?>) Mods.get(GamblerSpawner.of(stand.level.getServer()), "places")).isEmpty(), "somebody still thinks he is around");
    }

    private static void waits(Stand stand) {
        for (EntityType<?> type : List.of(EntityType.BOAT, EntityType.MINECART)) {
            Gambler gambler = gambler(stand);
            left(gambler, 5);
            Entity seat = type.create(stand.level);
            stand.put(seat, 3, 0);
            check(gambler.startRiding(seat, true), "he does not sit in " + type);
            for (int i = 0; i < 500; i++) gambler.rideTick();
            check(!gambler.isRemoved() && gambler.ticksLeft() == 5, "time goes on in " + type + ": " + gambler.ticksLeft());
            gambler.stopRiding();
            ticks(gambler, 5);
            check(gambler.isRemoved(), "he waits for ever after " + type);
            seat.discard();
        }
        Gambler gambler = gambler(stand);
        left(gambler, 5);
        Bot customer = stand.scene.bot();
        check(customer.open(gambler), "his window does not open");
        ticks(gambler, 300);
        check(!gambler.isRemoved() && gambler.ticksLeft() == 5, "time goes on while somebody trades");
        customer.close();
        ticks(gambler, 5);
        check(gambler.isRemoved(), "he does not move on after the trade");
    }

    /** A restart, or a chunk that is unloaded for as long as anybody likes. */
    private static void saved(Stand stand) {
        Gambler gambler = master(stand);
        left(gambler, 1234);
        CompoundTag tag = gambler.saveWithoutId(new CompoundTag());
        gambler.discard();
        Gambler again = Gambler.type.create(stand.level);
        again.load(tag);
        same(again.ticksLeft(), 1234, "time");
        StallStaffTests.sameData(StallStaffTests.data(again), StallStaffTests.data(gambler), "loaded again");
        same(again.traderLevel(), 5, "level");
        // Somebody writes nonsense into a command
        tag.putInt("TicksLeft", -50);
        tag.putInt("Level", 99);
        tag.putInt("Xp", -3);
        tag.putInt("Age", -5000);
        again.load(tag);
        check(again.ticksLeft() == 1 && again.traderLevel() == 5 && again.getVillagerXp() == 0 && !again.isBaby(), "nonsense: " + again.ticksLeft() + " " + again.traderLevel() + " " + again.getVillagerXp());
    }

    // ---------------------------------------------------------------- 2: his shop

    private static void shop(Stand stand) {
        ownShop(stand);
        Gambler gambler = master(stand);
        left(gambler, 700);
        CompoundTag before = data(gambler);
        check(before.contains("Offers") && before.size() > 20, "too little to compare: " + before.getAllKeys());
        takesIn(stand, gambler);
        StallData shown = stand.stall().look().data();
        check(shown.form().equals(Gambler.ID) && shown.tier() == 5 && shown.keeper() == StallData.Keeper.VILLAGER, "the shop shows " + shown);
        StallStaffTests.sameData(data(inside(stand)), before, "in his shop");
        stand.tick(3 * ALL);
        check(inside(stand).ticksLeft() == ALL && !data(inside(stand)).contains("TicksLeft"), "his time goes on in the shop");
        for (int i = 0; i < 2; i++) {
            StallStaffTests.restart(stand);
            StallStaffTests.sameData(data(inside(stand)), before, "after a restart");
            stand.openPage(stand.owner);
            done(stand.owner.stall(Action.TURN, 0, -1, 0), "turning");
            StallStaffTests.sameData(data(inside(stand)), before, "turned");
        }
        Bot customer = stand.scene.bot();
        stand.open(customer);
        check(customer.player().containerMenu instanceof StallWorkerMenu, "nobody can trade with him");
        same(customer.offers().size(), inside(stand).getOffers().size(), "offers in the window");
        customer.close();

        Gambler out = dismisses(stand);
        StallStaffTests.sameData(data(out), before, "outside again");
        same(out.ticksLeft(), ALL, "all of his time, also as a master");
        same(stand.stall().look().data().keeper(), StallData.Keeper.NOBODY, "who is in the shop");
        same(stand.stall().look().data().form(), Gambler.ID, "it is still his shop");
        same(stand.stall().look().data().tier(), 1, "the empty shop");
        ticks(out, 1);
        left(out, 3);
        takesIn(stand, out);
        Gambler again = dismisses(stand);
        same(again.ticksLeft(), ALL, "the second time");
        ticks(again, 1);
        left(again, 2);
        ticks(again, 2);
        check(again.isRemoved() && outside(stand).isEmpty(), "he stays for ever once he had a shop");
        check(stand.stall() != null && stand.stall().worker() == null, "the shop is not empty");
    }

    private static void sameTick(Stand stand) {
        ownShop(stand);
        Gambler gambler = gambler(stand);
        Bot admin = stand.scene.bot();
        stand.level.getServer().getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(admin.player().getGameProfile(), 4, false));
        admin.player().setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        try {
            stand.openPage(stand.owner);
            stand.openPage(admin);
            done(stand.takeIn(stand.owner, gambler), "the first one");
            for (Bot bot : List.of(admin, stand.owner)) if (bot.player().containerMenu instanceof OwnStallMenu) check(stand.takeIn(bot, gambler) != null, "taken in twice");
            one(stand, "taken in twice");
            stand.openPage(stand.owner);
            stand.openPage(admin);
            done(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "dismissing");
            for (Bot bot : List.of(admin, stand.owner)) if (bot.player().containerMenu instanceof OwnStallMenu) check(stand.rested(bot).stall(Action.DISMISS, 0, -1, 0) != null, "dismissed twice");
            one(stand, "dismissed twice");
        } finally {
            stand.level.getServer().getPlayerList().getOps().remove(admin.player().getGameProfile());
        }
        // Moves on in the very tick in which somebody takes him in
        Gambler leaving = outside(stand).getFirst();
        left(leaving, 1);
        stand.openPage(stand.owner);
        ticks(leaving, 1);
        refused(stand.takeIn(stand.owner, leaving), "answer.villager_gone", "he has just moved on");
        check(outside(stand).isEmpty() && stand.stall().worker() == null, "he is still somewhere");
    }

    /** Both files have him: only the one in the shop is real. */
    private static void crash(Stand stand) {
        ownShop(stand);
        Gambler gambler = gambler(stand);
        CompoundTag outside = gambler.saveWithoutId(new CompoundTag());
        takesIn(stand, gambler);
        StallStaffTests.restart(stand);
        check(StallWorker.isAtStall(stand.level, gambler.getUUID()), "not known after a restart");
        Gambler old = Gambler.type.create(stand.level);
        old.load(outside);
        check(!join(stand.level, old), "the old one is loaded as well");
        // The other way round: he was loaded before his shop
        Gambler before = Gambler.type.create(stand.level);
        before.load(outside);
        stand.level.addFreshEntity(before);
        stand.tick(1);
        check(before.isRemoved(), "both are there");
        one(stand, "after a crash");
        dismisses(stand);
        check(!StallWorker.isAtStall(stand.level, gambler.getUUID()), "he could never be loaded again");
    }

    /** Out of the files of the world. */
    private static boolean join(ServerLevel level, Entity entity) {
        return !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.EntityJoinLevelEvent(entity, level, true)).isCanceled();
    }

    // ---------------------------------------------------------------- 3: whose shop

    private static void whichShop(Stand stand) {
        Gambler gambler = gambler(stand);
        stand.openPage(stand.owner);
        same(refusal(stand, gambler), "own_shop", "beside the shop of somebody else");
        refused(stand.takeIn(stand.owner, gambler), "villager.hint.own_shop", "into a normal shop");
        one(stand, "refused");
        ownShop(stand);
        Villager villager = stand.villager(VillagerProfession.FARMER, 2);
        refused(stand.takeIn(stand.owner, villager), "answer.own_figure", "a villager in his shop");
        same(refusal(stand, gambler), "", "beside his own shop");
        same(refusal(stand, villager), "not there", "a villager in the list of his shop");
        refused(stand.owner.stall(Action.SELL_MYSELF, 0, -1, 0), "answer.for_merchants", "selling there oneself");
        left(gambler, 61 * 20);
        same(nearby(stand).stream().map(StallStaff.Nearby::minutes).toList(), List.of(2), "minutes in the list");
        gambler.setPos(gambler.position().add(20, 0, 0));
        refused(stand.takeIn(stand.owner, gambler), "answer.villager_gone", "too far away");
    }

    @SuppressWarnings("unchecked")
    private static List<StallStaff.Nearby> nearby(Stand stand) {
        return (List<StallStaff.Nearby>) Mods.call(StallStaff.class, "nearby", stand.owner.player(), stand.stall(), new java.util.HashMap<BlockPos, Boolean>());
    }

    private static String refusal(Stand stand, Entity who) {
        return nearby(stand).stream().filter(one -> one.entity() == who.getId()).findFirst().map(one -> one.refusal().orElse("")).orElse("not there");
    }

    // ---------------------------------------------------------------- 4: nobody has dismissed him by hand

    private static void cleared(Stand stand) {
        ownShop(stand);
        Gambler gambler = master(stand);
        left(gambler, 500);
        CompoundTag before = data(gambler);
        takesIn(stand, gambler);
        stand.owner.close();
        done(Clearing.clear(stand.stall()), "clearing");
        check(stand.stall() == null && outside(stand).isEmpty(), "he is still there");
        for (int i = 0; i < 2; i++) {
            Mods.call(Mods.type("com.drehverschluss.tradescope.stall.KeptStalls"), "clear"); // the server starts again
            check(Clearing.hasSomething(stand.owner.player()), "nothing waits for the owner");
        }
        check(Clearing.collect(stand.owner.player()), "nothing comes back");
        same(outside(stand).size(), 1, "gamblers beside the owner");
        Gambler out = outside(stand).getFirst();
        StallStaffTests.sameData(data(out), before, "collected");
        same(out.ticksLeft(), ALL, "his time begins when he comes out");
        check(!Clearing.collect(stand.owner.player()), "he comes twice");
        same(outside(stand).size(), 1, "gamblers after collecting twice");
    }

    private static void released(Stand stand) {
        ownShop(stand);
        takesIn(stand, gambler(stand));
        stand.owner.close();
        AwayTests.around(stand.level, stand.main);
        StallRelease.stopped();
        stand.rested(stand.owner);
        List<Component> heard = new ArrayList<>();
        run(stand.level, heard, stand.main, "tradescope shops release all");
        check(heard.toString().contains("release.count.gambler'") && heard.toString().contains("40"), "the question does not say what becomes of him: " + heard);
        one(stand, "only asked");
        run(stand.level, heard, stand.main, "tradescope shops release all confirm");
        for (int i = 0; i < 2000 && StallRelease.isRunning(); i++) StallRelease.tick();
        check(!StallRelease.isRunning() && stand.stall().worker() == null, "he is still in the shop: " + heard);
        one(stand, "released");
        same(outside(stand).getFirst().ticksLeft(), ALL, "his time after that");
    }

    private static void gone(Stand stand, String command) {
        ownShop(stand);
        Gambler gambler = master(stand);
        CompoundTag before = data(gambler);
        takesIn(stand, gambler);
        stand.owner.close();
        BlockPos a = stand.main.offset(1, 1, 1), b = stand.main.offset(-1, 0, 0);
        String text = command.startsWith("fill") ? command.formatted(at(b), at(a)) : command.formatted(at(a));
        run(stand.level, new ArrayList<>(), stand.main, text);
        StallStaff.tick();
        check(stand.stall() == null, "the shop is still there");
        one(stand, text);
        Gambler out = outside(stand).getFirst();
        check(stand.level.noCollision(out), "he is stuck at " + out.position());
        StallStaffTests.sameData(data(out), before, text);
        same(out.ticksLeft(), ALL, "his time after that");
    }

    private static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    // ---------------------------------------------------------------- 5: who can do what to him

    private static void monsters(Stand stand) {
        Gambler gambler = gambler(stand);
        Villager villager = stand.villager(VillagerProfession.FARMER, 1);
        Difficulty difficulty = stand.level.getDifficulty();
        stand.level.getServer().setDifficulty(Difficulty.NORMAL, true);
        try {
            for (EntityType<?> type : List.of(EntityType.ZOMBIE, EntityType.HUSK, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.EVOKER, EntityType.VEX, EntityType.WITHER, EntityType.WARDEN)) {
                Mob monster = (Mob) type.create(stand.level);
                stand.put(monster, 3, 2);
                if (type != EntityType.WARDEN) check(TargetingConditions.forCombat().ignoreLineOfSight().test(monster, villager), type + " does not see a villager, this proves nothing");
                check(!TargetingConditions.forCombat().ignoreLineOfSight().test(monster, gambler), type + " looks at him");
                monster.setTarget(gambler);
                check(monster.getTarget() != gambler, type + " attacks him");
                monster.discard();
            }
        } finally {
            stand.level.getServer().setDifficulty(difficulty, true);
        }
        float health = gambler.getHealth();
        check(gambler.hurt(stand.level.damageSources().playerAttack(stand.owner.player()), 3) && gambler.getHealth() < health, "nobody can hurt him");
        gambler.getInventory().addItem(new ItemStack(Items.BREAD, 5));
        gambler.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.CLOCK));
        gambler.setGuaranteedDrop(net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        gambler.invulnerableTime = 0;
        gambler.hurt(stand.level.damageSources().lava(), 1000);
        check(gambler.isDeadOrDying(), "he cannot die");
        for (int i = 0; i < 30 && !gambler.isRemoved(); i++) gambler.tick();
        check(gambler.isRemoved(), "he is dead and still there");
        check(StallTests.dropped(stand.level, stand.main).isEmpty(), "he drops " + StallTests.dropped(stand.level, stand.main));
    }

    private static void despawn(Stand stand) {
        Gambler gambler = gambler(stand);
        Difficulty difficulty = stand.level.getDifficulty();
        try {
            for (Difficulty one : Difficulty.values()) {
                stand.level.getServer().setDifficulty(one, true);
                for (int i = 0; i < 5000; i++) {
                    gambler.setNoActionTime(100_000);
                    gambler.checkDespawn();
                }
                check(!gambler.isRemoved(), "gone on " + one);
            }
        } finally {
            stand.level.getServer().setDifficulty(difficulty, true);
        }
        // Mods against too many creatures ask one of these
        check(gambler.requiresCustomPersistence() && !gambler.removeWhenFarAway(1e9) && gambler.getType().getCategory() == EntityType.VILLAGER.getCategory(), "he looks like somebody nobody needs");
    }

    // ---------------------------------------------------------------- 6: goods

    private static void goods(Stand stand) {
        TraderFiles.apply(stand.level.getServer());
        Gambler gambler = gambler(stand);
        List<String> goods = gambler.getOffers().stream().map(offer -> Mystery.isSoldBy(offer) ? offer.getResult().get(Mystery.DATA).goods() : "something else").toList();
        same(goods, List.of("tradescope:tool", "tradescope:ranged"), "what he sells on his way");
        StringBuilder all = new StringBuilder();
        for (int level = 2; level <= 5; level++) {
            Gambler other = Gambler.of(stand.level, him(), level);
            List<String> now = other.getOffers().stream().map(offer -> offer.getResult().get(Mystery.DATA).goods().replace("tradescope:", "")).toList();
            all.append(level).append(now.subList(Math.min(now.size(), (int) other.getOffers().stream().filter(offer -> !OfferMark.of(offer).pool().equals("" + other.traderLevel())).count()), now.size()));
        }
        same(all.toString(), MysteryTests.isRpg() ? RPG : "2[weapon]3[armor]4[book]5[treasure]", "what he learns with each level");
        Bot customer = stand.scene.bot();
        customer.set(9, new ItemStack(Items.EMERALD, 64));
        gambler.setPos(customer.player().position().add(1, 0, 0));
        check(customer.open(gambler), "his window does not open");
        int uses = gambler.getOffers().getFirst().getUses();
        same(customer.trade(Deals.line(customer, 0, 1)), com.drehverschluss.tradescope.trade.TradeReason.OK, "buying");
        same(gambler.getOffers().getFirst().getUses(), uses + 1, "bought");
        same(gambler.getVillagerXp(), 0, "he learns nothing on his way");
        customer.close();
        // His own file is no news for anybody. Those of the tests are.
        int files = TraderFiles.apply(stand.level.getServer()).files(), used = ((Map<?, ?>) Mods.get(TraderFiles.class, "active")).size();
        check(TraderFiles.file(Gambler.ID) != null, "his file is not used");
        same(files, used - 1, "files somebody has written, of " + used);
    }

    // ---------------------------------------------------------------- 7: when and where he comes

    private static final String RPG = "2[one_handed, two_handed, staff, shield]3[magic_armor, melee_armor, archery_armor]4[book, jewelry]5[treasure]";

    private static GamblerSpawner fresh(Stand stand) {
        return (GamblerSpawner) Mods.call(GamblerSpawner.class, "load", new CompoundTag(), stand.level.registryAccess());
    }

    private static List<Gambler> everywhere(ServerLevel level) {
        List<Gambler> all = new ArrayList<>();
        level.getEntities(Gambler.type, one -> true).forEach(all::add);
        return all;
    }

    /** 1000 days with a player in the overworld, every single tick of them. More of them hold up the server for so long that it is late with everything afterwards. */
    private static void never(Stand stand) {
        MinecraftServer server = stand.level.getServer();
        same(ServerConfig.PRESET.get(), ServerConfig.Preset.VANILLA, "preset");
        var spawning = stand.level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING); // off in all tests
        boolean usual = spawning.get();
        spawning.set(true, server);
        check(!stand.level.getPlayers(player -> player.isAlive() && !player.isSpectator()).isEmpty(), "nobody is there, this proves nothing");
        int before = everywhere(stand.level).size();
        long start = System.nanoTime();
        for (int i = 0; i < 1000 * GamblerSpawner.EVERY; i++) GamblerSpawner.tick(server);
        spawning.set(usual, server);
        same(everywhere(stand.level).size(), before, "gamblers after 1000 days");
        check(((Map<?, ?>) Mods.get(GamblerSpawner.of(server), "states")).isEmpty(), "something is counted");
        TestMod.LOG.info("[INFO] gambler7: 1000 days with the usual settings, nobody came ({} ms)", (System.nanoTime() - start) / 1_000_000);
    }

    private static void often(Stand stand) {
        int days = 10_000, longest = 12;
        double[] expected = new double[longest + 2];
        double none = 1, mean = 0;
        for (int gap = 1; gap < 200; gap++) {
            double chance = Math.min(50, 10 + 5 * (gap - 1)) / 100.0;
            expected[Math.min(gap, longest + 1)] += none * chance;
            mean += gap * none * chance;
            none *= 1 - chance;
        }
        ServerConfig.GAMBLER.set(ServerConfig.Extra.ON);
        GamblerSpawner spawner = fresh(stand);
        OwnTrader him = him();
        Object appears = Mods.call(him, "appearsNow"), attempt = method("attempt"), due = method("isDue");
        RandomSource random = RandomSource.create(20261228);
        int[] seen = new int[longest + 2];
        int came = 0, attempts = 0;
        long last = 0, all = (long) days * ALL_DAY, least = Long.MAX_VALUE, first = 0;
        try {
            for (long tick = 1; tick <= all; tick++) { // every single one, with a player there
                if (!(boolean) ((java.lang.reflect.Method) due).invoke(spawner, Gambler.ID, appears)) continue;
                attempts++;
                if (!(boolean) ((java.lang.reflect.Method) attempt).invoke(spawner, him, random, (BooleanSupplier) () -> true)) continue;
                came++;
                if (first == 0) first = tick;
                long gap = tick - last, nth = (gap - PAUSE) / GamblerSpawner.EVERY + 1;
                check(gap >= PAUSE && (gap - PAUSE) % GamblerSpawner.EVERY == 0, "he came after " + gap + " ticks");
                least = Math.min(least, gap);
                seen[(int) Math.min(nth, longest + 1)]++;
                last = tick;
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        double minutes = 120 + (mean - 1) * 20, wanted = days * 20 / minutes;
        TestMod.LOG.info("[INFO] gambler7: {} days of 20 minutes, {} attempts, came {} times, expected {}, every {} minutes, expected {}, never sooner than after {} minutes, the first one after {}", days, attempts, came, Math.round(wanted), round(last / 1200.0 / came),
            round(minutes), least / 1200, first / 1200);
        same(least, (long) PAUSE, "the shortest time between two");
        for (int i = 1; i <= longest + 1; i++) {
            double should = expected[i] * came, most = 4 * Math.sqrt(came * expected[i] * (1 - expected[i])) + 1;
            TestMod.LOG.info("[INFO] gambler7: attempt {}{}: {} times, expected {}", i, i > longest ? " or later" : "", seen[i], round(should));
            check(Math.abs(seen[i] - should) <= most, "attempt " + i + ": " + seen[i] + " times instead of " + should);
        }
        check(Math.abs(came - wanted) < 4 * Math.sqrt(wanted), "came " + came + " times instead of " + wanted);
        // The first attempt of a world is exactly after two hours, and without a pause after 20 minutes
        for (int pause : new int[] {120, 0}) {
            ServerConfig.GAMBLER_PAUSE.set(pause);
            spawner = fresh(stand);
            int ticks = 1;
            while (!(boolean) Mods.call(spawner, "isDue", Gambler.ID, Mods.call(him, "appearsNow"))) ticks++;
            same(ticks, pause == 0 ? GamblerSpawner.EVERY : PAUSE, "ticks until the first attempt with a pause of " + pause);
            ticks = 1;
            while (!(boolean) Mods.call(spawner, "isDue", Gambler.ID, Mods.call(him, "appearsNow"))) ticks++;
            same(ticks, GamblerSpawner.EVERY, "ticks until the second one");
        }
        ServerConfig.GAMBLER_PAUSE.set(120);
        // Without a place it is an attempt that has failed, whatever the dice say
        spawner = fresh(stand);
        for (int i = 0; i < 30; i++) check(!(boolean) Mods.call(spawner, "attempt", him, random, (BooleanSupplier) () -> false), "he came without a place");
        same(spawner.failures(Gambler.ID), 30, "attempts");
        same(Mods.call(appears, "after", 30), 50, "it never gets more likely than this");
    }

    private static final int PAUSE = 144_000, ALL_DAY = 24_000;

    /** For the test that asks many million times. */
    private static java.lang.reflect.Method method(String name) {
        for (var method : GamblerSpawner.class.getDeclaredMethods()) if (method.getName().equals(name)) {
            method.setAccessible(true);
            return method;
        }
        throw new IllegalStateException(name);
    }

    private static double round(double number) {
        return Math.round(number * 100) / 100.0;
    }

    private static Gambler comes(Stand stand) {
        return comes(stand, stand.owner);
    }

    private static Gambler comes(Stand stand, Bot player) {
        return (Gambler) Mods.call(GamblerSpawner.class, "comesTo", stand.level, player.player(), him());
    }

    private static boolean isGood(Stand stand, BlockPos pos) {
        return (boolean) Mods.call(GamblerSpawner.class, "isGood", stand.level, pos);
    }

    private static void where(Stand stand) {
        BlockPos spot = stand.main.offset(6, 0, 0);
        for (BlockPos pos : BlockPos.betweenClosed(spot.offset(-1, 0, -1), spot.offset(1, 3, 1))) stand.level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        stand.level.setBlockAndUpdate(spot.below(), Blocks.STONE.defaultBlockState());
        check(isGood(stand, spot), "not on firm ground");
        for (var block : List.of(Blocks.WATER, Blocks.LAVA, Blocks.OAK_LEAVES, Blocks.AIR)) {
            stand.level.setBlock(spot.below(), block.defaultBlockState(), 2);
            check(!isGood(stand, spot), "he comes on " + block);
        }
        stand.level.setBlock(spot.below(), Blocks.STONE.defaultBlockState(), 2);
        stand.level.setBlock(spot, Blocks.WATER.defaultBlockState(), 2);
        check(!isGood(stand, spot), "he comes into water");
        stand.level.setBlock(spot, Blocks.AIR.defaultBlockState(), 2);
        stand.level.setBlock(spot.above(), Blocks.STONE.defaultBlockState(), 2);
        check(!isGood(stand, spot), "there is no room for his head");
        stand.level.setBlock(spot.above(), Blocks.AIR.defaultBlockState(), 2);
        check(!isGood(stand, stand.main), "he comes into a shop");
        stand.level.setBlock(spot, Blocks.POPPY.defaultBlockState(), 2);
        for (int y = 1; y < 12; y++) stand.level.setBlock(spot.above(y), Blocks.AIR.defaultBlockState(), 2);
        for (var plant : List.of(Blocks.POPPY, Blocks.SHORT_GRASS, Blocks.AIR)) { // a meadow is as good as bare ground
            stand.level.setBlock(spot, plant.defaultBlockState(), 18);
            BlockPos ground = (BlockPos) Mods.call(GamblerSpawner.class, "ground", stand.level, spot);
            check(ground.equals(spot) && isGood(stand, ground), "with " + plant + " he would stand at " + ground + " and not at " + spot);
        }
        stand.level.setBlock(spot, Blocks.AIR.defaultBlockState(), 2);

        AwayTests.around(stand.level, stand.main);
        ServerConfig.GAMBLER.set(ServerConfig.Extra.ON);
        int came = 0;
        for (int i = 0; i < 60; i++) {
            Gambler gambler = comes(stand);
            if (gambler == null) continue;
            came++;
            BlockPos here = gambler.blockPosition(), player = stand.owner.player().blockPosition();
            check(Math.abs(here.getX() - player.getX()) <= 48 && Math.abs(here.getZ() - player.getZ()) <= 48, "too far away: " + here + " from " + player);
            check(stand.level.noCollision(gambler) && stand.level.getFluidState(here).isEmpty() && !stand.level.getBlockState(here.below()).isAir(), "he stands badly at " + here);
            check(comes(stand) == null, "a second one while the first one is around");
            same(gambler.ticksLeft(), ALL, "his time");
            gambler.discard();
        }
        check(came > 20, "he only found a place " + came + " times");
        // One in a chunk nobody has loaded counts as well. Not one that is farther than 256 blocks from everywhere he could come to.
        Map<UUID, Object> places = places(stand);
        BlockPos player = stand.owner.player().blockPosition();
        BlockPos unknown = java.util.stream.Stream.of(player.offset(180, 0, 0), player.offset(-180, 0, 0), player.offset(0, 0, 180), player.offset(0, 0, -180)).filter(place -> !stand.level.areEntitiesLoaded(ChunkPos.asLong(place))).findFirst().orElse(null);
        if (unknown == null) TestMod.LOG.warn("[INFO] gambler7: every chunk around is loaded by other tests, one part is left out");
        else {
            places.put(UUID.randomUUID(), seen(unknown)); // at most 233 blocks from every place he could come to
            for (int i = 0; i < 20; i++) check(comes(stand) == null, "a second one near somebody who is not loaded");
        }
        places.clear();
        places.put(UUID.randomUUID(), seen(player.offset(400, 0, 0)));
        check(java.util.stream.IntStream.range(0, 20).anyMatch(i -> comes(stand) != null), "somebody far away keeps him from coming");
        outsideAll(stand);
        // Never saved before a crash: nobody waits for him for ever
        places.clear();
        places.put(UUID.randomUUID(), seen(stand.main));
        check(java.util.stream.IntStream.range(0, 20).anyMatch(i -> comes(stand) != null), "somebody who does not exist keeps him from coming");
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, Object> places(Stand stand) {
        return (Map<UUID, Object>) Mods.get(GamblerSpawner.of(stand.level.getServer()), "places");
    }

    private static Object seen(BlockPos place) {
        return Mods.create("com.drehverschluss.tradescope.gambler.GamblerSpawner$Seen", Gambler.ID, place);
    }

    private static void outsideAll(Stand stand) {
        everywhere(stand.level).forEach(Entity::discard);
    }

    private static void counts(Stand stand) {
        MinecraftServer server = stand.level.getServer();
        ServerConfig.GAMBLER.set(ServerConfig.Extra.ON);
        GamblerSpawner spawner = GamblerSpawner.of(server);
        var spawning = stand.level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING);
        boolean usual = spawning.get();
        spawning.set(true, server);
        for (int i = 0; i < 100; i++) GamblerSpawner.tick(server);
        same(waited(spawner), 100, "ticks with a player");
        long day = stand.level.getDayTime();
        stand.level.setDayTime(day + 240_000);
        GamblerSpawner.tick(server);
        same(waited(spawner), 101, "the clock does not matter");
        stand.level.setDayTime(day);
        spawning.set(false, server);
        GamblerSpawner.tick(server);
        spawning.set(true, server);
        same(waited(spawner), 101, "without spawning");
        CompoundTag tag = spawner.save(new CompoundTag(), stand.level.registryAccess());
        same(tag.getCompound("kinds").getCompound("tradescope:gambler").getInt("waited"), 101, "saved");
        GamblerSpawner again = (GamblerSpawner) Mods.call(GamblerSpawner.class, "load", tag, stand.level.registryAccess());
        check(waited(again) == 101 && (boolean) Mods.get(state(again), "resting"), "loaded again");
        for (Bot bot : stand.scene.bots) if (bot.online()) bot.disconnect();
        if (stand.level.players().isEmpty()) {
            for (int i = 0; i < 100; i++) GamblerSpawner.tick(server);
            same(waited(spawner), 101, "without anybody");
        }
        spawning.set(usual, server);
        ServerConfig.GAMBLER.set(ServerConfig.Extra.AUTOMATIC);
        ServerConfig.PRESET.set(ServerConfig.Preset.RPG);
        check(com.drehverschluss.tradescope.platform.Services.CONFIG.gamblerAppears(), "not with the preset rpg");
        ServerConfig.GAMBLER.set(ServerConfig.Extra.OFF);
        check(!com.drehverschluss.tradescope.platform.Services.CONFIG.gamblerAppears(), "off does not count");
        ServerConfig.PRESET.set(ServerConfig.Preset.VANILLA);
    }

    private static void claims(Stand stand) {
        ServerConfig.USE_FTB_CHUNKS.set(true);
        ServerConfig.GAMBLER.set(ServerConfig.Extra.ON);
        AwayTests.around(stand.level, stand.main);
        Bot landlord = stand.scene.bot();
        ChunkPos middle = new ChunkPos(stand.owner.player().blockPosition());
        List<ChunkPos> all = new ArrayList<>();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) all.add(new ChunkPos(middle.x + x, middle.z + z));
        check(java.util.stream.IntStream.range(0, 20).anyMatch(i -> comes(stand) != null), "he does not come at all, this proves nothing");
        outsideAll(stand);
        try {
            LandTests.claim(landlord.player(), all.toArray(ChunkPos[]::new));
            onClaims(stand, landlord);
        } finally {
            Object chunks = Mods.call(Mods.type("dev.ftb.mods.ftbchunks.data.ClaimedChunkManagerImpl"), "getInstance");
            for (Object chunk : List.copyOf((java.util.Collection<?>) Mods.call(chunks, "getAllClaimedChunks"))) Mods.call(chunk, "unclaim", landlord.player().createCommandSourceStack(), false);
        }
    }

    private static void onClaims(Stand stand, Bot landlord) {
        for (int i = 0; i < 40; i++) check(comes(stand) == null, "he comes to the land of somebody else");
        Object own = java.util.stream.IntStream.range(0, 20).mapToObj(i -> (Object) comes(stand, landlord)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        check(own != null, "not to the owner of the land either");
    }

    // ---------------------------------------------------------------- 9: not where one is already

    private static final int FAR = 256;

    /** He comes every time if he may. */
    private static void sure() {
        ServerConfig.GAMBLER.set(ServerConfig.Extra.ON);
        ServerConfig.GAMBLER_CHANCE.set(100);
        ServerConfig.GAMBLER_MOST_CHANCE.set(100);
    }

    private static double apart(BlockPos one, BlockPos other) {
        return Math.hypot(one.getX() - other.getX(), one.getZ() - other.getZ());
    }

    /** Somewhere on the ground of the test world, with everything around loaded. */
    private static void goTo(Stand stand, Bot bot, BlockPos place) {
        AwayTests.around(stand.level, place);
        BlockPos ground = stand.level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, place);
        bot.player().teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
    }

    private static void nearShop(Stand stand) {
        sure();
        ownShop(stand);
        try {
            GamblerSpawner spawner = GamblerSpawner.of(stand.level.getServer());
            tryOften(stand, stand.owner);
            check(everywhere(stand.level).size() == 1, "an empty shop keeps him from coming");
            outsideAll(stand);
            takesIn(stand, gambler(stand));
            stand.owner.close();
            places(stand).clear();
            ServerConfig.GAMBLER_CHANCE.set(10);
            setState(spawner, "failures", 2);
            for (int i = 0; i < 50; i++) attempt(stand, stand.owner);
            check(everywhere(stand.level).isEmpty(), "a second one comes");
            same(spawner.failures(Gambler.ID), 2, "attempts nobody could have");
            same((boolean) Mods.get(state(spawner), "resting"), false, "the next one is after 20 minutes again");
            // Both count: where the player is, and where he would come out
            sure();
            Bot away = stand.scene.bot();
            goTo(stand, away, stand.main.offset(FAR + 20, 0, 0));
            int came = 0;
            for (int i = 0; i < 80; i++) {
                attempt(stand, away);
                for (Gambler gambler : everywhere(stand.level)) {
                    came++;
                    check(apart(gambler.blockPosition(), stand.main) >= FAR, "he came only " + apart(gambler.blockPosition(), stand.main) + " blocks away from the shop");
                }
                outsideAll(stand);
            }
            check(came > 10, "he came only " + came + " times to somebody who is far away");
            goTo(stand, away, stand.main.offset(FAR - 3, 0, 0));
            for (int i = 0; i < 20; i++) attempt(stand, away);
            check(everywhere(stand.level).isEmpty(), "he comes to a player who is too near");
            // The setting
            ServerConfig.GAMBLER_DISTANCE.set(100);
            tryOften(stand, away);
            same(everywhere(stand.level).size(), 1, "with 100 blocks");
            outsideAll(stand);
            ServerConfig.GAMBLER_DISTANCE.set(0);
            tryOften(stand, stand.owner);
            same(everywhere(stand.level).size(), 1, "with 0 blocks");
            outsideAll(stand);
            ServerConfig.GAMBLER_DISTANCE.set(FAR);
            // Whoever may use commands always gets one
            run(stand.level, new ArrayList<>(), stand.main.offset(5, 0, 5), "tradescope gambler spawn");
            same(everywhere(stand.level).size(), 1, "with the command");
        } finally {
            ServerConfig.GAMBLER_MOST_CHANCE.set(50);
        }
    }

    /** The shop of one player never keeps another one, who is far away, from getting one. */
    private static void twoPlayers(Stand stand) {
        sure();
        ownShop(stand);
        try {
            takesIn(stand, gambler(stand));
            stand.owner.close();
            places(stand).clear();
            Bot other = stand.scene.bot();
            goTo(stand, other, stand.main.offset(0, 0, 3 * FAR));
            GamblerSpawner spawner = GamblerSpawner.of(stand.level.getServer());
            int came = 0;
            for (int i = 0; i < 60; i++) {
                attempt(stand, stand.owner, other);
                List<Gambler> now = everywhere(stand.level);
                check(now.size() <= 1, now.size() + " at once");
                if (now.isEmpty()) continue; // no good place in all 20 tries
                came++;
                check(apart(now.getFirst().blockPosition(), other.player().blockPosition()) < 70, "he came to the wrong player");
                same(spawner.failures(Gambler.ID), 0, "attempts since then");
                check((boolean) Mods.get(state(spawner), "resting"), "no pause after he came");
                if (came == 1) { // now one is near both of them, one in a shop and one on his way
                    setState(spawner, "failures", 1);
                    for (int more = 0; more < 20; more++) attempt(stand, stand.owner, other);
                    same(everywhere(stand.level).size(), 1, "with one near each of them");
                    same(spawner.failures(Gambler.ID), 1, "attempts nobody could have");
                }
                outsideAll(stand);
            }
            check(came >= 15, "he came only " + came + " of 60 times although the other player is far away");
        } finally {
            ServerConfig.GAMBLER_MOST_CHANCE.set(50);
        }
    }

    private static boolean isNear(Stand stand) {
        return (boolean) Mods.call(GamblerSpawner.class, "isAnotherNear", stand.level, stand.main.offset(30, 0, 0), FAR, Gambler.ID);
    }

    /** Whatever empties the shop: in the same moment it does not count any more. */
    private static void noLonger(Stand stand) {
        StallList list = StallList.of(stand.level.getServer());
        Map<?, ?> own = (Map<?, ?>) Mods.get(list, "own");
        for (String how : List.of("dismissed", "setblock", "cleared")) {
            if (stand.stall() == null) com.drehverschluss.tradescope.stall.Stalls.place(stand.level, stand.main, net.minecraft.core.Direction.NORTH, StallData.NEW.withOwner(stand.owner.player().getGameProfile()));
            ownShop(stand);
            check(!isNear(stand) && own.isEmpty(), "an empty shop counts before it was " + how);
            takesIn(stand, gambler(stand));
            check(isNear(stand) && own.size() == 1, "his shop does not count");
            stand.owner.close();
            switch (how) {
                case "dismissed" -> dismisses(stand);
                case "setblock" -> run(stand.level, new ArrayList<>(), stand.main, "setblock " + at(stand.main.above()) + " stone");
                default -> done(Clearing.clear(stand.stall()), "clearing");
            }
            stand.owner.close();
            StallStaff.tick();
            outside(stand).forEach(Entity::discard);
            check(!isNear(stand) && own.isEmpty(), "it still counts after it was " + how + ": " + own);
        }
        // An entry without a shop, as a crash could leave it, is found out as soon as somebody looks
        @SuppressWarnings("unchecked")
        Map<Object, Object> wrong = (Map<Object, Object>) own;
        wrong.put(net.minecraft.core.GlobalPos.of(stand.level.dimension(), stand.main), Gambler.ID);
        check(!isNear(stand) && own.isEmpty(), "a shop that is not there counts");
    }

    /** The shop is far from every player and really unloaded, and the server has forgotten everything but its files. */
    private static void unloadedShop(net.minecraft.gametest.framework.GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        BlockPos main = new BlockPos(400_007, 100, 40_007);
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-9, -4, -9), main.offset(9, 8, 9))) level.setBlock(pos, pos.getY() == 99 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        var stall = com.drehverschluss.tradescope.stall.Stalls.place(level, main, net.minecraft.core.Direction.NORTH, StallData.NEW.withForm(Gambler.ID).withOwner(new com.mojang.authlib.GameProfile(new UUID(7, 77), "Owner")));
        Gambler gambler = Gambler.of(level, him(), 3);
        Mods.call(stall, "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall, Mods.call(StallWorker.class, "data", gambler), Gambler.ID, false));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!level.isLoaded(main), "the shop is still loaded")).thenExecute(() -> {
            StallList list = StallList.of(server);
            CompoundTag saved = list.save(new CompoundTag(), level.registryAccess());
            StallList again = (StallList) Mods.call(StallList.class, "load", saved, level.registryAccess());
            for (StallList one : List.of(list, again)) {
                check(one.isOwnNear(level, main.offset(200, 0, 100), FAR, Gambler.ID), "a shop that is not loaded does not count");
                check(!one.isOwnNear(level, main.offset(200, 0, 200), FAR, Gambler.ID), "283 blocks are too near");
                check(!one.isOwnNear(level, main, FAR, ResourceLocation.parse("tradescope_tests:hunter")), "it counts for others as well");
                check(!one.isOwnNear(server.getLevel(net.minecraft.world.level.Level.NETHER), main, FAR, Gambler.ID), "it counts in the nether");
            }
            check(!level.isLoaded(main), "asking loads the shop");
        }).thenExecute(() -> level.setChunkForced(main.getX() >> 4, main.getZ() >> 4, true)).thenWaitUntil(() -> helper.assertTrue(level.isLoaded(main) && level.getBlockEntity(main) != null, "not loaded again")).thenExecute(() -> {
            try {
                check(StallList.of(server).isOwnNear(level, main, FAR, Gambler.ID), "loaded again it does not count");
                StallTests.sweep(level, main);
                level.getEntitiesOfClass(Gambler.class, new AABB(main).inflate(24)).forEach(Entity::discard);
                check(!StallList.of(server).isOwnNear(level, main, FAR, Gambler.ID), "it counts although it is gone");
            } finally {
                level.setChunkForced(main.getX() >> 4, main.getZ() >> 4, false);
                clearSpawner(server);
                ClearingTests.forgetAll(server);
            }
            TestMod.LOG.info("[OK] gambler9_shop_that_is_not_loaded");
        }).thenSucceed();
    }

    // ---------------------------------------------------------------- 10: how somebody gets his shop

    private static java.util.Optional<ItemStack> craft(Stand stand, ItemStack shop) {
        ItemStack w = new ItemStack(Items.PURPLE_WOOL), g = new ItemStack(Items.GOLD_INGOT), b = new ItemStack(Items.BONE_BLOCK), e = new ItemStack(Items.EMERALD_BLOCK);
        var grid = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, List.of(w, w, w, g, shop, g, b, e, b));
        return stand.level.getServer().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, stand.level).map(recipe -> recipe.value().assemble(grid, stand.level.registryAccess()));
    }

    private static boolean isInBook(Stand stand) {
        return stand.owner.player().getRecipeBook().contains(ShopRecipe.ID);
    }

    private static void recipe(Stand stand) {
        ServerConfig.GAMBLER.set(ServerConfig.Extra.ON);
        ShopRecipe.tick(stand.level.getServer());
        try {
            var owner = stand.owner.player().getGameProfile();
            for (StallData data : List.of(StallData.NEW, StallData.NEW.withOwner(owner))) {
                ItemStack made = craft(stand, com.drehverschluss.tradescope.stall.Stalls.toItem(data)).orElse(ItemStack.EMPTY);
                check(ItemStack.matches(made, GamblerShop.item()), "out of " + data + " comes " + made + " " + made.getComponentsPatch());
            }
            check(craft(stand, new ItemStack(com.drehverschluss.tradescope.stall.Stalls.item)).isPresent(), "a shop out of the recipe book of the game is refused");
            Map<String, StallData> worth = Map.of("a level", StallData.NEW.withTier(2), "another form", StallData.NEW.withForm(ResourceLocation.parse("tradescope:fletcher")), "his own shop", StallData.NEW.withForm(Gambler.ID),
                "a skin", StallData.NEW.withSkin(java.util.Optional.of(ResourceLocation.parse("tradescope:wither"))), "light", StallData.NEW.withLight(StallData.Light.ON));
            worth.forEach((what, data) -> check(craft(stand, com.drehverschluss.tradescope.stall.Stalls.toItem(data)).isEmpty(), what + " would be lost"));
            ItemStack progress = com.drehverschluss.tradescope.stall.Stalls.toItem(StallData.NEW);
            progress.set(com.drehverschluss.tradescope.stall.StallProgress.COMPONENT, new com.drehverschluss.tradescope.stall.StallProgress(1, 7));
            check(craft(stand, progress).isEmpty(), "experience would be lost");
            check(craft(stand, new ItemStack(Items.STONE)).isEmpty(), "out of stone");
            // Placed it is his shop, empty and new
            for (int i = 0; i < 3 && stand.stall() != null; i++) StallTests.sweep(stand.level, stand.main);
            StallData made = com.drehverschluss.tradescope.stall.StallItem.data(GamblerShop.item());
            check(made.form().equals(Gambler.ID) && made.tier() == 1 && made.keeper() == StallData.Keeper.NOBODY, "the item is " + made);
        } finally {
            ServerConfig.GAMBLER.set(ServerConfig.Extra.AUTOMATIC);
            ShopRecipe.tick(stand.level.getServer());
        }
    }

    private static boolean isThere(MinecraftServer server) {
        return server.getRecipeManager().byKey(ShopRecipe.ID).isPresent();
    }

    private static void recipeSetting(Stand stand) {
        MinecraftServer server = stand.level.getServer();
        check(!isThere(server), "there is a recipe although he never comes");
        int all = server.getRecipeManager().getRecipes().size();
        stand.owner.player().getInventory().add(new ItemStack(com.drehverschluss.tradescope.stall.Stalls.item));
        stand.owner.player().inventoryMenu.broadcastChanges();
        net.minecraft.advancements.CriteriaTriggers.INVENTORY_CHANGED.trigger(stand.owner.player(), stand.owner.player().getInventory(), new ItemStack(com.drehverschluss.tradescope.stall.Stalls.item));
        check(!isInBook(stand), "it is in the recipe book");
        try {
            for (int i = 0; i < 2; i++) {
                ServerConfig.GAMBLER.set(ServerConfig.Extra.ON);
                ShopRecipe.tick(server);
                check(isThere(server) && server.getRecipeManager().getRecipes().size() == all + 1, "no recipe after turning him on");
                check(isInBook(stand), "whoever has had a shop does not get it in the book");
                Bot joins = stand.scene.bot();
                check(Mods.loaded("quark") || !joins.player().getRecipeBook().contains(ShopRecipe.ID), "somebody who has never had a shop has it in the book"); // Quark gives everybody every recipe
                joins.disconnect();
                ServerConfig.GAMBLER.set(ServerConfig.Extra.OFF);
                ShopRecipe.tick(server);
                check(!isThere(server) && server.getRecipeManager().getRecipes().size() == all && !isInBook(stand), "it stays after turning him off");
            }
            // /reload reads everything again, whatever the setting is
            for (var setting : List.of(ServerConfig.Extra.ON, ServerConfig.Extra.OFF)) {
                ServerConfig.GAMBLER.set(setting);
                var known = Mods.get(ShopRecipe.class, "known");
                List<net.minecraft.world.item.crafting.RecipeHolder<?>> read = new ArrayList<>(server.getRecipeManager().getRecipes());
                read.removeIf(one -> one.id().equals(ShopRecipe.ID));
                read.add((net.minecraft.world.item.crafting.RecipeHolder<?>) known);
                server.getRecipeManager().replaceRecipes(read);
                ShopRecipe.reloaded(server);
                same(isThere(server), setting == ServerConfig.Extra.ON, "after a reload with " + setting);
            }
        } finally {
            ServerConfig.GAMBLER.set(ServerConfig.Extra.AUTOMATIC);
            ShopRecipe.tick(server);
        }
        check(!isThere(server), "it stays");
    }

    // ---------------------------------------------------------------- 11: in his shop he gets better

    private static void pays(Bot bot) {
        for (int slot = 9; slot < 13; slot++) bot.set(slot, new ItemStack(Items.EMERALD, 64));
    }

    private static void levels(Stand stand) {
        ownShop(stand);
        // On his way he has only what he had, and learns nothing
        Gambler gambler = gambler(stand);
        Mods.set(gambler, Gambler.class, "experience", 9);
        pays(stand.owner);
        gambler.setPos(stand.owner.player().position().add(1, 0, 0));
        check(stand.owner.open(gambler), "his window does not open");
        same(stand.owner.trade(Deals.line(stand.owner, 0, 1)), TradeReason.OK, "buying on his way");
        stand.owner.close();
        ticks(gambler, 100);
        check(gambler.traderLevel() == 1 && gambler.getVillagerXp() == 9 && gambler.getOffers().size() == 2, "he learns on his way: " + gambler.traderLevel() + " " + gambler.getVillagerXp());
        same(gambler.getOffers().getFirst().getUses(), 1, "he refills on his way");
        beside(stand, gambler);
        takesIn(stand, gambler);
        for (int level = 1; level < 5; level++) {
            Gambler inside = inside(stand);
            Mods.set(inside, Gambler.class, "experience", net.minecraft.world.entity.npc.VillagerData.getMaxXpPerLevel(level) - 1);
            int offers = inside.getOffers().size();
            pays(stand.owner);
            stand.open(stand.owner);
            int last = offers - 1; // the best one he has
            same(stand.owner.trade(Deals.line(stand.owner, last, 1)), TradeReason.OK, "buying on level " + level);
            check(inside.getVillagerXp() >= net.minecraft.world.entity.npc.VillagerData.getMaxXpPerLevel(level), "no experience for a trade of the owner");
            stand.tick(100);
            same(inside.traderLevel(), level, "he learns while somebody trades");
            stand.owner.close();
            stand.tick(39);
            same(inside.traderLevel(), level, "too early");
            stand.tick(1);
            same(inside.traderLevel(), level + 1, "level");
            check(inside.getOffers().size() > offers, "nothing new on level " + (level + 1));
            same(stand.stall().look().data().tier(), level + 1, "the shop has not grown");
            same(stand.stall().look().data().keeper(), StallData.Keeper.VILLAGER, "who is shown");
            stand.owner.player().getInventory().clearContent();
        }
        Gambler master = inside(stand);
        same(master.getOffers().getLast().getResult().get(Mystery.DATA).goods(), "tradescope:treasure", "the last thing he learns");
        same(master.getOffers().getLast().getMaxUses(), 1, "so many he has");
        same(master.getOffers().getLast().getCostA().getCount(), 40, "its price");
        CompoundTag before = data(master);
        Gambler out = dismisses(stand);
        StallStaffTests.sameData(data(out), before, "outside again");
        // He goes out right after the trade: he takes the level along
        Gambler young = gambler(stand);
        out.discard();
        Mods.set(young, Gambler.class, "experience", 9);
        takesIn(stand, young);
        pays(stand.owner);
        stand.open(stand.owner);
        same(stand.owner.trade(Deals.line(stand.owner, 0, 1)), TradeReason.OK, "buying");
        stand.owner.close();
        same(dismisses(stand).traderLevel(), 2, "the level he had earned");
    }

    private static void stock(Stand stand) {
        ownShop(stand);
        Gambler gambler = gambler(stand);
        gambler.getOffers().forEach(offer -> { while (!offer.isOutOfStock()) offer.increaseUses(); });
        ticks(gambler, 100);
        check(gambler.getOffers().stream().allMatch(net.minecraft.world.item.trading.MerchantOffer::isOutOfStock) && !gambler.canRestock(), "he refills on his way");
        takesIn(stand, gambler);
        long day = stand.level.getDayTime();
        try {
            stand.level.setDayTime(24_000L * 80 + 18_000);
            stand.tick(30);
            check(inside(stand).getOffers().getFirst().isOutOfStock(), "he works at night");
            stand.level.setDayTime(24_000L * 81 + 3000);
            Mods.set(inside(stand), Gambler.class, "restocked", stand.level.getGameTime()); // or everything is half a day ago once the tests have run for ten minutes
            check(inside(stand).restock(), "he does not refill in the morning");
            check(inside(stand).getOffers().stream().allMatch(offer -> offer.getUses() == 0), "not everything is there again");
            inside(stand).getOffers().getFirst().increaseUses();
            check(!inside(stand).restock(), "again at once");
        } finally {
            stand.level.setDayTime(day);
        }
        // The files and the window know that nothing of him is for dice
        check(!(boolean) Mods.call(StallStaff.class, "canBeReplaced", stand.stall()), "somebody else can take his place");
    }

    private static void hired(Stand stand) {
        Bot operator = (Bot) Mods.call(StallStaffTests.class, "operator", stand);
        operator.player().setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        try {
            for (int tier = 1; tier <= 5; tier++) {
                stand.stall().setData(StallData.NEW.withForm(Gambler.ID).withTier(tier).withOwner(stand.owner.player().getGameProfile()));
                stand.openPage(operator);
                check(operator.client.stall.hires(), "there is no button");
                done(stand.rested(operator).stall(Action.HIRE, 0, -1, 0), "hiring on level " + tier);
                Gambler gambler = inside(stand);
                same(gambler.traderLevel(), tier, "his level");
                same(stand.stall().look().data().tier(), tier, "the shop shows");
                same(gambler.getOffers().stream().map(offer -> OfferMark.of(offer).pool()).distinct().count(), (long) tier, "levels he has goods of");
                stand.open(stand.owner);
                same(stand.owner.offers().size(), gambler.getOffers().size(), "offers for everybody");
                stand.owner.close();
                stand.openPage(operator);
                done(stand.rested(operator).stall(Action.DISMISS, 0, -1, 0), "dismissing");
                same(outside(stand).getFirst().traderLevel(), tier, "outside");
                outsideAll(stand);
            }
        } finally {
            Mods.call(StallStaffTests.class, "noOperator", stand, operator);
        }
        stand.openPage(stand.owner);
        refused(stand.rested(stand.owner).stall(Action.HIRE, 0, -1, 0), "answer.operators_only", "the owner without rights");
    }

    /** He always has what stands in his file, and keeps the stock of whatever is still there. */
    private static void fileChanges(Stand stand) {
        java.nio.file.Path file = com.drehverschluss.tradescope.platform.Services.PLATFORM.configFolder().resolve("tradescope/traders/tradescope_gambler.json");
        MinecraftServer server = stand.level.getServer();
        ownShop(stand);
        Gambler gambler = gambler(stand);
        gambler.getOffers().getFirst().increaseUses();
        takesIn(stand, gambler);
        stand.open(stand.owner);
        try {
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Files.writeString(file, "{\"trader\":\"tradescope:gambler\",\"levels\":{\"1\":{\"sells\":[{\"mystery\":\"tradescope:tool\"},{\"item\":\"minecraft:clock\",\"price\":3}]},\"2\":{\"sells\":[{\"mystery\":\"tradescope:book\"}]}}}");
            TraderFiles.apply(server);
            var offers = inside(stand).getOffers();
            check(offers.size() == 2 && offers.get(1).getResult().is(Items.CLOCK) && offers.getFirst().getUses() == 1, "he does not follow his file: " + offers.size());
            stand.owner.read();
            same(stand.owner.offers().size(), 2, "the open window");
            check(stand.owner.offers().get(1).getResult().is(Items.CLOCK), "the open window shows something else");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        } finally {
            try {
                java.nio.file.Files.deleteIfExists(file);
            } catch (java.io.IOException e) {
                TestMod.LOG.warn("Cannot delete {}", file);
            }
            stand.owner.close();
            TraderFiles.apply(server);
        }
        check(inside(stand).getOffers().stream().allMatch(Mystery::isSoldBy), "something of the old file is left");
    }

    // ---------------------------------------------------------------- 12: one amount for all of them

    private static void beside(Stand stand, Gambler gambler) {
        gambler.setPos(stand.main.getX() + 3.5, stand.main.getY(), stand.main.getZ() + 0.5);
    }

    private static int left(Bot bot, int offer) {
        return (int) Mods.call(LimitTests.class, "left", bot, offer);
    }

    private static void oneLimit(Stand stand) {
        ownShop(stand);
        Bot one = stand.owner, two = stand.scene.bot();
        Gambler first = gambler(stand);
        first.setPos(one.player().position().add(1, 0, 0));
        pays(one);
        LimitTests.open(one, first);
        same(left(one, 0) + " " + left(one, 1), "3 3", "a day, without a factor");
        same(one.trade(Deals.line(one, 0, 2)), TradeReason.OK, "two tools");
        same(left(one, 0) + " " + left(one, 1), "1 3", "afterwards");
        one.close();
        // Another one, somewhere else
        Gambler second = gambler(stand);
        second.setPos(one.player().position().add(-1, 0, 0));
        LimitTests.open(one, second);
        same(left(one, 0), 1, "at another one");
        one.close();
        two.player().setPos(one.player().position());
        LimitTests.open(two, second);
        same(left(two, 0), 3, "another player");
        two.close();
        // In a shop, dismissed, and in the shop again
        beside(stand, first);
        takesInOne(stand, first);
        pays(one);
        stand.open(one);
        same(left(one, 0), 1, "in his shop");
        same(one.trade(Deals.line(one, 0, 1)), TradeReason.OK, "the last one");
        same(one.trade(Deals.line(one, 0, 1)) == TradeReason.OK, false, "one more than that");
        one.close();
        stand.openPage(one);
        Gambler out = dismissesOne(stand, first.getUUID());
        out.setPos(one.player().position().add(1, 0, 0));
        LimitTests.open(one, out);
        same(left(one, 0) + " " + left(one, 1), "0 3", "dismissed");
        one.close();
        out.discard();
        // Even a new shop with a new one
        beside(stand, second);
        takesIn(stand, second);
        stand.open(one);
        same(left(one, 0), 0, "a new one in the shop");
        one.close();
        LimitTests.sunrise(stand.scene);
        stand.open(one);
        same(left(one, 0), 3, "after sunrise");
        one.close();
        check(LimitTests.villages(stand.level.getServer()).isEmpty(), "he founds a village");
    }

    // ---------------------------------------------------------------- 13: traders of a pack

    private static final ResourceLocation HUNTER = ResourceLocation.parse("tradescope_tests:hunter");

    private static Gambler hunter(Stand stand) {
        Gambler hunter = Gambler.of(stand.level, OwnTraders.get(HUNTER), 1);
        stand.put(hunter, 3, 0);
        hunter.setNoAi(true);
        return hunter;
    }

    private static void ownTrader(Stand stand) {
        Gambler hunter = hunter(stand);
        same(hunter.getName().getString(), "Hunter", "his name");
        same(hunter.minutesLeft(), 30, "his time");
        same(hunter.getOffers().size(), 3, "his offers");
        // An egg, a command, and a restart
        List<Component> heard = new ArrayList<>();
        run(stand.level, heard, stand.main.offset(5, 0, 5), "tradescope traders spawn tradescope_tests:hunter");
        same(outside(stand).stream().filter(one -> one.kind().equals(HUNTER)).count(), 2L, "with the command: " + heard);
        outsideAll(stand);
        ItemStack egg = com.drehverschluss.tradescope.gambler.GamblerCommand.egg(OwnTraders.get(HUNTER));
        var out = ((net.minecraft.world.item.SpawnEggItem) egg.getItem()).getType(egg).spawn(stand.level, egg, stand.owner.player(), stand.main.offset(4, 0, 0), net.minecraft.world.entity.MobSpawnType.SPAWN_EGG, false, false);
        check(out instanceof Gambler one && one.kind().equals(HUNTER) && one.look().clothes().orElseThrow().equals(HUNTER) && one.getOffers().size() == 3 && !one.hasCustomName(), "out of the egg comes " + out);
        out.discard();
        run(stand.level, heard, stand.main, "tradescope traders");
        check(heard.toString().contains("tradescope_tests:hunter") && heard.toString().contains("tradescope:gambler") && heard.toString().contains("gambler.never"), "the list: " + heard);
        // Into any shop but the one of the gambler, which takes the look of his own one
        hunter = hunter(stand);
        ownShop(stand);
        stand.openPage(stand.owner);
        refused(stand.takeIn(stand.owner, hunter), "answer.own_figure", "into the shop of the gambler");
        same(refusal(stand, hunter), "not there", "in the list of that shop");
        stand.owner.close();
        stand.stall().setData(stand.stall().look().data().withForm(StallData.MARKET));
        CompoundTag before = data(hunter);
        takesIn(stand, hunter);
        StallData shown = stand.stall().look().data();
        check(shown.form().equals(ResourceLocation.parse("tradescope:fletcher")) && shown.keeper() == StallData.Keeper.VILLAGER && shown.tier() == 1, "his shop shows " + shown);
        StallStaffTests.restart(stand);
        StallStaffTests.sameData(data(inside(stand)), before, "after a restart");
        // He buys as well
        Mods.set(inside(stand), Gambler.class, "experience", 9);
        Bot customer = stand.scene.bot();
        customer.set(9, new ItemStack(Items.ROTTEN_FLESH, 48));
        customer.set(10, new ItemStack(Items.EMERALD, 5));
        stand.open(customer);
        same(customer.trade(Deals.line(customer, 0, 1)), TradeReason.OK, "arrows");
        same(LimitTests.count(customer, Items.ARROW), 16, "arrows he got");
        same(customer.trade(Deals.line(customer, 1, 2, new com.drehverschluss.tradescope.trade.SlotUse(9, 48, new ItemStack(Items.ROTTEN_FLESH)))), TradeReason.OK, "selling to him");
        same(LimitTests.count(customer, Items.ROTTEN_FLESH) + " " + LimitTests.count(customer, Items.EMERALD), "0 6", "what is left");
        customer.close();
        stand.tick(40);
        check(inside(stand).traderLevel() == 2 && inside(stand).getOffers().size() == 5 && stand.stall().look().data().tier() == 2, "he does not get better");
        Gambler back = dismisses(stand);
        check(back.kind().equals(HUNTER) && back.traderLevel() == 2 && back.minutesLeft() == 30, "he came out as " + back.kind());
        same(stand.stall().look().data().form(), StallData.MARKET, "the empty shop");
    }

    /** The pack is gone: he waits for it, wherever he is, and nobody loses anything. */
    @SuppressWarnings("unchecked")
    private static void fileGone(Stand stand) {
        Map<ResourceLocation, OwnTrader> all = OwnTraders.all();
        MinecraftServer server = stand.level.getServer();
        Gambler inShop = hunter(stand), outside = hunter(stand);
        inShop.getOffers().getFirst().increaseUses();
        CompoundTag before = data(inShop);
        takesInOne(stand, inShop);
        CompoundTag walks = data(outside);
        try {
            Mods.set(null, OwnTraders.class, "all", Map.of(Gambler.ID, him()));
            TraderFiles.apply(server);
            StallStaffTests.restart(stand);
            check(stand.stall().worker() != null, "he is gone");
            StallStaffTests.sameData(data(inside(stand)), before, "in the shop without his file");
            stand.tick(3 * ALL);
            StallStaffTests.sameData(data(inside(stand)), before, "and a long time later");
            Bot customer = stand.scene.bot();
            stand.open(customer);
            check(!(customer.player().containerMenu instanceof StallWorkerMenu), "he trades without his file");
            customer.close();
            ticks(outside, 2 * ALL);
            check(!outside.isRemoved(), "he goes away without his file");
            CompoundTag saved = outside.saveWithoutId(new CompoundTag());
            Gambler again = Gambler.type.create(stand.level);
            again.load(saved);
            for (String key : List.of("Offers", "Kind", "Look", "Level", "Xp")) same(data(again).get(key), walks.get(key), key + " loaded without his file");
            check(!customer.open(outside), "he trades on his way without his file");
            stand.openPage(stand.owner);
            Gambler out = dismissesOne(stand, inShop.getUUID());
            StallStaffTests.sameData(data(out), before, "dismissed without his file");
            Component problem = stand.takeIn(stand.owner, out);
            check(problem != null, "he can be taken in without his file");
        } finally {
            Mods.set(null, OwnTraders.class, "all", all);
            TraderFiles.apply(server);
        }
        same(outside.getOffers().size(), 3, "his offers when the file is back");
        ticks(outside, 30 * MINUTE);
        check(outside.isRemoved(), "he does not go on when the file is back");
    }

    private static void takesInOne(Stand stand, Gambler gambler) {
        stand.openPage(stand.owner);
        done(stand.takeIn(stand.owner, gambler), "taking in");
        stand.owner.close();
    }

    private static Gambler dismissesOne(Stand stand, UUID who) {
        done(stand.rested(stand.owner).stall(Action.DISMISS, 0, -1, 0), "dismissing");
        return outside(stand).stream().filter(one -> one.getUUID().equals(who)).findFirst().orElseThrow();
    }

    private static void mistakes(Stand stand) {
        MinecraftServer server = stand.level.getServer();
        Map<String, String> files = Map.of(
            "{\"shop\":\"tradescope:nowhere\"}", "there is no shop",
            "{\"shop\":\"tradescope:wither\"}", "there is no shop",
            "{\"profession\":\"minecraft:hunter\"}", "there is no profession",
            "{\"clothes\":\"A b\"}", "clothes: expected a name",
            "{\"stay\":0}", "stay: expected a whole number",
            "{\"appears\":true}", "he never comes by himself",
            "{\"appears\":{\"chance\":101,\"often\":1}}", "appears.often: unknown setting",
            "{\"colour\":1}", "colour: unknown setting",
            "[]", "expected { ... }");
        files.forEach((text, problem) -> {
            List<String> problems = new ArrayList<>();
            Object trader = Mods.call(OwnTraders.class, "read", server, HUNTER, com.google.gson.JsonParser.parseString(text), "file", problems);
            check(problems.stream().anyMatch(one -> one.contains(problem)), text + " says " + problems);
            check(text.equals("[]") == (trader == null), text + " gives " + trader);
        });
        List<String> problems = new ArrayList<>();
        for (String name : List.of("minecraft:farmer", "minecraft:pig")) check(Mods.call(OwnTraders.class, "read", server, ResourceLocation.parse(name), com.google.gson.JsonParser.parseString("{}"), "file", problems) == null, name + " is somebody else");
        same(problems.size(), 2, "names that are taken");
        check(Mods.call(OwnTraders.class, "read", server, HUNTER, com.google.gson.JsonParser.parseString("{\"requires\":\"nobody_has_this_mod\"}"), "file", problems) == null && problems.size() == 2, "a mod that is not there is no mistake");
        check(OwnTraders.apply(server).isEmpty(), "problems with the files that are there");
        // The example somebody copies out of docs/own-trader: without a mistake, and the same hunter as the one of these tests
        java.nio.file.Path docs = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("../../../docs/own-trader").normalize();
        try {
            problems.clear();
            var example = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(docs.resolve("data/mypack/tradescope/custom_traders/hunter.json")));
            OwnTrader hunter = (OwnTrader) Mods.call(OwnTraders.class, "read", server, ResourceLocation.parse("mypack:hunter"), example, "example", problems);
            same(problems, List.of(), "problems with the example");
            check(hunter.appears() != null && hunter.stay() == 30 && hunter.shop().equals(ResourceLocation.parse("tradescope:fletcher")) && java.nio.file.Files.exists(docs.resolve("assets/mypack/textures/entity/trader/" + hunter.look().clothes().orElseThrow().getPath() + ".png")), "the example is " + hunter);
            var sells = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(docs.resolve("data/mypack/tradescope/traders/hunter.json")).replace("mypack:hunter", HUNTER.toString()));
            same(sells, TraderFiles.file(HUNTER).raw(), "what he sells");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // ---------------------------------------------------------------- 14: whoever lives counts, in every state

    private static boolean isNear(Stand stand, BlockPos place) {
        return (boolean) Mods.call(GamblerSpawner.class, "isAnotherNear", stand.level, place, FAR, Gambler.ID);
    }

    private static void thereInEveryState(Stand stand) {
        BlockPos near = stand.main.offset(200, 0, 0);
        check(!isNear(stand, near), "somebody is there before");
        List<EntityType<?>> seats = new ArrayList<>(List.of(EntityType.BOAT, EntityType.CHEST_BOAT, EntityType.MINECART));
        if (Mods.loaded("create")) seats.add(BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("create:seat")));
        Gambler walks = gambler(stand);
        check(isNear(stand, near), "on foot, in the very first tick");
        ticks(walks, 500);
        check(isNear(stand, near), "on foot, later");
        walks.discard();
        check(!isNear(stand, near), "he was taken away and still counts");
        for (EntityType<?> type : seats) {
            Gambler sits = gambler(stand);
            Entity seat = type.create(stand.level);
            stand.put(seat, 3, 0);
            check(sits.startRiding(seat, true), "he does not sit in " + type);
            for (int i = 0; i < 300; i++) sits.rideTick();
            check(isNear(stand, near), "in " + type);
            sits.stopRiding();
            sits.discard();
            seat.discard();
        }
        Gambler trades = gambler(stand);
        Bot customer = stand.scene.bot();
        check(customer.open(trades), "his window does not open");
        ticks(trades, 300);
        check(isNear(stand, near), "while somebody trades with him");
        customer.close();
        trades.discard();
        // The boat goes a long way, and the place goes with it
        Gambler travels = gambler(stand);
        Entity boat = EntityType.BOAT.create(stand.level);
        stand.put(boat, 3, 0);
        travels.startRiding(boat, true);
        BlockPos there = stand.main.offset(0, 0, 4 * FAR);
        AwayTests.around(stand.level, there);
        boat.setPos(there.getX() + 0.5, there.getY(), there.getZ() + 0.5);
        travels.tickCount = 1; // the world counts, and that says when he tells where he is
        travels.rideTick();
        travels.tickCount = 1;
        travels.rideTick();
        check(isNear(stand, there.offset(200, 0, 0)) && !isNear(stand, near), "the place does not go with him");
        travels.stopRiding();
        boat.discard();
        // Dead: not in the moment he falls over any more
        travels.hurt(stand.level.damageSources().lava(), 1000);
        check(travels.isDeadOrDying() && !travels.isRemoved() && !isNear(stand, there), "he is dead and still counts");
        travels.discard();
        // Moved on
        Gambler leaves = gambler(stand);
        left(leaves, 1);
        ticks(leaves, 1);
        check(leaves.isRemoved() && !isNear(stand, near), "he has moved on and still counts");
        // Another dimension, and back
        Gambler far = gambler(stand);
        ServerLevel nether = stand.level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        nether.setChunkForced(0, 0, true);
        try {
            nether.getChunk(0, 0);
            Entity gone = far.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(nether, new net.minecraft.world.phys.Vec3(8, 100, 8), net.minecraft.world.phys.Vec3.ZERO, 0, 0, net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING));
            check(gone instanceof Gambler && gone.level() == nether, "he does not go");
            check(!isNear(stand, near) && places(stand).isEmpty(), "he is in the nether and still counts");
            Entity back = gone.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(stand.level, net.minecraft.world.phys.Vec3.atBottomCenterOf(stand.main.offset(3, 0, 0)), net.minecraft.world.phys.Vec3.ZERO, 0, 0, net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING));
            check(back != null && isNear(stand, near), "he is back and does not count");
            // A restart: only the files are left. And a crash that has lost the list, but not him
            CompoundTag saved = GamblerSpawner.of(stand.level.getServer()).save(new CompoundTag(), stand.level.registryAccess());
            GamblerSpawner again = (GamblerSpawner) Mods.call(GamblerSpawner.class, "load", saved, stand.level.registryAccess());
            same(((Map<?, ?>) Mods.get(again, "places")).size(), 1, "known after a restart");
            places(stand).clear();
            join(stand.level, back);
            check(isNear(stand, near), "read from his chunk after a crash he does not count");
            back.discard();
            // The other way round: the list knows somebody the world has never saved
            places(stand).put(UUID.randomUUID(), seen(stand.main));
            check(!isNear(stand, near), "somebody who does not exist counts");
        } finally {
            nether.setChunkForced(0, 0, false);
        }
    }

    /** Alone in a chunk nobody has loaded, sitting in a boat. */
    private static void unloadedOne(net.minecraft.gametest.framework.GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos place = new BlockPos(420_007, 100, 40_007);
        for (BlockPos pos : BlockPos.betweenClosed(place.offset(-3, -1, -3), place.offset(3, 3, 3))) level.setBlock(pos, pos.getY() == 99 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        level.setChunkForced(place.getX() >> 4, place.getZ() >> 4, true);
        Entity[] both = new Entity[2];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(place), "not ready")).thenExecute(() -> {
            both[0] = EntityType.BOAT.create(level);
            both[1] = Gambler.type.create(level);
            for (Entity one : both) {
                one.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(place));
                level.addFreshEntity(one);
            }
            check(both[1].startRiding(both[0], true), "he does not sit");
            left((Gambler) both[1], 30_000);
        }).thenIdle(5).thenExecute(() -> level.setChunkForced(place.getX() >> 4, place.getZ() >> 4, false)).thenWaitUntil(() -> helper.assertTrue(!level.isLoaded(place) && level.getEntity(both[1].getUUID()) == null, "still loaded")).thenExecute(() -> {
            check((boolean) Mods.call(GamblerSpawner.class, "isAnotherNear", level, place.offset(200, 0, 0), FAR, Gambler.ID), "nobody has loaded him, so he does not count");
            check(!level.isLoaded(place), "asking loads him");
        }).thenIdle(200).thenExecute(() -> level.setChunkForced(place.getX() >> 4, place.getZ() >> 4, true)).thenWaitUntil(() -> helper.assertTrue(level.getEntity(both[1].getUUID()) != null, "not loaded again")).thenExecute(() -> {
            Gambler again = (Gambler) level.getEntity(both[1].getUUID());
            try {
                check(again.isPassenger() && again.ticksLeft() == 30_000, "his time went on while nobody was there: " + again.ticksLeft());
                again.discard();
                check(!(boolean) Mods.call(GamblerSpawner.class, "isAnotherNear", level, place, FAR, Gambler.ID), "he is gone and still counts");
            } finally {
                level.getEntitiesOfClass(net.minecraft.world.entity.vehicle.Boat.class, new AABB(place).inflate(9)).forEach(Entity::discard);
                level.setChunkForced(place.getX() >> 4, place.getZ() >> 4, false);
                clearSpawner(level.getServer());
            }
            TestMod.LOG.info("[OK] gambler14_there_although_not_loaded");
        }).thenSucceed();
    }

    // ---------------------------------------------------------------- 15: a boat is no place to keep him for ever

    private static final int PARKED = 180 * MINUTE;

    private static void sit(Gambler gambler, int ticks) {
        for (int i = 0; i < ticks && !gambler.isRemoved(); i++) gambler.rideTick();
    }

    private static Entity seat(Stand stand, EntityType<?> type, Gambler gambler) {
        Entity seat = type.create(stand.level);
        seat.setPos(gambler.position());
        stand.level.addFreshEntity(seat);
        check(gambler.startRiding(seat, true), "he does not sit in " + type);
        return seat;
    }

    /** A journey can take hours. Only whoever parks him loses him. */
    private static void sitsTooLong(Stand stand) {
        same(ServerConfig.GAMBLER_BOAT.getDefault(), 180, "minutes");
        // Ten hours on the water: every now and then the boat is somewhere else
        Gambler gambler = gambler(stand);
        left(gambler, 50);
        Entity boat = seat(stand, EntityType.BOAT, gambler);
        for (int i = 0; i < 20; i++) {
            sit(gambler, PARKED / 6);
            boat.setPos(stand.main.getX() + 3.5 + (i % 2 == 0 ? 70 : 0), stand.main.getY(), stand.main.getZ() + 0.5);
        }
        check(!gambler.isRemoved() && gambler.ticksLeft() == 50, "his time goes on while he travels: " + gambler.ticksLeft());
        gambler.stopRiding();
        boat.discard();
        // Parked, on one seat after the other, with a break and a restart: together it is three hours
        List<EntityType<?>> seats = new ArrayList<>(List.of(EntityType.BOAT, EntityType.MINECART, EntityType.CHEST_BOAT));
        if (Mods.loaded("create")) seats.add(BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("create:seat")));
        beside(stand, gambler);
        ownShop(stand);
        takesIn(stand, gambler);
        gambler = dismisses(stand);
        same(gambler.ticksLeft(), ALL, "after his shop");
        left(gambler, 50);
        for (EntityType<?> type : seats) {
            Entity seat = seat(stand, type, gambler);
            sit(gambler, PARKED / seats.size());
            gambler.stopRiding();
            seat.discard();
            gambler.load(gambler.saveWithoutId(new CompoundTag()));
        }
        same(gambler.ticksLeft(), 50, "after three hours at the same place");
        boat = seat(stand, EntityType.BOAT, gambler);
        sit(gambler, 30);
        same(gambler.ticksLeft(), 20, "parked for longer than that his time goes on");
        // The journey goes on: he waits at once, and all of the three hours begin again. 60 blocks are none
        boat.setPos(boat.getX() + 60, boat.getY(), boat.getZ());
        sit(gambler, 2);
        same(gambler.ticksLeft(), 18, "60 blocks farther");
        boat.setPos(boat.getX() + 10, boat.getY(), boat.getZ());
        sit(gambler, 1);
        int before = gambler.ticksLeft();
        sit(gambler, PARKED - 2);
        check(before >= 17 && gambler.ticksLeft() == before, "70 blocks farther: " + before + " " + gambler.ticksLeft());
        sit(gambler, 40);
        check(gambler.isRemoved() && boat.getPassengers().isEmpty() && !boat.isRemoved(), "he stays for ever in the parked boat");
        boat.discard();
        // The setting
        ServerConfig.GAMBLER_BOAT.set(0);
        try {
            Gambler other = gambler(stand);
            left(other, 50);
            boat = seat(stand, EntityType.BOAT, other);
            sit(other, 3 * PARKED);
            check(!other.isRemoved() && other.ticksLeft() == 50, "with 0 he does not always wait");
            boat.discard();
        } finally {
            ServerConfig.GAMBLER_BOAT.set(180);
        }
    }

    /** On his way he has only what he brought along: with limits as well, for everybody together, and tomorrow too. */
    private static void fixedStock(Stand stand) {
        Bot one = stand.owner, two = stand.scene.bot();
        Gambler gambler = gambler(stand);
        gambler.setPos(one.player().position().add(1, 0, 0));
        two.player().setPos(one.player().position());
        pays(one);
        pays(two);
        LimitTests.open(one, gambler);
        same(one.trade(Deals.line(one, 0, 2)), TradeReason.OK, "two tools");
        one.close();
        check(two.open(gambler), "it does not open for the second player: " + gambler + " " + gambler.getTradingPlayer() + " " + gambler.getOffers().size() + " " + two.item(0) + " " + two.player().containerMenu);
        same(left(two, 0) + " " + left(two, 1), "1 3", "what is left for the next one");
        check(two.trade(Deals.line(two, 0, 2)) != TradeReason.OK, "more than he has");
        same(two.trade(Deals.line(two, 0, 1)), TradeReason.OK, "the last one");
        same(left(two, 0), 0, "now");
        two.close();
        LimitTests.sunrise(stand.scene);
        beside(stand, gambler); // where he was he stands inside of a block
        ticks(gambler, 300);
        gambler.setPos(one.player().position().add(1, 0, 0));
        for (Bot bot : List.of(one, two)) {
            if (bot.player().containerMenu != bot.player().inventoryMenu) bot.close();
            check(bot.open(gambler), "it does not open on the next day: " + gambler + " " + gambler.getTradingPlayer() + " " + gambler.getOffers().size() + " " + bot.item(0) + " " + bot.player().containerMenu);
            same(left(bot, 0) + " " + left(bot, 1), "0 3", "the next day");
            check(bot.trade(Deals.line(bot, 0, 1)) != TradeReason.OK, "he has got new ones");
            // The window of the game goes by the same rule
            bot.player().containerMenu.getSlot(0).set(new ItemStack(Items.EMERALD, 64));
            check(bot.player().containerMenu.getSlot(2).getItem().isEmpty() || !bot.player().containerMenu.getSlot(2).getItem().get(Mystery.DATA).goods().equals("tradescope:tool"), "the window of the game still has one");
            bot.player().containerMenu.getSlot(0).set(ItemStack.EMPTY);
            bot.close();
        }
        // A shop refills him, and there every player has an own amount again
        ownShop(stand);
        gambler.setPos(stand.main.getX() + 3.5, stand.main.getY(), stand.main.getZ() + 0.5);
        takesIn(stand, gambler);
        stand.open(one);
        same(left(one, 0), 3, "in his shop on a new day");
        one.close();
    }

    // ---------------------------------------------------------------- 16: never an item

    private static void neverAnItem(Stand stand) {
        check(Gambler.type.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, ResourceLocation.parse("c:capturing_not_supported"))), "the tag");
        if (!Mods.loaded("easy_villagers")) return;
        Gambler gambler = gambler(stand);
        Villager villager = stand.villager(VillagerProfession.FARMER, 1);
        stand.owner.player().getInventory().clearContent();
        for (Entity one : List.of(gambler, villager)) {
            one.setPos(stand.owner.player().position().add(1, 0, 0));
            Object message = Mods.create("de.maxhenkel.easyvillagers.net.MessagePickUpVillager", one.getUUID());
            Object context = java.lang.reflect.Proxy.newProxyInstance(getClass(stand), new Class<?>[] {net.neoforged.neoforge.network.handling.IPayloadContext.class}, (proxy, method, args) -> method.getName().equals("player") ? stand.owner.player() : null);
            Mods.call(message, "executeServerSide", context);
        }
        check(villager.isRemoved() && stand.owner.item(0).is(Mods.item("easy_villagers:villager")), "a villager cannot be picked up, this proves nothing");
        check(!gambler.isRemoved() && LimitTests.count(stand.owner, Mods.item("easy_villagers:villager")) == 1, "he is an item now");
        // With such an item in the hand on his shop: nobody gets in, and the item stays
        ownShop(stand);
        ItemStack item = stand.owner.item(0).copy();
        stand.owner.player().getInventory().selected = 0;
        Mods.call(StallStaffTests.class, "click", stand, stand.owner, item);
        check(stand.stall().worker() == null && stand.owner.item(0).is(item.getItem()), "his shop takes a villager out of an item");
        stand.owner.close();
        // The blocks of the mod only take its items
        for (String name : List.of("trader", "auto_trader", "farmer", "breeder", "converter", "iron_farm", "incubator")) check(!gambler.isRemoved() && BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse("easy_villagers:" + name)), "there is no block " + name);
    }

    private static ClassLoader getClass(Stand stand) {
        return stand.getClass().getClassLoader();
    }

    // ---------------------------------------------------------------- 17: the best he has, and his file

    /** Everything the other kinds have but books, with better chances. */
    private static void treasure(Stand stand) {
        var goods = com.drehverschluss.tradescope.mystery.MysteryFiles.find("tradescope:treasure");
        same(goods.price() + " " + goods.limit(), "40 1", "price and stock");
        var content = (com.drehverschluss.tradescope.mystery.MysteryGoods.Content.Items) goods.content();
        java.util.Set<net.minecraft.world.item.Item> all = new java.util.HashSet<>(), others = new java.util.HashSet<>();
        content.pot().tiers().values().forEach(tier -> tier.forEach(one -> all.add(one.thing().item().value())));
        com.drehverschluss.tradescope.mystery.MysteryFiles.templates().forEach((id, other) -> {
            if (!id.equals(ResourceLocation.parse("tradescope:treasure")) && id.getNamespace().equals("tradescope") && other.content() instanceof com.drehverschluss.tradescope.mystery.MysteryGoods.Content.Items items)
                items.pot().tiers().values().forEach(tier -> tier.forEach(one -> others.add(one.thing().item().value())));
        });
        others.removeAll(all);
        // The shield is put into its kind by hand, and what one kind leaves out as too simple is not in here, also if another kind has it
        check(others.stream().allMatch(item -> item == Items.SHIELD || BuiltInRegistries.ITEM.getKey(item).getPath().matches("(wooden|stone)_.*")), "missing in it: " + others);
        check(!all.contains(Items.ENCHANTED_BOOK) && all.contains(Items.TRIDENT) && all.contains(Items.DIAMOND_PICKAXE) && all.contains(Items.NETHERITE_HELMET), "what is in it");
        var odds = goods.odds();
        same(java.util.stream.IntStream.rangeClosed(1, 7).mapToObj(tier -> odds.share(tier).toString()).collect(java.util.stream.Collectors.joining(" ")), MysteryTests.RARITY ? "0 0 387/500 1/5 1/50 1/200 1/1000" : "0 0 149/200 1/4 1/200 0 0", "chances");
        same(odds.enchanted() + " " + odds.affixes(), "1 3/5", "enchanted and affixes");
        same(odds.power().toString(), new com.drehverschluss.tradescope.mystery.Power(com.drehverschluss.tradescope.mystery.Power.Mode.WORLD_TIER, 0, 2).toString(), "power level");
        int rolls = Integer.getInteger("tradescope.rolls", 100_000), enchanted = 0, plain = 0;
        Map<Integer, Integer> tiers = new java.util.TreeMap<>();
        RandomSource random = com.drehverschluss.tradescope.mystery.MysteryDice.of(4711, new UUID(0, 1), "treasure", 0);
        for (int i = 0; i < rolls; i++) {
            var find = com.drehverschluss.tradescope.mystery.MysteryDice.open(goods, random, stand.level, null);
            tiers.merge(find.tier(), 1, Integer::sum);
            if (MysteryTests.AFFIXES ? find.affixes() : find.stack().isEnchanted()) enchanted++;
            else if (!find.stack().isEnchantable()) plain++;
        }
        content.pot().shares(odds).forEach((tier, share) -> MysteryTests.near("treasure, tier " + tier, tiers.getOrDefault(tier, 0), share, rolls));
        if (!MysteryTests.AFFIXES) check(enchanted + plain >= (MysteryTests.isRpg() ? 0.99 : 1) * rolls, "not always enchanted: " + (enchanted + plain)); // for a few things of the RPG Series there is no enchantment on these levels
        if (!MysteryTests.isRpg()) same(plain, 0, "items nobody can enchant");
        TestMod.LOG.info("[INFO] treasure: {} of {} {}, {} that nobody can enchant", enchanted, rolls, MysteryTests.AFFIXES ? "with affixes" : "enchanted", plain);
    }

    private static void editor(Stand stand) {
        Files.use(stand.scene);
        Bot bot = stand.scene.bot();
        bot.player().setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        Gambler gambler = gambler(stand);
        gambler.setPos(bot.player().position().add(1, 0, 0));
        check(bot.open(gambler) && bot.client.answers.getLast().editor(), "no button for the editor");
        var result = bot.editor(com.drehverschluss.tradescope.network.EditorRequest.Action.OPEN, "");
        same(result.kind().toString(), "OPENED", "opened " + result.message());
        var draft = new com.drehverschluss.tradescope.client.editor.Draft(result.file().orElseThrow(), stand.level.registryAccess());
        same(draft.pools().size(), 5, "levels");
        check(!draft.isChanged() && draft.unfinished() == null, "changed before anybody did anything: " + draft.unfinished());
        same(draft.trader().getString(), "Gambler", "his name in the editor");
        draft.pools().getFirst().entries(false).getFirst().setPrice(11);
        check(draft.isChanged(), "another price is no change");
        var saved = bot.save(draft.base(), false, draft.write().toString());
        same(saved.kind().toString(), "SAVED", "saved " + saved.message());
        same(gambler.getOffers().getFirst().getCostA().getCount(), 11, "the new price");
        String file = Files.all().values().iterator().next();
        for (String part : List.of("unless", "tradescope:one_handed", "tradescope:treasure", "\"5\"")) check(file.contains(part), part + " is lost in " + file);
        bot.close();
        // Exporting: his file is in use, so nothing is written over it. Without it a copy of the one out of the mod.
        var again = com.drehverschluss.tradescope.trader.TraderExport.write(bot.player(), Gambler.ID);
        same(again.outcome().toString(), "HAS_FILE", "over his own file");
        Files.use(stand.scene);
        TraderFiles.apply(stand.level.getServer());
        same(gambler.getOffers().getFirst().getCostA().getCount(), 10, "without the file");
        var written = com.drehverschluss.tradescope.trader.TraderExport.write(bot.player(), Gambler.ID);
        same(written.outcome().toString(), "WRITTEN", "a copy of his file");
        TraderFiles.apply(stand.level.getServer());
        same(gambler.getOffers().size(), 2, "with the copy");
        check(TraderFiles.file(Gambler.ID).source().startsWith("config/"), "the copy is not used");
    }

    // ---------------------------------------------------------------- 8: the command

    private static void command(Stand stand) {
        List<Component> heard = new ArrayList<>();
        BlockPos here = stand.main.offset(5, 0, 5);
        run(stand.level, heard, here, "tradescope gambler spawn");
        check(heard.toString().contains("tradescope.gambler.came"), "the command says " + heard);
        same(outside(stand).size(), 1, "gamblers");
        check(outside(stand).getFirst().blockPosition().closerThan(here, 9), "he came somewhere else");
        heard.clear();
        setState(GamblerSpawner.of(stand.level.getServer()), "failures", 3);
        run(stand.level, heard, here, "tradescope gambler");
        check(heard.toString().contains("gambler.attempts'") && heard.toString().contains("3") && heard.toString().contains("gambler.off"), "turned off: " + heard);
        heard.clear();
        ServerConfig.GAMBLER.set(ServerConfig.Extra.ON);
        run(stand.level, heard, here, "tradescope gambler");
        check(heard.toString().contains("gambler.next") && heard.toString().contains("25"), "turned on: " + heard);
        same(BuiltInRegistries.ENTITY_TYPE.getKey(Gambler.type), ResourceLocation.parse("tradescope:gambler"), "his name");
    }

    /** The gambler is off on this server. An operator lets him come all the same, for a fixed place: he stays there and learns. Clients hear when that changes. */
    private static void turnedOff(Stand stand) {
        MinecraftServer server = stand.level.getServer();
        ServerConfig.GAMBLER.set(ServerConfig.Extra.OFF);
        com.drehverschluss.tradescope.gambler.ShopRecipe.tick(server);
        check(!com.drehverschluss.tradescope.platform.Services.CONFIG.gamblerAppears() && server.getRecipeManager().byKey(com.drehverschluss.tradescope.gambler.ShopRecipe.ID).isEmpty(), "he is still on");
        List<Component> heard = new ArrayList<>();
        run(stand.level, heard, stand.main.offset(5, 0, 5), "tradescope traders egg tradescope:gambler " + stand.owner.player().getScoreboardName());
        check(stand.owner.player().getInventory().items.stream().anyMatch(stack -> stack.is(com.drehverschluss.tradescope.gambler.GamblerCommand.egg)), "no egg for an operator: " + heard);
        run(stand.level, heard, stand.main.offset(5, 0, 5), "tradescope gambler spawn");
        same(outside(stand).size(), 1, "gamblers");
        Gambler gambler = outside(stand).getFirst();
        gambler.setNoAi(true);
        ownShop(stand);
        beside(stand, gambler);
        takesIn(stand, gambler);
        left(inside(stand), 5);
        Mods.set(inside(stand), Gambler.class, "experience", net.minecraft.world.entity.npc.VillagerData.getMaxXpPerLevel(1) - 1);
        pays(stand.owner);
        stand.open(stand.owner);
        same(stand.owner.trade(Deals.line(stand.owner, 0, 1)), TradeReason.OK, "a trade");
        stand.owner.close();
        stand.tick(200);
        check(stand.stall().worker() != null && inside(stand).traderLevel() == 2, "he does not stay and learn although he is turned off");
        // What clients hear: only when it changes, and whoever joins later
        List<Boolean> news = new ArrayList<>();
        stand.owner.read();
        stand.owner.wire = packet -> { if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket payload && payload.payload() instanceof com.drehverschluss.tradescope.network.GamblerNews now) news.add(now.comes()); };
        for (ServerConfig.Extra now : new ServerConfig.Extra[] {ServerConfig.Extra.ON, ServerConfig.Extra.ON, ServerConfig.Extra.OFF}) {
            ServerConfig.GAMBLER.set(now);
            for (int i = 0; i < 3; i++) com.drehverschluss.tradescope.gambler.ShopRecipe.tick(server);
            stand.owner.read();
        }
        stand.owner.wire = packet -> {};
        same(news, List.of(true, false), "news for the client");
    }
}
