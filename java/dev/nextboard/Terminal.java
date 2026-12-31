package dev.nextboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethod;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Set;

/** Suggestions in Termux and Moonlight. They say that they are no text field, so Gboard only passes on letters there. When the user wants more (Settings, "term": 1 suggestions, 2 also correction),
 *  Gboard hears of a text field instead. Its text is the line typed since the last Enter, and what changes in it goes to the app as letters and backspaces. */
final class Terminal {
    /** Not every field without a type: in games and other remote desktops the other side changes what is typed. The second one is ours, for the tests. */
    private static final Set<String> APPS = Set.of("com.termux", "dev.nextboard.test");
    /** Moonlight and its forks (Artemis, Noir, Zenith, root builds, etc.). */
    private static final String MOONLIGHT = "com.limelight";
    private static final int SMART_IME = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;
    /** To the end of the line, then away with what stands before the cursor: shells, Python, Claude Code and password prompts all know it. Two for each line where there can be several, more do no harm. */
    static final String WIPE = "\u0005" + "\u0015".repeat(20);
    private final Deck deck;
    private final InputMethodService ime;
    private InputConnection seen;
    Line line;
    private int a, b;
    private boolean telling;

    Terminal(Deck d) { deck = d; ime = d.ime; }

    /** What Android tells the keyboard goes through here, so it hears of a text field from the start. Told later (look), it has made room for the numbers it shows in a terminal by then, and the app jumps. */
    static InputMethod between(InputMethodService ime, InputMethod real) {
        return (InputMethod) Proxy.newProxyInstance(Terminal.class.getClassLoader(), new Class<?>[] { InputMethod.class }, (p, m, a) -> {
            if (m.getName().startsWith("dispatchStartInput")) try { first(ime, a); } catch (Throwable x) { Log.e(Start.TAG, "first", x); }
            try { return m.invoke(real, a); } catch (InvocationTargetException x) { throw x.getCause(); }
        });
    }
    /** [a]: the connection, and what is known of the field, since Android 14 in an object with more. Before that the name goes on with "WithToken". */
    static void first(InputMethodService ime, Object[] a) throws ReflectiveOperationException {
        Deck d = Deck.of(ime);
        if (d == null || a[0] == null) return;
        Field in = a[1] instanceof EditorInfo ? null : Reflect.field(a[1].getClass(), "editorInfo");
        EditorInfo was = (EditorInfo) (in == null ? a[1] : in.get(a[1])), e = is(ime, was) ? d.terminal.open((InputConnection) a[0], was) : null;
        if (e == null) return;
        if (in == null) a[1] = e; else in.set(a[1], e);
        a[0] = d.terminal.line;
    }

    /** Before every picture of the keyboard, so it has to be quick: is this a terminal we have not seen? */
    void look() {
        InputConnection raw = ime.getCurrentInputConnection();
        InputConnection now = Keys.unwrap(raw);
        if (now == seen) return;
        seen = now;
        EditorInfo e = ime.getCurrentInputEditorInfo();
        if (now != null && !(now instanceof Line) && is(ime, e)) deck.post(() -> start(now, e));
    }

    /** Comma-separated package names or prefix* patterns (e.g. "com.limelight*,com.realvnc.*"). */
    static boolean matches(String pkg, String list) {
        if (pkg == null || pkg.isEmpty() || list == null || list.isEmpty()) return false;
        for (int from = 0; from < list.length(); ) {
            int end = list.indexOf(',', from);
            if (end < 0) end = list.length();
            String p = list.substring(from, end).trim();
            from = end + 1;
            if (p.isEmpty()) continue;
            if (p.endsWith("*")) {
                if (pkg.startsWith(p.substring(0, p.length() - 1))) return true;
            } else if (pkg.equals(p)) return true;
        }
        return false;
    }
    private static boolean isTermPackage(Map<String, String> set, EditorInfo e) {
        return e != null && e.packageName != null && (APPS.contains(e.packageName) || set != null && matches(e.packageName, set.get("term_apps")));
    }
    private static boolean isRemotePackage(Map<String, String> set, EditorInfo e) {
        return e != null && e.packageName != null && (e.packageName.startsWith(MOONLIGHT) || set != null && matches(e.packageName, set.get("remote_apps")));
    }
    static boolean isMoonlight(EditorInfo e) { return isMoonlight(null, e); }
    static boolean isMoonlight(Context c, EditorInfo e) {
        if (e == null || (e.inputType & InputType.TYPE_MASK_CLASS) != 0) return false;
        Map<String, String> set = c == null ? null : Settings.read(c);
        return !isTermPackage(set, e) && isRemotePackage(set, e);
    }
    /** A Moonlight/remote stream view that already provides its own text InputConnection (e.g. Zenith smart keyboard): do not double-wrap in Line, but still treat as a remote stream for Edit/Clips. */
    static boolean isMoonlightSmart(EditorInfo e) { return isMoonlightSmart(null, e); }
    static boolean isMoonlightSmart(Context c, EditorInfo e) {
        if (e == null || (e.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT
            || (e.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0
            || (e.imeOptions & SMART_IME) != SMART_IME
            || (e.imeOptions & EditorInfo.IME_MASK_ACTION) != EditorInfo.IME_ACTION_NONE) return false;
        Map<String, String> set = c == null ? null : Settings.read(c);
        return !isTermPackage(set, e) && isRemotePackage(set, e);
    }
    static boolean is(EditorInfo e) { return is(null, e); }
    static boolean is(Context c, EditorInfo e) {
        if (e == null || (e.inputType & InputType.TYPE_MASK_CLASS) != 0) return false;
        Map<String, String> set = c == null ? null : Settings.read(c);
        return isTermPackage(set, e) || isRemotePackage(set, e);
    }
    static boolean moonlight(InputConnection c, EditorInfo e) { return moonlight(null, c, e); }
    static boolean moonlight(Context ctx, InputConnection c, EditorInfo e) {
        InputConnection u = Keys.unwrap(c);
        return u instanceof Line ? ((Line) u).moonlight : (isMoonlight(ctx, e) || isMoonlightSmart(ctx, e));
    }
    /** True in Termux, Moonlight/forks (both raw and smart keyboard), and custom term_apps/remote_apps sessions. */
    static boolean isTerminalOrRemote(Context ctx, InputConnection c, EditorInfo e) {
        return Keys.unwrap(c) instanceof Line || is(ctx, e) || isMoonlightSmart(ctx, e);
    }
    /** Android's "paste" does nothing in Termux, Ctrl+Alt+V is its own. It comes as one paste, so lines do not run one by one. */
    static void paste(InputConnection to) {
        for (int action : new int[] { KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP }) to.sendKeyEvent(Keys.event(action, KeyEvent.KEYCODE_V, Keys.CTRL | Keys.ALT));
    }
    /** Moonlight turns multi-character text into UTF-8 input, where newlines do not press Enter on Windows. Send Enter as its own key. */
    static boolean writeText(InputConnection to, String s, boolean pressed) {
        if (s.isEmpty()) return pressed;
        String norm = s.indexOf('\r') >= 0 ? s.replace("\r\n", "\n").replace('\r', '\n') : s;
        if (norm.indexOf('\n') < 0) {
            if (pressed) { to.getCursorCapsMode(0); to.getCursorCapsMode(0); }
            to.commitText(norm, 1);
            return false;
        }
        int from = 0;
        for (int nl; (nl = norm.indexOf('\n', from)) >= 0; from = nl + 1) {
            if (nl > from) {
                if (pressed) { pressed = false; to.getCursorCapsMode(0); to.getCursorCapsMode(0); }
                to.commitText(norm.substring(from, nl), 1);
            }
            to.sendKeyEvent(Keys.event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0));
            to.sendKeyEvent(Keys.event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0));
            pressed = true;
        }
        if (from < norm.length()) {
            if (pressed) { to.getCursorCapsMode(0); to.getCursorCapsMode(0); }
            to.commitText(norm.substring(from), 1);
            pressed = false;
        }
        return pressed;
    }

    private void start(InputConnection now, EditorInfo was) {
        try {
            EditorInfo e = Keys.unwrap(ime.getCurrentInputConnection()) == now ? open(now, was) : null;
            if (e != null) Keys.start(ime, line, e, true);
        } catch (Throwable x) { Log.e(Start.TAG, "terminal", x); }
    }
    /** A new line for this terminal, and what to say of it. Null: the user does not want it. */
    private EditorInfo open(InputConnection now, EditorInfo was) {
        Map<String, String> set = Settings.read(ime);
        String how = set.getOrDefault("term", "0");
        if (how.equals("0")) return null;
        EditorInfo e = Emoji.copy(was);
        // a web page's field that does not ask for it is where Gboard suggests and never corrects by itself
        e.inputType = InputType.TYPE_CLASS_TEXT | (how.equals("2") ? InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT : InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT);
        // Enter is the key and not "done", and never open a fullscreen extract box over Moonlight in landscape
        e.imeOptions |= EditorInfo.IME_FLAG_NO_ENTER_ACTION | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
        // a password for sudo or ssh must not become a word Gboard knows; it has no microphone then, so the user may choose
        if (!"1".equals(set.get("mic"))) e.imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        e.initialSelStart = e.initialSelEnd = a = b = 0;
        line = new Line(deck, now, this::told, !isTermPackage(set, was) && isRemotePackage(set, was));
        // a tap in the terminal, also on its own keys like Tab: from then on nobody knows what stands before the cursor
        ime.getWindow().getWindow().addFlags(WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        return e;
    }
    /** A tap beside the keyboard. */
    void outside() { if (line != null) line.forget(); }

    /** The keyboard has to know where the cursor is, and which word it is still building. */
    private void told() {
        if (telling) return;
        telling = true;
        deck.post(() -> {
            telling = false;
            Line l = line;
            if (l == null || Keys.unwrap(ime.getCurrentInputConnection()) != l) return;
            int[] n = l.places();
            ime.onUpdateSelection(a, b, n[0], n[1], n[2], n[3]);
            a = n[0];
            b = n[1];
        });
    }

    /** The text field the keyboard sees. It may ask from any thread. */
    static final class Line extends BaseInputConnection {
        private static final int MOST = 2000;
        final InputConnection real;
        final boolean moonlight;
        private final View view;
        private final Runnable told;
        private volatile boolean closed;
        /** What the terminal has. */
        private String sent = "";
        private int at, depth;
        /** What stood in the line before ours: nothing after an Enter, null when we can not know. */
        private String older;
        /** Several lines that went in as one paste, when nothing stood before them. What is typed after them is in [sent]. */
        private String pasted;
        /** A key is on its way to the terminal. */
        private boolean pressed;

        Line(View v, InputConnection real, Runnable told) { this(v, real, told, false); }
        Line(View v, InputConnection real, Runnable told, boolean moonlight) { super(v, true); this.view = v; this.real = real; this.told = told; this.moonlight = moonlight; }

        // everything the keyboard does is between these two, often several things at once
        @Override public synchronized boolean beginBatchEdit() { depth++; return true; }
        @Override public synchronized boolean endBatchEdit() {
            if (depth > 0 && --depth == 0) send();
            return depth > 0;
        }

        private void send() {
            Editable t = getEditable();
            String now = t.toString();
            int to = Math.max(0, Selection.getSelectionEnd(t)), from = 0, end = 0, most = Math.min(sent.length(), now.length());
            while (from < most && sent.charAt(from) == now.charAt(from)) from++;
            if (from > 0 && Character.isHighSurrogate(sent.charAt(from - 1))) from--;
            while (end < most - from && sent.charAt(sent.length() - 1 - end) == now.charAt(now.length() - 1 - end)) end++;
            if (end > 0 && Character.isLowSurrogate(now.charAt(now.length() - end))) end--;
            int old = sent.length() - end, fresh = now.length() - end;
            if (from < old || from < fresh) {
                // what stands between the change and the cursor is written again, that needs no arrows
                if (at > old) { fresh += at - old; old = at; }
                move(sent, at, old);
                int gone = sent.codePointCount(from, old);
                String added = now.substring(from, fresh);
                if (moonlight) {
                    erase(gone);
                    write(added);
                } else write(rubOut(gone) + added);
                at = fresh;
            }
            move(now, at, to);
            sent = now;
            at = to;
            if (now.indexOf('\n') >= 0 || now.indexOf('\r') >= 0 || now.length() > MOST) { forget(); if (now.endsWith("\n") && !now.endsWith("\\\n")) older = ""; } else told.run();
        }
        private void move(String s, int from, int to) {
            int n = s.codePointCount(Math.min(from, to), Math.max(from, to));
            for (int i = 0; i < n; i++) key(to < from ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT);
        }
        private void key(int code) {
            press(Keys.event(KeyEvent.ACTION_DOWN, code, 0));
            press(Keys.event(KeyEvent.ACTION_UP, code, 0));
        }
        private void erase(int n) { for (int i = 0; i < n; i++) key(KeyEvent.KEYCODE_DEL); }
        /** Termux writes text at once, but a key goes through Android's queue first, and so do the backspaces it makes of deleteSurroundingText: the text after them would be faster.
         *  So a backspace is sent as the letter it is for a terminal, in one piece with the text. */
        private static String rubOut(int n) { return "\u007f".repeat(n); }
        private boolean press(KeyEvent e) { pressed = true; return real.sendKeyEvent(e); }
        private void write(String s) {
            if (s.isEmpty()) return;
            if (moonlight) { pressed = writeText(real, s, pressed); return; }
            // after the first answer the key is in the queue, after the second one it is through
            if (pressed) { pressed = false; real.getCursorCapsMode(0); real.getCursorCapsMode(0); }
            real.commitText(s, 1);
        }

        /** What stands in the terminal stays there, but is no longer ours to change. */
        synchronized void forget() {
            Editable t = getEditable();
            removeComposingSpans(t);
            t.clear();
            sent = "";
            at = 0;
            older = pasted = null;
            told.run();
        }
        /** After Enter the line is empty, but not after a backslash: that one goes on. */
        private void entered() { boolean on = sent.endsWith("\\"); forget(); if (!on) older = ""; }
        /** All that stands in the line, null when we can not know. The keyboard starts with an empty one. */
        synchronized String take() {
            String s = older == null ? null : older + sent;
            boolean end = at == sent.length();
            forget();
            if (end) older = s;
            return s;
        }
        synchronized boolean empty() { return "".equals(older) && sent.isEmpty(); }
        synchronized void pasted(String s) { pasted = s; }
        /** The paste and what was typed after it, null when there was none. */
        synchronized String whole() { return pasted == null ? null : pasted + sent; }
        synchronized void wipe() { forget(); if (!moonlight) write(WIPE); older = ""; }
        synchronized int[] places() {
            Editable t = getEditable();
            return new int[] { Math.max(0, Selection.getSelectionStart(t)), Math.max(0, Selection.getSelectionEnd(t)), getComposingSpanStart(t), getComposingSpanEnd(t) };
        }

        @Override public synchronized boolean commitText(CharSequence s, int cursor) { beginBatchEdit(); super.commitText(s, cursor); endBatchEdit(); return true; }
        @Override public synchronized boolean setComposingText(CharSequence s, int cursor) { beginBatchEdit(); super.setComposingText(s, cursor); endBatchEdit(); return true; }
        @Override public synchronized boolean setSelection(int from, int to) { beginBatchEdit(); super.setSelection(from, to); endBatchEdit(); return true; }
        @Override public synchronized boolean deleteSurroundingText(int before, int after) {
            Editable t = getEditable();
            int a = Math.max(0, Selection.getSelectionStart(t)), b = Math.max(0, Selection.getSelectionEnd(t));
            int selMin = Math.min(a, b), selMax = Math.max(a, b);
            int moreBefore = Math.max(0, before - selMin);
            int moreAfter = Math.max(0, after - (t.length() - selMax));
            beginBatchEdit(); super.deleteSurroundingText(before, after); endBatchEdit();
            // what was there before/after us
            if (moreBefore > 0) {
                if (moonlight) erase(moreBefore); else write(rubOut(moreBefore));
                if (!"".equals(older)) older = pasted = null;
            }
            if (moreAfter > 0) {
                for (int i = 0; i < moreAfter; i++) key(KeyEvent.KEYCODE_FORWARD_DEL);
            }
            return true;
        }
        @Override public synchronized boolean deleteSurroundingTextInCodePoints(int before, int after) {
            Editable t = getEditable();
            String s = t.toString();
            int a = Math.max(0, Selection.getSelectionStart(t)), b = Math.max(0, Selection.getSelectionEnd(t));
            int selMin = Math.min(a, b), selMax = Math.max(a, b);
            int moreBefore = Math.max(0, before - s.codePointCount(0, selMin));
            int moreAfter = Math.max(0, after - s.codePointCount(selMax, s.length()));
            beginBatchEdit(); super.deleteSurroundingTextInCodePoints(before, after); endBatchEdit();
            if (moreBefore > 0) {
                if (moonlight) erase(moreBefore); else write(rubOut(moreBefore));
                if (!"".equals(older)) older = pasted = null;
            }
            if (moreAfter > 0) {
                for (int i = 0; i < moreAfter; i++) key(KeyEvent.KEYCODE_FORWARD_DEL);
            }
            return true;
        }
        @Override public synchronized boolean sendKeyEvent(KeyEvent e) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && !KeyEvent.isModifierKey(e.getKeyCode())) {
                int cursor = Math.max(0, Selection.getSelectionEnd(getEditable()));
                boolean plain = !e.isCtrlPressed() && !e.isAltPressed() && !e.isMetaPressed();
                if (e.getKeyCode() == KeyEvent.KEYCODE_DEL && plain) {
                    if (cursor > 0) return deleteSurroundingTextInCodePoints(1, 0);
                    if (sent.isEmpty() && ("".equals(older) || older == null)) return press(e);
                }
                if (e.getKeyCode() == KeyEvent.KEYCODE_ENTER && plain && !e.isShiftPressed()) entered();
                else if (!sent.isEmpty() || older != null) forget();
            }
            return press(e);
        }
        @Override public boolean performEditorAction(int id) { entered(); key(KeyEvent.KEYCODE_ENTER); return true; }
        /** Gboard's chip with what was just copied comes here too. */
        @Override public synchronized boolean performContextMenuAction(int id) {
            forget();
            if (id != android.R.id.paste && id != android.R.id.pasteAsPlainText) return real.performContextMenuAction(id);
            if (moonlight) return pasteClipboard();
            paste(real);
            return pressed = true;
        }
        private boolean pasteClipboard() {
            try {
                ClipboardManager cm = view.getContext().getSystemService(ClipboardManager.class);
                ClipData clip = cm == null ? null : cm.getPrimaryClip();
                if (clip == null || clip.getItemCount() == 0) return false;
                StringBuilder all = new StringBuilder();
                for (int i = 0; i < clip.getItemCount(); i++) {
                    CharSequence t = clip.getItemAt(i).getText();
                    if (t != null && t.length() > 0) all.append(all.length() > 0 ? "\n" : "").append(t);
                }
                if (all.length() == 0) return false;
                String s = all.toString();
                pastePiece(s, 0);
                return true;
            } catch (Throwable x) { Log.e(Start.TAG, "paste", x); return false; }
        }
        @Override public void closeConnection() {
            closed = true;
            super.closeConnection();
        }
        private void pastePiece(String s, int from) {
            if (from >= s.length() || closed) return;
            if (from > 0 && view instanceof Deck && ((Deck) view).keys.app() != this) return;
            int end = Math.min(s.length(), from + 8_000);
            if (end < s.length() && Character.isHighSurrogate(s.charAt(end - 1)) && end > from + 1) end--;
            synchronized (this) {
                if (closed) return;
                write(s.substring(from, end));
            }
            if (end < s.length()) {
                int next = end;
                view.postDelayed(() -> pastePiece(s, next), 40);
            }
        }
    }
}
