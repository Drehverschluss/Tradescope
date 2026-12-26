package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;

/**
 * What a pack leaves out when somebody chooses from a list, like single affixes: config/tradescope/lists, one file for each property. They only exist after
 * /tradescope lists scan. The lists themselves always come from the running game, so nobody ever needs these files. An entry that is hidden still counts in every trader file.
 */
public final class ListFiles {
    private static final String FOLDER = "tradescope/lists";

    private ListFiles() {}

    static Path folder() {
        return Services.PLATFORM.configFolder().resolve(FOLDER);
    }

    private static String fileName(Property property) {
        return property.key().replace('/', '_').replace(':', '_') + ".json";
    }

    private static String shown(Property property) {
        return "config/" + FOLDER + "/" + fileName(property);
    }

    /** Null if there is none. */
    @Nullable
    private static Map<String, Boolean> read(Property property) throws IOException {
        Path file = folder().resolve(fileName(property));
        if (!Files.exists(file)) return null;
        try (Reader reader = Files.newBufferedReader(file)) {
            reader.mark(1);
            if (reader.read() != '\uFEFF') reader.reset(); // some editors put an invisible sign at the start
            if (!(JsonParser.parseReader(reader) instanceof JsonObject json)) throw new JsonParseException("expected { \"entry\": true }");
            Map<String, Boolean> entries = new TreeMap<>();
            for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                if (!(entry.getValue() instanceof JsonPrimitive value) || !value.isBoolean()) throw new JsonParseException("expected true or false for \"" + entry.getKey() + "\"");
                entries.put(entry.getKey(), value.getAsBoolean());
            }
            return entries;
        }
    }

    private static String reason(Exception e) {
        return "" + (e.getCause() == null ? e : e.getCause()).getMessage();
    }

    /** What is hidden, by property. A file that cannot be read hides nothing. */
    static Map<String, Set<String>> read(Collection<Property> properties, List<String> problems) {
        Map<String, Set<String>> hidden = new HashMap<>();
        for (Property property : properties) {
            if (property.known().isEmpty()) continue;
            try {
                Map<String, Boolean> entries = read(property);
                if (entries == null) continue;
                Set<String> off = entries.entrySet().stream().filter(entry -> !entry.getValue()).map(Map.Entry::getKey).collect(Collectors.toUnmodifiableSet());
                if (!off.isEmpty()) hidden.put(property.key(), off);
            } catch (IOException | JsonParseException | IllegalStateException e) {
                problems.add(shown(property) + ": cannot be read, everything is shown: " + reason(e));
            }
        }
        return hidden;
    }

    // ---------------------------------------------------------------- the command

    /** @param problem why nothing was written, null if it was */
    public record Scan(Property property, int added, int there, int hidden, int gone, @Nullable String problem) {}

    /** Writes a file for every list there is. What stands in one already is never changed, only new entries are added. */
    public static List<Scan> scan(PropertySet set) {
        List<Scan> scans = new ArrayList<>();
        for (Property property : set.sorted()) {
            Set<String> known = property.entries().keySet();
            if (known.isEmpty()) continue;
            try {
                Map<String, Boolean> before = read(property), all = new TreeMap<>();
                if (before != null) all.putAll(before);
                known.forEach(entry -> all.putIfAbsent(entry, true));
                int added = all.size() - (before == null ? 0 : before.size());
                if (before == null || added > 0) write(property, all);
                scans.add(new Scan(property, added, known.size(), (int) known.stream().filter(entry -> !all.get(entry)).count(), all.size() - known.size(), null));
            } catch (IOException | JsonParseException | IllegalStateException e) {
                scans.add(new Scan(property, 0, known.size(), 0, 0, reason(e)));
            }
        }
        return scans;
    }

    private static void write(Property property, Map<String, Boolean> entries) throws IOException {
        Files.createDirectories(folder());
        String text = entries.entrySet().stream().map(entry -> "  " + new JsonPrimitive(entry.getKey()) + ": " + entry.getValue()).collect(Collectors.joining(",\n", "{\n", "\n}\n"));
        Path unfinished = folder().resolve(fileName(property) + ".tmp");
        Files.writeString(unfinished, text);
        Files.move(unfinished, folder().resolve(fileName(property)), StandardCopyOption.REPLACE_EXISTING);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("lists").requires(source -> source.hasPermission(2)).then(Commands.literal("scan").executes(ListFiles::scan));
    }

    private static MutableComponent text(String key, String english, Object... args) {
        return Component.translatableWithFallback("tradescope.lists." + key, english, args);
    }

    private static int scan(CommandContext<CommandSourceStack> context) {
        MinecraftServer server = context.getSource().getServer();
        List<Scan> scans = scan(PropertyFiles.current());
        for (Scan scan : scans) {
            if (scan.problem != null) {
                Constants.LOG.warn("{}: {}", shown(scan.property), scan.problem);
                context.getSource().sendFailure(text("broken", "%s cannot be read, it was not changed: %s", shown(scan.property), scan.problem));
            } else context.getSource().sendSystemMessage(text("scan", "%s: %s new, %s there, %s hidden, %s not in the game right now", scan.property.title(), scan.added, scan.there, scan.hidden, scan.gone).withStyle(ChatFormatting.GRAY));
        }
        context.getSource().sendSuccess(() -> text("done", "The lists are in %s. Write false behind what nobody should see, then /reload.", "config/" + FOLDER), true);
        PropertyFiles.apply(server); // whatever stands in them counts at once
        return scans.size();
    }
}
