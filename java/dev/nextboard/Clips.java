package dev.nextboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.ContentUris;
import android.content.Context;
import android.content.ContentResolver;
import android.database.ContentObserver;
import android.database.Cursor;
import android.database.DataSetObserver;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.Log;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.webkit.MimeTypeMap;
import android.widget.CursorAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Everything copied, whole and for good, in a database of our own in the keyboard's private folder. */
final class Clips {
    /** The most characters that go to the app at once: Android carries half a megabyte on this way, and ends who sends more. */
    private static final int PIECE = 50_000;
    /** Android's word for a password (ClipDescription.EXTRA_IS_SENSITIVE), used by apps before it had a name too. */
    private static final String SECRET = "android.content.extra.IS_SENSITIVE";

    /** What we put into Android's clipboard ourselves, to paste it, has this name: it is no new clip. */
    private static final String OURS = "NextBoard";
    /** Before the name of a picture's file, where a text has its first lines. Those never have this character. */
    private static final char PICTURE = 1;
    /** The most bytes of a picture, and the most characters Android's clipboard surely takes. */
    private static final int LARGEST = 32 << 20, MOST = 200_000;

    private final Deck deck;
    private final SQLiteDatabase db;
    /** The pictures, and the folder Gboard may hand files out from: content://(its name).fileprovider/content/ in its manifest. */
    private final File pictures, shared;
    private final ClipboardManager board;
    private final ClipboardManager.OnPrimaryClipChangedListener copied = () -> copied(null);
    private CursorAdapter list;
    /** The clip whose buttons are open. */
    private long chosen = -1;

    Clips(Deck d) {
        deck = d;
        pictures = new File(d.ime.getFilesDir(), "nextboard.pictures");
        shared = new File(d.ime.getFilesDir(), "share_content");
        db = d.ime.openOrCreateDatabase("nextboard.db", Context.MODE_PRIVATE, null);
        db.execSQL("CREATE TABLE IF NOT EXISTS clips(_id INTEGER PRIMARY KEY, hash INTEGER NOT NULL, size INTEGER NOT NULL, time INTEGER NOT NULL, pin INTEGER NOT NULL DEFAULT 0, text TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS by_hash ON clips(hash)");
        d.work.execute(this::heads);
        d.work.execute(this::shots);
        d.ime.getContentResolver().registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, media);
        board = d.ime.getSystemService(ClipboardManager.class);
        board.addPrimaryClipChangedListener(copied);
    }

    void end() {
        board.removePrimaryClipChangedListener(copied);
        deck.ime.getContentResolver().unregisterContentObserver(media);
        main.removeCallbacks(taken);
        deck.work.execute(db::close);
    }

    /** [test]: this instead of what is in Android's clipboard, which other keyboards would keep too. */
    void copied(ClipData test) {
        try {
            ClipData c = test != null ? test : board.getPrimaryClip();
            if (c == null) return;
            ClipDescription d = c.getDescription();
            if (d != null && (OURS.contentEquals(String.valueOf(d.getLabel())) || d.getExtras() != null && d.getExtras().getBoolean(SECRET))) return;
            List<Uri> files = new ArrayList<>();
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < c.getItemCount(); i++) {
                CharSequence t = c.getItemAt(i).getText();
                if (!TextUtils.isEmpty(t)) all.append(all.length() > 0 ? "\n" : "").append(t);
                else if (c.getItemAt(i).getUri() != null) files.add(c.getItemAt(i).getUri());
            }
            // the other app may take its time, so not in the way of our own work
            if (!files.isEmpty()) new Thread(() -> { for (Uri u : files) keep(u); }).start();
            deck.work.execute(() -> {
                String text = all.toString().replace("\0", ""); // the database takes this for the end of a text
                if (text.trim().isEmpty()) return;
                save(text);
                limit();
                refresh();
            });
        } catch (Throwable e) { Log.e(Start.TAG, "copied", e); }
    }

    /** A copied picture, as a file of our own: Android lets us read the app's only until something else is copied. */
    private void keep(Uri from) {
        File f = null;
        try {
            String type = deck.ime.getContentResolver().getType(from);
            if (type == null || !type.startsWith("image/")) return;
            pictures.mkdirs();
            f = File.createTempFile("new", null, pictures);
            MessageDigest sum = MessageDigest.getInstance("SHA-256");
            try (InputStream in = deck.ime.getContentResolver().openInputStream(from); OutputStream out = new FileOutputStream(f)) {
                byte[] b = new byte[65536];
                long all = 0;
                for (int n; (n = in.read(b)) > 0; ) {
                    if ((all += n) > LARGEST) return;
                    sum.update(b, 0, n);
                    out.write(b, 0, n);
                }
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            String end = o.outWidth > 0 ? MimeTypeMap.getSingleton().getExtensionFromMimeType(o.outMimeType) : null;
            if (end == null) return; // not one that can be shown
            byte[] is = sum.digest();
            StringBuilder name = new StringBuilder();
            for (int i = 0; i < 16; i++) name.append(String.format("%02x", is[i]));
            String file = name + "." + end;
            if (!f.renameTo(new File(pictures, file))) return;
            deck.work.execute(() -> {
                ContentValues v = new ContentValues();
                v.put("time", System.currentTimeMillis());
                if (db.update("clips", v, "head=?", new String[] { PICTURE + file }) == 0) {
                    v.put("text", ""); v.put("size", 0); v.put("hash", ByteBuffer.wrap(is).getLong()); v.put("head", PICTURE + file);
                    db.insert("clips", null, v);
                }
                limit();
                refresh();
            });
        } catch (Throwable e) { Log.e(Start.TAG, "picture", e); }
        finally { if (f != null) f.delete(); }
    }

    // ---- screenshots

    /** Where phones keep them. Another place for the test, so that the real keyboard does not take its pictures too. */
    static String[] shotsIn = { "Pictures/Screenshots%", "DCIM/Screenshots%" };
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable taken = this::look;
    private void look() { deck.work.execute(this::shots); }
    /** Android tells of each one several times, while it is still being written. */
    private final ContentObserver media = new ContentObserver(main) { @Override public void onChange(boolean self) { main.removeCallbacks(taken); main.postDelayed(taken, 800); } };
    /** New ones since the last look are clips, if the user wants them and lets Gboard see pictures. Without that Android names none. */
    private void shots() {
        try {
            File seen = new File(deck.ime.getFilesDir(), "nextboard.shot");
            long last = seen.exists() ? Long.parseLong(new String(Files.readAllBytes(seen.toPath()))) : -1, now = 0, hour = System.currentTimeMillis() / 1000 - 3600;
            List<Uri> fresh = new ArrayList<>();
            Bundle q = new Bundle();
            q.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "relative_path LIKE ? OR relative_path LIKE ?");
            q.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, shotsIn);
            q.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "_id DESC");
            q.putInt(ContentResolver.QUERY_ARG_LIMIT, 10);
            try (Cursor c = deck.ime.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[] { "_id", "date_added" }, q, null)) {
                while (c != null && c.moveToNext()) {
                    now = Math.max(now, c.getLong(0));
                    if (last >= 0 && c.getLong(0) > last && c.getLong(1) > hour) fresh.add(0, ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)));
                }
            }
            if (now == last) return;
            Files.write(seen.toPath(), ("" + now).getBytes());
            if (!fresh.isEmpty() && !"0".equals(Settings.read(deck.ime).get("shots"))) new Thread(() -> { for (Uri u : fresh) keep(u); }).start();
        } catch (Throwable e) { Log.e(Start.TAG, "shots", e); }
    }

    /** Pictures no clip has any more. Not the newest files: they may be on their way into the list, or into an app. */
    private void sweep() {
        Set<String> used = new HashSet<>();
        try (Cursor c = db.rawQuery("SELECT head FROM clips WHERE head >= char(1) AND head < char(2)", null)) { while (c.moveToNext()) used.add(c.getString(0).substring(1)); }
        long old = System.currentTimeMillis() - 3_600_000;
        File[] ours = pictures.listFiles(), out = shared.listFiles((d, n) -> n.startsWith("nextboard-"));
        if (ours != null) for (File f : ours) if (!used.contains(f.getName()) && f.lastModified() < old) f.delete();
        if (out != null) for (File f : out) if (f.lastModified() < old) f.delete();
    }

    /** The list never touches the texts themselves, which may be megabytes each: what a card shows stands in the index it is sorted by. */
    private void heads() {
        try {
            boolean has = false;
            try (Cursor c = db.rawQuery("PRAGMA table_info(clips)", null)) { while (c.moveToNext()) has |= c.getString(1).equals("head"); }
            if (!has) db.execSQL("ALTER TABLE clips ADD COLUMN head TEXT");
            for (int n = 1; n > 0; ) {
                n = 0;
                try (Cursor c = db.rawQuery("SELECT _id, substr(text, 1, 600) FROM clips WHERE head IS NULL LIMIT 50", null)) {
                    for (; c.moveToNext(); n++) db.execSQL("UPDATE clips SET head=? WHERE _id=?", new Object[] { head(c.getString(1)), c.getLong(0) });
                }
            }
            // saved twice by versions before 0.4
            db.execSQL("DELETE FROM clips WHERE pin=0 AND EXISTS (SELECT 1 FROM clips b WHERE b.hash=clips.hash AND b._id<>clips._id AND b.text=clips.text AND (b.pin>0 OR b._id>clips._id))");
            db.execSQL("DROP INDEX IF EXISTS by_time");
            db.execSQL("CREATE INDEX IF NOT EXISTS cards ON clips(pin DESC, time DESC, size, head)");
            old();
            sweep();
        } catch (Throwable e) { Log.e(Start.TAG, "heads", e); }
    }
    /** The first lines, without what only makes drawing hard: hidden signs, text direction tricks and towers of accents. The clip itself keeps them. */
    static String head(String s) {
        StringBuilder b = new StringBuilder();
        int marks = 0, lines = 0;
        for (int i = 0, c; i < s.length() && b.length() < 160 && lines < 3; i += Character.charCount(c)) {
            c = s.codePointAt(i);
            int t = Character.getType(c);
            boolean mark = t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.COMBINING_SPACING_MARK;
            marks = mark ? marks + 1 : 0;
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                if (b.length() == 0) continue;
                char last = b.charAt(b.length() - 1);
                if (last == '\n' || c != '\n' && last == ' ') continue;
                if (c == '\n') lines++;
                b.append(c == '\n' ? '\n' : ' ');
            } else if (marks < 4 && t != Character.CONTROL && t != Character.SURROGATE && (t != Character.FORMAT || c == 0x200c || c == 0x200d)) b.appendCodePoint(c);
        }
        return b.toString().trim();
    }

    private void save(String text) {
        try {
            long now = System.currentTimeMillis();
            try (android.database.sqlite.SQLiteStatement s = db.compileStatement("UPDATE clips SET time=? WHERE hash=? AND text=?")) {
                s.bindLong(1, now); s.bindLong(2, text.hashCode()); s.bindString(3, text);
                if (s.executeUpdateDelete() > 0) return;
            }
            ContentValues v = values(text);
            v.put("time", now);
            db.insertOrThrow("clips", null, v);
        } catch (Throwable e) { Log.e(Start.TAG, "save", e); }
    }
    /** The user may want no more than so many. Only with a new one, so that nothing goes away while they look or change their mind. */
    void limit() {
        try {
            int n = Integer.parseInt(Settings.read(deck.ime).getOrDefault("clips", "0"));
            if (n > 0) db.execSQL("DELETE FROM clips WHERE pin=0 AND _id NOT IN (SELECT _id FROM clips WHERE pin=0 ORDER BY time DESC, _id DESC LIMIT " + n + ")");
            old();
            sweep();
        } catch (Throwable e) { Log.e(Start.TAG, "limit", e); }
    }
    /** Nor any that is older than so many days. */
    private void old() {
        long days = Long.parseLong(Settings.read(deck.ime).getOrDefault("days", "0"));
        if (days > 0) db.execSQL("DELETE FROM clips WHERE pin=0 AND time<" + (System.currentTimeMillis() - days * 86_400_000));
    }
    private static ContentValues values(String text) {
        ContentValues v = new ContentValues();
        v.put("text", text); v.put("hash", text.hashCode()); v.put("size", text.length()); v.put("head", head(text.substring(0, Math.min(600, text.length()))));
        return v;
    }
    /** Edited. It keeps its place; if it was deleted meanwhile it is a new one. */
    void update(long id, String text) {
        deck.work.execute(() -> {
            try { if (db.update("clips", values(text), "_id=" + id, null) == 0) save(text); } catch (Throwable e) { Log.e(Start.TAG, "update", e); }
            refresh();
        });
    }

    /** In parts: Android gives a database row two megabytes at most. */
    private String read(long id) {
        StringBuilder all = new StringBuilder();
        for (long from = 1; ; ) {
            try (Cursor c = db.rawQuery("SELECT substr(text, ?, 200000) FROM clips WHERE _id=?", new String[] { "" + from, "" + id })) {
                String part = c.moveToFirst() ? c.getString(0) : "";
                if (part.isEmpty()) return all.toString();
                all.append(part);
                from += part.codePointCount(0, part.length());
            }
        }
    }

    /** Typed, or the way Android's own Paste does it, as the user wants. [picture]: its file, null for a text. */
    private void paste(long id, String picture) {
        deck.editor.found();
        InputConnection to = deck.keys.app();
        if (to == null) return;
        to.finishComposingText();
        deck.keys.over();
        deck.work.execute(() -> { if (picture == null) text(to, read(id)); else picture(to, picture); });
    }
    /** A text that is no clip. */
    void write(String text) {
        InputConnection to = deck.keys.app();
        if (to == null) return;
        to.finishComposingText();
        deck.keys.over();
        text(to, text);
    }
    private boolean android() { return "1".equals(Settings.read(deck.ime).get("paste")); }
    private void text(InputConnection to, String text) {
        boolean android = android() && text.length() <= MOST;
        deck.post(() -> { if (android && !Terminal.moonlight(deck.ime, to, deck.ime.getCurrentInputEditorInfo())) paste(to, ClipData.newPlainText(OURS, text)); else piece(to, text, 0); });
    }
    private void picture(InputConnection to, String name) {
        boolean android = android();
        Uri u = share(name);
        if (u == null) return;
        String type = type(name);
        ClipDescription d = new ClipDescription(OURS, new String[] { type });
        deck.post(() -> {
            if (to != deck.keys.app()) return;
            boolean takes = takes(type);
            if (!android && takes && to.commitContent(new InputContentInfo(u, d), InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)) return;
            paste(to, new ClipData(d, new ClipData.Item(u)));
            // it does not say so, but may take one from Android's clipboard
            if (!takes) toast(Deck.say("If no picture comes, this app takes none here", "اگر عکس نیامد، این برنامه اینجا عکس نمی‌گیرد"));
        });
    }
    private void toast(String s) { Toast.makeText(deck.ime, s, Toast.LENGTH_SHORT).show(); }
    private static String type(String name) { return MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(name.indexOf('.') + 1)); }
    /** Where other apps can read it. */
    private Uri share(String name) {
        try {
            File out = new File(shared, "nextboard-" + name);
            shared.mkdirs();
            if (!out.exists()) Files.copy(new File(pictures, name).toPath(), out.toPath());
            out.setLastModified(System.currentTimeMillis());
            return Uri.parse("content://" + deck.ime.getPackageName() + ".fileprovider/content/nextboard-" + name);
        } catch (Exception e) { Log.e(Start.TAG, "share", e); return null; }
    }
    private boolean takes(String type) {
        EditorInfo e = deck.ime.getCurrentInputEditorInfo();
        if (e != null && e.contentMimeTypes != null) for (String t : e.contentMimeTypes) if (ClipDescription.compareMimeTypes(type, t)) return true;
        return false;
    }
    private void paste(InputConnection to, ClipData c) {
        if (to != deck.keys.app()) return;
        ClipData now = board.getPrimaryClip();
        CharSequence text = c.getItemAt(0).getText();
        // the same text is in there already: nothing to put in, and no message of Android about it
        if (text == null || now == null || now.getItemCount() != 1 || !TextUtils.equals(text, now.getItemAt(0).getText())) board.setPrimaryClip(c);
        deck.keys.action(android.R.id.paste);
    }
    private void edit(long id) {
        deck.work.execute(() -> { String text = read(id); deck.post(() -> { deck.show(-1); deck.editor.open(id, text); }); });
    }
    /** One after the other, with time for the app to take each. Ends when the user goes to another field. */
    private void piece(InputConnection to, String text, int from) {
        if (from >= text.length() || to != deck.keys.app()) return;
        EditorInfo info = deck.ime.getCurrentInputEditorInfo();
        boolean isMoonlight = Terminal.moonlight(deck.ime, to, info);
        boolean isSmart = Terminal.isMoonlightSmart(deck.ime, info);
        int chunkSize = isMoonlight ? 8_000 : PIECE;
        int end = Math.min(text.length(), from + chunkSize);
        if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1)) && end > from + 1) end--; // an emoji is two characters
        String part = text.substring(from, end);
        if (isMoonlight && !(to instanceof Terminal.Line) && !isSmart) Terminal.writeText(to, part, false);
        else to.commitText(part, 1);
        int next = end;
        if (next < text.length()) deck.postDelayed(() -> piece(to, text, next), 40);
    }

    // ---- several at once

    /** In the order they were tapped, null while none are being selected. */
    private LinkedHashSet<Long> picked;
    /** Delete was tapped once: the next time it does. */
    private boolean sure;
    boolean selecting() { return picked != null; }
    /** False: there was nothing to end. */
    boolean stop() {
        if (picked == null) return false;
        picked = null;
        picked();
        return true;
    }
    private void picked() { sure = false; list.notifyDataSetChanged(); deck.refreshBar(); }
    private void pick(long id) { if (!picked.remove(id)) picked.add(id); picked(); }
    /** Instead of the tabs. */
    void bar(LinearLayout to) {
        deck.tab(to, Sign.CLOSE, 0, deck.text, this::stop).setContentDescription(Deck.say("End selecting", "پایان انتخاب"));
        TextView n = deck.label(String.format(java.util.Locale.getDefault(), "%d", picked.size()), 14, deck.dim);
        n.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        to.addView(n, new LinearLayout.LayoutParams(0, -1, 1));
        // pinned ones are meant to stay, they have to be tapped
        icon(to, Sign.ALL, Deck.say("All", "همه"), () -> deck.work.execute(() -> {
            List<Long> ids = new ArrayList<>();
            try (Cursor c = db.rawQuery("SELECT _id FROM clips WHERE pin=0 ORDER BY time DESC", null)) { while (c.moveToNext()) ids.add(c.getLong(0)); }
            deck.post(() -> { if (picked != null) { picked.addAll(ids); picked(); } });
        }));
        if (picked.isEmpty()) return;
        icon(to, Sign.COPY, Deck.say("Copy", "کپی"), () -> together(false));
        icon(to, Sign.PASTE, Deck.say("Paste", "چسباندن"), () -> together(true));
        if (sure) deck.tab(to, Deck.say("Delete?", "حذف؟"), deck.accent, deck.onAccent, this::delete);
        else icon(to, Sign.DELETE, Deck.say("Delete", "حذف"), () -> { sure = true; deck.refreshBar(); });
    }
    private void icon(LinearLayout to, String sign, String name, Runnable go) {
        TextView t = deck.tab(to, sign, deck.key, deck.text, go);
        Deck.name(t, name);
        t.setMinWidth(deck.dp(52));
    }
    /** Its picture's file, "" for a text, null when it is gone. */
    private String file(long id) {
        try (Cursor c = db.rawQuery("SELECT head FROM clips WHERE _id=" + id, null)) {
            String h = c.moveToFirst() ? c.getString(0) + "" : null;
            return h == null ? null : !h.isEmpty() && h.charAt(0) == PICTURE ? h.substring(1) : "";
        }
    }
    private void delete() {
        List<Long> ids = new ArrayList<>(picked);
        stop();
        deck.work.execute(() -> {
            List<String> files = new ArrayList<>();
            db.beginTransaction();
            try {
                for (long id : ids) { files.add(file(id)); db.delete("clips", "_id=" + id, null); }
                db.setTransactionSuccessful();
            } catch (Throwable e) { Log.e(Start.TAG, "delete", e); files.clear(); }
            finally { db.endTransaction(); }
            for (String f : files) if (f != null && !f.isEmpty()) new File(pictures, f).delete();
            refresh();
        });
    }
    /** The texts as one, a line each, then the pictures: into the app, or into Android's clipboard. */
    private void together(boolean paste) {
        List<Long> ids = new ArrayList<>(picked);
        stop();
        InputConnection to = deck.keys.app();
        if (paste) { if (to == null) return; to.finishComposingText(); deck.keys.over(); }
        deck.work.execute(() -> {
            StringBuilder all = new StringBuilder();
            List<String> files = new ArrayList<>();
            for (long id : ids) {
                String f = file(id);
                if (f == null) continue;
                if (f.isEmpty()) all.append(all.length() > 0 ? "\n" : "").append(read(id)); else files.add(f);
                if (!paste && all.length() > MOST) { deck.post(() -> toast(Deck.say("Too long to copy together", "برای کپی با هم خیلی بلند است"))); return; }
            }
            if (paste) {
                if (all.length() > 0) text(to, all.toString());
                // an app needs a moment for each, and the text before them comes in pieces
                long wait = all.length() > 0 ? 400 + all.length() / PIECE * 60L : 0;
                for (String f : files) { deck.postDelayed(() -> deck.work.execute(() -> picture(to, f)), wait); wait += 500; }
                return;
            }
            List<ClipData.Item> items = new ArrayList<>();
            Set<String> types = new LinkedHashSet<>();
            if (all.length() > 0) { items.add(new ClipData.Item(all.toString())); types.add(ClipDescription.MIMETYPE_TEXT_PLAIN); }
            for (String f : files) { Uri u = share(f); if (u != null) { items.add(new ClipData.Item(u)); types.add(type(f)); } }
            if (items.isEmpty()) return;
            ClipData c = new ClipData(new ClipDescription(OURS, types.toArray(new String[0])), items.get(0));
            for (int i = 1; i < items.size(); i++) c.addItem(items.get(i));
            deck.post(() -> board.setPrimaryClip(c));
        });
    }

    // ---- the page

    /** Read off the main thread, shown on it. */
    private void refresh() {
        String q = wanted;
        deck.work.execute(() -> {
            if (q != wanted) return; // more was typed
            Cursor c = db.rawQuery("SELECT _id, head, size, time, pin FROM clips " + (q.isEmpty() ? "" : "WHERE text LIKE ? ESCAPE '!' ") + "ORDER BY pin DESC, time DESC",
                q.isEmpty() ? null : new String[] { "%" + q.replaceAll("[!%_]", "!$0") + "%" });
            c.getCount();
            int at = -1;
            if (seek >= 0) while (c.moveToNext()) if (c.getLong(0) == seek) { at = c.getPosition(); break; }
            int to = at;
            deck.post(() -> {
                if (q == wanted && deck.editor.searches(0)) { hits(c); strip.show(c.getCount(), this::chip, Deck.say("Nothing found", "چیزی پیدا نشد")); }
                else if (list != null && q == wanted && deck.isOpen(0)) {
                    list.changeCursor(c);
                    if (to >= 0) { seek = -1; view.setSelection(to + 1); } // the search line is above the cards
                } else c.close();
            });
        });
    }
    /** What the cards have to have in them; all of them when empty. */
    private volatile String wanted = "";
    void find(String q) { wanted = q; refresh(); }

    View page() {
        deck.work.execute(() -> { try { old(); } catch (Throwable e) { Log.e(Start.TAG, "old", e); } });
        look(); // Android tells of a new screenshot ten seconds late while no keyboard is open
        TextView look = deck.label(Deck.say("Search clips", "جستجوی کلیپ‌ها"), 14, deck.dim);
        look.setCompoundDrawablesRelativeWithIntrinsicBounds(Sign.before(deck, Sign.SEARCH, deck.dim, 18), null, null, null);
        look.setCompoundDrawablePadding(deck.dp(8));
        look.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        look.setPadding(deck.dp(14), 0, deck.dp(14), 0);
        look.setBackground(deck.face(deck.key, 18));
        look.setOnClickListener(v -> { Deck.tick(v); deck.show(-1); deck.editor.search(0, 0); });
        FrameLayout f = new FrameLayout(deck.getContext());
        f.setPadding(deck.dp(2), deck.dp(2), deck.dp(2), deck.dp(4));
        f.addView(look, new FrameLayout.LayoutParams(-1, deck.dp(36)));
        return cards(f);
    }

    // ---- what was found, in the row above the keyboard

    private Strip strip;
    private Cursor hits;
    private void hits(Cursor c) { if (hits != null) hits.close(); hits = c; }
    View results() { wanted = ""; return strip = new Strip(deck); }
    private View chip(int i) {
        hits.moveToPosition(i);
        long id = hits.getLong(0);
        String s = hits.getString(1), picture = picture(s);
        View v;
        if (picture == null) {
            TextView t = deck.label(s == null || s.isEmpty() ? hidden() : s, 13, deck.text);
            t.setSingleLine(false);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            t.setMaxWidth(deck.dp(190));
            t.setPadding(deck.dp(12), 0, deck.dp(12), 0);
            t.setBackground(deck.face(deck.key, 10));
            v = t;
        } else {
            ImageView p = new ImageView(deck.getContext());
            p.setAdjustViewBounds(true);
            p.setBackground(deck.face(deck.special, 10));
            p.setClipToOutline(true);
            p.setContentDescription(Deck.say("Picture", "عکس"));
            p.setMinimumWidth(deck.dp(56));
            small(p, picture);
            v = p;
        }
        v.setOnClickListener(x -> { Deck.tick(x); paste(id, picture); });
        // to edit, pin or delete it there is room on the page
        v.setOnLongClickListener(x -> { deck.editor.found(); deck.show(0); chosen = seek = id; return true; });
        return v;
    }
    /** The clip the page is to open at. */
    private volatile long seek = -1;
    private static String picture(String head) { return head != null && !head.isEmpty() && head.charAt(0) == PICTURE ? head.substring(1) : null; }
    private static String hidden() { return Deck.say("Only hidden characters", "فقط نویسه‌های پنهان"); }

    // ---- the cards

    private ListView view;
    private View cards(View top) {
        wanted = "";
        hits(null);
        chosen = -1;
        picked = null;
        if (list != null) list.changeCursor(null);
        FrameLayout f = new FrameLayout(deck.getContext());
        ListView v = view = new ListView(deck.getContext());
        v.setDivider(null);
        v.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list = new CursorAdapter(deck.getContext(), null, 0) {
            @Override public View newView(Context c, Cursor q, ViewGroup g) { return new Row(); }
            @Override public void bindView(View r, Context c, Cursor q) { ((Row) r).fill(q); }
        };
        v.addHeaderView(top, null, false);
        v.setAdapter(list);
        f.addView(v);
        TextView none = deck.label(Deck.say("What you copy stays here", "هر چه کپی کنید اینجا می‌ماند"), 14, deck.dim);
        f.addView(none, new FrameLayout.LayoutParams(-1, -1));
        none.setVisibility(View.GONE);
        list.registerDataSetObserver(new DataSetObserver() { @Override public void onChanged() { none.setVisibility(list.getCount() == 0 ? View.VISIBLE : View.GONE); } });
        refresh();
        return f;
    }

    /** Of a picture on its card, in dp. */
    private static final int WIDE = 160, HIGH = 96;
    private final LruCache<String, Bitmap> small = new LruCache<>(24);
    private void small(ImageView v, String name) {
        v.setTag(name);
        Bitmap had = small.get(name);
        v.setImageBitmap(had);
        if (had != null) return;
        int w = deck.dp(WIDE), h = deck.dp(HIGH);
        deck.work.execute(() -> {
            try {
                Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(new File(pictures, name)), (d, i, s) -> {
                    float by = Math.max((float) w / i.getSize().getWidth(), (float) h / i.getSize().getHeight());
                    int x = Math.max(w, Math.round(i.getSize().getWidth() * by)), y = Math.max(h, Math.round(i.getSize().getHeight() * by));
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    d.setTargetSize(x, y);
                    d.setCrop(new Rect((x - w) / 2, (y - h) / 2, (x - w) / 2 + w, (y - h) / 2 + h));
                });
                deck.post(() -> { small.put(name, b); if (name.equals(v.getTag())) v.setImageBitmap(b); });
            } catch (Throwable e) { Log.e(Start.TAG, "small", e); }
        });
    }

    private final class Row extends LinearLayout {
        private final TextView head, info, number;
        private final ImageView view;
        private final LinearLayout buttons, card;
        private long id;
        /** Its file, null for a text. */
        private String picture;
        private boolean pinned;

        Row() {
            super(deck.getContext());
            setPadding(deck.dp(2), deck.dp(2), deck.dp(2), deck.dp(2));
            card = new LinearLayout(getContext());
            card.setOrientation(VERTICAL);
            card.setPadding(deck.dp(12), deck.dp(8), deck.dp(12), deck.dp(8));
            card.setBackground(deck.face(deck.key, 10));
            head = deck.label("", 14, deck.text);
            head.setSingleLine(false);
            head.setMaxLines(3);
            head.setEllipsize(TextUtils.TruncateAt.END);
            head.setGravity(Gravity.START);
            head.setTextDirection(TEXT_DIRECTION_FIRST_STRONG);
            info = deck.label("", 11, deck.dim);
            info.setGravity(Gravity.START);
            number = deck.label("", 11, deck.dim);
            LinearLayout below = new LinearLayout(getContext());
            below.setPadding(0, deck.dp(4), 0, 0);
            below.addView(info, new LayoutParams(0, -2, 1));
            below.addView(number);
            view = new ImageView(getContext());
            view.setBackground(deck.face(deck.special, 8));
            view.setClipToOutline(true);
            view.setContentDescription(Deck.say("Picture", "عکس"));
            buttons = new LinearLayout(getContext());
            buttons.setPadding(0, deck.dp(6), 0, 0);
            card.addView(head, new LayoutParams(-1, -2));
            card.addView(view, new LayoutParams(deck.dp(WIDE), deck.dp(HIGH)));
            card.addView(below, new LayoutParams(-1, -2));
            card.addView(buttons, new LayoutParams(-1, -2));
            card.setOnClickListener(v -> { Deck.tick(v); if (picked != null) pick(id); else paste(id, picture); });
            card.setOnLongClickListener(v -> { if (picked != null) pick(id); else { chosen = chosen == id ? -1 : id; list.notifyDataSetChanged(); } return true; });
            addView(card, new LayoutParams(-1, -2));
        }
        void fill(Cursor q) {
            id = q.getLong(0);
            pinned = q.getInt(4) != 0;
            String s = q.getString(1);
            picture = picture(s);
            head.setVisibility(picture == null ? VISIBLE : GONE);
            view.setVisibility(picture == null ? GONE : VISIBLE);
            if (picture != null) small(view, picture);
            boolean on = picked != null && picked.contains(id);
            if (on != card.isSelected()) { card.setSelected(on); card.setBackground(deck.face(on ? deck.special : deck.key, 10)); }
            number.setText((on ? "✓  " : "") + String.format(java.util.Locale.getDefault(), "%d", q.getPosition() + 1));
            head.setText(s == null || s.isEmpty() ? hidden() : s);
            int size = q.getInt(2);
            info.setText((pinned ? Deck.say("Pinned", "سنجاق‌شده") + "  ·  " : "") + when(q.getLong(3))
                + (size > 160 ? "  ·  " + String.format(java.util.Locale.getDefault(), "%,d ", size) + Deck.say("characters", "نویسه") : ""));
            buttons.removeAllViews();
            buttons.setVisibility(id == chosen ? VISIBLE : GONE);
            if (id != chosen) return;
            post(() -> { // the lowest card opens over the edge
                if (!(getParent() instanceof ListView)) return;
                ListView l = (ListView) getParent();
                int over = Math.min(getBottom() - l.getHeight(), getTop());
                if (over > 0) l.smoothScrollBy(over, 150);
            });
            if (picture == null) button(Deck.say("Edit", "ویرایش"), () -> edit(id));
            button(pinned ? Deck.say("Unpin", "برداشتن سنجاق") : Deck.say("Pin", "سنجاق"), "UPDATE clips SET pin=1-pin WHERE _id=?");
            button(Deck.say("Delete", "حذف"), "DELETE FROM clips WHERE _id=?");
            button(Deck.say("Select", "انتخاب"), () -> { chosen = -1; picked = new LinkedHashSet<>(); pick(id); });
        }
        private CharSequence when(long t) {
            long now = System.currentTimeMillis();
            return now - t < 60_000 ? Deck.say("Just now", "همین حالا") : DateUtils.getRelativeTimeSpanString(t, now, 60_000);
        }
        private void button(String s, String sql) {
            long one = id;
            String file = sql.startsWith("DELETE") ? picture : null;
            button(s, () -> { chosen = -1; deck.work.execute(() -> { db.execSQL(sql, new Object[] { one }); if (file != null) new File(pictures, file).delete(); refresh(); }); });
        }
        private void button(String s, Runnable go) {
            TextView t = deck.label(s, 14, deck.text);
            t.setPadding(deck.dp(13), deck.dp(8), deck.dp(13), deck.dp(8));
            t.setBackground(deck.face(deck.special, 10));
            t.setOnClickListener(v -> { Deck.tick(v); go.run(); });
            LayoutParams p = new LayoutParams(-2, -2);
            p.setMarginEnd(deck.dp(6));
            buttons.addView(t, p);
        }
    }
}
