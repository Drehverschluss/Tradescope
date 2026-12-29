package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.test.Ledger.Booked;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

/**
 * A dedicated server with a real client that loses its connection right after a trade (A3), and a server that dies right after
 * a trade and starts again (A5).
 */
final class WireServer {
    private static final Script SCRIPT = new Script();
    private static final String CRASHED = "crashed";
    private static MinecraftServer server;
    private static Villager villager;
    private static Ledger before;
    private static boolean started;

    private WireServer() {}

    static void tick(MinecraftServer running) {
        server = running;
        if (!started) {
            started = true;
            Wire.write("up", "");
            if (Wire.has(CRASHED)) afterTheCrash();
            else {
                editor();
                for (int round = 1; round <= Wire.ROUNDS; round++) connectionLost(round);
                crash();
            }
        }
        SCRIPT.run();
    }

    private static ServerPlayer player() {
        return server.getPlayerList().getPlayers().isEmpty() ? null : server.getPlayerList().getPlayers().getFirst();
    }

    private static void joined() {
        SCRIPT.step("client joins", 240_000, () -> {}, () -> player() != null && player().tickCount > 40);
    }

    private static void offerTrade(String name) {
        SCRIPT.act(name, () -> {
            ServerPlayer player = player();
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.getInventory().setItem(12, new ItemStack(Items.WHEAT, 64));
            player.getInventory().setItem(16, new ItemStack(Items.EMERALD, 20));
            player.getInventory().setItem(26, InventoryTests.named("B"));
            player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
            villager = EntityType.VILLAGER.create(player.serverLevel());
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            villager.setOffers(Deals.all());
            villager.setNoAi(true);
            villager.setPersistenceRequired();
            villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
            player.serverLevel().addFreshEntity(villager);
            before = Ledger.of(player);
        });
        SCRIPT.pause(20);
    }

    /** The editor over a real connection: a draft in several parts, a connection that ends with a draft and an item in the hand, and the draft afterwards. */
    private static void editor() {
        joined();
        SCRIPT.act("editor", () -> {
            Files.use(server);
            ServerPlayer player = player();
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().clearContent();
            player.getInventory().setItem(9, InventoryTests.named("B"));
            player.getInventory().setItem(10, largeBook());
            player.getInventory().setItem(11, new ItemStack(Items.DIAMOND, 5));
            librarian(player);
        });
        for (String step : new String[] {"saved", "again"}) {
            SCRIPT.act("open", () -> { before = Ledger.of(player()); player().interactOn(villager, InteractionHand.MAIN_HAND); });
            if (step.equals("saved")) {
                SCRIPT.step("the first draft", 120_000, () -> {}, () -> Wire.has("editor_saved"));
                SCRIPT.act("file", () -> SCRIPT.check("a draft in several parts has arrived: " + size(), size() > 60_000 && file().contains("\"price\": 7")));
                SCRIPT.step("the connection ends", 60_000, () -> {}, () -> player() == null);
                joined();
                // The game throws down what hangs at the mouse when the connection ends, also out of a chest.
                SCRIPT.act("pick it up", () -> player().serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(player().blockPosition()).inflate(20)).forEach(item -> { item.setNoPickUpDelay(); item.setPos(player().position()); }));
                SCRIPT.pause(20);
                SCRIPT.act("inventory", () -> SCRIPT.check("nothing made or lost with a draft and an item in the hand", Ledger.compare(before, Ledger.of(player()), List.of(), null) == null));
                SCRIPT.act("back into its slot", () -> { // it was picked up into the first free one
                    for (int i = 0; i < 36; i++) if (i != 11 && player().getInventory().getItem(i).is(Items.DIAMOND)) player().getInventory().setItem(11, player().getInventory().removeItemNoUpdate(i));
                    SCRIPT.same("the diamonds", player().getInventory().getItem(11).getCount(), 5);
                });
                SCRIPT.pause(5);
            } else {
                SCRIPT.step("the kept draft", 120_000, () -> {}, () -> Wire.has("editor_again"));
                SCRIPT.act("file", () -> SCRIPT.check("the draft was saved after coming back", file().contains("\"price\": 8") && file().contains("minecraft:diamond\"")));
                SCRIPT.act("close", () -> { player().closeContainer(); Files.use(server); });
            }
        }
        SCRIPT.pause(20);
    }

    private static void librarian(ServerPlayer player) {
        player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
        villager = EntityType.VILLAGER.create(player.serverLevel());
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.LIBRARIAN));
        villager.setNoAi(true);
        villager.setPersistenceRequired();
        villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
        player.serverLevel().addFreshEntity(villager);
    }

    private static ItemStack largeBook() {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        List<Filterable<Component>> pages = java.util.stream.IntStream.range(0, 100).mapToObj(page -> Filterable.<Component>passThrough(Component.literal(("Page " + page + " ").repeat(80)))).toList();
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Long"), "Me", 0, pages, true));
        return book;
    }

    private static String file() {
        return Files.all().getOrDefault("traders/minecraft_librarian.json", "");
    }

    private static int size() {
        return file().length();
    }

    /** Before plus what was booked is what the player has now, and the client shows the same. */
    private static void count(String name) {
        List<Booked> booked = villager.getOffers().stream().filter(offer -> offer.getUses() > 0).map(offer -> new Booked(offer.getCostA(), offer.getCostB(), offer.getResult(), offer.getUses())).toList();
        String wrong = Ledger.compare(before, Ledger.of(player()), booked, null);
        SCRIPT.check(name + ": booked " + villager.getOffers().stream().mapToInt(MerchantOffer::getUses).sum() + " bundles, " + (wrong == null ? "nothing made or lost" : wrong), wrong == null);
    }

    private static void connectionLost(int round) {
        joined();
        offerTrade("round " + round);
        SCRIPT.step("client trades and is gone", 60_000, () -> player().interactOn(villager, InteractionHand.MAIN_HAND), () -> player() == null);
        SCRIPT.pause(5);
        SCRIPT.act("merchant", () -> SCRIPT.check("round " + round + ": the merchant is free again", villager.getTradingPlayer() == null));
        joined();
        SCRIPT.step("client says what it shows", 60_000, () -> {}, () -> Wire.has("round" + round));
        SCRIPT.act("count", () -> {
            count("round " + round + ", connection lost");
            SCRIPT.same("round " + round + ": the client shows after coming back", Wire.read("round" + round), inventory(player()));
        });
    }

    static String inventory(net.minecraft.world.entity.player.Player player) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 41; i++) if (!player.getInventory().getItem(i).isEmpty()) text.append(i).append(' ').append(player.getInventory().getItem(i)).append(", ");
        return text.toString();
    }

    private static void crash() {
        joined();
        offerTrade("crash");
        SCRIPT.act("save", () -> { server.saveEverything(true, true, true); player().interactOn(villager, InteractionHand.MAIN_HAND); });
        SCRIPT.step("trade, then the server dies", 60_000, () -> {}, () -> {
            if (villager.getOffers().stream().mapToInt(MerchantOffer::getUses).sum() == 0) return false;
            Wire.write(CRASHED, SCRIPT.checks + " " + SCRIPT.failures);
            TestMod.LOG.info("[INFO] the server dies in the tick of the trade");
            TestMod.LOG.info("[RESULT] server before the crash: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures);
            Wire.remove("up");
            Runtime.getRuntime().halt(0); // the second run reports what went wrong here: without it the client would wait for a server that never comes back
            return true;
        });
    }

    private static void afterTheCrash() {
        SCRIPT.failures += Integer.parseInt(Wire.read(CRASHED).split(" ")[1]);
        joined();
        SCRIPT.act("count", () -> {
            var villagers = player().serverLevel().getEntitiesOfClass(Villager.class, new AABB(player().blockPosition()).inflate(20));
            SCRIPT.same("one villager after the restart", villagers.size(), 1);
            villager = villagers.getFirst();
            before = new Ledger().add(new ItemStack(Items.WHEAT, 64), 1).add(new ItemStack(Items.EMERALD, 20), 1).add(InventoryTests.named("B"), 1);
            count("server died and started again");
        });
        SCRIPT.act("end", () -> {
            Wire.write("done", "");
            TestMod.LOG.info("[RESULT] server after the crash: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures);
        });
        SCRIPT.pause(40);
        SCRIPT.act("stop", () -> Runtime.getRuntime().halt(SCRIPT.failures == 0 ? 0 : 1));
    }
}
