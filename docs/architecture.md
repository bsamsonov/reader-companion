# Architecture

Reader Companion is a single Android module in one flat package,
`com.bvs.readercompanion`, built by [app/build.sh](../app/build.sh) with `aapt2`,
`javac`, `d8` and `apksigner` directly. For Google Play, `./build.sh aab` (package `com.bvs.readercompanion`; the development build is `.dev`, via `aapt2 --rename-manifest-package`) links the resources in proto format,
lays out the `base` module and builds a signed bundle with `bundletool`. No Gradle, no NDK, no third-party libraries.

The word card, the dictionaries, the lemmatizer, AnkiDroid export, the translation languages and dictionary downloads
come from [listen-read-kit](https://github.com/bsamsonov/listen-read-kit), our own library, a git submodule in `kit/` that is compiled from source with the
app. Its modules are [core](https://github.com/bsamsonov/listen-read-kit/tree/main/core), [text](https://github.com/bsamsonov/listen-read-kit/tree/main/text), [anki](https://github.com/bsamsonov/listen-read-kit/tree/main/anki) and
[ui](https://github.com/bsamsonov/listen-read-kit/tree/main/ui). The app has its own book parsers and does not use the ones in `text`.

```
book file ─► Books.open ─► Fb2Book / EpubBook / TxtBook / HtmlBook ─► Book (blocks + TOC)
                                   (Markup: tolerant tag parser)            │
                                                                            ▼
           PageView ◄── Pages (StaticLayout per block, page cache) ◄── PageBreaker
              │ tap on a word
              ▼
              Words ─► WordCard (kit ui) ─► WordDict + Lemmatizer (kit core)
                          │         └─ not in the dictionary ─► Translators ─► MyMemory
                          ▼
           AnkiDroid (kit anki)
```

## Main decisions

1. **Own layout engine in Java instead of a native renderer or a WebView.** A book becomes
   a list of blocks (paragraph, heading level N, subtitle, verse, epigraph, empty line, with
   bold and italic spans). Each block is laid out with Android's `StaticLayout`, and pages
   are cut from the line heights. The app therefore always knows which word is under the
   finger and where the page starts. A WebView with CSS columns was rejected: hit-testing
   words and keeping a stable position are harder there.
2. **Parsing is plain Java without `android.*`**, so all parsers are unit-tested on the JVM.
   A tolerant tag parser ([Markup](../app/src/com/bvs/readercompanion/Markup.java)) is used
   instead of SAX: real EPUB files contain `&nbsp;` and broken markup that a strict XML
   parser rejects. FB2 footnote bodies do not enter the main text.
3. **Position = (block index, character offset)**, not a page number: pages change with
   the font size. Pictures are blocks too, but they are not counted in a saved position, so
   places saved before the app showed pictures stay right. [Position](../app/src/com/bvs/readercompanion/Position.java) is stored per
   book, keyed by file name and size, so it survives re-layout and moving the file.
4. **Tap translates, swipe turns pages.** A tap on a word opens the translation card; a tap
   on empty space (margins, line ends, between paragraphs) turns the page by zones; the top
   bar opens the menu; long press and drag select a phrase. The card opens on the side of
   the screen away from the word's lines, so the word stays visible unless a low screen would
   leave no room for a translation.
5. **Storage Access Framework only.** The library folder is picked with
   `OPEN_DOCUMENT_TREE` and a persisted read grant; "Open with" works through `content://`
   intents. Books opened that way are not remembered as "last", because their grant usually
   ends when the sending app stops.
6. **Brightness through the window**, `WindowManager.LayoutParams.screenBrightness`: no
   `WRITE_SETTINGS` permission, the value is remembered by the app.
7. **Offline dictionary as a sorted TSV**, memory-mapped and binary-searched; see
   [dictionary.md](dictionary.md).
8. **The network in two cases only.** First, to download a dictionary the reader chooses. Russian ships with the app, and
   the list of the other dictionaries, with file names, sizes and SHA-256 sums, is part of the APK
   ([dicts.tsv](https://github.com/bsamsonov/listen-read-kit/blob/main/dicts/dicts.tsv) of the kit), so showing it needs no connection and the request is for the file
   itself, over HTTPS. A file is installed only when its sizes, sum and rows match. Second, to ask MyMemory about a word or
   a selected phrase the dictionary lacks: only the word or the phrase is sent, and the reader can turn this off in
   Settings (**Words not in the dictionary**).
9. **Day and night is one setting for the whole app.** It is chosen in one place, the settings: As the system
   (the default), Day or Night.

## Classes

| Class | Role | Android |
|---|---|---|
| `Book`, `Block`, `TocEntry`, `Position` | book model: metadata, blocks with style spans, table of contents | no |
| `Picture`, `PictureStore` | size of a png, jpeg, gif or webp from its header; pictures of the open book written to a cache folder while it is parsed | no |
| `Markup` | tolerant HTML/XML tokenizer with entity decoding | no |
| `Books`, `Fb2Book`, `EpubBook`, `TxtBook`, `HtmlBook` | format detection, ZIP and encodings, parsing; chapter heuristics for books without headings | no |
| `TocTree` | table of contents as a collapsible tree | no |
| `PageBreaker` | splits laid-out lines into pages; works on an interface of line heights | no |
| `Library` | book list of the chosen folder, search and order, metadata cache keyed by URI, size and date | no |
| `CardPlace` | on which side of the screen the word card goes and how high it is | no |
| `AnkiNames` | Anki deck, note type and tags of the app | no |
| `Pages` | `StaticLayout` per block, lazy pages forward and backward, total page count in the background | yes |
| `BookPictures`, `PictureCache` | the cache folders, removed when the book is closed; pictures decoded in the background at the size they are drawn | yes |
| `PageView` | draws the paper, the title bar, page lines, pictures and the word highlight; maps touches to words | yes |
| `ReaderActivity` | gestures, page animation, brightness, menu, card, saving the position | yes |
| `LibraryActivity`, `SettingsActivity`, `TocDialog` | library, settings (folder, font size with a sample, theme, brightness, deck), contents | yes |
| `FolderRow` | the row of the library with the name of its folder; a tap changes the folder | yes |
| `CardPanel` | the panel that holds the card of the kit and its buttons | yes |
| `CardConfig` | settings the app passes to the card of the kit | yes |
| `Translators` ([app/src-public](../app/src-public/com/bvs/readercompanion/Translators.java)) | the translation source of the card, MyMemory; an extension given by `APP_EXTENSION` can replace it ([build.sh](../app/build.sh)) | yes |

Every class marked "no" has a JVM test in [app/test](../app/test). Tests are plain
`main()` programs run by `./build.sh test`, without JUnit, so the build stays
dependency-free.

## Performance

Measured on a 2023 flagship phone: parsing a 7 MB FB2 takes about 1 s, the first page
appears 10-75 ms after parsing, and the total page count of a 5,000-page book is computed
in the background in a few seconds; until then the title bar shows `N / ...`.

## Formats not supported

MOBI and AZW3 (own compression, often DRM), PDF (no reflow, so no reliable word under the
finger), DJVU and RTF. DOCX would fit the same parser (ZIP with XML) if needed.
