package dev.nextboard;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

/** Endless relative cursor scrubbing on Gboard's spacebar.
 *  Moves strictly while the finger is moving (cursor velocity proportional to finger velocity,
 *  no hold-to-repeat and no non-linear acceleration). Stops immediately when the finger stops.
 *  Short taps and stationary long-presses pass through untouched to Gboard. */
final class SpaceCursor {
    private static final long HAPTIC_MIN_MS = 60;
    private static final int MAX_STEPS_PER_EVENT = 20;

    private final Deck deck;
    private boolean tracking, dragging;
    private int pointerId = -1;
    private float downX, downY, lastX, accum;
    private float scale = 1f;
    private InputConnection dragConn;
    private int dragMeta;
    private long lastHaptic;

    SpaceCursor(Deck d) { deck = d; }

    private boolean enabled() {
        String mode = Settings.read(deck.ime).getOrDefault("space_cursor", "1");
        if ("0".equals(mode)) return false;
        if ("2".equals(mode)) return true;
        EditorInfo info = deck.ime.getCurrentInputEditorInfo();
        return Terminal.isTerminalOrRemote(deck.ime, deck.ime.getCurrentInputConnection(), info);
    }

    /** Handle a window touch before Gboard receives it.
     *  Returns: original [e] to pass through, a synthetic ACTION_CANCEL to abort Gboard's space press, or null to consume. */
    MotionEvent onTouch(MotionEvent e, Gboard gboard, boolean allowStart) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_OUTSIDE:
                stop();
                return e;
            case MotionEvent.ACTION_DOWN:
                stop();
                if (!allowStart || gboard == null || e.getPointerCount() != 1) return e;
                View space = gboard.named("key_pos_space");
                if (space == null) return e;
                Rect box = Gboard.at(space);
                if (!box.contains((int) e.getX(), (int) e.getY()) || !enabled()) return e;
                tracking = true;
                pointerId = e.getPointerId(0);
                downX = lastX = e.getX();
                downY = e.getY();
                accum = 0f;
                scale = Gboard.scaleX(space);
                return e;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!dragging) tracking = false;
                return dragging ? null : e;
            case MotionEvent.ACTION_MOVE:
                if (!tracking && !dragging) return e;
                int idx = e.findPointerIndex(pointerId);
                if (idx < 0) { boolean was = dragging; stop(); return was ? null : e; }
                float x = e.getX(idx), y = e.getY(idx);
                if (!dragging) {
                    float dx = x - downX, dy = y - downY;
                    float absDx = Math.abs(dx), absDy = Math.abs(dy);
                    float vertSlop = Math.max(deck.dp(10), deck.dp(12) * scale);
                    if (absDy >= vertSlop && absDy >= absDx) {
                        tracking = false;
                        return e;
                    }
                    float horizSlop = Math.max(deck.dp(6), deck.dp(8) * scale);
                    if (absDx < horizSlop || absDx <= absDy * 1.4f) return e;
                    if (!beginDrag(x, dx < 0 ? -1 : 1)) {
                        tracking = false;
                        return e;
                    }
                    MotionEvent cancel = MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    return cancel;
                }
                scrub(x);
                return null;
            case MotionEvent.ACTION_POINTER_UP:
                if (!dragging) {
                    if (tracking && e.getPointerId(e.getActionIndex()) == pointerId) tracking = false;
                    return e;
                }
                if (e.getPointerId(e.getActionIndex()) == pointerId) stop();
                return null;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean wasDragging = dragging;
                stop();
                return wasDragging ? null : e;
        }
        return dragging ? null : e;
    }

    private boolean beginDrag(float x, int initialDir) {
        int[] metaOut = new int[1];
        InputConnection c = deck.keys.startCursorDrag(metaOut);
        if (c == null) return false;
        dragging = true;
        dragConn = c;
        dragMeta = metaOut[0];
        lastX = x;
        accum = 0f;
        emitStep(initialDir);
        return true;
    }

    private void scrub(float x) {
        float dx = x - lastX;
        lastX = x;
        if (dx == 0f) return;
        accum += dx;
        float stepPx = Math.max(deck.dp(7), deck.dp(10) * scale);
        int steps = 0;
        while (accum >= stepPx && steps < MAX_STEPS_PER_EVENT) {
            if (!emitStep(1)) { stop(); return; }
            accum -= stepPx;
            steps++;
        }
        while (accum <= -stepPx && steps < MAX_STEPS_PER_EVENT) {
            if (!emitStep(-1)) { stop(); return; }
            accum += stepPx;
            steps++;
        }
        if (steps >= MAX_STEPS_PER_EVENT) accum = 0f;
    }

    private boolean emitStep(int dir) {
        if (dragConn == null || dir == 0) return false;
        int code = dir < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        if (!deck.keys.stepCursorDrag(dragConn, code, dragMeta)) return false;
        long now = SystemClock.uptimeMillis();
        if (now - lastHaptic >= HAPTIC_MIN_MS) {
            lastHaptic = now;
            deck.performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE);
        }
        return true;
    }

    boolean dragging() { return dragging; }

    void stop() {
        tracking = false;
        pointerId = -1;
        accum = 0f;
        if (dragging) {
            dragging = false;
            InputConnection c = dragConn;
            int m = dragMeta;
            dragConn = null;
            dragMeta = 0;
            deck.keys.endCursorDrag(c, m);
        }
    }
}
