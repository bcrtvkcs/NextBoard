package dev.nextboard;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Clips, their pictures and what the user set, in one file, and back. module/settings.sh runs it as root: save | load <Gboard's folder> <file> <folder for the work> <1: settings too>, the password in NEXTBOARD_WORD.
 *  The file is a zip. With a password it is "NBLOCK1\n", 16 bytes salt, the zip in AES-256-CTR and an HMAC-SHA256 over all before it; both keys come from the password by PBKDF2. */
public final class Backup {
    private static final byte[] LOCK = "NBLOCK1\n".getBytes(StandardCharsets.US_ASCII);
    private static final int SALT = 16, SUM = 32, ROUNDS = 210_000;
    /** The user's choices, besides the clips. Each is a file in Gboard's folder. */
    private static final String[] CHOICES = { "nextboard.conf", "nextboard.recent", "nextboard.style", "nextboard.bar", "nextboard.font", "nextboard.font.name", "nextboard.emoji", "nextboard.emoji.name" };
    private static final Pattern PICTURE = Pattern.compile("[0-9a-f]{32}\\.[a-z0-9]{1,5}"), LINE = Pattern.compile("[a-z_]{1,20}=-?[0-9]{1,9}|(?:term|remote|keys)_apps=[A-Za-z0-9._,*]{0,2048}");
    private static final long LARGEST = 64L << 20;
    private static final String TABLE = "(_id INTEGER PRIMARY KEY, hash INTEGER NOT NULL, size INTEGER NOT NULL, time INTEGER NOT NULL, pin INTEGER NOT NULL DEFAULT 0, text TEXT NOT NULL, head TEXT, name TEXT, lock INTEGER NOT NULL DEFAULT 0, off INTEGER NOT NULL DEFAULT 0)", ALL = "hash, size, time, pin, text, head";

    /** Ends with 2: no backup of ours, or damaged, 3: the password is wrong or missing, 4: Gboard has no clips of ours yet. */
    static final class Refused extends IOException { final int code; Refused(int code, String s) { super(s); this.code = code; } }

    public static void main(String[] a) {
        int code = 1;
        try {
            String word = System.getenv("NEXTBOARD_WORD");
            char[] w = word == null || word.isEmpty() ? null : word.toCharArray();
            System.out.println(a[0].equals("save") ? save(new File(a[1]), new File(a[2]), new File(a[3]), w) : load(new File(a[1]), new File(a[2]), new File(a[3]), a[4].equals("1"), w));
            code = 0;
        } catch (Refused e) { System.err.println(e.getMessage()); code = e.code; }
        catch (Throwable e) { e.printStackTrace(); }
        System.exit(code);
    }

    /** Says how many clips and pictures went into it. */
    static String save(File app, File to, File work, char[] word) throws Exception {
        File live = new File(app, "databases/nextboard.db"), pictures = new File(app, "files/nextboard.pictures"), copy = new File(work, "clips.db"), zip = new File(work, "all.zip");
        if (!live.exists()) throw new Refused(4, "no clips yet");
        long clips;
        List<String> names = new ArrayList<>();
        // a database of its own, so that nothing is changed in the one the keyboard has open
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(copy, null)) {
            attach(db, live);
            db.execSQL("CREATE TABLE clips" + TABLE);
            String all = ALL + newer(db, "other");
            db.execSQL("INSERT INTO clips(" + all + ") SELECT " + all + " FROM other.clips ORDER BY time");
            clips = one(db, "SELECT count(*) FROM clips");
            try (Cursor c = db.rawQuery("SELECT substr(head, 2) FROM clips WHERE head >= char(1) AND head < char(2)", null)) { while (c.moveToNext()) names.add(c.getString(0)); }
        }
        int n = 0;
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(zip))) {
            put(z, "clips.db", copy);
            for (String s : names) if (PICTURE.matcher(s).matches() && new File(pictures, s).isFile()) { put(z, "pictures/" + s, new File(pictures, s)); n++; }
            for (String s : CHOICES) { File f = new File(app, "files/" + s); if (f.isFile()) put(z, s, f); }
        }
        File done = new File(to.getPath() + ".part");
        try { if (word == null) Files.copy(zip.toPath(), done.toPath(), StandardCopyOption.REPLACE_EXISTING); else lock(zip, done, word); }
        catch (Exception e) { done.delete(); throw e; } // storage full: no half file that looks like a backup
        if (!done.renameTo(to)) { done.delete(); throw new IOException("not saved"); }
        return clips - names.size() + " " + n;
    }

    /** What is not there yet is added, nothing is taken away. A clip that is there stays where it is, and is pinned if it was in the backup. */
    static String load(File app, File from, File work, boolean choices, char[] word) throws Exception {
        File live = new File(app, "databases/nextboard.db"), pictures = new File(app, "files/nextboard.pictures"), copy = new File(work, "clips.db"), zip = from;
        if (!live.exists()) throw new Refused(4, "no clips yet");
        if (locked(from)) unlock(from, zip = new File(work, "all.zip"), word);
        long before, after;
        int n = 0;
        try (ZipFile z = new ZipFile(zip)) {
            ZipEntry db0 = z.getEntry("clips.db");
            if (db0 == null) throw new Refused(2, "no backup");
            try (InputStream in = z.getInputStream(db0)) { Files.copy(in, copy.toPath(), StandardCopyOption.REPLACE_EXISTING); }
            // pictures first: a clip without its file would be an empty card
            pictures.mkdirs();
            for (Enumeration<? extends ZipEntry> all = z.entries(); all.hasMoreElements(); ) {
                ZipEntry e = all.nextElement();
                String s = e.getName().startsWith("pictures/") ? e.getName().substring(9) : "";
                if (PICTURE.matcher(s).matches() && !new File(pictures, s).exists()) { take(z, e, new File(pictures, s)); n++; }
            }
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(copy.getPath(), null, SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS)) {
                attach(db, live);
                db.beginTransaction();
                try {
                    // what is locked stays locked, whatever version is here. A word somebody else has here is not taken away
                    String more = newer(db, "main"), here = newer(db, "other"), free = "name IS NOT NULL AND name NOT IN (SELECT name FROM other.clips WHERE name IS NOT NULL)";
                    for (String c : NEWER) if (more.contains(name(c)) && !here.contains(name(c))) db.execSQL("ALTER TABLE other.clips ADD COLUMN " + c);
                    // the same clip: the same text, or the same picture
                    String same = "o.hash = b.hash AND o.text = b.text AND (b.size > 0 OR o.head = b.head)";
                    before = one(db, "SELECT count(*) FROM other.clips");
                    db.execSQL("UPDATE other.clips AS o SET pin = 1 WHERE pin = 0 AND EXISTS (SELECT 1 FROM main.clips b WHERE b.pin > 0 AND " + same + ")");
                    db.execSQL("INSERT INTO other.clips(" + ALL + more + ") SELECT hash, size, min(time, " + System.currentTimeMillis() + "), pin > 0, text, head" + (more.contains("name") ? ", CASE WHEN " + free + " THEN name END" : "") + (more.contains("lock") ? ", lock <> 0" : "")
                        // without its word it has to be in the list, else it would be nowhere
                        + (more.contains("off") ? ", off <> 0 AND pin = 0 AND lock = 0 AND " + free : "") + " FROM main.clips b WHERE typeof(text) = 'text' AND NOT EXISTS (SELECT 1 FROM other.clips o WHERE " + same + ")");
                    after = one(db, "SELECT count(*) FROM other.clips");
                    db.setTransactionSuccessful();
                } finally { db.endTransaction(); }
            } catch (android.database.sqlite.SQLiteDatabaseCorruptException e) { throw new Refused(2, "damaged"); }
            if (choices) for (String s : CHOICES) choice(z, s, new File(app, "files/" + s));
        } catch (java.util.zip.ZipException e) { throw new Refused(2, "no backup"); }
        return after - before + " " + n;
    }
    /** Settings and fonts of the backup in place of what is there, the settings only when they are what we write ourselves. */
    private static void choice(ZipFile z, String name, File to) throws IOException {
        ZipEntry e = z.getEntry(name);
        if (e == null) return;
        if (name.equals("nextboard.conf")) {
            StringBuilder b = new StringBuilder();
            try (InputStream in = z.getInputStream(e)) { for (String l : new String(in.readNBytes(1 << 16), StandardCharsets.UTF_8).split("\n")) if (LINE.matcher(l).matches()) b.append(l).append('\n'); }
            Files.write(to.toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
        } else {
            if (name.equals("nextboard.font") || name.equals("nextboard.emoji")) {
                byte[] b = new byte[4];
                try (InputStream in = z.getInputStream(e)) { if (in.readNBytes(b, 0, 4) < 4) return; }
                int kind = java.nio.ByteBuffer.wrap(b).getInt();
                if (kind != 0x00010000 && kind != 0x4f54544f && kind != 0x74727565) return;
            }
            take(z, e, to);
        }
    }

    // ---- parts

    private static void attach(SQLiteDatabase db, File other) { db.execSQL("ATTACH DATABASE '" + other.getPath().replace("'", "''") + "' AS other"); }
    /** What clips have since 1.0.7 and 1.0.8. */
    private static final String[] NEWER = { "name TEXT", "lock INTEGER NOT NULL DEFAULT 0", "off INTEGER NOT NULL DEFAULT 0" };
    private static String name(String column) { return ", " + column.split(" ")[0]; }
    /** As much of it as this database has. */
    private static String newer(SQLiteDatabase db, String where) {
        StringBuilder b = new StringBuilder();
        for (String c : NEWER) if (one(db, "SELECT count(*) FROM pragma_table_info('clips', '" + where + "') WHERE name='" + name(c).substring(2) + "'") == 1) b.append(name(c));
        return b.toString();
    }
    private static long one(SQLiteDatabase db, String q) { try (Cursor c = db.rawQuery(q, null)) { c.moveToFirst(); return c.getLong(0); } }
    private static void put(ZipOutputStream z, String name, File f) throws IOException { z.putNextEntry(new ZipEntry(name)); Files.copy(f.toPath(), z); z.closeEntry(); }
    private static void take(ZipFile z, ZipEntry e, File to) throws IOException {
        File part = new File(to.getPath() + ".part");
        try (InputStream in = z.getInputStream(e); OutputStream out = new FileOutputStream(part)) { move(in, out, LARGEST); } catch (IOException x) { part.delete(); throw x; }
        if (!part.renameTo(to)) { part.delete(); throw new IOException("not written"); }
    }
    /** [most]: more than that is no picture or font of ours. */
    private static void move(InputStream in, OutputStream out, long most) throws IOException {
        byte[] b = new byte[1 << 16];
        for (int n; (n = in.read(b)) >= 0; ) { if ((most -= n) < 0) throw new Refused(2, "too large"); out.write(b, 0, n); }
    }

    // ---- with a password

    private static boolean locked(File f) throws IOException {
        byte[] b = new byte[LOCK.length];
        try (InputStream in = new FileInputStream(f)) { return in.readNBytes(b, 0, b.length) == b.length && Arrays.equals(b, LOCK); }
    }
    /** The first half hides, the second one proves. */
    private static byte[] keys(char[] word, byte[] salt) throws Exception { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(word, salt, ROUNDS, 512)).getEncoded(); }
    // a counter from zero: each file has a salt of its own, and so keys of its own
    private static Cipher cipher(int mode, byte[] keys) throws Exception { Cipher c = Cipher.getInstance("AES/CTR/NoPadding"); c.init(mode, new SecretKeySpec(keys, 0, 32, "AES"), new IvParameterSpec(new byte[16])); return c; }
    private static Mac mac(byte[] keys) throws Exception { Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(keys, 32, 32, "HmacSHA256")); return m; }

    static void lock(File from, File to, char[] word) throws Exception {
        byte[] salt = new byte[SALT];
        new SecureRandom().nextBytes(salt);
        byte[] keys = keys(word, salt);
        Mac m = mac(keys);
        try (OutputStream file = new FileOutputStream(to)) {
            OutputStream out = new OutputStream() {
                @Override public void write(int b) throws IOException { write(new byte[] { (byte) b }, 0, 1); }
                @Override public void write(byte[] b, int at, int n) throws IOException { m.update(b, at, n); file.write(b, at, n); }
            };
            out.write(LOCK);
            out.write(salt);
            try (InputStream in = new FileInputStream(from); CipherOutputStream c = new CipherOutputStream(out, cipher(Cipher.ENCRYPT_MODE, keys))) { move(in, c, Long.MAX_VALUE); }
            file.write(m.doFinal());
        }
    }
    /** Nothing of it is read before it is proved to be ours and whole. */
    static void unlock(File from, File to, char[] word) throws Exception {
        long end = from.length() - SUM;
        if (end < LOCK.length + SALT) throw new Refused(2, "damaged");
        if (word == null) throw new Refused(3, "it has a password");
        byte[] salt = new byte[SALT], sum = new byte[SUM];
        try (RandomAccessFile f = new RandomAccessFile(from, "r")) { f.seek(LOCK.length); f.readFully(salt); f.seek(end); f.readFully(sum); }
        byte[] keys = keys(word, salt);
        Mac m = mac(keys);
        try (InputStream in = new FileInputStream(from)) {
            byte[] b = new byte[1 << 16];
            for (long left = end; left > 0; ) { int n = in.read(b, 0, (int) Math.min(b.length, left)); if (n < 0) throw new Refused(2, "damaged"); m.update(b, 0, n); left -= n; }
        }
        if (!MessageDigest.isEqual(sum, m.doFinal())) throw new Refused(3, "wrong password, or damaged");
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            in.skipNBytes(LOCK.length + SALT);
            Cipher c = cipher(Cipher.DECRYPT_MODE, keys);
            byte[] b = new byte[1 << 16];
            for (long left = end - LOCK.length - SALT; left > 0; ) { int n = in.read(b, 0, (int) Math.min(b.length, left)); if (n < 0) throw new Refused(2, "damaged"); out.write(c.update(b, 0, n)); left -= n; }
            out.write(c.doFinal());
        }
    }
}
