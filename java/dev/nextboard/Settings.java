package dev.nextboard;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** What the user chose on the module's page (module/webroot, written by module/settings.sh): "greek=0" or "clips=100", a line each. What is not named is as we made it. */
final class Settings {
    private static final Object LOCK = new Object();
    private static String cachedPath;
    private static boolean cachedExists;
    private static Object cachedKey;
    private static Instant cachedModified;
    private static long cachedLength = -1L;
    private static Map<String, String> cached = Collections.emptyMap();

    static File file(Context c) { return new File(c.getFilesDir(), "nextboard.conf"); }
    static Map<String, String> read(Context c) {
        try {
            File f = file(c);
            Path p = f.toPath();
            String path = f.getPath();
            boolean exists = Files.exists(p);
            Object key = null;
            Instant modified = null;
            long length = -1L;
            if (exists) {
                BasicFileAttributes attrs = Files.readAttributes(p, BasicFileAttributes.class);
                key = attrs.fileKey();
                modified = attrs.lastModifiedTime().toInstant();
                length = attrs.size();
            }
            synchronized (LOCK) {
                if (path.equals(cachedPath) && exists == cachedExists
                        && Objects.equals(key, cachedKey)
                        && Objects.equals(modified, cachedModified)
                        && length == cachedLength) {
                    return cached;
                }
            }
            Map<String, String> all = new HashMap<>();
            if (exists) {
                for (String l : Files.readAllLines(p)) {
                    int i = l.indexOf('=');
                    if (i > 0) all.put(l.substring(0, i), l.substring(i + 1).trim());
                }
            }
            Map<String, String> snapshot = Collections.unmodifiableMap(all);
            synchronized (LOCK) {
                cachedPath = path;
                cachedExists = exists;
                cachedKey = key;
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
