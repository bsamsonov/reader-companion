package com.bvs.readercompanion;

import static com.bvs.readercompanion.BooksTest.eq;

final class CardPlaceTest {
    public static void main(String[] args) {
        placedAsBefore();
        keyboard();
        pageAboveKeyboard();
        placedAboveKeyboard();
        eq(126, CardPlace.pageBottom(900, 126));   // Android 10: the keyboard is not a part of the page inset
        eq(126, CardPlace.pageBottom(126, 126));
        eq(0, CardPlace.pageBottom(0, 126));
        System.out.println("CardPlaceTest: OK");
    }

    /** The numbers of the formula with a bar of 104 + 16 dp, at density 3: page of 2000 px below a header at 100 px. */
    private static void placedAsBefore() {
        int bar = 360, gap = 24;
        // A word low on the page: the card at the top, half of the page.
        eq(new CardPlace.Place(1000, true), CardPlace.of(100, 2000, 1700, 1760, gap, bar, 264));
        // A word high on the page: at the bottom.
        eq(new CardPlace.Place(1000, false), CardPlace.of(100, 2000, 300, 360, gap, bar, 264));
        // Less room than half the page: up to the word, without the gap.
        eq(new CardPlace.Place(976, false), CardPlace.of(100, 2000, 1040, 1100, gap, bar, 264));
        // A phrase over most of the page: the buttons and 120 dp for the card, over the words.
        eq(new CardPlace.Place(720, false), CardPlace.of(100, 2000, 200, 2000, gap, bar, 360));
        // A low split screen: no more than the page.
        eq(new CardPlace.Place(500, false), CardPlace.of(0, 500, 200, 260, gap, bar, 264));
    }

    private static void keyboard() {
        eq(true, CardPlace.isLow(1000, true, 1440));
        eq(false, CardPlace.isLow(1600, true, 1440));
        eq(false, CardPlace.isLow(1000, false, 1440));   // without the keyboard the place stays as it was
        eq(700, CardPlace.height(700, 2000, false, false, 0));
        eq(700, CardPlace.height(300, 700, true, true, 0));   // little room: all of it
        eq(1100, CardPlace.height(700, 1100, true, true, 0));
        eq(700, CardPlace.height(900, 700, false, false, 0));   // never more than the room
        eq(1500, CardPlace.height(1500, 1600, true, false, 1000));
        eq(1000, CardPlace.height(600, 1600, true, false, 1000));   // a short card grows for the field
        eq(900, CardPlace.height(600, 900, true, false, 1000));
        eq(600, CardPlace.height(600, 1600, false, false, 0));   // the keyboard is gone: the height of before
    }

    /** A card placed tall must not cover the page once the keyboard is up. */
    private static void placedAboveKeyboard() {
        eq(1140, measured(1500, 1428, true, false, 864));   // 96 dp of the page stay in sight
        eq(1140, measured(1140, 1428, true, false, 864));
        eq(1000, measured(1000, 1428, true, false, 864));   // enough of the page already
        eq(1250, measured(1500, 1428, true, false, 1250));   // what typing needs comes first
        eq(1151, measured(1500, 1151, true, false, CardPlace.typing(1151, 264, 600, 288)));
        eq(700, measured(1500, 900, true, true, 700));   // little room: as height() decides
        eq(1428, measured(1500, 1428, false, false, 0));   // no keyboard: not limited
        eq(1500, measured(1500, 2000, false, false, 0));   // the keyboard is gone: the height of before
    }

    private static int measured(int placed, int room, boolean keyboard, boolean low, int typing) {
        int limited = CardPlace.aboveKeyboard(placed, room, keyboard, low, typing, 288);
        return CardPlace.height(limited, room, keyboard, low, typing);
    }

    /** At density 3: a bar with one row of buttons, 88 dp, the word with its field, 200 dp, and at least 96 dp of the page. */
    private static void pageAboveKeyboard() {
        int typing = CardPlace.typing(1428, 264, 600, 288);   // 476 dp above the keyboard, a usual phone
        eq(864, typing);
        eq(864, CardPlace.height(1000, 1428, true, true, typing));   // the sentence stays in sight
        eq(864, CardPlace.height(1000, 1152, true, true, CardPlace.typing(1152, 264, 600, 288)));
        // A line or two of the page would be of no use: all of the room is for the card.
        eq(1151, CardPlace.height(1000, 1151, true, true, CardPlace.typing(1151, 264, 600, 288)));
        eq(700, CardPlace.height(1000, 700, true, true, CardPlace.typing(700, 264, 600, 288)));
    }
}
