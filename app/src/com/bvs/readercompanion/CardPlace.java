package com.bvs.readercompanion;

/** Where the panel with the word card goes and how high it is. Lengths are in pixels unless said otherwise. */
final class CardPlace {
    /** Height in dp kept above the buttons for the card of a word and of a phrase. */
    static final int WORD_ROOM = 88, PHRASE_ROOM = 120;
    /** Height in dp above the keyboard below which the card does without its translate buttons. */
    static final int LOW_ROOM = 480;
    /** Height in dp kept above the buttons while a translation is typed: the word and a field of three lines. */
    static final int TYPING_ROOM = 200;
    /** Height in dp of the page worth keeping in sight above the keyboard, about three lines. */
    static final int PAGE_ROOM = 96;

    record Place(int height, boolean atTop) {}

    private CardPlace() {}

    /**
     * On the side of the screen with more room, no taller than half of it and not over the word while a translation fits.
     * A phrase over most of the page, or a word in the middle of a low screen or a split one: the card covers a part of
     * it, or there would be no room for a translation.
     *
     * @param spanTop    top of the marked words
     * @param buttons    measured height of the bar with the buttons
     * @param cardRoom   what the card itself needs above that bar
     */
    static Place of(int safeTop, int safeHeight, float spanTop, float spanBottom, int gap, int buttons, int cardRoom) {
        float above = spanTop - safeTop;
        float below = safeTop + safeHeight - spanBottom;
        boolean atTop = above > below;
        int height = Math.min(safeHeight / 2, (int) (atTop ? above : below) - gap);
        return new Place(Math.max(height, Math.min(safeHeight, buttons + cardRoom)), atTop);
    }

    static boolean isLow(int room, boolean keyboard, int lowRoom) { return keyboard && room < lowRoom; }

    /** What the card needs while a translation is typed; all of the room if hardly a line of the page would be left. */
    static int typing(int room, int buttons, int cardRoom, int pageRoom) {
        int height = buttons + cardRoom;
        return room - height < pageRoom ? room : height;
    }

    /**
     * The height of the panel as it is measured: never more than {@code room}, and never less than {@code typing} while there
     * is that much. With little room left by the keyboard no more than {@code typing} either, for the page to stay in sight.
     */
    static int height(int placed, int room, boolean keyboard, boolean low, int typing) {
        if (low) return typing > 0 ? Math.min(room, typing) : room;
        return Math.min(room, keyboard ? Math.max(placed, typing) : placed);
    }

    /**
     * The height the card was placed with, cut down while the keyboard is up so that {@code pageRoom} of the page stays in
     * sight, but not below {@code typing}. With little room {@link #height} limits the card by itself.
     */
    static int aboveKeyboard(int placed, int room, boolean keyboard, boolean low, int typing, int pageRoom) {
        if (!keyboard || low || room - placed >= pageRoom) return placed;
        return Math.min(placed, Math.max(typing, room - pageRoom));
    }

    /**
     * The bottom inset of the page, which the keyboard must not move. Android 10 counts the keyboard among the system
     * window insets and not among the stable ones.
     */
    static int pageBottom(int system, int stable) { return Math.min(system, stable); }
}
