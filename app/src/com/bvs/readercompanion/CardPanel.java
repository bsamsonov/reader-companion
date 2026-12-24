package com.bvs.readercompanion;

import android.content.Context;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import io.github.bsamsonov.listenreadkit.ui.WordCard;

import java.util.function.BooleanSupplier;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

/** The card and its buttons, at the top or at the bottom of the room which the bars and the keyboard leave. */
final class CardPanel extends LinearLayout {
    private final BooleanSupplier keyboard;
    private WordCard card;
    private int placed;

    CardPanel(Context context, BooleanSupplier keyboard) {
        super(context);
        this.keyboard = keyboard;
        setOrientation(VERTICAL);
    }

    void add(WordCard card, int buttonsColor) {
        this.card = card;
        card.buttons.setBackgroundColor(buttonsColor);
        card.buttons.setElevation(Ui.dp(getContext(), 12));
        int side = Ui.dp(getContext(), 12), edge = Ui.dp(getContext(), 8);
        card.buttons.setPadding(side, edge, side, edge);
        addView(card, new LayoutParams(MATCH_PARENT, 0, 1));
        addView(card.buttons, MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    }

    /** The height of the bar with the buttons of the open card, at the given width. */
    int buttonsHeight(int width) {
        card.buttons.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return card.buttons.getMeasuredHeight();
    }

    void show(CardPlace.Place place) {
        placed = place.height();
        setLayoutParams(new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, place.atTop() ? Gravity.TOP : Gravity.BOTTOM));
        setVisibility(VISIBLE);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int room = MeasureSpec.getSize(heightSpec);
        boolean up = keyboard.getAsBoolean();
        // Before the children are measured: the card does without its translate buttons when it says so.
        boolean low = card.setLowRoom(CardPlace.isLow(room, up, Ui.dp(getContext(), CardPlace.LOW_ROOM)));
        int pageRoom = Ui.dp(getContext(), CardPlace.PAGE_ROOM);
        int typing = up ? CardPlace.typing(room, buttonsHeight(MeasureSpec.getSize(widthSpec)),
                Ui.dp(getContext(), CardPlace.TYPING_ROOM), pageRoom) : 0;
        int height = CardPlace.height(CardPlace.aboveKeyboard(placed, room, up, low, typing, pageRoom), room, up, low, typing);
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }
}
