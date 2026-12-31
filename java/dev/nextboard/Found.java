package dev.nextboard;

import android.graphics.Rect;

/** One thing the page Scan found. [at]: its place in the picture or on the screen, null for a code. [kind]: a link or a number out of a longer text, as in Parts, else 0. */
final class Found {
    final String text;
    final Rect at;
    final boolean code;
    final int kind;
    Found(String t, Rect r, boolean c) { text = t; at = r; code = c; kind = 0; }
    Found(Parts p) { text = p.text; at = null; code = false; kind = p.kind; }
}
