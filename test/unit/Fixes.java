package dev.nextboard;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Texts copied out of a terminal, what is taken of an AI's answer, and the way through the versions. Run by test/texts.sh with this folder as its argument. */
public final class Fixes {
    private static int bad;
    static void is(String what, Object got, Object want) { if (!got.equals(want)) { bad++; System.out.println("BAD  " + what + "\n  is   " + got + "\n  not  " + want); } }
    /** As a terminal of this width shows it: two spaces in front, broken between words, what goes on in a list further in, some lines filled up. */
    static String shown(String s, int width, String front) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (String l : s.split("\n", -1)) {
            String in = l.matches("(?s)\\d+\\. .*") ? "   " : "", line = front;
            boolean some = false;
            for (String w : l.split(" ")) {
                if (some && line.length() + 1 + w.length() > width) { b.append(line).append(n++ % 2 == 0 ? " ".repeat(width - line.length()) : "").append('\n'); line = front + in; some = false; }
                line += (some ? " " : "") + w;
                some = true;
                while (line.length() > width) { b.append(line, 0, width).append('\n'); line = front + in + line.substring(width); }
            }
            b.append(line).append('\n');
        }
        return b.toString();
    }
    public static void main(String[] a) throws Exception {
        String command = "su -c 'G=com.example.keyboard; D=/data/data/$G/files; { echo \"root: $(magisk -v 2>/dev/null; ls -d /data/adb/ksu 2>/dev/null)\"; ls /data/adb/modules | grep -iE \"zyg|hide\"; sleep 5; ls -l $D/tries; } 2>&1 | cat > /sdcard/Download/log.txt'";
        String list = "1. Save the file in your Download folder.\n2. In Termux, run: su -c 'sh /sdcard/Download/info.sh'\n3. Open any APK when it asks, and stay on the install window for 20 seconds without tapping Install.\n4. Do a full reboot.";
        String words = "Thanks. The useful lines are higher up in the log. Please run these two in the same root window:\n\n1. grep -v socks5 /data/adb/daemon.log | tail -n 15\n\nLook for the line proxy #1 and put that address and port into the next one. If it prints nothing and just waits, that means it connected.";
        String persian = "سلام، لطفاً این دو دستور را در همان پنجرهٔ ترموکس اجرا کنید و از هر دو عکس بفرستید. اگر دومی چیزی ننوشت و فقط منتظر ماند، یعنی وصل شده است و می‌توانید آن را ببندید.";
        String link = "Look at https://example.com/" + "a-very-long-path/".repeat(9) + "end.html for more.";
        for (int width : new int[] { 44, 60, 78, 100 }) for (String front : new String[] { "", "  ", "  \u258e " }) {
            String at = " at " + width + " after [" + front + "]";
            is("a command" + at, Tidy.of(shown(command, width, front)), command);
            is("a list" + at, Tidy.of(shown(list, width, front)), list);
            is("words" + at, Tidy.of(shown(words, width, front)), words);
            is("Persian" + at, Tidy.of(shown(persian, width, front)), persian);
            if (!front.contains("\u258e")) is("a long link" + at, Tidy.of(shown(link, width, front)), link);
        }
        // who copies begins at the first letter
        is("less in front of the first line", Tidy.of(shown(list, 60, "  ").substring(2)), list);
        // cut off with three dots: two lines are two
        String cut = "su -c 'mv /data/adb/post-fs-data.d/99-x.sh /data/adb/off/post…\nsu -c 'mv /data/adb/service.d/99-x.sh /data/adb/off/service.sh…";
        is("cut off", Tidy.of("  " + cut.replace("\n", "\n  ")), cut);
        // code keeps its lines and how far they are in
        String code = "def f(x):\n    if x > 1:\n        return x\n\n    return 0";
        is("code", Tidy.of(code), code);
        is("code from a terminal", Tidy.of("  " + code.replace("\n", "   \n  ").replace("\n  \n", "\n\n\n") + "\n\n"), code);
        for (String s : new String[] { "", " ", "hi\nhow are you\nfine", "for a in *; do\n  echo $a\ndone", "- name: x\n  value: y", "x = {\n  y\n}" }) is("left alone", Tidy.of(s).isEmpty() ? s : Tidy.of(s), s);
        // our own code, which no terminal broke
        int lines = 0, less = 0;
        try (Stream<Path> all = Files.walk(new File(a[0]).toPath())) {
            for (Path p : all.filter(x -> x.toString().endsWith(".java") || x.toString().endsWith(".sh")).collect(Collectors.toList())) {
                String s = new String(Files.readAllBytes(p)), t = Tidy.of(s);
                is("all letters of " + p, Tidy.bare(t), Tidy.bare(s));
                lines += s.split("\n+").length; less += s.split("\n+").length - t.split("\n+").length;
            }
        }
        if (less > 3) { bad++; System.out.println("BAD  " + less + " of " + lines + " lines of code joined"); }

        // what models put around an answer
        String was = "i has two file in /sdcard/Download and 35 more";
        for (String s : new String[] { "I have two files.", "\nI have two files.\n", "<think>hm\nwell</think>\n\nI have two files.", "<text>\nI have two files.\n</text>", "```\nI have two files.\n```", "```text\nI have two files.\n```" })
            is("only the text of " + s, plain(s, "i has two file", false), "I have two files.");
        is("own fences stay", plain("```\nls\n```", "```\nls\n```", false), "```\nls\n```");
        is("nothing", plain(" ", was, false), "refused"); is("a talk", plain("Sure! Here is the corrected version of your text. ".repeat(4), was, false), "refused"); is("much is gone", plain("Files.", was + was, false), "refused");
        is("cleaner may be longer", plain("I have two files in /sdcard/Download.\n\nThere are 3 more of them somewhere else.", was, true).startsWith("I have"), true);
        is("nothing is gone", Ai.gone(was, "I have two files in /sdcard/Download and 35 more.").toString(), "[]");
        is("a path is", Ai.gone(was, "I have two files in Download and 35 more.").toString(), "[/sdcard/Download]");
        is("a number is", Ai.gone(was, "I have two files in /sdcard/Download and more.").toString(), "[35]");
        is("joined again it is there", Ai.gone("see https://example.com/lo\nng/way ok", "See https://example.com/long/way, ok").toString(), "[]");
        for (String s : new String[] { "https://api.groq.com/openai/v1", "http://127.0.0.1:8080/v1" }) is(s, Ai.safe(s), true);
        for (String s : new String[] { "http://example.com/v1", "https://", "https://a@b.c/v1", "ftp://x", "http://127.0.0.1.example.com/v1" }) is(s, Ai.safe(s), false);

        // versions
        File f = File.createTempFile("versions", "", new File("/data/local/tmp").canWrite() ? new File("/data/local/tmp") : new File(a[1]));
        f.delete();
        Versions v = new Versions(f);
        Versions.Text t = v.of("helo world, how are you", true);
        v.add(t, "Hello world, how are you?", Versions.FIX);
        v.add(t, "Hello world. How are you?", Versions.CLEANER);
        is("found by an older one", v.find("Hello world, how are you?") == t && t.at == 1, true);
        is("one more goes to the end", v.add(t, "Hello, world!", Versions.FIX) == t.all.get(3) && t.at == 3 && t.all.size() == 4, true);
        is("what the user changed is one too", v.of("Hello, world! Bye", true) == t && t.now().how == Versions.YOURS, true);
        is("another text is another", v.of("Something else altogether", true) == t, false);
        v.of("a secret one nobody keeps", false);
        v.save();
        Versions w = new Versions(f);
        is("still there after a new start", w.find("helo world, how are you").all.size() + " " + w.find("Hello, world! Bye").at, "5 4");
        is("not what was private", w.find("a secret one nobody keeps") == null && !new String(Files.readAllBytes(f.toPath())).contains("nobody"), true);
        for (int i = 0; i < 40; i++) v.add(t, "number " + i, Versions.TIDY);
        is("not more than thirty, the original stays", t.all.size() + t.all.get(0).text + t.now().text, "30helo world, how are younumber 39");
        f.delete();
        System.out.println(bad == 0 ? "good fixes, " + less + " of " + lines + " lines of code joined" : bad + " bad");
        System.exit(bad == 0 ? 0 : 1);
    }
    static String plain(String s, String was, boolean cleaner) { try { return Ai.plain(s, was, cleaner); } catch (Ai.No e) { return "refused"; } }
}
