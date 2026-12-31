package dev.nextboard;

import android.content.Context;
import android.icu.text.DateFormatSymbols;
import android.icu.text.DateTimePatternGenerator;
import android.icu.text.SimpleDateFormat;
import android.icu.util.Calendar;
import android.icu.util.TimeZone;
import android.icu.util.ULocale;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The date or the time right before the cursor as the user's other languages write it, a date in the calendar of that language too: "30 Dec 2026" is "۹ دی ۱۴۰۵" and "9/10/1405" is "30 Dec 2026".
 *  Names, signs and calendars are Android's own. Null when there is none, or when it is not sure which day is meant. */
final class Moment {
    /** For the settings: 0 is off, 1 the languages of the keyboard, from 2 on always this one. In the page's order. */
    private static final String[] CHOICE = { "en", "fa", "ar", "de", "es", "fr", "hi", "id", "pt", "ru", "tr", "zh" };
    private static final String BEFORE = "(?<![\\p{L}\\d/.:_-])[\\u200e\\u200f]?", NAME = "(\\p{L}[\\p{L}\\p{M}]+)\\.?", DAY = "(\\d{1,2})(?:st|nd|rd|th|\\.)?";
    private static final Pattern NUMBERS = Pattern.compile(BEFORE + "(\\d{1,4})([-/.])(\\d{1,2})\\2(\\d{1,4})$"),
        DAY_FIRST = Pattern.compile(BEFORE + DAY + " (?:de )?" + NAME + "(?:,? (?:de )?(\\d{4}))?$"),
        MONTH_FIRST = Pattern.compile(BEFORE + NAME + " " + DAY + "(?:,? (\\d{4}))?$"),
        // a time is one by its two dots, or by the word behind it
        TIME = Pattern.compile(BEFORE + "(\\d{1,2})(?::([0-5]\\d))?(?:[ \\u200c]?(\\p{L}[\\p{L}\\p{M}. \\u200c]{0,14}))?$");
    private static final String DIGITS = "۰۱۲۳۴۵۶۷۸۹", ARABIC = "٠١٢٣٤٥٦٧٨٩";

    /** One or two ways to write it, and how much of the text it is. */
    final List<String> texts;
    final int length;
    /** What stands before it. */
    private final String before;
    private Moment(List<String> texts, int length, String before) { this.texts = texts; this.length = length; this.before = before; }

    /** To write the first or the second. In a sentence that goes the other way its numbers would change places: a mark nobody sees keeps them. */
    String text(boolean second) {
        String s = texts.get(second ? texts.size() - 1 : 0);
        int way = way(s);
        return (way == 0 || way(before) != -way ? "" : way > 0 ? "\u200e" : "\u200f") + s;
    }
    /** Of its last letter: 1 to the right, -1 to the left, 0: none in this line. */
    private static int way(String s) {
        for (int i = s.length() - 1; i >= 0 && s.charAt(i) != '\n'; i--) switch (Character.getDirectionality(s.charAt(i))) {
            case Character.DIRECTIONALITY_LEFT_TO_RIGHT: return 1;
            case Character.DIRECTIONALITY_RIGHT_TO_LEFT: case Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC: return -1;
        }
        return 0;
    }

    /** [all]: the user's languages. [only]: always into this one, null for the others of them. */
    static Moment of(CharSequence before, List<ULocale> all, ULocale only, long now) {
        if (before == null || before.length() == 0) return null;
        String end = before.subSequence(Math.max(0, before.length() - 40), before.length()).toString(), s = Sum.plain(end);
        String gap = s.endsWith(" ") ? " " : "";
        s = s.substring(0, s.length() - gap.length());
        Matcher m;
        Set<String> out = new LinkedHashSet<>();
        try {
            if ((m = NUMBERS.matcher(s)).find()) numbers(out, m, end, all, only, now);
            else if ((m = DAY_FIRST.matcher(s)).find() && named(out, m.group(1), m.group(2), m.group(3), all, only, now)) { }
            else if ((m = MONTH_FIRST.matcher(s)).find() && named(out, m.group(2), m.group(1), m.group(3), all, only, now)) { }
            else if ((m = TIME.matcher(s)).find()) time(out, m, end, all, only);
            else return null;
        } catch (IllegalArgumentException e) { return null; } // 31 February
        String was = end.substring(m.start(), s.length()).replaceAll("[\u200e\u200f]", "");
        List<String> two = new ArrayList<>();
        for (String o : out) if (!o.equals(was) && two.size() < 2) two.add(o + gap);
        return two.isEmpty() ? null : new Moment(two, end.length() - m.start(), end.substring(0, m.start()));
    }

    // ---- dates

    private static void numbers(Set<String> out, Matcher m, String end, List<ULocale> all, ULocale only, long now) {
        int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(3)), c = Integer.parseInt(m.group(4));
        boolean yearFirst = m.group(1).length() == 4;
        if (yearFirst == (m.group(4).length() == 4)) return; // 12.10.20 may be anything
        int year = yearFirst ? a : c;
        // which calendar it is, the year tells
        String calendar = null;
        List<ULocale> some = new ArrayList<>(all);
        if (only != null) some.add(only);
        some.add(ULocale.US);
        for (ULocale l : some) if (calendar == null && Math.abs(year - on(l, now).get(Calendar.EXTENDED_YEAR)) <= 120) calendar = calendar(l);
        if (calendar == null) return;
        String is = calendar;
        List<ULocale> to = to(all, only, l -> calendar(l).equals(is), l -> !calendar(l).equals(is) || zero(l) != zero(end.charAt(m.start(1))));
        List<Date> days = new ArrayList<>();
        if (yearFirst) days.add(day(calendar, year, b, c));
        // in some countries the month comes first: when it could be both, one button for each
        else for (int i = 0; i < (m.group(2).equals("/") && calendar.equals("gregorian") ? 2 : 1); i++) try { days.add(i == 0 ? day(calendar, year, b, a) : day(calendar, year, a, b)); } catch (IllegalArgumentException e) { if (i > 0 && days.isEmpty()) throw e; }
        write(out, to, days, true);
    }
    /** False: this is no name of a month in any of these languages. */
    private static boolean named(Set<String> out, String day, String name, String year, List<ULocale> all, ULocale only, long now) {
        int d = Integer.parseInt(day);
        for (ULocale l : all) for (ULocale k : all) {
            ULocale in = l.setKeywordValue("calendar", calendar(k)); // Persian has names for December too
            int month = month(in, name);
            if (month == 0) continue;
            int y = year != null ? Integer.parseInt(year) : 0;
            Date is = null;
            if (year != null) is = day(calendar(in), y, month, d);
            else for (int i = -1; i <= 1; i++) { // the nearest one
                Date t;
                try { t = day(calendar(in), on(in, now).get(Calendar.EXTENDED_YEAR) + i, month, d); } catch (IllegalArgumentException e) { continue; } // 29 February
                if (is == null || Math.abs(t.getTime() - now) < Math.abs(is.getTime() - now)) is = t;
            }
            if (is == null) return true;
            write(out, to(all, only, o -> calendar(o).equals(calendar(in)), o -> !o.equals(in)), List.of(is), year != null);
            return true;
        }
        return false;
    }
    private static int month(ULocale l, String name) {
        DateFormatSymbols s = new DateFormatSymbols(Calendar.getInstance(l), l);
        String is = bare(name);
        for (int where : new int[] { DateFormatSymbols.FORMAT, DateFormatSymbols.STANDALONE }) for (int wide : new int[] { DateFormatSymbols.WIDE, DateFormatSymbols.ABBREVIATED }) {
            String[] all = s.getMonths(where, wide);
            for (int i = 0; i < Math.min(12, all.length); i++) { String m = bare(all[i]); if (m.equals(is) || is.length() > 3 && m.startsWith(is)) return i + 1; }
        }
        return 0;
    }
    /** Small letters, no dots, spaces or signs above. */
    private static String bare(String s) { return s.toLowerCase(java.util.Locale.ROOT).replaceAll("[.\\s\\u00a0\\u202f\\u200c\\u0654]", "").replace('ي', 'ی').replace('ك', 'ک'); }
    private static Date day(String calendar, int year, int month, int day) {
        Calendar c = Calendar.getInstance(TimeZone.GMT_ZONE, ULocale.US.setKeywordValue("calendar", calendar));
        c.clear();
        c.setLenient(false);
        c.set(Calendar.EXTENDED_YEAR, year); c.set(Calendar.MONTH, month - 1); c.set(Calendar.DAY_OF_MONTH, day); c.set(Calendar.HOUR_OF_DAY, 12);
        return c.getTime();
    }
    private static Calendar on(ULocale l, long now) { Calendar c = Calendar.getInstance(TimeZone.GMT_ZONE, l); c.setTimeInMillis(now); return c; }
    /** First with the month's name, then in numbers. */
    private static void write(Set<String> out, List<ULocale> to, List<Date> days, boolean year) {
        for (boolean name : new boolean[] { true, false }) for (ULocale l : to) for (Date d : days) {
            boolean en = l.getLanguage().equals("en"); // not "12/30": who reads it may be from anywhere
            if (name || year) out.add(format(l, en ? name ? year ? "d MMM y" : "d MMM" : "y-MM-dd" : best(l, name ? year ? "yMMMMd" : "MMMMd" : "yMd"), d));
        }
    }

    // ---- times

    private static void time(Set<String> out, Matcher m, String end, List<ULocale> all, ULocale only) {
        int h = Integer.parseInt(m.group(1));
        String word = m.group(3);
        if (h > 23 || word == null && m.group(2) == null) return;
        ULocale in = null;
        if (word != null) {
            if (h == 0 || h > 12) return;
            int hour = -1;
            for (ULocale l : all) if (hour < 0 && (hour = hour(l, h, bare(word))) >= 0) in = l;
            if (hour < 0) return;
            h = hour;
        }
        Date t = new Date((h * 60 + (m.group(2) == null ? 0 : Integer.parseInt(m.group(2)))) * 60_000L);
        ULocale from = in;
        List<ULocale> to = to(all, only, l -> false, l -> from != null ? !l.equals(from) : zero(l) != zero(end.charAt(m.start(1))));
        boolean minutes = m.group(2) != null, sure = word != null || h == 0 || h > 12; // 5:30 alone stays as open as it is
        for (ULocale l : to) {
            boolean fa = l.getLanguage().equals("fa"), half = sure && (fa || l.getLanguage().equals("en") || best(l, "j").replaceAll("'[^']*'", "").indexOf('h') >= 0);
            String twelve = half ? format(l, fa ? minutes ? "h:mm B" : "h B" : best(l, minutes ? "hmm" : "h"), t) : null, full = format(l, best(l, "Hmm"), t);
            if (twelve != null && word != null) out.add(twelve);
            out.add(full);
            if (twelve != null) out.add(twelve);
        }
    }
    /** Of the day, for "5 عصر" or "5 pm". -1: this word says nothing about it. */
    private static int hour(ULocale l, int h, String word) {
        int early = h % 12, late = early + 12;
        if (l.getLanguage().equals("fa")) switch (word) {
            case "صبح": case "بامداد": case "قظ": case "قبلازظهر": return early;
            case "ظهر": return h == 11 ? 11 : late;
            case "عصر": case "بعدازظهر": case "بظ": case "غروب": return late;
            case "شب": return early > 5 ? late : early;
            default: return -1;
        }
        for (int n : new int[] { early, late }) for (String p : new String[] { "a", "B" }) if (bare(format(l, p, new Date(n * 3_600_000L))).equals(word)) return n;
        return -1;
    }

    // ---- languages

    private static String calendar(ULocale l) { return l.getKeywordValue("calendar"); }
    /** Where it goes. The ones [last] is true for come last, they only say it in other words. */
    private static List<ULocale> to(List<ULocale> all, ULocale only, Predicate<ULocale> last, Predicate<ULocale> other) {
        if (only != null && other.test(only)) return List.of(only);
        List<ULocale> to = new ArrayList<>();
        for (int i = 0; i < 2; i++) for (ULocale l : all) if (other.test(l) && last.test(l) == (i == 1)) to.add(l);
        return to;
    }
    /** Its 0, as the ones around it write numbers. */
    private static char zero(char digit) { return DIGITS.indexOf(digit) >= 0 ? '۰' : ARABIC.indexOf(digit) >= 0 ? '٠' : '0'; }
    private static char zero(ULocale l) { return zero(format(l, "H", new Date(0)).charAt(0)); }
    /** Without the calendar: with it Android adds the era to each year. */
    private static String best(ULocale l, String what) { return DateTimePatternGenerator.getInstance(new ULocale(l.getBaseName())).getBestPattern(what); }
    private static String format(ULocale l, String how, Date d) {
        SimpleDateFormat f = new SimpleDateFormat(how, l);
        f.setTimeZone(TimeZone.GMT_ZONE);
        return f.format(d).replace("\u200f", "").replace('\u202f', ' ').replace('\u00a0', ' ');
    }
    /** With the calendar people use where it is spoken. Android knows these calendars, but not who uses them. */
    static ULocale language(String tag) {
        ULocale l = ULocale.addLikelySubtags(ULocale.forLanguageTag(tag.replace('_', '-')));
        String in = l.getCountry();
        return l.setKeywordValue("calendar", in.equals("IR") || in.equals("AF") ? "persian" : in.equals("TH") ? "buddhist" : "gregorian");
    }
    /** The one from the settings, null for those of the keyboard. */
    static ULocale chosen(int n) { return n >= 2 && n < CHOICE.length + 2 ? language(CHOICE[n - 2]) : null; }
    /** Of the keyboard, each once. */
    static List<ULocale> languages(Context c) {
        List<ULocale> all = new ArrayList<>();
        Set<String> had = new LinkedHashSet<>();
        InputMethodManager m = c.getSystemService(InputMethodManager.class);
        // asked for "the one of now" Android gives the keyboard itself nothing
        for (InputMethodInfo i : m.getEnabledInputMethodList()) if (i.getPackageName().equals(c.getPackageName())) for (InputMethodSubtype s : m.getEnabledInputMethodSubtypeList(i, true)) {
            String tag = s.getLanguageTag().isEmpty() ? s.getLocale() : s.getLanguageTag();
            if (!"keyboard".equals(s.getMode()) || tag.isEmpty()) continue;
            ULocale l = language(tag);
            if (had.add(l.getLanguage())) all.add(l);
        }
        return all;
    }
}
