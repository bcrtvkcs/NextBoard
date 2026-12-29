package dev.nextboard;

import android.annotation.SuppressLint;
import android.graphics.Paint;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Signs beside Gboard's emoji, in the look of its emoji page: tabs, one long list with titles, and the row below. Which groups there are the user says on the module's page. */
final class Symbols {
    private static final int RECENT = 24, FOUND = 240;
    private final Deck deck;
    private final File settings, recent;
    private List<Object> rows = new ArrayList<>(); // a title, or the String[] of a row; "all" is the same without the recent ones
    private List<String> tabs = new ArrayList<>();
    private List<Integer> starts = new ArrayList<>();
    private volatile List<Object> all = new ArrayList<>();
    private List<String> allTabs = new ArrayList<>();
    private List<Integer> allStarts = new ArrayList<>();
    private int columns, want;
    private long asked = -1;
    private Rows list;
    private ListView view;
    private LinearLayout strip;
    private final LinkedHashSet<String> used = new LinkedHashSet<>();

    Symbols(Deck d) {
        deck = d;
        settings = Settings.file(d.ime);
        recent = new File(d.ime.getFilesDir(), "nextboard.recent");
        try { if (recent.exists()) used.addAll(Arrays.asList(new String(Files.readAllBytes(recent.toPath())).split("\n"))); } catch (Exception e) { Log.e(Start.TAG, "recent", e); }
        used.remove("");
    }

    /** Put together off the main thread: these are some ten thousand signs to measure. */
    private void load(int columns) {
        List<Object> r = new ArrayList<>();
        List<String> t = new ArrayList<>();
        List<Integer> s = new ArrayList<>();
        Paint p = new Paint();
        p.setTextSize(24);
        Map<String, String> chosen = Settings.read(deck.ime);
        for (Object[] g : Groups.ALL) {
            if ("0".equals(chosen.get(g[0]))) continue;
            List<String> all = new ArrayList<>();
            for (String w : String.join("", (String[]) g[4]).split(" ")) if (drawn(p, w)) all.add(w);
            if (all.isEmpty()) continue;
            t.add((String) g[1]);
            s.add(r.size());
            r.add(Deck.say((String) g[2], (String) g[3]));
            pack(r, all, columns, p);
        }
        deck.post(() -> { all = r; allTabs = t; allStarts = s; this.columns = columns; compose(); });
    }
    /** The recent ones before the rest. */
    private void compose() {
        rows = new ArrayList<>(); tabs = new ArrayList<>(); starts = new ArrayList<>();
        if (!used.isEmpty()) {
            Paint p = new Paint();
            p.setTextSize(24);
            tabs.add(Sign.CLOCK); starts.add(0); rows.add(Deck.say("Recent", "اخیر"));
            pack(rows, new ArrayList<>(used), columns, p);
        }
        int before = rows.size();
        rows.addAll(all);
        tabs.addAll(allTabs);
        for (int i : allStarts) starts.add(before + i);
        if (list == null || !deck.isOpen(Deck.SYMBOLS)) return;
        list.show(rows);
        strip();
    }
    static boolean drawn(Paint p, String w) {
        for (int i = 0; i < w.length(); i += Character.charCount(w.codePointAt(i))) {
            int c = w.codePointAt(i);
            if (c != 0xfe0e && c != 0x200c && !p.hasGlyph(new String(Character.toChars(c)))) return false;
        }
        return true;
    }
    private static void pack(List<Object> to, List<String> all, int columns, Paint p) {
        List<String> row = new ArrayList<>();
        int full = 0;
        for (String w : all) {
            int n = span(w, columns, p);
            if (full + n > columns) { to.add(row.toArray(new String[0])); row.clear(); full = 0; }
            row.add(w);
            full += n;
        }
        if (!row.isEmpty()) to.add(row.toArray(new String[0]));
    }
    /** How many places in its row: one for a sign, more for a face or a line made of many. */
    private static int span(String w, int columns, Paint p) {
        if (w.codePointCount(0, w.length()) < 3) return 1;
        return Math.min(columns, Math.max(1, (int) Math.ceil(p.measureText(w) * 0.7f / 34))); // of 24 px letters, at 17 to a place's 34
    }

    // ---- the page

    View page() {
        LinearLayout all = new LinearLayout(deck.getContext());
        all.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(deck.getContext());
        TextView look = tab(Sign.SEARCH, 0, deck.text, () -> { deck.leaveSymbols(false); deck.postDelayed(() -> deck.editor.search(Deck.SYMBOLS, Deck.SYMBOLS), 150); });
        look.setContentDescription(Deck.say("Search symbols", "جستجوی نمادها"));
        top.addView(look, new LinearLayout.LayoutParams(deck.dp(44), -1));
        TextView fonts = tab("Aa", 0, deck.text, () -> { deck.leaveSymbols(false); deck.postDelayed(() -> deck.editor.search(Deck.FONTS, Deck.SYMBOLS), 150); });
        fonts.setTextSize(16);
        fonts.setContentDescription(Deck.say("Fonts", "فونت‌ها"));
        top.addView(fonts, new LinearLayout.LayoutParams(deck.dp(40), -1));
        HorizontalScrollView h = new HorizontalScrollView(deck.getContext());
        h.setHorizontalScrollBarEnabled(false);
        strip = new LinearLayout(deck.getContext());
        h.addView(strip);
        top.addView(h, new LinearLayout.LayoutParams(0, -1, 1));
        all.addView(top, new LinearLayout.LayoutParams(-1, deck.dp(44)));
        list = new Rows();
        view = list.view();
        view.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int n, int total) { mark(first); }
        });
        all.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        all.addView(below(), new LinearLayout.LayoutParams(-1, deck.dp(48)));
        // as many places as Gboard's emoji have
        view.addOnLayoutChangeListener((v, l, t, r, b, x1, x2, x3, x4) -> {
            int n = Math.max(6, (r - l) / deck.dp(48));
            long time = settings.lastModified();
            if (n == want && time == asked || r <= l) return;
            want = n;
            asked = time;
            deck.work.execute(() -> load(n));
        });
        if (columns > 0) view.post(this::compose); // the recent ones are others now
        return all;
    }

    /** A list of titles and rows of signs. */
    private final class Rows extends BaseAdapter {
        private List<Object> of = new ArrayList<>();
        void show(List<Object> r) { of = r; notifyDataSetChanged(); }
        ListView view() {
            ListView v = new ListView(deck.getContext());
            v.setDivider(null);
            v.setSelector(new android.graphics.drawable.ColorDrawable(0));
            v.setVerticalScrollBarEnabled(false);
            v.setAdapter(this);
            return v;
        }
        @Override public int getCount() { return of.size(); }
        @Override public Object getItem(int i) { return of.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return of.get(i) instanceof String ? 0 : 1; }
        @Override public boolean isEnabled(int i) { return false; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public View getView(int i, View old, ViewGroup g) {
            Object r = of.get(i);
            if (r instanceof String) {
                TextView t = old != null ? (TextView) old : deck.label("", 13, deck.dim);
                t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                t.setPadding(deck.dp(8), deck.dp(10), deck.dp(8), deck.dp(6));
                t.setText((String) r);
                return t;
            }
            Row v = old != null ? (Row) old : new Row();
            v.fill((String[]) r);
            return v;
        }
    }

    // ---- search

    private Strip found;
    private String wanted;
    View results() { return found = new Strip(deck); }
    /** By Unicode's names for them, which are English, and the names of the groups. */
    void find(String q) {
        wanted = q;
        deck.work.execute(() -> {
            if (q != wanted) return; // more was typed
            List<String> signs = q.isEmpty() ? new ArrayList<>(used) : match(q);
            String none = q.isEmpty() ? Deck.say("Type a name, like heart or arrow", "نام انگلیسی را بنویسید، مثل heart یا arrow") : Deck.say("Nothing found", "چیزی پیدا نشد");
            deck.post(() -> { if (q == wanted) found.show(signs.size(), i -> { TextView s = sign(); put(s, signs.get(i)); s.setMinWidth(deck.dp(42)); s.setPadding(deck.dp(6), 0, deck.dp(6), 0); return s; }, none); });
        });
    }
    private List<Object> named;
    /** Of every sign: itself, its names, its group's names. */
    private final List<String[]> names = new ArrayList<>();
    private List<String> match(String q) {
        List<Object> all = this.all;
        if (named != all) {
            named = all;
            names.clear();
            String group = "";
            for (Object r : all) {
                if (r instanceof String) { group = words((String) r); continue; }
                for (String s : (String[]) r) names.add(new String[] { s, words(s.codePoints().filter(c -> c != 0xfe0e).mapToObj(Character::getName).collect(java.util.stream.Collectors.joining(" "))), group });
            }
        }
        LinkedHashSet<String> first = new LinkedHashSet<>(), then = new LinkedHashSet<>();
        String[] each = q.toLowerCase(java.util.Locale.ROOT).split("\\s+");
        for (int i = 0; i < each.length; i++) each[i] = " " + (each[i].length() > 3 ? each[i].replaceFirst("[es]$", "") : each[i]); // hearts is heart, smile is smiling
        for (String[] n : names) {
            if (first.size() >= FOUND) break;
            if (n[0].contains(q) || has(n[1], each)) first.add(n[0]);
            else if (has(n[1] + n[2], each)) then.add(n[0]);
        }
        first.addAll(then);
        List<String> list = new ArrayList<>(first);
        return list.subList(0, Math.min(FOUND, list.size()));
    }
    private static String words(String s) { return " " + s.toLowerCase(java.util.Locale.ROOT).replace('-', ' '); }
    private static boolean has(String all, String[] each) { for (String w : each) if (!all.contains(w)) return false; return true; }

    private void strip() {
        strip.removeAllViews();
        marked = -1;
        for (int i = 0; i < tabs.size(); i++) {
            int n = i;
            TextView t = new Sign(deck, tabs.get(i), 17, deck.dim, 13);
            t.setPadding(deck.dp(8), 0, deck.dp(8), 0);
            t.setMinWidth(deck.dp(44));
            t.setContentDescription((String) rows.get(starts.get(i)));
            t.setOnClickListener(v -> { Deck.tick(v); view.setSelection(starts.get(n)); mark(starts.get(n)); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -1);
            p.setMargins(deck.dp(1), deck.dp(5), deck.dp(1), deck.dp(5));
            strip.addView(t, p);
        }
        mark(view.getFirstVisiblePosition());
    }
    private int marked = -1;
    private void mark(int first) {
        int n = 0;
        while (n + 1 < starts.size() && starts.get(n + 1) <= first) n++;
        if (n == marked || n >= strip.getChildCount()) return;
        for (int i = 0; i < strip.getChildCount(); i++) {
            TextView t = (TextView) strip.getChildAt(i);
            t.setBackground(deck.face(i == n ? deck.special : 0, 16));
            t.setTextColor(i == n ? deck.text : deck.dim);
        }
        marked = n;
        View t = strip.getChildAt(n);
        HorizontalScrollView h = (HorizontalScrollView) strip.getParent();
        h.post(() -> h.smoothScrollTo(t.getLeft() - (h.getWidth() - t.getWidth()) / 2, 0));
    }

    /** The same row as below Gboard's emoji. */
    private View below() {
        LinearLayout r = new LinearLayout(deck.getContext());
        r.setPadding(0, deck.dp(5), 0, deck.dp(1));
        r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        r.addView(tab("ABC", 0, deck.text, () -> deck.leaveSymbols(false)), cell(1));
        r.addView(tab(Sign.LOGO, 0, deck.text, () -> deck.show(Deck.ALL)), cell(1));
        r.addView(tab(Sign.SMILE, deck.key, deck.text, () -> deck.leaveSymbols(true)), cell(1.8f));
        r.addView(tab(Sign.HEART, deck.accent, deck.onAccent, () -> view.setSelection(0)), cell(1.8f));
        TextView x = deck.keys.key(Sign.BACK, 0, true, () -> deck.keys.erase());
        r.addView(x, cell(1));
        ((TextView) r.getChildAt(0)).setTextSize(14);
        r.getChildAt(1).setContentDescription("NextBoard");
        r.getChildAt(2).setContentDescription(Deck.say("Emoji", "ایموجی"));
        r.getChildAt(3).setContentDescription(Deck.say("Symbols", "نمادها"));
        x.setContentDescription(Deck.say("Delete", "پاک کردن"));
        return r;
    }
    private TextView tab(String s, int fill, int color, Runnable go) {
        TextView t = deck.label(s, 20, color);
        t.setBackground(deck.face(fill, 21));
        t.setOnClickListener(v -> { Deck.tick(v); go.run(); });
        return t;
    }
    private LinearLayout.LayoutParams cell(float w) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, w);
        p.setMargins(deck.dp(3), 0, deck.dp(3), 0);
        return p;
    }

    private TextView sign() {
        TextView t = new Sign(deck, "", 24, deck.text, 0);
        t.setBackground(deck.face(0, 10));
        t.setOnClickListener(v -> { Deck.tick(v); type((String) v.getTag()); });
        return t;
    }
    private static void put(TextView t, String w) {
        int kind = Character.getType(w.codePointAt(0));
        t.setTag(w);
        t.setText(kind == Character.NON_SPACING_MARK || kind == Character.ENCLOSING_MARK ? "◌" + w : w); // it needs something to sit on
        t.setTextSize(w.codePointCount(0, w.length()) < 3 ? 24 : 17);
        ((Sign) t).middle = kind == Character.OTHER_SYMBOL || kind == Character.MATH_SYMBOL || kind == Character.OTHER_NUMBER || kind == Character.LETTER_NUMBER || kind == Character.OTHER_LETTER; // the last are owls and turtles too
    }

    private final class Row extends LinearLayout {
        private final Paint p = new Paint();
        @SuppressLint("ViewConstructor") Row() { super(deck.getContext()); setLayoutDirection(LAYOUT_DIRECTION_LTR); p.setTextSize(24); }
        void fill(String[] all) {
            setWeightSum(columns);
            for (int i = getChildCount(); i < all.length; i++) {
                addView(sign(), new LayoutParams(0, deck.dp(46), 1));
            }
            for (int i = 0; i < getChildCount(); i++) {
                TextView t = (TextView) getChildAt(i);
                t.setVisibility(i < all.length ? VISIBLE : GONE);
                if (i >= all.length) continue;
                String w = all[i];
                put(t, w);
                ((LayoutParams) t.getLayoutParams()).weight = span(w, columns, p);
            }
            requestLayout();
        }
    }
    private void type(String s) {
        deck.editor.found();
        deck.keys.type(s);
        // first in the list from the next time on: a list that moves under the finger types something else
        List<String> all = new ArrayList<>(used);
        all.remove(s);
        all.add(0, s);
        used.clear();
        used.addAll(all.subList(0, Math.min(RECENT, all.size())));
        String text = String.join("\n", used);
        deck.work.execute(() -> { try { Files.write(recent.toPath(), text.getBytes()); } catch (Exception e) { Log.e(Start.TAG, "recent", e); } });
    }
}
