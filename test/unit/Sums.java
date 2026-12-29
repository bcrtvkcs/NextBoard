package dev.nextboard;

/** Sums before the cursor, and what only looks like one. Run by test/texts.sh */
public final class Sums {
    private static int bad;
    static void is(String text, String result) {
        Sum s = Sum.of(text);
        String r = s == null ? null : s.result;
        if (!java.util.Objects.equals(r, result)) { bad++; System.out.println("BAD  " + text + " is " + r + " and not " + result); }
    }
    static void whole(String text, String want) {
        Sum s = Sum.of(text);
        if (s == null || !s.whole.equals(want)) { bad++; System.out.println("BAD  " + text + " is " + (s == null ? null : s.whole) + " and not " + want); }
    }
    public static void main(String[] a) {
        is("12*8", "96"); is("I pay 12 * 8", "96"); is("12×8=", "96"); is("2+3*4", "14"); is("(2+3)*4", "20"); is("10/4=", "2.5"); is("5/6", "0.833333333333"); is("10÷4", "2.5"); is("۱۰/۴", "۲٫۵"); is("echo 5/6", "0.833333333333"); is("cd a/5/6", null); is("10 / 4", "2.5"); is("100-30", "70"); is("1/3=", "0.333333333333");
        is("0.1+0.2", "0.3"); is("-5+2", "-3"); is("5*-2", "-10"); is("2^10", "1024"); is("2^0.5", "1.41421356237"); is("2^3^2", "512"); is("1,200*3", "3600"); is("1,5*2", "3"); is("1,234,567+1", "1234568"); is(".5*4", "2");
        is("200+10%", "220"); is("200-10%", "180"); is("200*10%", "20"); is("50%", "0.5"); is("80%*50", "40"); is("(100+20)*10%", "12"); is("100+20*10%", "102");
        is("۱۲*۸", "۹۶"); is("۱۰÷۴=", "۲٫۵"); is("قیمت ۱٬۲۰۰×۳", "۳۶۰۰"); is("٣+٤", "٧"); is("۵−۹", "-۴"); is("100000*100000", "10000000000"); is("999999999999*999", "998999999999001"); is("2^60", "1152921504606846976"); is("1/3*3", "1"); is("2^-1", "0.5"); is("4^0.5", "2"); is("2^100", null);
        is("√16", "4"); is("√(3²+4²)", "5"); is("3√8=", "8.48528137424"); is("∛27", "3"); is("√√16", "2"); is("√2*√2", "2"); is("√10*√10", "10"); is("sqrt(2)", "1.41421356237"); is("√9+16", "19"); is("√-4", null); is("√(1-2)", null);
        is("π", "3.14159265359"); is("2π", "6.28318530718"); is("2π*5", "31.4159265359"); is("π5²", null); is("π*5²", "78.5398163397"); is("5²", "25"); is("2³+1", "9"); is("2⁻¹", "0.5"); is("2¹⁰", "1024"); is("-5²", "-25"); is("-5^2", "-25"); is("(-5)^2", "25"); is("2^-3", "0.125"); is("2**10", "1024");
        is("12x8", "96"); is("12 X 8", "96"); is("3÷4×8", "6"); is("6⋅7", "42"); is("2(3+4)", "14"); is("(1+2)(3+4)", "21"); is("0x10", null); is("0x10+5", null); is("fox 5+5", "10"); is("max 5", null); is("3x", null); is("x²", null); is("2πr²", null);
        is("5!=", "120"); is("I am 5!", null); is("5!/3!", "20"); is("20!=", "2432902008176640000"); is("30!=", null); is("100!/98!", "9900"); is("2.5!=", null); is("wow!!!", null); is("yes! 5+5", "10");
        is("sin(30)", "0.5"); is("Sin 30", "0.5"); is("sin(π/6)", "0.5"); is("sin(30°)", "0.5"); is("sin 2π", "0"); is("cos(60)+1", "1.5"); is("cos(90)", "0"); is("tan(45)", "1"); is("tan(90)", null); is("asin(0.5)", "30"); is("acos(2)", null); is("log(1000)", "3"); is("ln(1)", "0"); is("ln(0)", null); is("2sin(30)", "1"); is("sin(30)²", "0.25");
        is("blog 5+5", "10"); is("blog 5", null); is("a tan 5", "0.0874886635259"); is("20°", null); is("۲π", "۶٫۲۸۳۱۸۵۳۰۷۱۸"); is("√۱۶", "۴"); is("m²", null); is("5 (2)", null);
        whole("so 12*8", "12*8=96"); whole("so 12 * 8 ", "12 * 8 = 96"); whole("12*8=", "12*8=96"); whole("12*8 = ", "12*8 = 96"); whole("12*8 =", "12*8 = 96"); whole("۳+۳", "۳+۳=۶"); whole("2 × π", "2 × π = 6.28318530718"); whole("3 + 3", "3 + 3 = 6");
        is("\n5+5", "10"); is("total: 5+5", "10"); is("a 5+5 = ", "10");
        for (String no : new String[] { "", "12", "hello", "12*", "2026-12-28", "28/12/2026", "0912-345-6789", "0912-3456789", "05/06", "a1+1", "v1.2.3", "1.2.3", "5/0=", "5 5", "(2+3", "2+3)", "1,2,3+4", "9^999^9", "9^999", "=", "()", "x=5", "$5", "user@10-20", "10:30-11:30",
            "5".repeat(200) + "+1", "1+".repeat(200) + "1", "(".repeat(90) + "1" }) is(no, null);
        Sum s = Sum.of("I pay 12 * 8 ");
        if (s == null || s.length != 7) { bad++; System.out.println("BAD  the place of the sum: " + (s == null ? "none" : s.length)); }
        s = Sum.of("so 12*8=");
        if (s == null || s.length != 5) { bad++; System.out.println("BAD  the place of the sum with ="); }
        java.util.Random r = new java.util.Random(1);
        String some = "0123456789.,()+-*/^%= ۵×÷a√π²⁻!°xsinlog";
        long t = System.nanoTime();
        for (int i = 0; i < 100_000; i++) { StringBuilder b = new StringBuilder(); for (int n = r.nextInt(40); n > 0; n--) b.append(some.charAt(r.nextInt(some.length()))); Sum.of(b); }
        long us = (System.nanoTime() - t) / 100_000_000;
        System.out.println(us + " µs each");
        if (bad > 0 || us > 200) System.exit(1);
        System.out.println("good sums");
    }
}
