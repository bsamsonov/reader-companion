package com.bvs.readercompanion;

import io.github.bsamsonov.listenreadkit.ui.WordCard;

/** What the word card of the kit takes from this app, in the reader and in the settings alike. */
final class CardConfig {
    static final WordCard.Config CARD = WordCard.Config.builder()
            .defaultDeck(AnkiNames.DECK)
            .modelName(AnkiNames.MODEL)
            .modelNames(AnkiNames::model)
            .tags(AnkiNames.TAGS)
            .exportName("reader_words.tsv")
            .ownExportName("reader_own_translations.tsv")
            .closeLabel(R.string.close)
            .saveIsMain(true)   // a tap beside the card, on the same word and Back close it too
            .build();

    private CardConfig() {}
}
