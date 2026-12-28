package dev.nextboard;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

/** Continuous hold-to-stream cursor control on Gboard's spacebar.
 *  Short taps and stationary long-presses pass through untouched to Gboard.
 *  Dragging horizontally cancels Gboard's space touch and streams real DPAD_LEFT/RIGHT keys
 *  past shadow buffer boundaries, honoring active NextBoard modifiers (Ctrl, Shift, Alt, Win). */
final class SpaceCursor {
    private static final long INITIAL_HOLD_MS = 220;
    private static final long SLOW_MS = 135;
    private static final long FAST_MS = 22;
    private static final long HAPTIC_MIN_MS = 90;

    private final Deck deck;
    private boolean tracking, dragging, streaming;
    private int pointerId = -1;
    private float anchorX, anchorY, curX, lastStepX;
    private float scale = 1f;
    private int dir;
    private InputConnection dragConn;
    private int dragMeta;
    private long lastHaptic;
    private long nextTickAt;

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
                anchorX = curX = lastStepX = e.getX();
                anchorY = e.getY();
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
                float dx = x - anchorX, dy = y - anchorY;
                float absDx = Math.abs(dx), absDy = Math.abs(dy);
                if (!dragging) {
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
                updateDrag(x);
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
        streaming = false;
        dragConn = c;
        dragMeta = metaOut[0];
        curX = lastStepX = x;
        dir = initialDir;
        emitStep(true);
        schedule(INITIAL_HOLD_MS);
        return true;
    }

    private void updateDrag(float x) {
        curX = x;
        float dx = curX - anchorX;
        float absDx = Math.abs(dx);
        float deadZone = Math.max(deck.dp(8), deck.dp(11) * scale);
        if (absDx < deadZone) {
            dir = 0;
            streaming = false;
            lastStepX = curX;
            deck.removeCallbacks(repeat);
            nextTickAt = 0;
            return;
        }
        int newDir = dx < 0 ? -1 : 1;
        if (newDir != dir) {
            dir = newDir;
            streaming = false;
            lastStepX = curX;
            emitStep(true);
            schedule(INITIAL_HOLD_MS);
            return;
        }
        if (!streaming) {
            float stepPx = Math.max(deck.dp(10), deck.dp(14) * scale);
            if ((curX - lastStepX) * newDir >= stepPx) {
                lastStepX = curX;
                emitStep(true);
                schedule(INITIAL_HOLD_MS);
            }
        } else {
            long wanted = intervalMs(absDx);
            long now = SystemClock.uptimeMillis();
            if (nextTickAt > now + wanted) schedule(wanted);
        }
    }

    private long intervalMs(float absDx) {
        float deadZone = Math.max(deck.dp(8), deck.dp(11) * scale);
        float maxDist = Math.max(deck.dp(72), deck.dp(125) * scale);
        float t = Math.max(0f, Math.min(1f, (absDx - deadZone) / Math.max(1f, maxDist - deadZone)));
        return Math.round(SLOW_MS - (SLOW_MS - FAST_MS) * t);
    }

    private void schedule(long delayMs) {
        deck.removeCallbacks(repeat);
        nextTickAt = SystemClock.uptimeMillis() + delayMs;
        deck.postDelayed(repeat, delayMs);
    }

    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            if (!dragging || dir == 0) return;
            streaming = true;
            if (!emitStep(false)) { stop(); return; }
            schedule(intervalMs(Math.abs(curX - anchorX)));
        }
    };

    private boolean emitStep(boolean immediate) {
        if (dragConn == null || dir == 0) return false;
        int code = dir < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        if (!deck.keys.stepCursorDrag(dragConn, code, dragMeta)) return false;
        long now = SystemClock.uptimeMillis();
        if (immediate || now - lastHaptic >= HAPTIC_MIN_MS) {
            lastHaptic = now;
            deck.performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE);
        }
        return true;
    }

    boolean dragging() { return dragging; }

    void stop() {
        deck.removeCallbacks(repeat);
        nextTickAt = 0;
        tracking = false;
        streaming = false;
        pointerId = -1;
        dir = 0;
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
