package com.bvs.readercompanion;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

record DictManifest(List<DictInfo> dictionaries) {
    static final String HEADER = "# reader-companion-dicts 1";

    DictManifest {
        dictionaries = List.of(dictionaries.toArray(new DictInfo[0]));
    }

    static DictManifest parse(String text) throws DictException.Corrupt {
        String[] lines = text.split("\\r\\n|\\n|\\r", -1);
        if (!HEADER.equals(lines[0])) throw new DictException.Corrupt("Invalid dictionary manifest header");
        List<DictInfo> dictionaries = new ArrayList<>();
        Set<String> languages = new HashSet<>();
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.trim().isEmpty() || line.startsWith("#")) continue;
            DictInfo info = DictInfo.parseRow(line);
            if (!languages.add(info.lang())) throw new DictException.Corrupt("Duplicate dictionary language: " + info.lang());
            dictionaries.add(info);
        }
        return new DictManifest(dictionaries);
    }
}
