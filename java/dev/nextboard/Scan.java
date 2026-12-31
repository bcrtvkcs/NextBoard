package dev.nextboard;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Log;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Predicate;

/** Codes and texts from the camera, a picture, the screen or the app before it; a tap writes one. Behind Gboard's own button for scanning text. */
final class Scan {
    /** The most pictures to choose from, and the longest side one is read with. */
    private static final int PICTURES = 500, SIDE = 2400;
    private static final Uri IMAGES = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
    private static final String SEE = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
    private final Deck deck;
    private final Google google;
    Predicate<String> may;
    private FrameLayout page;
    /** Stands where the tabs are. Null: the page is where one chooses what to read. */
    private String title;
    List<Found> found = List.of();
    private Camera camera;
    /** What comes for an earlier one is not shown any more. */
    private int turn;

    Scan(Deck d) { deck = d; google = new Google(d.ime); may = p -> d.ime.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    View page() {
        page = new FrameLayout(deck.getContext());
        page.setPadding(deck.dp(2), deck.dp(2), deck.dp(2), 0);
        sources();
        return page;
    }
    boolean away() { return title != null; }
    /** Back to the choice. False: it is there already. */
    boolean stop() {
        if (title == null) return false;
        sources();
        return true;
    }
    /** Instead of the tabs. */
    void bar(LinearLayout to) {
        deck.tab(to, Sign.CLOSE, 0, deck.text, this::stop).setContentDescription(Deck.say("Back", "برگشت"));
        TextView t = deck.label(title, 14, deck.dim);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        t.setEllipsize(TextUtils.TruncateAt.END);
        to.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
        if (camera != null) deck.tab(to, Deck.say("Read text", "خواندن متن"), deck.accent, deck.onAccent, () -> { Bitmap b = camera.frame(); if (b != null) start(() -> google.all(b, List.of())); });
        if (found.size() > 1) deck.tab(to, Deck.say("Write all", "نوشتن همه"), deck.special, deck.text, () -> {
            StringBuilder all = new StringBuilder();
            for (Found f : found) all.append(all.length() > 0 ? "\n" : "").append(f.text);
            deck.clips.write(all.toString());
        });
    }

    private void show(View v, String above, List<Found> rows, Camera c) {
        turn++;
        title = above;
        found = rows;
        camera = c;
        page.removeAllViews();
        page.addView(v, new FrameLayout.LayoutParams(-1, -1));
        if (deck.isOpen(Deck.SCAN)) deck.refreshBar();
    }
    private void say(String above, String s) {
        TextView t = deck.label(s, 14, deck.dim);
        t.setSingleLine(false);
        t.setPadding(deck.dp(24), 0, deck.dp(24), deck.dp(16));
        show(t, above, List.of(), null);
    }

    // ---- what to read

    private void sources() {
        LinearLayout all = new LinearLayout(deck.getContext()), row = new LinearLayout(deck.getContext());
        all.setOrientation(LinearLayout.VERTICAL);
        source(row, Deck.say("Camera", "دوربین"), this::camera);
        source(row, Deck.say("This screen", "این صفحه"), () -> start(this::screen));
        source(row, Deck.say("Last app", "برنامه قبلی"), () -> start(this::before));
        all.addView(row, new LinearLayout.LayoutParams(-1, deck.dp(46)));
        FrameLayout below = new FrameLayout(deck.getContext());
        all.addView(below, new LinearLayout.LayoutParams(-1, 0, 1));
        show(all, null, List.of(), null);
        if (may.test(SEE)) { pictures(below); return; }
        LinearLayout ask = new LinearLayout(deck.getContext());
        source(ask, Deck.say("Show my pictures here", "نمایش عکس‌هایم در اینجا"), () -> allowed("photos", SEE, () -> { if (title == null) sources(); }));
        below.addView(ask, new FrameLayout.LayoutParams(deck.dp(240), deck.dp(46), Gravity.CENTER));
    }
    private void source(LinearLayout to, String name, Runnable go) {
        TextView t = deck.label(name, 14, deck.text);
        t.setBackground(deck.face(deck.special, 10));
        t.setOnClickListener(v -> { Deck.tick(v); go.run(); });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        p.setMargins(deck.dp(2), deck.dp(1), deck.dp(2), deck.dp(5));
        to.addView(t, p);
    }
    /** The user wants it with this tap, so the root half allows it. */
    private void allowed(String what, String permission, Runnable then) {
        int mine = turn;
        deck.work.execute(() -> {
            String why = null;
            try { Root.ask(deck.ime, what); } catch (Exception e) { why = why(e); }
            String no = why != null ? why : may.test(permission) ? null : Deck.say("Android does not allow it", "اندروید اجازه نمی‌دهد");
            deck.post(() -> { if (mine == turn && deck.isOpen(Deck.SCAN)) if (no == null) then.run(); else say("", no); });
        });
    }

    /** The newest first, each by its number. */
    private void pictures(FrameLayout to) {
        int mine = turn;
        deck.work.execute(() -> {
            List<Long> ids = new ArrayList<>();
            Bundle q = new Bundle();
            q.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "date_added DESC, _id DESC");
            q.putInt(ContentResolver.QUERY_ARG_LIMIT, PICTURES);
            try (Cursor c = deck.ime.getContentResolver().query(IMAGES, new String[] { "_id" }, q, null)) { while (c != null && c.moveToNext()) ids.add(c.getLong(0)); } catch (Exception e) { Log.e(Start.TAG, "pictures", e); }
            deck.post(() -> { if (mine == turn) to.addView(ids.isEmpty() ? deck.label(Deck.say("No pictures on this phone", "در این گوشی عکسی نیست"), 14, deck.dim) : grid(ids), new FrameLayout.LayoutParams(-1, -1)); });
        });
    }
    private final LruCache<Long, Bitmap> small = new LruCache<>(80);
    private GridView grid(List<Long> ids) {
        GridView g = new GridView(deck.getContext());
        int gap = deck.dp(4);
        g.setNumColumns(4);
        g.setHorizontalSpacing(gap);
        g.setVerticalSpacing(gap);
        g.setPadding(deck.dp(2), 0, deck.dp(2), gap);
        g.setClipToPadding(false);
        g.setSelector(new android.graphics.drawable.ColorDrawable(0));
        g.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return ids.size(); }
            @Override public Object getItem(int i) { return ids.get(i); }
            @Override public long getItemId(int i) { return ids.get(i); }
            @Override public View getView(int i, View had, ViewGroup in) {
                ImageView v = had != null ? (ImageView) had : new ImageView(deck.getContext()) { @Override protected void onMeasure(int w, int h) { super.onMeasure(w, w); setMeasuredDimension(getMeasuredWidth(), getMeasuredWidth()); } };
                long id = ids.get(i);
                v.setScaleType(ImageView.ScaleType.CENTER_CROP);
                v.setBackground(deck.face(deck.key, 8));
                v.setClipToOutline(true);
                v.setContentDescription(Deck.say("Picture", "عکس") + " " + (i + 1));
                v.setOnClickListener(x -> { Deck.tick(x); start(() -> google.all(ImageDecoder.decodeBitmap(ImageDecoder.createSource(deck.ime.getContentResolver(), ContentUris.withAppendedId(IMAGES, id)), (d, n, s) -> {
                    float by = Math.min(1, (float) SIDE / Math.max(n.getSize().getWidth(), n.getSize().getHeight()));
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    d.setTargetSize(Math.max(1, Math.round(n.getSize().getWidth() * by)), Math.max(1, Math.round(n.getSize().getHeight() * by)));
                }), List.of())); });
                v.setTag(id);
                Bitmap b = small.get(id);
                v.setImageBitmap(b);
                if (b == null) deck.work.execute(() -> {
                    if (!v.getTag().equals(id)) return; // scrolled on
                    try {
                        Bitmap t = deck.ime.getContentResolver().loadThumbnail(ContentUris.withAppendedId(IMAGES, id), new Size(deck.dp(96), deck.dp(96)), null);
                        deck.post(() -> { small.put(id, t); if (v.getTag().equals(id)) v.setImageBitmap(t); });
                    } catch (Exception e) { Log.w(Start.TAG, "no small picture: " + e); }
                });
                return v;
            }
        });
        return g;
    }

    // ---- the camera

    private void camera() {
        if (!may.test(Manifest.permission.CAMERA)) { allowed("camera", Manifest.permission.CAMERA, this::camera); return; }
        Camera c = new Camera(deck, () -> say("", Deck.say("The camera does not open. Another app may be using it", "دوربین باز نمی‌شود. شاید برنامه‌ی دیگری از آن استفاده می‌کند")));
        c.setBackground(deck.face(deck.key, 10));
        c.setClipToOutline(true);
        show(c, Deck.say("Point at a code", "دوربین را رو به کد بگیرید"), List.of(), c);
        look(c);
    }
    /** Codes are found without a tap, a look every quarter of a second. */
    private void look(Camera c) {
        if (camera != c || !deck.isOpen(Deck.SCAN)) return;
        Bitmap b = c.frame();
        if (b == null) { deck.postDelayed(() -> look(c), 100); return; }
        deck.work.execute(() -> {
            List<Found> codes = List.of();
            try { codes = google.codes(b, 2); } catch (Throwable e) { String why = why(e); deck.post(() -> { if (camera == c) say("", why); }); return; }
            List<Found> f = codes;
            deck.post(() -> { if (camera != c) return; if (f.isEmpty()) deck.postDelayed(() -> look(c), 250); else { Deck.tick(c); result(f); } });
        });
    }

    // ---- reading

    private void start(Callable<List<Found>> how) {
        say(Deck.say("Reading", "در حال خواندن"), "");
        int mine = turn;
        deck.work.execute(() -> {
            List<Found> f = List.of();
            String why = null;
            try { f = how.call(); } catch (Throwable e) { why = why(e); }
            List<Found> all = f;
            String no = why;
            deck.post(() -> { if (mine == turn && deck.isOpen(Deck.SCAN)) if (no != null) say("", no); else result(all); });
        });
    }
    private static String why(Throwable e) {
        if (e instanceof Google.Missing) return Deck.say("Google is fetching its reader. Try again in a minute", "گوگل دارد خواننده‌اش را می‌گیرد. یک دقیقه‌ی دیگر دوباره امتحان کنید");
        if (e instanceof Root.Away) return Deck.say("This needs the root part of NextBoard. Start the phone again once", "این به بخش روت NextBoard نیاز دارد. گوشی را یک بار از نو روشن کنید");
        Log.e(Start.TAG, "scan", e);
        return Deck.say("That did not work", "نشد");
    }
    private List<Found> screen() throws Exception {
        android.view.Display d = deck.getDisplay();
        Root.Answer a = Root.ask(deck.ime, "screen " + (d == null ? 0 : d.getDisplayId()));
        if (a.picture == null) return a.texts;
        int top = deck.top();
        return google.all(top > 32 && top < a.picture.getHeight() ? Bitmap.createBitmap(a.picture, 0, 0, a.picture.getWidth(), top) : a.picture, a.texts); // without the keyboard
    }
    private List<Found> before() throws Exception {
        Bitmap b = Root.ask(deck.ime, "before").picture;
        return b == null ? null : google.all(b, List.of());
    }

    /** [all]: null when there was nothing to read from. */
    void result(List<Found> all) {
        if (all == null) { say("", Deck.say("There is no picture of the app before. It was closed, or it allows none", "از برنامه‌ی قبلی عکسی نیست. بسته شده، یا اجازه نمی‌دهد")); return; }
        List<Found> rows = new ArrayList<>();
        java.util.Set<String> had = new java.util.HashSet<>();
        for (Found f : all) if (had.add(f.text.trim())) rows.add(f);
        if (rows.isEmpty()) { say("", Deck.say("No code and no text found. In pictures only Latin letters can be read", "نه کدی پیدا شد نه متنی. در عکس‌ها فقط حروف لاتین خوانده می‌شود")); return; }
        // below each what one may want out of it alone, unless that has a row already
        List<Found> each = new ArrayList<>();
        for (Found f : rows) {
            each.add(f);
            for (Parts p : Parts.of(f.text)) if (had.add(p.text)) each.add(new Found(p));
        }
        ListView l = new ListView(deck.getContext());
        l.setDivider(null);
        l.setSelector(new android.graphics.drawable.ColorDrawable(0));
        l.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return each.size(); }
            @Override public Object getItem(int i) { return each.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View had, ViewGroup in) { return row(each.get(i)); }
        });
        show(l, Deck.say("Tap to write", "برای نوشتن بزنید"), rows, null);
    }
    private View row(Found f) {
        LinearLayout out = new LinearLayout(deck.getContext()), card = new LinearLayout(deck.getContext()), words = new LinearLayout(deck.getContext());
        out.setPaddingRelative(deck.dp(f.kind == 0 ? 2 : 20), deck.dp(2), deck.dp(2), deck.dp(2));
        card.setMinimumHeight(deck.dp(44));
        card.setBackground(deck.face(f.code ? deck.special : deck.key, 10));
        words.setOrientation(LinearLayout.VERTICAL);
        words.setGravity(Gravity.CENTER_VERTICAL);
        words.setPaddingRelative(deck.dp(12), deck.dp(8), 0, deck.dp(8));
        if (f.code) {
            TextView n = deck.label(Deck.say("Code", "کد"), 11, deck.dim);
            n.setGravity(Gravity.START);
            words.addView(n, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView t = deck.label(Clips.head(f.text), 14, deck.text);
        t.setSingleLine(false);
        t.setMaxLines(f.kind == 0 ? 4 : 1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.START);
        t.setTextDirection(f.kind == 0 ? View.TEXT_DIRECTION_FIRST_STRONG : View.TEXT_DIRECTION_LTR);
        if (f.kind != 0) {
            t.setCompoundDrawablesRelativeWithIntrinsicBounds(Sign.before(deck, f.kind == Parts.LINK ? Sign.LINK : f.kind == Parts.MAIL ? Sign.MAIL : Sign.NUMBER, deck.dim, 15), null, null, null);
            t.setCompoundDrawablePadding(deck.dp(8));
        }
        words.addView(t, new LinearLayout.LayoutParams(f.kind == 0 ? -1 : -2, -2));
        card.addView(words, new LinearLayout.LayoutParams(0, -1, 1));
        TextView copy = deck.label(Sign.COPY, 20, deck.text);
        copy.setContentDescription(Deck.say("Copy", "کپی") + " " + f.text);
        copy.setOnClickListener(v -> { Deck.tick(v); copy(f.text); });
        card.addView(copy, new LinearLayout.LayoutParams(deck.dp(48), -1));
        card.setOnClickListener(v -> { Deck.tick(v); deck.clips.write(f.text); });
        out.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return out;
    }
    /** For any app, and it is among our own clips too. */
    private void copy(String s) {
        deck.editor.copied.accept(s);
        String was = Deck.say("Tap to write", "برای نوشتن بزنید");
        int mine = turn;
        title = Deck.say("Copied", "کپی شد");
        deck.refreshBar();
        deck.postDelayed(() -> { if (mine != turn || was.equals(title)) return; title = was; if (deck.isOpen(Deck.SCAN)) deck.refreshBar(); }, 1500);
    }
}
