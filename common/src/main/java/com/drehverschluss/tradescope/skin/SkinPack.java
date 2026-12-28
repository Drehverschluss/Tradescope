package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.skin.model.SkinImport;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.resources.ResourceLocation;

/**
 * One resource pack out of all packs in config/tradescope/skin_packs, for the "resource-pack" of a server. The same files always give the same zip down to the last byte: sorted,
 * without the time of today and not compressed, because every version of Java may do that differently.
 */
final class SkinPack {
    private static final String ASSETS = "assets", META = "pack.mcmeta";
    private static final String DESCRIPTION = "{\n  \"pack\": {\n    \"description\": \"Skins for market stalls\",\n    \"pack_format\": 34\n  }\n}\n";
    /** Of all files together. The game takes no larger pack from a server. */
    private static final long LARGEST = 250L * 1024 * 1024;

    /**
     * @param packs   the folders with something in them
     * @param left    files that belong to the game or to another mod
     * @param clashes files that are different in two folders. Then nothing is written
     */
    record Result(Path file, String sha1, int files, List<String> packs, List<String> left, List<String> clashes) {}

    private SkinPack() {}

    /** Beside the folder with the packs. */
    static Path file() {
        return SkinImport.packs().resolveSibling("skin_packs.zip");
    }

    static Result write() throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        Map<String, String> from = new TreeMap<>();
        List<String> packs = new ArrayList<>(), left = new ArrayList<>(), clashes = new ArrayList<>();
        long size = 0;
        for (Path pack : list(SkinImport.packs())) {
            Path assets = pack.resolve(ASSETS);
            if (!Files.isDirectory(assets, LinkOption.NOFOLLOW_LINKS)) continue;
            String name = pack.getFileName().toString();
            packs.add(name);
            for (Path path : inside(assets)) {
                String place = pack.relativize(path).toString().replace('\\', '/');
                if (!isOwn(place)) {
                    left.add(place);
                    continue;
                }
                byte[] content = Files.readAllBytes(path);
                byte[] before = files.put(place, content);
                if (before != null && !Arrays.equals(before, content)) clashes.add(place + " (" + from.get(place) + ", " + name + ")");
                from.putIfAbsent(place, name);
                size += content.length;
                if (size > LARGEST) throw new IOException("more than " + LARGEST / 1024 / 1024 + " MB");
            }
        }
        if (files.isEmpty() || !clashes.isEmpty()) return new Result(file(), "", files.size(), packs, left, clashes);
        files.put(META, DESCRIPTION.getBytes(StandardCharsets.UTF_8));
        MessageDigest sha1 = sha1();
        Path unfinished = file().resolveSibling(file().getFileName() + ".tmp");
        try {
            try (OutputStream out = new java.security.DigestOutputStream(Files.newOutputStream(unfinished), sha1); ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
                zip.setMethod(ZipOutputStream.STORED);
                for (Map.Entry<String, byte[]> file : files.entrySet()) add(zip, file.getKey(), file.getValue());
            }
            Files.move(unfinished, file(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(unfinished);
        }
        return new Result(file(), HexFormat.of().formatHex(sha1.digest()), files.size() - 1, packs, left, clashes);
    }

    private static void add(ZipOutputStream zip, String name, byte[] content) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTimeLocal(LocalDateTime.of(1980, 1, 1, 0, 0));
        entry.setSize(content.length);
        entry.setCompressedSize(content.length);
        CRC32 sum = new CRC32();
        sum.update(content);
        entry.setCrc(sum.getValue());
        zip.putNextEntry(entry);
        zip.write(content);
        zip.closeEntry();
    }

    /**
     * Somebody may have copied a whole pack or the files of a mod in here. What is not made for a stall and lies under the name of the game or of a mod that is installed belongs to them,
     * and it would change more than the stalls. Skins only name such pictures.
     */
    static boolean isOwn(String place) {
        String[] parts = place.split("/", 3); // assets, namespace, the rest
        if (parts.length < 3 || !ResourceLocation.isValidNamespace(parts[1]) || !ResourceLocation.isValidPath(parts[2])) return false;
        if (parts[1].equals(ResourceLocation.DEFAULT_NAMESPACE)) return false;
        return parts[2].startsWith("tradescope/") || parts[2].startsWith("textures/block/stall/") || !Services.PLATFORM.isModLoaded(parts[1]);
    }

    private static List<Path> list(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(path -> Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
    }

    /** Links are not followed, so nothing from elsewhere gets in. */
    private static List<Path> inside(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
    }

    private static MessageDigest sha1() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(Constants.MOD_ID, e); // every Java has it
        }
    }
}
