package tr.rx300.launcher;

/** Konum kesildiğinde yalnızca gösterim için kısa süreli ilerleme tahmini. */
final class TunnelProgress {
    static final long GPS_GAP_MS = 10000;
    private static final long MAX_ESTIMATE_MS = 20000;

    private TunnelProgress() { }

    static double estimate(double position, double exit, float metersPerSecond, long ageMs) {
        if (!(position < exit) || !(metersPerSecond > 0) || Float.isInfinite(metersPerSecond)
                || ageMs < GPS_GAP_MS || ageMs > MAX_ESTIMATE_MS) return Double.NaN;
        double estimate = position + metersPerSecond * ageMs / 1000.0;
        return estimate < exit ? estimate : Double.NaN;
    }
}
