package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.market.Area;
import com.drehverschluss.tradescope.market.Markets;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.server.ClaimRule;
import com.drehverschluss.tradescope.server.FtbChunks;
import com.drehverschluss.tradescope.server.Land;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallTrouble;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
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
import net.minecraft.core.Direction;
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
        TestList.addWith("ftbchunks", "u6_only_on_the_own_claim", market(scene -> claims(scene, LandTests::ownClaim)));
        TestList.addWith("ftbchunks", "u6_party_with_every_setting", market(scene -> claims(scene, LandTests::partyClaims)));
        TestList.addWith("ftbchunks", "u6_marketplace_on_a_claim", market(scene -> claims(scene, LandTests::marketplace)));
        TestList.addWith("ftbchunks", "u6_another_version", market(scene -> claims(scene, LandTests::otherVersion)));
        TestList.addWith("ftbchunks", "u6_preview_is_quiet", market(scene -> claims(scene, LandTests::quiet)));
        TestList.addWith("minecolonies", "u6_colony_is_no_claim", market(LandTests::colonyIsNoClaim));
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

    // ---------------------------------------------------------------- claims decide where stalls can be placed

    /** Turns the section of the settings on, and leaves no claim and no party behind. */
    static void claims(Market market, Consumer<Market> test) {
        ServerConfig.USE_FTB_CHUNKS.set(true);
        for (Bot bot : market.scene.bots) meet(bot);
        try {
            test.accept(market);
        } finally {
            ServerConfig.ONLY_ON_OWN_CLAIM.set(true);
            ServerConfig.PARTY_CLAIMS.set(ClaimRule.OWN_CHUNKS);
            for (Object chunk : List.copyOf((java.util.Collection<?>) Mods.call(chunks(), "getAllClaimedChunks"))) Mods.call(chunk, "unclaim", market.scene.level.getServer().createCommandSourceStack(), false);
            for (Object team : List.copyOf((java.util.Collection<?>) Mods.call(teams(), "getTeams"))) if ((Boolean) Mods.call(team, "isPartyTeam")) Mods.call(team, "forceDisband", market.scene.level.getServer().createCommandSourceStack());
            Markets markets = Markets.of(market.scene.level.getServer());
            List.copyOf(markets.all().keySet()).forEach(markets::remove);
        }
    }

    private static Object chunks() {
        return Mods.call(Mods.type("dev.ftb.mods.ftbchunks.data.ClaimedChunkManagerImpl"), "getInstance");
    }

    static Bot meet(Bot bot) {
        Mods.call(teams(), "playerLoggedIn", bot.player(), bot.player().getUUID(), bot.player().getScoreboardName());
        return bot;
    }

    /** In the middle of a chunk of its own, so everybody can have one: number 0, 1, 2. */
    private static Stalls.Spot spot(Market market, int number) {
        return new Stalls.Spot(new ChunkPos(new ChunkPos(market.main).x + number, new ChunkPos(market.main).z).getBlockAt(8, market.main.getY(), 8), Direction.NORTH);
    }

    private static void land(Bot bot, Stalls.Spot spot, Reason reason, String what) {
        StallTrouble trouble = Land.refusal(bot.player(), spot, null);
        check((trouble == null ? null : trouble.reason()) == reason, what + ": " + trouble + ", expected " + reason);
    }

    private static void ownClaim(Market market) {
        Bot one = market.owner, other = meet(market.scene.bot());
        claim(one.player(), new ChunkPos(spot(market, 0).main()));
        claim(other.player(), new ChunkPos(spot(market, 1).main()));
        land(one, spot(market, 0), null, "own claim");
        land(one, spot(market, 1), Reason.CLAIMED, "claim of somebody else");
        land(one, spot(market, 2), Reason.CLAIM_FIRST, "wilderness");
        // Every part of it counts.
        BlockPos border = new ChunkPos(new ChunkPos(market.main).x, new ChunkPos(market.main).z).getBlockAt(0, market.main.getY(), 8);
        land(one, new Stalls.Spot(border, Direction.NORTH), Reason.CLAIM_FIRST, "one column in the wilderness");
        land(one, new Stalls.Spot(border.east(), Direction.NORTH), null, "just inside");
        land(one, new Stalls.Spot(border.east(16), Direction.NORTH), Reason.CLAIMED, "one column on the claim of somebody else");
        ServerConfig.ONLY_ON_OWN_CLAIM.set(false);
        land(one, spot(market, 2), null, "wilderness is allowed");
        land(one, spot(market, 1), Reason.CLAIMED, "claim of somebody else, wilderness is allowed");
        ServerConfig.ONLY_ON_OWN_CLAIM.set(true);
        ServerConfig.USE_FTB_CHUNKS.set(false);
        land(one, spot(market, 2), null, "wilderness without the claims");
        land(one, spot(market, 1), Reason.FORBIDDEN, "claim of somebody else without the claims");
        ServerConfig.USE_FTB_CHUNKS.set(true);
        // The stall that stands keeps working when the claim is gone, it only cannot be turned any more.
        Row bread = market.sell(new ItemStack(Items.BREAD, 20), 1, new ItemStack(Items.EMERALD));
        for (Object chunk : List.copyOf((java.util.Collection<?>) Mods.call(chunks(), "getAllClaimedChunks"))) Mods.call(chunk, "unclaim", one.player().createCommandSourceStack(), false);
        buys(market, other, bread, ItemStack.EMPTY, "without a claim");
        one.close();
        one.openStall(market.stall());
        refused(one.stall(Action.TURN, 0, -1, 0), "trouble.claim_first", "turning in the wilderness");
        done(one.stall(Action.TAKE_OUT, bread.id(), -1, 0), "taking out");
        done(one.stall(Action.COLLECT, 0, -1, 0), "collecting");
        done(one.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down");
        one.close();
        // On the claim of somebody else FTB Chunks stops the click, but this reason comes first.
        // All chunks the stall would stand on: if one of them was free, "claim it first" would be the right answer.
        java.util.stream.Stream.of(market.main.offset(-3, 0, -3), market.main.offset(3, 0, -3), market.main.offset(-3, 0, 3), market.main.offset(3, 0, 3)).map(ChunkPos::new).distinct().forEach(chunk -> claim(other.player(), chunk));
        one.client.messages.clear();
        one.client.aboveHotbar.clear();
        com.drehverschluss.tradescope.server.ChatNotes.clear();
        StallTests.place(one, market.main, Stalls.toItem(StallData.NEW));
        check(MarketTests.read(one, "tradescope.shop.trouble.claimed") && one.client.aboveHotbar.isEmpty(), "no way out in the chat: " + one.client.messages + ", above the hotbar: " + one.client.aboveHotbar);
        for (Object chunk : List.copyOf((java.util.Collection<?>) Mods.call(chunks(), "getAllClaimedChunks"))) Mods.call(chunk, "unclaim", one.player().createCommandSourceStack(), false);
        // A real click: the item stays in the hand, and the way out is in the chat, never above the hotbar.
        one.client.messages.clear();
        one.client.aboveHotbar.clear();
        StallTests.place(one, market.main, Stalls.toItem(StallData.NEW));
        same(StallTests.parts(market.scene.level, market.main), 0, "parts in the wilderness");
        check(one.player().getMainHandItem().is(Stalls.item) && MarketTests.read(one, "tradescope.shop.trouble.claim_first"), "no way out in the chat: " + one.client.messages);
        check(one.client.aboveHotbar.isEmpty(), "above the hotbar: " + one.client.aboveHotbar);
        one.player().getInventory().clearContent();
    }

    private static Object party(Bot owner, Bot... members) {
        Object party = Mods.call(teams(), "createParty", owner.player(), "Party");
        for (Bot member : members) join(party, owner, member);
        return party;
    }

    private static void join(Object party, Bot owner, Bot member) {
        Mods.call(party, "invite", owner.player(), List.of(member.player().getGameProfile()));
        Mods.call(party, "join", member.player());
    }

    private static void partyClaims(Market market) {
        Bot member = market.owner, owner = meet(market.scene.bot()), stranger = meet(market.scene.bot());
        // The member has a chunk with a stall, the owner has one, and one is claimed by the member once both are together.
        claim(member.player(), new ChunkPos(spot(market, 0).main()));
        claim(owner.player(), new ChunkPos(spot(market, 1).main()));
        Object party = party(owner, member);
        claim(member.player(), new ChunkPos(spot(market, 2).main()));
        for (ClaimRule rule : ClaimRule.values()) {
            ServerConfig.PARTY_CLAIMS.set(rule);
            Reason other = rule == ClaimRule.EVERYONE ? null : rule == ClaimRule.PARTY_OWNER ? Reason.PARTY_OWNER : Reason.PARTY_CHUNK;
            land(member, spot(market, 0), rule == ClaimRule.PARTY_OWNER ? Reason.PARTY_OWNER : null, rule + ": the chunk the member has brought");
            land(member, spot(market, 1), other, rule + ": the chunk the owner has brought");
            land(member, spot(market, 2), other, rule + ": a chunk of the party");
            for (int chunk = 0; chunk < 3; chunk++) {
                land(owner, spot(market, chunk), null, rule + ": the owner of the party in chunk " + chunk);
                land(stranger, spot(market, chunk), Reason.CLAIMED, rule + ": a stranger in chunk " + chunk);
            }
        }
        ServerConfig.PARTY_CLAIMS.set(ClaimRule.OWN_CHUNKS);
        // Whoever leaves gets the own chunk back: the stall stands on the own land as before.
        Row bread = market.sell(new ItemStack(Items.BREAD, 20), 1, new ItemStack(Items.EMERALD));
        Mods.call(party, "leave", member.player().getUUID());
        land(member, spot(market, 0), null, "own chunk after leaving");
        land(member, spot(market, 2), Reason.CLAIMED, "chunk of the party after leaving");
        land(owner, spot(market, 0), Reason.CLAIMED, "the chunk of whoever has left");
        buys(market, stranger, bread, ItemStack.EMPTY, "after leaving the party");
        member.close();
        member.openStall(market.stall());
        // With a border between two chunks under it, a part would stand in the wilderness afterwards: then "claim it first" is right.
        if (new ChunkPos(market.main.offset(-3, 0, -3)).equals(new ChunkPos(market.main.offset(3, 0, 3)))) done(member.stall(Action.TURN, 0, -1, 0), "turning after leaving");
    }

    /** The town belongs to somebody, its marketplace is for everybody. */
    private static void marketplace(Market market) {
        Bot town = meet(market.scene.bot()), visitor = meet(market.scene.bot());
        claim(town.player(), new ChunkPos(spot(market, 0).main()), new ChunkPos(spot(market, 1).main()));
        ServerLevel level = market.scene.level;
        BlockPos ground = market.main.offset(5, -1, 0);
        ChunkPos beside = new ChunkPos(ground.north()); // tests stand anywhere: the block next to the marketplace can be in another chunk
        if (beside.z != new ChunkPos(market.main).z) claim(town.player(), beside);
        Markets.of(level.getServer()).add("Town", Area.of(level.dimension(), ground, ground));
        StallTests.place(visitor, ground.above(), Stalls.toItem(StallData.NEW));
        same(StallTests.parts(level, market.main), 2 * StallSpace.PARTS, "parts with the one on the marketplace");
        visitor.set(0, new ItemStack(Items.COBBLESTONE, 5));
        visitor.use(ground.offset(0, 0, -1));
        same(visitor.item(0).getCount(), 5, "blocks in the hand");
        StallEntity stall = Stalls.find(level, ground.above(), level.getBlockState(ground.above()));
        visitor.openStall(stall);
        done(visitor.stall(Action.TURN, 0, -1, 0), "turning on the marketplace");
        done(visitor.stall(Action.TAKE_DOWN, 0, -1, 0), "taking down on the marketplace");
        visitor.player().getInventory().clearContent();
    }

    /** What is not in the API can be gone one day, and everything else too. */
    private static void otherVersion(Market market) {
        Bot member = market.owner, owner = meet(market.scene.bot());
        claim(member.player(), new ChunkPos(spot(market, 0).main()));
        party(owner, member);
        land(member, spot(market, 0), null, "with the usual version");
        try {
            Mods.set(null, FtbChunks.class, "withoutOrigin", true);
            land(member, spot(market, 0), Reason.PARTY_CHUNK, "nobody knows who has brought it");
            land(owner, spot(market, 0), null, "the owner of the party");
            Mods.set(null, FtbChunks.class, "broken", true);
            check(!FtbChunks.isUsed(), "it is still used");
            land(member, spot(market, 0), null, "as before");
            land(member, spot(market, 3), null, "in the wilderness as before");
        } finally {
            Mods.set(null, FtbChunks.class, "withoutOrigin", false);
            Mods.set(null, FtbChunks.class, "broken", false);
        }
    }

    /** FTB Chunks writes above the hotbar as soon as it is asked. Not while somebody only looks around. */
    private static void quiet(Market market) {
        Bot landlord = meet(market.scene.bot()), visitor = meet(market.scene.bot());
        claim(landlord.player(), new ChunkPos(spot(market, 0).main()));
        ServerConfig.USE_FTB_CHUNKS.set(false); // so FTB Chunks is really asked
        visitor.read();
        visitor.client.aboveHotbar.clear();
        visitor.client.messages.clear();
        StallTrouble trouble = Land.quietRefusal(visitor.player(), spot(market, 0));
        visitor.read();
        check(trouble != null && trouble.reason() == Reason.FORBIDDEN, "it says yes: " + trouble);
        check(visitor.client.aboveHotbar.isEmpty() && visitor.client.messages.isEmpty(), "it talks: " + visitor.client.aboveHotbar + visitor.client.messages);
        Land.forget(visitor.player().getUUID());
    }

    /** With FTB Chunks as well: a colony alone is not enough. */
    private static void colonyIsNoClaim(Market market) {
        ServerLevel level = market.scene.level;
        Object manager = Mods.call(Mods.type("com.minecolonies.api.colony.IColonyManager"), "getInstance");
        Object colony = Mods.call(manager, "createColony", level, market.main.offset(0, 0, -6), market.owner.player(), "Somewhere", "Default");
        try {
            land(market.owner, new Stalls.Spot(market.main.offset(0, 0, 4), Direction.NORTH), null, "in the own colony without claims");
            if (!Mods.loaded("ftbchunks")) return;
            meet(market.owner);
            ServerConfig.USE_FTB_CHUNKS.set(true);
            land(market.owner, new Stalls.Spot(market.main.offset(0, 0, 4), Direction.NORTH), Reason.CLAIM_FIRST, "in the own colony with claims");
        } finally {
            Mods.call(manager, "deleteColonyByWorld", Mods.call(colony, "getID"), false, level);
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
