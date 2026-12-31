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
import android.widget.HorizontalScrollView;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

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
    /** What is not there for good by the user's word, so a limit may take it. "off" is one that has a short word and was deleted from the list. */
    private static final String LOOSE = "pin=0 AND lock=0 AND name IS NULL";
    private static final String CARD = "_id, head, size, time, pin, name, "
        // its links, numbers and addresses, see bits()
        + "(SELECT group_concat(kind || text, char(30)) FROM (SELECT kind, text FROM parts WHERE clip=clips._id ORDER BY kind, rowid LIMIT 8))";
    final Lock lock;
    /** The clip whose buttons are open. */
    private long chosen = -1;

    Clips(Deck d) {
        deck = d;
        pictures = new File(d.ime.getFilesDir(), "nextboard.pictures");
        shared = new File(d.ime.getFilesDir(), "share_content");
        db = d.ime.openOrCreateDatabase("nextboard.db", Context.MODE_PRIVATE, null);
        db.execSQL("CREATE TABLE IF NOT EXISTS clips(_id INTEGER PRIMARY KEY, hash INTEGER NOT NULL, size INTEGER NOT NULL, time INTEGER NOT NULL, pin INTEGER NOT NULL DEFAULT 0, text TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS by_hash ON clips(hash)");
        lock = new Lock(d.ime);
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
            Set<String> has = new HashSet<>();
            try (Cursor c = db.rawQuery("PRAGMA table_info(clips)", null)) { while (c.moveToNext()) has.add(c.getString(1)); }
            for (String s : new String[] { "head TEXT", "name TEXT", "lock INTEGER NOT NULL DEFAULT 0", "off INTEGER NOT NULL DEFAULT 0" }) if (!has.contains(s.split(" ")[0])) db.execSQL("ALTER TABLE clips ADD COLUMN " + s);
            // links and the like, and which clips were looked at for them. They go with their clip, whoever deletes it
            db.execSQL("CREATE TABLE IF NOT EXISTS parts(clip INTEGER NOT NULL, kind INTEGER NOT NULL, text TEXT NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS looked(clip INTEGER PRIMARY KEY)");
            db.execSQL("CREATE INDEX IF NOT EXISTS of_clip ON parts(clip)");
            for (String[] t : new String[][] { { "gone", "DELETE" }, { "edited", "UPDATE OF text" } })
                db.execSQL("CREATE TRIGGER IF NOT EXISTS " + t[0] + " AFTER " + t[1] + " ON clips BEGIN DELETE FROM parts WHERE clip=old._id; DELETE FROM looked WHERE clip=old._id; END");
            for (int n = 1; n > 0; ) {
                n = 0;
                try (Cursor c = db.rawQuery("SELECT _id, substr(text, 1, 600) FROM clips WHERE head IS NULL LIMIT 50", null)) {
                    for (; c.moveToNext(); n++) db.execSQL("UPDATE clips SET head=? WHERE _id=?", new Object[] { head(c.getString(1)), c.getLong(0) });
                }
            }
            // saved twice by versions before 0.4
            db.execSQL("DELETE FROM clips WHERE " + LOOSE + " AND EXISTS (SELECT 1 FROM clips b WHERE b.hash=clips.hash AND b._id<>clips._id AND b.text=clips.text AND (b.pin>0 OR b._id>clips._id))");
            db.execSQL("DROP INDEX IF EXISTS by_time");
            db.execSQL("DROP INDEX IF EXISTS cards");
            db.execSQL("DROP INDEX IF EXISTS shown");
            db.execSQL("CREATE INDEX IF NOT EXISTS listed ON clips(lock, off, pin DESC, time DESC, size, head, name)");
            db.execSQL("CREATE INDEX IF NOT EXISTS names ON clips(name) WHERE name IS NOT NULL");
            old();
            sweep();
            // with room between them: the first time these are all clips
            work(this::parts);
        } catch (Throwable e) { Log.e(Start.TAG, "heads", e); }
    }
    /** Looks for links and the like in clips that nobody looked at yet, some at a time. */
    private void parts() {
        try {
            List<Long> ids = new ArrayList<>();
            try (Cursor c = db.rawQuery("SELECT _id FROM clips WHERE _id NOT IN (SELECT clip FROM looked) ORDER BY _id DESC LIMIT 20", null)) { while (c.moveToNext()) ids.add(c.getLong(0)); }
            if (ids.isEmpty()) return;
            db.beginTransaction();
            try {
                for (long id : ids) {
                    String s;
                    try (Cursor c = db.rawQuery("SELECT substr(text, 1, " + Parts.FAR + ") FROM clips WHERE _id=" + id, null)) { s = c.moveToFirst() ? c.getString(0) : ""; }
                    for (Parts p : Parts.of(s)) db.execSQL("INSERT INTO parts VALUES(?, ?, ?)", new Object[] { id, p.kind, p.text });
                    db.execSQL("INSERT INTO looked VALUES(" + id + ")");
                }
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
            work(ids.size() == 20 ? this::parts : this::refresh);
        } catch (Throwable e) { Log.e(Start.TAG, "parts", e); }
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
            try (android.database.sqlite.SQLiteStatement s = db.compileStatement("UPDATE clips SET time=?, off=0 WHERE hash=? AND text=?")) {
                s.bindLong(1, now); s.bindLong(2, text.hashCode()); s.bindString(3, text);
                if (s.executeUpdateDelete() > 0) return;
            }
            ContentValues v = values(text);
            v.put("time", now);
            db.insertOrThrow("clips", null, v);
            twins(text);
            parts();
        } catch (Throwable e) { Log.e(Start.TAG, "save", e); }
    }
    /** The user may want no more than so many. Only with a new one, so that nothing goes away while they look or change their mind. */
    void limit() {
        try {
            int n = Integer.parseInt(Settings.read(deck.ime).getOrDefault("clips", "0"));
            if (n > 0) db.execSQL("DELETE FROM clips WHERE " + LOOSE + " AND _id NOT IN (SELECT _id FROM clips WHERE " + LOOSE + " ORDER BY time DESC, _id DESC LIMIT " + n + ")");
            old();
            sweep();
        } catch (Throwable e) { Log.e(Start.TAG, "limit", e); }
    }
    /** The user may want each only once: the older one goes when only spaces and empty lines differ. [text]: a new one, null: look through all. */
    private void twins(String text) {
        boolean on = "1".equals(Settings.read(deck.ime).get("twins"));
        if (!on || text == null && single) { single = on; return; }
        String like = text == null || !single ? null : same(text);
        List<Long> old = new ArrayList<>();
        Set<UUID> had = new HashSet<>();
        // a text of quite another length is not the same, and pictures have none
        try (Cursor c = db.rawQuery("SELECT _id, text FROM clips WHERE " + LOOSE + " AND size BETWEEN " + (like == null ? 1 : Math.max(1, like.length())) + " AND " + (like == null ? MOST : Math.min(MOST, 2 * text.length() + 50)) + " ORDER BY time DESC, _id DESC", null)) {
            while (c.moveToNext()) {
                String s = same(c.getString(1));
                if ((like == null || like.equals(s)) && !had.add(UUID.nameUUIDFromBytes(s.getBytes(StandardCharsets.UTF_8)))) old.add(c.getLong(0));
            }
        }
        for (long id : old) db.delete("clips", "_id=" + id, null);
        single = true;
    }
    /** All were looked through since the user wants it. */
    private boolean single;
    /** Without what nobody sees: spaces at the ends of lines, empty lines, hidden signs. How far a line is moved in stays, it means something in code. */
    static String same(String s) {
        StringBuilder b = new StringBuilder();
        int spaces = 0;
        boolean line = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ("\u200b\u200e\u200f\u2060\ufeff".indexOf(c) >= 0) continue;
            if (c == '\n') { line = true; spaces = 0; continue; }
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) { spaces++; continue; }
            if (b.length() > 0) b.append(line ? "\n" + " ".repeat(spaces) : spaces > 0 ? " " : "");
            line = false;
            spaces = 0;
            b.append(c);
        }
        return b.toString();
    }
    /** Nor any that is older than so many days. */
    private void old() {
        long days = Long.parseLong(Settings.read(deck.ime).getOrDefault("days", "0"));
        if (days > 0) db.execSQL("DELETE FROM clips WHERE " + LOOSE + " AND time<" + (System.currentTimeMillis() - days * 86_400_000));
    }
    private static ContentValues values(String text) {
        ContentValues v = new ContentValues();
        v.put("text", text); v.put("hash", text.hashCode()); v.put("size", text.length()); v.put("head", head(text.substring(0, Math.min(600, text.length()))));
        return v;
    }
    /** Edited. It keeps its place; if it was deleted meanwhile it is a new one. */
    void update(long id, String text) {
        deck.work.execute(() -> {
            try { if (db.update("clips", values(text), "_id=" + id, null) == 0) save(text); else { twins(text); parts(); } } catch (Throwable e) { Log.e(Start.TAG, "update", e); }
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

    /** The text copied last, null when there is none. Not one that is locked, and not on the main thread. */
    String newest() {
        try (Cursor c = db.rawQuery("SELECT _id FROM clips WHERE lock=0 AND off=0 AND size BETWEEN 1 AND 100000 ORDER BY time DESC LIMIT 1", null)) { return c.moveToFirst() ? read(c.getLong(0)) : null; }
    }
    /** A text that was put right. In a terminal several lines go in as one paste, typed they would run one by one. */
    void put(String text) {
        InputConnection to = deck.keys.app();
        if (to == null) return;
        if (text.indexOf('\n') < 0 || !deck.keys.terminal(to)) { write(text); return; }
        deck.keys.over();
        boolean alone = to instanceof Terminal.Line && ((Terminal.Line) to).empty();
        paste(to, ClipData.newPlainText(OURS, text));
        if (alone) ((Terminal.Line) to).pasted(text);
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
    int count() { return picked == null ? 0 : picked.size(); }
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
            try (Cursor c = db.rawQuery("SELECT _id FROM clips WHERE " + (kind == PINNED ? "" : "pin=0 AND ") + where(kind) + " ORDER BY time DESC", null)) { while (c.moveToNext()) ids.add(c.getLong(0)); }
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
        delete(ids);
    }

    // ---- deleted, and back again

    /** How long the way back is offered. */
    private static final int REGRET = 6000;
    private LinearLayout undo;
    private final Runnable forget = this::forget;
    /** One with a short word goes for good only where the short words are. Elsewhere it is only no longer in the list. */
    private void delete(List<Long> ids) {
        boolean all = shown == NAMED || shown == LOCKED;
        work(() -> {
            int kept = 0;
            empty();
            db.beginTransaction();
            try {
                // only in memory: it is gone with the keyboard
                db.execSQL("CREATE TEMP TABLE bin AS SELECT * FROM clips WHERE 0");
                for (long id : ids) {
                    db.execSQL("INSERT INTO bin SELECT * FROM clips WHERE _id=" + id);
                    ContentValues v = new ContentValues();
                    v.put("off", 1); v.put("pin", 0);
                    int is = all ? 0 : db.update("clips", v, "name IS NOT NULL AND _id=" + id, null);
                    if (is == 0) db.delete("clips", "_id=" + id, null);
                    kept += is;
                }
                db.setTransactionSuccessful();
            } catch (Throwable e) { Log.e(Start.TAG, "delete", e); }
            finally { db.endTransaction(); }
            refresh();
            boolean some = kept > 0;
            deck.post(() -> {
                if (undo == null || !undo.isAttachedToWindow()) { forget(); return; }
                ((TextView) undo.getChildAt(0)).setText(some ? Deck.say("Deleted. Short words are kept", "حذف شد. کلمه‌های کوتاه می‌مانند") : Deck.say("Deleted", "حذف شد"));
                undo.setVisibility(View.VISIBLE);
                deck.removeCallbacks(forget);
                deck.postDelayed(forget, REGRET);
            });
        });
    }
    /** From now on they are gone. */
    private void forget() {
        deck.removeCallbacks(forget);
        if (undo != null) undo.setVisibility(View.GONE);
        work(this::empty);
    }
    private void empty() {
        try {
            List<String> files = new ArrayList<>();
            try (Cursor c = db.rawQuery("SELECT 1 FROM sqlite_temp_master WHERE name='bin'", null)) { if (!c.moveToFirst()) return; }
            try (Cursor c = db.rawQuery("SELECT head FROM bin WHERE head >= char(1) AND head < char(2) AND head NOT IN (SELECT head FROM clips WHERE head IS NOT NULL)", null)) { while (c.moveToNext()) files.add(c.getString(0).substring(1)); }
            db.execSQL("DROP TABLE bin");
            for (String f : files) new File(pictures, f).delete();
        } catch (Throwable e) { Log.e(Start.TAG, "empty", e); }
    }
    private void undo() {
        deck.removeCallbacks(forget);
        undo.setVisibility(View.GONE);
        work(() -> {
            // not what was copied again meanwhile
            try {
                db.execSQL("UPDATE clips SET off=0, pin=(SELECT pin FROM bin b WHERE b._id=clips._id) WHERE off=1 AND _id IN (SELECT _id FROM bin WHERE off=0)");
                // the database gives the number of the newest once more, to what was copied meanwhile
                db.execSQL("UPDATE bin SET _id=NULL WHERE _id IN (SELECT _id FROM clips)");
                db.execSQL("INSERT INTO clips SELECT * FROM bin b WHERE NOT EXISTS (SELECT 1 FROM clips c WHERE c.hash=b.hash AND c.text=b.text AND (c.size>0 OR c.head=b.head))");
                parts();
            } catch (Throwable e) { Log.e(Start.TAG, "undo", e); }
            empty();
            refresh();
        });
    }
    private View undoBar() {
        undo = new LinearLayout(deck.getContext());
        undo.setGravity(Gravity.CENTER_VERTICAL);
        undo.setBackground(deck.face(deck.text, 12));
        undo.setClickable(true);
        TextView t = deck.label("", 14, deck.base), b = deck.label(Deck.say("Undo", "برگرداندن"), 14, deck.base);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        t.setPadding(deck.dp(16), 0, deck.dp(8), 0);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setPadding(deck.dp(18), 0, deck.dp(18), 0);
        b.setBackground(deck.face(0, 12));
        b.setOnClickListener(v -> { Deck.tick(v); undo(); });
        undo.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
        undo.addView(b, new LinearLayout.LayoutParams(-2, -1));
        undo.setVisibility(View.GONE);
        undo.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) { if (v == undo) forget(); }
        });
        return undo;
    }

    // ---- only some of them

    /** The first three are parts of clips, see Parts. */
    private static final int EVERY = 0, PICTURES = 4, PINNED = 5, NAMED = 6, LOCKED = 7;
    private static final String[][] KINDS = { { "All", "همه" }, { "Links", "لینک‌ها" }, { "Numbers", "شماره‌ها" }, { "Emails", "ایمیل‌ها" }, { "Pictures", "عکس‌ها" }, { "Pinned", "سنجاق‌شده" }, { "Short words", "کلمه‌های کوتاه" }, { "Locked", "قفل‌شده" } };
    private volatile int kind;
    /** Of the user's clips these kinds are there. */
    private List<Integer> kinds = List.of();
    private LinearLayout chips;
    private static final String[] SIGNS = { null, Sign.LINK, Sign.DIGITS, Sign.MAIL, Sign.PICTURE, Sign.PIN, Sign.TAG, Sign.LOCK };
    /** What can be written alone out of this card's clip: the kind as one digit, then the text. Nothing when it is all the clip has.
     *  shortcut: eight at most, the chips above the cards show the others */
    private static List<String> bits(Cursor q) {
        String s = q.getString(6);
        if (s == null) return List.of();
        List<String> all = new ArrayList<>();
        for (String b : s.split("\u001e")) if (b.length() > 1 && part(b.charAt(0) - '0')) all.add(b);
        return all.size() == 1 && q.getInt(2) == all.get(0).length() - 1 ? List.of() : all;
    }
    private static boolean part(int kind) { return kind >= Parts.LINK && kind <= Parts.MAIL; }
    private static String where(int kind) {
        return "lock=" + (kind == LOCKED ? 1 : 0) + (kind == NAMED ? "" : " AND off=0") + (kind == PICTURES ? " AND head >= char(1) AND head < char(2)" : kind == PINNED ? " AND pin>0" : kind == NAMED ? " AND name IS NOT NULL" : "");
    }
    private List<Integer> kinds() {
        List<Integer> all = new ArrayList<>(List.of(EVERY));
        try (Cursor c = db.rawQuery("SELECT DISTINCT kind FROM parts WHERE clip NOT IN (SELECT _id FROM clips WHERE lock=1 OR off=1) ORDER BY kind", null)) { while (c.moveToNext()) all.add(c.getInt(0)); }
        for (int k : new int[] { PICTURES, PINNED, NAMED, LOCKED }) try (Cursor c = db.rawQuery("SELECT 1 FROM clips WHERE " + where(k) + " LIMIT 1", null)) { if (c.moveToFirst()) all.add(k); }
        return all;
    }
    private void chips(List<Integer> now) {
        if (chips == null) return;
        kinds = now;
        ((View) chips.getParent()).setVisibility(now.size() > 1 ? View.VISIBLE : View.GONE);
        chips.removeAllViews();
        for (int k : now) {
            boolean on = k == kind;
            String name = Deck.say(KINDS[k][0], KINDS[k][1]);
            int color = on ? deck.onAccent : deck.text;
            TextView t = SIGNS[k] == null ? deck.label(name, 13, color) : new Sign(deck, SIGNS[k], 14, color, 0);
            if (SIGNS[k] == null) t.setPadding(deck.dp(15), 0, deck.dp(15), 0);
            t.setContentDescription(name);
            t.setBackground(deck.face(on ? deck.accent : deck.key, 15));
            t.setSelected(on);
            t.setOnClickListener(v -> { Deck.tick(v); if (k == LOCKED && kind != LOCKED) locked(); else only(k); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(SIGNS[k] == null ? -2 : deck.dp(46), -1);
            p.setMarginEnd(deck.dp(6));
            chips.addView(t, p);
            if (on) t.post(() -> t.requestRectangleOnScreen(new Rect(-deck.dp(40), 0, t.getWidth() + deck.dp(40), t.getHeight()), true)); // with some of its neighbors
        }
    }
    private void only(int k) {
        stop();
        kind = k;
        chosen = -1;
        chips(kinds);
        refresh();
    }
    /** The locked ones, when it is the user. */
    private void locked() {
        if (!lock.possible.getAsBoolean()) { only(LOCKED); return; } // the phone itself is open to everyone now
        deck.work.execute(() -> { boolean yes = lock.proved.getAsBoolean(); deck.post(() -> { if (!deck.isOpen(0)) return; if (yes) only(LOCKED); else lock.ask.run(); }); });
    }
    /** The keyboard came back from the screen with the fingerprint. */
    void back() {
        if (!lock.back()) return;
        work(() -> { if (lock.proved.getAsBoolean()) deck.post(() -> { deck.show(0); if (deck.isOpen(0)) only(LOCKED); }); });
    }
    private void lock(long id, boolean on) {
        if (on && !lock.possible.getAsBoolean()) { toast(Deck.say("Set a PIN or fingerprint on your phone first", "اول روی گوشی رمز یا اثر انگشت بگذارید")); return; }
        chosen = -1;
        work(() -> { db.execSQL("UPDATE clips SET lock=?, off=0 WHERE _id=?", new Object[] { on ? 1 : 0, id }); refresh(); });
        if (on) toast(Deck.say("Only behind Locked now, with your fingerprint or PIN", "حالا فقط در «قفل‌شده» است، با اثر انگشت یا رمز گوشی"));
    }

    // ---- short words

    /** The clip that has this name, and what is seen of it. */
    static final class Named { final long id; final String head; Named(long id, String head) { this.id = id; this.head = head; } }
    /** [before]: the text left of the cursor. Its last word may be the name of a clip. Not on the main thread. */
    Named named(String word) {
        if (word.length() < 2 || word.length() > NAME) return null;
        try (Cursor c = db.rawQuery("SELECT _id, head FROM clips WHERE name=? AND lock=0", new String[] { name(word) })) { return c.moveToFirst() && !lock.closed.getAsBoolean() ? new Named(c.getLong(0), c.getString(1)) : null; }
        catch (Throwable e) { Log.e(Start.TAG, "named", e); return null; }
    }
    static final int NAME = 24;
    /** One word, small letters. */
    static String name(String s) { return s.trim().toLowerCase(java.util.Locale.ROOT); }
    /** In place of its name, which is [length] long. */
    void instead(InputConnection to, long id, int length) {
        work(() -> {
            String s = read(id);
            deck.post(() -> { if (to != deck.keys.app() || s.isEmpty()) return; to.beginBatchEdit(); to.finishComposingText(); to.deleteSurroundingText(length, 0); to.endBatchEdit(); });
            text(to, s);
        });
    }
    private Strip hint;
    View hint() { return hint = new Strip(deck); }
    /** While a name is typed: can it be this one? */
    void naming(long id, String typed) {
        String s = name(typed);
        Strip to = hint;
        work(() -> {
            Named other = s.length() < 2 ? null : named(s);
            String say = s.contains(" ") ? Deck.say("One word, without spaces", "یک کلمه، بدون فاصله")
                : s.length() == 1 ? Deck.say("One more letter", "یک حرف دیگر")
                : other != null && other.id != id ? Deck.say("Another clip has this word. It goes to this one", "کلیپ دیگری این کلمه را دارد. به این یکی می‌رسد")
                : s.isEmpty() ? Deck.say("Like addr. Type it anywhere and the clip is offered", "مثل addr. هر جا بنویسیدش، کلیپ پیشنهاد می‌شود")
                : Deck.say("Type it anywhere and the clip is offered above the letters", "هر جا بنویسیدش، کلیپ بالای حروف پیشنهاد می‌شود");
            deck.post(() -> { if (to == hint) to.show(0, null, say); });
        });
    }
    /** False: this is no name. Empty: it has none any more. */
    boolean rename(long id, String typed) {
        String s = name(typed);
        if (s.length() == 1 || s.length() > NAME || s.codePoints().anyMatch(Character::isWhitespace)) return false;
        work(() -> {
            try {
                if (!s.isEmpty()) db.execSQL("UPDATE clips SET name=NULL, off=0 WHERE name=?", new Object[] { s });
                db.execSQL("UPDATE clips SET name=?" + (s.isEmpty() ? ", off=0" : "") + " WHERE _id=?", new Object[] { s.isEmpty() ? null : s, id });
            } catch (Throwable e) { Log.e(Start.TAG, "rename", e); }
            refresh();
        });
        return true;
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

    /** Off the main thread, as long as this keyboard is the one of now: Android makes it anew at times, and the database is closed then. */
    private void work(Runnable go) {
        if (deck.work.isShutdown()) return;
        deck.work.execute(() -> { if (db.isOpen()) try { go.run(); } catch (RuntimeException e) { Log.e(Start.TAG, "clips", e); } });
    }
    /** Read off the main thread, shown on it. */
    private void refresh() {
        String q = wanted;
        boolean first = deck.isOpen(Deck.ALL);
        work(() -> {
            if (q != wanted) return; // more was typed
            boolean page = q.isEmpty() && !first;
            List<Integer> now = page ? kinds() : null;
            if (page && !now.contains(kind)) kind = EVERY; // the last one of them is gone
            int k = page ? kind : EVERY;
            // the same link in several clips is one, the newest
            Cursor c = part(k) ? db.rawQuery("SELECT p.clip AS _id, p.text, length(p.text), max(c.time), c.pin, NULL, min(p.rowid) FROM parts p JOIN clips c ON c._id=p.clip WHERE p.kind=" + k + " AND p.clip NOT IN (SELECT _id FROM clips WHERE lock=1 OR off=1) GROUP BY p.text ORDER BY 4 DESC, 7", null)
                : db.rawQuery("SELECT " + CARD + " FROM clips WHERE " + where(k) + (q.isEmpty() ? "" : " AND text LIKE ? ESCAPE '!'") + (first ? " ORDER BY time DESC LIMIT 12" : " ORDER BY pin DESC, time DESC"),
                q.isEmpty() ? null : new String[] { "%" + q.replaceAll("[!%_]", "!$0") + "%" });
            c.getCount();
            int at = -1;
            if (seek >= 0) while (c.moveToNext()) if (c.getLong(0) == seek) { at = c.getPosition(); break; }
            int to = at;
            deck.post(() -> {
                if (q == wanted && (first && deck.isOpen(Deck.ALL) || deck.editor.searches(0))) { hits(c); strip.show(c.getCount(), this::chip, first ? Deck.say("What you copy shows up here", "هر چه کپی کنید اینجا می‌آید") : Deck.say("Nothing found", "چیزی پیدا نشد")); }
                else if (list != null && q == wanted && deck.isOpen(0) && (now == null || k == kind)) {
                    if (now != null && !now.equals(kinds)) chips(now);
                    shown = k;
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
        deck.work.execute(() -> { try { old(); twins(null); } catch (Throwable e) { Log.e(Start.TAG, "old", e); } });
        look(); // Android tells of a new screenshot ten seconds late while no keyboard is open
        TextView look = deck.label(Deck.say("Search clips", "جستجوی کلیپ‌ها"), 14, deck.dim);
        look.setCompoundDrawablesRelativeWithIntrinsicBounds(Sign.before(deck, Sign.SEARCH, deck.dim, 18), null, null, null);
        look.setCompoundDrawablePadding(deck.dp(8));
        look.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        look.setPadding(deck.dp(14), 0, deck.dp(14), 0);
        look.setBackground(deck.face(deck.key, 18));
        look.setOnClickListener(v -> { Deck.tick(v); deck.show(-1); deck.editor.search(0, 0); });
        LinearLayout f = new LinearLayout(deck.getContext());
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(deck.dp(2), deck.dp(2), deck.dp(2), deck.dp(4));
        f.addView(look, new LinearLayout.LayoutParams(-1, deck.dp(36)));
        HorizontalScrollView h = new HorizontalScrollView(deck.getContext());
        h.setHorizontalScrollBarEnabled(false);
        h.setVisibility(View.GONE);
        h.addView(chips = new LinearLayout(deck.getContext()), new FrameLayout.LayoutParams(-2, -1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, deck.dp(30));
        p.setMargins(0, deck.dp(6), 0, deck.dp(2));
        f.addView(h, p);
        kind = shown = EVERY;
        kinds = List.of();
        return cards(f);
    }
    /** The kind the cards on the page are of. */
    private int shown;

    // ---- what was found, in the row above the keyboard

    private Strip strip;
    private Cursor hits;
    private void hits(Cursor c) { if (hits != null) hits.close(); hits = c; }
    View results() { wanted = ""; return strip = new Strip(deck); }
    private void toPage(long id) { deck.editor.found(); deck.show(0); chosen = seek = id; }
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
            List<String> bits = bits(hits);
            if (!bits.isEmpty()) {
                LinearLayout box = new LinearLayout(deck.getContext());
                box.setBackground(deck.face(deck.key, 10));
                t.setBackground(null);
                box.addView(t, new LinearLayout.LayoutParams(-2, -1));
                for (int kind = Parts.LINK; kind <= Parts.MAIL; kind++) {
                    String one = null; int n = 0;
                    for (String b : bits) if (b.charAt(0) - '0' == kind && n++ == 0) one = b.substring(1);
                    if (n == 0) continue;
                    String part = one; boolean open = n > 1; // which one, that is seen on the page
                    Sign g = new Sign(deck, SIGNS[kind], 14, deck.text, 0);
                    g.setContentDescription(Deck.say(KINDS[kind][0], KINDS[kind][1]));
                    g.setBackground(deck.face(deck.special, 8));
                    g.setOnClickListener(x -> { Deck.tick(x); if (open) toPage(id); else { deck.editor.found(); write(part); } });
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(deck.dp(38), -1);
                    p.setMargins(0, deck.dp(4), deck.dp(4), deck.dp(4));
                    box.addView(g, p);
                }
                v = box;
            }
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
        v.setOnLongClickListener(x -> { toPage(id); return true; });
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
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(-1, deck.dp(44), Gravity.BOTTOM);
        low.setMargins(deck.dp(4), 0, deck.dp(4), deck.dp(4));
        f.addView(undoBar(), low);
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
        private final LinearLayout buttons, more, card, bits;
        private final HorizontalScrollView bitsRow;
        /** A link or the like out of a clip, and not the clip. */
        private String part;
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
            more = new LinearLayout(getContext());
            more.setPadding(0, deck.dp(6), 0, 0);
            bits = new LinearLayout(getContext());
            bitsRow = new HorizontalScrollView(getContext()); // no wider than they are, beside them it is the card that is tapped
            bitsRow.setHorizontalScrollBarEnabled(false);
            bitsRow.addView(bits);
            card.addView(bitsRow, new LayoutParams(-2, -2));
            card.addView(head, new LayoutParams(-1, -2));
            card.addView(view, new LayoutParams(deck.dp(WIDE), deck.dp(HIGH)));
            card.addView(below, new LayoutParams(-1, -2));
            card.addView(buttons, new LayoutParams(-1, -2));
            card.addView(more, new LayoutParams(-1, -2));
            card.setOnClickListener(v -> { Deck.tick(v); if (part != null) write(part); else if (picked != null) pick(id); else paste(id, picture); });
            card.setOnLongClickListener(v -> {
                if (part != null) { long whole = id; only(EVERY); chosen = seek = whole; } // the clip it is from
                else if (picked != null) pick(id);
                else { chosen = chosen == id ? -1 : id; list.notifyDataSetChanged(); }
                return true;
            });
            addView(card, new LayoutParams(-1, -2));
        }
        void fill(Cursor q) {
            id = q.getLong(0);
            pinned = q.getInt(4) != 0;
            String s = q.getString(1), name = q.getString(5);
            part = part(shown) ? s : null;
            picture = picture(s);
            head.setTextDirection(part != null ? TEXT_DIRECTION_LTR : TEXT_DIRECTION_FIRST_STRONG);
            head.setVisibility(picture == null ? VISIBLE : GONE);
            view.setVisibility(picture == null ? GONE : VISIBLE);
            if (picture != null) small(view, picture);
            boolean on = picked != null && picked.contains(id);
            if (on != card.isSelected()) { card.setSelected(on); card.setBackground(deck.face(on ? deck.special : deck.key, 10)); }
            number.setText((on ? "✓  " : "") + String.format(java.util.Locale.getDefault(), "%d", q.getPosition() + 1));
            head.setText(s == null || s.isEmpty() ? hidden() : s);
            int size = q.getInt(2);
            info.setText((name == null ? "" : "\u2068" + name + "\u2069  ·  ") + (pinned && part == null ? Deck.say("Pinned", "سنجاق‌شده") + "  ·  " : "") + when(q.getLong(3))
                + (size > 160 ? "  ·  " + Deck.say("%s characters", "%s نویسه").replace("%s", String.format(java.util.Locale.getDefault(), "%,d", size)) : ""));
            bits.removeAllViews();
            if (part == null && picked == null) for (String b : bits(q)) bit(b.charAt(0) - '0', b.substring(1));
            bitsRow.setVisibility(bits.getChildCount() > 0 ? VISIBLE : GONE);
            bitsRow.scrollTo(0, 0);
            buttons.removeAllViews();
            more.removeAllViews();
            boolean open = id == chosen && part == null;
            buttons.setVisibility(open ? VISIBLE : GONE);
            more.setVisibility(open ? VISIBLE : GONE);
            if (!open) return;
            post(() -> { // the lowest card opens over the edge
                if (!(getParent() instanceof ListView)) return;
                ListView l = (ListView) getParent();
                int over = Math.min(getBottom() - l.getHeight(), getTop());
                if (over > 0) l.smoothScrollBy(over, 150);
            });
            boolean locked = shown == LOCKED;
            if (picture == null) button(buttons, Deck.say("Edit", "ویرایش"), () -> edit(id));
            button(buttons, pinned ? Deck.say("Unpin", "برداشتن سنجاق") : Deck.say("Pin", "سنجاق"), () -> { long one = id; chosen = -1; deck.work.execute(() -> { db.execSQL("UPDATE clips SET pin=1-pin, off=0 WHERE _id=" + one); refresh(); }); });
            button(buttons, Deck.say("Delete", "حذف"), () -> { chosen = -1; delete(List.of(id)); });
            button(buttons, Deck.say("Select", "انتخاب"), () -> { chosen = -1; picked = new LinkedHashSet<>(); pick(id); });
            // a locked one is not offered above the letters, so a word would do nothing
            if (picture == null && !locked) button(more, Deck.say("Short word", "کلمهٔ کوتاه"), () -> { long one = id; deck.show(-1); deck.editor.name(one, name == null ? "" : name); });
            if (picture == null && s != null && (s.length() > 60 || s.indexOf('\n') >= 0)) button(more, Deck.say("Paste tidy", "چسباندن مرتب"), () -> { long one = id; chosen = -1; list.notifyDataSetChanged(); deck.work.execute(() -> { String now = Tidy.of(read(one)); deck.post(() -> put(now)); }); });
            button(more, locked ? Deck.say("Unlock", "باز کردن قفل") : Deck.say("Lock", "قفل"), () -> lock(id, !locked));
        }
        /** A link or a number of this clip, a tap writes only that. */
        private void bit(int kind, String s) {
            TextView t = deck.label(kind == Parts.LINK ? s.replaceFirst("^(?i:https?://)?(?i:www\\.)?", "").replaceFirst("/$", "") : s, 13, deck.text);
            t.setContentDescription(Deck.say("Paste", "چسباندن") + " " + s);
            t.setTextDirection(TEXT_DIRECTION_LTR);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setMaxWidth(deck.dp(200));
            t.setPadding(deck.dp(9), 0, deck.dp(11), 0);
            t.setBackground(deck.face(deck.special, 10));
            t.setCompoundDrawablesRelativeWithIntrinsicBounds(Sign.before(deck, kind == Parts.NUMBER ? Sign.NUMBER : SIGNS[kind], deck.text, 15), null, null, null);
            t.setCompoundDrawablePadding(deck.dp(6));
            t.setOnClickListener(v -> { Deck.tick(v); write(s); });
            LayoutParams p = new LayoutParams(-2, deck.dp(32));
            p.setMargins(0, deck.dp(1), 0, deck.dp(7));
            p.setMarginEnd(deck.dp(6));
            bits.addView(t, p);
        }
        private CharSequence when(long t) {
            long now = System.currentTimeMillis();
            return now - t < 60_000 ? Deck.say("Just now", "همین حالا") : DateUtils.getRelativeTimeSpanString(t, now, 60_000);
        }
        private void button(LinearLayout to, String s, Runnable go) {
            TextView t = deck.label(s, 14, deck.text);
            t.setPadding(deck.dp(13), deck.dp(8), deck.dp(13), deck.dp(8));
            t.setBackground(deck.face(deck.special, 10));
            t.setOnClickListener(v -> { Deck.tick(v); go.run(); });
            LayoutParams p = new LayoutParams(-2, -2);
            p.setMarginEnd(deck.dp(6));
            // the words are longer in some languages
            t.measure(0, 0);
            int used = deck.dp(40) + t.getMeasuredWidth();
            for (int i = 0; i < to.getChildCount(); i++) used += to.getChildAt(i).getMeasuredWidth() + deck.dp(6);
            (used > deck.getWidth() ? more : to).addView(t, p);
        }
    }
}
