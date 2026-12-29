package dev.nextboard;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** The real panel in an app of its own, with a stand-in for the keyboard: taps, the symbols and the clip editor without the phone's keyboard. Run by test/stand.sh */
public class Stand extends Activity {
    static Stand me;
    Deck deck;
    Fake ime;

    static final class Fake extends InputMethodService {
        int told;
        Fake(Context c) { attachBaseContext(c); }
        @Override public void onStartInput(EditorInfo e, boolean again) { }
        private android.app.Dialog window;
        @Override public android.app.Dialog getWindow() { return window == null ? window = new android.app.Dialog(getBaseContext()) : window; }
        @Override public void onUpdateSelection(int a, int b, int c, int d, int e, int f) { told = d; }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            FrameLayout f = new FrameLayout(this);
            f.setBackgroundColor(0xff335577);
            View k = new View(this);
            k.setId(getResources().getIdentifier("keyboard_holder", "id", getPackageName()));
            f.addView(k, new FrameLayout.LayoutParams(-1, 900, Gravity.BOTTOM));
            ime = new Fake(this);
            java.lang.reflect.Constructor<Deck> c = Deck.class.getDeclaredConstructor(InputMethodService.class);
            c.setAccessible(true);
            deck = c.newInstance(ime);
            f.addView(deck, new FrameLayout.LayoutParams(-1, -1));
            setContentView(f);
            me = this;
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public static class Go extends Instrumentation {
        private Bundle args;
        private int good, bad;
        @Override public void onCreate(Bundle b) { args = b; start(); }
        @Override public void onStart() {
            Bundle out = new Bundle();
            android.content.ClipboardManager board = getTargetContext().getSystemService(android.content.ClipboardManager.class);
            try { if (args.containsKey("demo")) demo(); else if (args.containsKey("scan")) scan(); else if (args.containsKey("edit")) newer(); else all(); } catch (Throwable e) { Log.e("nbstand", "ended", e); say("BAD ended: " + e); bad++; }
            // only now: what the user had copied belongs in no picture of a test
            if (before != null) try { on(() -> { board.setPrimaryClip(before); return 0; }); } catch (Exception e) { say("BAD the clipboard is not as before"); }
            say(good + " good, " + bad + " bad");
            finish(0, out);
        }
        void say(String s) { Bundle b = new Bundle(); b.putString("stream", s + "\n"); sendStatus(0, b); }
        void check(String what, boolean ok) { if (ok) good++; else bad++; say((ok ? "good " : "BAD  ") + what); }

        /** The longest the main thread was held up since the last call. */
        private volatile long longest, last;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final Runnable beat = new Runnable() { @Override public void run() { long now = SystemClock.uptimeMillis(); longest = Math.max(longest, now - last - 8); last = now; main.postDelayed(this, 8); } };
        long stall() { SystemClock.sleep(60); long l = longest; longest = 0; return l; }

        <T> T on(Callable<T> c) throws Exception { 
            FutureTask<T> t = new FutureTask<>(c);
            main.post(t);
            try { return t.get(4, java.util.concurrent.TimeUnit.SECONDS); } catch (java.util.concurrent.TimeoutException e) {
                Exception x = new Exception("the main thread is stuck");
                x.setStackTrace(Looper.getMainLooper().getThread().getStackTrace());
                throw x;
            }
        }
        View find(View root, String s) { return Gboard.find(root, v -> s.contentEquals(v instanceof TextView ? ((TextView) v).getText() : "") || s.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())); }
        View find(String s) throws Exception {
            for (int i = 0; i < 100; i++) {
                if (i > 0 && longest > 2000) say("main thread stuck");
                View v = on(() -> { for (View r : roots()) { View x = find(r, s); if (x != null) return x; } return null; });
                if (v != null) return v;
                SystemClock.sleep(30);
            }
            Exception e = new Exception("not there: " + s);
            e.setStackTrace(Looper.getMainLooper().getThread().getStackTrace());
            throw e;
        }
        @SuppressWarnings("unchecked") java.util.List<View> roots() throws Exception {
            Class<?> g = Class.forName("android.view.WindowManagerGlobal");
            java.lang.reflect.Field f = g.getDeclaredField("mViews");
            f.setAccessible(true);
            java.util.List<View> l = new java.util.ArrayList<>((java.util.List<View>) f.get(g.getMethod("getInstance").invoke(null)));
            java.util.Collections.reverse(l);
            return l;
        }
        /** Also one the strip has to be moved for. */
        void tab(String s) throws Exception { View v = find(s); on(v::performClick); SystemClock.sleep(300); }
        void tap(String s) throws Exception { tap(find(s), 0); }
        void tap(View v, int hold) throws Exception {
            long t = SystemClock.uptimeMillis();
            for (int a : new int[] { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP }) {
                on(() -> {
                    int[] p = new int[2];
                    v.getLocationInWindow(p);
                    MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, p[0] + v.getWidth() / 2f, p[1] + v.getHeight() / 2f, 0);
                    v.getRootView().dispatchTouchEvent(e);
                    return e.getAction();
                });
                SystemClock.sleep(a == MotionEvent.ACTION_DOWN ? 20 + hold : 120);
            }
        }
        void picture(String name) throws Exception {
            on(() -> {
                Bitmap b = Bitmap.createBitmap(1080, 2000, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                java.util.List<View> l = roots();
                java.util.Collections.reverse(l);
                for (View v : l) if (v.getWindowVisibility() == View.VISIBLE) { int[] p = new int[2]; v.getLocationOnScreen(p); c.save(); c.translate(p[0], p[1]); v.draw(c); c.restore(); }
                try (FileOutputStream o = new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null), name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
                return 0;
            });
        }

        /** As the keyboard does. */
        void type(String s) throws Exception { on(() -> Keys.started(me.ime).commitText(s, 1)); SystemClock.sleep(250); }

        int cards() throws Exception { return on(() -> strip().count); }
        Strip strip() throws Exception { return (Strip) Gboard.find(roots().get(0), v -> v instanceof Strip); }
        /** The font file and its settings. */
        String drawnBy(android.graphics.Typeface t, String s) {
            android.graphics.Paint p = new android.graphics.Paint();
            p.setTypeface(t);
            android.graphics.fonts.Font f = android.graphics.text.TextRunShaper.shapeTextRun(s, 0, s.length(), 0, s.length(), 0, 0, false, p).getFont(0);
            return (f.getFile() == null ? "?" : f.getFile().getName()) + " " + f.getStyle().getWeight();
        }

        String text(int id) {
            StringBuilder all = new StringBuilder();
            try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) {
                for (int from = 1; ; from += 100_000) try (android.database.Cursor c = db.rawQuery("SELECT substr(text,?,100000) FROM clips WHERE _id=?", new String[] { "" + from, "" + id })) {
                    if (!c.moveToFirst() || c.getString(0).isEmpty()) return all.toString();
                    all.append(c.getString(0));
                }
            }
        }

        /** As an app does that copies a picture: a small landscape, or only bytes with its name. */
        void copyPicture(String name, boolean real) throws Exception {
            File f = new File(getTargetContext().getFilesDir(), "share_content/" + name);
            f.getParentFile().mkdirs();
            Bitmap b = Bitmap.createBitmap(1600, 900, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            android.graphics.Paint p = new android.graphics.Paint(1);
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, 700, 0xff3b4a7a, 0xfff0a868, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 1600, 900, p); p.setShader(null);
            p.setColor(0xfffff0c8); c.drawCircle(1050, 430, 110, p);
            p.setColor(0xff4a4468); c.drawOval(-300, 480, 1100, 1300, p);
            p.setColor(0xff2c2c48); c.drawOval(500, 560, 2100, 1400, p);
            try (FileOutputStream o = new FileOutputStream(f)) { if (real) b.compress(Bitmap.CompressFormat.PNG, 90, o); else o.write(new byte[3000]); }
            on(() -> { me.deck.clips.copied(android.content.ClipData.newUri(me.getContentResolver(), "x", android.net.Uri.parse("content://dev.nextboard.test.fileprovider/content/" + name))); return 0; });
        }
        String one(String sql) {
            try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null); android.database.Cursor q = db.rawQuery(sql, null)) { return q.moveToFirst() ? q.getString(0) : null; }
        }
        private android.view.ContentInfo got;
        private android.content.ClipData before;
        private void pictures(Deck deck, EditText app) throws Exception {
            android.content.ClipboardManager board = me.getSystemService(android.content.ClipboardManager.class);
            String count = "SELECT count(*) FROM clips WHERE head >= char(1) AND head < char(2)", when = "SELECT time FROM clips WHERE head >= char(1) AND head < char(2)";
            File conf = new File(getTargetContext().getFilesDir(), "nextboard.conf"), ours = new File(getTargetContext().getFilesDir(), "nextboard.pictures");
            java.nio.file.Files.write(conf.toPath(), "paste=0\n".getBytes());
            on(() -> { deck.show(0); return 0; });
            copyPicture("broken.png", false); SystemClock.sleep(300);
            copyPicture("hills.png", true);
            for (int i = 0; i < 60 && !"1".equals(one(count)); i++) SystemClock.sleep(50);
            copyPicture("again.png", true); SystemClock.sleep(700);
            check("a copied picture is a clip, once, and what only says it is one is none: " + one(count) + ", files " + ours.list().length, "1".equals(one(count)) && ours.list().length == 1);
            picture("pictures");
            on(() -> {
                app.setOnReceiveContentListener(new String[] { "image/*" }, (v, i) -> { got = i; return i.getClip().getItemAt(0).getUri() == null ? i : null; });
                EditorInfo e = new EditorInfo();
                Keys.start(me.ime, app.onCreateInputConnection(e), e, false);
                return 0;
            });
            View card = on(() -> (View) Gboard.find(deck, v -> v instanceof android.widget.ImageView && v.isShown() && "Picture".contentEquals(String.valueOf(v.getContentDescription()))).getParent());
            tap(card, 0); SystemClock.sleep(300);
            long size = new File(getTargetContext().getFilesDir(), "share_content/hills.png").length(), came = 0;
            if (got != null) try (java.io.InputStream in = me.getContentResolver().openInputStream(got.getClip().getItemAt(0).getUri())) { came = in.readAllBytes().length; }
            check("the app gets it from the keyboard, " + came + " bytes", got != null && got.getSource() == android.view.ContentInfo.SOURCE_INPUT_METHOD && came == size);
            java.nio.file.Files.write(conf.toPath(), "paste=1\n".getBytes());
            String time = one(when);
            got = null; tap(card, 0); SystemClock.sleep(400);
            check("or by Android's paste, and it is no new clip", got != null && got.getSource() == android.view.ContentInfo.SOURCE_CLIPBOARD && time.equals(one(when)) && "1".equals(one(count)));
            got = null;
            on(() -> ((View) Gboard.find(deck, y -> y instanceof TextView && ((TextView) y).getText().toString().contains("plain")).getParent()).performClick()); SystemClock.sleep(400);
            check("a text by Android's paste too", got != null && got.getSource() == android.view.ContentInfo.SOURCE_CLIPBOARD && app.getText().toString().endsWith(" Yoplain one two threeNEW"));
            tap(card, 600); SystemClock.sleep(200);
            boolean edit = on(() -> find(deck, "Edit").isShown() && Gboard.find(card, v -> v instanceof TextView && "Edit".contentEquals(((TextView) v).getText())) != null);
            tap("Delete"); deck.work.submit(() -> { }).get();
            check("a picture has no Edit, and Delete takes its file too", !edit && "0".equals(one(count)) && ours.list().length == 0);
        }

        private void several(Deck deck, EditText app) throws Exception {
            String ids = "SELECT group_concat(_id) FROM (SELECT _id FROM clips ORDER BY pin DESC, time DESC)", pics = "SELECT count(*) FROM clips WHERE head >= char(1) AND head < char(2)";
            android.content.ContentResolver r = me.getContentResolver();
            // a new screenshot, in a folder the real keyboard does not look at
            android.content.ContentValues v = new android.content.ContentValues();
            v.put("_display_name", "nbtest.png"); v.put("mime_type", "image/png"); v.put("relative_path", "Pictures/NBTEST/");
            android.net.Uri u = r.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            try {
                Bitmap b = Bitmap.createBitmap(700, 1500, Bitmap.Config.ARGB_8888);
                b.eraseColor(0xff226644);
                try (java.io.OutputStream o = r.openOutputStream(u)) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
                for (int i = 0; i < 60 && !"1".equals(one(pics)); i++) SystemClock.sleep(100);
                SystemClock.sleep(1200);
                check("a new screenshot is a clip, once: " + one(pics), "1".equals(one(pics)));
            } finally { r.delete(u, null, null); }

            deck.work.submit(() -> { for (String s : new String[] { "third", "second", "first" }) { deck.clips.update(-1, s); SystemClock.sleep(5); } }).get();
            deck.work.submit(() -> { }).get();
            on(() -> { deck.show(-1); deck.show(0); return 0; }); SystemClock.sleep(400);
            java.util.function.Function<String, View> card = s -> (View) Gboard.find(deck, y -> y instanceof TextView && s.contentEquals(((TextView) y).getText())).getParent();
            on(() -> { android.widget.ListView l = (android.widget.ListView) Gboard.find(deck, y -> y instanceof android.widget.ListView); l.setSelection(2); return 0; }); SystemClock.sleep(200);
            on(() -> card.apply("second").performLongClick()); SystemClock.sleep(200);
            tap("Select"); SystemClock.sleep(200);
            on(() -> card.apply("first").performClick()); SystemClock.sleep(200); picture("select");
            String was = app.getText().toString();
            java.nio.file.Files.write(new File(getTargetContext().getFilesDir(), "nextboard.conf").toPath(), "paste=0\n".getBytes());
            on(() -> find(deck, "Paste").performClick()); SystemClock.sleep(400);
            check("two go into the app together, in the order they were tapped", app.getText().toString().equals(was + "second\nfirst") && !on(() -> deck.clips.selecting()));
            on(() -> card.apply("third").performLongClick()); SystemClock.sleep(200);
            tap("Select"); SystemClock.sleep(150);
            check("Back ends only the selecting", on(() -> deck.goBack() && deck.isOpen(0) && !deck.clips.selecting()));
            on(() -> card.apply("third").performLongClick()); SystemClock.sleep(200);
            tap("Select"); SystemClock.sleep(150);
            android.content.ClipboardManager board = me.getSystemService(android.content.ClipboardManager.class);
            on(() -> card.apply("first").performClick()); SystemClock.sleep(100);
            on(() -> find(deck, "Copy").performClick()); SystemClock.sleep(400);
            String copied = on(() -> board.getPrimaryClip().getItemAt(0).getText() + "");
            check("Copy puts both into Android's clipboard", copied.equals("third\nfirst"));
            SystemClock.sleep(300);
            on(() -> card.apply("third").performLongClick()); SystemClock.sleep(200);
            tap("Select"); SystemClock.sleep(150);
            on(() -> find(deck, "All").performClick()); SystemClock.sleep(300);
            String all = one(ids);
            on(() -> find(deck, "Delete").performClick()); SystemClock.sleep(200); picture("select-sure");
            boolean asks = all.equals(one(ids));
            on(() -> find(deck, "Delete?").performClick()); deck.work.submit(() -> { }).get(); SystemClock.sleep(200);
            check("All and Delete ask once, the pinned ones stay: " + all + " then " + one(ids), asks && "0".equals(one("SELECT count(*) FROM clips WHERE pin=0")) && !"0".equals(one("SELECT count(*) FROM clips")) && new File(getTargetContext().getFilesDir(), "nextboard.pictures").list().length == 0);
        }

        /** The page Scan, with the real root half: stand.sh starts it for this app. */
        private void scan() throws Exception {
            Context c = getTargetContext();
            Deck deck = open();
            EditText app = on(() -> new EditText(me));
            on(() -> { Keys.start(me.ime, app.onCreateInputConnection(new EditorInfo()), new EditorInfo(), false); return 0; });
            main.post(() -> { last = SystemClock.uptimeMillis(); beat.run(); });
            Callable<List<String>> rows = () -> { List<String> l = new ArrayList<>(); for (Found f : deck.scan.found) l.add(f.text); return l; };
            java.util.function.IntPredicate done = n -> { try { for (int i = 0; i < n / 50; i++) { SystemClock.sleep(50); if (on(() -> !deck.scan.found.isEmpty())) return true; } } catch (Exception e) { } return false; };
            File ask = new File(c.getFilesDir(), "nextboard.ask");
            on(() -> { deck.show(Deck.SCAN); return 0; }); SystemClock.sleep(300); picture("scan-first");
            check("without the right to see pictures it asks", on(() -> find(deck, "Show my pictures here")) != null);
            for (int i = 0; i < 100 && !ask.exists(); i++) SystemClock.sleep(100);
            SystemClock.sleep(300);

            // the app in front, by its own words
            android.os.Bundle there = ActivityOptions.makeBasic().setLaunchDisplayId(Integer.parseInt(args.getString("display", "0"))).toBundle();
            c.startActivity(new Intent(c, Show.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), there); SystemClock.sleep(1500);
            long t = SystemClock.uptimeMillis();
            Root.Answer a = deck.work.submit(() -> Root.ask(c, "screen " + args.getString("display", "0"))).get();
            List<String> said = a.texts.stream().map(f -> f.text).collect(java.util.stream.Collectors.toList());
            check("the app in front says " + said + ", no password, " + (SystemClock.uptimeMillis() - t) + " ms", said.contains("شماره‌ی سفارش: ۴۵۱۲") && !said.toString().contains("hunter2"));

            // and from the next one
            c.getSystemService(android.app.ActivityManager.class).moveTaskToFront(on(() -> me.getTaskId()), 0, there); SystemClock.sleep(1500); on(() -> { deck.show(Deck.SCAN); return 0; }); SystemClock.sleep(300); stall();
            t = SystemClock.uptimeMillis();
            tap("Last app"); done.test(9000); long took = SystemClock.uptimeMillis() - t, held = stall(); List<String> l = on(rows); picture("scan-before");
            check("the app before, after " + took + " ms, held up " + held + " ms: " + l, l.containsAll(List.of("https://example.org/سلام?a=1", "4006381333931", "Table 12 is ready")) && held < 300);
            tap("4006381333931"); SystemClock.sleep(200);
            check("a tap writes it, the page stays", app.getText().toString().endsWith("4006381333931") && on(() -> deck.isOpen(Deck.SCAN) && deck.scan.away()));
            on(() -> { app.setText(""); return 0; }); tap("Write all"); SystemClock.sleep(300);
            check("and all of them, a line each: " + app.getText().toString().split("\n").length, app.getText().toString().equals(String.join("\n", l)));
            check("Back leads to the choice, then out", on(() -> deck.goBack() && deck.isOpen(Deck.SCAN) && !deck.scan.away() && deck.goBack() && !deck.isOpen(Deck.SCAN)));

            // a picture; without the right Android names an app only its own
            android.content.ContentResolver r = me.getContentResolver();
            android.content.ContentValues v = new android.content.ContentValues();
            v.put("_display_name", "kdscan.png"); v.put("mime_type", "image/png"); v.put("relative_path", "Pictures/NBTEST/");
            android.net.Uri u = r.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            try {
                try (java.io.OutputStream o = r.openOutputStream(u)) { Reads.picture(me).compress(Bitmap.CompressFormat.PNG, 90, o); }
                java.util.function.Predicate<String> real = deck.scan.may;
                on(() -> { deck.scan.may = p -> p.equals(android.Manifest.permission.CAMERA) ? real.test(p) : true; deck.show(Deck.SCAN); return 0; }); find("Picture 1"); SystemClock.sleep(500); picture("scan");
                tap("Picture 1"); done.test(5000); List<String> p = on(rows); picture("scan-picture");
                check("a picture: " + p, p.containsAll(List.of("https://example.org/سلام?a=1", "4006381333931", "Table 12 is ready", "Call 0912 345 6789")));
                on(() -> deck.goBack());
            } finally { r.delete(u, null, null); }

            // the camera: only that it opens, shows something and is off again. Its pictures are looked at by nobody
            tap("Camera"); SystemClock.sleep(200);
            Bitmap f = null; for (int i = 0; i < 80 && f == null; i++) { SystemClock.sleep(100); f = on(() -> { Camera k = (Camera) Gboard.find(deck, x -> x instanceof Camera); return k == null ? null : k.frame(); }); }
            View k = on(() -> Gboard.find(deck, x -> x instanceof Camera));
            check("the camera's picture is as large as its place: " + (f == null ? "none" : f.getWidth() + "x" + f.getHeight() + " for " + k.getWidth() + "x" + k.getHeight()), f != null && Math.abs((float) f.getWidth() / f.getHeight() - (float) k.getWidth() / k.getHeight()) < 0.02);
            on(() -> { deck.show(-1); return 0; }); SystemClock.sleep(700);
            java.lang.reflect.Field d = Camera.class.getDeclaredField("device"); d.setAccessible(true);
            check("and off when the page is left", k != null && d.get(k) == null);
        }

        /** Pictures for the readme, with texts made up for them. */
        private void demo() throws Exception {
            Deck deck = open();
            // one look for all pictures, whatever wallpaper the phone has
            on(() -> {
                deck.base = 0xff1d1c15; deck.key = 0xff31302a; deck.special = 0xff44422f; deck.accent = 0xffd0c88b; deck.onAccent = 0xff35310a; deck.text = 0xffebe6db; deck.dim = 0xffa39f96;
                java.lang.reflect.Method build = Deck.class.getDeclaredMethod("build");
                build.setAccessible(true);
                return build.invoke(deck);
            });
            String[] clips = { "git log --oneline --graph --all", "Meet at 18:30 by the blue door, bring the tickets", "The whole story, chapter one. " + "It was a quiet morning. ".repeat(20000), "https://example.com/a/very/long/link?with=everything", "قرار ساعت ۶ عصر، کنار کتابخانه" };
            for (int i = clips.length - 1; i >= 0; i--) { deck.clips.update(-1, clips[i]); SystemClock.sleep(20); }
            deck.work.submit(() -> { try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL("UPDATE clips SET pin=1 WHERE _id=5"); db.execSQL("UPDATE clips SET time=time-(5-_id)*1500000"); } }).get();
            on(() -> { deck.show(0); return 0; });
            copyPicture("hills.png", true); SystemClock.sleep(600);
            deck.work.submit(() -> { try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL("UPDATE clips SET time=time-600000 WHERE head < char(2)"); } }).get();
            String[] names = { "clipboard", "edit", "keys" };
            for (int i = 0; i < names.length; i++) { int n = i; on(() -> { deck.show(n); return 0; }); SystemClock.sleep(500); picture(names[i]); }
            on(() -> { deck.show(Deck.SYMBOLS); return 0; }); find("=>"); SystemClock.sleep(300); picture("coding");
            tab("Cute"); picture("cute");
            tab("Egyptian pictures"); picture("egypt");
            on(() -> { deck.show(Deck.SCAN); return 0; }); SystemClock.sleep(400);
            on(() -> { deck.scan.result(List.of(new Found("https://example.com/menu?table=12", null, true), new Found("Table 12 is ready", new Rect(0, 0, 9, 9), false), new Found("Point your phone at", new Rect(0, 20, 9, 29), false), new Found("the code for the menu", new Rect(0, 40, 9, 49), false))); return 0; });
            SystemClock.sleep(400); picture("scan");
            on(() -> { deck.show(Deck.CALC); return 0; }); SystemClock.sleep(300);
            for (String s : "1 2 × 8".split(" ")) tap(s);
            find("12×8=96"); SystemClock.sleep(400); picture("calculator");
            on(() -> { deck.show(0); return 0; }); tap("Fonts"); SystemClock.sleep(300); type("Good morning"); SystemClock.sleep(400); picture("fonts");
            on(() -> deck.goBack());
            on(() -> { deck.show(0); return 0; }); SystemClock.sleep(400);
            on(() -> { ((android.widget.ListView) Gboard.find(deck, v -> v instanceof android.widget.ListView)).setSelection(4); return 0; }); SystemClock.sleep(200);
            tap(on(() -> (View) Gboard.find(deck, y -> y instanceof TextView && ((TextView) y).getText().toString().startsWith("The whole")).getParent()), 600); SystemClock.sleep(250);
            tap("Edit"); find("Save"); SystemClock.sleep(300); picture("editor");
        }

        /** Down at the first place of the view, held so long, then over all others and up. */
        private void finger(View v, int hold, float... at) throws Exception {
            long t = SystemClock.uptimeMillis();
            int steps = 8;
            for (int i = 0; i <= (at.length / 2 - 1) * steps + 1; i++) {
                int leg = Math.min(at.length / 2 - 1, i / steps), next = Math.min(at.length / 2 - 1, leg + 1), a = i == 0 ? MotionEvent.ACTION_DOWN : i > (at.length / 2 - 1) * steps ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
                float part = i % steps / (float) steps, x = at[leg * 2] + (at[next * 2] - at[leg * 2]) * part, y = at[leg * 2 + 1] + (at[next * 2 + 1] - at[leg * 2 + 1]) * part;
                on(() -> {
                    int[] p = new int[2], s = new int[2];
                    v.getLocationInWindow(p); v.getLocationOnScreen(s);
                    if (a == MotionEvent.ACTION_DOWN) { fingerX = p[0]; fingerY = p[1]; }
                    MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, fingerX + x, fingerY + y, 0);
                    v.getRootView().dispatchTouchEvent(e);
                    e.recycle();
                    return 0;
                });
                SystemClock.sleep(i == 0 ? 30 + hold : 12);
            }
            SystemClock.sleep(150);
        }
        private int fingerX, fingerY;
        /** The pointers in the editor, pulled as with a finger. */
        private void pointers(EditText shown, InputConnection typing) throws Exception {
            on(() -> { shown.setText("one two three\nfour five"); shown.setSelection(0); return 0; }); SystemClock.sleep(100);
            Grips g = on(() -> (Grips) Gboard.find(shown.getRootView(), v -> v instanceof Grips));
            java.util.function.IntFunction<float[]> spot = i -> { android.text.Layout l = shown.getLayout(); int n = l.getLineForOffset(i); return new float[] { l.getPrimaryHorizontal(i) + shown.getTotalPaddingLeft(), (l.getLineTop(n) + l.getLineBottom(n)) / 2f + shown.getTotalPaddingTop() }; };
            Callable<String> is = () -> shown.getSelectionStart() + "-" + shown.getSelectionEnd() + " " + (g.grips[0].isShown() ? "|" : "") + (g.grips[1].isShown() ? "<" : "") + (g.grips[2].isShown() ? ">" : "");
            float[] a = spot.apply(5), b = spot.apply(11), c = spot.apply(18), d = spot.apply(1);
            String was = on(is);
            finger(shown, 0, a[0], a[1]); picture("pointer");
            check("a tap brings the pointer: " + was + ", " + on(is), was.equals("0-0 ") && on(is).equals("5-5 |"));
            View one = g.grips[Grips.CURSOR];
            float w = one.getWidth() / 2f, h = one.getHeight() / 2f;
            finger(one, 0, w, h, w + b[0] - a[0], h + 6);
            check("pulled along the line: " + on(is) + ", the keyboard has " + typing.getTextBeforeCursor(99, 0), on(is).equals("11-11 |") && "one two thr".contentEquals(typing.getTextBeforeCursor(99, 0)));
            finger(one, 0, w, h, w + c[0] - b[0], h + c[1] - b[1]);
            check("and into the next one: " + on(is), on(is).equals("18-18 |"));
            finger(shown, 0, d[0], d[1], a[0], a[1] + 4);
            check("a finger along the text takes the cursor with it: " + on(is), on(is).equals("5-5 |"));
            finger(shown, 700, a[0], a[1]); picture("selected");
            check("a held word is selected, a pointer at each end: " + on(is), on(is).equals("4-7 <>"));
            View end = g.grips[Grips.END], start = g.grips[Grips.START];
            float[] f = spot.apply(7), z = spot.apply(4), o = spot.apply(0);
            finger(end, 0, 20, h, 20 + c[0] - f[0], h + c[1] - f[1]);
            String more = on(is);
            finger(start, 0, 60, h, 60 + o[0] - z[0], h);
            check("both can be pulled: " + more + ", " + on(is), more.equals("4-18 <>") && on(is).equals("0-18 <>"));
            finger(end, 0, 20, h, -900, h - 200);
            check("one letter stays selected: " + on(is), on(is).equals("0-1 <>"));
            typing.commitText("O", 1); on(() -> 0); SystemClock.sleep(100);
            check("what is typed takes its place, and no pointer is in the way: " + on(() -> shown.getText().toString()) + " " + on(is), on(() -> shown.getText().toString()).equals("One two three\nfour five") && on(is).equals("1-1 "));
            on(() -> { shown.setText("سلام دنیا خوب"); shown.setSelection(0); return 0; }); SystemClock.sleep(100);
            float[] fa = spot.apply(6), first = spot.apply(5), after = spot.apply(9);
            finger(shown, 700, fa[0], fa[1]); picture("selected-persian");
            check("in Persian the first pointer is on the right, and they look away from each other: " + on(is), on(is).equals("5-9 <>") && first[0] > after[0] && start.getTranslationX() + start.getWidth() / 2f > first[0] && end.getTranslationX() + end.getWidth() / 2f < after[0]);
            finger(end, 0, 60, h, 60 + spot.apply(13)[0] - after[0], h);
            check("and pull the right way: " + on(is), on(is).equals("5-13 <>"));
            on(() -> { shown.setText("line\n".repeat(60)); shown.setSelection(0); return 0; }); SystemClock.sleep(100);
            finger(shown, 0, d[0], d[1]);
            long t = SystemClock.uptimeMillis();
            on(() -> { int[] p = new int[2]; one.getLocationInWindow(p); fingerX = p[0]; fingerY = p[1]; return 0; });
            for (int i = 0; i < 2; i++) { int k = i; on(() -> { one.getRootView().dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), k == 0 ? 0 : 2, fingerX + w, fingerY + h + k * 3000, 0)); return 0; }); }
            SystemClock.sleep(1200);
            int line = on(() -> shown.getLayout().getLineForOffset(shown.getSelectionStart()));
            on(() -> { one.getRootView().dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), 1, fingerX + w, fingerY + h, 0)); return 0; }); SystemClock.sleep(100);
            int there = on(shown::getScrollY);
            check("held below the text it goes on by itself: line " + line + ", scrolled " + there, line > 10 && there > 0);
            float[] low = { d[0], shown.getHeight() / 2f };
            finger(shown, 0, low[0], low[1], low[0] + 5, low[1] + 200);
            check("up and down it scrolls: " + on(shown::getScrollY), on(shown::getScrollY) < there);
        }

        /** The calculator, all pages by name, letters large and small, copy without a selection, and clips that go by themselves. */
        private void newer() throws Exception {
            Deck deck = open();
            EditText app = on(() -> new EditText(me));
            on(() -> { Keys.start(me.ime, app.onCreateInputConnection(new EditorInfo()), new EditorInfo(), false); return 0; });
            on(() -> { app.setText(""); deck.show(Deck.ALL); return 0; }); SystemClock.sleep(300); picture("all");
            tap("Calculator"); SystemClock.sleep(200);
            for (String s : "2 π × ( 3 + 1".split(" ")) tap(s);
            find("2π×(3+1)=25.1327412287"); picture("calculator"); tap("2π×(3+1)=25.1327412287"); SystemClock.sleep(300);
            check("the calculator writes the sum with its result: " + app.getText(), app.getText().toString().equals("2π×(3+1)=25.1327412287"));
            on(() -> { app.setText(""); return 0; });
            for (String s : "sin 3 0 Delete Delete Delete √ 1 6".split(" ")) tap(s);
            find("√16=4"); tap("4"); // the key, as the result has the same name and comes after it
            boolean key = on(() -> find(deck, "√164=12.8062484749")) != null;
            tap("12.8062484749"); SystemClock.sleep(300);
            check("or the result alone, and sin( goes at once: " + app.getText(), key && app.getText().toString().equals("12.8062484749") && on(() -> find(deck, "0")) != null);
            tap("+"); tap("−"); SystemClock.sleep(100);
            check("half a sum has no result", on(() -> find(deck, "+-")) != null);
            tap("Delete"); tap("Delete");

            on(() -> { app.setText("one two"); app.setSelection(7); deck.show(1); return 0; });
            String[] want = { "one Two", "one TWO", "one two" };
            StringBuilder was = new StringBuilder();
            boolean ok = true;
            for (String w : want) { tap("Upper or lower case"); deck.work.submit(() -> { }).get(); SystemClock.sleep(80); was.append(app.getText()).append(", "); ok &= app.getText().toString().equals(w); }
            on(() -> { app.setSelection(0, 7); return 0; });
            for (String w : new String[] { "One Two", "ONE TWO" }) { tap("Upper or lower case"); deck.work.submit(() -> { }).get(); SystemClock.sleep(80); was.append(app.getText()).append(", "); ok &= app.getText().toString().equals(w) && app.getSelectionStart() == 0 && app.getSelectionEnd() == 7; }
            check("letters large and small, of the word and of what is selected: " + was, ok);
            // what is copied goes no further than here: the real keyboard would keep it among the user's clips
            String[] copied = { "" };
            EditorInfo info = on(() -> me.ime.getCurrentInputEditorInfo());
            InputConnection real = on(() -> Keys.unwrap(Keys.started(me.ime)));
            on(() -> { Keys.start(me.ime, new android.view.inputmethod.InputConnectionWrapper(real, false) {
                @Override public boolean performContextMenuAction(int id) { if (id != android.R.id.copy) return super.performContextMenuAction(id); copied[0] = getSelectedText(0) + ""; return true; }
            }, info, false); return 0; });
            on(() -> { app.setSelection(3); return 0; }); tap("Copy"); deck.work.submit(() -> { }).get(); SystemClock.sleep(150);
            check("Copy with nothing selected takes all, the cursor stays: " + copied[0] + " " + app.getSelectionStart(), "ONE TWO".equals(copied[0]) && app.getSelectionStart() == 3 && app.getSelectionEnd() == 3);
            on(() -> { app.setSelection(1, 2); return 0; }); tap("Copy"); deck.work.submit(() -> { }).get(); SystemClock.sleep(150);
            check("and with a selection only that", "N".equals(copied[0]));
            on(() -> { Keys.start(me.ime, real, info, false); deck.show(-1); return 0; });

            StringBuilder board = new StringBuilder();
            deck.editor.copied = s -> { board.setLength(0); board.append(s); };
            deck.editor.held = () -> board;
            on(() -> { deck.editor.open(-1, "one two three"); return 0; }); find("Save"); SystemClock.sleep(400);
            View bar = find("Save");
            EditText f = on(() -> (EditText) Gboard.find(bar.getRootView(), v -> v instanceof EditText));
            boolean off = on(() -> !find(f.getRootView(), "Cut").isEnabled() && !find(f.getRootView(), "Copy").isEnabled());
            on(() -> { f.setSelection(4, 7); return 0; }); picture("editor-actions"); tap("Copy");
            String one = f.getText() + "|" + board;
            tap("Cut"); String two = f.getText() + "|" + board;
            on(() -> { f.setSelection(0); return 0; }); tap("Paste"); String three = f.getText() + "|" + f.getSelectionStart();
            tap("Select all"); tap("Paste"); String four = f.getText().toString();
            check("cut, copy and paste in the editor: " + off + " " + one + ", " + two + ", " + three + ", " + four, off && one.equals("one two three|two") && two.equals("one  three|two") && three.equals("twoone  three|3") && four.equals("two"));
            pointers(f, on(() -> Keys.unwrap(Keys.started(me.ime))));
            on(() -> { f.setText("two"); return 0; });
            InputConnection types = on(() -> Keys.unwrap(Keys.started(me.ime)));
            tap("Select all"); types.commitText("x", 1); tap("Paste"); SystemClock.sleep(100);
            check("and the keyboard goes on behind it: " + types.getTextBeforeCursor(99, 0), "xtwo".contentEquals(types.getTextBeforeCursor(99, 0)));
            on(() -> { deck.editor.open(-1, "word ".repeat(3000)); return 0; }); View nav = find("1 / 5"); SystemClock.sleep(300); picture("editor-parts");
            int high = on(() -> nav.getRootView().getHeight());
            check("a long one has a line more, for its parts: " + high + " px", high == deck.dp(298));
            tap("Cancel"); on(() -> { deck.show(1); return 0; });
            picture("edit");

            File conf = new File(getTargetContext().getFilesDir(), "nextboard.conf");
            on(() -> { deck.show(-1); return 0; });
            deck.work.submit(() -> { try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) {
                db.execSQL("DELETE FROM clips"); long day = 86_400_000, now = System.currentTimeMillis();
                for (int i = 0; i < 6; i++) db.execSQL("INSERT INTO clips(hash,size,time,pin,text,head) VALUES(?,1,?,?,?,?)", new Object[] { i, now - i * 2 * day, i == 5 ? 1 : 0, "t" + i, "t" + i });
            } }).get();
            java.nio.file.Files.write(conf.toPath(), "days=0\n".getBytes()); on(() -> { deck.show(0); return 0; }); deck.work.submit(() -> { }).get();
            String all = one("SELECT count(*) FROM clips");
            on(() -> { deck.show(-1); return 0; }); java.nio.file.Files.write(conf.toPath(), "days=7\n".getBytes()); on(() -> { deck.show(0); return 0; }); deck.work.submit(() -> { }).get();
            check("clips stay for a week when the user says so, pinned ones always: " + all + ", " + one("SELECT group_concat(text) FROM (SELECT text FROM clips ORDER BY _id)"), "6".equals(all) && "t0,t1,t2,t3,t5".equals(one("SELECT group_concat(text) FROM (SELECT text FROM clips ORDER BY _id)")));
            SystemClock.sleep(200); picture("clips");
            conf.delete();
        }

        private Deck open() throws Exception {
            Context c = getTargetContext();
            c.deleteDatabase("nextboard.db");
            for (String n : new String[] { "nextboard.conf", "nextboard.recent", "nextboard.font", "nextboard.emoji", "nextboard.style" }) new File(c.getFilesDir(), n).delete();
            File[] old = new File(c.getFilesDir(), "nextboard.pictures").listFiles();
            if (old != null) for (File f : old) f.delete();
            new File(c.getFilesDir(), "nextboard.shot").delete();
            Clips.shotsIn = new String[] { "Pictures/NBTEST/%", "-" };
            c.startActivity(new Intent(c, Stand.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), ActivityOptions.makeBasic().setLaunchDisplayId(Integer.parseInt(args.getString("display", "0"))).toBundle());
            for (int i = 0; i < 100 && (me == null || !on(() -> me.deck.isShown() && me.deck.place() != null)); i++) SystemClock.sleep(50);
            android.content.ClipboardManager board = me.getSystemService(android.content.ClipboardManager.class);
            before = on(board::getPrimaryClip);
            Keys.label = "NextBoard"; // the real keyboard would keep it among the user's clips
            // stand.sh ends a run after 80 seconds, then nobody would put it back
            main.postDelayed(() -> { if (before != null) board.setPrimaryClip(before); }, 72_000);
            return me.deck;
        }

        /** Whatever a keyboard does, the terminal has to show what the keyboard believes, by letters, backspaces and arrows only. */
        private void terminal(Deck deck) throws Exception {
            dev.nextboard.test.Term.Shell shell = on(() -> new dev.nextboard.test.Term.Shell(deck));
            // as from one app to another: what is said waits in the other one's queue, only a question waits for its answer
            InputConnection far = new InputConnectionWrapper(shell, false) {
                @Override public boolean commitText(CharSequence s, int n) { return main.post(() -> shell.commitText(s, n)); }
                @Override public boolean deleteSurroundingText(int a, int b) { return main.post(() -> shell.deleteSurroundingText(a, b)); }
                @Override public boolean sendKeyEvent(android.view.KeyEvent e) { return main.post(() -> shell.sendKeyEvent(e)); }
                @Override public int getCursorCapsMode(int m) { try { return android.os.Looper.getMainLooper().isCurrentThread() ? 0 : on(() -> shell.getCursorCapsMode(m)); } catch (Exception e) { throw new RuntimeException(e); } }
            };
            Callable<String> has = () -> { on(() -> 0); return on(shell::toString); }; // the keys too
            Terminal.Line l = on(() -> new Terminal.Line(deck, far, () -> { }));
            java.util.function.Supplier<String> says = () -> { int[] p = l.places(); String s = l.getEditable().toString(); return s.substring(0, p[1]) + "|" + s.substring(p[1]); };
            // a word as it is typed, the suggestion that is tapped, and a correction taken back
            for (String s : new String[] { "h", "he", "hel" }) l.setComposingText(s, 1);
            String typed = has.call();
            l.commitText("hello ", 1);
            l.setComposingText("teh", 1); l.beginBatchEdit(); l.commitText("the", 1); l.commitText(" ", 1); l.endBatchEdit();
            String fixed = has.call();
            l.beginBatchEdit(); l.deleteSurroundingText(4, 0); l.commitText("teh ", 1); l.endBatchEdit();
            check("terminal: letters at once, a suggestion, a correction and back: " + typed + " " + fixed + " " + has.call(), typed.equals("hel|") && fixed.equals("hello the |") && has.call().equals("hello teh |"));
            l.commitText("\n", 1); boolean empty = says.get().equals("|") && has.call().equals("|");
            far.commitText("old", 1);
            l.sendKeyEvent(Keys.event(0, android.view.KeyEvent.KEYCODE_DEL, 0));
            check("Enter ends the line, a backspace goes on in what is not ours: " + has.call(), empty && has.call().equals("ol|"));
            l.setComposingText("ab", 1); l.forget(); l.commitText("c", 1);
            check("after a tap in the terminal nothing old is touched: " + has.call(), has.call().equals("olabc|") && says.get().equals("c|"));
            l.commitText("\n", 1); has.call();
            android.content.ClipboardManager board = me.getSystemService(android.content.ClipboardManager.class);
            on(() -> { board.setPrimaryClip(android.content.ClipData.newPlainText("NextBoard", "/sdcard/a b.png")); return 0; });
            l.setComposingText("ls", 1); l.commitText("ls ", 1);
            l.performContextMenuAction(android.R.id.paste); l.commitText("!", 1);
            check("Gboard's paste is the terminal's own, and what is typed next comes after it: " + has.call(), has.call().equals("ls /sdcard/a b.png!|") && says.get().equals("!|"));
            all(deck, shell, l, has, board);
            java.util.Random r = new java.util.Random(7);
            String[] bits = { "a", "word", "سلام", "😀", "👩‍💻x", " ", "", "Ω≠", "aa" };
            on(() -> { shell.clear(); return 0; }); l.forget();
            int bad = 0;
            String first = "";
            for (int i = 0; i < 5000; i++) {
                int n = l.getEditable().length(), k = r.nextInt(8);
                String s = bits[r.nextInt(bits.length)];
                boolean many = r.nextInt(4) == 0;
                if (many) l.beginBatchEdit();
                if (k < 2) l.setComposingText(s, 1);
                else if (k == 2) l.commitText(s, 1);
                else if (k == 3) l.deleteSurroundingTextInCodePoints(Math.min(r.nextInt(3), l.getEditable().toString().codePointCount(0, l.places()[0])), 0);
                else if (k == 4) { int p = r.nextInt(n + 1); if (p < n && Character.isLowSurrogate(l.getEditable().charAt(p))) p--; l.setSelection(p, p); }
                else if (k == 5) { int p = r.nextInt(n + 1); if (p < n && Character.isLowSurrogate(l.getEditable().charAt(p))) p--; l.setComposingRegion(p, n); }
                else if (k == 6) l.finishComposingText();
                else l.setComposingText(s + bits[r.nextInt(bits.length)], 1);
                if (many) { l.commitText(" ", 1); l.endBatchEdit(); }
                if (!has.call().equals(says.get())) { if (bad++ == 0) first = "step " + i + " does " + k + ", terminal " + has.call() + ", keyboard " + says.get(); on(() -> { shell.clear(); return 0; }); l.forget(); }
                if (n > 60) { on(() -> { shell.clear(); return 0; }); l.forget(); }
            }
            // Ctrl from the page Keys and then C of the layout: Latin, Persian, Arabic, Russian, a capital one, Hebrew, Greek, Georgian, Thai, Korean
            StringBuilder wrong = new StringBuilder();
            for (String c : new String[] { "c", "ز", "ؤ", "с", "С", "ב", "ψ", "ც", "แ", "ㅊ" }) {
                on(() -> { Keys.start(me.ime, shell, new EditorInfo(), false); deck.show(2); shell.said = ""; return 0; });
                tap("Ctrl");
                on(() -> { me.ime.getCurrentInputConnection().commitText(c, 1); return 0; });
                has.call();
                String s = on(() -> shell.said);
                if (!s.equals("Ctrl KEYCODE_C")) wrong.append(c).append(" is ").append(s).append(", ");
                SystemClock.sleep(150); // it drops the same text said twice
            }
            on(() -> { deck.show(-1); return 0; });
            check("Ctrl and C in ten layouts " + wrong, wrong.length() == 0);
            check("5,000 things at random, " + bad + " times apart " + first, bad == 0);
        }

        /** Select all in a terminal: with the text field we make of it, and without. */
        private void all(Deck deck, dev.nextboard.test.Term.Shell shell, Terminal.Line l, Callable<String> has, android.content.ClipboardManager board) throws Exception {
            File conf = new File(getTargetContext().getFilesDir(), "nextboard.conf");
            EditorInfo raw = new EditorInfo(), text = new EditorInfo();
            raw.packageName = text.packageName = "dev.nextboard.test";
            text.inputType = 1;
            Callable<InputConnection> now = () -> me.ime.getCurrentInputConnection();
            Runnable select = () -> { try { on(() -> { deck.show(1); return 0; }); tap("Select all"); on(() -> 0); } catch (Exception e) { throw new RuntimeException(e); } };
            Callable<String> copied = () -> on(() -> String.valueOf(board.getPrimaryClip().getItemAt(0).getText()));
            for (InputConnection to : new InputConnection[] { l, shell }) {
                String as = to == l ? "with suggestions" : "only letters";
                on(() -> { shell.clear(); l.forget(); Keys.start(me.ime, to, to == l ? text : raw, false); return 0; });
                on(() -> now.call().commitText("one two", 1)); select.run();
                boolean lit = on(() -> deck.keys.all() && find(deck, "Select all").isSelected());
                on(() -> now.call().commitText("n", 1)); on(() -> now.call().commitText("ew", 1));
                String typed = has.call();
                select.run(); on(() -> { now.call().sendKeyEvent(Keys.event(0, android.view.KeyEvent.KEYCODE_DEL, 0)); return 0; });
                String gone = has.call();
                on(() -> now.call().commitText("ab", 1)); select.run();
                on(() -> { now.call().sendKeyEvent(Keys.event(0, android.view.KeyEvent.KEYCODE_DPAD_LEFT, 0)); return 0; }); has.call(); on(() -> now.call().commitText("c", 1));
                String moved = has.call();
                select.run(); on(() -> { deck.clips.write("clip"); return 0; }); SystemClock.sleep(150);
                String pasted = has.call();
                select.run(); tap("Select all"); on(() -> now.call().commitText("!", 1));
                check("select all, " + as + ": a letter, a backspace, an arrow, a clip, taken back: " + typed + " " + gone + " " + moved + " " + pasted + " " + has.call(),
                    lit && typed.equals("new|") && gone.equals("|") && moved.equals("ac|b") && pasted.equals("clip|") && has.call().equals("clip!|") && !on(() -> deck.keys.all()));
                on(() -> { board.setPrimaryClip(android.content.ClipData.newPlainText("NextBoard", "old")); return 0; });
                // what came before us is in the line too: nothing to copy, and Cut leaves it
                on(() -> { shell.clear(); l.forget(); return 0; }); on(() -> now.call().commitText("x", 1)); select.run(); tap("Cut");
                String kept = has.call() + copied.call();
                on(() -> { me.ime.getCurrentInputConnection().sendKeyEvent(Keys.event(0, android.view.KeyEvent.KEYCODE_ENTER, 0)); return 0; }); has.call();
                on(() -> now.call().commitText("ls -la", 1)); select.run(); tap("Copy"); String copy = has.call() + copied.call(); on(() -> 0);
                on(() -> { board.setPrimaryClip(android.content.ClipData.newPlainText("NextBoard", "old")); return 0; }); select.run(); tap("Cut");
                String cut = has.call() + copied.call();
                check("copy and cut, " + as + ": " + kept + " " + copy + " " + cut, kept.equals("x|old") && (to == l ? copy.equals("ls -la|ls -la") && cut.equals("|ls -la") : copy.equals("ls -la|old") && cut.equals("ls -la|old")));
                StringBuilder a = new StringBuilder();
                // the letter comes as a text, or as a key: Gboard does that with English letters where nothing is suggested
                for (boolean key : new boolean[] { false, true }) for (String set : new String[] { "0", "1" }) {
                    java.nio.file.Files.write(conf.toPath(), ("ctrla=" + set + "\n").getBytes());
                    on(() -> { shell.clear(); l.forget(); Keys.start(me.ime, to, to == l ? text : raw, false); return 0; });
                    on(() -> now.call().commitText("one", 1)); on(() -> { deck.show(2); return 0; }); tap("Ctrl");
                    // and that not on the main thread
                    if (key) for (int up : new int[] { 0, 1 }) on(now).sendKeyEvent(Keys.event(up, android.view.KeyEvent.KEYCODE_A, 0)); else on(() -> now.call().commitText("a", 1));
                    SystemClock.sleep(30); if (on(() -> find(deck, "All") != null)) a.append("All ");
                    a.append(has.call()).append(on(() -> shell.said)).append(' '); SystemClock.sleep(150);
                    on(() -> now.call().commitText("b", 1)); a.append(has.call()).append(' ');
                }
                StringBuilder s = new StringBuilder();
                for (String set : new String[] { "0", "1" }) {
                    java.nio.file.Files.write(conf.toPath(), ("enter=" + set + "\n").getBytes());
                    on(() -> { shell.clear(); l.forget(); Keys.start(me.ime, to, to == l ? text : raw, false); deck.show(-1); deck.show(1); return 0; });
                    on(() -> now.call().commitText("x", 1));
                    tap("Select"); s.append(has.call()).append(on(() -> find(deck, "Select").isSelected()) ? " lit " : " dark "); tap("↑"); has.call(); s.append(on(() -> shell.said)).append(", ");
                }
                check("Select, " + as + ", by the setting: " + s, s.toString().equals("x| lit Shift KEYCODE_DPAD_UP, | dark KEYCODE_DPAD_UP, "));
                conf.delete();
                check("Ctrl and A, " + as + ", by the setting: " + a, a.toString().equals("one|Ctrl KEYCODE_A oneb| All one|text b| ".repeat(2)));
            }
            // how Android 12 and 13 tell of a field; the later way is in every run with the real keyboard
            java.nio.file.Files.write(conf.toPath(), "term=1\n".getBytes());
            String old = on(() -> {
                Terminal.Line was = deck.terminal.line;
                Object[] a = { shell, raw, false, null };
                java.lang.reflect.Field last = Reflect.field(Deck.class, "last"); // attach does it in the real one
                last.set(null, deck);
                Terminal.first(me.ime, a);
                last.set(null, null);
                deck.terminal.line = was;
                return a[0].getClass().getSimpleName() + " " + ((EditorInfo) a[1]).inputType + " " + raw.inputType;
            });
            conf.delete();
            check("a phone that does not let us between: we start all the same", !Start.between(Object.class, null, new Object()).handleMessage(new android.os.Message()));
            check("Android 12 and 13 hear of a text field from the start: " + old, old.equals("Line " + (android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT) + " 0"));
            on(() -> { deck.show(-1); shell.clear(); l.forget(); return 0; }); SystemClock.sleep(100);
            // what was copied is a clip too, and the other checks count theirs
            SystemClock.sleep(500);
            deck.work.submit(() -> { try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL("DELETE FROM clips WHERE text='ls -la'"); } }).get();
        }

        /** Moonlight and its forks (com.limelight*): suggestions via KEYCODE_DEL and KEYCODE_ENTER, native PC Edit shortcuts, and Android clipboard chip paste. */
        private void moonlight(Deck deck) throws Exception {
            File conf = new File(getTargetContext().getFilesDir(), "nextboard.conf");
            EditorInfo ml = new EditorInfo(), fork = new EditorInfo(), smart = new EditorInfo(), field = new EditorInfo(), tx = new EditorInfo();
            ml.packageName = "com.limelight";
            fork.packageName = "com.limelight.noir";
            smart.packageName = "com.limelight.zenith";
            smart.inputType = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE;
            smart.imeOptions = EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;
            field.packageName = "com.limelight.zenith";
            field.inputType = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI;
            tx.packageName = "com.termux";
            check("moonlight package matching",
                Terminal.is(ml) && Terminal.isMoonlight(ml)
                && Terminal.is(fork) && Terminal.isMoonlight(fork)
                && !Terminal.is(smart) && !Terminal.isMoonlight(smart) && Terminal.isMoonlightSmart(smart)
                && !Terminal.is(field) && !Terminal.isMoonlight(field) && !Terminal.isMoonlightSmart(field)
                && Terminal.is(tx) && !Terminal.isMoonlight(tx));

            StringBuilder text = new StringBuilder();
            StringBuilder events = new StringBuilder();
            int[] at = { 0 };
            boolean[] badCtrl = { false };
            InputConnection fake = new BaseInputConnection(deck, false) {
                @Override public boolean commitText(CharSequence s, int n) {
                    String str = s.toString();
                    for (int i = 0; i < str.length(); i++) {
                        char ch = str.charAt(i);
                        if (ch == 127 || ch == 5 || ch == 21 || ch == '\n' || ch == '\r') badCtrl[0] = true;
                        text.insert(at[0]++, ch);
                    }
                    return true;
                }
                @Override public boolean sendKeyEvent(android.view.KeyEvent e) {
                    if (e.getAction() != android.view.KeyEvent.ACTION_DOWN || android.view.KeyEvent.isModifierKey(e.getKeyCode())) return true;
                    if (e.isCtrlPressed()) {
                        events.append("Ctrl+").append(android.view.KeyEvent.keyCodeToString(e.getKeyCode())).append(' ');
                        return true;
                    }
                    switch (e.getKeyCode()) {
                        case android.view.KeyEvent.KEYCODE_DEL:
                            if (at[0] > 0) { int d = at[0] - text.offsetByCodePoints(at[0], -1); text.delete(at[0] - d, at[0]); at[0] -= d; }
                            events.append("DEL ");
                            break;
                        case android.view.KeyEvent.KEYCODE_ENTER:
                            text.insert(at[0]++, '\n');
                            events.append("ENTER ");
                            break;
                        case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
                            if (at[0] > 0) at[0] = text.offsetByCodePoints(at[0], -1);
                            break;
                        case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                            if (at[0] < text.length()) at[0] = text.offsetByCodePoints(at[0], 1);
                            break;
                    }
                    return true;
                }
            };

            java.nio.file.Files.write(conf.toPath(), "term=1\n".getBytes());
            String firstInfo = on(() -> {
                Terminal.Line was = deck.terminal.line;
                Object[] a = { fake, fork, false, null };
                java.lang.reflect.Field last = Reflect.field(Deck.class, "last");
                last.set(null, deck);
                Terminal.first(me.ime, a);
                last.set(null, null);
                deck.terminal.line = was;
                EditorInfo out = (EditorInfo) a[1];
                int need = EditorInfo.IME_FLAG_NO_ENTER_ACTION | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
                return (a[0] instanceof Terminal.Line && ((Terminal.Line) a[0]).moonlight) + " " + ((out.imeOptions & need) == need);
            });
            conf.delete();
            check("moonlight Terminal.first sets moonlight line and no-fullscreen flags: " + firstInfo, firstInfo.equals("true true"));

            Terminal.Line l = on(() -> new Terminal.Line(deck, fake, () -> { }, true));
            for (String s : new String[] { "h", "he", "hel" }) l.setComposingText(s, 1);
            l.commitText("hello ", 1);
            l.setComposingText("teh", 1); l.beginBatchEdit(); l.commitText("the", 1); l.commitText(" ", 1); l.endBatchEdit();
            String fixed = text.toString();
            l.beginBatchEdit(); l.deleteSurroundingText(4, 0); l.commitText("teh ", 1); l.endBatchEdit();
            String undone = text.toString();
            l.commitText("a\r\nb\nc", 1);
            String lines = text.toString();
            l.deleteSurroundingText(1, 0);
            l.deleteSurroundingTextInCodePoints(1, 0);
            String afterDel = text.toString();
            android.content.ClipboardManager board = me.getSystemService(android.content.ClipboardManager.class);
            on(() -> { board.setPrimaryClip(android.content.ClipData.newPlainText("NextBoard", "one\ntwo")); return 0; });
            l.performContextMenuAction(android.R.id.paste);
            String afterPaste = text.toString();
            check("moonlight typing, correction, newlines, delete, and chip paste: " + fixed + " | " + undone + " | " + afterPaste + " | bad=" + badCtrl[0],
                !badCtrl[0] && fixed.equals("hello the ") && undone.equals("hello teh ") && lines.equals("hello teh a\nb\nc") && afterDel.equals("hello teh a\nb") && afterPaste.equals("hello teh a\nbone\ntwo"));

            // Edit page native PC shortcuts, Select stays selection mode (even with enter=1), and Ctrl+A passthrough in Moonlight
            EditorInfo mlText = Emoji.copy(fork);
            mlText.inputType = android.text.InputType.TYPE_CLASS_TEXT;
            events.setLength(0);
            java.nio.file.Files.write(conf.toPath(), "ctrla=1\nenter=1\n".getBytes());
            on(() -> { Keys.start(me.ime, l, mlText, false); deck.show(1); return 0; });
            for (String b : new String[] { "Select all", "Cut", "Copy", "Paste", "Undo", "Redo", "Select" }) tap(b);
            boolean mlSelectLit = on(() -> find(deck, "Select").isSelected());
            boolean noFakeAll = !on(() -> deck.keys.all());
            on(() -> { deck.show(2); return 0; });
            tap("Ctrl");
            on(() -> { me.ime.getCurrentInputConnection().commitText("a", 1); return 0; });
            SystemClock.sleep(150);
            // Ctrl+Space and Turkish letters map to matching computer keys
            tap("Ctrl");
            on(() -> { me.ime.getCurrentInputConnection().commitText(" ", 1); return 0; });
            SystemClock.sleep(150);
            boolean turkishOk = Keys.onComputer('ı') == 'i' && Keys.onComputer('İ') == 'I'
                && Keys.onComputer('ğ') == '[' && Keys.onComputer('ü') == ']'
                && Keys.onComputer('ş') == ';' && Keys.onComputer('ö') == ',' && Keys.onComputer('ç') == '.';
            conf.delete();
            on(() -> { deck.show(-1); l.forget(); return 0; });
            String ev = events.toString().trim();
            check("moonlight edit shortcuts, select stays selection, native ctrl+a, ctrl+space, and turkish map: " + ev,
                noFakeAll && mlSelectLit && turkishOk && ev.equals("Ctrl+KEYCODE_A Ctrl+KEYCODE_X Ctrl+KEYCODE_C Ctrl+KEYCODE_V Ctrl+KEYCODE_Z Ctrl+KEYCODE_Y Ctrl+KEYCODE_A Ctrl+KEYCODE_SPACE"));

            // Zenith smartKeyboard mode: no Terminal.Line wrapping, Edit shortcuts work, Select stays selection, and paste=1 commits text directly (including newlines)
            events.setLength(0);
            StringBuilder smartText = new StringBuilder();
            InputConnection smartFake = new BaseInputConnection(deck, false) {
                @Override public boolean commitText(CharSequence s, int n) { smartText.append(s); return true; }
                @Override public boolean sendKeyEvent(android.view.KeyEvent e) {
                    if (e.getAction() != android.view.KeyEvent.ACTION_DOWN || android.view.KeyEvent.isModifierKey(e.getKeyCode())) return true;
                    if (e.isCtrlPressed()) events.append("Ctrl+").append(android.view.KeyEvent.keyCodeToString(e.getKeyCode())).append(' ');
                    else if (e.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER) events.append("ENTER ");
                    return true;
                }
            };
            java.nio.file.Files.write(conf.toPath(), "paste=1\nenter=1\n".getBytes());
            on(() -> { Keys.start(me.ime, smartFake, smart, false); deck.show(1); return 0; });
            for (String b : new String[] { "Select all", "Copy", "Paste", "Select" }) tap(b);
            boolean smartSelectLit = on(() -> find(deck, "Select").isSelected());
            on(() -> { deck.clips.write("clip\nline"); return 0; });
            SystemClock.sleep(150);
            conf.delete();
            on(() -> { deck.show(-1); return 0; });
            check("moonlight smart keyboard edit shortcuts, select stays selection, and paste=1 direct commit: " + events.toString().trim() + " | " + smartText,
                smartSelectLit && events.toString().trim().equals("Ctrl+KEYCODE_A Ctrl+KEYCODE_C Ctrl+KEYCODE_V") && smartText.toString().equals("clip\nline"));

            // Custom package lists from Web UI: term_apps, remote_apps, keys_apps, keys_only, keys_auto
            EditorInfo customTerm = new EditorInfo(), customRemote = new EditorInfo(), other = new EditorInfo();
            customTerm.packageName = "org.connectbot";
            customRemote.packageName = "com.realvnc.viewer.android";
            other.packageName = "com.example.chat";
            java.nio.file.Files.write(conf.toPath(), "term_apps=org.connectbot\nremote_apps=com.realvnc.*\nkeys_apps=com.realvnc.*,com.limelight*\nkeys_only=1\nkeys_auto=1\n".getBytes());
            boolean customMatch = Terminal.matches("com.realvnc.viewer.android", "com.realvnc.*, com.limelight*")
                && !Terminal.matches("com.example.chat", "com.realvnc.*, com.limelight*")
                && Terminal.is(me.ime, customTerm) && !Terminal.isMoonlight(me.ime, customTerm)
                && Terminal.is(me.ime, customRemote) && Terminal.isMoonlight(me.ime, customRemote)
                && !Terminal.is(me.ime, other) && !Terminal.isMoonlight(me.ime, other);
            boolean keysPerApp = on(() -> {
                Keys.start(me.ime, fake, other, false);
                deck.watchApp();
                boolean hiddenOther = !deck.keysShown() && !deck.isOpen(2);
                Keys.start(me.ime, new BaseInputConnection(deck, false), customRemote, false);
                deck.watchApp();
                boolean shownRemote = deck.keysShown();
                return hiddenOther && shownRemote;
            });
            SystemClock.sleep(100);
            boolean autoOpened = on(() -> deck.isOpen(2));
            conf.delete();
            on(() -> { deck.show(-1); Keys.start(me.ime, fake, other, false); deck.watchApp(); return 0; });
            check("custom term_apps, remote_apps, and per-app PC keys interface", customMatch && keysPerApp && autoOpened);

            // Floating keyboard: a hidden docked keyboard_holder before a visible floating one with the same id
            boolean floatingFound = on(() -> {
                int id = me.getResources().getIdentifier("keyboard_holder", "id", me.getPackageName());
                FrameLayout root = new FrameLayout(me);
                View docked = new View(me); docked.setId(id); docked.setVisibility(View.GONE);
                View floating = new View(me); floating.setId(id);
                root.addView(docked); root.addView(floating);
                root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, 1080, 1000);
                // attach temporarily so isShown() is true
                ViewGroup parent = (ViewGroup) deck.getParent();
                parent.addView(root, new FrameLayout.LayoutParams(500, 400));
                root.measure(View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
                root.layout(100, 100, 600, 500);
                floating.layout(0, 0, 500, 400);
                View found = new Gboard(me, root).named("keyboard_holder");
                root.setScaleX(0.75f);
                root.setScaleY(0.8f);
                Rect scaled = Gboard.at(floating);
                boolean scaleOk = Math.abs(Gboard.scaleX(floating) - 0.75f) < 0.02f
                    && Math.abs(Gboard.scaleY(floating) - 0.8f) < 0.02f
                    && Math.abs(scaled.width() - 375) <= 2
                    && Math.abs(scaled.height() - 320) <= 2;
                parent.removeView(root);
                return found == floating && scaleOk;
            });
            check("floating keyboard finds visible keyboard_holder and accounts for ancestor scaling", floatingFound);

            // SpaceCursor: short tap & vertical drag pass through, horizontal drag cancels Gboard and streams DPAD keys with active modifiers
            StringBuilder scLog = new StringBuilder();
            int[] scMods = { 0 };
            InputConnection scFake = new BaseInputConnection(deck, false) {
                @Override public boolean sendKeyEvent(android.view.KeyEvent e) {
                    int code = e.getKeyCode();
                    if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                        if (code == android.view.KeyEvent.KEYCODE_CTRL_LEFT) { scMods[0]++; scLog.append("CTRL_DN "); }
                        else if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) scLog.append(e.isCtrlPressed() ? "C_L " : "L ");
                        else if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) scLog.append(e.isCtrlPressed() ? "C_R " : "R ");
                    } else if (e.getAction() == android.view.KeyEvent.ACTION_UP && code == android.view.KeyEvent.KEYCODE_CTRL_LEFT) {
                        scMods[0]--; scLog.append("CTRL_UP ");
                    }
                    return true;
                }
            };
            boolean[] scPass = { false };
            int[] scCenter = new int[2];
            boolean passThroughOk = on(() -> {
                ViewGroup parent = (ViewGroup) deck.getParent();
                int spaceId = me.getResources().getIdentifier("key_pos_space", "id", me.getPackageName());
                View space = new View(me);
                space.setId(spaceId);
                parent.addView(space, new FrameLayout.LayoutParams(600, 120));
                space.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
                space.layout(200, 1000, 800, 1120);
                Rect box = Gboard.at(space);
                scCenter[0] = box.centerX();
                scCenter[1] = box.centerY();
                Gboard gb = new Gboard(me, parent);
                Keys.start(me.ime, scFake, smart, false);
                long t = SystemClock.uptimeMillis();
                // 1) Short tap passes through untouched
                MotionEvent d1 = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, scCenter[0], scCenter[1], 0);
                MotionEvent u1 = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, scCenter[0] + 2, scCenter[1], 0);
                boolean tapOk = deck.spaceCursor.onTouch(d1, gb, true) == d1 && deck.spaceCursor.onTouch(u1, gb, true) == u1;
                d1.recycle(); u1.recycle();
                // 2) Vertical swipe passes through untouched
                MotionEvent d2 = MotionEvent.obtain(t + 60, t + 60, MotionEvent.ACTION_DOWN, scCenter[0], scCenter[1], 0);
                MotionEvent m2 = MotionEvent.obtain(t + 60, t + 90, MotionEvent.ACTION_MOVE, scCenter[0], scCenter[1] - deck.dp(24), 0);
                MotionEvent u2 = MotionEvent.obtain(t + 60, t + 110, MotionEvent.ACTION_UP, scCenter[0], scCenter[1] - deck.dp(30), 0);
                boolean vertOk = deck.spaceCursor.onTouch(d2, gb, true) == d2 && deck.spaceCursor.onTouch(m2, gb, true) == m2 && deck.spaceCursor.onTouch(u2, gb, true) == u2;
                d2.recycle(); m2.recycle(); u2.recycle();
                // 3) Horizontal drag with Ctrl cancels Gboard and starts streaming
                deck.show(2);
                return tapOk && vertOk;
            });
            tap("Ctrl");
            on(() -> { deck.show(-1); return 0; });
            boolean dragOk = on(() -> {
                ViewGroup parent = (ViewGroup) deck.getParent();
                Gboard gb = new Gboard(me, parent);
                long t = SystemClock.uptimeMillis();
                MotionEvent d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, scCenter[0], scCenter[1], 0);
                float x1 = scCenter[0] - deck.dp(10);
                MotionEvent m1 = MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x1, scCenter[1], 0);
                boolean ok1 = deck.spaceCursor.onTouch(d, gb, true) == d;
                MotionEvent out1 = deck.spaceCursor.onTouch(m1, gb, true);
                boolean ok2 = out1 != null && out1 != m1 && out1.getActionMasked() == MotionEvent.ACTION_CANCEL;
                if (out1 != null && out1 != m1) out1.recycle();
                // Scrub further left by 20dp -> 2 more left steps
                float x2 = x1 - deck.dp(20);
                MotionEvent m2 = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_MOVE, x2, scCenter[1], 0);
                boolean ok3 = deck.spaceCursor.onTouch(m2, gb, true) == null;
                d.recycle(); m1.recycle(); m2.recycle();
                return ok1 && ok2 && ok3;
            });
            int afterLeft = scLog.length();
            // Holding finger stationary must emit zero extra steps
            SystemClock.sleep(260);
            boolean stationarySilent = scLog.length() == afterLeft;
            // Reversing right by 10dp immediately emits a right step without crossing anchor
            on(() -> {
                ViewGroup parent = (ViewGroup) deck.getParent();
                Gboard gb = new Gboard(me, parent);
                long t = SystemClock.uptimeMillis();
                float x3 = scCenter[0] - deck.dp(20);
                MotionEvent m3 = MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, x3, scCenter[1], 0);
                MotionEvent u = MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, x3, scCenter[1], 0);
                boolean ok3 = deck.spaceCursor.onTouch(m3, gb, true) == null;
                boolean ok4 = deck.spaceCursor.onTouch(u, gb, true) == null;
                m3.recycle(); u.recycle();
                View space = parent.findViewById(me.getResources().getIdentifier("key_pos_space", "id", me.getPackageName()));
                if (space != null) parent.removeView(space);
                scPass[0] = ok3 && ok4;
                return 0;
            });
            String scOut = scLog.toString().trim();
            check("spacebar cursor scrubs linearly with movement, stops when stationary, reverses immediately, and releases Ctrl: " + scOut,
                passThroughOk && dragOk && stationarySilent && scPass[0] && scMods[0] == 0
                && scOut.equals("CTRL_DN C_L C_L C_L C_R CTRL_UP"));
        }

        private void all() throws Exception {
            Context c = getTargetContext();
            Deck deck = open();
            terminal(deck);
            moonlight(deck);
            EditText app = on(() -> new EditText(me));
            on(() -> { Keys.start(me.ime, app.onCreateInputConnection(new EditorInfo()), new EditorInfo(), false); return 0; });
            main.post(() -> { last = SystemClock.uptimeMillis(); beat.run(); });

            long t0 = SystemClock.uptimeMillis();
            on(() -> { deck.show(Deck.SYMBOLS); return 0; });
            find("=>");
            check("all symbols are there after " + (SystemClock.uptimeMillis() - t0) + " ms, held up " + stall() + " ms", true);
            picture("symbols");
            tab("Cute"); SystemClock.sleep(200); picture("cute"); stall();
            tap("ツ"); tap("☻");
            check("signs are typed: " + app.getText(), app.getText().toString().equals("ツ☻"));
            View quick = find("シ");
            on(() -> {
                int[] p = new int[2];
                quick.getLocationInWindow(p);
                long now = SystemClock.uptimeMillis();
                for (int m : new int[] { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP }) quick.getRootView().dispatchTouchEvent(MotionEvent.obtain(now, now, m, p[0] + 60, p[1] + 60, 0));
                return 0;
            });
            SystemClock.sleep(100);
            check("a tap of no length too", app.getText().toString().endsWith("シ"));
            tab("Hearts and stars"); tap("❥");
            check("the tab goes to its group", app.getText().toString().endsWith("❥"));
            check("symbols hold up the keyboard for " + stall() + " ms", true);

            on(() -> { java.nio.file.Files.write(new File(c.getFilesDir(), "nextboard.conf").toPath(), "greek=1\ncute=0\nclips=3\n".getBytes()); deck.show(-1); deck.show(Deck.SYMBOLS); return 0; });
            SystemClock.sleep(900);
            find("Greek");
            check("the settings count from the next opening on", on(() -> Gboard.find(deck, v -> "Cute".contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) == null));
            find("Recent");
            SystemClock.sleep(300); // the bar is made anew when the page opens
            // what is seen of every icon in the bar is in the middle of its place, measured in the drawn picture
            String off = on(() -> {
                StringBuilder far = new StringBuilder();
                View first = Gboard.find(deck, v -> v instanceof Sign && "Recent".contentEquals(String.valueOf(v.getContentDescription())));
                android.view.ViewGroup bar = (android.view.ViewGroup) first.getParent();
                java.util.List<View> all = new java.util.ArrayList<>(java.util.List.of(Gboard.find(deck, v -> v instanceof Sign && Sign.SEARCH.contentEquals(((TextView) v).getText()))));
                for (int i = 0; i < bar.getChildCount(); i++) all.add(bar.getChildAt(i));
                for (View v : all) {
                    int w = v.getWidth(), h = v.getHeight(), l = w, r = 0, o = h, u = 0;
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    android.graphics.drawable.Drawable had = v.getBackground();
                    Canvas on = new Canvas(b);
                    on.translate(-v.getScrollX(), -v.getScrollY()); // a text of one line is scrolled in itself
                    v.setBackground(null); v.draw(on); v.setBackground(had);
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (b.getPixel(x, y) >>> 24 > 60) { l = Math.min(l, x); r = Math.max(r, x + 1); o = Math.min(o, y); u = Math.max(u, y + 1); }
                    float dx = Math.abs(l + r - w) / 2f / deck.dp(1), dy = Math.abs(o + u - h) / 2f / deck.dp(1);
                    if (dx > 1 || dy > 1 || r <= l) far.append(" ").append(((TextView) v).getText()).append(" ").append(dx).append("/").append(dy).append(r <= l ? " nothing drawn, " + w + "x" + h : "");
                }
                return all.size() + " icons" + far;
            });
            check("every icon of the bar is in the middle, not more than 1 dp off: " + off, off.endsWith("icons"));
            tab("Everything else"); SystemClock.sleep(200); picture("rest");
            tab("Recent");

            tap("Search symbols"); SystemClock.sleep(300);
            type("arrows doub"); find("⇒"); long f = stall(); picture("search");
            check("search in all symbols holds up for " + f + " ms", f < 300);
            check("more signs are made than are seen, and not all: " + on(() -> ((android.view.ViewGroup) strip().getChildAt(0)).getChildCount()) + " of " + cards(), on(() -> ((android.view.ViewGroup) strip().getChildAt(0)).getChildCount()) >= Math.min(24, cards()));
            tap("⇒");
            check("a found sign goes to the app: " + app.getText(), app.getText().toString().endsWith("⇒") && !on(() -> deck.editor.searches(Deck.SYMBOLS)));

            StringBuilder odd = new StringBuilder("odd ");
            java.util.Random r = new java.util.Random(1);
            int[] some = { 0x202e, 0x202c, 0x200f, 0x301, 0x489, 0x1F468, 0x200d, 0x1F469, 0xfe0f, 0x0a, 0x20, 0x41, 0x6cc, 0x200c, 0x2028, 0xfdfd };
            for (int i = 0; i < 250_000; i++) odd.appendCodePoint(some[r.nextInt(some.length)]);
            String[] clips = { "plain one two three", "big " + "Hello from a chat, line after line سلام\n".repeat(35_000), "marks z" + "\u0301\u0489\u0336".repeat(100_000), odd.toString(),
                "families " + "\ud83d\udc68\u200d\ud83d\udc69\u200d".repeat(40_000), "oneword " + "x".repeat(400_000), "manylines" + "\na".repeat(150_000) };
            for (int i = clips.length - 1; i >= 0; i--) { deck.clips.update(-1, clips[i]); SystemClock.sleep(20); }
            deck.work.submit(() -> { }).get();
            check("saving seven clips holds it up for " + stall() + " ms", true);
            on(() -> { deck.show(0); return 0; });
            SystemClock.sleep(400);
            long s = stall();
            picture("cards");
            check("every page has an icon with a name, all on the screen", on(() -> {
                for (String n : new String[] { "Clipboard", "Edit", "Keys", "Symbols", "Fonts", "Scan", "Calculator" }) {
                    View v = find(deck, n);
                    android.graphics.Rect at = new android.graphics.Rect();
                    if (v == null || v.getTooltipText() == null || !v.getGlobalVisibleRect(at) || at.width() < v.getWidth() || v.isSelected() != n.equals("Clipboard")) return false;
                }
                return true;
            }));
            File chosen = new File(getTargetContext().getFilesDir(), "nextboard.conf");
            byte[] kept = chosen.exists() ? java.nio.file.Files.readAllBytes(chosen.toPath()) : new byte[0];
            Callable<Boolean> right = () -> { int[] abc = new int[2], scan = new int[2]; find(deck, "ABC").getLocationOnScreen(abc); find(deck, "Scan").getLocationOnScreen(scan); return abc[0] > scan[0]; };
            boolean first = on(right);
            java.nio.file.Files.write(chosen.toPath(), (new String(kept) + "left=1\n").getBytes());
            on(() -> { deck.refreshBar(); return 0; }); SystemClock.sleep(200); picture("left");
            check("ABC is on the right, on the left when chosen", first && !on(right));
            java.nio.file.Files.write(chosen.toPath(), kept);
            on(() -> { deck.refreshBar(); return 0; }); SystemClock.sleep(200); stall();
            check("the list of them: " + s + " ms", s < 200);
            for (int i = 0; i < clips.length; i++) {
                int id = clips.length - i;
                String word = clips[i].split("[ \n]")[0];
                int n = i;
                // the third stays where it is, half below the edge: its buttons have to come into view
                on(() -> { android.widget.ListView l = (android.widget.ListView) Gboard.find(deck, v -> v instanceof android.widget.ListView); if (n != 2) l.setSelection(n + 1); else l.setSelectionFromTop(n + 1, l.getHeight() - deck.dp(60)); return 0; });
                SystemClock.sleep(200);
                View card = on(() -> (View) Gboard.find(deck, y -> y instanceof TextView && ((TextView) y).getText().toString().startsWith(word)).getParent());
                stall();
                tap(card, 600);
                SystemClock.sleep(250);
                if (i == 0 || i == 2) picture("buttons" + i);
                tap("Edit"); find("Save");
                SystemClock.sleep(250);
                if (i > 0) { tap("›"); }
                on(() -> { me.ime.getCurrentInputConnection().commitText("NEW", 1); return 0; });
                SystemClock.sleep(150);
                picture("edit-" + word);
                tap("Save");
                deck.work.submit(() -> { }).get();
                s = stall();
                String now = text(id), was = clips[i];
                int at = now.indexOf("NEW");
                check(word + ", " + was.length() + " characters: held up " + s + " ms, NEW at " + at, at >= 0 && (now.substring(0, at) + now.substring(at + 3)).equals(was) && s < 300);
            }

            // a long text pasted into the editor, and Cancel
            tap((View) on(() -> (View) Gboard.find(deck, y -> y instanceof TextView && ((TextView) y).getText().toString().contains("plain")).getParent()), 600);
            tap("Edit"); find("Save"); SystemClock.sleep(200); stall();
            on(() -> { me.ime.getCurrentInputConnection().commitText("0123456789".repeat(5000), 1); return 0; });
            SystemClock.sleep(200);
            String parts = on(() -> ((TextView) Gboard.find(roots().get(0), v -> v instanceof TextView && ((TextView) v).getText().toString().contains(" / "))).getText().toString());
            s = stall();
            check("50,000 characters pasted into it are parts now, " + parts + ", " + s + " ms", parts.endsWith("49") && s < 300);
            tap("Cancel");
            check("Cancel changes nothing", text(clips.length).equals(clips[0] + "NEW"));
            check("the keyboard types to the app again", on(() -> { me.ime.getCurrentInputConnection().commitText("!", 1); return app.getText().toString().endsWith("!"); }));
            // the keyboard goes away in the middle
            tap((View) on(() -> (View) Gboard.find(deck, y -> y instanceof TextView && ((TextView) y).getText().toString().contains("plain")).getParent()), 600);
            tap("Edit"); find("Save"); SystemClock.sleep(150);
            on(() -> { me.ime.getCurrentInputConnection().commitText("KEPT", 1); deck.editor.detach(); me.ime.getCurrentInputConnection().commitText("?", 1); return 0; });
            check("away: the app has it", app.getText().toString().endsWith("!?"));
            on(() -> { deck.editor.attach(); return 0; });
            SystemClock.sleep(200);
            check("back: the edit is still there", on(() -> Gboard.find(roots().get(0), v -> v instanceof EditText && ((EditText) v).getText().toString().endsWith("KEPT")) != null));
            {
            EditText shown = on(() -> (EditText) Gboard.find(roots().get(0), v -> v instanceof EditText));
            // Gboard asks on a thread of its own, and its main one waits for the answer
            String[] said = { "" };
            long held = on(() -> {
                InputConnection i = me.ime.getCurrentInputConnection();
                long t = SystemClock.uptimeMillis();
                Thread x = new Thread(() -> {
                    i.setSelection(0, 5);
                    for (int k : new int[] { 0, 1 }) i.sendKeyEvent(Keys.event(k, android.view.KeyEvent.KEYCODE_DEL, 0));
                    i.setComposingText("hel", 1); i.commitText("hello 👩‍💻", 1);
                    for (int k : new int[] { 0, 1 }) i.sendKeyEvent(Keys.event(k, android.view.KeyEvent.KEYCODE_DEL, 0));
                    said[0] = i.getTextBeforeCursor(600, 0) + "|" + i.getTextAfterCursor(4, 0);
                });
                x.start(); x.join(8000);
                return SystemClock.uptimeMillis() - t;
            });
            SystemClock.sleep(150);
            check("a word deleted while the main thread waits: " + held + " ms, " + said[0], held < 300 && said[0].equals("hello | one") && on(() -> shown.getText().toString()).startsWith("hello  one"));
            // whatever is written from there, the field ends up as one that Android serves itself
            EditText own = on(() -> { EditText e = new EditText(me); e.setInputType(shown.getInputType()); e.setText(shown.getText().toString()); e.setSelection(shown.getSelectionStart()); return e; });
            InputConnection typing = me.ime.getCurrentInputConnection(), real = on(() -> own.onCreateInputConnection(new EditorInfo()));
            java.util.Random dice = new java.util.Random(5);
            String[] words = { "a", "word", "سلام", "👩‍💻", " ", "\n", "é", "x👍🏽y" };
            String wrong = "";
            for (int i = 0; i < 500 && wrong.isEmpty(); i++) {
                int k = dice.nextInt(9), n = on(own::length), from = dice.nextInt(n + 1), to = Math.min(n, from + dice.nextInt(4));
                String w = words[dice.nextInt(words.length)];
                for (InputConnection x : new InputConnection[] { typing, real }) {
                    Callable<Object> go = () -> {
                        switch (k) {
                            case 0: return x.commitText(w, 1);
                            case 1: case 2: return x.setComposingText(w, 1);
                            case 3: return x.finishComposingText();
                            case 4: return x.deleteSurroundingText(from % 3, to % 2);
                            case 5: return x.setSelection(from, to);
                            case 6: return x.setComposingRegion(from, to);
                            case 7: x.beginBatchEdit(); x.deleteSurroundingText(1, 0); x.commitText(w, 1); return x.endBatchEdit();
                            default: return x == typing ? x.sendKeyEvent(Keys.event(0, android.view.KeyEvent.KEYCODE_DEL, 0)) : own.onKeyDown(android.view.KeyEvent.KEYCODE_DEL, Keys.event(0, android.view.KeyEvent.KEYCODE_DEL, 0));
                        }
                    };
                    if (x == typing) go.call(); else on(go);
                }
                String now = typing.getTextBeforeCursor(9999, 0) + "|" + typing.getTextAfterCursor(9999, 0), is = on(() -> real.getTextBeforeCursor(9999, 0) + "|" + real.getTextAfterCursor(9999, 0));
                if (!now.equals(is)) wrong = i + " after " + k + ": [" + now + "] and not [" + is + "]";
            }
            SystemClock.sleep(150);
            if (wrong.isEmpty() && !on(() -> shown.getText().toString() + shown.getSelectionStart() + "-" + shown.getSelectionEnd()).equals(on(() -> own.getText().toString() + own.getSelectionStart() + "-" + own.getSelectionEnd()))) wrong = "what is seen is not what was written";
            check("500 changes from another thread, the same as in a field of Android's: " + wrong, wrong.isEmpty());
            // and the other way: a paste and a tap in the field itself
            on(() -> { shown.setText("one two"); shown.setSelection(3); return 0; });
            check("the keyboard knows of a tap in it: " + typing.getTextBeforeCursor(99, 0), "one".contentEquals(typing.getTextBeforeCursor(99, 0)));
            typing.commitText("!", 1); on(() -> 0);
            check("and writes there: " + on(() -> shown.getText().toString()), on(() -> shown.getText().toString().equals("one! two")));
            }
            tap("Cancel");

            tap("Search clips"); SystemClock.sleep(300); stall();
            type("TWO thr"); deck.work.submit(() -> { }).get(); SystemClock.sleep(150); s = stall(); picture("clip-search");
            check("search in clips holds up for " + s + " ms, found " + cards(), s < 300 && cards() == 1);
            check("Back from the search goes to the clips, from there to the letters, then it is the keyboard's", on(() -> { boolean a = deck.goBack() && deck.isOpen(0) && !deck.editor.shown(), b = deck.goBack() && deck.isOpen(-1); return a && b && !deck.goBack(); }));
            on(() -> { deck.show(0); return 0; }); tap("Search clips"); SystemClock.sleep(300); type("TWO thr%"); deck.work.submit(() -> { }).get(); SystemClock.sleep(150);
            check("what is looked for takes little of the screen: " + on(() -> roots().get(0).getHeight() / deck.dp(1)) + " dp", on(() -> roots().get(0).getHeight() <= deck.dp(110)));
            check("a percent sign is only itself", cards() == 0 && find("Nothing found") != null);
            on(() -> me.ime.getCurrentInputConnection().deleteSurroundingText(1, 0)); SystemClock.sleep(300);
            tap((View) on(() -> (View) Gboard.find(roots().get(0), y -> y instanceof TextView && !(y instanceof EditText) && ((TextView) y).getText().toString().contains("plain"))), 0);
            deck.work.submit(() -> { }).get(); SystemClock.sleep(200);
            check("a found clip goes to the app", app.getText().toString().endsWith("!?plain one two threeNEW"));

            // held, a found one opens on the page, where Edit and Delete are
            on(() -> { deck.show(0); return 0; }); tap("Search clips"); SystemClock.sleep(300); type("TWO thr"); deck.work.submit(() -> { }).get(); SystemClock.sleep(200);
            on(() -> strip().first().performLongClick()); deck.work.submit(() -> { }).get(); SystemClock.sleep(300); picture("found-held");
            check("a found clip that is held opens on the page", on(() -> deck.isOpen(0) && !deck.editor.shown() && Gboard.find(deck, y -> y instanceof TextView && "Edit".contentEquals(((TextView) y).getText()) && y.isShown() && y.getHeight() > 0 && ((View) y.getParent()).getVisibility() == View.VISIBLE && Gboard.find((View) y.getParent().getParent(), z -> z instanceof TextView && ((TextView) z).getText().toString().contains("plain")) != null) != null));
            on(() -> { deck.show(-1); return 0; });

            deck.work.submit(() -> { try (SQLiteDatabase db = c.openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL("UPDATE clips SET pin=1 WHERE _id=1"); } }).get();
            deck.work.submit(deck.clips::limit).get();
            try (SQLiteDatabase db = c.openOrCreateDatabase("nextboard.db", 0, null); android.database.Cursor q = db.rawQuery("SELECT group_concat(_id) FROM (SELECT _id FROM clips ORDER BY _id)", null)) {
                q.moveToFirst();
                check("no more than three, and the pinned one: " + q.getString(0), q.getString(0).equals("1,5,6,7"));
            }

            deck.work.submit(() -> { try (SQLiteDatabase db = c.openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL("INSERT INTO clips(hash,size,time,pin,text,head) SELECT hash,size,time,0,text,head FROM clips WHERE _id IN (1,7)"); } }).get();
            Clips again = on(() -> new Clips(deck));
            deck.work.submit(() -> { }).get();
            on(() -> { again.end(); return 0; });
            deck.work.submit(() -> { }).get();
            try (SQLiteDatabase db = c.openOrCreateDatabase("nextboard.db", 0, null); android.database.Cursor q = db.rawQuery("SELECT group_concat(_id) FROM (SELECT _id FROM clips ORDER BY _id)", null)) {
                q.moveToFirst();
                check("of a text saved twice one stays, the pinned one if there is one: " + q.getString(0), q.getString(0).equals("1,5,6,9"));
            }

            on(() -> { deck.show(Deck.SYMBOLS); return 0; }); SystemClock.sleep(500); picture("recent");
            on(() -> { deck.show(1); return 0; }); stall();
            tap("Fonts"); SystemClock.sleep(300); type("Hi 5"); deck.work.submit(() -> { }).get(); SystemClock.sleep(150); s = stall(); picture("fonts");
            tap("Outline"); SystemClock.sleep(200);
            check("a word in other letters goes to the app, held up " + s + " ms", app.getText().toString().endsWith("ℍ𝕚 𝟝") && !on(() -> deck.editor.shown()) && s < 300);
            // before anything is typed the keyboard's language decides, also when it changes meanwhile
            on(() -> { deck.styles.arabic = () -> false; deck.show(1); return 0; });
            tap("Fonts"); SystemClock.sleep(500); picture("fonts-english");
            java.util.concurrent.Callable<String> names = () -> { StringBuilder b = new StringBuilder(); android.view.ViewGroup chips = (android.view.ViewGroup) strip().getChildAt(0); for (int i = 0; i < chips.getChildCount(); i++) b.append(((TextView) chips.getChildAt(i)).getText()).append(' '); return b.toString(); };
            String english = on(names); int many = cards();
            on(() -> { deck.styles.arabic = () -> true; return 0; }); SystemClock.sleep(800);
            String persian = on(names);
            check("nothing Persian for an English keyboard, " + many + " styles, nothing English for a Persian one, " + cards(), !english.matches("(?s).*[\\u0600-\\u06ff].*") && many > 30 && !persian.matches("(?s).*[a-zA-Z\\x{1d400}-\\x{1d7ff}].*") && persian.contains("نـــیـــکـــی") && cards() > 25);
            type("سلام دنیا"); deck.work.submit(() -> { }).get(); SystemClock.sleep(250); picture("fonts-persian");
            check("a Persian word has styles of its own, first in the row: " + cards(), cards() > 25 && on(() -> "Old letters".contentEquals(strip().first().getContentDescription())));
            tap("Old letters"); SystemClock.sleep(200);
            check("and the tapped one goes to the app", app.getText().toString().endsWith("ܢܚܠߊ\u200cܩܢ ܖ\u200cܝ\u0307ܝ\u0324ߊ\u200c"));
            on(() -> { app.append(" Yo"); app.setSelection(app.length() - 2, app.length()); deck.show(1); return 0; });
            tap("Fonts"); SystemClock.sleep(400);
            boolean there = on(() -> Gboard.find(roots().get(0), v -> v instanceof EditText && ((EditText) v).getText().toString().equals("Yo")) != null);
            check("what is selected in the app is there, the style used last is the first, and Back goes where it came from", there && on(() -> "Outline".contentEquals(strip().first().getContentDescription()) && deck.goBack() && deck.isOpen(1)));
            on(() -> { app.setSelection(app.length()); return 0; });
            pictures(deck, app);
            several(deck, app);

            java.nio.file.Path font = new File(c.getFilesDir(), "nextboard.font").toPath(), emoji = new File(c.getFilesDir(), "nextboard.emoji").toPath();
            java.nio.file.StandardCopyOption over = java.nio.file.StandardCopyOption.REPLACE_EXISTING;
            android.graphics.Typeface before = android.graphics.Typeface.create("sans-serif-medium", 0);
            java.nio.file.Files.write(font, new byte[5000]); java.nio.file.Files.write(emoji, new byte[5000]);
            Fonts.use(c);
            check("a broken font changes nothing: " + drawnBy(before, "a"), !drawnBy(before, "a").startsWith("nextboard"));
            String own = drawnBy(null, "a"), ownBold = drawnBy(android.graphics.Typeface.DEFAULT_BOLD, "a");
            java.nio.file.Files.delete(font); java.nio.file.Files.copy(new File("/system/fonts/NotoColorEmoji.ttf").toPath(), emoji, over);
            Fonts.use(c);
            check("own emoji: " + drawnBy(null, "😀") + ", letters stay " + drawnBy(null, "a") + ", bold " + drawnBy(android.graphics.Typeface.DEFAULT_BOLD, "a") + ", digits " + drawnBy(before, "7"),
                drawnBy(null, "😀").startsWith("nextboard.emoji") && drawnBy(before, "😀").startsWith("nextboard.emoji") && drawnBy(null, "a").equals(own) && drawnBy(android.graphics.Typeface.DEFAULT_BOLD, "a").equals(ownBold) && !drawnBy(null, "7").startsWith("nextboard"));
            java.nio.file.Files.copy(new File("/system/fonts/DancingScript-Regular.ttf").toPath(), font, over);
            Fonts.use(c);
            boolean all = true;
            for (android.graphics.Typeface x : new android.graphics.Typeface[] { null, before, android.graphics.Typeface.create("google-sans-text-medium", 0), android.graphics.Typeface.create("sans-serif", 1) }) all &= drawnBy(x, "a").startsWith("nextboard.font") && drawnBy(x, "😀").startsWith("nextboard.emoji");
            check("own letters and emoji, for every name; Persian from the phone: " + drawnBy(null, "س") + ", mono stays " + drawnBy(android.graphics.Typeface.MONOSPACE, "a"),
                all && !drawnBy(null, "س").startsWith("nextboard") && !drawnBy(android.graphics.Typeface.MONOSPACE, "a").startsWith("nextboard"));
            on(() -> { deck.show(-1); deck.show(2); return 0; }); SystemClock.sleep(200); picture("font");
        }
    }
}
