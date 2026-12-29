package dev.nextboard;

import java.util.stream.Collectors;

/** Links, numbers and email addresses out of a text. Run by test/texts.sh */
public final class Finds {
    private static int bad;
    static void is(String text, String want) {
        String got = Parts.of(text).stream().map(p -> "?LNM".charAt(p.kind) + p.text).sorted().collect(Collectors.joining(" | "));
        if (!got.equals(want)) { bad++; System.out.println("BAD  " + text + "\n  is   " + got + "\n  not  " + want); }
    }
    public static void main(String[] a) {
        is("see https://example.com/a?b=1&c=2, or t.me/nextboard.", "Lhttps://example.com/a?b=1&c=2 | Lt.me/nextboard");
        is("(https://en.wikipedia.org/wiki/Gate_(film)) and [http://a.io]", "Lhttp://a.io | Lhttps://en.wikipedia.org/wiki/Gate_(film)");
        is("اینجا https://fa.wikipedia.org/wiki/ایران؟ بله", "Lhttps://fa.wikipedia.org/wiki/ایران");
        is("www.google.com و github.com/a/b را ببین", "Lgithub.com/a/b | Lwww.google.com");
        is("open README.md, main.rs and build.sh. Then go.Now", "");
        is("mail me: a.b+c@mail.example.org or x@y", "Ma.b+c@mail.example.org");
        is("https://shop.com/item/123456789", "Lhttps://shop.com/item/123456789");
        is("your code is 482913, valid 10 minutes", "N482913");
        is("کد شما ۴۸۲۹۱۳ است", "N۴۸۲۹۱۳");
        is("call +98 912 345 6789 or 0912-345-6789 or 09123456789 12 times", "N+98 912 345 6789 | N0912-345-6789 | N09123456789");
        is("card 6037 9912 3456 7890, (021) 8888 1234", "N(021) 8888 1234 | N6037 9912 3456 7890");
        is("IBAN DE89 3704 0044 0532 0130 00 and IR820540102680020817909002", "NDE89 3704 0044 0532 0130 00 | NIR820540102680020817909002");
        is("1,250,000 تومان، 12.50 €", "N1,250,000 | N12.50");
        is("at 18:30, 3 of 12, v1.2.3, a1b2c3d4, 0x1234, x86_64", "");
        is("192.168.1.10 on 2026-12-29", "N192.168.1.10 | N2026-12-29");
        is("5555 5555", "N5555 | N5555".substring(0, 5));
        is("(https://github.com/jasonwu1994/Gboard-patches)", "Lhttps://github.com/jasonwu1994/Gboard-patches");
        is("[Gboard patches](https://github.com/jasonwu1994/Gboard-patches)", "Lhttps://github.com/jasonwu1994/Gboard-patches");
        is("[https://a.com/x](https://a.com/x)", "Lhttps://a.com/x");
        is("(https://a.com/x),(https://b.com/y)", "Lhttps://a.com/x | Lhttps://b.com/y");
        is("{https://a.com/x} **https://b.com/y** `https://c.com/z` <https://d.com/w>", "Lhttps://a.com/x | Lhttps://b.com/y | Lhttps://c.com/z | Lhttps://d.com/w");
        is("https://a.com/b(c)d(e)", "Lhttps://a.com/b(c)d(e)");
        is("your code (482913), or (0912) 345 6789, [7788], (021)88881234", "N(021)88881234 | N(0912) 345 6789 | N482913 | N7788");
        is("https://a.com/x,https://b.com/y and https://web.archive.org/web/2020/https://c.com/z", "Lhttps://a.com/x | Lhttps://b.com/y | Lhttps://web.archive.org/web/2020/https://c.com/z");
        is("https://a.com/x?ids=(1),2&u=https://b.com/y", "Lhttps://a.com/x?ids=(1),2&u=https://b.com/y");
        is("(+98 912 345 6789) (a@b.co)", "Ma@b.co | N+98 912 345 6789");
        is("", "");
        String log = "12345678 http://a.com/x a@b.co ".repeat(20_000), hard = "1-".repeat(50_000), dots = "a.".repeat(50_000), at = "a@".repeat(50_000), open = "((((".repeat(25_000);
        for (String s : new String[] { log, hard, dots, at, open, "9".repeat(100_000), "1 23 ".repeat(20_000), "AB12 ".repeat(20_000), "https://" + "(".repeat(99_000), "https://a.com/" + ")".repeat(80_000), "https://a.b/),".repeat(7_000), "[a](https://a.b/c)".repeat(5_000) }) {
            long t = System.nanoTime();
            int n = Parts.of(s).size();
            long ms = (System.nanoTime() - t) / 1_000_000;
            if (ms > 1500) { bad++; System.out.println("BAD  " + s.substring(0, 12) + " takes " + ms + " ms, " + n); }
        }
        if (bad > 0) System.exit(1);
        System.out.println("good finds");
    }
}
