package dev.nextboard;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.Editable;
import android.text.Layout;
import android.text.Selection;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import java.text.BreakIterator;
import java.util.function.Predicate;

/** The pointers below the cursor and at both ends of what is selected, to pull them with a finger. Android's own are windows, and one like ours may not open any.
 *  Lies around everything in our window, so that a pointer can be below the text's last line. */
@SuppressLint("ViewConstructor")
final class Grips extends FrameLayout {
    static final int CURSOR = 0, START = 1, END = 2;
    /** Of one, in dp: the area for the finger, and where in it is the point. */
    private static final int WIDE = 44, HIGH = 40, ROUND = 10;
    private static final int[] POINT = { WIDE / 2, WIDE - 11, 11 };
    /** So long the one below the cursor is there after a tap, in ms. */
    private static final int STAYS = 4000;

    private final Deck deck;
    private final EditText field;
    final View[] grips = new View[3];
    /** Those that look the other way, as text from right to left begins on the right. */
    private final boolean[] turned = new boolean[3];
    /** The one below the cursor is wanted. */
    private boolean cursor;
    /** What the finger has, -1 for nothing, and where it is in the field. */
    private int pulled = -1;
    private float x, y;
    /** The line it was in last. */
    private int line = -1;
    private final Runnable away = () -> { cursor = false; invalidate(); }, on = this::pull;
    private final ViewTreeObserver.OnPreDrawListener follow = () -> { place(); return true; };

    Grips(Deck deck, View all, EditText field) {
        super(deck.getContext());
        this.deck = deck;
        this.field = field;
        addView(all, new LayoutParams(-1, -1));
        for (int i = 0; i < 3; i++) {
            int kind = i;
            View v = grips[i] = new View(getContext()) {
                private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                /** Round, with a corner at the point; the one below the cursor stands on it. */
                @Override protected void onDraw(Canvas c) {
                    float r = deck.dp(ROUND);
                    p.setColor(Math.abs(Color.luminance(deck.accent) - Color.luminance(deck.base)) < 0.15f ? deck.text : deck.accent);
                    c.translate(deck.dp(look(kind)), 0);
                    if (kind == CURSOR) c.rotate(45); else if (kind == START != turned[kind]) c.scale(-1, 1);
                    c.drawCircle(r, r, r, p);
                    c.drawRect(0, 0, r, r, p);
                }
            };
            v.setVisibility(INVISIBLE);
            v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // TalkBack moves the cursor its own way
            v.setOnTouchListener((w, e) -> finger(kind, e));
            addView(v, new LayoutParams(deck.dp(WIDE), deck.dp(HIGH), Gravity.TOP | Gravity.LEFT));
        }
        field.setOnLongClickListener(v -> { hold(); return true; });
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); getViewTreeObserver().addOnPreDrawListener(follow); }
    @Override protected void onDetachedFromWindow() { getViewTreeObserver().removeOnPreDrawListener(follow); removeCallbacks(away); removeCallbacks(on); super.onDetachedFromWindow(); }

    // ---- where they are

    private void place() {
        int a = field.getSelectionStart(), b = field.getSelectionEnd();
        put(CURSOR, a, a == b && (cursor || pulled == CURSOR));
        put(START, Math.min(a, b), a != b);
        put(END, Math.max(a, b), a != b);
    }
    private int look(int kind) { return POINT[turned[kind] ? 3 - kind : kind]; }
    private void put(int kind, int at, boolean wanted) {
        View v = grips[kind];
        Layout l = field.getLayout();
        Rect r = wanted && l != null && at >= 0 ? point(l, at) : null;
        // its line may be scrolled away; the one that is pulled stays, else the finger would lose it
        boolean seen = r != null && (pulled == kind || r.bottom - field.getScrollY() <= field.getHeight() - field.getTotalPaddingBottom() + 1 && r.top - field.getScrollY() >= field.getTotalPaddingTop() - r.height() / 2
            && r.left - field.getScrollX() >= 0 && r.left - field.getScrollX() <= field.getWidth());
        v.setVisibility(seen ? VISIBLE : INVISIBLE);
        if (!seen) return;
        boolean turn = kind != CURSOR && l.isRtlCharAt(kind == START ? at : at - 1);
        if (turn != turned[kind]) { turned[kind] = turn; v.invalidate(); }
        offsetDescendantRectToMyCoords(field, r);
        v.setTranslationX(r.left - deck.dp(look(kind)));
        v.setTranslationY(r.bottom);
    }
    /** The cursor at this place of the text, as the field would have it without scrolling. */
    private Rect point(Layout l, int at) {
        int n = l.getLineForOffset(at), left = Math.round(l.getPrimaryHorizontal(at)) + field.getTotalPaddingLeft(), top = field.getTotalPaddingTop();
        return new Rect(left, top + l.getLineTop(n), left, top + l.getLineBottom(n));
    }

    // ---- the finger on one of them

    private float offX, offY;
    private boolean finger(int kind, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                int a = field.getSelectionStart(), b = field.getSelectionEnd();
                Rect r = point(field.getLayout(), kind == CURSOR ? a : kind == START ? Math.min(a, b) : Math.max(a, b));
                // from here on what the finger moves is the middle of the line, not what is below it
                offX = r.left - field.getScrollX() - e.getRawX();
                offY = r.centerY() - field.getScrollY() - e.getRawY();
                start(kind);
                break;
            case MotionEvent.ACTION_MOVE: to(e.getRawX() + offX, e.getRawY() + offY); break;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: end();
        }
        return true;
    }
    private void start(int kind) { pulled = kind; line = -1; removeCallbacks(away); }
    private void to(float x, float y) { this.x = x; this.y = y; pull(); }
    private void end() { pulled = -1; removeCallbacks(on); tapped(); }

    /** Cursor or end to where the finger is. Above or below the text it goes on line by line. */
    private void pull() {
        removeCallbacks(on);
        Layout l = field.getLayout();
        if (pulled < 0 || l == null) return;
        int high = field.getLineHeight(), top = field.getTotalPaddingTop(), bottom = field.getHeight() - field.getTotalPaddingBottom();
        float in = Math.max(top - high / 2f, Math.min(bottom + high / 2f, y));
        if (in != y || in < top || in > bottom) postDelayed(on, 80);
        int at = at(l, x, in), a = Math.min(field.getSelectionStart(), field.getSelectionEnd()), b = Math.max(field.getSelectionStart(), field.getSelectionEnd());
        Editable t = field.getText();
        if (word != null) { a = Math.min(at, word[0]); b = Math.max(at, word[1]); }
        else if (pulled == CURSOR) a = b = at;
        else if (pulled == START) a = Math.min(at, TextUtils.getOffsetBefore(t, b)); // one character stays selected
        else b = Math.max(at, TextUtils.getOffsetAfter(t, a));
        if (a == field.getSelectionStart() && b == field.getSelectionEnd()) return;
        Selection.setSelection(t, a, b);
        performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE);
    }
    private int at(Layout l, float x, float y) {
        int down = Math.round(y) - field.getTotalPaddingTop() + field.getScrollY(), n = l.getLineForVertical(down);
        // a finger that shakes does not leave the line
        if (line >= 0 && line < l.getLineCount() && Math.abs(n - line) == 1 && Math.abs(down - (l.getLineTop(line) + l.getLineBottom(line)) / 2) < (l.getLineBottom(line) - l.getLineTop(line)) * 0.7f) n = line;
        line = n;
        return l.getOffsetForHorizontal(n, x - field.getTotalPaddingLeft() + field.getScrollX());
    }

    // ---- the finger on the text

    private float downX, downY;
    private boolean moved;
    /** Held: this word, and more when the finger goes on. */
    private int[] word;
    /** Along the line it takes the cursor with it, up and down it scrolls. [real]: what the field does by itself. */
    boolean touch(MotionEvent e, Predicate<MotionEvent> real) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: downX = e.getX(); downY = e.getY(); moved = false; word = null; break;
            case MotionEvent.ACTION_MOVE:
                float dx = Math.abs(e.getX() - downX), dy = Math.abs(e.getY() - downY);
                if (pulled < 0 && !moved && Math.hypot(dx, dy) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    moved = true;
                    if (dx > dy && field.length() > 0) { cancel(e, real); start(CURSOR); }
                }
                // a held finger that only trembles selects nothing more
                if (pulled >= 0) { if (word == null || Math.hypot(dx, dy) > deck.dp(12)) to(e.getX(), e.getY()); return true; }
                break;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                if (pulled >= 0) { if (word != null) cancel(e, real); word = null; end(); return true; }
                boolean r = real.test(e);
                if (!moved && e.getActionMasked() == MotionEvent.ACTION_UP) tapped();
                return r;
        }
        return real.test(e);
    }
    private static void cancel(MotionEvent e, Predicate<MotionEvent> real) {
        MotionEvent no = MotionEvent.obtain(e);
        no.setAction(MotionEvent.ACTION_CANCEL);
        real.test(no);
        no.recycle();
    }
    private void hold() {
        Layout l = field.getLayout();
        if (l == null || field.length() == 0) return;
        line = -1;
        int at = at(l, downX, downY);
        int[] w = word(field.getText().toString(), at);
        Selection.setSelection(field.getText(), w == null ? at : w[0], w == null ? at : w[1]);
        start(w == null ? CURSOR : END);
        word = w;
        invalidate();
    }
    /** Start and end of the word at this place, also when it is right behind it. Null: there is none. */
    static int[] word(String s, int at) {
        BreakIterator w = BreakIterator.getWordInstance();
        w.setText(s);
        for (int i = at; i >= 0 && i >= at - 1; i--) {
            if (i >= s.length()) continue;
            int end = w.following(i), start = w.previous();
            if (s.substring(start, end).codePoints().anyMatch(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c))) return new int[] { start, end };
        }
        return null;
    }

    private void tapped() {
        cursor = field.length() > 0;
        removeCallbacks(away);
        postDelayed(away, STAYS);
        invalidate();
    }
    /** Who types looks at the text. */
    void typed() { if (pulled < 0 && cursor) { removeCallbacks(away); away.run(); } }
}
