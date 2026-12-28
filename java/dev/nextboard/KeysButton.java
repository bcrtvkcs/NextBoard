package dev.nextboard;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.FrameLayout;

/** Opens the computer keys. Drawn like Gboard's icons; with Ctrl or the like on, or all selected in a terminal, its name, and a tap ends that. */
final class KeysButton extends View {
    private final Deck deck;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String on = "";

    KeysButton(Deck d) {
        super(d.getContext());
        deck = d;
        p.setTextSize(d.dp(14));
        setBackground(d.face(0, 14));
        setOnClickListener(v -> { Deck.tick(v); if (d.keys.meta() != 0 || d.keys.all()) d.keys.release(); else d.show(2); });
        refresh();
    }
    void refresh() {
        StringBuilder s = new StringBuilder();
        for (int m : Keys.MODIFIERS) if ((deck.keys.meta() & m) != 0) s.append(s.length() > 0 ? "+" : "").append(Keys.name(m));
        if (deck.keys.all()) s.append(Deck.say("All", "همه"));
        on = s.toString();
        setContentDescription(on.isEmpty() ? Deck.say("Computer keys", "کلیدهای کامپیوتر") : on);
        invalidate();
    }
    int width(int height) {
        int min = Math.min(deck.dp(48), Math.max(deck.dp(24), height));
        p.setTextSize(textSize(height));
        return on.isEmpty() ? min : Math.max(min, Math.round(p.measureText(on)) + Math.max(deck.dp(12), Math.round(min * 0.5f)));
    }
    private float textSize(int height) {
        return Math.min(deck.dp(14), Math.max(deck.dp(10), height * 0.4f));
    }

    void place(int x, int y, int w, int h) {
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) getLayoutParams();
        if (l.leftMargin == x && l.topMargin == y && l.width == w && l.height == h) return;
        l.leftMargin = x; l.topMargin = y; l.width = w; l.height = h;
        setLayoutParams(l);
    }

    @Override protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f, u = Math.min(deck.dp(1), Math.min(getWidth(), getHeight()) / 36f);
        p.setStyle(Paint.Style.FILL);
        if (!on.isEmpty()) {
            p.setTextSize(textSize(getHeight()));
            float w = p.measureText(on) / 2 + 10 * u, h = Math.min(16 * u, y - 2 * u);
            p.setColor(deck.accent);
            c.drawRoundRect(x - w, y - h, x + w, y + h, Math.min(14 * u, h), Math.min(14 * u, h), p);
            p.setColor(deck.onAccent);
            c.drawText(on, x - p.measureText(on) / 2, y - (p.ascent() + p.descent()) / 2, p);
            return;
        }
        // a small screen with >_
        p.setColor(deck.text);
        c.drawRoundRect(x - 11 * u, y - 9 * u, x + 11 * u, y + 9 * u, 4 * u, 4 * u, p);
        p.setColor(deck.base);
        p.setStrokeWidth(2 * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLines(new float[] { x - 6 * u, y - 4 * u, x - 2 * u, y, x - 2 * u, y, x - 6 * u, y + 4 * u, x + u, y + 4 * u, x + 6 * u, y + 4 * u }, p);
    }
}
