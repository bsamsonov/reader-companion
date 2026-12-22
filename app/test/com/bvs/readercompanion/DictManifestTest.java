package com.bvs.readercompanion;

import java.util.List;

final class DictManifestTest {
    private static final String HEADER = "# reader-companion-dicts 1\n";
    private static final String ROW = "de\tDeutsch\t4\t123\t100\t400\t" + "A9".repeat(32)
            + "\ten-de.tsv.gz\tnicht: \tWikDict\tCC BY-SA";

    public static void main(String[] args) throws Exception {
        DictInfo de = new DictInfo("de", "Deutsch", 4, 123, 100, 400, "A9".repeat(32),
                "en-de.tsv.gz", "nicht: ", "WikDict", "CC BY-SA");
        DictInfo es = new DictInfo("es", "Español", 1, 25, 500, 1400, "0".repeat(64),
                "en-es.tsv.gz", "no: ", "WikDict", "CC BY-SA");
        check(DictManifest.parse((HEADER + "\n# comment\n" + ROW + "\tfuture\n" + es.row()).replace("\n", "\r\n"))
                .dictionaries().equals(List.of(de, es)), "manifest, unknown fields and preserved negation");
        check(DictManifest.parse(HEADER).dictionaries().isEmpty(), "empty catalog");
        check(de.row().equals(ROW), "metadata row round trip");
        invalid("wrong header\n" + ROW, "header");
        invalid(HEADER + ROW.replace("en-de.tsv.gz", "../en-de.tsv.gz"), "file path");
        invalid(HEADER + ROW.replace("en-de.tsv.gz", ".hidden"), "hidden file");
        invalid(HEADER + ROW + "\n" + ROW, "duplicate language");
        invalid(HEADER + ROW.replace("de\tDeutsch", "DE\tDeutsch"), "language");
        invalid(HEADER + ROW.replace("A9".repeat(32), "g".repeat(64)), "digest");
        invalid(HEADER + ROW.replace("\t4\t123", "\t4.0\t123"), "version");
        invalid(HEADER + ROW.replace("\t100\t400", "\t0\t400"), "zero size");
        invalid(HEADER + ROW.replace("\t100\t400", "\t52428801\t400"), "compressed limit");
        invalid(HEADER + ROW.replace("\t100\t400", "\t100\t209715201"), "TSV limit");
        invalid(HEADER + ROW.substring(0, ROW.lastIndexOf('\t')), "missing field");
        System.out.println("DictManifestTest: OK");
    }

    private static void invalid(String text, String label) throws Exception {
        try {
            DictManifest.parse(text);
            throw new AssertionError(label);
        } catch (DictException.Corrupt expected) {
            check(!expected.getMessage().isEmpty(), label + " has an explanation");
        }
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
