package dev.nextboard;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** What the user chose on the module's page (module/webroot, written by module/settings.sh): "greek=0" or "clips=100", a line each. What is not named is as we made it. */
final class Settings {
    private static final Object LOCK = new Object();
    private static String cachedPath;
    private static boolean cachedExists;
    private static long cachedModified = Long.MIN_VALUE;
    private static long cachedLength = -1L;
    private static Map<String, String> cached = Collections.emptyMap();

    static File file(Context c) { return new File(c.getFilesDir(), "nextboard.conf"); }
    static Map<String, String> read(Context c) {
        try {
            File f = file(c);
            String path = f.getPath();
            boolean exists = f.exists();
            long modified = exists ? f.lastModified() : -1L;
            long length = exists ? f.length() : -1L;
            synchronized (LOCK) {
                if (path.equals(cachedPath) && exists == cachedExists && modified == cachedModified && length == cachedLength) {
                    return cached;
                }
            }
            Map<String, String> all = new HashMap<>();
            if (exists) {
                for (String l : Files.readAllLines(f.toPath())) {
                    int i = l.indexOf('=');
                    if (i > 0) all.put(l.substring(0, i), l.substring(i + 1).trim());
                }
            }
            Map<String, String> snapshot = Collections.unmodifiableMap(all);
            synchronized (LOCK) {
                cachedPath = path;
                cachedExists = exists;
                cachedModified = modified;
                cachedLength = length;
                cached = snapshot;
            }
            return snapshot;
        } catch (Exception e) {
            Log.e(Start.TAG, "settings", e);
            return Collections.emptyMap();
        }
    }
}
