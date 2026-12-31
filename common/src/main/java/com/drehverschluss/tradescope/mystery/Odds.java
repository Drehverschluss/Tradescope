package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.Percent;
import com.drehverschluss.tradescope.trade.Fraction;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.util.RandomSource;
import net.minecraft.network.chat.Component;

/**
 * How likely everything is. All shares are exact: 1:1000 is one of a thousand, not some rounded percent. Never sent to anybody but whoever edits a trader.
 *
 * @param tiers     for each tier but the one with the rest
 * @param rest      the tier everything goes to that is left to 100 percent
 * @param enchanted an item of a kind has enchantments
 * @param affixes   the same with Apotheosis: it has affixes instead. Both stay in the file, so nothing is lost if the mod goes and comes back
 * @param from      the level of the enchanting table, at least
 * @param to        and at most
 * @param two       a book has two enchantments, @param three or even three
 * @param power     the power level of Dungeon Difficulty
 */
public record Odds(Map<Integer, Fraction> tiers, int rest, Fraction enchanted, Fraction affixes, int from, int to, Fraction two, Fraction three, Power power) {
    public static final int MOST_TIERS = 7;
    /** What these settings are called, in the file for everybody and in every single one. */
    public static final Set<String> KEYS = Set.of("chances", "enchanted", "affixes", "enchanting_levels", "two_enchantments", "three_enchantments", Power.KEY);
    private static final Fraction ALL = Fraction.of(1);
    private static final int MOST_OF = 1_000_000_000, MOST_LEVEL = 100;
    /** Below one percent, each of them about half of the one before. */
    private static final int[] STEPS = {100, 200, 500, 1000, 2000, 5000, 10_000, 20_000, 50_000, 100_000};

    /** As it comes with Tradescope, for gear of the game alone. */
    public static final Odds USUAL = new Odds(Map.of(3, new Fraction(45, 100), 4, new Fraction(8, 100), 5, new Fraction(1, 1000)), 2, new Fraction(1, 2), new Fraction(30, 100), 10, 30, new Fraction(12, 100), new Fraction(3, 100), Power.OFF);
    /** The same with the seven levels of RarityCore. */
    public static final Odds USUAL_RARITY = new Odds(Map.of(2, new Fraction(28, 100), 3, new Fraction(12, 100), 4, new Fraction(4, 100), 5, new Fraction(1, 250), 6, new Fraction(1, 800), 7, new Fraction(1, 4000)), 1,
        USUAL.enchanted, USUAL.affixes, USUAL.from, USUAL.to, USUAL.two, USUAL.three, Power.OFF);

    public Odds {
        tiers = java.util.Collections.unmodifiableMap(new TreeMap<>(tiers));
    }

    /** How likely this tier is, before it is known whether there is anything in it. */
    public Fraction share(int tier) {
        return tier == rest ? ALL.minus(sum(tiers)) : tiers.getOrDefault(tier, Fraction.ZERO);
    }

    private static Fraction sum(Map<Integer, Fraction> tiers) {
        Fraction sum = Fraction.ZERO;
        for (Fraction one : tiers.values()) sum = sum.plus(one);
        return sum;
    }

    // ---------------------------------------------------------------- dice

    public int drawTier(RandomSource random) {
        long all = 1;
        for (Fraction one : tiers.values()) all = common(all, one.denominator());
        long number = below(random, all);
        for (Map.Entry<Integer, Fraction> tier : tiers.entrySet()) {
            number -= tier.getValue().times(all).floor(); // a whole number
            if (number < 0) return tier.getKey();
        }
        return rest;
    }

    /** One, two or three. */
    int drawEnchantments(RandomSource random) {
        long all = common(two.denominator(), three.denominator()), number = below(random, all) - three.times(all).floor();
        return number < 0 ? 3 : number < two.times(all).floor() ? 2 : 1;
    }

    static boolean hits(Fraction share, RandomSource random) {
        return below(random, share.denominator()) < share.numerator();
    }

    private static long common(long a, long b) {
        return BigInteger.valueOf(a).divide(BigInteger.valueOf(a).gcd(BigInteger.valueOf(b))).multiply(BigInteger.valueOf(b)).longValueExact();
    }

    /** Every number from 0 to one below the end is equally likely, also with ends that are far too large for an int. */
    static long below(RandomSource random, long end) {
        if (end <= Integer.MAX_VALUE) return random.nextInt((int) end);
        long most = Long.MAX_VALUE - Long.MAX_VALUE % end, number;
        do number = random.nextLong() >>> 1; while (number >= most);
        return number % end;
    }

    // ---------------------------------------------------------------- files

    /** @param usual for everything that is not in there, @param problems place and what was expected. What is wrong counts as not written */
    public static Odds read(JsonObject json, Odds usual, BiConsumer<String, String> problems) {
        Map<Integer, Fraction> tiers = usual.tiers;
        int rest = usual.rest, from = usual.from, to = usual.to;
        if (json.has("chances")) {
            Map<Integer, Fraction> own = new TreeMap<>();
            Integer ownRest = json.get("chances") instanceof JsonObject written ? tiers(written, own, problems) : null;
            if (ownRest != null) {
                tiers = own;
                rest = ownRest;
            } else if (!(json.get("chances") instanceof JsonObject)) problems.accept("chances", "expected { \"2\": \"rest\", \"3\": 45, \"4\": 8, \"5\": \"1:1000\" }, found " + json.get("chances"));
        }
        Fraction enchanted = share(json, "enchanted", usual.enchanted, problems), affixes = share(json, "affixes", usual.affixes, problems), two = share(json, "two_enchantments", usual.two, problems), three = share(json, "three_enchantments", usual.three, problems);
        if (two.plus(three).compareTo(ALL) > 0) {
            problems.accept("two_enchantments", "together with \"three_enchantments\" that is more than 100 percent, both are not used");
            two = usual.two;
            three = usual.three;
        }
        if (json.has("enchanting_levels")) {
            if (json.get("enchanting_levels") instanceof JsonArray range && range.size() == 2 && level(range.get(0)) > 0 && level(range.get(1)) > 0) {
                from = Math.min(level(range.get(0)), level(range.get(1)));
                to = Math.max(level(range.get(0)), level(range.get(1)));
            } else problems.accept("enchanting_levels", "expected two whole numbers from 1 to " + MOST_LEVEL + " like [10, 30], found " + json.get("enchanting_levels"));
        }
        Power power = usual.power;
        if (json.has(Power.KEY)) {
            Power own = Power.read(json.get(Power.KEY));
            if (own == null) problems.accept(Power.KEY, Power.EXPECTED + ", found " + json.get(Power.KEY));
            else power = own;
        }
        return new Odds(tiers, rest, enchanted, affixes, from, to, two, three, power);
    }

    /** Returns the tier with the rest, null if all of it is of no use. */
    private static Integer tiers(JsonObject written, Map<Integer, Fraction> own, BiConsumer<String, String> problems) {
        Integer rest = null;
        for (String key : written.keySet()) {
            if (!key.matches("[1-" + MOST_TIERS + "]")) {
                problems.accept("chances." + key, "expected a tier from \"1\" to \"" + MOST_TIERS + "\", the chances are not used");
                return null;
            }
            int tier = Integer.parseInt(key);
            if (written.get(key) instanceof JsonPrimitive word && word.isString() && word.getAsString().equals("rest")) {
                if (rest != null) {
                    problems.accept("chances." + key, "only one tier can have the rest, the chances are not used");
                    return null;
                }
                rest = tier;
                continue;
            }
            Fraction share = share(written.get(key));
            if (share == null) {
                problems.accept("chances." + key, "expected percent like 8 or 0.5, \"1:1000\" or \"rest\", found " + written.get(key) + ", the chances are not used");
                return null;
            }
            own.put(tier, share);
        }
        if (rest == null) {
            problems.accept("chances", "expected one tier with \"rest\", it gets everything that is left to 100 percent; the chances are not used");
            return null;
        }
        try {
            long all = 1;
            for (Fraction one : own.values()) all = common(all, one.denominator());
            if (sum(own).compareTo(ALL) <= 0) return rest;
            problems.accept("chances", "more than 100 percent together, they are not used");
        } catch (ArithmeticException e) {
            problems.accept("chances", "these numbers have no common measure anybody can count with, use rounder ones; the chances are not used");
        }
        return null;
    }

    private static int level(JsonElement json) {
        return json instanceof JsonPrimitive number && number.isNumber() && number.getAsDouble() == number.getAsInt() && number.getAsInt() <= MOST_LEVEL ? number.getAsInt() : 0;
    }

    private static Fraction share(JsonObject json, String key, Fraction usual, BiConsumer<String, String> problems) {
        if (!json.has(key)) return usual;
        Fraction share = share(json.get(key));
        if (share == null) problems.accept(key, "expected percent from 0 to 100 or \"1:1000\", found " + json.get(key));
        return share == null ? usual : share;
    }

    /** "8" and "0.5" are percent, "1:1000" is one of a thousand. Null for everything else. */
    public static Fraction share(JsonElement json) {
        if (!(json instanceof JsonPrimitive value) || value.isBoolean()) return null;
        try {
            String text = value.getAsString().trim();
            if (value.isString() && text.startsWith("1:")) {
                long of = Long.parseLong(text.substring(2).trim());
                return of < 1 || of > MOST_OF ? null : new Fraction(1, of);
            }
            BigDecimal percent = new BigDecimal(text).stripTrailingZeros();
            if (percent.signum() < 0 || percent.compareTo(BigDecimal.valueOf(100)) > 0 || percent.scale() > 7) return null;
            BigDecimal share = percent.movePointLeft(2);
            return new Fraction(share.scaleByPowerOfTen(9).longValueExact(), MOST_OF);
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }

    /** What somebody types: "8", "0,05 %" or "1:2000". Null if that means nothing. */
    @Nullable
    public static Fraction typed(String text) {
        String plain = text.replace("%", "").replace(',', '.').replaceAll("\\s+", "");
        return plain.isEmpty() ? null : share(new JsonPrimitive(plain));
    }

    /** The same as it stands in a file, so that reading it gives exactly this share again. */
    public static JsonElement json(Fraction share) {
        if (share.numerator() == 1 && share.denominator() >= 100 && share.denominator() <= MOST_OF && share.times(100).denominator() > 1) return new JsonPrimitive("1:" + share.denominator());
        BigDecimal percent = new BigDecimal(share.numerator()).multiply(BigDecimal.valueOf(100)).divide(new BigDecimal(share.denominator()), 7, java.math.RoundingMode.DOWN).stripTrailingZeros();
        return new JsonPrimitive(percent.scale() < 0 ? percent.setScale(0) : percent); // 20 and not 2E+1
    }

    /** One step more or less: whole percent, and below that one of 200, 500, 1000 and so on. */
    public static Fraction step(Fraction now, int by) {
        Fraction one = new Fraction(1, 100);
        if (by > 0) {
            if (now.signum() == 0) return one.times(by);
            for (int i = STEPS.length - 1; i >= 0; i--) if (now.compareTo(new Fraction(1, STEPS[i])) < 0) return new Fraction(1, STEPS[i]);
            Fraction more = now.plus(one.times(by));
            return more.compareTo(ALL) > 0 ? ALL : more;
        }
        if (now.compareTo(one) > 0) {
            Fraction less = now.plus(one.times(by));
            return less.compareTo(one) < 0 ? one : less;
        }
        for (int step : STEPS) if (now.compareTo(new Fraction(1, step)) > 0) return new Fraction(1, step);
        return Fraction.ZERO;
    }

    /** The tier with the rest pays for it, so it never gets more than there is. */
    public Odds with(int tier, Fraction share) {
        Map<Integer, Fraction> all = new TreeMap<>(tiers);
        Fraction most = share(tier).plus(share(rest));
        all.put(tier, share.compareTo(most) > 0 ? most : share);
        return new Odds(all, rest, enchanted, affixes, from, to, two, three, power);
    }

    public Odds withEnchanted(Fraction share) {
        return new Odds(tiers, rest, share, affixes, from, to, two, three, power);
    }

    public Odds withAffixes(Fraction share) {
        return new Odds(tiers, rest, enchanted, share, from, to, two, three, power);
    }

    public Odds withPower(Power power) {
        return new Odds(tiers, rest, enchanted, affixes, from, to, two, three, power);
    }

    /** What counts for a loot table before it says something itself: it brings its own enchantments, so nobody puts more on the item just because other goods have them. */
    public Odds forTables() {
        return withEnchanted(Fraction.ZERO);
    }

    /** Books with two and with three, never more than all of them together. */
    public Odds withBooks(Fraction two, Fraction three) {
        return two.plus(three).compareTo(ALL) > 0 ? this : new Odds(tiers, rest, enchanted, affixes, from, to, two, three, power);
    }

    /** What the odds are about. */
    public enum About { ITEMS, BOOK, TABLE }

    /** Writes down how likely everything is. @param mods which of the two settings for the second dice counts, the other one stays as it is */
    public void write(JsonObject into, About about, MysteryMods mods) {
        if (about == About.BOOK) {
            into.add("two_enchantments", json(two));
            into.add("three_enchantments", json(three));
            return;
        }
        if (about == About.ITEMS) {
            JsonObject chances = new JsonObject();
            for (int tier = 1; tier <= MOST_TIERS; tier++) {
                if (tier == rest) chances.addProperty("" + tier, "rest");
                else if (tiers.containsKey(tier)) chances.add("" + tier, json(tiers.get(tier)));
            }
            into.add("chances", chances);
        }
        if (mods.power()) into.add(Power.KEY, power.json());
        if (mods.affixes()) into.add("affixes", json(affixes));
        else into.add("enchanted", json(enchanted));
    }

    /** Rare things as "1:1000", nobody can read such small percent well. */
    public static Component text(Fraction share) {
        String number = number(share);
        return number.indexOf(':') >= 0 ? Component.literal(number) : Percent.of(number);
    }

    /** The same without a sign for percent. */
    public static String number(Fraction share) {
        if (share.numerator() == 1 && share.denominator() >= 100) return "1:" + share.denominator();
        return new BigDecimal(share.numerator()).multiply(BigDecimal.valueOf(100)).divide(new BigDecimal(share.denominator()), 4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
