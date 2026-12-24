# Reader Companion

An e-book reader for Android for people who read English books and learn
vocabulary as they go. Tap a word and a card shows its translation (Russian, or one of
five other languages); one more tap saves it, together with the sentence from the book,
to AnkiDroid.

Works offline: reading, the built-in dictionary and saving words need no connection.
The network is used to look up words the dictionary lacks, which you can turn off, and to
download dictionaries you choose.

<p>
  <img src="docs/screenshots/library.jpg" width="160" alt="Library of public-domain classics with the current book first">
  <img src="docs/screenshots/page.jpg" width="160" alt="A page of Alice's Adventures in Wonderland on a paper background">
  <img src="docs/screenshots/word-card.jpg" width="160" alt="Translation card for the word curiosity with buttons to translate, ask ChatGPT and save the word">
  <img src="docs/screenshots/picture.jpg" width="160" alt="A colour plate by Arthur Rackham between paragraphs of Alice's Adventures in Wonderland">
  <img src="docs/screenshots/contents.jpg" width="160" alt="Table of contents with page numbers">
</p>

## Features

- **Formats:** FB2, FB2.ZIP, EPUB 2 and 3, TXT (UTF-8 or Windows-1251), HTML. Pictures of FB2 and EPUB books are shown, dimmed at night.
- **Paged reading** in the style of Cool Reader: paper background, justified text with
  hyphenation, page turning by swipe, page numbers, light and night themes.
- **Word lookup without internet:** tap a word or select a phrase. The built-in
  dictionary (WikDict, about 96,000 headwords) is reached through a lemmatizer, so
  `flew`, `owed` or `gentlemen` find `fly`, `owe` and `gentleman`; two- and three-word
  expressions such as `gave up` are tried first.
- **Words the dictionary lacks:** the card asks the free service
  [MyMemory](https://mymemory.translated.net) and labels its answers, which may be wrong, or shows the
  parts of the word (`shirtless` = `shirt` + `-less`). You can also type a translation of your
  own; the app remembers it.
- **Other translation languages:** Ukrainian, German, French, Spanish and Polish
  dictionaries can be downloaded in Settings (2-4 MB each) and then work offline too.
  Each language has its own Anki deck.
- **AnkiDroid export:** the chosen senses, the source sentence and the book title go
  into a deck of your choice through AnkiDroid's content provider.
- **Library** of a folder picked with the system folder picker (no "all files"
  permission) and changed right above the list, with a search and the current book first;
  "Open with" from file managers.
- **Table of contents** with page numbers; the reading position is kept per book and
  survives font size changes.
- **Brightness** by sliding a finger along the left edge, without system permissions.

Interface languages: English and Russian.

## Will it run on my phone?

- **Android 10 (API 29) or newer.** The APK will not install on Android 9 and older.
  Target SDK is 36 (Android 16), and the app is drawn edge to edge as Android 15+ requires.
- **Tested on real phones:** Samsung Galaxy S23 with Android 16 and Samsung Galaxy S10+
  with Android 12, both 1080 px wide; Android 10 on the emulator. A build check
  (`./build.sh api29`, run in CI) keeps the code within Android 10 APIs. Phones that
  stopped at Android 10, such as the Galaxy S9 and S9+, are covered.
- **Any CPU:** the app is pure Java with no native libraries, so arm64, armv7 and x86
  devices are all fine.
- **Phones first:** the layout is tuned for phone screens in portrait. Tablets and
  foldables should work but have not been tried.
- **No "all files" access; little use of the internet.** The app itself connects to the
  network in two cases: to download a dictionary you choose, and to ask MyMemory about a word or a
  selected phrase the dictionary lacks. Only the word or the phrase is sent, not its sentence or the
  book; MyMemory keeps the texts it gets. You can turn this off in Settings, **Words not in the
  dictionary**. Optional buttons hand the word, a selected phrase or the sentence to Google Translate,
  or ask ChatGPT about it, in their apps or on their websites. The Anki button needs
  [AnkiDroid](https://github.com/ankidroid/Anki-Android).
- **Installing an APK by hand:** Android asks to allow installs from the app that
  opens the file, and Play Protect may warn about an unknown developer. On recent
  Samsung phones (One UI 6.1.1 and newer) Auto Blocker is on by default and blocks
  such installs until it is turned off in Settings → Security and privacy.

**Download:** the APK of each version is on the
[Releases](https://github.com/bsamsonov/reader-companion/releases) page. Releases
are signed with a debug key, and an APK you build yourself gets your own key: one
cannot update the other in place. Uninstall first, which also clears the app's
settings and reading positions.

## Build

The project builds with plain Android SDK tools, without Gradle or the NDK.

Requirements: Linux or macOS, JDK 17+, Python 3, `curl`, Android SDK with
`platforms;android-36` and `build-tools;36.0.0` (`ANDROID_HOME`, default `~/Android/Sdk`).
The `api29` check also needs `platforms;android-29` and `platforms;android-30`.

The word card, dictionaries and AnkiDroid export come from [listen-read-kit](https://github.com/bsamsonov/listen-read-kit), a git submodule in `kit/`.
Clone the repository with `git clone --recurse-submodules`; in an existing clone the first command below fetches the kit.

```bash
git submodule update --init
tools/get_dict.sh          # download the WikDict SQLite database (about 20 MB) to dict/
cd app
./build.sh test            # unit tests (plain Java, no device)
./build.sh                 # build build/app.apk, package com.bvs.readercompanion.dev (converts the dictionary on first run)
./build.sh install         # build and install it with adb
./build.sh api29           # check that the code uses only Android 10 APIs
./build.sh release         # non-debuggable APK of the Play package com.bvs.readercompanion (build/app-release.apk)
./build.sh aab             # Play bundle (build/app.aab), signed with the upload key
```

`build.sh` creates a local debug signing key on first run. Development and GitHub builds
are debuggable (`adb shell run-as` works), have the package `com.bvs.readercompanion.dev` and the label
"Reader Companion dev", so they stand next to the app from Google Play (`com.bvs.readercompanion`, built by
`release` and `aab`, not debuggable). The two apps have separate data; the Java package is the same.

**Play bundle.** `./build.sh aab` also needs [bundletool](https://github.com/google/bundletool/releases)
(`BUNDLETOOL=/path/to/bundletool-all-X.jar`, default `~/tools/bundletool/bundletool-all-*.jar`) and an upload key:
`keytool -genkeypair -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000`
(run in `app/`), plus `app/upload.properties` with `keystore=upload.jks`, `alias=upload` and `storePassword=...`
(or the `UPLOAD_STORE_PASS` variable). Both files are git-ignored. The privacy policy is in
[docs/privacy.md](docs/privacy.md). The app needs Android 10
(API 29) or newer. For the Anki button, install [AnkiDroid](https://github.com/ankidroid/Anki-Android)
and allow Reader Companion to access it when asked.

## How it works

- [docs/architecture.md](docs/architecture.md): book parsing, page layout, position
  in the book, gestures, the class map and the main design decisions.
- [docs/dictionary.md](docs/dictionary.md): the offline dictionaries, the TSV format,
  how they are built and downloaded, the lemmatizer and measured coverage.

## License

Code: [MIT](LICENSE).

[listen-read-kit](https://github.com/bsamsonov/listen-read-kit) (`kit/`, compiled into the app) is also under the MIT License
([LICENSE](https://github.com/bsamsonov/listen-read-kit/blob/main/LICENSE)); its notice is packaged into the APK. No third-party libraries are used.

The dictionary is not stored in this repository. `tools/get_dict.sh` downloads
[WikDict](https://www.wikdict.com/) en-ru, built from [Wiktionary](https://www.wiktionary.org/)
via DBnary and licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).
An APK built from this repository contains the converted dictionary and its
attribution notice ([app/notices/wikdict.txt](app/notices/wikdict.txt)).

The downloadable dictionaries are files of the
[`dicts` release](https://github.com/bsamsonov/listen-read-kit/releases/tag/dicts) of listen-read-kit, under the same
licence: German, French, Spanish and Polish from WikDict, Ukrainian from Wiktionary through
[Kaikki](https://kaikki.org/)
([app/notices/dictionaries.txt](app/notices/dictionaries.txt)).

The screenshots show public-domain books from [Project Gutenberg](https://www.gutenberg.org/),
*Alice's Adventures in Wonderland* among them, also in the edition with Arthur Rackham's
illustrations ([eBook 28885](https://www.gutenberg.org/ebooks/28885)).
