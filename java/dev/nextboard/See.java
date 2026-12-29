package dev.nextboard;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.ActivityManager;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.List;

/** Runs as root, like Backup, for one question of the page Scan (module/service.sh starts it): what is on the screen, or in the app before it.
 *  The answer goes into the pipe the keyboard reads (Root.java) and is stored nowhere. After the question's number: T a text with its place, P a picture, E the end. */
public final class See {
    private static final int MOST = 3000;

    public static void main(String[] a) {
        Looper.prepareMainLooper(); // Android's own classes ask for it
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(FileDescriptor.out), 1 << 16))) {
            out.writeBytes(a[0]);
            try { if (a[1].equals("before")) before(out); else screen(out, Integer.parseInt(a[2])); } catch (Throwable e) { android.util.Log.e(Start.TAG, "see", e); }
            out.writeByte('E');
        } catch (Throwable e) { android.util.Log.e(Start.TAG, "see", e); }
        System.exit(0);
    }

    // ---- the screen

    private static void screen(DataOutputStream out, int display) throws Exception {
        // the picture first: it is what the user saw when they tapped. Android's own tool has none of other displays
        if (display == 0) {
            DataInputStream in = new DataInputStream(new ProcessBuilder("screencap").start().getInputStream());
            int w = Integer.reverseBytes(in.readInt()), h = Integer.reverseBytes(in.readInt()), kind = Integer.reverseBytes(in.readInt());
            in.readInt();
            if (kind == 1 && w > 0 && h > 0 && (long) w * h < 1 << 25) {
                byte[] all = new byte[w * h * 4];
                in.readFully(all);
                picture(out, w, h, all);
            }
        }
        HandlerThread t = new HandlerThread("see");
        t.start();
        Class<?> way = Class.forName("android.app.IUiAutomationConnection");
        UiAutomation ui = UiAutomation.class.getConstructor(Looper.class, way).newInstance(t.getLooper(), Class.forName("android.app.UiAutomationConnection").getConstructor().newInstance());
        UiAutomation.class.getMethod("connect", int.class).invoke(ui, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        try {
            AccessibilityServiceInfo i = ui.getServiceInfo();
            i.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            ui.setServiceInfo(i);
            // some apps begin to name their texts only now that someone asks
            for (long end = SystemClock.uptimeMillis() + 1500; SystemClock.uptimeMillis() < end; SystemClock.sleep(150)) {
                List<AccessibilityWindowInfo> all = ui.getWindowsOnAllDisplays().get(display);
                boolean any = false;
                if (all != null) for (AccessibilityWindowInfo w : all) if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) any |= texts(out, w.getRoot());
                if (any) break;
            }
        } finally { UiAutomation.class.getMethod("disconnect").invoke(ui); }
    }
    private static int nodes;
    private static boolean texts(DataOutputStream out, AccessibilityNodeInfo n) throws Exception {
        if (n == null || ++nodes > MOST || !n.isVisibleToUser()) return false;
        boolean any = false;
        CharSequence s = n.getText(), d = n.getContentDescription();
        if (s == null || s.length() == 0) s = d != null && d.length() > 24 ? d : null; // the short ones are names of buttons
        // not what the user is typing right now, and no passwords
        if (s != null && !s.toString().trim().isEmpty() && !n.isPassword() && !n.isShowingHintText() && !(n.isEditable() && n.isFocused())) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            byte[] b = s.toString().trim().getBytes("UTF-8");
            out.writeByte('T');
            for (int v : new int[] { r.left, r.top, r.right, r.bottom, b.length }) out.writeInt(v);
            out.write(b);
            any = true;
        }
        for (int i = 0; i < n.getChildCount(); i++) any |= texts(out, n.getChild(i));
        return any;
    }

    // ---- the app before

    /** Android keeps a picture of each app one has left, for its list of recent apps. */
    private static void before(DataOutputStream out) throws Exception {
        Object tasks = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null), recent = null;
        Method one = null;
        Class<?> c = Class.forName("android.app.IActivityTaskManager");
        for (Method m : c.getMethods()) if (m.getName().equals("getTaskSnapshot")) one = m; else if (m.getName().equals("getRecentTasks")) recent = m.invoke(tasks, 6, ActivityManager.RECENT_IGNORE_UNAVAILABLE, 0);
        List<?> list = (List<?>) recent.getClass().getMethod("getList").invoke(recent);
        for (Object o : list) {
            // the one in front has none, or one from before
            if ((boolean) o.getClass().getField("isVisible").get(o) || (int) o.getClass().getMethod("getActivityType").invoke(o) != 1) continue;
            Object[] p = new Object[one.getParameterCount()];
            for (int i = 0; i < p.length; i++) p[i] = i == 0 ? o.getClass().getField("taskId").get(o) : one.getParameterTypes()[i] == boolean.class ? (Object) false : (Object) 0;
            Object shot = one.invoke(tasks, p);
            if (shot == null) continue; // closed by the user, or from before the phone's start
            if (!(boolean) shot.getClass().getMethod("isRealSnapshot").invoke(shot)) return; // that app wants no pictures
            HardwareBuffer h = (HardwareBuffer) shot.getClass().getMethod("getHardwareBuffer").invoke(shot);
            Bitmap b = Bitmap.wrapHardwareBuffer(h, (ColorSpace) shot.getClass().getMethod("getColorSpace").invoke(shot)).copy(Bitmap.Config.ARGB_8888, false);
            ByteBuffer all = ByteBuffer.allocate(b.getByteCount());
            b.copyPixelsToBuffer(all);
            picture(out, b.getWidth(), b.getHeight(), all.array());
            return;
        }
    }
    private static void picture(DataOutputStream out, int w, int h, byte[] all) throws Exception {
        out.writeByte('P');
        out.writeInt(w);
        out.writeInt(h);
        out.write(all);
    }
}
