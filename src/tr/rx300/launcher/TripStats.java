package tr.rx300.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Günlük, aylık (ay başından beri) ve toplam sürüş istatistiklerini kalıcı olarak tutar.
 */
final class TripStats {
    private static final String PREF = "rx_trip";
    private static boolean loaded;
    private static String dayKey = "", monthKey = "", prevMonthKey = "";
    private static double dayM, monthM, totalM, prevMonthM;
    private static long dayMs, monthMs, totalMs;
    private static double dayMaxKmh, monthMaxKmh, totalMaxKmh;
    private static long lastSaveAt, lastDateCheckAt;
    private static double unsavedM;
    private static final SimpleDateFormat DAY_FMT = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
    private static final SimpleDateFormat MON_FMT = new SimpleDateFormat("yyyy-MM", Locale.US);

    private TripStats() {
    }

    static synchronized void ensureLoaded(Context c) {
        if (loaded) {
            rolloverIfNeeded(c);
            return;
        }
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        dayKey = sp.getString("day_key", todayStr());
        dayM = Double.longBitsToDouble(sp.getLong("day_m", 0L));
        dayMs = sp.getLong("day_ms", 0L);
        dayMaxKmh = Double.longBitsToDouble(sp.getLong("day_max", 0L));

        monthKey = sp.getString("month_key", monthStr());
        monthM = Double.longBitsToDouble(sp.getLong("month_m", 0L));
        monthMs = sp.getLong("month_ms", 0L);
        monthMaxKmh = Double.longBitsToDouble(sp.getLong("month_max", 0L));

        prevMonthKey = sp.getString("prev_month_key", "");
        prevMonthM = Double.longBitsToDouble(sp.getLong("prev_month_m", 0L));

        totalM = Double.longBitsToDouble(sp.getLong("total_m", 0L));
        totalMs = sp.getLong("total_ms", 0L);
        totalMaxKmh = Double.longBitsToDouble(sp.getLong("total_max", 0L));
        loaded = true;
        rolloverIfNeeded(c);
    }

    static synchronized void record(Context c, double distM, long movingMs, double kmh) {
        ensureLoaded(c);
        dayM += distM;
        dayMs += movingMs;
        if (kmh > dayMaxKmh && kmh < 260) dayMaxKmh = kmh;

        monthM += distM;
        monthMs += movingMs;
        if (kmh > monthMaxKmh && kmh < 260) monthMaxKmh = kmh;

        totalM += distM;
        totalMs += movingMs;
        if (kmh > totalMaxKmh && kmh < 260) totalMaxKmh = kmh;

        unsavedM += distM;
        long now = System.currentTimeMillis();
        if (unsavedM >= 150 || now - lastSaveAt >= 15000L) {
            save(c);
        }
    }

    static synchronized void resetMonth(Context c) {
        ensureLoaded(c);
        monthM = 0;
        monthMs = 0;
        monthMaxKmh = 0;
        monthKey = monthStr();
        save(c);
    }

    private static void rolloverIfNeeded(Context c) {
        long now = System.currentTimeMillis();
        if (now - lastDateCheckAt < 10_000L && !dayKey.isEmpty() && !monthKey.isEmpty()) return;
        lastDateCheckAt = now;
        String today = todayStr();
        String mon = monthStr();
        boolean changed = false;
        if (!today.equals(dayKey)) {
            dayKey = today;
            dayM = 0;
            dayMs = 0;
            dayMaxKmh = 0;
            changed = true;
        }
        if (!mon.equals(monthKey)) {
            if (monthM > 0 && !monthKey.isEmpty()) {
                prevMonthKey = monthKey;
                prevMonthM = monthM;
            }
            monthKey = mon;
            monthM = 0;
            monthMs = 0;
            monthMaxKmh = 0;
            changed = true;
        }
        if (changed) save(c);
    }

    private static void save(Context c) {
        lastSaveAt = System.currentTimeMillis();
        unsavedM = 0;
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putString("day_key", dayKey)
                .putLong("day_m", Double.doubleToRawLongBits(dayM))
                .putLong("day_ms", dayMs)
                .putLong("day_max", Double.doubleToRawLongBits(dayMaxKmh))
                .putString("month_key", monthKey)
                .putLong("month_m", Double.doubleToRawLongBits(monthM))
                .putLong("month_ms", monthMs)
                .putLong("month_max", Double.doubleToRawLongBits(monthMaxKmh))
                .putString("prev_month_key", prevMonthKey)
                .putLong("prev_month_m", Double.doubleToRawLongBits(prevMonthM))
                .putLong("total_m", Double.doubleToRawLongBits(totalM))
                .putLong("total_ms", totalMs)
                .putLong("total_max", Double.doubleToRawLongBits(totalMaxKmh))
                .apply();
    }

    private static String todayStr() {
        return DAY_FMT.format(new Date());
    }

    private static String monthStr() {
        return MON_FMT.format(new Date());
    }

    static synchronized double dayKm(Context c) { ensureLoaded(c); return dayM / 1000.0; }
    static synchronized long dayMs(Context c) { ensureLoaded(c); return dayMs; }
    static synchronized double dayMax(Context c) { ensureLoaded(c); return dayMaxKmh; }

    static synchronized double monthKm(Context c) { ensureLoaded(c); return monthM / 1000.0; }
    static synchronized long monthMs(Context c) { ensureLoaded(c); return monthMs; }
    static synchronized double monthMax(Context c) { ensureLoaded(c); return monthMaxKmh; }
    static synchronized String monthLabel(Context c) { ensureLoaded(c); return monthKey; }

    static synchronized double prevMonthKm(Context c) { ensureLoaded(c); return prevMonthM / 1000.0; }
    static synchronized String prevMonthLabel(Context c) { ensureLoaded(c); return prevMonthKey; }

    static synchronized double totalKm(Context c) { ensureLoaded(c); return totalM / 1000.0; }
    static synchronized long totalMs(Context c) { ensureLoaded(c); return totalMs; }
    static synchronized double totalMax(Context c) { ensureLoaded(c); return totalMaxKmh; }
}
