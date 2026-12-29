package dev.nextboard;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The sum right before the cursor, worked out: "12*8" is 96, also in Persian and Arabic digits, with × ÷ ( ) % ^ √ π ² ! and "1,200", sin cos tan log ln. Null when there is none, or when it looks like a date, a phone number or a range. */
final class Sum {
    /** The most characters a sum may have. */
    static final int LONGEST = 100;
    private static final String DIGITS = "۰۱۲۳۴۵۶۷۸۹", ARABIC = "٠١٢٣٤٥٦٧٨٩", UP = "⁰¹²³⁴⁵⁶⁷⁸⁹⁻";
    private static final Pattern WORD = Pattern.compile("a?(?:sin|cos|tan)|log|ln|sqrt"),
        // an x is a times only between numbers, and "blog 5" no logarithm
        TAIL = Pattern.compile("(?:(?<![a-z])(?:" + WORD + ")(?=[ (√π0-9.])|(?<=[0-9)π²³!] ?)x(?= ?[0-9(√π.])|[0-9.,()+*/^%\\- √∛π!°" + UP + "])*[0-9)%π!°" + UP + "] ?=? ?$"),
        NUMBER = Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?|\\.\\d+"), THOUSANDS = Pattern.compile("\\d{1,3}(,\\d{3})+(\\.\\d+)?"), ONCE = Pattern.compile("[^,]*,\\d+");
    /** Only minus or slash without a space, twice or after a 0, is a date or a phone number. And 0x10 is a number of programmers. 5/6 may be a day too, but who types it expects a result. */
    private static final Pattern NO_SUM = Pattern.compile("0\\d+[-/].*|\\d+([-/])\\d+(\\1\\d+)+|0x.*");

    /** What it makes, the sum with that behind it, and how much of the text the sum is. */
    final String result, whole;
    final int length;
    private Sum(String result, String whole, int length) { this.result = result; this.whole = whole; this.length = length; }

    /** [before]: the text left of the cursor, or its end. */
    static Sum of(CharSequence before) {
        if (before == null) return null;
        String all = before.subSequence(Math.max(0, before.length() - LONGEST - 1), before.length()).toString(), s = plain(all);
        Matcher m = TAIL.matcher(s);
        if (!m.find()) return null;
        int from = m.start();
        while (from < s.length() && " ,!".indexOf(s.charAt(from)) >= 0) from++;
        // cut off, or part of a word, a version or a name
        if (from == 0 && s.length() > LONGEST || from > 0 && from == m.start() && (Character.isLetterOrDigit(s.charAt(from - 1)) || "_@#$:\\".indexOf(s.charAt(from - 1)) >= 0)) return null;
        String sum = s.substring(from).trim();
        boolean ended = sum.endsWith("=");
        if (ended) sum = sum.substring(0, sum.length() - 1).trim();
        if (!ended && NO_SUM.matcher(sum).matches()) return null;
        try {
            Reader r = new Reader(sum.replace('x', '*'));
            BigDecimal x = r.plus();
            r.space();
            // "I am 5!" is not meant as one
            if (r.at < sum.length() || r.signs == 0 && !(ended && r.loud)) return null;
            // whole numbers to the last digit, or not at all
            x = x.stripTrailingZeros();
            if (x.scale() > 0) x = x.round(new MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros();
            String out = x.toPlainString();
            if (out.length() > 20) return null;
            out = like(all.substring(from), out);
            String text = all.substring(from, from + s.substring(from).stripTrailing().length());
            return new Sum(out, text + (!ended ? sum.indexOf(' ') < 0 ? "=" : " = " : s.startsWith(" =", from + text.length() - 2) ? " " : "") + out, all.length() - from);
        } catch (ArithmeticException | NumberFormatException | IndexOutOfBoundsException e) { return null; } // through zero, or not finished
    }

    /** Every sign as a computer writes it, one for one, so that places stay the same. */
    private static String plain(String s) {
        StringBuilder b = new StringBuilder(s);
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            int d = Math.max(DIGITS.indexOf(c), ARABIC.indexOf(c));
            b.setCharAt(i, d >= 0 ? (char) ('0' + d) : c == '×' || c == '∗' || c == '·' || c == '⋅' ? '*' : c == '÷' || c == '∕' ? '/' : c == '−' || c == '–' ? '-' : c == '٪' ? '%' : c == '٫' ? '.' : c == '٬' ? ',' : c == '\u00a0' || c == '\u202f' ? ' ' : c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return b.toString();
    }
    /** In the digits the sum has. */
    private static String like(String sum, String out) {
        for (String d : new String[] { DIGITS, ARABIC }) if (sum.chars().anyMatch(c -> d.indexOf(c) >= 0)) {
            StringBuilder b = new StringBuilder();
            for (char c : out.toCharArray()) b.append(c == '.' ? '٫' : c == '-' ? c : d.charAt(c - '0'));
            return b.toString();
        }
        return out;
    }

    private static final class Reader {
        private static final BigDecimal PI = new BigDecimal("3.14159265358979323846264338327950288");
        final String s;
        int at, signs;
        /** There is a "!" in it. */
        boolean loud;
        /** The last part was a percentage alone: "200 + 10%" is 220. */
        private boolean percent;
        /** For an angle: it has π in it, or °. */
        private boolean pi, degree;
        Reader(String s) { this.s = s; }
        void space() { while (at < s.length() && s.charAt(at) == ' ') at++; }
        private boolean next(char c) { space(); if (at < s.length() && s.charAt(at) == c) { at++; return true; } return false; }
        /** Of these the one that comes now, or -1. */
        private int peek(String some) { return at < s.length() ? some.indexOf(s.charAt(at)) : -1; }
        BigDecimal plus() {
            BigDecimal x = times();
            for (;;) {
                boolean add = next('+');
                if (!add && !next('-')) return x;
                signs++;
                percent = false;
                BigDecimal y = times();
                if (percent) y = y.multiply(x);
                percent = false;
                x = add ? x.add(y) : x.subtract(y);
            }
        }
        private BigDecimal times() {
            BigDecimal x = power();
            for (;;) {
                // 2π, 3√2 and 2(3+4) need no sign
                boolean none = peek("π√∛(") >= 0 || peek("aclst") >= 0, times = none || next('*');
                if (!times && !next('/')) return x;
                if (!none) signs++;
                BigDecimal y = power();
                percent = false;
                x = times ? x.multiply(y) : x.divide(y, MathContext.DECIMAL128);
            }
        }
        private BigDecimal power() {
            if (next('-')) return power().negate(); // -5² is -25
            BigDecimal x = one();
            space();
            if (s.startsWith("**", at)) at += 2; else if (!next('^')) return x;
            signs++;
            BigDecimal y = power();
            percent = false;
            return power(x, y);
        }
        private static BigDecimal power(BigDecimal x, BigDecimal y) {
            if (Math.abs(y.doubleValue()) > 999) throw new ArithmeticException();
            try { int n = y.intValueExact(); return n >= 0 && x.precision() * n < 400 ? x.pow(n) : x.pow(n, MathContext.DECIMAL128); }
            catch (ArithmeticException e) { return of(Math.pow(x.doubleValue(), y.doubleValue())); }
        }
        /** Without the last places, where a computer's sin(180) is not quite 0. */
        private static BigDecimal of(double d) { return new BigDecimal(d, new MathContext(15)).setScale(15, RoundingMode.HALF_UP); }
        private BigDecimal one() {
            BigDecimal x;
            space();
            Matcher w = WORD.matcher(s).region(at, s.length()), m = NUMBER.matcher(s).region(at, s.length());
            if (w.lookingAt()) { at = w.end(); signs++; x = word(w.group()); }
            else if (next('√')) { signs++; x = word("sqrt"); }
            else if (next('∛')) { signs++; x = of(Math.cbrt(one().doubleValue())); }
            else if (next('π')) { signs++; pi = true; x = PI; }
            else if (peek("(") >= 0) x = bracket();
            else {
                if (!m.lookingAt()) throw new NumberFormatException();
                at = m.end();
                String n = m.group();
                // "1,200" and "1,5": three digits behind each comma are thousands
                if (n.indexOf(',') >= 0) n = THOUSANDS.matcher(n).matches() ? n.replace(",", "") : ONCE.matcher(n).matches() ? n.replace(',', '.') : "";
                x = new BigDecimal(n);
            }
            percent = false;
            for (;;) {
                if (next('%')) { signs++; percent = true; x = x.movePointLeft(2); }
                else if (next('°')) degree = true;
                else if (next('!')) {
                    int n = x.intValueExact();
                    if (n < 0 || n > 200) throw new ArithmeticException();
                    loud = true;
                    for (x = BigDecimal.ONE; n > 1; n--) x = x.multiply(BigDecimal.valueOf(n));
                } else if (peek(UP) >= 0) {
                    StringBuilder n = new StringBuilder();
                    for (int i; (i = peek(UP)) >= 0; at++) n.append(i == 10 ? "-" : "" + i);
                    signs++;
                    x = power(x, new BigDecimal(n.toString()));
                } else return x;
            }
        }
        private BigDecimal bracket() {
            at++;
            BigDecimal x = plus();
            if (!next(')')) throw new NumberFormatException();
            return x;
        }
        /** Angles are degrees as on a pocket calculator, with π in them they are not: sin(30) and sin(π/6) are both 0.5. */
        private BigDecimal word(String w) {
            boolean was = pi;
            pi = degree = false;
            space();
            boolean open = peek("(") >= 0; // sin(30)² is the square of the sine
            BigDecimal in = open ? bracket() : one();
            while (!open && peek("π") >= 0) in = in.multiply(one());
            double x = in.doubleValue(), a = pi && !degree ? x : Math.toRadians(x);
            pi |= was;
            switch (w) {
                case "sqrt": return of(Math.sqrt(x));
                case "log": return of(Math.log10(x));
                case "ln": return of(Math.log(x));
                case "sin": return of(Math.sin(a));
                case "cos": return of(Math.cos(a));
                case "tan": if (Math.abs(Math.cos(a)) < 1e-15) throw new ArithmeticException(); return of(Math.tan(a));
                case "asin": return of(Math.toDegrees(Math.asin(x)));
                case "acos": return of(Math.toDegrees(Math.acos(x)));
                default: return of(Math.toDegrees(Math.atan(x)));
            }
        }
    }
}
