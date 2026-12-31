package dev.nextboard;

import android.annotation.SuppressLint;
import android.graphics.drawable.InsetDrawable;
import android.icu.util.ULocale;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/** In the middle of Gboard's toolbar: what the sum before the cursor makes, alone and with the sum, the clip whose short word was typed, the date or time there in another language, or that the last words can be typed again in the language that is on now. A tap puts what stands there in place of what was typed. */
@SuppressLint("ViewConstructor")
final class Result extends LinearLayout {
    private final Deck deck;
    private final TextView alone, whole;
    private Sum sum;
    private Clips.Named clip;
    private Again.Offer other;
    private Moment date;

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
    boolean has() { return sum != null || clip != null || other != null || date != null; }

    /** Something was typed. */
    void typed() { look(120); }
    private void look(long wait) { removeCallbacks(look); postDelayed(look, wait); }
    private final Runnable look = this::look;
    private void look() {
        EditorInfo e = deck.ime.getCurrentInputEditorInfo();
        InputConnection to = deck.keys.app();
        if (to == null || secret(e) || deck.keys.meta() != 0 || deck.editor.names()) { show(null, null, null, null); return; }
        String now = deck.again.other();
        boolean soon = deck.again.soon(), sums = !"0".equals(Settings.read(deck.ime).get("calc"));
        String dates = Settings.read(deck.ime).get("dates");
        // the app may take its time to answer
        deck.work.execute(() -> {
            CharSequence t = to.getTextBeforeCursor(Sum.LONGEST + 1, 0);
            Sum s = sums ? Sum.of(t) : null;
            Clips.Named c = s == null ? deck.clips.named(word(t)) : null;
            Moment m = s == null && c == null ? date(t, dates) : null;
            Again.Offer o = s == null && c == null && m == null && now != null ? deck.again.offer(to, now) : null;
            post(() -> { if (to == deck.keys.app()) show(s, c, m, o); else show(null, null, null, null); if (soon && o == null) look(300); });
        });
    }
    /** [set]: "0" is off, "1" or nothing the other languages of the keyboard, else always one, see Moment. Not on the main thread. */
    private Moment date(CharSequence t, String set) {
        if ("0".equals(set) || t == null || t.chars().noneMatch(Character::isDigit)) return null; // most of what is typed
        try { return Moment.of(t, languages != null ? languages : Moment.languages(deck.ime), set == null ? null : Moment.chosen(Integer.parseInt(set)), System.currentTimeMillis()); }
        catch (RuntimeException e) { Log.e(Start.TAG, "date", e); return null; }
    }
    /** For the test, instead of those Android names. */
    static List<ULocale> languages;
    /** No text field, or a password. */
    static boolean secret(EditorInfo e) {
        int type = e == null ? 0 : e.inputType, kind = type & InputType.TYPE_MASK_CLASS, how = type & InputType.TYPE_MASK_VARIATION;
        return kind == 0 || (kind == InputType.TYPE_CLASS_TEXT ? how == InputType.TYPE_TEXT_VARIATION_PASSWORD || how == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || how == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            : kind == InputType.TYPE_CLASS_NUMBER && how == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }
    /** The one the cursor is right behind. */
    private static String word(CharSequence t) {
        if (t == null) return "";
        int from = t.length();
        while (from > 0 && !Character.isWhitespace(t.charAt(from - 1))) from--;
        return from == 0 && t.length() > Sum.LONGEST ? "" : t.subSequence(from, t.length()).toString(); // cut off
    }
    void show(Sum s, Clips.Named c, Moment m, Again.Offer o) {
        removeCallbacks(look);
        // the message may be sent, or the cursor moved in the app, and nobody tells
        if (s != null || c != null || m != null || o != null) look(700);
        boolean same = s == null ? sum == null : sum != null && s.whole.equals(sum.whole);
        same &= c == null ? clip == null : clip != null && c.id == clip.id && c.head.equals(clip.head);
        same &= o == null ? other == null : other != null && o.language.equals(other.language) && o.typed.equals(other.typed);
        same &= m == null ? date == null : date != null && m.texts.equals(date.texts);
        sum = s;
        date = m;
        clip = c;
        other = o;
        if (same) return;
        alone.setVisibility(s != null || m != null ? VISIBLE : GONE);
        whole.setVisibility(m == null || m.texts.size() > 1 ? VISIBLE : GONE);
        alone.setTextDirection(m == null ? View.TEXT_DIRECTION_LTR : View.TEXT_DIRECTION_FIRST_STRONG);
        whole.setEllipsize(c == null ? TextUtils.TruncateAt.START : TextUtils.TruncateAt.END);
        whole.setTextDirection(c == null && m == null ? View.TEXT_DIRECTION_LTR : View.TEXT_DIRECTION_FIRST_STRONG);
        if (o != null) whole.setText(o.language.isEmpty() ? Deck.say("Type it again here", "دوباره با این حروف") : Deck.say("Type it again in %s", "دوباره به %s").replace("%s", "\u2068" + o.language + "\u2069"));
        if (m != null) { alone.setText(m.texts.get(0)); alone.setContentDescription(null); whole.setText(m.texts.get(m.texts.size() - 1)); }
        if (c != null) whole.setText(c.head.replace('\n', ' '));
        if (s != null) { alone.setText(s.result); alone.setContentDescription("= " + s.result); whole.setText(s.whole); } // a 9 alone would sound like the key
        deck.invalidate(); // it finds the place
    }
    /** What is there now counts, not what was there when the result came. */
    private void write(boolean all) {
        InputConnection to = deck.keys.app();
        boolean named = clip != null;
        Again.Offer o = other;
        Moment shown = date;
        show(null, null, null, null);
        if (to == null) return;
        if (o != null) {
            // what stands there now counts here too
            deck.work.execute(() -> { Again.Offer is = deck.again.offer(to, o.language); if (is != null) post(() -> deck.again.go(to, is)); });
            return;
        }
        if (named) {
            deck.work.execute(() -> { String w = word(to.getTextBeforeCursor(Sum.LONGEST + 1, 0)); Clips.Named c = deck.clips.named(w); if (c != null) deck.clips.instead(to, c.id, w.length()); });
            return;
        }
        String dates = Settings.read(deck.ime).get("dates");
        deck.work.execute(() -> {
            CharSequence t = to.getTextBeforeCursor(Sum.LONGEST + 1, 0);
            Sum s = shown == null ? Sum.of(t) : null;
            Moment m = shown == null ? null : date(t, dates);
            if (s == null && (m == null || !m.texts.equals(shown.texts))) return;
            String text = s == null ? m.text(all) : all ? s.whole : s.result;
            post(() -> {
                if (to != deck.keys.app()) return;
                to.beginBatchEdit();
                to.finishComposingText();
                to.deleteSurroundingText(s == null ? m.length : s.length, 0);
                to.commitText(text, 1);
                to.endBatchEdit();
            });
        });
    }
}
