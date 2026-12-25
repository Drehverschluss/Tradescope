package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** U: stalls on land that belongs to somebody, and customers of the own party. */
final class LandTests {
    private LandTests() {}

    static void register() {
        TestList.add("u1_click_works_everywhere", market(LandTests::clicks));
        TestList.add("u2_no_part_on_foreign_land", market(LandTests::parts));
        TestList.add("u3_owner_on_land_of_somebody_else", market(LandTests::owner));
        TestList.addWith("ftbchunks", "u4_ftb_chunks", market(LandTests::ftbChunks));
        TestList.addWith("minecolonies", "u4_minecolonies", market(LandTests::colony));
        TestList.addWith("ftbteams", "u5_party", market(LandTests::party));
    }

    private static Consumer<Scene> market(Consumer<Market> test) {
        return scene -> {
            Market market = new Market(scene, 1);
            try {
                test.accept(market);
            } finally {
                market.end();
            }
        };
    }

    /** Land of somebody else, as every mod with claims protects it. */
    private static void onForeignLand(Predicate<BlockPos> land, int[] asked, Runnable action) {
        Consumer<PlayerInteractEvent.RightClickBlock> click = event -> { if (land.test(event.getPos())) { asked[0]++; event.setCanceled(true); } };
        Consumer<BlockEvent.EntityPlaceEvent> place = event -> { if (land.test(event.getPos())) { asked[1]++; event.setCanceled(true); } };
        Consumer<BlockEvent.EntityMultiPlaceEvent> many = event -> { if (land.test(event.getPos())) event.setCanceled(true); };
        Consumer<BlockEvent.BreakEvent> dig = event -> event.setCanceled(true);
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, click);
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, place);
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityMultiPlaceEvent.class, many);
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, dig);
        try {
            action.run();
        } finally {
            for (Object listener : new Object[] {click, place, many, dig}) NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    private static void buys(Market market, Bot bot, Row bread, ItemStack inHand, String what) {
        bot.close();
        bot.player().getInventory().selected = 0;
        bot.set(0, inHand.copy()).set(9, new ItemStack(Items.EMERALD, 3));
        bot.openStall(market.stall());
        check(bot.player().containerMenu instanceof StallMenu, what + ": the window does not open with " + inHand);
        same(market.trade(bot, line(bread, 1)), TradeReason.OK, what);
        same(StallTests.parts(market.scene.level, market.main), StallSpace.PARTS, what + ": parts");
    }

    private static void clicks(Market market) {
        Row bread = market.sell(new ItemStack(Items.BREAD, 20), 1, new ItemStack(Items.EMERALD));
        Bot bot = market.scene.bot();
        int[] asked = new int[2];
        onForeignLand(pos -> true, asked, () -> {
            for (ItemStack hand : new ItemStack[] {ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 5), new ItemStack(Items.BREAD), new ItemStack(Items.POTION), new ItemStack(Stalls.item)}) buys(market, bot, bread, hand, "on foreign land");
            market.owner.close();
            market.owner.openStall(market.stall());
            check(market.owner.player().containerMenu instanceof OwnStallMenu, "the owner does not get at the stall");
            same(asked[0], 0, "clicks somebody else was asked for");
            // Sneaking with a block builds, so there the land counts.
            bot.close();
            bot.set(0, new ItemStack(Items.COBBLESTONE, 5));
            bot.player().setShiftKeyDown(true);
            bot.use(market.main.above(2));
            bot.player().setShiftKeyDown(false);
            check(asked[0] > 0 && bot.item(0).getCount() == 5 && !(bot.player().containerMenu instanceof StallMenu), "a block was placed on foreign land");
        });
    }

    private static void parts(Market market) {
        ServerLevel level = market.scene.level;
        Bot bot = market.owner;
        done(bot.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down");
        bot.close();
        for (int side = -2; side <= 2; side++) {
            int border = side;
            ItemStack item = Stalls.toItem(com.drehverschluss.tradescope.stall.StallData.NEW);
            // side -2 and 2: beside the stall, so it may stand there
            int[] asked = new int[2];
            onForeignLand(pos -> pos.getX() == market.main.getX() + border, asked, () -> StallTests.place(bot, market.main, item.copy()));
            boolean free = Math.abs(border) == 2;
            same(StallTests.parts(level, market.main), free ? StallSpace.PARTS : 0, "parts with foreign land at " + border);
            same(bot.player().getMainHandItem().getCount(), free ? 0 : 1, "stalls in the hand");
            same(asked[0] + asked[1], free ? 0 : 1, "how often the other mod says no");
            check(level.getEntitiesOfClass(ItemEntity.class, new AABB(market.main).inflate(8)).isEmpty(), "something lies on the ground");
            if (free) StallTests.floor(level, market.scene.origin);
        }
        bot.player().getInventory().clearContent();
    }

    private static void owner(Market market) {
        market.sell(new ItemStack(Items.BREAD, 20), 1, new ItemStack(Items.EMERALD));
        Row bread = market.row(0);
        onForeignLand(pos -> true, new int[2], () -> {
            var before = market.stall();
            refused(market.owner.stall(Action.TURN, 0, -1, 0), "trouble.forbidden", "turning");
            check(market.stall() == before && !before.isRemoved(), "it has turned");
            done(market.owner.stall(Action.TAKE_OUT, bread.id(), -1, 0), "taking out");
            done(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down");
        });
        check(market.stall() == null, "it still stands");
    }

    // ---------------------------------------------------------------- the real mods

    /** A stall of somebody else stands on land of a third player, who cannot do anything to it. */
    private static void onClaimedLand(Market market, Bot landlord) {
        ServerLevel level = market.scene.level;
        Row bread = market.sell(new ItemStack(Items.BREAD, 20), 1, new ItemStack(Items.EMERALD));
        Bot customer = market.scene.bot();
        for (ItemStack hand : new ItemStack[] {ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 5)}) buys(market, customer, bread, hand, "customer");
        market.owner.close();
        market.owner.openStall(market.stall());
        check(market.owner.player().containerMenu instanceof OwnStallMenu, "the owner does not get at the stall");
        refused(market.owner.stall(Action.TURN, 0, -1, 0), "trouble.forbidden", "turning");
        // The proof that the land is protected at all
        customer.close();
        BlockPos beside = market.main.offset(3, 0, 0);
        customer.player().teleportTo(level, beside.getX() + 0.5, beside.getY(), beside.getZ() - 1.5, 0, 0);
        customer.set(0, new ItemStack(Items.COBBLESTONE, 5));
        customer.use(beside.below());
        check(level.getBlockState(beside).isAir() && customer.item(0).getCount() == 5, "a stranger can build here, this proves nothing");
        customer.set(0, Stalls.toItem(com.drehverschluss.tradescope.stall.StallData.NEW));
        BlockPos other = market.main.offset(0, 0, 5);
        StallTests.place(customer, other, customer.item(0).copy());
        same(StallTests.parts(level, market.main), StallSpace.PARTS, "parts after a stranger wanted to place a stall");
        check(customer.player().getMainHandItem().is(Stalls.item), "the stall is not in the hand any more");
        // The landlord cannot take it away
        for (BlockPos pos : new BlockPos[] {market.main, market.main.above(3)}) {
            landlord.player().gameMode.destroyBlock(pos);
            landlord.player().gameMode.handleBlockBreakAction(pos, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, net.minecraft.core.Direction.UP, level.getMaxBuildHeight(), 0);
        }
        same(StallTests.parts(level, market.main), StallSpace.PARTS, "parts after the landlord has hit it");
        check(Stalls.takeDown(landlord.player(), market.stall()) != null, "the landlord takes it down");
        done(market.owner.stall(Action.TAKE_OUT, bread.id(), -1, 0), "taking out");
        done(market.owner.stall(Action.COLLECT, 0, -1, 0), "collecting");
        villager(market);
        done(market.owner.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down on foreign land");
    }

    private static Object teams() {
        return Mods.call(Mods.call(Mods.type("dev.ftb.mods.ftbteams.api.FTBTeamsAPI"), "api"), "getManager");
    }

    /** Chunks of FTB Chunks that belong to this player from now on. */
    /** Nobody takes the villagers of somebody else away, but whoever stands at the own stall can always go. */
    private static void villager(Market market) {
        ServerLevel level = market.scene.level;
        var stall = market.stall();
        stall.setData(stall.look().data().withKeeper(com.drehverschluss.tradescope.stall.StallData.Keeper.NOBODY));
        var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        villager.setVillagerData(villager.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.MASON).setLevel(3));
        villager.setNoAi(true);
        villager.moveTo(market.main.getX() + 3.5, market.main.getY(), market.main.getZ() - 1.5);
        level.addFreshEntity(villager);
        java.util.UUID number = villager.getUUID();
        try {
            market.owner.close();
            market.owner.openStall(stall);
            market.owner.stall(Action.KEEP, 0, -1, 0);
            check(market.owner.client.stall.nearby().stream().anyMatch(one -> one.entity() == villager.getId() && one.refusal().isPresent()), "it can be taken in on the land of somebody else: " + market.owner.client.stall.nearby());
            check(market.owner.stall(Action.TAKE_IN, villager.getId(), -1, 0) != null && stall.worker() == null && villager.isAlive(), "taken away from the land of somebody else");
            Mods.call(stall, "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall, villager.saveWithoutId(new net.minecraft.nbt.CompoundTag()), com.drehverschluss.tradescope.stall.StallData.MARKET, false));
            villager.discard();
            Mods.set(stall, com.drehverschluss.tradescope.stall.StallEntity.class, "movedAt", Long.MIN_VALUE / 2);
            market.owner.close();
            market.owner.openStall(stall);
            market.owner.stall(Action.KEEP, 0, -1, 0);
            done(market.owner.stall(Action.DISMISS, 0, -1, 0), "dismissing on the land of somebody else");
            check(stall.worker() == null && level.getEntity(number) != null, "it is not outside");
        } finally {
            if (level.getEntity(number) != null) level.getEntity(number).discard();
        }
    }

    static void claim(net.minecraft.server.level.ServerPlayer landlord, ChunkPos... places) {
        Mods.call(teams(), "playerLoggedIn", landlord, landlord.getUUID(), landlord.getScoreboardName());
        Object chunks = Mods.call(Mods.type("dev.ftb.mods.ftbchunks.data.ClaimedChunkManagerImpl"), "getInstance");
        Object land = Mods.call(chunks, "getOrCreateData", ((java.util.Optional<?>) Mods.call(teams(), "getTeamForPlayerID", landlord.getUUID())).orElseThrow());
        for (ChunkPos place : places) {
            Object result = Mods.call(land, "claim", landlord.createCommandSourceStack(), Mods.create("dev.ftb.mods.ftblibrary.math.ChunkDimPos", landlord.serverLevel().dimension(), place.x, place.z), false);
            check((Boolean) Mods.call(result, "isSuccess"), "claiming: " + result);
        }
    }

    private static void ftbChunks(Market market) {
        Bot landlord = market.scene.bot();
        for (Bot bot : market.scene.bots) Mods.call(teams(), "playerLoggedIn", bot.player(), bot.player().getUUID(), bot.player().getScoreboardName());
        Object chunks = Mods.call(Mods.type("dev.ftb.mods.ftbchunks.data.ClaimedChunkManagerImpl"), "getInstance");
        Object land = Mods.call(chunks, "getOrCreateData", ((java.util.Optional<?>) Mods.call(teams(), "getTeamForPlayerID", landlord.player().getUUID())).orElseThrow());
        ChunkPos middle = new ChunkPos(market.main);
        java.util.List<Object> claimed = new java.util.ArrayList<>();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            Object place = Mods.create("dev.ftb.mods.ftblibrary.math.ChunkDimPos", market.scene.level.dimension(), middle.x + x, middle.z + z);
            Object result = Mods.call(land, "claim", landlord.player().createCommandSourceStack(), place, false);
            check((Boolean) Mods.call(result, "isSuccess"), "claiming: " + result);
            claimed.add(place);
        }
        Bot customer = market.scene.bot();
        Mods.call(teams(), "playerLoggedIn", customer.player(), customer.player().getUUID(), customer.player().getScoreboardName());
        customer.disconnect();
        try {
            onClaimedLand(market, landlord);
        } finally {
            for (Object place : claimed) Mods.call(land, "unclaim", landlord.player().createCommandSourceStack(), place, false, false);
        }
    }

    private static void colony(Market market) {
        ServerLevel level = market.scene.level;
        Bot landlord = market.scene.bot();
        Object manager = Mods.call(Mods.type("com.minecolonies.api.colony.IColonyManager"), "getInstance");
        Object colony = Mods.call(manager, "createColony", level, market.main.offset(0, 0, -6), landlord.player(), "Somewhere", "Default");
        check(colony != null, "there is no colony");
        try {
            check((Boolean) Mods.call(colony, "isCoordInColony", level, market.main), "the stall is not in the colony");
            onClaimedLand(market, landlord);
        } finally {
            Mods.call(manager, "deleteColonyByWorld", Mods.call(colony, "getID"), false, level);
        }
    }

    private static void party(Market market) {
        Row bread = market.sell(new ItemStack(Items.BREAD, 20), 1, new ItemStack(Items.EMERALD));
        Bot friend = market.scene.bot(), stranger = market.scene.bot();
        for (Bot bot : List.of(market.owner, friend, stranger)) Mods.call(teams(), "playerLoggedIn", bot.player(), bot.player().getUUID(), bot.player().getScoreboardName());
        Object party = Mods.call(teams(), "createParty", market.owner.player(), "Party");
        Mods.call(party, "invite", market.owner.player(), List.of(friend.player().getGameProfile()));
        Mods.call(party, "join", friend.player());
        same(teams() != null && (Boolean) Mods.call(teams(), "arePlayersInSameTeam", market.owner.player().getUUID(), friend.player().getUUID()), true, "in one party");
        int before = market.stall().progress().experience();
        buys(market, friend, bread, ItemStack.EMPTY, "a member of the party");
        same(market.stall().progress().experience(), before, "experience of the party");
        buys(market, stranger, bread, ItemStack.EMPTY, "a stranger");
        same(market.stall().progress().experience(), before + ServerConfig.STALL_EXPERIENCE_PER_TRADE.get(), "experience of a stranger");
        ServerConfig.STALL_PARTY_WITHOUT_EXPERIENCE.set(false);
        try {
            buys(market, friend, bread, ItemStack.EMPTY, "a member with the setting off");
            same(market.stall().progress().experience(), before + 2 * ServerConfig.STALL_EXPERIENCE_PER_TRADE.get(), "experience with the setting off");
        } finally {
            ServerConfig.STALL_PARTY_WITHOUT_EXPERIENCE.set(true);
            Mods.call(party, "forceDisband", market.scene.level.getServer().createCommandSourceStack()); // the next test has players with the same names
        }
    }
}
