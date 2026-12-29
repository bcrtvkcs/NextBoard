package dev.nextboard;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What one may want out of a longer text without the rest of it: links, email addresses, and numbers like a phone's, a card's or a code. */
final class Parts {
    static final int LINK = 1, NUMBER = 2, MAIL = 3;
    /** How much of a text is looked at, and the most that is kept of one: a log may have thousands of numbers. */
    static final int FAR = 100_000, MOST = 200;
    private static final String D = "[0-9۰-۹٠-٩]",
        // not into the next link: [name](link), (link),(link) and link,link
        END = "(?:(?!\\]\\(|\\),[(\\[]|[,;|)\\]}]{1,3}https?://)[^\\s<>`\"«»“”؟،؛、。，])";
    // Android's \w and \b know all letters, so what is meant is written out
    private static final Pattern MAILS = Pattern.compile("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]{1,63}(?:\\.[A-Za-z0-9-]{1,63})+"),
        // without http only names that are surely an address: "read.me" and "main.rs" are files
        LINKS = Pattern.compile("(?i:https?://|www\\.)" + END + "{2,2000}|(?<![A-Za-z0-9@._/-])(?:[A-Za-z0-9-]{1,63}\\.){1,4}(?i:com|org|net|edu|gov|io|me|ir|app|dev|gg|be|ly|co|ai|to|tv|ru|de|uk|fr|es|it|tr|in|br|xyz|info|shop|site|online)(?![A-Za-z0-9._@-])(?:/" + END + "{0,2000})?"),
        // an IBAN; then groups with a space between, as cards and phone numbers have them; then one run, with signs inside
        NUMBERS = Pattern.compile("(?<![A-Za-z0-9])[A-Z]{2}" + D + "{2}(?: ?" + D + "{4}){3,7}(?: ?" + D + "{1,4})?(?![A-Za-z0-9])"
            + "|(?<![\\p{L}0-9_.])(?:[+(]{1,2})?" + D + "{1,4}\\)?(?:[ -]" + D + "{2,4}){2,7}(?![\\p{L}0-9_])"
            + "|(?<![\\p{L}0-9_.])[+(]{0,2}" + D + "+(?:[-.,/)(٬٫]{1,2}" + D + "+)*(?![\\p{L}0-9_])");

    final int kind;
    final String text;
    private Parts(int kind, String text) { this.kind = kind; this.text = text; }

    static List<Parts> of(String s) {
        if (s.length() > FAR) s = s.substring(0, FAR);
        List<Parts> all = new ArrayList<>();
        // what is found is taken out: the numbers in a link are no numbers
        StringBuilder left = new StringBuilder(s);
        find(all, left, MAILS, MAIL);
        find(all, left, LINKS, LINK);
        find(all, left, NUMBERS, NUMBER);
        return all;
    }
    private static void find(List<Parts> all, StringBuilder left, Pattern p, int kind) {
        Set<String> had = new LinkedHashSet<>();
        Matcher m = p.matcher(left.toString());
        while (m.find()) {
            String s = kind == LINK ? trim(m.group()) : kind == NUMBER ? bare(m.group()) : m.group();
            for (int i = m.start(); i < m.end(); i++) left.setCharAt(i, ' ');
            if (kind == NUMBER && s.chars().filter(Character::isDigit).count() < 4) continue;
            if (had.size() < MOST) had.add(s);
        }
        for (String s : had) all.add(new Parts(kind, s));
    }
    /** A link ends where a bracket closes that was opened before it, as in (link) and [name](link), and without the end of the sentence. */
    private static String trim(String s) {
        int[] open = new int[3];
        int end = s.length();
        for (int i = 0; i < end; i++) {
            int in = "([{".indexOf(s.charAt(i)), out = ")]}".indexOf(s.charAt(i));
            if (in >= 0) open[in]++;
            else if (out >= 0 && open[out] > 0) open[out]--;
            else if (out >= 0 && (i + 1 == end || !Character.isLetterOrDigit(s.charAt(i + 1)))) end = i;
        }
        while (end > 1 && ".,;:!?'*_…".indexOf(s.charAt(end - 1)) >= 0) end--;
        return s.substring(0, end);
    }
    /** (482913) is a number in brackets, (021) 8888 is not. */
    private static String bare(String s) {
        return s.startsWith("(") && s.indexOf(')') < 0 ? s.replaceFirst("^\\(+", "") : s;
    }
}
