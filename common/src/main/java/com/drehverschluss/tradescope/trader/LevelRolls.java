package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.mixin.AbstractVillagerAccessor;
import com.drehverschluss.tradescope.trader.TraderExport.Known;
import com.drehverschluss.tradescope.trader.TraderExport.Usual;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * New offers for some levels of a villager, all others stay as they are: somebody may have waited a long time for one of them. An offer from a file knows its level. For all
 * others there is only one way to find out: a villager learns its levels one after the other, and it is known what each of them can offer and how many. If that leaves more than one
 * possibility that matters, nothing is touched.
 */
final class LevelRolls {
    enum Outcome {
        /** It has new offers. */
        ROLLED,
        /** Nothing had to change. */
        NOTHING,
        /** Nobody can tell which offers belong to these levels. */
        UNCLEAR,
        /** Somebody has to be on the server to find out, some mods only make offers for a player. */
        LATER
    }

    /** What the levels offer without a file, worked out once for every trader. */
    private static final Map<ResourceLocation, Optional<Map<Integer, Usual>>> USUAL = new HashMap<>();
    private static int revision;

    private LevelRolls() {}

    @Nullable
    private static Map<Integer, Usual> usual(ServerPlayer player, ResourceLocation trader) {
        if (revision != TraderFiles.revision()) USUAL.clear();
        revision = TraderFiles.revision();
        return USUAL.computeIfAbsent(trader, id -> Optional.ofNullable(TraderExport.usual(player, id))).orElse(null);
    }

    /**
     * @param pools  levels that have changed, others can come along: those whose entry is gone, and those that are in the file now but were rolled before
     * @param player somebody on the server, null if nobody is there
     */
    static Outcome renew(Villager villager, MerchantOffers offers, Set<String> pools, @Nullable ServerPlayer player) {
        if (offers.stream().noneMatch(OfferMark::isStanding)) return renewDrawn(villager, offers, pools, player);
        // What nobody has drawn stays, whatever comes out.
        MerchantOffers drawn = new MerchantOffers(), now = new MerchantOffers();
        offers.stream().filter(offer -> !OfferMark.isStanding(offer)).forEach(drawn::add);
        AbstractVillagerAccessor access = (AbstractVillagerAccessor) villager;
        Outcome outcome = renewDrawn(villager, drawn, pools, player);
        if (outcome == Outcome.ROLLED) {
            now.addAll(access.tradescope$offers());
            offers.stream().filter(OfferMark::isStanding).forEach(now::add);
        }
        access.tradescope$offers(outcome == Outcome.ROLLED ? now : offers);
        return outcome;
    }

    private static Outcome renewDrawn(Villager villager, MerchantOffers offers, Set<String> pools, @Nullable ServerPlayer player) {
        VillagerData reached = villager.getVillagerData();
        ResourceLocation trader = Traders.idOf(villager);
        TraderFile file = TraderFiles.file(trader);
        Set<Integer> levels = new TreeSet<>();
        for (int level = 1; level <= reached.getLevel(); level++) if (pools.contains("" + level)) levels.add(level);

        // What is certain: every offer that has written down its level, or whose entry is still in the file.
        int size = offers.size();
        int[] known = new int[size];
        boolean[] lost = new boolean[size];
        for (int i = 0; i < size; i++) {
            OfferMark mark = OfferMark.of(offers.get(i));
            if (mark == null) continue;
            boolean gone = TraderFiles.entry(villager, mark) == null;
            String pool = mark.pool() != null ? mark.pool() : gone ? null : file.pools().entrySet().stream().filter(one -> one.getValue().all().stream().anyMatch(entry -> entry.id().equals(mark.entry()))).map(Map.Entry::getKey).findFirst().orElse(null);
            known[i] = pool != null && pool.matches("[1-5]") ? Integer.parseInt(pool) : 0;
            lost[i] = known[i] == 0;
            if (gone && known[i] > 0) levels.add(known[i]);
        }
        List<Set<Integer>> possible = new ArrayList<>();
        for (int level : known) possible.add(level == 0 ? new TreeSet<>() : Set.of(level));
        if (Arrays.stream(known).anyMatch(level -> level == 0)) {
            if (levels.isEmpty() && (file == null || file.add()) && !contains(lost)) return Outcome.NOTHING; // nobody has to know
            if (player == null) return Outcome.LATER;
            Map<Integer, Usual> usual = usual(player, trader);
            if (usual == null || !split(offers, known, lost, reached.getLevel(), usual, possible, true) && !split(offers, known, lost, reached.getLevel(), usual, possible, false)) return Outcome.UNCLEAR;
            for (int i = 0; i < size; i++) {
                if (known[i] != 0 || possible.get(i).size() != 1) continue;
                int level = possible.get(i).iterator().next();
                if (lost[i] || file != null && !file.add() && file.pools().containsKey("" + level)) levels.add(level);
            }
            for (int i = 0; i < size; i++) {
                boolean some = possible.get(i).stream().anyMatch(levels::contains), all = levels.containsAll(possible.get(i));
                if (some && !all || lost[i] && !all) return Outcome.UNCLEAR;
            }
        }
        levels.removeIf(level -> level > reached.getLevel());
        if (levels.isEmpty()) return Outcome.NOTHING;

        AbstractVillagerAccessor access = (AbstractVillagerAccessor) villager;
        Map<Integer, List<MerchantOffer>> fresh = new TreeMap<>();
        try {
            for (int level : levels) {
                access.tradescope$offers(new MerchantOffers());
                villager.setVillagerData(reached.setLevel(level));
                access.tradescope$updateTrades();
                fresh.put(level, villager.getOffers().stream().filter(offer -> !OfferMark.isStanding(offer)).toList());
            }
        } finally {
            villager.setVillagerData(reached);
            access.tradescope$offers(offers);
        }
        // Another list and not the old one: somebody may be walking through that.
        MerchantOffers now = new MerchantOffers();
        List<Integer> kept = new ArrayList<>();
        for (int i = 0; i < size; i++) if (!levels.containsAll(possible.get(i))) {
            now.add(offers.get(i));
            kept.add(possible.get(i).iterator().next());
        }
        fresh.forEach((level, rolled) -> {
            int at = 0;
            for (int i = 0; i < kept.size(); i++) if (kept.get(i) <= level) at = i + 1;
            now.addAll(at, rolled);
            for (int i = 0; i < rolled.size(); i++) kept.add(at, level);
        });
        access.tradescope$offers(now);
        return Outcome.ROLLED;
    }

    private static boolean contains(boolean[] all) {
        for (boolean one : all) if (one) return true;
        return false;
    }

    /**
     * Every way to cut the list into its levels, so that each part can have come out of its level.
     *
     * @param possible gets the levels every offer can be from
     * @param full     every level has as many offers as it usually has. Only if that is not possible one of them had nothing to offer, then there are more ways
     * @return false if there is no way, then somebody has changed the order or added something
     */
    private static boolean split(MerchantOffers offers, int[] known, boolean[] lost, int reached, Map<Integer, Usual> usual, List<Set<Integer>> possible, boolean full) {
        int size = offers.size();
        boolean[][] before = new boolean[reached + 2][size + 1], after = new boolean[reached + 2][size + 1];
        boolean[][][] fits = new boolean[reached + 1][size + 1][size + 1];
        for (int level = 1; level <= reached; level++) for (int from = 0; from <= size; from++) for (int to = from; to <= size; to++) {
            Boolean fit = fits(offers, known, lost, from, to, level, usual.get(level), full);
            if (fit == null) break; // a longer part does not fit either
            fits[level][from][to] = fit;
        }
        before[1][0] = true;
        for (int level = 1; level <= reached; level++) for (int from = 0; from <= size; from++) for (int to = from; before[level][from] && to <= size; to++) before[level + 1][to] |= fits[level][from][to];
        after[reached + 1][size] = true;
        for (int level = reached; level >= 1; level--) for (int from = 0; from <= size; from++) for (int to = from; to <= size; to++) after[level][from] |= fits[level][from][to] && after[level + 1][to];
        for (int level = 1; level <= reached; level++) for (int from = 0; from <= size; from++) for (int to = from; to <= size; to++) {
            if (!before[level][from] || !fits[level][from][to] || !after[level + 1][to]) continue;
            for (int i = from; i < to; i++) if (known[i] == 0) possible.get(i).add(level);
        }
        return after[1][0];
    }

    /** Can the offers in this part all be from this level? Each of its entries is drawn only once. Null if there are too many of them already. */
    @Nullable
    private static Boolean fits(MerchantOffers offers, int[] known, boolean[] lost, int from, int to, int level, @Nullable Usual usual, boolean full) {
        List<MerchantOffer> normal = new ArrayList<>();
        for (int i = from; i < to; i++) {
            if (known[i] != 0 && known[i] != level) return null;
            if (known[i] == 0 && !lost[i]) normal.add(offers.get(i));
        }
        if (normal.isEmpty()) return !full || from < to || usual == null; // everything from the file
        if (usual == null || normal.size() > usual.most()) return null;
        int[] takenBy = new int[usual.known().size()];
        Arrays.fill(takenBy, -1);
        for (int i = 0; i < normal.size(); i++) if (!find(normal, i, usual.known(), takenBy, new HashSet<>())) return null;
        return !full || normal.size() == usual.most();
    }

    private static boolean find(List<MerchantOffer> offers, int offer, List<Known> entries, int[] takenBy, Set<Integer> tried) {
        for (int i = 0; i < takenBy.length; i++) {
            if (!entries.get(i).makes(offers.get(offer)) || !tried.add(i)) continue;
            if (takenBy[i] >= 0 && !find(offers, takenBy[i], entries, takenBy, tried)) continue;
            takenBy[i] = offer;
            return true;
        }
        return false;
    }
}
