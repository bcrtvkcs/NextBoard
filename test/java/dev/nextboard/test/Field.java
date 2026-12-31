package dev.nextboard.test;
import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.view.*;
import android.widget.*;
/** A text field that writes down what comes in. */
public class Field extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        EditText t = new EditText(this) {
            @Override protected void onSelectionChanged(int a, int z) { super.onSelectionChanged(a, z); String s = getText().toString();
                Log.i("nbfield", s.length() > 200 ? "long " + s.length() + " emoji " + (s.codePoints().filter(c -> c == 0x1F600).count()) : "text [" + s.replace('\n', '/') + "] " + a + "-" + z); }
            @Override public boolean dispatchKeyEvent(KeyEvent e) { return note(e) | super.dispatchKeyEvent(e); }
            @Override public boolean dispatchKeyShortcutEvent(KeyEvent e) { note(e); return super.dispatchKeyShortcutEvent(e); }
            private boolean note(KeyEvent e) { if (e.getAction() == 0) Log.i("nbfield", "key " + KeyEvent.keyCodeToString(e.getKeyCode()) + " ctrl=" + e.isCtrlPressed() + " alt=" + e.isAltPressed() + " shift=" + e.isShiftPressed()); return false; }
        };
        t.setGravity(Gravity.TOP);
        if (getIntent().hasExtra("type")) t.setRawInputType(getIntent().getIntExtra("type", 1));
        if (getIntent().hasExtra("options")) t.setImeOptions(getIntent().getIntExtra("options", 0));
        t.setText(getIntent().hasExtra("text") ? getIntent().getStringExtra("text") : "one two\nthree four");
        t.setSelection(0);
        FrameLayout f = new FrameLayout(this);
        f.setFitsSystemWindows(true);
        // a file's text into Android's clipboard: what a test that broke off left there goes away with it
        if (getIntent().hasExtra("put")) t.postDelayed(() -> {
            java.io.File p = new java.io.File(getFilesDir(), "put");
            if (before == null) before = getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
            try { getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("", new String(java.nio.file.Files.readAllBytes(p.toPath())))); Log.i("nbfield", "put"); } catch (Exception e) { Log.i("nbfield", "" + e); }
            p.delete();
        }, 900);
        if (getIntent().hasExtra("pictures") || getIntent().hasExtra("takes")) {
            t.setOnReceiveContentListener(new String[] { "image/*" }, (v, i) -> {
                android.net.Uri u = i.getClip().getItemAt(0).getUri();
                if (u == null) return i;
                int n = -1;
                try (java.io.InputStream in = getContentResolver().openInputStream(u)) { n = in.readAllBytes().length; } catch (Exception e) { Log.i("nbfield", "" + e); }
                Log.i("nbfield", "picture by " + (i.getSource() == ContentInfo.SOURCE_CLIPBOARD ? "paste" : "keyboard") + ", " + n + " bytes of " + picture().length() + ", " + u.getLastPathSegment());
                return null;
            });
            if (getIntent().hasExtra("pictures")) t.postDelayed(this::copy, 900);
        }
        // like a chat: a touch in the app takes the keyboard away, the next one brings it back
        if (getIntent().hasExtra("hides")) t.setOnTouchListener((v, e) -> {
            if (!v.getRootWindowInsets().isVisible(WindowInsets.Type.ime())) return false;
            if (e.getAction() == MotionEvent.ACTION_UP) v.getWindowInsetsController().hide(WindowInsets.Type.ime());
            return true;
        });
        if (getIntent().hasExtra("heights")) heights(f, t);
        f.addView(t, new FrameLayout.LayoutParams(-1, -1));
        setContentView(f);
        t.requestFocus();
    }
    /** Every height the keyboard gives while it opens, and the room that is left for the text. */
    private void heights(View f, View t) {
        long zero = android.os.SystemClock.uptimeMillis();
        java.util.function.Consumer<String> say = x -> Log.i("nbfield", "height " + (android.os.SystemClock.uptimeMillis() - zero) + " ms " + x);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        int ime = WindowInsets.Type.ime();
        f.setOnApplyWindowInsetsListener((v, i) -> { say.accept("keyboard " + i.getInsets(ime).bottom + " shown " + i.isVisible(ime) + " bar " + i.getInsets(WindowInsets.Type.navigationBars()).bottom); return v.onApplyWindowInsets(i); });
        t.addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> { if (b - top != ob - ot) say.accept("room " + (b - top)); });
        f.setWindowInsetsAnimationCallback(new WindowInsetsAnimation.Callback(WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            @Override public WindowInsetsAnimation.Bounds onStart(WindowInsetsAnimation a, WindowInsetsAnimation.Bounds b) { say.accept("slides to " + b.getUpperBound().bottom); return b; }
            @Override public WindowInsets onProgress(WindowInsets i, java.util.List<WindowInsetsAnimation> all) { return i; }
            @Override public void onEnd(WindowInsetsAnimation a) { say.accept("slide ends"); }
        });
    }
    private java.io.File picture() { return new java.io.File(getFilesDir(), "share_content/nbtest.png"); }
    private static android.content.ClipData before;
    private void copy() {
        android.content.ClipboardManager board = getSystemService(android.content.ClipboardManager.class);
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(900, 600, android.graphics.Bitmap.Config.ARGB_8888);
        b.eraseColor(0xff3b4a7a);
        new android.graphics.Canvas(b).drawCircle(450, 300, 200, new android.graphics.Paint(1) {{ setColor(0xfff0a868); }});
        picture().getParentFile().mkdirs();
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(picture())) { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, o); } catch (Exception e) { Log.i("nbfield", "" + e); }
        before = board.getPrimaryClip();
        board.setPrimaryClip(android.content.ClipData.newUri(getContentResolver(), "x", android.net.Uri.parse("content://dev.nextboard.test.fileprovider/content/nbtest.png")));
    }
    /** What was in Android's clipboard before is there again. */
    @Override protected void onNewIntent(android.content.Intent i) {
        super.onNewIntent(i);
        if (before != null) getSystemService(android.content.ClipboardManager.class).setPrimaryClip(before);
        Log.i("nbfield", "clipboard is back");
    }
}
