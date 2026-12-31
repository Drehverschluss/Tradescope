package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.coin.CurrencyFile;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallShop;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.swap.Swaps;
import com.drehverschluss.tradescope.trade.Currency;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * Emeralds or coins only change when the server starts: four real starts with a real file, see startWire in neoforge/build.gradle. In each of them Dev1 has a full table at a trader,
 * Dev2 is in the middle of a trade with another player and somebody buys at the shop of Dev1 while the file is changed. The first server dies, the others are stopped.
 * 1: coins, the file says emeralds and rpg. 2: emeralds, the file says coins and vanilla. 3: coins, the pack changes what the coins are. 4: those coins.
 */
final class StartWireServer {
    static final int STARTS = 4;
    private static final BlockPos MAIN = new BlockPos(20, -60, 20);
    private static final Script SCRIPT = new Script();
    private static MinecraftServer server;
    private static int start;
    private static boolean started;
    private static Bot alex, cara;

    private StartWireServer() {}

    static void tick(MinecraftServer running) {
        server = running;
        if (!started) {
            started = true;
            start = 1;
            while (Wire.has("state_" + start)) start++;
            script();
            Wire.write("up", "" + start);
        }
        SCRIPT.run();
    }

    // ---------------------------------------------------------------- helpers

    private static ServerPlayer player(String name) {
        return server.getPlayerList().getPlayerByName(name);
    }

    private static StallShop shop() {
        return ((StallEntity) server.overworld().getBlockEntity(MAIN)).shop();
    }

    private static boolean hasCoins() {
        return start != 2;
    }

    /** All money and all items there are, whether anybody can pay with the money right now or not. */
    private static String state() {
        StringBuilder text = new StringBuilder();
        for (ServerPlayer player : List.of(player("Dev1"), player("Dev2"), alex.player(), cara.player())) text.append(CoinTests.purse(player)).append(" bronze ").append(WireServer.inventory(player)).append("; ");
        text.append("shop ").append(shop().income()).append(' ').append(shop().earnings());
        for (StallShop.Row row : shop().rows()) text.append(", ").append(row.money()).append(' ').append(row.price()).append(' ').append(row.held());
        return text.toString();
    }

    private static void pack(String json) {
        Path pack = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve("coins");
        try {
            Files.createDirectories(pack.resolve("data/tradescope/tradescope"));
            Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\": {\"pack_format\": 48, \"description\": \"coins\"}}");
            Files.writeString(pack.resolve("data/tradescope/tradescope/currency.json"), json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "reload");
    }

    private static void waitFor(String what, BooleanSupplier until) {
        SCRIPT.step(what, 60_000, () -> {}, until);
    }

    // ---------------------------------------------------------------- one start

    private static void script() {
        SCRIPT.act("money", () -> {
            SCRIPT.same("start " + start + ", what players pay with", Currency.current().coins().size() + " " + Currency.current().emeraldValue(), start == 2 ? "2 1" : start == 4 ? "2 100" : "3 10");
            SCRIPT.same("the extras of the preset", Services.CONFIG.hasFunds() + " " + Services.CONFIG.limitsTrades() + " " + Services.CONFIG.hasSales(), start == 2 ? "true true true" : "false false false");
        });
        SCRIPT.step("two clients", 240_000, () -> {}, () -> player("Dev1") != null && player("Dev2") != null && player("Dev1").tickCount > 40 && player("Dev2").tickCount > 40);
        SCRIPT.act("players and shop", StartWireServer::prepare);
        SCRIPT.pause(20);
        if (start > 1) SCRIPT.act("nothing made or lost", () -> SCRIPT.same("after start " + start + (start == 2 ? ", the server has died before" : ""), state(), Wire.read("state_" + (start - 1))));
        if (start < STARTS) trades();
        else SCRIPT.act("trades with the new coins", () -> {
            cara.openStall((StallEntity) server.overworld().getBlockEntity(MAIN));
            buy("the same number in other coins", 1, 0, 35);
        });
        SCRIPT.act("close", () -> Wire.write("close_" + start, ""));
        for (String name : List.of("Dev1", "Dev2")) waitFor(name + " says what it has seen", () -> Wire.has("seen_" + name + "_" + start));
        SCRIPT.act("seen", () -> {
            SCRIPT.same("Dev1 is an operator and has read it", Wire.read("seen_Dev1_" + start), start == 4 ? "0" : "1");
            SCRIPT.same("Dev2 is none", Wire.read("seen_Dev2_" + start), "0");
        });
        if (start == 3) theRestOfThePack();
        SCRIPT.act("end", StartWireServer::end);
        SCRIPT.pause(200);
    }

    private static void prepare() {
        ServerLevel level = server.overworld();
        alex = new Bot(level, "Alex", new BlockPos(10, -60, 2).getBottomCenter(), true);
        cara = new Bot(level, "Cara", new BlockPos(14, -60, 14).getBottomCenter(), true);
        ServerPlayer first = player("Dev1"), second = player("Dev2");
        for (ServerPlayer player : List.of(first, second)) {
            player.setGameMode(GameType.SURVIVAL);
            player.setInvulnerable(true);
        }
        first.teleportTo(level, 0.5, -60, 0.5, 0, 0);
        second.teleportTo(level, 10.5, -60, 0.5, 0, 0);
        if (start == 1) {
            server.getPlayerList().getOps().add(new ServerOpListEntry(first.getGameProfile(), 4, false));
            for (ServerPlayer player : List.of(first, second, alex.player(), cara.player())) {
                player.getInventory().clearContent();
                CoinTests.purse(player, 5000);
            }
            first.getInventory().setItem(9, new ItemStack(Items.EMERALD, 20));
            second.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 20));
            alex.set(9, new ItemStack(Items.IRON_INGOT, 20));
            cara.set(9, new ItemStack(Items.EMERALD, 20));
            StallTests.floor(level, MAIN);
            Stalls.place(level, MAIN, Direction.NORTH, StallData.NEW.withTier(5).withOwner(first.getGameProfile()).withKeeper(StallData.Keeper.OWNER));
            Mods.call(shop(), "add", false, new ItemStack(Items.APPLE), 1, List.of(), 35L, List.of(new ItemStack(Items.APPLE, 64)), null);
            Mods.call(shop(), "add", false, new ItemStack(Items.ENDER_PEARL), 1, List.of(new ItemStack(Items.EMERALD, 2)), 0L, List.of(new ItemStack(Items.ENDER_PEARL, 16)), null);
        }
    }

    /** The table is full, the other player has made an offer, the shop is open. Then the file changes, and everybody goes on. */
    private static void trades() {
        SCRIPT.act("a farmer", () -> {
            ServerPlayer player = player("Dev1");
            ServerLevel level = player.serverLevel();
            level.getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
            Villager villager = EntityType.VILLAGER.create(level);
            villager.setVillagerData(new VillagerData(VillagerType.PLAINS, BuiltInRegistries.VILLAGER_PROFESSION.get(ResourceLocation.parse("minecraft:farmer")), 1));
            villager.setNoAi(true);
            villager.setInvulnerable(true);
            villager.moveTo(0.5, -60, 2.5);
            villager.setOffers(Deals.of(Deals.offer(Items.EMERALD, 1, new ItemStack(Items.BREAD, 6))));
            level.addFreshEntity(villager);
            player.interactOn(villager, InteractionHand.MAIN_HAND);
            alex.settings(true, true);
            alex.ask(player("Dev2"));
            Swaps.clicked(player("Dev2"), alex.player());
            alex.read();
            SCRIPT.check("Dev2 and Alex trade", alex.swapId() >= 0);
            cara.openStall((StallEntity) server.overworld().getBlockEntity(MAIN));
            buy("before the file changes", hasCoins() ? 1 : 0, 1, hasCoins() ? 35 : 0);
            Wire.write("go_" + start, "");
        });
        waitFor("the table is full", () -> Wire.has("table_" + start));
        waitFor("Dev2 has offered something", () -> Wire.has("offered_" + start));
        SCRIPT.act("Alex offers", () -> {
            if (hasCoins()) alex.offerMoney(640);
            else alex.offerMoney(0, 9, 3);
        });
        Currency[] before = new Currency[1];
        SCRIPT.act("the file", () -> {
            before[0] = Currency.current();
            if (start == 1) CoinTests.inFile("currency=EMERALDS", "preset=RPG");
            else if (start == 2) CoinTests.inFile("currency=COINS", "preset=VANILLA");
            else pack("{\"emerald_value\": 100, \"coins\": [{\"item\": \"minecraft:gold_ingot\", \"value\": 100, \"name\": \"Crowns\"}, {\"item\": \"minecraft:gold_nugget\", \"value\": 1, \"name\": \"Pennies\"}]}");
        });
        waitFor("the server has read it", () -> start == 3 ? !Mods.get(CurrencyFile.class, "next").equals(Mods.get(CurrencyFile.class, "content")) : Services.CONFIG.usesCoinsNext() != Services.CONFIG.usesCoins() && Services.CONFIG.presetChangesNext());
        SCRIPT.pause(130); // and nobody can agree before the quiet seconds are over
        SCRIPT.act("nothing has changed", () -> {
            SCRIPT.check("the same money", before[0].equals(Currency.current()));
            SCRIPT.same("the same extras", Services.CONFIG.hasFunds() + " " + Services.CONFIG.limitsTrades() + " " + Services.CONFIG.hasSales(), start == 2 ? "true true true" : "false false false");
            Wire.write("before_" + start, CoinTests.purse(player("Dev1")) + " " + CoinTests.purse(player("Dev2")) + " " + player("Dev1").getInventory().countItem(Items.EMERALD));
            buy("after the file has changed", hasCoins() ? 2 : 0, 2, hasCoins() ? 70 : 0);
            cara.close();
            alex.confirm();
            Wire.write("changed_" + start, "");
        });
        waitFor("Dev1 has traded", () -> Wire.has("traded_Dev1_" + start));
        waitFor("Dev2 has traded", () -> Wire.has("traded_Dev2_" + start));
        SCRIPT.act("the old prices", () -> {
            alex.read();
            ServerPlayer first = player("Dev1"), second = player("Dev2");
            String[] was = Wire.read("before_" + start).split(" ");
            SCRIPT.same("Dev1 has paid for 18 bread", (Long.parseLong(was[0]) - CoinTests.purse(first)) + " bronze " + (Integer.parseInt(was[2]) - first.getInventory().countItem(Items.EMERALD)) + " emeralds " + first.getInventory().countItem(Items.BREAD) + " bread",
                hasCoins() ? "30 bronze 0 emeralds " + 18 * start + " bread" : "0 bronze 3 emeralds 36 bread");
            SCRIPT.same("Dev2 has got", (CoinTests.purse(second) - Long.parseLong(was[1])) + " bronze, diamonds left " + second.getInventory().countItem(Items.DIAMOND) + ", iron " + second.getInventory().countItem(Items.IRON_INGOT),
                (hasCoins() ? 640 : 0) + " bronze, diamonds left " + (20 - start) + ", iron " + (start > 1 ? 3 : 0));
        });
    }

    /** Cara at the shop of Dev1: apples for money, pearls for 2 emeralds that are only items there. */
    private static void buy(String what, int apples, int pearls, int bronze) {
        long purse = CoinTests.purse(cara.player()), income = shop().income();
        if (apples > 0) SCRIPT.same(what + ", apples", cara.stallTrade(Market.line(shop().rows().get(0), apples)), TradeReason.OK);
        else SCRIPT.check(what + ", apples for money without coins", !cara.stallTrade(Market.line(shop().rows().get(0), 1)).ok());
        if (pearls > 0) SCRIPT.same(what + ", pearls", cara.stallTrade(Market.line(shop().rows().get(1), pearls, hasCoins() ? new int[] {9, 2 * pearls} : new int[0])), TradeReason.OK); // with emeralds nobody has to name them
        SCRIPT.same(what + ", paid", purse - CoinTests.purse(cara.player()) + " " + (shop().income() - income), bronze + " " + bronze);
    }

    /** A file with a mistake is named and changes nothing, and a single switch counts at once. */
    private static void theRestOfThePack() {
        SCRIPT.act("a wrong file", () -> pack("{\"emerald_value\": 0, \"coins\": []}"));
        waitFor("Dev1 reads what is wrong", () -> Wire.has("wrong"));
        SCRIPT.act("still the same", () -> {
            SCRIPT.same("the wrong file changes nothing", Currency.current().coins().size() + " " + Currency.current().emeraldValue(), "3 10");
            pack("{\"emerald_value\": 100, \"coins\": [{\"item\": \"minecraft:gold_ingot\", \"value\": 100, \"name\": \"Crowns\"}, {\"item\": \"minecraft:gold_nugget\", \"value\": 1, \"name\": \"Pennies\"}]}");
            CoinTests.inFile("sales=ON");
        });
        waitFor("sales are on at once", Services.CONFIG::hasSales);
        SCRIPT.act("off again", () -> CoinTests.inFile("sales=OFF"));
        waitFor("and off", () -> !Services.CONFIG.hasSales());
        SCRIPT.act("the switch", () -> SCRIPT.check("a single switch counts at once", !Services.CONFIG.hasSales()));
        waitFor("the right file is read", () -> !Mods.get(CurrencyFile.class, "next").equals(Mods.get(CurrencyFile.class, "content")));
    }

    private static void end() {
        Wire.remove("up"); // nobody knocks before the next one is there
        Wire.write("state_" + start, state());
        TestMod.LOG.info("[RESULT] start {}: {} checks, {} failures", start, SCRIPT.checks, SCRIPT.failures);
        if (start == STARTS) Wire.write("done", "");
        if (start == 1) {
            server.saveEverything(true, true, true);
            Runtime.getRuntime().halt(0); // dies, and the next start already has the other file
        } else server.halt(false);
    }
}
