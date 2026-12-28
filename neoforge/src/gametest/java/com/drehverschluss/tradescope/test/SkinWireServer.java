package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.skin.Unlock.Way;
import com.drehverschluss.tradescope.skin.model.SkinImport;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.authlib.GameProfile;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Skins of a server, as docs/stall-skins.md says: the first start reads in a model, makes the zip with the command, puts the folders into the data packs of the world and writes the lines
 * into server.properties. The second start has the skins, and a small web server hands out the zip. The real client ({@link SkinWire}) has none of the files.
 */
final class SkinWireServer {
    static final int PORT = 25595, WEB = 25594;
    static final BlockPos OCEAN = new BlockPos(0, -60, 3), WHEEL = new BlockPos(5, -60, 3), SHOP = new BlockPos(-5, -60, 3);
    static final ResourceLocation COLORS = ResourceLocation.fromNamespaceAndPath("my_pack", "ocean"), MODEL = ResourceLocation.fromNamespaceAndPath("my_pack", "pinwheel");
    private static final Script S = new Script();
    private static MinecraftServer server;
    private static boolean started;
    static int downloads;
    private static HttpServer web;

    private SkinWireServer() {}

    static void tick(MinecraftServer running) {
        server = running;
        if (!started) {
            started = true;
            try {
                if (!Wire.has("packed")) {
                    prepare();
                    return;
                }
                web();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            script();
            Wire.write("up", "");
        }
        S.run();
    }

    private static Path zip() {
        return SkinImport.packs().resolveSibling("skin_packs.zip");
    }

    /** Everything an operator does before the players come. */
    private static void prepare() throws IOException {
        Files.createDirectories(SkinImport.folder());
        try (InputStream model = SkinWireServer.class.getResourceAsStream("/skin_wire/pinwheel.bbmodel")) {
            Files.write(SkinImport.folder().resolve("pinwheel.bbmodel"), model.readAllBytes());
        }
        SkinImport.Result result = SkinImport.run("pinwheel", MODEL, true);
        S.check("the model: " + result.problems(), result.problems().isEmpty());
        Path colors = SkinImport.packs().resolve("example_pack");
        write(colors.resolve("pack.mcmeta"), "{\"pack\": {\"description\": \"ocean\", \"pack_format\": 34, \"supported_formats\": [34, 48]}}");
        write(colors.resolve("data/my_pack/tradescope/stall_skins/ocean.json"), "{\"name\": \"Ocean\", \"order\": 100, \"unlock\": \"always\"}");
        write(colors.resolve("assets/my_pack/tradescope/stall_skins/ocean.json"), "{\"counter\": \"minecraft:block/prismarine_bricks\", \"counter_master\": \"minecraft:block/dark_prismarine\", \"posts\": \"minecraft:block/stripped_warped_stem\", \"cloth\": \"minecraft:block/cyan_wool\", \"cloth_2\": \"minecraft:block/white_wool\", \"trim\": \"minecraft:block/sea_lantern\", \"lantern\": \"minecraft:soul_lantern\"}");
        List<String> said = new ArrayList<>();
        S.same("/tradescope skin pack", SkinTests.run(server, 2, said, "tradescope skin pack"), 2);
        String sum = said.stream().filter(line -> line.startsWith("SHA-1: ")).findFirst().orElse("SHA-1: ?").substring(7);
        TestMod.LOG.info("[INFO] {}, {} bytes", said, Files.size(zip()));
        Path packs = server.getWorldPath(LevelResource.DATAPACK_DIR);
        for (Path pack : List.of(colors, result.pack())) copy(pack, packs.resolve(pack.getFileName()));
        Path properties = Path.of("server.properties");
        Files.writeString(properties, Files.readString(properties).replaceAll("(?m)^(resource-pack|require-resource-pack).*\\R", "") + "\nresource-pack=http\\://127.0.0.1\\:" + WEB + "/skin_packs.zip\nresource-pack-sha1=" + sum + "\nrequire-resource-pack=false\n");
        Wire.write("packed", S.checks + " " + S.failures);
        TestMod.LOG.info("[RESULT] server with skins, first start: {} checks, {} failures", S.checks, S.failures);
        server.halt(false);
    }

    private static void write(Path path, String text) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                Path target = to.resolve(from.relativize(path).toString());
                Files.createDirectories(target.getParent());
                Files.copy(path, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void web() throws IOException {
        byte[] content = Files.readAllBytes(zip());
        web = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), WEB), 0);
        web.createContext("/skin_packs.zip", exchange -> {
            downloads++;
            exchange.getResponseHeaders().add("Content-Type", "application/zip");
            exchange.sendResponseHeaders(200, content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        web.setExecutor(java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "web");
            thread.setDaemon(true);
            return thread;
        }));
        web.start();
    }

    private static ServerPlayer player() {
        return server.getPlayerList().getPlayerByName("Dev1");
    }

    private static StallEntity stall(BlockPos main) {
        return server.overworld().getBlockEntity(main) instanceof StallEntity stall ? stall : null;
    }

    private static void script() {
        String[] before = Wire.read("packed").split(" ");
        S.checks += Integer.parseInt(before[0]);
        S.failures += Integer.parseInt(before[1]);
        S.act("the skins", () -> S.check("both skins are there: " + Skins.all().stream().map(skin -> skin.id().toString()).toList(), Skins.isThere(COLORS) && Skins.isThere(MODEL)));
        for (int round = 1; round <= 2; round++) {
            int number = round;
            S.step("a client", 240_000, () -> {}, () -> player() != null && player().tickCount > 20);
            S.act("stalls", () -> build(number == 1));
            S.act("ready", () -> Wire.write("ready" + number, ""));
            if (number == 2) for (boolean off : new boolean[] {true, false}) {
                S.step("saving the config", 200_000, () -> {}, () -> Wire.has(off ? "off" : "on"));
                S.act("saved", () -> disable(off));
            }
            S.step("traded", 200_000, () -> {}, () -> Wire.has("traded" + number));
            S.act("goods", () -> {
                S.same("bread the player has bought", player().getInventory().countItem(Items.BREAD), number);
                S.same("sales at this stall", ((List<?>) stall(SHOP).shop().earnings()).size() > 0, true);
            });
            if (number == 1) {
                S.step("once more", 120_000, () -> {}, () -> Wire.has("push"));
                S.act("the same pack while playing", () -> server.getServerResourcePack().ifPresent(pack -> player().connection.send(new ClientboundResourcePackPushPacket(UUID.randomUUID(), pack.url(), pack.hash(), false, Optional.empty()))));
            }
            S.step("the client has left", 300_000, () -> {}, () -> player() == null);
        }
        S.act("done", () -> {
            S.check("the zip was fetched, and nothing else: " + downloads + " times", downloads >= 1);
            TestMod.LOG.info("[RESULT] server with skins: {} checks, {} failures", S.checks, S.failures);
            web.stop(0); // its thread would keep the process alive
            Wire.write("done", "");
            int failures = S.failures;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> Runtime.getRuntime().halt(failures == 0 ? 0 : 1)));
            server.halt(false);
        });
    }

    /** With a text editor. */
    private static void disable(boolean off) {
        Path file = Path.of("config/tradescope-server.toml");
        try {
            String text = Files.readString(file), now = text.replaceAll("disabledSkins = \\[.*]", "disabledSkins = [" + (off ? "\"" + MODEL + "\"" : "") + "]");
            S.check("the line is in the file", !now.equals(text));
            Files.writeString(file, now);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void build(boolean first) {
        ServerPlayer player = player();
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, Stalls.toItem(StallData.NEW.withTier(3).withSkin(Optional.of(MODEL))));
        player.getInventory().setItem(9, new ItemStack(Items.EMERALD, 10));
        if (!first) player.getInventory().setItem(10, new ItemStack(Items.BREAD, 1));
        for (ResourceLocation skin : new ResourceLocation[] {SkinTests.own("nether"), SkinTests.own("end")}) SkinUnlocks.unlock(server, player.getUUID(), skin, Way.COMMAND);
        player.teleportTo(server.overworld(), 0.5, -60, -1.5, 0, 5);
        server.overworld().setDayTime(5000);
        if (!first) return;
        GameProfile alex = new GameProfile(UUID.nameUUIDFromBytes("Alex".getBytes()), "Alex");
        Stalls.place(server.overworld(), OCEAN, Direction.NORTH, StallData.NEW.withTier(5).withOwner(player.getGameProfile()).withKeeper(StallData.Keeper.OWNER).withSkin(Optional.of(COLORS)));
        Stalls.place(server.overworld(), WHEEL, Direction.NORTH, StallData.NEW.withTier(4).withOwner(player.getGameProfile()).withKeeper(StallData.Keeper.OWNER).withSkin(Optional.of(MODEL)));
        Stalls.place(server.overworld(), SHOP, Direction.NORTH, StallData.NEW.withTier(3).withOwner(alex).withKeeper(StallData.Keeper.OWNER).withSkin(Optional.of(MODEL)));
        SkinUnlocks.unlock(server, alex.getId(), MODEL, Way.COMMAND);
        Mods.call(stall(SHOP).shop(), "add", false, new ItemStack(Items.BREAD), 1, List.of(new ItemStack(Items.EMERALD, 1)), List.of(new ItemStack(Items.BREAD, 20)));
    }
}
