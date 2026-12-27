package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.SafeFiles;
import com.drehverschluss.tradescope.wanted.PlayerJson;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.PropertySet;

import com.drehverschluss.tradescope.wanted.Template;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.drehverschluss.tradescope.wanted.WantedException;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Conditions players have kept under a name for their stalls. They belong to the player and are saved with the world, so they are there at every own stall, and neither death
 * nor another dimension takes them away. Those of the server ({@link com.drehverschluss.tradescope.wanted.TemplateFiles}) are something else, no player ever sees them here.
 */
public final class StallTemplates extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_templates";
    /** Letters of the conditions. */
    static final int MOST_LETTERS = Wish.MOST_LETTERS;

    private final Map<UUID, List<Template>> players = new HashMap<>();

    private StallTemplates() {}

    private static StallTemplates of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(StallTemplates::new, StallTemplates::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE), FILE);
    }

    /** By name. */
    public static List<Template> all(MinecraftServer server, UUID player) {
        return List.copyOf(of(server).players.getOrDefault(player, List.of()));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("tradescope." + key, args);
    }

    /**
     * Whoever calls this has checked that the player stands at an own stall.
     *
     * @param overwrite the player knows that there is one with this name. That is always possible, also with more than this stall has room for.
     * @param most      how many the player can have, below 0 without an end
     * @return why nothing was kept, null if it was
     */
    @Nullable
    static Component save(MinecraftServer server, UUID player, String typed, String written, boolean overwrite, int most) {
        String name = SafeFiles.shownName(typed);
        if (name == null) return text("editor.answer.name");
        JsonObject with = PlayerJson.read(written, MOST_LETTERS);
        if (with == null || with.isEmpty() || !isUsable(with)) return text("editor.answer.no_template");
        StallTemplates all = of(server);
        List<Template> own = new ArrayList<>(all.players.getOrDefault(player, List.of()));
        Template before = own.stream().filter(one -> one.name().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (before != null && !overwrite) return text("editor.answer.name_taken", name);
        if (before == null && most >= 0 && own.size() >= most) return text("stall.answer.templates_full", most);
        own.remove(before);
        own.add(template(name, with));
        own.sort(Comparator.comparing(one -> one.name().toLowerCase(Locale.ROOT)));
        all.players.put(player, List.copyOf(own));
        all.setDirty();
        return null;
    }

    static void delete(MinecraftServer server, UUID player, String id) {
        StallTemplates all = of(server);
        List<Template> own = all.players.getOrDefault(player, List.of()), left = own.stream().filter(one -> !one.id().equals(id)).toList();
        if (left.size() == own.size()) return;
        if (left.isEmpty()) all.players.remove(player);
        else all.players.put(player, left);
        all.setDirty();
    }

    /** A player has no two with the same name. */
    private static Template template(String name, JsonObject with) {
        return new Template(name.toLowerCase(Locale.ROOT), name, with);
    }

    /** Only what the window can show. Something of a mod that is not there may stand in it, it is left out when somebody uses the template. */
    private static boolean isUsable(JsonObject with) {
        PropertySet set = PropertyFiles.current();
        for (String key : with.keySet()) {
            if (set.missing().containsKey(key)) continue;
            if (!Wish.isForPlayers(key, set)) return false;
            try {
                Wanted.check(key, with.get(key), set);
            } catch (WantedException e) {
                if (e.missing() == null) return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- saving

    private static StallTemplates load(CompoundTag tag, HolderLookup.Provider registries) {
        StallTemplates all = new StallTemplates();
        CompoundTag players = tag.getCompound("players");
        for (String id : players.getAllKeys()) {
            List<Template> own = new ArrayList<>();
            for (Tag one : players.getList(id, Tag.TAG_COMPOUND)) {
                CompoundTag saved = (CompoundTag) one;
                JsonObject with = PlayerJson.read(saved.getString("with"), MOST_LETTERS);
                if (with != null) own.add(template(saved.getString("name"), with));
            }
            try {
                if (!own.isEmpty()) all.players.put(UUID.fromString(id), List.copyOf(own));
            } catch (IllegalArgumentException e) {
                Constants.LOG.warn("Templates of nobody are left out: {}", id);
            }
        }
        return all;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        players.forEach((player, own) -> {
            ListTag list = new ListTag();
            for (Template one : own) {
                CompoundTag saved = new CompoundTag();
                saved.putString("name", one.name());
                saved.putString("with", one.with().toString());
                list.add(saved);
            }
            all.put(player.toString(), list);
        });
        tag.put("players", all);
        return tag;
    }
}
