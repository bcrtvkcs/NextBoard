package dev.nextboard;

import java.util.List;
import java.util.Random;

/** Cards and editor parts with texts that are hard to draw. Run by test/texts.sh */
public final class Texts {
    static String many(String s, int n) { return s.repeat(n); }
    public static void main(String[] a) {
        StringBuilder odd = new StringBuilder();
        Random r = new Random(1);
        int[] some = { 0x202e, 0x202c, 0x200f, 0x301, 0x489, 0x1F468, 0x200d, 0x1F469, 0xfe0f, 0x0a, 0x20, 0x41, 0x6cc, 0x200c, 0x2028, 0x1b, 0xfdfd };
        for (int i = 0; i < 300_000; i++) odd.appendCodePoint(some[r.nextInt(some.length)]);
        String[] all = { "", "a", "one two\nthree", many("Hello from a chat, line after line\n", 40_000), many("x", 1_000_000), "z" + many("\u0301\u0489\u0336", 100_000),
            many("\ud83d\udc68\u200d\ud83d\udc69\u200d", 60_000), many("\n", 200_000), many("\u202e\u202c", 100_000), many("\ud83d\ude00", 200_000), odd.toString(), many("سلام دنیا ", 50_000), "\ud83d" + many("\ude00", 5000) };
        for (String s : all) {
            long t = System.nanoTime();
            List<String> p = Editor.split(s);
            String h = Clips.head(s.substring(0, Math.min(600, s.length())));
            long ms = (System.nanoTime() - t) / 1_000_000;
            check(String.join("", p).equals(s), "text changed");
            for (String x : p) check(x.length() <= 3000, "part of " + x.length());
            for (int i = 1; i < p.size(); i++) check(!(Character.isLowSurrogate(p.get(i).charAt(0)) && Character.isHighSurrogate(p.get(i - 1).charAt(p.get(i - 1).length() - 1))), "cut through a character");
            check(h.length() <= 162 && h.chars().filter(c -> c == '\n').count() < 4 && h.indexOf('\u202e') < 0, "head: " + h.length());
            check(ms < 500, "took " + ms + " ms");
            System.out.println(s.length() + " characters: " + p.size() + " parts, card of " + h.length() + ", " + ms + " ms");
        }
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZ abcdefghijklmnopqrstuvwxyz 0123456789";
        for (String[] s : Groups.STYLES) {
            String now = Styles.make(s, abc), plain = java.text.Normalizer.normalize(now.replace("\ufe0e", ""), java.text.Normalizer.Form.NFKC);
            if (s[1].equals("=")) check(s[2].split(" ").length == 62, s[0] + " has " + s[2].split(" ").length);
            if (s[1].equals("=") && now.codePointAt(0) >= 0x1d400 && now.codePointAt(0) < 0x1d800) check(plain.equals(abc), s[0] + ": " + plain);
            boolean persian = "ـءگ﴿".contains(s[1]);
            check(now.equals(abc) == persian, s[0] + (persian ? " changes Latin" : " changes nothing"));
            if (persian) check(!Styles.make(s, "سلام نیکی").equals("سلام نیکی"), s[0] + " changes no Persian");
            for (String x : new String[] { "", "a", "👨‍👩‍👧 é e\u0301", "\ud835", "سلام دنیا" }) Styles.make(s, x);
        }
        check(make("Script", "Hi 5").equals("𝓗𝓲 5"), "script"); check(make("Thin script", "Be").equals("ℬℯ"), "letters Unicode had before");
        check(make("Upside down", "hi!").equals("¡ᴉɥ"), "upside down"); check(make("Underlined", "e\u0301a").equals("e\u0301\u0332a\u0332"), "underlined: " + make("Underlined", "e\u0301a"));
        check(make("Calligraphic", "کوه پری می‌رود زیبا").equals("ڪوہ پرے مے‌رود زیبا"), "calligraphic: " + make("Calligraphic", "کوه پری می‌رود زیبا"));
        check(make("Hearts between", "سلام Hi").equals("سـ♡ـلـ♡ـام Hi"), "hearts between: " + make("Hearts between", "سلام Hi")); check(make("Apart", "گل").equals("گ\u200cل"), "apart");
        check(make("Diamonds above", "پری a").equals("پ\u06ebر\u06ebی\u06eb a"), "diamonds"); check(make("Ornate brackets", "سلام").equals("﴿ سلام ﴾") && make("Ornate brackets", "Hi").equals("Hi"), "ornate brackets");
        check(make("Upside down", "سلام").equals("سلام") && make("Slashed", "سلام").equals("سلام") && make("Waves behind", "Hi").equals("Hi ࿐"), "what does not fit stays away");
        check(make("Stretched far", "سلام دنیا").equals("ســـلـــام دنـــیـــا"), "stretched: " + make("Stretched far", "سلام دنیا"));
        check(make("Old letters", "سلام، نان Hi").equals("ܢܚܠߊ\u200cܩܢ، ܝ\u0307ߊ\u200cߎ\u07ed Hi"), "old letters: " + make("Old letters", "سلام، نان Hi"));
        check(make("Without dots", "جن نَه نـ ح").equals("حں ٮَه ٮـ ح"), "without dots: " + make("Without dots", "جن نَه نـ ح"));
        for (String[] s : new String[][] { { " a  b \r\n\n\n c\u00a0d\t", "a b\n c d" }, { "می‌روم", "می‌روم" }, { "if x:\n    y", "if x:\n    y" }, { "\u200b\n ", "" }, { "\ufeffa\u200fb", "ab" } }) check(Clips.same(s[0]).equals(s[1]), "same: " + Clips.same(s[0]));
        for (String s : all) { long t = System.nanoTime(); Clips.same(s); check((System.nanoTime() - t) / 1_000_000 < 500, "same takes long"); }
        // no letter forgotten
        for (String s : new String[] { "Old letters", "Cuneiform", "Avestan" }) check(make(s, "ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی آأإؤئةۀيك").codePoints().noneMatch(c -> c >= 0x620 && c < 0x700), s + ": " + make(s, "ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی آأإؤئةۀيك")); check(make("Spaced", "abc").equals("a b c"), "spaced");
        System.out.println("good");
    }
    static String make(String name, String text) { for (String[] s : Groups.STYLES) if (s[0].equals(name)) return Styles.make(s, text); return null; }
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}
