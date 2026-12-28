package com.drehverschluss.tradescope.trader;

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
 * @param damaged some entries could not be read
 * @param raw     the file as it was written, also with everything Tradescope does not know: to change a file, change this
 */
public record TraderFile(String source, ResourceLocation trader, boolean add, Map<String, Pool> pools, Map<Integer, Integer> funds, boolean sales, boolean damaged, JsonObject raw) {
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
        return pools.values().stream().mapToInt(pool -> pool.all().size()).sum();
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
        return entries;
    }
}
