package dev.nextboard;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The page with a calculator. On top the sum and what it makes: a tap there writes both into the app, one on the result beside it only that. */
final class Calc {
    private static final String[] ROWS = { "sin π ( 7 8 9 ÷", "cos √ ) 4 5 6 ×", "tan ^ % 1 2 3 −", "ln log ! 0 . ⌫ +" };
    private final Deck deck;
    /** Stays while the page is closed. */
    private final StringBuilder typed = new StringBuilder();
    private TextView line, result;
    private Sum sum;

    Calc(Deck d) { deck = d; }

    View page() {
        Keys keys = deck.keys;
        LinearLayout p = keys.page(), top = new LinearLayout(deck.getContext());
        line = deck.label("", 20, deck.text);
        line.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        line.setTextDirection(View.TEXT_DIRECTION_LTR);
        line.setEllipsize(TextUtils.TruncateAt.START);
        line.setPadding(deck.dp(14), 0, deck.dp(14), 0);
        line.setOnClickListener(v -> write(true));
        result = deck.label("", 18, deck.onAccent);
        result.setTextDirection(View.TEXT_DIRECTION_LTR);
        result.setPadding(deck.dp(16), 0, deck.dp(16), 0);
        result.setBackground(deck.face(deck.accent, 8));
        result.setOnClickListener(v -> write(false));
        for (TextView t : new TextView[] { line, result }) {
            LinearLayout.LayoutParams l = t == line ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-2, -1);
            l.setMargins(deck.dp(2), deck.dp(2.5f), deck.dp(2), deck.dp(2.5f));
            top.addView(t, l);
        }
        p.addView(top, new LinearLayout.LayoutParams(-1, 0, 1));
        boolean persian = !Deck.say("", "x").isEmpty();
        for (String r : ROWS) {
            String[] names = r.split(" ");
            View[] k = new View[names.length];
            for (int i = 0; i < k.length; i++) {
                String n = names[i];
                char c = n.charAt(0);
                if (c == '⌫') {
                    TextView t = keys.key(Sign.BACK, deck.special, true, this::erase);
                    t.setContentDescription(Deck.say("Delete", "پاک کردن"));
                    k[i] = t;
                    continue;
                }
                String s = !persian ? n : c >= '0' && c <= '9' ? "" + (char) ('۰' + c - '0') : c == '.' ? "٫" : n;
                // the minus every app knows
                k[i] = keys.key(s, i > 2 && i < 6 ? deck.key : deck.special, i > 2 && i < 6, () -> type(n.length() > 1 ? n + "(" : c == '−' ? "-" : s));
            }
            keys.row(p, k);
        }
        show();
        return p;
    }
    private void type(String s) { if (typed.length() + s.length() < Sum.LONGEST - 10) typed.append(s); show(); }
    /** A name like "sin(" goes at once. */
    private void erase() {
        String s = typed.toString().replaceFirst("(?:[a-z]+\\(|.)$", "");
        typed.setLength(0);
        typed.append(s);
        show();
    }
    private void show() {
        int open = 0;
        for (int i = 0; i < typed.length(); i++) open += typed.charAt(i) == '(' ? 1 : typed.charAt(i) == ')' ? -1 : 0;
        sum = Sum.of(typed + ")".repeat(Math.min(9, Math.max(0, open))) + "=");
        line.setText(sum == null ? typed.length() == 0 ? "0" : typed : sum.whole);
        int n = line.length();
        line.setTextSize(n < 18 ? 20 : n < 25 ? 16 : 13);
        line.setTextColor(typed.length() == 0 ? deck.dim : deck.text);
        line.setBackground(deck.face(sum == null ? 0 : deck.special, 8));
        line.setClickable(sum != null);
        result.setVisibility(sum == null ? View.GONE : View.VISIBLE);
        if (sum != null) result.setText(sum.result);
    }
    private void write(boolean all) {
        if (sum == null || deck.keys.app() == null) return;
        Deck.tick(line);
        deck.clips.write(all ? sum.whole : sum.result);
        typed.setLength(0);
        show();
    }
}
