package com.drehverschluss.tradescope.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Small notes between the dedicated server and its client, as files in a folder both know. */
final class Wire {
    static final int PORT = 25599;
    /** Rounds in which the client loses the connection right after its request. */
    static final int ROUNDS = 4;
    /** For two clients that trade with each other: milliseconds in each direction. Here, because a server must not load the class of the client. */
    static final int[] DELAYS = {100, 500};
    private static final Path FOLDER = Path.of(System.getProperty("tradescope.notes", "."));

    private Wire() {}

    static void remove(String name) {
        try {
            Files.deleteIfExists(FOLDER.resolve(name));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static void write(String name, String text) {
        try {
            Files.createDirectories(FOLDER);
            Path unfinished = FOLDER.resolve(name + ".part");
            Files.writeString(unfinished, text);
            Files.move(unfinished, FOLDER.resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean has(String name) {
        return Files.exists(FOLDER.resolve(name));
    }

    static String read(String name) {
        try {
            return Files.readString(FOLDER.resolve(name));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
