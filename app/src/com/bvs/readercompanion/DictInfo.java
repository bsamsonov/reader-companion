package com.bvs.readercompanion;

record DictInfo(String lang, String name, int version, int rows, long size, long tsvSize,
                String sha256, String file, String negation, String source, String license) {
    DictInfo {
        checkLang(lang);
        if (!file.matches("[A-Za-z0-9._-]+") || file.startsWith(".")) throw new IllegalArgumentException("Invalid dictionary file");
        if (!sha256.matches("[0-9a-fA-F]{64}")) throw new IllegalArgumentException("Invalid dictionary SHA-256");
        if (rows <= 0 || size <= 0 || size > 50L * 1024 * 1024 || tsvSize <= 0 || tsvSize > 200L * 1024 * 1024) {
            throw new IllegalArgumentException("Invalid dictionary sizes");
        }
        for (String field : new String[]{name, negation, source, license}) {
            if (field == null || field.indexOf('\t') >= 0 || field.indexOf('\r') >= 0 || field.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("Invalid dictionary field");
            }
        }
    }

    static void checkLang(String lang) {
        if (lang == null || !lang.matches("[a-z]{2,3}")) throw new IllegalArgumentException("Invalid dictionary language");
    }

    static DictInfo parseRow(String line) throws DictException.Corrupt {
        String[] f = line.split("\\t", -1);
        if (f.length < 11) throw new DictException.Corrupt("Incomplete dictionary entry");
        try {
            return new DictInfo(f[0], f[1], Integer.parseInt(f[2]), Integer.parseInt(f[3]), Long.parseLong(f[4]),
                    Long.parseLong(f[5]), f[6], f[7], f[8], f[9], f[10]);
        } catch (IllegalArgumentException e) {
            throw new DictException.Corrupt("Invalid dictionary entry: " + e.getMessage(), e);
        }
    }

    String row() {
        return String.join("\t", lang, name, Integer.toString(version), Integer.toString(rows), Long.toString(size),
                Long.toString(tsvSize), sha256, file, negation, source, license);
    }
}
