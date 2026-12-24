package com.drehverschluss.tradescope.trader;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** What happened while the trader files were read. */
public final class Report {
    private final List<Problem> problems = new ArrayList<>();
    /** Files with entries of mods that are not there, by mod. */
    private final Map<String, Set<String>> skipped = new TreeMap<>();
    int files, entries;

    record Problem(String source, String place, Message message) {
        @Override
        public String toString() {
            return source + (place.isEmpty() ? "" : ", " + place) + ": " + message;
        }
    }

    void problem(String source, String place, Message message) {
        problems.add(new Problem(source, place, message));
    }

    List<Problem> details() {
        return problems;
    }

    void skipped(String source, String mod) {
        skipped.computeIfAbsent(mod, m -> new TreeSet<>()).add(source);
    }

    /** Is everything that is wrong with this file only that mods are not there? */
    boolean isOnlySkipped(String source) {
        return skipped.values().stream().anyMatch(files -> files.contains(source)) && problems.stream().noneMatch(problem -> problem.source().equals(source));
    }

    /** Each one names the file, the place and what was expected. */
    public List<String> problems() {
        return problems.stream().map(Problem::toString).toList();
    }

    /** Mods that are not there and the files that mention them. That is no problem, only good to know. */
    public Map<String, Set<String>> skipped() {
        return skipped;
    }

    /** Files that are used. */
    public int files() {
        return files;
    }

    public int entries() {
        return entries;
    }

    public boolean isEmpty() {
        return files == 0 && problems.isEmpty();
    }
}
