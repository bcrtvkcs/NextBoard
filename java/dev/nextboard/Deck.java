package dev.nextboard;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Our pages. They cover the keyboard, and Gboard's own buttons open them: Clipboard, Text editing, and one more that we put into its toolbar for the computer keys.
 *  This view lies over the whole window of the keyboard and takes only the touches on its own parts. */
final class Deck extends FrameLayout {
    private static final int BAR = 44;
    /** The margin a view of Gboard had before us. Any number an app's own ids may have. */
    private static final int HAD = 0x7fffff01;

    final InputMethodService ime;
    final Keys keys;
    final Clips clips;
    final Editor editor;
    /** For all that reads, writes or measures much: the keyboard's own thread has to stay free. */
    final ExecutorService work = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), new ThreadPoolExecutor.DiscardPolicy());
    final Symbols symbols;
    final Styles styles;
    final Scan scan;
    private final Emoji emoji;
    final Terminal terminal;
    final SpaceCursor spaceCursor;
    private final Calc calc;
    final Fix fix;
    private final Back back;
    Gboard gboard;
    private LinearLayout page, tabs;
    private FrameLayout panel;
    /** In Gboard's toolbar; with a modifier on it is that one's name. */
    private KeysButton button;
    private Result result;
    final Again again;
    /** What our button in Gboard's bar is: one of the tools, by its name in English, or [FIRST]. */
    String bar = "Keys";
    static final String FIRST = "NextBoard", SMILES = "Emoji";
    /** On the first page: a tap on a tool puts it into the bar. */
    private boolean choosing;
    /** Tools of ours that Gboard's own buttons open too, and which of those the user has in its bar already. */
    private static final Map<String, String> SAME = Map.of("Clipboard", Gboard.CLIPBOARD, "Edit", Gboard.EDIT, "Scan", Gboard.SCAN, SMILES, Gboard.EMOJI);
    private Set<String> has = Set.of();
    private boolean words = true;
    private void inBar() { Set<String> now = gboard == null ? null : gboard.inBar(Set.copyOf(SAME.values())); if (now != null) has = now; }
    /** The one that would be there twice: the user is asked. */
    private String twice;
    /** Gboard's icons or suggestions while the result of a sum has their place. */
    private View under;
    /** In Gboard's menu: all our pages by name. */
    private TextView entry;
    /** Below Gboard's emoji. */
    private TextView more;
    private int open = -1;
    /** The phone is locked, and this page would show what is the user's own: clips, pictures, the app before. */
    private boolean closed;
    /** The page before this one. */
    int used = 2;
    private Rect place = new Rect();
    /** [key] a letter of the keyboard, [side] one like its delete key, [special] what is chosen or stands out, [accent] its enter key. */
    int base, text, dim, key, side, special, accent, onAccent;

    /** Persian stands beside the English, the other languages in lang/, by the English. */
    static String say(String en, String fa) { String l = Locale.getDefault().getLanguage(); return l.equals("fa") ? fa : l.equals("en") ? en : Words.in(l, en); }

    private static Deck last;
    static boolean attach(InputMethodService ime) {
        try {
            if (ime.getWindow() == null || ime.getWindow().getWindow() == null) return false;
            // Android makes the keyboard anew now and then: the one before must not save what is copied a second time
            if (last != null) {
                Deck old = last;
                last = null;
                if (old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
                old.clips.end();
                old.work.shutdown();
            }
            Deck d = last = new Deck(ime);
            d.add();
            d.watchTouches();
            Log.i(Start.TAG, "in, build " + Build.ID);
            return true;
        } catch (Throwable e) { Log.e(Start.TAG, "attach", e); return false; }
    }

    static Deck of(InputMethodService ime) { return last != null && last.ime == ime ? last : null; }

    private Deck(InputMethodService ime) {
        super(ime);
        this.ime = ime;
        keys = new Keys(this);
        clips = new Clips(this);
        editor = new Editor(this);
        symbols = new Symbols(this);
        styles = new Styles(this);
        scan = new Scan(this);
        emoji = new Emoji(ime);
        terminal = new Terminal(this);
        spaceCursor = new SpaceCursor(this);
        again = new Again(this);
        calc = new Calc(this);
        fix = new Fix(this);
        back = new Back(ime, this::goBack);
        try {
            File f = new File(ime.getFilesDir(), "nextboard.bar");
            if (f.exists()) for (String l : Files.readAllLines(f.toPath())) if (page(l) >= 0 || l.equals(SMILES)) bar = l;
        } catch (Exception e) { Log.e(Start.TAG, "bar", e); }
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        colors(ime.getColor(night ? android.R.color.system_neutral1_900 : android.R.color.system_neutral1_50));
        build();
    }

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    // ---- our place in the keyboard's window

    void ensureAttached() {
        Window w = ime.getWindow() == null ? null : ime.getWindow().getWindow();
        if (w == null) return;
        if (getParent() == null) add();
        else if (w.getCallback() != touchProxy) watchTouches();
    }

    private void add() {
        Window w = ime.getWindow().getWindow();
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        setTranslationZ(dp(32));
        w.addContentView(this, new LayoutParams(-1, -1));
        watchTouches();
    }

    private final ViewTreeObserver.OnPreDrawListener follow = () -> {
        try { return follow(); } catch (Throwable e) { Log.e(Start.TAG, "follow", e); return true; }
    };
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        gboard = new Gboard(ime, getRootView());
        getViewTreeObserver().addOnPreDrawListener(follow);
    }

    /** When the phone is turned or its look changes, Android builds the keyboard's window anew, without us. */
    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(follow);
        spaceCursor.stop();
        editor.detach();
        hide(null);
        super.onDetachedFromWindow();
        Window w = ime.getWindow() == null ? null : ime.getWindow().getWindow();
        if (w == null) return;
        View decor = w.getDecorView();
        decor.post(() -> { if (last == this && getParent() == null) add(); });
    }

    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        keysSeen = null;
        keysPkg = null;
        if (v == VISIBLE) { postDelayed(this::matchColor, 300); postDelayed(this::again, 250); postDelayed(fix::back, 300); clips.back(); }
        else { fix.gone(); busy = false; cover.setVisibility(GONE); spaceCursor.stop(); show(-1); editor.detach(); keys.release(); result.show(null, null, null, null); emoji.back(); again.clear(); }
    }

    /** The keyboard went away in the middle of an edit: nothing is lost. */
    private void again() { if (isShown() && ime.isInputViewShown()) editor.attach(); }
    /** Of the keyboard, in the window. */
    Rect place() { return gboard == null ? null : gboard.place(); }

    /** Before every picture: stay where the keyboard is, also small, floating or turned. False: something moved, no picture before it is in its new place. */
    private boolean follow() {
        // Re-chain touch callback if another module replaced Window.Callback after us
        Window win = ime.getWindow() == null ? null : ime.getWindow().getWindow();
        if (win != null && win.getCallback() != touchProxy) watchTouches();
        // Stay above Gboard's floating keyboard container (which has elevation and may be added after us)
        if (getParent() instanceof ViewGroup) {
            ViewGroup p = (ViewGroup) getParent();
            if (p.getChildAt(p.getChildCount() - 1) != this) bringToFront();
        }
        hide(open >= 0 ? gboard.named("keyboard_holder") : null);
        Rect now = gboard.place();
        if (now == null) { if (open >= 0) show(-1); button.setVisibility(GONE); entry.setVisibility(GONE); return true; }
        editor.place(now);
        terminal.look();
        watchApp();
        boolean was = theirs;
        theirs = gboard.clipboardOpen();
        if (theirs && !was && open < 0 && !busy) { show(0); post(gboard::leaveClipboard); return false; }
        int[] me = new int[2];
        getLocationInWindow(me);
        now.offset(-me[0], -me[1]);
        if (!now.equals(place)) {
            place = now;
            LayoutParams p = new LayoutParams(now.width(), now.height());
            p.gravity = Gravity.TOP | Gravity.LEFT;
            p.leftMargin = now.left;
            p.topMargin = now.top;
            panel.setLayoutParams(p);
            // the keyboard may reach under Android's own bar at the bottom
            WindowInsets w = getRootWindowInsets();
            int free = getRootView().getHeight() - me[1] - (w == null ? 0 : w.getInsets(WindowInsets.Type.navigationBars()).bottom);
            page.setPadding(dp(4), 0, dp(4), Math.max(0, now.bottom - free) + dp(4));
        }
        if (emoji.on() && !busy) { if (gboard.menuOpen() || gboard.emojiOpen()) { waiting = false; removeCallbacks(emojiDone); } else if (!waiting) { waiting = true; postDelayed(emojiDone, 700); } }
        View off = gboard.menuOpen() && emoji.refused() ? gboard.emojiTile(true) : null;
        if (off != null) Gboard.light(off);
        menu(me);
        return toolbar(me) & emojiPage(me);
    }
    /** Gboard's own clipboard is there. It can come up past [touched], by a slow tap or with a second finger: then ours instead, and the letters below it. */
    private boolean theirs;
    private boolean waiting;
    private final Runnable emojiDone = this::emojiDone;
    private void emojiDone() { waiting = false; if (!busy && !gboard.menuOpen() && !gboard.emojiOpen()) emoji.back(); }

    private InputConnection keysSeen;
    private String keysPkg;
    private boolean keysShow = true;
    boolean keysShown() { return keysShow; }

    /** Check per-app PC keys visibility and auto-open once per input session. */
    void watchApp() {
        InputConnection now = Keys.unwrap(ime.getCurrentInputConnection());
        InputConnection raw = now instanceof Terminal.Line ? ((Terminal.Line) now).real : now;
        EditorInfo info = ime.getCurrentInputEditorInfo();
        String pkg = info == null ? null : info.packageName;
        if (raw == keysSeen && Objects.equals(pkg, keysPkg)) return;
        keysSeen = raw;
        keysPkg = pkg;
        Map<String, String> set = Settings.read(ime);
        String list = set.get("keys_apps");
        boolean has = list != null && !list.trim().isEmpty();
        boolean hit = has && Terminal.matches(pkg, list);
        keysShow = !"1".equals(set.get("keys_only")) || !has || hit;
        if (raw != null && "1".equals(set.get("keys_auto")) && hit && open < 0 && !editor.shown()) {
            post(() -> { if (isShown() && open < 0 && !editor.shown()) show(2); });
        }
    }

    /** Our button at the end of Gboard's, which move together for it. Also beside suggestions, so that nothing jumps while the user types. */
    private boolean toolbar(int[] me) {
        LinearLayout raw = open >= 0 ? null : gboard.strip();
        boolean show = raw != null && (keysShow || keys.meta() != 0 || keys.all());
        boolean sum = raw != null && result.has() && !gboard.menuOpen();
        button.setVisibility(show ? VISIBLE : GONE);
        result.setVisibility(sum ? VISIBLE : GONE);
        if (under != null && !(sum && under == raw)) under.setAlpha(1);
        under = sum ? raw : null;
        if (sum && raw.getAlpha() != 0) raw.setAlpha(0);
        if (raw == null) return true;
        LinearLayout strip = raw;
        if (words != (words = gboard.suggests()) && !words) post(this::inBar); // its buttons are back
        Rect r = Gboard.at(strip);
        boolean mirrored = strip.getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        View mic = gboard.named("key_pos_header_power_key");
        if (mic != null && mic != strip) {
            Rect m = Gboard.at(mic);
            if (!mirrored && m.left > r.left && m.left < r.right) r.right = m.left;
            else if (mirrored && m.right < r.right && m.right > r.left) r.left = m.right;
        }
        if (!show) {
            if (sum) put(result, r.left - me[0], r.top - me[1], r.width(), r.height());
            Integer had = (Integer) strip.getTag(HAD);
            if (had != null && strip.getPaddingEnd() != had) {
                strip.setPaddingRelative(strip.getPaddingStart(), strip.getPaddingTop(), had, strip.getPaddingBottom());
                return false;
            }
            return true;
        }
        Integer had = (Integer) strip.getTag(HAD);
        if (had == null) strip.setTag(HAD, had = strip.getPaddingEnd());
        float sx = Gboard.scaleX(strip);
        int hadPx = Math.round(had * sx);
        int avail = Math.max(0, r.width() - hadPx);
        int wide = Math.min(button.width(r.height()), Math.max(dp(20), avail / 2));
        put(button, mirrored ? r.left - me[0] + hadPx : r.right - me[0] - hadPx - wide, r.top - me[1], wide, r.height());
        if (sum) put(result, mirrored ? r.left - me[0] + hadPx + wide : r.left - me[0], r.top - me[1], Math.max(0, avail - wide), r.height());
        int pad = Math.min(had + Math.round(wide / sx), strip.getWidth() / 2);
        if (Math.abs(strip.getPaddingEnd() - pad) <= 1) return true;
        strip.setPaddingRelative(strip.getPaddingStart(), strip.getPaddingTop(), pad, strip.getPaddingBottom());
        return false;
    }

    /** One of ours over Gboard's, at this place in our own view. */
    private static void put(View v, int x, int y, int w, int h) {
        LayoutParams l = (LayoutParams) v.getLayoutParams();
        if (l.leftMargin == x && l.topMargin == y && l.width == w && l.height == h) return;
        l.leftMargin = x; l.topMargin = y; l.width = w; l.height = h;
        v.setLayoutParams(l);
    }

    /** One more button in Gboard's menu, on the free side of the dots below its pages. */
    private void menu(int[] me) {
        Rect r = open >= 0 || busy ? null : gboard.menuFoot();
        int w = r == null ? 0 : Math.min(dp(132), r.width() - dp(8));
        entry.setVisibility(w < dp(110) ? GONE : VISIBLE);
        if (w < dp(110)) return;
        put(entry, (r.left > place.left + me[0] + place.width() / 2 ? r.right - w : r.left) - me[0], r.top - me[1], w, r.height());
    }

    /** One more tab below Gboard's emoji, and one more key beside the space bar of its numbers. */
    private boolean emojiPage(int[] me) {
        View tabs = open >= 0 || busy ? null : gboard.emojiTabs();
        more.setVisibility(tabs == null ? GONE : VISIBLE);
        if (tabs == null) return true;
        MarginLayoutParams p = (MarginLayoutParams) tabs.getLayoutParams();
        Rect r = Gboard.at(tabs);
        View dot = gboard.numbersOpen() ? Gboard.after(tabs) : null;
        float sx = Gboard.scaleX(tabs);
        int wide = dot == null ? Math.round(dp(58) * sx) : Gboard.at(dot).width();
        int localWide = Math.round(wide / sx);
        Integer had = (Integer) tabs.getTag(HAD);
        if (had == null) tabs.setTag(HAD, had = p.rightMargin);
        if (Math.abs(p.rightMargin - had - localWide) > dp(2)) { // the keys share the row, so each change moves their width a little too
            p.rightMargin = had + localWide;
            tabs.setLayoutParams(p);
            return false;
        }
        int x = r.right - me[0] + Math.round(dp(5) * sx), y = r.top - me[1], w = Math.max(dp(20), wide - Math.round(dp(8) * sx)), h = r.height();
        // a key is drawn smaller than it is, by its padding
        if (dot != null) {
            float sy = Gboard.scaleY(dot);
            int pl = Math.round(dot.getPaddingLeft() * sx), pr = Math.round(dot.getPaddingRight() * sx), pt = Math.round(dot.getPaddingTop() * sy), pb = Math.round(dot.getPaddingBottom() * sy);
            x += pl - Math.round(dp(5) * sx); y += pt; w = Math.max(dp(20), wide - pl - pr); h = Math.max(dp(20), h - pt - pb);
        }
        LayoutParams l = (LayoutParams) more.getLayoutParams();
        if (l.width != w || l.height != h) more.setBackground(face(key, dot == null ? 21 : 8));
        put(more, x, y, w, h);
        return true;
    }

    // ---- Gboard's own buttons

    private Window.Callback touchProxy;
    /** Every touch in the keyboard's window goes by here before anyone gets it. */
    private void watchTouches() {
        Window w = ime.getWindow().getWindow();
        Window.Callback real = w.getCallback();
        if (real == touchProxy && touchProxy != null) return;
        touchProxy = (Window.Callback) Proxy.newProxyInstance(Deck.class.getClassLoader(), new Class<?>[] { Window.Callback.class }, (me, m, a) -> {
            MotionEvent synth = null;
            if (m.getName().equals("dispatchTouchEvent")) try {
                MotionEvent orig = (MotionEvent) a[0];
                MotionEvent out = touched(orig);
                if (out == null) return true;
                if (out != orig) synth = out;
                a = new Object[] { out };
            } catch (Throwable e) { Log.e(Start.TAG, "touch", e); }
            try { return m.invoke(real, a); } catch (InvocationTargetException e) { throw e.getCause(); }
            finally { if (synth != null) synth.recycle(); }
        });
        w.setCallback(touchProxy);
    }
    private Runnable tapped;
    private float downX, downY;
    /** A short tap on one of the buttons we take over ends for Gboard as no tap. A long one, to move the button, stays Gboard's. */
    MotionEvent touched(MotionEvent e) {
        MotionEvent sc = spaceCursor.onTouch(e, gboard, open < 0 && !busy && !editor.shown());
        if (sc != e) { tapped = null; again.clear(); return sc; }
        int x = (int) e.getX(), y = (int) e.getY();
        if (open < 0 && !busy && gboard != null) again.touched(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_OUTSIDE: terminal.outside(); keys.nothing(); break;
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY();
                tapped = open >= 0 || gboard == null || result.isShown() && on(result, x, y) ? null
                    : gboard.hit(Gboard.CLIPBOARD, x, y) ? () -> openFromGboard(0)
                    : gboard.hit(Gboard.EDIT, x, y) ? () -> openFromGboard(1)
                    : gboard.hit(Gboard.SCAN, x, y) ? () -> openFromGboard(SCAN)
                    : emoji.refused() && on(gboard.emojiTile(true), x, y) ? this::pictureThenEmoji : null;
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > dp(12)) tapped = null;
                break;
            case MotionEvent.ACTION_UP:
                result.typed();
                Runnable go = tapped;
                tapped = null;
                if (go == null || e.getEventTime() - e.getDownTime() > ViewConfiguration.getLongPressTimeout()) break;
                post(go);
                MotionEvent no = MotionEvent.obtain(e);
                no.setAction(MotionEvent.ACTION_CANCEL);
                return no;
            case MotionEvent.ACTION_POINTER_DOWN: case MotionEvent.ACTION_CANCEL: tapped = null;
        }
        return e;
    }
    private static boolean on(View v, int x, int y) { return v != null && Gboard.at(v).contains(x, y); }
    private void openFromGboard(int n) {
        tick(this);
        show(n);
        if (gboard.menuOpen()) gboard.tapMenu(); // below our page, so that ABC goes to the letters
    }

    /** On the way to the emoji. Below what we show meanwhile Gboard builds its keyboard anew, opens its menu and then the emoji. */
    private boolean busy;
    private ImageView cover;
    private void pictureThenEmoji() {
        tick(this);
        Rect r = new Rect(place);
        int[] me = new int[2];
        getLocationInWindow(me);
        Bitmap b = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888);
        Rect from = new Rect(r);
        from.offset(me[0], me[1]);
        PixelCopy.request(ime.getWindow().getWindow(), from, b, done -> {
            if (done == PixelCopy.SUCCESS) {
                LayoutParams p = new LayoutParams(r.width(), r.height());
                p.leftMargin = r.left; p.topMargin = r.top;
                cover.setLayoutParams(p);
                cover.setImageBitmap(b);
                cover.setVisibility(VISIBLE);
            }
            post(this::openEmoji);
        }, getHandler());
    }
    private void openEmoji() {
        if (busy) return;
        busy = true;
        if (emoji.refused()) emoji.allow();
        long end = SystemClock.uptimeMillis() + 2500;
        postDelayed(() -> toEmoji(end, 0), 60);
    }
    /** [wait]: when it may tap again, each tap needs its time. */
    private void toEmoji(long end, long wait) {
        if (!busy) return;
        long now = SystemClock.uptimeMillis();
        if (gboard.emojiOpen() || now > end) {
            busy = false;
            cover.setVisibility(GONE);
            cover.setImageBitmap(null);
            show(-1);
            return;
        }
        View tile = now < wait ? null : gboard.emojiTile(false);
        if (tile != null) { gboard.tap(tile); wait = now + 600; }
        else if (now >= wait && !gboard.menuOpen()) { gboard.tapMenu(); wait = now + 150; }
        long next = wait;
        postDelayed(() -> toEmoji(end, next), 40);
    }
    /** From the symbols to Gboard's emoji or its letters. */
    void leaveSymbols(boolean toEmoji) {
        if (toEmoji && !gboard.emojiOpen()) { openEmoji(); return; }
        if (!toEmoji && gboard.tapLetters()) { postDelayed(() -> show(-1), 120); return; }
        show(-1);
    }

    // ---- colors

    /** Gboard's keys while a page of ours is open: only its background stays, a color, colors that flow or a picture, and our page has it too. */
    private View hidden;
    private void hide(View keys) {
        if (hidden != null && hidden != keys) hidden.setAlpha(1);
        hidden = keys;
        if (keys != null && keys.getAlpha() != 0) keys.setAlpha(0);
    }

    /** Take the keyboard's own colors, whatever theme it has. */
    private void matchColor() {
        Rect r = gboard == null || open >= 0 || !isShown() ? null : gboard.place();
        if (r == null) return;
        inBar();
        Bitmap one = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(ime.getWindow().getWindow(), new Rect(r.left + 2, r.top + dp(3), r.left + 3, r.top + dp(3) + 1), one, done -> {
                int c = one.getPixel(0, 0);
                if (done == PixelCopy.SUCCESS && Color.alpha(c) == 255 && colors(c)) build();
            }, getHandler());
        } catch (IllegalArgumentException e) { Log.w(Start.TAG, "color", e); } // no surface at this moment
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t), Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t), Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
    /** False: all of them are as they were. */
    boolean colors(int background) {
        int letter = gboard == null ? 0 : gboard.fill("key_pos_space"), delete = gboard == null ? 0 : gboard.fill("key_pos_del"), enter = gboard == null ? 0 : gboard.fill("key_pos_ime_action");
        if (background == base && letter == 0) return false; // its emoji or digits only: no letters to learn from
        int[] was = { base, text, key, side, accent };
        base = background;
        boolean dark = Color.luminance(base) < 0.4f;
        text = getContext().getColor(dark ? android.R.color.system_neutral1_100 : android.R.color.system_neutral1_900);
        dim = mix(base, text, 0.65f);
        // some themes have keys without a face, and an enter key like the others
        key = Color.alpha(letter) == 0 || letter == base ? mix(base, dark ? Color.WHITE : Color.BLACK, 0.09f) : letter;
        side = Color.alpha(delete) == 0 || delete == base ? key : delete;
        accent = Color.alpha(enter) < 255 || enter == base || enter == letter || enter == delete ? getContext().getColor(dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600) : enter;
        onAccent = getContext().getColor(Color.luminance(accent) > 0.35f ? android.R.color.system_accent1_900 : android.R.color.system_accent1_0);
        special = accent & 0xffffff | 0x38000000;
        return !Arrays.equals(was, new int[] { base, text, key, side, accent });
    }

    // ---- our pages

    private static final String[][] PAGES = { { "Clipboard", "کلیپ‌بورد", Sign.CLIPBOARD }, { "Edit", "ویرایش", Sign.EDIT }, { "Keys", "کلیدها", Sign.KEYS }, { "Symbols", "نمادها", Sign.HEART }, { "Fonts", "فونت‌ها", Sign.FONTS }, { "Scan", "اسکن", Sign.SCAN }, { "Calculator", "ماشین‌حساب", Sign.CALC }, { "Fix it", "اصلاح متن", Sign.FIX } };
    static final int SYMBOLS = 3;
    /** No page of its own: a line to type into, above the keyboard. */
    static final int FONTS = 4;
    static final int SCAN = 5, CALC = 6, FIX = 7;
    /** All of them by name. It has no icon among the others. */
    static final int ALL = 8;

    /** All views, in the colors of now. */
    private void build() {
        removeAllViews();
        panel = new FrameLayout(getContext());
        panel.setClickable(true); // nothing of the keyboard below gets a touch
        page = new LinearLayout(getContext());
        page.setOrientation(LinearLayout.VERTICAL);
        tabs = new LinearLayout(getContext());
        page.addView(tabs, new LinearLayout.LayoutParams(-1, dp(BAR)));
        panel.addView(page, new LayoutParams(-1, -1));
        addView(panel, new LayoutParams(0, 0));
        button = new KeysButton(this);
        addView(button, new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        button.setVisibility(GONE);
        result = new Result(this);
        addView(result, new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        result.setVisibility(GONE);
        entry = label("NextBoard", 14, text);
        entry.setCompoundDrawablesRelativeWithIntrinsicBounds(Sign.before(this, Sign.LOGO, text, 22), null, null, null);
        entry.setPadding(dp(15), 0, dp(15), 0);
        entry.setBackground(face(key, 22));
        entry.setOnClickListener(v -> openFromGboard(ALL));
        entry.setVisibility(GONE);
        addView(entry, new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        more = label(Sign.HEART, 20, text);
        more.setBackground(face(key, 21));
        more.setContentDescription(say("Symbols", "نمادها"));
        more.setOnClickListener(v -> { tick(v); show(SYMBOLS); });
        more.setVisibility(GONE);
        addView(more, new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        cover = new ImageView(getContext());
        cover.setClickable(true);
        cover.setVisibility(GONE);
        addView(cover, new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        place = new Rect();
        int now = open;
        open = -2;
        show(now);
    }

    /** Open a page, -1 for the keyboard itself. */
    void show(int n) {
        if (n == open) return;
        if (n >= 0) spaceCursor.stop();
        Log.i(Start.TAG, "page " + n);
        open = n;
        closed = (n == 0 || n == SCAN || n == FIX) && clips.lock.closed.getAsBoolean();
        choosing = false;
        twice = null;
        if (n == ALL) inBar();
        if (n >= 0 && n != ALL) used = n;
        if (page.getChildCount() > 1) page.removeViewAt(1);
        panel.setVisibility(n < 0 ? GONE : VISIBLE);
        tabs.setVisibility(n == SYMBOLS ? GONE : VISIBLE); // it has its own
        if (n >= 0) page.addView(closed ? label(say("Unlock the phone first", "اول قفل گوشی را باز کنید"), 15, dim) : n == 0 ? clips.page() : n == 1 ? keys.editPage() : n == 2 ? keys.keysPage() : n == SCAN ? scan.page() : n == CALC ? calc.page() : n == FIX ? fix.page() : n == ALL ? allPages() : symbols.page(), new LinearLayout.LayoutParams(-1, 0, 1));
        refreshBar();
        changed();
    }
    private void go(int n) { if (n != FONTS) { show(n); return; } int from = open; show(-1); editor.search(FONTS, from); }
    /** The first page: what was copied last, and all pages by name. */
    private View allPages() {
        LinearLayout all = new LinearLayout(getContext());
        all.setOrientation(LinearLayout.VERTICAL);
        Rect r = place();
        boolean high = r != null && r.height() > dp(230);
        if (twice != null) {
            LinearLayout ask = new LinearLayout(getContext());
            ask.setPadding(dp(8), 0, 0, 0);
            TextView t = label(say("Gboard has %s in the bar already. Add it again?", "Gboard خودش «%s» را در نوار دارد. باز هم اضافه شود؟").replace("%s", name(twice)), 13, text);
            t.setSingleLine(false);
            t.setMaxLines(2);
            t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            ask.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
            tab(ask, say("No", "نه"), key, text, () -> { twice = null; choose(true); });
            tab(ask, say("Add", "اضافه شود"), accent, onAccent, () -> bar(twice));
            all.addView(ask, new LinearLayout.LayoutParams(-1, dp(high ? 56 : 36)));
        } else if (choosing) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(high ? 50 : 34));
            p.setMargins(dp(3), 0, dp(3), dp(high ? 6 : 2));
            boolean on = bar.equals(FIRST);
            TextView t = label(say("NextBoard, this page", "NextBoard، همین صفحه"), 14, on ? onAccent : text);
            t.setBackground(face(on ? accent : key, 14));
            t.setSelected(on);
            t.setOnClickListener(v -> { tick(v); bar(FIRST); });
            all.addView(t, p);
        } else if (high && !clips.lock.closed.getAsBoolean()) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(56));
            p.setMargins(-dp(5), 0, -dp(5), 0); // the row has room at its ends, and is to begin where the tiles do
            all.addView(clips.results(), p);
            clips.find("");
        }
        int half = (PAGES.length + 2) / 2;
        for (int i = 0; i <= PAGES.length; i += half) {
            LinearLayout row = new LinearLayout(getContext());
            for (int n = i; n < Math.min(i + half, PAGES.length + 1); n++) {
                String tool = n < PAGES.length ? PAGES[n][0] : SMILES; // Gboard's own, also where the app says no to it
                boolean on = choosing && bar.equals(tool);
                LinearLayout t = new LinearLayout(getContext());
                t.setOrientation(LinearLayout.VERTICAL);
                t.setGravity(Gravity.CENTER);
                View icon = new View(getContext());
                icon.setBackground(Sign.before(this, sign(tool), on ? onAccent : text, 28));
                LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(dp(28), dp(28));
                at.bottomMargin = dp(5);
                t.addView(icon, at);
                // smaller where the name is a long one
                TextView says = label(name(tool), 13, on ? onAccent : text);
                says.setSingleLine(false);
                says.setMaxLines(1);
                says.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
                says.setPadding(dp(3), 0, dp(3), 0);
                t.addView(says, new LinearLayout.LayoutParams(-1, dp(19)));
                t.setBackground(face(on ? accent : key, 14));
                t.setContentDescription(name(tool));
                t.setSelected(on);
                t.setOnClickListener(v -> { tick(v); if (choosing) pick(tool); else open(tool); });
                t.setOnLongClickListener(v -> { pick(tool); return true; });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
                p.setMargins(dp(3), dp(3), dp(3), dp(3));
                row.addView(t, p);
            }
            all.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        return all;
    }
    private static int page(String tool) { for (int i = 0; i < PAGES.length; i++) if (PAGES[i][0].equals(tool)) return i; return tool.equals(FIRST) ? ALL : -1; }
    static String name(String tool) { int n = page(tool); return n == ALL ? FIRST : n < 0 ? say("Emoji", "ایموجی") : say(PAGES[n][0], PAGES[n][1]); }
    static String sign(String tool) { int n = page(tool); return n == ALL ? Sign.LOGO : n < 0 ? Sign.SMILE : PAGES[n][2]; }
    void open(String tool) {
        int n = page(tool);
        if (n >= 0) go(n); else if (open >= 0) leaveSymbols(true); else pictureThenEmoji();
    }
    private void pick(String tool) {
        if (bar.equals(tool) || !has.contains(SAME.getOrDefault(tool, ""))) { bar(tool); return; }
        twice = tool;
        choose(true);
    }
    /** From now on this is what stands in Gboard's bar. */
    private void bar(String tool) {
        bar = tool;
        twice = null;
        work.execute(() -> { try { Files.write(new File(ime.getFilesDir(), "nextboard.bar").toPath(), List.of(tool)); } catch (Exception e) { Log.e(Start.TAG, "bar", e); } });
        choose(true);
    }
    private void choose(boolean on) {
        choosing = on;
        page.removeViewAt(1);
        page.addView(allPages(), new LinearLayout.LayoutParams(-1, 0, 1));
        refreshBar();
    }
    boolean isOpen(int n) { return open == n && !closed; }
    /** Where our page begins on the screen. */
    int top() { int[] p = new int[2]; panel.getLocationOnScreen(p); return p[1]; }
    /** A page of ours or a text above the keyboard came or went. */
    void changed() { back.listen(open >= 0 || editor.shown()); }
    boolean goBack() {
        if (editor.shown()) return editor.back();
        if (open < 0) return false;
        if (choosing) { boolean asked = twice != null; twice = null; choose(asked); return true; }
        if (open == 0 && clips.stop() || open == SCAN && scan.stop()) return true;
        show(-1);
        return true;
    }

    void refreshBar() {
        button.refresh();
        tabs.removeAllViews();
        tabs.setLayoutDirection(LAYOUT_DIRECTION_INHERIT);
        if (open == 0 && clips.selecting()) { clips.bar(tabs); return; }
        if (open == SCAN && scan.away()) { scan.bar(tabs); return; }
        // the same way round in every language: a switch with one icon for each page, and the letters where the thumb is
        tabs.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        boolean left = "1".equals(Settings.read(ime).get("left"));
        if (left) tab(tabs, "ABC", 0, text, () -> show(-1));
        else home(tabs);
        if (open == ALL) {
            TextView t = label(choosing ? say("Beside the microphone", "کنار میکروفون") : FIRST, 16, text);
            t.setGravity(Gravity.CENTER_VERTICAL | (left ? Gravity.RIGHT : Gravity.LEFT));
            t.setPadding(dp(4), 0, dp(4), 0);
            tabs.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
            if (choosing) { tab(tabs, say("Done", "تمام"), accent, onAccent, () -> { twice = null; choose(false); }); return; }
            name(tab(tabs, Sign.PENCIL, 0, text, () -> choose(true)), say("Change the icon in the bar", "تغییر آیکون نوار"));
            end(left);
            return;
        }
        LinearLayout pages = new LinearLayout(getContext());
        for (int i = 0; i < PAGES.length; i++) {
            int n = i;
            TextView t = tab(pages, PAGES[i][2], open == i ? accent : 0, open == i ? onAccent : text, () -> go(n));
            name(t, say(PAGES[i][0], PAGES[i][1]));
            t.setSelected(open == i);
            t.setPadding(0, 0, 0, 0);
            t.setTextSize(17);
            t.setMinWidth(dp(32));
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) t.getLayoutParams();
            p.weight = 1;
            p.setMargins(dp(2), dp(3), dp(2), dp(3));
        }
        HorizontalScrollView h = new HorizontalScrollView(getContext()); // on a small keyboard, or beside modifiers
        View now = open >= 0 && open < pages.getChildCount() ? pages.getChildAt(open) : null;
        if (now != null) h.addOnLayoutChangeListener((v, a, b, c, d, e, f, g, i) -> now.requestRectangleOnScreen(new Rect(0, 0, now.getWidth(), now.getHeight()), true));
        h.setHorizontalScrollBarEnabled(false);
        h.setFillViewport(true);
        h.addView(pages);
        h.setBackground(face(key, 18));
        h.setClipToOutline(true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        p.setMargins(dp(2), dp(4), dp(2), dp(4));
        tabs.addView(h, p);
        end(left);
    }
    /** To the first page, across from the letters. */
    private void home(LinearLayout to) { name(tab(to, Sign.LOGO, 0, text, () -> show(ALL)), "NextBoard"); }
    private void end(boolean left) {
        for (int m : Keys.MODIFIERS) if ((keys.meta() & m) != 0) tab(tabs, Keys.name(m), special, text, () -> keys.drop(m));
        if (keys.all()) tab(tabs, say("All", "همه"), special, text, keys::nothing);
        if (left) home(tabs); else tab(tabs, "ABC", 0, text, () -> show(-1));
    }
    TextView tab(LinearLayout to, String label, int fill, int color, Runnable go) {
        TextView t = label(label, 14, color);
        t.setPadding(dp(11), 0, dp(11), 0);
        t.setBackground(face(fill, 18));
        t.setOnClickListener(v -> { tick(v); go.run(); });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -1);
        p.setMargins(dp(2), dp(4), dp(2), dp(4));
        to.addView(t, p);
        return t;
    }

    // ---- parts the pages use

    /** Of an icon: for TalkBack, and shown while it is held. */
    static void name(View v, String s) { v.setContentDescription(s); v.setTooltipText(s); }

    TextView label(String s, float size, int color) {
        TextView t = Sign.icon(s) == null ? new TextView(getContext()) : new Sign(this, s, size, color, 0);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine();
        return t;
    }
    RippleDrawable face(int fill, float round) {
        GradientDrawable d = new GradientDrawable(), mask = new GradientDrawable();
        d.setColor(fill); d.setCornerRadius(dp(round));
        mask.setColor(Color.WHITE); mask.setCornerRadius(dp(round));
        return new RippleDrawable(ColorStateList.valueOf(text & 0xffffff | 0x33000000), d, mask);
    }
    static void tick(View v) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }
}
