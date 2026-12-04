package tr.rx300.launcher;

/** Küçük test çatısı: bağımlılık yok, JUnit gerekmez. */
final class Check {
    static int pass, fail, skip;
    static String section = "";

    static void section(String s) {
        section = s;
        System.out.println("── " + s);
    }

    static void eq(String name, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) pass++;
        else {
            fail++;
            System.out.println("   HATA [" + section + "] " + name + ": beklenen <" + want + ">, gelen <" + got + ">");
        }
    }

    static void ok(String name, boolean cond) {
        eq(name, cond, true);
    }

    static void near(String name, double got, double want, double tol) {
        if (Math.abs(got - want) <= tol) pass++;
        else {
            fail++;
            System.out.println("   HATA [" + section + "] " + name + ": beklenen " + want + "±" + tol + ", gelen " + got);
        }
    }

    static void skip(String why) {
        skip++;
        System.out.println("   ATLANDI: " + why);
    }
}
