package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.SafeFiles;
import com.drehverschluss.tradescope.platform.Services;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/**
 * The templates of a server, one small file for each in config/tradescope/templates. Everybody who may use the editor sees the same ones. A file that cannot be read is left
 * alone. Changed on the server thread only.
 */
public final class TemplateFiles {
    private static final String FOLDER = "tradescope/templates", BACKUP = "tradescope/backup/templates";

    private static volatile List<Template> all = List.of();

    private TemplateFiles() {}

    static Path folder() {
        return Services.PLATFORM.configFolder().resolve(FOLDER);
    }

    private static Path file(String id) {
        return folder().resolve(id + ".json");
    }

    /** By name. */
    public static List<Template> all() {
        return all;
    }

    public static void clear() {
        all = List.of();
    }

    /** At the start of the server and after /reload, when the properties are known. */
    public static void apply() {
        List<Template> read = new ArrayList<>();
        if (Files.isDirectory(folder())) try (Stream<Path> files = Files.list(folder())) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).sorted().toList()) {
                String id = file.getFileName().toString().replaceFirst("\\.json$", "");
                try {
                    read.add(read(id, new String(Files.readAllBytes(file), StandardCharsets.UTF_8)));
                } catch (IOException | JsonParseException | IllegalStateException | WantedException e) {
                    Constants.LOG.warn("Template config/{}/{}.json is left out: {}", FOLDER, id, (e.getCause() == null ? e : e.getCause()).getMessage());
                }
            }
        } catch (IOException e) {
            Constants.LOG.warn("The templates cannot be read", e);
        }
        read.sort(Comparator.comparing((Template one) -> one.name().toLowerCase(Locale.ROOT)).thenComparing(Template::id));
        all = List.copyOf(read);
    }

    private static Template read(String id, String text) throws WantedException {
        if (!(JsonParser.parseString(text.startsWith("\uFEFF") ? text.substring(1) : text) instanceof JsonObject json) || !(json.get("with") instanceof JsonObject with) || with.isEmpty()) throw new JsonParseException("expected { \"name\": \"...\", \"with\": { ... } }");
        String name = json.get("name") instanceof JsonPrimitive written ? SafeFiles.shownName(written.getAsString()) : null;
        if (with.toString().length() > Template.MOST_LETTERS) throw new JsonParseException("it is too long");
        check(with);
        return new Template(id, name == null ? id : name, with);
    }

    /** What belongs to a mod that is not there may stand in it: it is only left out when somebody uses the template. */
    private static void check(JsonObject with) throws WantedException {
        for (Map.Entry<String, JsonElement> one : with.entrySet()) try {
            Wanted.check(one.getKey(), one.getValue(), PropertyFiles.current());
        } catch (WantedException e) {
            if (e.missing() == null) throw e;
        }
    }

    @Nullable
    private static Template named(String name) {
        return all.stream().filter(one -> one.name().equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("tradescope.editor.answer." + key, args);
    }

    /**
     * Whoever calls this has checked that the player may do it.
     *
     * @param overwrite the player knows that there is one with this name
     * @return why nothing was written, null if it was
     */
    @Nullable
    public static Component save(String typed, @Nullable JsonObject with, boolean overwrite) {
        String name = SafeFiles.shownName(typed);
        if (name == null) return text("name");
        if (with == null || with.isEmpty() || with.toString().length() > Template.MOST_LETTERS) return text("no_template");
        try {
            check(with);
        } catch (WantedException e) {
            return text("no_template");
        }
        Template before = named(name);
        if (before != null && !overwrite) return text("name_taken", name);
        String usual = SafeFiles.fileName(name, "template"), id = before != null ? before.id() : usual;
        for (int n = 2; before == null && Files.exists(file(id)); n++) id = usual + "_" + n;
        JsonObject json = new JsonObject();
        json.addProperty("name", name);
        json.add("with", with);
        try {
            if (Files.exists(file(id))) SafeFiles.backup(backups(id), Files.readAllBytes(file(id)));
            SafeFiles.write(file(id), new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json) + "\n");
        } catch (IOException e) {
            Constants.LOG.error("Cannot write the template {}", id, e);
            return text("failed");
        }
        apply();
        return null;
    }

    /** One that is gone already is no mistake. Only something that was read from the folder can be named here, so nobody gets out of it. */
    @Nullable
    public static Component delete(String id) {
        if (all.stream().noneMatch(one -> one.id().equals(id))) return null;
        try {
            if (Files.exists(file(id))) {
                SafeFiles.backup(backups(id), Files.readAllBytes(file(id)));
                Files.delete(file(id));
            }
        } catch (IOException e) {
            Constants.LOG.error("Cannot delete the template {}", id, e);
            return text("failed");
        }
        apply();
        return null;
    }

    private static Path backups(String id) {
        return Services.PLATFORM.configFolder().resolve(BACKUP).resolve(id);
    }
}
