package dev.nextboard;

import android.util.Log;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** What a text was before each change, so that the way back asks nobody again and nothing is lost. Kept for a day in Gboard's own folder, in no backup. A text is known again by what it says: no app tells which of its fields it is. */
final class Versions {
    static final int FIRST = 0, YOURS = 1, TIDY = 2, FIX = 3, CLEANER = 4;
    static final class Version {
        final String text;
        final int how;
        /** As the app gave it back: some leave out or add an empty line. */
        String shown;
        Version(String t, int h) { text = shown = t; how = h; }
        boolean is(String s) { return text.equals(s) || shown.equals(s); }
    }
    static final class Text {
        final List<Version> all = new ArrayList<>();
        int at;
        long time = System.currentTimeMillis();
        /** False in private mode: then it is only in memory. */
        boolean keep = true;
        Version now() { return all.get(at); }
    }
    private static final int TEXTS = 20, EACH = 30, LETTERS = 1_000_000;
    private static final long DAY = 86_400_000;
    private final File file;
    private final List<Text> texts = new ArrayList<>(); // the newest first

    Versions(File f) {
        file = f;
        try {
            if (!f.exists()) return;
            JSONArray a = new JSONArray(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Text t = new Text();
                t.time = o.getLong("time");
                JSONArray v = o.getJSONArray("all");
                for (int n = 0; n < v.length(); n++) { JSONObject one = v.getJSONObject(n); Version x = new Version(one.getString("text"), one.getInt("how")); x.shown = one.optString("shown", x.text); t.all.add(x); }
                t.at = Math.max(0, Math.min(o.getInt("at"), t.all.size() - 1));
                if (!t.all.isEmpty()) texts.add(t);
            }
        } catch (Exception e) { Log.e(Start.TAG, "versions " + e.getClass().getSimpleName()); }
        old();
    }

    /** The one this is a version of, null when there is none. */
    synchronized Text find(String s) {
        old();
        for (Text t : texts) {
            if (t.now().is(s)) return t;
            for (int i = t.all.size() - 1; i >= 0; i--) if (t.all.get(i).is(s)) { t.at = i; return t; }
        }
        return null;
    }
    /** The same, but what the user changed becomes a version too, and an unknown text begins anew. */
    synchronized Text of(String s, boolean keep) {
        Text t = find(s);
        if (t != null) return t;
        for (Text x : texts) if (x.keep == keep && like(x.now().shown, s)) { add(x, s, YOURS); return x; }
        t = new Text();
        t.keep = keep;
        t.all.add(new Version(s, FIRST));
        texts.add(0, t);
        return t;
    }
    /** As the last one, whatever is seen now: nothing that is there goes. */
    synchronized Version add(Text t, String s, int how) {
        Version v = new Version(s, how);
        t.all.add(v);
        if (t.all.size() > EACH) t.all.remove(1); // never the original
        t.at = t.all.size() - 1;
        t.time = System.currentTimeMillis();
        texts.remove(t);
        texts.add(0, t);
        return v;
    }
    /** At least half of it is the same at the beginning and the end. */
    static boolean like(String a, String b) {
        int least = Math.min(a.length(), b.length()), from = 0, to = 0;
        while (from < least && a.charAt(from) == b.charAt(from)) from++;
        while (to < least - from && a.charAt(a.length() - 1 - to) == b.charAt(b.length() - 1 - to)) to++;
        return least > 0 && 2 * (from + to) >= Math.max(a.length(), b.length());
    }
    private void old() {
        long now = System.currentTimeMillis();
        texts.removeIf(t -> now - t.time > DAY);
        int letters = 0;
        for (int i = 0; i < texts.size(); i++) {
            for (Version v : texts.get(i).all) letters += v.text.length();
            if (i > 0 && (i >= TEXTS || letters > LETTERS)) { texts.subList(i, texts.size()).clear(); return; }
        }
    }
    synchronized void save() {
        try {
            old();
            JSONArray a = new JSONArray();
            for (Text t : texts) if (t.keep) {
                JSONArray all = new JSONArray();
                for (Version v : t.all) { JSONObject o = new JSONObject().put("text", v.text).put("how", v.how); if (!v.shown.equals(v.text)) o.put("shown", v.shown); all.put(o); }
                a.put(new JSONObject().put("time", t.time).put("at", t.at).put("all", all));
            }
            File to = new File(file.getPath() + ".new");
            Files.write(to.toPath(), a.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(to.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) { Log.e(Start.TAG, "versions " + e.getClass().getSimpleName()); }
    }
}
