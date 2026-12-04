package tr.rx300.launcher;

import java.util.HashMap;

/**
 * Yutulan hatalar için tek satırlık log. Aynı yerden gelen hata dakikada en fazla bir kez yazılır
 * (zamanlayıcı içindeki hatalar logu doldurmasın). Android yoksa (masaüstü testleri) stderr'e yazar.
 * Logda aramak için: adb logcat -s RX
 */
final class RxLog {
    static final String TAG = "RX";
    private static final HashMap<String, Long> LAST = new HashMap<>();
    private static java.lang.reflect.Method logW;
    private static boolean probed;

    private RxLog() {
    }

    static void w(Throwable t) {
        w(null, t);
    }

    static synchronized void w(String msg, Throwable t) {
        StackTraceElement[] st = new Throwable().getStackTrace();
        StackTraceElement at = st.length > 2 && st[1].getMethodName().equals("w") ? st[2] : (st.length > 1 ? st[1] : null);
        String where = at == null ? "?" : at.getClassName().replace("tr.rx300.launcher.", "") + "." + at.getMethodName() + ":" + at.getLineNumber();
        long now = System.currentTimeMillis();
        Long prev = LAST.get(where);
        if (prev != null && now - prev < 60000) return;
        LAST.put(where, now);
        String text = where + (msg != null ? " " + msg : "") + " → " + t;
        if (!probed) {
            probed = true;
            try {
                logW = Class.forName("android.util.Log").getMethod("w", String.class, String.class);
            } catch (Throwable ignored) {
                logW = null;
            }
        }
        if (logW != null) {
            try {
                logW.invoke(null, TAG, text);
                return;
            } catch (Throwable ignored) {
            }
        }
        System.err.println(TAG + ": " + text);
    }
}
