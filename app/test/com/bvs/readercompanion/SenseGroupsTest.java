package com.bvs.readercompanion;

import java.util.List;

import static com.bvs.readercompanion.BooksTest.eq;

final class SenseGroupsTest {
    public static void main(String[] args) {
        empty();
        singleGroup();
        interleavedOrderAndStability();
        emptyPosGroup();
        posLabels();
        System.out.println("SenseGroupsTest: OK");
    }

    private static void empty() {
        eq(List.of(), SenseGroups.byPos(List.of()));
    }

    private static void singleGroup() {
        WordDict.Sense a = new WordDict.Sense("noun", "first", "t1");
        WordDict.Sense b = new WordDict.Sense("noun", "second", "t2");
        List<List<WordDict.Sense>> groups = SenseGroups.byPos(List.of(a, b));
        eq(1, groups.size());
        eq(List.of(a, b), groups.get(0));
        same(a, groups.get(0).get(0));
        same(b, groups.get(0).get(1));
    }

    private static void interleavedOrderAndStability() {
        WordDict.Sense v1 = new WordDict.Sense("verb", "employ", "t1");
        WordDict.Sense n1 = new WordDict.Sense("noun", "purpose", "t2");
        WordDict.Sense v2 = new WordDict.Sense("verb", "consume", "t3");
        WordDict.Sense a1 = new WordDict.Sense("adjective", "usual", "t4");
        WordDict.Sense n2 = new WordDict.Sense("noun", "habit", "t5");
        WordDict.Sense v3 = new WordDict.Sense("verb", "consume", "t3");

        List<WordDict.Sense> input = List.of(v1, n1, v2, a1, n2, v3);
        List<List<WordDict.Sense>> groups = SenseGroups.byPos(input);
        eq(3, groups.size());
        eq(List.of(v1, v2, v3), groups.get(0));
        eq(List.of(n1, n2), groups.get(1));
        eq(List.of(a1), groups.get(2));
        // First displayed sense must stay the exact first dictionary sense instance.
        same(input.get(0), groups.get(0).get(0));
        same(v2, groups.get(0).get(1));
        same(v3, groups.get(0).get(2));
    }

    private static void emptyPosGroup() {
        WordDict.Sense e1 = new WordDict.Sense("", "g1", "t1");
        WordDict.Sense n1 = new WordDict.Sense("noun", "g2", "t2");
        WordDict.Sense e2 = new WordDict.Sense("", "g3", "t3");
        List<List<WordDict.Sense>> firstEmpty = SenseGroups.byPos(List.of(e1, n1, e2));
        eq(2, firstEmpty.size());
        eq(List.of(e1, e2), firstEmpty.get(0));
        eq(List.of(n1), firstEmpty.get(1));
        same(e1, firstEmpty.get(0).get(0));

        List<List<WordDict.Sense>> secondEmpty = SenseGroups.byPos(List.of(n1, e1, e2));
        eq(2, secondEmpty.size());
        eq(List.of(n1), secondEmpty.get(0));
        eq(List.of(e1, e2), secondEmpty.get(1));
    }

    private static void posLabels() {
        eq("", SenseGroups.posLabel(""));
        eq("", SenseGroups.posLabel(null));
        eq("noun", SenseGroups.posLabel("noun"));
        eq("proper noun", SenseGroups.posLabel("proper_noun"));
        eq("auxiliary verb", SenseGroups.posLabel("auxiliary_verb"));
    }

    private static void same(Object expected, Object actual) {
        if (expected != actual) throw new AssertionError("expected same instance");
    }
}
