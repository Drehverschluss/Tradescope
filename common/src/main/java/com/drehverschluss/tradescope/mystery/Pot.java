package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.trade.Fraction;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * All items that can come out of a kind of mystery goods, by tier. Each one of a tier is equally likely.
 *
 * @param tiers those with anything in them
 */
public record Pot(Map<Integer, List<Choice>> tiers) {
    /** @param exact it was put in with data of its own, so it comes out exactly like this */
    public record Choice(Thing thing, int tier, boolean exact) {}

    static Pot of(Collection<Choice> choices) {
        Map<Integer, List<Choice>> tiers = new TreeMap<>();
        for (Choice choice : choices) {
            tiers.computeIfAbsent(choice.tier, tier -> new ArrayList<>()).add(choice);
        }
        tiers.replaceAll((tier, all) -> List.copyOf(all));
        return new Pot(tiers);
    }

    public boolean isEmpty() {
        return tiers.isEmpty();
    }

    /** Where the chance of a tier goes: to itself, if there is nothing in it to the next lower one that has something, otherwise to the next higher one. */
    public int instead(int tier) {
        for (int lower = tier; lower > 0; lower--) if (tiers.containsKey(lower)) return lower;
        for (int higher = tier + 1; higher <= Odds.MOST_TIERS; higher++) if (tiers.containsKey(higher)) return higher;
        throw new IllegalStateException("nothing in it");
    }

    /** How likely each tier really is, with those that are not there added to others. */
    public Map<Integer, Fraction> shares(Odds odds) {
        Map<Integer, Fraction> shares = new TreeMap<>();
        for (int tier = 1; tier <= Odds.MOST_TIERS; tier++) if (odds.share(tier).signum() > 0) shares.merge(instead(tier), odds.share(tier), Fraction::plus);
        return shares;
    }
}
