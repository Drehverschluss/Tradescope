package com.drehverschluss.tradescope.skin;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.stall.StallStatistics;
import com.drehverschluss.tradescope.trade.Currency;
import com.google.gson.JsonElement;
import com.google.gson.JsonSyntaxException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatFormatter;

/**
 * How much of a statistic. The game counts ways in centimeters, time in ticks and damage in tenths, somebody who writes or reads it does not. The marks between the digits are
 * in the language file, so the server can write a number and every player reads it as usual.
 */
public enum Amount {
    NUMBER, DISTANCE, TIME, TENTHS,
    /** Written and counted in emeralds. With coins players read what those are worth. */
    MONEY;

    private static final Pattern WRITTEN = Pattern.compile("(\\d{1,12})(?:[.,](\\d{1,3}))?\\s?([a-z]*)");

    /** @param name as somebody writes it in a file, and the end of its key in the language file, @param size in what the game counts */
    private record Unit(String name, long size) {}

    private static final Unit SECOND = new Unit("s", 20), MINUTE = new Unit("min", 1200), HOUR = new Unit("h", 72_000), METER = new Unit("m", 100), KILOMETER = new Unit("km", 100_000);

    static Amount of(Stat<?> stat) {
        return stat.formatter == StatFormatter.DISTANCE ? DISTANCE : stat.formatter == StatFormatter.TIME ? TIME : stat.formatter == StatFormatter.DIVIDE_BY_TEN ? TENTHS : stat.formatter == StallStatistics.MONEY ? MONEY : NUMBER;
    }

    /** Largest first. */
    private List<Unit> units() {
        return switch (this) {
            case TIME -> List.of(HOUR, MINUTE, SECOND);
            case DISTANCE -> List.of(KILOMETER, METER);
            default -> List.of();
        };
    }

    /** What somebody can write, for a message in the chat. */
    String examples() {
        return switch (this) {
            case TIME -> "10h, 30min, 45s";
            case DISTANCE -> "5km, 200m";
            default -> "10, 1000";
        };
    }

    /** 1000, "1000", "10h", "30min", "5km" or "2.5 km". Throws with what is wrong. */
    int read(JsonElement json) {
        if (!json.isJsonPrimitive() || json.getAsJsonPrimitive().isBoolean()) throw new JsonSyntaxException("\"count\" is no number");
        return read(json.getAsString());
    }

    int read(String text) {
        Matcher matcher = WRITTEN.matcher(text);
        if (!matcher.matches()) throw new JsonSyntaxException("\"" + text + "\" is no number like 1000 or \"10h\"");
        String unit = matcher.group(3);
        BigDecimal number = new BigDecimal(matcher.group(1) + (matcher.group(2) == null ? "" : "." + matcher.group(2)));
        if (!unit.isEmpty()) number = number.multiply(BigDecimal.valueOf(units().stream().filter(one -> one.name.equals(unit)).findFirst()
            .orElseThrow(() -> new JsonSyntaxException("\"" + text + "\": " + (units().isEmpty() ? "this is counted without a unit" : "possible units are " + String.join(", ", units().stream().map(Unit::name).toList())))).size));
        if (number.signum() <= 0 || number.stripTrailingZeros().scale() > 0 || number.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) throw new JsonSyntaxException("\"" + text + "\" has to be a whole number from 1 to " + Integer.MAX_VALUE + " in what the game counts");
        return number.intValueExact();
    }

    /** "10,000", "10 h", "5 km". */
    public Component text(long all) {
        if (isCoins()) return coins(all);
        Unit unit = unitFor(all);
        return withUnit(number(all, unit), unit);
    }

    /** "3,512 / 10,000", "3.2 / 5 km". What is done is rounded down, so it never says that nothing is missing. */
    public Component progress(long done, long all) {
        if (isCoins()) return Component.translatable("tradescope.skin.window.progress", coins(Math.clamp(done, 0, all)), coins(all));
        Unit unit = unitFor(all);
        return Component.translatable("tradescope.skin.window.progress", number(Math.clamp(done, 0, all), unit), withUnit(number(all, unit), unit));
    }

    private boolean isCoins() {
        return this == MONEY && Currency.current().hasPurse();
    }

    private static Component coins(long emeralds) {
        return Coins.text(Currency.current(), emeralds * Currency.current().emeraldValue());
    }

    /** The largest one in which it is at least 1. */
    private Unit unitFor(long all) {
        for (Unit unit : units()) if (all >= unit.size) return unit;
        return this == TENTHS ? new Unit("", 10) : units().isEmpty() ? new Unit("", 1) : units().getLast();
    }

    private static Component withUnit(Component number, Unit unit) {
        return unit.name.isEmpty() ? number : Component.translatable("tradescope.number." + unit.name, number);
    }

    /** With one digit behind the point if it is not whole. */
    private static Component number(long value, Unit unit) {
        BigDecimal number = BigDecimal.valueOf(value).divide(BigDecimal.valueOf(unit.size), 1, RoundingMode.DOWN);
        Component whole = whole(number.longValue());
        int tenths = number.remainder(BigDecimal.ONE).movePointRight(1).intValue();
        return tenths == 0 ? whole : Component.translatable("tradescope.number.tenths", whole, tenths);
    }

    /** "10,000" or "10.000". */
    public static Component whole(long number) {
        List<String> groups = new ArrayList<>();
        for (long rest = number; ; rest /= 1000) {
            groups.addFirst(rest < 1000 ? "" + rest : String.format(java.util.Locale.ROOT, "%03d", rest % 1000));
            if (rest < 1000) break;
        }
        MutableComponent text = Component.literal(groups.getFirst());
        for (String group : groups.subList(1, groups.size())) text = Component.translatable("tradescope.number.thousands", text, group);
        return text;
    }
}
