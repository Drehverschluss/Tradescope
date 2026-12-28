package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.SafeFiles;
import com.drehverschluss.tradescope.platform.Services;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

/**
 * How players get skins, as an operator has set it with /tradescope skin condition: config/tradescope/skins.json, the name of the skin and the same as behind "unlock" in its own
 * file. It counts more than that file. Server only.
 */
final class SkinRules {
    private static final Gson PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

    private SkinRules() {}

    static Path file() {
        return Services.PLATFORM.configFolder().resolve("tradescope/skins.json");
    }

    /** Throws if somebody has made a mistake in it. */
    private static JsonObject read() throws IOException {
        Path file = file();
        return Files.exists(file) ? GsonHelper.parse(Files.readString(file)) : new JsonObject();
    }

    /** A mistake never gives a skin to anybody: then only a command does, and the log says why. */
    static Map<ResourceLocation, Unlock> all() {
        Map<ResourceLocation, Unlock> all = new HashMap<>();
        try {
            for (Map.Entry<String, JsonElement> one : read().entrySet()) {
                if (one.getKey().startsWith("_")) continue;
                ResourceLocation skin = ResourceLocation.tryParse(one.getKey());
                if (skin == null) {
                    Constants.LOG.warn("skins.json: \"{}\" is no name of a skin", one.getKey());
                    continue;
                }
                try {
                    all.put(skin, Unlock.read(one.getValue()));
                } catch (RuntimeException e) {
                    Constants.LOG.error("skins.json: {}: {}. Until this is right, only a command unlocks it", skin, e.getMessage());
                    all.put(skin, Unlock.COMMAND);
                }
            }
        } catch (IOException | JsonParseException e) {
            Constants.LOG.error("{} cannot be read, the conditions in it do not count: {}", file(), e.getMessage());
        }
        return all;
    }

    /** @param unlock null: what the file of the skin says counts again. Nothing is written if the file cannot be read, so nobody loses what is in it. */
    static void set(ResourceLocation skin, @Nullable JsonElement unlock) throws IOException {
        JsonObject all = read();
        if (unlock == null) all.remove(skin.toString());
        else all.add(skin.toString(), unlock);
        SafeFiles.write(file(), PRETTY.toJson(all) + "\n");
    }

    static boolean has(ResourceLocation skin) {
        try {
            return read().has(skin.toString());
        } catch (IOException | JsonParseException e) {
            return false;
        }
    }
}
