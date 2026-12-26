package com.drehverschluss.tradescope.platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.annotation.Nullable;

/** Files players make from inside the game: names nobody can leave a folder with, never half a file, and a copy of everything that is replaced or deleted. */
public final class SafeFiles {
    /** Copies that are kept of each file. */
    public static final int BACKUPS = 10;
    /** What somebody types as a name. */
    public static final int LONGEST_NAME = 32;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS"); // sorted by name is sorted by age
    private static final Pattern BACKUP_NAME = Pattern.compile("\\d{4}(-\\d\\d){2}_(\\d\\d-){3}\\d{3}\\.json");
    /** Windows cannot have files with these names. */
    private static final Pattern DEVICE = Pattern.compile("con|prn|aux|nul|com\\d|lpt\\d");

    private SafeFiles() {}

    /** A name the way it is shown: one line without colors. Null if nothing is left of it or it is too long. */
    @Nullable
    public static String shownName(String typed) {
        String name = typed.replaceAll("\u00a7.?", "").replaceAll("[\\p{Cntrl}\\p{Cf}\\s]+", " ").strip();
        return name.isEmpty() || name.length() > LONGEST_NAME ? null : name;
    }

    /** A file name out of a name somebody has typed, without the end: only a-z, 0-9 and _. */
    public static String fileName(String typed, String otherwise) {
        String plain = typed.toLowerCase(Locale.ROOT).replace("\u00e4", "ae").replace("\u00f6", "oe").replace("\u00fc", "ue").replace("\u00df", "ss");
        plain = Normalizer.normalize(plain, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return plain.isEmpty() ? otherwise : DEVICE.matcher(plain).matches() ? plain + "_" : plain;
    }

    /** So nobody ever reads half a file. */
    public static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path unfinished = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.writeString(unfinished, text);
            Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(unfinished);
        }
    }

    /** Keeps a copy, the oldest ones of the same folder go. */
    public static void backup(Path folder, byte[] content) throws IOException {
        Files.createDirectories(folder);
        LocalDateTime now = LocalDateTime.now();
        while (Files.exists(folder.resolve(now.format(TIME) + ".json"))) now = now.plusNanos(1_000_000);
        Files.write(folder.resolve(now.format(TIME) + ".json"), content);
        try (Stream<Path> files = Files.list(folder)) {
            List<Path> copies = files.filter(file -> BACKUP_NAME.matcher(file.getFileName().toString()).matches()).sorted(Comparator.reverseOrder()).toList();
            for (Path old : copies.subList(Math.min(BACKUPS, copies.size()), copies.size())) Files.delete(old);
        }
    }
}
