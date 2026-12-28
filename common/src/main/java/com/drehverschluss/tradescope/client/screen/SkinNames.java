package com.drehverschluss.tradescope.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * The names below the small stalls of one row. A name with several words takes two lines if one is not enough. A single long word may stick out of its place as long as it does not
 * come near the name beside it. Only what does not fit even then is cut. No client classes in here.
 */
final class SkinNames {
    /** Pixels between two names, and the most a word may be wider than its place. */
    private static final int GAP = 2, OUT = 22;
    private static final String DOTS = "...";

    /** @param cut the whole name is only in the hint */
    record Name(List<Line> lines, boolean cut) {}

    /** @param x from the left edge of the window */
    record Line(String text, int x, int width) {}

    private SkinNames() {}

    /** Does this name need a second line? */
    static boolean isLong(String name, int place, ToIntFunction<String> measure) {
        return split(name, place, measure).size() > 1;
    }

    /** Between its words, as much as fits into the first line. */
    private static List<String> split(String name, int place, ToIntFunction<String> measure) {
        if (measure.applyAsInt(name) <= place) return List.of(name);
        int at = -1;
        for (int space = name.indexOf(' '); space > 0; space = name.indexOf(' ', space + 1)) if (at < 0 || measure.applyAsInt(name.substring(0, space)) <= place) at = space;
        return at < 0 ? List.of(name) : List.of(name.substring(0, at), name.substring(at + 1).strip());
    }

    /**
     * @param place width of one place, they lie side by side from {@code left} on
     * @param from  no name begins before this, @param to and none ends behind this
     */
    static List<Name> row(List<String> names, int left, int place, int from, int to, ToIntFunction<String> measure) {
        List<List<String>> texts = names.stream().map(name -> split(name, place, measure)).toList();
        List<Line[]> placed = new ArrayList<>();
        boolean[] cut = new boolean[names.size()];
        // First everything inside of its own place, then the long words take what is left
        for (int i = 0; i < names.size(); i++) {
            Line[] lines = new Line[texts.get(i).size()];
            for (int line = 0; line < lines.length; line++) {
                String text = shorter(texts.get(i).get(line), place, measure);
                lines[line] = line(text, measure.applyAsInt(text), left + i * place, place, from, to);
            }
            placed.add(lines);
        }
        for (int i = 0; i < names.size(); i++) for (int line = 0; line < placed.get(i).length; line++) {
            String whole = texts.get(i).get(line);
            if (placed.get(i)[line].text.equals(whole)) continue;
            int width = measure.applyAsInt(whole), low = from, high = to;
            if (i > 0 && line < placed.get(i - 1).length) low = Math.max(low, placed.get(i - 1)[line].x + placed.get(i - 1)[line].width + GAP);
            if (i + 1 < names.size() && line < placed.get(i + 1).length) high = Math.min(high, placed.get(i + 1)[line].x - GAP);
            if (whole.indexOf(' ') < 0 && width <= place + OUT && width <= high - low) placed.get(i)[line] = line(whole, width, left + i * place, place, low, high);
            else cut[i] = true;
        }
        List<Name> all = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) all.add(new Name(List.of(placed.get(i)), cut[i]));
        return all;
    }

    /** In the middle of its place, or as near to that as it can be. */
    private static Line line(String text, int width, int left, int place, int low, int high) {
        return new Line(text, Math.max(low, Math.min(high - width, left + (place - width + 1) / 2)), width);
    }

    private static String shorter(String text, int place, ToIntFunction<String> measure) {
        if (measure.applyAsInt(text) <= place) return text;
        int end = text.length();
        while (end > 0 && measure.applyAsInt(text.substring(0, end).stripTrailing() + DOTS) > place) end = text.offsetByCodePoints(end, -1);
        return text.substring(0, end).stripTrailing() + DOTS;
    }
}
