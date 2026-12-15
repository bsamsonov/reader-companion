# Reader Companion

An offline e-book reader for Android for people who read English books and learn
vocabulary as they go. Tap a word and a card shows its English-Russian translation;
one more tap saves it, together with the sentence from the book, to AnkiDroid.

<p>
  <img src="docs/screenshots/library.jpg" width="190" alt="Library of public-domain classics with a Continue button">
  <img src="docs/screenshots/page.jpg" width="190" alt="A page of Alice's Adventures in Wonderland on a paper background">
  <img src="docs/screenshots/word-card.jpg" width="190" alt="Translation card for the word curiosity with a To Anki button">
  <img src="docs/screenshots/contents.jpg" width="190" alt="Table of contents with page numbers">
</p>

## Features

- **Formats:** FB2, FB2.ZIP, EPUB 2 and 3, TXT (UTF-8 or Windows-1251), HTML.
- **Paged reading** in the style of Cool Reader: paper background, justified text with
  hyphenation, page turning by swipe, page numbers, light and night themes.
- **Word lookup without internet:** tap a word or select a phrase. The built-in
  dictionary (WikDict, about 96,000 headwords) is reached through a lemmatizer, so
  `flew`, `owed` or `gentlemen` find `fly`, `owe` and `gentleman`; two- and three-word
  expressions such as `gave up` are tried first.
- **AnkiDroid export:** the chosen senses, the source sentence and the book title go
  into a deck of your choice through AnkiDroid's content provider.
- **Library** of a folder picked with the system folder picker (no "all files"
  permission), "Continue" for the last book, "Open with" from file managers.
- **Table of contents** with page numbers; the reading position is kept per book and
  survives font size changes.
- **Brightness** by sliding a finger along the left edge, without system permissions.

Interface languages: English and Russian.

## Build

The project builds with plain Android SDK tools, without Gradle or the NDK.

Requirements: Linux or macOS, JDK 17+, Python 3, `curl`, Android SDK with
`platforms;android-35` and `build-tools;35.0.0` (`ANDROID_HOME`, default `~/Android/Sdk`).
The `api30` check also needs `platforms;android-30`.

```bash
tools/get_dict.sh          # download the WikDict SQLite database (about 20 MB) to dict/
cd app
./build.sh test            # unit tests (plain Java, no device)
./build.sh                 # build build/app.apk (converts the dictionary on first run)
./build.sh install         # build and install with adb
./build.sh api30           # check that the code uses only Android 11 APIs
```

`build.sh` creates a local debug signing key on first run. The app needs Android 11
(API 30) or newer. For the Anki button, install [AnkiDroid](https://github.com/ankidroid/Anki-Android)
and allow Reader Companion to access it when asked.

## How it works

- [docs/architecture.md](docs/architecture.md): book parsing, page layout, position
  in the book, gestures, the class map and the main design decisions.
- [docs/dictionary.md](docs/dictionary.md): the offline dictionary, the TSV format,
  the lemmatizer and measured coverage.

## License

Code: [MIT](LICENSE).

The dictionary is not stored in this repository. `tools/get_dict.sh` downloads
[WikDict](https://www.wikdict.com/) en-ru, built from [Wiktionary](https://www.wiktionary.org/)
via DBnary and licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).
An APK built from this repository contains the converted dictionary and its
attribution notice ([app/notices/wikdict.txt](app/notices/wikdict.txt)).

The screenshots show public-domain books from [Project Gutenberg](https://www.gutenberg.org/),
*Alice's Adventures in Wonderland* among them.
