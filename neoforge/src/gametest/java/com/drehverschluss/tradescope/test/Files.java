package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.trader.OfferMark;
import com.drehverschluss.tradescope.trader.Report;
import com.drehverschluss.tradescope.trader.TraderFiles;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/** Trader files of a test, in the real config folder of the test run. */
final class Files {
    /** Entries that need it have "locked" in their id. */
    static final String ADVANCEMENT = "minecraft:nether/root";
    private static boolean used;

    private Files() {}

    /** Writes files (name and content, single quotes for double ones) and applies them. */
    static Report use(Scene scene, String... namesAndTexts) {
        return use(scene.level.getServer(), namesAndTexts);
    }

    static Report use(MinecraftServer server, String... namesAndTexts) {
        Map<String, String> files = new TreeMap<>();
        for (int i = 0; i < namesAndTexts.length; i += 2) files.put(namesAndTexts[i] + ".json", namesAndTexts[i + 1].replace('\'', '"'));
        delete();
        try {
            for (Map.Entry<String, String> file : files.entrySet()) {
                Path path = TraderFiles.folder().resolve(file.getKey());
                java.nio.file.Files.createDirectories(path.getParent());
                java.nio.file.Files.writeString(path, file.getValue());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        used = true;
        return TraderFiles.apply(server);
    }

    /** The folder with everything of Tradescope that the editor writes. */
    static Path folder() {
        return TraderFiles.folder().getParent();
    }

    /** Every file in there with its content. */
    static Map<String, String> all() {
        Map<String, String> all = new TreeMap<>();
        if (!java.nio.file.Files.isDirectory(folder())) return all;
        try (Stream<Path> files = java.nio.file.Files.walk(folder())) {
            for (Path file : files.filter(java.nio.file.Files::isRegularFile).toList()) {
                try {
                    all.put(folder().relativize(file).toString().replace('\\', '/'), java.nio.file.Files.readString(file));
                } catch (java.nio.file.NoSuchFileException e) {
                    // The game is saving at this very moment: the unfinished file has just got its real name.
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return all;
    }

    /** Changes a file without telling the game, like somebody with a text editor. */
    static void write(String name, String text) {
        try {
            java.nio.file.Files.createDirectories(TraderFiles.folder());
            java.nio.file.Files.writeString(TraderFiles.folder().resolve(name), text.replace('\'', '"'));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void delete() {
        delete(TraderFiles.folder());
        delete(folder().resolve("backup"));
        folder().resolve("check.txt").toFile().delete(); // a test that failed can leave it behind, and tests of the editor count all files
    }

    private static void delete(Path folder) {
        if (!java.nio.file.Files.isDirectory(folder)) return;
        try (Stream<Path> files = java.nio.file.Files.walk(folder)) {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) java.nio.file.Files.delete(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void deleteLists() {
        delete(folder().resolve("lists"));
    }

    static void clear(Scene scene) {
        if (!used) return;
        used = false;
        delete();
        TraderFiles.apply(scene.level.getServer());
    }

    static AdvancementHolder advancement(Scene scene, String id) {
        return scene.level.getServer().getAdvancements().get(ResourceLocation.parse(id));
    }

    static void unlock(Bot bot, boolean open) {
        unlock(bot, ADVANCEMENT, open);
    }

    static void unlock(Bot bot, String id, boolean open) {
        unlock(bot.player(), id, open);
    }

    static void unlock(ServerPlayer player, String id, boolean open) {
        AdvancementHolder advancement = player.server.getAdvancements().get(ResourceLocation.parse(id));
        for (String criterion : List.copyOf(advancement.value().criteria().keySet())) {
            if (open) player.getAdvancements().award(advancement, criterion);
            else player.getAdvancements().revoke(advancement, criterion);
        }
    }

    /** Written down once more for the check: the id says that it is locked, and the player does not have the advancement. */
    static boolean isLocked(Merchant merchant, MerchantOffer offer) {
        OfferMark mark = OfferMark.of(offer);
        if (mark == null || !mark.entry().contains("locked") || !(merchant.getTradingPlayer() instanceof ServerPlayer player)) return false;
        return !player.getAdvancements().getOrStartProgress(player.server.getAdvancements().get(ResourceLocation.parse(ADVANCEMENT))).isDone();
    }

    /** Files for the farmer and the fletcher, each time with other prices. */
    static void random(Scene scene, Random random) {
        String file = """
            { 'trader': 'minecraft:%s', 'mode': '%s', 'levels': { '1': { 'pick_sells': 3, 'sells': [
              { 'id': 'locked_bread', 'item': 'minecraft:bread', 'count': 3, 'price': %d, 'limit': %d, 'requires': '%s' },
              { 'item': 'minecraft:cake', 'price': %d },
              { 'mystery': 'tradescope:%s', 'price': %d, 'limit': %d },
              { 'id': 'locked_swap', 'item': 'minecraft:gold_ingot', 'count': 2, 'extra': { 'item': 'minecraft:cobblestone', 'count': %d }, 'requires': '%s' },
              { 'item': 'minecraft:golden_apple', 'price': %d, 'extra': 'minecraft:book', 'chance': 'rare' } ],
              'buys': [
              { 'id': 'locked_wheat', 'item': 'minecraft:wheat', 'count': %d, 'price': 1, 'requires': '%s' },
              { 'match': '#tradescope:found/weapons', 'with': { 'durability': '50+' }, 'count': %d, 'price': %d, 'limit': %d },
              { 'id': 'locked_match', 'match': '*', 'with': { 'minecraft:repair_cost': '1+' }, 'price': %d, 'extra': { 'item': 'minecraft:cobblestone', 'count': %d }, 'requires': '%s' },
              { 'tag': 'minecraft:coals', 'count': %d, 'price': 2, 'limit': %d } ] } } }""";
        String[] texts = new String[4];
        for (int i = 0; i < 2; i++) {
            texts[i * 2] = "random" + i;
            texts[i * 2 + 1] = String.format(file, i == 0 ? "farmer" : "fletcher", random.nextBoolean() ? "add" : "replace", 1 + random.nextInt(4), 1 + random.nextInt(16), ADVANCEMENT,
                1 + random.nextInt(9), MysteryTests.KINDS.get(random.nextInt(5)), 1 + random.nextInt(70), 1 + random.nextInt(6), 1 + random.nextInt(12), ADVANCEMENT, 1 + random.nextInt(64), 1 + random.nextInt(30), ADVANCEMENT, 1 + random.nextInt(3), 1 + random.nextInt(9), 1 + random.nextInt(4), 1 + random.nextInt(9), 1 + random.nextInt(8), ADVANCEMENT, 1 + random.nextInt(20), 1 + random.nextInt(9));
        }
        Report report = use(scene, texts);
        Scene.check(report.problems().isEmpty(), "random files: " + report.problems());
    }

    /** The two offers above for everything with certain properties, worked out again without anything of Tradescope. */
    static boolean fitsRandom(net.minecraft.world.item.trading.MerchantOffer offer, net.minecraft.world.item.ItemStack stack) {
        String wants = String.valueOf(offer.getItemCostA().itemStack().get(net.minecraft.core.component.DataComponents.CUSTOM_DATA));
        if (wants.contains("repair_cost")) return stack.getOrDefault(net.minecraft.core.component.DataComponents.REPAIR_COST, 0) >= 1 && stack.getDamageValue() < Math.max(1, stack.getMaxDamage());
        return !wants.contains("found/weapons") || stack.is(net.minecraft.world.item.Items.DIAMOND_SWORD) && 2 * stack.getDamageValue() <= stack.getMaxDamage();
    }

    /** Written and read again like a region file does it. */
    static net.minecraft.nbt.CompoundTag throughBytes(net.minecraft.nbt.CompoundTag tag) {
        try {
            var bytes = new java.io.ByteArrayOutputStream();
            net.minecraft.nbt.NbtIo.writeCompressed(tag, bytes);
            return net.minecraft.nbt.NbtIo.readCompressed(new java.io.ByteArrayInputStream(bytes.toByteArray()), net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
