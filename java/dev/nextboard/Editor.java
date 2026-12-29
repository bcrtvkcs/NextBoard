package dev.nextboard;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.text.LineBreaker;
import android.inputmethodservice.InputMethodService;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.Layout;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.QwertyKeyListener;
import android.text.method.TextKeyListener;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.textclassifier.TextClassifier;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A text above the keyboard, and the keyboard types into it instead of the app: one clip, or the word to search clips or symbols by or to see in other letters, with what was
 *  found below it. A long clip comes in parts: laying out a whole book, or a message made of thousands of odd characters, would hold up the keyboard. */
final class Editor {
    private static final int PART = 3000;
    /** Height of the line to type in, in dp, and of the one that leads through the parts. */
    private static final int LINE = 46, PARTS = 38;

    private final Deck deck;
    private final InputMethodService ime;
    private final List<String> parts = new ArrayList<>();
    private int at;
    private long id;
    /** The page whose things are searched, -1 while a clip is edited. */
    private int searched = -1, back;
    private String before;
    private boolean open;
    private PopupWindow window;
    private Field field;
    private TextView where, save;
    /** They need something selected. */
    private TextView cut, copy;
    private View nav;

    Editor(Deck d) { deck = d; ime = d.ime; }

    void open(long clip, String text) {
        close();
        id = clip;
        before = text;
        parts.clear();
        parts.addAll(split(text));
        at = 0;
        open = true;
        attach();
    }
    /** [back]: the page to go to when nothing was chosen. */
    void search(int page, int back) {
        close();
        searched = page;
        this.back = back;
        // what is selected in the app is there already, and the chosen style takes its place
        InputConnection to = page == Deck.FONTS ? deck.keys.app() : null;
        CharSequence s = to == null ? null : to.getSelectedText(0);
        parts.add(s == null || s.length() > PART ? "" : s.toString());
        at = 0;
        open = true;
        attach();
    }
    /** Not a page: the word for a clip is typed. */
    private static final int NAME = 100;
    /** The short word [clip] is to have, [now] the one it has. */
    void name(long clip, String now) {
        close();
        searched = NAME;
        back = 0;
        id = clip;
        parts.add(now);
        at = 0;
        open = true;
        attach();
    }
    /** The word for a clip is being typed. */
    boolean names() { return open && searched == NAME; }
    boolean searches(int page) { return open && searched == page; }
    /** One of the found was tapped: it goes to the app. */
    void found() { if (searched >= 0) close(); }
    private void close() { detach(); open = false; searched = -1; parts.clear(); before = null; }

    /** Never through the middle of a character, and at the end of a line or a word where there is one. */
    static List<String> split(String s) {
        List<String> all = new ArrayList<>();
        for (int from = 0; from < s.length() || all.isEmpty(); ) {
            int end = Math.min(s.length(), from + PART);
            if (end < s.length()) {
                int half = from + PART / 2, line = end - 1, word = end - 1;
                while (line >= half && s.charAt(line) != '\n') line--;
                while (word >= half && s.charAt(word) != ' ') word--;
                if (line >= half) end = line + 1;
                else if (word >= half) end = word + 1;
                else { // nothing to break a line at is the hardest to lay out
                    end = from + PART / 3;
                    while (end > from + PART / 6 && joined(s, end)) end--;
                }
                if (Character.isLowSurrogate(s.charAt(end)) && end > from + 1) end--;
            }
            all.add(s.substring(from, end));
            from = end;
        }
        return all;
    }
    private static boolean joined(String s, int i) {
        int t = Character.getType(s.codePointAt(i));
        return Character.isLowSurrogate(s.charAt(i)) || s.charAt(i - 1) == '\u200d' || t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.COMBINING_SPACING_MARK || t == Character.FORMAT;
    }

    // ---- what is seen

    /** The keyboard is there (again): show the text above it. */
    void attach() {
        if (!open || window != null || deck.getWindowToken() == null) return;
        LinearLayout all = new LinearLayout(deck.getContext());
        all.setOrientation(LinearLayout.VERTICAL);
        all.setBackgroundColor(deck.base);
        LinearLayout top = new LinearLayout(deck.getContext());
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(deck.dp(6), 0, deck.dp(6), 0);
        field = new Field(deck.getContext());
        if (searched >= 0) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, deck.dp(36), 1);
            p.setMarginStart(deck.dp(2));
            top.addView(field, p);
            TextView x = button(Sign.CLOSE, 0, deck.dim, this::cancel);
            x.setContentDescription(Deck.say("Close", "بستن"));
            top.addView(x);
            if (searched == NAME) top.addView(button(Deck.say("Save", "ذخیره"), deck.accent, deck.onAccent, this::save));
            all.addView(top, new LinearLayout.LayoutParams(-1, deck.dp(LINE)));
            all.addView(searched == 0 ? deck.clips.results() : searched == NAME ? deck.clips.hint() : searched == Deck.FONTS ? deck.styles.results() : deck.symbols.results(), new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            top.addView(button(Deck.say("Cancel", "انصراف"), 0, deck.dim, this::cancel));
            LinearLayout acts = new LinearLayout(deck.getContext());
            acts.setGravity(Gravity.CENTER);
            acts.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            cut = act(acts, Sign.CUT, Deck.say("Cut", "برش"), () -> take(true));
            copy = act(acts, Sign.COPY, Deck.say("Copy", "کپی"), () -> take(false));
            act(acts, Sign.PASTE, Deck.say("Paste", "چسباندن"), () -> { CharSequence s = held.get(); if (!TextUtils.isEmpty(s)) put(s); });
            act(acts, Sign.ALL, Deck.say("Select all", "انتخاب همه"), () -> { text(); Selection.selectAll(field.getText()); });
            top.addView(acts, new LinearLayout.LayoutParams(0, -1, 1));
            LinearLayout n = new LinearLayout(deck.getContext());
            n.setGravity(Gravity.CENTER);
            n.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            n.addView(button("‹", 0, deck.text, () -> go(at - 1)));
            n.addView(where = deck.label("", 13, deck.dim));
            n.addView(button("›", 0, deck.text, () -> go(at + 1)));
            top.addView(save = button(Deck.say("Save", "ذخیره"), deck.accent, deck.onAccent, this::save));
            all.addView(top, new LinearLayout.LayoutParams(-1, deck.dp(48)));
            all.addView(nav = n, new LinearLayout.LayoutParams(-1, deck.dp(PARTS)));
            all.addView(field, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        View line = new View(deck.getContext());
        line.setBackgroundColor(deck.key);
        all.addView(line, new LinearLayout.LayoutParams(-1, deck.dp(1)));
        window = new PopupWindow(field.grips = new Grips(deck, all, field), 1, 1, false);
        window.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        window.setAnimationStyle(0);
        load(0);
        place(deck.place());
        connect();
        deck.changed();
    }
    void detach() {
        if (window == null) return;
        parts.set(at, text());
        disconnect();
        window.dismiss();
        window = null;
        field = null;
        if (searched >= 0) open = false; // a search is over when the keyboard goes away
        deck.changed();
    }

    private Rect last;
    /** Stay right above the keyboard, whatever height that has now. */
    void place(Rect keyboard) {
        if (window == null || keyboard == null) return;
        WindowInsets w = deck.getRootWindowInsets();
        int free = keyboard.top - (w == null ? 0 : w.getInsets(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top);
        Rect r = new Rect(keyboard.left, keyboard.top - Math.min(free, deck.dp(searched < 0 ? 260 + (parts.size() > 1 ? PARTS : 0) : LINE + 1 + (searched == 0 ? 62 : 48))), keyboard.right, keyboard.top);
        if (window.isShowing() && r.equals(last)) return;
        last = r;
        if (window.isShowing()) { window.update(r.left, r.top, r.width(), r.height()); return; }
        window.setWidth(r.width());
        window.setHeight(r.height());
        window.showAtLocation(deck, Gravity.TOP | Gravity.LEFT, r.left, r.top);
        field.requestFocus();
        Selection.setSelection(field.getText(), parts.size() == 1 ? field.length() : 0); // to add to a short one, to read a long one
    }

    private TextView button(String s, int fill, int color, Runnable go) {
        TextView t = deck.label(s, s.length() == 1 ? 22 : 14, color);
        t.setPadding(deck.dp(16), 0, deck.dp(16), 0);
        t.setBackground(deck.face(fill, 16));
        t.setOnClickListener(v -> { Deck.tick(v); go.run(); });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, deck.dp(34));
        t.setLayoutParams(p);
        return t;
    }

    private TextView act(LinearLayout to, String sign, String name, Runnable go) {
        TextView t = deck.label(sign, 14, deck.text);
        Deck.name(t, name);
        t.setBackground(deck.face(0, 20));
        t.setOnClickListener(v -> { Deck.tick(v); go.run(); });
        to.addView(t, new LinearLayout.LayoutParams(deck.dp(42), deck.dp(40)));
        return t;
    }
    /** Android's clipboard. The test has one of its own. */
    Consumer<String> copied = s -> board().setPrimaryClip(ClipData.newPlainText(null, s));
    Supplier<CharSequence> held = () -> {
        ClipData c = board().getPrimaryClip();
        StringBuilder all = new StringBuilder(); // only texts, a picture has none
        for (int i = 0; c != null && i < c.getItemCount(); i++) { CharSequence s = c.getItemAt(i).getText(); if (!TextUtils.isEmpty(s)) all.append(all.length() > 0 ? "\n" : "").append(s); }
        return all;
    };
    private ClipboardManager board() { return ime.getSystemService(ClipboardManager.class); }
    private void take(boolean cut) {
        text();
        int a = Math.min(field.getSelectionStart(), field.getSelectionEnd()), b = Math.max(field.getSelectionStart(), field.getSelectionEnd());
        if (a < 0 || a == b) return;
        try { copied.accept(field.getText().subSequence(a, b).toString()); } catch (RuntimeException e) { Log.e(Start.TAG, "copy", e); return; } // too much for Android: nothing may be cut
        if (cut) put("");
    }
    /** In place of what is selected, or where the cursor is. */
    private void put(CharSequence s) {
        text();
        int a = Math.max(0, Math.min(field.getSelectionStart(), field.getSelectionEnd())), b = Math.max(a, Math.max(field.getSelectionStart(), field.getSelectionEnd()));
        field.getText().replace(a, b, s.toString());
    }
    private void marked() {
        if (cut == null || field == null) return;
        boolean some = field.getSelectionStart() != field.getSelectionEnd();
        for (TextView t : new TextView[] { cut, copy }) { t.setEnabled(some); t.setAlpha(some ? 1 : 0.35f); }
    }

    /** With what the keyboard wrote a moment ago. */
    private String text() { if (typed != null) typed.show(); return field.getText().toString(); }

    private void go(int n) {
        if (n < 0 || n >= parts.size()) return;
        parts.set(at, text());
        at = n;
        load(0);
        told();
    }
    private boolean loading;
    private void load(int cursor) {
        loading = true;
        field.setText(parts.get(at));
        Selection.setSelection(field.getText(), Math.min(cursor, field.length()));
        loading = false;
        if (searched >= 0) { look(); return; }
        nav.setVisibility(parts.size() > 1 ? View.VISIBLE : View.GONE);
        marked();
        where.setText(String.format(java.util.Locale.getDefault(), "%d / %d", at + 1, parts.size()));
    }

    boolean shown() { return window != null; }
    /** From a search, or a clip without changes, to the page before. With changes the keyboard closes, and they are there again with it. */
    boolean back() {
        parts.set(at, text());
        if (searched < 0 && !String.join("", parts).equals(before)) return false;
        cancel();
        return true;
    }
    private void cancel() { int to = searched < 0 ? 0 : back; close(); deck.show(to); }
    private void look() {
        String q = text().trim();
        if (searched == 0) deck.clips.find(q); else if (searched == NAME) deck.clips.naming(id, q); else if (searched == Deck.FONTS) deck.styles.find(q); else deck.symbols.find(q);
    }
    private void save() {
        parts.set(at, text());
        String now = String.join("", parts);
        if (searched == NAME) { if (deck.clips.rename(id, now)) cancel(); return; }
        if (now.trim().isEmpty()) return; // to have it gone there is Delete
        if (!now.equals(before)) deck.clips.update(id, now);
        cancel();
    }

    /** The text itself. Only what it needs: no spelling marks, no looking for addresses in it, and the simple way to break lines. */
    @SuppressLint("ViewConstructor")
    private final class Field extends EditText {
        Grips grips;
        Field(Context c) {
            super(c);
            setBackground(null);
            setTextColor(deck.text);
            setTextSize(16);
            setPadding(deck.dp(20), deck.dp(4), deck.dp(20), deck.dp(24)); // beside the lines and below the last one is room for a pointer
            setGravity(Gravity.TOP | Gravity.START);
            setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
            setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            setImeOptions(EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_ENTER_ACTION);
            setShowSoftInputOnFocus(false);
            setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE);
            setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
            setTextClassifier(TextClassifier.NO_OP);
            setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            setVerticalScrollBarEnabled(true);
            if (searched >= 0) {
                setInputType(InputType.TYPE_CLASS_TEXT | (searched == Deck.FONTS ? InputType.TYPE_TEXT_FLAG_CAP_SENTENCES : 0));
                setImeOptions((searched == Deck.FONTS ? EditorInfo.IME_ACTION_NONE : EditorInfo.IME_ACTION_SEARCH) | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
                setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                setPadding(deck.dp(14), 0, deck.dp(14), 0);
                GradientDrawable d = new GradientDrawable();
                d.setColor(deck.key);
                d.setCornerRadius(deck.dp(18));
                setBackground(d);
                setHint(searched == NAME ? Deck.say("Short word", "کلمهٔ کوتاه") : searched == 0 ? Deck.say("Search clips", "جستجوی کلیپ‌ها") : searched == Deck.FONTS ? Deck.say("Type, then tap a style", "بنویسید و یک مدل را بزنید") : Deck.say("Search symbols", "جستجوی نمادها"));
                setHintTextColor(deck.dim);
                setOnEditorActionListener((v, what, e) -> { if (searched == NAME) save(); return true; }); // it searches with every letter
            }
            setFilters(new InputFilter[] { this::fits });
            addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable s) { if (grips != null) grips.typed(); if (typed != null) typed.heard(true); told(); if (searched >= 0) { if (!loading) look(); } else save.setAlpha(parts.size() == 1 && s.toString().trim().isEmpty() ? 0.4f : 1); }
            });
        }
        /** Something long is pasted into this part: more parts instead. */
        private CharSequence fits(CharSequence s, int from, int to, android.text.Spanned d, int a, int b) {
            if (loading || d.length() - (b - a) + to - from <= 2 * PART) return null;
            String head = d.subSequence(0, a).toString() + s.subSequence(from, to), all = head + d.subSequence(b, d.length());
            post(() -> {
                if (field != this) return;
                List<String> more = split(all);
                parts.remove(at);
                parts.addAll(at, more);
                int left = head.length();
                while (left > parts.get(at).length()) left -= parts.get(at++).length();
                load(left);
                told();
            });
            return d.subSequence(a, b);
        }
        @SuppressLint("ClickableViewAccessibility") // the clicks are still the field's own
        @Override public boolean onTouchEvent(MotionEvent e) { return grips == null ? super.onTouchEvent(e) : grips.touch(e, super::onTouchEvent); }
        @Override public boolean isSuggestionsEnabled() { return false; }
        @Override protected void onSelectionChanged(int a, int b) { super.onSelectionChanged(a, b); if (typed != null) typed.heard(false); told(); if (searched < 0) marked(); }
    }

    // ---- the keyboard types into it

    private InputConnection mine, app;
    private EditorInfo appInfo;

    private void connect() {
        try {
            deck.keys.release();
            EditorInfo e = new EditorInfo();
            Typed t = typed = new Typed(field, field.onCreateInputConnection(e));
            mine = (InputConnection) Proxy.newProxyInstance(Editor.class.getClassLoader(), new Class<?>[] { InputConnection.class }, (me, m, a) -> {
                switch (m.getName()) {
                    case "equals": return me == a[0];
                    case "hashCode": return System.identityHashCode(me);
                    case "toString": return Start.TAG;
                }
                try { return t.asked(m, a); } catch (Exception x) {
                    Log.w(Start.TAG, m.getName(), x);
                    return m.getReturnType() == boolean.class ? (Object) false : m.getReturnType() == int.class ? (Object) 0 : null;
                }
            });
            info = e;
            take();
        } catch (Throwable x) { Log.e(Start.TAG, "editor", x); }
    }
    private EditorInfo info;

    /** What the keyboard reads and writes. It asks from threads of its own while its main one waits for the answer, up to a second, and only the main one may touch a view.
     *  So the text stands here a second time, for every thread, and the field follows as soon as it can. */
    private final class Typed extends BaseInputConnection {
        private final Field f;
        private final InputConnection view;
        private final Editable text;
        private final QwertyKeyListener keys = new QwertyKeyListener(TextKeyListener.Capitalize.NONE, false);
        private int batch;
        /** The field does not have yet what stands here. */
        private boolean behind;
        /** Only on the main thread: the field changes because of us. */
        private boolean showing;
        private final Runnable show = this::show;

        Typed(Field f, InputConnection view) {
            super(f, true);
            this.f = f;
            this.view = view;
            text = new SpannableStringBuilder(f.getText().toString());
            Selection.setSelection(text, Math.max(0, f.getSelectionStart()), Math.max(0, f.getSelectionEnd()));
        }
        @Override public Editable getEditable() { return text; }
        @Override public boolean beginBatchEdit() { batch++; return true; }
        @Override public boolean endBatchEdit() { if (batch > 0) batch--; return batch > 0; }
        @Override public ExtractedText getExtractedText(ExtractedTextRequest r, int flags) {
            ExtractedText t = new ExtractedText();
            t.text = text.toString();
            t.partialStartOffset = t.partialEndOffset = -1;
            t.selectionStart = Selection.getSelectionStart(text);
            t.selectionEnd = Selection.getSelectionEnd(text);
            return t;
        }

        Object asked(java.lang.reflect.Method m, Object[] a) throws Exception {
            String name = m.getName();
            boolean main = Looper.myLooper() == Looper.getMainLooper();
            KeyEvent e = name.equals("sendKeyEvent") ? (KeyEvent) a[0] : null;
            if (e != null ? !writes(e) : name.equals("performContextMenuAction") || name.equals("performEditorAction")) {
                Runnable go = () -> { if (typed != this) return; show(); if (e != null) key(f, e); else try { m.invoke(view, a); } catch (ReflectiveOperationException x) { Log.w(Start.TAG, name, x); } };
                if (main) go.run(); else deck.post(go);
                return true;
            }
            Object is;
            synchronized (this) {
                if (e != null) is = e.getAction() != KeyEvent.ACTION_DOWN || keys.onKeyDown(null, text, e.getKeyCode(), e);
                else try { is = m.invoke(this, a); } catch (InvocationTargetException x) { throw (Exception) x.getCause(); }
                if (name.startsWith("get")) return is;
                behind = true;
                if (batch > 0) return is;
            }
            if (main) show(); else { deck.removeCallbacks(show); deck.post(show); }
            return is;
        }
        /** Keys that only change the text. The rest, arrows and all with Ctrl, needs to know the lines. */
        private boolean writes(KeyEvent e) {
            int k = e.getKeyCode();
            if (e.isCtrlPressed() || e.isAltPressed() || e.isMetaPressed() || e.getAction() == KeyEvent.ACTION_MULTIPLE) return false;
            return k == KeyEvent.KEYCODE_DEL || k == KeyEvent.KEYCODE_FORWARD_DEL || k != KeyEvent.KEYCODE_TAB && e.getUnicodeChar() != 0 && (k != KeyEvent.KEYCODE_ENTER && k != KeyEvent.KEYCODE_NUMPAD_ENTER || searched < 0);
        }

        /** Into the field, only the part that is different. */
        void show() {
            String now;
            int from, to, a, b;
            synchronized (this) {
                if (!behind || typed != this) return;
                behind = false;
                now = text.toString();
                from = Selection.getSelectionStart(text); to = Selection.getSelectionEnd(text);
                a = getComposingSpanStart(text); b = getComposingSpanEnd(text);
            }
            Editable t = f.getText();
            int most = Math.min(t.length(), now.length()), same = 0, end = 0;
            while (same < most && t.charAt(same) == now.charAt(same)) same++;
            while (end < most - same && t.charAt(t.length() - 1 - end) == now.charAt(now.length() - 1 - end)) end++;
            showing = true;
            f.beginBatchEdit();
            try {
                if (same + end < Math.max(t.length(), now.length())) t.replace(same, t.length() - end, now, same, now.length() - end);
                if (t.length() == now.length()) {
                    if (a != getComposingSpanStart(t) || b != getComposingSpanEnd(t)) { if (a < 0 || a == b) view.finishComposingText(); else view.setComposingRegion(a, b); }
                    if (from != f.getSelectionStart() || to != f.getSelectionEnd()) Selection.setSelection(t, from, to);
                }
            } finally { f.endBatchEdit(); showing = false; }
            if (t.length() != now.length()) heard(true); // too long for one part, see fits
            told();
        }
        /** Something happened in the field itself: a tap, a paste, another part. [changed]: its text did. */
        void heard(boolean changed) {
            if (showing) return;
            Editable t = f.getText();
            synchronized (this) {
                if (changed) {
                    text.replace(0, text.length(), t.toString());
                    int a = getComposingSpanStart(t), b = getComposingSpanEnd(t);
                    if (a >= 0 && a < b) setComposingRegion(a, b); else removeComposingSpans(text);
                    behind = false;
                    anew = true;
                } else if (behind) return; // what was written meanwhile says where the cursor is
                Selection.setSelection(text, Math.min(text.length(), Math.max(0, f.getSelectionStart())), Math.min(text.length(), Math.max(0, f.getSelectionEnd())));
            }
        }
    }
    private Typed typed;

    private static boolean key(View f, KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.isCtrlPressed() && !KeyEvent.isModifierKey(e.getKeyCode()) && f.dispatchKeyShortcutEvent(e)) return true;
        return f.dispatchKeyEvent(e);
    }
    // shortcut: looks every 300 ms whether the app started its own typing anew; ask the keyboard's own onStartInput when that is not enough
    private final Runnable take = this::take;
    private void take() {
        if (mine == null) return;
        try {
            InputConnection now = Keys.unwrap(Keys.started(ime));
            if (now != mine) {
                app = now;
                appInfo = ime.getCurrentInputEditorInfo();
                info.packageName = appInfo == null ? ime.getPackageName() : appInfo.packageName;
                info.initialSelStart = a = field.getSelectionStart();
                info.initialSelEnd = b = field.getSelectionEnd();
                composed = end = -1;
                info.initialCapsMode = mine.getCursorCapsMode(info.inputType);
                Keys.start(ime, mine, info, false);
            }
        } catch (Throwable x) { Log.e(Start.TAG, "editor", x); }
        if (searched == Deck.FONTS && deck.styles.changed()) look(); // the globe key was tapped
        deck.removeCallbacks(take);
        deck.postDelayed(take, 300);
    }
    private void disconnect() {
        InputConnection was = mine;
        mine = null;
        typed = null;
        deck.removeCallbacks(take);
        try {
            deck.keys.release();
            if (was != null && Keys.unwrap(Keys.started(ime)) == was) Keys.start(ime, app, appInfo, false);
        } catch (Throwable x) { Log.e(Start.TAG, "editor", x); }
        app = null;
        appInfo = null;
    }

    private int a, b, composed = -1, end = -1;
    private boolean telling;
    /** The text is another one, so the keyboard hears of it also when the cursor is where it was. */
    private boolean anew;
    /** The keyboard has to know where the cursor is, and which word it is still building. */
    private void told() {
        if (telling || mine == null) return;
        telling = true;
        deck.post(() -> {
            telling = false;
            if (typed == null) return;
            int c, d, e, g;
            synchronized (typed) {
                Editable t = typed.getEditable();
                c = Selection.getSelectionStart(t); d = Selection.getSelectionEnd(t);
                e = BaseInputConnection.getComposingSpanStart(t); g = BaseInputConnection.getComposingSpanEnd(t);
            }
            if (!anew && a == c && b == d && composed == e && end == g) return;
            anew = false;
            int from = a, to = b;
            a = c; b = d; composed = e; end = g;
            ime.onUpdateSelection(from, to, c, d, e, g);
        });
    }
}
