package dev.nextboard;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.view.Gravity;
import android.widget.TextView;

/** One sign, with what is seen of it in the middle: every font leaves other room around its own, and then some stand too low. The icons are drawn here, in the way of the keyboard's own. */
@SuppressLint({ "ViewConstructor", "AppCompatCustomView" })
final class Sign extends TextView {
    static final String CLOCK = "◷", SEARCH = "⌕";
    /** Of no font: they are not among the symbols, and cannot be typed. */
    static final String CLIPBOARD = "\uf101", EDIT = "\uf102", KEYS = "\uf103", HEART = "\uf104", SCAN = "\uf105", CLOSE = "\uf106", ALL = "\uf107", COPY = "\uf108", PASTE = "\uf109", DELETE = "\uf10a", SMILE = "\uf10b", BACK = "\uf10c", FONTS = "\uf10d", CALC = "\uf10e", CUT = "\uf10f";
    /** Size of a drawn icon, and the units it is drawn in. */
    private static final int ICON = 22, UNITS = 24;
    private final Deck deck;
    /** Signs smaller than this are drawn larger, half as large again at most. In dp. */
    private final float least;
    /** False for what has its place in a line, like a comma. */
    boolean middle = true;
    private final Rect ink = new Rect();
    private String of;
    private float size;

    Sign(Deck d, String s, float sp, int color, float least) {
        super(d.getContext());
        deck = d;
        this.least = least;
        setText(s);
        setTextSize(sp);
        setTextColor(color);
        setGravity(Gravity.CENTER);
        setSingleLine();
        setIncludeFontPadding(false);
    }

    /** Null for what a font draws. */
    static Path icon(String s) {
        Path p = new Path();
        switch (s) {
            case CLOCK:
                p.addCircle(12, 12, 8.5f, Path.Direction.CW);
                p.moveTo(12, 7.2f); p.lineTo(12, 12.3f); p.lineTo(15.4f, 14.3f); break;
            case SEARCH:
                p.addCircle(10.2f, 10.2f, 6, Path.Direction.CW);
                p.moveTo(14.5f, 14.5f); p.lineTo(20, 20); break;
            case CLIPBOARD:
                board(p);
                p.moveTo(9, 11.8f); p.lineTo(15, 11.8f); p.moveTo(9, 15.8f); p.lineTo(13, 15.8f); break;
            case PASTE:
                board(p);
                p.moveTo(12, 10.3f); p.lineTo(12, 17); p.moveTo(9.2f, 14.3f); p.lineTo(12, 17); p.lineTo(14.8f, 14.3f); break;
            case EDIT: // the cursor, and that it moves
                p.moveTo(9.3f, 4.5f); p.lineTo(14.7f, 4.5f); p.moveTo(12, 4.5f); p.lineTo(12, 19.5f); p.moveTo(9.3f, 19.5f); p.lineTo(14.7f, 19.5f);
                p.moveTo(6, 9); p.lineTo(3, 12); p.lineTo(6, 15); p.moveTo(18, 9); p.lineTo(21, 12); p.lineTo(18, 15); break;
            case KEYS: // a small screen with >_
                p.addRoundRect(2.5f, 4.5f, 21.5f, 19.5f, 3, 3, Path.Direction.CW);
                p.moveTo(6.8f, 9); p.lineTo(9.8f, 12); p.lineTo(6.8f, 15); p.moveTo(12.5f, 15); p.lineTo(17, 15); break;
            case HEART:
                p.moveTo(12, 20); p.cubicTo(6.5f, 15.6f, 3, 12.6f, 3, 8.9f); p.cubicTo(3, 6.2f, 5.1f, 4.2f, 7.7f, 4.2f); p.cubicTo(9.4f, 4.2f, 11, 5, 12, 6.6f);
                p.cubicTo(13, 5, 14.6f, 4.2f, 16.3f, 4.2f); p.cubicTo(18.9f, 4.2f, 21, 6.2f, 21, 8.9f); p.cubicTo(21, 12.6f, 17.5f, 15.6f, 12, 20); p.close(); break;
            case SCAN: // a frame and the line that reads
                for (int i = 0; i < 4; i++) {
                    float x = i % 2 == 0 ? 4 : 20, y = i < 2 ? 4 : 20, in = i % 2 == 0 ? 1 : -1, down = i < 2 ? 1 : -1;
                    p.moveTo(x, y + 4.5f * down); p.lineTo(x, y + 2 * down); p.quadTo(x, y, x + 2 * in, y); p.lineTo(x + 4.5f * in, y);
                }
                p.moveTo(7.5f, 12); p.lineTo(16.5f, 12); break;
            case FONTS: // A and a
                p.moveTo(2.5f, 18); p.lineTo(7.5f, 6); p.lineTo(12.5f, 18); p.moveTo(4.2f, 14); p.lineTo(10.8f, 14);
                p.addCircle(17.6f, 14.7f, 3.3f, Path.Direction.CW);
                p.moveTo(21, 11.5f); p.lineTo(21, 18); break;
            case CALC: // the keys are dots of the round pen
                p.addRoundRect(4.5f, 3, 19.5f, 21, 2.8f, 2.8f, Path.Direction.CW);
                p.moveTo(8.3f, 7.5f); p.lineTo(15.7f, 7.5f);
                for (int i = 0; i < 6; i++) { p.moveTo(8.5f + i % 3 * 3.5f, i < 3 ? 12.5f : 16.7f); p.rLineTo(0, 0.1f); } break;
            case CLOSE: p.moveTo(6, 6); p.lineTo(18, 18); p.moveTo(18, 6); p.lineTo(6, 18); break;
            case ALL: // one tick after the other
                p.moveTo(2.5f, 12.8f); p.lineTo(7, 17.2f); p.lineTo(16.5f, 7); p.moveTo(12.2f, 16.8f); p.lineTo(12.6f, 17.2f); p.lineTo(22, 7); break;
            case COPY:
                p.addRoundRect(8.5f, 8, 20, 20.5f, 2.5f, 2.5f, Path.Direction.CW);
                p.moveTo(4.5f, 15.5f); p.lineTo(4.5f, 6); p.quadTo(4.5f, 3.5f, 7, 3.5f); p.lineTo(15, 3.5f); break;
            case CUT: // scissors, open upwards
                p.addCircle(7, 17.6f, 2.8f, Path.Direction.CW); p.addCircle(17, 17.6f, 2.8f, Path.Direction.CW);
                p.moveTo(8.5f, 15.2f); p.lineTo(16.3f, 3.5f); p.moveTo(15.5f, 15.2f); p.lineTo(7.7f, 3.5f); break;
            case DELETE:
                p.moveTo(4.5f, 6.5f); p.lineTo(19.5f, 6.5f); p.moveTo(9, 6.5f); p.lineTo(9, 3.7f); p.lineTo(15, 3.7f); p.lineTo(15, 6.5f);
                p.moveTo(6.5f, 6.5f); p.lineTo(7, 18.5f); p.quadTo(7.1f, 20.5f, 9.1f, 20.5f); p.lineTo(14.9f, 20.5f); p.quadTo(16.9f, 20.5f, 17, 18.5f); p.lineTo(17.5f, 6.5f); break;
            case SMILE: // the eyes are dots of the round pen
                p.addCircle(12, 12, 8.8f, Path.Direction.CW);
                p.moveTo(9, 9.8f); p.lineTo(9, 10.1f); p.moveTo(15, 9.8f); p.lineTo(15, 10.1f); p.moveTo(8, 14); p.quadTo(12, 18.4f, 16, 14); break;
            case BACK:
                p.moveTo(8.5f, 5.5f); p.lineTo(19.5f, 5.5f); p.quadTo(21.5f, 5.5f, 21.5f, 7.5f); p.lineTo(21.5f, 16.5f); p.quadTo(21.5f, 18.5f, 19.5f, 18.5f); p.lineTo(8.5f, 18.5f); p.lineTo(2.5f, 12); p.close();
                p.moveTo(11.5f, 9); p.lineTo(17, 15); p.moveTo(17, 9); p.lineTo(11.5f, 15); break;
            default: return null;
        }
        return p;
    }
    private static void board(Path p) { // open where the clip is
        p.moveTo(9, 4.8f); p.lineTo(7.5f, 4.8f); p.quadTo(5, 4.8f, 5, 7.3f); p.lineTo(5, 18.3f); p.quadTo(5, 20.8f, 7.5f, 20.8f);
        p.lineTo(16.5f, 20.8f); p.quadTo(19, 20.8f, 19, 18.3f); p.lineTo(19, 7.3f); p.quadTo(19, 4.8f, 16.5f, 4.8f); p.lineTo(15, 4.8f);
        p.addRoundRect(9, 2.8f, 15, 6.8f, 1.2f, 1.2f, Path.Direction.CW);
    }
    private static void pen(Paint p, int color) {
        p.setAntiAlias(true);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.9f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }
    /** The same icon for the beginning of a line of text. */
    static ShapeDrawable before(Deck deck, String s, int color, float dp) {
        ShapeDrawable d = new ShapeDrawable(new PathShape(icon(s), UNITS, UNITS));
        pen(d.getPaint(), color);
        d.setIntrinsicWidth(deck.dp(dp));
        d.setIntrinsicHeight(deck.dp(dp));
        return d;
    }

    private final Paint pen = new Paint();
    @Override protected void onDraw(Canvas c) {
        String s = getText().toString();
        Path icon = icon(s);
        if (!middle || s.isEmpty()) { super.onDraw(c); return; }
        c.save();
        c.translate(getScrollX() + getWidth() / 2f, getScrollY() + getHeight() / 2f);
        if (icon != null) {
            float by = deck.dp(ICON) / (float) UNITS;
            c.scale(by, by);
            c.translate(-UNITS / 2f, -UNITS / 2f);
            pen(pen, getCurrentTextColor());
            c.drawPath(icon, pen);
        } else {
            Paint p = getPaint();
            if (!s.equals(of) || size != p.getTextSize()) { p.getTextBounds(s, 0, s.length(), ink); of = s; size = p.getTextSize(); }
            float w = Math.max(1, ink.width()), h = Math.max(1, ink.height()), by = Math.max(1, Math.min(1.5f, deck.dp(least) / Math.max(w, h)));
            by = Math.min(by, Math.min((getWidth() - deck.dp(2)) / w, (getHeight() - deck.dp(4)) / h)); // a turtle is larger than its place
            c.scale(by, by);
            p.setColor(getCurrentTextColor());
            c.drawText(s, -ink.exactCenterX(), -ink.exactCenterY(), p);
        }
        c.restore();
    }
}
