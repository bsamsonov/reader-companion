package com.bvs.readercompanion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Groups dictionary senses by part of speech for display in the word card. */
final class SenseGroups {
    private SenseGroups() {}

    /**
     * Groups senses by {@link WordDict.Sense#pos}, ordering groups by first appearance of each part of speech
     * and keeping dictionary order within each group.
     */
    static List<List<WordDict.Sense>> byPos(List<WordDict.Sense> senses) {
        if (senses.isEmpty()) return List.of();
        Map<String, List<WordDict.Sense>> grouped = new LinkedHashMap<>();
        for (WordDict.Sense s : senses) {
            String pos = s.pos == null ? "" : s.pos;
            grouped.computeIfAbsent(pos, unused -> new ArrayList<>()).add(s);
        }
        List<List<WordDict.Sense>> result = new ArrayList<>(grouped.size());
        for (List<WordDict.Sense> group : grouped.values()) result.add(Collections.unmodifiableList(group));
        return Collections.unmodifiableList(result);
    }

    /** Formats a part-of-speech tag for a group header, or returns an empty string when absent. */
    static String posLabel(String pos) {
        if (pos == null || pos.isEmpty()) return "";
        return pos.replace('_', ' ');
    }
}
