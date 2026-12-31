package dev.nextboard;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A text copied out of a terminal, as it was before: without the room around it, and lines the terminal only broke because the next word did not fit are one again. No letter or sign of it changes. */
final class Tidy {
    /** What programs draw beside a quote or an answer. */
    private static final String BARS = "\u258c\u258d\u258e\u258f\u23fa", HIDDEN = "\u200b\u2060\ufeff";
    private static final Pattern ITEM = Pattern.compile("\\s*([-*•‣◦]|[\\p{Nd}]{1,3}[.)]|[a-zA-Z][.)])\\s"), BAR = Pattern.compile("^\\s*[" + BARS + "] ?");
    /** Narrower than any terminal: then short lines are what somebody wrote. */
    private static final int NARROW = 40;

    static String of(String s) {
        List<String> lines = new ArrayList<>(); // as they stood there, with the room in front
        for (String l : s.split("\r?\n|\r", -1)) lines.add(l.replaceAll("[" + HIDDEN + "]", "").replace('\u00a0', ' ').stripTrailing());
        int width = 0;
        for (String l : lines) width = Math.max(width, l.length());
        List<String> own = new ArrayList<>();
        for (String l : lines) own.add(BAR.matcher(l).replaceFirst(""));
        room(own);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < own.size(); ) {
            int end = i;
            while (end < own.size() && !own.get(end).isEmpty()) end++;
            if (end == i) { i++; continue; }
            if (b.length() > 0) b.append(i > 0 && own.get(i - 1).isEmpty() ? "\n\n" : "\n");
            boolean broken = width >= NARROW && broken(lines, own, i, end, width);
            b.append(own.get(i));
            for (int n = i + 1; n < end; n++) {
                String l = own.get(n);
                if (!broken || ITEM.matcher(l).lookingAt()) b.append('\n').append(l);
                else b.append(cut(lines, n, width) ? "" : " ").append(l.strip());
            }
            i = end;
        }
        String now = b.toString();
        return bare(now).equals(bare(s)) ? now : s;
    }
    /** All that is not white space. */
    static String bare(String s) { return s.replaceAll("[\\s\\p{Z}" + BARS + HIDDEN + "]", ""); }

    /** Takes away what all lines have in front. The first one often has less: who copies begins at its first letter. */
    private static void room(List<String> l) {
        int first = 0, least = Integer.MAX_VALUE;
        while (first < l.size() && l.get(first).isEmpty()) first++;
        for (int i = first + 1; i < l.size(); i++) if (!l.get(i).isEmpty()) least = Math.min(least, front(l.get(i)));
        if (first == l.size()) return;
        String s = l.get(first);
        int own = front(s);
        if (own > 0 || least != 2 || opens(s, l, first + 1)) least = Math.min(least, own);
        for (int i = first; i < l.size(); i++) if (!l.get(i).isEmpty()) l.set(i, l.get(i).substring(Math.min(least, front(l.get(i)))));
    }
    private static int front(String s) { int n = 0; while (n < s.length() && Character.isWhitespace(s.charAt(n))) n++; return n; }
    /** What comes after it belongs further in, as in code. */
    private static boolean opens(String s, List<String> l, int next) {
        if (s.matches(".*([:{(\\[,\\\\=>]|\\b(then|do|else|in))$")) return true;
        while (next < l.size() && l.get(next).isEmpty()) next++;
        return ITEM.matcher(s).lookingAt() && next < l.size() && !ITEM.matcher(l.get(next)).lookingAt();
    }
    /** Every line of this piece ends where the next word did not fit any more. In code that was never broken hardly one does. */
    private static boolean broken(List<String> lines, List<String> own, int from, int to, int width) {
        boolean some = false;
        for (int i = from + 1; i < to; i++) {
            if (ITEM.matcher(own.get(i)).lookingAt()) continue;
            // three dots: the rest of the line was never shown, so the next one is another
            if (lines.get(i - 1).endsWith("…") || lines.get(i - 1).length() + 1 + word(own.get(i)).length() <= width) return false;
            some = true;
        }
        return some;
    }
    private static String word(String s) { Matcher m = Pattern.compile("\\S+").matcher(s); return m.find() ? m.group() : ""; }
    /** The line goes to the edge and its last word would not fit into a line at all: an address, broken in the middle. */
    private static boolean cut(List<String> lines, int n, int width) {
        String was = lines.get(n - 1);
        return was.length() == width && was.length() - was.lastIndexOf(' ') - 1 + word(lines.get(n)).length() > width - front(was);
    }
}
