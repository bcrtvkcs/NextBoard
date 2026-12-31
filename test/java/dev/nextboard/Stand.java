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
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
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
import android.text.InputType;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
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
    /** What Gboard has below its keys. */
    View behind;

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
            f.addView(behind = new View(this), new FrameLayout.LayoutParams(-1, 900, Gravity.BOTTOM));
            FrameLayout k = new FrameLayout(this);
            k.setId(getResources().getIdentifier("keyboard_holder", "id", getPackageName()));
            f.addView(k, new FrameLayout.LayoutParams(-1, 900, Gravity.BOTTOM));
            ime = new Fake(this);
            java.lang.reflect.Constructor<Deck> c = Deck.class.getDeclaredConstructor(InputMethodService.class);
            c.setAccessible(true);
            deck = c.newInstance(ime);
            deck.clips.lock.closed = () -> false; // the phone this runs on may be locked meanwhile
            behind.setBackgroundColor(deck.base);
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
            try { if (args.containsKey("demo")) demo(); else if (args.containsKey("scan")) scan(); else if (args.containsKey("words")) words(); else if (args.containsKey("edit")) { newer(); themes(); } else if (args.containsKey("fix")) fixes(); else if (args.containsKey("finds")) { finds(); blind(); alone(); } else all(); } catch (Throwable e) { Log.e("nbstand", "ended", e); say("BAD ended: " + e); bad++; }
            // only now: what the user had copied belongs in no picture of a test
            if (before != null) try { on(() -> { board.setPrimaryClip(before); return 0; }); } catch (Exception e) { say("BAD the clipboard is not as before"); }
            say(good + " good, " + bad + " bad");
            finish(0, out);
        }
        void say(String s) { Bundle b = new Bundle(); b.putString("stream", s + "\n"); sendStatus(0, b); }
        /** A keyboard in the look of a theme: the colors of a letter, the delete key and enter, 0 for one without a face. */
        boolean theme(int[] back, int letter, int delete, int enter) throws Exception {
            return on(() -> {
                me.behind.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, back));
                android.view.ViewGroup k = (android.view.ViewGroup) me.deck.gboard.named("keyboard_holder");
                k.removeAllViews();
                String[] ids = { "key_pos_space", "key_pos_del", "key_pos_ime_action" };
                int[] fills = { letter, delete, enter };
                for (int i = 0; i < 3; i++) {
                    FrameLayout v = new FrameLayout(me); // enter is painted by a view in it
                    v.setId(getTargetContext().getResources().getIdentifier(ids[i], "id", getTargetContext().getPackageName()));
                    GradientDrawable d = new GradientDrawable();
                    d.setColor(fills[i]); d.setCornerRadius(20);
                    if (i < 2) v.setBackground(new InsetDrawable(d, 6, 8, 6, 8)); else { View face = new View(me); face.setBackground(d); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -1); p.setMargins(6, 8, 6, 8); v.addView(face, p); }
                    v.layout(300 * i, 700, 300 * i + 280, 830);
                    k.addView(v, new FrameLayout.LayoutParams(280, 130));
                }
                k.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY));
                k.layout(k.getLeft(), k.getTop(), k.getRight(), k.getBottom());
                return me.deck.colors(back[0]);
            });
        }
        /** Our pages in the look of the keyboard: the one a user had is green above and pink below, with keys of see-through white and an enter key like no other. */
        void themes() throws Exception {
            Deck d = me.deck;
            on(() -> { d.show(-1); return 0; });
            SystemClock.sleep(100);
            View keys = on(() -> d.gboard.named("keyboard_holder"));
            check("Gboard's keys are there while no page is open", keys.getAlpha() == 1);
            check("a new theme is seen", theme(new int[] { 0xffb3dfa2, 0xffe9c2d7 }, 0x3dffffff, 0x3dffffff, 0xff6b9e81));
            check("its keys: " + Integer.toHexString(d.key) + " " + Integer.toHexString(d.side), d.key == 0x3dffffff && d.side == 0x3dffffff);
            check("its enter key", d.accent == 0xff6b9e81 && android.graphics.Color.luminance(d.onAccent) > 0.9f && d.special == 0x386b9e81);
            check("nothing new the second time", !on(() -> d.colors(0xffb3dfa2)));
            on(() -> { java.lang.reflect.Method m = Deck.class.getDeclaredMethod("build"); m.setAccessible(true); m.invoke(d); d.show(2); return 0; });
            SystemClock.sleep(300);
            check("Gboard's keys are gone behind a page", keys.getAlpha() == 0);
            picture("theme-keys");
            on(() -> { d.show(1); return 0; }); SystemClock.sleep(300); picture("theme-edit");
            // the first page: what was copied last, all pages, and the way there and back
            EditText app = on(() -> new EditText(me));
            on(() -> { Keys.start(me.ime, app.onCreateInputConnection(new EditorInfo()), new EditorInfo(), false); return 0; });
            for (String c : new String[] { "https://example.com/tickets", "سلام، فردا ساعت ۵ می‌بینمت", "Meet at 18:30 by the blue door", "0912 345 6789" }) { d.clips.update(-1, c); SystemClock.sleep(20); }
            KeysButton ours = (KeysButton) on(() -> { View[] f = new View[1]; for (int i = 0; i < d.getChildCount(); i++) if (d.getChildAt(i) instanceof KeysButton) f[0] = d.getChildAt(i); return f[0]; });
            on(() -> { d.show(-1); return ours.performClick(); });
            check("our button opens the keys, until the user puts something else there: " + ours.getContentDescription(), d.isOpen(2) && "Keys".contentEquals(ours.getContentDescription()));
            on(() -> { d.show(-1); return ours.performLongClick(); }); View last = find("0912 345 6789"); SystemClock.sleep(250); picture("theme-home");
            check("held it opens the first page", d.isOpen(Deck.ALL));
            on(last::performClick); SystemClock.sleep(200);
            check("a tap on what was copied writes it: " + app.getText(), app.getText().toString().equals("0912 345 6789"));
            tap("Symbols"); SystemClock.sleep(400); picture("theme-symbols"); tap("NextBoard"); SystemClock.sleep(150);
            check("and the symbols lead back", d.isOpen(Deck.ALL));
            tap("Change the icon in the bar"); tap("NextBoard, this page"); tap("Done"); on(() -> { d.show(-1); return ours.performClick(); }); SystemClock.sleep(100);
            check("with NextBoard in the bar a tap is enough", d.isOpen(Deck.ALL) && Deck.FIRST.contentEquals(ours.getContentDescription()));
            tap("Clipboard"); SystemClock.sleep(400); picture("theme-clips"); on(() -> { d.show(-1); return ours.performLongClick(); });
            check("then held it opens the page from before", d.isOpen(0));
            // what stands in Gboard's bar
            on(() -> { d.show(Deck.ALL); return 0; }); tap("Change the icon in the bar"); tap("Keys"); SystemClock.sleep(200); picture("theme-choose");
            d.work.submit(() -> { }).get();
            check("Keys in the bar, and kept: " + ours.getContentDescription(), d.isOpen(Deck.ALL) && "Keys".contentEquals(ours.getContentDescription()) && java.nio.file.Files.readAllLines(new File(getTargetContext().getFilesDir(), "nextboard.bar").toPath()).equals(List.of("Keys")));
            on(() -> { Bitmap b = Bitmap.createBitmap(ours.getWidth() == 0 ? 126 : ours.getWidth(), 121, Bitmap.Config.ARGB_8888); ours.layout(0, 0, b.getWidth(), 121); ours.draw(new Canvas(b)); try (FileOutputStream o = new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null), "bar-keys.png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); } return 0; });
            tap("Done"); on(() -> { d.show(-1); return ours.performClick(); }); SystemClock.sleep(100);
            boolean one = d.isOpen(2);
            on(() -> { d.show(-1); return ours.performLongClick(); }); SystemClock.sleep(200);
            check("a tap opens them at once, held it is the first page", one && d.isOpen(Deck.ALL));
            View emoji = find("Emoji"); on(emoji::performLongClick); SystemClock.sleep(150);
            check("a held tool goes there too, Back ends the choice", d.bar.equals("Emoji") && on(() -> d.goBack() && d.isOpen(Deck.ALL)));
            // Gboard has some of them itself: its bar with Text editing in it, then with suggestions
            android.view.ViewGroup k = (android.view.ViewGroup) d.gboard.named("keyboard_holder");
            java.util.function.IntFunction<Integer> id = n -> getTargetContext().getResources().getIdentifier(new String[] { "key_pos_header_access_points_menu", "softkey_holder_fixed_candidates" }[n], "id", getTargetContext().getPackageName());
            LinearLayout strip = new LinearLayout(me); View its = new View(me), words = new View(me);
            on(() -> { FrameLayout head = new FrameLayout(me); View menu = new View(me); menu.setId(id.apply(0)); its.setContentDescription("Text editing"); its.setClickable(true); words.setId(id.apply(1));
                strip.addView(its, 100, 100); head.addView(menu, 100, 100); head.addView(strip, 500, 100); k.addView(head, 600, 100); d.show(-1); d.show(Deck.ALL); return 0; });
            tap("Change the icon in the bar"); tap("Edit"); SystemClock.sleep(200); picture("theme-twice");
            find("Gboard has Edit in the bar already. Add it again?");
            check("Gboard has it already: asked first", d.bar.equals("Emoji"));
            tap("No"); tap("Calculator");
            check("not added, and others without a question", d.bar.equals("Calculator"));
            on(() -> { strip.removeAllViews(); strip.addView(words, 100, 100); d.show(-1); d.show(Deck.ALL); return 0; });
            on(() -> { d.show(-1); return 0; }); SystemClock.sleep(150);
            on(() -> { strip.removeAllViews(); its.setContentDescription("Scan Text"); strip.addView(its, 100, 100); return 0; }); SystemClock.sleep(300);
            on(() -> { strip.removeAllViews(); strip.addView(words, 100, 100); d.show(Deck.ALL); return 0; });
            View scan = find("Scan"); on(scan::performLongClick); find("Gboard has Scan in the bar already. Add it again?"); tap("No"); tap("Done");
            on(() -> { d.show(-1); strip.removeAllViews(); its.setContentDescription("Text editing"); strip.addView(its, 100, 100); d.show(Deck.ALL); strip.removeAllViews(); strip.addView(words, 100, 100); d.show(-1); d.show(Deck.ALL); return 0; });
            View edit = find("Edit"); on(edit::performLongClick); find("Gboard has Edit in the bar already. Add it again?");
            check("also while suggestions stand there", d.bar.equals("Calculator"));
            tap("Add");
            check("the user can have it twice", d.bar.equals("Edit"));
            on(() -> { strip.removeAllViews(); d.show(-1); d.show(Deck.ALL); return 0; }); tap("Change the icon in the bar"); tap("Clipboard"); tap("Edit");
            check("gone from Gboard's bar: no question", d.bar.equals("Edit"));
            tap("NextBoard, this page"); tap("Done");
            check("and NextBoard again", d.bar.equals(Deck.FIRST));
            tap("Calculator"); SystemClock.sleep(200); tap("7"); tap("×"); tap("8"); SystemClock.sleep(200); picture("theme-calculator");
            on(() -> { Bitmap b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.scale(8, 8); Sign.logo(c, new android.graphics.Paint(), d.text, d.accent, d.onAccent); try (FileOutputStream o = new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null), "logo.png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); } return 0; });
            on(() -> { d.show(-1); return 0; }); SystemClock.sleep(150);
            check("and back with the letters", keys.getAlpha() == 1);
            check("another accent on the same background", theme(new int[] { 0xffb3dfa2, 0xffe9c2d7 }, 0x3dffffff, 0x3dffffff, 0xff884422) && d.accent == 0xff884422);
            check("a theme of one color", theme(new int[] { 0xffeeeeee, 0xffeeeeee }, 0xffffffff, 0xffd9e7ca, 0xffc3fb9c) && d.key == 0xffffffff && d.side == 0xffd9e7ca && android.graphics.Color.luminance(d.onAccent) < 0.1f);
            theme(new int[] { 0xff202124, 0xff202124 }, 0, 0, 0);
            check("keys without a face", android.graphics.Color.alpha(d.key) == 255 && android.graphics.Color.alpha(d.side) == 255 && d.key != d.base && android.graphics.Color.alpha(d.accent) == 255 && android.graphics.Color.luminance(d.text) > 0.5f);
        }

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
        /** Pictures are drawn this many times larger than the screen. */
        private int zoom = 1;
        void picture(String name) throws Exception {
            on(() -> {
                Bitmap b = Bitmap.createBitmap(1080 * zoom, 2000 * zoom, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b); c.scale(zoom, zoom);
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
            on(() -> { ((android.widget.ListView) Gboard.find(deck, y -> y instanceof android.widget.ListView)).setSelection(2); return 0; }); SystemClock.sleep(200); // below the edge
            on(() -> ((View) Gboard.find(deck, y -> y instanceof TextView && ((TextView) y).getText().toString().contains("plain")).getParent()).performClick()); SystemClock.sleep(400);
            check("a text by Android's paste too", got != null && got.getSource() == android.view.ContentInfo.SOURCE_CLIPBOARD && app.getText().toString().endsWith(" Yoplain one two threeNEW"));
            on(() -> { ((android.widget.ListView) Gboard.find(deck, y -> y instanceof android.widget.ListView)).setSelection(0); return 0; }); SystemClock.sleep(200);
            card = on(() -> (View) Gboard.find(deck, v -> v instanceof android.widget.ImageView && v.isShown() && "Picture".contentEquals(String.valueOf(v.getContentDescription()))).getParent());
            View has = card;
            tap(card, 600); SystemClock.sleep(200);
            boolean edit = on(() -> find(deck, "Edit").isShown() && Gboard.find(has, v -> v instanceof TextView && "Edit".contentEquals(((TextView) v).getText())) != null);
            tap("Delete"); settle(); on(() -> { deck.show(-1); return 0; }); settle(); on(() -> { deck.show(0); return 0; }); settle();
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
            on(() -> find(deck, "Delete?").performClick()); settle(); on(() -> { deck.show(-1); return 0; }); settle(); on(() -> { deck.show(0); return 0; }); settle();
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
                // copied for other apps; here it goes no further, the clipboard is the user's
                String[] copied = { "" }; java.util.function.Consumer<String> theirs = deck.editor.copied; deck.editor.copied = s -> copied[0] = s;
                tap("Copy https://example.org/سلام?a=1"); SystemClock.sleep(150); check("the code is copied: " + copied[0], copied[0].equals("https://example.org/سلام?a=1") && find(deck, "Copied") != null); picture("scan-copied");
                on(() -> { app.setText(""); return 0; }); tap("Copy 0912 345 6789"); SystemClock.sleep(150); check("only the number of a text: " + copied[0], copied[0].equals("0912 345 6789") && on(() -> app.getText().length()) == 0);
                tap("0912 345 6789"); SystemClock.sleep(200); check("and written: " + app.getText(), app.getText().toString().equals("0912 345 6789"));
                SystemClock.sleep(1500); check("it says again what a tap does", on(() -> find(deck, "Tap to write")) != null); deck.editor.copied = theirs;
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

        /** Our own texts that do not fit where they stand, what the user wrote is cut on purpose. */
        private void tight(View v, String mine, StringBuilder to) {
            if (v.getVisibility() != View.VISIBLE) return;
            if (v instanceof TextView && !(v instanceof EditText) && !(v instanceof Sign)) {
                TextView t = (TextView) v;
                android.text.Layout l = t.getLayout();
                String s = t.getText().toString();
                if (l == null || s.isEmpty() || s.contains(mine) || to.indexOf("[" + s + "]") >= 0) return;
                float w = 0; boolean cut = false;
                for (int i = 0; i < l.getLineCount(); i++) { w = Math.max(w, l.getLineMax(i)); cut |= l.getEllipsisCount(i) > 0; }
                int has = t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight(), high = t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom();
                cut |= t.getMaxLines() == 1 && l.getLineCount() > 1 || l.getLineEnd(l.getLineCount() - 1) < s.length();
                if (cut || w > has + 1 || l.getHeight() > high + 1 && l.getLineCount() > 1) to.append(" [").append(s).append("] ").append((int) w).append(" in ").append(has).append(l.getLineCount() > 1 ? ", " + l.getHeight() + " in " + high + " high" : "");
            }
            if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) tight(((android.view.ViewGroup) v).getChildAt(i), mine, to);
        }
        /** Every page in every language: no text of ours is cut. Pictures of the fullest ones. */
        private void words() throws Exception {
            Deck deck = open();
            java.lang.reflect.Method build = Deck.class.getDeclaredMethod("build");
            build.setAccessible(true);
            java.util.Locale was = java.util.Locale.getDefault();
            String mine = "XYZ 5512";
            for (int i = 1; i < 4; i++) write("nextboard.ai." + i, "name=" + mine + " " + i + "\nurl=https://example.com\nmodel=m\n");
            for (String s : new String[] { mine + " https://example.com/a", mine + " to me@example.com", mine }) { deck.clips.update(-1, s); SystemClock.sleep(20); }
            settle();
            try {
                for (String l : (args.getString("words").length() > 1 ? args.getString("words") : "en,fa,ar,ru,tr,es,pt,id,hi,de,fr,zh").split(",")) {
                    java.util.Locale.setDefault(new java.util.Locale(l));
                    StringBuilder bad = new StringBuilder();
                    on(() -> { me.getWindow().getDecorView().setLayoutDirection(android.text.TextUtils.getLayoutDirectionFromLocale(java.util.Locale.getDefault())); return build.invoke(deck); });
                    for (int page : new int[] { 1, 2, Deck.SYMBOLS, Deck.CALC, Deck.FIX, Deck.ALL, 0 }) {
                        on(() -> { deck.show(-1); deck.show(page); return 0; }); SystemClock.sleep(page == Deck.SYMBOLS ? 500 : 280);
                        on(() -> { tight(deck, mine, bad); return 0; });
                        // the longest things it can say
                        if (page == Deck.FIX) for (String s : new String[] { Deck.say("Your text changed meanwhile. The answer is the last version", "متن شما در این میان عوض شد. جواب آخرین نسخه است"), Deck.say("Not used: the AI wrote something else. Try again", "استفاده نشد: هوش مصنوعی چیز دیگری نوشت. دوباره امتحان کنید"), Deck.say("Fix and Cleaner need an AI and its key. Add it in your root app: NextBoard, Typing", "اصلاح و روان‌تر یک هوش مصنوعی و کلیدش را می‌خواهند. در برنامهٔ روت اضافه کنید: نکست‌بورد، تایپ"), Deck.say("Your last clip. For what you type here, turn on suggestions in Termux in the settings", "آخرین کلیپ شما. برای متنی که اینجا تایپ می‌کنید، پیشنهاد کلمه در ترموکس را در تنظیمات روشن کنید"), Deck.say("One word alone is not sent from a terminal, it could be a password", "یک کلمهٔ تنها از ترمینال فرستاده نمی‌شود، شاید رمز باشد"), Deck.say("Pasted. Empty the line yourself before you paste another version", "چسبانده شد. قبل از چسباندن نسخهٔ دیگر، خودتان خط را خالی کنید"), Deck.say("The limit of this model is reached. Try again later, or choose another one in the settings", "سهم این مدل تمام شده. بعداً دوباره امتحان کنید یا در تنظیمات مدل دیگری انتخاب کنید") }) {
                            on(() -> { deck.fix.where.setText(s); return 0; }); SystemClock.sleep(80); on(() -> { tight(deck, mine, bad); return 0; }); }
                        if (page == 1 || page == Deck.FIX || page == Deck.ALL) picture("words-" + l + "-" + page);
                    }
                    settle();
                    tap(find(mine), 600); settle();
                    on(() -> { tight(deck, mine, bad); return 0; }); picture("words-" + l + "-clip");
                    tap(Deck.say("Short word", "کلمهٔ کوتاه")); SystemClock.sleep(250);
                    on(() -> { tight(deck, mine, bad); return 0; });
                    on(() -> deck.goBack()); SystemClock.sleep(150);
                    check(l + ", all texts fit" + (bad.length() == 0 ? "" : " but" + bad), bad.length() == 0);
                }
            } finally { java.util.Locale.setDefault(was); }
        }
        /** The colors of themes one can download in Gboard, from top to bottom, and their enter key. The keys are see-through white. */
        private static final int[] LILY = { 0xffaddd9f, 0xffbbdea8, 0xffcfddb7, 0xffdad3c5, 0xffe5c7d2 }, CARE = { 0xfffeb1b1, 0xfff3bdc4, 0xffdcc9dd, 0xffc5d6f7 },
            HOLIDAY = { 0xfffdbe92, 0xfffec69b, 0xffffd5a7, 0xffffe6b4 }, RAINBOW = { 0xffffe1d5, 0xfff3e4de, 0xffdde6e9, 0xffbbe9fb }, PINK = { 0xfff6bfd2, 0xfff6bbcf, 0xfff5a8c2, 0xfff494b4 };
        private void dress(int page, int[] back, int enter) throws Exception { dress(page, back, 0x5cffffff, 0x3dffffff, enter); }
        /** Our pages in the colors of a theme of Gboard, opened anew. */
        private void dress(int page, int[] back, int letter, int delete, int enter) throws Exception {
            Deck d = me.deck;
            on(() -> { d.show(-1); return 0; });
            theme(back, letter, delete, enter);
            on(() -> { java.lang.reflect.Method m = Deck.class.getDeclaredMethod("build"); m.setAccessible(true); m.invoke(d); d.show(page); return 0; });
            settle(); SystemClock.sleep(500);
        }
        private void sql(String s) throws Exception { me.deck.work.submit(() -> { try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL(s); } }).get(); }
        private void clips(String... all) throws Exception { for (int i = all.length - 1; i >= 0; i--) { me.deck.clips.update(-1, all[i]); SystemClock.sleep(20); } settle(); }
        /** Pictures for the readme, with texts made up for them: our pages in the colors of the banner, and the first one in themes of Gboard. brand/draw.py makes the rest of it. */
        private void demo() throws Exception {
            Deck deck = open(); zoom = 2;
            settle(); sql("DELETE FROM clips");
            clips("Your parcel arrives today. Code 48291, see https://example.com/parcel", "git log --oneline --graph --all", "Meet at 18:30 by the blue door, bring the tickets");
            sql("UPDATE clips SET time=time-(3-_id)*1500000-60000");
            copyPicture("hills.png", true); SystemClock.sleep(600);
            sql("UPDATE clips SET time=time-600000 WHERE head < char(2)");
            ink(0); SystemClock.sleep(1500); picture("clipboard"); // without the scroll bar
            ink(Deck.ALL); picture("first");
            dress(Deck.ALL, LILY, 0xff6b9e81); picture("theme-lily");
            dress(Deck.ALL, CARE, 0xffea6671); picture("theme-care");
            dress(Deck.ALL, HOLIDAY, 0xfff56c4a); picture("theme-holiday");
            dress(Deck.ALL, RAINBOW, 0xff249dd6); picture("theme-rainbow");
            dress(Deck.ALL, PINK, 0xffe15383); picture("theme-pink");
            ink(1); picture("edit");
            ink(2); picture("keys");
            ink(Deck.SYMBOLS); find("=>"); SystemClock.sleep(300); picture("coding");
            tab("Cute"); picture("cute");
            tab("Egyptian pictures"); picture("egypt");
            ink(Deck.SCAN);
            on(() -> { deck.scan.result(List.of(new Found("https://example.com/menu?table=12", null, true), new Found("Table 12 is ready", new Rect(0, 0, 9, 9), false), new Found("Questions? Call 0912 345 6789", new Rect(0, 20, 9, 29), false))); return 0; });
            SystemClock.sleep(400); picture("scan");
            ink(Deck.CALC);
            for (String s : "1 2 × 8".split(" ")) tap(s);
            find("12×8=96"); SystemClock.sleep(400); picture("calculator");
            try (Fake_ ai = new Fake_()) {
                write("nextboard.ai.1", "name=Groq\nurl=http://127.0.0.1:" + ai.at.getLocalPort() + "/v1\nmodel=m\n"); write("nextboard.key.1.new", "none\n");
                EditText app = on(() -> new EditText(me)); EditorInfo e = new EditorInfo();
                on(() -> { app.setText("i has two ticket for tonite"); InputConnection c = app.onCreateInputConnection(e); Keys.start(me.ime, c, e, false); return 0; });
                ink(Deck.FIX); ai.says = "I have two tickets for tonight."; tap("Fix"); wait("2 / 2  ·  Fix"); settle(); SystemClock.sleep(300); picture("fix");
            }
        }
        private void ink(int page) throws Exception { dress(page, new int[] { 0xff1c2125, 0xff1c2125 }, 0xff2b3137, 0xff3a4249, 0xff4fd8a8); }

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

        /** The words on the chips above the cards. */
        String kinds() throws Exception {
            java.lang.reflect.Field f = Clips.class.getDeclaredField("chips"); f.setAccessible(true);
            return on(() -> { LinearLayout l = (LinearLayout) f.get(me.deck.clips); StringBuilder b = new StringBuilder(); for (int i = 0; l.isShown() && i < l.getChildCount(); i++) b.append(b.length() > 0 ? "," : "").append(l.getChildAt(i).getContentDescription()); return b.toString(); });
        }
        /** The first lines of the cards, from the top. */
        String shown() throws Exception {
            settle();
            return on(() -> { android.widget.ListView l = (android.widget.ListView) Gboard.find(me.deck, v -> v instanceof android.widget.ListView); StringBuilder b = new StringBuilder();
                for (int i = l.getFirstVisiblePosition() == 0 ? 1 : 0; i < l.getChildCount(); i++) { ViewGroup card = (ViewGroup) ((ViewGroup) l.getChildAt(i)).getChildAt(0); b.append(b.length() > 0 ? " | " : "").append(card.getChildAt(1).getVisibility() == View.VISIBLE ? ((TextView) card.getChildAt(1)).getText() : "picture"); } return b.toString(); });
        }
        void settle() throws Exception { for (int i = 0; i < 3; i++) { me.deck.work.submit(() -> { }).get(); SystemClock.sleep(60); } }
        /** The button of a card with this text on it. */
        void press(String card, String button) throws Exception {
            if (on(() -> find(me.deck, card)) == null) { on(() -> { android.widget.ListView l = (android.widget.ListView) Gboard.find(me.deck, v -> v instanceof android.widget.ListView); l.setSelection(l.getCount() - 1); return 0; }); SystemClock.sleep(200); }
            tap(find(card), 700); settle(); if (!button.isEmpty()) { tap(button); settle(); } }
        private static final String[] LATIN = { "qwertyuiop", "asdfghjkl", "zxcvbnm<" }, PERSIAN = { "ضصثقفغعهخحج", "شسیبلاتنمکگ", "ظطژزرذدپوچ<" };
        private InputConnection writes;
        /** The panel is busy with something else. */
        private boolean hold;
        /** A keyboard with these letters: every key writes, "<" deletes. */
        private void letters(String[] rows, String language, int space) throws Exception {
            on(() -> {
                android.view.ViewGroup k = (android.view.ViewGroup) me.deck.gboard.named("keyboard_holder");
                k.removeAllViews();
                FrameLayout area = new FrameLayout(me);
                area.setId(id("input_area"));
                FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(1080, 400); p.topMargin = 110;
                k.addView(area, p);
                FrameLayout head = new FrameLayout(me); View menu = new View(me); menu.setId(id("key_pos_header_access_points_menu"));
                LinearLayout strip = new LinearLayout(me); strip.addView(new View(me), 100, 100);
                FrameLayout.LayoutParams s = new FrameLayout.LayoutParams(860, 100); s.leftMargin = 110;
                head.addView(menu, 100, 100); head.addView(strip, s); k.addView(head, 1080, 100);
                for (int r = 0; r < 3; r++) for (int i = 0; i < rows[r].length(); i++) {
                    String c = rows[r].substring(i, i + 1);
                    int w = 1080 / rows[r].length();
                    View v = key(area, c.equals("<") ? "Delete" : c, i * w, r * 130, w, () -> { if (c.equals("<")) writes.deleteSurroundingText(1, 0); else writes.commitText(c, 1); });
                    if (c.equals("<")) v.setId(id("key_pos_del"));
                }
                FrameLayout bar = (FrameLayout) key(k, "Space", 380, 510, space, () -> writes.commitText(" ", 1));
                bar.setId(id("key_pos_space"));
                TextView name = new TextView(me); name.setContentDescription(language); bar.addView(name);
                k.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY));
                k.layout(k.getLeft(), k.getTop(), k.getRight(), k.getBottom());
                return 0;
            });
        }
        private int id(String name) { return getTargetContext().getResources().getIdentifier(name, "id", getTargetContext().getPackageName()); }
        private static View key(android.view.ViewGroup in, String name, int x, int y, int w, Runnable tap) {
            FrameLayout v = new FrameLayout(me);
            v.setContentDescription(name);
            v.setOnClickListener(o -> tap.run());
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, 130);
            p.setMargins(x, y, 0, 0);
            in.addView(v, p);
            return v;
        }
        /** The fingers go where the letters of this word stand on [rows], whatever is on the keys now. */
        private void where(String[] rows, String word) throws Exception {
            settle();
            if (hold) me.deck.work.execute(() -> SystemClock.sleep(400));
            for (String c : word.split("")) {
                float x = 540, y = 575;
                for (int r = 0; r < 3; r++) { int i = rows[r].indexOf(c); if (i >= 0) { int w = 1080 / rows[r].length(); x = i * w + w / 2f; y = 110 + r * 130 + 65; } }
                float fx = x, fy = y;
                long t = SystemClock.uptimeMillis();
                for (int a : new int[] { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP }) {
                    on(() -> {
                        View k = me.deck.gboard.named("keyboard_holder");
                        Rect at = Gboard.at(k);
                        me.deck.again.touched(MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, at.left + fx, at.top + fy, 0));
                        return k.dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, fx, fy, 0));
                    });
                    SystemClock.sleep(20);
                }
            }
            settle();
        }
        /** What the button above the letters offers now, "" for nothing. */
        private String offer(Result r) throws Exception { on(() -> { r.typed(); return 0; }); SystemClock.sleep(300); settle(); View v = on(() -> r.getVisibility() != View.VISIBLE ? null : Gboard.find(r, x -> x instanceof TextView && x.isShown() && ((TextView) x).getText().toString().startsWith("Type it again"))); return v == null ? "" : ((TextView) v).getText().toString().replaceAll("[\\u2068\\u2069]", ""); }
        /** Words typed while the other language was on. */
        private void blind() throws Exception {
            Deck d = me.deck;
            java.lang.reflect.Field f = Deck.class.getDeclaredField("result"); f.setAccessible(true);
            Result r = (Result) f.get(d);
            EditText app = on(() -> new EditText(me));
            Callable<Integer> anew = () -> { d.show(-1); app.setText("ok "); app.setSelection(3); writes = app.onCreateInputConnection(new EditorInfo()); Keys.start(me.ime, writes, field(), false); d.again.clear(); return 0; };
            on(anew); letters(LATIN, "English", 420); where(PERSIAN, "سلام چطوری");
            String junk = app.getText().toString();
            check("typed blind: " + junk + ", nothing is offered yet", !junk.equals("ok ") && offer(r).isEmpty());
            letters(PERSIAN, "فارسی", 300);
            String o = offer(r);
            check("in the other language it can be typed again: " + o, o.equals("Type it again in فارسی"));
            picture("blind");
            on(() -> { View v = Gboard.find(r, x -> x instanceof TextView && x.isShown() && ((TextView) x).getText().toString().startsWith("Type it")); while (!v.isClickable()) v = (View) v.getParent(); return v.performClick(); });
            settle(); SystemClock.sleep(900);
            check("and only that: " + app.getText(), app.getText().toString().equals("ok سلام چطوری"));
            check("not offered twice", offer(r).isEmpty());
            letters(LATIN, "English", 420);
            check("but the way back is: " + offer(r), offer(r).equals("Type it again in English"));

            on(anew); where(PERSIAN, "سلام"); on(() -> { app.setText("something else"); app.setSelection(14); return 0; }); letters(PERSIAN, "فارسی", 300);
            check("not when the text is another one", offer(r).isEmpty());
            letters(LATIN, "English", 420); on(anew); hold = true; where(PERSIAN, "سلامسلامسلامسلام"); hold = false; letters(PERSIAN, "فارسی", 300);
            check("not when it is not known what stood there before, also not half of the word", offer(r).isEmpty());
            letters(LATIN, "English", 420); on(anew); on(() -> { app.setText("ok af"); app.setSelection(5); return 0; }); where(PERSIAN, "ام"); letters(PERSIAN, "فارسی", 300);
            check("not from the middle of a word", offer(r).isEmpty());
            letters(LATIN, "English", 420); on(anew); on(() -> { app.setText("ok af"); app.setSelection(5); return 0; }); where(PERSIAN, "ام سلام"); letters(PERSIAN, "فارسی", 300);
            check("but the next word", offer(r).equals("Type it again in فارسی"));
            letters(LATIN, "English", 420); on(anew); where(PERSIAN, "سلام"); on(() -> { app.setText(""); return 0; }); letters(PERSIAN, "فارسی", 300);
            check("not when it was sent", offer(r).isEmpty());
            letters(LATIN, "English", 420); on(anew); where(PERSIAN, "سلام"); on(() -> { d.again.clear(); return 0; }); letters(PERSIAN, "فارسی", 300);
            check("not when the keyboard was away", offer(r).isEmpty());
            letters(LATIN, "English", 420); on(anew);
            on(() -> { EditorInfo p = field(); p.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD; Keys.start(me.ime, writes, p, false); return 0; });
            where(PERSIAN, "سلام"); on(() -> { Keys.start(me.ime, writes, field(), false); return 0; }); letters(PERSIAN, "فارسی", 300);
            check("never a password", offer(r).isEmpty());
            java.io.File conf = new java.io.File(me.getFilesDir(), "nextboard.conf");
            byte[] had = conf.exists() ? java.nio.file.Files.readAllBytes(conf.toPath()) : new byte[0];
            java.nio.file.Files.write(conf.toPath(), "again=0\n".getBytes());
            letters(LATIN, "English", 420); on(anew); where(PERSIAN, "سلام"); letters(PERSIAN, "فارسی", 300);
            check("not when it is off", offer(r).isEmpty());
            java.nio.file.Files.write(conf.toPath(), had);
        }
        /** All that a tap on a clip can write alone, by what TalkBack says. */
        private String alone(View in) throws Exception {
            return on(() -> { StringBuilder b = new StringBuilder(); Gboard.find(in, v -> { CharSequence s = v.getContentDescription(); if (v.isClickable() && v.isShown() && s != null && s.toString().startsWith("Paste ")) b.insert(0, s.toString().substring(6) + " | "); return false; }); return b.toString(); });
        }
        /** The link or the number on the clip itself, a tap leaves out the rest. */
        private void alone() throws Exception {
            Deck d = me.deck;
            // also what the phone's clipboard had in it: that is nobody's business in a picture
            d.work.submit(() -> { try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL("DELETE FROM clips"); } }).get();
            EditText app = on(() -> new EditText(me));
            on(() -> { Keys.start(me.ime, app.onCreateInputConnection(new EditorInfo()), new EditorInfo(), false); return 0; });
            for (String s : new String[] { "https://www.example.com/a/", "(https://example.com/in/brackets)", "just words", "Call 0912 345 6789 or 0935 765 4321 before you come", "کد شما 48291 است، یا این لینک: https://example.com/verify?c=1",
                "Parcel 7731 of help@example.org, https://www.example.com/a/very/long/way/to/the/parcel/that/does/not/fit and more, much more text about it so that it goes over two lines at least" }) { d.clips.update(-1, s); SystemClock.sleep(20); }
            settle();
            on(() -> { d.show(-1); d.show(0); return 0; }); settle(); SystemClock.sleep(250); picture("alone");
            on(() -> { ((android.widget.ListView) Gboard.find(d, v -> v instanceof android.widget.ListView)).setSelection(3); return 0; }); SystemClock.sleep(250); picture("alone-low");
            String low = alone(d);
            check("a clip that is only a link has no button for it: " + low, low.contains("0912 345 6789 | 0935 765 4321 | ") && !low.contains("example.com/a/ |"));
            check("one in brackets has it, without them", low.contains("https://example.com/in/brackets |"));
            tap(find("Paste 0935 765 4321"), 0); settle();
            check("a tap writes only the number: " + app.getText(), app.getText().toString().equals("0935 765 4321"));
            on(() -> { app.setText(""); ((android.widget.ListView) Gboard.find(d, v -> v instanceof android.widget.ListView)).setSelection(0); return 0; }); SystemClock.sleep(250);
            tap(find("Paste https://example.com/verify?c=1"), 0); settle();
            check("or only the link: " + app.getText(), app.getText().toString().equals("https://example.com/verify?c=1"));
            tap(on(() -> (View) Gboard.find(d, y -> y instanceof TextView && ((TextView) y).getText().toString().startsWith("کد شما")).getParent()), 600); settle(); tap("Select"); settle();
            check("not while clips are selected", alone(d).isEmpty());
            on(() -> { app.setText(""); d.show(-1); d.show(Deck.ALL); return 0; }); settle(); SystemClock.sleep(300); picture("alone-first");
            tap(find("Emails"), 0); settle();
            check("on the first page the sign does it: " + app.getText(), app.getText().toString().equals("help@example.org"));
            on(() -> { app.setText(""); d.show(-1); d.show(Deck.ALL); return 0; }); settle(); SystemClock.sleep(300);
            View three = on(() -> (View) Gboard.find(d, y -> y instanceof TextView && ((TextView) y).getText().toString().startsWith("Call")).getParent());
            on(() -> Gboard.find(three, v -> "Numbers".contentEquals(String.valueOf(v.getContentDescription()))).performClick()); settle(); SystemClock.sleep(300);
            check("with two of them it opens the clip: " + app.getText(), d.isOpen(0) && app.getText().length() == 0 && alone(d).contains("0912 345 6789"));
        }
        /** Links, numbers and the like out of clips, what was deleted by mistake, clips by a word, and locked ones. */
        /** An AI that answers what it is told to, on this phone. [asked]: what came, head and all. */
        private static final class Fake_ implements AutoCloseable {
            final java.net.ServerSocket at = new java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"));
            final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
            volatile int code = 200, wait;
            volatile String says = "", fails = "{}";
            /** Busy for the next so many questions. */
            volatile int busy;
            Fake_() throws java.io.IOException {
                Thread t = new Thread(() -> { while (!at.isClosed()) try { java.net.Socket s = at.accept(); new Thread(() -> { try (s) { one(s); } catch (Exception e) { } }).start(); } catch (java.io.IOException e) { return; } });
                t.setDaemon(true); t.start();
            }
            private void one(java.net.Socket s) throws Exception {
                java.io.DataInputStream in = new java.io.DataInputStream(s.getInputStream());
                StringBuilder head = new StringBuilder(); int n = 0;
                for (String l; !(l = in.readLine()).isEmpty(); ) { head.append(l).append('\n'); if (l.toLowerCase().startsWith("content-length:")) n = Integer.parseInt(l.substring(15).trim()); }
                byte[] b = new byte[n]; in.readFully(b);
                asked.add(head + "\n" + new String(b, "UTF-8"));
                SystemClock.sleep(wait);
                if (busy > 0) { busy--; s.getOutputStream().write("HTTP/1.1 503 x\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes()); return; }
                String body = head.toString().contains("/messages") ? new org.json.JSONObject().put("stop_reason", "end_turn").put("content", new org.json.JSONArray().put(new org.json.JSONObject().put("type", "thinking").put("thinking", "hm")).put(new org.json.JSONObject().put("type", "text").put("text", says))).toString()
                    : new org.json.JSONObject().put("choices", new org.json.JSONArray().put(new org.json.JSONObject().put("finish_reason", "stop").put("message", new org.json.JSONObject().put("content", says)))).toString();
                byte[] out = (code == 200 ? body : fails).getBytes("UTF-8");
                s.getOutputStream().write(("HTTP/1.1 " + code + " x\r\nContent-Length: " + out.length + "\r\nConnection: close\r\n\r\n").getBytes()); s.getOutputStream().write(out); s.getOutputStream().flush();
            }
            @Override public void close() throws java.io.IOException { at.close(); }
        }
        private void write(String file, String s) throws Exception { java.nio.file.Files.write(new File(getTargetContext().getFilesDir(), file).toPath(), s.getBytes("UTF-8")); }
        private boolean there(String s) throws Exception { return on(() -> { for (View r : roots()) if (find(r, s) != null) return true; return false; }); }
        private void wait(String s) throws Exception { for (int i = 0; i < 40 && !there(s); i++) SystemClock.sleep(50); }
        private void fixes() throws Exception {
            Deck d = open();
            File dir = getTargetContext().getFilesDir();
            for (File f : dir.listFiles()) if (f.getName().matches("nextboard\\.(ai|key|versions).*")) f.delete();
            sql("DELETE FROM clips");
            EditText app = on(() -> new EditText(me));
            EditorInfo e = new EditorInfo();
            on(() -> { app.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE); InputConnection c = app.onCreateInputConnection(e); Keys.start(me.ime, c, e, false); d.show(Deck.FIX); return 0; });
            settle(); picture("fix-empty");
            tap("Tidy"); settle(); check("an empty field", there("Nothing written here yet"));
            String torn = "  su -c 'cat /data/adb/modules/one/module.prop | grep version;\n  ls /data/adb/modules | head -n 20'\n", whole = "su -c 'cat /data/adb/modules/one/module.prop | grep version; ls /data/adb/modules | head -n 20'";
            on(() -> { app.setText(torn); app.setSelection(5); return 0; });
            tap("Tidy"); settle();
            check("Tidy: " + app.getText(), app.getText().toString().equals(whole)); picture("fix-tidy");
            check("the second of two", there("2 / 2  ·  Tidy"));
            tap("One version back"); settle(); check("the way back is the same letter for letter", app.getText().toString().equals(torn) && there("1 / 2  ·  Original"));
            tap("One version on"); settle(); check("and on again", app.getText().toString().equals(whole));
            tap("Tidy"); settle(); check("nothing more to do", there("Nothing to tidy here") && app.getText().toString().equals(whole));
            tap("Fix"); settle(); check("without any AI it says so", there("Fix and Cleaner need an AI and its key. Add it in your root app: NextBoard, Typing")); picture("fix-key");
            on(() -> { app.setText("Buy bread   \n\n\n\nand milk, please. Rest"); app.setSelection(0, 24); return 0; });
            tap("Tidy"); settle(); check("only what is selected: " + app.getText().toString().replace("\n", "|"), app.getText().toString().equals("Buy bread\n\nand milk, please. Rest"));

            try (Fake_ ai = new Fake_()) {
                write("nextboard.ai.1", "name=First\nurl=http://127.0.0.1:" + ai.at.getLocalPort() + "/v1\nmodel=openai/gpt-oss-120b\nsay=no \\\\ or \\n formal words\n"); write("nextboard.key.1.new", "sk-test-123\n");
                String was = "i has two file in /sdcard/Download", right = "I have two files in /sdcard/Download.";
                on(() -> { app.setText(was); app.setSelection(3); d.show(-1); d.show(Deck.FIX); return 0; }); settle();
                ai.says = "<text>\n" + right + "\n</text>"; ai.wait = 700;
                tap("Fix"); wait("Stop"); check("it says that it works", there("Stop") && there("The AI is writing…")); picture("fix-works");
                wait("2 / 2  ·  Fix"); settle();
                check("Fix: " + app.getText(), app.getText().toString().equals(right)); picture("fix-done");
                String q = ai.asked.get(0);
                check("asked with the key, the model and the wishes", q.startsWith("POST /v1/chat/completions") && q.contains("Authorization: Bearer sk-test-123") && q.contains("openai\\/gpt-oss-120b") && q.contains(was.replace("/", "\\/")) && q.contains("no \\\\ or \\n formal words"));
                check("the key is sealed now", !new File(dir, "nextboard.key.1.new").exists() && !new String(java.nio.file.Files.readAllBytes(new File(dir, "nextboard.key.1").toPath())).contains("sk-test"));
                int before = ai.asked.size();
                tap("One version back"); settle(); boolean first = app.getText().toString().equals(was);
                tap("One version on"); settle(); check("back and on without asking again", first && app.getText().toString().equals(right) && ai.asked.size() == before);
                ai.wait = 0; ai.says = "There are two files in /sdcard/Download.";
                tap("Cleaner"); wait("3 / 3  ·  Cleaner"); settle(); check("Cleaner: " + app.getText(), app.getText().toString().equals(ai.says) && ai.asked.get(before).contains("cleaner"));
                tap("Original"); settle(); check("the original with one tap", app.getText().toString().equals(was) && there("1 / 3  ·  Original"));
                ai.says = "I have two files in Download."; tap("Fix"); wait("Look again: \u2068/sdcard/Download\u2069 is missing");
                settle(); check("a path that is gone is said", there("Look again: \u2068/sdcard/Download\u2069 is missing")); picture("fix-gone");
                check("a new one goes to the end, none is lost", new String(java.nio.file.Files.readAllBytes(new File(dir, "nextboard.versions").toPath())).split("\"how\"").length >= 5);
                // what goes wrong leaves the text alone
                String now = app.getText().toString();
                ai.says = "Sure! Here is your corrected text, I hope that it helps you. ".repeat(5); tap("Fix"); wait("Not used: the AI wrote something else. Try again");
                check("a talk is not used", there("Not used: the AI wrote something else. Try again") && app.getText().toString().equals(now));
                for (Object[] w : new Object[][] { { 401, "The key is not accepted" }, { 403, "Refused. Maybe this AI is not offered in your country" }, { 404, "Not found. Check the address and the model in the settings" }, { 429, "The limit of this model is reached. Try again later, or choose another one in the settings" } }) {
                    ai.code = (int) w[0]; tap("Fix"); wait((String) w[1]); check(w[0] + ": " + w[1], there((String) w[1]) && app.getText().toString().equals(now)); }
                before = ai.asked.size(); ai.code = 400; tap("Fix"); wait("The AI does not answer. Try again later"); check("asked once more, plainly", ai.asked.size() == before + 2 && !ai.asked.get(before + 1).contains("temperature"));
                // Gemini has a way of its own to refuse, and what we do not know is said in the provider's words
                ai.fails = "[{\"error\":{\"code\":400,\"message\":\"Please pass a valid API key\",\"status\":\"INVALID_ARGUMENT\"}}]"; tap("Fix"); wait("The key is not accepted"); check("Gemini's wrong key", there("The key is not accepted"));
                ai.fails = "[{\"error\":{\"code\":400,\"message\":\"User location is not supported for the API use.\"}}]"; tap("Fix"); wait("Refused. Maybe this AI is not offered in your country"); check("Gemini's countries", there("Refused. Maybe this AI is not offered in your country"));
                ai.code = 402; ai.fails = "{\"error\":{\"message\":\"Insufficient\\ncredits\"}}"; tap("Fix"); wait("The AI says: \u2068Insufficient credits\u2069"); check("in its own words", there("The AI says: \u2068Insufficient credits\u2069"));
                ai.code = 200; ai.fails = "{}"; ai.busy = 1; ai.says = now; before = ai.asked.size(); tap("Fix"); wait("The AI is busy. Trying again…"); boolean told = there("The AI is busy. Trying again…"); wait("It was fine already"); check("busy for a moment: says so and asks again by itself", told && there("It was fine already") && ai.asked.size() == before + 2);
                // Claude's way, by its address
                write("nextboard.ai.1", "name=First\nurl=http://127.0.0.1:" + ai.at.getLocalPort() + "/v1/messages\nmodel=claude-haiku-5-5\nsay=\n"); before = ai.asked.size(); tap("Fix"); wait("Stop"); wait("It was fine already"); String to = ai.asked.get(before);
                check("Claude: " + to.substring(0, to.indexOf('\n')), there("It was fine already") && to.startsWith("POST /v1/messages ") && to.contains("x-api-key: sk-test-123") && !to.contains("Bearer") && to.contains("\"system\"") && to.contains("max_tokens") && !to.contains("temperature"));
                write("nextboard.ai.1", "name=First\nurl=http://127.0.0.1:" + ai.at.getLocalPort() + "/v1/chat/completions/\nmodel=gemini-flash-latest\nsay=\n"); before = ai.asked.size(); tap("Fix"); wait("Stop"); wait("It was fine already"); to = ai.asked.get(before);
                check("Gemini: " + to.substring(0, to.indexOf('\n')), there("It was fine already") && to.startsWith("POST /v1/chat/completions ") && to.contains("Bearer sk-test-123") && to.contains("reasoning_effort") && !to.contains("temperature"));
                ai.code = 200; ai.wait = 900; ai.says = "Something."; before = ai.asked.size();
                tap("Fix"); wait("Stop"); tap("Stop"); SystemClock.sleep(1100); check("stopped: nothing changes", app.getText().toString().equals(now) && there("Fix") && !there("Stop"));
                // the user goes on writing meanwhile
                ai.says = "I have two files in the Download folder."; tap("Fix"); wait("Stop"); on(() -> { app.append(" Bye"); return 0; });
                wait("Your text changed meanwhile. The answer is the last version"); check("what the user wrote meanwhile stays: " + app.getText(), app.getText().toString().equals(now + " Bye"));
                for (int i = 0; i < 2 && !app.getText().toString().equals(ai.says); i++) { tap("One version on"); settle(); }
                check("and the answer waits: " + app.getText(), app.getText().toString().equals(ai.says));
                // a touch in the app, and the keyboard is gone while the AI writes
                on(() -> { e.packageName = "some.app"; app.setText(was); return 0; }); ai.says = right; ai.wait = 800;
                tap("Fix"); wait("Stop"); on(() -> { d.onWindowVisibilityChanged(View.INVISIBLE); d.onWindowVisibilityChanged(View.GONE); return 0; }); SystemClock.sleep(1300);
                check("gone: nothing is written yet", app.getText().toString().equals(was) && !d.isOpen(Deck.FIX));
                on(() -> { d.onWindowVisibilityChanged(View.VISIBLE); return 0; }); SystemClock.sleep(900); settle();
                check("back: the page is open and the answer in the field: " + app.getText(), d.isOpen(Deck.FIX) && app.getText().toString().equals(right));
                on(() -> { app.setText(was); return 0; }); ai.wait = 4500; tap("Cleaner"); wait("Stop"); on(() -> { d.onWindowVisibilityChanged(View.GONE); return 0; }); SystemClock.sleep(300); on(() -> { d.onWindowVisibilityChanged(View.VISIBLE); return 0; }); SystemClock.sleep(3000);
                check("back before the answer: it still writes, and counts: " + on(() -> d.fix.where.getText()), d.isOpen(Deck.FIX) && there("Stop") && on(() -> d.fix.where.getText().toString()).matches("The AI is writing… \\d")); picture("fix-waits");
                wait("Cleaner"); settle(); check("then it comes: " + app.getText(), app.getText().toString().equals(right));
                on(() -> { app.setText(was); return 0; }); ai.wait = 500; tap("Fix"); wait("Stop"); on(() -> { d.onWindowVisibilityChanged(View.GONE); e.packageName = "another.app"; return 0; }); SystemClock.sleep(900); on(() -> { d.onWindowVisibilityChanged(View.VISIBLE); return 0; }); SystemClock.sleep(900);
                check("another app: just the letters", !d.isOpen(Deck.FIX) && app.getText().toString().equals(was)); on(() -> { d.show(Deck.FIX); return 0; }); settle(); ai.wait = 0;
                check("opened by hand the answer is there: " + app.getText(), app.getText().toString().equals(right));
                // Claude's address may change its path too
                String kept = new String(java.nio.file.Files.readAllBytes(new File(dir, "nextboard.ai.1").toPath()), "UTF-8"); StringBuilder paths = new StringBuilder();
                for (String u : new String[] { "https://api.anthropic.com", "https://api.anthropic.com/v1/", "https://api.anthropic.com/v2", "https://api.anthropic.com/v2/messages" }) { write("nextboard.ai.1", "url=" + u + "\nmodel=m\n"); paths.append(((String) Reflect.get(Ai.class, "url", Ai.of(getTargetContext()))).substring(25)).append(' '); }
                write("nextboard.ai.1", kept); check("where Claude is asked: " + paths, paths.toString().equals("/v1/messages /v1/messages /v2/messages /v2/messages "));
                // two are saved: a tap asks the other, each with its own key
                check("one alone: nothing to choose", !there("First"));
                write("nextboard.ai.2", "name=Second\nurl=http://127.0.0.1:" + ai.at.getLocalPort() + "/v1\nmodel=another/model\nsay=\n"); write("nextboard.key.2.new", "sk-second-456\n");
                on(() -> { app.setText(was); d.show(-1); d.show(Deck.FIX); return 0; }); settle(); before = ai.asked.size(); picture("fix-two");
                tap("Second"); tap("Fix"); wait("Fix  "); settle(); to = ai.asked.size() > before ? ai.asked.get(before) : "";
                check("the second is asked, with its key", to.contains("Bearer sk-second-456") && to.contains("another\\/model"));
                on(() -> { app.setText(was); d.show(-1); d.show(Deck.FIX); return 0; }); settle(); check("it stays chosen", on(() -> find(d, "Second").isSelected() && !find(d, "First").isSelected()));
                before = ai.asked.size(); ai.wait = 1500; tap("Fix"); wait("Stop"); SystemClock.sleep(300); ai.wait = 0; tap("First"); for (int i = 0; i < 60 && !app.getText().toString().equals(right); i++) SystemClock.sleep(50);
                check("a tap in the middle asks the first instead, whose key is still there: " + app.getText(), ai.asked.size() == before + 2 && ai.asked.get(before).contains("Bearer sk-second-456") && ai.asked.get(before + 1).contains("Bearer sk-test-123") && app.getText().toString().equals(right));
                tap("Second"); settle(); for (String s : new String[] { "nextboard.ai.2", "nextboard.key.2" }) new File(dir, s).delete();
                on(() -> { app.setText(was); d.show(-1); d.show(Deck.FIX); return 0; }); settle(); before = ai.asked.size(); tap("Fix"); for (int i = 0; i < 60 && ai.asked.size() == before; i++) SystemClock.sleep(50); settle();
                check("the chosen one was removed: the first is asked", ai.asked.size() == before + 1 && ai.asked.get(before).contains("Bearer sk-test-123"));
                // where nothing may go out
                before = ai.asked.size();
                on(() -> { e.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD; d.show(-1); d.show(Deck.FIX); return 0; }); settle(); tap("Fix"); settle(); tap("Tidy"); settle();
                check("not from a password field", there("This does not work in this field") && ai.asked.size() == before);
                on(() -> { e.inputType = InputType.TYPE_CLASS_TEXT; e.imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING; d.show(-1); d.show(Deck.FIX); return 0; }); settle(); tap("Fix"); settle();
                check("not in private mode", there("In private mode nothing is sent") && ai.asked.size() == before);
                on(() -> { app.setText("a quiet word   "); app.setSelection(0); return 0; }); tap("Tidy"); SystemClock.sleep(500); settle();
                check("Tidy works there, and is not kept", app.getText().toString().equals("a quiet word") && !new String(java.nio.file.Files.readAllBytes(new File(dir, "nextboard.versions").toPath())).contains("quiet"));
                on(() -> { e.imeOptions &= ~EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING; app.setText("word ".repeat(3000)); return 0; }); tap("Fix"); wait("Too long for the AI. Select a part of it");
                check("too long", there("Too long for the AI. Select a part of it") && ai.asked.size() == before);
                shells(d, ai);
                on(() -> { InputConnection c = app.onCreateInputConnection(e); Keys.start(me.ime, c, e, false); d.show(-1); d.show(Deck.FIX); return 0; });
            }
            on(() -> { app.setText("no net"); return 0; }); tap("Fix"); wait("No internet"); check("no net", there("No internet"));

            // out of the clips, without the mess, and the clip stays as it is
            d.clips.update(-1, torn); settle(); on(() -> { app.setText(""); d.show(0); return 0; }); settle();
            picture("fix-clip"); String card = shown(); say("the clip: " + card.replace("\n", "|"));
            press(card, "Paste tidy"); settle();
            check("a clip is pasted tidy: " + app.getText(), app.getText().toString().equals(whole) && torn.equals(one("SELECT text FROM clips WHERE text LIKE '%module.prop%'")));
            on(() -> { d.show(Deck.ALL); return 0; }); settle(); picture("fix-first");
            // what happened today is there after a new start too
            check("kept: " + new File(dir, "nextboard.versions").length(), new Versions(new File(dir, "nextboard.versions")).find("i has two file in /sdcard/Download") != null);
        }
        /** In a terminal, and in a field that does not tell what stands in it. */
        private void shells(Deck d, Fake_ ai) throws Exception {
            dev.nextboard.test.Term.Shell shell = on(() -> new dev.nextboard.test.Term.Shell(d));
            Callable<String> has = () -> { on(() -> 0); return on(shell::toString); };
            Terminal.Line l = on(() -> new Terminal.Line(d, far(shell), () -> { }));
            on(() -> { EditorInfo e = new EditorInfo(); e.inputType = InputType.TYPE_CLASS_TEXT; e.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING; Keys.start(me.ime, l, e, false); d.show(-1); return 0; });
            String typed = "gti status && gti log";
            l.commitText("\n", 1); l.commitText(typed, 1); on(() -> { d.show(Deck.FIX); return 0; }); settle();
            ai.code = 200; ai.wait = 0; ai.says = "git status && git log";
            tap("Fix"); wait("2 / 2  ·  Fix"); settle(); check("the line typed in a terminal: " + has.call(), has.call().equals("git status && git log|"));
            tap("One version back"); settle(); String back = has.call(); tap("One version on"); settle(); check("back and on there: " + back, back.equals(typed + "|") && has.call().equals("git status && git log|"));
            ai.says = "1. git status\n2. git log"; tap("Cleaner"); wait("3 / 3  ·  Cleaner"); settle(); SystemClock.sleep(400);
            check("several lines go in as one paste: " + has.call().replace("\n", "/"), has.call().equals(ai.says + "|") && !there("Paste"));
            l.commitText(" ok", 1); tap("One version back"); settle(); tap("One version back"); settle(); check("and can be taken back: " + has.call().replace("\n", "/"), has.call().equals(ai.says + "|") || has.call().equals("git status && git log|"));
            // something stands before ours, nobody knows what
            l.commitText("\n", 1); l.commitText("sudo ", 1); l.forget(); l.commitText("gti lgo now", 1); has.call();
            ai.says = "git log now"; tap("Fix"); wait("2 / 2  ·  Fix"); settle(); check("only what we know is changed: " + has.call(), has.call().equals("sudo git log now|"));
            ai.says = "git log\nnow"; tap("Fix"); String hint = "Pasted. Empty the line yourself before you paste another version"; wait(hint); settle(); SystemClock.sleep(400);
            check("lines after something else: " + has.call().replace("\n", "/"), has.call().equals("sudo git log\nnow|") && there(hint) && there("Paste")); picture("fix-shell");
            tap("One version back"); settle(); check("then it only shows the versions", there("git log now") && has.call().equals("sudo git log\nnow|"));
            // a password
            l.commitText("\n", 1); l.commitText("hunter22", 1); has.call(); int before = ai.asked.size();
            tap("Fix"); wait("One word alone is not sent from a terminal, it could be a password"); check("one word is not sent", there("One word alone is not sent from a terminal, it could be a password") && ai.asked.size() == before);
            tap("Tidy"); settle(); tap("One version back"); settle(); SystemClock.sleep(400);
            check("and not kept", !new String(java.nio.file.Files.readAllBytes(new File(getTargetContext().getFilesDir(), "nextboard.versions").toPath())).contains("hunter22"));
            // nothing typed: the clip copied last, not a locked one
            String torn = "  cat /data/adb/modules/one/module.prop | grep version;\n  ls /data/adb/modules\n", whole = "cat /data/adb/modules/one/module.prop | grep version; ls /data/adb/modules";
            d.clips.update(-1, torn); SystemClock.sleep(30); d.clips.update(-1, "my locked one"); settle(); sql("UPDATE clips SET lock=1 WHERE text='my locked one'");
            l.commitText("\n", 1); on(() -> { d.show(-1); d.show(Deck.FIX); return 0; }); settle();
            check("the last clip", there("Your last clip") && there("Paste") && there(torn)); picture("fix-clips");
            tap("Tidy"); settle(); check("put right here, the terminal does not see it yet", there(whole) && has.call().equals("|"));
            tap("Paste"); SystemClock.sleep(500); check("Paste: " + has.call(), has.call().equals(whole + "|"));
            settle(); check("from now on it is the line itself", !there("Paste") && there("2 / 2  ·  Tidy"));
            // a terminal without suggestions, and a game
            InputConnection quiet = new InputConnectionWrapper(shell, false) { @Override public CharSequence getTextBeforeCursor(int n, int f) { return "not for us"; } };
            on(() -> { shell.clear(); Keys.start(me.ime, quiet, new EditorInfo(), false); d.show(-1); d.show(Deck.FIX); return 0; }); settle();
            picture("fix-quiet"); check("a field that says nothing: " + on(() -> d.fix.where.getText()), there("1 / 2  ·  Original") && there(torn) && there("Paste"));
            tap("Tidy"); settle(); tap("Paste"); SystemClock.sleep(400); check("takes it too: " + has.call(), has.call().equals(whole + "|"));
            sql("DELETE FROM clips");
        }
        private void finds() throws Exception {
            Deck d = open();
            EditText app = on(() -> new EditText(me));
            on(() -> { Keys.start(me.ime, app.onCreateInputConnection(new EditorInfo()), new EditorInfo(), false); return 0; });
            settle(); d.work.submit(() -> { try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL("DELETE FROM clips"); } }).get();
            String order = "Order 482913 is on its way, see https://example.com/track?id=77 or write to help@example.org", home = "12 Blue Street, second floor";
            d.clips.update(-1, home); settle();
            on(() -> { d.show(0); return 0; }); settle();
            check("only one kind: nothing to choose: " + kinds(), kinds().isEmpty());
            for (String s : new String[] { "https://example.com/track?id=77", "+98 912 345 6789", "my secret 7788", order }) { d.clips.update(-1, s); SystemClock.sleep(20); }
            settle();
            check("what is there can be chosen: " + kinds(), kinds().equals("All,Links,Numbers,Emails"));
            picture("finds-all");
            tap("Links"); check("a link in two clips is one: " + shown(), shown().equals("https://example.com/track?id=77"));
            tap("Emails"); check("the address alone: " + shown(), shown().equals("help@example.org"));
            tap("Numbers"); check("numbers, not those of a link: " + shown(), shown().equals("482913 | 7788 | +98 912 345 6789"));
            picture("finds-numbers");
            tap("482913"); settle();
            check("only the number is written: " + app.getText(), app.getText().toString().equals("482913"));
            press("482913", ""); settle();
            check("holding it opens its clip", on(() -> find(d, "Short word")) != null && shown().startsWith(order.substring(0, 20)));
            picture("finds-buttons");

            // deleted, and back
            tap("Delete"); settle();
            check("deleted: " + kinds(), !shown().contains("Order") && kinds().equals("All,Links,Numbers"));
            picture("finds-undo");
            tap("Undo"); settle();
            check("and back, with what is in it: " + kinds(), shown().contains("Order") && kinds().equals("All,Links,Numbers,Emails"));
            check("nothing is left of the way back", "0".equals(one("SELECT count(*) FROM sqlite_temp_master WHERE name='bin'")) && on(() -> find(d, "Undo")) == null);
            copyPicture("hills.png", true); SystemClock.sleep(500); settle();
            File[] had = new File(getTargetContext().getFilesDir(), "nextboard.pictures").listFiles();
            tap("Pictures"); check("pictures alone: " + shown(), shown().equals("picture"));
            tap(on(() -> Gboard.find(d, v -> "Picture".contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()))), 700); settle(); tap("Delete"); settle();
            boolean stays = had.length == 1 && had[0].exists();
            on(() -> { d.show(-1); return 0; }); settle(); settle();
            check("a deleted picture's file goes when the page does, not before", stays && !had[0].exists());

            // a word for a clip
            on(() -> { d.show(0); return 0; }); settle();
            press(home, "Short word");
            check("a word is asked for", d.editor.names());
            type("My Addr"); picture("finds-word"); tap("Save"); check("not with a space", d.editor.names() && on(() -> find(roots().get(0), "One word, without spaces") != null));
            on(() -> { Keys.started(me.ime).deleteSurroundingText(7, 0); return 0; }); SystemClock.sleep(200); type("Addr"); tap("Save"); settle();
            check("then it has it: " + one("SELECT name FROM clips WHERE text LIKE '12 Blue%'"), "addr".equals(one("SELECT name FROM clips WHERE text LIKE '12 Blue%'")) && kinds().endsWith("Short words"));
            java.lang.reflect.Field rf = Deck.class.getDeclaredField("result"); rf.setAccessible(true);
            Result r = (Result) rf.get(d);
            on(() -> { d.show(-1); Keys.start(me.ime, app.onCreateInputConnection(new EditorInfo()), field(), false); app.setText("Come to ADDR"); app.setSelection(12); r.typed(); return 0; }); SystemClock.sleep(400);
            check("typed in an app, it is offered", r.has());
            on(() -> { ((TextView) r.getChildAt(1)).performClick(); return 0; }); settle();
            check("and stands in place of the word: " + app.getText(), app.getText().toString().equals("Come to " + home));
            on(() -> { app.setText("Come to addresses"); app.setSelection(17); r.typed(); return 0; }); SystemClock.sleep(400);
            check("not for a longer word", !r.has());
            java.nio.file.Files.write(new File(getTargetContext().getFilesDir(), "nextboard.conf").toPath(), "clips=1\n".getBytes());
            on(() -> { d.clips.limit(); return 0; }); settle();
            check("a limit does not take a clip with a word", "1".equals(one("SELECT count(*) FROM clips WHERE name='addr'")));
            new File(getTargetContext().getFilesDir(), "nextboard.conf").delete();

            // deleted in the list it stays with the short words, and there it goes for good
            String off = "SELECT off || pin FROM clips WHERE name='addr'";
            d.work.submit(() -> { try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL("DELETE FROM clips WHERE name IS NULL"); } }).get();
            d.clips.update(-1, "milk"); d.clips.update(-1, "bread"); settle(); on(() -> { d.show(0); return 0; }); settle();
            press("milk", "Pin");
            press("bread", "Select"); View bar = (View) on(() -> find(d, "End selecting")).getParent(); on(() -> find(bar, "All").performClick()); settle(); check("all of them, without the pinned one: " + d.clips.count(), d.clips.count() == 2);
            tap("Delete"); tap("Delete?"); settle();
            check("the list is empty but for the pin: " + shown() + " " + kinds(), shown().equals("milk") && kinds().endsWith("Short words") && on(() -> find(d, "Deleted. Short words are kept")) != null);
            picture("finds-kept");
            tap("Short words"); check("it is still there: " + shown(), shown().equals(home)); tap("All");
            tap("Undo"); settle(); check("Undo brings it back into the list: " + shown(), shown().contains(home) && shown().contains("bread") && "00".equals(one(off)));
            press(home, "Pin"); press(home, "Delete"); settle(); check("pinned and with a word: off the list", !shown().contains(home) && "10".equals(one(off)));
            on(() -> { d.clips.find("Blue"); return 0; }); settle(); check("nor does a search in the list find it", !shown().contains(home)); on(() -> { d.clips.find(""); return 0; }); settle();
            tap("Undo"); settle(); check("back with its pin", shown().contains(home) && "01".equals(one(off)));
            press(home, "Unpin"); press(home, "Delete"); settle(); d.clips.update(-1, home); settle(); check("copied again it is in the list again: " + one(off), shown().contains(home) && "00".equals(one(off)));
            press(home, "Delete"); settle(); tap("Short words"); press(home, "Delete"); settle(); check("deleted there it is gone", one(off) == null && !kinds().contains("Short words"));
            // meanwhile the database gives its number to another one
            d.clips.update(-1, "copied meanwhile"); settle(); tap("Undo"); settle(); check("Undo after something new was copied: " + shown(), shown().contains("copied meanwhile") && "1".equals(one("SELECT count(*) FROM clips WHERE name='addr'")));
            press("milk", "Unpin"); press("milk", "Delete"); press("copied meanwhile", "Delete"); press("bread", "Delete"); settle();

            // doubles
            java.io.File conf = new File(getTargetContext().getFilesDir(), "nextboard.conf");
            String count = "SELECT count(*) FROM clips WHERE text LIKE '%one%two%'";
            copyPicture("hills.png", true); SystemClock.sleep(500);
            d.clips.update(-1, "one two"); SystemClock.sleep(20); d.clips.update(-1, " one  two\n"); SystemClock.sleep(20); d.clips.update(-1, "x one two"); settle(); check("off: doubles stay", "3".equals(one(count)));
            java.nio.file.Files.write(conf.toPath(), "twins=1\n".getBytes());
            on(() -> { d.show(-1); d.show(0); return 0; }); settle(); settle();
            check("on: the older one goes the next time the page opens: " + shown(), "2".equals(one(count)) && "0".equals(one("SELECT count(*) FROM clips WHERE text='one two'")));
            d.clips.update(-1, "one two\r\n"); settle(); check("and at once with a new one", "2".equals(one(count)) && "1".equals(one("SELECT count(*) FROM clips WHERE text LIKE 'one two%'")));
            press("one two", "Pin"); d.clips.update(-1, "one two "); d.clips.update(-1, "\u200b"); settle(); check("a pinned one is left alone, and so are pictures", "3".equals(one(count)) && "1".equals(one("SELECT count(*) FROM clips WHERE size=0")));
            conf.delete(); d.work.submit(() -> { try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null)) { db.execSQL("DELETE FROM clips WHERE name IS NULL"); } }).get();

            // a date and a time in the other language
            Result.languages = List.of(Moment.language("en-US"), Moment.language("fa-IR"));
            on(() -> { d.show(-1); app.setText("On 30 Dec 2026"); app.setSelection(14); r.typed(); return 0; }); SystemClock.sleep(600);
            check("a date is offered, also in numbers", r.has() && "۹ دی ۱۴۰۵".contentEquals(((TextView) r.getChildAt(0)).getText()) && "۱۴۰۵/۱۰/۹".contentEquals(((TextView) r.getChildAt(1)).getText()));
            picture("finds-date");
            on(() -> ((TextView) r.getChildAt(0)).performClick()); settle(); check("and written: " + app.getText(), app.getText().toString().equals("On \u200f۹ دی ۱۴۰۵"));
            on(() -> { app.setText("at 5:30 PM "); app.setSelection(11); r.typed(); return 0; }); SystemClock.sleep(400); picture("finds-time");
            on(() -> ((TextView) r.getChildAt(1)).performClick()); settle(); check("a time, the second way: " + app.getText(), app.getText().toString().equals("at ۱۷:۳۰ "));
            on(() -> { app.setText("30 Dec"); app.setSelection(6); r.typed(); return 0; }); SystemClock.sleep(400); check("one way, one button", r.has() && r.getChildAt(1).getVisibility() != View.VISIBLE);
            on(() -> { app.setText("2*3"); app.setSelection(3); r.typed(); return 0; }); SystemClock.sleep(400); check("a sum has both again", "6".contentEquals(((TextView) r.getChildAt(0)).getText()) && r.getChildAt(1).getVisibility() == View.VISIBLE);
            java.nio.file.Files.write(conf.toPath(), "dates=0\n".getBytes());
            on(() -> { app.setText("30 Dec 2026"); app.setSelection(11); r.typed(); return 0; }); SystemClock.sleep(400); check("off: nothing", !r.has());
            java.nio.file.Files.write(conf.toPath(), "dates=5\n".getBytes());
            on(() -> { r.typed(); return 0; }); SystemClock.sleep(400); check("always German", r.has() && "30. Dezember 2026".contentEquals(((TextView) r.getChildAt(0)).getText()));
            conf.delete();

            // locked
            boolean[] user = { false }; int[] asked = { 0 };
            d.clips.lock.proved = () -> user[0]; d.clips.lock.ask = () -> asked[0]++; d.clips.lock.possible = () -> false;
            d.clips.update(-1, "my secret 7788"); d.clips.update(-1, "open 5566"); settle();
            on(() -> { d.show(0); return 0; }); settle();
            press("my secret 7788", "Lock"); check("no lock on a phone without one", shown().contains("secret"));
            d.clips.lock.possible = () -> true;
            press("my secret 7788", ""); press("my secret 7788", "Lock");
            picture("finds-kinds");
            check("a locked clip is gone from the others: " + shown() + " " + kinds(), !shown().contains("secret") && kinds().endsWith("Locked"));
            tap("Numbers"); check("and what is in it too: " + shown(), !shown().contains("7788") && shown().contains("5566")); tap("All");
            on(() -> { d.clips.find("secret"); return 0; }); settle(); check("no search finds it", !shown().contains("secret")); on(() -> { d.clips.find(""); return 0; }); settle();
            on(() -> { d.show(Deck.ALL); return 0; }); settle(); check("nor is it on the first page", on(() -> find(d, "open 5566")) != null && on(() -> find(d, "my secret 7788")) == null); on(() -> { d.show(0); return 0; }); settle();
            tab("Locked"); settle(); check("the phone asks who it is", asked[0] == 1 && !shown().contains("secret"));
            user[0] = true; tab("Locked"); settle(); check("the user sees it: " + shown(), shown().equals("my secret 7788")); picture("finds-locked");
            on(() -> { d.show(-1); return 0; }); user[0] = false; on(() -> { d.show(0); return 0; }); settle(); check("the next time it is closed again", !shown().contains("secret"));
            d.clips.update(-1, "my secret 7788"); settle(); check("copied again it stays locked", !shown().contains("secret") && "1".equals(one("SELECT count(*) FROM clips WHERE text='my secret 7788' AND lock=1")));
            user[0] = true; tab("Locked"); settle(); press("my secret 7788", "Unlock"); check("unlocked it is with the others: " + kinds(), shown().contains("secret") && !kinds().contains("Locked"));

            // the phone is locked: whoever holds it sees the keys, but nothing of the user's own
            String name = one("SELECT ifnull(max(name), 'none') FROM clips WHERE lock=0");
            d.clips.lock.closed = () -> true;
            for (int n : new int[] { 0, Deck.SCAN, Deck.FIX }) { on(() -> { d.show(-1); d.show(n); return 0; }); settle(); check("page " + n + " is closed on a locked phone", there("Unlock the phone first") && !there("open 5566") && !there("my secret 7788")); }
            picture("finds-closed");
            d.clips.update(-1, "copied while locked"); settle(); check("also what comes in now", !there("copied while locked"));
            on(() -> { d.show(Deck.ALL); return 0; }); settle(); check("no clips on the first page then", there("Calculator") && !there("open 5566") && !there("copied while locked"));
            on(() -> { d.show(2); return 0; }); settle(); check("the keys are there", there("Ctrl") && !there("Unlock the phone first"));
            check("a short word gives nothing", !"none".equals(name) && d.work.submit(() -> d.clips.named(name)).get() == null);
            d.clips.lock.closed = () -> false;
            on(() -> { d.show(0); return 0; }); settle(); check("unlocked all is back: " + shown(), shown().contains("copied while locked") && shown().contains("open 5566") && d.work.submit(() -> d.clips.named(name)).get() != null);

            // what an older version saved
            check("the lists need no table", !one("SELECT group_concat(detail) FROM (SELECT 1)", "EXPLAIN QUERY PLAN SELECT _id, head, size, time, pin, name FROM clips WHERE lock=0 AND off=0 ORDER BY pin DESC, time DESC").contains("TEMP B-TREE"));
            // the real one, without the finger: it may only say no or, right after the phone was unlocked, yes
            Lock real = new Lock(me.ime);
            long t = SystemClock.uptimeMillis(); boolean yes = d.work.submit(() -> real.proved.getAsBoolean()).get();
            check("the phone's own answer: " + real.possible.getAsBoolean() + " " + real.closed.getAsBoolean() + " " + yes + ", " + (SystemClock.uptimeMillis() - t) + " ms", true);
        }
        private static EditorInfo field() { EditorInfo e = new EditorInfo(); e.inputType = android.text.InputType.TYPE_CLASS_TEXT; e.packageName = "dev.nextboard.test"; return e; }
        String one(String none, String q) throws Exception {
            return me.deck.work.submit(() -> { StringBuilder b = new StringBuilder(); try (SQLiteDatabase db = getTargetContext().openOrCreateDatabase("nextboard.db", 0, null); android.database.Cursor c = db.rawQuery(q, null)) { while (c.moveToNext()) b.append(c.getString(c.getColumnCount() - 1)).append("; "); } return b.toString(); }).get();
        }

        private Deck open() throws Exception {
            Context c = getTargetContext();
            c.deleteDatabase("nextboard.db");
            for (String n : new String[] { "nextboard.conf", "nextboard.recent", "nextboard.font", "nextboard.emoji", "nextboard.style", "nextboard.bar" }) new File(c.getFilesDir(), n).delete();
            File[] old = new File(c.getFilesDir(), "nextboard.pictures").listFiles();
            if (old != null) for (File f : old) f.delete();
            new File(c.getFilesDir(), "nextboard.shot").delete();
            Clips.shotsIn = new String[] { "Pictures/NBTEST/%", "-" };
            c.startActivity(new Intent(c, Stand.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), ActivityOptions.makeBasic().setLaunchDisplayId(Integer.parseInt(args.getString("display", "0"))).toBundle());
            for (int i = 0; i < 100 && (me == null || !on(() -> me.deck.isShown() && me.deck.place() != null)); i++) SystemClock.sleep(50);
            android.content.ClipboardManager board = me.getSystemService(android.content.ClipboardManager.class);
            before = on(board::getPrimaryClip);
            // what the user copies while this runs does not come into the test, and is what goes back in the end
            java.lang.reflect.Field own = Clips.class.getDeclaredField("copied"); own.setAccessible(true);
            android.content.ClipboardManager theirs = (android.content.ClipboardManager) Reflect.get(Clips.class, "board", me.deck.clips);
            on(() -> {
                theirs.removePrimaryClipChangedListener((android.content.ClipboardManager.OnPrimaryClipChangedListener) own.get(me.deck.clips));
                board.addPrimaryClipChangedListener(() -> { android.content.ClipData x = board.getPrimaryClip(); if (x != null && !"NextBoard".contentEquals(String.valueOf(x.getDescription().getLabel()))) before = x; });
                return 0;
            });
            Keys.label = "NextBoard"; // the real keyboard would keep it among the user's clips
            // stand.sh ends a run after 80 seconds, then nobody would put it back
            main.postDelayed(() -> { if (before != null) board.setPrimaryClip(before); }, 72_000);
            return me.deck;
        }

        /** As from one app to another: what is said waits in the other one's queue, only a question waits for its answer. */
        private InputConnection far(dev.nextboard.test.Term.Shell shell) {
            return new InputConnectionWrapper(shell, false) {
                @Override public boolean commitText(CharSequence s, int n) { return main.post(() -> shell.commitText(s, n)); }
                @Override public boolean deleteSurroundingText(int a, int b) { return main.post(() -> shell.deleteSurroundingText(a, b)); }
                @Override public boolean sendKeyEvent(android.view.KeyEvent e) { return main.post(() -> shell.sendKeyEvent(e)); }
                @Override public int getCursorCapsMode(int m) { try { return android.os.Looper.getMainLooper().isCurrentThread() ? 0 : on(() -> shell.getCursorCapsMode(m)); } catch (Exception e) { throw new RuntimeException(e); } }
            };
        }
        /** Whatever a keyboard does, the terminal has to show what the keyboard believes, by letters, backspaces and arrows only. */
        private void terminal(Deck deck) throws Exception {
            dev.nextboard.test.Term.Shell shell = on(() -> new dev.nextboard.test.Term.Shell(deck));
            InputConnection far = far(shell);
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
