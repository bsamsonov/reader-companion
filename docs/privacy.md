# Privacy policy

Reader Companion is an e-book reader with a built-in English–Russian dictionary. It works offline: reading, the
built-in dictionary and saving words need no connection. The network is used to look up words the dictionary lacks,
which you can turn off, and to download dictionaries you choose.
Effective date: [date of the release].

## What the app collects

The developer receives nothing: the app has no server, no accounts, no analytics, no advertising, and no
crash reporting. A word or a phrase the dictionary lacks is sent to a translation service, as described below.

## When the app uses the internet

**Words the dictionary lacks.** When you tap a word or select a phrase that is not in the dictionary, the app
sends this word or phrase and the language of translation to [MyMemory](https://mymemory.translated.net), a service of
Translated S.r.l., Italy. It does not send the sentence around it, the title of the book or anything about you.
A single word that looks like a name is not sent; a phrase you select is sent as it is, with any names in it.
MyMemory sees your IP address and says that it keeps the texts it receives for a long time. See its
[terms and privacy statement](https://mymemory.translated.net/terms-and-conditions). This is on when you install the app;
you can turn it off in Settings, **Words not in the dictionary**.

**Dictionaries.** The app downloads a dictionary only when you choose it. The request contains
no books, words or reading data; the server (GitHub) sees your IP address, as with any download.
[GitHub's privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement)
applies to it.

With the online lookup turned off, and without downloading a dictionary, the app makes no connections.

## What stays on your device

- **Books.** You choose a books folder with the system folder picker (Storage Access
  Framework). The app reads the books in that folder locally. It does not copy or upload them.
  Books opened from another app ("Open with") are read the same way.
- **Reading data.** The reading position per book, the font size, the theme, the
  brightness value and the chosen folder are saved in the app's private storage.
- **Dictionaries.** The English–Russian dictionary is part of the app. A dictionary you download is
  kept in the app's private storage and then works offline; you can delete it on the same screen.
- **Your own translations.** A translation you type on the card is kept in the app's own folder on your
  device, and a copy named `reader_own_translations.tsv` is put in your Downloads folder.
- **Android backup.** If you have Android's system backup (Auto Backup) turned on, Android may
  save the app's settings, reading positions, saved words and your own translations to your own Google account as part of
  the device backup. That is done by the operating system, not by Reader Companion, and is
  controlled in your device's system settings.

## Actions you start

These happen only when you tap the matching button:

- **To Anki / To file.** The same button saves the word, its translation and the sentence from
  the book, first to the file `words.tsv` in the app's own folder on your device's storage, and
  then makes a copy of that file named `reader_words.tsv` in your Downloads folder. This happens
  even if the next step fails. If AnkiDroid, a separate app that you installed, is available and
  you have allowed access, the card is also added to your deck there; the app asks for
  AnkiDroid's own permission for this. What AnkiDroid does with the data is governed by its own
  policy. If AnkiDroid is not installed, the word stays only in the two files.
- **Translate word / Translate phrase / Translate sentence.** The word, the phrase or the
  sentence you looked at is passed to Google Translate: to the Google Translate app if it is
  installed, otherwise to the Google Translate website in your browser. After that, Google's
  privacy policy applies to that text. Reader Companion does not send the text itself.
- **ChatGPT.** The word or phrase and its sentence are passed, with a request to explain them, to
  the ChatGPT app if it is installed, otherwise to the ChatGPT website in your browser. After
  that, OpenAI's privacy policy applies to that text. Reader Companion does not send the text
  itself.
- **Download a dictionary.** In Settings, under the translation language. See "When the app uses
  the internet" above.
- **Links in Settings.** The privacy policy and the dictionary licence open in your browser.

## Children

The app does not knowingly collect any data, including from children.

## Changes

If this policy changes, the new version is published at this address with a new date.

## Contact

Questions and requests: open an issue at https://github.com/bsamsonov/reader-companion/issues
