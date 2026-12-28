package com.drehverschluss.tradescope.client.editor;

import com.drehverschluss.tradescope.trader.DraftReader;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.gambler.OwnTrader;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.apache.commons.lang3.StringUtils;

/**
 * What the player has changed in the editor. Only a note on this side until the server has checked and saved it. Everything the
 * editor does not show stays in the file.
 */
public final class Draft {
    private static final int LEVELS = 5;
    private static final String FUNDS = "funds";
    private static final int MAX_FUNDS = 1_000_000;

    HolderLookup.Provider registries;
    final EditorFile file;
    /** The file as it was, an empty one if there was none. */
    private final JsonObject root;
    private final List<DraftPool> pools = new ArrayList<>();
    /** Names of the pools that were in the file, or would be, and are deleted. */
    private final Set<String> deleted = new HashSet<>();
    /** The money of the trader for each player and day, as it stands in the file. Null if it says nothing. */
    @Nullable
    private JsonElement funds;
    /** Replaces the state it was made from if somebody else has changed the file and the player wants to go on anyway. */
    private String base;

    public Draft(EditorFile file, HolderLookup.Provider registries) {
        this.file = file;
        this.registries = registries;
        base = file.base();
        root = file.json().isEmpty() ? new JsonObject() : JsonParser.parseString(file.json()).getAsJsonObject();
        JsonObject normal = file.normal().isEmpty() ? new JsonObject() : JsonParser.parseString(file.normal()).getAsJsonObject();
        boolean isNew = file.json().isEmpty();
        funds = root.get(FUNDS);
        if (isNew) {
            root.addProperty("trader", file.trader().toString());
            root.addProperty("mode", "replace");
        }
        DraftReader.Reading written = DraftReader.read(registries, root), usual = DraftReader.read(registries, normal);
        String key = hasLevels() ? "levels" : "groups";
        JsonObject inFile = root.get(key) instanceof JsonObject object ? object : new JsonObject(), others = normal.get(key) instanceof JsonObject object ? object : new JsonObject();
        if (hasLevels()) {
            for (int i = 1; i <= LEVELS; i++) {
                String level = "" + i;
                boolean known = inFile.get(level) instanceof JsonObject;
                pools.add(new DraftPool(this, level, known ? inFile.getAsJsonObject(level) : others.get(level) instanceof JsonObject json ? json : new JsonObject(), known, known ? written : usual));
            }
        } else {
            if (root.has("sells") || root.has("buys")) pools.add(new DraftPool(this, "", root, true, written));
            for (Map.Entry<String, JsonElement> group : inFile.entrySet()) if (group.getValue() instanceof JsonObject json) pools.add(new DraftPool(this, group.getKey(), json, true, written));
            if (pools.isEmpty()) for (Map.Entry<String, JsonElement> group : others.entrySet()) pools.add(new DraftPool(this, group.getKey(), group.getValue().getAsJsonObject(), false, usual));
        }
    }

    public EditorFile file() {
        return file;
    }

    public boolean hasLevels() {
        return DraftReader.hasLevels(file.trader());
    }

    /** Does the file only add to the normal offers? */
    public boolean addsOnly() {
        return root.has("mode") && root.get("mode").isJsonPrimitive() && root.get("mode").getAsString().equals("add");
    }

    public List<DraftPool> pools() {
        return pools;
    }

    // ---------------------------------------------------------------- pools of merchants without levels

    /** Professions always have their five levels. */
    public boolean canAddPool() {
        return !hasLevels();
    }

    /** An empty pool behind the others. */
    public DraftPool addPool() {
        JsonObject before = root.get("groups") instanceof JsonObject object ? object : new JsonObject();
        int number = pools.size() + 1;
        while (before.has(DraftPool.NEW + number) || isTaken(DraftPool.NEW + number)) number++;
        DraftPool pool = DraftPool.empty(this, DraftPool.NEW + number);
        pools.add(pool);
        return pool;
    }

    private boolean isTaken(String name) {
        return pools.stream().anyMatch(pool -> pool.name().equals(name));
    }

    /** One of them always stays. */
    public boolean canDelete() {
        return canAddPool() && pools.size() > 1;
    }

    public void delete(DraftPool pool) {
        if (!canDelete() || !pools.remove(pool)) return;
        if (!pool.isAdded()) deleted.add(pool.name());
    }

    public boolean isChanged() {
        return !deleted.isEmpty() || isFundsChanged() || pools.stream().anyMatch(DraftPool::isChanged);
    }

    public String base() {
        return base;
    }

    // ---------------------------------------------------------------- the money of the trader

    /** Is there an end to its money at all? */
    public boolean hasFunds() {
        return !file.funds().isEmpty();
    }

    /** Professions have a number for each level, all others a single one, whatever pool is shown. */
    private int fundsPlace(DraftPool pool) {
        return hasLevels() ? Integer.parseInt(pool.name()) - 1 : 0;
    }

    /** What the file says, null where it says nothing. */
    private Integer[] ownFunds(@Nullable JsonElement written) {
        Integer[] own = new Integer[hasLevels() ? LEVELS : 1];
        for (int i = 0; i < own.length; i++) {
            JsonElement one = !(written instanceof JsonArray list) ? written : hasLevels() && i < list.size() ? list.get(i) : null;
            if (one instanceof JsonPrimitive number && number.isNumber() && number.getAsDouble() == Math.rint(number.getAsDouble()) && number.getAsDouble() >= 0 && number.getAsDouble() <= MAX_FUNDS) own[i] = number.getAsInt();
        }
        return own;
    }

    /** Emeralds for each player and day. Only with {@link #hasFunds}. */
    public int funds(DraftPool pool) {
        Integer own = ownFunds(funds)[fundsPlace(pool)];
        return own != null ? own : file.funds().get(fundsPlace(pool));
    }

    public boolean isUsualFunds(DraftPool pool) {
        return ownFunds(funds)[fundsPlace(pool)] == null;
    }

    /** Null for the usual number. */
    public void setFunds(DraftPool pool, @Nullable Integer emeralds) {
        Integer[] own = ownFunds(funds);
        own[fundsPlace(pool)] = emeralds == null ? null : Math.clamp(emeralds, 0, MAX_FUNDS);
        List<Integer> all = Arrays.asList(own);
        if (all.equals(Arrays.asList(ownFunds(root.get(FUNDS))))) funds = root.get(FUNDS); // exactly as it was
        else if (all.stream().allMatch(Objects::isNull)) funds = null;
        else if (all.stream().distinct().count() == 1) funds = new JsonPrimitive(own[0]);
        else {
            JsonArray list = new JsonArray();
            for (int i = 0, end = own.length; i < end; i++) {
                if (all.subList(i, end).stream().allMatch(Objects::isNull)) break;
                list.add(own[i]);
            }
            funds = list;
        }
    }

    private boolean isFundsChanged() {
        return !Objects.equals(funds, root.get(FUNDS));
    }

    /** Is something on the page of this pool not saved yet? */
    public boolean isChanged(DraftPool pool) {
        return pool.isChanged() || isFundsChanged() && !Objects.equals(ownFunds(funds)[fundsPlace(pool)], ownFunds(root.get(FUNDS))[fundsPlace(pool)]);
    }

    /** From now on the draft replaces that state of the file. */
    public void replaces(String base) {
        this.base = base;
    }

    /** The draft of an earlier connection: the server has sent its registries again since then. */
    public void continueWith(HolderLookup.Provider registries) {
        this.registries = registries;
        for (DraftPool pool : pools) for (boolean buys : new boolean[] {false, true}) pool.entries(buys).forEach(DraftEntry::refresh);
    }

    // ---------------------------------------------------------------- saving

    /** An entry that has to be finished first. */
    public record Unfinished(DraftPool pool, DraftEntry entry) {}

    @Nullable
    public Unfinished unfinished() {
        for (DraftPool pool : pools) {
            DraftEntry entry = pool.unfinished();
            if (entry != null) return new Unfinished(pool, entry);
        }
        return null;
    }

    /** Is there anything left to trade? A file without an entry would not be used at all. */
    public boolean isEmpty() {
        return pools.stream().allMatch(DraftPool::isEmpty);
    }

    /** The whole file with the changes. Only levels that are changed or stand in it already are written, the others stay normal. */
    public JsonObject write() {
        List<DraftPool> used = pools.stream().filter(pool -> !hasLevels() || pool.isInFile() || pool.isChanged()).toList();
        if (funds != null && deleted.isEmpty() && pools.stream().noneMatch(pool -> pool.isInFile() || pool.isChanged())) used = List.of(); // only about the funds, all offers stay normal
        else if (used.stream().allMatch(DraftPool::isEmpty)) used = pools; // or nothing at all would be left in the file, and it would not count
        JsonObject out = withFunds();
        if (deleted.contains("")) DraftPool.clear(out); // it stands right in the file
        Map<DraftEntry, JsonElement> written = new IdentityHashMap<>();
        Map<String, JsonObject> named = new LinkedHashMap<>();
        for (DraftPool pool : used) {
            if (pool.name().isEmpty()) {
                pool.write(out, written);
                continue;
            }
            JsonObject json = new JsonObject();
            pool.write(json, written);
            named.put(pool.name(), json);
        }
        if (!named.isEmpty() || !deleted.isEmpty()) {
            String key = hasLevels() ? "levels" : "groups";
            JsonObject before = out.get(key) instanceof JsonObject object ? object : new JsonObject(), all = new JsonObject();
            named.forEach(all::add);
            before.entrySet().stream().filter(other -> !named.containsKey(other.getKey()) && !deleted.contains(other.getKey())).forEach(other -> all.add(other.getKey(), other.getValue())); // what cannot be read
            out.add(key, all);
        }
        nameEntries(out, written);
        return out;
    }

    /** A copy of the file. The funds stand in front of everything long. */
    private JsonObject withFunds() {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> one : root.entrySet()) {
            boolean head = one.getKey().equals("trader") || one.getKey().equals("mode");
            if (!head && !out.has(FUNDS) && !root.has(FUNDS) && funds != null) out.add(FUNDS, funds.deepCopy());
            if (!one.getKey().equals(FUNDS)) out.add(one.getKey(), one.getValue().deepCopy());
            else if (funds != null) out.add(FUNDS, funds.deepCopy());
        }
        if (funds != null && !out.has(FUNDS)) out.add(FUNDS, funds.deepCopy());
        return out;
    }

    /**
     * Villagers find the entry of an offer by its name. Without one of its own it comes from the item, and as soon as the same item is
     * in the list twice also from the price. So names are written down where they would become others: a new price still reaches
     * the villagers, and a lock stays shut.
     */
    private void nameEntries(JsonObject out, Map<DraftEntry, JsonElement> written) {
        Set<String> names = new HashSet<>();
        written.values().forEach(json -> {
            if (json instanceof JsonObject object && object.has("id") && object.get("id").isJsonPrimitive()) names.add(object.get("id").getAsString());
        });
        written.keySet().forEach(entry -> { if (entry.savedId != null) names.add(entry.savedId); });
        for (DraftPool pool : pools) {
            for (DraftEntry entry : Stream.concat(pool.entries(false).stream(), pool.entries(true).stream()).toList()) {
                if (entry.savedId != null || !(written.get(entry) instanceof JsonObject json) || json.has("id") || entry.kind() != DraftEntry.Kind.ITEM && entry.kind() != DraftEntry.Kind.MYSTERY) continue;
                if (pool.entries(entry.buys()).stream().noneMatch(other -> other != entry && other.hasSameGoods(entry))) continue;
                String name = pool.name() + "/" + (entry.buys() ? "buys" : "sells") + "/" + BuiltInRegistries.ITEM.getKey(entry.stack().getItem()).getPath() + "_";
                int number = 1;
                while (!names.add(name + number)) number++;
                json.addProperty("id", name + number);
            }
        }
        Map<JsonElement, com.drehverschluss.tradescope.trader.TraderEntry> read = DraftReader.read(registries, out).entries();
        written.forEach((entry, json) -> {
            if (!entry.keepsId() || !(json instanceof JsonObject object)) return;
            var now = read.get(json);
            if (now == null || !now.id().equals(entry.savedId)) object.addProperty("id", entry.savedId);
        });
    }

    /** "Cleric" */
    public Component trader() {
        ResourceLocation id = file.trader();
        if (id.equals(Gambler.ID)) return OwnTrader.Look.GAMBLER.title();
        if (!hasLevels()) return BuiltInRegistries.ENTITY_TYPE.get(id).getDescription();
        // The way the game names a villager. Not every mod has a text for it.
        String type = id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? id.getPath() : id.getNamespace() + "." + id.getPath();
        return Component.translatableWithFallback("entity.minecraft.villager." + type, StringUtils.capitalize(id.getPath().replace('_', ' ')));
    }
}
