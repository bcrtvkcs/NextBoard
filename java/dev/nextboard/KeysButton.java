package dev.nextboard;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Opens what the user put here, the computer keys when nothing else. Held the other way: the first page, or from there the page that was used last. With Ctrl or the like on, or all selected in a terminal, its name, and a tap ends that. */
final class KeysButton extends View {
    private final Deck deck;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Drawable icon;
    private String drawn = "";
    private String on = "";

    KeysButton(Deck d) {
        super(d.getContext());
        deck = d;
        p.setTextSize(d.dp(14));
        setBackground(d.face(0, 14));
        setOnClickListener(v -> { Deck.tick(v); if (d.keys.meta() != 0 || d.keys.all()) d.keys.release(); else d.open(d.bar); });
        setOnLongClickListener(v -> { d.show(d.bar.equals(Deck.FIRST) ? d.used : Deck.ALL); return true; });
        refresh();
    }
    void refresh() {
        StringBuilder s = new StringBuilder();
        for (int m : Keys.MODIFIERS) if ((deck.keys.meta() & m) != 0) s.append(s.length() > 0 ? "+" : "").append(Keys.name(m));
        if (deck.keys.all()) s.append(Deck.say("All", "همه"));
        on = s.toString();
        setContentDescription(on.isEmpty() ? Deck.name(deck.bar) : on);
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
        if (!drawn.equals(deck.bar)) icon = Sign.before(deck, Deck.sign(drawn = deck.bar), deck.text, 24);
        icon.setBounds(Math.round(x - 12 * u), Math.round(y - 12 * u), Math.round(x + 12 * u), Math.round(y + 12 * u));
        icon.draw(c);
    }
}
