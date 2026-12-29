package dev.nextboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.TextAttribute;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.concurrent.atomic.AtomicInteger;

/** Computer keys, the edit page, and Ctrl, Alt, Shift and Win that also count for the keyboard's own letters. */
final class Keys {
    static final int CTRL = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON, ALT = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON,
        SHIFT = KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON, WIN = KeyEvent.META_META_ON | KeyEvent.META_META_LEFT_ON;
    static final int[] MODIFIERS = { CTRL, ALT, SHIFT, WIN };
    /** Of what is copied from a terminal. The test has one that the real keyboard keeps no clip of. */
    static String label = "";
    static String name(int m) { return m == CTRL ? "Ctrl" : m == ALT ? "Alt" : m == SHIFT ? "Shift" : "Win"; }

    private final Deck deck;
    private final InputMethodService ime;
    /** Good for one key, and those that stay until they are tapped again. */
    private int once, stay;
    /** The edit page: moving selects. */
    private boolean selecting;
    /** A terminal knows no selection, so we act it out: the one whose line is selected. What is written next empties the line first. Never together with Ctrl and the like. */
    private volatile InputConnection all;
    /** What stands in it, null when we can not know. */
    private String line;
    /** The keyboard may send the text of a key twice; until then what it says about the last one is dropped. */
    private long quiet;
    private Between activeBetween;

    Keys(Deck d) { deck = d; ime = d.ime; }

    int meta() { return once | stay; }

    // ---- Ctrl and the like

    private void press(int m) {
        all = null;
        if ((stay & m) != 0) stay &= ~m;
        else if ((once & m) != 0) { once &= ~m; stay |= m; }
        else once |= m;
        changed();
    }
    void drop(int m) { once &= ~m; stay &= ~m; changed(); }
    void release() {
        Between b = activeBetween;
        if (b != null) { activeBetween = null; b.releaseHeld(); }
        if (meta() != 0 || all != null) { once = stay = 0; all = null; changed(); }
    }
    private void used() { if (once != 0) { once = 0; changed(); } }

    private void changed() {
        deck.refreshBar();
        for (TextView t : lit) if (t != null) light(t);
        deck.removeCallbacks(watch);
        catchLetters();
    }
    // shortcut: looks every 300 ms while a modifier or Select all is on; ask the keyboard's own onStartInput when that is not enough
    private final Runnable watch = this::catchLetters;

    /** Put ourselves between the keyboard and the app while a modifier is on, and step out after it. */
    private void catchLetters() {
        try {
            InputConnection now = started(ime);
            if (all != null && all != unwrap(now)) { all = null; changed(); return; } // another field
            if (meta() != 0 || all != null) {
                if (now != null && !(now instanceof Between)) {
                    now.finishComposingText();
                    activeBetween = new Between(now);
                    to(ime, activeBetween);
                    anew();
                }
                deck.postDelayed(watch, 300);
            } else if (now instanceof Between) {
                ((Between) now).releaseHeld();
                if (activeBetween == now) activeBetween = null;
                to(ime, ((Between) now).real);
                deck.postDelayed(this::anew, 60);
            } else if (activeBetween != null) {
                activeBetween.releaseHeld();
                activeBetween = null;
            }
        } catch (Throwable e) { Log.e(Start.TAG, "letters", e); }
    }
    /** The keyboard forgets the word it was in the middle of: the app never got the letters we took. */
    private void anew() {
        EditorInfo e = ime.getCurrentInputEditorInfo();
        if (e == null || !ime.isInputViewShown()) return;
        ime.onStartInput(e, true);
        ime.onStartInputView(e, true);
    }

    // ---- Select all in a terminal

    boolean all() { return all != null; }
    private boolean terminal(InputConnection c) { return c instanceof Terminal.Line || Terminal.is(ime, ime.getCurrentInputEditorInfo()); }
    private boolean moonlight(InputConnection c) { return Terminal.moonlight(ime, c, ime.getCurrentInputEditorInfo()); }
    private void selectAll(InputConnection c) {
        once = stay = 0;
        line = c instanceof Terminal.Line ? ((Terminal.Line) c).take() : null;
        all = c;
        // by Ctrl and A of the layout: we are in between already, and the keyboard still thinks that it wrote an "a"
        try { if (started(ime) instanceof Between) deck.postDelayed(this::anew, 60); } catch (Throwable ignored) { }
        // Gboard can send its keys from a thread of its own, and only the main one may touch the window
        deck.post(() -> {
            changed();
            // a tap in the terminal ends it
            ime.getWindow().getWindow().addFlags(WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        });
    }
    void nothing() { if (all != null) { all = null; deck.post(this::changed); } }
    /** Before anything is written: what is selected goes. False: nothing was. */
    boolean over() {
        InputConnection c = all;
        if (c == null) return false;
        all = null;
        deck.post(this::changed);
        if (c != app()) return false;
        if (c instanceof Terminal.Line) ((Terminal.Line) c).wipe(); else c.commitText(Terminal.WIPE, 1);
        return true;
    }
    private void copy(boolean cut) {
        if (all == null || line == null || line.isEmpty()) {
            Toast.makeText(ime, Deck.say("Select all first. Only what you typed since the last Enter can be copied, with suggestions in Termux turned on",
                "اول «انتخاب همه» را بزنید. فقط چیزی کپی می‌شود که بعد از آخرین اینتر تایپ کرده‌اید، و پیشنهاد کلمه در ترموکس باید روشن باشد"), Toast.LENGTH_LONG).show();
            return;
        }
        ime.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(label, line));
        if (cut) over(); else nothing();
    }

    /** Letters and the key in their place on a computer, from Android's own layouts for those: Persian, what Arabic adds, Russian with Ukrainian and Belarusian, Hebrew, Greek, Georgian, Thai, Korean.
     *  shortcut: one key for each letter, so Bulgarian and Serbian, which have the Russian ones in other places, get the Russian places; look at the layout's language when somebody asks. */
    private static final String OTHER = "ضصثقفغعهخحجچشسیبلاتنمکگظطزرذدپو" +
        "يكئءؤىة" +
        "ёйцукенгшщзхъфывапролджэячсмитьбюїієў" +
        "קראטוןםפשדגכעיחלךףזסבהנמצתץ" +
        "ςερτυθιοπασδφγηξκλζχψωβνμ" +
        "ქწერტყუიოპასდფგჰჯკლზხცვბნმ" +
        "ๆไำพะรนยบลฟหกดเาสวงฃผปแอทมใฝ" +
        "ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔㅁㄴㅇㄹㅎㅗㅓㅏㅣㅋㅌㅊㅍㅠㅜㅡ" +
        "ığüşöç",
        LATIN = "qwertyuiop[]asdfghjkl;'zxcvbnm," +
        "d;zxcnm" +
        "`qwertyuiop[]asdfghjkl;'zxcvbnm,.]s'o" +
        "ertyuiopasdfghjkl;zxcvbnm,." +
        "wertyuiopasdfghjklzxcvbnm" +
        "qwertyuiopasdfghjklzxcvbnm" +
        "qwertiop[]asdfgkl;'\\zxcvm,./" +
        "qwertyuiopasdfghjklzxcvbnm" +
        "i[];,.";
    static char onComputer(char c) {
        if (c == 'İ') return 'I';
        int n = OTHER.indexOf(Character.toLowerCase(c));
        if (n < 0) return c;
        return Character.isUpperCase(c) ? Character.toUpperCase(LATIN.charAt(n)) : LATIN.charAt(n);
    }

    private final class Between extends InputConnectionWrapper {
        final InputConnection real;
        private final AtomicInteger heldMeta = new AtomicInteger(0);
        Between(InputConnection real) { super(real, true); this.real = real; }

        void releaseHeld() {
            int drop = heldMeta.getAndSet(0);
            if (drop != 0) hold(real, KeyEvent.ACTION_UP, drop);
        }

        /** The first letter after Select all. The keyboard builds a word on it, so we step out without the new start that would end that word. */
        private boolean first() {
            if (!over()) return false;
            try { to(ime, real); } catch (ReflectiveOperationException e) { Log.e(Start.TAG, "first", e); }
            return true;
        }
        private boolean takes(CharSequence t) {
            if (SystemClock.uptimeMillis() < quiet) return true;
            if (t != null && t.length() > 0) { if ("\n".contentEquals(t)) nothing(); else first(); }
            String raw = t == null ? "" : t.toString();
            String s = " ".equals(raw) ? raw : raw.trim();
            if (meta() == 0 || s.length() != 1) return false;
            // on a layout with other letters the key in the same place counts, as on a computer
            KeyEvent[] keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(new char[] { onComputer(s.charAt(0)) });
            if (keys == null) return false;
            chord(real, keys);
            quiet = SystemClock.uptimeMillis() + 100;
            deck.post(Keys.this::used);
            return true;
        }
        @Override public boolean commitText(CharSequence t, int at) { return takes(t) || real.commitText(t, at); }
        @Override public boolean commitText(CharSequence t, int at, TextAttribute a) { return takes(t) || real.commitText(t, at, a); }
        @Override public boolean setComposingText(CharSequence t, int at) { return takes(t) || real.setComposingText(t, at); }
        @Override public boolean setComposingText(CharSequence t, int at, TextAttribute a) { return takes(t) || real.setComposingText(t, at, a); }
        @Override public boolean deleteSurroundingText(int before, int after) { return first() || real.deleteSurroundingText(before, after); }
        @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) { return first() || real.deleteSurroundingTextInCodePoints(before, after); }
        @Override public boolean performEditorAction(int id) { nothing(); return real.performEditorAction(id); }
        @Override public boolean performContextMenuAction(int id) {
            if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) first();
            return real.performContextMenuAction(id);
        }
        @Override public boolean sendKeyEvent(KeyEvent e) {
            if (all != null && e.getAction() == KeyEvent.ACTION_DOWN && !KeyEvent.isModifierKey(e.getKeyCode())) {
                if (erases(e.getKeyCode())) return first();
                if (e.getUnicodeChar() >= ' ') first(); else nothing();
            }
            boolean down = e.getAction() == KeyEvent.ACTION_DOWN, up = e.getAction() == KeyEvent.ACTION_UP;
            int held = heldMeta.get();
            int active = down ? meta() : (held != 0 ? held : meta());
            if (active == 0) return real.sendKeyEvent(e);
            // English letters come as keys where nothing is suggested
            if (down && whole(real, e)) { selectAll(real); return true; }
            if (down && e.getRepeatCount() == 0 && heldMeta.compareAndSet(0, active)) {
                hold(real, KeyEvent.ACTION_DOWN, active);
            }
            boolean ok = real.sendKeyEvent(event(e.getAction(), e.getKeyCode(), e.getMetaState() | active));
            if (up) {
                int drop = heldMeta.getAndSet(0);
                hold(real, KeyEvent.ACTION_UP, drop != 0 ? drop : active);
                deck.post(Keys.this::used);
            }
            return ok;
        }
    }

    // ---- who the keyboard types to

    static InputConnection started(InputMethodService ime) throws ReflectiveOperationException { return (InputConnection) Reflect.get(InputMethodService.class, "mStartedInputConnection", ime); }
    private static void to(InputMethodService ime, InputConnection c) throws ReflectiveOperationException { Reflect.field(InputMethodService.class, "mStartedInputConnection").set(ime, c); }
    static InputConnection unwrap(InputConnection c) {
        for (int i = 0; i < 8 && c != null; i++) {
            if (c instanceof Between) { c = ((Between) c).real; continue; }
            if (c instanceof InputConnectionWrapper && c.getClass().getName().endsWith("KeyFluxInputConnection")) {
                try {
                    InputConnection inner = (InputConnection) c.getClass().getMethod("unwrapKeyFluxTarget").invoke(c);
                    if (inner != null && inner != c) { c = inner; continue; }
                } catch (Throwable ignored) { }
            }
            break;
        }
        return c;
    }
    /** From now on it is this field, and the keyboard hears so. [same]: only what is known of it changed; if not, the one before ends first, else the keyboard keeps its shift. */
    static void start(InputMethodService ime, InputConnection c, EditorInfo e, boolean same) throws ReflectiveOperationException {
        if (!same) {
            if (ime.isInputViewShown()) ime.onFinishInputView(false);
            ime.onFinishInput();
        }
        to(ime, c);
        Reflect.field(InputMethodService.class, "mInputEditorInfo").set(ime, e);
        if (e == null) return;
        ime.onStartInput(e, same);
        if (ime.isInputViewShown()) ime.onStartInputView(e, same);
    }

    // ---- sending

    /** To the app, past ourselves. */
    InputConnection app() { return unwrap(ime.getCurrentInputConnection()); }
    static KeyEvent event(int action, int code, int meta) {
        long t = SystemClock.uptimeMillis();
        return new KeyEvent(t, t, action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE);
    }
    private static boolean erases(int code) { return code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL; }
    private void send(int code, int meta) {
        InputConnection c = app();
        if (c == null) return;
        if (erases(code) && over()) return;
        nothing();
        c.finishComposingText();
        hold(c, KeyEvent.ACTION_DOWN, meta);
        c.sendKeyEvent(event(KeyEvent.ACTION_DOWN, code, meta));
        c.sendKeyEvent(event(KeyEvent.ACTION_UP, code, meta));
        hold(c, KeyEvent.ACTION_UP, meta);
    }
    /** Hold any active modifier once for a continuous cursor drag (SpaceCursor), releasing it cleanly in endCursorDrag. */
    InputConnection startCursorDrag(int[] metaOut) {
        InputConnection c = app();
        if (c == null) return null;
        nothing();
        c.finishComposingText();
        int m = meta();
        metaOut[0] = m;
        if (m != 0) hold(c, KeyEvent.ACTION_DOWN, m);
        return c;
    }
    boolean stepCursorDrag(InputConnection c, int code, int meta) {
        if (c == null || c != app()) return false;
        c.sendKeyEvent(event(KeyEvent.ACTION_DOWN, code, meta));
        c.sendKeyEvent(event(KeyEvent.ACTION_UP, code, meta));
        return true;
    }
    void endCursorDrag(InputConnection c, int meta) {
        if (c != null && meta != 0) hold(c, KeyEvent.ACTION_UP, meta);
        if (meta != 0) used();
    }
    /** The modifiers as keys of their own: Android's text fields select only while the Shift key itself is down. */
    private static void hold(InputConnection c, int action, int meta) {
        int[] codes = { KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_META_LEFT };
        if (action == KeyEvent.ACTION_DOWN) {
            for (int i = 0; i < codes.length; i++) if ((meta & MODIFIERS[i]) != 0) c.sendKeyEvent(event(action, codes[i], meta));
        } else {
            for (int i = codes.length - 1; i >= 0; i--) if ((meta & MODIFIERS[i]) != 0) c.sendKeyEvent(event(action, codes[i], 0));
        }
    }
    /** Ctrl and A, where the user wants that to select all. Moonlight handles Ctrl+A natively on the remote host. */
    private boolean whole(InputConnection c, KeyEvent e) { return e.getKeyCode() == KeyEvent.KEYCODE_A && meta() == CTRL && terminal(c) && !moonlight(c) && "1".equals(Settings.read(ime).get("ctrla")); }
    /** A character's own key, with the modifiers that are on. */
    private void chord(InputConnection c, KeyEvent[] keys) {
        for (KeyEvent e : keys) if (whole(c, e)) { selectAll(c); return; }
        hold(c, KeyEvent.ACTION_DOWN, meta());
        for (KeyEvent e : keys) if (!KeyEvent.isModifierKey(e.getKeyCode())) c.sendKeyEvent(event(e.getAction(), e.getKeyCode(), e.getMetaState() | meta()));
        hold(c, KeyEvent.ACTION_UP, meta());
    }
    void erase() { send(KeyEvent.KEYCODE_DEL, 0); }
    void type(String s) {
        InputConnection c = app();
        if (c == null) return;
        KeyEvent[] keys = meta() == 0 ? null : KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(s.toCharArray());
        over();
        if (keys == null) c.commitText(s, 1);
        else chord(c, keys);
        used();
    }
    void action(int id) {
        InputConnection c = app();
        if (c == null) return;
        if (moonlight(c)) {
            int code = id == android.R.id.selectAll ? KeyEvent.KEYCODE_A
                : id == android.R.id.cut ? KeyEvent.KEYCODE_X
                : id == android.R.id.copy ? KeyEvent.KEYCODE_C
                : id == android.R.id.paste ? KeyEvent.KEYCODE_V
                : id == android.R.id.undo ? KeyEvent.KEYCODE_Z
                : id == android.R.id.redo ? KeyEvent.KEYCODE_Y : 0;
            if (code != 0) send(code, CTRL);
            return;
        }
        if (!terminal(c)) { if (id == android.R.id.copy) copyAll(c); else c.performContextMenuAction(id); }
        else if (id == android.R.id.selectAll) { if (all == null) selectAll(c); else nothing(); }
        else if (id == android.R.id.cut || id == android.R.id.copy) copy(id == android.R.id.cut);
        else if (id == android.R.id.paste) { over(); if (c instanceof Terminal.Line) c.performContextMenuAction(id); else Terminal.paste(c); }
    }

    /** Copy. With nothing selected all of it, and the cursor stays where it is. */
    private void copyAll(InputConnection c) {
        deck.work.execute(() -> { // the app may take its time to answer
            ExtractedText t = TextUtils.isEmpty(c.getSelectedText(0)) ? c.getExtractedText(new ExtractedTextRequest(), 0) : null;
            int at = t == null || t.selectionStart != t.selectionEnd ? -1 : t.startOffset + t.selectionEnd;
            deck.post(() -> {
                if (c != app()) return;
                if (at >= 0) c.performContextMenuAction(android.R.id.selectAll);
                c.performContextMenuAction(android.R.id.copy);
                if (at >= 0) c.setSelection(at, at);
            });
        });
    }
    /** The next of: Like This, LIKE THIS, like this. */
    static String letters(String s) {
        String up = s.toUpperCase(), low = s.toLowerCase();
        StringBuilder names = new StringBuilder(low);
        for (int i = 0; i < low.length(); i++) if (i == 0 || !Character.isLetterOrDigit(low.charAt(i - 1)) && "'’".indexOf(low.charAt(i - 1)) < 0) names.setCharAt(i, Character.toTitleCase(low.charAt(i)));
        return s.equals(up) ? low : s.contentEquals(names) ? up : names.toString();
    }
    /** Of what is selected, or of the word before the cursor. */
    private void letters() {
        InputConnection c = app();
        if (c == null || terminal(c) || moonlight(c)) return;
        c.finishComposingText();
        deck.work.execute(() -> {
            CharSequence marked = c.getSelectedText(0), before = c.getTextBeforeCursor(100, 0);
            ExtractedText t = c.getExtractedText(new ExtractedTextRequest(), 0);
            // it has to be sure what is selected: writing takes its place
            if (t == null || before == null || TextUtils.isEmpty(marked) != (t.selectionStart == t.selectionEnd)) return;
            boolean word = TextUtils.isEmpty(marked);
            String was = word ? before.toString().replaceFirst("(?s).*\\s", "") : marked.toString(), now = letters(was);
            int at = t.startOffset + Math.min(t.selectionStart, t.selectionEnd);
            if (!was.equals(now)) deck.post(() -> {
                if (c != app()) return;
                c.beginBatchEdit();
                if (word) c.deleteSurroundingText(was.length(), 0);
                c.commitText(now, 1);
                if (!word) c.setSelection(at, at + now.length());
                c.endBatchEdit();
            });
        });
    }

    // ---- pages

    /** The modifiers, Select and Select all. */
    private final TextView[] lit = new TextView[MODIFIERS.length + 2];

    View keysPage() {
        LinearLayout p = page();
        row(p, k("Esc", KeyEvent.KEYCODE_ESCAPE), k("Tab", KeyEvent.KEYCODE_TAB), k("Enter", KeyEvent.KEYCODE_ENTER), k("Ins", KeyEvent.KEYCODE_INSERT),
            k("Del", KeyEvent.KEYCODE_FORWARD_DEL), k("Home", KeyEvent.KEYCODE_MOVE_HOME), k("End", KeyEvent.KEYCODE_MOVE_END));
        row(p, mod(0), mod(1), mod(2), mod(3), k("PgUp", KeyEvent.KEYCODE_PAGE_UP), k("↑", KeyEvent.KEYCODE_DPAD_UP), k("PgDn", KeyEvent.KEYCODE_PAGE_DOWN));
        row(p, c("/"), c("-"), c("|"), c("~"), k("←", KeyEvent.KEYCODE_DPAD_LEFT), k("↓", KeyEvent.KEYCODE_DPAD_DOWN), k("→", KeyEvent.KEYCODE_DPAD_RIGHT));
        for (int from = 1; from < 12; from += 6) {
            View[] f = new View[6];
            for (int i = 0; i < 6; i++) f[i] = k("F" + (from + i), KeyEvent.KEYCODE_F1 + from + i - 1);
            row(p, f);
        }
        return p;
    }

    View editPage() {
        selecting = false;
        LinearLayout p = page();
        TextView w = lit[MODIFIERS.length + 1] = key(Deck.say("Select all", "انتخاب همه"), deck.side, false, () -> action(android.R.id.selectAll));
        icon(w, Sign.ALL);
        light(w);
        row(p, w, e(Sign.CUT, "Cut", "برش", () -> { action(android.R.id.cut); select(false); }),
            e(Sign.COPY, "Copy", "کپی", () -> { action(android.R.id.copy); select(false); }), e(Sign.PASTE, "Paste", "چسباندن", () -> { action(android.R.id.paste); select(false); }));
        row(p, m("Word ←", "کلمه ←", KeyEvent.KEYCODE_DPAD_LEFT, CTRL), m("↑", "↑", KeyEvent.KEYCODE_DPAD_UP, 0), m("Word →", "کلمه →", KeyEvent.KEYCODE_DPAD_RIGHT, CTRL),
            e(Sign.UNDO, "Undo", "واگرد", () -> action(android.R.id.undo)));
        TextView s = key(Deck.say("Select", "انتخاب"), deck.side, false, this::choose);
        lit[MODIFIERS.length] = s;
        row(p, m("←", "←", KeyEvent.KEYCODE_DPAD_LEFT, 0), s, m("→", "→", KeyEvent.KEYCODE_DPAD_RIGHT, 0), e(Sign.REDO, "Redo", "ازنو", () -> action(android.R.id.redo)));
        TextView erase = key(Sign.BACK, deck.side, true, () -> { send(KeyEvent.KEYCODE_DEL, 0); select(false); });
        erase.setContentDescription(Deck.say("Delete", "پاک کردن"));
        row(p, m("Line start", "اول خط", KeyEvent.KEYCODE_MOVE_HOME, 0), m("↓", "↓", KeyEvent.KEYCODE_DPAD_DOWN, 0), m("Line end", "آخر خط", KeyEvent.KEYCODE_MOVE_END, 0), erase);
        TextView letters = key("Aa", deck.side, false, this::letters);
        letters.setContentDescription(Deck.say("Upper or lower case", "حروف بزرگ یا کوچک"));
        row(p, m("Text start", "اول متن", KeyEvent.KEYCODE_MOVE_HOME, CTRL), letters, m("Text end", "آخر متن", KeyEvent.KEYCODE_MOVE_END, CTRL),
            key("Del", deck.side, true, () -> { send(KeyEvent.KEYCODE_FORWARD_DEL, 0); select(false); }));
        return p;
    }
    /** Select: moving selects from here on. In a terminal it can be Enter, a terminal has nothing to select. */
    private void choose() {
        InputConnection c = app();
        if (c == null || !terminal(c) || moonlight(c) || !"1".equals(Settings.read(ime).get("enter"))) { select(!selecting); return; }
        select(false);
        send(KeyEvent.KEYCODE_ENTER, 0);
    }
    private void select(boolean on) { selecting = on; light(lit[MODIFIERS.length]); }

    LinearLayout page() { LinearLayout p = new LinearLayout(deck.getContext()); p.setOrientation(LinearLayout.VERTICAL); p.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); return p; }
    void row(LinearLayout page, View... keys) {
        LinearLayout r = new LinearLayout(deck.getContext());
        for (View k : keys) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
            p.setMargins(deck.dp(2), deck.dp(2.5f), deck.dp(2), deck.dp(2.5f));
            r.addView(k, p);
        }
        page.addView(r, new LinearLayout.LayoutParams(-1, 0, 1));
    }
    private View k(String s, int code) { return key(s, deck.key, true, () -> { send(code, meta()); used(); }); }
    private View c(String s) { return key(s, deck.key, true, () -> type(s)); }
    private View e(String icon, String en, String fa, Runnable r) { return icon(key(Deck.say(en, fa), deck.side, false, r), icon); }
    private TextView icon(TextView t, String icon) { t.setContentDescription(t.getText()); t.setText(Sign.with(deck, icon, t.getText().toString())); return t; }
    private View m(String en, String fa, int code, int meta) { return key(Deck.say(en, fa), deck.key, true, () -> send(code, meta | (selecting ? SHIFT : 0))); }
    private View mod(int i) {
        TextView t = lit[i] = key(name(MODIFIERS[i]), deck.side, false, () -> press(MODIFIERS[i]));
        light(t);
        return t;
    }
    /** A modifier that stays has a line under its name. */
    private void light(TextView t) {
        if (t == null) return;
        int i = 0;
        while (lit[i] != t) i++;
        boolean select = i >= MODIFIERS.length, on = !select ? (meta() & MODIFIERS[i]) != 0 : i == MODIFIERS.length ? selecting : all != null;
        t.setBackground(deck.face(on ? deck.accent : deck.side, 8));
        t.setTextColor(on ? deck.onAccent : deck.text);
        t.setPaintFlags(!select && (stay & MODIFIERS[i]) != 0 ? t.getPaintFlags() | 8 : t.getPaintFlags() & ~8);
        t.setSelected(on);
    }

    TextView key(String s, int fill, boolean repeats, Runnable go) {
        TextView t = deck.label(s, s.length() == 1 ? 20 : 14, deck.text);
        if (s.length() > 3) { // the words are longer in some languages, then they get smaller
            t.setSingleLine(false);
            t.setMaxLines(1);
            t.setPadding(deck.dp(3), 0, deck.dp(3), 0);
            t.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        t.setBackground(deck.face(fill, 8));
        t.setOnClickListener(v -> go.run()); // for TalkBack; a finger goes the way below
        Runnable again = new Runnable() { @Override public void run() { if (t.isPressed() && t.isShown()) { go.run(); t.postDelayed(this, 50); } } };
        t.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: v.setPressed(true); Deck.tick(v); go.run(); if (repeats) v.postDelayed(again, 400); break;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: v.setPressed(false); v.removeCallbacks(again);
            }
            return true;
        });
        return t;
    }
}
