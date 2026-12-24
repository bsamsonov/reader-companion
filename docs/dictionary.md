# Offline dictionaries

Reader Companion looks up tapped words and selected expressions in an English–Russian dictionary shipped with the APK
or in a downloaded one: Ukrainian, German, French, Spanish or Polish. All of them have the same format and the same lookup.
Except for the next section, this document describes the built-in one.
The word card shows Russian translations, English glosses, and part-of-speech labels when available.
Selected senses can be saved to AnkiDroid with the matched headword and the sentence from the book.

## Downloadable dictionaries

| Language | Source | Rows | Download |
| --- | --- | ---: | ---: |
| Ukrainian | Wiktionary via Kaikki, plus [about a hundred words](../tools/extra-uk.tsv) added by hand | 57,071 | 1.6 MB |
| German | WikDict | 157,801 | 3.5 MB |
| French | WikDict | 199,431 | 3.8 MB |
| Spanish | WikDict | 110,916 | 2.7 MB |
| Polish | WikDict | 119,286 | 2.7 MB |

The app takes the list of these files from [dicts.tsv](https://github.com/bsamsonov/listen-read-kit/blob/main/dicts/dicts.tsv) of listen-read-kit, which is
packaged into the APK, and downloads the files from the [`dicts` release](https://github.com/bsamsonov/listen-read-kit/releases/tag/dicts) of that repository.
A published file is never replaced or removed: a new version gets a new name.

The scripts for these files stay here. `tools/get_dicts.sh OUTDIR VERSION` downloads the sources, converts them
([build_dict.py](../tools/build_dict.py), [build_kaikki.py](../tools/build_kaikki.py)), checks the row count and
the format ([check_dict.py](../tools/check_dict.py)) and packs the files with a `manifest.tsv` into `OUTDIR`
([pack_dicts.py](../tools/pack_dicts.py)).

The app unpacks the file into its private no-backup directory while it downloads, checks the sizes, the SHA-256 and the
rows, and only then puts it in place of the previous one. A failed or cancelled download leaves the installed dictionary as it was.
[DictDownload.java](https://github.com/bsamsonov/listen-read-kit/blob/main/core/src/io/github/bsamsonov/listenreadkit/core/DictDownload.java), [DictStore.java](https://github.com/bsamsonov/listen-read-kit/blob/main/core/src/io/github/bsamsonov/listenreadkit/core/DictStore.java)

## Source and build

The dictionary comes from WikDict en–ru, derived from Wiktionary via DBnary.
The data is licensed under Creative Commons Attribution–ShareAlike 4.0 (CC BY-SA 4.0).
The APK includes an attribution notice that identifies the TSV conversion as a modification. [Dictionary notice](../app/notices/wikdict.txt)

1. The download script defaults to WikDict's `2_2026-06` SQLite release. Set `DICT_URL` to use a different URL.
   The script downloads to `dict/en-ru.sqlite3.part`, checks that `translation` and `simple_translation`
   both contain rows, and then renames the validated file to `dict/en-ru.sqlite3`. [get_dict.sh](../tools/get_dict.sh)
2. The APK build generates `app/assets/dict.tsv` if it is missing or if the database or converter is newer.
   It invokes the download script only if regeneration is needed and the SQLite file is missing.
   `aapt2 link` packages the dictionary and the notices through `-A`. [build.sh](../app/build.sh)

## TSV format

The converter opens SQLite read-only. It takes detailed senses from `translation` and uses
`simple_translation` for spellings absent from the detailed table. The SQL ranks rows by
`ORDER BY score DESC, importance DESC, source, seq`. [build_dict.py](https://github.com/bsamsonov/listen-read-kit/blob/main/tools/build_dict.py)

Each UTF-8 line contains five tab-separated fields, with no header.

```text
lookup_key<TAB>display_headword<TAB>part_of_speech<TAB>gloss<TAB>translations
```

- The key lowercases the headword and maps four apostrophe variants to ASCII `'`.
  The display headword keeps its capitalization and apostrophe spelling.
- The converter groups rows by display headword, part of speech, and sense identity.
  It deduplicates translations within a sense and joins them with `, `. It replaces embedded
  line breaks and tabs with spaces, unwraps Wiktionary links in translations, and removes combining acute accents from them.
- The output is sorted by the UTF-8 bytes of the lookup key. Equal keys are contiguous and can
  contain distinct display headwords. Part-of-speech and sense groups retain their insertion order
  from the ranked input. The converter writes a `.part` file before replacing the TSV. [build_dict.py](https://github.com/bsamsonov/listen-read-kit/blob/main/tools/build_dict.py)

## From tap to card

Lookup and the card are part of [listen-read-kit](https://github.com/bsamsonov/listen-read-kit) (modules `core` and `ui`). The app copies the APK asset into its
private no-backup directory when the copy is missing or the package update timestamp changes, and lookups run on a
background worker. [WordCard.java](https://github.com/bsamsonov/listen-read-kit/blob/main/ui/src/io/github/bsamsonov/listenreadkit/ui/WordCard.java)

`WordDict` memory-maps the TSV file and binary-searches it by the lookup key. [WordDict.java](https://github.com/bsamsonov/listen-read-kit/blob/main/core/src/io/github/bsamsonov/listenreadkit/core/WordDict.java)

A tap checks nearby three- and two-word expressions before looking up the word itself. A selection supplies the whole
phrase. Both paths also try base forms of the first word, so `gave up` can match `give up`.
[Words.java](https://github.com/bsamsonov/listen-read-kit/blob/main/core/src/io/github/bsamsonov/listenreadkit/core/Words.java)

The card preselects the first sense and lets the reader choose several senses of one headword before saving.

## Lemmatization and sense ordering

The lemmatizer lowercases the word, strips punctuation and offers base forms: possessives and clitics, plurals, past and
`-ing` forms, comparatives, adverbs, irregular forms (`flew` to `fly`) and spelling variants (`parlour` to `parlor`).
[Lemmatizer.java](https://github.com/bsamsonov/listen-read-kit/blob/main/core/src/io/github/bsamsonov/listenreadkit/core/Lemmatizer.java)

Senses of a base form are filtered by part of speech, with looser passes if nothing is left. An `un-` word the dictionary
lacks can be shown as the negation of the word without it. For some forms verb senses or the base headword come first,
so `found` can show `find` before `found`. [WordDict.java](https://github.com/bsamsonov/listen-read-kit/blob/main/core/src/io/github/bsamsonov/listenreadkit/core/WordDict.java)

## Coverage and limits

The generated snapshot has 126,267 sense rows, 96,101 display headwords, and 95,219 distinct
lookup keys, including 27,924 multiword keys. It occupies about 10 MB.

The figures below come from an earlier corpus measurement. A miss meant that `WordDict.lookup`
returned no entry for a normalized token. The measurement counts misses by distinct form and by
occurrence. Sense accuracy, expression lookup from taps, and coverage of modern prose were outside
its scope. [DictionaryMeasure.java](../app/test/com/bvs/readercompanion/DictionaryMeasure.java)

| Corpus | Distinct forms | Distinct misses | Missed occurrences |
| --- | ---: | ---: | ---: |
| *Animal Farm* | 3,950 | 88 (2.2%) | 215 of 30,210 (0.7%) |
| Six Project Gutenberg books | 17,044 | 1,421 (8.3%) | 6,290 (1.4%) |

Current tests cover previously reported misses such as `owed`, `gentlemen`, `tolerably`, and
`organised` with explicit base forms and sample dictionary rows. The table predates those rules.
The tests also cover UTF-8 lookup, result ordering, part-of-speech filtering, and fallback behavior. [LemmatizerTest.java](https://github.com/bsamsonov/listen-read-kit/blob/main/core/test/io/github/bsamsonov/listenreadkit/core/LemmatizerTest.java), [WordDictTest.java](https://github.com/bsamsonov/listen-read-kit/blob/main/core/test/io/github/bsamsonov/listenreadkit/core/WordDictTest.java)

Coverage depends on the bundled entries and the forms the rules can generate. A fallback may return
a related sense with a different part of speech, and the card leaves sense selection to the reader.
Phrase lookup depends on stored expressions. For a word or a selected phrase the dictionary lacks, the card asks the
[MyMemory](https://mymemory.translated.net) service, unless the reader has turned this off; only the word or the phrase
is sent. [MyMemorySource.java](https://github.com/bsamsonov/listen-read-kit/blob/main/ui/src/io/github/bsamsonov/listenreadkit/ui/MyMemorySource.java)
For free-form translation, separate buttons pass the word, the selection or the sentence to Google Translate
(the app or its website). [WordCard.java](https://github.com/bsamsonov/listen-read-kit/blob/main/ui/src/io/github/bsamsonov/listenreadkit/ui/WordCard.java)

## Alternatives considered

| Alternative | Why it was left out of the bundled dictionary |
| --- | --- |
| FreeDict eng–rus | Repackages the same WikDict data with fewer entries. |
| Direct DBnary or Kaikki extracts | Overlap with the Wiktionary source. Kaikki adds large dump files and conversion work. |
| Debian `mueller7-dict` package | A possible supplement for older vocabulary. It covered 359 of 1,244 filtered misses in the six-book sample. Limited modern vocabulary, a second dictionary pipeline, and GPL licensing considerations weighed against bundling it. |
| Commercial or redistribution-restricted dictionaries | Their terms restrict redistribution in a public release. |
| ML Kit or Bergamot | Address free-form translation. Model size and Android integration added substantial overhead. |
| Online translation APIs | Require connectivity and send text to a remote service. One, MyMemory, is used only for words and phrases the dictionary lacks, and can be turned off. |