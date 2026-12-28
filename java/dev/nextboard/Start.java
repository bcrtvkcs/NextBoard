package dev.nextboard;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.inputmethodservice.AbstractInputMethodService;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.util.Log;
import android.view.inputmethod.InputMethod;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The way from "Gboard's process starts" to "our panel sits on Gboard's window". */
public final class Start {
    static final String TAG = "nextboard";
    /** Starts in a row that did not live for ten seconds: then Gboard runs without us, the user must never lose the keyboard. */
    private static final int TRIES = 3;

    /** Called by the native part (zygisk/src/lib.rs) before any of Gboard's code. */
    public static void begin() {
        Thread t = new Thread(() -> { try { waitForApp(); } catch (Throwable e) { Log.e(TAG, "start", e); } }, TAG);
        t.setDaemon(true);
        t.start();
    }

    /** Wait until credential-encrypted storage is unlocked (Gboard starts in Direct Boot before first unlock). */
    private static void waitForUnlock(Application app) throws InterruptedException {
        UserManager um = app.getSystemService(UserManager.class);
        if (um == null || um.isUserUnlocked()) return;
        CountDownLatch unlocked = new CountDownLatch(1);
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { unlocked.countDown(); }
        };
        boolean registered = false;
        try {
            IntentFilter f = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
            if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
            else app.registerReceiver(r, f);
            registered = true;
        } catch (Throwable e) { Log.w(TAG, "unlock receiver", e); }
        try {
            while (!um.isUserUnlocked()) unlocked.await(500, TimeUnit.MILLISECONDS);
        } finally {
            if (registered) try { app.unregisterReceiver(r); } catch (Throwable ignored) { }
        }
    }

    /** Wait until the main thread finishes handleBindApplication / Application.onCreate and any synchronous hooks there. */
    private static void waitForMainIdle(Handler main) throws InterruptedException {
        CountDownLatch idle = new CountDownLatch(1);
        main.post(idle::countDown);
        idle.await(5, TimeUnit.SECONDS);
    }

    private static void waitForApp() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Application app = null;
        for (int i = 0; app == null; i++) {
            if (i > 12000) return;
            Thread.sleep(5);
            app = (Application) at.getDeclaredMethod("currentApplication").invoke(null);
        }
        waitForUnlock(app);
        Handler main = new Handler(Looper.getMainLooper());
        waitForMainIdle(main);
        // Let other Zygisk/Xposed hooks initialize first so NextBoard chains cleanly after them instead of racing at boot.
        Thread.sleep(1500);

        File tries = null;
        int n = 0;
        try {
            File dir = app.getFilesDir();
            dir.mkdirs();
            tries = new File(dir, "nextboard.tries");
            String[] was = tries.exists() ? new String(Files.readAllBytes(tries.toPath())).split(" ") : new String[0];
            n = was.length == 2 && was[0].equals(Build.ID) ? Integer.parseInt(was[1]) : 0;
            if (n >= TRIES) { Log.e(TAG, "stays off, the keyboard ended " + n + " times right after its start"); return; }
            Files.write(tries.toPath(), (Build.ID + " " + (n + 1)).getBytes());
        } catch (Throwable e) { Log.w(TAG, "tries", e); tries = null; }
        if (n == 0) Fonts.use(app); // a font that ends the keyboard is not tried again right away
        if (tries != null) {
            File clean = tries;
            main.postDelayed(clean::delete, 10_000);
        }

        // Every service of this process begins as a message to Android's own handler, so we get the keyboard itself, also when it is made again: after another keyboard was on, or when it moves to another screen.
        // The object that makes them (AppComponentFactory) is no place for us, Android puts a new one there when the look of the phone changes.
        Object thread = at.getDeclaredMethod("currentActivityThread").invoke(null);
        Field method = null;
        try { method = Reflect.field(AbstractInputMethodService.class, "mInputMethod"); } catch (Throwable e) { Log.w(TAG, "method", e); }
        Field imField = method;
        Runnable look = () -> {
            try {
                for (Object s : new ArrayList<>(((Map<?, ?>) Reflect.get(at, "mServices", thread)).values())) {
                    if (!(s instanceof InputMethodService)) continue;
                    InputMethodService ime = (InputMethodService) s;
                    if (imField != null && WRAPPED.add(ime)) try {
                        Object cur = imField.get(ime);
                        if (cur == null) imField.set(ime, Terminal.between(ime, ime.onCreateInputMethodInterface()));
                        else if (cur instanceof InputMethod && !Proxy.isProxyClass(cur.getClass())) imField.set(ime, Terminal.between(ime, (InputMethod) cur));
                    } catch (Throwable e) { Log.w(TAG, "wrap", e); }
                    if (!SEEN.contains(ime) && Deck.attach(ime)) SEEN.add(ime);
                }
            } catch (Throwable e) { Log.e(TAG, "services", e); }
        };
        Object android = Reflect.get(at, "mH", thread);
        int create = Reflect.field(android.getClass(), "CREATE_SERVICE").getInt(null);
        Handler.Callback between = between(at, thread, android);
        Field listener = Reflect.field(Handler.class, "mCallback");
        Handler.Callback[] ours = new Handler.Callback[1];
        Runnable hookHandler = () -> {
            try {
                Handler.Callback cur = (Handler.Callback) listener.get(android);
                if (cur == ours[0] && ours[0] != null) return;
                Handler.Callback before = cur;
                ours[0] = m -> {
                    if (m.what == create) { // after its onCreate, with retries if window or another hook finishes later
                        main.post(look);
                        main.postDelayed(look, 500);
                        main.postDelayed(look, 2000);
                    }
                    between.handleMessage(m);
                    return before != null && before.handleMessage(m);
                };
                listener.set(android, ours[0]);
            } catch (Throwable e) { Log.e(TAG, "handler", e); }
        };
        Runnable ensure = () -> { hookHandler.run(); look.run(); };
        for (long delay : new long[] { 0, 1500, 4000, 10_000, 20_000 }) main.postDelayed(ensure, delay);
    }

    /** Android asks the service once, when it binds it, for whom to talk to. If we are too late for that, or the phone does not let us, Terminal.look does it:
     *  then Termux jumps when the keyboard opens, and that must never cost the user all the rest. */
    static Handler.Callback between(Class<?> at, Object thread, Object android) {
        try {
            int bind = Reflect.field(android.getClass(), "BIND_SERVICE").getInt(null);
            Field method = Reflect.field(AbstractInputMethodService.class, "mInputMethod");
            return m -> {
                if (m.what == bind) try {
                    for (Object s : ((Map<?, ?>) Reflect.get(at, "mServices", thread)).values()) if (s instanceof InputMethodService && method.get(s) == null) {
                        InputMethodService ime = (InputMethodService) s;
                        method.set(ime, Terminal.between(ime, ime.onCreateInputMethodInterface()));
                        WRAPPED.add(ime);
                    }
                } catch (Throwable e) { Log.e(TAG, "between", e); }
                return false;
            };
        } catch (Throwable e) { Log.w(TAG, "between", e); return m -> false; }
    }

    /** The keyboards that have our panel. Only on the main thread. */
    private static final Set<Object> SEEN = Collections.newSetFromMap(new WeakHashMap<>());
    /** Services whose mInputMethod we have already checked/wrapped. Only on the main thread. */
    private static final Set<Object> WRAPPED = Collections.newSetFromMap(new WeakHashMap<>());
}
