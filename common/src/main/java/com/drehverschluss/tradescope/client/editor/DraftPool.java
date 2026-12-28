package com.drehverschluss.tradescope.client.editor;

import com.drehverschluss.tradescope.client.ClientMysteries;
import com.drehverschluss.tradescope.trader.DraftReader;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;
import net.minecraft.world.item.ItemStack;

/** One level of a villager, or one group of another merchant: the whole pool its offers are drawn from. */
public final class DraftPool {
    /** Which of the three numbers of a file something is about. */
    public enum Side {
        BOTH("pick"), SELLS("pick_sells"), BUYS("pick_buys");

        private final String key;

        Side(String key) {
            this.key = key;
        }
    }

    private static final String CHANCE = "group_chance", GROUPS = "groups", MOST = "max_offers", NAME = "name";
    /** What a new pool is called in the file, with a number behind it. */
    static final String NEW = "pool_";
    public static final int MAX_NAME = 32;
    private static final int MAX_PICK = 999;

    private final Draft draft;
    private final String name;
    /** Everything besides the two lists, also what the editor does not know. */
    private final JsonObject settings;
    private final JsonObject saved;
    private final boolean inFile;
    /** Made in the editor and not saved yet. */
    private boolean added;
    private final List<DraftEntry> sells = new ArrayList<>(), buys = new ArrayList<>();

    /**
     * @param json   as it stands in the file, or what the trader offers without one
     * @param inFile false if the file says nothing about it
     */
    DraftPool(Draft draft, String name, JsonObject json, boolean inFile, DraftReader.Reading reading) {
        this.draft = draft;
        this.name = name;
        this.inFile = inFile;
        saved = json.deepCopy();
        settings = json.deepCopy();
        for (boolean wanted : new boolean[] {false, true}) {
            String key = wanted ? "buys" : "sells";
            if (!(json.get(key) instanceof JsonArray list)) continue; // a list that is none stays among the settings
            settings.remove(key);
            for (JsonElement one : list) {
                var read = reading.entries().get(one);
                entries(wanted).add(new DraftEntry(draft, wanted, one.deepCopy(), true, inFile && read != null ? read.id() : null, reading.rejected().get(one)));
            }
        }
    }

    /** A new one without goods: one offer is drawn, and every merchant has it. */
    static DraftPool empty(Draft draft, String name) {
        JsonObject json = new JsonObject();
        json.addProperty(Side.BOTH.key, 1);
        DraftPool pool = new DraftPool(draft, name, json, false, new DraftReader.Reading(Map.of(), Map.of()));
        pool.added = true;
        return pool;
    }

    boolean isAdded() {
        return added;
    }

    /** Takes everything about a pool out of this object. */
    static void clear(JsonObject from) {
        for (Side side : Side.values()) from.remove(side.key);
        for (String key : List.of(CHANCE, NAME, "sells", "buys")) from.remove(key);
    }

    /** Is something for sale or wanted in here? */
    public boolean hasGoods() {
        return !isEmpty();
    }

    public List<DraftEntry> entries(boolean buys) {
        return buys ? this.buys : sells;
    }

    /** The key in the file. */
    public String name() {
        return name;
    }

    /** False if these are the normal offers and the file says nothing about them. */
    public boolean isInFile() {
        return inFile;
    }

    boolean isEmpty() {
        return sells.isEmpty() && buys.isEmpty() && groups().isEmpty();
    }

    // ---------------------------------------------------------------- what the editor only shows

    /** More groups of this level by name, with the number of their entries. They stay as they are. */
    public Map<String, Integer> groups() {
        Map<String, Integer> groups = new LinkedHashMap<>();
        if (!draft.hasLevels() || !(settings.get(GROUPS) instanceof JsonObject all)) return groups;
        all.entrySet().forEach(group -> { if (group.getValue() instanceof JsonObject one) groups.put(group.getKey(), list(one, "sells").size() + list(one, "buys").size()); });
        return groups;
    }

    /** More offers than this are left out again, 0 for no limit. */
    public int most() {
        return draft.hasLevels() && settings.get(MOST) instanceof JsonPrimitive number && number.isNumber() ? number.getAsInt() : 0;
    }

    // ---------------------------------------------------------------- changing

    /** New goods at the end of the list, or null if this item cannot be written down. */
    @Nullable
    public DraftEntry add(boolean buys, ItemStack stack) {
        JsonObject json = new JsonObject();
        if (DraftEntry.writeMystery(stack, json)) {
            var known = ClientMysteries.find(json.get("mystery").getAsString());
            if (known != null && known.price() > 0) json.addProperty("price", known.price());
            DraftEntry entry = DraftEntry.of(draft, buys, json);
            entries(buys).add(entry);
            return entry;
        }
        if (stack.isEmpty() || !DraftReader.writeItem(draft.registries, stack, json)) return null;
        DraftEntry entry = DraftEntry.of(draft, buys, json);
        entry.setCount(stack.getCount());
        entries(buys).add(entry);
        return entry;
    }

    public void remove(DraftEntry entry) {
        entries(entry.buys()).remove(entry);
    }

    // ---------------------------------------------------------------- how many are drawn

    /** Is one number drawn from both lists together, like the game does it? */
    public boolean drawsTogether() {
        return settings.has(Side.BOTH.key) && !settings.has(Side.SELLS.key) && !settings.has(Side.BUYS.key);
    }

    private int size(Side side) {
        return side == Side.BOTH ? sells.size() + buys.size() : entries(side == Side.BUYS).size();
    }

    /** Is a part of the list drawn, so that a chance means something? */
    public boolean isDrawn(boolean buys) {
        return drawsTogether() || settings.has(buys ? Side.BUYS.key : Side.SELLS.key) || most() > 0;
    }

    /** Lowest and highest number that is drawn, null for everything. */
    @Nullable
    public int[] pick(Side side) {
        JsonElement value = settings.get(side.key);
        if (value instanceof JsonPrimitive number && number.isNumber()) return new int[] {number.getAsInt(), number.getAsInt()};
        if (value instanceof JsonArray range && range.size() == 2 && range.get(0) instanceof JsonPrimitive from && range.get(1) instanceof JsonPrimitive to && from.isNumber() && to.isNumber()) {
            return new int[] {Math.min(from.getAsInt(), to.getAsInt()), Math.max(from.getAsInt(), to.getAsInt())};
        }
        return null;
    }

    /** Both numbers 0 or more; null for everything, that is only possible for one list alone. */
    public void setPick(Side side, @Nullable int[] pick) {
        if (pick == null) {
            if (side != Side.BOTH) settings.remove(side.key);
            return;
        }
        int from = Math.clamp(pick[0], 0, MAX_PICK), to = Math.clamp(pick[1], from, MAX_PICK);
        int[] before = saved.has(side.key) ? new DraftPool(this).pick(side) : null;
        if (before != null && before[0] == from && before[1] == to) settings.add(side.key, saved.get(side.key).deepCopy());
        else if (from == to) settings.addProperty(side.key, from);
        else {
            JsonArray range = new JsonArray();
            range.add(from);
            range.add(to);
            settings.add(side.key, range);
        }
    }

    /** Only for reading the numbers that were saved. */
    private DraftPool(DraftPool of) {
        draft = of.draft;
        name = of.name;
        inFile = of.inFile;
        settings = saved = of.saved;
    }

    /** One step up or down. Behind the last number of a single list comes "everything". */
    public void stepPick(Side side, int by) {
        int[] now = pick(side);
        int size = size(side);
        if (now == null) {
            if (by < 0) setPick(side, new int[] {Math.max(0, size + 1 + by), Math.max(0, size + 1 + by)});
        } else if (by > 0 && side != Side.BOTH && now[1] >= size) setPick(side, null);
        else {
            int step = Math.max(by, -now[0]);
            if (by > 0) step = Math.min(step, Math.max(1, size - now[1]));
            setPick(side, new int[] {now[0] + step, now[1] + step});
        }
    }

    /** Draws one number from both lists together or one from each. Going back and forth changes nothing. */
    public void drawTogether(boolean together) {
        if (together == drawsTogether()) return;
        int[] both = pick(Side.BOTH), fromSells = pick(Side.SELLS), fromBuys = pick(Side.BUYS);
        for (Side side : Side.values()) settings.remove(side.key);
        boolean before = saved.has(Side.BOTH.key) && !saved.has(Side.SELLS.key) && !saved.has(Side.BUYS.key);
        if (together == before) {
            for (Side side : Side.values()) if (saved.has(side.key)) settings.add(side.key, saved.get(side.key).deepCopy());
        } else if (together) {
            int from = (fromSells == null ? sells.size() : fromSells[0]) + (fromBuys == null ? buys.size() : fromBuys[0]), to = (fromSells == null ? sells.size() : fromSells[1]) + (fromBuys == null ? buys.size() : fromBuys[1]);
            setPick(Side.BOTH, new int[] {from, to});
        } else if (both != null) { // as many as before, first from what is sold
            int wanted = buys.isEmpty() ? 0 : Math.min(buys.size(), both[1] / 2), sold = Math.max(0, both[1] - wanted);
            setPick(Side.SELLS, new int[] {sold, sold});
            setPick(Side.BUYS, new int[] {wanted, wanted});
        }
    }

    // ---------------------------------------------------------------- how likely the whole group is

    /** A level is always there, unless the file says something else. */
    public boolean hasChance() {
        return !draft.hasLevels() || settings.has(CHANCE);
    }

    /** In percent. */
    public double chance() {
        return chance(settings);
    }

    private static double chance(JsonObject pool) {
        return pool.get(CHANCE) instanceof JsonPrimitive number && number.isNumber() ? Math.clamp(percent(number.getAsDouble() * 100), 0, 100) : 100;
    }

    /** Without the tiny mistakes of decimal numbers. */
    private static double percent(double value) {
        return Math.round(value * 1000) / 1000.0;
    }

    public void setChance(double percent) {
        percent = percent(Math.clamp(percent, 0, 100));
        if (percent == chance(saved)) {
            if (saved.has(CHANCE)) settings.add(CHANCE, saved.get(CHANCE).deepCopy());
            else settings.remove(CHANCE);
        } else settings.addProperty(CHANCE, new BigDecimal(Double.toString(percent)).movePointLeft(2).stripTrailingZeros());
    }

    // ---------------------------------------------------------------- comparing and writing

    private static List<JsonElement> list(JsonObject pool, String key) {
        return pool.get(key) instanceof JsonArray array ? array.asList() : List.of();
    }

    /** Is there no entry like this in the file? */
    public boolean isChanged(DraftEntry entry) {
        return !list(saved, entry.buys() ? "buys" : "sells").contains(entry.json());
    }

    /** The order of the entries makes no difference. */
    public boolean isChanged() {
        if (added) return true;
        for (Map.Entry<String, JsonElement> value : settings.entrySet()) if (!value.getValue().equals(saved.get(value.getKey()))) return true;
        for (String key : saved.keySet()) if (!settings.has(key) && !(saved.get(key) instanceof JsonArray && (key.equals("sells") || key.equals("buys")))) return true;
        for (boolean wanted : new boolean[] {false, true}) {
            List<JsonElement> before = new ArrayList<>(list(saved, wanted ? "buys" : "sells"));
            if (before.size() != entries(wanted).size()) return true;
            for (DraftEntry entry : entries(wanted)) if (!before.remove(entry.json())) return true;
        }
        return false;
    }

    /**
     * Writes everything into this object.
     *
     * @param written notes which entry has become which part of the file
     */
    void write(JsonObject into, Map<DraftEntry, JsonElement> written) {
        for (Side side : Side.values()) if (!settings.has(side.key)) into.remove(side.key);
        if (!settings.has(CHANCE)) into.remove(CHANCE);
        if (!settings.has(NAME)) into.remove(NAME);
        for (Map.Entry<String, JsonElement> value : settings.entrySet()) into.add(value.getKey(), value.getValue().deepCopy());
        for (boolean wanted : new boolean[] {false, true}) {
            String key = wanted ? "buys" : "sells";
            if (entries(wanted).isEmpty()) {
                if (saved.get(key) instanceof JsonArray) into.add(key, new JsonArray());
                continue;
            }
            JsonArray list = new JsonArray();
            for (DraftEntry entry : entries(wanted)) {
                JsonElement json = entry.json().deepCopy();
                written.put(entry, json);
                list.add(json);
            }
            into.add(key, list);
        }
    }

    /** The first entry that is not finished, null if there is none. */
    @Nullable
    DraftEntry unfinished() {
        for (List<DraftEntry> side : List.of(sells, buys)) for (DraftEntry entry : side) if (entry.missing() != null) return entry;
        return null;
    }

    /** "Level 3", or the name of the group. */
    public Component title() {
        if (draft.hasLevels()) return Component.translatable("tradescope.editor.level", name);
        String own = ownName(settings);
        if (!own.isEmpty()) return Component.literal(own);
        if (name.matches(NEW + "\\d{1,4}")) return Component.translatable("tradescope.editor.pool", name.substring(NEW.length()));
        return Component.translatableWithFallback("tradescope.editor.group." + name, name.isEmpty() ? "-" : name);
    }

    private static String ownName(JsonObject pool) {
        return pool.get(NAME) instanceof JsonPrimitive text && text.isString() ? text.getAsString().strip() : "";
    }

    /** Only what the editor shows, the key in the file stays. Without a text it is called as before. */
    public void rename(String text) {
        String now = StringUtil.filterText(text).strip();
        if (now.length() > MAX_NAME) now = now.substring(0, MAX_NAME).strip();
        if (now.equals(title().getString())) return;
        if (now.equals(ownName(saved))) {
            if (saved.has(NAME)) settings.add(NAME, saved.get(NAME).deepCopy());
            else settings.remove(NAME);
        } else if (now.isEmpty()) settings.remove(NAME);
        else settings.addProperty(NAME, now);
    }
}
