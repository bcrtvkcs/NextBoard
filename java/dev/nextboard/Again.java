package dev.nextboard;

import android.os.SystemClock;
import android.util.Log;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import java.util.ArrayList;
import java.util.List;

/** Words typed while the wrong language was on. The keys of two languages stand in other places, eleven in a row or ten, so no table of letters can tell what was meant, but the places of the touches do:
 *  after the globe key they are touched once more, and Gboard itself makes the words of them. They are kept in memory only, for the last words, and none of a password. */
final class Again {
    /** More words than that were surely meant as they are. */
    private static final int WORDS = 5, TOUCHES = 60, BASE = 40;
    /** After the last letter, and between two of them, in ms. */
    private static final long LATE = 12_000;
    private static final class Touch { final int finger; final float x, y; final long down; final boolean space; long up;
        Touch(int finger, float x, float y, long down, boolean space) { this.finger = finger; this.x = x; this.y = y; this.down = down; this.space = space; } }

    private final Deck deck;
    /** Where they were in the area of the letters, as parts of its size. */
    private final List<Touch> touches = new ArrayList<>();
    private InputConnection to;
    /** What stood before the cursor when the first one came. Null: not known yet. */
    private volatile String base;
    /** What was on the keys then. */
    private String letters;
    private long last, globe;

    Again(Deck d) { deck = d; }

    /** These touches do not begin with a word, or it is not known. Typed again it would be half of one, so nothing until the next word. */
    private boolean lost;

    void clear() { touches.clear(); to = null; base = null; lost = false; }

    /** Every touch in the keyboard's window, before Gboard has it. */
    void touched(MotionEvent e) {
        int a = e.getActionMasked(), i = e.getActionIndex();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) down(e.getPointerId(i), e.getX(i), e.getY(i), e.getEventTime());
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) up(e.getPointerId(i), e.getX(i), e.getY(i), e.getEventTime());
    }
    private void down(int finger, float x, float y, long time) {
        Rect r = area();
        if (r == null || !r.contains((int) x, (int) y)) return; // a suggestion, say
        if (on("key_pos_switch_to_next_language", x, y)) { globe = time; return; }
        if (deck.gboard.numbersOpen() || on("key_pos_ime_action", x, y) || on("key_pos_switch_to_symbol", x, y)) { clear(); return; }
        InputConnection app = deck.keys.app();
        EditorInfo f = deck.ime.getCurrentInputEditorInfo();
        if (app != to || time - last > LATE || touches.size() >= TOUCHES) clear();
        last = time;
        if (lost && on("key_pos_space", x, y)) { clear(); return; }
        if (app == null || Result.secret(f) ) return;
        if (touches.isEmpty()) {
            if ("0".equals(Settings.read(deck.ime).get("again"))) return;
            letters = deck.gboard.letters();
            if (letters == null) return;
            to = app;
            // before this finger is up again Gboard writes nothing. Read later than that it may have the first letter in it
            Touch first = new Touch(finger, (x - r.left) / r.width(), (y - r.top) / r.height(), time, on("key_pos_space", x, y));
            touches.add(first);
            deck.work.execute(() -> {
                CharSequence s = app.getTextBeforeCursor(BASE, 0);
                long read = SystemClock.uptimeMillis();
                deck.post(() -> {
                    if (touches.isEmpty() || touches.get(0) != first) return;
                    lost = s == null || first.up != 0 && first.up <= read || s.length() > 0 && Character.isLetterOrDigit(s.charAt(s.length() - 1));
                    base = lost ? null : s.toString();
                });
            });
            return;
        }
        touches.add(new Touch(finger, (x - r.left) / r.width(), (y - r.top) / r.height(), time, on("key_pos_space", x, y)));
    }
    private void up(int finger, float x, float y, long time) {
        Touch t = null;
        for (Touch o : touches) if (o.finger == finger && o.up == 0) t = o;
        Rect r = area();
        if (t == null || r == null) return;
        t.up = time;
        last = time;
        boolean moved = Math.hypot(x - r.left - t.x * r.width(), y - r.top - t.y * r.height()) > r.width() / 12f, held = time - t.down > ViewConfiguration.getLongPressTimeout();
        if (!moved && !held) return;
        // the space bar: the cursor moved, or a language is chosen. Else a letter with more on it, a word in one stroke, or much deleted
        // shortcut: words written in one stroke are not done again, keep the way of the finger when somebody asks
        if (t.space) touches.remove(t); else clear();
    }
    /** All keys. What Gboard calls so ends above the space bar. */
    private Rect area() {
        View v = deck.gboard == null ? null : deck.gboard.named("input_area"), space = v == null ? null : deck.gboard.named("key_pos_space");
        if (space == null) return null;
        Rect r = Gboard.at(v);
        r.bottom = Math.max(r.bottom, Gboard.at(space).bottom);
        return r;
    }
    private boolean on(String key, float x, float y) { View v = deck.gboard.named(key); return v != null && Gboard.at(v).contains((int) x, (int) y); }

    /** The globe key was tapped a moment ago, and Gboard needs its time for the other letters. */
    boolean soon() { return !touches.isEmpty() && SystemClock.uptimeMillis() - globe < 1500; }

    /** What could be typed once more, and in which language. */
    static final class Offer { final String typed, language; Offer(String typed, String language) { this.typed = typed; this.language = language; } }
    /** On the keys are other letters than when these touches came: the language of now, "" when Gboard does not say it. Null: they are the same, or there is nothing to type again. Main thread. */
    String other() {
        if (touches.isEmpty() || to == null || base == null || SystemClock.uptimeMillis() - last > LATE) return null;
        String now = deck.gboard.letters();
        return now == null || now.equals(letters) ? null : deck.gboard.language();
    }
    /** Null: it is not sure what these touches wrote. Not on the main thread. */
    Offer offer(InputConnection app, String is) {
        String was = base;
        if (was == null || app != to) return null;
        CharSequence s = app.getTextBeforeCursor(BASE + 200, 0);
        if (s == null) return null;
        // the end of what stood there before may have moved out of sight only when there was much
        int at = was.isEmpty() ? 0 : s.toString().lastIndexOf(was);
        if (at < 0) return null;
        String typed = s.toString().substring(at + was.length());
        if (typed.trim().isEmpty() || typed.length() > 100 || typed.indexOf('\n') >= 0 || typed.trim().split("\\s+").length > WORDS) return null;
        return new Offer(typed, is);
    }
    /** The words go, and the same places are touched once more. */
    void go(InputConnection app, Offer o) {
        if (app != to || touches.isEmpty()) return;
        List<Touch> all = new ArrayList<>(touches);
        app.beginBatchEdit();
        app.finishComposingText();
        app.deleteSurroundingText(o.typed.length(), 0);
        app.endBatchEdit();
        letters = deck.gboard.letters(); // and back again, if it was right before
        deck.postDelayed(() -> play(app, all, 0), 150); // Gboard hears of it from the app
    }
    private void play(InputConnection app, List<Touch> all, int n) {
        View keys = deck.gboard.named("keyboard_holder");
        Rect r = area();
        if (n >= all.size() || keys == null || r == null || app != deck.keys.app()) return;
        Touch t = all.get(n);
        Rect k = Gboard.at(keys);
        // the space bar is wider in some languages
        View space = t.space ? deck.gboard.named("key_pos_space") : null;
        Rect s = space == null ? null : Gboard.at(space);
        float x = ((s == null ? r.left + t.x * r.width() : s.centerX()) - k.left) / Gboard.scaleX(keys), y = ((s == null ? r.top + t.y * r.height() : s.centerY()) - k.top) / Gboard.scaleY(keys);
        long down = SystemClock.uptimeMillis();
        try {
            send(keys, down, MotionEvent.ACTION_DOWN, x, y);
            deck.postDelayed(() -> { send(keys, down, MotionEvent.ACTION_UP, x, y); last = SystemClock.uptimeMillis(); deck.postDelayed(() -> play(app, all, n + 1), 14); }, 22);
        } catch (RuntimeException e) { Log.e(Start.TAG, "again", e); }
    }
    private static void send(View to, long down, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        to.dispatchTouchEvent(e);
        e.recycle();
    }
}
