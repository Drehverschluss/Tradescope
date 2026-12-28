package com.drehverschluss.tradescope.trader;

import java.util.TreeMap;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.trading.Merchant;

/**
 * What one trader sells and wants, read from a file. The format is described in docs/trader-files.md.
 *
 * @param source  where the file is, for messages
 * @param trader  profession of a villager or type of another merchant
 * @param add     add to the normal offers instead of replacing them
 * @param pools   by level ("1" to "5") or by name; a level that is missing here keeps its normal offers
 * @param funds    how much money the trader has for each player and day, by level; 0 stands for all levels, and for traders without any. Empty if the file says nothing about it
 * @param sales   false: nothing of this trader is ever on sale
 * @param standing what everybody has from a level on without drawing it, by level
 * @param damaged some entries could not be read
 * @param raw     the file as it was written, also with everything Tradescope does not know: to change a file, change this
 */
public record TraderFile(String source, ResourceLocation trader, boolean add, Map<String, Pool> pools, Map<Integer, Integer> funds, boolean sales, Map<String, List<TraderEntry>> standing, boolean damaged, JsonObject raw) {
    /** How many entries are drawn: a number between both, or the same number twice. */
    public record Pick(int min, int max) {
        int roll(RandomSource random) {
            return min == max ? min : random.nextIntBetweenInclusive(min, max);
        }
    }

    /**
     * The entries of a level or a group.
     *
     * @param chance    how likely the whole group is there, 0 to 1
     * @param pick      drawn from both lists together, like the game does it; null if they are drawn on their own
     * @param pickSells drawn from what the trader sells, null for everything
     * @param pickBuys  drawn from what the trader wants, null for everything
     * @param groups    more groups of the same level, each of them is drawn on its own
     * @param most      if more offers than this come out of all of it, some of them are left out again; null for no limit
     */
    public record Pool(double chance, @Nullable Pick pick, @Nullable Pick pickSells, @Nullable Pick pickBuys, List<TraderEntry> sells, List<TraderEntry> buys, Map<String, Pool> groups, @Nullable Integer most) {
        /** This one and its groups. */
        List<Pool> parts() {
            List<Pool> parts = new ArrayList<>(List.of(this));
            parts.addAll(groups.values());
            return parts;
        }

        List<TraderEntry> all() {
            return parts().stream().flatMap(part -> Stream.concat(part.sells.stream(), part.buys.stream())).toList();
        }
    }

    /** Is there anything in it that counts? A file can also be about the funds or sales alone, then all offers stay as they are. */
    boolean isUsable() {
        return size() > 0 || pools.isEmpty() && (!funds.isEmpty() || !sales);
    }

    int size() {
        return pools.values().stream().mapToInt(pool -> pool.all().size()).sum() + standing.values().stream().mapToInt(List::size).sum();
    }

    /** What a merchant of this level has without drawing it. */
    List<TraderEntry> standingAt(int level) {
        return standing.entrySet().stream().filter(one -> Integer.parseInt(one.getKey()) <= level).flatMap(one -> one.getValue().stream()).toList();
    }

    /** The same file with what Tradescope has for this merchant itself. Whoever writes a level anew decides about it, and so does an entry with the same id. */
    TraderFile with(TraderFile base) {
        Map<String, List<TraderEntry>> all = new TreeMap<>(standing);
        base.standing.forEach((level, entries) -> {
            if (!add && raw.get("levels") instanceof JsonObject levels && levels.has(level)) return;
            List<TraderEntry> more = entries.stream().filter(entry -> !mentions(raw, entry.id())).toList();
            if (!more.isEmpty()) all.merge(level, more, (a, b) -> Stream.concat(a.stream(), b.stream()).toList());
        });
        return all.equals(standing) ? this : new TraderFile(source, trader, add, pools, funds, sales, all, damaged, raw);
    }

    private static boolean mentions(JsonElement json, String id) {
        if (json instanceof JsonArray list) return list.asList().stream().anyMatch(one -> mentions(one, id));
        return json instanceof JsonObject object && (object.get("id") instanceof JsonPrimitive text && text.getAsString().equals(id) || object.asMap().values().stream().anyMatch(one -> mentions(one, id)));
    }

    /** The pools to draw from now: the one for the level it has, or all of them for merchants without levels. */
    Map<String, Pool> poolsFor(Merchant merchant) {
        if (!(merchant instanceof Villager) && !(merchant instanceof Leveled)) return pools;
        String level = "" + (merchant instanceof Villager villager ? villager.getVillagerData().getLevel() : ((Leveled) merchant).traderLevel());
        return pools.containsKey(level) ? Map.of(level, pools.get(level)) : Map.of();
    }

    /** By id. */
    public Map<String, TraderEntry> entries() {
        Map<String, TraderEntry> entries = new LinkedHashMap<>();
        for (Pool pool : pools.values()) for (TraderEntry entry : pool.all()) entries.put(entry.id(), entry);
        for (List<TraderEntry> more : standing.values()) for (TraderEntry entry : more) entries.put(entry.id(), entry);
        return entries;
    }
}
