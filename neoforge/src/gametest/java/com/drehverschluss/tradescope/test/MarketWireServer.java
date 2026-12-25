package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.market.Area;
import com.drehverschluss.tradescope.market.Markets;
import com.drehverschluss.tradescope.server.ClaimRule;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.authlib.GameProfile;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where stalls can be placed, on a dedicated server with two real clients ({@link MarketWire}), with and without FTB Chunks. The server tells the clients what to look at and to
 * click, they answer what their preview says. The spawn is protected, and Dev1 is an operator.
 */
final class MarketWireServer {
    private static final Script S = new Script();
    private static final boolean CLAIMS = Mods.loaded("ftbchunks");
    private static final int GROUND = -61;
    private static MinecraftServer server;
    private static boolean started;
    private static int orders;
    private static String answer = "";

    private MarketWireServer() {}

    static void tick(MinecraftServer running) {
        server = running;
        if (!started) {
            started = true;
            script();
            Wire.write("up", "");
        }
        S.run();
    }

    private static ServerPlayer player(String name) {
        return server.getPlayerList().getPlayerByName(name);
    }

    /** What the client answers afterwards is in {@link #answer}. */
    private static void order(String name, String what) {
        S.step(name + " " + what, 30_000, () -> Wire.write("order" + ++orders + "_" + name, what), () -> {
            if (!Wire.has("answer" + orders + "_" + name)) return false;
            answer = Wire.read("answer" + orders + "_" + name);
            return true;
        });
    }

    /** Two blocks north of the place, looking at the ground. */
    private static void stand(String name, BlockPos ground, ItemStack hand) {
        stand(name, ground, hand, 1, 0.5);
    }

    private static void stand(String name, BlockPos ground, ItemStack hand, double up, double south) {
        S.act(name + " stands", () -> {
            ServerPlayer player = player(name);
            player.getInventory().clearContent();
            player.getInventory().setItem(0, hand.copy());
            player.teleportTo(server.overworld(), ground.getX() + 0.5, ground.getY() + 1, ground.getZ() - 1.5, 0, 40);
        });
        S.pause(14);
        order(name, "look " + (ground.getX() + 0.5) + " " + (ground.getY() + up) + " " + (ground.getZ() + south));
    }

    private static StallEntity at(BlockPos ground) {
        BlockState state = server.overworld().getBlockState(ground.above());
        return state.is(Stalls.block) ? Stalls.find(server.overworld(), ground.above(), state) : null;
    }

    /** @param reason the last part of its key, null if the stall may stand there */
    private static void place(String name, BlockPos ground, String reason, String what) {
        stand(name, ground, Stalls.toItem(StallData.NEW));
        S.act("preview", () -> S.check(what + ", " + name + ", the preview says " + answer, answer.startsWith(reason == null ? "fits" : "tradescope.stall.trouble." + reason + " ")));
        order(name, "click");
        S.pause(5);
        S.act("placed", () -> {
            S.same(what + ", " + name + ": a stall stands", at(ground) != null, reason == null);
            S.same(what + ", " + name + ": it is in the hand", player(name).getMainHandItem().is(Stalls.item), reason != null);
            if (reason != null && !reason.startsWith("way") && !reason.equals("block")) S.check("the reason is in the chat and not above the hotbar: " + answer, answer.contains("chat tradescope.stall.") && !answer.contains("above"));
        });
        leave(name);
    }

    /** Out of the way of the other one. */
    private static void leave(String name) {
        S.act("leaves", () -> {
            com.drehverschluss.tradescope.server.ChatNotes.clear(); // the same reason is told again at once
            player(name).teleportTo(server.overworld(), player(name).getX() + (name.equals("Dev1") ? 1 : -1), GROUND + 1, player(name).getZ() - 7, 0, 0);
        });
    }

    private static void remove(BlockPos ground) {
        S.act("away", () -> { if (at(ground) != null) Mods.call(Stalls.class, "vanish", at(ground)); });
    }

    /** The middle of a chunk of its own. */
    private static BlockPos chunk(int number) {
        return new ChunkPos(4 + number * 2, 4).getBlockAt(8, GROUND, 8);
    }

    private static void script() {
        S.step("two clients", 240_000, () -> {}, () -> player("Dev1") != null && player("Dev2") != null && player("Dev1").tickCount > 40 && player("Dev2").tickCount > 40);
        S.act("the world", () -> {
            server.overworld().setDefaultSpawnPos(new BlockPos(0, GROUND + 1, 0), 0);
            server.getPlayerList().getOps().add(new ServerOpListEntry(player("Dev1").getGameProfile(), 4, false));
            server.getPlayerList().sendPlayerPermissionLevel(player("Dev1"));
            for (String name : List.of("Dev1", "Dev2")) {
                player(name).setGameMode(GameType.SURVIVAL);
                player(name).setInvulnerable(true);
            }
        });
        boolean all = !System.getProperty("tradescope.only", "").equals("plots");
        if (all && CLAIMS) claims();
        else if (all) {
            place("Dev2", chunk(0), null, "without FTB Chunks");
            remove(chunk(0));
        }
        plots();
        if (all) {
            spawn();
            clearing();
        }
        S.act("end", () -> { Wire.write("done", ""); TestMod.LOG.info("[RESULT] marketplaces on a server, FTB Chunks {}: {} checks, {} failures", CLAIMS, S.checks, S.failures); });
        S.pause(60);
        S.act("stop", () -> Runtime.getRuntime().halt(S.failures == 0 ? 0 : 1));
    }

    private static Object teams() {
        return Mods.call(Mods.call(Mods.type("dev.ftb.mods.ftbteams.api.FTBTeamsAPI"), "api"), "getManager");
    }

    private static Object party;

    private static void claims() {
        BlockPos own = chunk(0), others = chunk(1), wild = chunk(2);
        S.act("claims", () -> { LandTests.claim(player("Dev2"), new ChunkPos(own)); LandTests.claim(player("Dev1"), new ChunkPos(others)); });
        place("Dev2", wild, "claim_first", "wilderness");
        place("Dev2", others, "claimed", "claim of somebody else");
        place("Dev2", own, null, "own claim");
        place("Dev1", own.offset(4, 0, 0), "claimed", "claim of somebody else, for the other");
        S.act("wilderness is allowed", () -> ServerConfig.ONLY_ON_OWN_CLAIM.set(false));
        place("Dev2", wild, null, "onlyOnOwnClaim off, wilderness");
        remove(wild);
        place("Dev2", others, "claimed", "onlyOnOwnClaim off, claim of somebody else");
        S.act("a party", () -> {
            ServerConfig.ONLY_ON_OWN_CLAIM.set(true);
            party = Mods.call(teams(), "createParty", player("Dev1"), "Party");
            Mods.call(party, "invite", player("Dev1"), List.of(player("Dev2").getGameProfile()));
            Mods.call(party, "join", player("Dev2"));
        });
        for (ClaimRule rule : ClaimRule.values()) {
            S.act("" + rule, () -> ServerConfig.PARTY_CLAIMS.set(rule));
            place("Dev2", others, rule == ClaimRule.EVERYONE ? null : rule == ClaimRule.PARTY_OWNER ? "party_owner" : "party_chunk", rule + ", chunk of the other member");
            remove(others);
            place("Dev2", own.offset(4, 0, 0), rule == ClaimRule.PARTY_OWNER ? "party_owner" : null, rule + ", the own chunk brought in");
            remove(own.offset(4, 0, 0));
            place("Dev1", own.offset(4, 0, 0), null, rule + ", owner of the party");
            remove(own.offset(4, 0, 0));
        }
        S.act("leaves", () -> { ServerConfig.PARTY_CLAIMS.set(ClaimRule.OWN_CHUNKS); Mods.call(party, "leave", player("Dev2").getUUID()); });
        S.act("still there", () -> S.check("the stall still stands after joining and leaving", at(own) != null));
        opens("Dev2", own, "StallScreen", "after leaving the party");
        S.act("claims are gone", () -> { for (Object chunk : List.copyOf((java.util.Collection<?>) Mods.call(Mods.call(Mods.type("dev.ftb.mods.ftbchunks.data.ClaimedChunkManagerImpl"), "getInstance"), "getAllClaimedChunks"))) Mods.call(chunk, "unclaim", server.createCommandSourceStack(), false); });
        opens("Dev2", own, "StallScreen", "without the claim");
        remove(own);
    }

    /** An empty stall opens at its counter. Below it is nothing on the first level. */
    private static void opens(String name, BlockPos ground, String window, String what) {
        clicks(name, ground, 1.73, 0.15, window, what);
    }

    /** With somebody behind it the counter does nothing, only whoever stands there. */
    private static void opensAtOwner(String name, BlockPos ground, String window, String what) {
        clicks(name, ground, 1.73, 0.15, "none", what + ", at the counter");
        clicks(name, ground, 2.5, 0.65, window, what);
    }

    private static void clicks(String name, BlockPos ground, double up, double south, String window, String what) {
        stand(name, ground, ItemStack.EMPTY, up, south);
        S.act("sees", () -> TestMod.LOG.info("[INFO] {} is {}", name, answer));
        order(name, "click");
        S.pause(10);
        order(name, "screen");
        S.act("window", () -> S.same(what + ", " + name + ": the window", answer, window));
        order(name, "close");
        leave(name);
    }

    /** A stall moves into its plot by itself, and a player sells there without a merchant. */
    private static void plots() {
        BlockPos middle = chunk(3);
        Area plot = Area.of(server.overworld().dimension(), middle, middle);
        S.act("a plot", () -> Markets.of(server).add("Plots", plot));
        for (int[] at : new int[][] {{-1, -1}, {0, 1}, {1, 1}}) {
            BlockPos ground = middle.offset(at[0], 0, at[1]);
            place("Dev2", ground, null, "pointing at " + at[0] + " " + at[1] + " of a plot");
            S.act("whole", () -> S.check("all of it stands on the plot: " + at(ground).spot(), plot.fit(at(ground).spot()) == Area.Fit.WHOLE));
            if (at[0] < 1) remove(ground);
        }
        place("Dev1", middle.offset(-1, 0, -1), "block", "a plot that is taken, there are only blocks of the first stall");
        int[] number = new int[1];
        S.act("a villager", () -> {
            var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(server.overworld());
            villager.setNoAi(true);
            villager.setVillagerData(villager.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.MASON).setLevel(2));
            villager.moveTo(middle.getX() + 2.5, middle.getY() + 1, middle.getZ() - 1.5, 90, 0);
            server.overworld().addFreshEntity(villager);
            number[0] = villager.getId();
        });
        for (String name : List.of("Dev2", "Dev1")) {
            boolean operator = name.equals("Dev1");
            if (operator) S.act("creative", () -> player("Dev1").setGameMode(GameType.CREATIVE));
            stand(name, middle, ItemStack.EMPTY, 1.73, 0.15);
            order(name, "click");
            S.pause(20);
            order(name, "stall");
            S.act("list", () -> S.same(name + ": villagers in the list, and a marketplace only for owners", answer, operator ? "1 false" : "0 true"));
            order(name, "shot plots_" + name);
            S.step(name + " takes it in", 20_000, () -> Wire.write("order" + ++orders + "_" + name, "take " + number[0]), () -> Wire.has("answer" + orders + "_" + name));
            S.act("taken in", () -> S.same(name + ": the villager is at the stall", at(middle).worker() != null, operator));
            order(name, "close");
            leave(name);
        }
        S.act("away", () -> {
            player("Dev1").setGameMode(GameType.SURVIVAL);
            Mods.call(Stalls.class, "vanish", at(middle));
            Markets.of(server).remove("Plots");
        });
    }

    /** The town: protected by the game, and claimed by a team of the server if there are claims. */
    private static void spawn() {
        BlockPos middle = new BlockPos(0, GROUND, 0);
        S.act("a marketplace at the spawn", () -> {
            if (CLAIMS) {
                Object town = Mods.call(teams(), "createServerTeam", server.createCommandSourceStack(), "Town", "", null, null);
                Object land = Mods.call(Mods.call(Mods.type("dev.ftb.mods.ftbchunks.data.ClaimedChunkManagerImpl"), "getInstance"), "getOrCreateData", town);
                for (int x = -1; x <= 0; x++) for (int z = -1; z <= 0; z++) {
                    Object result = Mods.call(land, "claim", server.createCommandSourceStack(), Mods.create("dev.ftb.mods.ftblibrary.math.ChunkDimPos", server.overworld().dimension(), x, z), false);
                    S.check("the town is claimed: " + result, (Boolean) Mods.call(result, "isSuccess"));
                }
            }
            Markets.of(server).add("Town", Area.of(server.overworld().dimension(), new BlockPos(-5, GROUND, -1), new BlockPos(5, GROUND, 4)));
        });
        // The proof that it is protected
        stand("Dev2", middle, new ItemStack(Items.COBBLESTONE, 5));
        order("Dev2", "click");
        S.pause(5);
        leave("Dev2");
        S.act("protected", () -> S.check("nobody can build at the spawn", server.overworld().getBlockState(middle.above()).isAir() && player("Dev2").getMainHandItem().getCount() == 5));
        place("Dev2", middle.offset(-3, 0, 1), null, "marketplace at the spawn");
        place("Dev2", middle.offset(3, 0, 1), "market_one", "a second one on it");
        S.act("the other one", () -> player("Dev1").setGameMode(GameType.CREATIVE));
        place("Dev1", middle.offset(0, 0, 1), "way_beside", "no way between the stalls, also for an operator");
        S.act("back", () -> player("Dev1").setGameMode(GameType.SURVIVAL));
        S.act("goods", () -> {
            StallEntity stall = at(middle.offset(-3, 0, 1));
            stall.setData(stall.look().data().withKeeper(StallData.Keeper.OWNER));
            Mods.call(stall.shop(), "add", false, new ItemStack(Items.BREAD), 1, List.of(new ItemStack(Items.EMERALD)), List.of(new ItemStack(Items.BREAD, 20)));
            Mods.call(stall.shop(), "setEarnings", List.of(new ItemStack(Items.EMERALD, 12)));
            server.getPlayerList().getOps().remove(player("Dev1").getGameProfile());
            server.getPlayerList().getOps().add(new ServerOpListEntry(new GameProfile(UUIDUtil.createOfflinePlayerUUID("Admin"), "Admin"), 4, false)); // without any operator nothing is protected
        });
        opensAtOwner("Dev1", middle.offset(-3, 0, 1), "TradeScreen", "a customer at the protected spawn");
        opensAtOwner("Dev2", middle.offset(-3, 0, 1), "StallScreen", "the owner at the protected spawn");
    }

    /** With real commands and a click on the word in the chat. */
    private static void clearing() {
        BlockPos ground = new BlockPos(-3, GROUND, 1);
        S.act("an operator", () -> {
            server.getPlayerList().getOps().add(new ServerOpListEntry(player("Dev1").getGameProfile(), 4, false));
            server.getPlayerList().sendPlayerPermissionLevel(player("Dev1"));
            player("Dev2").getInventory().clearContent();
        });
        stand("Dev1", ground, ItemStack.EMPTY, 1.73, 0.15);
        order("Dev1", "run tradescope market evict");
        S.pause(5);
        order("Dev1", "word");
        S.pause(5);
        S.act("gone", () -> S.check("the stall is cleared away", at(ground) == null));
        order("Dev2", "word");
        S.pause(10);
        S.act("collected", () -> {
            var inventory = player("Dev2").getInventory();
            S.check("everything is with the owner: " + inventory.items.stream().filter(stack -> !stack.isEmpty()).toList(), inventory.countItem(Items.BREAD) == 20 && inventory.countItem(Items.EMERALD) == 12 && inventory.countItem(Stalls.item) == 1);
        });
        S.step("Dev2 says what it shows", 20_000, () -> Wire.write("order" + ++orders + "_Dev2", "inventory"), () -> Wire.has("answer" + orders + "_Dev2"));
        S.act("same", () -> S.same("Dev2 shows what the server has", Wire.read("answer" + orders + "_Dev2"), WireServer.inventory(player("Dev2"))));
    }
}
