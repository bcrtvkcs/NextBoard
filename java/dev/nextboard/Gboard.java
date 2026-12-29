package dev.nextboard;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** What we know of Gboard's own window: a few names of views it keeps in every version, and its words for its buttons. */
final class Gboard {
    static final String CLIPBOARD = "Clipboard", EDIT = "Text editing", CLOSE = "Close features menu", EMOJI = "Emoji keyboard", SCAN = "Scan Text";
    private final Context app;
    private final View window;
    /** The English word of a button and the numbers Gboard's texts have that say so (shared across rotations/re-attaches within the same process). */
    private static final Map<String, Set<Integer>> WORDS = new HashMap<>();
    private static volatile boolean learnStarted;
    static {
        for (String e : new String[] { CLIPBOARD, EDIT, CLOSE, EMOJI, SCAN }) WORDS.put(e, new HashSet<>());
        for (String e : new String[] { "Scan Text with OCR", "Scan text with OCR" }) WORDS.put(e, WORDS.get(SCAN)); // its label, and what it says to a blind user
    }
    /** Cache of resolved view IDs so OnPreDrawListener never calls Resources.getIdentifier() every frame. */
    private final Map<String, Integer> idCache = new HashMap<>();

    Gboard(Context c, View window) {
        app = c;
        this.window = window;
        if (!learnStarted) {
            synchronized (WORDS) {
                if (!learnStarted) {
                    learnStarted = true;
                    new Thread(this::learn, Start.TAG).start();
                }
            }
        }
    }

    /** Its texts have no names, but the English ones are known: whatever text has one of them in English is the word in every language. */
    private void learn() {
        try {
            Configuration en = new Configuration(app.getResources().getConfiguration());
            en.setLocale(Locale.ENGLISH);
            Resources english = app.createConfigurationContext(en).getResources();
            int type = 0;
            for (int t = 1; t < 0x60 && type == 0; t++) try { if (english.getResourceTypeName(0x7f000000 | t << 16).equals("string")) type = 0x7f000000 | t << 16; } catch (Resources.NotFoundException e) { }
            if (type == 0) return;
            for (int id = type, missing = 0; missing < 2000 && id < type + 0xffff; id++) {
                CharSequence e = english.getText(id, null);
                missing = e == null ? missing + 1 : 0;
                Set<Integer> w = e == null ? null : WORDS.get(e.toString());
                if (w != null) synchronized (WORDS) { w.add(id); }
            }
        } catch (Throwable e) { Log.e(Start.TAG, "words", e); }
    }
    /** What [word] is on this button. Gboard writes them in the language of the layout and not of the phone, so the button itself has to be asked. */
    private Set<String> names(View v, String word) {
        Set<String> s = new HashSet<>(Set.of(word));
        synchronized (WORDS) { for (int id : WORDS.get(word)) s.add(v.getResources().getText(id, word).toString()); }
        return s;
    }
    boolean is(View v, String word) {
        CharSequence d = v.getContentDescription();
        return d != null && names(v, word).contains(d.toString());
    }

    View named(String id) {
        Integer cached = idCache.get(id);
        int n = cached != null ? cached : app.getResources().getIdentifier(id, "id", app.getPackageName());
        if (cached == null) idCache.put(id, n);
        if (n == 0) return null;
        View v = window.findViewById(n);
        if (v != null && v.isShown() && v.getWidth() > 0 && v.getHeight() > 0) return v;
        // In floating keyboard mode, Gboard keeps a hidden/empty docked view with the same id before the visible floating one
        return find(window, x -> x.getId() == n && x.isShown() && x.getWidth() > 0 && x.getHeight() > 0);
    }
    /** The whole keyboard with its toolbar, in the window. Null: not there now. */
    Rect place() {
        View v = named("keyboard_holder");
        return v == null || v.getWidth() == 0 || v.getHeight() == 0 ? null : at(v);
    }
    static float scaleX(View v) {
        Matrix m = new Matrix();
        v.transformMatrixToGlobal(m);
        float[] pts = { 0f, 0f, 1f, 0f };
        m.mapPoints(pts);
        float s = (float) Math.hypot(pts[2] - pts[0], pts[3] - pts[1]);
        return s > 0.05f ? s : 1f;
    }
    static float scaleY(View v) {
        Matrix m = new Matrix();
        v.transformMatrixToGlobal(m);
        float[] pts = { 0f, 0f, 0f, 1f };
        m.mapPoints(pts);
        float s = (float) Math.hypot(pts[2] - pts[0], pts[3] - pts[1]);
        return s > 0.05f ? s : 1f;
    }
    static Rect at(View v) {
        int[] p = new int[2];
        v.getLocationInWindow(p);
        Matrix m = new Matrix();
        v.transformMatrixToGlobal(m);
        RectF r = new RectF(0f, 0f, v.getWidth(), v.getHeight());
        m.mapRect(r);
        return new Rect(p[0], p[1], p[0] + Math.round(r.width()), p[1] + Math.round(r.height()));
    }

    /** The letters on the keys as one word, the same for languages that have the same ones: by this one sees that it is another layout. Android says the language later than the keys do. Null: no letters there now. */
    String letters() {
        View all = named("input_area");
        if (all == null || numbersOpen()) return null;
        StringBuilder b = new StringBuilder();
        letters(all, b);
        return b.length() < 10 ? null : b.toString().toLowerCase(Locale.ROOT);
    }
    private static void letters(View v, StringBuilder to) {
        if (v.getVisibility() != View.VISIBLE) return;
        CharSequence d = v.isClickable() ? v.getContentDescription() : null;
        if (d != null && d.length() > 0 && d.length() < 3 && Character.isLetter(d.charAt(0))) to.append(d);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) letters(((ViewGroup) v).getChildAt(i), to);
    }
    /** What stands on the space bar: the name of the language, when there are several. */
    String language() {
        View bar = named("key_pos_space"), t = bar == null ? null : find(bar, v -> v instanceof TextView);
        if (t == null) return "";
        String s = ((TextView) t).getText().toString().trim();
        return !s.isEmpty() ? s : t.getContentDescription() == null ? "" : t.getContentDescription().toString().trim();
    }

    /** The color of this key, see-through in some themes. 0: it is not there or has none. */
    int fill(String id) {
        View v = named(id);
        if (v == null) return 0;
        Bitmap one = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(one);
        c.translate(-v.getWidth() / 2, -v.getHeight() / 2);
        try { faces(v, c); } catch (RuntimeException e) { return 0; } // a picture that only the screen can draw
        return one.getPixel(0, 0);
    }
    /** Without what is written on them. The enter key has its color in a view of its own. */
    private static void faces(View v, Canvas c) {
        if (v.getBackground() != null) {
            v.getBackground().setBounds(0, 0, v.getWidth(), v.getHeight()); // as it does itself before it draws
            v.getBackground().draw(c);
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View in = ((ViewGroup) v).getChildAt(i);
            if (in.getVisibility() != View.VISIBLE) continue;
            c.save();
            c.translate(in.getLeft(), in.getTop());
            faces(in, c);
            c.restore();
        }
    }

    /** Its own clipboard. */
    boolean clipboardOpen() { return named("key_pos_clipboard_back_to_prime") != null; }
    void leaveClipboard() { View v = named("key_pos_clipboard_back_to_prime"); if (v != null) tap(v); }
    private View menu() { return named("key_pos_header_access_points_menu"); }
    boolean menuOpen() { View m = menu(); return m != null && is(m, CLOSE); }
    /** Its emoji page, or the search there, which has letters again. */
    boolean emojiOpen() {
        if (named("key_pos_back_to_prime") != null && !numbersOpen()) return true;
        for (String id : new String[] { "expandable_header_selected_category_container", "keyboard_expression_header_container", "key_pos_search_header_cancel" })
            if (named(id) != null) return true;
        return false;
    }
    /** Its numbers and signs, ?123: they have the ABC key of the emoji page too. */
    boolean numbersOpen() { return named("key_pos_back_to_prime") != null && named("key_pos_space") != null; }
    /** The emoji button in its menu. [refused]: the one that is off for this field, after its name come a comma and why. */
    View emojiTile(boolean refused) {
        View all = menuOpen() ? named("keyboard_holder") : null;
        return all == null ? null : find(all, v -> {
            CharSequence d = v.getContentDescription();
            if (d == null || !refused) return d != null && v.isClickable() && is(v, EMOJI);
            for (String w : names(v, EMOJI)) if (d.toString().startsWith(w + ",")) return true;
            return false;
        });
    }
    /** Make it look like the others: a tap on it works, by us. */
    static void light(View v) {
        if (!v.isEnabled()) v.setEnabled(true);
        if (v.getAlpha() < 1) v.setAlpha(1);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) light(((ViewGroup) v).getChildAt(i));
    }
    /** What is free in the lowest row of its menu, beside the dots: across from its pencil, with the same margin. Null: no menu, or one that looks different. */
    Rect menuFoot() {
        View all = menuOpen() ? named("keyboard_holder") : null, row = all == null ? null : find(all, v -> child(v, "PageIndicatorView") != null);
        if (row == null || ((ViewGroup) row).getChildCount() != 2) return null;
        View dots = child(row, "PageIndicatorView"), pencil = ((ViewGroup) row).getChildAt(1 - ((ViewGroup) row).indexOfChild(dots));
        if (!pencil.isShown() || pencil.getWidth() == 0) return null;
        Rect r = at(row), p = at(pencil);
        int half = dots.isShown() ? Math.round(dots.getWidth() * scaleX(dots)) / 2 : 0;
        return p.centerX() > r.centerX() ? new Rect(r.left + r.right - p.right, p.top, r.centerX() - half, p.bottom) : new Rect(r.centerX() + half, p.top, r.right - (p.left - r.left), p.bottom);
    }
    private static View child(View v, String kind) {
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (((ViewGroup) v).getChildAt(i).getClass().getSimpleName().equals(kind)) return ((ViewGroup) v).getChildAt(i);
        return null;
    }
    /** The tabs below its emoji: emoji, GIFs, stickers, emoticons. Among its numbers: what the space bar is in. */
    View emojiTabs() {
        View abc = named("key_pos_back_to_prime");
        if (abc == null) return null;
        for (ViewParent p = abc.getParent(); p instanceof ViewGroup; p = p.getParent()) {
            ViewGroup g = (ViewGroup) p;
            if (g.getChildCount() < 3) continue;
            View wide = null;
            for (int i = 0; i < g.getChildCount(); i++) if (wide == null || g.getChildAt(i).getWidth() > wide.getWidth()) wide = g.getChildAt(i);
            return wide instanceof ViewGroup && wide.getHeight() < abc.getHeight() * 2 ? wide : null;
        }
        return null;
    }
    static View after(View v) { ViewGroup p = (ViewGroup) v.getParent(); return p.getChildAt(p.indexOfChild(v) + 1); }
    /** False: they are there already. */
    boolean tapLetters() { View v = named("key_pos_back_to_prime"); if (v != null) tap(v); return v != null; }

    /** The part of the toolbar between the menu button and the microphone: buttons, or while typing suggestions. */
    LinearLayout strip() {
        View m = menu();
        if (m == null || !(m.getParent() instanceof ViewGroup)) return null;
        ViewGroup p = (ViewGroup) m.getParent();
        for (int i = 0; i < p.getChildCount(); i++) if (p.getChildAt(i) instanceof LinearLayout && p.getChildAt(i).isShown()) return (LinearLayout) p.getChildAt(i);
        return null;
    }
    boolean suggests() { return named("softkey_holder_fixed_candidates") != null; }
    /** Which of these buttons the user has in its bar. Null: suggestions stand there now, or nothing. */
    Set<String> inBar(Set<String> buttons) {
        View strip = strip();
        if (strip == null || suggests()) return null;
        Set<String> has = new HashSet<>();
        for (String b : buttons) if (find(strip, v -> v.isClickable() && is(v, b)) != null) has.add(b);
        return has;
    }
    static View find(View v, Predicate<View> what) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (what.test(v)) return v;
        if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) {
            View f = find(((ViewGroup) v).getChildAt(i), what);
            if (f != null) return f;
        }
        return null;
    }
    /** Is Gboard's button [word] at this place of the window? */
    boolean hit(String word, int x, int y) {
        View all = named("keyboard_holder");
        Rect r = new Rect();
        return all != null && find(all, v -> v.isClickable() && is(v, word) && v.getGlobalVisibleRect(r) && at(v).contains(x, y)) != null;
    }

    void tapMenu() { View m = menu(); if (m != null) tap(m); }
    /** Tap one of Gboard's buttons for the user; what lies over the keyboard does not matter. */
    void tap(View m) {
        View all = named("keyboard_holder");
        if (all == null) return;
        Rect a = at(all), b = at(m);
        float x = (b.centerX() - a.left) / scaleX(all), y = (b.centerY() - a.top) / scaleY(all);
        long t = SystemClock.uptimeMillis();
        for (int action : new int[] { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP }) {
            MotionEvent e = MotionEvent.obtain(t, t + 20 * action, action, x, y, 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            all.dispatchTouchEvent(e);
            e.recycle();
        }
    }
}
