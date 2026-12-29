package dev.nextboard;

import android.annotation.SuppressLint;
import android.graphics.drawable.InsetDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.LinearLayout;
import android.widget.TextView;

/** What the sum before the cursor makes, in the middle of Gboard's toolbar: the result alone, and the sum with it. A tap puts what stands there in place of the sum. */
@SuppressLint("ViewConstructor")
final class Result extends LinearLayout {
    private final Deck deck;
    private final TextView alone, whole;
    private Sum sum;

    Result(Deck d) {
        super(d.getContext());
        deck = d;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setGravity(Gravity.CENTER);
        setClickable(true); // Gboard's buttons below get no touch between the two
        alone = part(d.accent, d.onAccent, false);
        whole = part(d.special, d.text, true);
    }
    private TextView part(int fill, int color, boolean all) {
        TextView t = deck.label("", 15, color);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setEllipsize(TextUtils.TruncateAt.START); // its end is what counts
        t.setBackground(new InsetDrawable(deck.face(fill, 16), deck.dp(3), deck.dp(6), deck.dp(3), deck.dp(6)));
        t.setPadding(deck.dp(15), 0, deck.dp(15), 0);
        t.setOnClickListener(v -> { Deck.tick(v); write(all); });
        addView(t, new LayoutParams(-2, -1));
        return t;
    }
    boolean has() { return sum != null; }

    /** Something was typed. */
    void typed() { look(120); }
    private void look(long wait) { removeCallbacks(look); postDelayed(look, wait); }
    private final Runnable look = this::look;
    private void look() {
        EditorInfo e = deck.ime.getCurrentInputEditorInfo();
        InputConnection to = deck.keys.app();
        // no text field, or a password
        int type = e == null ? 0 : e.inputType, kind = type & InputType.TYPE_MASK_CLASS, how = type & InputType.TYPE_MASK_VARIATION;
        boolean secret = kind == InputType.TYPE_CLASS_TEXT ? how == InputType.TYPE_TEXT_VARIATION_PASSWORD || how == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || how == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            : kind == InputType.TYPE_CLASS_NUMBER && how == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        if (to == null || kind == 0 || secret || deck.keys.meta() != 0 || "0".equals(Settings.read(deck.ime).get("calc"))) { show(null); return; }
        // the app may take its time to answer
        deck.work.execute(() -> { Sum s = Sum.of(to.getTextBeforeCursor(Sum.LONGEST + 1, 0)); post(() -> show(to == deck.keys.app() ? s : null)); });
    }
    void show(Sum s) {
        removeCallbacks(look);
        // the message may be sent, or the cursor moved in the app, and nobody tells
        if (s != null) look(700);
        if (s == sum || s != null && sum != null && s.whole.equals(sum.whole)) { sum = s; return; }
        sum = s;
        if (s != null) { alone.setText(s.result); alone.setContentDescription("= " + s.result); whole.setText(s.whole); } // a 9 alone would sound like the key
        deck.invalidate(); // it finds the place
    }
    /** What is there now counts, not what was there when the result came. */
    private void write(boolean all) {
        InputConnection to = deck.keys.app();
        show(null);
        if (to == null) return;
        deck.work.execute(() -> {
            Sum s = Sum.of(to.getTextBeforeCursor(Sum.LONGEST + 1, 0));
            post(() -> {
                if (s == null || to != deck.keys.app()) return;
                to.beginBatchEdit();
                to.finishComposingText();
                to.deleteSurroundingText(s.length, 0);
                to.commitText(all ? s.whole : s.result, 1);
                to.endBatchEdit();
            });
        });
    }
}
