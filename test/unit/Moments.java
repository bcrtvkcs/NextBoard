package dev.nextboard;

import android.icu.util.ULocale;
import java.util.ArrayList;
import java.util.List;

/** Dates and times before the cursor in the user's other languages, and what only looks like one. Run by test/texts.sh */
public final class Moments {
    private static int bad;
    private static final long NOW = 1_798_600_000_000L; // 30 December 2026
    private static List<ULocale> all;
    private static ULocale only;
    static void with(String... l) { all = new ArrayList<>(); for (String s : l) all.add(Moment.language(s)); only = null; }
    static void is(String text, String want) {
        Moment m = Moment.of(text, all, only, NOW);
        String got = m == null ? "" : String.join(" | ", m.texts);
        if (!got.equals(want)) { bad++; System.out.println("BAD  " + text + "\n  is   " + got + "\n  not  " + want); }
    }
    static void left(String text, String want) {
        Moment m = Moment.of(text, all, only, NOW);
        String got = m == null ? "nothing" : text.substring(0, text.length() - m.length) + "[" + m.text(false).replace("\u200e", "L:").replace("\u200f", "R:") + "]";
        if (!got.equals(want)) { bad++; System.out.println("BAD  " + text + "\n  becomes " + got + "\n  not     " + want); }
    }
    public static void main(String[] a) {
        with("en-US", "fa");
        is("30 Dec 2026", "۹ دی ۱۴۰۵ | ۱۴۰۵/۱۰/۹");
        is("9/10/1405", "30 Dec 2026 | ۹ دی ۱۴۰۵");
        is("۹/۱۰/۱۴۰۵", "30 Dec 2026 | 2026-12-30"); is("1405/10/9", "30 Dec 2026 | ۹ دی ۱۴۰۵"); is("۱۴۰۵/۱۰/۰۹", "30 Dec 2026 | 2026-12-30");
        is("۹ دی ۱۴۰۵", "30 Dec 2026 | 2026-12-30"); is("9 دي 1405", "30 Dec 2026 | 2026-12-30");
        for (String s : new String[] { "December 30, 2026", "Dec 30 2026", "30th december 2026", "2026-12-30", "30/12/2026", "12/30/2026", "30.12.2026" }) is(s, "۹ دی ۱۴۰۵ | ۱۴۰۵/۱۰/۹");
        // the day or the month first: both, and once when it is the same
        is("5/6/2026", "۱۵ خرداد ۱۴۰۵ | ۱۶ اردیبهشت ۱۴۰۵"); is("5/5/2026", "۱۵ اردیبهشت ۱۴۰۵ | ۱۴۰۵/۲/۱۵");
        // the year when nobody says it is the nearest
        is("30 Dec", "۹ دی"); is("5 Jan", "۱۵ دی"); is("۹ دی", "30 Dec"); is("Sept 5", "۱۴ شهریور"); is("29 Feb 2028", "۱۰ اسفند ۱۴۰۶ | ۱۴۰۶/۱۲/۱۰");
        is("۳۰ دسامبر ۲۰۲۶", "۹ دی ۱۴۰۵ | 30 Dec 2026"); is("۳۰ اسفند ۱۴۰۳", "20 Mar 2025 | 2025-03-20");
        // times
        is("5:30 PM", "۵:۳۰ عصر | ۱۷:۳۰"); is("5:30pm", "۵:۳۰ عصر | ۱۷:۳۰"); is("5:30 a.m.", "۵:۳۰ صبح | ۵:۳۰"); is("5 pm", "۵ عصر | ۱۷:۰۰"); is("12:05 am", "۱۲:۰۵ نیمه‌شب | ۰:۰۵"); is("12 pm", "۱۲ ظهر | ۱۲:۰۰");
        is("17:30", "۱۷:۳۰ | ۵:۳۰ عصر"); is("5:30", "۵:۳۰"); is("۱۷:۳۰", "17:30 | 5:30 PM"); is("۵:۳۰", "05:30");
        is("۵:۳۰ عصر", "5:30 PM | 17:30"); is("۹ شب", "9 PM | 21:00"); is("۱ شب", "1 AM | 01:00"); is("۱۲ شب", "12 AM | 00:00"); is("۲ بعدازظهر", "2 PM | 14:00"); is("۲ بعد از ظهر", "2 PM | 14:00"); is("۷:۱۵ صبح", "7:15 AM | 07:15"); is("۵ ب.ظ", "5 PM | 17:00"); is("۱ ظهر", "1 PM | 13:00");
        // the rest of the text stays
        left("see you on 30 Dec 2026", "see you on [R:۹ دی ۱۴۰۵]"); left("at 5:30 PM ", "at [R:۵:۳۰ عصر ]"); left("تا ۹ دی ۱۴۰۵", "تا [L:30 Dec 2026]"); left("ساعت ۵:۳۰ عصر", "ساعت [L:5:30 PM]");
        // and back, without leaving marks; none where the way is the same or it is only numbers
        left("on \u200f۹ دی ۱۴۰۵", "on [30 Dec 2026]"); left("تا 30 Dec 2026", "تا [۹ دی ۱۴۰۵]"); left("at 5:30", "at [۵:۳۰]"); left("on\n30 Dec 2026", "on\n[۹ دی ۱۴۰۵]"); left("30 Dec 2026", "[۹ دی ۱۴۰۵]");
        // no date and no time
        for (String s : new String[] { "", " ", "hello", "2026", "5", "31/2/2026", "31 Feb 2026", "30 کتاب", "12.10.20", "192.168.1.10", "v1.2.2026", "25:10", "5:70", "1:30:05", "16:9", "0912 345 6789", "13 pm", "5 is", "5:30 is", "1/2/3000", "30 Dec 2026.", "a5:30", "99 Dec", "12*8", "۵ تا", "下午5:30" }) is(s, "");
        with("en-GB", "de"); // the same calendar and digits: only names and am and pm differ
        is("30 December 2026", "30. Dezember 2026 | 30.12.2026"); is("30. Dez. 2026", "30 Dec 2026 | 2026-12-30"); is("5:30 pm", "17:30"); is("30/12/2026", ""); is("17:30", "");
        with("en-US", "ar"); is("30 Dec 2026", "٣٠ ديسمبر ٢٠٢٦ | ٣٠/١٢/٢٠٢٦"); is("5:30 PM", "٥:٣٠ م | ١٧:٣٠"); is("٥:٣٠ م", "5:30 PM | 17:30"); is("30/12/2026", "٣٠ ديسمبر ٢٠٢٦ | ٣٠/١٢/٢٠٢٦");
        with("en-US", "fa", "de"); is("30 Dec 2026", "۹ دی ۱۴۰۵ | 30. Dezember 2026");
        only = Moment.chosen(5); is("30 Dec 2026", "30. Dezember 2026 | 30.12.2026"); is("۹ دی ۱۴۰۵", "30. Dezember 2026 | 30.12.2026"); is("30. Dezember 2026", "۹ دی ۱۴۰۵ | 30 Dec 2026");
        with("en-US"); is("30 Dec 2026", ""); is("5:30 PM", ""); only = Moment.chosen(3); is("30 Dec 2026", "۹ دی ۱۴۰۵ | ۱۴۰۵/۱۰/۹");
        with("es", "en-US"); is("30 de diciembre de 2026", "30 Dec 2026 | 2026-12-30"); is("30 Dec 2026", "30 de diciembre de 2026 | 30/12/2026");
        for (int i = 2; i < 14; i++) { with("en-US"); only = Moment.chosen(i); Moment d = Moment.of("30 Dec 2026", all, only, NOW), t = Moment.of("5:30 PM", all, only, NOW); System.out.println(only + ": " + (d == null ? "" : d.texts) + (t == null ? "" : t.texts)); }
        with("en-US", "fa");
        long t = System.nanoTime(); for (int i = 0; i < 50; i++) Moment.of("30 Dec 2026", all, only, NOW); System.out.println("a date takes " + (System.nanoTime() - t) / 50_000 + " µs");
        t = System.nanoTime(); for (int i = 0; i < 2000; i++) Moment.of("some words that are no date at all, 12", all, only, NOW); System.out.println("other text " + (System.nanoTime() - t) / 2_000_000 + " µs");
        if (bad > 0) System.exit(1);
        System.out.println("good dates and times");
    }
}
