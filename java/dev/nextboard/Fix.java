package dev.nextboard;

import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/** The page that puts a text right: Tidy on the phone, Fix and Cleaner by the AI the user chose, and the way through all versions. Of a selected part, of the whole field, or of the line typed in a terminal.
 *  A field that is empty or does not tell what stands in it: then it is the text copied last. That one is shown here, and goes into the field only by Paste. */
final class Fix {
    /** More than any message. What is longer could come back cut off. */
    private static final int MOST = 100_000;
    private final Deck deck;
    private Versions versions;
    /** The question on its way, and which button it was. */
    private Ai ai;
    private int asked;
    /** When, and in which app. */
    private long since;
    private String app;
    /** The keyboard went away from this page in the middle of a question, and what is to be done when it is back. */
    private boolean away;
    private Runnable late;
    TextView where, first, back, on;
    private final TextView[] go = new TextView[5];
    /** The text that is not in the field, and where it is shown. */
    private volatile Versions.Text held;
    private TextView loose;
    private View shelf;
    private String told = "";

    Fix(Deck d) { deck = d; }

    /** What stands in the field. */
    private static final class Field {
        final String before, marked, after, all;
        /** Not in the field, but the text that is held or was copied last. */
        boolean loose;
        Field(CharSequence b, CharSequence m, CharSequence a) { before = b.toString(); marked = m == null ? "" : m.toString(); after = a.toString(); all = before + marked + after; }
        String some() { return marked.isEmpty() ? all : marked; }
        String with(String s) { return marked.isEmpty() ? s : before + s + after; }
    }
    /** No text field: a terminal without suggestions, a game. What stands there is not ours to read, it could be a password. */
    private boolean mute() { EditorInfo e = deck.ime.getCurrentInputEditorInfo(); return e == null || (e.inputType & InputType.TYPE_MASK_CLASS) == 0; }
    /** Not on the main thread: the app may take its time. Null when it does not tell, or not all of it. */
    private Field field(InputConnection to) {
        if (!(to instanceof Terminal.Line) && mute()) return null;
        String pasted = to instanceof Terminal.Line ? ((Terminal.Line) to).whole() : null;
        return pasted == null ? read(to) : new Field(pasted, null, "");
    }
    private static Field read(InputConnection to) {
        CharSequence b = to.getTextBeforeCursor(MOST, 0), m = to.getSelectedText(0), a = to.getTextAfterCursor(MOST, 0);
        return b == null || a == null || b.length() >= MOST || a.length() >= MOST ? null : new Field(b, m, a);
    }
    /** What the page works on: the field, and when that has nothing for us the text that is held or was copied last. */
    private Field here(InputConnection to) {
        Field f = field(to);
        if (f != null && !f.some().trim().isEmpty()) return f;
        String s = held != null ? held.now().text : deck.clips.newest();
        if (s == null || s.trim().isEmpty()) return null;
        f = new Field(s, null, "");
        f.loose = true;
        return f;
    }
    /** One word in a terminal can be a password: that is neither sent nor kept. */
    private boolean word(InputConnection to, Field f) { return !f.loose && deck.keys.terminal(to) && f.all.trim().chars().noneMatch(Character::isWhitespace); }
    private Versions versions() { if (versions == null) versions = new Versions(new File(deck.ime.getFilesDir(), "nextboard.versions")); return versions; }

    // ---- the page

    View page() {
        told = "";
        held = null;
        LinearLayout p = deck.keys.page();
        first = button(Deck.say("Original", "متن اصلی"), () -> step(-Integer.MAX_VALUE));
        back = button("‹", () -> step(-1));
        on = button("›", () -> step(1));
        Deck.name(back, Deck.say("One version back", "یک نسخه قبل"));
        Deck.name(on, Deck.say("One version on", "یک نسخه بعد"));
        where = deck.label("", 14, deck.text);
        where.setSingleLine(false);
        where.setMaxLines(5);
        where.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        where.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        where.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout r = new LinearLayout(deck.getContext()), big = new LinearLayout(deck.getContext());
        add(r, first, 3); add(r, where, 5); add(r, back, 1.4f); add(r, on, 1.4f);
        p.addView(r, new LinearLayout.LayoutParams(-1, 0, 2));
        LinearLayout s = new LinearLayout(deck.getContext());
        ScrollView all = new ScrollView(deck.getContext());
        all.setBackground(deck.face(deck.side, 12));
        loose = deck.label("", 13, deck.text);
        loose.setSingleLine(false);
        loose.setGravity(Gravity.START);
        loose.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        loose.setPadding(deck.dp(12), deck.dp(8), deck.dp(12), deck.dp(8));
        all.addView(loose);
        TextView paste = button(Deck.say("Paste", "چسباندن"), this::paste);
        paste.setBackground(deck.face(deck.accent, 12));
        paste.setTextColor(deck.onAccent);
        add(s, all, 8); add(s, paste, 2.8f);
        p.addView(shelf = s, new LinearLayout.LayoutParams(-1, 0, 2.4f));
        shelf.setVisibility(View.GONE);
        View ais = ais();
        if (ais != null) p.addView(ais, new LinearLayout.LayoutParams(-1, 0, 1.5f));
        add(big, tool(Versions.TIDY, Deck.say("Spaces and lines", "فاصله‌ها و خط‌ها"), this::tidy), 1);
        add(big, tool(Versions.FIX, Deck.say("Mistakes only", "فقط غلط‌ها"), () -> ask(Versions.FIX)), 1);
        add(big, tool(Versions.CLEANER, Deck.say("Clearer, ready to send", "واضح‌تر، آمادهٔ ارسال"), () -> ask(Versions.CLEANER)), 1);
        p.addView(big, new LinearLayout.LayoutParams(-1, 0, 3));
        light();
        see(null);
        String no = closed();
        if (no != null) { tell(no); return p; }
        look();
        Runnable answer = late;
        away = false; late = null;
        if (answer != null) deck.post(answer);
        return p;
    }
    /** Whom it asks, when the user saved more than one. Null: there is nothing to choose. */
    private View ais() {
        TreeMap<Integer, Map<String, String>> all = Ai.all(deck.ime);
        if (all.size() < 2) return null;
        LinearLayout r = new LinearLayout(deck.getContext());
        for (int n : all.keySet()) {
            TextView t = button(all.get(n).getOrDefault("name", "" + n), () -> {
                Ai.use(deck.ime, n);
                choose(r, n);
                if (ai != null) { ask(asked); ask(asked); } // the first stops it, the second asks this one the same
            });
            t.setTag(n);
            t.setPadding(deck.dp(16), 0, deck.dp(16), 0);
            t.setMaxWidth(deck.dp(200));
            t.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -1);
            p.setMargins(deck.dp(3), deck.dp(3), deck.dp(3), deck.dp(3));
            r.addView(t, p);
        }
        int now = Ai.used(deck.ime, all);
        choose(r, now);
        HorizontalScrollView s = new HorizontalScrollView(deck.getContext());
        s.setHorizontalScrollBarEnabled(false);
        s.addView(r);
        View chosen = r.findViewWithTag(now);
        s.post(() -> s.requestChildFocus(r, chosen));
        return s;
    }
    private void choose(LinearLayout r, int n) {
        for (int i = 0; i < r.getChildCount(); i++) {
            TextView t = (TextView) r.getChildAt(i);
            boolean b = t.getTag().equals(n);
            t.setSelected(b);
            t.setBackground(deck.face(b ? deck.accent : deck.side, 12));
            t.setTextColor(b ? deck.onAccent : deck.text);
        }
    }
    /** Which text it is, and how far we are with it. */
    private void look() {
        InputConnection to = deck.keys.app();
        deck.work.execute(() -> {
            Field f = here(to);
            Versions.Text t = f == null ? null : versions().find(f.all);
            deck.post(() -> { show(f != null && f.loose ? f.all : null); if (told.isEmpty()) see(t); });
        });
    }
    /** Null: the text is in the field, there everybody sees it. */
    private void show(String s) {
        if (shelf == null) return;
        shelf.setVisibility(s == null ? View.GONE : View.VISIBLE);
        // shortcut: only the beginning, a very long text takes the main thread too long; do as Parts does when somebody asks for all of it
        loose.setText(s == null ? "" : s.length() > 3000 ? s.substring(0, 3000) + "…" : s);
    }
    private void paste() {
        InputConnection to = deck.keys.app();
        deck.work.execute(() -> {
            Field f = here(to);
            if (f != null && f.loose) deck.post(() -> { if (to != deck.keys.app()) return; deck.clips.put(f.all); tell(""); deck.postDelayed(this::look, 300); });
        });
    }
    private void add(LinearLayout row, View v, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, weight);
        p.setMargins(deck.dp(3), deck.dp(3), deck.dp(3), deck.dp(3));
        row.addView(v, p);
    }
    private TextView button(String s, Runnable r) {
        TextView t = deck.label(s, s.length() == 1 ? 24 : 14, deck.text);
        t.setBackground(deck.face(deck.side, 12));
        t.setOnClickListener(v -> { Deck.tick(v); r.run(); });
        return t;
    }
    private static String name(int how) {
        return how == Versions.FIRST ? Deck.say("Original", "متن اصلی") : how == Versions.YOURS ? Deck.say("Yours", "نوشتهٔ شما") : how == Versions.TIDY ? Deck.say("Tidy", "مرتب") : how == Versions.FIX ? Deck.say("Fix", "اصلاح") : Deck.say("Cleaner", "روان‌تر");
    }
    private View tool(int how, String what, Runnable r) {
        LinearLayout t = new LinearLayout(deck.getContext());
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(deck.dp(4), 0, deck.dp(4), 0);
        TextView n = go[how] = deck.label(name(how), 17, deck.text), w = deck.label(what, 12, deck.dim);
        w.setSingleLine(false);
        w.setMaxLines(2);
        t.addView(n);
        t.addView(w);
        t.setContentDescription(name(how) + ", " + what);
        t.setOnClickListener(v -> { Deck.tick(v); r.run(); });
        return t;
    }
    /** The one at work is lit, and a tap stops it. */
    private void light() {
        for (int i = Versions.TIDY; i <= Versions.CLEANER; i++) {
            boolean busy = ai != null && asked == i;
            go[i].setText(busy ? Deck.say("Stop", "توقف") : name(i));
            go[i].setTextColor(busy ? deck.onAccent : deck.text);
            View all = (View) go[i].getParent();
            all.setBackground(deck.face(busy ? deck.accent : deck.key, 14));
            ((TextView) ((LinearLayout) all).getChildAt(1)).setTextColor(busy ? deck.onAccent : deck.dim);
        }
    }
    /** Where we are among the versions. */
    private void see(Versions.Text t) {
        if (where == null) return;
        int n = t == null ? 0 : t.all.size();
        if (ai == null) where.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        where.setText(ai != null ? writing() : n < 2 ? shelf.getVisibility() != View.VISIBLE ? Deck.say("The whole text, or what you selected", "همهٔ متن، یا بخشی که انتخاب کرده‌اید")
            : deck.keys.app() instanceof Terminal.Line || !deck.keys.terminal(deck.keys.app()) ? Deck.say("Your last clip", "آخرین کلیپ شما") : Deck.say("Your last clip. For what you type here, turn on suggestions in Termux in the settings", "آخرین کلیپ شما. برای متنی که اینجا تایپ می‌کنید، پیشنهاد کلمه در ترموکس را در تنظیمات روشن کنید") : String.format(Locale.getDefault(), "%d / %d", t.at + 1, n) + "  ·  " + name(t.now().how));
        able(first, n > 1 && t.at > 0);
        able(back, n > 1 && t.at > 0);
        able(on, n > 1 && t.at < n - 1);
    }
    private static void able(View v, boolean b) { v.setEnabled(b); v.setAlpha(b ? 1 : 0.4f); }
    private void done(Versions.Text t, String say) { tell(say); see(t); if (!say.isEmpty()) where.setText(say); }
    void tell(String s) { told = s; if (where != null) where.setText(s); }

    // ---- what it does

    /** Why not here, null when it can go on. */
    private String closed() {
        InputConnection to = deck.keys.app();
        return to == null || !mute() && Result.secret(deck.ime.getCurrentInputEditorInfo()) ? Deck.say("This does not work in this field", "در این کادر کار نمی‌کند") : null;
    }
    /** In a terminal it is us who say so, to keep a password from Gboard. */
    private boolean hidden() { EditorInfo e = deck.ime.getCurrentInputEditorInfo(); return e != null && !deck.keys.terminal(deck.keys.app()) && (e.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0; }
    private interface Do { void with(InputConnection to, Field f); }
    /** With what stands there now, on the worker. */
    private void now(Do d) {
        String no = closed();
        if (no != null) { tell(no); return; }
        tell("");
        InputConnection to = deck.keys.app();
        deck.work.execute(() -> {
            Field f = here(to);
            if (f == null) { deck.post(() -> tell(Deck.say("Nothing written here yet", "هنوز چیزی اینجا نوشته نشده"))); return; }
            d.with(to, f);
        });
    }

    private void tidy() {
        boolean keep = !hidden();
        now((to, f) -> {
            String s = Tidy.of(f.some());
            if (s.equals(f.some())) { deck.post(() -> tell(Deck.say("Nothing to tidy here", "چیزی برای مرتب کردن نیست"))); return; }
            Versions.Text t = versions().of(f.all, keep && !word(to, f));
            versions().add(t, f.with(s), Versions.TIDY);
            write(to, f, t, "");
        });
    }
    private void step(int by) {
        boolean keep = !hidden();
        now((to, f) -> {
            Versions.Text t = versions().of(f.all, keep && !word(to, f));
            int at = by < -1 ? 0 : t.at + by;
            if (at < 0 || at >= t.all.size() || at == t.at) { deck.post(() -> see(t)); return; }
            t.at = at;
            write(to, f, t, "");
        });
    }
    private void ask(int how) {
        if (ai != null) { boolean same = asked == how; ai.stop(); ai = null; away = false; late = null; light(); see(null); tell(""); if (same) return; }
        if (hidden()) { tell(Deck.say("In private mode nothing is sent", "در حالت خصوصی چیزی فرستاده نمی‌شود")); return; }
        now((to, f) -> {
            Ai a = Ai.of(deck.ime);
            String no = word(to, f) ? Deck.say("One word alone is not sent from a terminal, it could be a password", "یک کلمهٔ تنها از ترمینال فرستاده نمی‌شود، شاید رمز باشد") : a == null ? Deck.say("Fix and Cleaner need an AI and its key. Add it in your root app: NextBoard, Typing", "اصلاح و روان‌تر یک هوش مصنوعی و کلیدش را می‌خواهند. در برنامهٔ روت اضافه کنید: نکست‌بورد، تایپ") : f.some().length() > Ai.MOST ? Ai.long_().getMessage() : null;
            if (no != null) { deck.post(() -> tell(no)); return; }
            Versions.Text t = versions().of(f.all, true);
            versions().save();
            String some = Tidy.of(f.some());
            deck.post(() -> {
                if (ai != null) return;
                ai = a; asked = how; away = false; late = null;
                since = SystemClock.uptimeMillis();
                app = app();
                light(); see(t); tick();
                new Thread(() -> {
                    String s = null, wrong = null;
                    try { s = a.ask(some, how == Versions.CLEANER); } catch (Ai.No e) { wrong = e.getMessage(); }
                    String got = s, say = wrong;
                    deck.post(() -> {
                        if (a.stopped() || ai != a) return;
                        ai = null;
                        if (deck.isOpen(Deck.FIX)) light();
                        if (got == null) later(() -> { see(t); tell(say); }); else deck.work.execute(() -> came(f, t, got, how));
                    });
                }, "nextboard ai").start();
            });
        });
    }
    /** The answer. It is kept at once, whatever becomes of the field. */
    private void came(Field f, Versions.Text t, String s, int how) {
        String all = f.with(s);
        if (all.equals(f.all)) { deck.post(() -> later(() -> { see(t); tell(Deck.say("It was fine already", "از اول درست بود")); })); return; }
        Set<String> gone = Ai.gone(f.some(), s);
        String look = gone.isEmpty() ? "" : Deck.say("Look again: %s is missing", "دوباره نگاه کنید: %s نیست").replace("%s", "\u2068" + gone.iterator().next() + "\u2069");
        int at = t.at;
        Versions.Version v = versions().add(t, all, how);
        t.at = at;
        versions().save();
        deck.post(() -> later(() -> { InputConnection to = deck.keys.app(); boolean no = closed() != null; deck.work.execute(() -> put(no ? null : to, f, t, v, look)); }));
    }
    /** It goes into the field only when that still says what was asked about. */
    private void put(InputConnection to, Field f, Versions.Text t, Versions.Version v, String look) {
        Field is = f.loose ? f : to == null ? null : field(to);
        if (is == null || !is.all.equals(f.all)) {
            // the user went on writing: that stays, and the answer waits behind it
            if (is != null && Versions.like(is.all, f.all)) versions().of(is.all, true);
            Versions.Version now = t.now();
            t.all.remove(v);
            t.all.add(v);
            t.at = t.all.indexOf(now);
            versions().save();
            deck.post(() -> { see(t); tell(Deck.say("Your text changed meanwhile. The answer is the last version", "متن شما در این میان عوض شد. جواب آخرین نسخه است")); });
            return;
        }
        t.at = t.all.indexOf(v);
        write(to, is, t, look);
    }

    // ---- the keyboard goes away in the middle of it, a touch in the app is enough

    private String app() { EditorInfo e = deck.ime.getCurrentInputEditorInfo(); return e == null ? null : e.packageName; }
    /** Now, or when the keyboard is back. */
    private void later(Runnable r) { if (away) late = r; else r.run(); }
    /** Android may say it twice. */
    void gone() { if (ai != null && deck.isOpen(Deck.FIX)) away = true; }
    /** Back in the same app: this page is open again, with the answer or still waiting for it. */
    void back() {
        if (!away || !deck.isShown() || !Objects.equals(app, app()) || closed() != null) return;
        // much later nobody expects it any more. The answer is one of the versions
        if (SystemClock.uptimeMillis() - since > 300_000) { away = false; late = null; return; }
        deck.show(Deck.FIX);
    }
    /** How long it takes already, so that nobody thinks it hangs. */
    private void tick() {
        deck.removeCallbacks(tick);
        if (ai == null) return;
        if (deck.isOpen(Deck.FIX) && told.isEmpty()) where.setText(writing());
        deck.postDelayed(tick, 1000);
    }
    private final Runnable tick = this::tick;
    private String writing() {
        long s = (SystemClock.uptimeMillis() - since) / 1000;
        String w = ai.busy() ? Deck.say("The AI is busy. Trying again…", "هوش مصنوعی شلوغ است. دوباره امتحان می‌شود…") : Deck.say("The AI is writing…", "هوش مصنوعی می‌نویسد…");
        // read out only once
        where.setAccessibilityLiveRegion(s < 3 ? View.ACCESSIBILITY_LIVE_REGION_POLITE : View.ACCESSIBILITY_LIVE_REGION_NONE);
        return s < 3 ? w : w + String.format(deck.getResources().getConfiguration().getLocales().get(0), " %d", s);
    }
    /** The version that is chosen in place of what stands there. On the worker. */
    private void write(InputConnection to, Field f, Versions.Text t, String then) {
        Versions.Version v = t.now();
        // several lines go into a terminal as one paste. When something stood before them they cannot be taken out again: from then on it is a text beside the field
        boolean shell = deck.keys.terminal(to) && !deck.keys.moonlight(to), lines = shell && v.text.indexOf('\n') >= 0;
        if (f.loose || shell) held = t;
        if (f.loose) { versions().save(); deck.post(() -> { show(v.text); done(t, then); }); return; }
        deck.post(() -> {
            if (to != deck.keys.app()) return;
            deck.keys.nothing();
            Terminal.Line line = to instanceof Terminal.Line ? (Terminal.Line) to : null;
            boolean wiped = line != null && line.whole() != null;
            if (wiped) line.wipe();
            to.beginBatchEdit();
            to.finishComposingText();
            // exactly what was read, so what an app did not show stays
            if (!wiped) to.deleteSurroundingText(f.before.length(), f.after.length());
            if (!lines) to.commitText(v.text, 1);
            to.endBatchEdit();
            String say = then;
            if (lines) {
                deck.clips.put(v.text);
                if (line.whole() == null) {
                    show(v.text);
                    if (say.isEmpty()) say = Deck.say("Pasted. Empty the line yourself before you paste another version", "چسبانده شد. قبل از چسباندن نسخهٔ دیگر، خودتان خط را خالی کنید");
                }
            }
            done(t, say);
            deck.postDelayed(() -> deck.work.execute(() -> { Field is = field(to); if (is != null && Versions.like(is.all, v.text)) v.shown = is.all; versions().save(); }), 300);
        });
    }
}
